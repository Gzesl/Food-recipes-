package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.media.RecipeMedia
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

/** A still shown while cooking: a frame of the recipe's video, or a photo the user added. */
data class CookingStill(val file: File, val label: String, val isUserImage: Boolean)

fun RecipeMedia.stills(): List<CookingStill> =
    frames.map { CookingStill(it.file, formatClock(it.timeMs), isUserImage = false) } +
        images.mapIndexed { i, f -> CookingStill(f, "صورة ${i + 1}", isUserImage = true) }

fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

private fun formatSize(bytes: Long): String =
    if (bytes >= 1024 * 1024) String.format(Locale.US, "%.1f ميجابايت", bytes / (1024.0 * 1024.0))
    else String.format(Locale.US, "%d كيلوبايت", (bytes / 1024).coerceAtLeast(1))

/**
 * "مرجع الطبخ": the recipe's own video and stills, kept on the phone so the recipe can be
 * followed while cooking without the original link.
 */
@Composable
fun CookingReferenceSection(
    media: RecipeMedia,
    busy: Boolean,
    onPlayVideo: () -> Unit,
    onOpenStill: (Int) -> Unit,
    onAttach: () -> Unit,
    onDeleteVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stills = remember(media) { media.stills() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("cooking_reference")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("مرجع الطبخ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (media.isEmpty) "احفظ المقطع أو صور الخطوات لتتابعها أثناء الطبخ بدون الرابط"
                        else "محفوظ على جهازك ويعمل بدون إنترنت",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = onAttach, modifier = Modifier.testTag("attach_media_button")) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = "إرفاق مقطع أو صور")
                    }
                }
            }

            if (media.video != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onPlayVideo).testTag("play_saved_video")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "تشغيل المقطع المحفوظ",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "${formatClock(media.videoDurationMs)} • ${formatSize(media.videoSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        IconButton(onClick = onDeleteVideo) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "حذف المقطع لتوفير المساحة",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            if (stills.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    itemsIndexed(stills, key = { _, s -> s.file.path }) { index, still ->
                        Box(
                            modifier = Modifier
                                .width(108.dp)
                                .height(150.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenStill(index) }
                        ) {
                            AsyncImage(
                                model = Uri.fromFile(still.file),
                                contentDescription = still.label,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Text(
                                text = still.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            } else if (media.isEmpty) {
                OutlinedButton(onClick = onAttach, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إرفاق المقطع أو صور الخطوات")
                }
            }
        }
    }
}

/** Keeps the screen awake while a cooking reference is open. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
}

/** Full-screen stills to swipe through while cooking. */
@Composable
fun StillsViewerDialog(
    stills: List<CookingStill>,
    startIndex: Int,
    onDismiss: () -> Unit,
    onUseAsPhoto: (CookingStill) -> Unit,
    onDelete: (CookingStill) -> Unit
) {
    if (stills.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, stills.lastIndex)) { stills.size }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                AsyncImage(
                    model = Uri.fromFile(stills[page].file),
                    contentDescription = stills[page].label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
            }
            val current = stills.getOrNull(pager.currentPage)
            if (current != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xAA000000))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${pager.currentPage + 1}/${stills.size} • ${current.label}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onUseAsPhoto(current) }) {
                        Icon(Icons.Default.Wallpaper, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("صورة للطبق", color = Color.White)
                    }
                    if (current.isUserImage) {
                        IconButton(onClick = { onDelete(current) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "حذف الصورة", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

/** Plays the recipe's saved video, with the screen kept on. */
@Composable
fun SavedVideoDialog(file: File, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setVideoURI(Uri.fromFile(file))
                        setOnPreparedListener { start() }
                    }
                },
                onRelease = { it.stopPlayback() },
                modifier = Modifier.fillMaxWidth()
            )
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
            }
        }
    }
}

/**
 * Picks the dish photo from the recipe's video: one of the saved stills, or any moment of the
 * saved video with the slider.
 */
@Composable
fun FramePickerDialog(
    media: RecipeMedia,
    loadFrame: suspend (Long) -> Bitmap?,
    onPickStill: (File) -> Unit,
    onPickMoment: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val stills = remember(media) { media.stills() }
    var position by remember { mutableFloatStateOf(0.5f) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    val duration = media.videoDurationMs
    val hasVideo = media.video != null && duration > 0

    if (hasVideo) {
        LaunchedEffect(position) {
            delay(180)
            val next = loadFrame((duration * position).toLong())
            preview = next
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 640.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "اختيار صورة الطبق من المقطع",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "إغلاق") }
                }

                if (hasVideo) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 10f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = preview
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "معاينة اللقطة",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatClock((duration * position).toLong()), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = position,
                            onValueChange = { position = it },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                    }
                    Button(
                        onClick = { onPickMoment((duration * position).toLong()) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("استخدام هذه اللقطة") }
                }

                if (stills.isNotEmpty()) {
                    Text(
                        if (hasVideo) "أو اختر من اللقطات المحفوظة" else "اختر لقطة",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 300.dp)
                    ) {
                        itemsIndexed(stills, key = { _, s -> s.file.path }) { _, still ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(0.75f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPickStill(still.file) }
                            ) {
                                AsyncImage(
                                    model = Uri.fromFile(still.file),
                                    contentDescription = still.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    still.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                        .background(Color(0x99000000), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
