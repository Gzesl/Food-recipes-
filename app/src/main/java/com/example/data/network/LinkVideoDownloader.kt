package com.example.data.network

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.SocialLinks
import com.example.domain.VideoLinkParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A direct address of the video and the headers the site expects with it. */
data class VideoSource(val url: String, val headers: Map<String, String> = emptyMap())

/** A downloaded clip, shared through the app's file provider so it reads like a picked video. */
data class DownloadedVideo(val file: File, val uri: Uri, val sizeBytes: Long)

/**
 * Downloads the video behind an Instagram, TikTok, Telegram or ordinary video link, so the
 * recipe can be read from it like a video the user picked from the gallery.
 */
class LinkVideoDownloader(private val context: Context) {

    /** Keeps the cookies a page sets; TikTok only serves the video to the visitor who opened the page. */
    private val cookies = object : CookieJar {
        private val store = mutableMapOf<String, MutableMap<String, Cookie>>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(store) {
            val forHost = store.getOrPut(siteOf(url.host)) { mutableMapOf() }
            cookies.forEach { forHost[it.name] = it }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(store) {
            store[siteOf(url.host)]?.values?.filter { it.matches(url) }.orEmpty()
        }
        private fun siteOf(host: String) = host.split('.').takeLast(2).joinToString(".")
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .cookieJar(cookies)
        .build()

    /** Extractor servers can take a while to fetch and repackage the video. */
    private val extractorClient = client.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()

    private val dir: File get() = File(context.cacheDir, DIR).apply { mkdirs() }

    /** Whether the app tries to fetch the video of this kind of link. */
    fun canTry(url: String): Boolean {
        val lower = url.lowercase()
        if ("youtube.com" in lower || "youtu.be" in lower) return false
        return lower.startsWith("http")
    }

    /** Follows share links (instagram.com/share/…, vm.tiktok.com/…) to the real post. */
    suspend fun followRedirects(url: String): String = withContext(Dispatchers.IO) {
        if (!VideoLinkParser.needsRedirect(url)) return@withContext url
        try {
            val req = Request.Builder().url(url).header("User-Agent", MOBILE_UA).build()
            client.newCall(req).execute().use { resp -> resp.request.url.toString() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            url
        }
    }

    /**
     * Asks the user's own extractor server for the video. A cobalt-compatible server gets the
     * link as JSON; an address with {url} in it is called with the link filled in and may
     * answer with the video itself or with JSON that points to it.
     */
    suspend fun resolveWithExtractor(endpoint: String, url: String): List<VideoSource> = withContext(Dispatchers.IO) {
        val base = endpoint.trim()
        if (!base.startsWith("http")) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val template = VideoLinkParser.extractorTemplateUrl(base, encoded)
            val request = if (template != null) {
                Request.Builder().url(template).header("User-Agent", MOBILE_UA)
                    .header("Accept", "application/json,video/*;q=0.9,*/*;q=0.8").build()
            } else {
                val body = JSONObject().put("url", url).put("videoQuality", "720").toString()
                Request.Builder().url(base)
                    .header("Accept", "application/json")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
            }
            extractorClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val type = resp.header("Content-Type").orEmpty().lowercase()
                // The service streamed the video straight back: download it from the same address.
                if (template != null && (type.startsWith("video/") || "octet-stream" in type)) {
                    return@withContext listOf(VideoSource(template))
                }
                val text = resp.body?.string()?.take(500_000).orEmpty()
                VideoLinkParser.extractorResponseUrls(text).map { VideoSource(it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Video addresses found in the pages the site serves without signing in. */
    suspend fun resolve(url: String): List<VideoSource> = withContext(Dispatchers.IO) {
        val found = mutableListOf<VideoSource>()
        val referer = mapOf("Referer" to url)
        fun tryPage(pageUrl: String, userAgent: String, parse: (String) -> List<String>, headers: Map<String, String> = referer) {
            if (found.isNotEmpty()) return
            try {
                found += parse(page(pageUrl, userAgent)).map { VideoSource(it, headers) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Blocked or changed: the next way is tried.
            }
        }
        when {
            SocialLinks.isInstagram(url) -> {
                val parse = VideoLinkParser::instagramVideoUrls
                SocialLinks.instagramEmbedUrl(url)?.let { embed ->
                    tryPage(embed, MOBILE_UA, parse)
                    tryPage(embed.replace("/captioned/", "/"), DESKTOP_UA, parse)
                }
                tryPage(url, CRAWLER_UA, parse)
                SocialLinks.instagramCode(url)?.let { code ->
                    tryPage("https://www.instagram.com/p/$code/?__a=1&__d=dis", MOBILE_UA, parse)
                }
            }
            SocialLinks.isTikTok(url) -> {
                val parse = VideoLinkParser::tiktokVideoUrls
                val headers = mapOf("Referer" to "https://www.tiktok.com/")
                tryPage(url, DESKTOP_UA, parse, headers)
                tryPage(url, MOBILE_UA, parse, headers)
                SocialLinks.tiktokVideoId(url)?.let { id ->
                    tryPage("https://www.tiktok.com/embed/v2/$id", DESKTOP_UA, parse, headers)
                    tryPage("https://m.tiktok.com/v/$id.html", MOBILE_UA, parse, headers)
                }
            }
            else -> tryPage(VideoLinkParser.telegramEmbedUrl(url) ?: url, MOBILE_UA, VideoLinkParser::genericVideoUrls)
        }
        found.distinctBy { it.url }
    }

    /**
     * Downloads the first source that turns out to be a real video file.
     * [onProgress] gets the fraction done, or null while the size is unknown.
     */
    suspend fun download(
        pageUrl: String,
        sources: List<VideoSource>,
        onProgress: (Float?) -> Unit = {}
    ): DownloadedVideo? = withContext(Dispatchers.IO) {
        for (source in sources.take(4)) {
            ensureActive()
            val result = try {
                downloadOne(pageUrl, source, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (result != null) return@withContext result
        }
        null
    }

    private suspend fun downloadOne(
        pageUrl: String,
        source: VideoSource,
        onProgress: (Float?) -> Unit
    ): DownloadedVideo? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(source.url)
            .header("User-Agent", source.headers["User-Agent"] ?: MOBILE_UA)
            .header("Accept", "video/*,*/*;q=0.8")
            .apply { source.headers.filterKeys { it != "User-Agent" }.forEach { (k, v) -> header(k, v) } }
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val body = resp.body ?: return@withContext null
            val type = resp.header("Content-Type").orEmpty().lowercase()
            if (type.startsWith("text/") || "json" in type || type.startsWith("image/")) return@withContext null
            val total = body.contentLength()
            if (total > MAX_BYTES) return@withContext null

            val target = File(dir, "clip_${hash(pageUrl)}.mp4")
            val partial = File(dir, target.name + ".part")
            var written = 0L
            var head = ByteArray(0)
            body.byteStream().use { input ->
                partial.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var lastReported = -1
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        if (head.size < 16) head += buf.copyOf(minOf(n, 16 - head.size))
                        out.write(buf, 0, n)
                        written += n
                        if (written > MAX_BYTES) {
                            partial.delete()
                            return@withContext null
                        }
                        if (total > 0) {
                            val pct = (written * 100 / total).toInt()
                            if (pct != lastReported) {
                                lastReported = pct
                                onProgress(written.toFloat() / total)
                            }
                        } else onProgress(null)
                    }
                }
            }
            if (written < MIN_BYTES || !isVideo(head)) {
                partial.delete()
                return@withContext null
            }
            target.delete()
            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
            DownloadedVideo(target, uri, written)
        }
    }

    /** Removes a downloaded clip once its copy is kept with the recipe. */
    fun delete(video: DownloadedVideo?) {
        video?.file?.delete()
    }

    /** A clip of this link still in the download cache (from an interrupted or earlier run). */
    fun cachedClipFor(pageUrl: String): DownloadedVideo? {
        if (pageUrl.isBlank()) return null
        val f = File(dir, "clip_${hash(pageUrl)}.mp4")
        if (!f.isFile || f.length() < 32 * 1024) return null
        return runCatching {
            DownloadedVideo(f, FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f), f.length())
        }.getOrNull()
    }

    /** Clears clips left behind by an interrupted extraction. */
    fun clearOld() {
        val cutoff = System.currentTimeMillis() - 6 * 60 * 60 * 1000L
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    private fun page(url: String, userAgent: String): String {
        val req = Request.Builder().url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ar,en;q=0.9")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return ""
            return resp.body?.string()?.take(2_500_000).orEmpty()
        }
    }

    /** MP4/MOV ("ftyp" box), WebM/Matroska, or MPEG-TS. */
    private fun isVideo(head: ByteArray): Boolean {
        if (head.size >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp") return true
        if (head.size >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
            head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
        ) return true
        return head.isNotEmpty() && head[0] == 0x47.toByte()
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    companion object {
        const val DIR = "link_videos"
        private const val MAX_BYTES = 200L * 1024 * 1024
        private const val MIN_BYTES = 50L * 1024
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val CRAWLER_UA = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
    }
}
