package com.comicjunction.app.ui.screens

import android.webkit.JavascriptInterface
import java.util.concurrent.atomic.AtomicReference

internal const val JS_BRIDGE_NAME = "CJBridge"
internal const val NAV_TAP_COOLDOWN_MS = 550L
internal const val PENDING_NAV_EXPIRY_MS = 5_000L

internal data class WebViewErrorState(
    val code: Int,
    val description: String,
    val failingUrl: String,
    val isRendererGone: Boolean = false
)

internal data class PendingCoverCapture(
    val imageSource: String,
    val userAgent: String?,
    val cookies: String?,
    val refererUrl: String?
)

internal data class UndoBlockState(
    val ruleId: String,
    val label: String
)

internal enum class NavDirection {
    NEXT,
    PREV
}

internal data class PendingNavigation(
    val direction: NavDirection,
    val originUrlNormalized: String?,
    val timestampMs: Long
)

internal data class ManualNavPromptState(
    val newUrl: String,
    val capturedSelector: String?,
    val capturedLabel: String?
)

internal data class CapturedElement(
    val selector: String?,
    val label: String?,
    val timestampMs: Long
)

internal class ReaderJsBridge(
    private val lastCapturedRef: AtomicReference<CapturedElement?>
) {
    @JavascriptInterface
    fun onElementTouched(selector: String?, label: String?) {
        val cleanSel = selector?.trim()?.takeIf { it.isNotEmpty() }
        val cleanLbl = label?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanSel != null || cleanLbl != null) {
            lastCapturedRef.set(
                CapturedElement(
                    selector = cleanSel,
                    label = cleanLbl,
                    timestampMs = System.currentTimeMillis()
                )
            )
        }
    }
}
