package com.example.protocol

import com.example.core.AppInfo
import com.example.core.Constants
import com.example.model.WanPortResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class HttpBannerInfo(
    val title: String = "",
    val server: String = "",
    val realm: String = ""
)

/**
 * Isolated TLS context strictly for probing local/LAN device admin endpoints that commonly
 * use self-signed or expired certificates. Never shared with external API clients.
 */
internal object LanProbeTlsContext {
    fun createTrustAllSocketFactory(): javax.net.ssl.SSLSocketFactory {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        return SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }.socketFactory
    }
}

object SocketProbe {
    private val titleRegex = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val serverRegex = Regex("""^Server:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val wwwAuthRegex = Regex("""^WWW-Authenticate:\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val realmRegex = Regex("""realm="([^"]+)"""", RegexOption.IGNORE_CASE)

    suspend fun isPortOpen(ip: String, port: Int, timeoutMs: Int = 250): Boolean = withContext(Dispatchers.IO) {
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchRawHttpBody(ip: String, port: Int, path: String = "/", timeoutMs: Int = 1400): String =
        withContext(Dispatchers.IO) {
            val raw = fetchRawHttpResponse(ip, port, useHttps = false, path = path, timeoutMs = timeoutMs)
            val splitIdx = raw.indexOf("\r\n\r\n")
            if (splitIdx >= 0) raw.substring(splitIdx + 4) else raw
        }

    private fun fetchRawHttpResponse(
        host: String,
        port: Int,
        useHttps: Boolean,
        path: String = "/",
        timeoutMs: Int = 1500
    ): String {
        val sock = if (useHttps) {
            (LanProbeTlsContext.createTrustAllSocketFactory().createSocket() as SSLSocket)
        } else {
            Socket()
        }
        return sock.use { s ->
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.soTimeout = timeoutMs
            if (s is SSLSocket) {
                s.startHandshake()
            }
            val req = "GET $path HTTP/1.1\r\n" +
                "Host: $host:$port\r\n" +
                "User-Agent: ${AppInfo.USER_AGENT}\r\n" +
                "Connection: close\r\n\r\n"
            s.getOutputStream().apply {
                write(req.toByteArray(Charsets.US_ASCII))
                flush()
            }
            val buf = ByteArray(12288)
            val input = s.getInputStream()
            var total = 0
            while (total < buf.size) {
                val n = try {
                    input.read(buf, total, buf.size - total)
                } catch (_: Exception) {
                    -1
                }
                if (n <= 0) break
                total += n
            }
            String(buf, 0, total, Charsets.UTF_8)
        }
    }

    suspend fun grabHttpBanner(
        ip: String,
        port: Int,
        useHttps: Boolean = (port == 443 || port == 8443 || port == 9443)
    ): HttpBannerInfo = withContext(Dispatchers.IO) {
        try {
            val raw = fetchRawHttpResponse(ip, port, useHttps = useHttps, path = "/", timeoutMs = 1500)
            val splitIdx = raw.indexOf("\r\n\r\n")
            val headers = if (splitIdx >= 0) raw.substring(0, splitIdx) else raw
            val body = if (splitIdx >= 0) raw.substring(splitIdx + 4) else ""
            val server = serverRegex.find(headers)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val wwwAuth = wwwAuthRegex.find(headers)?.groupValues?.getOrNull(1).orEmpty()
            val realm = realmRegex.find(wwwAuth)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val title = titleRegex.find(body)?.groupValues?.getOrNull(1)
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.take(80)
                .orEmpty()
            HttpBannerInfo(title = title, server = server, realm = realm)
        } catch (_: Exception) {
            HttpBannerInfo()
        }
    }

    suspend fun probeWanPort(targetIp: String, port: Int, timeoutMs: Int = 1500): WanPortResult =
        withContext(Dispatchers.IO) {
            val svc = Constants.PORT_NAMES[port] ?: "Unknown"
            val t0 = System.currentTimeMillis()
            try {
                Socket().use { s ->
                    s.connect(InetSocketAddress(targetIp, port), timeoutMs)
                    val latency = (System.currentTimeMillis() - t0).coerceAtLeast(1)
                    s.soTimeout = 1500
                    val banner = when (port) {
                        80, 81, 82, 88, 3000, 5000, 7547, 8000, 8008, 8080, 8081, 8088, 8181, 8880, 8888, 9000, 9090 -> {
                            val info = grabHttpBanner(targetIp, port, useHttps = false)
                            listOf(info.server, info.title).filter { it.isNotBlank() }.joinToString(" · ")
                        }
                        443, 4443, 5001, 6443, 8443, 9443 -> {
                            val info = grabHttpBanner(targetIp, port, useHttps = true)
                            val tlsSummary = grabTlsSubject(targetIp, port)
                            listOf(info.server, info.title, tlsSummary).filter { it.isNotBlank() }.joinToString(" · ")
                        }
                        21, 22, 23, 25, 110, 143, 554 -> {
                            readTextBanner(s)
                        }
                        else -> ""
                    }
                    WanPortResult(
                        port = port,
                        serviceName = svc,
                        isOpen = true,
                        latencyMs = latency,
                        banner = banner.ifBlank { "OPEN (TCP Handshake)" },
                        statusText = "OPEN"
                    )
                }
            } catch (e: Exception) {
                val msg = e.message?.lowercase().orEmpty()
                val status = if (msg.contains("refused")) "CLOSED_REFUSED" else "FILTERED_TIMEOUT"
                WanPortResult(
                    port = port,
                    serviceName = svc,
                    isOpen = false,
                    latencyMs = System.currentTimeMillis() - t0,
                    banner = "",
                    statusText = status
                )
            }
        }

    private fun readTextBanner(socket: Socket): String {
        return try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val buf = CharArray(256)
            val n = reader.read(buf)
            if (n > 0) String(buf, 0, n).replace(Regex("[\\r\\n]+"), " ").trim().take(120) else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun grabTlsSubject(host: String, port: Int): String {
        return try {
            val sf = LanProbeTlsContext.createTrustAllSocketFactory()
            (sf.createSocket(host, port) as SSLSocket).use { ssl ->
                ssl.soTimeout = 1500
                ssl.startHandshake()
                val cert = ssl.session.peerCertificates.firstOrNull() as? X509Certificate
                cert?.subjectX500Principal?.name?.take(80) ?: ""
            }
        } catch (_: Exception) {
            ""
        }
    }
}
