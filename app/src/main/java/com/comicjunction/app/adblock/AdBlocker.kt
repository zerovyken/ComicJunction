package com.comicjunction.app.adblock

import android.content.Context
import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight, offline-first domain and redirect blocker backed by an in-memory HashSet
 * loaded asynchronously from `assets/adblock_domains.txt` to avoid blocking app startup.
 */
class AdBlocker(private val context: Context) {

    @Volatile
    private var blockedDomains: HashSet<String> = HashSet()

    private val loaded = AtomicBoolean(false)

    val domainCount: Int
        get() = blockedDomains.size

    val isLoaded: Boolean
        get() = loaded.get()

    /**
     * Loads `assets/adblock_domains.txt` on a background IO thread and atomically publishes
     * the immutable snapshot for lock-free reads from WebView threads.
     */
    suspend fun preloadAsync() = withContext(Dispatchers.IO) {
        if (loaded.get()) return@withContext
        val set = loadDomains(context)
        blockedDomains = set
        loaded.set(true)
    }

    private fun loadDomains(context: Context): HashSet<String> {
        val set = HashSet<String>(512)
        runCatching {
            context.assets.open(BLOCKLIST_ASSET).bufferedReader().useLines { lines ->
                lines.forEach { rawLine ->
                    val cleaned = rawLine.substringBefore('#').trim().lowercase(Locale.ROOT)
                    if (cleaned.isNotEmpty()) {
                        set.add(cleaned)
                    }
                }
            }
        }
        return set
    }

    /**
     * Lock-free O(labels) check whether [host] or any parent domain is blocked.
     */
    fun isBlockedHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val domains = blockedDomains
        if (domains.isEmpty()) return false

        var candidate = host.lowercase(Locale.ROOT).trimEnd('.')
        while (candidate.isNotEmpty()) {
            if (domains.contains(candidate)) {
                return true
            }
            val dotIndex = candidate.indexOf('.')
            if (dotIndex == -1 || dotIndex >= candidate.lastIndex) break
            candidate = candidate.substring(dotIndex + 1)
        }
        return false
    }

    fun isBlockedUrl(url: String?): Boolean {
        val host = UrlUtils.extractHost(url) ?: return false
        return isBlockedHost(host)
    }

    /**
     * Strictly blocks `intent://`, `market://`, `play.google.com`, known ad/pop-under domains,
     * and cross-domain redirects away from the reader's target root domain.
     */
    fun shouldBlockNavigation(
        url: String?,
        allowedRootDomain: String?
    ): Boolean {
        if (url.isNullOrBlank()) return true
        val lower = url.trim().lowercase(Locale.ROOT)

        if (
            lower.startsWith("intent://") ||
            lower.startsWith("market://") ||
            lower.startsWith("tel:") ||
            lower.startsWith("sms:") ||
            lower.startsWith("mailto:")
        ) {
            return true
        }

        val host = UrlUtils.extractHost(url)
        if (host != null && (host == "play.google.com" || host.endsWith(".play.google.com"))) {
            return true
        }

        if (!UrlUtils.isHttpOrHttps(url)) {
            return true
        }

        if (isBlockedHost(host)) {
            return true
        }

        if (!allowedRootDomain.isNullOrBlank() && !UrlUtils.isSameSite(url, allowedRootDomain)) {
            return true
        }

        return false
    }

    fun createEmptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(EMPTY_BYTES)
        )
    }

    companion object {
        private const val BLOCKLIST_ASSET = "adblock_domains.txt"
        private val EMPTY_BYTES = ByteArray(0)

        /**
         * Cosmetic CSS injection to collapse leftover ad frames and popups after page load.
         */
        val COSMETIC_FILTER_JS: String = """
            (function() {
                try {
                    var styleId = 'cj-adblock-cosmetic';
                    var existing = document.getElementById(styleId);
                    if (!existing) {
                        var style = document.createElement('style');
                        style.id = styleId;
                        style.type = 'text/css';
                        style.appendChild(document.createTextNode(
                            'ins.adsbygoogle, [id*="ad-"], [class*="adsbox"], .ad-banner, [id*="popup"], iframe[src*="ads"] { display: none !important; visibility: hidden !important; height: 0 !important; width: 0 !important; overflow: hidden !important; pointer-events: none !important; }'
                        ));
                        (document.head || document.documentElement).appendChild(style);
                    }
                } catch (e) {}
            })();
        """.trimIndent()

        data class LearnedButton(
            val selector: String? = null,
            val label: String? = null
        )

        fun packLearnedButton(selector: String?, label: String?): String? {
            val s = selector?.trim().orEmpty()
            val l = label?.trim().orEmpty()
            if (s.isEmpty() && l.isEmpty()) return null
            return org.json.JSONObject().apply {
                if (s.isNotEmpty()) put("s", s.take(260))
                if (l.isNotEmpty()) put("l", l.take(60))
            }.toString()
        }

        fun unpackLearnedButton(raw: String?): LearnedButton {
            if (raw.isNullOrBlank()) return LearnedButton()
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) {
                return runCatching {
                    val obj = org.json.JSONObject(trimmed)
                    LearnedButton(
                        selector = obj.optString("s").takeIf { it.isNotBlank() },
                        label = obj.optString("l").takeIf { it.isNotBlank() }
                    )
                }.getOrDefault(LearnedButton(selector = trimmed))
            }
            return LearnedButton(selector = trimmed)
        }

        /**
         * Passive capture-phase listener reporting the clicked element's CSS selector and
         * label straight into Kotlin via `window.CJBridge.onElementTouched(selector, label)`.
         * Calling native code on `pointerdown` + `click` guarantees the button is captured
         * BEFORE full-page reloads wipe JS `window` state!
         */
        val CLICK_CAPTURE_JS: String = """
            (function() {
                try {
                    if (window.__cjClickHookV2) return;
                    window.__cjClickHookV2 = true;
                    function cssEscape(str) {
                        return (window.CSS && CSS.escape) ? CSS.escape(str) : str.replace(/[^a-zA-Z0-9_-]/g, '\\$&');
                    }
                    function isUsefulClass(c) {
                        if (!c || c.length < 2 || c.length > 36) return false;
                        // Skip likely hashed/random Tailwind or CSS-in-JS utility tokens if possible
                        if (/^(css|sc|emotion|jsx)-[a-z0-9]{5,}$/i.test(c)) return false;
                        if (/^(flex|grid|block|inline|text-|bg-|p-|px-|py-|m-|mx-|my-|w-|h-|gap-|rounded|border|items-|justify-)/i.test(c)) return false;
                        return true;
                    }
                    function buildSelector(el) {
                        if (!el || el.nodeType !== 1) return '';
                        if (el.id && !/^\d/.test(el.id) && el.id.length < 48) {
                            return '#' + cssEscape(el.id);
                        }
                        var rel = el.getAttribute && el.getAttribute('rel');
                        if (rel === 'next' || rel === 'prev') {
                            return el.tagName.toLowerCase() + '[rel="' + rel + '"]';
                        }
                        var aria = el.getAttribute && el.getAttribute('aria-label');
                        if (aria && aria.length > 0 && aria.length <= 32) {
                            return el.tagName.toLowerCase() + '[aria-label="' + aria.replace(/"/g, '\\"') + '"]';
                        }
                        var parts = [];
                        var cur = el;
                        var depth = 0;
                        while (cur && cur.nodeType === 1 && cur !== document.body && cur !== document.documentElement && depth < 5) {
                            var tag = cur.tagName.toLowerCase();
                            if (cur.id && !/^\d/.test(cur.id) && cur.id.length < 48) {
                                parts.unshift('#' + cssEscape(cur.id));
                                break;
                            }
                            var rawCls = (typeof cur.className === 'string') ? cur.className.trim().split(/\s+/) : [];
                            var cls = rawCls.filter(isUsefulClass);
                            var seg = tag;
                            if (cls.length > 0) {
                                seg += '.' + cls.slice(0, 2).map(cssEscape).join('.');
                            }
                            if (cur.parentElement) {
                                var siblings = Array.prototype.filter.call(cur.parentElement.children, function(s) { return s.tagName === cur.tagName; });
                                if (siblings.length > 1) {
                                    seg += ':nth-of-type(' + (siblings.indexOf(cur) + 1) + ')';
                                }
                            }
                            parts.unshift(seg);
                            cur = cur.parentElement;
                            depth++;
                        }
                        return parts.join(' > ');
                    }
                    function getLabel(el) {
                        if (!el) return '';
                        var aria = (el.getAttribute && el.getAttribute('aria-label')) || '';
                        if (aria.trim()) return aria.trim().slice(0, 48);
                        var title = (el.getAttribute && el.getAttribute('title')) || '';
                        if (title.trim()) return title.trim().slice(0, 48);
                        var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
                        if (txt && txt.length <= 40) return txt;
                        return '';
                    }
                    function findInteractive(start) {
                        var cur = start;
                        var hops = 0;
                        while (cur && cur !== document.body && cur !== document.documentElement && hops < 6) {
                            var tag = (cur.tagName || '').toLowerCase();
                            if (tag === 'a' || tag === 'button') return cur;
                            if (cur.getAttribute && (cur.getAttribute('role') === 'button' || cur.getAttribute('onclick') || cur.getAttribute('data-href') || cur.getAttribute('data-url'))) return cur;
                            var st = window.getComputedStyle ? window.getComputedStyle(cur) : null;
                            if (st && st.cursor === 'pointer' && (tag === 'div' || tag === 'span' || tag === 'li')) {
                                // Only pick compact pointer containers, not entire page wrappers
                                var rect = cur.getBoundingClientRect ? cur.getBoundingClientRect() : null;
                                if (rect && rect.height > 0 && rect.height < 140 && rect.width < 320) return cur;
                            }
                            cur = cur.parentElement;
                            hops++;
                        }
                        return null;
                    }
                    function report(e) {
                        try {
                            if (!window.CJBridge || !window.CJBridge.onElementTouched) return;
                            var el = findInteractive(e.target);
                            if (!el) return;
                            var sel = buildSelector(el);
                            var lbl = getLabel(el);
                            if (sel || lbl) {
                                window.CJBridge.onElementTouched(sel || '', lbl || '');
                            }
                        } catch (err) {}
                    }
                    document.addEventListener('pointerdown', report, true);
                    document.addEventListener('click', report, true);
                } catch (e) {}
            })();
        """.trimIndent()

        /**
         * Priority:
         * 1. Learned CSS selector for this site
         * 2. Learned visible label / aria-label / title match for this site
         * 3. Standard ArrowLeft / ArrowRight key events on document & window
         * 4. Heuristic DOM Next / Prev button/link fallback after ~120ms if URL didn't change
         */
        fun buildArrowKeyJs(
            direction: ArrowDirection,
            learnedPacked: String? = null
        ): String {
            val key = direction.keyName
            val keyCode = direction.keyCode
            val isNext = direction == ArrowDirection.RIGHT
            val relValue = if (isNext) "next" else "prev"
            val learned = unpackLearnedButton(learnedPacked)
            val quotedSelector = if (!learned.selector.isNullOrBlank()) {
                org.json.JSONObject.quote(learned.selector)
            } else {
                "null"
            }
            val quotedLabel = if (!learned.label.isNullOrBlank()) {
                org.json.JSONObject.quote(learned.label.lowercase(Locale.ROOT))
            } else {
                "null"
            }
            val selectors = if (isNext) {
                """['#btnGoNext','a[rel="next"]','button[rel="next"]','.ch-next-btn','.next_page','.btn-next','a.next','button.next','[class*="next-chap"]','[class*="next_chap"]','[class*="next-btn"]','[class*="btn_next"]','[aria-label*="next" i]','[title*="next" i]']"""
            } else {
                """['#btnGoPrev','a[rel="prev"]','button[rel="prev"]','.ch-prev-btn','.prev_page','.btn-prev','a.prev','button.prev','[class*="prev-chap"]','[class*="prev_chap"]','[class*="prev-btn"]','[class*="btn_prev"]','[aria-label*="prev" i]','[title*="prev" i]']"""
            }
            val textRegex = if (isNext) {
                """/^(next|next\s+ch(apter)?|next\s+ep(isode)?|ch(apter)?\s*next|›|»|>)$/i"""
            } else {
                """/^(prev|previous|prev(ious)?\s+ch(apter)?|prev(ious)?\s+ep(isode)?|‹|«|<)$/i"""
            }
            return """
                (function() {
                    try {
                        function isClickable(el) {
                            if (!el) return false;
                            if (el.disabled === true) return false;
                            if (el.hasAttribute && (el.hasAttribute('disabled') || el.getAttribute('aria-disabled') === 'true')) return false;
                            if (el.classList && (el.classList.contains('disabled') || el.classList.contains('is-disabled') || el.classList.contains('btn-disabled'))) return false;
                            var cls = (typeof el.className === 'string') ? el.className.toLowerCase() : '';
                            if (/(^|\s|-|_)comments?($|\s|-|_)/i.test(cls)) return false;
                            var style = window.getComputedStyle(el);
                            if (style.display === 'none' || style.visibility === 'hidden' || style.pointerEvents === 'none') return false;
                            return true;
                        }

                        // 1. Exact learned CSS selector
                        var learnedSel = $quotedSelector;
                        if (learnedSel) {
                            try {
                                var learnedEl = document.querySelector(learnedSel);
                                if (isClickable(learnedEl)) {
                                    learnedEl.click();
                                    return;
                                }
                            } catch (le) {}
                        }

                        // 2. Learned visible label / aria-label / title match
                        var learnedLbl = $quotedLabel;
                        if (learnedLbl) {
                            try {
                                var all = document.querySelectorAll('a, button, [role="button"], [onclick], div, span');
                                for (var m = 0; m < all.length; m++) {
                                    var node = all[m];
                                    if (!isClickable(node)) continue;
                                    var aria = ((node.getAttribute && node.getAttribute('aria-label')) || '').trim().toLowerCase();
                                    var ttl = ((node.getAttribute && node.getAttribute('title')) || '').trim().toLowerCase();
                                    var txt = (node.innerText || node.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
                                    if (aria === learnedLbl || ttl === learnedLbl || txt === learnedLbl) {
                                        var rect = node.getBoundingClientRect();
                                        if (rect.height > 0 && rect.height < 160 && rect.width < 360) {
                                            node.click();
                                            return;
                                        }
                                    }
                                }
                            } catch (lb) {}
                        }

                        // 3. Arrow key events
                        var startUrl = window.location.href;
                        var opts = {
                            key: '$key',
                            code: '$key',
                            keyCode: $keyCode,
                            which: $keyCode,
                            bubbles: true,
                            cancelable: true
                        };
                        ['keydown', 'keyup'].forEach(function(type) {
                            var docEvent = new KeyboardEvent(type, opts);
                            var winEvent = new KeyboardEvent(type, opts);
                            try {
                                Object.defineProperty(docEvent, 'keyCode', { get: function() { return $keyCode; } });
                                Object.defineProperty(docEvent, 'which', { get: function() { return $keyCode; } });
                                Object.defineProperty(winEvent, 'keyCode', { get: function() { return $keyCode; } });
                                Object.defineProperty(winEvent, 'which', { get: function() { return $keyCode; } });
                            } catch (e) {}
                            document.dispatchEvent(docEvent);
                            window.dispatchEvent(winEvent);
                        });

                        // 4. Heuristic DOM button/link scan fallback
                        setTimeout(function() {
                            try {
                                if (window.location.href !== startUrl) return;
                                var selectors = $selectors;
                                for (var i = 0; i < selectors.length; i++) {
                                    var matches = document.querySelectorAll(selectors[i]);
                                    for (var j = 0; j < matches.length; j++) {
                                        var candidate = matches[j];
                                        if (isClickable(candidate)) {
                                            if (candidate.tagName === 'A' && candidate.getAttribute('href') === '#') continue;
                                            candidate.click();
                                            return;
                                        }
                                    }
                                }
                                var rx = $textRegex;
                                var nodes = document.querySelectorAll('a, button');
                                for (var k = 0; k < nodes.length; k++) {
                                    var el = nodes[k];
                                    if (!isClickable(el)) continue;
                                    var label = (el.innerText || el.textContent || '').trim();
                                    if (label.length > 0 && label.length <= 24 && rx.test(label)) {
                                        el.click();
                                        return;
                                    }
                                    var rel = (el.getAttribute('rel') || '').toLowerCase();
                                    if (rel === '$relValue') {
                                        el.click();
                                        return;
                                    }
                                }
                            } catch (err) {}
                        }, 120);
                    } catch (e) {}
                })();
            """.trimIndent()
        }
    }

    enum class ArrowDirection(val keyName: String, val keyCode: Int) {
        LEFT("ArrowLeft", 37),
        RIGHT("ArrowRight", 39)
    }
}
