package com.comicjunction.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comicjunction.app.BuildConfig
import com.comicjunction.app.appupdate.AppUpdateInfo
import com.comicjunction.app.appupdate.AppUpdateState
import com.comicjunction.app.ui.theme.ComicColors

@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    onStartDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
    onSkipVersion: (AppUpdateInfo) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onInstallNow: () -> Unit,
    onOpenReleasePage: (String) -> Unit
) {
    when (state) {
        is AppUpdateState.Available -> {
            val info = state.info
            AlertDialog(
                onDismissRequest = {
                    if (!state.isMandatory) onDismiss()
                },
                containerColor = ComicColors.SurfaceElevated,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = if (state.isMandatory) ComicColors.Amber else ComicColors.Primary,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = if (state.isMandatory) "Required Update" else "Update Available",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ComicColors.Primary.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, ComicColors.Primary.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} → v${info.versionName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ComicColors.Primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (info.sizeBytes > 0L) {
                                Text(
                                    text = formatBytes(info.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ComicColors.TextMuted
                                )
                            }
                            if (info.isPrerelease) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = ComicColors.AmberContainer
                                ) {
                                    Text(
                                        text = "BETA",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ComicColors.Amber,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (info.changelog.isNotEmpty()) {
                            Text(
                                text = "What's New",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                info.changelog.forEach { bullet ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "•",
                                            color = ComicColors.Primary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = bullet,
                                            color = ComicColors.TextSecondary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }

                        if (!state.isMandatory) {
                            TextButton(
                                onClick = { onSkipVersion(info) },
                                modifier = Modifier.align(Alignment.Start)
                            ) {
                                Text(
                                    text = "Skip this version",
                                    color = ComicColors.TextMuted,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onStartDownload(info) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ComicColors.Primary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Update")
                    }
                },
                dismissButton = if (state.isMandatory) null else {
                    {
                        TextButton(onClick = onDismiss) {
                            Text("Later", color = ComicColors.TextSecondary)
                        }
                    }
                }
            )
        }

        is AppUpdateState.WhatsNewPostUpdate -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ComicColors.SurfaceElevated,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ComicColors.Emerald,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "What's New in v${state.versionName}",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.notes.forEach { bullet ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "•",
                                    color = ComicColors.Emerald,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = bullet,
                                    color = ComicColors.TextSecondary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ComicColors.Primary,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Got it")
                    }
                }
            )
        }

        is AppUpdateState.Downloading -> {
            val hasTotal = state.totalBytes > 0L
            val progress = if (hasTotal) {
                (state.bytesRead.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            AlertDialog(
                onDismissRequest = {},
                containerColor = ComicColors.SurfaceElevated,
                title = {
                    Text(
                        text = "Downloading v${state.info.versionName}",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasTotal) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = ComicColors.Primary,
                                trackColor = ComicColors.SurfaceHigh
                            )
                            Text(
                                text = "${formatBytes(state.bytesRead)} / ${formatBytes(state.totalBytes)} • ${(progress * 100f).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextSecondary
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = ComicColors.Primary,
                                trackColor = ComicColors.SurfaceHigh
                            )
                            Text(
                                text = "Downloaded ${formatBytes(state.bytesRead)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextSecondary
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onCancelDownload) {
                        Text("Cancel", color = ComicColors.TextSecondary)
                    }
                }
            )
        }

        is AppUpdateState.Verifying -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = ComicColors.SurfaceElevated,
                icon = {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = ComicColors.Emerald,
                        strokeWidth = 3.dp
                    )
                },
                title = {
                    Text(
                        text = "Verifying update…",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Text(
                        text = "Checking SHA-256 fingerprint and package integrity before opening the installer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                },
                confirmButton = {}
            )
        }

        is AppUpdateState.NeedsInstallPermission -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ComicColors.SurfaceElevated,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = ComicColors.Amber,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Allow app installs",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Text(
                        text = "The update passed SHA-256 verification. Allow ComicJunction to install unknown apps in Android Settings so the installer can open.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onOpenPermissionSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ComicColors.Primary,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Open Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Later", color = ComicColors.TextSecondary)
                    }
                }
            )
        }

        is AppUpdateState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ComicColors.SurfaceElevated,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.InstallMobile,
                        contentDescription = null,
                        tint = ComicColors.Emerald,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Ready to install v${state.info.versionName}",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Text(
                        text = "Checksum verified. Tap Install Now to launch the Android installer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextSecondary
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onInstallNow,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ComicColors.Emerald,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Install Now")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Later", color = ComicColors.TextSecondary)
                    }
                }
            )
        }

        is AppUpdateState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ComicColors.SurfaceElevated,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = ComicColors.Danger,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Update error",
                        color = ComicColors.TextPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.TextSecondary
                        )
                        if (state.info != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            TextButton(
                                onClick = { onOpenReleasePage(state.info.releaseUrl) },
                                modifier = Modifier.align(Alignment.Start)
                            ) {
                                Text(
                                    text = "Open Release Page",
                                    color = ComicColors.Sky,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    if (state.canRetryDownload && state.info != null) {
                        Button(
                            onClick = { onStartDownload(state.info) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ComicColors.Primary,
                                contentColor = Color.White
                            )
                        ) {
                            Text("Retry")
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text("Close", color = ComicColors.Primary)
                        }
                    }
                },
                dismissButton = if (state.canRetryDownload && state.info != null) {
                    {
                        TextButton(onClick = onDismiss) {
                            Text("Close", color = ComicColors.TextSecondary)
                        }
                    }
                } else null
            )
        }

        AppUpdateState.Idle,
        AppUpdateState.Checking,
        is AppUpdateState.UpToDate -> Unit
    }
}
