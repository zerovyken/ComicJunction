package com.comicjunction.app.panel

import com.comicjunction.app.adblock.AdBlocker
import org.json.JSONArray
import org.json.JSONObject

/**
 * Deep panel URL extraction JS & merging helpers split out of `PanelExtractor.kt`.
 *
 * Covers the exact blind spots missed by plain `document.querySelectorAll('img')`:
 * - Embedded `<script>` JSON/hydration payloads (`ts_reader.run(...)`, `__NEXT_DATA__`,
 *   `__NUXT__`, inline JS chapter image arrays)
 * - `<noscript>` fallback image tags
 * - Recursive **Shadow DOM** (`el.shadowRoot`) and **same-origin `<iframe>`** traversal
 * - CSS `background-image` / `data-bg` panels and `<picture><source srcset>`
 * - Deduplicated order-preserving merge across virtual-scroll unmounts & ReFetch passes
 */
object PanelScriptAndDomParser {

    /**
     * Nudges lazy loaders & `IntersectionObserver` listeners in a hidden WebView
     * by dispatching scroll/resize events across scrollable containers.
     */
    const val NUDGE_OBSERVERS_JS = """
        (function(){
          try {
            window.dispatchEvent(new Event('resize'));
            window.dispatchEvent(new Event('scroll'));
            document.dispatchEvent(new Event('scroll'));
            var imgs = document.querySelectorAll('img[loading="lazy"]');
            for (var i = 0; i < imgs.length; i++) {
              imgs[i].setAttribute('loading', 'eager');
            }
          } catch(e){}
        })();
    """

    /**
     * Deeply extracts image URLs from Shadow DOM, same-origin iframes, `<noscript>`,
     * `<picture><source>`, CSS background-image, AND `<script>` JSON/chapter arrays.
     * Returns a JSON array string of absolute image URLs.
     */
    const val DEEP_SUPPLEMENTAL_EXTRACT_JS = """
        (function() {
          var out = [];
          var seen = Object.create(null);
          var imgExtRe = /\.(jpe?g|png|webp|avif|bmp)(\?[^"'\\s<>]*)?$/i;
          var anyUrlRe = /https?:\/\/[^"'\\s<>)]+?\.(?:jpe?g|png|webp|avif|bmp)(?:\?[^"'\\s<>)]*)?/gi;
          var junkRe = /(favicon|apple-touch-icon|sprite|emoji|avatar|profile|logo|icon-|watermark|placeholder|loading\.|spinner|blank\.|spacer\.|gravatar|discord|patreon|ko-fi|doubleclick|googlesyndication)/i;
          var lazyAttrs = ['data-src', 'data-lazy-src', 'data-original', 'data-cfsrc', 'data-url', 'data-full-url', 'data-image', 'data-echo', 'data-src-webp', 'data-actualsrc', 'data-high-res', 'data-bg'];

          function add(raw) {
            if (!raw || typeof raw !== 'string') return;
            var s = raw.trim().replace(/\\\//g, '/').replace(/^\/\//, 'https://');
            if (s.indexOf('data:') === 0 || s.indexOf('blob:') === 0 || s.indexOf('javascript:') === 0) return;
            if (!/^https?:\/\//i.test(s)) {
              try { s = new URL(s, location.href).href; } catch(e) { return; }
            }
            if (junkRe.test(s)) return;
            if (!seen[s]) {
              seen[s] = true;
              out.push(s);
            }
          }

          function pickFromSrcset(ss) {
            if (!ss) return '';
            var parts = ss.split(',');
            var best = '';
            var bestW = -1;
            for (var i = 0; i < parts.length; i++) {
              var seg = parts[i].trim().split(/\s+/);
              if (!seg[0]) continue;
              var w = 0;
              if (seg[1]) {
                var m = seg[1].match(/(\d+)(w|x)/i);
                if (m) w = parseInt(m[1], 10);
              }
              if (w >= bestW) { bestW = w; best = seg[0]; }
            }
            return best;
          }

          function walkRoot(root, depth) {
            if (!root || depth > 5) return;
            try {
              var imgs = root.querySelectorAll('img');
              for (var i = 0; i < imgs.length; i++) {
                var img = imgs[i];
                var found = '';
                for (var a = 0; a < lazyAttrs.length; a++) {
                  var v = img.getAttribute(lazyAttrs[a]);
                  if (v && v.trim() && v.indexOf('data:') !== 0 && v.indexOf('blob:') !== 0) {
                    found = v.trim();
                    break;
                  }
                }
                if (!found) {
                  var cur = img.currentSrc || img.getAttribute('src') || '';
                  if (cur && cur.indexOf('data:') !== 0 && cur.indexOf('blob:') !== 0) found = cur;
                }
                if (!found) {
                  found = pickFromSrcset(img.getAttribute('srcset') || img.getAttribute('data-srcset') || '');
                }
                if (found) add(found);
              }

              var sources = root.querySelectorAll('picture source[srcset], picture source[data-srcset]');
              for (var si = 0; si < sources.length; si++) {
                var sv = pickFromSrcset(sources[si].getAttribute('data-srcset') || sources[si].getAttribute('srcset') || '');
                if (sv) add(sv);
              }

              var bgs = root.querySelectorAll('[style*="background-image"], [data-bg]');
              for (var bi = 0; bi < bgs.length; bi++) {
                var db = bgs[bi].getAttribute('data-bg');
                if (db) add(db);
                var st = bgs[bi].getAttribute('style') || '';
                var bm = st.match(/url\((['"]?)([^'")]+)\1\)/i);
                if (bm && bm[2]) add(bm[2]);
              }

              // <noscript> fallbacks
              var noscripts = root.querySelectorAll('noscript');
              for (var ni = 0; ni < noscripts.length; ni++) {
                var html = noscripts[ni].textContent || '';
                var matches = html.match(anyUrlRe);
                if (matches) {
                  for (var mi = 0; mi < matches.length; mi++) add(matches[mi]);
                }
              }

              // Walk Shadow DOM nodes
              var allEls = root.querySelectorAll('*');
              for (var ei = 0; ei < allEls.length; ei++) {
                var el = allEls[ei];
                if (el.shadowRoot) {
                  walkRoot(el.shadowRoot, depth + 1);
                }
              }

              // Walk same-origin iframes
              var frames = root.querySelectorAll('iframe');
              for (var fi = 0; fi < frames.length; fi++) {
                try {
                  var doc = frames[fi].contentDocument;
                  if (doc) walkRoot(doc, depth + 1);
                } catch(e){}
              }
            } catch(e){}
          }

          walkRoot(document, 0);

          // Parse <script> hydration & chapter JSON payloads (ts_reader, __NEXT_DATA__, __NUXT__, etc.)
          try {
            var scripts = document.querySelectorAll('script');
            for (var sc = 0; sc < scripts.length; sc++) {
              var stEl = scripts[sc];
              var txt = stEl.textContent || '';
              if (txt.length < 30 || txt.length > 800000) continue;
              var id = (stEl.id || '').toLowerCase();
              var interesting = id === '__next_data__' ||
                txt.indexOf('ts_reader') !== -1 ||
                txt.indexOf('chapter_images') !== -1 ||
                txt.indexOf('imageList') !== -1 ||
                txt.indexOf('pages') !== -1 ||
                txt.indexOf('__NUXT__') !== -1 ||
                txt.indexOf('sources') !== -1 ||
                txt.indexOf('images') !== -1;
              if (!interesting) continue;

              // Only harvest likely comic panel URLs from scripts (requires image ext)
              var foundUrls = txt.replace(/\\\//g, '/').match(anyUrlRe);
              if (!foundUrls || foundUrls.length < 3) continue;
              for (var u = 0; u < foundUrls.length; u++) {
                var cand = foundUrls[u];
                if (imgExtRe.test(cand)) add(cand);
              }
            }
          } catch(e){}

          return JSON.stringify(out);
        })();
    """

    /**
     * Parses the JSON array string returned by `evaluateJavascript(DEEP_SUPPLEMENTAL_EXTRACT_JS)`
     * and filters out blocked/junk URLs.
     */
    fun parseUrlArray(rawEvalResult: String?, adBlocker: AdBlocker): List<String> {
        if (rawEvalResult.isNullOrBlank() || rawEvalResult == "null") return emptyList()
        return runCatching {
            val unwrapped = unwrapJsString(rawEvalResult)
            val arr = JSONArray(unwrapped)
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val url = arr.optString(i).trim()
                if (PanelNetworkSniffer.isLikelyPanelImageUrl(url, adBlocker = adBlocker)) {
                    out.add(url)
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /**
     * Order-preserving merge across primary DOM URLs, deep supplemental URLs,
     * and `shouldInterceptRequest`-sniffed URLs.
     */
    fun mergeUniqueUrls(
        vararg sources: List<String>,
        ignore: Set<String> = emptySet()
    ): List<String> {
        val out = LinkedHashSet<String>()
        for (list in sources) {
            for (url in list) {
                if (url.isNotBlank() && url !in ignore) {
                    out.add(url)
                }
            }
        }
        return out.toList()
    }

    private fun unwrapJsString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return JSONObject("{\"v\":$trimmed}").getString("v")
        }
        return trimmed
    }
}
