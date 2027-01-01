package com.comicjunction.app.overlay

internal class OverlayChapterCache {
    private var prev: OverlaySession? = null
    private var next: OverlaySession? = null

    fun clear() {
        prev = null
        next = null
    }

    fun takeNext(current: OverlaySession): OverlaySession? {
        val cached = next ?: return null
        prev = current
        next = null
        return cached
    }

    fun takePrev(current: OverlaySession): OverlaySession? {
        val cached = prev ?: return null
        next = current
        prev = null
        return cached
    }

    fun recordPreviousForDirection(current: OverlaySession, delta: Int) {
        if (delta > 0) prev = current else next = current
    }
}
