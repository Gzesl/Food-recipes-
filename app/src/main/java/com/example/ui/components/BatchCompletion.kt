package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.repository.RecipeRepository.CompletionScope
import com.example.ui.BatchCompletionUiState
import com.example.ui.BatchCounts
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber

/**
 * "تصحيح وتكميل الوجبات" on the home screen: completes many saved recipes in one go,
 * with progress while it runs and a summary at the end.
 */
@Composable
fun BatchCompletionCard(
    state: BatchCompletionUiState,
    loadCounts: suspend () -> BatchCounts,
    onStart: (CompletionScope, Boolean) -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    var showOptions by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().testTag("batch_completion_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(
                    "تصحيح وتكميل الوجبات",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            when (state) {
                is BatchCompletionUiState.Idle -> {
                    Text(
                        "يفحص وصفاتك ويكمّل المكونات والخطوات الناقصة ويرتبها، دون الحاجة للمقاطع الأصلية. الإضافات تبقى معلّمة حتى «تمت المراجعة».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Button(
                        onClick = { showOptions = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("batch_completion_button")
                    ) {
                        Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("تصحيح وتكميل الوجبات")
                    }
                }
                is BatchCompletionUiState.Running -> {
                    Text(
                        if (state.total == 0) state.currentTitle
                        else "جاري التكميل… المتبقي ${state.total - state.done} من ${state.total}\n${state.currentTitle}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 2
                    )
                    if (state.total == 0) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
                    } else {
                        LinearProgressIndicator(
                            progress = { state.done.toFloat() / state.total },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }
                    Text(
                        "حُدّثت ${state.updated}" + (if (state.failed > 0) " • متعثرة ${state.failed}" else "") +
                            " • يستمر في الخلفية عند قفل الشاشة",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    OutlinedButton(onClick = onCancel) { Text("إيقاف") }
                }
                is BatchCompletionUiState.Done -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = HalalBadgeGreen, modifier = Modifier.size(18.dp))
                        Text(
                            "فُحصت ${state.checked} وصفة، وحُدّثت ${state.updated}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (state.unchanged > 0) {
                        Text(
                            "${state.unchanged} بقيت كما هي (كانت النتيجة أقصر من الوصفة الحالية)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (state.failed > 0) {
                        Text("تعذر تكميل ${state.failed} وصفة في هذه الجولة", style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                    }
                    state.note?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    if (state.updated > 0) {
                        Text(
                            "افتح أي وصفة محدّثة لترى الإضافات المعلّمة ثم فعّل «تمت المراجعة».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (state.stuck > 0) {
                            Button(
                                onClick = { onStart(CompletionScope.STUCK, true) },
                                modifier = Modifier.testTag("batch_retry_stuck_button")
                            ) { Text("إعادة المتعثرة (${state.stuck})") }
                        }
                        TextButton(onClick = onDismiss) { Text("حسناً") }
                    }
                }
            }
        }
    }

    if (showOptions) {
        BatchOptionsDialog(
            loadCounts = loadCounts,
            onStart = { scope, includeVerified ->
                showOptions = false
                onStart(scope, includeVerified)
            },
            onDismiss = { showOptions = false }
        )
    }
}

@Composable
private fun BatchOptionsDialog(
    loadCounts: suspend () -> BatchCounts,
    onStart: (CompletionScope, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var counts by remember { mutableStateOf<BatchCounts?>(null) }
    LaunchedEffect(Unit) { counts = loadCounts() }
    var scope by remember { mutableStateOf(CompletionScope.INCOMPLETE) }
    var includeVerified by remember { mutableStateOf(false) }
    val c = counts
    // "المتعثرة" are retried whatever their review mark: they were chosen in an earlier run.
    val effectiveVerified = includeVerified || scope == CompletionScope.STUCK
    val selected = c?.count(scope, effectiveVerified)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تصحيح وتكميل الوجبات") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (c == null) {
                    Text("جاري فحص الوصفات…")
                } else {
                    if (c.processed > 0) {
                        Text(
                            "صُحّحت ${c.processed} من ${c.candidates.size} وصفة سابقاً، ولن تُعاد إلا باختيار «كل الوصفات».",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ScopeOption("الناقصة غير المصححة (${c.count(CompletionScope.INCOMPLETE, includeVerified)})", scope == CompletionScope.INCOMPLETE) {
                        scope = CompletionScope.INCOMPLETE
                    }
                    ScopeOption("كل غير المصححة (${c.count(CompletionScope.UNPROCESSED, includeVerified)})", scope == CompletionScope.UNPROCESSED) {
                        scope = CompletionScope.UNPROCESSED
                    }
                    ScopeOption("المتعثرة: تعذّرت أو توقفت (${c.count(CompletionScope.STUCK, true)})", scope == CompletionScope.STUCK) {
                        scope = CompletionScope.STUCK
                    }
                    ScopeOption("كل الوصفات، مع إعادة المصححة (${c.count(CompletionScope.ALL, includeVerified)})", scope == CompletionScope.ALL) {
                        scope = CompletionScope.ALL
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable(enabled = scope != CompletionScope.STUCK) { includeVerified = !includeVerified }
                    ) {
                        Checkbox(
                            checked = effectiveVerified,
                            onCheckedChange = { includeVerified = it },
                            enabled = scope != CompletionScope.STUCK
                        )
                        Text(
                            "تضمين الوصفات التي تمت مراجعتها (${c.verified}) — ستُلغى علامة المراجعة",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        "يعمل في الخلفية حتى مع قفل الشاشة، وتُحفظ كل وصفة فور اكتمالها. لا تُحذف مكونات أو خطوات موجودة، والصور والمقاطع والمصدر تبقى كما هي.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onStart(scope, effectiveVerified) },
                enabled = (selected ?: 0) > 0,
                modifier = Modifier.testTag("batch_start_button")
            ) { Text(if (selected == null) "ابدأ" else "ابدأ ($selected)") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun ScopeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
