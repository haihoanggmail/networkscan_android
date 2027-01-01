package com.example.protocol

import com.example.core.AppInfo
import com.example.core.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.SocketTimeoutException
import java.net.URL
import java.util.UUID
import kotlin.random.Random

data class SsdpItem(
    val ip: String,
    val server: String,
    val location: String,
    val st: String
)

data class UpnpDeviceMeta(
    val friendlyName: String = "",
    val manufacturer: String = "",
    val modelName: String = ""
)

data class SadpCameraInfo(
    val ip: String,
    val mac: String = "",
    val deviceType: String = "CAMERA_NVR",
    val firmware: String = "",
    val port: Int = 80
)

data class NbnsInfo(
    val name: String,
    val mac: String? = null
)

object MdnsDiscovery {
    private val dnsNameRegex = Regex("""[A-Za-z0-9][A-Za-z0-9\-_]{1,48}\.local""", RegexOption.IGNORE_CASE)

    suspend fun bulkDiscover(timeoutMs: Int = 1200): Map<String, String> = withContext(Dispatchers.IO) {
        val map = mutableMapOf<String, String>()
        try {
            val query = buildPtrQuery("_services._dns-sd._udp.local")
            val mcast = InetAddress.getByName("224.0.0.251")
            MulticastSocket().use { socket ->
                socket.soTimeout = 250
                socket.timeToLive = 4
                socket.send(DatagramPacket(query, query.size, mcast, 5353))
                val wsQuery = buildPtrQuery("_workstation._tcp.local")
                val castQuery = buildPtrQuery("_googlecast._tcp.local")
                socket.send(DatagramPacket(wsQuery, wsQuery.size, mcast, 5353))
                socket.send(DatagramPacket(castQuery, castQuery.size, mcast, 5353))

                val buf = ByteArray(2048)
                val end = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < end) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        socket.receive(pkt)
                        val ip = pkt.address?.hostAddress ?: continue
                        val text = String(pkt.data, 0, pkt.length, Charsets.ISO_8859_1)
                        val match = dnsNameRegex.find(text)?.value
                        if (!match.isNullOrBlank() && !map.containsKey(ip)) {
                            map[ip] = match.removeSuffix(".local")
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                }
            }
        } catch (_: Exception) {
        }
        map
    }

    suspend fun reverseLookup(ip: String): String = withContext(Dispatchers.IO) {
        try {
            val addr = InetAddress.getByName(ip)
            val host = addr.canonicalHostName
            if (host.isNotBlank() && host != ip) host.removeSuffix(".local") else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun buildPtrQuery(qname: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        for (label in qname.split('.')) {
            val b = label.toByteArray(Charsets.US_ASCII)
            out.write(b.size)
            out.write(b)
        }
        out.write(0)
        out.write(byteArrayOf(0, 12, 0, 1))
        return out.toByteArray()
    }
}

object SsdpDiscovery {
    private val serverRe = Regex("""^SERVER:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val locRe = Regex("""^LOCATION:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val stRe = Regex("""^ST:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    suspend fun discover(timeoutMs: Int = 1200): Map<String, SsdpItem> = withContext(Dispatchers.IO) {
        val results = mutableMapOf<String, SsdpItem>()
        try {
            val req = ("M-SEARCH * HTTP/1.1\r\n" +
                "HOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 1\r\n" +
                "ST: ssdp:all\r\n\r\n").toByteArray(Charsets.US_ASCII)
            DatagramSocket().use { sock ->
                sock.soTimeout = 250
                sock.send(DatagramPacket(req, req.size, InetAddress.getByName("239.255.255.250"), 1900))
                val buf = ByteArray(4096)
                val end = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < end) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        sock.receive(pkt)
                        val ip = pkt.address?.hostAddress ?: continue
                        val payload = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val srv = serverRe.find(payload)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        val loc = locRe.find(payload)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        val st = stRe.find(payload)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        if (!results.containsKey(ip)) {
                            results[ip] = SsdpItem(ip, srv, loc, st)
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                }
            }
        } catch (_: Exception) {
        }
        results
    }

    suspend fun fetchUpnpXml(locationUrl: String): UpnpDeviceMeta = withContext(Dispatchers.IO) {
        if (locationUrl.isBlank()) return@withContext UpnpDeviceMeta()
        try {
            val parsed = URL(locationUrl)
            // Use raw socket for LAN HTTP location to avoid cleartext restriction on local IPs
            val xml = if (parsed.protocol.equals("http", ignoreCase = true)) {
                val port = if (parsed.port > 0) parsed.port else 80
                val path = (parsed.path.ifBlank { "/" }) + (parsed.query?.let { "?$it" } ?: "")
                SocketProbe.fetchRawHttpBody(parsed.host, port, path, timeoutMs = 1200)
            } else {
                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1200
                    readTimeout = 1200
                    setRequestProperty("User-Agent", AppInfo.USER_AGENT)
                }
                conn.inputStream.bufferedReader().use { it.readText() }.also { conn.disconnect() }
            }
            fun tag(name: String): String {
                val r = Regex("""<$name[^>]*>(.*?)</$name>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                return r.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            }
            UpnpDeviceMeta(
                friendlyName = tag("friendlyName"),
                manufacturer = tag("manufacturer"),
                modelName = tag("modelName")
            )
        } catch (_: Exception) {
            UpnpDeviceMeta()
        }
    }
}

object NbnsDiscovery {
    private val validNameRe = Regex("""^[A-Za-z0-9_\-. ]+$""")

    suspend fun bulkDiscover(ipList: List<String>, timeoutMs: Int = 1200): Map<String, NbnsInfo> =
        withContext(Dispatchers.IO) {
            val results = mutableMapOf<String, NbnsInfo>()
            if (ipList.isEmpty()) return@withContext results
            val query = buildNbnsQuery()
            try {
                DatagramSocket().use { sock ->
                    sock.reuseAddress = true
                    sock.soTimeout = 200
                    for (ip in ipList.take(512)) {
                        try {
                            sock.send(DatagramPacket(query, query.size, InetAddress.getByName(ip), 137))
                        } catch (_: Exception) {
                        }
                    }
                    val buf = ByteArray(1024)
                    val end = System.currentTimeMillis() + timeoutMs
                    while (System.currentTimeMillis() < end) {
                        try {
                            val pkt = DatagramPacket(buf, buf.size)
                            sock.receive(pkt)
                            val ip = pkt.address?.hostAddress ?: continue
                            if (!results.containsKey(ip)) {
                                parseNbnsResponse(pkt.data, pkt.length)?.let { info ->
                                    results[ip] = info
                                }
                            }
                        } catch (_: SocketTimeoutException) {
                        }
                    }
                }
            } catch (_: Exception) {
            }
            results
        }

    private fun buildNbnsQuery(): ByteArray {
        val out = ByteArrayOutputStream()
        val tid = Random.nextInt(1, 65535)
        out.write((tid shr 8) and 0xFF)
        out.write(tid and 0xFF)
        out.write(byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        val name = "*               "
        out.write(0x20)
        for (i in 0 until 16) {
            val b = name[i].code
            out.write(((b shr 4) and 0x0F) + 0x41)
            out.write((b and 0x0F) + 0x41)
        }
        out.write(0x00)
        out.write(byteArrayOf(0x00, 0x21, 0x00, 0x01))
        return out.toByteArray()
    }

    /**
     * Parses RFC 1002 NBSTAT UDP 137 response extracting primary NetBIOS name + 6-byte Unit ID (MAC).
     * Safely validates bounds on malformed/truncated packets and treats all-zero MAC as null.
     */
    fun parseNbnsResponse(data: ByteArray, length: Int = data.size): NbnsInfo? {
        val safeLen = length.coerceIn(0, data.size)
        if (safeLen < 20) return null

        val candidateOffsets = mutableListOf<Int>()
        // 1. Try RFC 1002 header walk: 12-byte header + QNAME + TYPE(2)+CLASS(2)+TTL(4)+RDLEN(2)
        if (safeLen >= 13) {
            var pos = 12
            var ok = true
            while (pos < safeLen) {
                val lenByte = data[pos].toInt() and 0xFF
                if (lenByte == 0) {
                    pos += 1
                    break
                }
                if ((lenByte and 0xC0) == 0xC0) {
                    pos += 2
                    break
                }
                if (lenByte > 63 || pos + 1 + lenByte >= safeLen) {
                    ok = false
                    break
                }
                pos += 1 + lenByte
            }
            if (ok && pos + 10 < safeLen) {
                candidateOffsets += pos + 10
            }
        }
        // 2. Fallback standard offsets (56 = uncompressed 34-byte name + 10-byte RR; 24 = pointer)
        for (off in intArrayOf(56, 24)) {
            if (off !in candidateOffsets) candidateOffsets += off
        }

        for (numNamesOffset in candidateOffsets) {
            if (numNamesOffset < 0 || numNamesOffset >= safeLen) continue
            val numNames = data[numNamesOffset].toInt() and 0xFF
            if (numNames <= 0 || numNames > 64) continue
            val tableStart = numNamesOffset + 1
            val tableEnd = tableStart + numNames * 18
            if (tableEnd > safeLen) continue

            var chosenName: String? = null
            var offset = tableStart
            for (i in 0 until numNames) {
                val rawName = String(data, offset, 15, Charsets.US_ASCII).trim()
                val suffix = data[offset + 15].toInt() and 0xFF
                val flag1 = data[offset + 16].toInt() and 0xFF
                offset += 18
                val isGroup = (flag1 and 0x80) != 0
                if (!isGroup && rawName.isNotEmpty() && !rawName.startsWith("__") && validNameRe.matches(rawName)) {
                    // Prefer workstation (<00>) or server (<20>) record
                    if (chosenName == null || suffix == 0x00 || suffix == 0x20) {
                        chosenName = rawName
                        if (suffix == 0x00) break
                    }
                }
            }

            if (chosenName == null) continue

            // After NAME_ARRAY (tableEnd), first 6 bytes of STATISTICS is Unit ID (MAC address)
            var macStr: String? = null
            if (tableEnd + 6 <= safeLen) {
                val b = data.copyOfRange(tableEnd, tableEnd + 6)
                val allZero = b.all { it.toInt() == 0 }
                val allFf = b.all { (it.toInt() and 0xFF) == 0xFF }
                if (!allZero && !allFf) {
                    macStr = NetworkUtils.formatMac(
                        b.joinToString(":") { String.format("%02X", it.toInt() and 0xFF) }
                    )
                }
            }
            return NbnsInfo(name = chosenName, mac = macStr)
        }
        return null
    }
}

object SadpDiscovery {
    private val probeXml = "<?xml version=\"1.0\" encoding=\"utf-8\"?><Probe><Uuid>HACHIHI-ANDROID-SADP</Uuid><Types>inquiry</Types></Probe>"

    suspend fun discover(timeoutMs: Int = 1500): List<SadpCameraInfo> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, SadpCameraInfo>()
        try {
            val bytes = probeXml.toByteArray(Charsets.UTF_8)
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.soTimeout = 250
                val targets = listOf("239.255.255.250", "255.255.255.255")
                for (host in targets) {
                    try {
                        sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(host), 9988))
                        sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(host), 37020))
                    } catch (_: Exception) {
                    }
                }
                val buf = ByteArray(4096)
                val end = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < end) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        sock.receive(pkt)
                        val xml = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val srcIp = pkt.address?.hostAddress ?: continue
                        fun xmlTag(tag: String): String {
                            val r = Regex("""<$tag>(.*?)</$tag>""", RegexOption.IGNORE_CASE)
                            return r.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        }
                        val ip = xmlTag("IPv4Address").ifBlank { srcIp }
                        val mac = NetworkUtils.formatMac(xmlTag("MAC"))
                        val desc = xmlTag("DeviceDescription").ifBlank { "Hikvision IP Camera" }
                        val fw = xmlTag("SoftwareVersion")
                        val httpPort = xmlTag("HttpPort").toIntOrNull() ?: 80
                        found[ip] = SadpCameraInfo(
                            ip = ip,
                            mac = mac,
                            deviceType = desc,
                            firmware = fw,
                            port = httpPort
                        )
                    } catch (_: SocketTimeoutException) {
                    }
                }
            }
        } catch (_: Exception) {
        }
        found.values.toList()
    }
}

data class OnvifCameraInfo(
    val ip: String,
    val xAddrs: String = "",
    val hardware: String = "",
    val name: String = "",
    val port: Int = 80
)

object OnvifDiscovery {
    private val scopesRe = Regex("""<(?:\w+:)?Scopes[^>]*>(.*?)</(?:\w+:)?Scopes>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val xaddrsRe = Regex("""<(?:\w+:)?XAddrs[^>]*>(.*?)</(?:\w+:)?XAddrs>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val portRe = Regex("""https?://[^/:\s]+:(\d+)""", RegexOption.IGNORE_CASE)

    fun parseWsDiscoveryResponse(xml: String, sourceIp: String): OnvifCameraInfo? {
        if (xml.isBlank()) return null
        val xAddrs = xaddrsRe.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val scopes = scopesRe.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (xAddrs.isBlank() && !scopes.contains("onvif", ignoreCase = true)) return null

        val scopeTokens = scopes.split(Regex("\\s+"))
        var hw = ""
        var devName = ""
        for (tok in scopeTokens) {
            when {
                tok.contains("/hardware/", ignoreCase = true) -> {
                    hw = tok.substringAfter("/hardware/").replace("%20", " ")
                }
                tok.contains("/name/", ignoreCase = true) -> {
                    devName = tok.substringAfter("/name/").replace("%20", " ")
                }
            }
        }
        val port = portRe.find(xAddrs)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 80
        return OnvifCameraInfo(
            ip = sourceIp,
            xAddrs = xAddrs,
            hardware = hw,
            name = devName,
            port = port
        )
    }

    suspend fun discover(timeoutMs: Int = 1400): Map<String, OnvifCameraInfo> = withContext(Dispatchers.IO) {
        val found = linkedMapOf<String, OnvifCameraInfo>()
        val msgId = "uuid:${UUID.randomUUID()}"
        val probe = """<?xml version="1.0" encoding="UTF-8"?>
<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope"
 xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing"
 xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery"
 xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
  <e:Header>
    <w:MessageID>$msgId</w:MessageID>
    <w:To e:mustUnderstand="true">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>
    <w:Action a:mustUnderstand="true" xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>
  </e:Header>
  <e:Body>
    <d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe>
  </e:Body>
</e:Envelope>""".toByteArray(Charsets.UTF_8)

        try {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.soTimeout = 250
                val mcast = InetAddress.getByName("239.255.255.250")
                sock.send(DatagramPacket(probe, probe.size, mcast, 3702))
                val buf = ByteArray(4096)
                val end = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < end) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        sock.receive(pkt)
                        val srcIp = pkt.address?.hostAddress ?: continue
                        val xml = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        parseWsDiscoveryResponse(xml, srcIp)?.let { info ->
                            if (!found.containsKey(info.ip)) found[info.ip] = info
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                }
            }
        } catch (_: Exception) {
        }
        found
    }
}
