package com.example.core

import android.util.Log

object AppLogger {
    private val secretPatterns = listOf(
        Regex("""xox[baprs]-[A-Za-z0-9\-]+"""),
        Regex("""bot\d+:[A-Za-z0-9_\-]+"""),
        Regex("""Bearer\s+[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE),
        Regex("""https://hooks\.[^\s"']+""", RegexOption.IGNORE_CASE),
        Regex("""https://(?:canary\.|ptb\.)?discord(?:app)?\.com/api(?:/v\d+)?/webhooks/[^\s"']+""", RegexOption.IGNORE_CASE),
        Regex("""https://[^\s/]+\.webhook\.office\.com/[^\s"']+""", RegexOption.IGNORE_CASE),
        Regex("""https://[^\s/]+/(?:webhook|webhooks|services)/[^\s"']+""", RegexOption.IGNORE_CASE)
    )

    private val querySecretRegex = Regex(
        """([?&](?:token|key|secret|apikey|api_key|webhook|access_token|auth)=)[^&\s"']+""",
        RegexOption.IGNORE_CASE
    )
    private val userInfoRegex = Regex("""(https?://[^/\s:@]+):[^@\s/]+@""", RegexOption.IGNORE_CASE)

    fun redact(input: String?): String {
        var out = input.orEmpty()
        for (p in secretPatterns) {
            out = p.replace(out, "[REDACTED]")
        }
        out = querySecretRegex.replace(out, "$1[REDACTED]")
        out = userInfoRegex.replace(out, "$1:[REDACTED]@")
        return out
    }

    fun info(tag: String, message: String) {
        try {
            Log.i("Hachihi/$tag", redact(message))
        } catch (_: Throwable) {
            // Ignored in plain JVM unit tests where android.util.Log is unmocked
        }
    }

    fun warn(tag: String, message: String) {
        try {
            Log.w("Hachihi/$tag", redact(message))
        } catch (_: Throwable) {
        }
    }

    fun error(tag: String, message: String) {
        try {
            Log.e("Hachihi/$tag", redact(message))
        } catch (_: Throwable) {
        }
    }
}
