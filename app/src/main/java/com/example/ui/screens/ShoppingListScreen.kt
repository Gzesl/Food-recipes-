package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.local.ShoppingItemEntity
import com.example.domain.IngredientNormalizer
import com.example.domain.PriceEstimator
import com.example.ui.components.BudgetCard
import com.example.ui.components.BudgetDialog
import com.example.ui.components.PriceChip
import com.example.ui.components.PriceDialog
import com.example.ui.theme.HalalBadgeBg
import com.example.ui.theme.HalalBadgeGreen

@Composable
fun ShoppingListScreen(
    items: List<ShoppingItemEntity>,
    onTogglePurchased: (ShoppingItemEntity) -> Unit,
    onAddManualItem: (String, Double, String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearPurchased: () -> Unit,
    modifier: Modifier = Modifier,
    budget: Double = 0.0,
    currency: String = "ر.س",
    priceMemory: Map<String, PriceEstimator.Remembered> = emptyMap(),
    onSetPrice: (ShoppingItemEntity, Double) -> Unit = { _, _ -> },
    onSaveBudget: (Double, String) -> Unit = { _, _ -> }
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var pricing by remember { mutableStateOf<ShoppingItemEntity?>(null) }

    // A typed price wins; otherwise the remembered or default estimate.
    val estimates = remember(items, priceMemory) {
        items.associate { it.id to PriceEstimator.estimate(it.normalizedKey, it.nameAr, it.quantity, it.unit, priceMemory) }
    }
    fun lineCost(item: ShoppingItemEntity): Double? = if (item.price > 0) item.price else estimates[item.id]

    val pendingItems = remember(items) { items.filter { !it.isPurchased } }
    val purchasedItems = remember(items) { items.filter { it.isPurchased } }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_shopping_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "إضافة صنف للمقاضي")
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
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "قائمة المقاضي الحلال",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "عند الضغط على «تم الشراء» ينتقل الصنف تلقائياً لمخزون المطبخ.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = "${pendingItems.size} مطلوب",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (items.isNotEmpty() || budget > 0) {
                    item {
                        val pending = items.filter { !it.isPurchased }
                        BudgetCard(
                            budget = budget,
                            currency = currency,
                            spent = items.filter { it.isPurchased }.sumOf { lineCost(it) ?: 0.0 },
                            toBuy = pending.sumOf { lineCost(it) ?: 0.0 },
                            unpriced = pending.count { lineCost(it) == null },
                            onEditBudget = { showBudgetDialog = true }
                        )
                    }
                }

                if (items.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Default.ShoppingBag,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = "قائمة المقاضي فارغة",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "افتح أي وصفة واضغط «إضافة النواقص» لإرسال المكونات الناقصة هنا بعد تنقيتها حسب الضوابط الحلال.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    if (pendingItems.isNotEmpty()) {
                        item {
                            Text(
                                text = "مطلوب شراؤه (${pendingItems.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(pendingItems, key = { it.id }) { item ->
                            ShoppingItemCard(
                                item = item,
                                onTogglePurchased = { onTogglePurchased(item) },
                                onDelete = { onDeleteItem(item.id) },
                                estimate = estimates[item.id],
                                currency = currency,
                                onEditPrice = { pricing = item }
                            )
                        }
                    }

                    if (purchasedItems.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "تم الشراء (${purchasedItems.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = onClearPurchased,
                                    modifier = Modifier.testTag("clear_purchased_button")
                                ) {
                                    Icon(
                                        Icons.Default.DeleteSweep,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("مسح المكتملة")
                                }
                            }
                        }
                        items(purchasedItems, key = { it.id }) { item ->
                            ShoppingItemCard(
                                item = item,
                                onTogglePurchased = { onTogglePurchased(item) },
                                onDelete = { onDeleteItem(item.id) },
                                estimate = estimates[item.id],
                                currency = currency,
                                onEditPrice = { pricing = item }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showBudgetDialog) {
        BudgetDialog(
            budget = budget,
            currency = currency,
            onSave = { amount, cur -> onSaveBudget(amount, cur); showBudgetDialog = false },
            onDismiss = { showBudgetDialog = false }
        )
    }
    pricing?.let { item ->
        PriceDialog(
            itemName = item.nameAr,
            amountLabel = "${IngredientNormalizer.formatQuantity(item.quantity)} ${item.unit}",
            current = item.price,
            estimate = estimates[item.id],
            currency = currency,
            onSave = { onSetPrice(item, it); pricing = null },
            onDismiss = { pricing = null }
        )
    }

    if (showAddDialog) {
        AddManualShoppingDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, qty, unit ->
                onAddManualItem(name, qty, unit)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun ShoppingItemCard(
    item: ShoppingItemEntity,
    onTogglePurchased: () -> Unit,
    onDelete: () -> Unit,
    estimate: Double?,
    currency: String,
    onEditPrice: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (item.isPurchased) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shopping_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = item.nameAr,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (item.isPurchased) TextDecoration.LineThrough else TextDecoration.None
                )
                Text(
                    text = "${IngredientNormalizer.formatQuantity(item.quantity)} ${item.unit}" +
                        if (item.recipeTitleAr.isNotBlank()) " • ${item.recipeTitleAr}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PriceChip(typed = item.price, estimate = estimate, currency = currency, onClick = onEditPrice)
                if (item.halalNote.isNotBlank()) {
                    Surface(color = HalalBadgeBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = "بديل حلال: ${item.halalNote}",
                            style = MaterialTheme.typography.labelSmall,
                            color = HalalBadgeGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!item.isPurchased) {
                    Button(
                        onClick = onTogglePurchased,
                        colors = ButtonDefaults.buttonColors(containerColor = HalalBadgeGreen),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("mark_purchased_${item.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تم الشراء", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(
                        onClick = onTogglePurchased,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("تراجع", style = MaterialTheme.typography.labelSmall)
                    }
                }

                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "حذف من قائمة المقاضي",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AddManualShoppingDialog(
    onDismiss: () -> Unit,
    onAdd: (String, Double, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("حبة") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة صنف لقائمة المقاضي") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الصنف") },
                    singleLine = true,
                    modifier = Modifier.testTag("manual_shopping_name")
                )
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it },
                    label = { Text("الكمية") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("الوحدة (كجم، جم، لتر، علبة، حبة)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, qty.toDoubleOrNull() ?: 1.0, unit) },
                enabled = name.isNotBlank()
            ) {
                Text("إضافة")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
