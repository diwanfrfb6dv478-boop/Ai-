package com.example.core.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

data class LoadedAttachment(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bitmap: Bitmap? = null,
    val extractedText: String? = null
)

object AttachmentReader {
    private const val MAX_INLINE_BYTES = 18L * 1024L * 1024L

    suspend fun loadImage(context: Context, uri: Uri): Result<LoadedAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val meta = queryMeta(context, uri)
                if (meta.second > MAX_INLINE_BYTES) {
                    error("Image exceeds 18 MB inline limit.")
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Could not read image stream.")

                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 1600) {
                    sampleSize *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    ?: error("Unable to decode selected image.")

                LoadedAttachment(
                    fileName = meta.first,
                    mimeType = context.contentResolver.getType(uri) ?: "image/jpeg",
                    sizeBytes = bytes.size.toLong(),
                    bitmap = bitmap
                )
            }
        }

    suspend fun loadDocument(context: Context, uri: Uri): Result<LoadedAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (fileName, size) = queryMeta(context, uri)
                if (size > MAX_INLINE_BYTES) {
                    error("Document exceeds 18 MB inline limit.")
                }
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to read selected file.")

                val ext = fileName.substringAfterLast('.', "").lowercase()
                val text = when {
                    ext in listOf("docx", "xlsx", "pptx") -> extractOfficeXmlText(bytes)
                    ext == "pdf" || "pdf" in mime -> extractPdfReadableStrings(bytes)
                    else -> bytes.toString(Charsets.UTF_8)
                }.take(24000)

                LoadedAttachment(
                    fileName = fileName,
                    mimeType = mime,
                    sizeBytes = bytes.size.toLong(),
                    extractedText = text.ifBlank { "[Binary file attached: $fileName ($mime, ${bytes.size} bytes)]" }
                )
            }
        }

    private fun queryMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "attachment"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun extractOfficeXmlText(bytes: ByteArray): String {
        val sb = StringBuilder()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.lowercase()
                if (name.endsWith(".xml") && (
                        name.contains("document") ||
                            name.contains("slide") ||
                            name.contains("sharedstrings") ||
                            name.contains("sheet")
                        )
                ) {
                    val xml = zis.readBytes().toString(Charsets.UTF_8)
                    val stripped = xml.replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    if (stripped.isNotBlank()) {
                        sb.append(stripped).append("\n")
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return sb.toString().trim()
    }

    private fun extractPdfReadableStrings(bytes: ByteArray): String {
        val raw = bytes.toString(Charsets.ISO_8859_1)
        val parenMatches = Regex("""\(([^()\\]{3,160})\)""").findAll(raw)
            .map { it.groupValues[1] }
            .filter { str -> str.any { it.isLetterOrDigit() } }
            .take(400)
            .joinToString(" ")
        return parenMatches.ifBlank {
            raw.filter { it.code in 32..126 || it == '\n' }
                .replace(Regex("\\s+"), " ")
                .take(8000)
        }
    }
}

class AstraTextToSpeech(context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                ready = true
            }
        }
    }

    fun speak(text: String) {
        if (!ready) return
        val clean = text.replace(Regex("""[`#*_\[\]()]"""), " ").take(3500)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "astra_tts_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
