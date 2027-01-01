package com.comicjunction.app.download

import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import org.json.JSONObject

/**
 * JavaScript extraction helpers for Option 1 (Instant URL Scan + silent lazy-attr promotion)
 * and Option 2 (Progressive async hidden-WebView step-scroll + Next URL resolution).
 */
object ChapterImageExtractor {

    /**
     * Silently promotes lazy-loaded attributes (`data-src`, `data-lazy-src`, etc.) to `src`
     * and switches `loading="lazy"` to `"eager"` WITHOUT scrolling the visible viewport.
     */
    val PROMOTE_LAZY_ATTRS_JS: String = """
        (function() {
          try {
            var imgs = document.querySelectorAll('img');
            var attrs = ['data-src', 'data-lazy-src', 'data-original', 'data-cfsrc', 'data-url', 'data-full-url', 'data-image', 'data-echo', 'data-src-webp', 'data-actualsrc', 'data-high-res'];
            for (var i = 0; i < imgs.length; i++) {
              var img = imgs[i];
              if (img.getAttribute('loading') === 'lazy') img.setAttribute('loading', 'eager');
              var cur = img.getAttribute('src') || '';
              if (!cur || cur.indexOf('data:') === 0 || cur.indexOf('blank') !== -1 || cur.indexOf('placeholder') !== -1) {
                for (var a = 0; a < attrs.length; a++) {
                  var v = img.getAttribute(attrs[a]);
                  if (v && v.trim().length > 8 && v.trim().indexOf('data:') !== 0) {
                    img.setAttribute('src', v.trim());
                    break;
                  }
                }
              }
            }
          } catch (e) {}
          return 'ok';
        })();
    """.trimIndent()

    /**
     * Moves the hidden WebView scroll position to [targetY] (or bottom when [targetY] < 0)
     * and returns JSON `{ "y": number, "vh": number, "sh": number }`.
     */
    fun buildScrollStepJs(targetY: Int): String = """
        (function() {
          try {
            var sh = Math.max(
              document.body ? document.body.scrollHeight : 0,
              document.documentElement ? document.documentElement.scrollHeight : 0
            );
            var vh = window.innerHeight || 915;
            var dest = $targetY < 0 ? Math.max(0, sh - vh) : Math.min(Math.max(0, sh - vh), $targetY);
            window.scrollTo(0, dest);
            // Also nudge nested scrollable reader containers if the page uses internal overflow scroll
            var scrollables = document.querySelectorAll('[class*="reader"], [id*="reader"], main');
            for (var i = 0; i < scrollables.length; i++) {
              var el = scrollables[i];
              if (el.scrollHeight > el.clientHeight + 200) {
                var elDest = $targetY < 0 ? el.scrollHeight : Math.min(el.scrollHeight, $targetY);
                el.scrollTop = elDest;
              }
            }
            // Dispatch scroll event so JS lazy-loaders react immediately even in hidden WebView
            try { window.dispatchEvent(new Event('scroll')); } catch (e) {}
            var newSh = Math.max(
              document.body ? document.body.scrollHeight : 0,
              document.documentElement ? document.documentElement.scrollHeight : 0
            );
            return JSON.stringify({ y: dest, vh: vh, sh: newSh });
          } catch (e) {
            return JSON.stringify({ y: 0, vh: 915, sh: 0 });
          }
        })();
    """.trimIndent()

    /**
     * Builds a JS snippet returning JSON:
     * `{ "cf": boolean, "urls": string[], "next": string|null }`
     */
    fun buildExtractJs(learnedNextPacked: String?, learnedPrevPacked: String? = null): String {
        val escapedLearned = learnedNextPacked
            ?.replace("\\", "\\\\")
            ?.replace("'", "\\'")
            ?: ""
        val escapedLearnedPrev = learnedPrevPacked
            ?.replace("\\", "\\\\")
            ?.replace("'", "\\'")
            ?: ""

        return """
            (function() {
              try {
                var title = (document.title || '').toLowerCase();
                var cf = (title.indexOf('just a moment') !== -1 ||
                          title.indexOf('attention required') !== -1 ||
                          !!document.querySelector('#challenge-running, #cf-challenge-running, .cf-turnstile, iframe[src*="challenges.cloudflare.com"]'));
                if (cf) {
                  return JSON.stringify({ cf: true, urls: [], next: null });
                }

                var attrs = ['data-src', 'data-lazy-src', 'data-original', 'data-cfsrc', 'data-url', 'data-full-url', 'data-image', 'data-echo', 'data-src-webp', 'data-actualsrc', 'data-high-res'];
                var seen = {};
                var urls = [];
                var imgs = document.querySelectorAll('img');
                // Specific tokens only — never bare "ads" which falsely matches "/uploads/", "downloads", "reads"
                var badClsWords = ['logo', 'avatar', 'icon', 'emoji', 'badge', 'banner', 'loading', 'spinner', 'placeholder', 'pixel', 'tracker', 'discord', 'patreon', 'kofi', 'ko-fi', 'paypal', 'favicon', 'adsbox', 'adsbygoogle', 'ad-banner', 'ad_banner', 'adserver', 'profile-pic', 'thumb-small'];
                var badUrlWords = ['/ads/', '/adserver/', '/banner/', 'doubleclick', 'googlesyndication', 'ad-banner', 'ad_banner', 'logo.', 'avatar', 'favicon', 'emoji', 'discord', 'patreon', 'ko-fi', 'kofi', 'spinner', 'loading.gif', 'loader.gif', 'blank.gif', 'placeholder'];

                function absUrl(raw) {
                  if (!raw) return '';
                  raw = ('' + raw).trim();
                  if (!raw || raw.indexOf('data:') === 0 || raw.indexOf('blob:') === 0 || raw.indexOf('javascript:') === 0) return '';
                  if (raw.indexOf('//') === 0) return window.location.protocol + raw;
                  try { return new URL(raw, window.location.href).href; } catch (e) { return ''; }
                }

                function isBadUrl(lowUrl) {
                  if (lowUrl.indexOf('.svg') !== -1 || lowUrl.indexOf('.ico') !== -1) return true;
                  for (var b = 0; b < badUrlWords.length; b++) {
                    if (lowUrl.indexOf(badUrlWords[b]) !== -1) return true;
                  }
                  return false;
                }

                function isCandidateImg(img) {
                  var nw = img.naturalWidth || 0;
                  var nh = img.naturalHeight || 0;
                  var rw = img.width || 0;
                  var rh = img.height || 0;
                  if (nw > 0 && nh > 0 && (nw < 240 || nh < 120)) return false;
                  if (nw === 0 && rw > 0 && rh > 0 && (rw < 180 || rh < 80)) return false;
                  var cls = ((img.className || '') + ' ' + (img.id || '') + ' ' + (img.getAttribute('alt') || '')).toLowerCase();
                  for (var b = 0; b < badClsWords.length; b++) {
                    if (cls.indexOf(badClsWords[b]) !== -1 && (nw === 0 || nw < 450)) return false;
                  }
                  return true;
                }

                function isPlaceholderSrc(u) {
                  if (!u) return true;
                  var low = ('' + u).trim().toLowerCase();
                  return (!low || low.indexOf('data:') === 0 || low.indexOf('blob:') === 0 ||
                    low.indexOf('blank.') !== -1 || low.indexOf('placeholder') !== -1 ||
                    low.indexOf('loading.') !== -1 || low.indexOf('loader.') !== -1 ||
                    low.indexOf('transparent.') !== -1 || low.indexOf('1x1.') !== -1);
                }

                function extractRawUrl(img) {
                  var cur = (img.currentSrc || img.getAttribute('src') || '').trim();
                  var curOk = cur && !isPlaceholderSrc(cur) && cur.length > 8;
                  var lazyVal = '';
                  for (var a = 0; a < attrs.length; a++) {
                    var cand = img.getAttribute(attrs[a]);
                    if (cand && cand.trim().length > 8 && !isPlaceholderSrc(cand)) {
                      lazyVal = cand.trim();
                      break;
                    }
                  }
                  // Prefer real populated currentSrc/src if image already decoded or lazy attr is empty
                  if (curOk && (img.complete && (img.naturalWidth || 0) >= 240)) return cur;
                  if (lazyVal) return lazyVal;
                  if (curOk) return cur;

                  var srcset = img.getAttribute('srcset') || img.getAttribute('data-srcset') || '';
                  if (!srcset && img.parentElement && img.parentElement.tagName === 'PICTURE') {
                    var srcs = img.parentElement.querySelectorAll('source[srcset], source[data-srcset]');
                    for (var si = 0; si < srcs.length; si++) {
                      var sCand = srcs[si].getAttribute('srcset') || srcs[si].getAttribute('data-srcset') || '';
                      if (sCand) { srcset = sCand; break; }
                    }
                  }
                  if (srcset) {
                    var parts = srcset.split(',');
                    var last = parts[parts.length - 1].trim().split(' ')[0];
                    if (last && !isPlaceholderSrc(last)) return last;
                  }
                  return '';
                }

                function pushUrl(raw, img) {
                  var u = absUrl(raw);
                  if (!u || (u.indexOf('http://') !== 0 && u.indexOf('https://') !== 0)) return;
                  var low = u.toLowerCase();
                  if (isBadUrl(low)) return;
                  if (img && !isCandidateImg(img)) return;
                  if (seen[u]) return;
                  seen[u] = true;
                  urls.push(u);
                }

                // Count total candidate images across the whole document first
                var totalCandidates = 0;
                for (var tIdx = 0; tIdx < imgs.length; tIdx++) {
                  if (extractRawUrl(imgs[tIdx]) && isCandidateImg(imgs[tIdx])) totalCandidates++;
                }

                // Narrow to a reader container ONLY if it holds most of the page's images (>= 60%)
                // so a small header/preview box with 3 images can never clip the rest of the chapter!
                var readerContainers = document.querySelectorAll('#readerarea, .reading-content, .chapter-content, #chapter-images, .vung-doc, .container-chapter-reader, [class*="reader-content"], [id*="readerarea"]');
                var bestContainerImgs = null;
                var bestCount = 0;
                for (var c = 0; c < readerContainers.length; c++) {
                  var found = readerContainers[c].querySelectorAll('img');
                  var validCount = 0;
                  for (var fi = 0; fi < found.length; fi++) {
                    if (extractRawUrl(found[fi]) && isCandidateImg(found[fi])) validCount++;
                  }
                  if (validCount > bestCount) {
                    bestCount = validCount;
                    bestContainerImgs = found;
                  }
                }
                var useContainer = (bestContainerImgs != null && bestCount >= 4 && (totalCandidates === 0 || bestCount >= totalCandidates * 0.6));
                var list = useContainer ? bestContainerImgs : imgs;

                for (var i = 0; i < list.length; i++) {
                  var picked = extractRawUrl(list[i]);
                  if (picked) pushUrl(picked, list[i]);
                }

                // Fallback: CSS background-image panels on reader containers
                if (urls.length < 3) {
                  var bgNodes = document.querySelectorAll('[style*="background-image"], [data-bg], .page-image, .chapter-img');
                  for (var bi = 0; bi < bgNodes.length; bi++) {
                    var node = bgNodes[bi];
                    var dataBg = node.getAttribute && node.getAttribute('data-bg');
                    if (dataBg && !isPlaceholderSrc(dataBg)) {
                      pushUrl(dataBg, null);
                      continue;
                    }
                    var st = window.getComputedStyle ? window.getComputedStyle(node) : null;
                    var bg = st && st.backgroundImage ? st.backgroundImage : '';
                    var mBg = bg.match(/url\(["']?([^"')]+)["']?\)/i);
                    if (mBg && mBg[1] && !isPlaceholderSrc(mBg[1])) {
                      var rect = node.getBoundingClientRect ? node.getBoundingClientRect() : null;
                      if (!rect || (rect.width >= 200 && rect.height >= 120)) {
                        pushUrl(mBg[1], null);
                      }
                    }
                  }
                }

                // Fallback: scan inline scripts for image URL arrays if DOM still has few images
                if (urls.length < 3) {
                  var scripts = document.querySelectorAll('script:not([src])');
                  var imgRegex = /https?:\/\/[^"'\\\s<>]+\.(?:webp|jpg|jpeg|png)(?:\?[^"'\\\s<>]*)?/gi;
                  for (var s = 0; s < scripts.length; s++) {
                    var txt = scripts[s].textContent || '';
                    if (txt.length > 250000 || txt.length < 40) continue;
                    var matches = txt.match(imgRegex);
                    if (matches && matches.length >= 3) {
                      for (var m = 0; m < matches.length; m++) {
                        var mu = matches[m].replace(/\\\//g, '/');
                        if (!isBadUrl(mu.toLowerCase())) pushUrl(mu, null);
                      }
                      if (urls.length >= 3) break;
                    }
                  }
                }

                // Resolve next chapter URL (learned selector -> rel=next -> common next buttons)
                var nextUrl = null;
                var learned = '$escapedLearned';
                if (learned) {
                  var partsL = learned.split('|||');
                  var selL = partsL[0] || '';
                  if (selL) {
                    try {
                      var elL = document.querySelector(selL);
                      if (elL) {
                        var anchorL = elL.tagName === 'A' ? elL : (elL.closest ? elL.closest('a') : null);
                        if (anchorL && anchorL.href) nextUrl = absUrl(anchorL.href);
                      }
                    } catch (e) {}
                  }
                }
                if (!nextUrl) {
                  var relNext = document.querySelector('link[rel="next"], a[rel="next"]');
                  if (relNext && relNext.href) nextUrl = absUrl(relNext.href);
                }
                if (!nextUrl) {
                  var nextSelectors = [
                    '#btnGoNext',
                    'a.next_page',
                    'a.ch-next-btn',
                    'a[class*="next"]',
                    'a[id*="next"]',
                    '.next a',
                    '[class*="next-btn"] a',
                    '[class*="next_chap"] a'
                  ];
                  for (var ns = 0; ns < nextSelectors.length; ns++) {
                    var elN = document.querySelector(nextSelectors[ns]);
                    if (elN && elN.href && elN.href !== window.location.href && elN.href.indexOf('#') !== 0) {
                      nextUrl = absUrl(elN.href);
                      break;
                    }
                  }
                }
                if (!nextUrl) {
                  var anchors = document.querySelectorAll('a[href]');
                  for (var j = 0; j < anchors.length; j++) {
                    var t = (anchors[j].innerText || anchors[j].getAttribute('aria-label') || '').trim().toLowerCase();
                    if (t === 'next' || t === 'next chapter' || t === 'next ch' || t === 'next >' || t === 'next →') {
                      var h = absUrl(anchors[j].href);
                      if (h && h !== window.location.href) { nextUrl = h; break; }
                    }
                  }
                }

                // Resolve prev chapter URL (learned selector -> rel=prev -> common prev buttons)
                var prevUrl = null;
                var learnedPrev = '$escapedLearnedPrev';
                if (learnedPrev) {
                  var partsP = learnedPrev.split('|||');
                  var selP = partsP[0] || '';
                  if (selP) {
                    try {
                      var elP = document.querySelector(selP);
                      if (elP) {
                        var anchorP = elP.tagName === 'A' ? elP : (elP.closest ? elP.closest('a') : null);
                        if (anchorP && anchorP.href) prevUrl = absUrl(anchorP.href);
                      }
                    } catch (e) {}
                  }
                }
                if (!prevUrl) {
                  var relPrev = document.querySelector('link[rel="prev"], a[rel="prev"]');
                  if (relPrev && relPrev.href) prevUrl = absUrl(relPrev.href);
                }
                if (!prevUrl) {
                  var prevSelectors = [
                    '#btnGoPrev',
                    'a.prev_page',
                    'a.ch-prev-btn',
                    'a[class*="prev"]',
                    'a[id*="prev"]',
                    '.prev a',
                    '[class*="prev-btn"] a',
                    '[class*="prev_chap"] a'
                  ];
                  for (var ps = 0; ps < prevSelectors.length; ps++) {
                    var elPr = document.querySelector(prevSelectors[ps]);
                    if (elPr && elPr.href && elPr.href !== window.location.href && elPr.href.indexOf('#') !== 0) {
                      prevUrl = absUrl(elPr.href);
                      break;
                    }
                  }
                }
                if (!prevUrl) {
                  var pAnchors = document.querySelectorAll('a[href]');
                  for (var pj = 0; pj < pAnchors.length; pj++) {
                    var pt = (pAnchors[pj].innerText || pAnchors[pj].getAttribute('aria-label') || '').trim().toLowerCase();
                    if (pt === 'prev' || pt === 'previous' || pt === 'prev chapter' || pt === 'previous chapter' || pt === 'prev ch' || pt === '< prev' || pt === '← prev') {
                      var ph = absUrl(pAnchors[pj].href);
                      if (ph && ph !== window.location.href) { prevUrl = ph; break; }
                    }
                  }
                }

                return JSON.stringify({ cf: false, urls: urls, next: nextUrl, prev: prevUrl });
              } catch (e) {
                return JSON.stringify({ cf: false, urls: [], next: null, prev: null });
              }
            })();
        """.trimIndent()
    }

    fun parseScrollState(rawEvalResult: String?): Triple<Int, Int, Int>? {
        if (rawEvalResult.isNullOrBlank() || rawEvalResult == "null") return null
        return runCatching {
            val jsonStr = if (rawEvalResult.startsWith("\"") && rawEvalResult.endsWith("\"")) {
                JSONObject("{\"v\":$rawEvalResult}").getString("v")
            } else {
                rawEvalResult
            }
            val obj = JSONObject(jsonStr)
            Triple(obj.optInt("y", 0), obj.optInt("vh", 915), obj.optInt("sh", 0))
        }.getOrNull()
    }

    fun parseResult(rawEvalResult: String?, adBlocker: AdBlocker): ExtractedChapterPayload {
        if (rawEvalResult.isNullOrBlank() || rawEvalResult == "null") {
            return ExtractedChapterPayload(emptyList(), null, false, null)
        }
        return runCatching {
            val jsonStr = if (rawEvalResult.startsWith("\"") && rawEvalResult.endsWith("\"")) {
                JSONObject("{\"v\":$rawEvalResult}").getString("v")
            } else {
                rawEvalResult
            }
            val obj = JSONObject(jsonStr)
            val cf = obj.optBoolean("cf", false)
            val arr = obj.optJSONArray("urls")
            val urls = ArrayList<String>(arr?.length() ?: 0)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i).trim()
                    if (u.isNotBlank() && UrlUtils.isHttpOrHttps(u) && !adBlocker.isBlockedUrl(u)) {
                        urls.add(u)
                    }
                }
            }
            val next = obj.optString("next").takeIf {
                it.isNotBlank() && it != "null" && UrlUtils.isHttpOrHttps(it)
            }
            val prev = obj.optString("prev").takeIf {
                it.isNotBlank() && it != "null" && UrlUtils.isHttpOrHttps(it)
            }
            ExtractedChapterPayload(urls, next, cf, prev)
        }.getOrElse {
            ExtractedChapterPayload(emptyList(), null, false, null)
        }
    }
}
