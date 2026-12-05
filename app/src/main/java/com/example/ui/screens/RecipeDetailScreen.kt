package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.PhotoCamera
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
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
import com.example.ui.theme.DangerRedBg
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg
import org.json.JSONArray

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    detail: RecipeDisplayModel?,
    onBack: () -> Unit,
    onAddMissingToShopping: (RecipeDisplayModel) -> Unit,
    onAddSingleIngredientToShopping: (RecipeIngredientEntity, Double, String) -> Unit,
    onUpdateIngredient: (RecipeIngredientEntity, Double, String) -> Unit,
    onMarkAsCooked: (Long) -> Unit,
    onDeleteRecipe: (Long) -> Unit,
    isSavedToMine: Boolean = false,
    onSaveSuggestion: (Long) -> Unit = {},
    onPickPhoto: (Long, Uri) -> Unit = { _, _ -> },
    onRemovePhoto: (Long) -> Unit = {}
) {
    BackHandler { onBack() }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val id = detail?.data?.recipe?.id
        if (uri != null && id != null) onPickPhoto(id, uri)
    }

    val context = LocalContext.current
    var editingIngredient by remember { mutableStateOf<RecipeIngredientEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showVisualText by remember { mutableStateOf(false) }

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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .navigationBarsPadding(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (detail.pantryMatch.missingCount > 0 || detail.pantryMatch.partialCount > 0) {
                                OutlinedButton(
                                    onClick = { onAddMissingToShopping(detail) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("add_missing_shopping_button")
                                ) {
                                    Icon(
                                        Icons.Default.ShoppingCartCheckout,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("إضافة النواقص")
                                }
                            }
                            Button(
                                onClick = { onMarkAsCooked(detail.data.recipe.id) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("mark_cooked_button")
                            ) {
                                Icon(
                                    Icons.Default.Restaurant,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("تم الطبخ (خصم المخزون)")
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
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                            ) {
                                TextButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.testTag("change_photo_button")
                                ) {
                                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (!hasPhoto) "إضافة صورة" else "تغيير الصورة")
                                }
                            }
                            if (hasPhoto) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                                ) {
                                    TextButton(onClick = { onRemovePhoto(recipe.id) }) {
                                        Text("إزالة")
                                    }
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
                                if (recipe.hasEstimatedQuantities) {
                                    EstimatedWarningPill()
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.People,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "${recipe.servings} حصص",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }

                            if (recipe.sourceUrl.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(recipe.sourceUrl))
                                            )
                                        }
                                    },
                                    modifier = Modifier.testTag("open_source_url_button")
                                ) {
                                    Icon(
                                        Icons.Default.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("فتح الفيديو / المصدر الأصلي")
                                }
                            }
                        }
                    }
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

                // Estimated quantities advisory
                if (recipe.hasEstimatedQuantities) {
                    item {
                        Surface(
                            color = WarningAmberBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = WarningAmber)
                                Text(
                                    text = "بعض المقادير تقديرية لعدم وجود أرقام صريحة في الفيديو. يمكنك الضغط على أي مكون لتعديل مقداره.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WarningAmber
                                )
                            }
                        }
                    }
                }

                // What was heard (audio transcript) and read (on-screen text), for verification
                if (recipe.extractedVisualText.isNotBlank()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "النصوص المقروءة من الفيديو والشاشة",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    IconButton(onClick = { showVisualText = !showVisualText }) {
                                        Icon(
                                            imageVector = if (showVisualText) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = "عرض النص"
                                        )
                                    }
                                }
                                if (!showVisualText) {
                                    Text(
                                        text = "اضغط لعرض ما سُمع وقُرئ من الفيديو والتحقق من المكونات",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AnimatedVisibility(visible = showVisualText) {
                                    SelectionContainer {
                                        Text(
                                            text = recipe.extractedVisualText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Ingredients Section with Smart Pantry Comparison
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "المكونات الحلال ومطابقة المخزون",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${detail.pantryMatch.availableCount}/${detail.pantryMatch.totalCount} متوفر",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                itemsIndexed(detail.pantryMatch.ingredientMatches, key = { _, m -> m.ingredient.id }) { _, match ->
                    IngredientMatchRow(
                        match = match,
                        onEdit = { editingIngredient = match.ingredient },
                        onAddToShopping = {
                            onAddSingleIngredientToShopping(
                                match.ingredient,
                                match.missingQuantityInIngredientUnit,
                                recipe.titleAr
                            )
                        }
                    )
                }

                // Steps Section
                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "خطوات التحضير",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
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
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    editingIngredient?.let { ing ->
        EditIngredientDialog(
            ingredient = ing,
            onDismiss = { editingIngredient = null },
            onSave = { qty, unit ->
                onUpdateIngredient(ing, qty, unit)
                editingIngredient = null
            }
        )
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
    onEdit: () -> Unit,
    onAddToShopping: () -> Unit
) {
    val ing = match.ingredient
    val (statusText, statusColor, bgColor) = when (match.level) {
        StockMatchLevel.AVAILABLE -> Triple("متوفر بالمخزون", HalalBadgeGreen, HalalBadgeBg)
        StockMatchLevel.PARTIAL -> Triple(
            "متوفر جزئياً • ينقص ${IngredientNormalizer.formatQuantity(match.missingQuantityInIngredientUnit)} ${ing.unit}",
            WarningAmber,
            WarningAmberBg
        )
        StockMatchLevel.MISSING -> Triple("غير متوفر بالمخزون", DangerRed, DangerRedBg)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = ing.nameAr,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (ing.isEstimated) {
                        Surface(color = WarningAmberBg, shape = RoundedCornerShape(50)) {
                            Text(
                                text = "تقديري",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarningAmber,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "${IngredientNormalizer.formatQuantity(ing.quantity)} ${ing.unit}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )

                Surface(color = bgColor, shape = RoundedCornerShape(8.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (match.level == StockMatchLevel.AVAILABLE) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor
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

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل المقدار")
                }
                if (match.level != StockMatchLevel.AVAILABLE) {
                    IconButton(onClick = onAddToShopping) {
                        Icon(
                            Icons.Default.AddShoppingCart,
                            contentDescription = "إضافة لقائمة المقاضي",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditIngredientDialog(
    ingredient: RecipeIngredientEntity,
    onDismiss: () -> Unit,
    onSave: (Double, String) -> Unit
) {
    var qtyText by remember { mutableStateOf(IngredientNormalizer.formatQuantity(ingredient.quantity)) }
    var unitText by remember { mutableStateOf(ingredient.unit) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تعديل مقدار (${ingredient.nameAr})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("الكمية") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = unitText,
                    onValueChange = { unitText = it },
                    label = { Text("الوحدة (جم، كوب، حبة...)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = qtyText.toDoubleOrNull() ?: ingredient.quantity
                    onSave(qty, unitText)
                }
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

private fun parseStepsJson(jsonStr: String): List<String> {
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
