package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.updater.UpdateCheckWorker
import com.example.domain.StepTimers
import com.example.ui.CookingTimer
import com.example.ui.theme.HalalBadgeGreen
import com.example.ui.theme.WarningAmber

/**
 * Returns a function that runs an action after asking (once) for notification permission,
 * so a finished timer can ring even when the app is in the background.
 */
@Composable
fun rememberWithNotificationPermission(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<() -> Unit>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // The timer starts either way; without permission it just shows in the app.
        pending[0]?.invoke()
        pending[0] = null
    }
    return remember(context, launcher) {
        { action: () -> Unit ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !UpdateCheckWorker.hasNotificationPermission(context)
            ) {
                pending[0] = action
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                action()
            }
        }
    }
}

/** One-tap countdown chips for the durations written in a step. */
@Composable
fun StepTimerChips(
    durations: List<StepTimers.Duration>,
    timerFor: (StepTimers.Duration) -> CookingTimer?,
    now: Long,
    onStart: (StepTimers.Duration) -> Unit,
    onCancel: (CookingTimer) -> Unit,
    large: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (durations.isEmpty()) return
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        durations.forEach { d ->
            val timer = timerFor(d)
            val textStyle = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge
            when {
                timer == null -> AssistChip(
                    onClick = { onStart(d) },
                    label = { Text("مؤقت ${StepTimers.shortLabel(d.seconds)}", style = textStyle) },
                    leadingIcon = { Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    colors = AssistChipDefaults.assistChipColors(
                        leadingIconContentColor = MaterialTheme.colorScheme.primary
                    )
                )
                timer.finished -> InputChip(
                    selected = true,
                    onClick = { onCancel(timer) },
                    label = { Text("انتهى ✓", style = textStyle, fontWeight = FontWeight.Bold) },
                    leadingIcon = { Icon(Icons.Default.AlarmOn, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(16.dp)) },
                    colors = InputChipDefaults.inputChipColors(
                        selectedContainerColor = HalalBadgeGreen.copy(alpha = 0.18f),
                        selectedLabelColor = HalalBadgeGreen,
                        selectedLeadingIconColor = HalalBadgeGreen
                    )
                )
                else -> InputChip(
                    selected = true,
                    onClick = { onCancel(timer) },
                    label = { Text(StepTimers.format(timer.remainingSeconds(now)), style = textStyle, fontWeight = FontWeight.Bold) },
                    leadingIcon = { Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = "إيقاف المؤقت", modifier = Modifier.size(16.dp)) },
                    colors = InputChipDefaults.inputChipColors(
                        selectedContainerColor = WarningAmber.copy(alpha = 0.18f),
                        selectedLabelColor = WarningAmber,
                        selectedLeadingIconColor = WarningAmber
                    )
                )
            }
        }
    }
}

/** Running timers of a recipe, pinned at the top of cooking mode. */
@Composable
fun ActiveTimersBar(timers: List<CookingTimer>, now: Long, onCancel: (CookingTimer) -> Unit, modifier: Modifier = Modifier) {
    if (timers.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(2.dp))
            timers.forEach { t ->
                InputChip(
                    selected = true,
                    onClick = { onCancel(t) },
                    label = {
                        Text(
                            if (t.finished) "${t.label}: انتهى" else "${t.label} • ${StepTimers.format(t.remainingSeconds(now))}",
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = "إيقاف", modifier = Modifier.size(16.dp)) },
                    colors = InputChipDefaults.inputChipColors(
                        selectedContainerColor = if (t.finished) HalalBadgeGreen.copy(alpha = 0.18f) else WarningAmber.copy(alpha = 0.18f),
                        selectedLabelColor = if (t.finished) HalalBadgeGreen else WarningAmber
                    )
                )
            }
        }
    }
}
