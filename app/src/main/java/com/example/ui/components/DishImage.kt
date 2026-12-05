package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.domain.IngredientCatalog
import kotlin.math.abs

/**
 * The dish photo, or a warm illustrated placeholder (an emoji that fits the dish on a soft
 * gradient) while it loads or when there is no photo.
 */
@Composable
fun DishImage(
    imageUri: String,
    titleAr: String,
    ingredientNames: List<String>,
    modifier: Modifier = Modifier,
    showTitleOnPlaceholder: Boolean = false
) {
    var failed by remember(imageUri) { mutableStateOf(false) }
    var loaded by remember(imageUri) { mutableStateOf(false) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (imageUri.isBlank() || failed || !loaded) {
            DishPlaceholder(titleAr, ingredientNames, showTitleOnPlaceholder, Modifier.fillMaxSize())
        }
        if (imageUri.isNotBlank() && !failed) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imageUri)
                    .crossfade(true)
                    .build(),
                contentDescription = "صورة $titleAr",
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { failed = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun DishPlaceholder(
    titleAr: String,
    ingredientNames: List<String>,
    showTitle: Boolean,
    modifier: Modifier
) {
    val emoji = remember(titleAr, ingredientNames) { dishEmoji(titleAr, ingredientNames) }
    val colors = remember(titleAr) { PLACEHOLDER_GRADIENTS[abs(titleAr.hashCode()) % PLACEHOLDER_GRADIENTS.size] }
    Box(
        modifier = modifier.background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = emoji, fontSize = 44.sp)
            if (showTitle && titleAr.isNotBlank()) {
                Text(
                    text = titleAr,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF4A3426),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

private val PLACEHOLDER_GRADIENTS = listOf(
    listOf(Color(0xFFFFE8D2), Color(0xFFFFC9A3)),
    listOf(Color(0xFFE6F2DF), Color(0xFFC3E0B5)),
    listOf(Color(0xFFFFF1C9), Color(0xFFFFD98A)),
    listOf(Color(0xFFF8E1E1), Color(0xFFEFC0B8)),
    listOf(Color(0xFFE3EEF7), Color(0xFFBFD7EA))
)

private val EMOJI_RULES: List<Pair<List<String>, String>> = listOf(
    listOf("كيك", "حلى", "حلا", "كعك", "بسبوسه", "كنافه", "حلويات", "بودينغ", "تشيز كيك", "بسكويت") to "🍰",
    listOf("بيتزا") to "🍕",
    listOf("برجر", "برغر") to "🍔",
    listOf("شوربه", "حساء") to "🍲",
    listOf("سلطه", "فتوش", "تبوله") to "🥗",
    listOf("معكرونه", "مكرونه", "باستا", "سباغيتي") to "🍝",
    listOf("نودلز", "رامن") to "🍜",
    listOf("سمك", "روبيان", "جمبري", "تونه", "سلمون") to "🐟",
    listOf("بيض", "شكشوكه", "عجه", "اومليت") to "🍳",
    listOf("اجنحه", "دجاج", "فراخ") to "🍗",
    listOf("لحم", "كفته", "كباب", "ستيك") to "🥩",
    listOf("ارز", "رز", "كبسه", "مندي", "برياني", "مقلوبه") to "🍚",
    listOf("خبز", "فطائر", "معجنات", "مناقيش") to "🥙",
    listOf("حمص", "فول", "فلافل", "عدس") to "🧆"
)

/** Picks an emoji from the title first, then from the ingredients. */
fun dishEmoji(titleAr: String, ingredientNames: List<String>): String {
    val title = " ${IngredientCatalog.fold(titleAr)} "
    EMOJI_RULES.firstOrNull { (words, _) -> words.any { title.contains(" $it ") || title.contains(" $it") } }
        ?.let { return it.second }
    val ingredients = " " + ingredientNames.joinToString(" ") { IngredientCatalog.fold(it) } + " "
    EMOJI_RULES.firstOrNull { (words, _) -> words.any { ingredients.contains(" $it ") } }
        ?.let { return it.second }
    return "🍽️"
}
