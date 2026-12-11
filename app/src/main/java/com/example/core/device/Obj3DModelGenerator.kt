package com.example.core.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import kotlin.math.abs
import kotlin.math.max

data class Vec3f(val x: Float, val y: Float, val z: Float)

data class GeneratedObjMesh(
    val title: String,
    val fileName: String,
    val absolutePath: String,
    val objText: String,
    val vertices: List<Vec3f>,
    val faces: List<List<Int>>
)

object Obj3DModelGenerator {

    fun parseAndNormalizeObj(
        rawResponse: String,
        title: String
    ): GeneratedObjMesh? {
        val cleaned = extractObjBlock(rawResponse)
        val rawVerts = mutableListOf<Vec3f>()
        val faces = mutableListOf<List<Int>>()

        cleaned.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("v ")) {
                val parts = line.split(Regex("\\s+")).drop(1)
                if (parts.size >= 3) {
                    val x = parts[0].toFloatOrNull()
                    val y = parts[1].toFloatOrNull()
                    val z = parts[2].toFloatOrNull()
                    if (x != null && y != null && z != null) {
                        rawVerts.add(Vec3f(x, y, z))
                    }
                }
            } else if (line.startsWith("f ")) {
                val indices = line.split(Regex("\\s+")).drop(1)
                    .mapNotNull { token ->
                        token.substringBefore('/').toIntOrNull()?.let { idx ->
                            if (idx > 0) idx - 1 else rawVerts.size + idx
                        }
                    }
                if (indices.size >= 3) {
                    faces.add(indices)
                }
            }
        }

        if (rawVerts.size < 4 || faces.isEmpty()) return null

        val validFaces = faces.filter { face ->
            face.all { it in rawVerts.indices }
        }
        if (validFaces.isEmpty()) return null

        val minX = rawVerts.minOf { it.x }
        val maxX = rawVerts.maxOf { it.x }
        val minY = rawVerts.minOf { it.y }
        val maxY = rawVerts.maxOf { it.y }
        val minZ = rawVerts.minOf { it.z }
        val maxZ = rawVerts.maxOf { it.z }

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val extent = max(max(abs(maxX - minX), abs(maxY - minY)), abs(maxZ - minZ))
            .coerceAtLeast(0.001f)

        val normalizedVerts = rawVerts.map { v ->
            Vec3f(
                x = (v.x - cx) / extent * 1.6f,
                y = (v.y - cy) / extent * 1.6f,
                z = (v.z - cz) / extent * 1.6f
            )
        }

        val slug = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "astra_model" }

        return GeneratedObjMesh(
            title = title,
            fileName = "${slug}.obj",
            absolutePath = "",
            objText = cleaned,
            vertices = normalizedVerts,
            faces = validFaces
        )
    }

    fun saveObjToAppFiles(context: Context, mesh: GeneratedObjMesh): GeneratedObjMesh {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val file = File(dir, mesh.fileName)
        file.writeText(mesh.objText)
        return mesh.copy(absolutePath = file.absolutePath)
    }

    fun shareOrOpenIn3DApp(context: Context, absolutePath: String): Boolean {
        val file = File(absolutePath)
        if (!file.exists()) return false
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, "Open / Import ${file.name} in Prisma 3D or 3D App").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun extractObjBlock(raw: String): String {
        val fenceRegex = Regex("```(?:obj|wavefront|text)?\\s*\\n([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val match = fenceRegex.find(raw)
        val candidate = match?.groupValues?.getOrNull(1)?.trim() ?: raw.trim()
        return candidate.lines()
            .filter { line ->
                val t = line.trim()
                t.startsWith("#") || t.startsWith("o ") || t.startsWith("g ") ||
                    t.startsWith("v ") || t.startsWith("vn ") || t.startsWith("vt ") ||
                    t.startsWith("f ")
            }
            .joinToString("\n")
            .ifBlank { candidate }
    }
}
