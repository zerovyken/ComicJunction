package com.comicjunction.app.server

import com.comicjunction.app.ComicJunctionApp
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalHttpServerSecurityTest {

    @Test
    fun sessionActive_withinTtl_returnsTrue() {
        val created = 1_000_000L
        assertTrue(LocalHttpServer.isSessionActive(created, created))
        assertTrue(LocalHttpServer.isSessionActive(created, created + LocalHttpServer.SESSION_TTL_MS))
    }

    @Test
    fun sessionActive_pastTtl_returnsFalse() {
        val created = 1_000_000L
        assertFalse(LocalHttpServer.isSessionActive(created, created + LocalHttpServer.SESSION_TTL_MS + 1L))
    }

    @Test
    fun sessionActive_invalidTimestamps_returnsFalse() {
        assertFalse(LocalHttpServer.isSessionActive(0L, 10_000L))
        assertFalse(LocalHttpServer.isSessionActive(-5L, 10_000L))
        assertFalse(LocalHttpServer.isSessionActive(10_000L, 9_999L))
    }

    @Test
    fun resolveSafeRedirect_blocksPrivateAndNonHttpTargets() {
        val base = "https://cdn.example.com/images/1.jpg".toHttpUrl()
        val isBlocked: (String) -> Boolean = { host ->
            host == "127.0.0.1" || host == "localhost" || host == "192.168.1.10" || host == "::1"
        }

        assertNull(LocalHttpServer.resolveSafeRedirectUrl(base, "http://127.0.0.1/secret", isBlocked))
        assertNull(LocalHttpServer.resolveSafeRedirectUrl(base, "http://localhost:8765/api/library", isBlocked))
        assertNull(LocalHttpServer.resolveSafeRedirectUrl(base, "http://192.168.1.10/admin", isBlocked))
        assertNull(LocalHttpServer.resolveSafeRedirectUrl(base, "file:///etc/passwd", isBlocked))
        assertNull(LocalHttpServer.resolveSafeRedirectUrl(base, "javascript:alert(1)", isBlocked))
    }

    @Test
    fun resolveSafeRedirect_allowsPublicAbsoluteAndRelativeTargets() {
        val base = "https://cdn.example.com/images/1.jpg".toHttpUrl()
        val isBlocked: (String) -> Boolean = { host -> LocalServerState.isPrivateOrLocalIp(host) }

        val abs = LocalHttpServer.resolveSafeRedirectUrl(base, "https://1.1.1.1/page.webp", isBlocked)
        assertNotNull(abs)
        assertEquals("https://1.1.1.1/page.webp", abs.toString())

        val rel = LocalHttpServer.resolveSafeRedirectUrl(base, "/v2/2.webp", { it == "127.0.0.1" })
        assertNotNull(rel)
        assertEquals("https://cdn.example.com/v2/2.webp", rel.toString())
    }

    @Test
    fun isPrivateOrLocalIp_detectsLoopbackLanAndEmpty() {
        assertTrue(LocalServerState.isPrivateOrLocalIp(""))
        assertTrue(LocalServerState.isPrivateOrLocalIp("localhost"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("127.0.0.1"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("0.0.0.0"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("::1"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("[::1]"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("10.0.0.5"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("172.16.0.5"))
        assertTrue(LocalServerState.isPrivateOrLocalIp("192.168.1.25"))
        assertFalse(LocalServerState.isPrivateOrLocalIp("8.8.8.8"))
        assertFalse(LocalServerState.isPrivateOrLocalIp("1.1.1.1"))
    }

    @Test
    fun isBlockedAddressBytes_blocksCgnatUlaReservedAndIpv4MappedPrivate() {
        fun ipv4(a: Int, b: Int, c: Int, d: Int) = byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte())
        fun ipv6(vararg bytes: Int) = ByteArray(16) { i -> bytes.getOrElse(i) { 0 }.toByte() }

        // Blocked IPv4 ranges
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(0, 0, 0, 0)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(10, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(100, 64, 0, 1))) // CGNAT start
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(100, 127, 255, 254))) // CGNAT end
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(127, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(169, 254, 169, 254)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(172, 16, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(192, 168, 1, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(224, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv4(240, 0, 0, 1)))

        // Allowed public IPv4
        assertFalse(LocalServerState.isBlockedAddressBytes(ipv4(100, 63, 255, 255)))
        assertFalse(LocalServerState.isBlockedAddressBytes(ipv4(100, 128, 0, 1)))
        assertFalse(LocalServerState.isBlockedAddressBytes(ipv4(8, 8, 8, 8)))
        assertFalse(LocalServerState.isBlockedAddressBytes(ipv4(1, 1, 1, 1)))

        // Blocked IPv6 ranges (::, ::1, fc00::/7 ULA, fe80::/10 link-local, ff00::/8 multicast, IPv4-mapped private)
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6()))
        assertTrue(LocalServerState.isBlockedAddressBytes(ByteArray(16).also { it[15] = 1 }))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6(0xfc, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6(0xfd, 0x12, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6(0xfe, 0x80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6(0xff, 0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xff, 0xff, 127, 0, 0, 1)))
        assertTrue(LocalServerState.isBlockedAddressBytes(ipv6(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xff, 0xff, 100, 64, 0, 1)))

        // Allowed public IPv6 & IPv4-mapped public
        assertFalse(LocalServerState.isBlockedAddressBytes(ipv6(0x26, 0x06, 0x47, 0x00, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0x11, 0x11)))
        assertFalse(LocalServerState.isBlockedAddressBytes(ipv6(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0xff, 0xff, 8, 8, 8, 8)))

        // Malformed byte array fails closed
        assertTrue(LocalServerState.isBlockedAddressBytes(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun isSessionValid_revokesOnPasswordChangeOrClearOrExpiry() {
        val now = 1_700_000_000_000L
        val session = LocalServerAuth.SessionEntry(createdAtMs = now, passwordFingerprint = "salt1:hash1")

        assertTrue(LocalServerAuth.isSessionValid(session, "salt1:hash1", now + 1_000L))
        assertFalse(LocalServerAuth.isSessionValid(session, "salt2:hash2", now + 1_000L))
        assertFalse(LocalServerAuth.isSessionValid(session, "", now + 1_000L))
        assertFalse(LocalServerAuth.isSessionValid(session, "salt1:hash1", now + LocalServerAuth.SESSION_TTL_MS + 1L))
    }

    @Test
    fun pruneExpiredFailedLogins_removesExpiredAndStaleEntriesOnly() {
        val now = 1_700_000_000_000L
        val map = mutableMapOf(
            "expired-lock" to LocalServerAuth.LoginAttemptState(failures = 0, lockedUntilMs = now - 1L, lastAttemptMs = now - 20_000L),
            "active-lock" to LocalServerAuth.LoginAttemptState(failures = 0, lockedUntilMs = now + 5_000L, lastAttemptMs = now - 10_000L),
            "stale-idle" to LocalServerAuth.LoginAttemptState(failures = 2, lockedUntilMs = 0L, lastAttemptMs = now - LocalServerAuth.FAILED_ATTEMPT_WINDOW_MS),
            "recent-idle" to LocalServerAuth.LoginAttemptState(failures = 2, lockedUntilMs = 0L, lastAttemptMs = now - 5_000L)
        )

        LocalServerAuth.pruneExpiredFailedLogins(map, now)

        assertFalse(map.containsKey("expired-lock"))
        assertFalse(map.containsKey("stale-idle"))
        assertTrue(map.containsKey("active-lock"))
        assertTrue(map.containsKey("recent-idle"))
    }

    @Test
    fun sharedHttpClient_newBuilderSharesPoolAndDispatcher() {
        val base = ComicJunctionApp.sharedHttpClient
        val derived = base.newBuilder().build()
        assertSame(base.connectionPool, derived.connectionPool)
        assertSame(base.dispatcher, derived.dispatcher)
    }
}
