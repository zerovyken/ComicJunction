package com.comicjunction.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import com.comicjunction.app.adblock.AdBlockRuleType
import com.comicjunction.app.adblock.UrlUtils
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.mangadex.MangaDexUrlParser
import com.comicjunction.app.overlay.OverlayPermissionDialog
import com.comicjunction.app.overlay.OverlayPermissionHelper
import com.comicjunction.app.ui.components.SetCoverDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun ReaderPanelActionDialog(
    panelAction: PendingCoverCapture?,
    allowedRootDomain: String?,
    onSetCover: (PendingCoverCapture) -> Unit,
    onAddAdBlockRule: (domain: String, type: AdBlockRuleType, value: String) -> UserAdBlockRule?,
    onRuleCreated: (UndoBlockState) -> Unit,
    onDismiss: () -> Unit
) {
    if (panelAction == null) return
    val pageDomain = UrlUtils.extractRootDomain(panelAction.refererUrl) ?: allowedRootDomain ?: ""
    val canBlock = pageDomain.isNotBlank() && !MangaDexUrlParser.isMangaDexSeriesUrl(panelAction.refererUrl)
    PanelLongPressSheet(
        hostLabel = pageDomain.ifBlank { "this site" },
        canBlock = canBlock,
        onSetCover = {
            onDismiss()
            onSetCover(panelAction)
        },
        onBlockPanel = {
            onDismiss()
            val rule = onAddAdBlockRule(pageDomain, AdBlockRuleType.URL, panelAction.imageSource)
            if (rule != null) {
                onRuleCreated(UndoBlockState(rule.id, "Panel hidden on $pageDomain"))
            }
        },
        onDismiss = onDismiss
    )
}

@Composable
internal fun ReaderCoverCaptureDialog(
    context: Context,
    scope: CoroutineScope,
    manhwaTitle: String,
    capture: PendingCoverCapture?,
    isSavingCover: Boolean,
    onSavingChange: (Boolean) -> Unit,
    onSaveCover: suspend (String, String?, String?, String?) -> Result<String>,
    onDismiss: () -> Unit
) {
    if (capture == null) return
    SetCoverDialog(
        manhwaTitle = manhwaTitle,
        imageSource = capture.imageSource,
        userAgent = capture.userAgent,
        cookies = capture.cookies,
        refererUrl = capture.refererUrl,
        isSaving = isSavingCover,
        onDismiss = { if (!isSavingCover) onDismiss() },
        onConfirm = {
            if (isSavingCover) return@SetCoverDialog
            onSavingChange(true)
            scope.launch {
                val result = onSaveCover(
                    capture.imageSource,
                    capture.userAgent,
                    capture.cookies,
                    capture.refererUrl
                )
                onSavingChange(false)
                onDismiss()
                result.onSuccess {
                    Toast.makeText(context, "Cover updated", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: "Could not save cover",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    )
}

@Composable
internal fun ReaderOverlayPermissionDialog(
    context: Context,
    visible: Boolean,
    onDismiss: () -> Unit
) {
    if (!visible) return
    OverlayPermissionDialog(
        onOpenSettings = {
            onDismiss()
            OverlayPermissionHelper.openOverlayPermissionSettings(context)
        },
        onDismiss = onDismiss
    )
}
