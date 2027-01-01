package com.comicjunction.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pattern
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.comicjunction.app.ui.theme.ComicColors
import com.comicjunction.app.vault.VaultConfig
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateSettingsScreen(
    config: VaultConfig,
    onBack: () -> Unit,
    onChangeSequenceClick: () -> Unit,
    onAutoLockChange: (Boolean) -> Unit,
    onPanicFlipChange: (Boolean) -> Unit,
    onSecureScreenChange: (Boolean) -> Unit,
    onDisguiseNotificationsChange: (Boolean) -> Unit,
    onDisableNotificationsChange: (Boolean) -> Unit,
    onOpenBlockedItems: () -> Unit = {},
    onLockNow: () -> Unit,
    onWipeVault: () -> Unit
) {
    var confirmWipe by remember { mutableStateOf(false) }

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
                    Text(
                        text = "Private Settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = ComicColors.TextPrimary
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                PrivateSectionCard(title = "Access") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBox(Icons.Rounded.Pattern, ComicColors.Primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Unlock Sequence",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = "${config.sequenceLength} steps • ${config.timeLimitSeconds}s limit",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        TextButton(onClick = onChangeSequenceClick) {
                            Text("Change")
                        }
                    }
                    PrivateDivider()
                    PrivateToggleRow(
                        icon = Icons.Rounded.Lock,
                        tint = ComicColors.Primary,
                        title = "Auto-lock on exit",
                        subtitle = "Lock when switching away from the app",
                        checked = config.autoLockOnBackground,
                        onCheckedChange = onAutoLockChange
                    )
                    PrivateDivider()
                    PrivateToggleRow(
                        icon = Icons.Rounded.ScreenLockPortrait,
                        tint = ComicColors.Emerald,
                        title = "Face-down panic lock",
                        subtitle = "Flip phone face-down to lock instantly",
                        checked = config.panicFlipLock,
                        onCheckedChange = onPanicFlipChange
                    )
                    PrivateDivider()
                    PrivateToggleRow(
                        icon = Icons.Rounded.VisibilityOff,
                        tint = ComicColors.Sky,
                        title = "Block screenshots & recents",
                        subtitle = "Hide Private Hub from screenshots and app switcher",
                        checked = config.secureScreenEnabled,
                        onCheckedChange = onSecureScreenChange
                    )
                }
            }

            item {
                PrivateSectionCard(title = "AdBlock") {
                    val activeCount = config.customAdBlockRules.count { it.enabled }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenBlockedItems)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBox(Icons.Rounded.Block, ComicColors.Amber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Blocked Items",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = if (config.customAdBlockRules.isEmpty()) {
                                    "Manage custom rules you hid in Private Hub"
                                } else {
                                    "$activeCount active • ${config.customAdBlockRules.size} saved"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Open Blocked Items",
                            tint = ComicColors.TextMuted
                        )
                    }
                }
            }

            item {
                PrivateSectionCard(title = "Notifications") {
                    PrivateToggleRow(
                        icon = Icons.Rounded.VisibilityOff,
                        tint = ComicColors.Sky,
                        title = "Hide title in notification",
                        subtitle = "Show \"Reading\" instead of the real series name",
                        checked = config.disguiseNotifications,
                        onCheckedChange = onDisguiseNotificationsChange
                    )
                    PrivateDivider()
                    PrivateToggleRow(
                        icon = Icons.Rounded.NotificationsOff,
                        tint = ComicColors.Amber,
                        title = "Disable private notifications",
                        subtitle = "Hide the Notify button inside Private Hub",
                        checked = config.disableNotifications,
                        onCheckedChange = onDisableNotificationsChange
                    )
                }
            }

            item {
                PrivateSectionCard(title = "Vault") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onLockNow,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ComicColors.SurfaceHigh,
                                contentColor = ComicColors.TextPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Lock Hub Now")
                        }

                        if (!confirmWipe) {
                            OutlinedButton(
                                onClick = { confirmWipe = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ComicColors.Danger.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ComicColors.Danger)
                            ) {
                                Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Wipe Private Hub")
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { confirmWipe = false },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = {
                                        confirmWipe = false
                                        onWipeVault()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ComicColors.Danger,
                                        contentColor = ComicColors.Background
                                    )
                                ) {
                                    Text("Confirm Wipe")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)

@Composable
internal fun PrivateSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = ComicColors.Primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = ComicColors.Surface,
            border = BorderStroke(1.dp, ComicColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun PrivateToggleRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IconBox(icon, tint)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ComicColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ComicColors.TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = ComicColors.Primary,
                uncheckedThumbColor = ComicColors.TextSecondary,
                uncheckedTrackColor = ComicColors.SurfaceHigh,
                uncheckedBorderColor = ComicColors.Border
            )
        )
    }
}

@Composable
internal fun IconBox(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
internal fun PrivateDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 62.dp, end = 14.dp),
        thickness = 0.6.dp,
        color = ComicColors.Border.copy(alpha = 0.7f)
    )
}
