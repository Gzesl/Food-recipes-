package com.example.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MealPlanWithRecipe
import com.example.data.local.MealSlot
import com.example.data.repository.RecipeDisplayModel
import com.example.domain.NutritionEstimator
import com.example.domain.PlanDays
import com.example.domain.ServingScaler
import com.example.ui.components.DishImage

/** "جدول الوجبات": a week of breakfast, lunch and dinner, with one tap to shop for it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealPlanScreen(
    weekStart: Long,
    entries: List<MealPlanWithRecipe>,
    recipes: List<RecipeDisplayModel>,
    onShiftWeek: (Int) -> Unit,
    onAdd: (epochDay: Long, slot: String, recipeId: Long, servings: Int) -> Unit,
    onRemove: (Long) -> Unit,
    onServingsChange: (Long, Int) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onSendToShopping: () -> Unit,
    onBack: () -> Unit
) {
    var picking by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val today = remember { PlanDays.today() }
    val plannedCount = entries.count { it.recipe != null }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("جدول الوجبات") },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
                    }
                )
            },
            bottomBar = {
                if (plannedCount > 0) {
                    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onSendToShopping,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .navigationBarsPadding()
                                .height(52.dp)
                                .testTag("plan_send_shopping_button")
                        ) {
                            Icon(Icons.Default.ShoppingCartCheckout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("إرسال نواقص الأسبوع إلى المقاضي ($plannedCount وجبة)", maxLines = 1)
                        }
                    }
                }
            }
        ) { padding ->
            LazyColumn(
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onShiftWeek(-1) }) { Icon(Icons.Default.ChevronRight, contentDescription = "الأسبوع السابق") }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "${PlanDays.shortDate(weekStart)} – ${PlanDays.shortDate(weekStart + 6)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (today !in weekStart..(weekStart + 6)) {
                                TextButton(onClick = { onShiftWeek(0) }) { Text("العودة لهذا الأسبوع") }
                            } else {
                                Text("هذا الأسبوع", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(onClick = { onShiftWeek(1) }) { Icon(Icons.Default.ChevronLeft, contentDescription = "الأسبوع التالي") }
                    }
                }
                items((0..6).map { weekStart + it }, key = { it }) { day ->
                    DayCard(
                        day = day,
                        isToday = day == today,
                        entries = entries.filter { it.entry.epochDay == day },
                        onAddSlot = { slot -> picking = day to slot },
                        onRemove = onRemove,
                        onServingsChange = onServingsChange,
                        onOpenRecipe = onOpenRecipe
                    )
                }
            }
        }
    }

    picking?.let { (day, slot) ->
        RecipePickerDialog(
            title = "${PlanDays.dayName(day)} • $slot",
            recipes = recipes,
            onPick = { r ->
                onAdd(day, slot, r.data.recipe.id, r.data.recipe.servings.takeIf { it > 0 } ?: 2)
                picking = null
            },
            onDismiss = { picking = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayCard(
    day: Long,
    isToday: Boolean,
    entries: List<MealPlanWithRecipe>,
    onAddSlot: (String) -> Unit,
    onRemove: (Long) -> Unit,
    onServingsChange: (Long, Int) -> Unit,
    onOpenRecipe: (Long) -> Unit
) {
    val dayCalories = entries.sumOf { e ->
        val rw = e.recipe ?: return@sumOf 0
        val base = rw.recipe.servings.takeIf { it > 0 } ?: 2
        NutritionEstimator.estimate(rw.ingredients.map { NutritionEstimator.Item(it.nameAr, it.quantity, it.unit) }, base)
            ?.caloriesPerServing ?: 0
    }
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isToday) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${PlanDays.dayName(day)} ${PlanDays.shortDate(day)}" + if (isToday) " • اليوم" else "",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (dayCalories > 0) {
                    Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                    Text(" ≈ $dayCalories سعرة للفرد", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            MealSlot.ALL.forEach { slot ->
                val inSlot = entries.filter { it.entry.slot == slot && it.recipe != null }
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        slot,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(44.dp).padding(top = 10.dp)
                    )
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        inSlot.forEach { e ->
                            PlannedMeal(
                                entry = e,
                                onOpen = { onOpenRecipe(e.entry.recipeId) },
                                onRemove = { onRemove(e.entry.id) },
                                onServingsChange = { onServingsChange(e.entry.id, it) }
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { onAddSlot(slot) },
                            label = { Text(if (inSlot.isEmpty()) "إضافة" else "") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = "إضافة وجبة", modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlannedMeal(
    entry: MealPlanWithRecipe,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    onServingsChange: (Int) -> Unit
) {
    val recipe = entry.recipe?.recipe ?: return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.widthIn(max = 260.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            DishImage(
                imageUri = recipe.thumbnailUri,
                titleAr = recipe.titleAr,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
            )
            Column(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .weight(1f, fill = false)
                    .clickable(onClick = onOpen)
            ) {
                Text(recipe.titleAr, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "−",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.clickable(enabled = entry.entry.servings > 1) { onServingsChange(entry.entry.servings - 1) }.padding(horizontal = 6.dp)
                    )
                    Text("${entry.entry.servings} حصص", style = MaterialTheme.typography.labelSmall)
                    Text(
                        "+",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.clickable { onServingsChange(entry.entry.servings + 1) }.padding(horizontal = 6.dp)
                    )
                }
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "إزالة من الجدول", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** Search and pick one of the saved recipes. */
@Composable
fun RecipePickerDialog(
    title: String,
    recipes: List<RecipeDisplayModel>,
    onPick: (RecipeDisplayModel) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(query, recipes) {
        recipes.filter { query.isBlank() || it.data.recipe.titleAr.contains(query.trim(), ignoreCase = true) }.take(60)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("ابحث في وصفاتك") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (shown.isEmpty()) {
                    Text("لا توجد وصفات مطابقة", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown, key = { it.data.recipe.id }) { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(r) }
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DishImage(
                                imageUri = r.data.recipe.thumbnailUri,
                                titleAr = r.data.recipe.titleAr,
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.data.recipe.titleAr, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${r.pantryMatch.availableCount} من ${r.pantryMatch.totalCount} متوفر",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

/** From a recipe page: choose the day of the shown week and the meal. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddToPlanDialog(
    recipeTitle: String,
    servings: Int,
    onConfirm: (epochDay: Long, slot: String) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { PlanDays.today() }
    val days = remember(today) { (0..13).map { today + it } }
    var day by remember { mutableStateOf(today) }
    var slot by remember { mutableStateOf(MealSlot.LUNCH) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة إلى جدول الوجبات") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$recipeTitle • ${ServingScaler.format(servings.toDouble())} حصص", style = MaterialTheme.typography.bodyMedium)
                Text("اليوم", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    days.forEach { d ->
                        FilterChip(
                            selected = d == day,
                            onClick = { day = d },
                            label = { Text(if (d == today) "اليوم" else "${PlanDays.dayName(d)} ${PlanDays.shortDate(d)}") }
                        )
                    }
                }
                Text("الوجبة", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MealSlot.ALL.forEach { s ->
                        FilterChip(selected = s == slot, onClick = { slot = s }, label = { Text(s) })
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onConfirm(day, slot) }) { Text("إضافة") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
