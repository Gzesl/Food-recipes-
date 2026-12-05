package com.example.data.network

import com.example.data.media.RecipeImageStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Finds a photo of a well-known dish (e.g. "Kabsa", "Shakshouka") from its Wikipedia article.
 * No key is needed. Returns null when there is no article or it has no picture.
 */
class DishPhotoFinder(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {

    suspend fun findPhotoUrl(dishNameEn: String, titleAr: String = ""): String? = withContext(Dispatchers.IO) {
        val candidates = buildList {
            if (dishNameEn.isNotBlank()) add("en" to dishNameEn.trim())
            if (titleAr.isNotBlank()) add("ar" to titleAr.trim())
        }
        for ((lang, title) in candidates) {
            lookup(lang, title)?.let { return@withContext it }
        }
        null
    }

    private fun lookup(lang: String, title: String): String? = try {
        val encoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "_")
        val request = Request.Builder()
            .url("https://$lang.wikipedia.org/api/rest_v1/page/summary/$encoded?redirect=true")
            .header("User-Agent", RecipeImageStore.USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = JSONObject(response.body?.string().orEmpty())
            if (json.optString("type") == "disambiguation") return null
            val thumb = json.optJSONObject("thumbnail")?.optString("source").orEmpty()
            val originalObj = json.optJSONObject("originalimage")
            val original = originalObj?.optString("source").orEmpty()
            val originalWidth = originalObj?.optInt("width", 0) ?: 0
            when {
                // Small enough to download as it is.
                original.isNotBlank() && originalWidth in 1..1600 -> original
                // Large original: ask for an 800px version of the same picture.
                thumb.isNotBlank() -> thumb.replace(Regex("/\\d+px-"), "/800px-")
                else -> original.ifBlank { null }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
