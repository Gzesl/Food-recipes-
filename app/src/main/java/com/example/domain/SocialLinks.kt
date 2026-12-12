package com.example.domain

/**
 * Cleans up links shared from Instagram and TikTok: share text often carries trailing
 * punctuation, tracking parameters (igsh, utm_*, is_from_webapp...) and several URL shapes for
 * the same post. A canonical URL fetches more reliably and lets the same post be recognised
 * when it is imported twice.
 */
object SocialLinks {

    private val URL_REGEX = Regex("https?://[^\\s<>\"'()\\[\\]{}]+", RegexOption.IGNORE_CASE)
    private val TRAILING = charArrayOf('.', ',', '،', '!', '?', '؟', ':', ';', '…', '»', '"', '\'')

    private val INSTAGRAM_POST = Regex(
        "(?:instagram\\.com|instagr\\.am)/(?:[A-Za-z0-9_.]+/)?(reels?|p|tv)/([A-Za-z0-9_-]+)",
        RegexOption.IGNORE_CASE
    )
    private val TIKTOK_VIDEO = Regex(
        "tiktok\\.com/@([A-Za-z0-9_.-]+)/(video|photo)/(\\d+)",
        RegexOption.IGNORE_CASE
    )
    private val TIKTOK_MOBILE = Regex("m\\.tiktok\\.com/v/(\\d+)", RegexOption.IGNORE_CASE)
    private val TIKTOK_SHORT = Regex(
        "^https?://(?:vm|vt)\\.tiktok\\.com/|^https?://(?:www\\.)?tiktok\\.com/t/",
        RegexOption.IGNORE_CASE
    )

    private val YOUTUBE_ID = Regex(
        "(?:youtube\\.com/(?:watch\\?(?:[^#\\s]*&)?v=|shorts/|live/|embed/|v/)|youtu\\.be/|youtube-nocookie\\.com/embed/)([A-Za-z0-9_-]{11})",
        RegexOption.IGNORE_CASE
    )

    fun isYouTube(url: String): Boolean {
        val l = url.lowercase()
        return "youtube.com" in l || "youtu.be" in l || "youtube-nocookie.com" in l
    }

    /** The 11-character YouTube video id from any link shape (watch, youtu.be, shorts, live, embed), or null. */
    fun youtubeVideoId(url: String): String? = YOUTUBE_ID.find(url)?.groupValues?.get(1)

    /** The first link in shared text, without punctuation that stuck to its end. */
    fun firstUrl(text: String): String? =
        URL_REGEX.find(text)?.value?.trimEnd(*TRAILING)?.takeIf { it.length > 10 }

    fun isInstagram(url: String): Boolean {
        val l = url.lowercase()
        return "instagram.com" in l || "instagr.am" in l
    }

    fun isTikTok(url: String): Boolean = "tiktok.com" in url.lowercase()

    /** A vm./vt.tiktok.com or tiktok.com/t/ link that only redirects to the real video. */
    fun isTikTokShortLink(url: String): Boolean = TIKTOK_SHORT.containsMatchIn(url)

    /** Instagram post code ("C1a2B3..."), or null. */
    fun instagramCode(url: String): String? = INSTAGRAM_POST.find(url)?.groupValues?.get(2)

    /** TikTok video id, or null. */
    fun tiktokVideoId(url: String): String? =
        TIKTOK_VIDEO.find(url)?.groupValues?.get(3) ?: TIKTOK_MOBILE.find(url)?.groupValues?.get(1)

    /** The canonical form of a YouTube, Instagram or TikTok link; other links are only trimmed. */
    fun normalize(url: String): String {
        val trimmed = url.trim().trimEnd(*TRAILING)
        // Every YouTube shape becomes the plain watch link, which Gemini can open directly.
        youtubeVideoId(trimmed)?.let { return "https://www.youtube.com/watch?v=$it" }
        INSTAGRAM_POST.find(trimmed)?.let { m ->
            val kind = if (m.groupValues[1].equals("p", ignoreCase = true)) "p" else "reel"
            return "https://www.instagram.com/$kind/${m.groupValues[2]}/"
        }
        TIKTOK_VIDEO.find(trimmed)?.let { m ->
            return "https://www.tiktok.com/@${m.groupValues[1]}/${m.groupValues[2].lowercase()}/${m.groupValues[3]}"
        }
        if (isTikTok(trimmed) || isInstagram(trimmed)) {
            // Short links and profile pages: tracking parameters are all the query holds.
            return trimmed.substringBefore('?').substringBefore('#')
        }
        return trimmed
    }

    /** The Instagram page that shows the post's caption to visitors who are not signed in. */
    fun instagramEmbedUrl(url: String): String? {
        val m = INSTAGRAM_POST.find(url) ?: return null
        val kind = if (m.groupValues[1].equals("p", ignoreCase = true)) "p" else "reel"
        return "https://www.instagram.com/$kind/${m.groupValues[2]}/embed/captioned/"
    }

    /**
     * Instagram's preview text reads `123 likes, 4 comments - user on March 3, 2024: "caption"`.
     * Returns just the caption when it has that shape.
     */
    fun instagramCaptionFromPreview(description: String): String {
        val text = description.trim()
        val start = text.indexOf(": \"").takeIf { it >= 0 } ?: text.indexOf(": “").takeIf { it >= 0 }
        if (start == null || start > 200) return text
        return text.substring(start + 3).trimEnd('"', '”', '.', ' ').trim()
    }

    private val GENERIC_TEXT = listOf(
        "instagram", "login • instagram", "log in • instagram", "instagram photos and videos",
        "tiktok", "tiktok - make your day", "make your day", "watch more trending videos",
        "تيك توك", "إنستغرام", "انستقرام"
    )

    /** Page text that only names the site, which happens when the site blocks the request. */
    fun isGenericText(text: String): Boolean {
        val t = text.trim().lowercase().trim('.', ' ', '|', '-')
        if (t.length < 3) return true
        return GENERIC_TEXT.any { t == it } ||
            (t.contains("instagram") && t.length < 40 && !t.contains(':')) ||
            (t.contains("tiktok") && t.length < 30)
    }
}
