package com.example.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.R
import com.example.protocol.PingHelper
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

data class LocalNetworkContext(
    val localIp: String = "",
    val gatewayIp: String = "",
    val prefixLength: Int = 24,
    val suggestedScanRange: String = "192.168.1.",
    val interfaceName: String = "",
    val hasInternetTransport: Boolean = false,
    val isWifi: Boolean = false
)

enum class IpRangeError {
    NONE,
    EMPTY,
    INVALID_CIDR,
    INVALID_PREFIX,
    INVALID_DASH,
    END_BEFORE_START,
    INVALID_FORMAT
}

data class IpRangeParseResult(
    val ips: List<String> = emptyList(),
    val displayRange: String = "",
    val isLarge: Boolean = false,
    val truncated: Boolean = false,
    val error: String = "",
    val errorCode: IpRangeError = IpRangeError.NONE
) {
    val isValid: Boolean get() = errorCode == IpRangeError.NONE && error.isEmpty() && ips.isNotEmpty()

    fun localizedError(context: Context): String = when (errorCode) {
        IpRangeError.EMPTY -> context.getString(R.string.err_ip_range_empty)
        IpRangeError.INVALID_CIDR -> context.getString(R.string.err_ip_range_invalid_cidr, error)
        IpRangeError.INVALID_PREFIX -> context.getString(R.string.err_ip_range_prefix)
        IpRangeError.INVALID_DASH -> context.getString(R.string.err_ip_range_invalid_dash, error)
        IpRangeError.END_BEFORE_START -> context.getString(R.string.err_ip_range_order)
        IpRangeError.INVALID_FORMAT -> context.getString(R.string.err_ip_range_format, error)
        IpRangeError.NONE -> error
    }
}

data class SubnetCalculation(
    val cidr: String,
    val prefixLength: Int,
    val networkAddress: String,
    val broadcastAddress: String,
    val netmask: String,
    val wildcardMask: String,
    val firstUsableIp: String,
    val lastUsableIp: String,
    val usableHostCount: Long,
    val isPrivateRfc1918: Boolean
)

object NetworkUtils {
    const val MAX_SCAN_HOSTS = 65536
    const val LARGE_RANGE_CONFIRM_THRESHOLD = 1022 // > /22

    private val hopFromRegex = Regex("""From\s+(\d{1,3}(?:\.\d{1,3}){3})\b.*?Time to live exceeded""", RegexOption.IGNORE_CASE)
    private val hopGenericFromRegex = Regex("""From\s+(\d{1,3}(?:\.\d{1,3}){3})\b""", RegexOption.IGNORE_CASE)

    /**
     * Picks the network that actually carries the LAN (Wi-Fi, then Ethernet) instead of blindly using
     * the default network. When mobile data, a VPN, or a Wi-Fi without Internet is the default network,
     * activeNetwork is NOT the Wi-Fi, which made RSSI / local IP / gateway come out wrong.
     * Falls back to the active network when no Wi-Fi/Ethernet network with an IPv4 address exists.
     */
    @Suppress("DEPRECATION")
    fun findLanNetwork(cm: ConnectivityManager): Network? {
        val nets = try { cm.allNetworks.toList() } catch (_: Exception) { emptyList() }
        fun hasIpv4(n: Network): Boolean = try {
            cm.getLinkProperties(n)?.linkAddresses?.any { it.address is Inet4Address && !it.address.isLoopbackAddress } == true
        } catch (_: Exception) { false }
        fun isPlainTransport(n: Network, transport: Int): Boolean = try {
            val c = cm.getNetworkCapabilities(n)
            c != null && c.hasTransport(transport) && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } catch (_: Exception) { false }
        val active = try { cm.activeNetwork } catch (_: Exception) { null }
        val wifi = nets.filter { isPlainTransport(it, NetworkCapabilities.TRANSPORT_WIFI) && hasIpv4(it) }
        if (wifi.isNotEmpty()) return wifi.firstOrNull { it == active } ?: wifi.first()
        val wifiNoIp = nets.firstOrNull { isPlainTransport(it, NetworkCapabilities.TRANSPORT_WIFI) }
        if (wifiNoIp != null) return wifiNoIp
        val eth = nets.filter { isPlainTransport(it, NetworkCapabilities.TRANSPORT_ETHERNET) && hasIpv4(it) }
        if (eth.isNotEmpty()) return eth.firstOrNull { it == active } ?: eth.first()
        return null
    }

    fun detectLocalNetwork(context: Context): LocalNetworkContext {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.let { findLanNetwork(it) } ?: cm?.activeNetwork
            val caps = activeNet?.let { cm?.getNetworkCapabilities(it) }
            val linkProps = activeNet?.let { cm?.getLinkProperties(it) }

            var localIp = ""
            var prefixLen = 24
            var gatewayIp = ""
            val ifaceName = linkProps?.interfaceName ?: ""

            if (linkProps != null) {
                val ipv4Addr = linkProps.linkAddresses.firstOrNull { it.address is Inet4Address && !it.address.isLoopbackAddress }
                if (ipv4Addr != null) {
                    localIp = ipv4Addr.address.hostAddress ?: ""
                    prefixLen = ipv4Addr.prefixLength
                }
                val defaultRoute = linkProps.routes.firstOrNull {
                    it.isDefaultRoute && it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress
                } ?: linkProps.routes.firstOrNull {
                    it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress
                }
                gatewayIp = defaultRoute?.gateway?.hostAddress ?: ""
            }

            if (localIp.isBlank()) {
                val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                for (ni in ifaces) {
                    if (!ni.isUp || ni.isLoopback) continue
                    for (ia in ni.interfaceAddresses) {
                        val addr = ia.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            localIp = addr.hostAddress ?: ""
                            prefixLen = ia.networkPrefixLength.toInt().coerceIn(8, 30)
                            break
                        }
                    }
                    if (localIp.isNotBlank()) break
                }
            }

            if (gatewayIp.isBlank() && localIp.contains(".")) {
                val parts = localIp.split(".")
                if (parts.size == 4) {
                    gatewayIp = "${parts[0]}.${parts[1]}.${parts[2]}.1"
                }
            }

            val scanRange = if (localIp.isNotBlank() && localIp.contains(".")) {
                val parts = localIp.split(".")
                if (parts.size == 4) {
                    if (prefixLen in 16..23) "$localIp/$prefixLen"
                    else "${parts[0]}.${parts[1]}.${parts[2]}."
                } else "192.168.1."
            } else {
                "192.168.1."
            }

            LocalNetworkContext(
                localIp = localIp,
                gatewayIp = gatewayIp,
                prefixLength = prefixLen,
                suggestedScanRange = scanRange,
                interfaceName = ifaceName,
                hasInternetTransport = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
                isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            )
        } catch (_: Exception) {
            LocalNetworkContext()
        }
    }

    fun isMeteredConnection(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            cm.isActiveNetworkMetered
        } catch (_: Exception) {
            false
        }
    }

    fun isValidIpv4(ip: String): Boolean {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return false
        return parts.all { p ->
            val n = p.toIntOrNull() ?: return@all false
            n in 0..255
        }
    }

    /**
     * Checks RFC1918 private LAN IPv4 addresses only:
     * 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16.
     * Explicitly rejects CGNAT 100.64.0.0/10, loopback, link-local, and public IPs.
     */
    fun isPrivateLanIp(ip: String): Boolean {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        val c = parts[2].toIntOrNull() ?: return false
        val d = parts[3].toIntOrNull() ?: return false
        if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return false
        return when {
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }

    fun isPrivateLanRange(ips: List<String>): Boolean {
        if (ips.isEmpty()) return false
        return isPrivateLanIp(ips.first()) && isPrivateLanIp(ips.last())
    }

    fun ipv4ToLong(ip: String): Long {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return 0L
        var res = 0L
        for (p in parts) {
            val v = p.toLongOrNull() ?: return 0L
            if (v !in 0L..255L) return 0L
            res = (res shl 8) or v
        }
        return res
    }

    fun longToIpv4(value: Long): String {
        return "${(value shr 24) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 8) and 0xFF}.${value and 0xFF}"
    }

    fun parseIpRange(input: String): IpRangeParseResult {
        val raw = input.trim()
        if (raw.isEmpty()) {
            return IpRangeParseResult(error = "Empty IP range", errorCode = IpRangeError.EMPTY)
        }

        if (raw.contains("/")) {
            val parts = raw.split("/")
            if (parts.size != 2 || !isValidIpv4(parts[0])) {
                return IpRangeParseResult(error = raw, errorCode = IpRangeError.INVALID_CIDR)
            }
            val prefix = parts[1].toIntOrNull()
            if (prefix == null || prefix !in 16..32) {
                return IpRangeParseResult(error = raw, errorCode = IpRangeError.INVALID_PREFIX)
            }
            val ipLong = ipv4ToLong(parts[0])
            val mask = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            val network = ipLong and mask
            val totalAddresses = 1L shl (32 - prefix)
            val start = if (prefix == 32) network else network + 1
            val end = if (prefix == 32) network else network + totalAddresses - 2
            val count = (end - start + 1).coerceAtLeast(1)
            val truncated = count > MAX_SCAN_HOSTS
            val limit = count.coerceAtMost(MAX_SCAN_HOSTS.toLong()).toInt()
            val list = ArrayList<String>(limit)
            for (i in 0 until limit) {
                list.add(longToIpv4(start + i))
            }
            return IpRangeParseResult(
                ips = list,
                displayRange = "${longToIpv4(network)}/$prefix",
                isLarge = list.size > LARGE_RANGE_CONFIRM_THRESHOLD,
                truncated = truncated
            )
        }

        if (raw.contains("-")) {
            val parts = raw.split("-")
            if (parts.size == 2 && isValidIpv4(parts[0].trim())) {
                val startIp = parts[0].trim()
                val endPart = parts[1].trim()
                val endIp = if (isValidIpv4(endPart)) {
                    endPart
                } else {
                    val lastOctet = endPart.toIntOrNull()
                    val octets = startIp.split(".")
                    if (lastOctet != null && lastOctet in 0..255 && octets.size == 4) {
                        "${octets[0]}.${octets[1]}.${octets[2]}.$lastOctet"
                    } else {
                        return IpRangeParseResult(error = raw, errorCode = IpRangeError.INVALID_DASH)
                    }
                }
                val s = ipv4ToLong(startIp)
                val e = ipv4ToLong(endIp)
                if (e < s) return IpRangeParseResult(error = raw, errorCode = IpRangeError.END_BEFORE_START)
                val count = (e - s + 1)
                val truncated = count > MAX_SCAN_HOSTS
                val limit = count.coerceAtMost(MAX_SCAN_HOSTS.toLong()).toInt()
                val list = ArrayList<String>(limit)
                for (i in 0 until limit) list.add(longToIpv4(s + i))
                return IpRangeParseResult(
                    ips = list,
                    displayRange = "$startIp-$endIp",
                    isLarge = list.size > LARGE_RANGE_CONFIRM_THRESHOLD,
                    truncated = truncated
                )
            }
        }

        if (raw.endsWith(".")) {
            val trimmed = raw.dropLast(1)
            val octets = trimmed.split(".")
            if (octets.size == 3 && octets.all { it.toIntOrNull() in 0..255 }) {
                val list = (1..254).map { "$trimmed.$it" }
                return IpRangeParseResult(
                    ips = list,
                    displayRange = "$trimmed.0/24",
                    isLarge = false,
                    truncated = false
                )
            }
        }

        if (isValidIpv4(raw)) {
            return IpRangeParseResult(
                ips = listOf(raw),
                displayRange = raw,
                isLarge = false,
                truncated = false
            )
        }

        return IpRangeParseResult(error = raw, errorCode = IpRangeError.INVALID_FORMAT)
    }

    fun normalizeSubnetKey(input: String): String {
        val parsed = parseIpRange(input)
        return if (parsed.isValid) parsed.displayRange else input.trim()
    }

    fun calculateSubnetInfo(input: String): SubnetCalculation? {
        val trimmed = input.trim()
        val normalized = if (trimmed.endsWith(".")) "${trimmed}0/24" else if (!trimmed.contains("/") && isValidIpv4(trimmed)) "$trimmed/24" else trimmed
        val parts = normalized.split("/")
        if (parts.size != 2 || !isValidIpv4(parts[0].trim())) return null
        val prefix = parts[1].trim().toIntOrNull() ?: return null
        if (prefix !in 1..32) return null

        val ipLong = ipv4ToLong(parts[0].trim())
        val maskLong = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val wildcardLong = maskLong xor 0xFFFFFFFFL
        val networkLong = ipLong and maskLong
        val broadcastLong = networkLong or wildcardLong

        val (firstLong, lastLong, usableCount) = when (prefix) {
            32 -> Triple(networkLong, networkLong, 1L)
            31 -> Triple(networkLong, broadcastLong, 2L)
            else -> Triple(networkLong + 1L, broadcastLong - 1L, (broadcastLong - networkLong - 1L).coerceAtLeast(0L))
        }
        val netIp = longToIpv4(networkLong)
        val bcastIp = longToIpv4(broadcastLong)

        return SubnetCalculation(
            cidr = "$netIp/$prefix",
            prefixLength = prefix,
            networkAddress = netIp,
            broadcastAddress = bcastIp,
            netmask = longToIpv4(maskLong),
            wildcardMask = longToIpv4(wildcardLong),
            firstUsableIp = longToIpv4(firstLong),
            lastUsableIp = longToIpv4(lastLong),
            usableHostCount = usableCount,
            isPrivateRfc1918 = isPrivateLanIp(netIp) && isPrivateLanIp(bcastIp)
        )
    }

    fun isRandomMac(mac: String): Boolean {
        val clean = mac.trim().replace("-", ":").uppercase()
        val parts = clean.split(":")
        if (parts.size != 6) return false
        val firstByte = parts[0].toIntOrNull(16) ?: return false
        return (firstByte and 0x02) != 0 && (firstByte and 0x01) == 0
    }

    fun formatMac(raw: String): String {
        val hex = raw.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.uppercase()
        if (hex.length != 12) return raw.trim()
        return hex.chunked(2).joinToString(":")
    }

    fun parsePingHopIp(pingOutput: String): String? {
        val match = hopFromRegex.find(pingOutput) ?: hopGenericFromRegex.find(pingOutput)
        val ip = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return ip.takeIf { isValidIpv4(it) }
    }

    /**
     * Discovers contiguous private RFC1918 LAN router hops toward Internet (1.1.1.1, fallback 8.8.8.8).
     * Stops on public hop, CGNAT (100.64.0.0/10), silent hop, or loop.
     */
    fun traceLocalHops(
        targets: List<String> = listOf("1.1.1.1", "8.8.8.8"),
        maxHops: Int = 6,
        timeoutMs: Int = 900
    ): List<String> {
        for (target in targets) {
            val hops = mutableListOf<String>()
            for (ttl in 1..maxHops) {
                val out = PingHelper.pingWithTtlRaw(target, ttl, timeoutMs)
                if (out.isBlank()) break
                val hopIp = parsePingHopIp(out) ?: break
                if (!isPrivateLanIp(hopIp)) break
                if (hopIp in hops) break
                hops += hopIp
            }
            if (hops.isNotEmpty()) return hops
        }
        return emptyList()
    }

    fun readArpTableBestEffort(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        try {
            val arpFile = File("/proc/net/arp")
            if (arpFile.exists() && arpFile.canRead()) {
                arpFile.bufferedReader().useLines { lines ->
                    lines.drop(1).forEach { line ->
                        val cols = line.trim().split(Regex("\\s+"))
                        if (cols.size >= 4) {
                            val ip = cols[0]
                            val mac = formatMac(cols[3])
                            if (isValidIpv4(ip) && mac != "00:00:00:00:00:00" && mac.length == 17) {
                                map[ip] = mac
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        if (map.isEmpty()) {
            try {
                val proc = ProcessBuilder("ip", "neigh", "show").redirectErrorStream(true).start()
                BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                    lines.forEach { line ->
                        val cols = line.trim().split(Regex("\\s+"))
                        val lladdrIdx = cols.indexOf("lladdr")
                        if (cols.isNotEmpty() && lladdrIdx in 1 until cols.size - 1) {
                            val ip = cols[0]
                            val mac = formatMac(cols[lladdrIdx + 1])
                            if (isValidIpv4(ip) && mac != "00:00:00:00:00:00" && mac.length == 17) {
                                map[ip] = mac
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return map
    }

    fun sendWakeOnLan(macAddress: String): Result<Unit> {
        return try {
            val hex = macAddress.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            if (hex.length != 12) {
                return Result.failure(IllegalArgumentException("Invalid MAC address: $macAddress"))
            }
            val macBytes = ByteArray(6) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            val packet = ByteArray(6 + 16 * 6)
            for (i in 0 until 6) packet[i] = 0xFF.toByte()
            for (i in 1..16) {
                System.arraycopy(macBytes, 0, packet, i * 6, 6)
            }
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val bcast = InetAddress.getByName("255.255.255.255")
                socket.send(DatagramPacket(packet, packet.size, bcast, 9))
                socket.send(DatagramPacket(packet, packet.size, bcast, 7))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
