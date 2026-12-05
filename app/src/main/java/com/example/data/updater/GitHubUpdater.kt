package com.example.data.updater

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val changelog: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long = 0L
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val currentVersion: String, val release: ReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Checks the public GitHub Releases API of this app's repository. No token is used:
 * the repository is public and the unauthenticated rate limit is more than enough
 * for a manual button plus a check every 12 hours.
 */
object GitHubUpdater {

    val OWNER: String = BuildConfig.UPDATE_REPO_OWNER
    val REPO: String = BuildConfig.UPDATE_REPO_NAME
    private const val PREFERRED_ASSET = "app-debug.apk"

    val latestReleaseApiUrl: String
        get() = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"

    internal val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun checkLatestRelease(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(latestReleaseApiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "WasfatiHalal-Android/${BuildConfig.VERSION_NAME}")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> return@withContext UpdateCheckResult.Error(
                        "لا توجد إصدارات منشورة بعد."
                    )
                    response.code == 403 || response.code == 429 -> return@withContext UpdateCheckResult.Error(
                        "تم تجاوز حد الطلبات المؤقت لـ GitHub. حاول مرة أخرى بعد قليل."
                    )
                    !response.isSuccessful -> return@withContext UpdateCheckResult.Error(
                        "تعذر الاتصال بخادم التحديثات (رمز ${response.code})."
                    )
                }

                val release = parseRelease(response.body?.string().orEmpty())
                val current = BuildConfig.VERSION_NAME
                if (release.tagName.isNotBlank() && isNewerVersion(release.tagName, current)) {
                    UpdateCheckResult.UpdateAvailable(current, release)
                } else {
                    UpdateCheckResult.UpToDate(current)
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("تعذر التحقق من التحديثات. تأكد من اتصالك بالإنترنت.")
        }
    }

    internal fun parseRelease(body: String): ReleaseInfo {
        val json = JSONObject(body)
        val tagName = json.optString("tag_name", "").trim()
        var apkUrl: String? = null
        var apkSize = 0L
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            var fallbackUrl: String? = null
            var fallbackSize = 0L
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (url.isBlank() || !name.endsWith(".apk", ignoreCase = true)) continue
                if (name.equals(PREFERRED_ASSET, ignoreCase = true)) {
                    apkUrl = url
                    apkSize = asset.optLong("size", 0L)
                    break
                }
                if (fallbackUrl == null) {
                    fallbackUrl = url
                    fallbackSize = asset.optLong("size", 0L)
                }
            }
            if (apkUrl == null) {
                apkUrl = fallbackUrl
                apkSize = fallbackSize
            }
        }
        return ReleaseInfo(
            tagName = tagName,
            releaseName = json.optString("name", tagName).ifBlank { tagName },
            changelog = json.optString("body", "").trim(),
            htmlUrl = json.optString("html_url", ""),
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize
        )
    }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remote = parseVersionParts(remoteTag)
        val local = parseVersionParts(currentVersion)
        for (i in 0 until maxOf(remote.size, local.size)) {
            val r = remote.getOrElse(i) { 0 }
            val l = local.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> =
        Regex("\\d+").findAll(raw.trim().removePrefix("v").removePrefix("V"))
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
}
