package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max

/** A still from the recipe's video, kept for following along while cooking. */
data class ReferenceFrame(val file: File, val timeMs: Long) {
    val uri: String get() = Uri.fromFile(file).toString()
}

/** What is kept with a recipe: a copy of its video, stills from it and the user's own photos. */
data class RecipeMedia(
    val video: File? = null,
    val videoDurationMs: Long = 0L,
    val frames: List<ReferenceFrame> = emptyList(),
    val images: List<File> = emptyList(),
    /** Where the saved clip came from; null for media saved before this was tracked. */
    val source: MediaSource? = null
) {
    val isEmpty: Boolean get() = video == null && frames.isEmpty() && images.isEmpty()
    val hasStills: Boolean get() = frames.isNotEmpty() || images.isNotEmpty()
    val videoSizeBytes: Long get() = video?.length() ?: 0L
}

/** Where a recipe's saved clip came from, kept next to it as `source.json`. */
data class MediaSource(
    /** How it was obtained, in Arabic: "تنزيل تلقائي من TikTok", "ملف من الجهاز أو مشاركة"… */
    val origin: String,
    val sourceUrl: String = "",
    val sourcePostId: String = "",
    val platform: String = "",
    val recipeTitle: String = "",
    val savedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("origin", origin); put("sourceUrl", sourceUrl); put("sourcePostId", sourcePostId)
        put("platform", platform); put("recipeTitle", recipeTitle); put("savedAt", savedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = MediaSource(
            origin = o.optString("origin"),
            sourceUrl = o.optString("sourceUrl"),
            sourcePostId = o.optString("sourcePostId"),
            platform = o.optString("platform"),
            recipeTitle = o.optString("recipeTitle"),
            savedAt = o.optLong("savedAt", 0L)
        )
    }
}

/** Media copied while a recipe is being extracted, before the recipe has an id. */
class StagedMedia internal constructor(val dir: File, val bestFrame: File?)

/**
 * Keeps each recipe's video and reference images in the app's own storage
 * (`files/recipe_media/<recipeId>`), so the recipe can be followed while cooking even when
 * the original post is deleted, private or offline.
 */
class RecipeMediaStore(private val context: Context) {

    private val root: File get() = File(context.filesDir, "recipe_media").apply { mkdirs() }

    private fun recipeDir(recipeId: Long) = File(root, recipeId.toString())

    /**
     * Copies the picked media into a staging folder: the first video (when it fits) plus
     * stills spread over it, and any picked images. Best effort; returns null when nothing
     * could be kept.
     */
    suspend fun stage(uris: List<Uri>): StagedMedia? = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext null
        val dir = File(root, ".staging-${UUID.randomUUID()}").apply { mkdirs() }
        var bestFrame: File? = null
        var videoDone = false
        var imageIndex = 0
        try {
            for (uri in uris) {
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                val path = uri.toString().lowercase()
                when {
                    !videoDone && (mime.startsWith("video/") || VIDEO_EXT.any { path.endsWith(it) }) -> {
                        videoDone = true
                        copyVideo(uri, mime, dir)
                        bestFrame = extractFrames(uri, null, dir)
                    }
                    mime.startsWith("image/") || IMAGE_EXT.any { path.endsWith(it) } -> {
                        saveImage(uri, File(dir, "$IMAGES/i_${imageIndex++}_${System.currentTimeMillis()}.jpg"))
                    }
                }
            }
        } catch (e: CancellationException) {
            dir.deleteRecursively()
            throw e
        } catch (_: Exception) {
            // Keep whatever was copied.
        }
        if (dir.walkTopDown().none { it.isFile }) {
            dir.deleteRecursively()
            null
        } else StagedMedia(dir, bestFrame)
    }

    /** Attaches staged media to a recipe. A new video replaces the old one and its stills. */
    suspend fun commit(staged: StagedMedia, recipeId: Long, source: MediaSource? = null): RecipeMedia = withContext(Dispatchers.IO) {
        val target = recipeDir(recipeId).apply { mkdirs() }
        val newVideo = staged.dir.listFiles()?.firstOrNull { it.name.startsWith(VIDEO_NAME) }
        val newFrames = File(staged.dir, FRAMES)
        if (newVideo != null || newFrames.exists()) {
            target.listFiles()?.filter { it.name.startsWith(VIDEO_NAME) }?.forEach { it.delete() }
            File(target, FRAMES).deleteRecursively()
        }
        newVideo?.let { move(it, File(target, it.name)) }
        if (newFrames.exists()) move(newFrames, File(target, FRAMES))
        File(staged.dir, IMAGES).listFiles()?.forEach { img ->
            move(img, File(File(target, IMAGES).apply { mkdirs() }, img.name))
        }
        staged.dir.deleteRecursively()
        if (source != null && (newVideo != null || newFrames.exists() || readSource(target) == null)) writeSource(target, source)
        loadNow(recipeId)
    }

    /** Records where the media of a recipe came from (kept if it is already known). */
    suspend fun ensureSource(recipeId: Long, source: MediaSource) = withContext(Dispatchers.IO) {
        val dir = recipeDir(recipeId)
        if (dir.exists() && dir.walkTopDown().any { it.isFile } && readSource(dir) == null) writeSource(dir, source)
    }

    private fun writeSource(dir: File, source: MediaSource) {
        runCatching { File(dir, SOURCE_FILE).writeText(source.toJson().toString()) }
    }

    private fun readSource(dir: File): MediaSource? = runCatching {
        val f = File(dir, SOURCE_FILE)
        if (f.isFile) MediaSource.fromJson(JSONObject(f.readText())) else null
    }.getOrNull()

    fun discard(staged: StagedMedia?) {
        staged?.dir?.deleteRecursively()
    }

    suspend fun load(recipeId: Long): RecipeMedia = withContext(Dispatchers.IO) { loadNow(recipeId) }

    private fun loadNow(recipeId: Long): RecipeMedia {
        val dir = recipeDir(recipeId)
        if (!dir.exists()) return RecipeMedia()
        // Any playable clip in the folder counts, whatever it was named.
        val video = findVideo(dir)
        val frames = File(dir, FRAMES).listFiles().orEmpty()
            .filter { it.isFile && it.length() > 0 && IMAGE_EXT.any { e -> it.name.lowercase().endsWith(e) } }
            .mapIndexed { i, f ->
                val time = f.nameWithoutExtension.split('_').getOrNull(2)?.toLongOrNull() ?: (i * 1000L)
                ReferenceFrame(f, time)
            }
            .sortedBy { it.timeMs }
        val images = File(dir, IMAGES).listFiles().orEmpty()
            .filter { it.isFile && it.length() > 0 && IMAGE_EXT.any { e -> it.name.lowercase().endsWith(e) } }
            .sortedBy { it.name.split('_').getOrNull(2)?.substringBefore('.')?.toLongOrNull() ?: 0L }
        return RecipeMedia(
            video = video,
            videoDurationMs = video?.let { VideoFrames.durationMs(it) } ?: 0L,
            frames = frames,
            images = images,
            source = readSource(dir)
        )
    }

    private fun findVideo(dir: File): File? = dir.listFiles()
        ?.filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") }
        ?.firstOrNull { it.name.startsWith(VIDEO_NAME) || VIDEO_EXT.any { e -> it.name.lowercase().endsWith(e) } }

    /** A frame of the saved video at any moment, for picking the dish photo by hand. */
    suspend fun frameAt(recipeId: Long, timeMs: Long, maxSide: Int = 960): Bitmap? = withContext(Dispatchers.IO) {
        val video = findVideo(recipeDir(recipeId)) ?: return@withContext null
        VideoFrames.frameAt(video, timeMs, maxSide)
    }

    /** Frees space by dropping the video copy; its stills stay. */
    suspend fun deleteVideo(recipeId: Long) = withContext(Dispatchers.IO) {
        recipeDir(recipeId).listFiles()?.filter { it.name.startsWith(VIDEO_NAME) }?.forEach { it.delete() }
    }

    suspend fun deleteImage(recipeId: Long, file: File) = withContext(Dispatchers.IO) {
        val dir = recipeDir(recipeId).canonicalPath
        if (file.canonicalPath.startsWith(dir)) file.delete()
    }

    suspend fun deleteAll(recipeId: Long) = withContext(Dispatchers.IO) {
        recipeDir(recipeId).deleteRecursively()
    }

    /**
     * Hands the media of a recipe about to be deleted to the copy that stays, when that copy
     * has none of its own. Otherwise the media is dropped with the deleted copy.
     */
    suspend fun adopt(fromRecipeId: Long, toRecipeId: Long) = withContext(Dispatchers.IO) {
        val from = recipeDir(fromRecipeId)
        if (!from.exists() || !loadNow(toRecipeId).isEmpty) return@withContext
        val to = recipeDir(toRecipeId)
        to.deleteRecursively()
        move(from, to)
    }

    /**
     * Media of recipes that no longer exist is set aside for a while instead of deleted at once:
     * a backup restore gives recipes new ids, and their clips are linked back by source or title.
     */
    suspend fun pruneExcept(recipeIds: Set<Long>) = withContext(Dispatchers.IO) {
        root.listFiles()?.forEach { dir ->
            val id = dir.name.toLongOrNull() ?: return@forEach
            if (id !in recipeIds) {
                if (readSource(dir) != null && dir.walkTopDown().any { it.isFile }) {
                    move(dir, File(orphans, "${id}_${System.currentTimeMillis()}"))
                } else {
                    dir.deleteRecursively()
                }
            }
        }
        // Set-aside media is kept for 30 days and at most ~600 MB.
        val cutoff = System.currentTimeMillis() - ORPHAN_DAYS * 24 * 60 * 60 * 1000L
        var total = 0L
        orphans.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { dir ->
            val size = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            total += size
            if (dir.lastModified() < cutoff || total > ORPHAN_MAX_BYTES) dir.deleteRecursively()
        }
    }

    private val orphans: File get() = File(root, ".orphans").apply { mkdirs() }

    /**
     * Looks for this recipe's clip among media set aside from deleted or restored recipes and
     * links it back. Matches the source link, the post id, or the exact title. Returns true if found.
     */
    suspend fun recoverFromOrphans(recipeId: Long, sourceUrl: String, sourcePostId: String, title: String): Boolean =
        withContext(Dispatchers.IO) {
            val target = recipeDir(recipeId)
            if (findVideo(target) != null) return@withContext false
            val match = orphans.listFiles().orEmpty().firstOrNull { dir ->
                val src = readSource(dir) ?: return@firstOrNull false
                (sourceUrl.isNotBlank() && src.sourceUrl == sourceUrl) ||
                    (sourcePostId.isNotBlank() && src.sourcePostId == sourcePostId) ||
                    (title.isNotBlank() && src.recipeTitle.trim() == title.trim())
            } ?: return@withContext false
            if (!target.exists() || target.walkTopDown().none { it.isFile }) {
                target.deleteRecursively()
                move(match, target)
            } else {
                // Keep the recipe's own photos; bring the clip and its stills.
                findVideo(match)?.let { move(it, File(target, it.name)) }
                File(match, FRAMES).takeIf { it.exists() }?.let { move(it, File(target, FRAMES)) }
                File(match, SOURCE_FILE).takeIf { it.exists() }?.let { move(it, File(target, SOURCE_FILE)) }
                match.deleteRecursively()
            }
            true
        }

    /** Removes staging folders left behind by an interrupted extraction. */
    fun cleanStaleStaging() {
        root.listFiles()?.filter { it.name.startsWith(".staging-") }?.forEach { it.deleteRecursively() }
    }

    // ---- Copying ----

    private fun copyVideo(uri: Uri, mime: String, dir: File) {
        val size = try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        if (size > MAX_VIDEO_BYTES) return
        // Leave room for the rest of the phone.
        if (size > 0 && context.filesDir.usableSpace < size * 3) return
        val ext = when {
            "webm" in mime -> "webm"
            "3gp" in mime -> "3gp"
            "matroska" in mime || "mkv" in mime -> "mkv"
            else -> "mp4"
        }
        val target = File(dir, "$VIDEO_NAME.$ext")
        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_VIDEO_BYTES) return@use false
                    output.write(buffer, 0, read)
                }
                true
            }
        } ?: false
        if (!copied) target.delete()
    }

    /** Saves stills spread over the clip and returns the one that best shows the food. */
    private suspend fun extractFrames(uri: Uri?, file: File?, dir: File): File? {
        val framesDir = File(dir, FRAMES).apply { mkdirs() }
        var best: File? = null
        var bestScore = Double.NEGATIVE_INFINITY
        VideoFrames.forEachFrame(context, uri = uri, file = file, count = FRAME_COUNT, maxSide = FRAME_SIDE) { index, timeMs, position, bitmap ->
            val out = File(framesDir, "f_${index}_$timeMs.jpg")
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            val s = VideoFrames.score(bitmap, position)
            if (s > bestScore) {
                bestScore = s
                best = out
            }
        }
        if (framesDir.listFiles().isNullOrEmpty()) framesDir.delete()
        return best
    }

    private fun saveImage(uri: Uri, target: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= IMAGE_SIDE) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return
        target.parentFile?.mkdirs()
        val longest = max(bitmap.width, bitmap.height)
        val scaled = if (longest > IMAGE_SIDE) {
            val r = IMAGE_SIDE.toFloat() / longest
            Bitmap.createScaledBitmap(bitmap, max(1, (bitmap.width * r).toInt()), max(1, (bitmap.height * r).toInt()), true)
        } else bitmap
        target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 84, it) }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
    }

    private fun move(from: File, to: File) {
        to.parentFile?.mkdirs()
        if (to.exists()) to.deleteRecursively()
        if (!from.renameTo(to)) {
            from.copyRecursively(to, overwrite = true)
            from.deleteRecursively()
        }
    }

    companion object {
        private const val VIDEO_NAME = "video"
        private const val FRAMES = "frames"
        private const val IMAGES = "images"
        private const val SOURCE_FILE = "source.json"
        private const val ORPHAN_DAYS = 30L
        private const val ORPHAN_MAX_BYTES = 600L * 1024 * 1024
        private const val FRAME_COUNT = 12
        private const val FRAME_SIDE = 720
        private const val IMAGE_SIDE = 1280
        /** Longer clips are not copied; their stills are still kept. */
        private const val MAX_VIDEO_BYTES = 200L * 1024 * 1024
        private val VIDEO_EXT = listOf(".mp4", ".mov", ".mkv", ".webm", ".3gp", ".m4v")
        private val IMAGE_EXT = listOf(".jpg", ".jpeg", ".png", ".webp")
    }
}
