package com.comicjunction.app.server

import android.net.Uri
import com.comicjunction.app.ComicJunctionApp
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.OutputStream
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

internal class LocalServerAuth(
    private val app: ComicJunctionApp
) {
    private val random = SecureRandom()
    private val sessions = ConcurrentHashMap<String, SessionEntry>() // token -> session metadata
    private val failedLogins = ConcurrentHashMap<String, LoginAttemptState>()

    internal data class SessionEntry(
        val createdAtMs: Long,
        val passwordFingerprint: String
    )

    internal data class LoginAttemptState(
        val failures: Int,
        val lockedUntilMs: Long,
        val lastAttemptMs: Long = 0L
    )

    val activeSessionCount: Int
        get() = sessions.size

    fun clear() {
        sessions.clear()
        failedLogins.clear()
    }

    fun handleLogin(req: HttpRequest, out: OutputStream) {
        val cfg = app.settings.state.value
        val currentFingerprint = app.settings.getLocalServerPasswordFingerprint()
        if (!cfg.localServerHasPassword || currentFingerprint.isEmpty()) {
            sessions.clear()
            LocalServerState.update { it.copy(activeSessions = 0) }
            HttpWireCodec.sendJsonError(out, 400, "No password configured on phone")
            return
        }
        val now = System.currentTimeMillis()
        pruneExpiredFailedLogins(failedLogins, now)
        val attempt = failedLogins[req.remoteIp]
        if (attempt != null && now < attempt.lockedUntilMs) {
            val waitSec = ((attempt.lockedUntilMs - now) / 1000L).coerceAtLeast(1L)
            HttpWireCodec.sendJsonError(out, 429, "Too many attempts. Try again in ${waitSec}s.")
            return
        }

        val bodyObj = runCatching { JSONObject(String(req.body, Charsets.UTF_8)) }.getOrNull()
        val candidate = bodyObj?.optString("password").orEmpty()
        if (!app.settings.verifyLocalServerPassword(candidate)) {
            val prev = attempt?.takeIf { now >= it.lockedUntilMs }?.let { 0 } ?: (attempt?.failures ?: 0)
            val next = prev + 1
            val lockUntil = if (next >= MAX_FAILED_ATTEMPTS) now + LOCKOUT_MS else 0L
            failedLogins[req.remoteIp] = LoginAttemptState(
                failures = if (next >= MAX_FAILED_ATTEMPTS) 0 else next,
                lockedUntilMs = lockUntil,
                lastAttemptMs = now
            )
            HttpWireCodec.sendJsonError(
                out,
                401,
                if (lockUntil > 0L) "Locked for 15s (too many attempts)" else "Wrong password"
            )
            return
        }

        failedLogins.remove(req.remoteIp)
        pruneExpiredSessions(now, currentFingerprint)
        val tokenBytes = ByteArray(32).also { random.nextBytes(it) }
        val token = tokenBytes.joinToString("") { "%02x".format(it) }
        sessions[token] = SessionEntry(createdAtMs = now, passwordFingerprint = currentFingerprint)
        LocalServerState.update { it.copy(activeSessions = sessions.size) }

        val resp = JSONObject().put("ok", true).put("token", token)
        HttpWireCodec.sendJson(
            out,
            200,
            "OK",
            resp,
            extraHeaders = listOf("Set-Cookie: cj_sid=$token; HttpOnly; SameSite=Lax; Path=/; Max-Age=$SESSION_TTL_SECONDS")
        )
    }

    fun handleLogout(req: HttpRequest, out: OutputStream) {
        extractToken(req)?.let { sessions.remove(it) }
        LocalServerState.update { it.copy(activeSessions = sessions.size) }
        HttpWireCodec.sendJson(
            out,
            200,
            "OK",
            JSONObject().put("ok", true),
            extraHeaders = listOf("Set-Cookie: cj_sid=; HttpOnly; SameSite=Lax; Path=/; Max-Age=0")
        )
    }

    fun isAuthenticated(req: HttpRequest): Boolean {
        val currentFingerprint = app.settings.getLocalServerPasswordFingerprint()
        if (!app.settings.state.value.localServerHasPassword || currentFingerprint.isEmpty()) {
            if (sessions.isNotEmpty()) {
                sessions.clear()
                LocalServerState.update { it.copy(activeSessions = 0) }
            }
            return false
        }
        val token = extractToken(req) ?: return false
        val session = sessions[token] ?: return false
        val now = System.currentTimeMillis()
        if (!isSessionValid(session, currentFingerprint, now, SESSION_TTL_MS)) {
            if (session.passwordFingerprint != currentFingerprint) {
                sessions.clear()
            } else {
                sessions.remove(token, session)
            }
            LocalServerState.update { it.copy(activeSessions = sessions.size) }
            return false
        }
        return true
    }

    fun pruneExpiredSessions(
        nowMs: Long = System.currentTimeMillis(),
        currentFingerprint: String = app.settings.getLocalServerPasswordFingerprint()
    ) {
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (!isSessionValid(entry.value, currentFingerprint, nowMs, SESSION_TTL_MS)) {
                iterator.remove()
            }
        }
        pruneExpiredFailedLogins(failedLogins, nowMs)
    }

    fun isBlockedTargetHost(urlOrHost: String): Boolean {
        val host = if (urlOrHost.contains("://")) {
            urlOrHost.toHttpUrlOrNull()?.host
                ?: runCatching { Uri.parse(urlOrHost).host }.getOrNull()
        } else {
            urlOrHost
        } ?: return true
        return LocalServerState.isPrivateOrLocalIp(host)
    }

    companion object {
        internal const val MAX_REDIRECTS = 5
        internal const val SESSION_TTL_SECONDS = 86_400L
        internal const val SESSION_TTL_MS = SESSION_TTL_SECONDS * 1_000L
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_MS = 15_000L
        internal const val FAILED_ATTEMPT_WINDOW_MS = 15L * 60L * 1_000L

        internal fun extractToken(req: HttpRequest): String? {
            val auth = req.headers["authorization"]
            if (auth != null && auth.startsWith("Bearer ", ignoreCase = true)) {
                return auth.substring(7).trim().takeIf { it.isNotEmpty() }
            }
            val cookie = req.headers["cookie"] ?: return null
            for (part in cookie.split(';')) {
                val trimmed = part.trim()
                if (trimmed.startsWith("cj_sid=")) {
                    return trimmed.substring(7).trim().takeIf { it.isNotEmpty() }
                }
            }
            return null
        }

        internal fun isSessionActive(
            createdAtMs: Long,
            nowMs: Long,
            ttlMs: Long = SESSION_TTL_MS
        ): Boolean {
            if (createdAtMs <= 0L || nowMs < createdAtMs) return false
            return (nowMs - createdAtMs) <= ttlMs
        }

        internal fun isSessionValid(
            session: SessionEntry,
            currentPasswordFingerprint: String,
            nowMs: Long,
            ttlMs: Long = SESSION_TTL_MS
        ): Boolean {
            if (currentPasswordFingerprint.isEmpty()) return false
            if (session.passwordFingerprint != currentPasswordFingerprint) return false
            return isSessionActive(session.createdAtMs, nowMs, ttlMs)
        }

        internal fun pruneExpiredFailedLogins(
            map: MutableMap<String, LoginAttemptState>,
            nowMs: Long,
            staleWindowMs: Long = FAILED_ATTEMPT_WINDOW_MS
        ) {
            val iterator = map.entries.iterator()
            while (iterator.hasNext()) {
                val state = iterator.next().value
                val lockExpired = state.lockedUntilMs > 0L && nowMs >= state.lockedUntilMs
                val idleExpired = state.lockedUntilMs == 0L &&
                    state.lastAttemptMs > 0L &&
                    (nowMs - state.lastAttemptMs) >= staleWindowMs
                if (lockExpired || idleExpired) {
                    iterator.remove()
                }
            }
        }

        internal fun resolveSafeRedirectUrl(
            currentUrl: HttpUrl,
            locationHeader: String,
            isBlockedHost: (String) -> Boolean
        ): HttpUrl? {
            val resolved = currentUrl.resolve(locationHeader.trim()) ?: return null
            if (resolved.scheme != "http" && resolved.scheme != "https") return null
            if (isBlockedHost(resolved.host)) return null
            return resolved
        }
    }
}
