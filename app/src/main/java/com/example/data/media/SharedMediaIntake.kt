package com.example.data.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.network.LinkVideoDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Shared files ready for extraction, plus copies made along the way that can be deleted after. */
data class PreparedShare(val uris: List<Uri>, val tempFiles: List<File> = emptyList())

/**
 * Makes files shared from Telegram bots and video downloaders usable for extraction. Some of
 * them share a video as a generic file ("application/octet-stream"); those are recognised by
 * their content and given a proper type.
 */
class SharedMediaIntake(private val context: Context) {

    private val dir: File get() = File(context.cacheDir, LinkVideoDownloader.DIR).apply { mkdirs() }

    suspend fun prepare(uris: List<Uri>): PreparedShare = withContext(Dispatchers.IO) {
        val out = mutableListOf<Uri>()
        val temps = mutableListOf<File>()
        for (uri in uris) {
            val type = context.contentResolver.getType(uri).orEmpty().lowercase()
            if (type.startsWith("video/") || type.startsWith("image/") || type.startsWith("audio/")) {
                out += uri
                continue
            }
            val ext = extensionFor(head(uri)) ?: continue
            try {
                val copy = File(dir, "shared_${System.nanoTime()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    copy.outputStream().use { input.copyTo(it) }
                } ?: continue
                temps += copy
                out += FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
            } catch (_: Exception) {
                // Not readable: left out rather than failing the whole share.
            }
        }
        PreparedShare(out, temps)
    }

    /**
     * A fingerprint of a shared video (its size and the start of its content), so the same
     * clip shared twice opens the saved recipe instead of being read again.
     */
    suspend fun fingerprint(uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(64 * 1024)
                while (read < FINGERPRINT_BYTES) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                    read += n
                }
            } ?: return@withContext null
            if (read == 0L) return@withContext null
            "$size:" + digest.digest().take(12).joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun isVideo(uri: Uri): Boolean =
        context.contentResolver.getType(uri).orEmpty().startsWith("video/")

    fun delete(share: PreparedShare) {
        share.tempFiles.forEach { it.delete() }
    }

    private fun head(uri: Uri): ByteArray = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(16)
            val n = input.read(buf)
            if (n <= 0) ByteArray(0) else buf.copyOf(n)
        } ?: ByteArray(0)
    } catch (_: Exception) {
        ByteArray(0)
    }

    private fun extensionFor(head: ByteArray): String? {
        if (head.size >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp") return "mp4"
        if (head.size >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() &&
            head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
        ) return "webm"
        if (head.size >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte()) return "jpg"
        if (head.size >= 4 && head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() &&
            head[2] == 'N'.code.toByte() && head[3] == 'G'.code.toByte()
        ) return "png"
        return null
    }

    private companion object {
        const val FINGERPRINT_BYTES = 2L * 1024 * 1024
    }
}
