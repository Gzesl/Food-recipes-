package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.WasfatiApp
import com.example.data.importer.TelegramParseSummary
import com.example.data.local.PantryItemEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.ShoppingItemEntity
import com.example.data.preferences.AppSettings
import com.example.data.repository.RecipeDisplayModel
import com.example.data.repository.RecipeRepository
import com.example.data.updater.ApkInstaller
import com.example.data.updater.GitHubUpdater
import com.example.data.updater.ReleaseInfo
import com.example.data.updater.UpdateCheckResult
import com.example.data.updater.UpdateCheckWorker
import com.example.data.local.PantryStatus
import com.example.domain.CookNowMatch
import com.example.domain.CookNowMatcher
import com.example.domain.CookNowResult
import com.example.domain.IngredientCatalog
import com.example.domain.RecipePantryMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RecipeFilter(val labelAr: String) {
    ALL("الكل"),
    VERY_EASY("سهل جداً"),
    EASY("سهل"),
    MEDIUM("متوسط"),
    HARD("صعب"),
    PANTRY_READY("متوفر بالمخزون"),
    HALAL_SUBS("بدائل حلال"),
    ESTIMATED("تقديرية")
}

enum class RecipeSortMode(val labelAr: String) {
    EASIEST_FIRST("الأسهل أولاً"),
    FASTEST_FIRST("الأسرع أولاً"),
    MOST_AVAILABLE("الأكثر توفراً"),
    NEWEST_FIRST("الأحدث")
}

/** "وصفاتي" holds the user's own recipes; "وصفات مقترحة" holds the app's suggestions. */
enum class RecipeSection(val labelAr: String) {
    MINE("وصفاتي"),
    SUGGESTED("وصفات مقترحة")
}

sealed interface SuggestionUiState {
    data object Idle : SuggestionUiState
    data object Generating : SuggestionUiState
    data class Error(val message: String) : SuggestionUiState
}

sealed interface ExtractionUiState {
    data object Idle : ExtractionUiState
    /** [progress] is 0..1 while a file is uploading, null for steps without a known size. */
    data class Extracting(val message: String, val progress: Float? = null) : ExtractionUiState
    data class Success(val recipeId: Long, val titleAr: String) : ExtractionUiState
    data class Error(val message: String) : ExtractionUiState
}

sealed interface BulkImportUiState {
    data object Idle : BulkImportUiState
    data class Preview(val summary: TelegramParseSummary) : BulkImportUiState
    data class Running(
        val fileName: String,
        val total: Int,
        val processed: Int,
        val succeeded: Int,
        val failed: Int,
        val isPaused: Boolean = false,
        val currentPreview: String = ""
    ) : BulkImportUiState
    data class Completed(
        val fileName: String,
        val total: Int,
        val succeeded: Int,
        val failed: Int,
        val errors: List<String>
    ) : BulkImportUiState
    data class Error(val message: String) : BulkImportUiState
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String) : UpdateUiState
    data class Available(val release: ReleaseInfo) : UpdateUiState
    /** [progress] is 0..1, or negative when the total size is unknown. */
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateUiState
    data class ReadyToInstall(val release: ReleaseInfo) : UpdateUiState
    data class NeedsInstallPermission(val release: ReleaseInfo) : UpdateUiState
    data class Error(val message: String, val release: ReleaseInfo? = null) : UpdateUiState
}

sealed interface ApiTestUiState {
    data object Idle : ApiTestUiState
    data object Testing : ApiTestUiState
    data class Success(val message: String) : ApiTestUiState
    data class Error(val message: String) : ApiTestUiState
}

data class PendingSharePayload(
    val text: String = "",
    val mediaUris: List<Uri> = emptyList()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: RecipeRepository =
        (application as WasfatiApp).repository

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(RecipeFilter.ALL)
    val selectedFilter: StateFlow<RecipeFilter> = _selectedFilter.asStateFlow()

    // Recipes are listed easiest-first unless the user picks another order.
    private val _sortMode = MutableStateFlow(RecipeSortMode.EASIEST_FIRST)
    val sortMode: StateFlow<RecipeSortMode> = _sortMode.asStateFlow()

    private val _recipeSection = MutableStateFlow(RecipeSection.MINE)
    val recipeSection: StateFlow<RecipeSection> = _recipeSection.asStateFlow()

    private val _suggestionState = MutableStateFlow<SuggestionUiState>(SuggestionUiState.Idle)
    val suggestionState: StateFlow<SuggestionUiState> = _suggestionState.asStateFlow()

    private val _extractionState = MutableStateFlow<ExtractionUiState>(ExtractionUiState.Idle)
    val extractionState: StateFlow<ExtractionUiState> = _extractionState.asStateFlow()

    private val _bulkImportState = MutableStateFlow<BulkImportUiState>(BulkImportUiState.Idle)
    val bulkImportState: StateFlow<BulkImportUiState> = _bulkImportState.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _apiTestState = MutableStateFlow<ApiTestUiState>(ApiTestUiState.Idle)
    val apiTestState: StateFlow<ApiTestUiState> = _apiTestState.asStateFlow()

    private val _pendingShare = MutableStateFlow<PendingSharePayload?>(null)
    val pendingShare: StateFlow<PendingSharePayload?> = _pendingShare.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private var bulkJob: Job? = null
    private var bulkPaused = false

    val allRecipes: StateFlow<List<RecipeDisplayModel>> =
        repository.observeRecipesWithPantryMatch()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Recipe counts per section, for the tab labels. */
    val sectionCounts: StateFlow<Map<RecipeSection, Int>> = allRecipes
        .map { list ->
            mapOf(
                RecipeSection.MINE to list.count { !it.data.recipe.isSuggested },
                RecipeSection.SUGGESTED to list.count { it.data.recipe.isSuggested }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /** Suggestions that already have a copy in "وصفاتي" (by their copy key). */
    val savedSuggestionKeys: StateFlow<Set<String>> = allRecipes
        .map { list ->
            list.filter { !it.data.recipe.isSuggested }
                .map { it.data.recipe.sourcePostId }
                .filter { it.startsWith("saved-from:") }
                .toSet()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun savedCopyKey(recipe: com.example.data.local.RecipeEntity): String = repository.savedCopyKey(recipe)

    val filteredRecipes: StateFlow<List<RecipeDisplayModel>> = combine(
        allRecipes,
        _searchQuery,
        _selectedFilter,
        _sortMode,
        _recipeSection
    ) { list, query, filter, sort, section ->
        val q = query.trim().lowercase()
        val filtered = list.filter { item ->
            if (item.data.recipe.isSuggested != (section == RecipeSection.SUGGESTED)) return@filter false
            val r = item.data.recipe
            val matchesQuery = q.isBlank() ||
                r.titleAr.lowercase().contains(q) ||
                r.summaryAr.lowercase().contains(q) ||
                item.data.ingredients.any { it.nameAr.lowercase().contains(q) }

            val matchesFilter = when (filter) {
                RecipeFilter.ALL -> true
                RecipeFilter.VERY_EASY -> r.difficultyScore <= 2
                RecipeFilter.EASY -> r.difficultyScore in 3..4
                RecipeFilter.MEDIUM -> r.difficultyScore in 5..7
                RecipeFilter.HARD -> r.difficultyScore >= 8
                RecipeFilter.PANTRY_READY -> item.pantryMatch.totalCount > 0 && item.pantryMatch.missingCount == 0
                RecipeFilter.HALAL_SUBS -> r.hasHalalSubstitutions
                RecipeFilter.ESTIMATED -> r.hasEstimatedQuantities
            }
            matchesQuery && matchesFilter
        }

        when (sort) {
            RecipeSortMode.EASIEST_FIRST -> filtered.sortedWith(
                compareBy<RecipeDisplayModel> { it.data.recipe.difficultyScore }
                    .thenBy { it.data.recipe.totalTimeMinutes }
                    .thenByDescending { it.data.recipe.createdAt }
            )
            RecipeSortMode.FASTEST_FIRST -> filtered.sortedWith(
                compareBy<RecipeDisplayModel> { it.data.recipe.totalTimeMinutes }
                    .thenBy { it.data.recipe.difficultyScore }
            )
            RecipeSortMode.MOST_AVAILABLE -> filtered.sortedWith(
                compareByDescending<RecipeDisplayModel> { it.pantryMatch.readinessRatio }
                    .thenBy { it.data.recipe.difficultyScore }
            )
            RecipeSortMode.NEWEST_FIRST -> filtered.sortedByDescending { it.data.recipe.createdAt }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pantryItems: StateFlow<List<PantryItemEntity>> =
        repository.observePantryItems()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shoppingItems: StateFlow<List<ShoppingItemEntity>> =
        repository.observeShoppingItems()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingShoppingCount: StateFlow<Int> =
        repository.observePendingShoppingCount()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val settings: StateFlow<AppSettings> =
        repository.settingsStore.settingsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    suspend fun settingsSnapshot(): AppSettings = repository.settingsStore.getSnapshot()

    fun observeRecipeDetail(recipeId: Long) = repository.observeRecipeDetail(recipeId)

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFilterSelected(filter: RecipeFilter) {
        _selectedFilter.value = filter
    }

    fun onSortModeSelected(mode: RecipeSortMode) {
        _sortMode.value = mode
    }

    fun onSectionSelected(section: RecipeSection) {
        _recipeSection.value = section
    }

    // ---- Suggested recipes ----

    fun saveSuggestionToMyRecipes(suggestionId: Long, onSaved: (Long) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val id = repository.saveSuggestionToMyRecipes(suggestionId)
                _snackbarEvents.tryEmit("تم حفظ الوصفة في (وصفاتي) ✓")
                onSaved(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر حفظ الوصفة.")
            }
        }
    }

    /** Asks Gemini for new suggestions based on the picked ingredients and pantry stock. */
    fun generateSuggestions() {
        if (_suggestionState.value is SuggestionUiState.Generating) return
        viewModelScope.launch {
            _suggestionState.value = SuggestionUiState.Generating
            try {
                val names = availableIngredientNames()
                val added = repository.generateSuggestions(names)
                _suggestionState.value = SuggestionUiState.Idle
                _recipeSection.value = RecipeSection.SUGGESTED
                _snackbarEvents.tryEmit(
                    if (added > 0) "أضيفت $added وصفات إلى (وصفات مقترحة)" else "لم تُضف وصفات جديدة، جرّب مكونات أخرى."
                )
            } catch (e: CancellationException) {
                _suggestionState.value = SuggestionUiState.Idle
                throw e
            } catch (e: Exception) {
                _suggestionState.value = SuggestionUiState.Error(e.localizedMessage ?: "تعذر اقتراح وصفات.")
            }
        }
    }

    fun clearSuggestionError() {
        _suggestionState.value = SuggestionUiState.Idle
    }

    private fun availableIngredientNames(): List<String> {
        val picked = cookNowSelection.value.mapNotNull { IngredientCatalog.BY_ID[it]?.nameAr }
        val stock = pantryItems.value.filter { it.status != PantryStatus.OUT }.map { it.nameAr }
        return (picked + stock).distinct()
    }

    // ---- Dish photos ----

    fun setRecipePhoto(recipeId: Long, uri: Uri) {
        viewModelScope.launch {
            val ok = repository.setRecipePhoto(recipeId, uri)
            _snackbarEvents.tryEmit(if (ok) "تم تحديث صورة الطبق" else "تعذر قراءة الصورة المختارة.")
        }
    }

    fun removeRecipePhoto(recipeId: Long) {
        viewModelScope.launch { repository.removeRecipePhoto(recipeId) }
    }

    // ---- "وش أقدر أطبخ؟" ----

    val cookNowSelection: StateFlow<Set<String>> = repository.settingsStore.cookNowSelection
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val cookNowAssumeStaples: StateFlow<Boolean> = repository.settingsStore.cookNowAssumeStaples
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Catalog items that are ticked because they are in the pantry. */
    val pantryChoiceIds: StateFlow<Set<String>> by lazy {
        pantryItems
            .map { items ->
                items.filter { it.status != PantryStatus.OUT && it.quantity > 0.001 }
                    .flatMap { IngredientCatalog.choicesForPantryItem(it) }
                    .toSet()
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    }

    val cookNowResult: StateFlow<CookNowResult> by lazy {
        combine(allRecipes, cookNowSelection, pantryItems, cookNowAssumeStaples) { recipes, selected, pantry, staples ->
            CookNowMatcher.match(recipes.map { it.data }, selected, pantry, staples)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CookNowResult(emptyList(), emptyList()))
    }

    fun toggleCookNowChoice(id: String) {
        val next = cookNowSelection.value.let { if (id in it) it - id else it + id }
        viewModelScope.launch { repository.settingsStore.saveCookNowSelection(next) }
    }

    fun clearCookNowSelection() {
        viewModelScope.launch { repository.settingsStore.saveCookNowSelection(emptySet()) }
    }

    fun setCookNowAssumeStaples(enabled: Boolean) {
        viewModelScope.launch { repository.settingsStore.setCookNowAssumeStaples(enabled) }
    }

    /** Adds the one or two missing ingredients of a recipe to the shopping list. */
    fun addCookNowMissingToShopping(match: CookNowMatch) {
        viewModelScope.launch {
            match.missing.forEach { ing ->
                repository.addSingleIngredientToShoppingList(ing, ing.quantity, match.recipe.recipe.titleAr)
            }
            _snackbarEvents.tryEmit("أضيفت المكونات الناقصة إلى قائمة المقاضي")
        }
    }

    fun setPendingShare(payload: PendingSharePayload?) {
        _pendingShare.value = payload
    }

    fun resetExtractionState() {
        _extractionState.value = ExtractionUiState.Idle
    }

    private var extractionJob: Job? = null

    val isExtracting: Boolean get() = extractionJob?.isActive == true

    fun extractSingleRecipe(inputTextOrUrl: String, mediaUris: List<Uri>) {
        if (inputTextOrUrl.isBlank() && mediaUris.isEmpty()) {
            _extractionState.value = ExtractionUiState.Error("يرجى إدخال رابط فيديو أو نص الوصفة أو إرفاق ملف.")
            return
        }
        if (isExtracting) return
        _extractionState.value = ExtractionUiState.Extracting(
            if (mediaUris.isNotEmpty()) {
                "جاري تجهيز الفيديو/الصور…"
            } else {
                "جاري جلب بيانات الرابط وقراءة الوصفة بالذكاء الاصطناعي..."
            }
        )
        extractionJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            try {
                val id = repository.extractAndSaveSingleRecipe(inputTextOrUrl, mediaUris) { step ->
                    // Progress can arrive from upload threads; ignore it once cancelled.
                    if (job?.isActive == true && extractionJob === job) {
                        _extractionState.value = ExtractionUiState.Extracting(step.message, step.fraction)
                    }
                }
                val savedTitle = allRecipes.value.firstOrNull { it.data.recipe.id == id }?.data?.recipe?.titleAr
                    ?: "الوصفة الجديدة"
                _extractionState.value = ExtractionUiState.Success(id, savedTitle)
                _snackbarEvents.tryEmit("تم حفظ الوصفة وترتيبها حسب السهولة ✓")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _extractionState.value = ExtractionUiState.Error(
                    e.localizedMessage ?: "حدث خطأ أثناء استخراج الوصفة."
                )
            } finally {
                if (extractionJob === job) extractionJob = null
            }
        }
    }

    /** Stops the running extraction, including any upload in progress. */
    fun cancelExtraction() {
        val job = extractionJob ?: return
        extractionJob = null
        job.cancel()
        _extractionState.value = ExtractionUiState.Idle
        _snackbarEvents.tryEmit("تم إلغاء استخراج الوصفة")
    }

    fun previewTelegramFile(uri: Uri) {
        viewModelScope.launch {
            try {
                val summary = repository.parseTelegramUri(uri)
                if (summary.posts.isEmpty()) {
                    _bulkImportState.value = BulkImportUiState.Error(
                        "لم يتم العثور على منشورات وصفات أو روابط صالحة داخل (${summary.fileName})."
                    )
                } else {
                    _bulkImportState.value = BulkImportUiState.Preview(summary)
                }
            } catch (e: Exception) {
                _bulkImportState.value = BulkImportUiState.Error(
                    e.localizedMessage ?: "تعذر قراءة ملف تيليجرام."
                )
            }
        }
    }

    fun previewTelegramFolder(treeUri: Uri) {
        viewModelScope.launch {
            try {
                val summary = repository.parseTelegramFolder(treeUri)
                if (summary.posts.isEmpty()) {
                    _bulkImportState.value = BulkImportUiState.Error(
                        "لم يتم العثور على ملفات result.json أو messages.html تحتوي على وصفات في المجلد."
                    )
                } else {
                    _bulkImportState.value = BulkImportUiState.Preview(summary)
                }
            } catch (e: Exception) {
                _bulkImportState.value = BulkImportUiState.Error(
                    e.localizedMessage ?: "تعذر قراءة مجلد تيليجرام."
                )
            }
        }
    }

    fun startBulkImport(summary: TelegramParseSummary) {
        bulkJob?.cancel()
        bulkPaused = false
        bulkJob = viewModelScope.launch {
            val total = summary.posts.size
            var processed = 0
            var succeeded = 0
            var failed = 0
            val errors = mutableListOf<String>()

            // Five posts per request keeps prompts small while still importing large exports quickly.
            val chunks = summary.posts.chunked(5)
            for (chunk in chunks) {
                while (bulkPaused) {
                    _bulkImportState.value = BulkImportUiState.Running(
                        fileName = summary.fileName,
                        total = total,
                        processed = processed,
                        succeeded = succeeded,
                        failed = failed,
                        isPaused = true,
                        currentPreview = "متوقف مؤقتاً..."
                    )
                    delay(400)
                }

                val previewText = chunk.firstOrNull()?.rawText?.take(60).orEmpty()
                _bulkImportState.value = BulkImportUiState.Running(
                    fileName = summary.fileName,
                    total = total,
                    processed = processed,
                    succeeded = succeeded,
                    failed = failed,
                    isPaused = false,
                    currentPreview = previewText
                )

                try {
                    val resMap = repository.processTelegramBatchChunk(chunk, summary.mediaUriMap)
                    chunk.forEach { post ->
                        processed++
                        val r = resMap[post.postId]
                        if (r != null && r.isSuccess) {
                            succeeded++
                        } else {
                            failed++
                            val msg = r?.exceptionOrNull()?.localizedMessage ?: "خطأ غير معروف"
                            if (errors.size < 25) {
                                errors.add("${post.postId}: $msg")
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A missing or rejected API key fails every chunk, so stop instead of retrying.
                    if (e.message?.contains("API", ignoreCase = true) == true &&
                        (e.message?.contains("مفتاح") == true || e.message?.contains("401") == true || e.message?.contains("403") == true)
                    ) {
                        _bulkImportState.value = BulkImportUiState.Error(e.message ?: "خطأ في مفتاح API")
                        return@launch
                    }
                    processed += chunk.size
                    failed += chunk.size
                    if (errors.size < 25) {
                        errors.add(e.localizedMessage ?: "فشل دفعة")
                    }
                }

                // Short pause between requests to stay under Gemini rate limits.
                delay(350)
            }

            _bulkImportState.value = BulkImportUiState.Completed(
                fileName = summary.fileName,
                total = total,
                succeeded = succeeded,
                failed = failed,
                errors = errors
            )
            _snackbarEvents.tryEmit("اكتمل استيراد $succeeded وصفة بنجاح")
        }
    }

    fun togglePauseBulkImport() {
        bulkPaused = !bulkPaused
    }

    fun cancelBulkImport() {
        bulkJob?.cancel()
        bulkPaused = false
        _bulkImportState.value = BulkImportUiState.Idle
    }

    fun clearBulkImportState() {
        _bulkImportState.value = BulkImportUiState.Idle
    }

    fun toggleFavorite(recipeId: Long, current: Boolean) {
        viewModelScope.launch { repository.toggleFavorite(recipeId, current) }
    }

    fun deleteRecipe(recipeId: Long) {
        viewModelScope.launch {
            repository.deleteRecipe(recipeId)
            _snackbarEvents.tryEmit("تم حذف الوصفة")
        }
    }

    fun updateIngredientQuantity(ing: RecipeIngredientEntity, newQty: Double, newUnit: String) {
        viewModelScope.launch {
            repository.updateIngredientQuantity(ing, newQty, newUnit)
            _snackbarEvents.tryEmit("تم تحديث مقدار (${ing.nameAr})")
        }
    }

    fun addMissingToShoppingList(match: RecipePantryMatch, recipeTitleAr: String) {
        viewModelScope.launch {
            val count = repository.addMissingToShoppingList(match, recipeTitleAr)
            val msg = if (count > 0) {
                "تمت إضافة $count مكون حلال ناقص إلى قائمة المقاضي"
            } else {
                "جميع مكونات هذه الوصفة متوفرة في مخزون المطبخ!"
            }
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun addSingleIngredientToShopping(ing: RecipeIngredientEntity, missingQty: Double, recipeTitleAr: String) {
        viewModelScope.launch {
            repository.addSingleIngredientToShoppingList(ing, missingQty, recipeTitleAr)
            _snackbarEvents.tryEmit("أضيف (${ing.nameAr}) إلى قائمة المقاضي")
        }
    }

    fun addManualShoppingItem(nameAr: String, quantity: Double, unit: String) {
        if (nameAr.isBlank()) return
        viewModelScope.launch {
            repository.addManualShoppingItem(nameAr, quantity, unit)
            _snackbarEvents.tryEmit("أضيف ($nameAr) إلى قائمة المقاضي")
        }
    }

    fun toggleShoppingPurchased(item: ShoppingItemEntity) {
        viewModelScope.launch {
            val next = !item.isPurchased
            repository.markShoppingItemPurchased(item, next)
            if (next) {
                _snackbarEvents.tryEmit("تم الشراء وأضيف (${item.nameAr}) لمخزون المطبخ ✓")
            }
        }
    }

    fun deleteShoppingItem(id: Long) {
        viewModelScope.launch { repository.deleteShoppingItem(id) }
    }

    fun clearPurchasedShopping() {
        viewModelScope.launch {
            repository.clearPurchasedShopping()
            _snackbarEvents.tryEmit("تم مسح المشتريات المكتملة")
        }
    }

    fun markRecipeAsCooked(recipeId: Long) {
        viewModelScope.launch {
            val summary = repository.markRecipeAsCooked(recipeId)
            if (summary != null) {
                val msg = if (summary.deductedCount > 0) {
                    "تم الطبخ! خُصمت كميات ${summary.deductedCount} مكونات من مخزون المطبخ."
                } else {
                    "تم تسجيل طبخ (${summary.recipeTitleAr}) بنجاح!"
                }
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun addOrUpdatePantryItem(nameAr: String, quantity: Double, unit: String) {
        if (nameAr.isBlank()) return
        viewModelScope.launch {
            repository.addQuantityToPantry(nameAr = nameAr, quantity = quantity, unit = unit)
            _snackbarEvents.tryEmit("تم حفظ ($nameAr) في مخزون المطبخ")
        }
    }

    fun adjustPantryItem(item: PantryItemEntity, newQty: Double, newUnit: String = item.unit) {
        viewModelScope.launch {
            repository.updatePantryItem(item, newQty, newUnit)
        }
    }

    fun deletePantryItem(id: Long) {
        viewModelScope.launch { repository.deletePantryItem(id) }
    }

    fun saveGeminiSettings(apiKey: String, model: String) {
        viewModelScope.launch {
            repository.settingsStore.saveGeminiConfig(apiKey, model)
            _apiTestState.value = ApiTestUiState.Idle
            _snackbarEvents.tryEmit("تم حفظ إعدادات Gemini API")
        }
    }

    fun testGeminiConnection(apiKey: String, model: String) {
        viewModelScope.launch {
            _apiTestState.value = ApiTestUiState.Testing
            repository.settingsStore.saveGeminiConfig(apiKey, model)
            val res = repository.geminiExtractor.testConnection(apiKey, model)
            if (res.isSuccess) repository.rememberWorkingModel(AppSettings.effectiveModel(model))
            _apiTestState.value = res.fold(
                onSuccess = { ApiTestUiState.Success(it) },
                onFailure = { ApiTestUiState.Error(it.localizedMessage ?: "فشل اختبار الاتصال") }
            )
        }
    }

    fun setPeriodicUpdatesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsStore.setPeriodicUpdateEnabled(enabled)
            UpdateCheckWorker.schedulePeriodicChecks(getApplication(), enabled)
        }
    }

    fun markNotificationPermissionAsked() {
        viewModelScope.launch { repository.settingsStore.markNotificationPermissionAsked() }
    }

    private val _openUpdateRequests = MutableStateFlow(false)
    /** Set when the app is opened from the "update available" notification. */
    val openUpdateRequests: StateFlow<Boolean> = _openUpdateRequests.asStateFlow()

    fun requestOpenUpdate() {
        _openUpdateRequests.value = true
        checkForUpdatesNow()
    }

    fun consumeOpenUpdateRequest() {
        _openUpdateRequests.value = false
    }

    private var downloadJob: Job? = null

    fun checkForUpdatesNow() {
        if (_updateState.value is UpdateUiState.Checking || _updateState.value is UpdateUiState.Downloading) return
        viewModelScope.launch {
            _updateState.value = UpdateUiState.Checking
            _updateState.value = when (val result = GitHubUpdater.checkLatestRelease()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    repository.settingsStore.recordUpdateCheck(result.release.tagName)
                    UpdateUiState.Available(result.release)
                }
                is UpdateCheckResult.UpToDate -> {
                    repository.settingsStore.recordUpdateCheck("")
                    ApkInstaller.clearDownloadedUpdate(getApplication())
                    UpdateUiState.UpToDate(result.currentVersion)
                }
                is UpdateCheckResult.Error -> UpdateUiState.Error(result.message)
            }
        }
    }

    fun downloadAndInstallUpdate(release: ReleaseInfo) {
        val url = release.apkDownloadUrl
        if (url.isNullOrBlank()) {
            _updateState.value = UpdateUiState.Error("لا يحتوي هذا الإصدار على ملف APK.", release)
            return
        }
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _updateState.value = UpdateUiState.Downloading(release, 0f)
            try {
                ApkInstaller.download(getApplication(), url, release.apkSizeBytes) { p ->
                    _updateState.value = UpdateUiState.Downloading(release, p)
                }
                _updateState.value = UpdateUiState.ReadyToInstall(release)
                installDownloadedUpdate(release)
            } catch (e: CancellationException) {
                _updateState.value = UpdateUiState.Available(release)
                throw e
            } catch (e: Exception) {
                _updateState.value = UpdateUiState.Error(
                    e.localizedMessage ?: "تعذر تحميل التحديث.",
                    release
                )
            }
        }
    }

    fun cancelUpdateDownload() {
        downloadJob?.cancel()
    }

    fun installDownloadedUpdate(release: ReleaseInfo) {
        val app = getApplication<Application>()
        if (!ApkInstaller.canInstallPackages(app)) {
            _updateState.value = UpdateUiState.NeedsInstallPermission(release)
            return
        }
        UpdateCheckWorker.cancelNotification(app)
        if (ApkInstaller.launchInstaller(app)) {
            _updateState.value = UpdateUiState.ReadyToInstall(release)
        } else {
            _updateState.value = UpdateUiState.Error("تعذر فتح مثبّت الحزم. أعد تحميل التحديث.", release)
        }
    }

    fun openInstallPermissionSettings() {
        ApkInstaller.openInstallPermissionSettings(getApplication())
    }

    /** Called when the user returns to the app, e.g. after granting the install permission. */
    fun onAppResumed() {
        val state = _updateState.value
        if (state is UpdateUiState.NeedsInstallPermission &&
            ApkInstaller.canInstallPackages(getApplication())
        ) {
            installDownloadedUpdate(state.release)
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val res = repository.exportBackup(uri)
                _snackbarEvents.tryEmit("تم تصدير ${res.recipesCount} وصفة و ${res.pantryCount} عنصر مخزون")
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "فشل تصدير النسخة الاحتياطية")
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val res = repository.importBackup(uri)
                _snackbarEvents.tryEmit("تمت استعادة ${res.recipesCount} وصفة و ${res.pantryCount} عنصر مخزون")
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "فشل استعادة النسخة الاحتياطية")
            }
        }
    }
}
