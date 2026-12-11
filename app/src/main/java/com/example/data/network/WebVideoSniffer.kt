package com.example.data.network

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.domain.VideoLinkParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Opens the post in a hidden browser and notes the address its player loads the video from,
 * for sites that only give the video to a real browser. Nothing is shown to the user.
 */
class WebVideoSniffer(private val context: Context) {

    suspend fun find(pageUrl: String, timeoutMs: Long = 25_000): VideoSource? =
        withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) { sniff(pageUrl) }
        }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun sniff(pageUrl: String): VideoSource? = suspendCancellableCoroutine { cont ->
        val handler = Handler(Looper.getMainLooper())
        val web = WebView(context.applicationContext)
        var done = false

        fun finish(source: VideoSource?) {
            if (done) return
            done = true
            handler.removeCallbacksAndMessages(null)
            handler.post {
                try {
                    web.stopLoading()
                    web.destroy()
                } catch (_: Exception) {
                }
            }
            if (cont.isActive) cont.resume(source)
        }

        fun sourceFor(videoUrl: String, requestHeaders: Map<String, String> = emptyMap()): VideoSource {
            val url = VideoLinkParser.withoutByteRange(videoUrl)
            val headers = mutableMapOf(
                // Called off the main thread too, where the WebView itself can't be touched.
                "User-Agent" to LinkVideoDownloader.MOBILE_UA,
                "Referer" to pageUrl
            )
            requestHeaders["Referer"]?.let { headers["Referer"] = it }
            val cookieManager = CookieManager.getInstance()
            (cookieManager.getCookie(url) ?: cookieManager.getCookie(pageUrl))?.let { headers["Cookie"] = it }
            return VideoSource(url, headers)
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(web, true)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadsImagesAutomatically = false
            userAgentString = LinkVideoDownloader.MOBILE_UA
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url.toString()
                if (!done && VideoLinkParser.looksLikeVideoRequest(url)) {
                    val source = sourceFor(url, request.requestHeaders.orEmpty())
                    handler.post { finish(source) }
                }
                return null
            }

            override fun onPageFinished(view: WebView, url: String) {
                pollPlayer(view, handler, 0) { src -> handler.post { finish(sourceFor(src)) } }
            }
        }
        cont.invokeOnCancellation { handler.post { finish(null) } }
        web.loadUrl(pageUrl)
    }

    /** Starts the page's player muted and reads its address, a few times while the page loads. */
    private fun pollPlayer(web: WebView, handler: Handler, attempt: Int, onFound: (String) -> Unit) {
        if (attempt >= 12) return
        try {
            web.evaluateJavascript(PLAYER_JS) { result ->
                val src = result.orEmpty().trim('"')
                if (src.startsWith("http") && VideoLinkParser.looksLikeVideoRequest(src, "video/")) {
                    onFound(src)
                } else {
                    handler.postDelayed({ pollPlayer(web, handler, attempt + 1, onFound) }, 1500)
                }
            }
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val PLAYER_JS = """(function(){
            var v = document.querySelector('video');
            if (!v) return '';
            try { v.muted = true; var p = v.play(); if (p && p.catch) p.catch(function(){}); } catch (e) {}
            var s = v.currentSrc || v.src || '';
            if (!s) { var t = v.querySelector('source'); if (t) s = t.src || ''; }
            return s;
        })()"""
    }
}
