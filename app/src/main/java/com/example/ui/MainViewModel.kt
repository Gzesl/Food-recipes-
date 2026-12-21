package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.WasfatiApp
import com.example.data.importer.TelegramParseSummary
import com.example.data.local.PantryItemEntity
import com.example.data.local.RecipeIngredientEntity
import com.example.data.local.ShoppingItemEntity
import com.example.data.preferences.AppSettings
import com.example.data.media.RecipeMedia
import com.example.data.repository.LinkContentUnavailableException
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
import com.example.domain.HalalSanitizer
import com.example.domain.IngredientCatalog
import com.example.domain.IngredientChoice
import com.example.domain.TasteEvent
import com.example.domain.TasteProfile
import com.example.domain.TasteProfiler
import com.example.data.network.CartSection
import com.example.data.network.ChefTurn
import com.example.data.network.ExtractedRecipeResult
import com.example.domain.RecipePantryMatch
import com.example.domain.PlanDays
import com.example.domain.ServingScaler
import com.example.data.cooking.CookingTimerAlarms
import com.example.data.local.MealPlanWithRecipe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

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
    data class Error(val message: String, val linkFallback: LinkFallback? = null) : ExtractionUiState
}

/** A blocked Instagram/TikTok link, offered other ways in instead of a dead end. */
data class LinkFallback(val platform: String, val url: String, val input: String)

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

sealed interface DuplicateUiState {
    data object Idle : DuplicateUiState
    data object Scanning : DuplicateUiState
    /** [copies] recipes would be deleted; [recipes] is how many recipes they are copies of. */
    data class Found(val copies: Int, val recipes: Int, val examples: List<String>) : DuplicateUiState
    data object Removing : DuplicateUiState
}

sealed interface ApiTestUiState {
    data object Idle : ApiTestUiState
    data object Testing : ApiTestUiState
    data class Success(val message: String) : ApiTestUiState
    data class Error(val message: String) : ApiTestUiState
}

/** A recipe the chef wrote in the chat; [savedId] is set once it is saved in "وصفاتي". */
data class ChefRecipe(
    val result: ExtractedRecipeResult,
    val photoUrl: String? = null,
    val savedId: Long? = null
)

data class ChefMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val recipes: List<ChefRecipe> = emptyList(),
    val cart: List<CartSection> = emptyList(),
    val cartAdded: Boolean = false
) {
    /** What the model sees of this message in later turns. */
    fun historyText(): String = buildString {
        append(text)
        if (recipes.isNotEmpty()) append("\n(الوصفات المقترحة: ${recipes.joinToString("، ") { it.result.recipe.titleAr }})")
        if (cart.isNotEmpty()) append("\n(عربة تسوق من ${cart.sumOf { it.items.size }} صنف في ${cart.size} أقسام)")
    }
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

    private val _duplicateState = MutableStateFlow<DuplicateUiState>(DuplicateUiState.Idle)
    val duplicateState: StateFlow<DuplicateUiState> = _duplicateState.asStateFlow()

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
                repository.recordTaste(TasteEvent.SAVED, suggestionId)
                _snackbarEvents.tryEmit("تم حفظ الوصفة في (وصفاتي)")
                onSaved(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر حفظ الوصفة.")
            }
        }
    }

    /**
     * Asks Gemini for new suggestions: from a free-form [request] (any cuisine or idea) and/or the
     * picked ingredients and pantry stock. New recipes arrive without an app update.
     */
    fun generateSuggestions(request: String = "") {
        if (_suggestionState.value is SuggestionUiState.Generating) return
        viewModelScope.launch {
            _suggestionState.value = SuggestionUiState.Generating
            try {
                val names = if (request.isBlank()) availableIngredientNames() else availableIngredientNames().take(30)
                val added = repository.generateSuggestions(names, request.trim(), count = if (request.isBlank()) 4 else 5)
                _suggestionState.value = SuggestionUiState.Idle
                _recipeSection.value = RecipeSection.SUGGESTED
                _snackbarEvents.tryEmit(
                    if (added > 0) "أضيفت $added وصفات جديدة إلى (وصفات مقترحة)" else "لم تُضف وصفات جديدة، جرّب طلباً أو مكونات أخرى."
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
        val picked = cookNowSelection.value.mapNotNull { IngredientCatalog.byId(it)?.nameAr }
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

    // ---- Cooking reference (saved video and stills) ----

    private val _mediaVersion = MutableStateFlow(0)
    /** Bumped whenever a recipe's saved media changes, so open screens reload it. */
    val mediaVersion: StateFlow<Int> = _mediaVersion.asStateFlow()

    private val _mediaBusy = MutableStateFlow(false)
    val mediaBusy: StateFlow<Boolean> = _mediaBusy.asStateFlow()

    suspend fun loadRecipeMedia(recipeId: Long): RecipeMedia = repository.loadRecipeMedia(recipeId)

    suspend fun videoFrameAt(recipeId: Long, timeMs: Long): Bitmap? = repository.videoFrameAt(recipeId, timeMs)

    fun attachRecipeMedia(recipeId: Long, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _mediaBusy.value = true
            try {
                val media = repository.attachRecipeMedia(recipeId, uris)
                _mediaVersion.value++
                _snackbarEvents.tryEmit(
                    when {
                        media == null -> "تعذر قراءة الملف المختار."
                        media.video != null -> "حُفظ المقطع مع الوصفة للرجوع إليه أثناء الطبخ"
                        uris.size > 1 -> "حُفظت ${uris.size} صورة مع الوصفة"
                        else -> "حُفظت الصورة مع الوصفة"
                    }
                )
            } finally {
                _mediaBusy.value = false
            }
        }
    }

    fun setRecipePhotoFromFile(recipeId: Long, file: File) {
        viewModelScope.launch {
            val ok = repository.setRecipePhotoFromFile(recipeId, file)
            _snackbarEvents.tryEmit(if (ok) "تم تحديث صورة الطبق" else "تعذر استخدام هذه اللقطة.")
        }
    }

    fun setRecipePhotoFromVideo(recipeId: Long, timeMs: Long) {
        viewModelScope.launch {
            val ok = repository.setRecipePhotoFromVideo(recipeId, timeMs)
            _snackbarEvents.tryEmit(if (ok) "تم تحديث صورة الطبق" else "تعذر استخدام هذه اللقطة.")
        }
    }

    fun deleteRecipeVideo(recipeId: Long) {
        viewModelScope.launch {
            repository.deleteRecipeVideo(recipeId)
            _mediaVersion.value++
            _snackbarEvents.tryEmit("حُذف المقطع، وبقيت اللقطات")
        }
    }

    fun deleteRecipeImage(recipeId: Long, file: File) {
        viewModelScope.launch {
            repository.deleteRecipeImage(recipeId, file)
            _mediaVersion.value++
        }
    }

    // ---- "وش أقدر أطبخ؟" ----

    val cookNowSelection: StateFlow<Set<String>> = repository.settingsStore.cookNowSelection
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val cookNowAssumeStaples: StateFlow<Boolean> = repository.settingsStore.cookNowAssumeStaples
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** Catalog items that are ticked because they are in the pantry. */
    val pantryChoiceIds: StateFlow<Set<String>> by lazy {
        combine(pantryItems, customCatalogItems) { items, _ -> items }
            .map { items ->
                items.filter { it.status != PantryStatus.OUT && it.quantity > 0.001 }
                    .flatMap { IngredientCatalog.choicesForPantryItem(it) }
                    .toSet()
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    }

    val cookNowResult: StateFlow<CookNowResult> by lazy {
        combine(
            combine(allRecipes, tasteProfile) { recipes, profile ->
                // Recipes with an ingredient the user avoids never show up here.
                recipes.map { it.data }.filterNot { TasteProfiler.usesAvoided(profile, it) }
            },
            cookNowSelection, pantryItems, cookNowAssumeStaples, customCatalogItems
        ) { recipes, selected, pantry, staples, _ ->
            CookNowMatcher.match(recipes, selected, pantry, staples)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CookNowResult(emptyList(), emptyList()))
    }

    fun toggleCookNowChoice(id: String) {
        val adding = id !in cookNowSelection.value
        val next = cookNowSelection.value.let { if (adding) it + id else it - id }
        viewModelScope.launch {
            repository.settingsStore.saveCookNowSelection(next)
            if (adding) repository.settingsStore.updateTasteProfile { TasteProfiler.recordIngredientChoice(it, id) }
        }
    }

    /** Items the user added to the picker; also feeds the catalog used for matching. */
    val customCatalogItems: StateFlow<List<IngredientChoice>> = repository.settingsStore.customCatalogItems
        .onEach { IngredientCatalog.setCustomItems(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _catalogLookupBusy = MutableStateFlow(false)
    val catalogLookupBusy: StateFlow<Boolean> = _catalogLookupBusy.asStateFlow()

    /**
     * Adds any ingredient or store item that is not in the list. With [askAi] Gemini names it
     * properly, files it under a store section and checks it is Halal; otherwise it is added as
     * typed. Either way it is ticked right away.
     */
    fun addCustomIngredient(query: String, askAi: Boolean) {
        val name = query.trim()
        if (name.isBlank()) return
        IngredientCatalog.findByName(name)?.let { existing ->
            if (existing.id !in cookNowSelection.value) toggleCookNowChoice(existing.id)
            _snackbarEvents.tryEmit("(${existing.nameAr}) موجود في القائمة وتم اختياره")
            return
        }
        if (HalalSanitizer.isExplicitlyNonHalal(name)) {
            _snackbarEvents.tryEmit("هذا الصنف غير حلال ولا يمكن إضافته.")
            return
        }
        if (askAi && _catalogLookupBusy.value) return
        viewModelScope.launch {
            try {
                val item = if (askAi) {
                    _catalogLookupBusy.value = true
                    val found = repository.lookupGroceryItem(name)
                    if (!found.isHalal) {
                        _snackbarEvents.tryEmit("(${found.nameAr}) غير حلال ولا يمكن إضافته.")
                        return@launch
                    }
                    IngredientCatalog.findByName(found.nameAr)
                        ?: IngredientCatalog.customItem(found.nameAr, found.keywords + name, found.sectionAr)
                } else {
                    IngredientCatalog.customItem(name)
                }
                if (item.category == com.example.domain.ChoiceCategory.CUSTOM) {
                    repository.settingsStore.addCustomCatalogItem(item)
                    IngredientCatalog.setCustomItems(IngredientCatalog.customItems + item)
                }
                if (item.id !in cookNowSelection.value) toggleCookNowChoice(item.id)
                _snackbarEvents.tryEmit(
                    if (item.sectionAr.isNotBlank()) "أضيف (${item.nameAr}) ضمن ${item.sectionAr}" else "أضيف (${item.nameAr}) إلى قائمتك"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر التعرف على الصنف.")
            } finally {
                _catalogLookupBusy.value = false
            }
        }
    }

    fun removeCustomIngredient(id: String) {
        viewModelScope.launch {
            repository.settingsStore.removeCustomCatalogItem(id)
            if (id in cookNowSelection.value) repository.settingsStore.saveCookNowSelection(cookNowSelection.value - id)
        }
    }

    // ---- "ملف ذائقتك" ----

    val tasteProfile: StateFlow<TasteProfile> = repository.settingsStore.tasteProfile
        .stateIn(viewModelScope, SharingStarted.Eagerly, TasteProfile())

    /** Suggested recipes that fit the user's taste best ("مختارة لك"). */
    val forYouRecipes: StateFlow<List<RecipeDisplayModel>> by lazy {
        combine(allRecipes, tasteProfile, savedSuggestionKeys) { list, profile, savedKeys ->
            val candidates = list.filter { it.data.recipe.isSuggested && repository.savedCopyKey(it.data.recipe) !in savedKeys }
            val picked = TasteProfiler.forYou(profile, candidates.map { it.data }, limit = 8).map { it.recipe.id }
            val byId = candidates.associateBy { it.data.recipe.id }
            picked.mapNotNull { byId[it] }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun toggleAvoidedIngredient(id: String) {
        viewModelScope.launch {
            repository.settingsStore.updateTasteProfile { TasteProfiler.toggleAvoided(it, id) }
            // An avoided ingredient is not something the user has to cook with.
            if (id in cookNowSelection.value) repository.settingsStore.saveCookNowSelection(cookNowSelection.value - id)
        }
    }

    fun resetTasteProfile() {
        viewModelScope.launch {
            repository.settingsStore.resetTasteProfile()
            _snackbarEvents.tryEmit("تم مسح ملف ذائقتك")
        }
    }

    private val openedThisSession = mutableSetOf<Long>()

    /** The user opened a recipe (counted once per app session). */
    fun onRecipeOpened(recipeId: Long) {
        if (!openedThisSession.add(recipeId)) return
        viewModelScope.launch { repository.recordTaste(TasteEvent.OPENED, recipeId) }
    }

    private val readThisSession = mutableSetOf<Long>()

    /** The user stayed on a recipe long enough to read it all. */
    fun onRecipeReadFully(recipeId: Long) {
        if (!readThisSession.add(recipeId)) return
        viewModelScope.launch { repository.recordTaste(TasteEvent.READ_FULL, recipeId) }
    }

    // ---- AI chef ("الشيف") ----

    private val _chefMessages = MutableStateFlow<List<ChefMessage>>(emptyList())
    val chefMessages: StateFlow<List<ChefMessage>> = _chefMessages.asStateFlow()

    private val _chefBusy = MutableStateFlow(false)
    val chefBusy: StateFlow<Boolean> = _chefBusy.asStateFlow()

    private val _chefError = MutableStateFlow<String?>(null)
    val chefError: StateFlow<String?> = _chefError.asStateFlow()

    private var chefJob: Job? = null
    private var nextChefId = 1L
    private var lastChefRequest: String = ""

    fun sendChefMessage(text: String) {
        val message = text.trim()
        if (message.isBlank() || _chefBusy.value) return
        val history = _chefMessages.value.map { ChefTurn(it.fromUser, it.historyText()) }
        _chefMessages.value = _chefMessages.value + ChefMessage(id = nextChefId++, fromUser = true, text = message)
        lastChefRequest = message
        _chefError.value = null
        _chefBusy.value = true
        chefJob = viewModelScope.launch {
            try {
                val reply = repository.chefReply(history, message)
                val msgId = nextChefId++
                _chefMessages.value = _chefMessages.value + ChefMessage(
                    id = msgId,
                    fromUser = false,
                    text = reply.reply,
                    recipes = reply.recipes.map { ChefRecipe(it) },
                    cart = reply.cart
                )
                // Real photos for the recipes, loaded after the answer is shown.
                reply.recipes.forEachIndexed { index, r ->
                    launch {
                        val url = repository.findDishPhotoUrl(
                            r.recipe.dishNameEn, r.recipe.titleAr, r.ingredients.map { it.nameAr }
                        ) ?: return@launch
                        updateChefRecipe(msgId, index) { it.copy(photoUrl = url) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _chefError.value = e.localizedMessage ?: "تعذر الوصول إلى الشيف الآن."
            } finally {
                _chefBusy.value = false
            }
        }
    }

    /** Sends the last request again after an error. */
    fun retryChef() {
        val last = _chefMessages.value.lastOrNull()
        if (last == null || !last.fromUser || _chefBusy.value) return
        _chefMessages.value = _chefMessages.value.dropLast(1)
        sendChefMessage(last.text)
    }

    fun stopChef() {
        chefJob?.cancel()
        chefJob = null
        _chefBusy.value = false
    }

    fun clearChat() {
        stopChef()
        _chefMessages.value = emptyList()
        _chefError.value = null
    }

    private fun updateChefRecipe(messageId: Long, index: Int, change: (ChefRecipe) -> ChefRecipe) {
        _chefMessages.value = _chefMessages.value.map { m ->
            if (m.id != messageId) m
            else m.copy(recipes = m.recipes.mapIndexed { i, r -> if (i == index) change(r) else r })
        }
    }

    /** Saves a chef recipe in "وصفاتي"; with [addMissing] its missing ingredients go to the shopping list too. */
    fun saveChefRecipe(messageId: Long, index: Int, addMissing: Boolean, onSaved: (Long) -> Unit = {}) {
        val recipe = _chefMessages.value.firstOrNull { it.id == messageId }?.recipes?.getOrNull(index) ?: return
        viewModelScope.launch {
            try {
                val id = recipe.savedId ?: repository.saveChefRecipe(recipe.result, recipe.photoUrl)
                updateChefRecipe(messageId, index) { it.copy(savedId = id) }
                if (addMissing) {
                    val added = repository.addRecipeMissingToShopping(id)
                    _snackbarEvents.tryEmit(
                        if (added > 0) "حُفظت الوصفة وأضيف $added مكون ناقص إلى قائمة المقاضي"
                        else "حُفظت الوصفة، وكل مكوناتها متوفرة في مخزونك"
                    )
                } else {
                    _snackbarEvents.tryEmit("تم حفظ (${recipe.result.recipe.titleAr}) في وصفاتي")
                }
                onSaved(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر حفظ الوصفة.")
            }
        }
    }

    /** Adds the chef's full supermarket cart to the shopping list, grouped by store section. */
    fun addChefCartToShopping(messageId: Long) {
        val message = _chefMessages.value.firstOrNull { it.id == messageId } ?: return
        if (message.cartAdded) return
        viewModelScope.launch {
            val added = repository.addCartToShopping(message.cart)
            _chefMessages.value = _chefMessages.value.map { if (it.id == messageId) it.copy(cartAdded = true) else it }
            _snackbarEvents.tryEmit("أضيف $added صنف إلى قائمة المقاضي حسب أقسام السوبرماركت")
        }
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

    fun extractSingleRecipe(inputTextOrUrl: String, mediaUris: List<Uri>, pastedCaption: String = "") {
        if (inputTextOrUrl.isBlank() && mediaUris.isEmpty() && pastedCaption.isBlank()) {
            _extractionState.value = ExtractionUiState.Error("يرجى إدخال رابط فيديو أو نص الوصفة أو إرفاق ملف.")
            return
        }
        if (isExtracting) return
        _extractionState.value = ExtractionUiState.Extracting(
            if (mediaUris.isNotEmpty()) {
                "جاري تجهيز الفيديو/الصور…"
            } else if (pastedCaption.isNotBlank()) {
                "جاري قراءة الكابشن الملصوق…"
            } else {
                "جاري جلب بيانات الرابط وقراءة الوصفة بالذكاء الاصطناعي..."
            }
        )
        extractionJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            try {
                val id = repository.extractAndSaveSingleRecipe(inputTextOrUrl, mediaUris, pastedCaption = pastedCaption) { step ->
                    // Progress can arrive from upload threads; ignore it once cancelled.
                    if (job?.isActive == true && extractionJob === job) {
                        _extractionState.value = ExtractionUiState.Extracting(step.message, step.fraction)
                    }
                }
                repository.recordTaste(TasteEvent.IMPORTED, id)
                val savedTitle = allRecipes.value.firstOrNull { it.data.recipe.id == id }?.data?.recipe?.titleAr
                    ?: "الوصفة الجديدة"
                _extractionState.value = ExtractionUiState.Success(id, savedTitle)
                _snackbarEvents.tryEmit("تم حفظ الوصفة وترتيبها حسب السهولة")
            } catch (e: CancellationException) {
                throw e
            } catch (e: LinkContentUnavailableException) {
                _extractionState.value = ExtractionUiState.Error(
                    e.message.orEmpty(),
                    LinkFallback(e.platform, e.url, inputTextOrUrl)
                )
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
            if (allRecipes.value.firstOrNull { it.data.recipe.id == recipeId }?.data?.recipe?.isSuggested == true) {
                repository.recordTaste(TasteEvent.DISMISSED, recipeId)
            }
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

    fun updateIngredient(ing: RecipeIngredientEntity, name: String, qty: Double, unit: String) {
        viewModelScope.launch {
            repository.updateIngredient(ing, name, qty, unit)
            _snackbarEvents.tryEmit("تم حفظ (${name.ifBlank { ing.nameAr }})")
        }
    }

    fun deleteIngredient(ing: RecipeIngredientEntity) {
        viewModelScope.launch {
            repository.deleteIngredient(ing)
            _snackbarEvents.tryEmit("حُذف (${ing.nameAr}) من الوصفة")
        }
    }

    fun addIngredient(recipeId: Long, name: String, qty: Double, unit: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addIngredient(recipeId, name, qty, unit)
            _snackbarEvents.tryEmit("أضيف (${name.trim()}) إلى المكونات")
        }
    }

    fun addMissingToShoppingList(match: RecipePantryMatch, recipeTitleAr: String, factor: Double = 1.0) {
        viewModelScope.launch {
            val count = repository.addMissingToShoppingList(match, recipeTitleAr, factor)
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
                _snackbarEvents.tryEmit("تم الشراء وأضيف (${item.nameAr}) لمخزون المطبخ")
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

    fun markRecipeAsCooked(recipeId: Long, factor: Double = 1.0) {
        viewModelScope.launch {
            val summary = repository.markRecipeAsCooked(recipeId, factor)
            repository.recordTaste(TasteEvent.COOKED, recipeId)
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

    fun saveVideoExtractorEndpoint(endpoint: String) {
        val value = endpoint.trim()
        if (value.isNotEmpty() && !value.startsWith("https://") && !value.startsWith("http://")) {
            _snackbarEvents.tryEmit("أدخل عنواناً يبدأ بـ https://")
            return
        }
        viewModelScope.launch {
            repository.settingsStore.saveVideoExtractorEndpoint(value)
            _snackbarEvents.tryEmit(if (value.isEmpty()) "سيُستخدم التنزيل المدمج فقط" else "تم حفظ خادم تنزيل الفيديو")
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
                val skipped = if (res.duplicatesSkipped > 0) " (دون ${res.duplicatesSkipped} نسخة مكررة)" else ""
                _snackbarEvents.tryEmit("تم تصدير ${res.recipesCount} وصفة$skipped و ${res.pantryCount} عنصر مخزون")
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "فشل تصدير النسخة الاحتياطية")
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            try {
                val res = repository.importBackup(uri)
                // Restored recipes get new ids: link their saved clips back to them.
                runCatching {
                    repository.pruneRecipeMedia()
                    repository.relinkAllMedia()
                }
                _mediaVersion.value++
                val skipped = if (res.duplicatesSkipped > 0) "، وتُخطّيت ${res.duplicatesSkipped} وصفة موجودة مسبقاً" else ""
                _snackbarEvents.tryEmit("تمت استعادة ${res.recipesCount} وصفة و ${res.pantryCount} عنصر مخزون$skipped")
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "فشل استعادة النسخة الاحتياطية")
            }
        }
    }

    /** Looks for copies of the same recipe and asks before deleting them. */
    fun scanDuplicateRecipes() {
        if (_duplicateState.value != DuplicateUiState.Idle) return
        _duplicateState.value = DuplicateUiState.Scanning
        viewModelScope.launch {
            try {
                val groups = repository.findDuplicateRecipes()
                if (groups.isEmpty()) {
                    _duplicateState.value = DuplicateUiState.Idle
                    _snackbarEvents.tryEmit("لا توجد وصفات مكررة")
                } else {
                    _duplicateState.value = DuplicateUiState.Found(
                        copies = groups.sumOf { it.remove.size },
                        recipes = groups.size,
                        examples = groups.take(4).map { it.keep.title }
                    )
                }
            } catch (e: Exception) {
                _duplicateState.value = DuplicateUiState.Idle
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر فحص الوصفات المكررة")
            }
        }
    }

    fun confirmRemoveDuplicates() {
        if (_duplicateState.value !is DuplicateUiState.Found) return
        _duplicateState.value = DuplicateUiState.Removing
        viewModelScope.launch {
            try {
                val removed = repository.removeDuplicateRecipes()
                _snackbarEvents.tryEmit("تم حذف $removed وصفة مكررة مع الاحتفاظ بأفضل نسخة من كل وصفة")
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر حذف الوصفات المكررة")
            } finally {
                _duplicateState.value = DuplicateUiState.Idle
            }
        }
    }

    private val _ingredientCleanupRunning = MutableStateFlow(false)
    val ingredientCleanupRunning: StateFlow<Boolean> = _ingredientCleanupRunning.asStateFlow()

    /** "تنظيف وتوحيد المكونات": merges duplicate/variant ingredients in all saved recipes. */
    fun cleanUpIngredients() {
        if (_ingredientCleanupRunning.value) return
        _ingredientCleanupRunning.value = true
        viewModelScope.launch {
            try {
                val (recipes, rows) = repository.consolidateAllIngredients()
                _snackbarEvents.tryEmit(
                    if (recipes == 0) "المكونات نظيفة: لا يوجد مكرر لتوحيده"
                    else "تم ترتيب $recipes وصفة ودمج $rows مكوناً مكرراً"
                )
            } catch (e: Exception) {
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر تنظيف المكونات")
            } finally {
                _ingredientCleanupRunning.value = false
            }
        }
    }

    fun dismissDuplicates() {
        if (_duplicateState.value is DuplicateUiState.Found) _duplicateState.value = DuplicateUiState.Idle
    }

    // ---- Verification ("تمت المراجعة") ----

    fun setRecipeVerified(recipeId: Long, verified: Boolean) {
        viewModelScope.launch {
            repository.setRecipeVerified(recipeId, verified)
            _snackbarEvents.tryEmit(if (verified) "تم تعليم الوصفة كمراجَعة" else "أُلغيت علامة المراجعة")
        }
    }

    // ---- Serving scaler: the chosen servings per recipe, shared by the recipe page and cooking mode ----

    private val _servingsChoice = MutableStateFlow<Map<Long, Int>>(emptyMap())
    val servingsChoice: StateFlow<Map<Long, Int>> = _servingsChoice.asStateFlow()

    fun setServings(recipeId: Long, servings: Int) {
        _servingsChoice.value = _servingsChoice.value + (recipeId to servings.coerceIn(1, 50))
    }

    // ---- Step timers ----

    private val _timers = MutableStateFlow<List<CookingTimer>>(emptyList())
    val cookingTimers: StateFlow<List<CookingTimer>> = _timers.asStateFlow()

    private val _clock = MutableStateFlow(System.currentTimeMillis())
    /** Ticks every second while a timer is running. */
    val timerClock: StateFlow<Long> = _clock.asStateFlow()
    private var tickJob: Job? = null

    fun startTimer(recipeId: Long, recipeTitle: String, key: String, label: String, seconds: Int) {
        val id = "$recipeId:$key"
        val endAt = System.currentTimeMillis() + seconds * 1000L
        val ctx = getApplication<Application>()
        CookingTimerAlarms.dismissNotification(ctx, id)
        CookingTimerAlarms.schedule(ctx, id, label, recipeTitle, endAt)
        _timers.value = _timers.value.filterNot { it.id == id } +
            CookingTimer(id, recipeId, recipeTitle, label, seconds, endAt)
        ensureTicking()
    }

    fun cancelTimer(id: String) {
        val ctx = getApplication<Application>()
        CookingTimerAlarms.cancel(ctx, id)
        CookingTimerAlarms.dismissNotification(ctx, id)
        _timers.value = _timers.value.filterNot { it.id == id }
    }

    private fun ensureTicking() {
        if (tickJob?.isActive == true) return
        tickJob = viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _clock.value = now
                val list = _timers.value
                val due = list.filter { !it.finished && it.endAtMillis <= now }
                if (due.isNotEmpty()) {
                    val ctx = getApplication<Application>()
                    due.forEach { t ->
                        CookingTimerAlarms.cancel(ctx, t.id)
                        CookingTimerAlarms.ring(ctx, t.id, t.label, t.recipeTitle)
                        _snackbarEvents.tryEmit("انتهى المؤقت: ${t.label}")
                    }
                    _timers.value = list.map { if (it in due) it.copy(finished = true) else it }
                }
                if (_timers.value.none { !it.finished }) break
                delay(1000L - (System.currentTimeMillis() % 1000L))
            }
        }
    }

    // ---- Weekly meal planner ----

    private val _planWeekStart = MutableStateFlow(PlanDays.weekStart(PlanDays.today()))
    val planWeekStart: StateFlow<Long> = _planWeekStart.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val mealPlan: StateFlow<List<MealPlanWithRecipe>> = _planWeekStart
        .flatMapLatest { start -> repository.observeMealPlan(start, start + 6) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun shiftPlanWeek(weeks: Int) {
        _planWeekStart.value = if (weeks == 0) PlanDays.weekStart(PlanDays.today()) else _planWeekStart.value + 7L * weeks
    }

    fun addToMealPlan(epochDay: Long, slot: String, recipeId: Long, servings: Int) {
        viewModelScope.launch {
            repository.addToMealPlan(epochDay, slot, recipeId, servings)
            _snackbarEvents.tryEmit("أضيفت إلى جدول الوجبات: ${PlanDays.dayName(epochDay)} • $slot")
        }
    }

    fun removeFromMealPlan(id: Long) {
        viewModelScope.launch { repository.removeMealPlanEntry(id) }
    }

    fun setMealPlanServings(id: Long, servings: Int) {
        viewModelScope.launch { repository.setMealPlanServings(id, servings) }
    }

    fun addMealPlanMissingToShopping() {
        val start = _planWeekStart.value
        viewModelScope.launch {
            val lines = repository.addMealPlanMissingToShopping(start, start + 6)
            _snackbarEvents.tryEmit(
                if (lines > 0) "أضيف $lines صنف إلى المقاضي بعد دمج المتكرر وخصم المتوفر في المخزون"
                else "كل ما تحتاجه وجبات هذا الأسبوع متوفر في المخزون"
            )
        }
    }

    /** "تحضير مسبق": the same recipe on several days and meals at once. */
    fun addToMealPlanMany(recipeId: Long, servings: Int, targets: List<Pair<Long, String>>) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            targets.forEach { (day, slot) -> repository.addToMealPlan(day, slot, recipeId, servings) }
            _snackbarEvents.tryEmit(
                if (targets.size == 1) "أضيفت إلى جدول الوجبات: ${PlanDays.dayName(targets[0].first)} • ${targets[0].second}"
                else "أضيفت إلى ${targets.size} وجبات في الجدول (تحضير مسبق)"
            )
        }
    }

    // ---- "ميزانية المقاضي", calorie target and kitchen tools ----

    val priceMemory: StateFlow<Map<String, com.example.domain.PriceEstimator.Remembered>> =
        repository.settingsStore.priceMemoryFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Estimated cost of what this week's plan still needs to buy, and how many items had no price. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val planCost: StateFlow<PlanCost?> = combine(mealPlan, pantryItems, priceMemory) { plan, _, memory -> plan to memory }
        .flatMapLatest { (plan, memory) ->
            kotlinx.coroutines.flow.flow {
                if (plan.none { it.recipe != null }) { emit(null); return@flow }
                val start = _planWeekStart.value
                val lines = repository.mealPlanShoppingLines(start, start + 6)
                var total = 0.0
                var unknown = 0
                for (l in lines) {
                    val p = com.example.domain.PriceEstimator.estimate(l.key, l.name, l.quantity, l.unit, memory)
                    if (p == null) unknown++ else total += p
                }
                emit(PlanCost(total, lines.size, unknown))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveBudget(weekly: Double, currency: String) {
        viewModelScope.launch { repository.settingsStore.saveBudget(weekly, currency) }
    }

    fun saveDailyCalorieTarget(kcal: Int) {
        viewModelScope.launch { repository.settingsStore.saveDailyCalorieTarget(kcal) }
    }

    fun saveOwnedAppliances(ids: Set<String>) {
        viewModelScope.launch { repository.settingsStore.saveOwnedAppliances(ids) }
    }

    fun setShoppingPrice(item: ShoppingItemEntity, price: Double) {
        viewModelScope.launch { repository.setShoppingPrice(item, price) }
    }

    // ---- Saved clips and "تحسين وتكميل الوصفة" ----

    fun recheckRecipeMedia(recipeId: Long) {
        viewModelScope.launch {
            val msg = runCatching { repository.recheckRecipeMedia(recipeId) }
                .getOrElse { it.localizedMessage ?: "تعذر فحص المقاطع المحفوظة" }
            _mediaVersion.value++
            _snackbarEvents.tryEmit(msg)
        }
    }

    private val _completionState = MutableStateFlow<CompletionUiState>(CompletionUiState.Idle)
    val completionState: StateFlow<CompletionUiState> = _completionState.asStateFlow()

    fun requestCompletion(recipeId: Long) {
        if (_completionState.value is CompletionUiState.Working) return
        if (settings.value.geminiApiKey.isBlank()) {
            _snackbarEvents.tryEmit("أضف مفتاح Gemini من الإعدادات لاستخدام تحسين وتكميل الوصفة")
            return
        }
        _completionState.value = CompletionUiState.Working(recipeId)
        viewModelScope.launch {
            try {
                val current = repository.loadRecipeIngredientNames(recipeId)
                val result = repository.completeRecipe(recipeId)
                val added = result.ingredients.filter { it.isAdded || com.example.domain.IngredientNormalizer.normalizeKey(it.nameAr) !in current }
                    .map { it.nameAr }
                _completionState.value = CompletionUiState.Preview(recipeId, result, added, result.steps.count { it.second })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _completionState.value = CompletionUiState.Idle
                _snackbarEvents.tryEmit(e.localizedMessage ?: "تعذر تحسين الوصفة، حاول مرة أخرى")
            }
        }
    }

    fun applyCompletion() {
        val preview = _completionState.value as? CompletionUiState.Preview ?: return
        _completionState.value = CompletionUiState.Idle
        viewModelScope.launch {
            val saved = repository.applyCompletion(preview.recipeId, preview.result)
            _snackbarEvents.tryEmit(
                if (saved) "حُفظت الوصفة المُكمّلة؛ الإضافات معلّمة للمراجعة"
                else "جاءت النتيجة أقصر من الوصفة الحالية، فلم تُغيَّر"
            )
        }
    }

    // ---- "تصحيح وتكميل الوجبات": runs in BatchCompletionWorker; this only follows it ----

    private val batchPrefs = application.getSharedPreferences("batch_completion", android.content.Context.MODE_PRIVATE)
    private val dismissedBatchId = MutableStateFlow(batchPrefs.getString("dismissed_id", "").orEmpty())
    /** The last running progress seen, so a stopped run can still report what it got through. */
    private var lastRunning: BatchCompletionUiState.Running? = null

    val batchCompletion: StateFlow<BatchCompletionUiState> =
        androidx.work.WorkManager.getInstance(application)
            .getWorkInfosForUniqueWorkFlow(com.example.data.batch.BatchCompletionWorker.WORK_NAME)
            .combine(dismissedBatchId) { infos, dismissed -> infos.lastOrNull() to dismissed }
            .map { (info, dismissed) -> toBatchState(info, dismissed) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BatchCompletionUiState.Idle)

    private suspend fun toBatchState(info: androidx.work.WorkInfo?, dismissed: String): BatchCompletionUiState {
        info ?: return BatchCompletionUiState.Idle
        val W = com.example.data.batch.BatchCompletionWorker.Companion
        return when (info.state) {
            androidx.work.WorkInfo.State.ENQUEUED, androidx.work.WorkInfo.State.BLOCKED ->
                BatchCompletionUiState.Running(0, 0, if (info.runAttemptCount > 0) "سيُستأنف عند توفر الاتصال…" else "جاري التجهيز…", 0, 0)
            androidx.work.WorkInfo.State.RUNNING -> {
                val p = info.progress
                BatchCompletionUiState.Running(
                    done = p.getInt(W.KEY_DONE, 0),
                    total = p.getInt(W.KEY_TOTAL, 0),
                    currentTitle = p.getString(W.KEY_TITLE) ?: "جاري التجهيز…",
                    updated = p.getInt(W.KEY_UPDATED, 0),
                    failed = p.getInt(W.KEY_FAILED, 0)
                ).also { if (it.total > 0) lastRunning = it }
            }
            else -> {
                if (info.id.toString() == dismissed) return BatchCompletionUiState.Idle
                val stuck = runCatching {
                    repository.completionCandidates().count { com.example.data.local.BatchStatus.isStuck(it.status) }
                }.getOrDefault(0)
                if (info.state == androidx.work.WorkInfo.State.SUCCEEDED) {
                    val o = info.outputData
                    BatchCompletionUiState.Done(
                        checked = o.getInt(W.KEY_CHECKED, 0),
                        updated = o.getInt(W.KEY_UPDATED, 0),
                        unchanged = o.getInt(W.KEY_UNCHANGED, 0),
                        failed = o.getInt(W.KEY_FAILED, 0),
                        note = o.getString(W.KEY_NOTE),
                        stuck = stuck
                    )
                } else {
                    val r = lastRunning
                    BatchCompletionUiState.Done(
                        checked = r?.done ?: 0,
                        updated = r?.updated ?: 0,
                        unchanged = ((r?.done ?: 0) - (r?.updated ?: 0) - (r?.failed ?: 0)).coerceAtLeast(0),
                        failed = r?.failed ?: 0,
                        note = "أُوقف التكميل؛ كل وصفة اكتملت قبل الإيقاف محفوظة",
                        stuck = stuck
                    )
                }
            }
        }
    }

    /** The user's recipes with their batch status, for the counts in the batch dialog. */
    suspend fun batchCounts(): BatchCounts = BatchCounts(repository.completionCandidates())

    fun startBatchCompletion(scope: RecipeRepository.CompletionScope, includeVerified: Boolean) {
        if (batchCompletion.value is BatchCompletionUiState.Running) return
        if (settings.value.geminiApiKey.isBlank()) {
            _snackbarEvents.tryEmit("أضف مفتاح Gemini من الإعدادات لاستخدام تصحيح وتكميل الوجبات")
            return
        }
        lastRunning = null
        com.example.data.batch.BatchCompletionWorker.start(getApplication(), scope, includeVerified)
    }

    fun cancelBatchCompletion() {
        com.example.data.batch.BatchCompletionWorker.cancel(getApplication())
    }

    fun dismissBatchCompletion() {
        viewModelScope.launch {
            val info = androidx.work.WorkManager.getInstance(getApplication())
                .getWorkInfosForUniqueWorkFlow(com.example.data.batch.BatchCompletionWorker.WORK_NAME)
                .first().lastOrNull() ?: return@launch
            if (info.state.isFinished) {
                batchPrefs.edit().putString("dismissed_id", info.id.toString()).apply()
                dismissedBatchId.value = info.id.toString()
            }
        }
    }

    fun dismissCompletion() {
        if (_completionState.value is CompletionUiState.Preview) _completionState.value = CompletionUiState.Idle
    }

}

/** Every own recipe with its batch status; the dialog counts each choice from this. */
data class BatchCounts(val candidates: List<RecipeRepository.CompletionCandidate>) {
    fun count(scope: RecipeRepository.CompletionScope, includeVerified: Boolean) =
        com.example.data.repository.BatchSelection.select(candidates, scope, includeVerified).size
    val verified get() = candidates.count { it.isVerified }
    val processed get() = candidates.count { com.example.data.local.BatchStatus.isProcessed(it.status) }
}

sealed class BatchCompletionUiState {
    data object Idle : BatchCompletionUiState()
    data class Running(val done: Int, val total: Int, val currentTitle: String, val updated: Int, val failed: Int) : BatchCompletionUiState()
    data class Done(val checked: Int, val updated: Int, val unchanged: Int, val failed: Int, val note: String?, val stuck: Int = 0) : BatchCompletionUiState()
}

/** "تحسين وتكميل الوصفة": asking, then a preview of what would change, applied only on confirm. */
sealed class CompletionUiState {
    data object Idle : CompletionUiState()
    data class Working(val recipeId: Long) : CompletionUiState()
    data class Preview(
        val recipeId: Long,
        val result: com.example.data.network.CompletedRecipe,
        val addedIngredients: List<String>,
        val addedSteps: Int
    ) : CompletionUiState()
}

data class CookingTimer(
    val id: String,
    val recipeId: Long,
    val recipeTitle: String,
    val label: String,
    val totalSeconds: Int,
    val endAtMillis: Long,
    val finished: Boolean = false
) {
    fun remainingSeconds(now: Long): Int = ((endAtMillis - now + 999) / 1000).toInt().coerceAtLeast(0)
}

/** The week's still-to-buy cost estimate for "جدول الوجبات". */
data class PlanCost(val total: Double, val items: Int, val unpriced: Int)
