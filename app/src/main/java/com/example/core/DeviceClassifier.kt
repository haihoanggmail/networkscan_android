package com.example.core

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap

object DeviceClassifier {
    private val ouiMap = ConcurrentHashMap<String, String>()
    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            reloadInternal(context)
            loaded = true
        }
    }

    fun reload(context: Context): Int {
        synchronized(this) {
            ouiMap.clear()
            reloadInternal(context)
            loaded = true
            return ouiMap.size
        }
    }

    private fun reloadInternal(context: Context) {
        val dataDir = File(context.filesDir, "hachihi_data")
        // Reverse order of precedence so higher priority overwrites lower priority:
        // 1. Built-in assets/oui.csv (lowest)
        try {
            context.assets.open("oui.csv").use { loadStreamInto(it, overwrite = true) }
        } catch (_: Exception) {
        }
        // 2. Downloaded IEEE oui_ieee.csv (medium)
        val ieeeFile = File(dataDir, "oui_ieee.csv")
        if (ieeeFile.exists() && ieeeFile.length() > 0) {
            try {
                ieeeFile.inputStream().use { loadStreamInto(it, overwrite = true) }
            } catch (_: Exception) {
            }
        }
        // 3. Downloaded GitHub oui_custom.csv (highest)
        val customFile = File(dataDir, "oui_custom.csv")
        if (customFile.exists() && customFile.length() > 0) {
            try {
                customFile.inputStream().use { loadStreamInto(it, overwrite = true) }
            } catch (_: Exception) {
            }
        }
    }

    internal fun loadFromLines(lines: Sequence<String>, target: MutableMap<String, String> = ouiMap) {
        var isFirst = true
        for (line in lines) {
            if (isFirst && line.startsWith("Registry", ignoreCase = true)) {
                isFirst = false
                continue
            }
            isFirst = false
            val row = parseCsvPrefixAndVendor(line) ?: continue
            target[row.first] = row.second
        }
    }

    private fun loadStreamInto(input: InputStream, overwrite: Boolean) {
        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            var line: String? = reader.readLine()
            if (line != null && !line.startsWith("Registry", ignoreCase = true)) {
                parseCsvPrefixAndVendor(line)?.let { (k, v) ->
                    if (overwrite || !ouiMap.containsKey(k)) ouiMap[k] = v
                }
            }
            while (true) {
                line = reader.readLine() ?: break
                val row = parseCsvPrefixAndVendor(line) ?: continue
                if (overwrite || !ouiMap.containsKey(row.first)) {
                    ouiMap[row.first] = row.second
                }
            }
        }
    }

    fun loadedCount(): Int = ouiMap.size

    /**
     * Parses RFC-4180 CSV line: Registry,Assignment,Organization Name,Organization Address
     * Handles quoted fields containing commas and escaped quotes. Supports MA-L (6), MA-M (7), MA-S (9).
     */
    fun parseCsvPrefixAndVendor(line: String): Pair<String, String>? {
        val fields = parseCsvFields(line)
        if (fields.size < 3) return null
        val assignment = fields[1].filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.uppercase()
        if (assignment.length !in setOf(6, 7, 9)) return null
        val vendor = simplifyVendorName(fields[2])
        if (vendor.isBlank()) return null
        return assignment to vendor
    }

    private fun parseCsvFields(line: String): List<String> {
        val out = ArrayList<String>(4)
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    out += cur.toString().trim()
                    cur.setLength(0)
                    if (out.size >= 3) return out
                }
                else -> cur.append(ch)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    fun lookupVendorByMac(mac: String): String {
        if (mac.isBlank() || NetworkUtils.isRandomMac(mac)) return ""
        val hex = mac.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.uppercase()
        if (hex.length < 6) return ""

        // Check longer prefix first (MA-S 9 hex, MA-M 7 hex, MA-L 6 hex)
        if (hex.length >= 9) {
            ouiMap[hex.substring(0, 9)]?.let { return it }
        }
        if (hex.length >= 7) {
            ouiMap[hex.substring(0, 7)]?.let { return it }
        }
        ouiMap[hex.substring(0, 6)]?.let { return it }

        val formatted24 = "${hex.substring(0, 2)}:${hex.substring(2, 4)}:${hex.substring(4, 6)}"
        Constants.MAC_PREFIX_DB[formatted24]?.let { return it.first }
        return ""
    }

    fun simplifyVendorName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val clean = raw.trim()
            .replace(Regex(",?\\s*(Inc\\.?|Corp\\.?|Corporation|Co\\.,?\\s*Ltd\\.?|Ltd\\.?|LLC|GmbH|S\\.A\\.|Pty|Technology|Technologies|Electronics|Systems)\\s*$", RegexOption.IGNORE_CASE), "")
            .trim(' ', ',', '.')
        return when {
            clean.contains("Apple", ignoreCase = true) -> "Apple"
            clean.contains("Samsung", ignoreCase = true) -> "Samsung"
            clean.contains("Xiaomi", ignoreCase = true) -> "Xiaomi"
            clean.contains("Huawei", ignoreCase = true) -> "Huawei"
            clean.contains("TP-Link", ignoreCase = true) || clean.contains("TP-LINK", ignoreCase = true) -> "TP-Link"
            clean.contains("ASUSTek", ignoreCase = true) || clean.equals("ASUS", ignoreCase = true) -> "ASUS"
            clean.contains("Hikvision", ignoreCase = true) || clean.contains("Hangzhou Hikvision", ignoreCase = true) -> "Hikvision"
            clean.contains("Dahua", ignoreCase = true) || clean.contains("Zhejiang Dahua", ignoreCase = true) -> "Dahua"
            clean.contains("MikroTik", ignoreCase = true) || clean.contains("Mikrotikls", ignoreCase = true) -> "MikroTik"
            clean.contains("Ubiquiti", ignoreCase = true) -> "Ubiquiti"
            clean.contains("Intel", ignoreCase = true) -> "Intel"
            clean.contains("Realtek", ignoreCase = true) -> "Realtek"
            clean.contains("Dell", ignoreCase = true) -> "Dell"
            clean.contains("Hewlett Packard", ignoreCase = true) || clean.startsWith("HP ", ignoreCase = true) -> "HP"
            clean.contains("Lenovo", ignoreCase = true) -> "Lenovo"
            clean.contains("Synology", ignoreCase = true) -> "Synology"
            clean.contains("QNAP", ignoreCase = true) -> "QNAP"
            clean.contains("Espressif", ignoreCase = true) -> "Espressif"
            clean.contains("Cisco", ignoreCase = true) -> "Cisco"
            clean.contains("Cisco-Linksys", ignoreCase = true) -> "Linksys"
            clean.contains("Tenda", ignoreCase = true) -> "Tenda"
            clean.contains("D-Link", ignoreCase = true) -> "D-Link"
            clean.contains("NETGEAR", ignoreCase = true) -> "Netgear"
            clean.contains("Sony", ignoreCase = true) -> "Sony"
            clean.contains("LG Electronics", ignoreCase = true) -> "LG"
            clean.contains("Google", ignoreCase = true) -> "Google"
            clean.contains("OPPO", ignoreCase = true) -> "OPPO"
            else -> clean
        }
    }

    fun guessOsByTtl(ttl: Int?): String {
        if (ttl == null) return ""
        return when {
            ttl <= 64 -> "Linux / Android / Embedded (TTL=$ttl)"
            ttl <= 128 -> "Windows (TTL=$ttl)"
            else -> "Network OS / Unix (TTL=$ttl)"
        }
    }

    fun classifyDeviceType(
        brand: String,
        hostname: String,
        openPortNumbers: List<Int>,
        webBanner: String,
        isGateway: Boolean,
        mac: String
    ): String {
        if (isGateway) return "Router / Gateway"
        val formatted24 = if (mac.length >= 8) mac.uppercase().take(8) else ""
        if (formatted24.isNotEmpty() && !NetworkUtils.isRandomMac(mac)) {
            Constants.MAC_PREFIX_DB[formatted24]?.second?.let { return it }
        }

        for ((regex, label) in Constants.HOST_RULES) {
            if (hostname.isNotBlank() && regex.containsMatchIn(hostname)) {
                return label
            }
        }

        val combined = "$brand $hostname $webBanner".lowercase()
        return when {
            openPortNumbers.any { it in listOf(554, 8000, 37777, 8899, 34567) } ||
                combined.contains("hikvision") || combined.contains("dahua") || combined.contains("ipcam") || combined.contains("nvr") ->
                "Camera / NVR"
            openPortNumbers.any { it in listOf(5000, 5001, 2049) } ||
                combined.contains("synology") || combined.contains("qnap") ->
                "NAS Storage"
            openPortNumbers.any { it in listOf(515, 631, 9100) } ->
                "Network Printer"
            openPortNumbers.contains(8291) || combined.contains("mikrotik") || combined.contains("router") ->
                "Router / Gateway"
            openPortNumbers.contains(3389) || openPortNumbers.contains(445) || openPortNumbers.contains(135) ->
                "Windows PC / Server"
            openPortNumbers.contains(548) ->
                "Mac Computer"
            openPortNumbers.contains(8008) || openPortNumbers.contains(8009) ->
                "Smart TV / Cast"
            openPortNumbers.contains(22) ->
                "Linux / Server"
            brand == "Apple" -> "Apple Device"
            brand == "Samsung" || brand == "Xiaomi" || brand == "OPPO" || brand == "vivo" || brand == "realme" ->
                "Android Phone / Tablet"
            else -> "Network Device"
        }
    }
}
