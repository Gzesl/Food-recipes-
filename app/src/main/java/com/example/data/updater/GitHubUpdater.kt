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
    val apkDownloadUrl: String?
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val currentVersion: String, val release: ReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object GitHubUpdater {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Token-free GitHub Releases check querying
     * https://api.github.com/repos/<OWNER>/<REPO>/releases/latest directly.
     */
    suspend fun checkLatestRelease(owner: String, repo: String): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            if (cleanOwner.isBlank() || cleanRepo.isBlank()) {
                return@withContext UpdateCheckResult.Error("يرجى تحديد اسم المالك والمستودع في الإعدادات.")
            }

            val url = "https://api.github.com/repos/$cleanOwner/$cleanRepo/releases/latest"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "WasfatiHalal-Android/${BuildConfig.VERSION_NAME}")
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    if (response.code == 404) {
                        return@withContext UpdateCheckResult.Error(
                            "لم يتم العثور على إصدارات منشورة في ($cleanOwner/$cleanRepo)."
                        )
                    }
                    if (!response.isSuccessful) {
                        return@withContext UpdateCheckResult.Error(
                            "تعذر الاتصال بـ GitHub (رمز ${response.code})."
                        )
                    }

                    val body = response.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val tagName = json.optString("tag_name", "").trim()
                    val releaseName = json.optString("name", tagName).ifBlank { tagName }
                    val changelog = json.optString("body", "").trim()
                    val htmlUrl = json.optString("html_url", "")

                    var apkUrl: String? = null
                    val assets = json.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val assetName = asset.optString("name", "").lowercase()
                            val dl = asset.optString("browser_download_url", "")
                            if (assetName.endsWith(".apk") && dl.isNotBlank()) {
                                apkUrl = dl
                                break
                            }
                        }
                    }

                    val current = BuildConfig.VERSION_NAME
                    if (tagName.isNotBlank() && isNewerVersion(remoteTag = tagName, currentVersion = current)) {
                        UpdateCheckResult.UpdateAvailable(
                            currentVersion = current,
                            release = ReleaseInfo(
                                tagName = tagName,
                                releaseName = releaseName,
                                changelog = changelog,
                                htmlUrl = htmlUrl,
                                apkDownloadUrl = apkUrl
                            )
                        )
                    } else {
                        UpdateCheckResult.UpToDate(current)
                    }
                }
            } catch (e: Exception) {
                UpdateCheckResult.Error(
                    "تعذر التحقق من التحديثات: ${e.localizedMessage ?: "خطأ في الشبكة"}"
                )
            }
        }

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remoteNums = parseVersionParts(remoteTag)
        val localNums = parseVersionParts(currentVersion)
        val maxLen = maxOf(remoteNums.size, localNums.size)
        for (i in 0 until maxLen) {
            val r = remoteNums.getOrElse(i) { 0 }
            val l = localNums.getOrElse(i) { 0 }
            if (r > l) return true
            if (r < l) return false
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        return Regex("\\d+").findAll(cleaned)
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
    }
}
