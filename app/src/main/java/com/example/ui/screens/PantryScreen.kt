package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PantryItemEntity
import com.example.data.local.PantryStatus
import com.example.domain.IngredientNormalizer
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerRedBg
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberBg

@Composable
fun PantryScreen(
    items: List<PantryItemEntity>,
    onAddOrUpdateItem: (String, Double, String) -> Unit,
    onAdjustItem: (PantryItemEntity, Double, String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var statusFilter by remember { mutableStateOf("الكل") }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<PantryItemEntity?>(null) }

    val filtered = remember(items, statusFilter) {
        if (statusFilter == "الكل") items else items.filter { it.status == statusFilter }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_pantry_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة لمخزون المطبخ")
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "مخزون المطبخ الذكي",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "يتحدث تلقائياً عند شراء المقاضي وعند الضغط على «تم الطبخ» في أي وصفة.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SummaryCountBadge("متوفر", items.count { it.status == PantryStatus.AVAILABLE }, HalalBadgeGreen)
                                SummaryCountBadge("قليل", items.count { it.status == PantryStatus.LOW }, WarningAmber)
                                SummaryCountBadge("منتهي", items.count { it.status == PantryStatus.OUT }, DangerRed)
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("الكل", PantryStatus.AVAILABLE, PantryStatus.LOW, PantryStatus.OUT).forEach { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = { Text(st) }
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_empty_pantry),
                                    contentDescription = "مخزون المطبخ فارغ",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(160.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Text(
                                    text = "لا توجد مكونات في هذا التصنيف",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "أضف المكونات المتوفرة في مطبخك الآن ليحسب التطبيق ما ينقصك لكل وصفة تلقائياً.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(onClick = { showAddDialog = true }) {
                                    Text("إضافة مكون للمخزون")
                                }
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        PantryItemCard(
                            item = item,
                            onStepDown = {
                                val step = if (item.quantity >= 100) 50.0 else if (item.quantity >= 10) 5.0 else 0.5
                                onAdjustItem(item, (item.quantity - step).coerceAtLeast(0.0), item.unit)
                            },
                            onStepUp = {
                                val step = if (item.quantity >= 100) 50.0 else if (item.quantity >= 10) 5.0 else 1.0
                                onAdjustItem(item, item.quantity + step, item.unit)
                            },
                            onEdit = { editingItem = item },
                            onDelete = { onDeleteItem(item.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        PantryEditDialog(
            title = "إضافة مكون لمخزون المطبخ",
            initialName = "",
            initialQty = "1",
            initialUnit = "كجم",
            nameEditable = true,
            onDismiss = { showAddDialog = false },
            onConfirm = { name, qty, unit ->
                onAddOrUpdateItem(name, qty, unit)
                showAddDialog = false
            }
        )
    }

    editingItem?.let { item ->
        PantryEditDialog(
            title = "تعديل (${item.nameAr})",
            initialName = item.nameAr,
            initialQty = IngredientNormalizer.formatQuantity(item.quantity),
            initialUnit = item.unit,
            nameEditable = false,
            onDismiss = { editingItem = null },
            onConfirm = { _, qty, unit ->
                onAdjustItem(item, qty, unit)
                editingItem = null
            }
        )
    }
}

@Composable
private fun SummaryCountBadge(label: String, count: Int, tint: androidx.compose.ui.graphics.Color) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = "$label: $count",
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun PantryItemCard(
    item: PantryItemEntity,
    onStepDown: () -> Unit,
    onStepUp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val (bg, fg) = when (item.status) {
        PantryStatus.AVAILABLE -> HalalBadgeBg to HalalBadgeGreen
        PantryStatus.LOW -> WarningAmberBg to WarningAmber
        else -> DangerRedBg to DangerRed
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pantry_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.nameAr,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(color = bg, shape = RoundedCornerShape(50)) {
                        Text(
                            text = item.status,
                            style = MaterialTheme.typography.labelSmall,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${IngredientNormalizer.formatQuantity(item.quantity)} ${item.unit}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onStepDown) {
                    Icon(Icons.Default.Remove, contentDescription = "إنقاص الكمية")
                }
                IconButton(onClick = onStepUp) {
                    Icon(Icons.Default.Add, contentDescription = "زيادة الكمية")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف")
                }
            }
        }
    }
}

@Composable
private fun PantryEditDialog(
    title: String,
    initialName: String,
    initialQty: String,
    initialUnit: String,
    nameEditable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Double, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var qty by remember { mutableStateOf(initialQty) }
    var unit by remember { mutableStateOf(initialUnit) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (nameEditable) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("اسم المكون") },
                        singleLine = true,
                        modifier = Modifier.testTag("pantry_name_input")
                    )
                }
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it },
                    label = { Text("الكمية المتوفرة") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("الوحدة (كجم، جم، لتر، كوب، حبة)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, qty.toDoubleOrNull() ?: 1.0, unit) },
                enabled = !nameEditable || name.isNotBlank()
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
