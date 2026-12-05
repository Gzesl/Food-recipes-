package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Keeps dish photos in the app's own storage (as small JPEGs), so they still show offline and
 * do not depend on links that expire.
 */
class RecipeImageStore(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val dir: File get() = File(context.filesDir, "recipe_images").apply { mkdirs() }

    /** A picked/shared image, or a frame from a picked video. Returns the saved file's URI. */
    suspend fun saveFromLocal(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val bitmap = if (mime.startsWith("video/") || looksLikeVideo(uri)) {
                frameFromVideo(uri)
            } else {
                decodeImage(uri)
            }
            bitmap?.let { save(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Downloads an image (e.g. a video thumbnail or a dish photo) and keeps a local copy. */
    suspend fun saveFromUrl(url: String): String? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return@withContext null
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                if (body.contentLength() > MAX_DOWNLOAD_BYTES) return@withContext null
                val bytes = body.bytes()
                if (bytes.size > MAX_DOWNLOAD_BYTES) return@withContext null
                val bitmap = decodeBytes(bytes) ?: return@withContext null
                save(bitmap)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Copies one of our photos (used when a suggested recipe is saved into "وصفاتي"). */
    fun duplicate(uri: String): String {
        val source = ownFile(uri) ?: return uri
        if (!source.exists()) return ""
        val target = File(dir, "${UUID.randomUUID()}.jpg")
        return try {
            source.copyTo(target)
            Uri.fromFile(target).toString()
        } catch (_: Exception) {
            ""
        }
    }

    /** Deletes a photo saved by this store; other URIs are left alone. */
    fun delete(uri: String) {
        ownFile(uri)?.delete()
    }

    private fun ownFile(uri: String): File? {
        if (!uri.startsWith("file:")) return null
        val path = Uri.parse(uri).path ?: return null
        val file = File(path)
        return file.takeIf { it.parentFile?.canonicalPath == dir.canonicalPath }
    }

    private fun save(bitmap: Bitmap): String {
        val scaled = scale(bitmap)
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return Uri.fromFile(file).toString()
    }

    private fun decodeImage(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun decodeBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** A frame about a third into the clip, which usually shows the food better than the first. */
    private fun frameFromVideo(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val timeUs = durationMs * 1000L / 3
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, MAX_SIDE, MAX_SIDE)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: retriever.frameAtTime
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun looksLikeVideo(uri: Uri): Boolean {
        val path = uri.toString().lowercase()
        return listOf(".mp4", ".mov", ".mkv", ".webm", ".3gp", ".m4v").any { path.endsWith(it) }
    }

    private fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (max(width, height) / (sample * 2) >= MAX_SIDE) sample *= 2
        return sample
    }

    private fun scale(source: Bitmap): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= MAX_SIDE) return source
        val ratio = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(
            source,
            max(1, (source.width * ratio).toInt()),
            max(1, (source.height * ratio).toInt()),
            true
        )
    }

    companion object {
        private const val MAX_SIDE = 960
        private const val MAX_DOWNLOAD_BYTES = 8L * 1024 * 1024
        const val USER_AGENT = "WasfatiHalal/1.0 (Android recipe app)"

        /** Stored when the user removed a photo on purpose, so none is looked up again. */
        const val NO_PHOTO = "none:"

        fun isNoPhoto(uri: String) = uri.startsWith(NO_PHOTO)
    }
}
