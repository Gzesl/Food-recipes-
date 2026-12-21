package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import com.example.domain.SocialLinks
import com.example.ui.components.ExtractionProgressCard
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SoupKitchen
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SoupKitchen
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import com.example.data.media.RecipeMedia
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.delay
import com.example.data.updater.UpdateCheckWorker
import com.example.ui.ExtractionUiState
import com.example.ui.MainViewModel
import com.example.ui.PendingSharePayload
import com.example.ui.components.AddRecipeBottomSheet
import com.example.ui.screens.ChefScreen
import com.example.ui.screens.AddToPlanDialog
import com.example.ui.screens.CookingModeScreen
import com.example.ui.screens.MealPlanScreen
import com.example.ui.screens.CookNowScreen
import com.example.ui.screens.PantryScreen
import com.example.ui.screens.RecipeDetailScreen
import com.example.ui.screens.RecipesScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShoppingListScreen
import com.example.ui.theme.WasfatiTheme

object Routes {
    const val RECIPES = "recipes"
    const val SHOPPING = "shopping"
    const val PANTRY = "pantry"
    const val SETTINGS = "settings"
    const val COOK_NOW = "cook_now"
    const val CHEF = "chef"
    const val RECIPE_DETAIL = "recipe_detail/{recipeId}"
    fun recipeDetail(id: Long) = "recipe_detail/$id"
    const val COOKING = "cooking/{recipeId}"
    fun cooking(id: Long) = "cooking/$id"
    const val MEAL_PLAN = "meal_plan"
}

private data class NavTabItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingShareIntent(intent)
        if (savedInstanceState == null) handleUpdateIntent(intent)

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                WasfatiTheme {
                    WasfatiRootApp(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
        handleUpdateIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    private fun handleUpdateIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateCheckWorker.EXTRA_OPEN_UPDATE, false) == true) {
            intent.removeExtra(UpdateCheckWorker.EXTRA_OPEN_UPDATE)
            viewModel.requestOpenUpdate()
        }
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val uris = mutableListOf<Uri>()

        if (action == Intent.ACTION_SEND) {
            val singleUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (singleUri != null) uris.add(singleUri)
        } else {
            val multiUris: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            if (multiUris != null) uris.addAll(multiUris)
        }

        if (sharedText.isNotBlank() || uris.isNotEmpty()) {
            viewModel.setPendingShare(PendingSharePayload(text = sharedText, mediaUris = uris))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WasfatiRootApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val recipes by viewModel.filteredRecipes.collectAsStateWithLifecycle()
    val batchCompletion by viewModel.batchCompletion.collectAsStateWithLifecycle()
    val allRecipes by viewModel.allRecipes.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val sortMode by viewModel.sortMode.collectAsStateWithLifecycle()
    val pantryItems by viewModel.pantryItems.collectAsStateWithLifecycle()
    val shoppingItems by viewModel.shoppingItems.collectAsStateWithLifecycle()
    val pendingShoppingCount by viewModel.pendingShoppingCount.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val priceMemory by viewModel.priceMemory.collectAsStateWithLifecycle()
    val planCost by viewModel.planCost.collectAsStateWithLifecycle()
    val extractionState by viewModel.extractionState.collectAsStateWithLifecycle()
    val bulkImportState by viewModel.bulkImportState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val duplicateState by viewModel.duplicateState.collectAsStateWithLifecycle()
    val ingredientCleanupRunning by viewModel.ingredientCleanupRunning.collectAsStateWithLifecycle()
    val apiTestState by viewModel.apiTestState.collectAsStateWithLifecycle()
    val pendingShare by viewModel.pendingShare.collectAsStateWithLifecycle()
    val openUpdateRequest by viewModel.openUpdateRequests.collectAsStateWithLifecycle()
    val recipeSection by viewModel.recipeSection.collectAsStateWithLifecycle()
    val sectionCounts by viewModel.sectionCounts.collectAsStateWithLifecycle()
    val savedSuggestionKeys by viewModel.savedSuggestionKeys.collectAsStateWithLifecycle()
    val suggestionState by viewModel.suggestionState.collectAsStateWithLifecycle()
    val cookNowSelection by viewModel.cookNowSelection.collectAsStateWithLifecycle()
    val cookNowPantryIds by viewModel.pantryChoiceIds.collectAsStateWithLifecycle()
    val cookNowAssumeStaples by viewModel.cookNowAssumeStaples.collectAsStateWithLifecycle()
    val cookNowResult by viewModel.cookNowResult.collectAsStateWithLifecycle()
    val tasteProfile by viewModel.tasteProfile.collectAsStateWithLifecycle()
    val forYouRecipes by viewModel.forYouRecipes.collectAsStateWithLifecycle()
    val catalogLookupBusy by viewModel.catalogLookupBusy.collectAsStateWithLifecycle()
    val customCatalogItems by viewModel.customCatalogItems.collectAsStateWithLifecycle()
    val chefMessages by viewModel.chefMessages.collectAsStateWithLifecycle()
    val chefBusy by viewModel.chefBusy.collectAsStateWithLifecycle()
    val chefError by viewModel.chefError.collectAsStateWithLifecycle()
    val servingsChoice by viewModel.servingsChoice.collectAsStateWithLifecycle()
    val cookingTimers by viewModel.cookingTimers.collectAsStateWithLifecycle()
    val timerClock by viewModel.timerClock.collectAsStateWithLifecycle()
    val planWeekStart by viewModel.planWeekStart.collectAsStateWithLifecycle()
    val mealPlan by viewModel.mealPlan.collectAsStateWithLifecycle()
    val completionState by viewModel.completionState.collectAsStateWithLifecycle()
    var addToPlanRecipe by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    // Ask once for notification permission (Android 13+) so update alerts can be shown.
    LaunchedEffect(settings.periodicUpdateEnabled) {
        val snapshot = viewModel.settingsSnapshot()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            snapshot.periodicUpdateEnabled &&
            !snapshot.notificationPermissionAsked &&
            !UpdateCheckWorker.hasNotificationPermission(context)
        ) {
            viewModel.markNotificationPermissionAsked()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var showAddSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(pendingShare) {
        if (pendingShare != null) {
            showAddSheet = true
        }
    }

    // A shared video, photos or post link goes straight into extraction, no extra tap needed.
    var autoStartedShare by remember { mutableStateOf<PendingSharePayload?>(null) }
    LaunchedEffect(pendingShare, settings.geminiApiKey) {
        val share = pendingShare ?: return@LaunchedEffect
        if (share === autoStartedShare || settings.geminiApiKey.isBlank() || viewModel.isExtracting) return@LaunchedEffect
        if (share.mediaUris.isEmpty() && SocialLinks.firstUrl(share.text) == null) return@LaunchedEffect
        autoStartedShare = share
        viewModel.extractSingleRecipe(share.text, share.mediaUris)
    }

    LaunchedEffect(extractionState) {
        val state = extractionState
        if (state is ExtractionUiState.Success) {
            showAddSheet = false
            viewModel.setPendingShare(null)
            viewModel.resetExtractionState()
            navController.navigate(Routes.recipeDetail(state.recipeId))
        } else if (state is ExtractionUiState.Error && state.linkFallback != null && !showAddSheet) {
            // A blocked Instagram/TikTok link: reopen the sheet with the other ways in.
            showAddSheet = true
        } else if (state is ExtractionUiState.Error && !showAddSheet) {
            // Failed while the sheet was closed: report it here instead.
            viewModel.resetExtractionState()
            snackbarHostState.showSnackbar(state.message)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()

    // Opened from the "update available" notification: go to the update section once the
    // navigation graph is ready.
    val navReady = navBackStackEntry != null
    LaunchedEffect(openUpdateRequest, navReady) {
        if (openUpdateRequest && navReady) {
            showAddSheet = false
            navController.navigate(Routes.SETTINGS) {
                popUpTo(Routes.RECIPES) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            viewModel.consumeOpenUpdateRequest()
        }
    }
    val currentRoute = navBackStackEntry?.destination?.route
    // While the keyboard is open the bottom tabs step aside, so a text field (e.g. the chef
    // chat input) sits right above the keyboard instead of above a hidden navigation bar.
    val imeVisible = WindowInsets.isImeVisible
    val showBottomBar = !imeVisible && currentRoute in setOf(
        Routes.RECIPES, Routes.COOK_NOW, Routes.CHEF, Routes.SHOPPING, Routes.PANTRY, Routes.SETTINGS
    )

    val tabs = listOf(
        NavTabItem(
            route = Routes.RECIPES,
            label = "الوصفات",
            selectedIcon = Icons.Filled.MenuBook,
            unselectedIcon = Icons.Outlined.MenuBook,
            testTag = "nav_tab_recipes"
        ),
        NavTabItem(
            route = Routes.COOK_NOW,
            label = "وش أطبخ؟",
            selectedIcon = Icons.Filled.SoupKitchen,
            unselectedIcon = Icons.Outlined.SoupKitchen,
            testTag = "nav_tab_cook_now"
        ),
        NavTabItem(
            route = Routes.CHEF,
            label = "الشيف",
            selectedIcon = Icons.Filled.RestaurantMenu,
            unselectedIcon = Icons.Outlined.RestaurantMenu,
            testTag = "nav_tab_chef"
        ),
        NavTabItem(
            route = Routes.SHOPPING,
            label = "المقاضي",
            selectedIcon = Icons.Filled.ShoppingCart,
            unselectedIcon = Icons.Outlined.ShoppingCart,
            testTag = "nav_tab_shopping"
        ),
        NavTabItem(
            route = Routes.PANTRY,
            label = "المخزون",
            selectedIcon = Icons.Filled.Kitchen,
            unselectedIcon = Icons.Outlined.Kitchen,
            testTag = "nav_tab_pantry"
        ),
        NavTabItem(
            route = Routes.SETTINGS,
            label = "الإعدادات",
            selectedIcon = Icons.Filled.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            testTag = "nav_tab_settings"
        )
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(Routes.RECIPES) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
                                if (tab.route == Routes.SHOPPING && pendingShoppingCount > 0) {
                                    BadgedBox(
                                        badge = { Badge { Text("$pendingShoppingCount") } }
                                    ) {
                                        Icon(icon, contentDescription = tab.label)
                                    }
                                } else {
                                    Icon(icon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(tab.label, maxLines = 1, softWrap = false) },
                            alwaysShowLabel = true,
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        // Consuming the Scaffold padding lets screens use imePadding() without counting the
        // navigation bar twice: they only add the part of the keyboard that is not covered yet.
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .fillMaxSize()
        ) {
            // Extraction keeps running when the sheet is closed; show its progress here.
            val runningExtraction = extractionState as? ExtractionUiState.Extracting
            if (runningExtraction != null && !showAddSheet) {
                ExtractionProgressCard(
                    state = runningExtraction,
                    onCancel = viewModel::cancelExtraction,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clickable { showAddSheet = true }
                )
            }
            NavHost(
                navController = navController,
                startDestination = Routes.RECIPES,
                modifier = Modifier.weight(1f)
            ) {
                composable(Routes.RECIPES) {
                    RecipesScreen(
                        recipes = recipes,
                        totalCount = allRecipes.size,
                        searchQuery = searchQuery,
                        selectedFilter = selectedFilter,
                        sortMode = sortMode,
                        onSearchQueryChange = viewModel::onSearchQueryChanged,
                        onFilterSelected = viewModel::onFilterSelected,
                        onSortModeSelected = viewModel::onSortModeSelected,
                        onRecipeClick = { id -> navController.navigate(Routes.recipeDetail(id)) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onOpenAddRecipe = {
                            viewModel.resetExtractionState()
                            showAddSheet = true
                        },
                        onOpenTelegramImport = {
                            navController.navigate(Routes.SETTINGS) {
                                popUpTo(Routes.RECIPES) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        section = recipeSection,
                        sectionCounts = sectionCounts,
                        onSectionSelected = viewModel::onSectionSelected,
                        savedSuggestionKey = viewModel::savedCopyKey,
                        savedSuggestionKeys = savedSuggestionKeys,
                        onSaveSuggestion = { id -> viewModel.saveSuggestionToMyRecipes(id) },
                        suggestionState = suggestionState,
                        onGenerateSuggestions = { request -> viewModel.generateSuggestions(request) },
                        forYouRecipes = forYouRecipes,
                        onOpenCookNow = {
                            navController.navigate(Routes.COOK_NOW) {
                                popUpTo(Routes.RECIPES) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenMealPlan = { navController.navigate(Routes.MEAL_PLAN) },
                        batchCompletion = batchCompletion,
                        loadBatchCounts = { viewModel.batchCounts() },
                        onStartBatchCompletion = viewModel::startBatchCompletion,
                        onCancelBatchCompletion = viewModel::cancelBatchCompletion,
                        onDismissBatchCompletion = viewModel::dismissBatchCompletion
                    )
                }

                composable(Routes.COOK_NOW) {
                    CookNowScreen(
                        selectedIds = cookNowSelection,
                        pantryIds = cookNowPantryIds,
                        assumeStaples = cookNowAssumeStaples,
                        result = cookNowResult,
                        suggestionState = suggestionState,
                        onToggleChoice = viewModel::toggleCookNowChoice,
                        onClearSelection = viewModel::clearCookNowSelection,
                        onAssumeStaplesChange = viewModel::setCookNowAssumeStaples,
                        onRecipeClick = { id -> navController.navigate(Routes.recipeDetail(id)) },
                        onAddMissingToShopping = viewModel::addCookNowMissingToShopping,
                        onSuggestRecipes = {
                            viewModel.generateSuggestions()
                        },
                        avoidedIds = tasteProfile.avoided,
                        onToggleAvoid = viewModel::toggleAvoidedIngredient,
                        lookupBusy = catalogLookupBusy,
                        onAddCustom = viewModel::addCustomIngredient,
                        onRemoveCustom = viewModel::removeCustomIngredient,
                        customItems = customCatalogItems
                    )
                }

                composable(Routes.CHEF) {
                    ChefScreen(
                        messages = chefMessages,
                        busy = chefBusy,
                        error = chefError,
                        hasApiKey = settings.geminiApiKey.isNotBlank(),
                        onSend = viewModel::sendChefMessage,
                        onRetry = viewModel::retryChef,
                        onStop = viewModel::stopChef,
                        onClear = viewModel::clearChat,
                        onSaveRecipe = { messageId, index, addMissing ->
                            viewModel.saveChefRecipe(messageId, index, addMissing)
                        },
                        onOpenRecipe = { id -> navController.navigate(Routes.recipeDetail(id)) },
                        onAddCart = viewModel::addChefCartToShopping,
                        onOpenSettings = {
                            navController.navigate(Routes.SETTINGS) {
                                popUpTo(Routes.RECIPES) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }

                composable(Routes.SHOPPING) {
                    ShoppingListScreen(
                        items = shoppingItems,
                        onTogglePurchased = viewModel::toggleShoppingPurchased,
                        onAddManualItem = viewModel::addManualShoppingItem,
                        onDeleteItem = viewModel::deleteShoppingItem,
                        onClearPurchased = viewModel::clearPurchasedShopping,
                        budget = settings.weeklyBudget,
                        currency = settings.currency,
                        priceMemory = priceMemory,
                        onSetPrice = viewModel::setShoppingPrice,
                        onSaveBudget = viewModel::saveBudget
                    )
                }

                composable(Routes.PANTRY) {
                    PantryScreen(
                        items = pantryItems,
                        onAddOrUpdateItem = viewModel::addOrUpdatePantryItem,
                        onAdjustItem = viewModel::adjustPantryItem,
                        onDeleteItem = viewModel::deletePantryItem
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        apiTestState = apiTestState,
                        bulkImportState = bulkImportState,
                        updateState = updateState,
                        onSaveGemini = viewModel::saveGeminiSettings,
                        onTestGemini = viewModel::testGeminiConnection,
                        onPickTelegramFile = viewModel::previewTelegramFile,
                        onPickTelegramFolder = viewModel::previewTelegramFolder,
                        onStartBulkImport = viewModel::startBulkImport,
                        onTogglePauseBulk = viewModel::togglePauseBulkImport,
                        onCancelBulk = viewModel::cancelBulkImport,
                        onClearBulkState = viewModel::clearBulkImportState,
                        onExportBackup = viewModel::exportBackup,
                        onImportBackup = viewModel::importBackup,
                        duplicateState = duplicateState,
                        onScanDuplicates = viewModel::scanDuplicateRecipes,
                        ingredientCleanupRunning = ingredientCleanupRunning,
                        onCleanUpIngredients = viewModel::cleanUpIngredients,
                        onConfirmRemoveDuplicates = viewModel::confirmRemoveDuplicates,
                        onDismissDuplicates = viewModel::dismissDuplicates,
                        onSaveVideoExtractor = viewModel::saveVideoExtractorEndpoint,
                        onSetPeriodicUpdates = viewModel::setPeriodicUpdatesEnabled,
                        onCheckUpdatesNow = viewModel::checkForUpdatesNow,
                        onDownloadUpdate = viewModel::downloadAndInstallUpdate,
                        onCancelUpdateDownload = viewModel::cancelUpdateDownload,
                        onInstallUpdate = viewModel::installDownloadedUpdate,
                        onOpenInstallPermission = viewModel::openInstallPermissionSettings,
                        tasteProfile = tasteProfile,
                        onToggleAvoided = viewModel::toggleAvoidedIngredient,
                        onResetTaste = viewModel::resetTasteProfile
                    )
                }

                composable(
                    route = Routes.RECIPE_DETAIL,
                    arguments = listOf(navArgument("recipeId") { type = NavType.LongType })
                ) { entry ->
                    val recipeId = entry.arguments?.getLong("recipeId") ?: 0L
                    // Local taste learning: opening a recipe, then staying long enough to read it.
                    LaunchedEffect(recipeId) {
                        viewModel.onRecipeOpened(recipeId)
                        delay(20_000)
                        viewModel.onRecipeReadFully(recipeId)
                    }
                    val detail by viewModel.observeRecipeDetail(recipeId)
                        .collectAsStateWithLifecycle(initialValue = null)
                    val mediaVersion by viewModel.mediaVersion.collectAsStateWithLifecycle()
                    val mediaBusy by viewModel.mediaBusy.collectAsStateWithLifecycle()
                    val media by produceState(RecipeMedia(), recipeId, mediaVersion) {
                        value = viewModel.loadRecipeMedia(recipeId)
                    }

                    RecipeDetailScreen(
                        detail = detail,
                        onBack = { navController.popBackStack() },
                        onAddMissingToShopping = { d, factor ->
                            viewModel.addMissingToShoppingList(d.pantryMatch, d.data.recipe.titleAr, factor)
                        },
                        servings = servingsChoice[recipeId],
                        onServingsChange = { viewModel.setServings(recipeId, it) },
                        onSetVerified = viewModel::setRecipeVerified,
                        onStartCooking = { id -> navController.navigate(Routes.cooking(id)) },
                        onAddToPlan = { id -> addToPlanRecipe = id to (detail?.data?.recipe?.titleAr ?: "") },
                        timers = cookingTimers,
                        timerClock = timerClock,
                        onStartTimer = { key, label, seconds ->
                            viewModel.startTimer(recipeId, detail?.data?.recipe?.titleAr.orEmpty(), key, label, seconds)
                        },
                        onCancelTimer = viewModel::cancelTimer,
                        onRecheckMedia = viewModel::recheckRecipeMedia,
                        onCompleteRecipe = viewModel::requestCompletion,
                        completionWorking = (completionState as? com.example.ui.CompletionUiState.Working)?.recipeId == recipeId,
                        onAddSingleIngredientToShopping = viewModel::addSingleIngredientToShopping,
                        onUpdateIngredient = viewModel::updateIngredient,
                        onDeleteIngredient = viewModel::deleteIngredient,
                        onAddIngredient = viewModel::addIngredient,
                        media = media,
                        mediaBusy = mediaBusy,
                        onAttachMedia = viewModel::attachRecipeMedia,
                        onUsePhotoFromFile = viewModel::setRecipePhotoFromFile,
                        onUsePhotoFromVideo = viewModel::setRecipePhotoFromVideo,
                        loadVideoFrame = viewModel::videoFrameAt,
                        onDeleteVideo = viewModel::deleteRecipeVideo,
                        onDeleteImage = viewModel::deleteRecipeImage,
                        onMarkAsCooked = viewModel::markRecipeAsCooked,
                        onDeleteRecipe = viewModel::deleteRecipe,
                        isSavedToMine = detail?.data?.recipe?.let { viewModel.savedCopyKey(it) in savedSuggestionKeys } == true,
                        onSaveSuggestion = { id ->
                            viewModel.saveSuggestionToMyRecipes(id) { newId ->
                                navController.navigate(Routes.recipeDetail(newId)) {
                                    popUpTo(Routes.RECIPE_DETAIL) { inclusive = true }
                                }
                            }
                        },
                        onPickPhoto = viewModel::setRecipePhoto,
                        onRemovePhoto = viewModel::removeRecipePhoto
                    )
                }

                composable(
                    route = Routes.COOKING,
                    arguments = listOf(navArgument("recipeId") { type = NavType.LongType })
                ) { entry ->
                    val recipeId = entry.arguments?.getLong("recipeId") ?: 0L
                    val detail by viewModel.observeRecipeDetail(recipeId)
                        .collectAsStateWithLifecycle(initialValue = null)
                    val mediaVersion by viewModel.mediaVersion.collectAsStateWithLifecycle()
                    val media by produceState(RecipeMedia(), recipeId, mediaVersion) {
                        value = viewModel.loadRecipeMedia(recipeId)
                    }
                    CookingModeScreen(
                        detail = detail,
                        servings = servingsChoice[recipeId],
                        onServingsChange = { viewModel.setServings(recipeId, it) },
                        media = media,
                        timers = cookingTimers,
                        timerClock = timerClock,
                        onStartTimer = { key, label, seconds ->
                            viewModel.startTimer(recipeId, detail?.data?.recipe?.titleAr.orEmpty(), key, label, seconds)
                        },
                        onCancelTimer = viewModel::cancelTimer,
                        onFinish = { factor ->
                            viewModel.markRecipeAsCooked(recipeId, factor)
                            navController.popBackStack()
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.MEAL_PLAN) {
                    MealPlanScreen(
                        weekStart = planWeekStart,
                        entries = mealPlan,
                        recipes = allRecipes,
                        onShiftWeek = viewModel::shiftPlanWeek,
                        onAdd = viewModel::addToMealPlan,
                        onRemove = viewModel::removeFromMealPlan,
                        onServingsChange = viewModel::setMealPlanServings,
                        onOpenRecipe = { id -> navController.navigate(Routes.recipeDetail(id)) },
                        onSendToShopping = viewModel::addMealPlanMissingToShopping,
                        onBack = { navController.popBackStack() },
                        onAddMany = viewModel::addToMealPlanMany,
                        planCost = planCost,
                        budget = settings.weeklyBudget,
                        currency = settings.currency,
                        calorieTarget = settings.dailyCalorieTarget,
                        ownedAppliances = settings.ownedAppliances,
                        onSaveBudget = viewModel::saveBudget,
                        onSaveCalorieTarget = viewModel::saveDailyCalorieTarget,
                        onSaveAppliances = viewModel::saveOwnedAppliances
                    )
                }
            }
        }
    }

    (completionState as? com.example.ui.CompletionUiState.Preview)?.let { preview ->
        com.example.ui.screens.CompletionPreviewDialog(
            preview = preview,
            onApply = viewModel::applyCompletion,
            onDismiss = viewModel::dismissCompletion
        )
    }

    addToPlanRecipe?.let { (id, title) ->
        val chosen = servingsChoice[id] ?: allRecipes.firstOrNull { it.data.recipe.id == id }?.data?.recipe?.servings ?: 2
        AddToPlanDialog(
            recipeTitle = title,
            servings = chosen,
            onConfirm = { targets ->
                viewModel.addToMealPlanMany(id, chosen, targets)
                addToPlanRecipe = null
            },
            onDismiss = { addToPlanRecipe = null }
        )
    }

    if (showAddSheet) {
        AddRecipeBottomSheet(
            initialText = pendingShare?.text.orEmpty(),
            initialMediaUris = pendingShare?.mediaUris.orEmpty(),
            hasApiKey = settings.geminiApiKey.isNotBlank(),
            extractionState = extractionState,
            onDismiss = {
                showAddSheet = false
                viewModel.setPendingShare(null)
                // A running extraction continues in the background.
                if (extractionState !is ExtractionUiState.Extracting) viewModel.resetExtractionState()
            },
            onExtract = { text, uris, caption ->
                viewModel.extractSingleRecipe(text, uris, caption)
            },
            onCancelExtraction = viewModel::cancelExtraction,
            onNavigateToSettings = {
                navController.navigate(Routes.SETTINGS) {
                    popUpTo(Routes.RECIPES) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )
    }
}
