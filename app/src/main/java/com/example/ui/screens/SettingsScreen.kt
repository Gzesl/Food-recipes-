package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import com.example.domain.TasteProfiler
import com.example.domain.TasteProfile
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.data.importer.TelegramParseSummary
import com.example.data.preferences.AppSettings
import com.example.data.updater.ReleaseInfo
import com.example.ui.ApiTestUiState
import com.example.ui.BulkImportUiState
import com.example.ui.DuplicateUiState
import com.example.ui.UpdateUiState
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerRedBg
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    apiTestState: ApiTestUiState,
    bulkImportState: BulkImportUiState,
    updateState: UpdateUiState,
    onSaveGemini: (String, String) -> Unit,
    onTestGemini: (String, String) -> Unit,
    onPickTelegramFile: (Uri) -> Unit,
    onPickTelegramFolder: (Uri) -> Unit,
    onStartBulkImport: (TelegramParseSummary) -> Unit,
    onTogglePauseBulk: () -> Unit,
    onCancelBulk: () -> Unit,
    onClearBulkState: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onSetPeriodicUpdates: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onDownloadUpdate: (ReleaseInfo) -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallUpdate: (ReleaseInfo) -> Unit,
    onOpenInstallPermission: () -> Unit,
    tasteProfile: TasteProfile = TasteProfile(),
    onToggleAvoided: (String) -> Unit = {},
    onResetTaste: () -> Unit = {},
    duplicateState: DuplicateUiState = DuplicateUiState.Idle,
    onScanDuplicates: () -> Unit = {},
    ingredientCleanupRunning: Boolean = false,
    onCleanUpIngredients: () -> Unit = {},
    onConfirmRemoveDuplicates: () -> Unit = {},
    onDismissDuplicates: () -> Unit = {},
    onSaveVideoExtractor: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var apiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var modelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var showKey by remember { mutableStateOf(false) }

    var periodicUpdates by remember(settings.periodicUpdateEnabled) {
        mutableStateOf(settings.periodicUpdateEnabled)
    }

    val telegramFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onPickTelegramFile(uri) }

    val telegramFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) onPickTelegramFolder(uri) }

    val backupExportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) onExportBackup(uri) }

    val backupImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onImportBackup(uri) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    if (duplicateState is DuplicateUiState.Found) {
        AlertDialog(
            onDismissRequest = onDismissDuplicates,
            icon = { Icon(Icons.Default.CleaningServices, contentDescription = null) },
            title = { Text("وُجدت ${duplicateState.copies} وصفة مكررة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "هي نسخ من ${duplicateState.recipes} وصفة. ستبقى أفضل نسخة من كل وصفة " +
                            "(التي فيها صورة الطبق ومكونات وخطوات أكمل) وتُحذف البقية.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    duplicateState.examples.forEach { title ->
                        Text(
                            "• $title",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    if (duplicateState.recipes > duplicateState.examples.size) {
                        Text(
                            "و${duplicateState.recipes - duplicateState.examples.size} وصفة أخرى",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmRemoveDuplicates,
                    modifier = Modifier.testTag("confirm_remove_duplicates")
                ) { Text("حذف ${duplicateState.copies}", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onDismissDuplicates) { Text("إلغاء") } }
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text(
                    text = "الإعدادات والاستيراد",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                SectionCard(title = "مفتاح Gemini API ونموذج الذكاء الاصطناعي") {
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIza...") },
                        leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showKey) "إخفاء المفتاح" else "إظهار المفتاح"
                                )
                            }
                        },
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input")
                    )

                    Text(
                        text = "اختيار النموذج:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (AppSettings.SELECTABLE_GEMINI_MODELS + modelInput).distinct().forEach { m ->
                            FilterChip(
                                selected = modelInput == m,
                                onClick = { modelInput = m },
                                label = { Text(m) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSaveGemini(apiKeyInput, modelInput) },
                            modifier = Modifier.weight(1f).testTag("save_gemini_key_button")
                        ) {
                            Text("حفظ المفتاح")
                        }
                        OutlinedButton(
                            onClick = { onTestGemini(apiKeyInput, modelInput) },
                            enabled = apiTestState !is ApiTestUiState.Testing,
                            modifier = Modifier.weight(1f).testTag("test_gemini_key_button")
                        ) {
                            if (apiTestState is ApiTestUiState.Testing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            }
                            Text("اختبار الاتصال")
                        }
                    }

                    when (apiTestState) {
                        is ApiTestUiState.Success -> StatusBanner(apiTestState.message, isError = false)
                        is ApiTestUiState.Error -> StatusBanner(apiTestState.message, isError = true)
                        else -> Unit
                    }
                }
            }

            item {
                SectionCard(title = "الاستيراد الجماعي من أرشيف تيليجرام (150–200+ وصفة)") {
                    Text(
                        text = "صدّر سجل قناة الطبخ من Telegram Desktop بصيغة JSON (result.json) أو HTML (messages.html) ثم اختر الملف أو المجلد الكامل لاستخراج كل الوصفات دفعة واحدة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                telegramFilePicker.launch(
                                    arrayOf("application/json", "text/html", "*/*")
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("pick_telegram_file_button")
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ملف JSON / HTML")
                        }
                        OutlinedButton(
                            onClick = { telegramFolderPicker.launch(null) },
                            modifier = Modifier.weight(1f).testTag("pick_telegram_folder_button")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("مجلد التصدير")
                        }
                    }

                    when (bulkImportState) {
                        is BulkImportUiState.Preview -> {
                            val summary = bulkImportState.summary
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "جاهز للاستيراد: ${summary.fileName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "تم فحص ${summary.totalMessagesScanned} رسالة • وُجد ${summary.posts.size} منشور/رابط وصفة",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onStartBulkImport(summary) },
                                            modifier = Modifier.weight(1f).testTag("start_bulk_import_button")
                                        ) {
                                            Text("بدء الاستخراج بالدفعة")
                                        }
                                        OutlinedButton(onClick = onClearBulkState) {
                                            Text("إلغاء")
                                        }
                                    }
                                }
                            }
                        }

                        is BulkImportUiState.Running -> {
                            val progress = if (bulkImportState.total == 0) 0f
                            else bulkImportState.processed.toFloat() / bulkImportState.total.toFloat()
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "استيراد ${bulkImportState.processed} من ${bulkImportState.total} (${bulkImportState.succeeded} ناجحة • ${bulkImportState.failed} متخطاة)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (bulkImportState.currentPreview.isNotBlank()) {
                                        Text(
                                            text = bulkImportState.currentPreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = onTogglePauseBulk, modifier = Modifier.weight(1f)) {
                                            Icon(
                                                imageVector = if (bulkImportState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (bulkImportState.isPaused) "استئناف" else "إيقاف مؤقت")
                                        }
                                        OutlinedButton(onClick = onCancelBulk, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("إنهاء")
                                        }
                                    }
                                }
                            }
                        }

                        is BulkImportUiState.Completed -> {
                            StatusBanner(
                                "اكتمل استيراد (${bulkImportState.fileName}): ${bulkImportState.succeeded} وصفة حلال محفوظة، ${bulkImportState.failed} لم تتضمن وصفة.",
                                isError = false
                            )
                        }

                        is BulkImportUiState.Error -> {
                            StatusBanner(bulkImportState.message, isError = true)
                        }

                        BulkImportUiState.Idle -> Unit
                    }
                }
            }

            item {
                SectionCard(title = "تنزيل الفيديو من الروابط") {
                    var extractorInput by remember(settings.videoExtractorEndpoint) {
                        mutableStateOf(settings.videoExtractorEndpoint)
                    }
                    Text(
                        text = "عند لصق رابط TikTok أو Instagram أو مشاركته يُنزَّل المقطع تلقائياً ويُحفظ مع الوصفة. " +
                            "إن كان لديك خادم تنزيل خاص (متوافق مع cobalt، أو عنوان فيه {url}) أضفه هنا ليُجرَّب أولاً. اتركه فارغاً لاستخدام التنزيل المدمج.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = extractorInput,
                        onValueChange = { extractorInput = it },
                        label = { Text("خادم التنزيل (اختياري)") },
                        placeholder = { Text("https://…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("video_extractor_field")
                    )
                    OutlinedButton(
                        onClick = { onSaveVideoExtractor(extractorInput) },
                        enabled = extractorInput.trim() != settings.videoExtractorEndpoint,
                        modifier = Modifier.fillMaxWidth().testTag("save_video_extractor")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ")
                    }
                }
            }

            item {
                SectionCard(title = "ملف ذائقتك") {
                    TasteProfileSection(tasteProfile, onToggleAvoided, onResetTaste)
                }
            }

            item {
                SectionCard(title = "النسخ الاحتياطي والاستعادة") {
                    Text(
                        text = "احفظ نسخة كاملة من وصفاتك ومخزون المطبخ وقائمة المقاضي في ملف JSON أو استعدها في أي وقت.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { backupExportPicker.launch("wasfati_halal_backup.json") },
                            modifier = Modifier.weight(1f).testTag("export_backup_button")
                        ) {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تصدير نسخة")
                        }
                        OutlinedButton(
                            onClick = { backupImportPicker.launch(arrayOf("application/json")) },
                            modifier = Modifier.weight(1f).testTag("import_backup_button")
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("استيراد نسخة")
                        }
                    }
                    Text(
                        text = "لا تُضاف الوصفة مرتين عند الاستيراد: إن وُجدت نسخة منها تبقى النسخة الأكمل.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val busy = duplicateState is DuplicateUiState.Scanning || duplicateState is DuplicateUiState.Removing
                    OutlinedButton(
                        onClick = onScanDuplicates,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().testTag("remove_duplicates_button")
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (duplicateState) {
                                DuplicateUiState.Scanning -> "جاري البحث عن المكرر…"
                                DuplicateUiState.Removing -> "جاري حذف المكرر…"
                                else -> "حذف الوصفات المكررة"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = onCleanUpIngredients,
                        enabled = !ingredientCleanupRunning,
                        modifier = Modifier.fillMaxWidth().testTag("clean_ingredients_button")
                    ) {
                        if (ingredientCleanupRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (ingredientCleanupRunning) "جاري توحيد المكونات…" else "تنظيف وتوحيد المكونات")
                    }
                    Text(
                        text = "يدمج المكونات المكررة داخل كل وصفة (مثل زيت القلي والزيت الساخن) ويجمع كمياتها.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SectionCard(title = "تحديثات التطبيق") {
                    Text(
                        text = "الإصدار الحالي: v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "إشعار عند توفر تحديث",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "يتم الفحص تلقائياً كل 12 ساعة عند الاتصال بالإنترنت",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = periodicUpdates,
                            onCheckedChange = { enabled ->
                                periodicUpdates = enabled
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                onSetPeriodicUpdates(enabled)
                            },
                            modifier = Modifier.testTag("periodic_update_switch")
                        )
                    }

                    val busy = updateState is UpdateUiState.Checking || updateState is UpdateUiState.Downloading
                    Button(
                        onClick = onCheckUpdatesNow,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_update_button")
                    ) {
                        if (updateState is UpdateUiState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("البحث عن تحديث")
                    }

                    UpdateStatusPanel(
                        state = updateState,
                        onDownload = onDownloadUpdate,
                        onCancelDownload = onCancelUpdateDownload,
                        onInstall = onInstallUpdate,
                        onOpenInstallPermission = onOpenInstallPermission
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateStatusPanel(
    state: UpdateUiState,
    onDownload: (ReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: (ReleaseInfo) -> Unit,
    onOpenInstallPermission: () -> Unit
) {
    when (state) {
        UpdateUiState.Idle, UpdateUiState.Checking -> Unit

        is UpdateUiState.UpToDate ->
            StatusBanner("تطبيقك محدّث إلى آخر إصدار (v${state.currentVersion}).", isError = false)

        is UpdateUiState.Error -> {
            StatusBanner(state.message, isError = true)
            state.release?.let { release ->
                OutlinedButton(onClick = { onDownload(release) }, modifier = Modifier.fillMaxWidth()) {
                    Text("إعادة المحاولة")
                }
            }
        }

        is UpdateUiState.Available -> ReleaseCard(state.release) {
            Button(
                onClick = { onDownload(state.release) },
                enabled = state.release.apkDownloadUrl != null,
                modifier = Modifier.fillMaxWidth().testTag("download_update_button")
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (state.release.apkDownloadUrl != null) {
                        "تحميل وتثبيت التحديث" + sizeLabel(state.release.apkSizeBytes)
                    } else {
                        "لا يوجد ملف APK في هذا الإصدار"
                    }
                )
            }
        }

        is UpdateUiState.Downloading -> ReleaseCard(state.release) {
            if (state.progress >= 0f) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "جاري التحميل… ${(state.progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("جاري التحميل…", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onCancelDownload, modifier = Modifier.fillMaxWidth()) {
                Text("إلغاء التحميل")
            }
        }

        is UpdateUiState.ReadyToInstall -> ReleaseCard(state.release) {
            Button(
                onClick = { onInstall(state.release) },
                modifier = Modifier.fillMaxWidth().testTag("install_update_button")
            ) {
                Text("تثبيت التحديث")
            }
        }

        is UpdateUiState.NeedsInstallPermission -> ReleaseCard(state.release) {
            Text(
                text = "اكتمل التحميل. يحتاج أندرويد إلى إذنك للسماح لهذا التطبيق بتثبيت التحديثات، ثم ارجع إلى التطبيق لإكمال التثبيت.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = onOpenInstallPermission, modifier = Modifier.fillMaxWidth()) {
                Text("السماح بتثبيت التحديثات")
            }
            OutlinedButton(onClick = { onInstall(state.release) }, modifier = Modifier.fillMaxWidth()) {
                Text("تثبيت التحديث")
            }
        }
    }
}

@Composable
private fun ReleaseCard(release: ReleaseInfo, actions: @Composable () -> Unit) {
    Surface(
        color = HalalBadgeBg,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "يتوفر تحديث جديد: ${release.tagName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HalalBadgeGreen
            )
            if (release.changelog.isNotBlank()) {
                Text(
                    text = release.changelog.take(400),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            actions()
        }
    }
}

/** What the app has learned about the user's taste, on this device only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TasteProfileSection(
    profile: TasteProfile,
    onToggleAvoided: (String) -> Unit,
    onResetTaste: () -> Unit
) {
    Text(
        text = "يتعلم التطبيق ذوقك محلياً على جهازك من الوصفات التي تفتحها وتقرؤها وتحفظها وتستوردها وتطبخها، " +
            "والمكونات التي تختارها أو تتجنبها، ويستخدمه لترتيب (مختارة لك) وتوجيه الاقتراحات والشيف.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val liked = TasteProfiler.topLiked(profile, 10)
    if (liked.isEmpty()) {
        Text(
            "لم يتعلم التطبيق ذوقك بعد. افتح بعض الوصفات واحفظ ما يعجبك.",
            style = MaterialTheme.typography.bodyMedium
        )
    } else {
        Text("تحب أطباقاً فيها:", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            liked.forEach { name ->
                Surface(shape = RoundedCornerShape(12.dp), color = HalalBadgeBg) {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelMedium,
                        color = HalalBadgeGreen,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
    profile.preferredDifficulty?.let { d ->
        Text(
            text = "مستوى الصعوبة المفضل: " + when {
                d <= 3.5 -> "سهل وسريع"
                d <= 6.5 -> "متوسط"
                else -> "متقن وصعب"
            },
            style = MaterialTheme.typography.bodySmall
        )
    }
    if (profile.avoided.isNotEmpty()) {
        Text("تتجنب (اضغط للإزالة):", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            profile.avoided.forEach { id ->
                AssistChip(
                    onClick = { onToggleAvoided(id) },
                    label = { Text(TasteProfiler.displayName(id)) },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
    } else {
        Text(
            "لتحديد مكونات لا تريدها أبداً: (وش أطبخ؟) ثم (أتجنبه).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Text(
        "عدد التفاعلات المسجلة: ${profile.eventCount}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    OutlinedButton(onClick = onResetTaste, enabled = profile.eventCount > 0 || profile.avoided.isNotEmpty()) {
        Text("مسح ملف الذائقة")
    }
}

private fun sizeLabel(bytes: Long): String =
    if (bytes <= 0) "" else " (%.1f م.ب)".format(bytes / (1024.0 * 1024.0))

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun StatusBanner(message: String, isError: Boolean) {
    Surface(
        color = if (isError) DangerRedBg else HalalBadgeBg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isError) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = HalalBadgeGreen,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) DangerRed else HalalBadgeGreen
            )
        }
    }
}
