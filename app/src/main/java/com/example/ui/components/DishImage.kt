package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.Icon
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
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.media.RecipeImageStore
import kotlin.math.abs

/**
 * The dish photo (a saved file or a web address, cached by Coil). While it loads, or when the
 * dish has no photo, a calm neutral card with a plate icon is shown instead.
 */
@Composable
fun DishImage(
    imageUri: String,
    titleAr: String,
    modifier: Modifier = Modifier,
    showTitleOnPlaceholder: Boolean = false
) {
    val usable = imageUri.isNotBlank() && !RecipeImageStore.isNoPhoto(imageUri)
    var failed by remember(imageUri) { mutableStateOf(false) }
    var loaded by remember(imageUri) { mutableStateOf(false) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (!usable || failed || !loaded) {
            DishPlaceholder(titleAr, showTitleOnPlaceholder, Modifier.fillMaxSize())
        }
        if (usable && !failed) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imageUri)
                    .crossfade(true)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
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
    showTitle: Boolean,
    modifier: Modifier
) {
    val colors = remember(titleAr) { PLACEHOLDER_GRADIENTS[abs(titleAr.hashCode()) % PLACEHOLDER_GRADIENTS.size] }
    Box(
        modifier = modifier.background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Outlined.Restaurant,
                contentDescription = null,
                tint = Color(0x998A6A55),
                modifier = Modifier.size(36.dp)
            )
            if (showTitle && titleAr.isNotBlank()) {
                Text(
                    text = titleAr,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF4A3426),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private val PLACEHOLDER_GRADIENTS = listOf(
    listOf(Color(0xFFF6EDE4), Color(0xFFEBDCCD)),
    listOf(Color(0xFFEEF1EA), Color(0xFFDDE4D6)),
    listOf(Color(0xFFF5F0E3), Color(0xFFE8DFC9)),
    listOf(Color(0xFFF3E9E7), Color(0xFFE5D5D1)),
    listOf(Color(0xFFEAEFF3), Color(0xFFD8E1E8))
)
