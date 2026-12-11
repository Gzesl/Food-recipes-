package com.example.ui.components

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
    onExtract: (String, List<Uri>) -> Unit,
    onCancelExtraction: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var inputText by remember(initialText) { mutableStateOf(initialText) }
    val selectedUris = remember(initialMediaUris) {
        mutableStateListOf<Uri>().apply { addAll(initialMediaUris) }
    }
    val clipboard = LocalClipboardManager.current

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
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
                .navigationBarsPadding(),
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
                    Text("إرفاق صور / لقطات شاشة")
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
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "تم إرفاق ${selectedUris.size} ملف وسائط لقراءة النص الداخلي (OCR)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = { selectedUris.clear() },
                            enabled = !isLoading,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "إزالة المرفقات",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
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
                            clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let { clip ->
                                inputText = if (inputText.isBlank()) clip else "$inputText\n$clip"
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
                onClick = { onExtract(inputText, selectedUris.toList()) },
                enabled = !isLoading && (inputText.isNotBlank() || selectedUris.isNotEmpty()),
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
                "الأسرع: من ${fallback.platform} اضغط مشاركة ثم حفظ الفيديو، وأرفقه هنا. سيُحفظ المقطع مع الوصفة أيضاً.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onPickVideo, modifier = Modifier.testTag("fallback_pick_video")) {
                    Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إرفاق الفيديو المحفوظ")
                }
                OutlinedButton(onClick = onPickScreenshots) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("لقطات شاشة")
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
