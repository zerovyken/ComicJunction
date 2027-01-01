package com.comicjunction.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.comicjunction.app.backup.BackupManager
import com.comicjunction.app.backup.BackupManifest
import com.comicjunction.app.ui.theme.ComicColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ExportBackupDialog(
    onDismiss: () -> Unit,
    onConfirm: (includePrivate: Boolean, password: String?) -> Unit
) {
    var includePrivate by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val passwordTooShort = includePrivate && password.isNotEmpty() && password.length < BackupManager.MIN_PASSWORD_LEN
    val passwordMismatch = includePrivate && confirmPassword.isNotEmpty() && password != confirmPassword
    val canExport = !includePrivate || (password.length >= BackupManager.MIN_PASSWORD_LEN && password == confirmPassword)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ComicColors.SurfaceElevated,
        title = {
            Text(
                text = "Export Data",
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
                    text = "Save your library, covers, and settings to a backup file. Offline downloads aren't included.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ComicColors.TextSecondary
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { includePrivate = !includePrivate },
                    shape = RoundedCornerShape(12.dp),
                    color = ComicColors.Surface,
                    border = BorderStroke(
                        1.dp,
                        if (includePrivate) ComicColors.Primary.copy(alpha = 0.6f) else ComicColors.Border
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = includePrivate,
                            onCheckedChange = { includePrivate = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = ComicColors.Primary,
                                uncheckedColor = ComicColors.TextSecondary
                            )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include private library",
                                style = MaterialTheme.typography.titleSmall,
                                color = ComicColors.TextPrimary
                            )
                            Text(
                                text = "Protected with a password you choose",
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = includePrivate) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "You'll need this password to open the private library when importing this backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.Amber
                        )
                        PasswordField(
                            value = password,
                            onValueChange = { password = it },
                            label = "Backup password",
                            visible = showPassword,
                            onToggleVisible = { showPassword = !showPassword },
                            isError = passwordTooShort,
                            supportingText = if (passwordTooShort) {
                                "Use at least ${BackupManager.MIN_PASSWORD_LEN} characters"
                            } else {
                                null
                            }
                        )
                        PasswordField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            label = "Confirm password",
                            visible = showPassword,
                            onToggleVisible = { showPassword = !showPassword },
                            isError = passwordMismatch,
                            supportingText = if (passwordMismatch) "Passwords don't match" else null
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(includePrivate, if (includePrivate) password else null) },
                enabled = canExport,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ComicColors.Primary,
                    contentColor = ComicColors.OnPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(if (includePrivate) "Verify & Export" else "Export")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        }
    )
}

@Composable
fun ImportBackupDialog(
    manifest: BackupManifest,
    isImporting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onClearError: () -> Unit,
    onConfirm: (replaceExisting: Boolean, includePrivate: Boolean, password: String?) -> Unit
) {
    var replaceExisting by remember { mutableStateOf(false) }
    var includePrivate by remember(manifest.hasPrivate) { mutableStateOf(manifest.hasPrivate) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val dateLabel = remember(manifest.exportedAt) {
        if (manifest.exportedAt > 0L) {
            SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(manifest.exportedAt))
        } else {
            null
        }
    }

    val canImport = !isImporting && (!manifest.hasPrivate || !includePrivate || password.isNotEmpty())

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        containerColor = ComicColors.SurfaceElevated,
        title = {
            Text(
                text = "Import Data",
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
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = ComicColors.Surface,
                    border = BorderStroke(1.dp, ComicColors.Border)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${manifest.publicCount} main library series",
                            style = MaterialTheme.typography.titleSmall,
                            color = ComicColors.TextPrimary
                        )
                        val metaParts = buildList {
                            dateLabel?.let { add("Saved $it") }
                            if (manifest.hasPrivate) add("Includes protected private library")
                        }
                        if (metaParts.isNotEmpty()) {
                            Text(
                                text = metaParts.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = ComicColors.TextMuted
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Import mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = ComicColors.TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !replaceExisting,
                            onClick = { if (!isImporting) replaceExisting = false },
                            label = {
                                Text(
                                    text = "Merge",
                                    fontWeight = if (!replaceExisting) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.Surface,
                                labelColor = ComicColors.TextSecondary,
                                selectedContainerColor = ComicColors.Primary.copy(alpha = 0.2f),
                                selectedLabelColor = ComicColors.Primary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = !replaceExisting,
                                borderColor = ComicColors.Border,
                                selectedBorderColor = ComicColors.Primary.copy(alpha = 0.6f)
                            )
                        )
                        FilterChip(
                            selected = replaceExisting,
                            onClick = { if (!isImporting) replaceExisting = true },
                            label = {
                                Text(
                                    text = "Replace",
                                    fontWeight = if (replaceExisting) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ComicColors.Surface,
                                labelColor = ComicColors.TextSecondary,
                                selectedContainerColor = ComicColors.Amber.copy(alpha = 0.2f),
                                selectedLabelColor = ComicColors.Amber
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = replaceExisting,
                                borderColor = ComicColors.Border,
                                selectedBorderColor = ComicColors.Amber.copy(alpha = 0.6f)
                            )
                        )
                    }
                    Text(
                        text = if (replaceExisting) {
                            "Replaces your current library with this backup."
                        } else {
                            "Keeps your current series and adds new ones."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = ComicColors.TextMuted
                    )
                }

                if (manifest.hasPrivate) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isImporting) {
                                includePrivate = !includePrivate
                                onClearError()
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = ComicColors.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (includePrivate) ComicColors.Primary.copy(alpha = 0.6f) else ComicColors.Border
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = includePrivate,
                                onCheckedChange = {
                                    if (!isImporting) {
                                        includePrivate = it
                                        onClearError()
                                    }
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ComicColors.Primary,
                                    uncheckedColor = ComicColors.TextSecondary
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = ComicColors.Primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Include private library",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ComicColors.TextPrimary
                                    )
                                }
                                Text(
                                    text = if (includePrivate) {
                                        "Enter the password set when exported"
                                    } else {
                                        "Import main library only"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ComicColors.TextMuted
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = includePrivate) {
                        PasswordField(
                            value = password,
                            onValueChange = {
                                password = it
                                if (errorMessage != null) onClearError()
                            },
                            label = "Backup password",
                            visible = showPassword,
                            onToggleVisible = { showPassword = !showPassword },
                            isError = errorMessage != null,
                            supportingText = errorMessage
                        )
                    }
                }

                if (!manifest.hasPrivate || !includePrivate) {
                    if (errorMessage != null) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = ComicColors.Danger
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        replaceExisting,
                        manifest.hasPrivate && includePrivate,
                        if (manifest.hasPrivate && includePrivate) password else null
                    )
                },
                enabled = canImport,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ComicColors.Primary,
                    contentColor = ComicColors.OnPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ComicColors.OnPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importing...")
                } else {
                    Text("Import")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isImporting
            ) {
                Text("Cancel", color = ComicColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    isError: Boolean,
    supportingText: String?
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let { msg ->
            { Text(msg, color = ComicColors.Danger) }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password",
                    tint = ComicColors.TextSecondary
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ComicColors.Primary,
            unfocusedBorderColor = ComicColors.Border,
            focusedLabelColor = ComicColors.Primary,
            unfocusedLabelColor = ComicColors.TextSecondary,
            focusedTextColor = ComicColors.TextPrimary,
            unfocusedTextColor = ComicColors.TextPrimary,
            cursorColor = ComicColors.Primary
        )
    )
}
