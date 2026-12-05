package com.example.data.network

import android.text.Html
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class FetchedLinkContext(
    val url: String,
    val platform: String,
    val title: String = "",
    val description: String = "",
    val captionsText: String = "",
    val thumbnailAttachment: com.example.data.media.MediaAttachment? = null,
    /** Cover image of the video/post, used as the dish photo. */
    val thumbnailUrl: String = ""
) {
    fun toPromptSummary(): String = buildString {
        if (url.isNotBlank()) appendLine("الرابط: $url")
        appendLine("المنصة: $platform")
        if (title.isNotBlank()) appendLine("عنوان الفيديو/المنشور: $title")
        if (description.isNotBlank()) appendLine("الوصف والتعليقات المرفقة:\n$description")
        if (captionsText.isNotBlank()) appendLine("الترجمة / النصوص المستخرجة من الفيديو:\n$captionsText")
    }
}

class LinkMetadataFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {

    fun detectPlatform(textOrUrl: String): String {
        val lower = textOrUrl.lowercase()
        return when {
            "tiktok.com" in lower -> "TikTok"
            "instagram.com" in lower || "instagr.am" in lower -> "Instagram"
            "youtube.com" in lower || "youtu.be" in lower -> "YouTube"
            "t.me/" in lower || "telegram" in lower -> "Telegram"
            "http://" in lower || "https://" in lower -> "رابط ويب"
            else -> "نص مباشر"
        }
    }

    fun extractFirstUrl(text: String): String? {
        val regex = Regex("https?://[^\\s<>\"'\\)]+")
        return regex.find(text)?.value
    }

    suspend fun fetchContext(url: String, includeThumbnail: Boolean = true): FetchedLinkContext =
        withContext(Dispatchers.IO) {
            val platform = detectPlatform(url)
            var title = ""
            var description = ""
            var captionsText = ""
            var thumbnailUrl = ""

            // 1. Try oEmbed for YouTube / TikTok
            try {
                val encoded = URLEncoder.encode(url, "UTF-8")
                when (platform) {
                    "YouTube" -> {
                        fetchJson("https://www.youtube.com/oembed?url=$encoded&format=json")?.let { json ->
                            title = json.optString("title", "")
                            val author = json.optString("author_name", "")
                            if (author.isNotBlank()) description = "القناة: $author"
                            thumbnailUrl = json.optString("thumbnail_url", "")
                        }
                    }
                    "TikTok" -> {
                        fetchJson("https://www.tiktok.com/oembed?url=$encoded")?.let { json ->
                            title = json.optString("title", "")
                            val author = json.optString("author_name", "")
                            if (author.isNotBlank() && title.isNotBlank()) {
                                description = "الحساب: $author\n$title"
                            }
                            thumbnailUrl = json.optString("thumbnail_url", "")
                        }
                    }
                }
            } catch (_: Exception) {
            }

            // 2. Fetch HTML page metadata, descriptions, JSON-LD Recipe, and YouTube captionTracks
            try {
                val html = fetchHtml(url)
                if (html.isNotBlank()) {
                    val ogTitle = extractMetaContent(html, "og:title")
                        .ifBlank { extractMetaContent(html, "twitter:title") }
                        .ifBlank { extractTagText(html, "title") }
                    if (ogTitle.isNotBlank() && title.isBlank()) title = ogTitle

                    val ogDesc = extractMetaContent(html, "og:description")
                        .ifBlank { extractMetaContent(html, "description") }
                    if (ogDesc.isNotBlank()) {
                        description = if (description.isBlank()) ogDesc else "$description\n$ogDesc"
                    }

                    if (thumbnailUrl.isBlank()) {
                        thumbnailUrl = extractMetaContent(html, "og:image")
                    }

                    if (platform == "YouTube") {
                        val ytDesc = extractYouTubeShortDescription(html)
                        if (ytDesc.isNotBlank() && ytDesc !in description) {
                            description = if (description.isBlank()) ytDesc else "$description\n$ytDesc"
                        }
                        val captionUrl = extractYouTubeCaptionUrl(html)
                        if (captionUrl.isNotBlank()) {
                            captionsText = fetchYouTubeCaptions(captionUrl)
                        }
                    }

                    val jsonLdRecipe = extractJsonLdRecipe(html)
                    if (jsonLdRecipe.isNotBlank()) {
                        description = if (description.isBlank()) jsonLdRecipe else "$description\n$jsonLdRecipe"
                    }
                }
            } catch (_: Exception) {
            }

            // 3. Optionally fetch thumbnail image so Gemini can read on-cover text
            val thumbAttachment = if (includeThumbnail && thumbnailUrl.startsWith("http")) {
                fetchThumbnailAsAttachment(thumbnailUrl)
            } else null

            FetchedLinkContext(
                url = url,
                platform = platform,
                title = title.take(300),
                description = description.take(4000),
                captionsText = captionsText.take(4000),
                thumbnailAttachment = thumbAttachment,
                thumbnailUrl = thumbnailUrl.takeIf { it.startsWith("http") }.orEmpty()
            )
        }

    private fun fetchJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) AppleWebKit/537.36")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            return JSONObject(body)
        }
    }

    private fun fetchHtml(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept-Language", "ar,en;q=0.9,ja;q=0.8,ko;q=0.8")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return ""
            val contentType = resp.header("Content-Type").orEmpty()
            if ("text/html" !in contentType && "application/xhtml" !in contentType && contentType.isNotBlank()) {
                return ""
            }
            return resp.body?.string()?.take(350_000) ?: ""
        }
    }

    private fun fetchThumbnailAsAttachment(imageUrl: String): com.example.data.media.MediaAttachment? {
        return try {
            val req = Request.Builder()
                .url(imageUrl)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.size > 4_000_000) return null
                com.example.data.media.MediaAttachment(
                    mimeType = "image/jpeg",
                    base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                    label = "صورة الفيديو المصغرة"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractMetaContent(html: String, propertyOrName: String): String {
        val escaped = Regex.escape(propertyOrName)
        val p1 = Regex(
            """<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']*)["']""",
            RegexOption.IGNORE_CASE
        )
        val p2 = Regex(
            """<meta[^>]+content=["']([^"']*)["'][^>]+(?:property|name)=["']$escaped["']""",
            RegexOption.IGNORE_CASE
        )
        val match = p1.find(html)?.groupValues?.getOrNull(1)
            ?: p2.find(html)?.groupValues?.getOrNull(1)
            ?: return ""
        return unescapeHtml(match).trim()
    }

    private fun extractTagText(html: String, tag: String): String {
        val m = Regex("""<$tag[^>]*>(.*?)</$tag>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html) ?: return ""
        return unescapeHtml(m.groupValues[1]).trim()
    }

    private fun extractYouTubeShortDescription(html: String): String {
        val m = Regex(""""shortDescription"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .find(html) ?: return ""
        return unescapeJsonString(m.groupValues[1])
    }

    private fun extractYouTubeCaptionUrl(html: String): String {
        val m = Regex(""""captionTracks"\s*:\s*\[\s*\{[^}]*"baseUrl"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .find(html) ?: return ""
        return unescapeJsonString(m.groupValues[1])
    }

    private fun fetchYouTubeCaptions(captionBaseUrl: String): String {
        return try {
            val req = Request.Builder().url(captionBaseUrl).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val xml = resp.body?.string() ?: return ""
                val texts = Regex("""<text[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL)
                    .findAll(xml)
                    .map { unescapeHtml(it.groupValues[1]).replace("\n", " ").trim() }
                    .filter { it.isNotBlank() }
                    .toList()
                texts.joinToString(" ")
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractJsonLdRecipe(html: String): String {
        val scripts = Regex(
            """<script[^>]+type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(html)
        for (match in scripts) {
            val raw = match.groupValues[1].trim()
            if ("Recipe" in raw) {
                return raw.take(3000)
            }
        }
        return ""
    }

    private fun unescapeJsonString(raw: String): String {
        return try {
            JSONArray("[\"$raw\"]").getString(0)
        } catch (_: Exception) {
            raw.replace("\\n", "\n").replace("\\\"", "\"")
        }
    }

    private fun unescapeHtml(raw: String): String {
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
    }
}
