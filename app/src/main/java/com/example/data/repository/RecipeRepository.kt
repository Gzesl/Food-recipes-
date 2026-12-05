package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupRestoreResult
import com.example.data.importer.TelegramExportParser
import com.example.data.importer.TelegramParseSummary
import com.example.data.local.AppDatabase
import com.example.data.local.PantryItemEntity
import com.example.data.local.PantryStatus
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.RecipeWithIngredients
import com.example.data.local.ShoppingItemEntity
import com.example.data.media.MediaAttachment
import com.example.data.media.MediaKind
import com.example.data.media.VideoMediaProcessor
import com.example.data.network.ExtractedRecipeResult
import com.example.data.network.GeminiFileUploader
import com.example.data.network.GeminiRecipeExtractor
import com.example.data.network.LinkMetadataFetcher
import com.example.data.network.TelegramPostInput
import com.example.data.preferences.SettingsStore
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientNormalizer
import com.example.domain.PantryMatcher
import com.example.domain.RecipePantryMatch
import com.example.domain.StockMatchLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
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

class RecipeRepository(private val context: Context) {

    val db: AppDatabase = AppDatabase.getInstance(context)
    val settingsStore = SettingsStore(context)
    val linkFetcher = LinkMetadataFetcher()
    val mediaProcessor = VideoMediaProcessor(context)
    private val fileUploader = GeminiFileUploader(context)
    val geminiExtractor = GeminiRecipeExtractor()
    val telegramParser = TelegramExportParser(context)
    val backupManager = BackupManager(context, db)

    private val recipeDao = db.recipeDao()
    private val pantryDao = db.pantryDao()
    private val shoppingDao = db.shoppingDao()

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
        onProgress: (String) -> Unit = {}
    ): Long {
        val settings = settingsStore.getSnapshot()
        require(settings.geminiApiKey.isNotBlank()) {
            "لم يتم ضبط مفتاح Gemini API. يرجى إضافته من تبويب الإعدادات."
        }
        val url = linkFetcher.extractFirstUrl(inputTextOrUrl)
        val linkCtx = if (url != null) linkFetcher.fetchContext(url) else null

        val attachments = mutableListOf<MediaAttachment>()
        for (uri in mediaUris.take(4)) {
            attachments.addAll(prepareMedia(uri, settings.geminiApiKey.trim(), attachments, onProgress))
        }
        if (attachments.isEmpty() && linkCtx?.thumbnailAttachment != null) {
            attachments.add(linkCtx.thumbnailAttachment)
        }

        onProgress(
            if (attachments.any { it.hasSound }) {
                "جاري الاستماع إلى الصوت وقراءة النصوص واستخراج الوصفة…"
            } else {
                "جاري قراءة المحتوى واستخراج الوصفة…"
            }
        )
        val extracted = geminiExtractor.extractSingleRecipe(
            apiKey = settings.geminiApiKey,
            model = settings.geminiModel,
            rawText = inputTextOrUrl,
            linkContext = linkCtx,
            mediaAttachments = attachments,
            sourcePostId = sourcePostId
        )

        rememberWorkingModel(settings.geminiModel)
        return saveExtractedRecipe(extracted)
    }

    /**
     * Videos and audio are sent with their sound track: inline when small, otherwise through
     * the Gemini File API. Keyframes (no sound) are only used if the upload fails.
     */
    private suspend fun prepareMedia(
        uri: Uri,
        apiKey: String,
        alreadyAttached: List<MediaAttachment>,
        onProgress: (String) -> Unit
    ): List<MediaAttachment> = withContext(Dispatchers.IO) {
        val info = mediaProcessor.describe(uri)
        if (info.kind != MediaKind.VIDEO && info.kind != MediaKind.AUDIO) {
            return@withContext mediaProcessor.processUri(uri)
        }
        val noInlineSoundYet = alreadyAttached.none { it.hasSound && it.fileUri == null }
        if (noInlineSoundYet) {
            mediaProcessor.encodeInlineIfSmall(uri, info)?.let { return@withContext listOf(it) }
        }
        onProgress(
            if (info.kind == MediaKind.AUDIO) "جاري رفع المقطع الصوتي إلى Gemini…"
            else "جاري رفع الفيديو إلى Gemini للاستماع إلى الصوت…"
        )
        try {
            val uploaded = fileUploader.upload(apiKey, uri, info.mimeType, info.sizeBytes)
            listOf(
                MediaAttachment(
                    mimeType = uploaded.mimeType,
                    fileUri = uploaded.uri,
                    label = if (info.kind == MediaKind.AUDIO) "المقطع الصوتي كاملاً" else "الفيديو كاملاً"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (info.kind == MediaKind.AUDIO) throw e
            // Without the upload the model can still read on-screen text from frames.
            mediaProcessor.extractVideoKeyframes(uri).ifEmpty { throw e }
        }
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
        return recipeDao.insertRecipeWithIngredients(r, extracted.ingredients)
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
                    sourcePostId = post.postId
                )
                finalResults[post.postId] = Result.success(id)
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
        recipeDao.deleteRecipeById(recipeId)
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

    suspend fun addMissingToShoppingList(
        match: RecipePantryMatch,
        recipeTitleAr: String
    ): Int {
        var added = 0
        for (itemMatch in match.ingredientMatches) {
            if (itemMatch.level == StockMatchLevel.AVAILABLE) continue
            val ing = itemMatch.ingredient
            val sanitized = HalalSanitizer.sanitizeIngredient(ing.nameAr, ing.halalNote)
            if (HalalSanitizer.isExplicitlyNonHalal(sanitized.nameAr)) continue

            val qtyNeeded = max(0.1, itemMatch.missingQuantityInIngredientUnit)
            addOrMergeShoppingItem(
                nameAr = sanitized.nameAr,
                normalizedKey = sanitized.normalizedKey,
                quantity = qtyNeeded,
                unit = ing.unit,
                recipeId = match.recipeId,
                recipeTitleAr = recipeTitleAr,
                halalNote = sanitized.halalNote
            )
            added++
        }
        return added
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
            recipeTitleAr = "إضافة يدوية",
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
                shoppingDao.updateShoppingItem(
                    existing.copy(quantity = existing.quantity + converted)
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
    suspend fun markRecipeAsCooked(recipeId: Long): CookedDeductionSummary? {
        val recipeWithIng = recipeDao.getRecipeById(recipeId) ?: return null
        recipeDao.incrementCookedCount(recipeId)

        val updatedNames = mutableListOf<String>()
        for (ing in recipeWithIng.ingredients) {
            val key = ing.normalizedKey.ifBlank { IngredientNormalizer.normalizeKey(ing.nameAr) }
            val pantry = pantryDao.findByNormalizedKey(key) ?: continue
            if (pantry.quantity <= 0.0) continue

            val deductAmount = IngredientNormalizer.convertQuantity(
                quantity = ing.quantity,
                fromUnit = ing.unit,
                toUnit = pantry.unit
            ) ?: if (ing.unit == "رشة") 0.0 else minOf(pantry.quantity, ing.quantity)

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

    suspend fun exportBackup(uri: Uri): BackupRestoreResult = backupManager.exportToUri(uri)

    suspend fun importBackup(uri: Uri): BackupRestoreResult = backupManager.importFromUri(uri)
}
