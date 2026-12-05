package com.example.ui.screens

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.network.CartSection
import com.example.ui.ChefMessage
import com.example.ui.ChefRecipe
import com.example.ui.components.DifficultyBadge
import com.example.ui.components.DishImage
import com.example.ui.theme.HalalBadgeGreen

private val QUICK_PROMPTS = listOf(
    "اقترح عشاء سريع بالدجاج لأربعة أشخاص",
    "أبي طبق ياباني حلال سهل",
    "علمني أكلة مغربية تقليدية",
    "وش أطبخ من المجمدات اللي عندي؟",
    "عبي لي الثلاجة: عربة تسوق كاملة لأسبوع لعائلة من 4",
    "حلى سهل بدون فرن"
)

/**
 * "الشيف": an Arabic AI chef chat. Recipes it writes can be saved to "وصفاتي" in one tap (with
 * their missing ingredients sent to the shopping list), and a full supermarket cart grouped by
 * store section can be added to the shopping list at once.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChefScreen(
    messages: List<ChefMessage>,
    busy: Boolean,
    error: String?,
    hasApiKey: Boolean,
    onSend: (String) -> Unit,
    onRetry: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onSaveRecipe: (messageId: Long, index: Int, addMissing: Boolean) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onAddCart: (messageId: Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    // Items in the list: optional key notice and welcome card, then messages, typing row and error.
    val itemCount = (if (!hasApiKey) 1 else 0) + (if (messages.isEmpty()) 1 else 0) +
        messages.size + (if (busy) 1 else 0) + (if (error != null) 1 else 0)

    // Keep the latest message in view when a message arrives and when the keyboard opens
    // (the list gets shorter, so without this the newest messages would slide out of sight).
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(itemCount) {
        if (messages.isNotEmpty() && itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }
    // Follows the keyboard frame by frame while it slides open, so the last message stays
    // just above the input bar.
    LaunchedEffect(imeBottom) {
        if (imeBottom > 0 && messages.isNotEmpty() && itemCount > 0) listState.scrollToItem(itemCount - 1, scrollOffset = 100_000)
    }

    fun send(text: String) {
        if (text.isBlank() || busy) return
        onSend(text)
        input = ""
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // imePadding() lifts the whole column (list + input bar) above the keyboard; the list
        // takes the remaining height, so messages are never drawn under the keyboard.
        Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("الشيف", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "اطلب أي طبق من أي بلد، أو عربة تسوق كاملة للسوبرماركت. كل شيء حلال.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = onClear, modifier = Modifier.testTag("chef_clear")) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "محادثة جديدة")
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("chef_messages"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!hasApiKey) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    "يحتاج الشيف إلى مفتاح Gemini API. أضفه من الإعدادات ثم عد إلى هنا.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                TextButton(onClick = onOpenSettings) { Text("فتح الإعدادات") }
                            }
                        }
                    }
                }
                if (messages.isEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.RestaurantMenu, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text("أهلاً! وش تشتهي اليوم؟", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                "جرّب أحد هذه الطلبات:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                QUICK_PROMPTS.forEach { prompt ->
                                    AssistChip(
                                        onClick = { send(prompt) },
                                        enabled = hasApiKey && !busy,
                                        label = { Text(prompt) }
                                    )
                                }
                            }
                        }
                    }
                }
                items(messages, key = { it.id }) { message ->
                    if (message.fromUser) {
                        UserBubble(message.text)
                    } else {
                        ChefBubble(
                            message = message,
                            onSaveRecipe = { index, addMissing -> onSaveRecipe(message.id, index, addMissing) },
                            onOpenRecipe = onOpenRecipe,
                            onAddCart = { onAddCart(message.id) }
                        )
                    }
                }
                if (busy) {
                    item(key = "typing") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("الشيف يجهز الرد…", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = onStop) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("إيقاف")
                            }
                        }
                    }
                }
                if (error != null) {
                    item(key = "error") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onRetry) { Text("إعادة المحاولة") }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("اكتب طلبك للشيف…") },
                    enabled = hasApiKey,
                    maxLines = 4,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(input) }),
                    modifier = Modifier.weight(1f).testTag("chef_input")
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { send(input) },
                    enabled = hasApiKey && !busy && input.isNotBlank(),
                    modifier = Modifier.testTag("chef_send")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال")
                }
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun ChefBubble(
    message: ChefMessage,
    onSaveRecipe: (index: Int, addMissing: Boolean) -> Unit,
    onOpenRecipe: (Long) -> Unit,
    onAddCart: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Text(
                message.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        message.recipes.forEachIndexed { index, recipe ->
            ChefRecipeCard(
                recipe = recipe,
                onSave = { onSaveRecipe(index, false) },
                onSaveAndShop = { onSaveRecipe(index, true) },
                onOpen = { recipe.savedId?.let(onOpenRecipe) }
            )
        }
        if (message.cart.isNotEmpty()) {
            CartCard(cart = message.cart, added = message.cartAdded, onAdd = onAddCart)
        }
    }
}

@Composable
private fun ChefRecipeCard(
    recipe: ChefRecipe,
    onSave: () -> Unit,
    onSaveAndShop: () -> Unit,
    onOpen: () -> Unit
) {
    val r = recipe.result.recipe
    val ingredients = recipe.result.ingredients
    ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        DishImage(
            imageUri = recipe.photoUrl.orEmpty(),
            titleAr = r.titleAr,
            modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
        )
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.titleAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (r.summaryAr.isNotBlank()) {
                Text(
                    r.summaryAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DifficultyBadge(score = r.difficultyScore, labelAr = r.difficultyLabelAr)
                Spacer(Modifier.width(8.dp))
                Text(
                    "${r.totalTimeMinutes} دقيقة · ${r.servings} أشخاص · ${ingredients.size} مكونات",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                ingredients.joinToString("، ") { it.nameAr },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (r.hasHalalSubstitutions && r.halalSubstitutionSummaryAr.isNotBlank()) {
                Text(
                    r.halalSubstitutionSummaryAr,
                    style = MaterialTheme.typography.labelMedium,
                    color = HalalBadgeGreen
                )
            }
            HorizontalDivider()
            if (recipe.savedId == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSave, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ في وصفاتي", maxLines = 1)
                    }
                    OutlinedButton(onClick = onSaveAndShop, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ + الناقص", maxLines = 1)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "محفوظة في وصفاتي",
                        style = MaterialTheme.typography.labelLarge,
                        color = HalalBadgeGreen,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onSaveAndShop) { Text("أضف الناقص للمقاضي") }
                    TextButton(onClick = onOpen) { Text("فتح") }
                }
            }
        }
    }
}

@Composable
private fun CartCard(cart: List<CartSection>, added: Boolean, onAdd: () -> Unit) {
    val total = cart.sumOf { it.items.size }
    ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().testTag("chef_cart")) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    "عربة التسوق ($total صنف)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            cart.forEach { section ->
                Text(section.sectionAr, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                section.items.forEach { item ->
                    Row(modifier = Modifier.fillMaxWidth().padding(start = 8.dp)) {
                        Text("• ${item.nameAr}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text(
                            "${formatCartQty(item.quantity)} ${item.unit}".trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Button(
                onClick = onAdd,
                enabled = !added,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (added) "أضيفت إلى قائمة المقاضي" else "أضف الكل إلى قائمة المقاضي")
            }
        }
    }
}

private fun formatCartQty(q: Double): String =
    if (q == Math.floor(q)) q.toLong().toString() else "%.1f".format(q)
