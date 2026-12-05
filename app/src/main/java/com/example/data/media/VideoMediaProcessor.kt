package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

data class MediaAttachment(
    val mimeType: String,
    val base64Data: String,
    val label: String = ""
)

class VideoMediaProcessor(private val context: Context) {

    suspend fun processUri(uri: Uri): List<MediaAttachment> = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val pathHint = uri.toString().lowercase()
        return@withContext when {
            mime.startsWith("video/") || pathHint.endsWith(".mp4") || pathHint.endsWith(".mov") ||
                pathHint.endsWith(".mkv") || pathHint.endsWith(".webm") -> {
                extractVideoKeyframes(uri)
            }
            mime.startsWith("image/") || pathHint.endsWith(".jpg") || pathHint.endsWith(".jpeg") ||
                pathHint.endsWith(".png") || pathHint.endsWith(".webp") -> {
                listOfNotNull(encodeImageUri(uri))
            }
            else -> {
                // Attempt image first, then video keyframes
                encodeImageUri(uri)?.let { listOf(it) } ?: extractVideoKeyframes(uri)
            }
        }
    }

    suspend fun extractVideoKeyframes(uri: Uri, maxFrames: Int = 5): List<MediaAttachment> =
        withContext(Dispatchers.IO) {
            val attachments = mutableListOf<MediaAttachment>()
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L

                val timestampsUs = if (durationMs > 1000L) {
                    val fractions = listOf(0.08, 0.28, 0.50, 0.72, 0.90).take(maxFrames)
                    fractions.map { (durationMs * it * 1000.0).toLong() }
                } else {
                    listOf(0L)
                }

                timestampsUs.forEachIndexed { idx, timeUs ->
                    val frame = retriever.getFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    ) ?: if (idx == 0) retriever.frameAtTime else null

                    if (frame != null) {
                        val resized = scaleBitmap(frame, maxDimension = 1024)
                        val bytes = compressJpeg(resized, quality = 78)
                        if (resized !== frame) resized.recycle()
                        frame.recycle()
                        attachments.add(
                            MediaAttachment(
                                mimeType = "image/jpeg",
                                base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                                label = "إطار فيديو ${idx + 1}"
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Return whatever frames were captured
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
            attachments
        }

    suspend fun encodeImageUri(uri: Uri): MediaAttachment? = withContext(Dispatchers.IO) {
        try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
            val sampleSize = if (maxSide > 1024) {
                var s = 1
                while (maxSide / s > 1600) s *= 2
                s
            } else 1

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext null

            val scaled = scaleBitmap(bitmap, maxDimension = 1024)
            val bytes = compressJpeg(scaled, quality = 82)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()

            MediaAttachment(
                mimeType = "image/jpeg",
                base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                label = "صورة مرفقة"
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeRawBytesAsJpeg(bytes: ByteArray, label: String = "صورة الغلاف"): MediaAttachment? {
        return try {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val scaled = scaleBitmap(bitmap, maxDimension = 1024)
            val jpeg = compressJpeg(scaled, quality = 80)
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            MediaAttachment(
                mimeType = "image/jpeg",
                base64Data = Base64.encodeToString(jpeg, Base64.NO_WRAP),
                label = label
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val width = source.width
        val height = source.height
        val longest = max(width, height)
        if (longest <= maxDimension || longest <= 0) return source
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val targetW = max(1, (width * ratio).toInt())
        val targetH = max(1, (height * ratio).toInt())
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun compressJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, min(95, quality), out)
        return out.toByteArray()
    }
}
