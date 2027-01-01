package com.comicjunction.app.data

import android.content.Context

/**
 * Private internal SharedPreferences store for public-library series only:
 * - Learned per-domain CSS selectors for Next/Prev buttons
 * - Per-series "Don't ask again" flags for the manual page-change prompt
 *
 * Private Hub entries NEVER touch this store; they are kept inside the encrypted vault.
 */
class NavLearningStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getNextSelector(rootDomain: String?): String? {
        if (rootDomain.isNullOrBlank()) return null
        return prefs.getString("next_$rootDomain", null)?.takeIf { it.isNotBlank() }
    }

    fun getPrevSelector(rootDomain: String?): String? {
        if (rootDomain.isNullOrBlank()) return null
        return prefs.getString("prev_$rootDomain", null)?.takeIf { it.isNotBlank() }
    }

    fun saveSelector(rootDomain: String?, isNext: Boolean, selector: String?) {
        if (rootDomain.isNullOrBlank() || selector.isNullOrBlank()) return
        val key = if (isNext) "next_$rootDomain" else "prev_$rootDomain"
        prefs.edit().putString(key, selector.take(MAX_SELECTOR_LEN)).apply()
    }

    fun isPromptMuted(manhwaId: Long): Boolean {
        return prefs.getBoolean("mute_$manhwaId", false)
    }

    fun setPromptMuted(manhwaId: Long, muted: Boolean) {
        prefs.edit().putBoolean("mute_$manhwaId", muted).apply()
    }

    fun isPanelModeEnabled(manhwaId: Long): Boolean {
        return prefs.getBoolean("panel_mode_$manhwaId", false)
    }

    fun setPanelModeEnabled(manhwaId: Long, enabled: Boolean) {
        prefs.edit().putBoolean("panel_mode_$manhwaId", enabled).apply()
    }

    fun removeSeries(manhwaId: Long) {
        prefs.edit()
            .remove("mute_$manhwaId")
            .remove("panel_mode_$manhwaId")
            .apply()
    }

    fun exportSelectors(): Pair<Map<String, String>, Map<String, String>> {
        val next = mutableMapOf<String, String>()
        val prev = mutableMapOf<String, String>()
        prefs.all.forEach { (key, value) ->
            val str = value as? String ?: return@forEach
            if (str.isBlank()) return@forEach
            when {
                key.startsWith("next_") -> next[key.removePrefix("next_")] = str
                key.startsWith("prev_") -> prev[key.removePrefix("prev_")] = str
            }
        }
        return next to prev
    }

    fun importSelectors(
        next: Map<String, String>,
        prev: Map<String, String>,
        replace: Boolean
    ) {
        val editor = prefs.edit()
        if (replace) {
            prefs.all.keys
                .filter { it.startsWith("next_") || it.startsWith("prev_") }
                .forEach { editor.remove(it) }
        }
        next.forEach { (domain, selector) ->
            if (domain.isNotBlank() && selector.isNotBlank()) {
                editor.putString("next_$domain", selector.take(MAX_SELECTOR_LEN))
            }
        }
        prev.forEach { (domain, selector) ->
            if (domain.isNotBlank() && selector.isNotBlank()) {
                editor.putString("prev_$domain", selector.take(MAX_SELECTOR_LEN))
            }
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "comic_junction_nav_learn"
        private const val MAX_SELECTOR_LEN = 300
    }
}
