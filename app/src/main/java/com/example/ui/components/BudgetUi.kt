package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.domain.PriceEstimator
import com.example.domain.QuantityParser
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber

private fun money(v: Double, currency: String) = "${PriceEstimator.format(v)} $currency"

/**
 * "ميزانية المقاضي": the weekly budget against what's bought and still to buy.
 * [unpriced] items have no price yet and aren't in the total.
 */
@Composable
fun BudgetCard(
    budget: Double,
    currency: String,
    spent: Double,
    toBuy: Double,
    unpriced: Int,
    onEditBudget: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "ميزانية المقاضي"
) {
    val total = spent + toBuy
    val over = budget > 0 && total > budget
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth().testTag("budget_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onEditBudget, modifier = Modifier.testTag("edit_budget_button")) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(if (budget > 0) " ${money(budget, currency)}" else " تحديد الميزانية")
                }
            }
            if (budget > 0) {
                LinearProgressIndicator(
                    progress = { (total / budget).toFloat().coerceIn(0f, 1f) },
                    color = if (over) WarningAmber else HalalBadgeGreen,
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                Text(
                    if (over) "تتجاوز الميزانية بـ ${money(total - budget, currency)}"
                    else "المتبقي من الميزانية ${money(budget - total, currency)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (over) WarningAmber else HalalBadgeGreen
                )
            }
            Text(
                "المتوقع للشراء ≈ ${money(toBuy, currency)}" + if (spent > 0) " • تم شراؤه ${money(spent, currency)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (unpriced > 0) {
                Text(
                    "$unpriced صنف بلا سعر؛ اضغط على السعر بجانب الصنف لإضافته",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BudgetDialog(
    budget: Double,
    currency: String,
    onSave: (Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    var amount by remember { mutableStateOf(if (budget > 0) PriceEstimator.format(budget) else "") }
    var cur by remember { mutableStateOf(currency) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ميزانية المقاضي الأسبوعية") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("المبلغ للأسبوع") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("budget_amount_field")
                )
                OutlinedTextField(
                    value = cur,
                    onValueChange = { cur = it },
                    label = { Text("العملة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "الأسعار تقديرية حتى تكتب سعرك؛ السعر الذي تكتبه يُحفظ ويُستخدم للصنف نفسه لاحقاً. اترك المبلغ فارغاً لإلغاء الميزانية.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(QuantityParser.parse(amount) ?: 0.0, cur) }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

/** The price shown on a shopping line: the typed one, or "≈ estimate", or a prompt to add one. */
@Composable
fun PriceChip(typed: Double, estimate: Double?, currency: String, onClick: () -> Unit) {
    val text = when {
        typed > 0 -> money(typed, currency)
        estimate != null && estimate > 0 -> "≈ ${money(estimate, currency)}"
        else -> "+ سعر"
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (typed > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (typed > 0) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun PriceDialog(
    itemName: String,
    amountLabel: String,
    current: Double,
    estimate: Double?,
    currency: String,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember {
        mutableStateOf(
            when {
                current > 0 -> PriceEstimator.format(current)
                estimate != null && estimate > 0 -> PriceEstimator.format(estimate)
                else -> ""
            }
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("سعر $itemName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(amountLabel, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("السعر ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("price_field")
                )
                if (current <= 0 && estimate != null) {
                    Text("القيمة المقترحة تقديرية؛ عدّلها لسعر متجرك.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(QuantityParser.parse(text) ?: 0.0) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
