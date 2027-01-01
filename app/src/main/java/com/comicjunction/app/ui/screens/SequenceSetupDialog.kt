package com.comicjunction.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.vault.TriggerAction
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SequenceSetupDialog(
    initialTimeLimitSeconds: Int,
    isRequiredFirstSetup: Boolean,
    onSave: (steps: List<TriggerAction>, timeLimitSeconds: Int) -> Unit,
    onCancel: () -> Unit
) {
    val recordedSteps = remember { mutableStateListOf<TriggerAction>() }
    var timeLimit by remember {
        mutableFloatStateOf(
            initialTimeLimitSeconds
                .coerceIn(TriggerAction.MIN_TIME_SECONDS, TriggerAction.MAX_TIME_SECONDS)
                .toFloat()
        )
    }

    val canSave = recordedSteps.size in TriggerAction.MIN_STEPS..TriggerAction.MAX_STEPS

    AlertDialog(
        onDismissRequest = { if (!isRequiredFirstSetup) onCancel() },
        containerColor = ComicColors.SurfaceElevated,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (isRequiredFirstSetup) "Set Your Unlock Steps" else "Change Unlock Steps",
                style = MaterialTheme.typography.titleLarge,
                color = ComicColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isRequiredFirstSetup) {
                        "Choose ${TriggerAction.MIN_STEPS}–${TriggerAction.MAX_STEPS} actions and a time limit to replace the default unlock."
                    } else {
                        "Tap ${TriggerAction.MIN_STEPS}–${TriggerAction.MAX_STEPS} actions in order."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary
                )

                // Recorded steps preview box
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = ComicColors.Surface,
                    border = BorderStroke(1.dp, ComicColors.Border)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Steps (${recordedSteps.size}/${TriggerAction.MAX_STEPS})",
                                style = MaterialTheme.typography.labelMedium,
                                color = ComicColors.TextMuted
                            )
                            if (recordedSteps.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(
                                        onClick = { recordedSteps.removeAt(recordedSteps.lastIndex) },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                            contentDescription = "Undo",
                                            tint = ComicColors.TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    TextButton(
                                        onClick = { recordedSteps.clear() },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        if (recordedSteps.isEmpty()) {
                            Text(
                                text = "Tap actions below to record",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        } else {
                            Text(
                                text = recordedSteps.mapIndexed { idx, step -> "${idx + 1}. ${step.label}" }
                                    .joinToString("  →  "),
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.Primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Action palette
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TriggerAction.entries.forEach { action ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                if (recordedSteps.size < TriggerAction.MAX_STEPS) {
                                    recordedSteps.add(action)
                                }
                            },
                            label = {
                                Text(
                                    text = action.label,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.SurfaceHigh,
                                labelColor = ComicColors.TextPrimary
                            )
                        )
                    }
                }

                // Time limit slider
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = ComicColors.Emerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Time Limit",
                                style = MaterialTheme.typography.labelLarge,
                                color = ComicColors.TextPrimary
                            )
                        }
                        Text(
                            text = "${timeLimit.roundToInt()}s",
                            style = MaterialTheme.typography.labelLarge,
                            color = ComicColors.Emerald
                        )
                    }
                    Slider(
                        value = timeLimit,
                        onValueChange = { timeLimit = it },
                        valueRange = TriggerAction.MIN_TIME_SECONDS.toFloat()..TriggerAction.MAX_TIME_SECONDS.toFloat(),
                        steps = TriggerAction.MAX_TIME_SECONDS - TriggerAction.MIN_TIME_SECONDS - 1,
                        colors = SliderDefaults.colors(
                            thumbColor = ComicColors.Emerald,
                            activeTrackColor = ComicColors.Emerald
                        )
                    )
                }

                if (isRequiredFirstSetup) {
                    Text(
                        text = "Remember these steps — there is no reset password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.Amber
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(recordedSteps.toList(), timeLimit.roundToInt()) },
                enabled = canSave,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ComicColors.Primary)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(
                    text = if (isRequiredFirstSetup) "Lock & Exit" else "Cancel",
                    color = ComicColors.TextSecondary
                )
            }
        }
    )
}

