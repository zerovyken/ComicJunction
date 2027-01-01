package com.comicjunction.app.server

import com.comicjunction.app.BuildConfig
import com.comicjunction.app.ComicJunctionApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Local-network HTTP/1.1 server for the Wi-Fi companion web reader.
 * Never exposes Private Hub/Vault data or export passwords. Library and progress
 * endpoints require a session from `/api/login` (salted PBKDF2 hash, legacy
 * SHA-256 compatible, with IP lockout and immediate revocation on password change).
 * `/api/image` only allows public http/https targets (12 MB cap).
 */
class LocalHttpServer(
    private val app: ComicJunctionApp,
    private val port: Int
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var acceptJob: Job? = null
    @Volatile
    private var serverSocket: ServerSocket? = null

    private val requestCounter = AtomicLong(0L)
    private val auth = LocalServerAuth(app)

    private val httpClient: OkHttpClient by lazy {
        ComicJunctionApp.sharedHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val routes = LocalServerRoutes(app, auth) { httpClient }

    fun start(): Result<String> = runCatching {
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress(port))
        serverSocket = ss

        val urls = LocalServerState.findLanUrls(port)
        val primary = urls.firstOrNull() ?: "http://127.0.0.1:$port"
        LocalServerState.update {
            it.copy(
                isRunning = true,
                port = port,
                primaryUrl = primary,
                allUrls = urls,
                activeSessions = 0,
                requestCount = 0L,
                lastError = null
            )
        }

        acceptJob = scope.launch {
            while (isActive) {
                val client = try {
                    ss.accept()
                } catch (_: IOException) {
                    break
                }
                launch { handleClient(client) }
            }
        }
        primary
    }.onFailure { err ->
        stop()
        LocalServerState.setStopped(err.message ?: "Could not bind port $port")
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        auth.clear()
        scope.cancel()
        LocalServerState.setStopped()
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = 25_000
                val input = BufferedInputStream(sock.getInputStream())
                val output = BufferedOutputStream(sock.getOutputStream())
                val remoteIp = sock.inetAddress?.hostAddress ?: "unknown"
                val req = HttpWireCodec.parseRequest(input, remoteIp) ?: return
                val reqNum = requestCounter.incrementAndGet()
                auth.pruneExpiredSessions()
                LocalServerState.update {
                    it.copy(
                        activeSessions = auth.activeSessionCount,
                        requestCount = reqNum
                    )
                }
                routeRequest(req, output)
                output.flush()
            }
        }
    }

    private suspend fun routeRequest(req: HttpRequest, out: OutputStream) {
        if (req.method == "OPTIONS") {
            HttpWireCodec.sendText(out, 204, "No Content", "", "text/plain")
            return
        }

        val cfg = app.settings.state.value
        val authed = auth.isAuthenticated(req)

        when {
            req.method == "GET" && (req.path == "/" || req.path == "/index.html") ->
                routes.serveIndexHtml(out)

            req.method == "GET" && req.path == "/favicon.ico" ->
                HttpWireCodec.sendText(out, 204, "No Content", "", "image/x-icon")

            req.method == "GET" && req.path == "/api/status" -> {
                val obj = JSONObject().apply {
                    put("app", "ComicJunction")
                    put("version", BuildConfig.VERSION_NAME)
                    put("requiresPassword", cfg.localServerHasPassword)
                    put("authenticated", authed)
                    put("syncLibrary", cfg.localServerSyncLibrary && cfg.localServerHasPassword)
                    put("allowProgressSync", cfg.localServerAllowProgressSync)
                    put("allowOffline", cfg.localServerAllowOffline)
                    put("allowDiscover", cfg.localServerAllowDiscover)
                    put("allowProxy", cfg.localServerAllowProxy)
                }
                HttpWireCodec.sendJson(out, 200, "OK", obj)
            }

            req.method == "POST" && req.path == "/api/login" -> auth.handleLogin(req, out)
            req.method == "POST" && req.path == "/api/logout" -> auth.handleLogout(req, out)

            req.method == "GET" && req.path == "/api/library" -> {
                if (!cfg.localServerSyncLibrary || !cfg.localServerHasPassword) {
                    HttpWireCodec.sendJsonError(out, 403, "Library sync is disabled on this server")
                    return
                }
                if (!authed) {
                    HttpWireCodec.sendJsonError(out, 401, "Password required")
                    return
                }
                routes.handleGetLibrary(out, cfg.localServerAllowOffline)
            }

            req.method == "GET" && req.path == "/api/cover" -> {
                if (!cfg.localServerSyncLibrary || !cfg.localServerHasPassword || !authed) {
                    HttpWireCodec.sendJsonError(out, 401, "Unauthorized")
                    return
                }
                routes.handleGetCover(req, out)
            }

            req.method == "POST" && req.path == "/api/library/progress" -> {
                if (!cfg.localServerSyncLibrary || !cfg.localServerHasPassword || !cfg.localServerAllowProgressSync) {
                    HttpWireCodec.sendJsonError(out, 403, "Progress sync is disabled")
                    return
                }
                if (!authed) {
                    HttpWireCodec.sendJsonError(out, 401, "Password required")
                    return
                }
                routes.handleUpdateProgress(req, out)
            }

            req.method == "GET" && req.path == "/api/offline" -> {
                if (!cfg.localServerSyncLibrary || !cfg.localServerHasPassword || !cfg.localServerAllowOffline) {
                    HttpWireCodec.sendJsonError(out, 403, "Offline chapters are disabled")
                    return
                }
                if (!authed) {
                    HttpWireCodec.sendJsonError(out, 401, "Password required")
                    return
                }
                routes.handleListOffline(req, out)
            }

            req.method == "GET" && req.path == "/api/offline/pages" -> {
                if (!cfg.localServerSyncLibrary || !cfg.localServerHasPassword || !cfg.localServerAllowOffline) {
                    HttpWireCodec.sendJsonError(out, 403, "Offline chapters are disabled")
                    return
                }
                if (!authed) {
                    HttpWireCodec.sendJsonError(out, 401, "Password required")
                    return
                }
                routes.handleListOfflinePages(req, out)
            }

            req.method == "GET" && req.path == "/api/offline/page" -> {
                if (!cfg.localServerSyncLibrary || !cfg.localServerHasPassword || !cfg.localServerAllowOffline) {
                    HttpWireCodec.sendJsonError(out, 403, "Offline chapters are disabled")
                    return
                }
                if (!authed) {
                    HttpWireCodec.sendJsonError(out, 401, "Password required")
                    return
                }
                routes.handleGetOfflinePage(req, out)
            }

            req.method == "GET" && req.path == "/api/discover" -> {
                if (!cfg.localServerAllowDiscover) {
                    HttpWireCodec.sendJsonError(out, 403, "Discover is disabled on this server")
                    return
                }
                routes.handleDiscover(req, out)
            }

            req.method == "GET" && req.path == "/api/search" -> {
                if (!cfg.localServerAllowProxy) {
                    HttpWireCodec.sendJsonError(out, 403, "Search proxy is disabled on this server")
                    return
                }
                routes.handleSearch(req, out)
            }

            req.method == "GET" && req.path == "/api/chapters" -> {
                if (!cfg.localServerAllowProxy) {
                    HttpWireCodec.sendJsonError(out, 403, "Chapter proxy is disabled on this server")
                    return
                }
                routes.handleChapters(req, out)
            }

            req.method == "GET" && req.path == "/api/panels" -> {
                if (!cfg.localServerAllowProxy) {
                    HttpWireCodec.sendJsonError(out, 403, "Panel proxy is disabled on this server")
                    return
                }
                routes.handlePanels(req, out)
            }

            req.method == "GET" && req.path == "/api/image" -> {
                if (!cfg.localServerAllowProxy && !cfg.localServerAllowDiscover) {
                    HttpWireCodec.sendJsonError(out, 403, "Image proxy is disabled on this server")
                    return
                }
                routes.handleImageProxy(req, out)
            }

            else -> HttpWireCodec.sendJsonError(out, 404, "Not found")
        }
    }

    companion object {
        internal const val MAX_REDIRECTS = LocalServerAuth.MAX_REDIRECTS
        internal const val SESSION_TTL_SECONDS = LocalServerAuth.SESSION_TTL_SECONDS
        internal const val SESSION_TTL_MS = LocalServerAuth.SESSION_TTL_MS

        internal fun isSessionActive(
            createdAtMs: Long,
            nowMs: Long,
            ttlMs: Long = SESSION_TTL_MS
        ): Boolean = LocalServerAuth.isSessionActive(createdAtMs, nowMs, ttlMs)

        internal fun resolveSafeRedirectUrl(
            currentUrl: HttpUrl,
            locationHeader: String,
            isBlockedHost: (String) -> Boolean
        ): HttpUrl? = LocalServerAuth.resolveSafeRedirectUrl(currentUrl, locationHeader, isBlockedHost)
    }
}
