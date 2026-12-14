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
import com.example.ui.components.BudgetCard
import com.example.ui.components.BudgetDialog
import com.example.domain.ApplianceDetector
import com.example.domain.QuantityParser
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType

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
    onBack: () -> Unit,
    onAddMany: (recipeId: Long, servings: Int, targets: List<Pair<Long, String>>) -> Unit = { _, _, _ -> },
    planCost: com.example.ui.PlanCost? = null,
    budget: Double = 0.0,
    currency: String = "ر.س",
    calorieTarget: Int = 0,
    ownedAppliances: Set<String> = emptySet(),
    onSaveBudget: (Double, String) -> Unit = { _, _ -> },
    onSaveCalorieTarget: (Int) -> Unit = {},
    onSaveAppliances: (Set<String>) -> Unit = {}
) {
    var picking by remember { mutableStateOf<Pair<Long, String>?>(null) }
    /** A recipe chosen for "تحضير مسبق", waiting for its days and meals. */
    var prepping by remember { mutableStateOf<Triple<Long, String, Pair<Long, String>>?>(null) }
    var prepServings by remember { mutableStateOf(2) }
    var showBudget by remember { mutableStateOf(false) }
    var showCalories by remember { mutableStateOf(false) }
    var showAppliances by remember { mutableStateOf(false) }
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
                item {
                    BudgetCard(
                        budget = budget,
                        currency = currency,
                        spent = 0.0,
                        toBuy = planCost?.total ?: 0.0,
                        unpriced = planCost?.unpriced ?: 0,
                        onEditBudget = { showBudget = true },
                        title = if (planCost == null) "ميزانية الأسبوع" else "تكلفة نواقص الأسبوع (${planCost.items} صنف)"
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = calorieTarget > 0,
                            onClick = { showCalories = true },
                            leadingIcon = { Icon(Icons.Default.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(if (calorieTarget > 0) "هدفي $calorieTarget سعرة/يوم" else "هدف السعرات اليومي") },
                            modifier = Modifier.testTag("calorie_target_chip")
                        )
                        FilterChip(
                            selected = ownedAppliances.isNotEmpty(),
                            onClick = { showAppliances = true },
                            leadingIcon = { Icon(Icons.Default.Kitchen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(if (ownedAppliances.isEmpty()) "أدوات مطبخي" else "أدواتي (${ownedAppliances.size})") },
                            modifier = Modifier.testTag("appliances_chip")
                        )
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
                        onOpenRecipe = onOpenRecipe,
                        calorieTarget = calorieTarget,
                        onRepeat = { e ->
                            val rw = e.recipe ?: return@DayCard
                            prepServings = e.entry.servings
                            prepping = Triple(rw.recipe.id, rw.recipe.titleAr, e.entry.epochDay to e.entry.slot)
                        }
                    )
                }
            }
        }
    }

    picking?.let { (day, slot) ->
        RecipePickerDialog(
            title = "${PlanDays.dayName(day)} • $slot",
            recipes = recipes,
            ownedAppliances = ownedAppliances,
            onPick = { r, prep ->
                val servings = r.data.recipe.servings.takeIf { it > 0 } ?: 2
                if (prep) {
                    prepServings = servings
                    prepping = Triple(r.data.recipe.id, r.data.recipe.titleAr, day to slot)
                } else {
                    onAdd(day, slot, r.data.recipe.id, servings)
                }
                picking = null
            },
            onDismiss = { picking = null }
        )
    }

    prepping?.let { (recipeId, title, from) ->
        PlanTargetsDialog(
            title = "تحضير مسبق",
            subtitle = "$title • اختر الأيام والوجبات",
            days = (0..6).map { weekStart + it }.filter { it >= today || it == from.first },
            initialDays = setOf(from.first),
            initialSlots = setOf(from.second),
            // Meals that already have this recipe (e.g. the one being repeated) aren't added twice.
            alreadyPlanned = entries.filter { it.entry.recipeId == recipeId }.map { it.entry.epochDay to it.entry.slot }.toSet(),
            onConfirm = { targets -> onAddMany(recipeId, prepServings, targets); prepping = null },
            onDismiss = { prepping = null }
        )
    }

    if (showBudget) {
        BudgetDialog(
            budget = budget,
            currency = currency,
            onSave = { b, c -> onSaveBudget(b, c); showBudget = false },
            onDismiss = { showBudget = false }
        )
    }
    if (showCalories) {
        CalorieTargetDialog(
            current = calorieTarget,
            onSave = { onSaveCalorieTarget(it); showCalories = false },
            onDismiss = { showCalories = false }
        )
    }
    if (showAppliances) {
        AppliancesDialog(
            owned = ownedAppliances,
            onSave = { onSaveAppliances(it); showAppliances = false },
            onDismiss = { showAppliances = false }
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
    onOpenRecipe: (Long) -> Unit,
    calorieTarget: Int = 0,
    onRepeat: (MealPlanWithRecipe) -> Unit = {}
) {
    // Per person: one serving of each planned meal.
    val estimates = entries.mapNotNull { e ->
        val rw = e.recipe ?: return@mapNotNull null
        val base = rw.recipe.servings.takeIf { it > 0 } ?: 2
        NutritionEstimator.estimate(rw.ingredients.map { NutritionEstimator.Item(it.nameAr, it.quantity, it.unit) }, base)
    }
    val dayCalories = estimates.sumOf { it.caloriesPerServing }
    val dayProtein = estimates.sumOf { it.proteinPerServing }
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
                    Text(
                        " ≈ $dayCalories" + (if (calorieTarget > 0) " / $calorieTarget" else "") + " سعرة • $dayProtein جم بروتين للفرد",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (calorieTarget > 0 && dayCalories > 0) {
                val ratio = dayCalories.toFloat() / calorieTarget
                LinearProgressIndicator(
                    progress = { ratio.coerceIn(0f, 1f) },
                    color = when {
                        ratio > 1.1f -> WarningAmber
                        ratio >= 0.85f -> HalalBadgeGreen
                        else -> MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.fillMaxWidth().height(5.dp)
                )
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
                                onServingsChange = { onServingsChange(e.entry.id, it) },
                                onRepeat = { onRepeat(e) }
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
    onServingsChange: (Int) -> Unit,
    onRepeat: () -> Unit = {}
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
            IconButton(onClick = onRepeat, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Repeat, contentDescription = "تحضير مسبق: تكرار في أيام أخرى", modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "إزالة من الجدول", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Search and pick one of the saved recipes. Recipes the user's kitchen tools can make, and those
 * with more ingredients already in the pantry, come first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipePickerDialog(
    title: String,
    recipes: List<RecipeDisplayModel>,
    onPick: (RecipeDisplayModel, Boolean) -> Unit,
    onDismiss: () -> Unit,
    ownedAppliances: Set<String> = emptySet()
) {
    var query by remember { mutableStateOf("") }
    var fitsOnly by remember { mutableStateOf(false) }
    var prep by remember { mutableStateOf(false) }
    val missingTools = remember(recipes, ownedAppliances) {
        recipes.associate { r ->
            r.data.recipe.id to ApplianceDetector.missing(parseStepsJson(r.data.recipe.stepsJson), ownedAppliances)
        }
    }
    val shown = remember(query, recipes, fitsOnly, missingTools) {
        recipes
            .filter { query.isBlank() || it.data.recipe.titleAr.contains(query.trim(), ignoreCase = true) }
            .filter { !fitsOnly || missingTools[it.data.recipe.id].isNullOrEmpty() }
            .sortedWith(
                compareBy<RecipeDisplayModel> { if (missingTools[it.data.recipe.id].isNullOrEmpty()) 0 else 1 }
                    .thenByDescending { r ->
                        val m = r.pantryMatch
                        if (m.totalCount == 0) 0.0 else m.availableCount.toDouble() / m.totalCount
                    }
            )
            .take(60)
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (ownedAppliances.isNotEmpty()) {
                        FilterChip(selected = fitsOnly, onClick = { fitsOnly = !fitsOnly }, label = { Text("يناسب أدواتي فقط") })
                    }
                    FilterChip(
                        selected = prep,
                        onClick = { prep = !prep },
                        label = { Text("تحضير مسبق لعدة أيام") },
                        leadingIcon = { Icon(Icons.Default.Repeat, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("picker_meal_prep_chip")
                    )
                }
                if (shown.isEmpty()) {
                    Text("لا توجد وصفات مطابقة", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown, key = { it.data.recipe.id }) { r ->
                        val missing = missingTools[r.data.recipe.id].orEmpty()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPick(r, prep) }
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
                                    "${r.pantryMatch.availableCount} من ${r.pantryMatch.totalCount} متوفر" +
                                        if (missing.isNotEmpty()) " • يحتاج ${missing.joinToString("، ") { it.label }}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (missing.isNotEmpty()) WarningAmber else MaterialTheme.colorScheme.onSurfaceVariant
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

/** Choose several days and meals at once ("تحضير مسبق"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanTargetsDialog(
    title: String,
    subtitle: String,
    days: List<Long>,
    initialDays: Set<Long>,
    initialSlots: Set<String>,
    onConfirm: (List<Pair<Long, String>>) -> Unit,
    onDismiss: () -> Unit,
    exclude: Set<Pair<Long, String>> = emptySet(),
    alreadyPlanned: Set<Pair<Long, String>> = emptySet()
) {
    val today = remember { PlanDays.today() }
    var chosenDays by remember { mutableStateOf(initialDays) }
    var chosenSlots by remember { mutableStateOf(initialSlots.ifEmpty { setOf(MealSlot.LUNCH) }) }
    val targets = days.filter { it in chosenDays }
        .flatMap { d -> MealSlot.ALL.filter { it in chosenSlots }.map { d to it } }
        .filter { it !in exclude && it !in alreadyPlanned }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                Text("الأيام", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    days.forEach { d ->
                        FilterChip(
                            selected = d in chosenDays,
                            onClick = { chosenDays = if (d in chosenDays) chosenDays - d else chosenDays + d },
                            label = { Text(if (d == today) "اليوم" else "${PlanDays.dayName(d)} ${PlanDays.shortDate(d)}") }
                        )
                    }
                }
                Text("الوجبات", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MealSlot.ALL.forEach { slotName ->
                        FilterChip(
                            selected = slotName in chosenSlots,
                            onClick = { chosenSlots = if (slotName in chosenSlots) chosenSlots - slotName else chosenSlots + slotName },
                            label = { Text(slotName) }
                        )
                    }
                }
                if (targets.size > 1) {
                    Text(
                        "ستُضاف إلى ${targets.size} وجبات، وتُجمع مقاديرها في المقاضي مرة واحدة.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(targets) }, enabled = targets.isNotEmpty(), modifier = Modifier.testTag("plan_targets_confirm")) {
                Text(if (targets.size > 1) "إضافة (${targets.size})" else "إضافة")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun CalorieTargetDialog(current: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(if (current > 0) current.toString() else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("هدف السعرات اليومي") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("سعرة حرارية للفرد في اليوم") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1600, 2000, 2500).forEach { v ->
                        FilterChip(selected = text == v.toString(), onClick = { text = v.toString() }, label = { Text("$v") })
                    }
                }
                Text(
                    "السعرات في الجدول تقديرية من المكونات، لحصة واحدة من كل وجبة. اتركه فارغاً لإخفاء الهدف.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(QuantityParser.parse(text)?.toInt() ?: 0) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppliancesDialog(owned: Set<String>, onSave: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(owned) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("أدوات مطبخي") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "اختر ما عندك، فتظهر أولاً عند اختيار الوجبات الوصفات التي لا تحتاج أداة غير متوفرة. الموقد والقدور العادية مفترضة دائماً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ApplianceDetector.ALL.forEach { a ->
                        FilterChip(
                            selected = a.id in chosen,
                            onClick = { chosen = if (a.id in chosen) chosen - a.id else chosen + a.id },
                            label = { Text(a.label) }
                        )
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(chosen) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

/** From a recipe page: choose one or more days and meals (several = "تحضير مسبق"). */
@Composable
fun AddToPlanDialog(
    recipeTitle: String,
    servings: Int,
    onConfirm: (List<Pair<Long, String>>) -> Unit,
    onDismiss: () -> Unit
) {
    val today = remember { PlanDays.today() }
    PlanTargetsDialog(
        title = "إضافة إلى جدول الوجبات",
        subtitle = "$recipeTitle • ${ServingScaler.format(servings.toDouble())} حصص • اختر يوماً أو أكثر للتحضير المسبق",
        days = (0..13).map { today + it },
        initialDays = setOf(today),
        initialSlots = setOf(MealSlot.LUNCH),
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
