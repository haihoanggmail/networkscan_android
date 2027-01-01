package com.example.engine

import android.content.Context
import android.os.Build
import com.example.R
import com.example.core.AppInfo
import com.example.core.AppLogger
import com.example.core.RiskAnalyzer
import com.example.core.RiskStrings
import com.example.model.AlertItem
import com.example.model.AlertLevel
import com.example.model.AppSettingsData
import com.example.model.DeviceInfo
import com.example.model.MonitorUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AlertChannelResult(
    val channel: String,
    val success: Boolean,
    val message: String
)

data class AlertStrings(
    val testMessageFmt: String = "Hachihi Network Scanner %1\$s: test alert from %2\$s",
    val noChannelEnabled: String = "No alert channels enabled (Slack / Telegram / Webhook).",
    val missingSlackCredentials: String = "Slack Bot Token and Channel ID are required.",
    val missingTelegramCredentials: String = "Telegram Bot Token and Chat ID are required.",
    val missingWebhookUrl: String = "Webhook URL is required.",
    val webhookHttpsRequired: String = "Webhook URL must start with https://",
    val channelSuccessFmt: String = "%1\$s: sent successfully.",
    val channelErrorFmt: String = "%1\$s: ERROR - %2\$s",
    val summaryHeader: String = "SYSTEM STATUS REPORT - HACHIHI SCANNER",
    val summaryBranchFmt: String = "Branch: %1\$s · Device: %2\$s · %3\$s",
    val summaryLanFmt: String = "1. LAN SCAN: %1\$d devices (%2\$d online)",
    val summarySecurityFmt: String = "2. SECURITY: %1\$d/100 · %2\$d risks",
    val summaryMonitorFmt: String = "3. IP MONITOR: %1\$s · Lost %2\$d/%3\$d",
    val summaryAlertsFmt: String = "4. SESSION ALERTS: %1\$d critical, %2\$d warnings",
    val csvCaptionFmt: String = "HACHIHI LAN Report (%1\$s)"
) {
    companion object {
        fun fromContext(context: Context): AlertStrings = AlertStrings(
            testMessageFmt = context.getString(R.string.alert_test_message),
            noChannelEnabled = context.getString(R.string.alert_no_channel_enabled),
            missingSlackCredentials = context.getString(R.string.alert_missing_slack),
            missingTelegramCredentials = context.getString(R.string.alert_missing_telegram),
            missingWebhookUrl = context.getString(R.string.alert_missing_webhook),
            webhookHttpsRequired = context.getString(R.string.alert_webhook_https_required),
            channelSuccessFmt = context.getString(R.string.alert_channel_success),
            channelErrorFmt = context.getString(R.string.alert_channel_error),
            summaryHeader = context.getString(R.string.admin_summary_header),
            summaryBranchFmt = context.getString(R.string.admin_summary_branch),
            summaryLanFmt = context.getString(R.string.admin_summary_lan),
            summarySecurityFmt = context.getString(R.string.admin_summary_security),
            summaryMonitorFmt = context.getString(R.string.admin_summary_monitor),
            summaryAlertsFmt = context.getString(R.string.admin_summary_alerts),
            csvCaptionFmt = context.getString(R.string.admin_csv_caption)
        )
    }
}

object AlertService {
    private val timeFmt = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
    private const val DEFAULT_SLACK_BASE = "https://slack.com/api"
    private const val DEFAULT_TELEGRAM_BASE = "https://api.telegram.org"

    suspend fun testChannels(
        settings: AppSettingsData,
        strings: AlertStrings = AlertStrings(),
        slackBaseUrl: String = DEFAULT_SLACK_BASE,
        telegramBaseUrl: String = DEFAULT_TELEGRAM_BASE
    ): Pair<Boolean, String> {
        val results = testChannelsDetailed(settings, strings, slackBaseUrl, telegramBaseUrl)
        if (results.isEmpty()) return false to strings.noChannelEnabled
        val anyOk = results.any { it.success }
        val summary = results.joinToString("\n") { it.message }
        return anyOk to summary
    }

    suspend fun testChannelsDetailed(
        settings: AppSettingsData,
        strings: AlertStrings = AlertStrings(),
        slackBaseUrl: String = DEFAULT_SLACK_BASE,
        telegramBaseUrl: String = DEFAULT_TELEGRAM_BASE
    ): List<AlertChannelResult> = withContext(Dispatchers.IO) {
        val msg = String.format(strings.testMessageFmt, AppInfo.VERSION, Build.MODEL ?: "Android")
        val list = mutableListOf<AlertChannelResult>()

        if (settings.slackEnabled) {
            val res = sendSlack(settings.slackBotToken, settings.slackChannelId, msg, strings, slackBaseUrl)
            list += if (res.isSuccess) {
                AlertChannelResult("Slack", true, String.format(strings.channelSuccessFmt, "Slack"))
            } else {
                val err = AppLogger.redact(res.exceptionOrNull()?.message ?: "unknown_error")
                AlertChannelResult("Slack", false, String.format(strings.channelErrorFmt, "Slack", err))
            }
        }
        if (settings.telegramEnabled) {
            val res = sendTelegram(settings.telegramBotToken, settings.telegramChatId, msg, strings, telegramBaseUrl)
            list += if (res.isSuccess) {
                AlertChannelResult("Telegram", true, String.format(strings.channelSuccessFmt, "Telegram"))
            } else {
                val err = AppLogger.redact(res.exceptionOrNull()?.message ?: "unknown_error")
                AlertChannelResult("Telegram", false, String.format(strings.channelErrorFmt, "Telegram", err))
            }
        }
        if (settings.webhookEnabled) {
            val res = sendWebhook(settings.webhookUrl, msg, strings)
            list += if (res.isSuccess) {
                AlertChannelResult("Webhook", true, String.format(strings.channelSuccessFmt, "Webhook"))
            } else {
                val err = AppLogger.redact(res.exceptionOrNull()?.message ?: "unknown_error")
                AlertChannelResult("Webhook", false, String.format(strings.channelErrorFmt, "Webhook", err))
            }
        }
        list
    }

    suspend fun sendSlack(
        token: String,
        channel: String,
        text: String,
        strings: AlertStrings = AlertStrings(),
        baseUrl: String = DEFAULT_SLACK_BASE
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanChannel = channel.trim()
        if (cleanToken.isBlank() || cleanChannel.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException(strings.missingSlackCredentials))
        }
        try {
            val endpoint = "${baseUrl.trimEnd('/')}/chat.postMessage"
            val payload = JSONObject().apply {
                put("channel", cleanChannel)
                put("text", text)
            }.toString()
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = readBodySafely(conn)
            conn.disconnect()
            if (code !in 200..299) {
                AppLogger.error("SLACK", "chat.postMessage failed http=$code channel=${maskChannel(cleanChannel)}")
                return@withContext Result.failure(IllegalStateException("HTTP $code"))
            }
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (json != null && !json.optBoolean("ok", false)) {
                val errCode = json.optString("error", "slack_error")
                AppLogger.error("SLACK", "chat.postMessage rejected error=$errCode channel=${maskChannel(cleanChannel)}")
                return@withContext Result.failure(IllegalStateException(errCode))
            }
            AppLogger.info("SLACK", "chat.postMessage ok channel=${maskChannel(cleanChannel)}")
            Result.success(Unit)
        } catch (e: Exception) {
            val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
            AppLogger.error("SLACK", "chat.postMessage exception=$safeMsg")
            Result.failure(IllegalStateException(safeMsg))
        }
    }

    /**
     * Slack modern 3-step file upload:
     * 1) files.getUploadURLExternal -> upload_url + file_id
     * 2) POST raw bytes to upload_url
     * 3) files.completeUploadExternal -> shares file to channel_id with initial_comment
     */
    suspend fun sendSlackFile(
        token: String,
        channel: String,
        fileName: String,
        bytes: ByteArray,
        comment: String = "",
        strings: AlertStrings = AlertStrings(),
        baseUrl: String = DEFAULT_SLACK_BASE
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanChannel = channel.trim()
        if (cleanToken.isBlank() || cleanChannel.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException(strings.missingSlackCredentials))
        }
        try {
            // Step 1: files.getUploadURLExternal (form-urlencoded per Slack API spec)
            val step1Url = "${baseUrl.trimEnd('/')}/files.getUploadURLExternal"
            val step1Body = "filename=${URLEncoder.encode(fileName, "UTF-8")}&length=${bytes.size}"
            val c1 = (URL(step1Url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            c1.outputStream.use { it.write(step1Body.toByteArray(Charsets.UTF_8)) }
            val code1 = c1.responseCode
            val body1 = readBodySafely(c1)
            c1.disconnect()
            if (code1 !in 200..299) {
                return@withContext Result.failure(IllegalStateException("getUploadURLExternal HTTP $code1"))
            }
            val j1 = JSONObject(body1)
            if (!j1.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j1.optString("error", "getUploadURLExternal_failed")))
            }
            val uploadUrl = j1.getString("upload_url")
            val fileId = j1.getString("file_id")

            // Step 2: Upload raw bytes to uploadUrl
            val c2 = (URL(uploadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10000
                readTimeout = 15000
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Content-Type", "application/octet-stream")
            }
            c2.outputStream.use { it.write(bytes) }
            val code2 = c2.responseCode
            c2.disconnect()
            if (code2 !in 200..299) {
                return@withContext Result.failure(IllegalStateException("upload_url HTTP $code2"))
            }

            // Step 3: files.completeUploadExternal
            val step3Url = "${baseUrl.trimEnd('/')}/files.completeUploadExternal"
            val step3Payload = JSONObject().apply {
                put("files", JSONArray().apply {
                    put(JSONObject().apply {
                        put("id", fileId)
                        put("title", fileName)
                    })
                })
                put("channel_id", cleanChannel)
                if (comment.isNotBlank()) put("initial_comment", comment)
            }.toString()
            val c3 = (URL(step3Url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Authorization", "Bearer $cleanToken")
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            c3.outputStream.use { it.write(step3Payload.toByteArray(Charsets.UTF_8)) }
            val code3 = c3.responseCode
            val body3 = readBodySafely(c3)
            c3.disconnect()
            if (code3 !in 200..299) {
                return@withContext Result.failure(IllegalStateException("completeUploadExternal HTTP $code3"))
            }
            val j3 = runCatching { JSONObject(body3) }.getOrNull()
            if (j3 != null && !j3.optBoolean("ok", false)) {
                return@withContext Result.failure(IllegalStateException(j3.optString("error", "completeUploadExternal_failed")))
            }
            AppLogger.info("SLACK", "file upload ok file=$fileName channel=${maskChannel(cleanChannel)}")
            Result.success(Unit)
        } catch (e: Exception) {
            val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
            AppLogger.error("SLACK", "file upload exception=$safeMsg")
            Result.failure(IllegalStateException(safeMsg))
        }
    }

    suspend fun sendTelegram(
        token: String,
        chatId: String,
        text: String,
        strings: AlertStrings = AlertStrings(),
        baseUrl: String = DEFAULT_TELEGRAM_BASE
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanChat = chatId.trim()
        if (cleanToken.isBlank() || cleanChat.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException(strings.missingTelegramCredentials))
        }
        try {
            val api = "${baseUrl.trimEnd('/')}/bot$cleanToken/sendMessage"
            val body = "chat_id=${URLEncoder.encode(cleanChat, "UTF-8")}&text=${URLEncoder.encode(text, "UTF-8")}"
            val conn = (URL(api).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val resp = readBodySafely(conn)
            conn.disconnect()
            if (code !in 200..299) {
                AppLogger.error("TELEGRAM", "sendMessage failed http=$code")
                return@withContext Result.failure(IllegalStateException("HTTP $code"))
            }
            val json = runCatching { JSONObject(resp) }.getOrNull()
            if (json != null && !json.optBoolean("ok", true)) {
                val errDesc = json.optString("description", "telegram_error")
                return@withContext Result.failure(IllegalStateException(AppLogger.redact(errDesc)))
            }
            AppLogger.info("TELEGRAM", "sendMessage ok")
            Result.success(Unit)
        } catch (e: Exception) {
            val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
            AppLogger.error("TELEGRAM", "sendMessage exception=$safeMsg")
            Result.failure(IllegalStateException(safeMsg))
        }
    }

    suspend fun sendTelegramDocument(
        token: String,
        chatId: String,
        fileName: String,
        bytes: ByteArray,
        caption: String = "",
        strings: AlertStrings = AlertStrings(),
        baseUrl: String = DEFAULT_TELEGRAM_BASE
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanChat = chatId.trim()
        if (cleanToken.isBlank() || cleanChat.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException(strings.missingTelegramCredentials))
        }
        try {
            val boundary = "----HachihiBoundary${UUID.randomUUID().toString().replace("-", "")}"
            val api = "${baseUrl.trimEnd('/')}/bot$cleanToken/sendDocument"
            val baos = ByteArrayOutputStream()
            fun writePart(header: String, data: ByteArray? = null) {
                baos.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
                baos.write(header.toByteArray(Charsets.UTF_8))
                if (data != null) {
                    baos.write(data)
                    baos.write("\r\n".toByteArray(Charsets.UTF_8))
                }
            }
            writePart("Content-Disposition: form-data; name=\"chat_id\"\r\n\r\n$cleanChat\r\n")
            if (caption.isNotBlank()) {
                writePart("Content-Disposition: form-data; name=\"caption\"\r\n\r\n$caption\r\n")
            }
            writePart(
                "Content-Disposition: form-data; name=\"document\"; filename=\"$fileName\"\r\nContent-Type: text/csv; charset=utf-8\r\n\r\n",
                bytes
            )
            baos.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            val payload = baos.toByteArray()

            val conn = (URL(api).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10000
                readTimeout = 15000
                setFixedLengthStreamingMode(payload.size)
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            conn.outputStream.use { it.write(payload) }
            val code = conn.responseCode
            val resp = readBodySafely(conn)
            conn.disconnect()
            if (code !in 200..299) {
                AppLogger.error("TELEGRAM", "sendDocument failed http=$code")
                return@withContext Result.failure(IllegalStateException("HTTP $code"))
            }
            val json = runCatching { JSONObject(resp) }.getOrNull()
            if (json != null && !json.optBoolean("ok", true)) {
                val errDesc = json.optString("description", "telegram_error")
                return@withContext Result.failure(IllegalStateException(AppLogger.redact(errDesc)))
            }
            AppLogger.info("TELEGRAM", "sendDocument ok file=$fileName")
            Result.success(Unit)
        } catch (e: Exception) {
            val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
            AppLogger.error("TELEGRAM", "sendDocument exception=$safeMsg")
            Result.failure(IllegalStateException(safeMsg))
        }
    }

    suspend fun sendWebhook(
        webhookUrl: String,
        text: String,
        strings: AlertStrings = AlertStrings(),
        allowInsecureForTest: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanUrl = webhookUrl.trim()
        if (cleanUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException(strings.missingWebhookUrl))
        }
        if (!allowInsecureForTest && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException(strings.webhookHttpsRequired))
        }
        try {
            val payload = JSONObject().apply {
                put("text", text)
                put("content", text)
            }.toString()
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                AppLogger.info("WEBHOOK", "POST ok")
                Result.success(Unit)
            } else {
                AppLogger.error("WEBHOOK", "POST failed http=$code")
                Result.failure(IllegalStateException("HTTP $code"))
            }
        } catch (e: Exception) {
            val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
            AppLogger.error("WEBHOOK", "POST exception=$safeMsg")
            Result.failure(IllegalStateException(safeMsg))
        }
    }

    fun buildAdminSummary(
        branch: String,
        devices: List<DeviceInfo>,
        alerts: List<AlertItem>,
        monitorState: MonitorUiState,
        strings: AlertStrings = AlertStrings(),
        riskStrings: RiskStrings = RiskStrings()
    ): String {
        val risks = RiskAnalyzer.analyze(devices, riskStrings)
        val score = RiskAnalyzer.score(risks)
        val sb = StringBuilder()
        sb.appendLine(strings.summaryHeader)
        sb.appendLine(String.format(strings.summaryBranchFmt, branch, Build.MODEL ?: "Android", timeFmt.format(Date())))
        sb.appendLine(String.format(strings.summaryLanFmt, devices.size, devices.count { it.status == "Online" }))
        sb.appendLine(String.format(strings.summarySecurityFmt, score, risks.size))
        if (monitorState.isRunning) {
            sb.appendLine(String.format(strings.summaryMonitorFmt, monitorState.targetIp, monitorState.lostCount, monitorState.sentCount))
        }
        val crit = alerts.count { it.level == AlertLevel.Critical }
        val warn = alerts.count { it.level == AlertLevel.Warning }
        sb.appendLine(String.format(strings.summaryAlertsFmt, crit, warn))
        return sb.toString()
    }

    suspend fun sendAdminSummaryWithCsv(
        settings: AppSettingsData,
        devices: List<DeviceInfo>,
        alerts: List<AlertItem>,
        monitorState: MonitorUiState,
        strings: AlertStrings = AlertStrings(),
        riskStrings: RiskStrings = RiskStrings(),
        exportStrings: ExportStrings = ExportStrings()
    ): Int = withContext(Dispatchers.IO) {
        val summary = buildAdminSummary(settings.branchName, devices, alerts, monitorState, strings, riskStrings)
        val csvBytes = ReportExporter.devicesCsvBytesWithBom(devices, exportStrings)
        val fileName = "hachihi_lan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}.csv"
        val caption = String.format(strings.csvCaptionFmt, settings.branchName)
        var sentCount = 0

        if (settings.slackEnabled) {
            val textOk = sendSlack(settings.slackBotToken, settings.slackChannelId, summary, strings).isSuccess
            val fileOk = if (devices.isNotEmpty()) {
                sendSlackFile(settings.slackBotToken, settings.slackChannelId, fileName, csvBytes, caption, strings).isSuccess
            } else true
            if (textOk && fileOk) sentCount++
        }
        if (settings.telegramEnabled) {
            val textOk = sendTelegram(settings.telegramBotToken, settings.telegramChatId, summary, strings).isSuccess
            val docOk = if (devices.isNotEmpty()) {
                sendTelegramDocument(settings.telegramBotToken, settings.telegramChatId, fileName, csvBytes, caption, strings).isSuccess
            } else true
            if (textOk && docOk) sentCount++
        }
        if (settings.webhookEnabled) {
            if (sendWebhook(settings.webhookUrl, summary, strings).isSuccess) sentCount++
        }
        sentCount
    }

    private fun readBodySafely(conn: HttpURLConnection): String {
        return try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun maskChannel(channel: String): String {
        val c = channel.trim()
        return if (c.length <= 4) "***" else "${c.take(1)}***${c.takeLast(4)}"
    }
}
