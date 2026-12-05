package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ChoiceCategory
import com.example.domain.CookNowMatch
import com.example.domain.CookNowResult
import com.example.domain.IngredientCatalog
import com.example.domain.IngredientChoice
import com.example.ui.SuggestionUiState
import com.example.ui.components.DifficultyBadge
import com.example.ui.components.DishImage
import com.example.ui.theme.HalalBadgeGreen

/**
 * "وش أقدر أطبخ؟": tick what you have (pantry stock is ticked automatically) and see which
 * recipes can be made now, or are missing only one or two items. Easiest recipes come first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CookNowScreen(
    selectedIds: Set<String>,
    pantryIds: Set<String>,
    assumeStaples: Boolean,
    result: CookNowResult,
    suggestionState: SuggestionUiState,
    onToggleChoice: (String) -> Unit,
    onClearSelection: () -> Unit,
    onAssumeStaplesChange: (Boolean) -> Unit,
    onRecipeClick: (Long) -> Unit,
    onAddMissingToShopping: (CookNowMatch) -> Unit,
    onSuggestRecipes: () -> Unit,
    avoidedIds: Set<String> = emptySet(),
    onToggleAvoid: (String) -> Unit = {},
    lookupBusy: Boolean = false,
    onAddCustom: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveCustom: (String) -> Unit = {},
    customItems: List<IngredientChoice> = emptyList(),
    modifier: Modifier = Modifier
) {
    // Re-read the catalog when the user's own items change.
    val categories = remember(customItems) { IngredientCatalog.byCategory() }
    var tab by rememberSaveable { mutableStateOf(0) }
    var avoidMode by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val expanded = remember {
        mutableStateMapOf<ChoiceCategory, Boolean>().apply {
            put(ChoiceCategory.POULTRY, true)
            put(ChoiceCategory.MEAT, true)
            put(ChoiceCategory.FROZEN, true)
            put(ChoiceCategory.CUSTOM, true)
        }
    }
    val haveCount = (selectedIds + pantryIds).size
    val resultCount = result.ready.size + result.almost.size

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "وش أقدر أطبخ؟",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "اختر المكونات الموجودة عندك، وما في مخزون المطبخ محسوب تلقائياً.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                TabRow(selectedTabIndex = tab, modifier = Modifier.clip(RoundedCornerShape(14.dp))) {
                    Tab(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        text = { Text("مكوناتي ($haveCount)") },
                        modifier = Modifier.testTag("cook_now_tab_ingredients")
                    )
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text("ماذا أطبخ ($resultCount)") },
                        modifier = Modifier.testTag("cook_now_tab_results")
                    )
                }
            }

            if (tab == 0) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("الأساسيات متوفرة دائماً", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "ملح، زيت، سكر، بهارات",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = assumeStaples, onCheckedChange = onAssumeStaplesChange)
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = !avoidMode,
                            onClick = { avoidMode = false },
                            label = { Text("عندي") },
                            modifier = Modifier.testTag("cook_now_mode_have")
                        )
                        FilterChip(
                            selected = avoidMode,
                            onClick = { avoidMode = true },
                            label = { Text("أتجنبه (${avoidedIds.size})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.testTag("cook_now_mode_avoid")
                        )
                    }
                }
                if (avoidMode) {
                    item {
                        Text(
                            "اختر المكونات التي لا تريدها أبداً؛ تُستبعد الوصفات التي فيها من النتائج وتُراعى في الاقتراحات.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("ابحث عن أي مكون أو منتج…") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotBlank()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "مسح البحث")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("cook_now_search")
                    )
                }
                if (selectedIds.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "اخترت ${selectedIds.size} مكون",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearSelection) { Text("مسح الاختيار") }
                        }
                    }
                }

                val folded = IngredientCatalog.fold(query)
                val exactMatch = folded.isNotBlank() && categories.values.flatten().any {
                    IngredientCatalog.fold(it.nameAr) == folded || it.keywords.any { k -> IngredientCatalog.fold(k) == folded }
                }
                if (folded.isNotBlank() && !exactMatch) {
                    item(key = "add_custom") {
                        AddCustomCard(
                            query = query.trim(),
                            busy = lookupBusy,
                            onAdd = { askAi ->
                                onAddCustom(query.trim(), askAi)
                                if (!askAi) query = ""
                            }
                        )
                    }
                }
                categories.forEach { (category, choices) ->
                    val visible = if (folded.isBlank()) choices else choices.filter {
                        IngredientCatalog.fold(it.nameAr).contains(folded) ||
                            it.keywords.any { k -> IngredientCatalog.fold(k).contains(folded) }
                    }
                    if (visible.isEmpty()) return@forEach
                    val open = folded.isNotBlank() || expanded[category] == true
                    val pickedHere = visible.count { it.id in selectedIds || it.id in pantryIds }
                    item(key = "cat_${category.name}") {
                        CategoryCard(
                            category = category,
                            choices = visible,
                            pickedCount = pickedHere,
                            open = open,
                            selectedIds = selectedIds,
                            pantryIds = pantryIds,
                            avoidedIds = avoidedIds,
                            avoidMode = avoidMode,
                            onToggleOpen = { expanded[category] = !open },
                            onToggleChoice = { id -> if (avoidMode) onToggleAvoid(id) else onToggleChoice(id) },
                            onRemoveCustom = onRemoveCustom
                        )
                    }
                }

                item {
                    Button(
                        onClick = { tab = 1 },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("cook_now_show_results")
                    ) {
                        Text("عرض الوصفات المناسبة ($resultCount)")
                    }
                }
            } else {
                item {
                    SuggestCard(state = suggestionState, enabled = haveCount > 0, onSuggest = onSuggestRecipes)
                }
                if (resultCount == 0) {
                    item {
                        Text(
                            text = if (haveCount == 0) {
                                "اختر بعض المكونات من تبويب (مكوناتي) لتظهر الوصفات المناسبة."
                            } else {
                                "لا توجد وصفة محفوظة تناسب هذه المكونات بعد. جرّب (اقترح وصفات) أو أضف مكونات أخرى."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (result.ready.isNotEmpty()) {
                    item { SectionTitle("تقدر تطبخها الآن (${result.ready.size})") }
                    items(result.ready, key = { "ready_${it.recipe.recipe.id}" }) { match ->
                        CookNowRecipeRow(match, onRecipeClick, onAddMissingToShopping)
                    }
                }
                if (result.almost.isNotEmpty()) {
                    item { SectionTitle("ينقصها مكون أو مكونان (${result.almost.size})") }
                    items(result.almost, key = { "almost_${it.recipe.recipe.id}" }) { match ->
                        CookNowRecipeRow(match, onRecipeClick, onAddMissingToShopping)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryCard(
    category: ChoiceCategory,
    choices: List<IngredientChoice>,
    pickedCount: Int,
    open: Boolean,
    selectedIds: Set<String>,
    pantryIds: Set<String>,
    avoidedIds: Set<String>,
    avoidMode: Boolean,
    onToggleOpen: () -> Unit,
    onToggleChoice: (String) -> Unit,
    onRemoveCustom: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleOpen),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(category.labelAr, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (pickedCount > 0) {
                    Text(
                        "$pickedCount مختار",
                        style = MaterialTheme.typography.labelMedium,
                        color = HalalBadgeGreen
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(visible = open) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    choices.forEach { choice ->
                        val inPantry = choice.id in pantryIds
                        val picked = choice.id in selectedIds
                        val avoided = choice.id in avoidedIds
                        val label = when {
                            avoided -> "${choice.nameAr} · أتجنبه"
                            inPantry && !avoidMode -> "${choice.nameAr} · بالمخزون"
                            else -> choice.nameAr
                        }
                        FilterChip(
                            selected = if (avoidMode) avoided else picked || inPantry,
                            // Pantry stock is managed in "مخزون المطبخ", so it cannot be unticked here.
                            onClick = { if (avoidMode || !inPantry) onToggleChoice(choice.id) },
                            label = { Text(label) },
                            trailingIcon = if (choice.category == ChoiceCategory.CUSTOM && !avoidMode) {
                                {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "حذف ${choice.nameAr} من القائمة",
                                        modifier = Modifier.size(16.dp).clickable { onRemoveCustom(choice.id) }
                                    )
                                }
                            } else null,
                            colors = if (avoidMode || avoided) FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer
                            ) else FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("choice_${choice.id}")
                        )
                    }
                }
            }
        }
    }
}

/** Shown when a search finds nothing: add the item as typed, or let the AI name and file it. */
@Composable
private fun AddCustomCard(query: String, busy: Boolean, onAdd: (askAi: Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("cook_now_add_custom")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "«$query» غير موجود في القائمة. أضفه لتختاره دائماً، أو دع الذكاء الاصطناعي يتعرف عليه ويضعه في قسمه المناسب.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { onAdd(true) }, enabled = !busy, shape = RoundedCornerShape(12.dp)) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("جاري التعرف…")
                    } else {
                        Text("تعرّف عليه بالذكاء الاصطناعي")
                    }
                }
                TextButton(onClick = { onAdd(false) }, enabled = !busy) { Text("أضف كما هو") }
            }
        }
    }
}

@Composable
private fun SuggestCard(state: SuggestionUiState, enabled: Boolean, onSuggest: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "تبي أفكار جديدة؟ يقترح التطبيق وصفات حلال بهذه المكونات وتُحفظ في (وصفات مقترحة).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Button(
                onClick = onSuggest,
                enabled = enabled && state !is SuggestionUiState.Generating,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("cook_now_suggest_button")
            ) {
                if (state is SuggestionUiState.Generating) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("جاري الاقتراح…")
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("اقترح وصفات بهذه المكونات")
                }
            }
            if (state is SuggestionUiState.Error) {
                Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CookNowRecipeRow(
    match: CookNowMatch,
    onRecipeClick: (Long) -> Unit,
    onAddMissingToShopping: (CookNowMatch) -> Unit
) {
    val recipe = match.recipe.recipe
    ElevatedCard(
        onClick = { onRecipeClick(recipe.id) },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("cook_now_recipe_${recipe.id}")
    ) {
        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DishImage(
                imageUri = recipe.thumbnailUri,
                titleAr = recipe.titleAr,
                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(12.dp))
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    recipe.titleAr,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DifficultyBadge(score = recipe.difficultyScore, labelAr = recipe.difficultyLabelAr)
                    Text(
                        "${recipe.totalTimeMinutes} دقيقة · ${if (recipe.isSuggested) "مقترحة" else "وصفاتي"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (match.missing.isNotEmpty()) {
                    Text(
                        "ينقصك: " + match.missing.joinToString("، ") { it.nameAr },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = { onAddMissingToShopping(match) }) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("أضف الناقص لقائمة المقاضي")
                    }
                } else {
                    Text("كل المكونات متوفرة", style = MaterialTheme.typography.bodySmall, color = HalalBadgeGreen)
                }
            }
        }
    }
}
