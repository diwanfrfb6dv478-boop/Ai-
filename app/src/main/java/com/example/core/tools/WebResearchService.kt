package com.example.core.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class FetchedWebSource(
    val url: String,
    val title: String,
    val publishedDate: String?,
    val extractedText: String,
    val discoveredLinks: List<String>
)

class WebResearchService {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun searchWebUrls(query: String, maxResults: Int = 4): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val searchUrl = "https://html.duckduckgo.com/html/?q=$encoded"
            val request = Request.Builder()
                .url(searchUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) ZoodoAstraAI/1.0")
                .get()
                .build()

            val html = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Web search HTTP ${response.code}: ${response.message}")
                }
                response.body?.string().orEmpty()
            }

            val anchorRegex = Regex(
                """<a[^>]+class="[^"]*result__a[^"]*"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
            )
            val results = mutableListOf<Pair<String, String>>()
            for (match in anchorRegex.findAll(html)) {
                val rawHref = match.groupValues[1]
                val title = stripHtml(match.groupValues[2]).trim()
                val resolvedUrl = resolveDuckDuckGoRedirect(rawHref)
                if (resolvedUrl.startsWith("http") && title.isNotBlank()) {
                    results.add(title to resolvedUrl)
                }
                if (results.size >= maxResults) break
            }
            results
        }

    suspend fun fetchPage(url: String): FetchedWebSource = withContext(Dispatchers.IO) {
        val normalizedUrl = if (url.startsWith("http://") || url.startsWith("https://")) {
            url.trim()
        } else {
            "https://${url.trim()}"
        }

        val request = Request.Builder()
            .url(normalizedUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) ZoodoAstraAI/1.0")
            .get()
            .build()

        val html = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Failed to fetch $normalizedUrl (HTTP ${response.code})")
            }
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            val body = response.body?.string().orEmpty()
            if ("text/plain" in contentType || "application/json" in contentType) {
                return@withContext FetchedWebSource(
                    url = normalizedUrl,
                    title = normalizedUrl,
                    publishedDate = response.header("Last-Modified"),
                    extractedText = body.take(8000),
                    discoveredLinks = emptyList()
                )
            }
            body
        }

        val title = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.let(::stripHtml)?.trim()
            ?.ifBlank { normalizedUrl } ?: normalizedUrl

        val dateMeta = Regex(
            """<meta[^>]+(?:name|property)=["'](?:article:published_time|date|pubdate|DC\.date\.issued)["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.get(1)?.take(40)

        val cleanedHtml = html
            .replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<noscript[^>]*>.*?</noscript>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")

        val plainText = stripHtml(cleanedHtml)
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(8000)

        val links = Regex("""href=["'](https?://[^"'\s]+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .take(10)
            .toList()

        FetchedWebSource(
            url = normalizedUrl,
            title = title,
            publishedDate = dateMeta,
            extractedText = plainText,
            discoveredLinks = links
        )
    }

    private fun resolveDuckDuckGoRedirect(rawHref: String): String {
        val uddgMatch = Regex("""[?&]uddg=([^&]+)""").find(rawHref)
        return if (uddgMatch != null) {
            URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8")
        } else if (rawHref.startsWith("//")) {
            "https:$rawHref"
        } else {
            rawHref
        }
    }

    private fun stripHtml(input: String): String =
        input.replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
}
