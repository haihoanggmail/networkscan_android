package com.example.engine

import com.example.core.AppInfo
import com.example.core.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

data class AppReleaseInfo(
    val tagName: String,
    val version: String,
    val htmlUrl: String,
    val apkUrl: String? = null,
    val expectedSha256: String? = null,
    val sha256SumsUrl: String? = null,
    val releaseNotes: String = ""
)

data class AppUpdateCheckResult(
    val hasUpdate: Boolean = false,
    val latestVersion: String = "",
    val releaseUrl: String = "",
    val apkUrl: String? = null,
    val expectedSha256: String? = null,
    val releaseNotes: String = "",
    val error: String = ""
)

object AppUpdater {
    const val AUTO_CHECK_INTERVAL_MS = 12L * 3600L * 1000L
    internal const val MAX_TEXT_BYTES = 2 * 1024 * 1024 // 2 MB
    internal const val MAX_REDIRECTS = 3

    fun shouldAutoCheck(lastCheckMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return lastCheckMillis <= 0L || (nowMillis - lastCheckMillis) >= AUTO_CHECK_INTERVAL_MS
    }

    fun isAllowedDownloadUrl(urlStr: String): Boolean {
        return try {
            val uri = URI(urlStr.trim())
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase() ?: return false
            host == "github.com" ||
                host.endsWith(".github.com") ||
                host == "githubusercontent.com" ||
                host.endsWith(".githubusercontent.com")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Compares semver strings (e.g. "v5.0.18" > "5.0.17"). Returns >0 if a > b, <0 if a < b, 0 if equal.
     */
    fun compareVersions(a: String, b: String): Int {
        val pa = normalizeVersionParts(a)
        val pb = normalizeVersionParts(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun normalizeVersionParts(raw: String): List<Int> {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        return clean.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
    }

    fun verifySha256(bytes: ByteArray, expectedHex: String): Boolean {
        val cleanExpected = expectedHex.trim().removePrefix("sha256:").lowercase()
        if (cleanExpected.length != 64) return false
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        return actual.equals(cleanExpected, ignoreCase = true)
    }

    fun parseSha256FromSumsText(sumsText: String, assetFileName: String): String? {
        for (line in sumsText.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("\\s+"))
            if (parts.size >= 2 && parts[0].length == 64) {
                val fileRef = parts[1].removePrefix("*").substringAfterLast('/')
                if (fileRef.equals(assetFileName, ignoreCase = true)) {
                    return parts[0].lowercase()
                }
            }
        }
        return null
    }

    fun parseReleaseJson(jsonText: String): AppReleaseInfo? {
        return try {
            val j = JSONObject(jsonText)
            val tag = j.optString("tag_name").trim()
            if (tag.isBlank()) return null
            val version = tag.removePrefix("v").removePrefix("V")
            val htmlUrl = j.optString("html_url").takeIf { isAllowedDownloadUrl(it) }
                ?: "https://github.com/haihoanggmail/scanip/releases/latest"
            val notes = j.optString("body").trim()

            val assets = j.optJSONArray("assets")
            val apkCandidates = mutableListOf<Triple<String, String, String?>>()
            var shaSumsUrl: String? = null

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.optString("name")
                    val dlUrl = a.optString("browser_download_url")
                    val digest = a.optString("digest").takeIf { it.isNotBlank() }
                    if (!isAllowedDownloadUrl(dlUrl)) continue
                    if (name.equals("SHA256SUMS.txt", ignoreCase = true)) {
                        shaSumsUrl = dlUrl
                    } else if (name.endsWith(".apk", ignoreCase = true)) {
                        apkCandidates += Triple(name, dlUrl, digest)
                    }
                }
            }

            // Prefer asset whose name contains NetworkScanner
            val chosenApk = apkCandidates.firstOrNull { it.first.contains("NetworkScanner", ignoreCase = true) }
                ?: apkCandidates.firstOrNull()

            AppReleaseInfo(
                tagName = tag,
                version = version,
                htmlUrl = htmlUrl,
                apkUrl = chosenApk?.second,
                expectedSha256 = chosenApk?.third?.removePrefix("sha256:")?.takeIf { it.length == 64 },
                sha256SumsUrl = shaSumsUrl,
                releaseNotes = notes
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun checkForUpdate(
        currentVersion: String = AppInfo.VERSION,
        apiUrl: String = AppInfo.GITHUB_RELEASES_API
    ): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isAllowedDownloadUrl(apiUrl)) {
            return@withContext AppUpdateCheckResult(error = "ERR_UNTRUSTED_HOST")
        }
        try {
            val jsonText = fetchText(apiUrl)
            val release = parseReleaseJson(jsonText)
                ?: return@withContext AppUpdateCheckResult(error = "ERR_INVALID_RELEASE_JSON")

            val newer = compareVersions(release.version, currentVersion) > 0
            var sha = release.expectedSha256
            if (newer && sha == null && release.sha256SumsUrl != null && release.apkUrl != null) {
                val apkFileName = release.apkUrl.substringAfterLast('/')
                runCatching { fetchText(release.sha256SumsUrl) }.getOrNull()?.let { sums ->
                    sha = parseSha256FromSumsText(sums, apkFileName)
                }
            }

            AppUpdateCheckResult(
                hasUpdate = newer,
                latestVersion = release.version,
                releaseUrl = release.htmlUrl,
                apkUrl = release.apkUrl,
                expectedSha256 = sha,
                releaseNotes = release.releaseNotes
            )
        } catch (e: Exception) {
            val safe = AppLogger.redact(e.message ?: e.javaClass.simpleName)
            AppUpdateCheckResult(error = safe)
        }
    }

    internal fun fetchText(
        urlStr: String,
        maxBytes: Int = MAX_TEXT_BYTES,
        maxRedirects: Int = MAX_REDIRECTS,
        urlValidator: (String) -> Boolean = ::isAllowedDownloadUrl
    ): String {
        var currentUrl = urlStr
        var redirects = 0
        while (true) {
            if (!urlValidator(currentUrl)) {
                throw SecurityException("ERR_UNTRUSTED_HOST")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", AppInfo.USER_AGENT)
            }
            try {
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    if (redirects >= maxRedirects) throw IllegalStateException("Too many redirects")
                    val location = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isBlank()) throw IllegalStateException("Missing redirect location")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val declaredLen = conn.contentLengthLong
                if (declaredLen > maxBytes) throw IllegalStateException("Response exceeds size limit")
                val baos = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                conn.inputStream.use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) throw IllegalStateException("Response exceeds size limit")
                        baos.write(buf, 0, read)
                    }
                }
                return baos.toString(Charsets.UTF_8.name())
            } finally {
                conn.disconnect()
            }
        }
    }
}
