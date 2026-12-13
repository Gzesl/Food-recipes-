package com.example.ui.screens

import com.example.ui.components.BatchCompletionCard
import com.example.ui.BatchCompletionUiState
import com.example.ui.BatchCounts
import com.example.data.repository.RecipeRepository
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.RecipeDisplayModel
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import com.example.data.local.RecipeEntity
import com.example.ui.RecipeSection
import com.example.ui.SuggestionUiState
import com.example.ui.components.DishImage
import com.example.ui.RecipeFilter
import com.example.ui.RecipeSortMode
import com.example.ui.components.DifficultyBadge
import com.example.ui.components.EstimatedWarningPill
import com.example.ui.components.HalalPillBadge
import com.example.ui.components.PlatformPill
import com.example.ui.theme.HalalBadgeGreen

@Composable
fun RecipesScreen(
    recipes: List<RecipeDisplayModel>,
    totalCount: Int,
    searchQuery: String,
    selectedFilter: RecipeFilter,
    sortMode: RecipeSortMode,
    onSearchQueryChange: (String) -> Unit,
    onFilterSelected: (RecipeFilter) -> Unit,
    onSortModeSelected: (RecipeSortMode) -> Unit,
    onRecipeClick: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    onOpenAddRecipe: () -> Unit,
    onOpenTelegramImport: () -> Unit,
    section: RecipeSection,
    sectionCounts: Map<RecipeSection, Int>,
    onSectionSelected: (RecipeSection) -> Unit,
    savedSuggestionKey: (RecipeEntity) -> String,
    savedSuggestionKeys: Set<String>,
    onSaveSuggestion: (Long) -> Unit,
    suggestionState: SuggestionUiState,
    onGenerateSuggestions: (String) -> Unit,
    onOpenCookNow: () -> Unit,
    onOpenMealPlan: () -> Unit = {},
    batchCompletion: BatchCompletionUiState = BatchCompletionUiState.Idle,
    loadBatchCounts: suspend () -> BatchCounts = { BatchCounts(0, 0, 0, 0, 0) },
    onStartBatchCompletion: (RecipeRepository.CompletionScope, Boolean) -> Unit = { _, _ -> },
    onCancelBatchCompletion: () -> Unit = {},
    onDismissBatchCompletion: () -> Unit = {},
    forYouRecipes: List<RecipeDisplayModel> = emptyList(),
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                FloatingActionButton(
                    onClick = onOpenAddRecipe,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_recipe_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة وصفة جديدة")
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    EditorialHeaderBanner(
                        totalRecipes = totalCount,
                        readyFromPantry = recipes.count {
                            it.pantryMatch.totalCount > 0 && it.pantryMatch.missingCount == 0
                        },
                        onOpenAddRecipe = onOpenAddRecipe,
                        onOpenTelegramImport = onOpenTelegramImport
                    )
                }

                if (totalCount > 0) {
                    item {
                        BatchCompletionCard(
                            state = batchCompletion,
                            loadCounts = loadBatchCounts,
                            onStart = onStartBatchCompletion,
                            onCancel = onCancelBatchCompletion,
                            onDismiss = onDismissBatchCompletion
                        )
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onOpenMealPlan,
                        modifier = Modifier.fillMaxWidth().testTag("open_meal_plan_button")
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("جدول الوجبات الأسبوعي")
                    }
                }

                item {
                    SectionTabs(
                        section = section,
                        counts = sectionCounts,
                        onSectionSelected = onSectionSelected
                    )
                }

                if (section == RecipeSection.SUGGESTED) {
                    item {
                        SuggestionsIntro(
                            state = suggestionState,
                            onGenerate = onGenerateSuggestions,
                            onOpenCookNow = onOpenCookNow
                        )
                    }
                    if (forYouRecipes.isNotEmpty() && searchQuery.isBlank()) {
                        item {
                            ForYouRow(recipes = forYouRecipes, onRecipeClick = onRecipeClick)
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("ابحث بالاسم أو المكون...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "بحث") },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "مسح البحث")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("recipes_search_input")
                        )

                        Box {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .height(54.dp)
                                    .clickable { sortMenuExpanded = true }
                                    .testTag("sort_mode_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Sort,
                                        contentDescription = "ترتيب الوصفات",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = sortMode.labelAr,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                RecipeSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mode.labelAr,
                                                fontWeight = if (mode == sortMode) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            onSortModeSelected(mode)
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecipeFilter.entries.forEach { filter ->
                            val selected = filter == selectedFilter
                            FilterChip(
                                selected = selected,
                                onClick = { onFilterSelected(filter) },
                                label = { Text(filter.labelAr) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                if (recipes.isEmpty()) {
                    if (section == RecipeSection.MINE) {
                        item {
                            EmptyRecipesState(
                                hasAnyRecipes = (sectionCounts[RecipeSection.MINE] ?: 0) > 0,
                                onAddClick = onOpenAddRecipe,
                                onTelegramClick = onOpenTelegramImport
                            )
                        }
                    }
                } else {
                    items(recipes, key = { it.data.recipe.id }) { item ->
                        val recipe = item.data.recipe
                        RecipeCardItem(
                            item = item,
                            onClick = { onRecipeClick(recipe.id) },
                            onToggleFavorite = { onToggleFavorite(recipe.id, recipe.isFavorite) },
                            isSavedToMine = recipe.isSuggested && savedSuggestionKey(recipe) in savedSuggestionKeys,
                            onSaveSuggestion = { onSaveSuggestion(recipe.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialHeaderBanner(
    totalRecipes: Int,
    readyFromPantry: Int,
    onOpenAddRecipe: () -> Unit,
    onOpenTelegramImport: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_kitchen),
                contentDescription = "مطبخ وصفتي الحلال",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC112A1C),
                                Color(0xE6143924)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "وصفاتك المرتبة من الأسهل للأصعب",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Text(
                            text = "$totalRecipes وصفة محفوظة • $readyFromPantry جاهزة من مخزونك",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD5F0DF)
                        )
                    }
                    Surface(
                        color = Color(0x33FFFFFF),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF9DF0BE),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "حلال 100%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenAddRecipe,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("banner_add_link_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("رابط / فيديو")
                    }
                    OutlinedButton(
                        onClick = onOpenTelegramImport,
                        shape = RoundedCornerShape(12.dp),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x88FFFFFF)),
                        modifier = Modifier.testTag("banner_telegram_import_button")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("استيراد تيليجرام")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeCardItem(
    item: RecipeDisplayModel,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    isSavedToMine: Boolean,
    onSaveSuggestion: () -> Unit
) {
    val recipe = item.data.recipe
    val match = item.pantryMatch

    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recipe_card_${recipe.id}")
    ) {
        DishImage(
            imageUri = recipe.thumbnailUri,
            titleAr = recipe.titleAr,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DifficultyBadge(score = recipe.difficultyScore, labelAr = recipe.difficultyLabelAr)
                        if (!recipe.isSuggested) PlatformPill(platform = recipe.sourcePlatform)
                        if (recipe.sourceLanguage != "العربية" && recipe.sourceLanguage != "غير محدد") {
                            PlatformPill(platform = "مترجمة من ${recipe.sourceLanguage}")
                        }
                    }

                    Text(
                        text = recipe.titleAr,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite_button_${recipe.id}")
                ) {
                    Icon(
                        imageVector = if (recipe.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (recipe.isFavorite) "إزالة من المفضلة" else "إضافة للمفضلة",
                        tint = if (recipe.isFavorite) Color(0xFFD14343) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (recipe.summaryAr.isNotBlank()) {
                Text(
                    text = recipe.summaryAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.AccessTime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${recipe.totalTimeMinutes} دقيقة",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "${item.data.ingredients.size} مكونات",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (recipe.cookedCount > 0) {
                    Text(
                        text = "طُبخت ${recipe.cookedCount}×",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Smart Pantry Readiness Bar
            if (match.totalCount > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.Kitchen,
                                contentDescription = null,
                                tint = if (match.missingCount == 0) HalalBadgeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (match.missingCount == 0) {
                                    "جاهزة للطبخ! جميع المكونات متوفرة"
                                } else {
                                    "متوفر ${match.availableCount} من ${match.totalCount} مكونات بمخزونك"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (match.missingCount == 0) HalalBadgeGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { match.readinessRatio.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = if (match.missingCount == 0) HalalBadgeGreen else MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }

            if (recipe.isSuggested) {
                if (isSavedToMine) {
                    Text(
                        text = "محفوظة في وصفاتي",
                        style = MaterialTheme.typography.labelMedium,
                        color = HalalBadgeGreen
                    )
                } else {
                    OutlinedButton(
                        onClick = onSaveSuggestion,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_suggestion_${recipe.id}")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ في وصفاتي")
                    }
                }
            }

            if (recipe.hasHalalSubstitutions || recipe.hasEstimatedQuantities) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (recipe.hasHalalSubstitutions) {
                        HalalPillBadge(text = "تم استبدال مكونات غير حلال")
                    }
                    if (recipe.hasEstimatedQuantities) {
                        EstimatedWarningPill()
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTabs(
    section: RecipeSection,
    counts: Map<RecipeSection, Int>,
    onSectionSelected: (RecipeSection) -> Unit
) {
    TabRow(
        selectedTabIndex = section.ordinal,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.clip(RoundedCornerShape(14.dp))
    ) {
        RecipeSection.entries.forEach { s ->
            Tab(
                selected = s == section,
                onClick = { onSectionSelected(s) },
                text = { Text("${s.labelAr} (${counts[s] ?: 0})") },
                modifier = Modifier.testTag("section_tab_${s.name.lowercase()}")
            )
        }
    }
}

/** "مختارة لك": suggestions that fit the taste the app has learned on this device. */
@Composable
private fun ForYouRow(recipes: List<RecipeDisplayModel>, onRecipeClick: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("for_you_row")) {
        Text("مختارة لك", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "حسب ما تفتحه وتحفظه وتطبخه في التطبيق",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(recipes, key = { "fy_${it.data.recipe.id}" }) { item ->
                val r = item.data.recipe
                ElevatedCard(
                    onClick = { onRecipeClick(r.id) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(170.dp)
                ) {
                    DishImage(
                        imageUri = r.thumbnailUri,
                        titleAr = r.titleAr,
                        modifier = Modifier.fillMaxWidth().height(100.dp)
                    )
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            r.titleAr,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${r.difficultyLabelAr} · ${r.totalTimeMinutes} دقيقة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionsIntro(
    state: SuggestionUiState,
    onGenerate: (String) -> Unit,
    onOpenCookNow: () -> Unit
) {
    var request by rememberSaveable { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "وصفات يقترحها التطبيق، منفصلة عن وصفاتك. احفظ ما يعجبك في (وصفاتي). " +
                    "اطلب أي مطبخ أو فكرة وتُضاف وصفات جديدة فوراً بدون تحديث التطبيق.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            OutlinedTextField(
                value = request,
                onValueChange = { request = it },
                placeholder = { Text("مثال: أكلات هندية بالدجاج، حلى بدون فرن، عشاء خفيف…") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("generate_request_field")
            )
            Button(
                onClick = { onGenerate(request.trim()) },
                enabled = state !is SuggestionUiState.Generating,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("generate_suggestions_button")
            ) {
                if (state is SuggestionUiState.Generating) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("جاري التوليد…")
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("توليد وصفات جديدة بالذكاء الاصطناعي")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { onGenerate("") },
                    enabled = state !is SuggestionUiState.Generating
                ) {
                    Text("اقترح بمكوناتي")
                }
                TextButton(onClick = onOpenCookNow) {
                    Text("اختيار المكونات")
                }
            }
            if (state is SuggestionUiState.Error) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun EmptyRecipesState(
    hasAnyRecipes: Boolean,
    onAddClick: () -> Unit,
    onTelegramClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (hasAnyRecipes) Icons.Default.FilterList else Icons.Default.Restaurant,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = if (hasAnyRecipes) "لا توجد وصفات مطابقة للفلتر الحالي" else "ابدأ ببناء مكتبة وصفاتك الحلال",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (hasAnyRecipes) {
                    "جرّب تغيير البحث أو اختيار فلتر آخر."
                } else {
                    "أضف رابط فيديو من TikTok أو YouTube أو Instagram، أو استورد أرشيف قناة تيليجرام دفعة واحدة."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasAnyRecipes) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onAddClick) {
                        Text("إضافة وصفة الآن")
                    }
                    OutlinedButton(onClick = onTelegramClick) {
                        Text("استيراد تيليجرام")
                    }
                }
            }
        }
    }
}
