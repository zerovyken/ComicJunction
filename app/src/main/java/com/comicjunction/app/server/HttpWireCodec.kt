package com.comicjunction.app.server

import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.util.Locale

internal data class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: ByteArray,
    val remoteIp: String
)

internal object HttpWireCodec {
    private const val MAX_BODY_BYTES = 256 * 1024
    private const val MAX_HEADERS = 80
    private const val MAX_LINE_LENGTH = 8192

    fun parseRequest(input: InputStream, remoteIp: String): HttpRequest? {
        val requestLine = readLineAscii(input) ?: return null
        if (requestLine.isBlank()) return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null

        val method = parts[0].uppercase(Locale.ROOT)
        val rawTarget = parts[1]
        val pathPart = rawTarget.substringBefore('?')
        val queryPart = rawTarget.substringAfter('?', "")

        val headers = HashMap<String, String>()
        var headerCount = 0
        while (headerCount < MAX_HEADERS) {
            val line = readLineAscii(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
                val value = line.substring(idx + 1).trim()
                headers[key] = value
            }
            headerCount++
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        val body = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)
        val query = parseQueryParams(queryPart)

        return HttpRequest(
            method = method,
            path = pathPart,
            query = query,
            headers = headers,
            body = body,
            remoteIp = remoteIp
        )
    }

    fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val valRaw = if (idx >= 0) pair.substring(idx + 1) else ""
            val k = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
            val v = runCatching { URLDecoder.decode(valRaw, "UTF-8") }.getOrDefault(valRaw)
            map[k] = v
        }
        return map
    }

    fun sniffImageMime(bytes: ByteArray): String {
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return "image/webp"
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        ) return "image/jpeg"
        if (bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()
        ) return "image/png"
        if (bytes.size >= 3 &&
            bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()
        ) return "image/gif"
        return "application/octet-stream"
    }

    fun sendJsonError(out: OutputStream, code: Int, message: String) {
        sendJson(out, code, statusText(code), JSONObject().put("error", message))
    }

    fun sendJson(
        out: OutputStream,
        code: Int,
        reason: String,
        json: JSONObject,
        extraHeaders: List<String> = emptyList()
    ) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        sendBinary(out, code, reason, "application/json; charset=utf-8", bytes, extraHeaders)
    }

    fun sendText(
        out: OutputStream,
        code: Int,
        reason: String,
        text: String,
        mime: String
    ) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        sendBinary(out, code, reason, mime, bytes)
    }

    fun sendBinary(
        out: OutputStream,
        code: Int,
        reason: String,
        mime: String,
        bytes: ByteArray,
        extraHeaders: List<String> = emptyList()
    ) {
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(mime).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Connection: close\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            for (h in extraHeaders) append(h).append("\r\n")
            append("\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (bytes.isNotEmpty()) out.write(bytes)
    }

    fun statusText(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        429 -> "Too Many Requests"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        else -> "Error"
    }

    private fun readLineAscii(input: InputStream): String? {
        val sb = StringBuilder(64)
        var prev = -1
        while (sb.length < MAX_LINE_LENGTH) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) {
                if (prev == '\r'.code && sb.isNotEmpty()) sb.setLength(sb.length - 1)
                return sb.toString()
            }
            sb.append(b.toChar())
            prev = b
        }
        return sb.toString()
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(out, read, count - read)
            if (n <= 0) break
            read += n
        }
        return if (read == count) out else out.copyOf(read)
    }
}
