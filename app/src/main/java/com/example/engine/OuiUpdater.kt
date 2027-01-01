package com.example.engine

import android.content.Context
import com.example.core.AppInfo
import com.example.core.AppLogger
import com.example.core.DeviceClassifier
import com.example.core.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

data class OuiUpdateOutcome(
    val updated: Boolean = false,
    val alreadyLatest: Boolean = false,
    val requiresMeteredConsent: Boolean = false,
    val ieeeOk: Boolean = false,
    val customOk: Boolean = false,
    val totalEntries: Int = 0,
    val customSha256: String = "",
    val errorSummary: String = ""
)

object OuiUpdater {
    internal const val MAX_DOWNLOAD_BYTES = 25 * 1024 * 1024 // 25 MB
    internal const val DEFAULT_IEEE_MIN_ROWS = 10_000
    private const val MAX_REDIRECTS = 3

    fun isAllowedHttpsUrl(urlStr: String): Boolean {
        return try {
            val uri = URI(urlStr.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun updateAll(
        context: Context,
        existingCustomSha256: String = "",
        allowMetered: Boolean = false,
        ieeeUrl: String = AppInfo.IEEE_OUI_URL,
        githubUrl: String = AppInfo.GITHUB_OUI_URL,
        ieeeMinRows: Int = DEFAULT_IEEE_MIN_ROWS,
        urlValidator: (String) -> Boolean = ::isAllowedHttpsUrl
    ): OuiUpdateOutcome = withContext(Dispatchers.IO) {
        if (!allowMetered && NetworkUtils.isMeteredConnection(context)) {
            return@withContext OuiUpdateOutcome(requiresMeteredConsent = true)
        }

        val dataDir = File(context.filesDir, "hachihi_data").apply { mkdirs() }
        var ieeeOk = false
        var customOk = false
        var anyWritten = false
        var newCustomSha = existingCustomSha256
        val errors = mutableListOf<String>()

        // 1. IEEE official oui.csv
        if (urlValidator(ieeeUrl)) {
            try {
                val bytes = downloadBytes(ieeeUrl, timeoutMs = 15000, urlValidator = urlValidator)
                if (looksLikeValidOuiCsv(bytes, minRows = ieeeMinRows)) {
                    writeAtomically(File(dataDir, "oui_ieee.csv"), bytes)
                    ieeeOk = true
                    anyWritten = true
                } else {
                    errors += "IEEE: invalid or truncated CSV"
                }
            } catch (e: Exception) {
                errors += "IEEE: ${AppLogger.redact(e.message ?: e.javaClass.simpleName)}"
            }
        } else {
            errors += "IEEE: HTTPS required"
        }

        // 2. GitHub custom oui.csv (compared by SHA-256)
        var customUnchanged = false
        if (urlValidator(githubUrl)) {
            try {
                val bytes = downloadBytes(githubUrl, timeoutMs = 10000, urlValidator = urlValidator)
                if (looksLikeValidOuiCsv(bytes, minRows = 1)) {
                    val sha = sha256Hex(bytes)
                    if (sha.equals(existingCustomSha256, ignoreCase = true) && File(dataDir, "oui_custom.csv").exists()) {
                        customUnchanged = true
                        customOk = true
                    } else {
                        writeAtomically(File(dataDir, "oui_custom.csv"), bytes)
                        newCustomSha = sha
                        customOk = true
                        anyWritten = true
                    }
                } else {
                    errors += "GitHub OUI: invalid CSV"
                }
            } catch (e: Exception) {
                errors += "GitHub OUI: ${AppLogger.redact(e.message ?: e.javaClass.simpleName)}"
            }
        } else {
            errors += "GitHub OUI: HTTPS required"
        }

        val count = if (anyWritten) {
            DeviceClassifier.reload(context)
        } else {
            DeviceClassifier.ensureLoaded(context)
            DeviceClassifier.loadedCount()
        }

        OuiUpdateOutcome(
            updated = anyWritten,
            alreadyLatest = customUnchanged && !anyWritten,
            ieeeOk = ieeeOk,
            customOk = customOk,
            totalEntries = count,
            customSha256 = newCustomSha,
            errorSummary = errors.joinToString("; ")
        )
    }

    internal fun writeAtomically(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw IllegalStateException("Missing parent directory")
        parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    internal fun looksLikeValidOuiCsv(bytes: ByteArray, minRows: Int): Boolean {
        if (bytes.isEmpty()) return false
        var validCount = 0
        bytes.inputStream().bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (DeviceClassifier.parseCsvPrefixAndVendor(line) != null) {
                    validCount++
                    if (validCount >= minRows) return true
                }
            }
        }
        return false
    }

    internal fun downloadBytes(
        urlStr: String,
        timeoutMs: Int,
        maxBytes: Int = MAX_DOWNLOAD_BYTES,
        urlValidator: (String) -> Boolean = ::isAllowedHttpsUrl
    ): ByteArray {
        var currentUrl = urlStr
        var redirects = 0
        while (true) {
            if (!urlValidator(currentUrl)) throw IllegalStateException("HTTPS required")
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", AppInfo.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    if (redirects >= MAX_REDIRECTS) throw IllegalStateException("Too many redirects")
                    val location = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isBlank()) throw IllegalStateException("Missing redirect location")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val declaredLen = conn.contentLengthLong
                if (declaredLen > maxBytes) throw IllegalStateException("File exceeds size limit")
                val baos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                conn.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) throw IllegalStateException("File exceeds size limit")
                        baos.write(buf, 0, read)
                    }
                }
                return baos.toByteArray()
            } finally {
                conn.disconnect()
            }
        }
    }
}
