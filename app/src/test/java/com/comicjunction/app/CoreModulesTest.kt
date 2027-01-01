package com.comicjunction.app

import com.comicjunction.app.overlay.OverlayChapterCache
import com.comicjunction.app.overlay.OverlaySession
import com.comicjunction.app.overlay.OverlaySourceMode
import com.comicjunction.app.search.WebSearchClient
import com.comicjunction.app.server.HttpRequest
import com.comicjunction.app.server.HttpWireCodec
import com.comicjunction.app.server.LocalServerAuth
import com.comicjunction.app.ui.components.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class CoreModulesTest {

    @Test
    fun buildChapterLabel_normalizesGenericAnchorLabels() {
        assertEquals("Chapter 1", WebSearchClient.buildChapterLabel("Start Reading", 1))
        assertEquals("Chapter 1", WebSearchClient.buildChapterLabel("  read   first  ", 1))
        assertEquals("Chapter 5", WebSearchClient.buildChapterLabel("First Chapter", 5))
        assertEquals("Chapter 3", WebSearchClient.buildChapterLabel("", 3))
        assertEquals("Chapter 12: Awakening", WebSearchClient.buildChapterLabel("Chapter 12: Awakening", 12))
        assertEquals("Start Reading", WebSearchClient.buildChapterLabel("Start Reading", null))
    }

    @Test
    fun httpWireCodec_parsesRequestHeadersQueryAndBody() {
        val raw = "POST /api/library/progress?id=42&tag=action%20manhwa HTTP/1.1\r\n" +
            "Host: 192.168.1.5:8765\r\n" +
            "Content-Length: 11\r\n" +
            "Authorization: Bearer tok_123\r\n\r\n" +
            "{\"ok\":true}"
        val req = HttpWireCodec.parseRequest(ByteArrayInputStream(raw.toByteArray(Charsets.US_ASCII)), "192.168.1.20")
        assertNotNull(req)
        assertEquals("POST", req?.method)
        assertEquals("/api/library/progress", req?.path)
        assertEquals("42", req?.query?.get("id"))
        assertEquals("action manhwa", req?.query?.get("tag"))
        assertEquals("{\"ok\":true}", req?.body?.let { String(it, Charsets.UTF_8) })
        assertEquals("tok_123", req?.let { LocalServerAuth.extractToken(it) })
    }

    @Test
    fun localServerAuth_extractsTokenFromCookie() {
        val req = HttpRequest(
            method = "GET",
            path = "/api/library",
            query = emptyMap(),
            headers = mapOf("cookie" to "other=1; cj_sid=abc999; foo=bar"),
            body = ByteArray(0),
            remoteIp = "192.168.1.20"
        )
        assertEquals("abc999", LocalServerAuth.extractToken(req))
    }

    @Test
    fun httpWireCodec_sniffsCommonImageMimesAndFormatsResponse() {
        assertEquals("image/png", HttpWireCodec.sniffImageMime(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())))
        assertEquals("image/jpeg", HttpWireCodec.sniffImageMime(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())))
        assertEquals("image/gif", HttpWireCodec.sniffImageMime(byteArrayOf('G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte())))
        assertEquals(
            "image/webp",
            HttpWireCodec.sniffImageMime("RIFF0000WEBP".toByteArray(Charsets.US_ASCII))
        )

        val out = ByteArrayOutputStream()
        HttpWireCodec.sendText(out, 200, "OK", "hi", "text/plain")
        val text = out.toString(Charsets.UTF_8.name())
        assertEquals(true, text.startsWith("HTTP/1.1 200 OK\r\n"))
        assertEquals(true, text.contains("X-Content-Type-Options: nosniff\r\n"))
        assertEquals(true, text.endsWith("\r\n\r\nhi"))
    }

    @Test
    fun overlayChapterCache_swapsPrevAndNextProperly() {
        val cache = OverlayChapterCache()
        val ch1 = OverlaySession(
            mode = OverlaySourceMode.ONLINE_PANELS,
            manhwaId = 1L,
            isPrivate = false,
            title = "Demo",
            chapter = 1,
            sourceUrl = "https://a/1"
        )
        val ch2 = ch1.copy(chapter = 2, sourceUrl = "https://a/2")

        assertNull(cache.takeNext(ch1))
        cache.recordPreviousForDirection(ch1, delta = 1)
        val back = cache.takePrev(ch2)
        assertEquals(1, back?.chapter)
        val forward = cache.takeNext(ch1)
        assertEquals(2, forward?.chapter)
        cache.clear()
        assertNull(cache.takePrev(ch2))
        assertNull(cache.takeNext(ch1))
    }

    @Test
    fun formatBytes_handlesBytesKbMbAndNegativeValues() {
        assertEquals("0 B", formatBytes(-10L))
        assertEquals("0 B", formatBytes(0L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("1.0 KB", formatBytes(1024L))
        assertEquals("1.5 MB", formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
