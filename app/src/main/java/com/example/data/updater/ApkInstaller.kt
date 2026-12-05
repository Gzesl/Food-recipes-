package com.example.data.updater

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Downloads a release APK into the app cache and hands it to the system package installer
 * through a FileProvider URI.
 */
object ApkInstaller {

    private const val UPDATE_DIR = "updates"
    private const val APK_NAME = "app-update.apk"

    fun apkFile(context: Context): File =
        File(File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }, APK_NAME)

    /**
     * Streams [url] to the cache directory. [onProgress] receives a value in 0..1,
     * or -1 when the server does not report a content length.
     */
    suspend fun download(
        context: Context,
        url: String,
        expectedSize: Long = 0L,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val target = apkFile(context)
        val partial = File(target.parentFile, "$APK_NAME.part")
        partial.delete()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .build()

        GitHubUpdater.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("فشل تحميل التحديث (رمز ${response.code}).")
            }
            val body = response.body ?: throw IOException("استجابة التحميل فارغة.")
            val total = body.contentLength().takeIf { it > 0 } ?: expectedSize
            var downloaded = 0L
            var lastReported = -1
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress((downloaded.toFloat() / total).coerceIn(0f, 1f))
                            }
                        } else {
                            onProgress(-1f)
                        }
                    }
                }
            }
        }

        verifyPackage(context, partial)
        target.delete()
        if (!partial.renameTo(target)) {
            partial.copyTo(target, overwrite = true)
            partial.delete()
        }
        onProgress(1f)
        target
    }

    /** Rejects files that are not a valid APK for this same application. */
    private fun verifyPackage(context: Context, file: File) {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, 0)
        }
        if (info == null) {
            file.delete()
            throw IOException("الملف الذي تم تحميله ليس ملف APK صالحاً.")
        }
        if (info.packageName != context.packageName) {
            file.delete()
            throw IOException("ملف التحديث لا يخص هذا التطبيق.")
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the user allows this app to install updates. */
    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(
                Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** Launches the Android package installer for a previously downloaded APK. */
    fun launchInstaller(context: Context, file: File = apkFile(context)): Boolean {
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun clearDownloadedUpdate(context: Context) {
        File(context.cacheDir, UPDATE_DIR).listFiles()?.forEach { it.delete() }
    }
}
