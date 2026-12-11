package com.example.core.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.core.data.ProjectStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import android.util.Base64
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class GitHubRepoSummary(
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String,
    val stars: Int,
    val language: String,
    val defaultBranch: String,
    val htmlUrl: String
)

data class GitHubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val browserUrl: String,
    val sizeBytes: Long,
    val contentType: String
)

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val htmlUrl: String,
    val assets: List<GitHubReleaseAsset>
)

data class GitHubRepoDetails(
    val summary: GitHubRepoSummary,
    val branches: List<String>,
    val latestRelease: GitHubReleaseInfo?
)

data class ExtractedRepoFile(
    val relativePath: String,
    val fileName: String,
    val language: String,
    val content: String
)

data class GitHubPullRequest(
    val number: Int,
    val title: String,
    val state: String,
    val headRef: String,
    val baseRef: String,
    val author: String,
    val htmlUrl: String,
    val updatedAt: String
)

data class GitHubWorkflowInfo(
    val id: Long,
    val name: String,
    val path: String,
    val state: String,
    val htmlUrl: String
)

data class GitHubWorkflowRun(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String,
    val branch: String,
    val event: String,
    val runNumber: Int,
    val htmlUrl: String,
    val createdAt: String
)

data class GitHubPushResult(
    val path: String,
    val branch: String,
    val commitSha: String,
    val commitHtmlUrl: String
)

class GitHubService {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun buildApiRequest(url: String, token: String, acceptHeader: String = "application/vnd.github+json"): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", acceptHeader)
            .header("User-Agent", "ZoodoAstraAI/1.0 Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer ${token.trim()}")
        }
        return builder.build()
    }

    suspend fun searchRepositories(query: String, token: String = ""): List<GitHubRepoSummary> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) return@withContext emptyList()
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=15"
            client.newCall(buildApiRequest(url, token)).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseGitHubError(resp.code, body))
                }
                val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
                (0 until items.length()).mapNotNull { idx ->
                    parseRepoJson(items.optJSONObject(idx))
                }
            }
        }

    suspend fun fetchRepoDetails(owner: String, repo: String, token: String = ""): GitHubRepoDetails =
        withContext(Dispatchers.IO) {
            val repoUrl = "https://api.github.com/repos/$owner/$repo"
            val summary = client.newCall(buildApiRequest(repoUrl, token)).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseGitHubError(resp.code, body))
                }
                parseRepoJson(JSONObject(body))
                    ?: throw IllegalStateException("Invalid GitHub repository response.")
            }

            val branchesUrl = "https://api.github.com/repos/$owner/$repo/branches?per_page=25"
            val branches = runCatching {
                client.newCall(buildApiRequest(branchesUrl, token)).execute().use { resp ->
                    if (!resp.isSuccessful) return@use listOf(summary.defaultBranch)
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val list = (0 until arr.length()).mapNotNull { idx ->
                        arr.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                    }
                    if (list.isEmpty()) listOf(summary.defaultBranch) else list
                }
            }.getOrDefault(listOf(summary.defaultBranch))

            val releaseUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
            val latestRelease = runCatching {
                client.newCall(buildApiRequest(releaseUrl, token)).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val assetsArr = json.optJSONArray("assets") ?: JSONArray()
                    val assets = (0 until assetsArr.length()).mapNotNull { idx ->
                        val a = assetsArr.optJSONObject(idx) ?: return@mapNotNull null
                        val dlUrl = a.optString("browser_download_url")
                        if (dlUrl.isBlank()) return@mapNotNull null
                        GitHubReleaseAsset(
                            name = a.optString("name", "asset"),
                            downloadUrl = dlUrl,
                            browserUrl = dlUrl,
                            sizeBytes = a.optLong("size", -1L),
                            contentType = a.optString("content_type", "application/octet-stream")
                        )
                    }
                    GitHubReleaseInfo(
                        tagName = json.optString("tag_name", "latest"),
                        releaseName = json.optString("name", json.optString("tag_name", "Latest Release")),
                        htmlUrl = json.optString("html_url", "${summary.htmlUrl}/releases"),
                        assets = assets
                    )
                }
            }.getOrNull()

            GitHubRepoDetails(
                summary = summary,
                branches = branches,
                latestRelease = latestRelease
            )
        }

    suspend fun downloadToFile(
        downloadUrl: String,
        token: String,
        destFile: File,
        isAssetBinary: Boolean = false,
        onProgress: suspend (bytesRead: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        destFile.parentFile?.mkdirs()
        val accept = if (isAssetBinary) "application/octet-stream" else "application/vnd.github+json"
        val request = buildApiRequest(downloadUrl, token, accept)

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw IllegalStateException(parseGitHubError(response.code, errBody))
            }
            val body = response.body ?: throw IllegalStateException("Empty download stream.")
            val totalBytes = body.contentLength()
            val tmpFile = File(destFile.parentFile, "${destFile.name}.part")
            var downloaded = 0L
            var lastEmit = 0L

            BufferedInputStream(body.byteStream(), 16 * 1024).use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 220L) {
                            lastEmit = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, totalBytes)
            if (destFile.exists()) destFile.delete()
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
            destFile
        }
    }

    suspend fun extractSourceFilesFromZip(
        zipFile: File,
        extensionFilterRaw: String,
        maxFiles: Int = 35
    ): List<ExtractedRepoFile> = withContext(Dispatchers.IO) {
        if (!zipFile.exists()) return@withContext emptyList()
        val customExtensions = extensionFilterRaw
            .split(',', ';', ' ')
            .map { it.trim().lowercase().removePrefix(".") }
            .filter { it.isNotBlank() }
            .toSet()

        val collected = mutableListOf<ExtractedRepoFile>()

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && collected.size < maxFiles) {
                currentCoroutineContext().ensureActive()
                val rawName = entry.name
                if (!entry.isDirectory && !rawName.contains("..")) {
                    // GitHub zipball wraps contents inside "<owner>-<repo>-<sha>/"
                    val stripped = rawName.substringAfter('/', rawName)
                    if (shouldIncludeRepoEntry(stripped, entry.size, customExtensions)) {
                        val bytes = zis.readBytes()
                        if (bytes.size <= 160_000 && isMostlyUtf8Text(bytes)) {
                            val fileName = stripped.substringAfterLast('/')
                            collected.add(
                                ExtractedRepoFile(
                                    relativePath = stripped,
                                    fileName = fileName,
                                    language = detectLanguage(fileName),
                                    content = bytes.toString(Charsets.UTF_8)
                                )
                            )
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        collected
    }

    fun inferProjectStack(files: List<ExtractedRepoFile>, primaryLanguage: String?): ProjectStack {
        val langLower = primaryLanguage?.lowercase().orEmpty()
        val paths = files.map { it.relativePath.lowercase() }
        return when {
            paths.any { it.endsWith(".kt") || it.endsWith("build.gradle.kts") } || langLower == "kotlin" -> ProjectStack.ANDROID
            paths.any { it.endsWith(".luau") || it.endsWith(".lua") } || langLower == "luau" || langLower == "lua" -> ProjectStack.ROBLOX
            paths.any { it.endsWith(".py") || it.endsWith("requirements.txt") } || langLower == "python" -> ProjectStack.PYTHON
            paths.any { it.endsWith(".gd") || it.endsWith(".cs") } || langLower == "gdscript" || langLower == "c#" -> ProjectStack.GAME
            paths.any { it.endsWith(".ts") || it.endsWith(".tsx") || it.endsWith(".js") || it.endsWith("package.json") } ||
                langLower in listOf("typescript", "javascript", "html", "css") -> ProjectStack.WEB
            else -> ProjectStack.GENERAL
        }
    }

    // --- Push, Pull Requests & GitHub Actions ---

    suspend fun createBranchIfMissing(
        owner: String,
        repo: String,
        newBranch: String,
        baseBranch: String,
        token: String
    ): Unit = withContext(Dispatchers.IO) {
        val cleanNew = newBranch.trim()
        val cleanBase = baseBranch.trim().ifBlank { "main" }
        if (cleanNew.isBlank() || cleanNew == cleanBase) return@withContext
        if (token.isBlank()) throw IllegalStateException("GitHub Personal Access Token required to create branches.")

        // Check if branch already exists
        val checkReq = buildApiRequest("https://api.github.com/repos/$owner/$repo/git/ref/heads/$cleanNew", token)
        val exists = client.newCall(checkReq).execute().use { it.isSuccessful }
        if (exists) return@withContext

        // Get base branch SHA
        val baseReq = buildApiRequest("https://api.github.com/repos/$owner/$repo/git/ref/heads/$cleanBase", token)
        val baseSha = client.newCall(baseReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException(parseGitHubError(resp.code, body))
            JSONObject(body).getJSONObject("object").getString("sha")
        }

        val payload = JSONObject()
            .put("ref", "refs/heads/$cleanNew")
            .put("sha", baseSha)
            .toString()
            .toRequestBody("application/json".toMediaType())

        val createReq = Request.Builder()
            .url("https://api.github.com/repos/$owner/$repo/git/refs")
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("User-Agent", "ZoodoAstraAI/1.0 Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .post(payload)
            .build()

        client.newCall(createReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful && resp.code != 422) {
                throw IllegalStateException(parseGitHubError(resp.code, body))
            }
        }
    }

    suspend fun pushFileToRepo(
        owner: String,
        repo: String,
        branch: String,
        filePath: String,
        fileContent: String,
        commitMessage: String,
        token: String
    ): GitHubPushResult = withContext(Dispatchers.IO) {
        if (token.isBlank()) {
            throw IllegalStateException("Add a GitHub Personal Access Token (with repo scope) in GitHub Download Hub settings to push files.")
        }
        val cleanPath = filePath.trim().trimStart('/')
        require(cleanPath.isNotBlank()) { "Target file path cannot be empty." }

        val encodedPath = cleanPath.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val contentsUrl = "https://api.github.com/repos/$owner/$repo/contents/$encodedPath"

        // Fetch existing SHA if file already exists on this branch
        val existingSha = runCatching {
            val getReq = buildApiRequest("$contentsUrl?ref=${URLEncoder.encode(branch, "UTF-8")}", token)
            client.newCall(getReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    JSONObject(resp.body?.string().orEmpty()).optString("sha").takeIf { it.isNotBlank() }
                } else null
            }
        }.getOrNull()

        val encodedBase64 = Base64.encodeToString(fileContent.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("message", commitMessage.trim().ifBlank { "Update $cleanPath via ZOODO ASTRA AI" })
            put("content", encodedBase64)
            put("branch", branch.trim().ifBlank { "main" })
            if (!existingSha.isNullOrBlank()) put("sha", existingSha)
        }.toString().toRequestBody("application/json".toMediaType())

        val putReq = Request.Builder()
            .url(contentsUrl)
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("User-Agent", "ZoodoAstraAI/1.0 Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .put(payload)
            .build()

        client.newCall(putReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(parseGitHubError(resp.code, body))
            }
            val commitObj = JSONObject(body).optJSONObject("commit")
            GitHubPushResult(
                path = cleanPath,
                branch = branch,
                commitSha = commitObj?.optString("sha").orEmpty().take(10),
                commitHtmlUrl = commitObj?.optString("html_url")
                    ?: "https://github.com/$owner/$repo/blob/$branch/$cleanPath"
            )
        }
    }

    suspend fun listPullRequests(
        owner: String,
        repo: String,
        token: String = ""
    ): List<GitHubPullRequest> = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$owner/$repo/pulls?state=all&per_page=15"
        client.newCall(buildApiRequest(url, token)).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException(parseGitHubError(resp.code, body))
            val arr = JSONArray(body)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                GitHubPullRequest(
                    number = obj.optInt("number"),
                    title = obj.optString("title", "Pull Request"),
                    state = obj.optString("state", "open"),
                    headRef = obj.optJSONObject("head")?.optString("ref").orEmpty(),
                    baseRef = obj.optJSONObject("base")?.optString("ref").orEmpty(),
                    author = obj.optJSONObject("user")?.optString("login").orEmpty(),
                    htmlUrl = obj.optString("html_url"),
                    updatedAt = obj.optString("updated_at").take(10)
                )
            }
        }
    }

    suspend fun createPullRequest(
        owner: String,
        repo: String,
        title: String,
        bodyText: String,
        headBranch: String,
        baseBranch: String,
        token: String
    ): GitHubPullRequest = withContext(Dispatchers.IO) {
        if (token.isBlank()) {
            throw IllegalStateException("GitHub Personal Access Token required to create a Pull Request.")
        }
        val payload = JSONObject().apply {
            put("title", title.trim().ifBlank { "Changes from $headBranch" })
            put("body", bodyText.trim())
            put("head", headBranch.trim())
            put("base", baseBranch.trim().ifBlank { "main" })
        }.toString().toRequestBody("application/json".toMediaType())

        val req = Request.Builder()
            .url("https://api.github.com/repos/$owner/$repo/pulls")
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("User-Agent", "ZoodoAstraAI/1.0 Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .post(payload)
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException(parseGitHubError(resp.code, body))
            val obj = JSONObject(body)
            GitHubPullRequest(
                number = obj.optInt("number"),
                title = obj.optString("title"),
                state = obj.optString("state", "open"),
                headRef = obj.optJSONObject("head")?.optString("ref").orEmpty(),
                baseRef = obj.optJSONObject("base")?.optString("ref").orEmpty(),
                author = obj.optJSONObject("user")?.optString("login").orEmpty(),
                htmlUrl = obj.optString("html_url"),
                updatedAt = obj.optString("updated_at").take(10)
            )
        }
    }

    suspend fun listWorkflowsAndRuns(
        owner: String,
        repo: String,
        token: String = ""
    ): Pair<List<GitHubWorkflowInfo>, List<GitHubWorkflowRun>> = withContext(Dispatchers.IO) {
        val workflowsUrl = "https://api.github.com/repos/$owner/$repo/actions/workflows?per_page=15"
        val workflows = runCatching {
            client.newCall(buildApiRequest(workflowsUrl, token)).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("workflows") ?: JSONArray()
                (0 until arr.length()).mapNotNull { idx ->
                    val w = arr.optJSONObject(idx) ?: return@mapNotNull null
                    GitHubWorkflowInfo(
                        id = w.optLong("id"),
                        name = w.optString("name", "Workflow"),
                        path = w.optString("path"),
                        state = w.optString("state", "active"),
                        htmlUrl = w.optString("html_url", "https://github.com/$owner/$repo/actions")
                    )
                }
            }
        }.getOrDefault(emptyList())

        val runsUrl = "https://api.github.com/repos/$owner/$repo/actions/runs?per_page=15"
        val runs = client.newCall(buildApiRequest(runsUrl, token)).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException(parseGitHubError(resp.code, body))
            val arr = JSONObject(body).optJSONArray("workflow_runs") ?: JSONArray()
            (0 until arr.length()).mapNotNull { idx ->
                val r = arr.optJSONObject(idx) ?: return@mapNotNull null
                GitHubWorkflowRun(
                    id = r.optLong("id"),
                    name = r.optString("name", "Run"),
                    status = r.optString("status", "unknown"),
                    conclusion = r.optString("conclusion").takeIf { it != "null" && it.isNotBlank() } ?: "pending",
                    branch = r.optString("head_branch"),
                    event = r.optString("event"),
                    runNumber = r.optInt("run_number"),
                    htmlUrl = r.optString("html_url", "https://github.com/$owner/$repo/actions"),
                    createdAt = r.optString("created_at").take(10)
                )
            }
        }
        workflows to runs
    }

    suspend fun triggerWorkflowDispatch(
        owner: String,
        repo: String,
        workflowId: Long,
        ref: String,
        token: String
    ): Unit = withContext(Dispatchers.IO) {
        if (token.isBlank()) {
            throw IllegalStateException("GitHub Personal Access Token (workflow scope) required to trigger GitHub Actions.")
        }
        val payload = JSONObject()
            .put("ref", ref.trim().ifBlank { "main" })
            .toString()
            .toRequestBody("application/json".toMediaType())

        val req = Request.Builder()
            .url("https://api.github.com/repos/$owner/$repo/actions/workflows/$workflowId/dispatches")
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("User-Agent", "ZoodoAstraAI/1.0 Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .post(payload)
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException(parseGitHubError(resp.code, body))
        }
    }

    suspend fun manageWorkflowRun(
        owner: String,
        repo: String,
        runId: Long,
        cancelInsteadOfRerun: Boolean,
        token: String
    ): Unit = withContext(Dispatchers.IO) {
        if (token.isBlank()) {
            throw IllegalStateException("GitHub Personal Access Token required to manage workflow runs.")
        }
        val actionSuffix = if (cancelInsteadOfRerun) "cancel" else "rerun"
        val req = Request.Builder()
            .url("https://api.github.com/repos/$owner/$repo/actions/runs/$runId/$actionSuffix")
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("User-Agent", "ZoodoAstraAI/1.0 Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .post("".toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException(parseGitHubError(resp.code, body))
        }
    }

    private fun shouldIncludeRepoEntry(
        path: String,
        sizeBytes: Long,
        customExtensions: Set<String>
    ): Boolean {
        if (path.isBlank()) return false
        if (sizeBytes > 160_000L) return false
        val lower = path.lowercase()
        val ignoredSegments = listOf(".git/", "node_modules/", ".gradle/", "build/", "dist/", ".idea/", "__pycache__/")
        if (ignoredSegments.any { lower.contains(it) }) return false

        val ext = lower.substringAfterLast('.', "")
        if (customExtensions.isNotEmpty()) {
            return ext in customExtensions
        }
        val fileName = lower.substringAfterLast('/')
        return ext in DEFAULT_TEXT_EXTENSIONS || fileName in IMPORTANT_ROOT_FILES
    }

    private fun isMostlyUtf8Text(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        val sampleSize = minOf(bytes.size, 1024)
        var controlCount = 0
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 9 || (b in 14..31)) controlCount++
        }
        return controlCount <= sampleSize / 20
    }

    private fun parseRepoJson(obj: JSONObject?): GitHubRepoSummary? {
        obj ?: return null
        val ownerObj = obj.optJSONObject("owner")
        val owner = ownerObj?.optString("login").orEmpty()
        val name = obj.optString("name", "")
        if (owner.isBlank() || name.isBlank()) return null
        return GitHubRepoSummary(
            owner = owner,
            name = name,
            fullName = obj.optString("full_name", "$owner/$name"),
            description = obj.optString("description").takeIf { it != "null" }.orEmpty(),
            stars = obj.optInt("stargazers_count", 0),
            language = obj.optString("language").takeIf { it != "null" && it.isNotBlank() } ?: "Text",
            defaultBranch = obj.optString("default_branch", "main").ifBlank { "main" },
            htmlUrl = obj.optString("html_url", "https://github.com/$owner/$name")
        )
    }

    private fun parseGitHubError(code: Int, rawBody: String): String {
        val apiMessage = runCatching { JSONObject(rawBody).optString("message") }.getOrNull().orEmpty()
        return when (code) {
            401 -> "GitHub token unauthorized (HTTP 401). Check or clear your PAT."
            403 -> if ("rate limit" in apiMessage.lowercase()) {
                "GitHub public API rate limit reached (HTTP 403). Add a free GitHub Personal Access Token or retry shortly."
            } else {
                "GitHub access forbidden (HTTP 403): ${apiMessage.ifBlank { "check permissions" }}"
            }
            404 -> "Repository, branch, or release not found on GitHub (HTTP 404)."
            else -> "GitHub HTTP $code: ${apiMessage.ifBlank { "Request failed" }}"
        }
    }

    companion object {
        private val DEFAULT_TEXT_EXTENSIONS = setOf(
            "kt", "kts", "java", "py", "ts", "tsx", "js", "jsx", "luau", "lua",
            "gd", "cs", "cpp", "c", "h", "rs", "go", "html", "css", "scss",
            "json", "yaml", "yml", "toml", "xml", "md", "txt", "obj", "mtl", "sh"
        )

        private val IMPORTANT_ROOT_FILES = setOf(
            "readme", "readme.md", "license", "dockerfile", "makefile", "package.json", "requirements.txt"
        )

        fun parseOwnerRepo(input: String): Pair<String, String>? {
            val trimmed = input.trim().removeSuffix("/")
            if (trimmed.isBlank()) return null

            val urlRegex = Regex(
                "(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:\\.git)?(?:/.*)?",
                RegexOption.IGNORE_CASE
            )
            urlRegex.matchEntire(trimmed)?.let { m ->
                val owner = m.groupValues[1]
                val repo = m.groupValues[2].removeSuffix(".git")
                if (owner.isNotBlank() && repo.isNotBlank()) return owner to repo
            }

            val slugRegex = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$")
            slugRegex.matchEntire(trimmed)?.let { m ->
                return m.groupValues[1] to m.groupValues[2].removeSuffix(".git")
            }
            return null
        }

        fun detectLanguage(fileName: String): String {
            return when (fileName.substringAfterLast('.', "").lowercase()) {
                "kt", "kts" -> "Kotlin"
                "java" -> "Java"
                "py" -> "Python"
                "ts", "tsx" -> "TypeScript"
                "js", "jsx" -> "JavaScript"
                "luau", "lua" -> "Luau"
                "cs" -> "C#"
                "gd" -> "GDScript"
                "html" -> "HTML"
                "css", "scss" -> "CSS"
                "json" -> "JSON"
                "xml" -> "XML"
                "md" -> "Markdown"
                "obj", "mtl" -> "3D OBJ"
                else -> "PlainText"
            }
        }

        fun saveFileToUri(context: Context, localPath: String, targetUri: Uri): Boolean {
            val src = File(localPath)
            if (!src.exists()) return false
            return runCatching {
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    FileInputStream(src).use { input -> input.copyTo(out) }
                } ?: return false
                true
            }.getOrDefault(false)
        }

        fun shareLocalFile(context: Context, localPath: String): Boolean {
            val file = File(localPath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = when {
                file.name.endsWith(".zip", ignoreCase = true) -> "application/zip"
                file.name.endsWith(".obj", ignoreCase = true) -> "application/octet-stream"
                else -> "*/*"
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Share ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(chooser)
                true
            }.getOrDefault(false)
        }

        fun openExternalUrl(context: Context, url: String): Boolean {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
