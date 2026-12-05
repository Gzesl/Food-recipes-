package com.example.ui.screens

import android.Manifest
import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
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
import com.example.data.updater.UpdateCheckResult
import com.example.ui.ApiTestUiState
import com.example.ui.BulkImportUiState
import com.example.ui.UpdateUiState
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerRedBg
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmberBg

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
    onSaveUpdateRepo: (String, String, Boolean) -> Unit,
    onCheckUpdatesNow: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var apiKeyInput by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var modelInput by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var showKey by remember { mutableStateOf(false) }

    var repoOwnerInput by remember(settings.githubOwner) { mutableStateOf(settings.githubOwner) }
    var repoNameInput by remember(settings.githubRepo) { mutableStateOf(settings.githubRepo) }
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

            // 1. Gemini API Key Section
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
                        listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro").forEach { m ->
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

            // 2. Telegram Bulk Channel History Import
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

            // 3. Backup & Restore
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
                }
            }

            // 4. Token-Free GitHub Releases Self-Update
            item {
                SectionCard(title = "تحديثات التطبيق (GitHub Releases — بدون Token)") {
                    Text(
                        text = "الإصدار الحالي: v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = repoOwnerInput,
                            onValueChange = { repoOwnerInput = it },
                            label = { Text("المالك (Owner)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("github_owner_input")
                        )
                        OutlinedTextField(
                            value = repoNameInput,
                            onValueChange = { repoNameInput = it },
                            label = { Text("المستودع (Repo)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("github_repo_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "إشعارات التحديث الدورية (WorkManager)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "فحص الإصدارات الجديدة تلقائياً كل 24 ساعة",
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
                                onSaveUpdateRepo(repoOwnerInput, repoNameInput, enabled)
                            },
                            modifier = Modifier.testTag("periodic_update_switch")
                        )
                    }

                    Button(
                        onClick = {
                            onSaveUpdateRepo(repoOwnerInput, repoNameInput, periodicUpdates)
                            onCheckUpdatesNow(repoOwnerInput, repoNameInput)
                        },
                        enabled = updateState !is UpdateUiState.Checking,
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
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("البحث عن تحديث")
                    }

                    if (updateState is UpdateUiState.ResultReady) {
                        when (val res = updateState.result) {
                            is UpdateCheckResult.UpToDate -> {
                                StatusBanner(
                                    "تطبيقك محدث على آخر إصدار (v${res.currentVersion}).",
                                    isError = false
                                )
                            }
                            is UpdateCheckResult.UpdateAvailable -> {
                                val release = res.release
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
                                        Button(
                                            onClick = {
                                                val url = release.apkDownloadUrl ?: release.htmlUrl
                                                if (url.isNotBlank()) {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                                        )
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("تحميل وتثبيت التحديث (APK)")
                                        }
                                    }
                                }
                            }
                            is UpdateCheckResult.Error -> {
                                StatusBanner(res.message, isError = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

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
