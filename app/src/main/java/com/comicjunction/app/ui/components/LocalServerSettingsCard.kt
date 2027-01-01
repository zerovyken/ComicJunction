package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.data.SettingsState
import com.comicjunction.app.server.LocalServerStatus
import com.comicjunction.app.ui.theme.ComicColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalServerSettingsCard(
    settings: SettingsState,
    serverStatus: LocalServerStatus,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onPortChange: (Int) -> Unit,
    onSyncLibraryChange: (Boolean) -> Unit,
    onAllowProgressSyncChange: (Boolean) -> Unit,
    onAllowOfflineChange: (Boolean) -> Unit,
    onAllowDiscoverChange: (Boolean) -> Unit,
    onAllowProxyChange: (Boolean) -> Unit,
    onSavePassword: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showPasswordDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header status row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (serverStatus.isRunning) ComicColors.EmeraldContainer else ComicColors.SkyContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lan,
                    contentDescription = null,
                    tint = if (serverStatus.isRunning) ComicColors.Emerald else ComicColors.Sky,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Local Wi-Fi Web Server",
                        style = MaterialTheme.typography.titleSmall,
                        color = ComicColors.TextPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ComicColors.AmberContainer
                    ) {
                        Text(
                            text = "BETA",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = ComicColors.Amber,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (serverStatus.isRunning) ComicColors.Emerald else ComicColors.TextMuted)
                    )
                    Text(
                        text = if (serverStatus.isRunning) {
                            "${serverStatus.activeSessions} signed in • ${serverStatus.requestCount} requests"
                        } else {
                            "Stopped • Same Wi-Fi or hotspot only"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                }
            }
        }

        // Active URL box
        if (serverStatus.isRunning && !serverStatus.primaryUrl.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = ComicColors.EmeraldContainer.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, ComicColors.Emerald.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Open in any browser on your Wi-Fi:",
                            fontSize = 10.sp,
                            color = ComicColors.Emerald
                        )
                        Text(
                            text = serverStatus.primaryUrl,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            fontWeight = FontWeight.Bold,
                            color = ComicColors.TextPrimary
                        )
                    }
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(serverStatus.primaryUrl))
                        onShowMessage("Copied ${serverStatus.primaryUrl}")
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy URL",
                            tint = ComicColors.Emerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        if (!serverStatus.lastError.isNullOrBlank()) {
            Text(
                text = serverStatus.lastError,
                style = MaterialTheme.typography.bodySmall,
                color = ComicColors.Danger
            )
        }

        // Start / Stop + Password buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { if (serverStatus.isRunning) onStopServer() else onStartServer() },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (serverStatus.isRunning) ComicColors.Danger else ComicColors.Primary
                )
            ) {
                Icon(
                    imageVector = if (serverStatus.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (serverStatus.isRunning) "Stop Server" else "Start Server", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = { showPasswordDialog = true },
                shape = RoundedCornerShape(11.dp),
                border = BorderStroke(
                    1.dp,
                    if (settings.localServerHasPassword) ComicColors.Emerald.copy(alpha = 0.6f) else ComicColors.Border
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (settings.localServerHasPassword) ComicColors.Emerald else ComicColors.TextPrimary
                )
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(if (settings.localServerHasPassword) "Password Set" else "Set Password", fontSize = 12.sp)
            }
        }

        // Port selector
        if (!serverStatus.isRunning) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Port:", style = MaterialTheme.typography.bodySmall, color = ComicColors.TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(8765, 8080, 9090, 5050).forEach { p ->
                        val selected = settings.localServerPort == p
                        FilterChip(
                            selected = selected,
                            onClick = { onPortChange(p) },
                            label = { Text(p.toString(), fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.SurfaceHigh,
                                selectedContainerColor = ComicColors.Primary.copy(alpha = 0.22f),
                                selectedLabelColor = ComicColors.Primary
                            )
                        )
                    }
                }
            }
        }

        // Feature checklist
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ComicColors.SurfaceElevated,
            border = BorderStroke(1.dp, ComicColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                ServerCheckRow(
                    checked = settings.localServerSyncLibrary && settings.localServerHasPassword,
                    title = "Sync Public Library",
                    subtitle = if (settings.localServerHasPassword) {
                        "Protected by server password"
                    } else {
                        "Requires setting a password first"
                    },
                    onToggle = { checked ->
                        if (checked && !settings.localServerHasPassword) {
                            showPasswordDialog = true
                            onShowMessage("Set a password first to enable Library Sync")
                        } else {
                            onSyncLibraryChange(checked)
                        }
                    }
                )
                ServerCheckRow(
                    checked = settings.localServerAllowProgressSync,
                    title = "Allow chapter progress sync",
                    subtitle = "Save chapter updates from browser back to phone",
                    enabled = settings.localServerSyncLibrary && settings.localServerHasPassword,
                    onToggle = onAllowProgressSyncChange
                )
                ServerCheckRow(
                    checked = settings.localServerAllowOffline,
                    title = "Allow offline chapters",
                    subtitle = "Stream downloaded public chapters over Wi-Fi",
                    enabled = settings.localServerSyncLibrary && settings.localServerHasPassword,
                    onToggle = onAllowOfflineChange
                )
                ServerCheckRow(
                    checked = settings.localServerAllowDiscover,
                    title = "Allow Discover catalog",
                    subtitle = "MangaDex, AniList & MangaUpdates (safe only)",
                    onToggle = onAllowDiscoverChange
                )
                ServerCheckRow(
                    checked = settings.localServerAllowProxy,
                    title = "Allow Search & Panel proxy",
                    subtitle = "Phone fetches sources, chapters & panels for browser",
                    onToggle = onAllowProxyChange
                )
            }
        }

        Text(
            text = "Use only on trusted home Wi-Fi or your hotspot (local HTTP). Private Hub, Vault, and Export History passwords are never exposed.",
            fontSize = 11.sp,
            color = ComicColors.TextMuted,
            lineHeight = 15.sp
        )
    }

    if (showPasswordDialog) {
        var passInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            containerColor = ComicColors.Surface,
            title = { Text("Local Server Password", color = ComicColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Required to unlock your Public Library on other devices. Stored as a salted SHA-256 hash on this phone only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it },
                        placeholder = { Text("Enter password…") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = passInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onSavePassword(trimmed)
                            onShowMessage("Server password saved")
                        }
                        showPasswordDialog = false
                    }
                ) {
                    Text("Save", color = ComicColors.Primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    if (settings.localServerHasPassword) {
                        TextButton(onClick = {
                            onSavePassword("")
                            onShowMessage("Password cleared (Library Sync turned off)")
                            showPasswordDialog = false
                        }) {
                            Text("Clear", color = ComicColors.Danger)
                        }
                    }
                    TextButton(onClick = { showPasswordDialog = false }) {
                        Text("Cancel", color = ComicColors.TextSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun ServerCheckRow(
    checked: Boolean,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { if (enabled) onToggle(it) },
            enabled = enabled,
            colors = CheckboxDefaults.colors(
                checkedColor = ComicColors.Primary,
                uncheckedColor = ComicColors.TextMuted,
                checkmarkColor = Color.White
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) ComicColors.TextPrimary else ComicColors.TextMuted
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = ComicColors.TextMuted
            )
        }
    }
}
