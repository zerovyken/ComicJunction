package com.comicjunction.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.ui.theme.ComicColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedItemsScreen(
    rules: List<UserAdBlockRule>,
    isPrivate: Boolean,
    onBack: () -> Unit,
    onToggleRule: (ruleId: String, enabled: Boolean) -> Unit,
    onDeleteRule: (ruleId: String) -> Unit,
    onClearAll: () -> Unit
) {
    var showResetConfirm by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = ComicColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ComicColors.Background,
                    titleContentColor = ComicColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = ComicColors.TextPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (isPrivate) "Private Blocked Items" else "Blocked Items",
                            style = MaterialTheme.typography.titleLarge,
                            color = ComicColors.TextPrimary
                        )
                        Text(
                            text = "${rules.count { it.enabled }} active • ${rules.size} total",
                            style = MaterialTheme.typography.labelSmall,
                            color = ComicColors.TextMuted
                        )
                    }
                },
                actions = {
                    if (rules.isNotEmpty()) {
                        IconButton(onClick = { showResetConfirm = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Reset all rules",
                                tint = ComicColors.Danger
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (rules.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        tint = ComicColors.TextMuted,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "No custom blocked items yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = ComicColors.TextPrimary
                    )
                    Text(
                        text = "Long-press an ad panel in Panel Mode to hide unwanted banners on any site.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(rules, key = { it.id }) { rule ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = ComicColors.Surface,
                        border = BorderStroke(1.dp, ComicColors.Border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ComicColors.Primary.copy(alpha = 0.16f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = rule.type.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ComicColors.Primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = rule.domain,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ComicColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = rule.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ComicColors.TextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { onToggleRule(rule.id, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = ComicColors.Primary,
                                    uncheckedThumbColor = ComicColors.TextSecondary,
                                    uncheckedTrackColor = ComicColors.SurfaceHigh
                                )
                            )
                            IconButton(
                                onClick = { onDeleteRule(rule.id) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove rule",
                                    tint = ComicColors.TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = ComicColors.SurfaceElevated,
            title = { Text("Reset all blocked items?", color = ComicColors.TextPrimary) },
            text = {
                Text(
                    text = "This removes all custom element and ad rules you added. Built-in AdBlock domains stay active.",
                    color = ComicColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onClearAll()
                    }
                ) {
                    Text("Reset", color = ComicColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = ComicColors.TextSecondary)
                }
            }
        )
    }
}
