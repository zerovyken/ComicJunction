package com.comicjunction.app.ui.viewmodel

import com.comicjunction.app.adblock.AdBlockRuleType
import com.comicjunction.app.adblock.UserAdBlockRule
import com.comicjunction.app.adblock.UserAdBlockRuleStore
import com.comicjunction.app.data.NavLearningStore
import com.comicjunction.app.ui.MainViewModel
import com.comicjunction.app.vault.VaultConfig
import com.comicjunction.app.vault.VaultSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class AdBlockNavController(
    private val userAdBlockRulesStore: UserAdBlockRuleStore,
    private val navLearning: NavLearningStore,
    private val isVaultUnlocked: StateFlow<Boolean>,
    private val vaultSnapshot: StateFlow<VaultSnapshot?>,
    private val isBlockedItemsOpen: MutableStateFlow<Boolean>,
    private val isPrivateBlockedItemsOpen: MutableStateFlow<Boolean>,
    private val updateVaultConfig: ((VaultConfig) -> VaultConfig) -> Unit
) {
    fun openBlockedItems() {
        isBlockedItemsOpen.value = true
    }

    fun closeBlockedItems() {
        isBlockedItemsOpen.value = false
    }

    fun openPrivateBlockedItems() {
        if (isVaultUnlocked.value) isPrivateBlockedItemsOpen.value = true
    }

    fun closePrivateBlockedItems() {
        isPrivateBlockedItemsOpen.value = false
    }

    fun getCustomAdBlockRules(isPrivate: Boolean): List<UserAdBlockRule> {
        return if (isPrivate) {
            vaultSnapshot.value?.config?.customAdBlockRules.orEmpty()
        } else {
            userAdBlockRulesStore.rules.value
        }
    }

    fun addUserAdBlockRule(
        isPrivate: Boolean,
        domain: String,
        type: AdBlockRuleType,
        value: String
    ): UserAdBlockRule? {
        val cleanDomain = domain.trim().lowercase()
        val cleanValue = value.trim()
        if (cleanDomain.isEmpty() || cleanValue.isEmpty()) return null
        return if (isPrivate) {
            val existing = vaultSnapshot.value?.config?.customAdBlockRules.orEmpty()
                .firstOrNull { it.domain == cleanDomain && it.type == type && it.value == cleanValue }
            if (existing != null) {
                if (!existing.enabled) toggleUserAdBlockRule(true, existing.id, true)
                existing
            } else {
                val created = UserAdBlockRule(domain = cleanDomain, type = type, value = cleanValue)
                updateVaultConfig { cfg ->
                    cfg.copy(customAdBlockRules = listOf(created) + cfg.customAdBlockRules)
                }
                created
            }
        } else {
            userAdBlockRulesStore.addRule(cleanDomain, type, cleanValue)
        }
    }

    fun toggleUserAdBlockRule(isPrivate: Boolean, ruleId: String, enabled: Boolean) {
        if (isPrivate) {
            updateVaultConfig { cfg ->
                cfg.copy(
                    customAdBlockRules = cfg.customAdBlockRules.map {
                        if (it.id == ruleId) it.copy(enabled = enabled) else it
                    }
                )
            }
        } else {
            userAdBlockRulesStore.setRuleEnabled(ruleId, enabled)
        }
    }

    fun removeUserAdBlockRule(isPrivate: Boolean, ruleId: String) {
        if (isPrivate) {
            updateVaultConfig { cfg ->
                cfg.copy(customAdBlockRules = cfg.customAdBlockRules.filterNot { it.id == ruleId })
            }
        } else {
            userAdBlockRulesStore.removeRule(ruleId)
        }
    }

    fun clearUserAdBlockRules(isPrivate: Boolean) {
        if (isPrivate) {
            updateVaultConfig { cfg -> cfg.copy(customAdBlockRules = emptyList()) }
        } else {
            userAdBlockRulesStore.clearAll()
        }
    }

    fun getLearnedSelector(isPrivate: Boolean, rootDomain: String?, isNext: Boolean): String? {
        if (rootDomain.isNullOrBlank()) return null
        return if (isPrivate) {
            val cfg = vaultSnapshot.value?.config ?: return null
            if (isNext) cfg.learnedNextSelectors[rootDomain] else cfg.learnedPrevSelectors[rootDomain]
        } else {
            if (isNext) navLearning.getNextSelector(rootDomain) else navLearning.getPrevSelector(rootDomain)
        }
    }

    fun saveLearnedSelector(isPrivate: Boolean, rootDomain: String?, isNext: Boolean, selector: String?) {
        if (rootDomain.isNullOrBlank() || selector.isNullOrBlank()) return
        if (isPrivate) {
            updateVaultConfig { cfg ->
                if (isNext) {
                    cfg.copy(learnedNextSelectors = cfg.learnedNextSelectors + (rootDomain to selector.take(300)))
                } else {
                    cfg.copy(learnedPrevSelectors = cfg.learnedPrevSelectors + (rootDomain to selector.take(300)))
                }
            }
        } else {
            navLearning.saveSelector(rootDomain, isNext, selector)
        }
    }

    fun isNavPromptMuted(manhwaId: Long, isPrivate: Boolean): Boolean {
        return if (isPrivate) {
            vaultSnapshot.value?.config?.mutedPromptIds?.contains(manhwaId) == true
        } else {
            navLearning.isPromptMuted(manhwaId)
        }
    }

    fun setNavPromptMuted(manhwaId: Long, isPrivate: Boolean, muted: Boolean) {
        if (isPrivate) {
            updateVaultConfig { cfg ->
                val updated = if (muted) cfg.mutedPromptIds + manhwaId else cfg.mutedPromptIds - manhwaId
                cfg.copy(mutedPromptIds = updated)
            }
        } else {
            navLearning.setPromptMuted(manhwaId, muted)
        }
    }

    fun isSeriesPanelModeEnabled(manhwaId: Long, isPrivate: Boolean): Boolean {
        return if (isPrivate) {
            vaultSnapshot.value?.config?.panelModeIds?.contains(manhwaId) == true
        } else {
            navLearning.isPanelModeEnabled(manhwaId)
        }
    }

    fun setSeriesPanelModeEnabled(manhwaId: Long, isPrivate: Boolean, enabled: Boolean) {
        if (manhwaId == MainViewModel.DRAFT_READER_ID) return
        if (isPrivate) {
            updateVaultConfig { cfg ->
                val updated = if (enabled) cfg.panelModeIds + manhwaId else cfg.panelModeIds - manhwaId
                cfg.copy(panelModeIds = updated)
            }
        } else {
            navLearning.setPanelModeEnabled(manhwaId, enabled)
        }
    }
}
