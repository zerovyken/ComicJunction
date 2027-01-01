package com.comicjunction.app.network

import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class DnsProvider(
    val key: String,
    val label: String,
    val description: String,
    val dohUrl: String?,
    val bootstrapIps: List<String>
) {
    SYSTEM(
        key = "system",
        label = "System",
        description = "Follows Android Private DNS",
        dohUrl = null,
        bootstrapIps = emptyList()
    ),
    CLOUDFLARE(
        key = "cloudflare",
        label = "Cloudflare",
        description = "1.1.1.1 • Fast DoH",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        bootstrapIps = listOf("1.1.1.1", "1.0.0.1")
    ),
    GOOGLE(
        key = "google",
        label = "Google",
        description = "8.8.8.8 • Wide compatibility",
        dohUrl = "https://dns.google/dns-query",
        bootstrapIps = listOf("8.8.8.8", "8.8.4.4")
    ),
    ADGUARD(
        key = "adguard",
        label = "AdGuard",
        description = "Blocks ad & tracker domains",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        bootstrapIps = listOf("94.140.14.14", "94.140.15.15")
    ),
    QUAD9(
        key = "quad9",
        label = "Quad9",
        description = "9.9.9.9 • Privacy & security",
        dohUrl = "https://dns.quad9.net/dns-query",
        bootstrapIps = listOf("9.9.9.9", "149.112.112.112")
    );

    companion object {
        fun fromKey(key: String?): DnsProvider =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/**
 * RFC 8484 DNS-over-HTTPS resolver for OkHttp (`application/dns-message`).
 * Uses a RAM-only cache (cleared on provider change or Private Hub lock) and
 * falls back to [Dns.SYSTEM] on errors/timeouts. WebView uses system Private DNS.
 */
object DohDnsResolver : Dns {

    private const val DNS_TYPE_A = 1
    private const val DNS_TYPE_AAAA = 28
    private const val MIN_TTL_SECONDS = 30L
    private const val MAX_TTL_SECONDS = 3_600L
    private const val MAX_CACHE_ENTRIES = 256
    private val DNS_MEDIA_TYPE = "application/dns-message".toMediaType()

    private data class CacheEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    @Volatile
    private var activeProvider: DnsProvider = DnsProvider.SYSTEM

    // Dedicated bootstrap client maps each DoH server hostname directly to its hardcoded IPs
    // so the resolver never depends on system DNS to contact the DoH server itself.
    private val bootstrapClient: OkHttpClient by lazy {
        val bootstrapDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val lower = hostname.lowercase(Locale.ROOT)
                val matched = DnsProvider.entries.firstOrNull { p ->
                    p.dohUrl != null && p.dohUrl.contains("://$lower/", ignoreCase = true)
                }
                if (matched != null && matched.bootstrapIps.isNotEmpty()) {
                    return matched.bootstrapIps.mapNotNull { ip ->
                        runCatching { InetAddress.getByName(ip) }.getOrNull()
                    }.ifEmpty { Dns.SYSTEM.lookup(hostname) }
                }
                return Dns.SYSTEM.lookup(hostname)
            }
        }
        // Intentionally isolated from ComicJunctionApp.sharedHttpClient to prevent DoH recursion
        // and dispatcher starvation when app requests are blocked waiting on DNS lookups.
        OkHttpClient.Builder()
            .dns(bootstrapDns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun currentProvider(): DnsProvider = activeProvider

    fun setProvider(provider: DnsProvider) {
        if (activeProvider != provider) {
            activeProvider = provider
            cache.clear()
        }
    }

    fun clearCache() {
        cache.clear()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val clean = hostname.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) throw UnknownHostException("Empty hostname")

        // Pass IP literals through immediately without DNS traffic
        if (ipv4Regex.matches(clean) || clean.contains(':')) {
            return listOf(InetAddress.getByName(clean))
        }

        val provider = activeProvider
        if (provider == DnsProvider.SYSTEM || provider.dohUrl == null) {
            return Dns.SYSTEM.lookup(hostname)
        }

        val cacheKey = "${provider.key}|$clean"
        val now = System.currentTimeMillis()
        cache[cacheKey]?.let { hit ->
            if (now < hit.expiresAtMs && hit.addresses.isNotEmpty()) {
                return hit.addresses
            } else {
                cache.remove(cacheKey)
            }
        }

        // Resolve via DoH (IPv4 first, then IPv6 if no IPv4 records exist)
        val resolved = runCatching {
            val (v4, ttl4) = queryWireDoh(provider.dohUrl, clean, DNS_TYPE_A)
            if (v4.isNotEmpty()) {
                v4 to ttl4
            } else {
                queryWireDoh(provider.dohUrl, clean, DNS_TYPE_AAAA)
            }
        }.getOrNull()

        if (resolved != null && resolved.first.isNotEmpty()) {
            val ttlMs = resolved.second.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS) * 1000L
            if (cache.size >= MAX_CACHE_ENTRIES) {
                val oldestKey = cache.entries.minByOrNull { it.value.expiresAtMs }?.key
                if (oldestKey != null) cache.remove(oldestKey)
            }
            cache[cacheKey] = CacheEntry(
                addresses = resolved.first,
                expiresAtMs = now + ttlMs
            )
            return resolved.first
        }

        // Graceful fallback to system DNS if DoH endpoint was unreachable
        return Dns.SYSTEM.lookup(hostname)
    }

    private fun queryWireDoh(
        dohUrl: String,
        hostname: String,
        qType: Int
    ): Pair<List<InetAddress>, Long> {
        val wireQuery = encodeDnsQuery(hostname, qType)
        val request = Request.Builder()
            .url(dohUrl)
            .header("Accept", "application/dns-message")
            .post(wireQuery.toRequestBody(DNS_MEDIA_TYPE))
            .build()

        bootstrapClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("DoH HTTP ${response.code}")
            }
            val body = response.body?.bytes() ?: throw IOException("Empty DoH response")
            return parseDnsResponse(body, qType)
        }
    }

    private fun encodeDnsQuery(hostname: String, qType: Int): ByteArray {
        val out = ByteArrayOutputStream(64)
        // Header (12 bytes): ID=0 (RFC 8484 caching), RD=1 (0x0100), QDCOUNT=1
        out.write(byteArrayOf(0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        hostname.trimEnd('.').split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.isNotEmpty() && bytes.size <= 63) {
                out.write(bytes.size)
                out.write(bytes)
            }
        }
        out.write(0) // Root terminator
        // QTYPE
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        // QCLASS = IN (1)
        out.write(0)
        out.write(1)
        return out.toByteArray()
    }

    private fun parseDnsResponse(msg: ByteArray, wantedType: Int): Pair<List<InetAddress>, Long> {
        if (msg.size < 12) return emptyList<InetAddress>() to MIN_TTL_SECONDS
        val rCode = msg[3].toInt() and 0x0F
        if (rCode != 0) return emptyList<InetAddress>() to MIN_TTL_SECONDS

        val qdCount = readU16(msg, 4)
        val anCount = readU16(msg, 6)
        var offset = 12

        // Skip questions section
        repeat(qdCount) {
            offset = skipDnsName(msg, offset)
            if (offset < 0 || offset + 4 > msg.size) return emptyList<InetAddress>() to MIN_TTL_SECONDS
            offset += 4
        }

        val addresses = mutableListOf<InetAddress>()
        var minTtl = MAX_TTL_SECONDS

        repeat(anCount) {
            offset = skipDnsName(msg, offset)
            if (offset < 0 || offset + 10 > msg.size) return addresses to minTtl
            val type = readU16(msg, offset)
            val rrClass = readU16(msg, offset + 2)
            val ttl = readU32(msg, offset + 4)
            val rdLen = readU16(msg, offset + 8)
            offset += 10
            if (offset + rdLen > msg.size) return addresses to minTtl

            if (rrClass == 1 && type == wantedType) {
                val expectedLen = if (wantedType == DNS_TYPE_A) 4 else 16
                if (rdLen == expectedLen) {
                    val rawAddr = msg.copyOfRange(offset, offset + rdLen)
                    runCatching { InetAddress.getByAddress(rawAddr) }.getOrNull()?.let { addr ->
                        addresses.add(addr)
                        if (ttl > 0L && ttl < minTtl) minTtl = ttl
                    }
                }
            }
            offset += rdLen
        }

        return addresses to minTtl
    }

    private fun skipDnsName(msg: ByteArray, start: Int): Int {
        var offset = start
        var steps = 0
        while (offset < msg.size && steps < 128) {
            val len = msg[offset].toInt() and 0xFF
            if (len == 0) return offset + 1
            if ((len and 0xC0) == 0xC0) {
                // Compression pointer (2 bytes)
                return if (offset + 1 < msg.size) offset + 2 else -1
            }
            offset += 1 + len
            steps++
        }
        return -1
    }

    private fun readU16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun readU32(buf: ByteArray, offset: Int): Long =
        ((buf[offset].toLong() and 0xFFL) shl 24) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 8) or
            (buf[offset + 3].toLong() and 0xFFL)
}
