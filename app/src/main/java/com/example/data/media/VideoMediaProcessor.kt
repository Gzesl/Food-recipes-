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

    /**
     * Converts a shared/picked file into attachments for the model. Short videos are sent
     * whole when [allowInlineVideo] is set so speech and every on-screen caption can be read;
     * longer videos fall back to evenly spaced keyframes.
     */
    suspend fun processUri(uri: Uri, allowInlineVideo: Boolean = false): List<MediaAttachment> = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val pathHint = uri.toString().lowercase()
        return@withContext when {
            mime.startsWith("video/") || pathHint.endsWith(".mp4") || pathHint.endsWith(".mov") ||
                pathHint.endsWith(".mkv") || pathHint.endsWith(".webm") -> {
                val inline = if (allowInlineVideo) encodeWholeVideo(uri, mime) else null
                inline?.let { listOf(it) } ?: extractVideoKeyframes(uri)
            }
            mime.startsWith("image/") || pathHint.endsWith(".jpg") || pathHint.endsWith(".jpeg") ||
                pathHint.endsWith(".png") || pathHint.endsWith(".webp") -> {
                listOfNotNull(encodeImageUri(uri))
            }
            else -> {
                // Unknown type: try as an image first, then as a video.
                encodeImageUri(uri)?.let { listOf(it) } ?: extractVideoKeyframes(uri)
            }
        }
    }

    private fun encodeWholeVideo(uri: Uri, mime: String): MediaAttachment? = try {
        val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size in 1..MAX_INLINE_VIDEO_BYTES) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            bytes?.let {
                MediaAttachment(
                    mimeType = mime.takeIf { m -> m.startsWith("video/") } ?: "video/mp4",
                    base64Data = Base64.encodeToString(it, Base64.NO_WRAP),
                    label = "الفيديو كاملاً"
                )
            }
        } else null
    } catch (_: Exception) {
        null
    }

    suspend fun extractVideoKeyframes(uri: Uri, maxFrames: Int = 8): List<MediaAttachment> =
        withContext(Dispatchers.IO) {
            val attachments = mutableListOf<MediaAttachment>()
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L

                val timestampsUs = if (durationMs > 1000L) {
                    (0 until maxFrames).map { i ->
                        val fraction = 0.05 + 0.9 * i / (maxFrames - 1).coerceAtLeast(1)
                        (durationMs * fraction * 1000.0).toLong()
                    }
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
                // Keep whatever frames were captured before the failure.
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

    companion object {
        /** Inline request data is limited to ~20 MB after base64 encoding. */
        private const val MAX_INLINE_VIDEO_BYTES = 8L * 1024 * 1024
    }
}
