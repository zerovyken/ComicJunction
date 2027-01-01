package com.comicjunction.app.adblock

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AdBlockRuleType(val key: String, val label: String) {
    URL("url", "Image / URL"),
    HOST("host", "Domain"),
    CSS("css", "Element");

    companion object {
        fun fromKey(key: String?): AdBlockRuleType =
            entries.firstOrNull { it.key == key } ?: CSS
    }
}

@Immutable
data class UserAdBlockRule(
    val id: String = UUID.randomUUID().toString().replace("-", "").take(12),
    val domain: String,
    val type: AdBlockRuleType,
    val value: String,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("d", domain)
        put("t", type.key)
        put("v", value)
        put("e", enabled)
        put("ts", createdAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): UserAdBlockRule? {
            val d = obj.optString("d").trim().lowercase()
            val v = obj.optString("v").trim()
            if (d.isEmpty() || v.isEmpty()) return null
            return UserAdBlockRule(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString().replace("-", "").take(12) },
                domain = d,
                type = AdBlockRuleType.fromKey(obj.optString("t")),
                value = v,
                enabled = obj.optBoolean("e", true),
                createdAt = obj.optLong("ts", System.currentTimeMillis())
            )
        }
    }
}

/**
 * Stores user-blocked custom ad rules (Panel Mode image/URL hides)
 * for the **public library only**. Private Hub rules stay strictly inside the encrypted vault!
 */
class UserAdBlockRuleStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _rules = MutableStateFlow(loadRules())
    val rules: StateFlow<List<UserAdBlockRule>> = _rules.asStateFlow()

    private fun loadRules(): List<UserAdBlockRule> {
        val raw = prefs.getString(KEY_RULES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { UserAdBlockRule.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRules(list: List<UserAdBlockRule>) {
        val arr = JSONArray().apply { list.forEach { put(it.toJson()) } }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
        _rules.value = list
    }

    fun addRule(domain: String, type: AdBlockRuleType, value: String): UserAdBlockRule? {
        val cleanDomain = domain.trim().lowercase()
        val cleanVal = value.trim()
        if (cleanDomain.isEmpty() || cleanVal.isEmpty()) return null
        val existing = _rules.value.firstOrNull {
            it.domain == cleanDomain && it.type == type && it.value == cleanVal
        }
        if (existing != null) {
            if (!existing.enabled) setRuleEnabled(existing.id, true)
            return existing
        }
        val rule = UserAdBlockRule(domain = cleanDomain, type = type, value = cleanVal)
        saveRules(listOf(rule) + _rules.value)
        return rule
    }

    fun removeRule(id: String) {
        saveRules(_rules.value.filterNot { it.id == id })
    }

    fun setRuleEnabled(id: String, enabled: Boolean) {
        saveRules(_rules.value.map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    fun clearAll() {
        saveRules(emptyList())
    }

    fun exportJson(): String {
        val arr = JSONArray().apply { _rules.value.forEach { put(it.toJson()) } }
        return arr.toString()
    }

    fun importJson(raw: String, replace: Boolean) {
        val incoming = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { UserAdBlockRule.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
        if (replace) {
            saveRules(incoming)
        } else {
            val merged = LinkedHashMap<String, UserAdBlockRule>()
            _rules.value.forEach { merged["${it.domain}|${it.type.key}|${it.value}"] = it }
            incoming.forEach { merged["${it.domain}|${it.type.key}|${it.value}"] = it }
            saveRules(merged.values.toList())
        }
    }

    companion object {
        private const val PREFS_NAME = "comic_junction_user_adblock"
        private const val KEY_RULES = "rules_json"

        fun isUrlBlockedByRules(
            rules: List<UserAdBlockRule>,
            pageRootDomain: String?,
            targetUrl: String?
        ): Boolean {
            if (rules.isEmpty() || targetUrl.isNullOrBlank()) return false
            val targetHost = UrlUtils.extractHost(targetUrl)?.lowercase().orEmpty()
            val cleanPageDomain = pageRootDomain?.trim()?.lowercase().orEmpty()
            val cleanTarget = targetUrl.trim()
            return rules.any { rule ->
                if (!rule.enabled) return@any false
                val domainMatches = rule.domain == "*" ||
                    (cleanPageDomain.isNotEmpty() && (cleanPageDomain == rule.domain || cleanPageDomain.endsWith(".${rule.domain}")))
                if (!domainMatches) return@any false
                when (rule.type) {
                    AdBlockRuleType.URL -> cleanTarget == rule.value || cleanTarget.startsWith(rule.value.substringBefore('?'))
                    AdBlockRuleType.HOST -> targetHost == rule.value.lowercase() || targetHost.endsWith(".${rule.value.lowercase()}")
                    AdBlockRuleType.CSS -> false
                }
            }
        }

        fun cssSelectorsForDomain(
            rules: List<UserAdBlockRule>,
            pageRootDomain: String?
        ): List<String> {
            if (rules.isEmpty() || pageRootDomain.isNullOrBlank()) return emptyList()
            val cleanDomain = pageRootDomain.trim().lowercase()
            return rules.filter { rule ->
                rule.enabled && rule.type == AdBlockRuleType.CSS &&
                    (rule.domain == "*" || cleanDomain == rule.domain || cleanDomain.endsWith(".${rule.domain}"))
            }.map { it.value }
        }

        fun buildCustomCssJs(selectors: List<String>): String {
            if (selectors.isEmpty()) return ""
            val cssRule = selectors.joinToString(", ") +
                " { display: none !important; visibility: hidden !important; height: 0 !important; width: 0 !important; overflow: hidden !important; pointer-events: none !important; }"
            val quoted = JSONObject.quote(cssRule)
            return """
                (function() {
                  try {
                    var id = 'cj-user-cosmetic';
                    var s = document.getElementById(id);
                    if (!s) {
                      s = document.createElement('style');
                      s.id = id;
                      s.type = 'text/css';
                      (document.head || document.documentElement).appendChild(s);
                    }
                    s.textContent = $quoted;
                  } catch (e) {}
                })();
            """.trimIndent()
        }

        val CHECK_CLOUDFLARE_JS: String = """
            (function() {
              try {
                var t = (document.title || '').toLowerCase();
                var cf = (t.indexOf('just a moment') !== -1 ||
                          t.indexOf('attention required') !== -1 ||
                          !!document.querySelector('#challenge-running, #cf-challenge-running, .cf-turnstile, iframe[src*="challenges.cloudflare.com"]'));
                return cf ? '1' : '0';
              } catch (e) { return '0'; }
            })();
        """.trimIndent()
    }
}
