package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Media for the model: either inline base64 data or a Gemini File API [fileUri]. */
data class MediaAttachment(
    val mimeType: String,
    val base64Data: String = "",
    val label: String = "",
    val fileUri: String? = null
) {
    val hasSound: Boolean get() = mimeType.startsWith("video/") || mimeType.startsWith("audio/")
}

enum class MediaKind { VIDEO, AUDIO, IMAGE, UNKNOWN }

data class MediaInfo(val kind: MediaKind, val mimeType: String, val sizeBytes: Long)

class VideoMediaProcessor(private val context: Context) {

    fun describe(uri: Uri): MediaInfo {
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val path = uri.toString().lowercase()
        val size = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        val kind = when {
            mime.startsWith("video/") || VIDEO_EXTENSIONS.any { path.endsWith(it) } -> MediaKind.VIDEO
            mime.startsWith("audio/") || AUDIO_EXTENSIONS.any { path.endsWith(it) } -> MediaKind.AUDIO
            mime.startsWith("image/") || IMAGE_EXTENSIONS.any { path.endsWith(it) } -> MediaKind.IMAGE
            else -> MediaKind.UNKNOWN
        }
        val resolvedMime = when {
            mime.isNotBlank() && mime != "application/octet-stream" -> mime
            kind == MediaKind.VIDEO -> "video/mp4"
            kind == MediaKind.AUDIO -> if (path.endsWith(".ogg") || path.endsWith(".oga")) "audio/ogg" else "audio/mpeg"
            else -> "image/jpeg"
        }
        return MediaInfo(kind, resolvedMime, size)
    }

    /**
     * Short clips are sent inline as they are; returns null when the file is too large.
     * Videos use a lower limit because splitting them into sound + frames is much smaller.
     */
    fun encodeInlineIfSmall(uri: Uri, info: MediaInfo): MediaAttachment? = try {
        val limit = if (info.kind == MediaKind.VIDEO) MAX_INLINE_WHOLE_VIDEO_BYTES else MAX_INLINE_VIDEO_BYTES
        if (info.sizeBytes in 1..limit) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let {
                MediaAttachment(
                    mimeType = info.mimeType,
                    base64Data = Base64.encodeToString(it, Base64.NO_WRAP),
                    label = if (info.kind == MediaKind.AUDIO) "المقطع الصوتي كاملاً" else "الفيديو كاملاً"
                )
            }
        } else null
    } catch (_: Exception) {
        null
    }

    /** Images are re-encoded; videos become evenly spaced keyframes (no sound). */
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
                // Unknown type: try as an image first, then as a video.
                encodeImageUri(uri)?.let { listOf(it) } ?: extractVideoKeyframes(uri)
            }
        }
    }

    /**
     * Evenly spaced, downscaled frames (no sound) so the model can read on-screen text.
     * With [maxFrames] = 0 the count follows the clip length: about one frame every
     * 5 seconds, between 6 and 12 frames.
     */
    suspend fun extractVideoKeyframes(
        uri: Uri,
        maxFrames: Int = 0,
        maxDimension: Int = 1024,
        quality: Int = 78
    ): List<MediaAttachment> =
        withContext(Dispatchers.IO) {
            val attachments = mutableListOf<MediaAttachment>()
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val frameCount = if (maxFrames > 0) maxFrames
                else (durationMs / 5_000L).toInt().coerceIn(6, 12)

                val timestampsUs = if (durationMs > 1000L) {
                    (0 until frameCount).map { i ->
                        val fraction = 0.05 + 0.9 * i / (frameCount - 1).coerceAtLeast(1)
                        (durationMs * fraction * 1000.0).toLong()
                    }
                } else {
                    listOf(0L)
                }

                timestampsUs.forEachIndexed { idx, timeUs ->
                    currentCoroutineContext().ensureActive()
                    val frame = grabFrame(retriever, timeUs, maxDimension)
                        ?: if (idx == 0) retriever.frameAtTime else null

                    if (frame != null) {
                        val resized = scaleBitmap(frame, maxDimension)
                        val bytes = compressJpeg(resized, quality)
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
            } catch (e: CancellationException) {
                throw e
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

    /** Decodes the frame already scaled down where supported, which is much faster. */
    private fun grabFrame(retriever: MediaMetadataRetriever, timeUs: Long, maxDimension: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                maxDimension,
                maxDimension
            )
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }

    /** Reads a small cached file (e.g. an extracted audio track) as an inline attachment. */
    fun encodeFileInline(file: File, mimeType: String, label: String): MediaAttachment? =
        if (file.length() in 1..MAX_INLINE_VIDEO_BYTES) {
            MediaAttachment(
                mimeType = mimeType,
                base64Data = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP),
                label = label
            )
        } else null

    suspend fun encodeImageUri(
        uri: Uri,
        maxDimension: Int = 1024,
        quality: Int = 82
    ): MediaAttachment? = withContext(Dispatchers.IO) {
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

            val scaled = scaleBitmap(bitmap, maxDimension = maxDimension)
            val bytes = compressJpeg(scaled, quality = quality)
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
        const val MAX_INLINE_VIDEO_BYTES = 8L * 1024 * 1024
        /** Whole videos above this size are split into an audio track plus frames. */
        private const val MAX_INLINE_WHOLE_VIDEO_BYTES = 3L * 1024 * 1024
        private val VIDEO_EXTENSIONS = listOf(".mp4", ".mov", ".mkv", ".webm", ".3gp", ".m4v")
        private val AUDIO_EXTENSIONS = listOf(".mp3", ".m4a", ".aac", ".ogg", ".oga", ".opus", ".wav", ".flac")
        private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".webp", ".heic")
    }
}
