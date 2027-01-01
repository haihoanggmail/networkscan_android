package com.example.protocol

import com.example.model.SslCertInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SSLSocket

object SslCertificateInspector {
    private val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)

    suspend fun inspect(host: String, port: Int = 443, timeoutMs: Int = 3500): SslCertInfo =
        withContext(Dispatchers.IO) {
            try {
                val sf = LanProbeTlsContext.createTrustAllSocketFactory()
                (sf.createSocket() as SSLSocket).use { ssl ->
                    ssl.connect(InetSocketAddress(host, port), timeoutMs)
                    ssl.soTimeout = timeoutMs
                    ssl.startHandshake()
                    val cert = ssl.session.peerCertificates.firstOrNull() as? X509Certificate
                        ?: return@withContext SslCertInfo(isSuccess = false, errorMessage = "NO_X509_CERT")
                    val now = Date()
                    val diffDays = ((cert.notAfter.time - now.time) / 86_400_000L).toInt()
                    val sans = mutableListOf<String>()
                    cert.subjectAlternativeNames?.forEach { entry ->
                        if (entry.size >= 2) {
                            sans.add(entry[1]?.toString().orEmpty())
                        }
                    }
                    val subject = cert.subjectX500Principal.name
                    val issuer = cert.issuerX500Principal.name
                    SslCertInfo(
                        isSuccess = true,
                        subject = subject,
                        issuer = issuer,
                        validFrom = dateFormat.format(cert.notBefore),
                        validTo = dateFormat.format(cert.notAfter),
                        daysRemaining = diffDays,
                        isSelfSigned = subject == issuer,
                        sanList = sans.filter { it.isNotBlank() }
                    )
                }
            } catch (e: Exception) {
                SslCertInfo(
                    isSuccess = false,
                    errorMessage = e.message ?: "TLS_ERROR"
                )
            }
        }
}
