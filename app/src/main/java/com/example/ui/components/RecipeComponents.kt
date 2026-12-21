package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.ExtractionUiState
import com.example.ui.LinkFallback
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerRedBg
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg

@Composable
fun DifficultyBadge(
    score: Int,
    labelAr: String,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when {
        score <= 2 -> HalalBadgeBg to HalalBadgeGreen
        score <= 4 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        score <= 7 -> WarningAmberBg to WarningAmber
        else -> DangerRedBg to DangerRed
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = "$labelAr • $score/10",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun HalalPillBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = HalalBadgeBg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(0.8.dp, HalalBadgeGreen.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "حلال معتمد",
                tint = HalalBadgeGreen,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = HalalBadgeGreen,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EstimatedWarningPill(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = WarningAmberBg,
        shape = RoundedCornerShape(50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WarningAmber,
                contentDescription = "مقادير تقديرية",
                tint = WarningAmber,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "مقادير تقديرية",
                style = MaterialTheme.typography.labelSmall,
                color = WarningAmber
            )
        }
    }
}

@Composable
fun PlatformPill(platform: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(50)
    ) {
        Text(
            text = platform,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddRecipeBottomSheet(
    initialText: String,
    initialMediaUris: List<Uri>,
    hasApiKey: Boolean,
    extractionState: ExtractionUiState,
    onDismiss: () -> Unit,
    onExtract: (String, List<Uri>, String) -> Unit,
    onCancelExtraction: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inputText by remember(initialText) { mutableStateOf(initialText) }
    // Optional caption/comment text: when given, the recipe is read from it and the link is only the source.
    var captionText by remember(initialText) { mutableStateOf("") }
    val selectedUris = remember(initialMediaUris) {
        mutableStateListOf<Uri>().apply { addAll(initialMediaUris) }
    }
    val clipboard = LocalClipboardManager.current

    val imagePicker = rememberLauncherForActivityResult(
        // No small cap: the phone's own limit applies, and more can be added in later picks.
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        selectedUris.addAll(uris.filter { it !in selectedUris })
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && uri !in selectedUris) {
            selectedUris.add(uri)
        }
    }

    val isLoading = extractionState is ExtractionUiState.Extracting
    val fallback = (extractionState as? ExtractionUiState.Error)?.linkFallback
    // Keep the link when the sheet reopens after a blocked post, so the retry still records it.
    LaunchedEffect(fallback) {
        if (fallback != null && inputText.isBlank()) inputText = fallback.input
    }
    val context = LocalContext.current

    ModalBottomSheet(
        // The sheet can always be closed; a running extraction keeps going in the background.
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "استخراج وصفة حلال بالذكاء الاصطناعي",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "يدعم TikTok، Instagram، YouTube، تيليجرام والفيديوهات بأي لغة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }

            if (!hasApiKey) {
                Surface(
                    color = WarningAmberBg,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "مفتاح Gemini API غير مضبوط",
                                style = MaterialTheme.typography.labelLarge,
                                color = WarningAmber
                            )
                            Text(
                                text = "أضف مفتاحك من الإعدادات لتفعيل الاستخراج الذكي.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WarningAmber
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onNavigateToSettings()
                            },
                            modifier = Modifier.testTag("go_to_settings_api_button")
                        ) {
                            Text("الإعدادات")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                label = { Text("رابط الفيديو أو نص الوصفة (بأي لغة)") },
                placeholder = { Text("الصق رابط TikTok / YouTube / Instagram أو رسالة تيليجرام...") },
                leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            clipboard.getText()?.text?.let { clip ->
                                inputText = if (inputText.isBlank()) clip else "$inputText\n$clip"
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "لصق من الحافظة")
                    }
                },
                minLines = 3,
                maxLines = 6,
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("extract_recipe_input")
            )

            OutlinedTextField(
                value = captionText,
                onValueChange = { captionText = it },
                label = { Text("لصق الكابشن أو التعليق (اختياري)") },
                placeholder = { Text("انسخ نص المنشور أو التعليق الذي فيه المقادير والخطوات") },
                supportingText = {
                    Text(
                        if (captionText.isBlank()) {
                            "إذا لصقت النص هنا تُقرأ الوصفة منه مباشرة بمقاديره وأقسامه، ويُحفظ الرابط كمصدر فقط."
                        } else {
                            "ستُقرأ الوصفة من هذا النص، والرابط أعلاه يُحفظ كمصدر فقط."
                        }
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { clip ->
                                captionText = if (captionText.isBlank()) clip else "$captionText\n$clip"
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "لصق الكابشن من الحافظة")
                    }
                },
                minLines = 3,
                maxLines = 10,
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("extract_caption_input")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isLoading,
                    modifier = Modifier.testTag("pick_recipe_images_button")
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (selectedUris.isEmpty()) "إرفاق صور / لقطات شاشة" else "إضافة صور أخرى")
                }

                OutlinedButton(
                    onClick = { videoPicker.launch(arrayOf("video/*", "audio/*")) },
                    enabled = !isLoading,
                    modifier = Modifier.testTag("pick_recipe_video_button")
                ) {
                    Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("اختيار فيديو (الصوت + الشاشة)")
                }
            }

            if (selectedUris.isNotEmpty()) {
                AttachedMediaStrip(
                    uris = selectedUris,
                    enabled = !isLoading,
                    onRemove = { selectedUris.remove(it) },
                    onClear = { selectedUris.clear() }
                )
            }

            when (extractionState) {
                is ExtractionUiState.Extracting -> {
                    ExtractionProgressCard(
                        state = extractionState,
                        onCancel = onCancelExtraction,
                        hint = "يمكنك إغلاق هذه النافذة، وسيستمر التحليل في الخلفية."
                    )
                }
                is ExtractionUiState.Error -> if (extractionState.linkFallback != null) {
                    LinkFallbackCard(
                        fallback = extractionState.linkFallback,
                        message = extractionState.message,
                        hasAttachments = selectedUris.isNotEmpty(),
                        onPickVideo = { videoPicker.launch(arrayOf("video/*", "audio/*")) },
                        onPickScreenshots = {
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onPasteText = {
                            // The blocked link stays the source; the pasted text becomes the recipe.
                            clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { clip ->
                                captionText = if (captionText.isBlank()) clip else "$captionText\n$clip"
                            }
                        },
                        onOpenPost = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(extractionState.linkFallback.url))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    )
                } else {
                    Surface(
                        color = DangerRedBg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = extractionState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = DangerRed,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                else -> Unit
            }

            Button(
                onClick = { onExtract(inputText, selectedUris.toList(), captionText) },
                enabled = !isLoading && (inputText.isNotBlank() || selectedUris.isNotEmpty() || captionText.isNotBlank()),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("start_extract_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isLoading) "جاري التحليل..." else "استخراج وترجمة الوصفة الحلال",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

/**
 * Shown when Instagram or TikTok would not show the post: quick, concrete ways to still get
 * the recipe, without leaving the sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkFallbackCard(
    fallback: LinkFallback,
    message: String,
    hasAttachments: Boolean,
    onPickVideo: () -> Unit,
    onPickScreenshots: () -> Unit,
    onPasteText: () -> Unit,
    onOpenPost: () -> Unit
) {
    Surface(
        color = WarningAmberBg,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("link_fallback_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(20.dp))
                Text(
                    "تعذرت قراءة المنشور من ${fallback.platform}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = WarningAmber
                )
            }
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                if (fallback.platform == "YouTube") {
                    "الأسرع: افتح الفيديو في YouTube وانسخ وصفه أو نصه (عرض النص) والصقه هنا، أو اختر الفيديو إن كان محفوظاً على جهازك."
                } else {
                    "الأسرع: من ${fallback.platform} اضغط مشاركة ثم حفظ الفيديو، وأرفقه هنا. سيُحفظ المقطع مع الوصفة أيضاً."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPickVideo, modifier = Modifier.testTag("fallback_pick_video")) {
                    Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("اختيار فيديو (الصوت + الشاشة)")
                }
                OutlinedButton(onClick = onPickScreenshots) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إرفاق صور / لقطات شاشة")
                }
                OutlinedButton(onClick = onPasteText) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("لصق نص الوصفة")
                }
                TextButton(onClick = onOpenPost) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("فتح في ${fallback.platform}")
                }
            }
            if (hasAttachments) {
                Text(
                    "تم الإرفاق. اضغط «استخراج» بالأسفل، وسيُحفظ الرابط مع الوصفة.",
                    style = MaterialTheme.typography.labelMedium,
                    color = HalalBadgeGreen
                )
            }
        }
    }
}

/** Current extraction step, with an upload percentage when known and a cancel button. */
@Composable
fun ExtractionProgressCard(
    state: ExtractionUiState.Extracting,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp
                )
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("cancel_extract_button")
                ) {
                    Text("إلغاء")
                }
            }
            val progress = state.progress
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (hint != null) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

/**
 * The files attached for extraction: a count, then a scrollable strip of thumbnails where
 * each one can be removed on its own. More can be added with further picks.
 */
@Composable
private fun AttachedMediaStrip(
    uris: List<Uri>,
    enabled: Boolean,
    onRemove: (Uri) -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val kinds = remember(uris.toList()) {
        uris.associateWith { context.contentResolver.getType(it).orEmpty() }
    }
    val videos = kinds.values.count { it.startsWith("video/") || it.startsWith("audio/") }
    val images = uris.size - videos
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().testTag("attached_media_strip")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = listOfNotNull(
                        images.takeIf { it > 0 }?.let { "$it صورة" },
                        videos.takeIf { it > 0 }?.let { "$it مقطع" }
                    ).joinToString(" • ") + " — تُقرأ كلها وتُحفظ مع الوصفة",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClear, enabled = enabled) { Text("إزالة الكل") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(uris, key = { it.toString() }) { uri ->
                    val isClip = kinds[uri].orEmpty().let { it.startsWith("video/") || it.startsWith("audio/") }
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        if (isClip) {
                            Icon(
                                Icons.Default.VideoFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.Center).size(28.dp)
                            )
                        } else {
                            AsyncImage(
                                model = uri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                        if (enabled) {
                            Surface(
                                onClick = { onRemove(uri) },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
                                modifier = Modifier.align(Alignment.TopStart).padding(3.dp).size(20.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "إزالة",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

