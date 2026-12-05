package com.example.data.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Copies the audio track out of a video without re-encoding it. A one-minute clip usually
 * gives about 1 MB of audio instead of tens of MB of video, so the upload is much faster.
 */
class AudioTrackExtractor(private val context: Context) {

    data class ExtractedAudio(val file: File, val mimeType: String)

    sealed interface Outcome {
        data class Extracted(val audio: ExtractedAudio) : Outcome
        /** The video has no sound at all. */
        data object NoAudioTrack : Outcome
        /** There is sound, but it could not be copied out (unusual codec or unreadable file). */
        data object Unsupported : Outcome
    }

    suspend fun extract(videoUri: Uri): Outcome = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var output: File? = null
        var started = false
        try {
            extractor.setDataSource(context, videoUri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext Outcome.NoAudioTrack

            val format = extractor.getTrackFormat(trackIndex)
            val trackMime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            val (container, extension, mimeType) = when (trackMime) {
                MediaFormat.MIMETYPE_AUDIO_AAC ->
                    Triple(MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, "m4a", "audio/mp4")
                MediaFormat.MIMETYPE_AUDIO_OPUS, MediaFormat.MIMETYPE_AUDIO_VORBIS ->
                    Triple(MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, "webm", "audio/webm")
                else -> return@withContext Outcome.Unsupported
            }

            val dir = File(context.cacheDir, "extraction").apply { mkdirs() }
            output = File(dir, "audio_${System.nanoTime()}.$extension")
            extractor.selectTrack(trackIndex)
            muxer = MediaMuxer(output.absolutePath, container)
            val outTrack = muxer.addTrack(format)
            muxer.start()
            started = true

            val maxInput = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else 0
            val buffer = ByteBuffer.allocate(maxOf(maxInput, 256 * 1024))
            val info = MediaCodec.BufferInfo()
            var samples = 0
            while (true) {
                if (samples++ % 200 == 0) currentCoroutineContext().ensureActive()
                info.offset = 0
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                info.presentationTimeUs = extractor.sampleTime
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            started = false
            muxer.release()
            muxer = null

            if (output.length() <= 0L) {
                output.delete()
                Outcome.Unsupported
            } else {
                Outcome.Extracted(ExtractedAudio(output, mimeType))
            }
        } catch (e: Exception) {
            output?.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            Outcome.Unsupported
        } finally {
            try {
                if (started) muxer?.stop()
            } catch (_: Exception) {
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            extractor.release()
        }
    }

    fun clearCache() {
        File(context.cacheDir, "extraction").listFiles()?.forEach { it.delete() }
    }
}
