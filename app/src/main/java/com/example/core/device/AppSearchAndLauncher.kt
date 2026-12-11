package com.example.core.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val matchScore: Int
)

object AppSearchAndLauncher {

    fun listInstalledLauncherApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        return resolveInfos
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val label = info.loadLabel(pm)?.toString()?.trim()
                    .takeIf { !it.isNullOrBlank() }
                    ?: info.activityInfo.packageName
                InstalledAppInfo(
                    label = label,
                    packageName = info.activityInfo.packageName,
                    matchScore = 0
                )
            }
            .filter { it.packageName != context.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun findMatchingApps(context: Context, query: String): List<InstalledAppInfo> {
        val clean = query.trim().lowercase()
        val all = listInstalledLauncherApps(context)
        if (clean.isBlank()) return all

        val compactQuery = clean.replace(Regex("[^a-z0-9]"), "")
        val queryTokens = clean.split(Regex("[\\s\\-_]+")).filter { it.length >= 2 }

        return all.mapNotNull { app ->
            val labelLower = app.label.lowercase()
            val compactLabel = labelLower.replace(Regex("[^a-z0-9]"), "")
            val pkgLower = app.packageName.lowercase()

            val score = when {
                labelLower == clean || compactLabel == compactQuery -> 100
                labelLower.startsWith(clean) || compactLabel.startsWith(compactQuery) -> 85
                compactQuery.isNotBlank() && (compactLabel.contains(compactQuery) || pkgLower.contains(compactQuery)) -> 70
                queryTokens.isNotEmpty() && queryTokens.all { labelLower.contains(it) || pkgLower.contains(it) } -> 60
                queryTokens.any { token -> labelLower.contains(token) } -> 35
                else -> 0
            }
            if (score > 0) app.copy(matchScore = score) else null
        }.sortedByDescending { it.matchScore }
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openPlayStoreSearch(context: Context, query: String): Boolean {
        val encoded = Uri.encode(query.trim())
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded&c=apps")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedMarket = runCatching {
            context.startActivity(marketIntent)
            true
        }.getOrDefault(false)
        if (startedMarket) return true

        val webStoreIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/search?q=$encoded&c=apps")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(webStoreIntent)
            true
        }.getOrDefault(false)
    }

    fun openWebSearch(context: Context, query: String): Boolean {
        val encoded = Uri.encode(query.trim())
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
