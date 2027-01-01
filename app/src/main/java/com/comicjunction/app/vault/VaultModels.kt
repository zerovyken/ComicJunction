package com.comicjunction.app.vault

import androidx.compose.runtime.Immutable
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.data.ManhwaEntity
import com.comicjunction.app.data.ManhwaStatus

enum class TriggerAction(val key: String, val label: String) {
    LOGO_LONG_PRESS("logo_lp", "Long-press Logo"),
    LOGO_TAP("logo_tap", "Tap Logo"),
    SEARCH_TAP("search_tap", "Tap Search"),
    FILTER_ALL("f_all", "Filter: All"),
    FILTER_READING("f_read", "Filter: Reading"),
    FILTER_COMPLETED("f_comp", "Filter: Completed"),
    FILTER_ON_HOLD("f_hold", "Filter: On Hold");

    companion object {
        val DEFAULT_SEQUENCE: List<TriggerAction> = listOf(
            LOGO_LONG_PRESS,
            FILTER_COMPLETED,
            FILTER_READING
        )

        const val DEFAULT_TIME_LIMIT_SECONDS = 5
        const val MIN_STEPS = 3
        const val MAX_STEPS = 8
        const val MIN_TIME_SECONDS = 2
        const val MAX_TIME_SECONDS = 15

        fun fromKey(key: String): TriggerAction? = entries.firstOrNull { it.key == key }
    }
}

@Immutable
data class VaultConfig(
    val needsCustomSetup: Boolean = true,
    val sequenceHash: String,
    val sequenceSaltB64: String,
    val sequenceLength: Int = TriggerAction.DEFAULT_SEQUENCE.size,
    val timeLimitSeconds: Int = TriggerAction.DEFAULT_TIME_LIMIT_SECONDS,
    val autoLockOnBackground: Boolean = true,
    val panicFlipLock: Boolean = true,
    val secureScreenEnabled: Boolean = true,
    val disguiseNotifications: Boolean = true,
    val disableNotifications: Boolean = false,
    val mutedPromptIds: Set<Long> = emptySet(),
    val panelModeIds: Set<Long> = emptySet(),
    val learnedNextSelectors: Map<String, String> = emptyMap(),
    val learnedPrevSelectors: Map<String, String> = emptyMap(),
    val customAdBlockRules: List<UserAdBlockRule> = emptyList()
)

@Immutable
data class PrivateManhwaItem(
    val id: Long,
    val title: String,
    val coverFileName: String? = null,
    val targetUrl: String,
    val currentChapter: Int = 0,
    val status: String = ManhwaStatus.READING,
    val lastUpdated: Long = System.currentTimeMillis()
) {
    /**
     * Converts to a lightweight [ManhwaEntity] representation strictly in memory
     * so shared Compose dialogs work seamlessly without ever touching Room DB.
     */
    fun toUiEntity(): ManhwaEntity = ManhwaEntity(
        id = id,
        title = title,
        coverImagePath = coverFileName,
        targetUrl = targetUrl,
        currentChapter = currentChapter,
        status = status,
        lastUpdated = lastUpdated
    )
}

@Immutable
data class VaultSnapshot(
    val config: VaultConfig,
    val items: List<PrivateManhwaItem> = emptyList()
)
