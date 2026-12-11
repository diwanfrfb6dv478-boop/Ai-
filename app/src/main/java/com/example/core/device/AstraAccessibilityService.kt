package com.example.core.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "AstraAccessService"

data class UiNodeSummary(
    val index: Int,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: Rect,
    val centerXNorm: Int,
    val centerYNorm: Int
)

data class ScreenUiSnapshot(
    val packageName: String,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val nodes: List<UiNodeSummary>,
    val formattedTree: String
)

class AstraAccessibilityService : AccessibilityService() {

    private val cachedNodeRefs = mutableListOf<AccessibilityNodeInfo>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
        _isConnected.value = true
        Log.i(TAG, "AstraAccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.packageName?.toString()?.takeIf { it.isNotBlank() }?.let { pkg ->
            _activePackageName.value = pkg
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "AstraAccessibilityService interrupted")
    }

    override fun onDestroy() {
        clearCachedNodes()
        serviceRef = null
        _isConnected.value = false
        super.onDestroy()
    }

    private fun clearCachedNodes() {
        cachedNodeRefs.clear()
    }

    private fun getScreenDimensions(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(1080) to dm.heightPixels.coerceAtLeast(1920)
    }

    fun readScreenSnapshot(maxNodes: Int = 75): ScreenUiSnapshot {
        val (screenW, screenH) = getScreenDimensions()
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString().orEmpty().ifBlank { _activePackageName.value }
        clearCachedNodes()

        if (root == null) {
            return ScreenUiSnapshot(
                packageName = pkg,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                nodes = emptyList(),
                formattedTree = "(Active window root is unavailable; app may use custom OpenGL/SurfaceView rendering — rely on vision screenshot & normalized tap coordinates.)"
            )
        }

        val collected = mutableListOf<UiNodeSummary>()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || collected.size >= maxNodes || depth > 24) return

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()
            val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
            val clickable = node.isClickable
            val editable = node.isEditable
            val scrollable = node.isScrollable
            val visible = node.isVisibleToUser

            val bounds = Rect()
            node.getBoundsInScreen(bounds)

            val hasUsefulInfo = visible && bounds.width() > 4 && bounds.height() > 4 &&
                (text.isNotBlank() || desc.isNotBlank() || editable || clickable || scrollable)

            if (hasUsefulInfo) {
                val idx = collected.size
                val cxNorm = ((bounds.centerX().toFloat() / screenW.toFloat()) * 1000f)
                    .roundToInt().coerceIn(0, 1000)
                val cyNorm = ((bounds.centerY().toFloat() / screenH.toFloat()) * 1000f)
                    .roundToInt().coerceIn(0, 1000)

                cachedNodeRefs.add(node)
                collected.add(
                    UiNodeSummary(
                        index = idx,
                        text = text.take(80),
                        contentDescription = desc.take(80),
                        viewId = viewId.take(40),
                        className = cls,
                        clickable = clickable,
                        editable = editable,
                        scrollable = scrollable,
                        bounds = bounds,
                        centerXNorm = cxNorm,
                        centerYNorm = cyNorm
                    )
                )
            }

            for (i in 0 until node.childCount) {
                if (collected.size >= maxNodes) break
                traverse(node.getChild(i), depth + 1)
            }
        }

        traverse(root, 0)

        val formatted = if (collected.isEmpty()) {
            "(No standard Accessibility text nodes exposed in current screen; this happens in 3D/OpenGL apps like Prisma 3D. Use Vision screenshot coordinates 0..1000.)"
        } else {
            buildString {
                collected.forEach { n ->
                    val flags = buildList {
                        if (n.clickable) add("click")
                        if (n.editable) add("edit")
                        if (n.scrollable) add("scroll")
                    }.joinToString(",")
                    val label = listOfNotNull(
                        n.text.takeIf { it.isNotBlank() }?.let { "text=\"$it\"" },
                        n.contentDescription.takeIf { it.isNotBlank() }?.let { "desc=\"$it\"" },
                        n.viewId.takeIf { it.isNotBlank() }?.let { "id=$it" }
                    ).joinToString(" ")
                    appendLine("[${n.index}] ${n.className}($flags) $label @(${n.centerXNorm},${n.centerYNorm})")
                }
            }.trim()
        }

        return ScreenUiSnapshot(
            packageName = pkg,
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            nodes = collected,
            formattedTree = formatted
        )
    }

    suspend fun captureScreenBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val hb = screenshot.hardwareBuffer
                            val converted = try {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(hb, screenshot.colorSpace)
                                val swBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap?.recycle()
                                swBitmap?.let { scaleDownBitmap(it, 1024) }
                            } catch (e: Exception) {
                                Log.w(TAG, "Screenshot conversion error", e)
                                null
                            } finally {
                                hb.close()
                            }
                            if (cont.isActive) cont.resume(converted)
                        }

                        override fun onFailure(errorCode: Int) {
                            Log.w(TAG, "takeScreenshot failed with errorCode=$errorCode")
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            } catch (e: Exception) {
                Log.w(TAG, "takeScreenshot exception", e)
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun scaleDownBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxDim) return source
        val scale = maxDim.toFloat() / largest.toFloat()
        val w = (source.width * scale).roundToInt().coerceAtLeast(1)
        val h = (source.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled != source) source.recycle()
        return scaled
    }

    suspend fun tapNode(index: Int): Boolean {
        val node = cachedNodeRefs.getOrNull(index) ?: return false
        var target: AccessibilityNodeInfo? = node
        var clicked = false
        while (target != null) {
            if (target.isClickable) {
                clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) break
            }
            target = target.parent
        }
        if (clicked) return true

        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.width() <= 0 || rect.height() <= 0) return false
        return tapPixel(rect.centerX().toFloat(), rect.centerY().toFloat())
    }

    suspend fun tapNormalized(xNorm: Int, yNorm: Int): Boolean {
        val (w, h) = getScreenDimensions()
        val px = (xNorm.coerceIn(5, 995) / 1000f) * w.toFloat()
        val py = (yNorm.coerceIn(5, 995) / 1000f) * h.toFloat()
        return tapPixel(px, py)
    }

    private suspend fun tapPixel(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureSuspend(gesture)
    }

    suspend fun swipeNormalized(
        startXNorm: Int,
        startYNorm: Int,
        endXNorm: Int,
        endYNorm: Int,
        durationMs: Long = 360L
    ): Boolean {
        val (w, h) = getScreenDimensions()
        val sx = (startXNorm.coerceIn(5, 995) / 1000f) * w.toFloat()
        val sy = (startYNorm.coerceIn(5, 995) / 1000f) * h.toFloat()
        val ex = (endXNorm.coerceIn(5, 995) / 1000f) * w.toFloat()
        val ey = (endYNorm.coerceIn(5, 995) / 1000f) * h.toFloat()
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(120L, 1200L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureSuspend(gesture)
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean {
        return suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }
    }

    fun typeText(text: String, nodeIndex: Int? = null): Boolean {
        val target = when {
            nodeIndex != null -> cachedNodeRefs.getOrNull(nodeIndex)
            else -> cachedNodeRefs.firstOrNull { it.isEditable }
                ?: rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } ?: return false

        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    suspend fun scrollScreen(forward: Boolean, nodeIndex: Int? = null): Boolean {
        val target = nodeIndex?.let { cachedNodeRefs.getOrNull(it) }
            ?: cachedNodeRefs.firstOrNull { it.isScrollable }
        if (target != null) {
            val action = if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            if (target.performAction(action)) return true
        }
        return if (forward) {
            swipeNormalized(500, 760, 500, 260, 420L)
        } else {
            swipeNormalized(500, 260, 500, 760, 420L)
        }
    }

    fun pressBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    fun openRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    companion object {
        @Volatile
        private var serviceRef: WeakReference<AstraAccessibilityService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _activePackageName = MutableStateFlow("")
        val activePackageName: StateFlow<String> = _activePackageName.asStateFlow()

        fun currentInstance(): AstraAccessibilityService? = serviceRef?.get()

        fun isEnabledInSettings(context: Context): Boolean {
            if (currentInstance() != null) return true
            val expected = ComponentName(context, AstraAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabledServices.split(':')
                .mapNotNull { ComponentName.unflattenFromString(it) }
                .any { it == expected }
        }
    }
}
