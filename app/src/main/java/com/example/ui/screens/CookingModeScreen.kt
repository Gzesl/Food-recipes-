package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.media.RecipeMedia
import com.example.data.repository.RecipeDisplayModel
import com.example.domain.ServingScaler
import com.example.domain.StepTimers
import com.example.ui.CookingTimer
import com.example.ui.components.ActiveTimersBar
import com.example.ui.components.SavedVideoDialog
import com.example.ui.components.StepTimerChips
import com.example.ui.components.StillsViewerDialog
import com.example.ui.components.rememberWithNotificationPermission
import com.example.ui.components.stills
import com.example.ui.theme.HalalBadgeGreen
import kotlinx.coroutines.launch

/**
 * "بدء الطبخ": one big step at a time, checkable ingredients and steps, inline timers and the
 * saved video and stills, with the screen kept on.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookingModeScreen(
    detail: RecipeDisplayModel?,
    servings: Int?,
    onServingsChange: (Int) -> Unit,
    media: RecipeMedia,
    timers: List<CookingTimer>,
    timerClock: Long,
    onStartTimer: (key: String, label: String, seconds: Int) -> Unit,
    onCancelTimer: (String) -> Unit,
    onFinish: (Double) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    KeepScreenOnWindow()

    if (detail == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("جاري تحميل الوصفة...") }
        return
    }
    val recipe = detail.data.recipe
    val baseServings = recipe.servings.takeIf { it > 0 } ?: 2
    val current = servings ?: baseServings
    val factor = ServingScaler.factor(baseServings, current)
    val ingredients = remember(detail.data.ingredients) { detail.data.ingredients.sortedBy { it.sortOrder } }
    val steps = remember(recipe.stepsJson) { parseStepsJson(recipe.stepsJson) }
    val stills = remember(media) { media.stills() }
    val withNotifications = rememberWithNotificationPermission()
    val scope = rememberCoroutineScope()

    // Page 0: ingredients, then one page per step, then the finish page.
    val pageCount = steps.size + 2
    val pager = rememberPagerState { pageCount }
    var checkedIngredients by rememberSaveable(recipe.id) { mutableStateOf(setOf<Long>()) }
    var doneSteps by rememberSaveable(recipe.id) { mutableStateOf(setOf<Int>()) }
    var showVideo by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val recipeTimers = timers.filter { it.recipeId == recipe.id }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text(recipe.titleAr, maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("cooking_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                        }
                    },
                    actions = {
                        if (media.video != null) {
                            IconButton(onClick = { showVideo = true }) {
                                Icon(Icons.Default.PlayCircle, contentDescription = "تشغيل المقطع")
                            }
                        }
                        if (stills.isNotEmpty()) {
                            IconButton(onClick = { viewerIndex = 0 }) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = "لقطات الطبخ")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .navigationBarsPadding(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } },
                            enabled = pager.currentPage > 0,
                            modifier = Modifier.weight(1f).height(56.dp)
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = null)
                            Text("السابق", fontSize = 18.sp)
                        }
                        Button(
                            onClick = {
                                val page = pager.currentPage
                                if (page in 1..steps.size) doneSteps = doneSteps + (page - 1)
                                scope.launch { pager.animateScrollToPage((page + 1).coerceAtMost(pageCount - 1)) }
                            },
                            enabled = pager.currentPage < pageCount - 1,
                            modifier = Modifier.weight(1f).height(56.dp).testTag("cooking_next_button")
                        ) {
                            Text(if (pager.currentPage == 0) "ابدأ الخطوات" else "التالي", fontSize = 18.sp)
                            Icon(Icons.Default.ChevronLeft, contentDescription = null)
                        }
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val progress = if (steps.isEmpty()) 0f else doneSteps.size.toFloat() / steps.size
                LinearProgressIndicator(
                    progress = { progress },
                    color = HalalBadgeGreen,
                    modifier = Modifier.fillMaxWidth().height(6.dp).padding(top = 2.dp)
                )
                Text(
                    text = when (pager.currentPage) {
                        0 -> "المكونات • ${checkedIngredients.size} من ${ingredients.size} جاهز"
                        pageCount - 1 -> "النهاية"
                        else -> "الخطوة ${pager.currentPage} من ${steps.size}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ActiveTimersBar(recipeTimers, timerClock, onCancel = { onCancelTimer(it.id) })

                HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
                    when {
                        page == 0 -> IngredientsPage(
                            ingredients = ingredients.map { it.id to it },
                            factor = factor,
                            current = current,
                            baseServings = baseServings,
                            onServingsChange = onServingsChange,
                            checked = checkedIngredients,
                            onToggle = { id ->
                                checkedIngredients = if (id in checkedIngredients) checkedIngredients - id else checkedIngredients + id
                            }
                        )
                        page == pageCount - 1 -> FinishPage(
                            doneCount = doneSteps.size,
                            total = steps.size,
                            onFinish = { onFinish(factor) }
                        )
                        else -> {
                            val index = page - 1
                            val step = steps[index]
                            val durations = remember(step) { StepTimers.find(step) }
                            StepPage(
                                number = index + 1,
                                text = step,
                                done = index in doneSteps,
                                onToggleDone = {
                                    doneSteps = if (index in doneSteps) doneSteps - index else doneSteps + index
                                },
                                timers = {
                                    StepTimerChips(
                                        durations = durations,
                                        timerFor = { d -> recipeTimers.firstOrNull { it.id == "${recipe.id}:$index:${d.seconds}" } },
                                        now = timerClock,
                                        onStart = { d ->
                                            withNotifications {
                                                onStartTimer("$index:${d.seconds}", "الخطوة ${index + 1} (${StepTimers.shortLabel(d.seconds)})", d.seconds)
                                            }
                                        },
                                        onCancel = { onCancelTimer(it.id) },
                                        large = true
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    viewerIndex?.let { index ->
        StillsViewerDialog(
            stills = stills,
            startIndex = index,
            onDismiss = { viewerIndex = null },
            onUseAsPhoto = { viewerIndex = null },
            onDelete = { viewerIndex = null }
        )
    }
    val video = media.video
    if (showVideo && video != null) {
        SavedVideoDialog(file = video, onDismiss = { showVideo = false })
    }
}

@Composable
private fun IngredientsPage(
    ingredients: List<Pair<Long, com.example.data.local.RecipeIngredientEntity>>,
    factor: Double,
    current: Int,
    baseServings: Int,
    onServingsChange: (Int) -> Unit,
    checked: Set<Long>,
    onToggle: (Long) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item {
            ServingsStepper(servings = current, baseServings = baseServings, onChange = onServingsChange, large = true)
            Spacer(Modifier.height(4.dp))
        }
        // Same groups as the recipe page ("الدجاج", "الصلصة"…), each with its own header.
        val groups = ingredients.groupBy { it.second.section.trim() }
        val showHeaders = groups.keys.any { it.isNotBlank() }
        groups.entries.forEachIndexed { gi, (sectionName, groupItems) ->
            if (showHeaders) {
                item(key = "cook_section_$gi") {
                    Text(
                        text = sectionName.ifBlank { "مكونات أخرى" },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            itemsIndexed(groupItems, key = { _, p -> p.first }) { _, (id, ing) ->
                val isChecked = id in checked
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isChecked) HalalBadgeGreen.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (isChecked) HalalBadgeGreen.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { onToggle(id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            if (isChecked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (isChecked) HalalBadgeGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = ing.nameAr,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isChecked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${ServingScaler.format(ServingScaler.scale(ing.quantity, factor, ing.unit))} ${ing.unit}",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepPage(
    number: Int,
    text: String,
    done: Boolean,
    onToggleDone: () -> Unit,
    timers: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(50),
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("$number", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Text(
            text = text,
            fontSize = 26.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        timers()
        FilledTonalButton(onClick = onToggleDone, modifier = Modifier.height(52.dp)) {
            Icon(
                if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (done) HalalBadgeGreen else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(8.dp))
            Text(if (done) "تمت هذه الخطوة" else "تعليم الخطوة كمنجزة", fontSize = 18.sp)
        }
    }
}

@Composable
private fun FinishPage(doneCount: Int, total: Int, onFinish: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(Icons.Default.Restaurant, contentDescription = null, tint = HalalBadgeGreen, modifier = Modifier.size(72.dp))
        Text("بالعافية!", fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "أنجزت $doneCount من $total خطوات. سجّل الطبخ لتُخصم الكميات المستخدمة من المخزون.",
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().height(56.dp).testTag("cooking_finish_button")) {
            Icon(Icons.Default.Restaurant, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("تم الطبخ", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** FLAG_KEEP_SCREEN_ON for as long as cooking mode is open. */
@Composable
private fun KeepScreenOnWindow() {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}
