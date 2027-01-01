package com.comicjunction.app.panel

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import coil.request.ImageRequest
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UrlUtils
import java.util.Locale

/**
 * Captures candidate panel image URLs directly from WebView network requests inside
 * `shouldInterceptRequest` before heavy assets are blocked — zero double downloads
 * and zero lost URLs from virtualized/lazy-loading readers.
 *
 * Also builds browser-faithful Coil image request headers (`Referer`, `Origin`, fresh
 * `CookieManager` cookies, `Sec-Fetch-*`) to prevent 403 rejections after URL discovery.
 */
class PanelNetworkSniffer(
    private val pageUrl: String,
    private val adBlocker: AdBlocker
) {
    private val captured = LinkedHashSet<String>()
    private val lock = Any()

    fun recordIfCandidate(request: WebResourceRequest) {
        if (request.isForMainFrame) return
        val uri = request.url ?: return
        val rawUrl = uri.toString()
        val accept = request.requestHeaders?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (!isLikelyPanelImageUrl(rawUrl, uri, accept, adBlocker)) return
        synchronized(lock) {
            captured.add(rawUrl)
        }
    }

    fun snapshot(): List<String> = synchronized(lock) {
        captured.toList()
    }

    companion object {
        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif", "gif", "bmp")

        private val JUNK_TOKENS = listOf(
            "favicon", "apple-touch-icon", "sprite", "emoji", "avatar",
            "profile", "banner", "logo", "icon-", "/icons/", "watermark",
            "placeholder", "loading.", "spinner", "blank.", "spacer.",
            "ads/", "adserver", "doubleclick", "googlesyndication",
            "discord", "patreon", "ko-fi", "paypal", "gravatar"
        )

        fun isLikelyPanelImageUrl(
            rawUrl: String,
            uri: Uri? = null,
            acceptHeader: String = "",
            adBlocker: AdBlocker? = null
        ): Boolean {
            if (rawUrl.isBlank()) return false
            val low = rawUrl.lowercase(Locale.ROOT)
            if (!low.startsWith("http://") && !low.startsWith("https://")) return false
            if (low.endsWith(".svg") || low.contains(".svg?")) return false
            if (low.endsWith(".ico") || low.contains(".ico?")) return false
            if (low.endsWith(".css") || low.endsWith(".js") || low.endsWith(".json")) return false
            if (low.endsWith(".woff") || low.endsWith(".woff2") || low.endsWith(".ttf")) return false
            if (low.endsWith(".mp4") || low.endsWith(".webm") || low.endsWith(".m3u8")) return false

            val parsed = uri ?: runCatching { Uri.parse(rawUrl) }.getOrNull()
            val host = parsed?.host
            if (adBlocker != null && !host.isNullOrBlank() && adBlocker.isBlockedHost(host)) {
                return false
            }

            if (JUNK_TOKENS.any { low.contains(it) }) return false

            val path = parsed?.path?.lowercase(Locale.ROOT).orEmpty()
            val dot = path.lastIndexOf('.')
            val hasImageExt = if (dot in 1 until path.lastIndex) {
                path.substring(dot + 1) in IMAGE_EXTENSIONS
            } else {
                false
            }

            val looksLikeImageAccept = acceptHeader.startsWith("image/")
            val looksLikeCdnPath = path.contains("/chapter") ||
                path.contains("/manga") ||
                path.contains("/comic") ||
                path.contains("/page") ||
                path.contains("/uploads/") ||
                path.contains("/wp-content/") ||
                path.contains("/img/") ||
                path.contains("/images/") ||
                path.contains("/cdn/") ||
                path.contains("/media/")

            return hasImageExt || (looksLikeImageAccept && looksLikeCdnPath)
        }

        fun applyPanelHeaders(
            builder: ImageRequest.Builder,
            imageUrl: String,
            refererUrl: String,
            userAgent: String?,
            cookies: String?
        ): ImageRequest.Builder {
            val isMangaDexImage = imageUrl.contains("mangadex.network", ignoreCase = true) ||
                imageUrl.contains("uploads.mangadex.org", ignoreCase = true)

            builder.addHeader("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            if (!userAgent.isNullOrBlank()) {
                builder.addHeader("User-Agent", userAgent)
            }
            if (!isMangaDexImage && refererUrl.isNotBlank()) {
                builder.addHeader("Referer", refererUrl)
                val refererOrigin = extractOrigin(refererUrl)
                if (refererOrigin != null) {
                    builder.addHeader("Origin", refererOrigin)
                }
                val imgRoot = UrlUtils.extractRootDomain(imageUrl)
                val pageRoot = UrlUtils.extractRootDomain(refererUrl)
                val fetchSite = when {
                    imgRoot != null && pageRoot != null && imgRoot == pageRoot -> "same-site"
                    else -> "cross-site"
                }
                builder.addHeader("Sec-Fetch-Dest", "image")
                builder.addHeader("Sec-Fetch-Mode", "no-cors")
                builder.addHeader("Sec-Fetch-Site", fetchSite)
            }
            if (!isMangaDexImage) {
                val liveCookies = runCatching {
                    CookieManager.getInstance().getCookie(imageUrl)
                        ?: CookieManager.getInstance().getCookie(refererUrl)
                }.getOrNull()
                val chosenCookies = liveCookies?.takeIf { it.isNotBlank() } ?: cookies
                if (!chosenCookies.isNullOrBlank()) {
                    builder.addHeader("Cookie", chosenCookies)
                }
            }
            return builder
        }

        private fun extractOrigin(url: String): String? {
            return runCatching {
                val uri = Uri.parse(url)
                val scheme = uri.scheme ?: return null
                val host = uri.host ?: return null
                if (uri.port > 0 && uri.port != 80 && uri.port != 443) {
                    "$scheme://$host:${uri.port}"
                } else {
                    "$scheme://$host"
                }
            }.getOrNull()
        }
    }
}
