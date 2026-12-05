package com.example.data.network

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Uploads a local video or audio file to the Gemini File API so the model receives the full
 * file, including its sound track. Used for files too large to send inline.
 */
class GeminiFileUploader(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.MINUTES)
        .readTimeout(2, TimeUnit.MINUTES)
        .build()
) {

    data class UploadedFile(val uri: String, val mimeType: String)

    /** Uploads a file from the app cache (e.g. an extracted audio track). */
    suspend fun upload(
        apiKey: String,
        file: File,
        mimeType: String,
        onProgress: (Float) -> Unit = {}
    ): UploadedFile = upload(apiKey, mimeType, file.length(), onProgress) { file.inputStream() }

    /** Uploads a picked/shared file. */
    suspend fun upload(
        apiKey: String,
        uri: Uri,
        mimeType: String,
        sizeBytes: Long,
        onProgress: (Float) -> Unit = {}
    ): UploadedFile = upload(apiKey, mimeType, sizeBytes, onProgress) {
        context.contentResolver.openInputStream(uri) ?: throw IOException("تعذر فتح الملف.")
    }

    private suspend fun upload(
        apiKey: String,
        mimeType: String,
        sizeBytes: Long,
        onProgress: (Float) -> Unit,
        openStream: () -> InputStream
    ): UploadedFile =
        withContext(Dispatchers.IO) {
            require(sizeBytes > 0) { "تعذر تحديد حجم الملف." }
            require(sizeBytes <= MAX_UPLOAD_BYTES) { "حجم الملف أكبر من الحد المسموح (2 جيجابايت)." }

            // 1. Start a resumable upload session.
            val startRequest = Request.Builder()
                .url("$BASE/upload/v1beta/files")
                .header("x-goog-api-key", apiKey)
                .header("X-Goog-Upload-Protocol", "resumable")
                .header("X-Goog-Upload-Command", "start")
                .header("X-Goog-Upload-Header-Content-Length", sizeBytes.toString())
                .header("X-Goog-Upload-Header-Content-Type", mimeType)
                .post(
                    JSONObject().put("file", JSONObject().put("display_name", "recipe-media"))
                        .toString()
                        .toRequestBody("application/json".toMediaType())
                )
                .build()
            val uploadUrl = client.newCall(startRequest).await().use { response ->
                if (!response.isSuccessful) throw uploadError(response.code)
                response.header("x-goog-upload-url") ?: throw IOException("لم يُرجع الخادم رابط الرفع.")
            }

            // 2. Stream the file bytes and finalize.
            val body = object : RequestBody() {
                override fun contentType(): MediaType = mimeType.toMediaType()
                override fun contentLength(): Long = sizeBytes
                override fun writeTo(sink: BufferedSink) {
                    openStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var sent = 0L
                        var lastPercent = -1
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            sink.write(buffer, 0, read)
                            sent += read
                            val percent = (sent * 100 / sizeBytes).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress((sent.toFloat() / sizeBytes).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            val uploadRequest = Request.Builder()
                .url(uploadUrl)
                .header("X-Goog-Upload-Offset", "0")
                .header("X-Goog-Upload-Command", "upload, finalize")
                .post(body)
                .build()
            var file = client.newCall(uploadRequest).await().use { response ->
                if (!response.isSuccessful) throw uploadError(response.code)
                JSONObject(response.body?.string().orEmpty()).optJSONObject("file")
                    ?: throw IOException("استجابة رفع غير متوقعة.")
            }

            // 3. Videos are processed asynchronously; wait until the file is ACTIVE.
            val name = file.optString("name")
            var waitedMs = 0L
            while (file.optString("state") == "PROCESSING") {
                onProgress(1f)
                if (waitedMs >= MAX_PROCESSING_WAIT_MS) {
                    throw IOException("استغرقت معالجة الفيديو وقتاً طويلاً. حاول بمقطع أقصر.")
                }
                delay(POLL_INTERVAL_MS)
                waitedMs += POLL_INTERVAL_MS
                val poll = Request.Builder()
                    .url("$BASE/v1beta/$name")
                    .header("x-goog-api-key", apiKey)
                    .get()
                    .build()
                file = client.newCall(poll).await().use { response ->
                    if (!response.isSuccessful) throw uploadError(response.code)
                    JSONObject(response.body?.string().orEmpty())
                }
            }
            if (file.optString("state") == "FAILED") {
                throw IOException("تعذر على Gemini معالجة هذا الملف.")
            }
            UploadedFile(
                uri = file.optString("uri").ifBlank { throw IOException("لم يُرجع الخادم رابط الملف.") },
                mimeType = file.optString("mimeType").ifBlank { mimeType }
            )
        }

    private fun uploadError(code: Int) = IOException(
        when (code) {
            401, 403 -> "مفتاح Gemini API غير صالح أو لا يسمح برفع الملفات."
            413 -> "حجم الملف أكبر من المسموح."
            429 -> "تم تجاوز حد الطلبات المؤقت على Gemini. حاول بعد قليل."
            else -> "تعذر رفع الملف إلى Gemini (رمز $code)."
        }
    )

    companion object {
        private const val BASE = "https://generativelanguage.googleapis.com"
        private const val MAX_UPLOAD_BYTES = 2L * 1024 * 1024 * 1024
        private const val POLL_INTERVAL_MS = 1_000L
        private const val MAX_PROCESSING_WAIT_MS = 180_000L
    }
}
