package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupRestoreResult
import com.example.data.local.dedupeCandidate
import com.example.data.local.hasRealPhoto
import com.example.data.local.mergeDuplicateInto
import com.example.data.local.toDedupeCandidate
import com.example.domain.DuplicateGroup
import com.example.domain.RecipeDeduplicator
import com.example.data.importer.TelegramExportParser
import com.example.data.importer.TelegramParseSummary
import com.example.data.local.AppDatabase
import com.example.data.local.PantryItemEntity
import com.example.data.local.PantryStatus
import com.example.data.local.RecipeEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.RecipeWithIngredients
import com.example.data.local.ShoppingItemEntity
import com.example.data.media.AudioTrackExtractor
import com.example.data.media.MediaAttachment
import com.example.data.media.MediaKind
import com.example.data.media.RecipeImageStore
import com.example.data.media.RecipeMedia
import com.example.data.media.RecipeMediaStore
import com.example.data.media.StagedMedia
import com.example.data.media.PreparedShare
import com.example.data.media.SharedMediaIntake
import com.example.data.media.VideoMediaProcessor
import com.example.data.network.CartSection
import com.example.data.network.ChefReply
import com.example.data.network.ChefTurn
import com.example.data.network.DishPhotoFinder
import com.example.data.network.GroceryLookup
import com.example.data.network.ExtractedRecipeResult
import com.example.data.network.GeminiFileUploader
import com.example.data.network.GeminiRecipeExtractor
import com.example.data.network.LinkMetadataFetcher
import com.example.domain.SocialLinks
import com.example.data.network.GeminiEmptyResponseException
import com.example.data.network.SourceUnreadableException
import com.example.data.network.DownloadedVideo
import com.example.data.network.LinkVideoDownloader
import com.example.data.network.WebVideoSniffer
import com.example.data.network.TelegramPostInput
import com.example.data.preferences.SettingsStore
import com.example.domain.BuiltInSuggestions
import com.example.domain.CaptionParser
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientCatalog
import com.example.domain.TasteEvent
import com.example.domain.TasteProfiler
import com.example.domain.IngredientNormalizer
import com.example.domain.PantryMatcher
import com.example.domain.RecipePantryMatch
import com.example.domain.StockMatchLevel
import com.example.domain.IngredientStockMatch
import com.example.domain.ServingScaler
import com.example.domain.ShoppingMerge
import com.example.data.local.MealPlanEntity
import com.example.data.media.MediaSource
import com.example.data.network.CompletedRecipe
import com.example.data.local.MealPlanWithRecipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max

data class RecipeDisplayModel(
    val data: RecipeWithIngredients,
    val pantryMatch: RecipePantryMatch
)

data class CookedDeductionSummary(
    val recipeTitleAr: String,
    val deductedCount: Int,
    val updatedItems: List<String>
)

/**
 * Instagram or TikTok refused to show the post, so there is nothing real to extract from.
 * The add sheet offers other ways in (the downloaded video, screenshots or the caption text)
 * instead of guessing a recipe from the link alone.
 */
class LinkContentUnavailableException(
    val platform: String,
    val url: String,
    reason: String? = null
) : Exception(
    reason ?: ("حاول التطبيق تنزيل المقطع تلقائياً، لكن $platform لم يسمح به ولا بقراءة المنشور " +
        "(قد يكون خاصاً أو يتطلب تسجيل الدخول). أرفق المقطع بعد حفظه، أو لقطات شاشة، أو الصق نص الوصفة.")
)

/** A step of recipe extraction; [fraction] is set while a file is being uploaded. */
data class ExtractionProgress(val message: String, val fraction: Float? = null)

class RecipeRepository(private val context: Context) {

    val db: AppDatabase = AppDatabase.getInstance(context)
    val settingsStore = SettingsStore(context)
    val linkFetcher = LinkMetadataFetcher()
    val mediaProcessor = VideoMediaProcessor(context)
    private val fileUploader = GeminiFileUploader(context)
    private val audioExtractor = AudioTrackExtractor(context)
    private val imageStore = RecipeImageStore(context)
    private val mediaStore = RecipeMediaStore(context).also { it.cleanStaleStaging() }
    private val photoFinder = DishPhotoFinder()
    private val videoDownloader = LinkVideoDownloader(context).also { it.clearOld() }
    private val videoSniffer = WebVideoSniffer(context)
    private val sharedIntake = SharedMediaIntake(context)
    val geminiExtractor = GeminiRecipeExtractor()
    val telegramParser = TelegramExportParser(context)
    val backupManager = BackupManager(context, db)

    private val recipeDao = db.recipeDao()
    private val pantryDao = db.pantryDao()
    private val shoppingDao = db.shoppingDao()
    private val mealPlanDao = db.mealPlanDao()

    fun observeRecipesWithPantryMatch(): Flow<List<RecipeDisplayModel>> =
        combine(
            recipeDao.observeAllRecipesEasiestFirst(),
            pantryDao.observeAllPantryItems()
        ) { recipes, pantry ->
            recipes.map { rw ->
                RecipeDisplayModel(
                    data = rw,
                    pantryMatch = PantryMatcher.evaluateRecipe(rw, pantry)
                )
            }
        }

    fun observeRecipeDetail(recipeId: Long): Flow<RecipeDisplayModel?> =
        combine(
            recipeDao.observeRecipeById(recipeId),
            pantryDao.observeAllPantryItems()
        ) { recipe, pantry ->
            recipe?.let {
                RecipeDisplayModel(
                    data = it,
                    pantryMatch = PantryMatcher.evaluateRecipe(it, pantry)
                )
            }
        }

    fun observePantryItems(): Flow<List<PantryItemEntity>> = pantryDao.observeAllPantryItems()

    fun observeShoppingItems(): Flow<List<ShoppingItemEntity>> = shoppingDao.observeAllShoppingItems()

    fun observePendingShoppingCount(): Flow<Int> = shoppingDao.observePendingCount()

    suspend fun extractAndSaveSingleRecipe(
        inputTextOrUrl: String,
        mediaUris: List<Uri> = emptyList(),
        sourcePostId: String = "",
        keepMedia: Boolean = true,
        autoDownloadVideo: Boolean = true,
        pastedCaption: String = "",
        onProgress: (ExtractionProgress) -> Unit = {}
    ): Long {
        // A pasted caption is the recipe itself: the link is only kept as its source.
        if (pastedCaption.isNotBlank() && mediaUris.isEmpty()) {
            return extractFromCaption(pastedCaption, inputTextOrUrl, sourcePostId, onProgress)
        }
        val share = if (mediaUris.isEmpty()) PreparedShare(emptyList()) else sharedIntake.prepare(mediaUris)
        try {
            // The same video shared again (from a Telegram bot or a downloader) opens the saved recipe.
            val fingerprint = if (sourcePostId.isBlank()) {
                share.uris.firstOrNull { sharedIntake.isVideo(it) }?.let { sharedIntake.fingerprint(it) }
            } else null
            if (fingerprint != null) {
                val known = settingsStore.recipeForSharedMedia(fingerprint)
                if (known != null && recipeDao.getRecipeById(known) != null) return known
            }
            val id = extractAndSave(inputTextOrUrl, share.uris, sourcePostId, keepMedia, autoDownloadVideo, pastedCaption, onProgress)
            if (fingerprint != null) settingsStore.rememberSharedMedia(fingerprint, id)
            return id
        } finally {
            sharedIntake.delete(share)
        }
    }

    private suspend fun extractAndSave(
        inputTextOrUrl: String,
        providedUris: List<Uri>,
        sourcePostId: String,
        keepMedia: Boolean,
        autoDownloadVideo: Boolean,
        pastedCaption: String,
        onProgress: (ExtractionProgress) -> Unit
    ): Long = coroutineScope {
        val settings = settingsStore.getSnapshot()
        require(settings.geminiApiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val hasCaption = pastedCaption.isNotBlank()
        val typedUrl = linkFetcher.extractFirstUrl(inputTextOrUrl)
        if (typedUrl != null && !hasCaption) onProgress(ExtractionProgress("جاري قراءة معلومات الرابط…"))
        // Share links (instagram.com/share/…, vm.tiktok.com/…) only redirect to the post.
        // With a pasted caption the link is only the source, so it isn't fetched.
        val url = if (hasCaption) null else typedUrl?.let { videoDownloader.followRedirects(it) }
        val linkCtx = if (url != null) linkFetcher.fetchContext(url) else null

        // Already saved from this link: open it instead of downloading and reading it again.
        if (linkCtx != null && providedUris.isEmpty() && sourcePostId.isBlank()) {
            val known = recipeDao.findBySourceUrl(linkCtx.url) ?: recipeDao.findBySourceUrl(url.orEmpty())
            if (known != null) return@coroutineScope known.id
        }

        // Fetch the video behind the link, so the user doesn't have to save it first.
        val downloaded = if (linkCtx != null && providedUris.isEmpty() && autoDownloadVideo) {
            downloadLinkVideo(linkCtx.url, linkCtx.platform, settings.videoExtractorEndpoint, onProgress)
        } else null
        val mediaUris = if (downloaded != null) listOf(downloaded.uri) else providedUris

        // A bare Instagram/TikTok link whose page was blocked holds nothing to extract.
        if (linkCtx != null && linkCtx.isSocialVideo && mediaUris.isEmpty() && !linkCtx.hasUsefulText &&
            inputTextOrUrl.replace(typedUrl.orEmpty(), "").trim().length < MIN_TYPED_RECIPE_CHARS
        ) {
            throw LinkContentUnavailableException(linkCtx.platform, linkCtx.url)
        }

        // Keep a copy of the video and stills from it while the recipe is being read.
        val staging = async(Dispatchers.IO) { if (keepMedia) mediaStore.stage(mediaUris) else null }
        try {
            val attachments = mutableListOf<MediaAttachment>()
            try {
                val (images, clips) = mediaUris.partition { mediaProcessor.describe(it).kind == MediaKind.IMAGE }
                for (uri in clips.take(MAX_CLIPS)) {
                    attachments.addAll(prepareMedia(uri, settings.geminiApiKey.trim(), attachments, onProgress))
                }
                // Room left in the request after any video or sound sent inline.
                val used = attachments.sumOf { it.base64Data.length }
                attachments.addAll(prepareImages(images, (MAX_INLINE_IMAGE_CHARS - used).coerceAtLeast(2_000_000), onProgress))
            } finally {
                audioExtractor.clearCache()
            }
            val youtubeId = linkCtx?.takeIf { it.platform == "YouTube" }?.let { SocialLinks.youtubeVideoId(it.url) }
            if (attachments.isEmpty() && youtubeId != null) {
                onProgress(ExtractionProgress("جاري جلب لقطات من فيديو YouTube…"))
                attachments.addAll(linkFetcher.youtubeFrames(youtubeId))
            }
            if (attachments.isEmpty() && linkCtx?.thumbnailAttachment != null) {
                attachments.add(linkCtx.thumbnailAttachment)
            }

            onProgress(
                ExtractionProgress(
                    if (attachments.any { it.hasSound }) {
                        "جاري الاستماع إلى الصوت وقراءة النصوص واستخراج الوصفة…"
                    } else {
                        "جاري قراءة المحتوى واستخراج الوصفة…"
                    }
                )
            )
            val extracted = try {
                geminiExtractor.extractSingleRecipe(
                    apiKey = settings.geminiApiKey,
                    model = settings.geminiModel,
                    rawText = inputTextOrUrl,
                    linkContext = linkCtx,
                    mediaAttachments = attachments,
                    sourcePostId = sourcePostId,
                    pastedCaption = pastedCaption
                ).let { if (hasCaption) withCaptionSource(it, typedUrl) else it }
            } catch (e: SourceUnreadableException) {
                // Nothing usable came from the link: offer the other ways in, right in the sheet.
                if (linkCtx != null && providedUris.isEmpty()) throw LinkContentUnavailableException(linkCtx.platform, linkCtx.url, e.message)
                throw e
            } catch (e: GeminiEmptyResponseException) {
                if (linkCtx != null && providedUris.isEmpty() && e.isSourceProblem) {
                    throw LinkContentUnavailableException(linkCtx.platform, linkCtx.url, e.message)
                }
                throw e
            }

            rememberWorkingModel(settings.geminiModel)
            onProgress(ExtractionProgress("جاري حفظ الوصفة…"))
            val id = saveExtractedRecipe(extracted)
            onProgress(ExtractionProgress("جاري تجهيز صورة الطبق والمقطع…"))
            val staged = staging.await()
            ensureDishPhoto(id, mediaUris, linkCtx?.thumbnailUrl.orEmpty(), staged?.bestFrame)
            staged?.let {
                val origin = when {
                    downloaded != null -> "تنزيل تلقائي من ${linkCtx?.platform ?: "الرابط"}"
                    else -> "ملف من الجهاز أو مشاركة إلى التطبيق"
                }
                val saved = recipeDao.getRecipeById(id)?.recipe
                mediaStore.commit(
                    it, id,
                    MediaSource(
                        origin = origin,
                        sourceUrl = saved?.sourceUrl ?: linkCtx?.url.orEmpty(),
                        sourcePostId = saved?.sourcePostId.orEmpty(),
                        platform = saved?.sourcePlatform ?: linkCtx?.platform.orEmpty(),
                        recipeTitle = saved?.titleAr.orEmpty()
                    )
                )
            }
            id
        } catch (e: Throwable) {
            staging.cancel()
            discardStaging(staging)
            throw e
        } finally {
            // The recipe keeps its own copy; the download itself isn't needed any more.
            videoDownloader.delete(downloaded)
        }
    }

    /**
     * Finds and downloads the video of a shared link: first from the data the site serves
     * openly, then by letting a hidden browser play the post. Null when the site keeps it private.
     */
    private suspend fun downloadLinkVideo(
        url: String,
        platform: String,
        extractorEndpoint: String,
        onProgress: (ExtractionProgress) -> Unit
    ): DownloadedVideo? {
        // YouTube is only fetched through the user's extractor server; captions cover it otherwise.
        if (extractorEndpoint.isBlank() && !videoDownloader.canTry(url)) return null
        val name = if (platform == "Instagram" || platform == "TikTok") "فيديو $platform" else "الفيديو"
        val progress: (Float?) -> Unit = { f ->
            val pct = f?.let { " ${(it * 100).toInt()}٪" }.orEmpty()
            onProgress(ExtractionProgress("جاري تنزيل $name…$pct", f))
        }
        return try {
            // The user's own extractor server, when set, is the most dependable way.
            val viaExtractor = if (extractorEndpoint.isNotBlank()) {
                onProgress(ExtractionProgress("جاري طلب $name من خادم التنزيل…"))
                videoDownloader.download(url, videoDownloader.resolveWithExtractor(extractorEndpoint, url), progress)
            } else null
            if (viaExtractor != null) return viaExtractor
            if (!videoDownloader.canTry(url)) return null
            onProgress(ExtractionProgress("جاري البحث عن $name…"))
            videoDownloader.download(url, videoDownloader.resolve(url), progress)
                ?: run {
                    // Plain web pages rarely hide a video behind the player; only social posts are worth it.
                    if (platform != "Instagram" && platform != "TikTok") return null
                    onProgress(ExtractionProgress("جاري فتح المنشور لتنزيل $name…"))
                    val sniffed = videoSniffer.find(url) ?: return null
                    videoDownloader.download(url, listOf(sniffed), progress)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun discardStaging(staging: kotlinx.coroutines.Deferred<StagedMedia?>) {
        if (staging.isCompleted && !staging.isCancelled) {
            try {
                mediaStore.discard(staging.getCompleted())
            } catch (_: Exception) {
            }
        }
    }

    // ---- Cooking reference media (video copy and stills) ----

    suspend fun loadRecipeMedia(recipeId: Long): RecipeMedia = mediaStore.load(recipeId)

    /** Keeps a video or photos with an existing recipe, e.g. a reel downloaded later. */
    suspend fun attachRecipeMedia(recipeId: Long, uris: List<Uri>): RecipeMedia? {
        val staged = mediaStore.stage(uris) ?: return null
        val current = recipeDao.getRecipeById(recipeId)?.recipe?.thumbnailUri.orEmpty()
        if (current.isBlank()) {
            staged.bestFrame?.let { imageStore.saveFromFile(it) }?.let { recipeDao.setThumbnail(recipeId, it) }
        }
        val recipe = recipeDao.getRecipeById(recipeId)?.recipe
        return mediaStore.commit(
            staged, recipeId,
            MediaSource(
                origin = "أُرفق لاحقاً من الجهاز",
                sourceUrl = recipe?.sourceUrl.orEmpty(),
                sourcePostId = recipe?.sourcePostId.orEmpty(),
                platform = recipe?.sourcePlatform.orEmpty(),
                recipeTitle = recipe?.titleAr.orEmpty()
            )
        )
    }

    /**
     * Looks again for a clip of this recipe that the app already has: media set aside after a
     * backup restore or duplicate cleanup, or a download of its link still in the cache.
     * Returns a short Arabic report.
     */
    suspend fun recheckRecipeMedia(recipeId: Long): String {
        val recipe = recipeDao.getRecipeById(recipeId)?.recipe ?: return "لم تُعثر على الوصفة."
        val before = mediaStore.load(recipeId)
        if (before.video != null) {
            mediaStore.ensureSource(recipeId, sourceFor(recipe, "محفوظ على الجهاز"))
            return "المقطع محفوظ على الجهاز ويعمل."
        }
        if (mediaStore.recoverFromOrphans(recipeId, recipe.sourceUrl, recipe.sourcePostId, recipe.titleAr)) {
            return "عُثر على مقطع محفوظ سابقاً لهذه الوصفة وأُعيد ربطه."
        }
        val cached = videoDownloader.cachedClipFor(recipe.sourceUrl)
        if (cached != null) {
            val staged = mediaStore.stage(listOf(cached.uri))
            if (staged != null) {
                mediaStore.commit(staged, recipeId, sourceFor(recipe, "تنزيل سابق من ${recipe.sourcePlatform.ifBlank { "الرابط" }}"))
                videoDownloader.delete(cached)
                return "عُثر على مقطع منزّل سابقاً من رابط الوصفة وحُفظ معها."
            }
        }
        return when {
            before.hasStills -> "لا يوجد مقطع محفوظ، لكن لقطات الوصفة موجودة. يمكنك إرفاق المقطع من الجهاز."
            recipe.sourceUrl.isNotBlank() -> "لا يوجد مقطع محفوظ لهذه الوصفة. افتح الرابط واحفظ المقطع ثم أرفقه، أو استخدم تحسين وتكميل الوصفة."
            else -> "لا يوجد مقطع محفوظ لهذه الوصفة على الجهاز."
        }
    }

    /** At start: links set-aside clips back to recipes and records the source of older media. */
    suspend fun relinkAllMedia() {
        for (rw in recipeDao.getAllSnapshot()) {
            val r = rw.recipe
            val media = mediaStore.load(r.id)
            if (media.video == null) {
                mediaStore.recoverFromOrphans(r.id, r.sourceUrl, r.sourcePostId, r.titleAr)
            } else if (media.source == null) {
                mediaStore.ensureSource(r.id, sourceFor(r, "محفوظ على الجهاز"))
            }
        }
    }

    private fun sourceFor(r: com.example.data.local.RecipeEntity, origin: String) = MediaSource(
        origin = origin,
        sourceUrl = r.sourceUrl,
        sourcePostId = r.sourcePostId,
        platform = r.sourcePlatform,
        recipeTitle = r.titleAr
    )

    // ---- "تحسين وتكميل الوصفة" ----

    /** Normalized keys of the recipe's current ingredients. */
    suspend fun loadRecipeIngredientNames(recipeId: Long): Set<String> =
        recipeDao.getRecipeById(recipeId)?.ingredients.orEmpty()
            .map { it.normalizedKey.ifBlank { IngredientNormalizer.normalizeKey(it.nameAr) } }.toSet()

    /** Asks for a completed version of the recipe; nothing is saved until [applyCompletion]. */
    suspend fun completeRecipe(recipeId: Long): CompletedRecipe {
        val rw = recipeDao.getRecipeById(recipeId) ?: throw IllegalStateException("لم تُعثر على الوصفة.")
        val settings = settingsStore.getSnapshot()
        val r = rw.recipe
        val steps = runCatching {
            val arr = org.json.JSONArray(r.stepsJson)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
        val result = geminiExtractor.completeRecipe(
            apiKey = settings.geminiApiKey,
            model = settings.geminiModel,
            titleAr = r.titleAr,
            summaryAr = r.summaryAr,
            servings = r.servings,
            ingredients = rw.ingredients,
            steps = steps,
            sourceText = r.extractedVisualText
        )
        rememberWorkingModel(settings.geminiModel)
        return result
    }

    /**
     * Saves the completed recipe in place: same id, photo, media and history. Added ingredients
     * are marked estimated and added steps are remembered, so both show flagged until reviewed.
     */
    /**
     * Saves a recipe from a pasted caption or comment. Gemini reads it when a key is set (amounts
     * copied exactly, groups kept); otherwise, or if that fails, the caption is read offline.
     * The link, if any, is stored only as the recipe's source.
     */
    private suspend fun extractFromCaption(
        caption: String,
        inputTextOrUrl: String,
        sourcePostId: String,
        onProgress: (ExtractionProgress) -> Unit
    ): Long {
        val settings = settingsStore.getSnapshot()
        val typedUrl = linkFetcher.extractFirstUrl(inputTextOrUrl)
        val sourceUrl = typedUrl?.let { SocialLinks.normalize(it) }.orEmpty()
        if (sourceUrl.isNotBlank() && sourcePostId.isBlank()) {
            recipeDao.findBySourceUrl(sourceUrl)?.let { return it.id }
        }
        val local = CaptionParser.parse(caption)
        val extracted = if (settings.geminiApiKey.isNotBlank()) {
            onProgress(ExtractionProgress("جاري قراءة الكابشن واستخراج الوصفة…"))
            try {
                val result = geminiExtractor.extractSingleRecipe(
                    apiKey = settings.geminiApiKey,
                    model = settings.geminiModel,
                    rawText = "",
                    linkContext = null,
                    sourcePostId = sourcePostId,
                    pastedCaption = caption
                )
                rememberWorkingModel(settings.geminiModel)
                withCaptionSource(result, typedUrl).let { keepCaptionSections(it, local) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!local.looksLikeRecipe) throw e
                captionRecipe(local, typedUrl, sourcePostId)
            }
        } else {
            require(local.looksLikeRecipe) {
                "لم أجد مكونات واضحة في النص الملصوق. الصق الكابشن كاملاً بالمكونات والخطوات، أو أضف مفتاح Gemini من الإعدادات."
            }
            captionRecipe(local, typedUrl, sourcePostId)
        }
        onProgress(ExtractionProgress("جاري حفظ الوصفة…"))
        return saveExtractedRecipe(extracted)
    }

    /** The pasted text, not the link, is what the recipe was read from. */
    private fun withCaptionSource(result: ExtractedRecipeResult, typedUrl: String?): ExtractedRecipeResult {
        val url = typedUrl?.let { SocialLinks.normalize(it) }.orEmpty()
        return result.copy(
            recipe = result.recipe.copy(
                sourceUrl = url.ifBlank { result.recipe.sourceUrl },
                sourcePlatform = if (url.isNotBlank()) linkFetcher.detectPlatform(url) else "نص ملصوق"
            )
        )
    }

    /**
     * Gemini sometimes flattens the groups. When the caption had groups and the answer has none,
     * each ingredient takes the group of the caption line it came from, matched by position.
     */
    private fun keepCaptionSections(result: ExtractedRecipeResult, local: CaptionParser.Parsed): ExtractedRecipeResult {
        if (local.sections.isEmpty() || result.ingredients.any { it.section.isNotBlank() }) return result
        if (result.ingredients.size != local.ingredients.size) return result
        val ings = result.ingredients.mapIndexed { i, ing -> ing.copy(section = local.ingredients[i].section) }
        return result.copy(ingredients = ings)
    }

    /** A recipe built from the caption alone, offline. */
    private fun captionRecipe(local: CaptionParser.Parsed, typedUrl: String?, sourcePostId: String): ExtractedRecipeResult {
        val url = typedUrl?.let { SocialLinks.normalize(it) }.orEmpty()
        val ings = local.ingredients.mapIndexed { i, line ->
            val sanitized = HalalSanitizer.sanitizeIngredient(line.name, "", local.title)
            RecipeIngredientEntity(
                recipeId = 0L,
                nameAr = sanitized.nameAr,
                normalizedKey = sanitized.normalizedKey,
                quantity = line.quantity.takeIf { it > 0.0 } ?: 1.0,
                unit = line.unit.ifBlank { "حبة" },
                isEstimated = !line.hasAmount,
                halalNote = sanitized.halalNote,
                sortOrder = i,
                section = line.section
            )
        }
        val steps = local.steps.map { HalalSanitizer.sanitizeStepText(it, local.title).first }
        val recipe = RecipeEntity(
            titleAr = local.title.ifBlank { "وصفة من كابشن" },
            summaryAr = "",
            sourcePlatform = if (url.isNotBlank()) linkFetcher.detectPlatform(url) else "نص ملصوق",
            sourceUrl = url,
            sourcePostId = sourcePostId,
            sourceLanguage = if (local.title.any { it in 'a'..'z' || it in 'A'..'Z' }) "الإنجليزية" else "العربية",
            difficultyScore = 3,
            difficultyLabelAr = "سهل",
            prepTimeMinutes = 10,
            cookTimeMinutes = 15,
            totalTimeMinutes = 25,
            servings = 2,
            hasEstimatedQuantities = ings.any { it.isEstimated },
            hasHalalSubstitutions = ings.any { it.halalNote.isNotBlank() },
            halalSubstitutionSummaryAr = "",
            stepsJson = org.json.JSONArray().apply { steps.forEach { put(it) } }.toString(),
            substitutionsJson = "[]",
            extractedVisualText = "",
            dishNameEn = ""
        )
        return ExtractedRecipeResult(recipe, ings)
    }

    suspend fun applyCompletion(recipeId: Long, completed: CompletedRecipe): Boolean {
        val rw = recipeDao.getRecipeById(recipeId) ?: return false
        val old = rw.recipe
        val oldSteps = runCatching {
            val arr = org.json.JSONArray(old.stepsJson)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
        // Never lose content: a shorter answer is ignored, and an original ingredient the answer
        // dropped is kept as it was.
        if (completed.steps.size < oldSteps.size || completed.ingredients.isEmpty()) return false
        // Compared by merge key, so "زيت للقلي" folded into "زيت نباتي" counts as kept, not dropped
        // (re-adding it would double the amount).
        val newKeys = completed.ingredients.map { com.example.domain.IngredientConsolidator.mergeKey(it.nameAr) }.toSet()
        val keptOriginals = rw.ingredients.sortedBy { it.sortOrder }
            .filter { com.example.domain.IngredientConsolidator.mergeKey(it.nameAr) !in newKeys }
        // A section the answer left out comes back from the original line.
        val oldSections = rw.ingredients.filter { it.section.isNotBlank() }
            .associate { com.example.domain.IngredientConsolidator.mergeKey(it.nameAr) to it.section }
        val ingredients = (completed.ingredients.mapIndexed { i, ing ->
            RecipeIngredientEntity(
                recipeId = recipeId,
                nameAr = ing.nameAr,
                normalizedKey = IngredientNormalizer.normalizeKey(ing.nameAr),
                quantity = ing.quantity,
                unit = ing.unit,
                isEstimated = ing.isEstimated || ing.isAdded,
                halalNote = ing.halalNote,
                sortOrder = i,
                section = ing.section.ifBlank { oldSections[com.example.domain.IngredientConsolidator.mergeKey(ing.nameAr)].orEmpty() }
            )
        } + keptOriginals.map { it.copy(id = 0) })
        val stepsJson = org.json.JSONArray().apply { completed.steps.forEach { put(it.first) } }.toString()
        val addedJson = org.json.JSONArray().apply { completed.steps.filter { it.second }.forEach { put(it.first) } }.toString()
        recipeDao.replaceRecipeContent(
            old.copy(
                stepsJson = stepsJson,
                completedStepsJson = addedJson,
                hasEstimatedQuantities = old.hasEstimatedQuantities || ingredients.any { it.isEstimated },
                isVerified = false,
                summaryAr = old.summaryAr
            ),
            ingredients
        )
        return true
    }

    /**
     * Which recipes "تصحيح وتكميل الوجبات" covers. Recipes already completed (or checked and left
     * as they were) are skipped by every choice except [ALL], so the count goes down as it works.
     */
    enum class CompletionScope { INCOMPLETE, UNPROCESSED, STUCK, ALL }

    data class CompletionCandidate(
        val id: Long,
        val title: String,
        val isVerified: Boolean,
        val incomplete: Boolean,
        val status: Int = com.example.data.local.BatchStatus.NONE
    )

    /** The user's own recipes with whether each looks incomplete, for the batch completion. */
    suspend fun completionCandidates(): List<CompletionCandidate> =
        recipeDao.getAllSnapshot().filter { !it.recipe.isSuggested }.map { rw ->
            val steps = runCatching {
                val arr = org.json.JSONArray(rw.recipe.stepsJson)
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
            val report = com.example.domain.RecipeQualityCheck.check(
                rw.ingredients.map { com.example.domain.RecipeQualityCheck.Ingredient(it.nameAr, it.isEstimated) },
                steps
            )
            CompletionCandidate(
                id = rw.recipe.id,
                title = rw.recipe.titleAr,
                isVerified = rw.recipe.isVerified,
                incomplete = com.example.domain.RecipeQualityCheck.needsCompletion(rw.ingredients.size, steps, report),
                status = rw.recipe.batchStatus
            )
        }

    fun selectForCompletion(all: List<CompletionCandidate>, scope: CompletionScope, includeVerified: Boolean) =
        BatchSelection.select(all, scope, includeVerified)

    suspend fun setBatchStatus(recipeId: Long, status: Int) = recipeDao.setBatchStatus(recipeId, status)


    /** Uses one of the recipe's stills as its dish photo. */
    suspend fun setRecipePhotoFromFile(recipeId: Long, file: File): Boolean {
        val saved = imageStore.saveFromFile(file) ?: return false
        replaceThumbnail(recipeId, saved)
        return true
    }

    /** Uses the frame of the saved video at [timeMs] as the dish photo. */
    suspend fun setRecipePhotoFromVideo(recipeId: Long, timeMs: Long): Boolean {
        val frame = mediaStore.frameAt(recipeId, timeMs) ?: return false
        val saved = try {
            imageStore.saveBitmap(frame)
        } finally {
            frame.recycle()
        }
        if (saved == null) return false
        replaceThumbnail(recipeId, saved)
        return true
    }

    suspend fun videoFrameAt(recipeId: Long, timeMs: Long, maxSide: Int = 640) =
        mediaStore.frameAt(recipeId, timeMs, maxSide)

    suspend fun deleteRecipeVideo(recipeId: Long) = mediaStore.deleteVideo(recipeId)

    suspend fun pruneRecipeMedia() = mediaStore.pruneExcept(recipeDao.allRecipeIds().toSet())

    suspend fun deleteRecipeImage(recipeId: Long, file: File) = mediaStore.deleteImage(recipeId, file)

    private suspend fun replaceThumbnail(recipeId: Long, saved: String) {
        val old = recipeDao.getRecipeById(recipeId)?.recipe?.thumbnailUri.orEmpty()
        recipeDao.setThumbnail(recipeId, saved)
        synchronized(photoLookupTried) { photoLookupTried.add(recipeId) }
        deletePhotoIfUnused(old)
    }

    // ---- Dish photos ----

    /**
     * Gives a recipe a photo if it has none: the picked image or a frame of the picked video,
     * then the video's cover image, then a real photo of the dish found online (TheMealDB or
     * Wikipedia, else a dish made with the same main ingredient). Best effort.
     */
    suspend fun ensureDishPhoto(
        recipeId: Long,
        mediaUris: List<Uri> = emptyList(),
        coverUrl: String = "",
        bestFrame: File? = null
    ) {
        try {
            val full = recipeDao.getRecipeById(recipeId) ?: return
            val recipe = full.recipe
            if (recipe.thumbnailUri.isNotBlank()) return
            val (images, others) = mediaUris.partition { uri ->
                context.contentResolver.getType(uri).orEmpty().startsWith("image/")
            }
            // A still from the clip that shows the food beats the cover, which is often the cook's face.
            val photo = images.firstNotNullOfOrNull { imageStore.saveFromLocal(it) }
                ?: bestFrame?.let { imageStore.saveFromFile(it) }
                ?: others.firstNotNullOfOrNull { imageStore.saveFromLocal(it) }
                ?: coverUrl.takeIf { it.isNotBlank() }?.let { imageStore.saveFromUrl(it) }
                ?: photoFinder.findPhotoUrl(
                    recipe.dishNameEn,
                    recipe.titleAr,
                    full.ingredients.sortedBy { it.sortOrder }.map { it.nameAr }
                )?.let { imageStore.saveFromUrl(it) }
            if (photo != null) recipeDao.setThumbnail(recipeId, photo)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The card shows a placeholder instead.
        }
    }

    private val photoLookupTried = mutableSetOf<Long>()

    /** Looks up photos for recipes that still have none (once per app session). */
    suspend fun fillMissingDishPhotos() {
        val pending = recipeDao.findWithoutPhoto().filter { synchronized(photoLookupTried) { photoLookupTried.add(it.id) } }
        for (recipe in pending) ensureDishPhoto(recipe.id)
    }

    /** The user picked their own photo for a recipe. */
    suspend fun setRecipePhoto(recipeId: Long, uri: Uri): Boolean {
        val saved = imageStore.saveFromLocal(uri) ?: return false
        replaceThumbnail(recipeId, saved)
        return true
    }

    suspend fun removeRecipePhoto(recipeId: Long) {
        val old = recipeDao.getRecipeById(recipeId)?.recipe?.thumbnailUri.orEmpty()
        // Remember the choice, so no photo is looked up for it again.
        recipeDao.setThumbnail(recipeId, RecipeImageStore.NO_PHOTO)
        synchronized(photoLookupTried) { photoLookupTried.add(recipeId) }
        deletePhotoIfUnused(old)
    }

    private suspend fun deletePhotoIfUnused(uri: String) {
        if (uri.isNotBlank() && !RecipeImageStore.isNoPhoto(uri) && recipeDao.countUsingThumbnail(uri) == 0) imageStore.delete(uri)
    }

    // ---- App-suggested recipes ("وصفات مقترحة") ----

    /** Adds the built-in starter suggestions once per list version. */
    suspend fun ensureBuiltInSuggestions() {
        if (settingsStore.builtInSuggestionsVersion() >= BuiltInSuggestions.VERSION) return
        for (s in BuiltInSuggestions.ALL) {
            if (recipeDao.findBySourcePostId(s.recipe.sourcePostId) == null) {
                recipeDao.insertRecipeWithIngredients(s.recipe, s.ingredients)
            }
        }
        settingsStore.setBuiltInSuggestionsVersion(BuiltInSuggestions.VERSION)
    }

    /**
     * Asks Gemini for new Halal recipes (from [availableIngredients], a free-form [request] such
     * as "أكلات هندية بالدجاج", or both) and adds them to "وصفات مقترحة"; returns how many were
     * added. New recipes arrive this way without an app update.
     */
    suspend fun generateSuggestions(availableIngredients: List<String>, request: String = "", count: Int = 4): Int {
        val settings = settingsStore.getSnapshot()
        require(settings.geminiApiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val existing = recipeDao.suggestedTitles()
        val profile = settingsStore.tasteProfile.first()
        val suggestions = geminiExtractor.suggestRecipes(
            apiKey = settings.geminiApiKey,
            model = settings.geminiModel,
            availableIngredients = availableIngredients,
            avoidTitles = existing,
            count = count,
            request = request,
            tasteHint = TasteProfiler.promptHint(profile)
        )
        rememberWorkingModel(settings.geminiModel)
        val known = existing.map { it.trim() }.toMutableSet()
        val newIds = mutableListOf<Long>()
        for (s in suggestions) {
            if (!known.add(s.recipe.titleAr.trim())) continue
            newIds += recipeDao.insertRecipeWithIngredients(
                s.recipe.copy(
                    isSuggested = true,
                    sourcePlatform = "مقترحة من التطبيق",
                    sourcePostId = "ai:" + UUID.randomUUID().toString()
                ),
                s.ingredients
            )
        }
        for (id in newIds) ensureDishPhoto(id)
        return newIds.size
    }

    // ---- AI chef ----

    suspend fun chefReply(history: List<ChefTurn>, message: String): ChefReply {
        val settings = settingsStore.getSnapshot()
        require(settings.geminiApiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val pantry = pantryDao.getAllPantrySnapshot().filter { it.status != PantryStatus.OUT && it.quantity > 0.001 }.map { it.nameAr }
        val reply = geminiExtractor.chefReply(
            apiKey = settings.geminiApiKey,
            model = settings.geminiModel,
            history = history,
            message = message,
            pantry = pantry,
            tasteHint = TasteProfiler.promptHint(settingsStore.tasteProfile.first())
        )
        rememberWorkingModel(settings.geminiModel)
        return reply
    }

    /** A real photo address for a dish the chef described (not saved yet), or null. */
    suspend fun findDishPhotoUrl(dishNameEn: String, titleAr: String, ingredientNames: List<String>): String? =
        try {
            photoFinder.findPhotoUrl(dishNameEn, titleAr, ingredientNames)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /**
     * Saves a recipe from the chef chat straight into "وصفاتي" (saving it twice returns the same
     * recipe). [photoUrl] is the photo already shown in the chat, if any.
     */
    suspend fun saveChefRecipe(result: ExtractedRecipeResult, photoUrl: String?): Long {
        val key = "chef:" + IngredientCatalog.fold(result.recipe.titleAr).replace(' ', '_') + ":" +
            result.ingredients.joinToString("|") { IngredientCatalog.fold(it.nameAr) }.hashCode()
        recipeDao.findBySourcePostId(key)?.let { return it.id }
        val id = recipeDao.insertRecipeWithIngredients(
            result.recipe.copy(
                id = 0,
                isSuggested = false,
                sourcePlatform = "الشيف الذكي",
                sourcePostId = key,
                createdAt = System.currentTimeMillis()
            ),
            result.ingredients.map { it.copy(id = 0, recipeId = 0) }
        )
        val saved = photoUrl?.takeIf { it.isNotBlank() }?.let { imageStore.saveFromUrl(it) }
        if (saved != null) recipeDao.setThumbnail(id, saved) else ensureDishPhoto(id)
        recordTaste(TasteEvent.SAVED, id)
        return id
    }

    /** Adds what a saved recipe still needs (given the pantry) to the shopping list. */
    suspend fun addRecipeMissingToShopping(recipeId: Long): Int {
        val detail = observeRecipeDetail(recipeId).first() ?: return 0
        return addMissingToShoppingList(detail.pantryMatch, detail.data.recipe.titleAr)
    }

    /**
     * Adds a full supermarket cart from the chef to the shopping list, grouped by store
     * section. Non-Halal items are never added. Returns how many items were added.
     */
    suspend fun addCartToShopping(sections: List<CartSection>): Int {
        var added = 0
        for (section in sections) {
            for (item in section.items) {
                val sanitized = HalalSanitizer.sanitizeIngredient(item.nameAr)
                if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) continue
                addOrMergeShoppingItem(
                    nameAr = sanitized.nameAr,
                    normalizedKey = sanitized.normalizedKey,
                    quantity = max(0.1, item.quantity),
                    unit = item.unit.ifBlank { "حبة" },
                    recipeId = null,
                    recipeTitleAr = "قسم: ${section.sectionAr}",
                    halalNote = sanitized.halalNote
                )
                added++
            }
        }
        return added
    }

    /** Looks up an unknown ingredient or store item with Gemini. */
    suspend fun lookupGroceryItem(query: String): GroceryLookup {
        val settings = settingsStore.getSnapshot()
        val result = geminiExtractor.lookupGroceryItem(settings.geminiApiKey, settings.geminiModel, query)
        rememberWorkingModel(settings.geminiModel)
        return result
    }

    // ---- Taste profile ("ملف ذائقتك") ----

    /** Learns from something the user did with a recipe. Never fails the action itself. */
    suspend fun recordTaste(event: TasteEvent, recipeId: Long) {
        try {
            val recipe = recipeDao.getRecipeById(recipeId) ?: return
            val names = recipe.ingredients.map { it.nameAr }
            settingsStore.updateTasteProfile { TasteProfiler.record(it, event, names, recipe.recipe.difficultyScore) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /**
     * Copies a suggested recipe into "وصفاتي". The suggestion stays where it is; saving the same
     * suggestion again returns the existing copy.
     */
    suspend fun saveSuggestionToMyRecipes(suggestionId: Long): Long {
        val source = recipeDao.getRecipeById(suggestionId)
            ?: throw IllegalStateException("الوصفة غير موجودة.")
        val copyKey = savedCopyKey(source.recipe)
        recipeDao.findBySourcePostId(copyKey)?.let { return it.id }
        val copy = source.recipe.copy(
            id = 0,
            isSuggested = false,
            sourcePostId = copyKey,
            cookedCount = 0,
            isFavorite = false,
            thumbnailUri = source.recipe.thumbnailUri.takeIf { it.isNotBlank() }
                ?.let { if (RecipeImageStore.isNoPhoto(it)) it else imageStore.duplicate(it) }.orEmpty(),
            createdAt = System.currentTimeMillis()
        )
        return recipeDao.insertRecipeWithIngredients(copy, source.ingredients.map { it.copy(id = 0) })
    }

    /** Marks a copy in "وصفاتي" with the suggestion it came from. */
    fun savedCopyKey(recipe: com.example.data.local.RecipeEntity): String =
        "saved-from:" + recipe.sourcePostId.ifBlank { "id-${recipe.id}" }

    /**
     * Prepares media so the upload stays small:
     * - images are downscaled JPEGs;
     * - small videos/audio (up to 8 MB) are sent inline as they are;
     * - larger videos are split on the device into their audio track (copied without
     *   re-encoding, usually ~1 MB per minute) plus a few downscaled frames for on-screen
     *   text, instead of uploading the whole video file;
     * - the full video is uploaded only if its sound cannot be copied out.
     */
    /**
     * Encodes many screenshots or step photos a few at a time, smaller when there are many,
     * so the request stays within what the model accepts in one go. Each keeps its number so
     * the steps stay in order.
     */
    private suspend fun prepareImages(
        uris: List<Uri>,
        inlineBudget: Int,
        onProgress: (ExtractionProgress) -> Unit
    ): List<MediaAttachment> = coroutineScope {
        if (uris.isEmpty()) return@coroutineScope emptyList()
        val picked = uris.take(MAX_IMAGES)
        val side = when {
            picked.size <= 8 -> 1280
            picked.size <= 20 -> 1024
            else -> 832
        }
        val out = mutableListOf<MediaAttachment>()
        var budget = inlineBudget
        var done = 0
        onProgress(ExtractionProgress("جاري تجهيز الصور (0 من ${picked.size})…", 0f))
        for (batch in picked.chunked(3)) {
            val encoded = batch.map { uri ->
                async(Dispatchers.IO) { mediaProcessor.encodeImageUri(uri, maxDimension = side, quality = 80) }
            }.awaitAll()
            for (att in encoded) {
                done++
                if (att == null || att.base64Data.length > budget) continue
                budget -= att.base64Data.length
                out += att.copy(label = "صورة $done من ${picked.size}")
            }
            onProgress(ExtractionProgress("جاري تجهيز الصور ($done من ${picked.size})…", done.toFloat() / picked.size))
        }
        out
    }

    private suspend fun prepareMedia(
        uri: Uri,
        apiKey: String,
        alreadyAttached: List<MediaAttachment>,
        onProgress: (ExtractionProgress) -> Unit
    ): List<MediaAttachment> = withContext(Dispatchers.IO) {
        val info = mediaProcessor.describe(uri)
        if (info.kind != MediaKind.VIDEO && info.kind != MediaKind.AUDIO) {
            onProgress(ExtractionProgress("جاري تجهيز الصورة…"))
            return@withContext mediaProcessor.processUri(uri)
        }
        val canInlineSound = alreadyAttached.none { it.hasSound && it.fileUri == null }
        if (canInlineSound) {
            mediaProcessor.encodeInlineIfSmall(uri, info)?.let { return@withContext listOf(it) }
        }

        if (info.kind == MediaKind.AUDIO) {
            return@withContext listOf(
                uploadToGemini(apiKey, "جاري رفع المقطع الصوتي", onProgress, "المقطع الصوتي كاملاً") {
                    fileUploader.upload(apiKey, uri, info.mimeType, info.sizeBytes, it)
                }
            )
        }

        // Large video: pull out the sound track and the frames in parallel.
        onProgress(ExtractionProgress("جاري استخراج الصوت ولقطات الشاشة من الفيديو…"))
        val (audioOutcome, frames) = coroutineScope {
            val audio = async { audioExtractor.extract(uri) }
            val frames = async {
                mediaProcessor.extractVideoKeyframes(uri, maxDimension = 768, quality = 72)
            }
            audio.await() to frames.await()
        }

        when (audioOutcome) {
            is AudioTrackExtractor.Outcome.Extracted -> {
                val audio = audioOutcome.audio
                try {
                    val label = "الصوت الكامل للفيديو"
                    val soundPart = (if (canInlineSound) {
                        mediaProcessor.encodeFileInline(audio.file, audio.mimeType, label)
                    } else null) ?: uploadToGemini(apiKey, "جاري رفع صوت الفيديو", onProgress, label) {
                        fileUploader.upload(apiKey, audio.file, audio.mimeType, it)
                    }
                    listOf(soundPart) + frames
                } finally {
                    audio.file.delete()
                }
            }
            AudioTrackExtractor.Outcome.NoAudioTrack -> frames.ifEmpty {
                throw IllegalStateException("تعذر قراءة هذا الفيديو. جرّب ملفاً آخر.")
            }
            AudioTrackExtractor.Outcome.Unsupported -> try {
                // Unusual audio codec: fall back to uploading the whole video.
                listOf(
                    uploadToGemini(apiKey, "جاري رفع الفيديو", onProgress, "الفيديو كاملاً") {
                        fileUploader.upload(apiKey, uri, info.mimeType, info.sizeBytes, it)
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Without the upload the model can still read on-screen text from frames.
                frames.ifEmpty { throw e }
            }
        }
    }

    private suspend fun uploadToGemini(
        apiKey: String,
        message: String,
        onProgress: (ExtractionProgress) -> Unit,
        label: String,
        upload: suspend ((Float) -> Unit) -> GeminiFileUploader.UploadedFile
    ): MediaAttachment {
        onProgress(ExtractionProgress("$message…", 0f))
        val uploaded = upload { fraction ->
            if (fraction >= 1f) {
                onProgress(ExtractionProgress("تمت عملية الرفع، جاري تجهيز الملف على Gemini…"))
            } else {
                onProgress(ExtractionProgress("$message… ${(fraction * 100).toInt()}٪", fraction))
            }
        }
        return MediaAttachment(mimeType = uploaded.mimeType, fileUri = uploaded.uri, label = label)
    }

    /** If the saved model failed and a fallback answered, make the fallback the new default. */
    suspend fun rememberWorkingModel(savedModel: String) {
        val working = geminiExtractor.lastWorkingModel ?: return
        if (working != savedModel) settingsStore.saveGeminiModel(working)
    }

    suspend fun saveExtractedRecipe(extracted: ExtractedRecipeResult): Long {
        val r = extracted.recipe
        if (r.sourcePostId.isNotBlank()) {
            recipeDao.findBySourcePostId(r.sourcePostId)?.let { return it.id }
        }
        if (r.sourceUrl.isNotBlank()) {
            recipeDao.findBySourceUrl(r.sourceUrl)?.let { return it.id }
        }
        // The same recipe under a slightly different title or from another post.
        val existing = recipeDao.getAllSnapshot()
        val match = RecipeDeduplicator.findMatch(
            dedupeCandidate(r, extracted.ingredients),
            existing.map { it.toDedupeCandidate() }
        )
        if (match != null) {
            existing.firstOrNull { it.recipe.id == match.id }?.let {
                recipeDao.mergeDuplicateInto(it, r, extracted.ingredients)
            }
            return match.id
        }
        return recipeDao.insertRecipeWithIngredients(r, extracted.ingredients)
    }

    // ---- Duplicate recipes ----

    /** Copies of the same recipe in the user's lists; each group keeps its most complete copy. */
    suspend fun findDuplicateRecipes(): List<DuplicateGroup> =
        RecipeDeduplicator.groups(recipeDao.getAllSnapshot().map { it.toDedupeCandidate() })

    /**
     * Deletes the extra copies, keeping the most complete one of each recipe. The kept copy
     * takes over a photo, saved video, favorite mark and cooking count it lacked.
     * Returns how many recipes were deleted.
     */
    /**
     * Merges duplicate and variant ingredients in every saved recipe ("زيت للقلي" + "زيت ساخن"
     * → one "زيت نباتي"), tidies stage suffixes and typos, and keeps everything else as it is.
     * Returns how many recipes changed and how many rows were folded away.
     */
    suspend fun consolidateAllIngredients(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var recipes = 0
        var removedRows = 0
        for (rw in recipeDao.getAllSnapshot()) {
            val ordered = rw.ingredients.sortedBy { it.sortOrder }
            if (!com.example.domain.IngredientConsolidator.wouldChange(ordered)) continue
            val before = ordered.size
            recipeDao.replaceRecipeContent(rw.recipe, ordered)
            val after = recipeDao.getRecipeById(rw.recipe.id)?.ingredients?.size ?: before
            recipes++
            removedRows += (before - after).coerceAtLeast(0)
        }
        recipes to removedRows
    }

    suspend fun removeDuplicateRecipes(): Int {
        var removed = 0
        for (group in findDuplicateRecipes()) {
            val keepId = group.keep.id
            var keep = recipeDao.getRecipeById(keepId)?.recipe ?: continue
            for (dup in group.remove) {
                val copy = recipeDao.getRecipeById(dup.id)?.recipe ?: continue
                keep = keep.copy(
                    thumbnailUri = if (!hasRealPhoto(keep.thumbnailUri) && hasRealPhoto(copy.thumbnailUri)) copy.thumbnailUri else keep.thumbnailUri,
                    isFavorite = keep.isFavorite || copy.isFavorite,
                    cookedCount = maxOf(keep.cookedCount, copy.cookedCount),
                    createdAt = minOf(keep.createdAt, copy.createdAt),
                    sourceUrl = keep.sourceUrl.ifBlank { copy.sourceUrl },
                    // Keeps a saved suggestion linked to its saved copy.
                    sourcePostId = keep.sourcePostId.ifBlank { copy.sourcePostId },
                    dishNameEn = keep.dishNameEn.ifBlank { copy.dishNameEn }
                )
                recipeDao.updateRecipe(keep)
                mediaStore.adopt(copy.id, keepId)
                shoppingDao.moveToRecipe(copy.id, keepId)
                mealPlanDao.moveToRecipe(copy.id, keepId)
                deleteRecipe(copy.id)
                removed++
            }
        }
        return removed
    }

    suspend fun processTelegramBatchChunk(
        posts: List<TelegramPostInput>,
        mediaUriMap: Map<String, Uri>
    ): Map<String, Result<Long>> {
        val settings = settingsStore.getSnapshot()
        val toProcess = mutableListOf<TelegramPostInput>()
        val finalResults = linkedMapOf<String, Result<Long>>()

        // Skip posts that were already imported.
        for (post in posts) {
            val existingById = recipeDao.findBySourcePostId(post.postId)
            val existingByUrl = post.urls.firstOrNull()?.let { recipeDao.findBySourceUrl(it) }
            if (existingById != null) {
                finalResults[post.postId] = Result.success(existingById.id)
            } else if (existingByUrl != null) {
                finalResults[post.postId] = Result.success(existingByUrl.id)
            } else {
                toProcess.add(post)
            }
        }

        if (toProcess.isEmpty()) return finalResults

        // Posts with exported media files are extracted one by one with the media attached.
        val mediaPosts = toProcess.filter { post ->
            val fileName = post.mediaHint.substringAfterLast('/')
            fileName.isNotBlank() && fileName in mediaUriMap
        }
        val textOrLinkPosts = toProcess - mediaPosts.toSet()

        for (post in mediaPosts) {
            val fileName = post.mediaHint.substringAfterLast('/')
            val uri = mediaUriMap[fileName]
            try {
                val id = extractAndSaveSingleRecipe(
                    inputTextOrUrl = (post.rawText + " " + post.urls.joinToString(" ")).trim(),
                    mediaUris = listOfNotNull(uri),
                    sourcePostId = post.postId,
                    // A bulk import would fill the phone with video copies.
                    keepMedia = false
                )
                recordTaste(TasteEvent.IMPORTED, id)
                finalResults[post.postId] = Result.success(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finalResults[post.postId] = Result.failure(e)
            }
        }

        if (textOrLinkPosts.isNotEmpty()) {
            val batchOut = geminiExtractor.extractBatchRecipes(
                apiKey = settings.geminiApiKey,
                model = settings.geminiModel,
                posts = textOrLinkPosts,
                linkFetcher = linkFetcher
            )
            rememberWorkingModel(settings.geminiModel)
            batchOut.forEach { (postId, res) ->
                res.fold(
                    onSuccess = { extracted ->
                        val id = saveExtractedRecipe(extracted)
                        recordTaste(TasteEvent.IMPORTED, id)
                        finalResults[postId] = Result.success(id)
                    },
                    onFailure = { err ->
                        finalResults[postId] = Result.failure(err)
                    }
                )
            }
        }

        return finalResults
    }

    suspend fun parseTelegramUri(uri: Uri): TelegramParseSummary = telegramParser.parseUri(uri)

    suspend fun parseTelegramFolder(treeUri: Uri): TelegramParseSummary =
        telegramParser.parseFolderTree(treeUri)

    suspend fun toggleFavorite(recipeId: Long, current: Boolean) {
        recipeDao.setFavorite(recipeId, !current)
    }

    suspend fun deleteRecipe(recipeId: Long) {
        val photo = recipeDao.getRecipeById(recipeId)?.recipe?.thumbnailUri.orEmpty()
        recipeDao.deleteRecipeById(recipeId)
        deletePhotoIfUnused(photo)
        mediaStore.deleteAll(recipeId)
    }

    suspend fun updateIngredientQuantity(ingredient: RecipeIngredientEntity, newQuantity: Double, newUnit: String) {
        val recipe = recipeDao.getRecipeById(ingredient.recipeId) ?: return
        val updatedList = recipe.ingredients.map {
            if (it.id == ingredient.id) {
                it.copy(
                    quantity = max(0.01, newQuantity),
                    unit = IngredientNormalizer.normalizeUnit(newUnit),
                    isEstimated = false
                )
            } else it
        }
        val stillEstimated = updatedList.any { it.isEstimated }
        recipeDao.updateRecipe(recipe.recipe.copy(hasEstimatedQuantities = stillEstimated))
        recipeDao.insertIngredients(updatedList)
    }

    /**
     * Saves an edited ingredient. A renamed ingredient goes through the Halal check again, so
     * a typed non-Halal item still gets its substitute.
     */
    suspend fun updateIngredient(ingredient: RecipeIngredientEntity, newName: String, newQuantity: Double, newUnit: String) {
        val recipe = recipeDao.getRecipeById(ingredient.recipeId) ?: return
        val renamed = newName.isNotBlank() && newName.trim() != ingredient.nameAr
        val sanitized = if (renamed) HalalSanitizer.sanitizeIngredient(newName.trim(), "", recipe.recipe.titleAr) else null
        val updatedList = recipe.ingredients.map {
            if (it.id == ingredient.id) {
                it.copy(
                    nameAr = sanitized?.nameAr ?: it.nameAr,
                    normalizedKey = sanitized?.normalizedKey ?: it.normalizedKey,
                    halalNote = sanitized?.halalNote ?: it.halalNote,
                    quantity = max(0.01, newQuantity),
                    unit = IngredientNormalizer.normalizeUnit(newUnit),
                    isEstimated = false
                )
            } else it
        }
        recipeDao.updateRecipe(recipe.recipe.copy(hasEstimatedQuantities = updatedList.any { it.isEstimated }))
        recipeDao.insertIngredients(updatedList)
    }

    suspend fun deleteIngredient(ingredient: RecipeIngredientEntity) {
        recipeDao.deleteIngredientById(ingredient.id)
        val recipe = recipeDao.getRecipeById(ingredient.recipeId) ?: return
        recipeDao.updateRecipe(recipe.recipe.copy(hasEstimatedQuantities = recipe.ingredients.any { it.isEstimated }))
    }

    suspend fun addIngredient(recipeId: Long, name: String, quantity: Double, unit: String) {
        if (name.isBlank()) return
        val recipe = recipeDao.getRecipeById(recipeId) ?: return
        val sanitized = HalalSanitizer.sanitizeIngredient(name.trim(), "", recipe.recipe.titleAr)
        recipeDao.insertIngredients(
            listOf(
                RecipeIngredientEntity(
                    recipeId = recipeId,
                    nameAr = sanitized.nameAr,
                    normalizedKey = sanitized.normalizedKey,
                    quantity = max(0.01, quantity),
                    unit = IngredientNormalizer.normalizeUnit(unit),
                    halalNote = sanitized.halalNote,
                    sortOrder = (recipe.ingredients.maxOfOrNull { it.sortOrder } ?: -1) + 1
                )
            )
        )
    }

    /**
     * Adds what the recipe still needs at [factor] times its quantities (the serving scaler),
     * after taking off what the pantry already has.
     */
    suspend fun addMissingToShoppingList(
        match: RecipePantryMatch,
        recipeTitleAr: String,
        factor: Double = 1.0
    ): Int {
        var added = 0
        for (itemMatch in match.ingredientMatches) {
            val ing = itemMatch.ingredient
            val missing = scaledMissing(itemMatch, factor)
            if (missing <= 0.0) continue
            val sanitized = HalalSanitizer.sanitizeIngredient(ing.nameAr, ing.halalNote)
            if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) continue

            addOrMergeShoppingItem(
                nameAr = sanitized.nameAr,
                normalizedKey = sanitized.normalizedKey,
                quantity = max(0.1, ServingScaler.friendlyRound(missing, ing.unit)),
                unit = ing.unit,
                recipeId = match.recipeId,
                recipeTitleAr = recipeTitleAr,
                halalNote = sanitized.halalNote
            )
            added++
        }
        return added
    }

    /** What is still missing of one ingredient when the recipe is made at [factor] times. */
    private fun scaledMissing(m: IngredientStockMatch, factor: Double): Double {
        val ing = m.ingredient
        if (abs(factor - 1.0) < 1e-9) {
            return if (m.level == StockMatchLevel.AVAILABLE) 0.0 else m.missingQuantityInIngredientUnit
        }
        // A pinch or an unmeasured item that the pantry has is covered at any size.
        if (m.level == StockMatchLevel.AVAILABLE && m.availableQuantityInIngredientUnit >= ing.quantity &&
            (ing.unit == "رشة" || ing.quantity <= 0.0)
        ) return 0.0
        val needed = ing.quantity * factor
        return max(0.0, needed - m.availableQuantityInIngredientUnit).let { if (it < 0.01) 0.0 else it }
    }

    suspend fun addSingleIngredientToShoppingList(
        ing: RecipeIngredientEntity,
        quantityNeeded: Double,
        recipeTitleAr: String
    ) {
        val sanitized = HalalSanitizer.sanitizeIngredient(ing.nameAr, ing.halalNote)
        if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) return
        addOrMergeShoppingItem(
            nameAr = sanitized.nameAr,
            normalizedKey = sanitized.normalizedKey,
            quantity = max(0.1, quantityNeeded),
            unit = ing.unit,
            recipeId = ing.recipeId,
            recipeTitleAr = recipeTitleAr,
            halalNote = sanitized.halalNote
        )
    }

    suspend fun addManualShoppingItem(nameAr: String, quantity: Double, unit: String) {
        val sanitized = HalalSanitizer.sanitizeIngredient(nameAr)
        if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) return
        addOrMergeShoppingItem(
            nameAr = sanitized.nameAr,
            normalizedKey = sanitized.normalizedKey,
            quantity = max(0.1, quantity),
            unit = IngredientNormalizer.normalizeUnit(unit),
            recipeId = null,
            recipeTitleAr = MANUAL_TITLE,
            halalNote = sanitized.halalNote
        )
    }

    private suspend fun addOrMergeShoppingItem(
        nameAr: String,
        normalizedKey: String,
        quantity: Double,
        unit: String,
        recipeId: Long?,
        recipeTitleAr: String,
        halalNote: String
    ) {
        val cleanUnit = IngredientNormalizer.normalizeUnit(unit)
        val existing = shoppingDao.findPendingByKey(normalizedKey)
        if (existing != null) {
            val converted = IngredientNormalizer.convertQuantity(quantity, cleanUnit, existing.unit)
            if (converted != null) {
                val titles = existing.recipeTitleAr.split(TITLE_SEPARATOR).map { it.trim() }.filter { it.isNotBlank() }
                val sameRecipe = recipeTitleAr.isNotBlank() && recipeTitleAr != MANUAL_TITLE && recipeTitleAr in titles
                shoppingDao.updateShoppingItem(
                    existing.copy(
                        // The same recipe added again (or at more servings) raises the amount
                        // instead of doubling it; another recipe's need is added on top.
                        quantity = if (sameRecipe) max(existing.quantity, converted) else existing.quantity + converted,
                        recipeTitleAr = if (sameRecipe || recipeTitleAr.isBlank()) existing.recipeTitleAr
                        else (titles + recipeTitleAr).distinct().joinToString(TITLE_SEPARATOR),
                        halalNote = existing.halalNote.ifBlank { halalNote }
                    )
                )
                return
            }
        }
        shoppingDao.insertShoppingItem(
            ShoppingItemEntity(
                nameAr = nameAr,
                normalizedKey = normalizedKey,
                quantity = quantity,
                unit = cleanUnit,
                recipeId = recipeId,
                recipeTitleAr = recipeTitleAr,
                isPurchased = false,
                halalNote = halalNote
            )
        )
    }

    /** "تم الشراء": marks the item bought and adds its quantity to the pantry. */
    suspend fun markShoppingItemPurchased(item: ShoppingItemEntity, purchased: Boolean = true) {
        shoppingDao.updateShoppingItem(item.copy(isPurchased = purchased))
        if (purchased) {
            addQuantityToPantry(
                nameAr = item.nameAr,
                normalizedKey = item.normalizedKey,
                quantity = item.quantity,
                unit = item.unit
            )
        }
    }

    suspend fun addQuantityToPantry(
        nameAr: String,
        normalizedKey: String = IngredientNormalizer.normalizeKey(nameAr),
        quantity: Double,
        unit: String
    ) {
        val sanitized = HalalSanitizer.sanitizeIngredient(nameAr)
        val cleanUnit = IngredientNormalizer.normalizeUnit(unit)
        val existing = pantryDao.findByNormalizedKey(normalizedKey)
        if (existing != null) {
            val addedInExistingUnit = IngredientNormalizer.convertQuantity(quantity, cleanUnit, existing.unit)
                ?: quantity
            val newQty = max(0.0, existing.quantity + addedInExistingUnit)
            pantryDao.upsertPantryItem(
                existing.copy(
                    quantity = newQty,
                    status = IngredientNormalizer.computeStatus(newQty, existing.unit),
                    updatedAt = System.currentTimeMillis()
                )
            )
        } else {
            val cleanQty = max(0.0, quantity)
            pantryDao.upsertPantryItem(
                PantryItemEntity(
                    nameAr = sanitized.nameAr,
                    normalizedKey = normalizedKey,
                    quantity = cleanQty,
                    unit = cleanUnit,
                    status = IngredientNormalizer.computeStatus(cleanQty, cleanUnit),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun updatePantryItem(item: PantryItemEntity, newQty: Double, newUnit: String) {
        val cleanUnit = IngredientNormalizer.normalizeUnit(newUnit)
        val clamped = max(0.0, newQty)
        pantryDao.upsertPantryItem(
            item.copy(
                quantity = clamped,
                unit = cleanUnit,
                status = IngredientNormalizer.computeStatus(clamped, cleanUnit),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deletePantryItem(id: Long) = pantryDao.deletePantryItemById(id)

    suspend fun deleteShoppingItem(id: Long) = shoppingDao.deleteShoppingItemById(id)

    suspend fun clearPurchasedShopping() = shoppingDao.clearPurchased()

    /** "تم الطبخ": increments the cooked count and deducts the used quantities from the pantry. */
    suspend fun markRecipeAsCooked(recipeId: Long, factor: Double = 1.0): CookedDeductionSummary? {
        val recipeWithIng = recipeDao.getRecipeById(recipeId) ?: return null
        recipeDao.incrementCookedCount(recipeId)

        val updatedNames = mutableListOf<String>()
        for (ing in recipeWithIng.ingredients) {
            val key = ing.normalizedKey.ifBlank { IngredientNormalizer.normalizeKey(ing.nameAr) }
            val pantry = pantryDao.findByNormalizedKey(key) ?: continue
            if (pantry.quantity <= 0.0) continue

            val used = ing.quantity * factor
            val deductAmount = IngredientNormalizer.convertQuantity(
                quantity = used,
                fromUnit = ing.unit,
                toUnit = pantry.unit
            ) ?: if (ing.unit == "رشة") 0.0 else minOf(pantry.quantity, used)

            if (deductAmount > 0.0) {
                val remaining = max(0.0, pantry.quantity - deductAmount)
                pantryDao.upsertPantryItem(
                    pantry.copy(
                        quantity = remaining,
                        status = IngredientNormalizer.computeStatus(remaining, pantry.unit),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                updatedNames.add(pantry.nameAr)
            }
        }

        return CookedDeductionSummary(
            recipeTitleAr = recipeWithIng.recipe.titleAr,
            deductedCount = updatedNames.size,
            updatedItems = updatedNames
        )
    }

    /** "تمت المراجعة": the user checked the recipe against its source. */
    suspend fun setRecipeVerified(recipeId: Long, verified: Boolean) = recipeDao.setVerified(recipeId, verified)

    // ---- Weekly meal planner ----

    fun observeMealPlan(fromDay: Long, toDay: Long): Flow<List<MealPlanWithRecipe>> =
        mealPlanDao.observeRange(fromDay, toDay)

    suspend fun addToMealPlan(epochDay: Long, slot: String, recipeId: Long, servings: Int) {
        mealPlanDao.insert(MealPlanEntity(epochDay = epochDay, slot = slot, recipeId = recipeId, servings = servings.coerceIn(1, 50)))
    }

    suspend fun removeMealPlanEntry(id: Long) = mealPlanDao.deleteById(id)

    suspend fun setMealPlanServings(id: Long, servings: Int) = mealPlanDao.setServings(id, servings.coerceIn(1, 50))

    /**
     * Sends everything the planned meals between the two days still need to the shopping list:
     * the same item across recipes becomes one line, and what the pantry holds is taken off.
     * Returns how many lines were added or raised.
     */
    suspend fun addMealPlanMissingToShopping(fromDay: Long, toDay: Long): Int {
        val lines = mealPlanShoppingLines(fromDay, toDay)
        if (lines.isEmpty()) return 0
        val planTitle = "جدول الوجبات"
        for (line in lines) {
            addOrMergeShoppingItem(
                nameAr = line.name,
                normalizedKey = line.key,
                quantity = max(0.1, line.quantity),
                unit = line.unit,
                recipeId = null,
                recipeTitleAr = if (line.recipeTitles.size == 1) line.recipeTitles.first() else planTitle,
                halalNote = line.halalNote
            )
        }
        return lines.size
    }

    /** What the planned meals still need after the pantry, merged across recipes (also used for the cost preview). */
    suspend fun mealPlanShoppingLines(fromDay: Long, toDay: Long): List<ShoppingMerge.Line> {
        val entries = mealPlanDao.getRange(fromDay, toDay).filter { it.recipe != null }
        if (entries.isEmpty()) return emptyList()
        val needs = entries.flatMap { e ->
            val rw = e.recipe!!
            val factor = ServingScaler.factor(rw.recipe.servings, e.entry.servings)
            rw.ingredients.mapNotNull { ing ->
                val sanitized = HalalSanitizer.sanitizeIngredient(ing.nameAr, ing.halalNote)
                if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) return@mapNotNull null
                ShoppingMerge.Need(
                    key = ing.normalizedKey.ifBlank { sanitized.normalizedKey },
                    name = sanitized.nameAr,
                    quantity = if (ing.quantity <= 0.0) 1.0 else ing.quantity * factor,
                    unit = ing.unit,
                    recipeTitle = rw.recipe.titleAr,
                    halalNote = sanitized.halalNote
                )
            }
        }
        val pantry = pantryDao.getAllPantrySnapshot()
            .filter { it.status != PantryStatus.OUT }
            .map { ShoppingMerge.Stock(it.normalizedKey, it.quantity, it.unit) }
        return ShoppingMerge.merge(needs, pantry)
    }

    /** Saves a typed price on a shopping line and remembers it as that item's default. */
    suspend fun setShoppingPrice(item: ShoppingItemEntity, price: Double) {
        shoppingDao.setPrice(item.id, price.coerceAtLeast(0.0))
        com.example.domain.PriceEstimator.remember(price, item.quantity, item.unit)?.let {
            settingsStore.rememberPrice(item.normalizedKey, it)
        }
    }

    suspend fun exportBackup(uri: Uri): BackupRestoreResult = backupManager.exportToUri(uri)

    suspend fun importBackup(uri: Uri): BackupRestoreResult = backupManager.importFromUri(uri)

    private companion object {
        const val TITLE_SEPARATOR = "، "
        const val MANUAL_TITLE = "إضافة يدوية"
        /** Typed text at least this long is treated as a recipe even if the link was blocked. */
        const val MIN_TYPED_RECIPE_CHARS = 40
        /** Videos or sound clips read per recipe (each can be long). */
        const val MAX_CLIPS = 2
        /** Screenshots and step photos read per recipe. */
        const val MAX_IMAGES = 60
        /** About 14 MB of images inline, below the model's per-request limit. */
        const val MAX_INLINE_IMAGE_CHARS = 14_000_000
    }
}

/** Picks the recipes a batch completion covers; pure, so the dialog can count without a query. */
object BatchSelection {
    fun select(
        all: List<RecipeRepository.CompletionCandidate>,
        scope: RecipeRepository.CompletionScope,
        includeVerified: Boolean
    ) = all.filter { c ->
        val processed = com.example.data.local.BatchStatus.isProcessed(c.status)
        (includeVerified || !c.isVerified) && when (scope) {
            RecipeRepository.CompletionScope.INCOMPLETE -> c.incomplete && !processed
            RecipeRepository.CompletionScope.UNPROCESSED -> !processed
            RecipeRepository.CompletionScope.STUCK -> com.example.data.local.BatchStatus.isStuck(c.status)
            RecipeRepository.CompletionScope.ALL -> true
        }
    }
}
