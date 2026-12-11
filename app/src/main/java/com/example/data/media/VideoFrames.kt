package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.FaceDetector
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.example.domain.FrameScore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlin.math.max

/** Reads evenly spaced frames from a video and rates how well each one shows the food. */
object VideoFrames {

    /**
     * Calls [onFrame] for [count] frames spread over the clip (skipping the very first and
     * last moments). Each bitmap is recycled after the callback returns, so only one frame is
     * held in memory at a time.
     */
    suspend fun forEachFrame(
        context: Context,
        uri: Uri? = null,
        file: File? = null,
        count: Int,
        maxSide: Int,
        onFrame: suspend (index: Int, timeMs: Long, position: Float, bitmap: Bitmap) -> Unit
    ): Long {
        val retriever = MediaMetadataRetriever()
        try {
            when {
                file != null -> retriever.setDataSource(file.absolutePath)
                uri != null -> retriever.setDataSource(context, uri)
                else -> return 0L
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val times = if (durationMs > 1500L) {
                val n = count.coerceAtLeast(1)
                (0 until n).map { i -> (durationMs * (0.04 + 0.92 * i / (n - 1).coerceAtLeast(1))).toLong() }
            } else listOf(0L)
            times.forEachIndexed { index, timeMs ->
                currentCoroutineContext().ensureActive()
                val frame = frameAt(retriever, timeMs, maxSide) ?: return@forEachIndexed
                try {
                    val position = if (durationMs > 0) timeMs.toFloat() / durationMs else 0.5f
                    onFrame(index, timeMs, position, frame)
                } finally {
                    frame.recycle()
                }
            }
            return durationMs
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return 0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    /** A single frame at [timeMs], scaled to at most [maxSide] pixels. */
    fun frameAt(file: File, timeMs: Long, maxSide: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            frameAt(retriever, timeMs, maxSide)
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun durationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun frameAt(retriever: MediaMetadataRetriever, timeMs: Long, maxSide: Int): Bitmap? {
        val timeUs = timeMs * 1000L
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxSide, maxSide)
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } ?: return null
        val longest = max(raw.width, raw.height)
        if (longest <= maxSide) return raw
        val ratio = maxSide.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            raw,
            max(1, (raw.width * ratio).toInt()),
            max(1, (raw.height * ratio).toInt()),
            true
        )
        if (scaled !== raw) raw.recycle()
        return scaled
    }

    /** How likely [bitmap] shows the dish rather than a face; higher is better. */
    fun score(bitmap: Bitmap, position: Float): Double {
        val small = Bitmap.createScaledBitmap(bitmap, SAMPLE_SIDE, SAMPLE_SIDE, true)
        val pixels = IntArray(SAMPLE_SIDE * SAMPLE_SIDE)
        small.getPixels(pixels, 0, SAMPLE_SIDE, 0, 0, SAMPLE_SIDE, SAMPLE_SIDE)
        if (small !== bitmap) small.recycle()
        return FrameScore.score(pixels, faceFraction(bitmap), position)
    }

    /** Width of the largest face as a share of the frame width; 0 when there is none. */
    private fun faceFraction(bitmap: Bitmap): Float = try {
        val width = FACE_WIDTH
        val height = (bitmap.height * width.toFloat() / bitmap.width).toInt().coerceAtLeast(2)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false)
        if (scaled !== bitmap) scaled.recycle()
        val faces = arrayOfNulls<FaceDetector.Face>(3)
        val found = FaceDetector(width, height, faces.size).findFaces(rgb565, faces)
        rgb565.recycle()
        var largest = 0f
        for (i in 0 until found) {
            val face = faces[i] ?: continue
            if (face.confidence() < 0.3f) continue
            largest = max(largest, face.eyesDistance() * 2.5f / width)
        }
        largest.coerceAtMost(1f)
    } catch (_: Throwable) {
        0f
    }

    private const val SAMPLE_SIDE = 48
    /** FaceDetector needs an even width. */
    private const val FACE_WIDTH = 320
}
