package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.input.KeyboardType
import android.graphics.Bitmap
import com.example.data.media.RecipeMedia
import com.example.domain.QuantityParser
import com.example.ui.components.CookingReferenceSection
import com.example.ui.components.FramePickerDialog
import com.example.ui.components.SavedVideoDialog
import com.example.ui.components.StillsViewerDialog
import com.example.ui.components.stills
import java.io.File
import androidx.compose.ui.draw.clip
import com.example.ui.components.DishImage
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.HalalSubstitutionRecord
import com.example.data.local.RecipeIngredientEntity
import com.example.data.repository.RecipeDisplayModel
import com.example.domain.IngredientNormalizer
import com.example.domain.IngredientStockMatch
import com.example.domain.StockMatchLevel
import com.example.ui.components.DifficultyBadge
import com.example.ui.components.EstimatedWarningPill
import com.example.ui.components.PlatformPill
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg
import org.json.JSONArray
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import com.example.domain.NutritionEstimator
import com.example.domain.RecipeQualityCheck
import com.example.domain.ServingScaler
import com.example.domain.StepTimers
import com.example.ui.CookingTimer
import com.example.ui.components.StepTimerChips
import com.example.ui.components.rememberWithNotificationPermission
import kotlin.math.abs
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    detail: RecipeDisplayModel?,
    onBack: () -> Unit,
    onAddMissingToShopping: (RecipeDisplayModel, Double) -> Unit,
    onAddSingleIngredientToShopping: (RecipeIngredientEntity, Double, String) -> Unit,
    onUpdateIngredient: (RecipeIngredientEntity, String, Double, String) -> Unit,
    onMarkAsCooked: (Long, Double) -> Unit,
    onDeleteRecipe: (Long) -> Unit,
    isSavedToMine: Boolean = false,
    onSaveSuggestion: (Long) -> Unit = {},
    onPickPhoto: (Long, Uri) -> Unit = { _, _ -> },
    onRemovePhoto: (Long) -> Unit = {},
    onDeleteIngredient: (RecipeIngredientEntity) -> Unit = {},
    onAddIngredient: (Long, String, Double, String) -> Unit = { _, _, _, _ -> },
    media: RecipeMedia = RecipeMedia(),
    mediaBusy: Boolean = false,
    onAttachMedia: (Long, List<Uri>) -> Unit = { _, _ -> },
    onUsePhotoFromFile: (Long, File) -> Unit = { _, _ -> },
    onUsePhotoFromVideo: (Long, Long) -> Unit = { _, _ -> },
    loadVideoFrame: suspend (Long, Long) -> Bitmap? = { _, _ -> null },
    onDeleteVideo: (Long) -> Unit = {},
    onDeleteImage: (Long, File) -> Unit = { _, _ -> },
    servings: Int? = null,
    onServingsChange: (Int) -> Unit = {},
    onSetVerified: (Long, Boolean) -> Unit = { _, _ -> },
    onStartCooking: (Long) -> Unit = {},
    onAddToPlan: (Long) -> Unit = {},
    timers: List<CookingTimer> = emptyList(),
    timerClock: Long = 0L,
    onStartTimer: (key: String, label: String, seconds: Int) -> Unit = { _, _, _ -> },
    onCancelTimer: (String) -> Unit = {},
    onRecheckMedia: (Long) -> Unit = {},
    onCompleteRecipe: (Long) -> Unit = {},
    completionWorking: Boolean = false
) {
    BackHandler { onBack() }

    val baseServings = detail?.data?.recipe?.servings?.takeIf { it > 0 } ?: 2
    val currentServings = servings ?: baseServings
    val factor = ServingScaler.factor(baseServings, currentServings)
    val withNotifications = rememberWithNotificationPermission()
    var showSourceSheet by remember { mutableStateOf(false) }
    var prefillIngredientName by remember { mutableStateOf("") }

    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        val id = detail?.data?.recipe?.id
        if (uris.isNotEmpty() && id != null) onAttachMedia(id, uris)
    }
    var photoMenuOpen by remember { mutableStateOf(false) }
    var showFramePicker by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var showVideo by remember { mutableStateOf(false) }
    var addingIngredient by remember { mutableStateOf(false) }
    var confirmDeleteVideo by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val id = detail?.data?.recipe?.id
        if (uri != null && id != null) onPickPhoto(id, uri)
    }

    val context = LocalContext.current
    var editingIngredient by remember { mutableStateOf<RecipeIngredientEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = detail?.data?.recipe?.titleAr ?: "تفاصيل الوصفة",
                            maxLines = 1
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع"
                            )
                        }
                    },
                    actions = {
                        if (detail != null) {
                            IconButton(
                                onClick = { onAddToPlan(detail.data.recipe.id) },
                                modifier = Modifier.testTag("detail_add_to_plan_button")
                            ) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = "إضافة إلى جدول الوجبات")
                            }
                            IconButton(
                                onClick = { showDeleteConfirm = true },
                                modifier = Modifier.testTag("detail_delete_button")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "حذف الوصفة",
                                    tint = DangerRed
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (detail != null) {
                    Surface(
                        tonalElevation = 6.dp,
                        shadowElevation = 8.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val missingNow = detail.pantryMatch.ingredientMatches.count { scaledNeed(it, factor) > 0.0 }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .navigationBarsPadding(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onStartCooking(detail.data.recipe.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("start_cooking_button")
                            ) {
                                Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("بدء الطبخ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (missingNow > 0) {
                                    OutlinedButton(
                                        onClick = { onAddMissingToShopping(detail, factor) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp)
                                            .testTag("add_missing_shopping_button")
                                    ) {
                                        Icon(Icons.Default.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("إضافة النواقص ($missingNow)", maxLines = 1)
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { onMarkAsCooked(detail.data.recipe.id, factor) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .testTag("mark_cooked_button")
                                ) {
                                    Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("تم الطبخ", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            if (detail == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Text("جاري تحميل الوصفة...")
                }
                return@Scaffold
            }

            val recipe = detail.data.recipe
            val substitutions = remember(recipe.substitutionsJson) {
                parseSubstitutionsJson(recipe.substitutionsJson)
            }
            val steps = remember(recipe.stepsJson) {
                parseStepsJson(recipe.stepsJson)
            }
            val quality = remember(detail.data.ingredients, steps) {
                RecipeQualityCheck.check(
                    detail.data.ingredients.sortedBy { it.sortOrder }.map { RecipeQualityCheck.Ingredient(it.nameAr, it.isEstimated) },
                    steps
                )
            }
            val unusedNames = remember(quality) { quality.unusedInSteps.toSet() }
            val nutrition = remember(detail.data.ingredients, baseServings) {
                NutritionEstimator.estimate(
                    detail.data.ingredients.map { NutritionEstimator.Item(it.nameAr, it.quantity, it.unit) },
                    baseServings
                )
            }
            val completedSteps = remember(recipe.completedStepsJson) { parseStepsJson(recipe.completedStepsJson).toSet() }
            val hasSource = recipe.extractedVisualText.isNotBlank() || media.video != null || media.hasStills
            val verified = recipe.isVerified
            val hasPhoto = recipe.thumbnailUri.isNotBlank() &&
                !com.example.data.media.RecipeImageStore.isNoPhoto(recipe.thumbnailUri)

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Dish photo
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(18.dp))
                    ) {
                        DishImage(
                            imageUri = recipe.thumbnailUri,
                            titleAr = recipe.titleAr,
                            showTitleOnPlaceholder = true,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                            ) {
                                TextButton(
                                    onClick = { photoMenuOpen = true },
                                    modifier = Modifier.testTag("change_photo_button")
                                ) {
                                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (!hasPhoto) "إضافة صورة" else "تغيير الصورة")
                                }
                            }
                            DropdownMenu(expanded = photoMenuOpen, onDismissRequest = { photoMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("صورة من الجهاز") },
                                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                    onClick = {
                                        photoMenuOpen = false
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                                if (media.video != null || media.hasStills) {
                                    DropdownMenuItem(
                                        text = { Text("لقطة من المقطع") },
                                        leadingIcon = { Icon(Icons.Default.Movie, contentDescription = null) },
                                        onClick = {
                                            photoMenuOpen = false
                                            showFramePicker = true
                                        }
                                    )
                                }
                                if (hasPhoto) {
                                    DropdownMenuItem(
                                        text = { Text("إزالة الصورة") },
                                        leadingIcon = { Icon(Icons.Default.HideImage, contentDescription = null) },
                                        onClick = {
                                            photoMenuOpen = false
                                            onRemovePhoto(recipe.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (recipe.isSuggested) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (isSavedToMine) "وصفة مقترحة من التطبيق، ونسخة منها محفوظة في وصفاتي"
                                    else "وصفة مقترحة من التطبيق (ليست من وصفاتك).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!isSavedToMine) {
                                    Button(
                                        onClick = { onSaveSuggestion(recipe.id) },
                                        modifier = Modifier.testTag("detail_save_suggestion_button")
                                    ) {
                                        Text("حفظ في وصفاتي")
                                    }
                                }
                            }
                        }
                    }
                }

                // Header metadata card
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                DifficultyBadge(recipe.difficultyScore, recipe.difficultyLabelAr)
                                PlatformPill(recipe.sourcePlatform)
                                if (recipe.sourceLanguage.isNotBlank()) {
                                    PlatformPill("اللغة الأصلية: ${recipe.sourceLanguage}")
                                }
                                if (recipe.hasEstimatedQuantities && !verified) {
                                    EstimatedWarningPill()
                                }
                                if (verified) {
                                    Surface(color = HalalBadgeBg, shape = RoundedCornerShape(50)) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = HalalBadgeGreen, modifier = Modifier.size(14.dp))
                                            Text("تمت المراجعة", style = MaterialTheme.typography.labelSmall, color = HalalBadgeGreen)
                                        }
                                    }
                                }
                            }

                            if (recipe.summaryAr.isNotBlank()) {
                                Text(
                                    text = recipe.summaryAr,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.AccessTime,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "تحضير ${recipe.prepTimeMinutes}د • طبخ ${recipe.cookTimeMinutes}د",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }

                            ServingsStepper(
                                servings = currentServings,
                                baseServings = baseServings,
                                onChange = onServingsChange
                            )

                            if (nutrition != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Default.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "≈ ${nutrition.caloriesPerServing} سعرة • ${nutrition.proteinPerServing} جم بروتين للحصة",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Text(
                                        text = "(تقديري)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                        }
                    }
                }

                // Where the recipe and its clip came from, and a re-check for saved clips
                item {
                    SourceCard(
                        platform = recipe.sourcePlatform,
                        sourceUrl = recipe.sourceUrl,
                        media = media,
                        onOpenUrl = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(recipe.sourceUrl))) }
                        },
                        onRecheck = { onRecheckMedia(recipe.id) }
                    )
                }

                // No clip to follow: offer to complete the recipe from what is saved
                if (media.video == null) {
                    item {
                        CompletionCard(
                            working = completionWorking,
                            alreadyCompleted = completedSteps.isNotEmpty(),
                            onClick = { onCompleteRecipe(recipe.id) }
                        )
                    }
                }

                // Cooking reference: the saved video and stills, usable offline
                item {
                    CookingReferenceSection(
                        media = media,
                        busy = mediaBusy,
                        onPlayVideo = { showVideo = true },
                        onOpenStill = { viewerIndex = it },
                        onAttach = {
                            mediaPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onDeleteVideo = { confirmDeleteVideo = true }
                    )
                }

                // Halal Substitution Report Card
                if (recipe.hasHalalSubstitutions || substitutions.isNotEmpty()) {
                    item {
                        Surface(
                            color = HalalBadgeBg,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, HalalBadgeGreen.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.VerifiedUser,
                                        contentDescription = "تقرير البدائل الحلال",
                                        tint = HalalBadgeGreen
                                    )
                                    Text(
                                        text = "تقرير البدائل الحلال التلقائية",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = HalalBadgeGreen
                                    )
                                }
                                if (substitutions.isNotEmpty()) {
                                    substitutions.forEach { sub ->
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "• ${sub.originalItem}: يُستبدل بـ ${sub.halalReplacement}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = HalalBadgeGreen
                                            )
                                            if (sub.reasonAr.isNotBlank()) {
                                                Text(
                                                    text = sub.reasonAr,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                } else if (recipe.halalSubstitutionSummaryAr.isNotBlank()) {
                                    Text(
                                        text = recipe.halalSubstitutionSummaryAr,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HalalBadgeGreen
                                    )
                                }
                            }
                        }
                    }
                }

                // Quality check and "تمت المراجعة"
                item {
                    ReviewCard(
                        completedCount = steps.count { it in completedSteps },
                        canRegenerate = media.video != null,
                        completionWorking = completionWorking,
                        onRegenerate = { onCompleteRecipe(recipe.id) },
                        report = quality,
                        verified = verified,
                        hasSource = hasSource,
                        onCompare = { showSourceSheet = true },
                        onAddMissing = { name ->
                            prefillIngredientName = name
                            addingIngredient = true
                        },
                        onToggleVerified = { onSetVerified(recipe.id, it) }
                    )
                }

                // Ingredients with pantry matching
                item {
                    val match = detail.pantryMatch
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "المكونات الحلال ومطابقة المخزون",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasSource) {
                                TextButton(onClick = { showSourceSheet = true }) {
                                    Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("مقارنة بالمصدر", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Text(
                                text = "${match.availableCount} من ${match.totalCount} متوفر",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (match.missingCount == 0 && match.partialCount == 0) HalalBadgeGreen
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = {
                                if (match.totalCount == 0) 0f else match.availableCount.toFloat() / match.totalCount
                            },
                            color = HalalBadgeGreen,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                        )
                        Text(
                            text = "اضغط على أي مكون لتعديل اسمه أو مقداره",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Ingredients keep the groups the source used ("الدجاج", "الصلصة"…), each under its own header.
                val ingredientGroups = detail.pantryMatch.ingredientMatches.groupBy { it.ingredient.section.trim() }
                val showGroupHeaders = ingredientGroups.keys.any { it.isNotBlank() }
                ingredientGroups.entries.forEachIndexed { groupIndex, (sectionName, groupMatches) ->
                    if (showGroupHeaders) {
                        item(key = "ingredient_section_$groupIndex") {
                            IngredientSectionHeader(
                                title = sectionName.ifBlank { "مكونات أخرى" },
                                count = groupMatches.size,
                                availableCount = groupMatches.count { it.level == StockMatchLevel.AVAILABLE }
                            )
                        }
                    }
                    itemsIndexed(groupMatches, key = { _, m -> m.ingredient.id }) { _, match ->
                        IngredientMatchRow(
                            match = match,
                            factor = factor,
                            verified = verified,
                            notInSteps = !verified && match.ingredient.nameAr in unusedNames,
                            onEdit = { editingIngredient = match.ingredient },
                            onAddToShopping = {
                                onAddSingleIngredientToShopping(
                                    match.ingredient,
                                    ServingScaler.friendlyRound(scaledNeed(match, factor), match.ingredient.unit),
                                    recipe.titleAr
                                )
                            }
                        )
                    }
                }

                item {
                    TextButton(
                        onClick = {
                            prefillIngredientName = ""
                            addingIngredient = true
                        },
                        modifier = Modifier.testTag("add_ingredient_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("إضافة مكون")
                    }
                }

                // Steps Section
                item {
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "خطوات التحضير",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasSource) {
                            TextButton(onClick = { showSourceSheet = true }) {
                                Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("مقارنة بالمصدر", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                itemsIndexed(steps) { index, step ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(text = step, style = MaterialTheme.typography.bodyLarge)
                                if (!verified && step in completedSteps) {
                                    Text(
                                        text = "• خطوة مُكمّلة تلقائياً، راجعها",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarningAmber
                                    )
                                }
                                val durations = remember(step) { StepTimers.find(step) }
                                StepTimerChips(
                                    durations = durations,
                                    timerFor = { d -> timers.firstOrNull { it.id == "${recipe.id}:$index:${d.seconds}" } },
                                    now = timerClock,
                                    onStart = { d -> withNotifications { onStartTimer("$index:${d.seconds}", "الخطوة ${index + 1} (${StepTimers.shortLabel(d.seconds)})", d.seconds) } },
                                    onCancel = { onCancelTimer(it.id) }
                                )
                                val missingHere = quality.missingByStep[index]
                                if (!verified && !missingHere.isNullOrEmpty()) {
                                    Text(
                                        text = "تذكر هذه الخطوة ${missingHere.joinToString("، ")} وهي غير موجودة في المكونات",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarningAmber
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSourceSheet && detail != null) {
        SourceCompareSheet(
            text = detail.data.recipe.extractedVisualText,
            media = media,
            onDismiss = { showSourceSheet = false },
            onOpenStill = { index ->
                showSourceSheet = false
                viewerIndex = index
            },
            onPlayVideo = {
                showSourceSheet = false
                showVideo = true
            }
        )
    }

    editingIngredient?.let { ing ->
        EditIngredientDialog(
            title = "تعديل المكون",
            initialName = ing.nameAr,
            initialQuantity = IngredientNormalizer.formatQuantity(ing.quantity),
            initialUnit = ing.unit,
            onDismiss = { editingIngredient = null },
            onSave = { name, qty, unit ->
                onUpdateIngredient(ing, name, qty ?: ing.quantity, unit)
                editingIngredient = null
            },
            onDelete = {
                onDeleteIngredient(ing)
                editingIngredient = null
            }
        )
    }

    if (addingIngredient && detail != null) {
        EditIngredientDialog(
            title = "إضافة مكون",
            initialName = prefillIngredientName,
            initialQuantity = "1",
            initialUnit = "حبة",
            onDismiss = { addingIngredient = false },
            onSave = { name, qty, unit ->
                onAddIngredient(detail.data.recipe.id, name, qty ?: 1.0, unit)
                addingIngredient = false
            },
            onDelete = null
        )
    }

    val recipeId = detail?.data?.recipe?.id
    if (recipeId != null) {
        if (showFramePicker) {
            FramePickerDialog(
                media = media,
                loadFrame = { ms -> loadVideoFrame(recipeId, ms) },
                onPickStill = { file ->
                    showFramePicker = false
                    onUsePhotoFromFile(recipeId, file)
                },
                onPickMoment = { ms ->
                    showFramePicker = false
                    onUsePhotoFromVideo(recipeId, ms)
                },
                onDismiss = { showFramePicker = false }
            )
        }
        viewerIndex?.let { index ->
            StillsViewerDialog(
                stills = media.stills(),
                startIndex = index,
                onDismiss = { viewerIndex = null },
                onUseAsPhoto = { still ->
                    viewerIndex = null
                    onUsePhotoFromFile(recipeId, still.file)
                },
                onDelete = { still ->
                    viewerIndex = null
                    onDeleteImage(recipeId, still.file)
                }
            )
        }
        val video = media.video
        if (showVideo && video != null) {
            SavedVideoDialog(file = video, onDismiss = { showVideo = false })
        }
        if (confirmDeleteVideo) {
            AlertDialog(
                onDismissRequest = { confirmDeleteVideo = false },
                title = { Text("حذف المقطع المحفوظ؟") },
                text = { Text("ستبقى اللقطات والوصفة كما هي، ويُحذف ملف الفيديو فقط لتوفير المساحة.") },
                confirmButton = {
                    Button(onClick = {
                        confirmDeleteVideo = false
                        onDeleteVideo(recipeId)
                    }) { Text("حذف المقطع") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteVideo = false }) { Text("إلغاء") }
                }
            )
        }
    }

    if (showDeleteConfirm && detail != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف الوصفة") },
            text = { Text("هل أنت متأكد من حذف (${detail.data.recipe.titleAr})؟") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteRecipe(detail.data.recipe.id)
                        onBack()
                    }
                ) {
                    Text("حذف")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun IngredientMatchRow(
    match: IngredientStockMatch,
    factor: Double,
    verified: Boolean,
    notInSteps: Boolean,
    onEdit: () -> Unit,
    onAddToShopping: () -> Unit
) {
    val ing = match.ingredient
    val shownQty = ServingScaler.scale(ing.quantity, factor, ing.unit)
    val need = scaledNeed(match, factor)
    val (statusText, statusColor) = when {
        need <= 0.0 -> "متوفر" to HalalBadgeGreen
        match.level == StockMatchLevel.MISSING -> "غير متوفر" to DangerRed
        else -> "ينقص ${ServingScaler.format(ServingScaler.friendlyRound(need, ing.unit))} ${ing.unit}" to WarningAmber
    }
    val flagged = !verified && (ing.isEstimated || notInSteps)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (flagged) WarningAmber.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .testTag("ingredient_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // A small status dot reads faster than a coloured block and keeps dark screens calm.
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(statusColor)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = ing.nameAr,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor
                    )
                    if (ing.isEstimated && !verified) {
                        Text(
                            text = "• مقدار تقديري",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarningAmber
                        )
                    }
                    if (notInSteps) {
                        Text(
                            text = "• غير مذكور في الخطوات",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarningAmber
                        )
                    }
                }
                if (ing.halalNote.isNotBlank()) {
                    Text(
                        text = "بديل حلال: ${ing.halalNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HalalBadgeGreen
                    )
                }
            }
            Text(
                text = "${ServingScaler.format(shownQty)} ${ing.unit}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (need > 0.0) {
                IconButton(onClick = onAddToShopping) {
                    Icon(
                        Icons.Default.AddShoppingCart,
                        contentDescription = "إضافة ${ing.nameAr} لقائمة المقاضي",
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditIngredientDialog(
    title: String,
    initialName: String,
    initialQuantity: String,
    initialUnit: String,
    onDismiss: () -> Unit,
    onSave: (name: String, quantity: Double?, unit: String) -> Unit,
    onDelete: (() -> Unit)?
) {
    var nameText by remember { mutableStateOf(initialName) }
    var qtyText by remember { mutableStateOf(initialQuantity) }
    var unitText by remember { mutableStateOf(initialUnit) }
    val parsed = QuantityParser.parse(qtyText)
    val qtyError = qtyText.isNotBlank() && parsed == null
    val canSave = nameText.isNotBlank() && !qtyError

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("اسم المكون") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ingredient_name_field")
                )
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("الكمية") },
                    supportingText = {
                        Text(if (qtyError) "اكتب رقماً مثل 2 أو ١٫٥ أو 1/2" else "تقبل الأرقام العربية والكسور")
                    },
                    isError = qtyError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("ingredient_quantity_field")
                )
                OutlinedTextField(
                    value = unitText,
                    onValueChange = { unitText = it },
                    label = { Text("الوحدة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuantityParser.COMMON_UNITS.forEach { unit ->
                        FilterChip(
                            selected = unitText.trim() == unit,
                            onClick = { unitText = unit },
                            label = { Text(unit, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("حذف المكون من الوصفة", color = DangerRed)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(nameText.trim(), parsed, unitText.trim()) },
                enabled = canSave
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}

internal fun parseStepsJson(jsonStr: String): List<String> {
    return try {
        val arr = JSONArray(jsonStr)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun parseSubstitutionsJson(jsonStr: String): List<HalalSubstitutionRecord> {
    return try {
        val arr = JSONArray(jsonStr)
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            HalalSubstitutionRecord(
                originalItem = o.optString("originalItem"),
                halalReplacement = o.optString("halalReplacement"),
                reasonAr = o.optString("reasonAr")
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

/** What is still missing of one ingredient when the recipe is made at [factor] times its servings. */
internal fun scaledNeed(m: IngredientStockMatch, factor: Double): Double {
    val ing = m.ingredient
    if (abs(factor - 1.0) < 1e-9) {
        return if (m.level == StockMatchLevel.AVAILABLE) 0.0 else m.missingQuantityInIngredientUnit
    }
    if (m.level == StockMatchLevel.AVAILABLE && (ing.unit == "رشة" || ing.quantity <= 0.0)) return 0.0
    val missing = max(0.0, ing.quantity * factor - m.availableQuantityInIngredientUnit)
    return if (missing < 0.01) 0.0 else missing
}

/** `- / +` serving controls; every quantity on the page follows them. */
@Composable
internal fun ServingsStepper(servings: Int, baseServings: Int, onChange: (Int) -> Unit, large: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Default.People, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
        Text("الحصص", style = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium)
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onChange(servings - 1) },
                    enabled = servings > 1,
                    modifier = Modifier.size(if (large) 44.dp else 36.dp).testTag("servings_minus")
                ) { Icon(Icons.Default.Remove, contentDescription = "إنقاص الحصص") }
                Text(
                    text = "$servings",
                    style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.widthIn(min = 28.dp).padding(horizontal = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                IconButton(
                    onClick = { onChange(servings + 1) },
                    enabled = servings < 50,
                    modifier = Modifier.size(if (large) 44.dp else 36.dp).testTag("servings_plus")
                ) { Icon(Icons.Default.Add, contentDescription = "زيادة الحصص") }
            }
        }
        if (servings != baseServings) {
            TextButton(onClick = { onChange(baseServings) }) {
                Text("الأصل $baseServings", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Flags likely extraction mistakes and holds the "تمت المراجعة" switch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewCard(
    completedCount: Int,
    canRegenerate: Boolean,
    completionWorking: Boolean,
    onRegenerate: () -> Unit,
    report: RecipeQualityCheck.Report,
    verified: Boolean,
    hasSource: Boolean,
    onCompare: () -> Unit,
    onAddMissing: (String) -> Unit,
    onToggleVerified: (Boolean) -> Unit
) {
    Surface(
        color = if (verified) HalalBadgeBg else if (report.isClean) MaterialTheme.colorScheme.surfaceVariant else WarningAmberBg,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("review_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!verified) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (report.isClean) Icons.Default.FactCheck else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = if (report.isClean) MaterialTheme.colorScheme.primary else WarningAmber
                    )
                    Text(
                        text = if (report.isClean) "فحص الجودة: لا تعارض بين المكونات والخطوات"
                        else "فحص الجودة: ${report.issueCount} ملاحظة تستحق المراجعة",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (report.isClean) MaterialTheme.colorScheme.onSurface else WarningAmber
                    )
                }
                if (report.estimated.isNotEmpty()) {
                    Text(
                        text = "مقادير تقديرية (لم تُذكر أرقامها صراحة): ${report.estimated.joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (report.missingFromList.isNotEmpty()) {
                    Text(
                        text = "مذكورة في الخطوات وغير موجودة في المكونات (اضغط للإضافة):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        report.missingFromList.forEach { name ->
                            FilterChip(
                                selected = false,
                                onClick = { onAddMissing(name) },
                                label = { Text(name) },
                                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }
                }
                if (report.unusedInSteps.isNotEmpty()) {
                    Text(
                        text = "في المكونات ولا تذكرها الخطوات: ${report.unusedInSteps.joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (completedCount > 0) {
                    Text(
                        text = "خطوات مُكمّلة تلقائياً: $completedCount (معلّمة تحت كل خطوة)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (canRegenerate) {
                    TextButton(onClick = onRegenerate, enabled = !completionWorking) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (completionWorking) "جاري التحسين…" else "إعادة توليد وتكميل الوصفة")
                    }
                }
                if (hasSource) {
                    OutlinedButton(onClick = onCompare) {
                        Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("مقارنة بالنص واللقطات من المصدر")
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "تمت المراجعة",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (verified) HalalBadgeGreen else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (verified) "راجعت المكونات والخطوات؛ أُخفيت التنبيهات التقديرية"
                        else "فعّلها بعد التأكد من المكونات والخطوات لإخفاء التنبيهات",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = verified,
                    onCheckedChange = onToggleVerified,
                    colors = SwitchDefaults.colors(checkedTrackColor = HalalBadgeGreen),
                    modifier = Modifier.testTag("verified_switch")
                )
            }
        }
    }
}

/** What was heard and read from the source, plus its stills and video, for checking the recipe. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceCompareSheet(
    text: String,
    media: RecipeMedia,
    onDismiss: () -> Unit,
    onOpenStill: (Int) -> Unit,
    onPlayVideo: () -> Unit
) {
    val stills = remember(media) { media.stills() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("المقارنة بالمصدر", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "قارن المكونات والخطوات بما سُمع وقُرئ من المقطع ولقطاته",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (media.video != null) {
                item {
                    OutlinedButton(onClick = onPlayVideo) {
                        Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تشغيل المقطع المحفوظ")
                    }
                }
            }
            if (stills.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(stills) { i, still ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AsyncImage(
                                    model = still.file,
                                    contentDescription = still.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(width = 96.dp, height = 128.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenStill(i) }
                                )
                                Text(still.label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            if (text.isNotBlank()) {
                item {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
                        SelectionContainer {
                            Text(
                                text = text,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        "لا يوجد نص محفوظ من المصدر لهذه الوصفة؛ استخدم اللقطات أو المقطع للمقارنة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** Platform, saved link and what is kept on the phone, with a re-check for saved clips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceCard(
    platform: String,
    sourceUrl: String,
    media: RecipeMedia,
    onOpenUrl: () -> Unit,
    onRecheck: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.testTag("source_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("مصدر الوصفة والمقطع", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = "المنصة: ${platform.ifBlank { "غير محددة" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (sourceUrl.isNotBlank()) {
                SelectionContainer {
                    Text(
                        text = sourceUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2
                    )
                }
            }
            val local = when {
                media.video != null -> buildString {
                    append("مقطع محفوظ على الجهاز")
                    if (media.videoDurationMs > 0) append(" • ").append(com.example.ui.components.formatClock(media.videoDurationMs))
                    append(" • ").append(String.format(java.util.Locale.US, "%.1f ميجابايت", media.videoSizeBytes / (1024.0 * 1024.0)))
                    media.source?.let { src ->
                        append("\nالمصدر: ").append(src.origin)
                        if (src.savedAt > 0) {
                            append(" • ").append(
                                java.text.SimpleDateFormat("d/M/yyyy", java.util.Locale.US).format(java.util.Date(src.savedAt))
                            )
                        }
                    }
                }
                media.hasStills -> "لقطات محفوظة على الجهاز (${media.frames.size + media.images.size})، بلا مقطع"
                else -> "لا يوجد مقطع أو لقطات محفوظة لهذه الوصفة على الجهاز"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    Icons.Default.VideoLibrary,
                    contentDescription = null,
                    tint = if (media.video != null) HalalBadgeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(local, style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (sourceUrl.isNotBlank()) {
                    OutlinedButton(onClick = onOpenUrl, modifier = Modifier.testTag("open_source_url_button")) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("فتح المصدر الأصلي")
                    }
                }
                TextButton(onClick = onRecheck, modifier = Modifier.testTag("recheck_media_button")) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إعادة فحص المقاطع المحفوظة")
                }
            }
        }
    }
}

/** Prominent on recipes without a clip: fills in missing ingredients and steps from what is saved. */
@Composable
private fun CompletionCard(working: Boolean, alreadyCompleted: Boolean, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("completion_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "لا يوجد مقطع لهذه الوصفة",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Text(
                "يكمّل التطبيق المكونات والخطوات الناقصة ويرتب الخطوات من الاسم والمكونات والخطوات المحفوظة. تُعرض الإضافات قبل الحفظ، وتبقى معلّمة حتى تراجعها.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Button(
                onClick = onClick,
                enabled = !working,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("complete_recipe_button")
            ) {
                if (working) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("جاري تحسين الوصفة…")
                } else {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (alreadyCompleted) "إعادة توليد وتكميل الوصفة" else "تحسين وتكميل الوصفة")
                }
            }
        }
    }
}


/** Shows what "تحسين وتكميل الوصفة" would add before anything is saved. */
@Composable
fun CompletionPreviewDialog(
    preview: com.example.ui.CompletionUiState.Preview,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("الوصفة بعد التحسين والتكميل") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (preview.result.changesAr.isNotBlank()) {
                    item { Text(preview.result.changesAr, style = MaterialTheme.typography.bodyMedium) }
                }
                item {
                    Text(
                        if (preview.addedIngredients.isEmpty()) "لا مكونات جديدة"
                        else "مكونات مضافة (تقديرية): ${preview.addedIngredients.joinToString("، ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningAmber
                    )
                }
                item {
                    Text(
                        "عدد الخطوات: ${preview.result.steps.size}، منها ${preview.addedSteps} مضافة أو مُعادة الصياغة",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                itemsIndexed(preview.result.steps) { i, (text, added) ->
                    Text(
                        "${i + 1}. $text" + if (added) "  (مُكمّلة)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (added) WarningAmber else MaterialTheme.colorScheme.onSurface
                    )
                }
                item {
                    Text(
                        "المكونات الحالية والصورة والمقطع والسجل تبقى كما هي. راجع الإضافات ثم فعّل «تمت المراجعة».",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onApply, modifier = Modifier.testTag("apply_completion_button")) { Text("حفظ التحسينات") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun IngredientSectionHeader(title: String, count: Int, availableCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$availableCount من $count متوفر",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
