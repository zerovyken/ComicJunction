package com.comicjunction.app.server

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

@Immutable
data class LocalServerStatus(
    val isRunning: Boolean = false,
    val port: Int = 8765,
    val primaryUrl: String? = null,
    val allUrls: List<String> = emptyList(),
    val activeSessions: Int = 0,
    val requestCount: Long = 0L,
    val lastError: String? = null
)

object LocalServerState {
    private val _status = MutableStateFlow(LocalServerStatus())
    val status: StateFlow<LocalServerStatus> = _status.asStateFlow()

    fun update(transform: (LocalServerStatus) -> LocalServerStatus) {
        _status.value = transform(_status.value)
    }

    fun setStopped(error: String? = null) {
        _status.value = LocalServerStatus(
            isRunning = false,
            port = _status.value.port,
            lastError = error
        )
    }

    fun findLanUrls(port: Int): List<String> {
        val urls = LinkedHashSet<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val addrs = nif.inetAddresses
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isPrivateIpv4(ip)) {
                            urls.add("http://$ip:$port")
                        }
                    }
                }
            }
        }
        // Prefer standard Wi-Fi/hotspot subnets first
        return urls.sortedBy { url ->
            when {
                url.contains("192.168.") -> 0
                url.contains("10.") -> 1
                url.contains("172.") -> 2
                else -> 3
            }
        }
    }

    fun isPrivateOrLocalIp(host: String): Boolean {
        val cleaned = host.trim().removeSurrounding("[", "]")
        if (cleaned.isEmpty()) return true
        if (cleaned.equals("localhost", true) || cleaned == "::1") return true
        return runCatching {
            val addrs = java.net.InetAddress.getAllByName(cleaned)
            if (addrs.isEmpty()) return@runCatching true
            addrs.any { addr ->
                addr.isLoopbackAddress || addr.isAnyLocalAddress ||
                    addr.isLinkLocalAddress || addr.isSiteLocalAddress ||
                    addr.isMulticastAddress || isBlockedAddressBytes(addr.address)
            }
        }.getOrDefault(true)
    }

    internal fun isBlockedAddressBytes(raw: ByteArray): Boolean {
        return when (raw.size) {
            4 -> isBlockedIpv4Bytes(raw, 0)
            16 -> {
                val b0 = raw[0].toInt() and 0xFF
                val b1 = raw[1].toInt() and 0xFF
                // IPv6 Unique Local Address (fc00::/7)
                if ((b0 and 0xFE) == 0xFC) return true
                // IPv6 Link-Local (fe80::/10)
                if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
                // IPv6 Site-Local deprecated (fec0::/10)
                if (b0 == 0xFE && (b1 and 0xC0) == 0xC0) return true
                // IPv6 Multicast (ff00::/8)
                if (b0 == 0xFF) return true
                // IPv6 Unspecified (::) or Loopback (::1)
                val first15Zero = (0 until 15).all { raw[it].toInt() == 0 }
                if (first15Zero && (raw[15].toInt() == 0 || raw[15].toInt() == 1)) return true
                // IPv4-mapped IPv6 (::ffff:a.b.c.d)
                val isIpv4Mapped = (0 until 10).all { raw[it].toInt() == 0 } &&
                    (raw[10].toInt() and 0xFF) == 0xFF &&
                    (raw[11].toInt() and 0xFF) == 0xFF
                if (isIpv4Mapped) return isBlockedIpv4Bytes(raw, 12)
                false
            }
            else -> true
        }
    }

    private fun isBlockedIpv4Bytes(raw: ByteArray, offset: Int): Boolean {
        val a = raw[offset].toInt() and 0xFF
        val b = raw[offset + 1].toInt() and 0xFF
        return when {
            a == 0 -> true // 0.0.0.0/8 unspecified / current network
            a == 10 -> true // 10.0.0.0/8 RFC 1918
            a == 100 && b in 64..127 -> true // 100.64.0.0/10 CGNAT (RFC 6598)
            a == 127 -> true // 127.0.0.0/8 loopback
            a == 169 && b == 254 -> true // 169.254.0.0/16 link-local / metadata
            a == 172 && b in 16..31 -> true // 172.16.0.0/12 RFC 1918
            a == 192 && b == 168 -> true // 192.168.0.0/16 RFC 1918
            a >= 224 -> true // multicast & reserved (224.0.0.0/4, 240.0.0.0/4)
            else -> false
        }
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return when {
            parts[0] == 10 -> true
            parts[0] == 192 && parts[1] == 168 -> true
            parts[0] == 172 && parts[1] in 16..31 -> true
            else -> false
        }
    }
}
