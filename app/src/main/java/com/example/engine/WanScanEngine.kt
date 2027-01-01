package com.example.engine

import com.example.core.AppInfo
import com.example.core.NetworkUtils
import com.example.model.GeoIpResult
import com.example.model.WanPortResult
import com.example.protocol.SocketProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

object WanScanEngine {
    private data class CacheEntry(val result: GeoIpResult, val expiresAt: Long)
    private val geoCache = ConcurrentHashMap<String, CacheEntry>()

    suspend fun resolveTarget(target: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val clean = target.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore(":")
        if (NetworkUtils.isValidIpv4(clean)) return@withContext clean to clean
        try {
            val all = InetAddress.getAllByName(clean)
            val v4 = all.firstOrNull { it is Inet4Address } ?: all.firstOrNull()
            val ip = v4?.hostAddress ?: ""
            ip to clean
        } catch (_: Exception) {
            "" to clean
        }
    }

    suspend fun resolveAllRecords(target: String): List<String> = withContext(Dispatchers.IO) {
        val clean = target.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore(":")
        if (clean.isBlank()) return@withContext emptyList()
        if (NetworkUtils.isValidIpv4(clean)) return@withContext listOf(clean)
        try {
            InetAddress.getAllByName(clean).mapNotNull { it.hostAddress }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchPublicWanIp(): String = withContext(Dispatchers.IO) {
        val endpoints = listOf(
            "https://api.ipify.org",
            "https://ipv4.icanhazip.com",
            "https://checkip.amazonaws.com"
        )
        for (ep in endpoints) {
            try {
                val conn = (URL(ep).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    readTimeout = 3000
                    setRequestProperty("User-Agent", AppInfo.USER_AGENT)
                }
                val text = conn.inputStream.bufferedReader().use { it.readText().trim() }
                conn.disconnect()
                if (NetworkUtils.isValidIpv4(text)) return@withContext text
            } catch (_: Exception) {
            }
        }
        ""
    }

    fun parseCustomPorts(text: String): List<Int> {
        return text.split(',', ';', ' ')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..65535 }
            .distinct()
    }

    suspend fun scanPorts(
        targetIp: String,
        ports: List<Int>,
        onProgress: suspend (Int, Int) -> Unit
    ): List<WanPortResult> = withContext(Dispatchers.IO) {
        val sem = Semaphore(24)
        var done = 0
        val total = ports.size.coerceAtLeast(1)
        val results = coroutineScope {
            ports.map { port ->
                async {
                    sem.withPermit {
                        val r = SocketProbe.probeWanPort(targetIp, port, 1500)
                        done++
                        onProgress(done, total)
                        r
                    }
                }
            }.awaitAll()
        }
        results.sortedWith(compareByDescending<WanPortResult> { it.isOpen }.thenBy { it.port })
    }

    fun isBogonIp(ip: String): Boolean {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        val a = parts[0]
        val b = parts[1]
        return a == 10 ||
            a == 127 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            (a == 100 && b in 64..127)
    }

    suspend fun lookupGeoIp(ip: String): GeoIpResult = withContext(Dispatchers.IO) {
        if (ip.isBlank()) return@withContext GeoIpResult(error = "ERR_EMPTY_IP")
        if (isBogonIp(ip)) {
            return@withContext GeoIpResult(
                ip = ip,
                isBogon = true,
                country = "Private / RFC1918",
                isp = "LAN / Bogon"
            )
        }

        val now = System.currentTimeMillis()
        geoCache[ip]?.let {
            if (it.expiresAt > now) return@withContext it.result
        }

        tryJson("https://api.ipapi.is/?q=$ip")?.let { j ->
            val loc = j.optJSONObject("location")
            val asnObj = j.optJSONObject("asn")
            val comp = j.optJSONObject("company")
            val res = GeoIpResult(
                ip = ip,
                country = loc?.optString("country").orEmpty(),
                city = loc?.optString("city").orEmpty(),
                isp = comp?.optString("name")?.ifBlank { asnObj?.optString("org").orEmpty() }.orEmpty(),
                asn = asnObj?.optString("asn").orEmpty(),
                org = asnObj?.optString("org").orEmpty()
            )
            if (res.country.isNotBlank() || res.isp.isNotBlank()) {
                geoCache[ip] = CacheEntry(res, now + 900_000L)
                return@withContext res
            }
        }

        tryJson("https://ipinfo.io/$ip/json")?.let { j ->
            val org = j.optString("org")
            val res = GeoIpResult(
                ip = ip,
                country = j.optString("country"),
                city = j.optString("city"),
                isp = org,
                asn = org.substringBefore(" "),
                org = org
            )
            if (res.country.isNotBlank() || res.isp.isNotBlank()) {
                geoCache[ip] = CacheEntry(res, now + 900_000L)
                return@withContext res
            }
        }

        tryJson("https://ipwho.is/$ip")?.let { j ->
            if (j.optBoolean("success", false)) {
                val conn = j.optJSONObject("connection")
                val res = GeoIpResult(
                    ip = ip,
                    country = j.optString("country"),
                    city = j.optString("city"),
                    isp = conn?.optString("isp").orEmpty(),
                    asn = conn?.optString("asn").orEmpty(),
                    org = conn?.optString("org").orEmpty()
                )
                geoCache[ip] = CacheEntry(res, now + 900_000L)
                return@withContext res
            }
        }

        GeoIpResult(ip = ip, error = "ERR_GEOIP_UNAVAILABLE")
    }

    private fun tryJson(urlStr: String): JSONObject? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3500
                setRequestProperty("User-Agent", AppInfo.USER_AGENT)
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            JSONObject(text)
        } catch (_: Exception) {
            null
        }
    }
}
