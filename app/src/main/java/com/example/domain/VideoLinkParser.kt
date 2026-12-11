package com.example.domain

/**
 * Finds direct video addresses in the pages and data that Instagram, TikTok, Telegram and
 * ordinary sites return for a post, so the clip can be downloaded without the user saving it.
 */
object VideoLinkParser {

    private val INSTAGRAM_KEYS = listOf("video_url", "contentUrl")
    private val TIKTOK_KEYS = listOf("playAddr", "downloadAddr", "PlayAddr", "play_addr")
    private val META_KEYS = listOf(
        "og:video:secure_url", "og:video:url", "og:video", "twitter:player:stream"
    )

    /** Instagram embed page, post page or post data. */
    fun instagramVideoUrls(html: String): List<String> = clean(
        INSTAGRAM_KEYS.flatMap { jsonValues(html, it) } +
            videoVersions(html) +
            metaVideos(html)
    )

    /** TikTok video page data. */
    fun tiktokVideoUrls(html: String): List<String> = clean(
        TIKTOK_KEYS.flatMap { jsonValues(html, it) } +
            urlLists(html) +
            metaVideos(html)
    )

    /** Any page: video meta tags, <video>/<source> elements, then quoted .mp4 addresses. */
    fun genericVideoUrls(html: String): List<String> = clean(
        metaVideos(html) +
            tagSources(html) +
            jsonValues(html, "contentUrl") +
            quotedMp4(html)
    )

    /** Keys under which extractor services (cobalt, yt-dlp front ends and the like) return the video. */
    private val EXTRACTOR_KEYS = listOf(
        "url", "download_url", "downloadUrl", "video_url", "videoUrl", "video", "play", "hdplay",
        "nwm_video_url", "nwm_video_url_HQ", "playAddr", "src", "link"
    )

    /** Video addresses in an extractor service's JSON answer, best first. Empty when it reports an error. */
    fun extractorResponseUrls(json: String): List<String> {
        if (Regex(""""status"\s*:\s*"error"""").containsMatchIn(json)) return emptyList()
        val all = EXTRACTOR_KEYS.flatMap { jsonValues(json, it) }
        // A picker lists photos and videos; prefer the videos.
        val pickedVideos = Regex("""\{[^{}]*"type"\s*:\s*"video"[^{}]*}""").findAll(json)
            .flatMap { jsonValues(it.value, "url") }.toList()
        return clean(pickedVideos + all).filterNot { isImage(it) }
    }

    /** The extractor address with the post's link put in place of {url}, or null for a cobalt-style server. */
    fun extractorTemplateUrl(endpoint: String, encodedLink: String): String? =
        if ("{url}" in endpoint) endpoint.replace("{url}", encodedLink) else null

    /** Instagram's share links (instagram.com/share/...) only redirect to the real post. */
    fun needsRedirect(url: String): Boolean {
        val lower = url.lowercase()
        return ("instagram.com/share/" in lower) ||
            Regex("""https?://(vm|vt)\.tiktok\.com/""").containsMatchIn(lower) ||
            "tiktok.com/t/" in lower
    }

    private fun isImage(url: String): Boolean {
        val path = url.lowercase().substringBefore('?')
        return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png") || path.endsWith(".webp")
    }

    /** Telegram public posts show their video on the embed version of the page. */
    fun telegramEmbedUrl(url: String): String? {
        val m = Regex("""https?://(?:www\.)?t\.me/(s/)?([A-Za-z0-9_]{4,})/(\d+)""").find(url) ?: return null
        return "https://t.me/${m.groupValues[2]}/${m.groupValues[3]}?embed=1&mode=tme"
    }

    /** Whether a request seen while a page plays is the video file itself. */
    fun looksLikeVideoRequest(url: String, mimeType: String = ""): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http")) return false
        if (isStream(lower)) return false
        if (mimeType.startsWith("video/")) return true
        val path = lower.substringBefore('?')
        return path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".webm") ||
            "mime_type=video" in lower || "/video/tos/" in lower
    }

    /**
     * Instagram's player asks for the video in byte ranges; without those parameters the same
     * address returns the whole file.
     */
    fun withoutByteRange(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val kept = url.substring(q + 1).split('&')
            .filter { p -> val k = p.substringBefore('='); k != "bytestart" && k != "byteend" }
        return if (kept.isEmpty()) url.substring(0, q) else url.substring(0, q) + "?" + kept.joinToString("&")
    }

    /** Turns a JSON or HTML-escaped address back into a normal one. */
    fun unescapeUrl(raw: String): String {
        var s = raw
        // Pages sometimes escape twice (JSON inside a JavaScript string).
        repeat(3) {
            s = s.replace(Regex("""\\+u([0-9a-fA-F]{4})""")) { it.groupValues[1].toInt(16).toChar().toString() }
            s = s.replace(Regex("""\\+/"""), "/")
        }
        s = s.replace("&amp;", "&").replace("&#038;", "&").replace("&#38;", "&")
        return s.replace("\\", "").trim()
    }

    // ---- Helpers ----

    private fun isStream(lower: String): Boolean {
        val path = lower.substringBefore('?')
        return path.endsWith(".m3u8") || path.endsWith(".mpd") || lower.startsWith("blob:")
    }

    private fun clean(urls: List<String>): List<String> =
        urls.map { unescapeUrl(it) }
            .filter { it.startsWith("https://") || it.startsWith("http://") }
            .filterNot { isStream(it.lowercase()) }
            .map { withoutByteRange(it) }
            .distinct()

    /** Values of "key":"…" in page data, escaped once or twice. */
    private fun jsonValues(text: String, key: String): List<String> =
        Regex("""\\*"${Regex.escape(key)}\\*"\s*:\s*\\*"(https?:(?:\\\\|\\"|[^"])+?)\\*"""")
            .findAll(text).map { it.groupValues[1] }.toList()

    /** Instagram's "video_versions":[{"url":"…"}]. */
    private fun videoVersions(text: String): List<String> {
        val block = Regex("""\\*"video_versions\\*"\s*:\s*\[(.{0,4000}?)]""", RegexOption.DOT_MATCHES_ALL)
            .find(text)?.groupValues?.get(1) ?: return emptyList()
        return jsonValues(block, "url")
    }

    /** TikTok's "UrlList":["…", …] for each quality. */
    private fun urlLists(text: String): List<String> =
        Regex("""\\*"(?:UrlList|url_list)\\*"\s*:\s*\[\s*\\*"(https?:(?:\\\\|\\"|[^"])+?)\\*"""")
            .findAll(text).map { it.groupValues[1] }
            .filter { "video" in it || "mime_type" in it }
            .toList()

    private fun metaVideos(html: String): List<String> = META_KEYS.flatMap { key ->
        val k = Regex.escape(key)
        listOf(
            Regex("""<meta[^>]+(?:property|name)=["']$k["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$k["']""", RegexOption.IGNORE_CASE)
        ).flatMap { r -> r.findAll(html).map { it.groupValues[1] } }
    }

    private fun tagSources(html: String): List<String> =
        Regex("""<(?:video|source)\b[^>]*?\ssrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.groupValues[1] }.toList()

    private fun quotedMp4(text: String): List<String> =
        Regex("""["'](https?:[^"'\s<>]+?\.mp4(?:\?[^"'\s<>]*)?)["']""", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.groupValues[1] }.toList()
}
