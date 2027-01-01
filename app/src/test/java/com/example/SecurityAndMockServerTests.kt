package com.example

import com.example.core.AppLogger
import com.example.core.ClipboardHelper
import com.example.core.DecryptResult
import com.example.core.SecretVault
import com.example.engine.AlertService
import com.example.engine.AppUpdater
import com.example.engine.OuiUpdater
import com.example.engine.PeriodicMonitorState
import com.example.engine.StorageRepository
import com.example.model.AppSettingsData
import com.example.model.SavedWifiNote
import com.example.service.LocalNotifier
import com.example.service.PeriodicDecision
import com.example.service.PeriodicMonitorEvaluator
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class SecurityAndMockServerTests {

    @Test
    fun secretVault_encryptsDecryptsAndMasksTokens() {
        val secret = "xoxb-123456-789012-supersecret"
        val enc = SecretVault.encrypt(secret)
        assertTrue(SecretVault.isEncrypted(enc))
        assertNotEquals(secret, enc)
        assertEquals(secret, SecretVault.decrypt(enc))
        assertEquals(DecryptResult.Ok(secret), SecretVault.decryptSafe(enc))
        assertEquals(DecryptResult.Empty, SecretVault.decryptSafe(""))
        assertEquals(DecryptResult.Ok("legacy-plain"), SecretVault.decryptSafe("legacy-plain"))
        assertEquals(DecryptResult.Failed, SecretVault.decryptSafe("ENC:v1:invalid_corrupted_payload"))
        assertEquals("legacy-plain", SecretVault.decrypt("legacy-plain"))
        assertEquals("••••••••cret", SecretVault.maskToken(secret))
    }

    @Test
    fun clipboardHelper_marksSensitiveClipsAndClearsOnlyMatchingSecret() {
        val sensitive = ClipboardHelper.buildClipData("OfficeWifi", "s3cr3t!", isSensitive = true)
        assertTrue(ClipboardHelper.isMarkedSensitive(sensitive.description))

        val normal = ClipboardHelper.buildClipData("IP", "192.168.1.1", isSensitive = false)
        assertFalse(ClipboardHelper.isMarkedSensitive(normal.description))

        val app = RuntimeEnvironment.getApplication()
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(sensitive)
        assertFalse(ClipboardHelper.clearIfMatches(cm, "different-secret"))
        assertEquals("s3cr3t!", cm.primaryClip?.getItemAt(0)?.text?.toString())
        assertTrue(ClipboardHelper.clearIfMatches(cm, "s3cr3t!"))
        assertFalse(cm.primaryClip?.getItemAt(0)?.text?.toString() == "s3cr3t!")
    }

    @Test
    fun clipboardHelper_marksSensitiveClipsAndClearsOnlyMatchingSecret() {
        val sensitive = ClipboardHelper.buildClipData("OfficeWifi", "s3cr3t!", isSensitive = true)
        assertTrue(ClipboardHelper.isMarkedSensitive(sensitive.description))

        val normal = ClipboardHelper.buildClipData("IP", "192.168.1.1", isSensitive = false)
        assertFalse(ClipboardHelper.isMarkedSensitive(normal.description))

        val app = RuntimeEnvironment.getApplication()
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(sensitive)
        assertFalse(ClipboardHelper.clearIfMatches(cm, "different-secret"))
        assertEquals("s3cr3t!", cm.primaryClip?.getItemAt(0)?.text?.toString())
        assertTrue(ClipboardHelper.clearIfMatches(cm, "s3cr3t!"))
        assertFalse(cm.primaryClip?.getItemAt(0)?.text?.toString() == "s3cr3t!")
    }

    @Test
    fun storageRepository_preservesUnreadableEncryptedSecretsAcrossUnrelatedSaves() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val dataDir = File(app.filesDir, "hachihi_data").apply { mkdirs() }
        File(dataDir, "settings.json").delete()
        File(dataDir, "saved_wifi_notes.json").delete()
        SecretVault.resetFallbackKeyForTest()

        val repo1 = StorageRepository(app)
        assertTrue(
            repo1.saveSettings(
                AppSettingsData(
                    branchName = "HQ",
                    telegramBotToken = "12345:secretTg",
                    webhookUrl = "https://hooks.example.com/abc"
                )
            )
        )
        repo1.saveWifiNotes(
            listOf(
                SavedWifiNote(ssid = "OfficeWifi", password = "super-wifi-password")
            )
        )
        val originalSettingsJson = File(dataDir, "settings.json").readText()
        val originalWifiJson = File(dataDir, "saved_wifi_notes.json").readText()

        // Simulate Android Keystore key rotation / permanent invalidation
        SecretVault.resetFallbackKeyForTest()

        val repo2 = StorageRepository(app)
        val detailed = repo2.loadSettingsDetailed()
        assertTrue(detailed.hasDecryptError)
        assertTrue(detailed.decryptErrorFields.contains("telegramBotToken"))
        assertTrue(detailed.decryptErrorFields.contains("webhookUrl"))
        assertEquals("", detailed.settings.telegramBotToken)

        // Saving an unrelated preference must NOT overwrite unreadable ciphertexts with ""
        repo2.saveSettings(detailed.settings.copy(branchName = "Branch-2"))
        val updatedSettingsJson = File(dataDir, "settings.json").readText()
        assertTrue(updatedSettingsJson.contains("Branch-2"))
        assertTrue(updatedSettingsJson.contains("ENC:v1:"))
        assertEquals(
            org.json.JSONObject(originalSettingsJson).getString("telegramBotToken"),
            org.json.JSONObject(updatedSettingsJson).getString("telegramBotToken")
        )

        val wifiNotes = repo2.loadSavedWifiNotes()
        assertEquals(1, wifiNotes.size)
        assertTrue(wifiNotes[0].decryptFailed)
        assertTrue(wifiNotes[0].rawEncryptedPassword.startsWith("ENC:v1:"))
        repo2.saveWifiNotes(wifiNotes)
        val updatedWifiJson = File(dataDir, "saved_wifi_notes.json").readText()
        assertEquals(
            org.json.JSONArray(originalWifiJson).getJSONObject(0).getString("password"),
            org.json.JSONArray(updatedWifiJson).getJSONObject(0).getString("password")
        )
    }

    @Test
    fun appLogger_redactsSlackTelegramBearerAndWebhookSecrets() {
        val raw = "Failed xoxb-999-abc and bot12345:AA_BB-cc with Bearer my.jwt.tok at " +
            "https://hooks.slack.com/services/T1/B2/X3 " +
            "https://discord.com/api/webhooks/111/secretDiscord " +
            "https://acme.webhook.office.com/webhookb2/team123/IncomingWebhook/secretTeams " +
            "https://admin:pass123@router.local/webhook/abc999?token=tokVal&api_key=keyVal"
        val clean = AppLogger.redact(raw)
        assertFalse(clean.contains("xoxb-"))
        assertFalse(clean.contains("AA_BB-cc"))
        assertFalse(clean.contains("my.jwt.tok"))
        assertFalse(clean.contains("hooks.slack.com/services"))
        assertFalse(clean.contains("secretDiscord"))
        assertFalse(clean.contains("secretTeams"))
        assertFalse(clean.contains("pass123"))
        assertFalse(clean.contains("abc999"))
        assertFalse(clean.contains("tokVal"))
        assertFalse(clean.contains("keyVal"))
    }

    @Test
    fun alertService_slackPostAndThreeStepFileUpload_workAgainstMockHttpServer() = runBlocking {
        val paths = CopyOnWriteArrayList<String>()
        val bodies = CopyOnWriteArrayList<String>()
        var uploadedBytes = ByteArray(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"

        server.createContext("/chat.postMessage") { ex ->
            val req = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            paths += "/chat.postMessage"
            bodies += req
            val resp = if (req.contains("FAIL_ME")) """{"ok":false,"error":"invalid_auth"}""" else """{"ok":true}"""
            ex.sendResponseHeaders(200, resp.toByteArray().size.toLong())
            ex.responseBody.use { it.write(resp.toByteArray()) }
        }
        server.createContext("/files.getUploadURLExternal") { ex ->
            paths += "/files.getUploadURLExternal"
            bodies += ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val resp = """{"ok":true,"upload_url":"$baseUrl/upload_bin","file_id":"F12345"}"""
            ex.sendResponseHeaders(200, resp.toByteArray().size.toLong())
            ex.responseBody.use { it.write(resp.toByteArray()) }
        }
        server.createContext("/upload_bin") { ex ->
            paths += "/upload_bin"
            uploadedBytes = ex.requestBody.readBytes()
            val resp = "OK"
            ex.sendResponseHeaders(200, resp.toByteArray().size.toLong())
            ex.responseBody.use { it.write(resp.toByteArray()) }
        }
        server.createContext("/files.completeUploadExternal") { ex ->
            paths += "/files.completeUploadExternal"
            bodies += ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val resp = """{"ok":true}"""
            ex.sendResponseHeaders(200, resp.toByteArray().size.toLong())
            ex.responseBody.use { it.write(resp.toByteArray()) }
        }
        server.start()

        try {
            val token = "xoxb-test-token-1234"
            val okPost = AlertService.sendSlack(token, "C012345", "Hello", baseUrl = baseUrl)
            assertTrue(okPost.isSuccess)

            val failPost = AlertService.sendSlack(token, "C012345", "FAIL_ME", baseUrl = baseUrl)
            assertTrue(failPost.isFailure)
            assertFalse(failPost.exceptionOrNull()?.message.orEmpty().contains(token))

            val csv = "IP,MAC\n192.168.1.1,00:11:22:33:44:55".toByteArray()
            val fileRes = AlertService.sendSlackFile(
                token = token,
                channel = "C012345",
                fileName = "lan.csv",
                bytes = csv,
                comment = "CSV Report",
                baseUrl = baseUrl
            )
            assertTrue(fileRes.isSuccess)
            assertTrue(paths.contains("/files.getUploadURLExternal"))
            assertTrue(paths.contains("/upload_bin"))
            assertTrue(paths.contains("/files.completeUploadExternal"))
            assertEquals(csv.toList(), uploadedBytes.toList())
            assertTrue(bodies.last().contains("C012345"))
            assertTrue(bodies.last().contains("CSV Report"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun alertService_telegramDocumentAndWebhook_sendProperPayloads_andRejectPlainHttpWebhook() = runBlocking {
        var telegramBody = ""
        var webhookBody = ""
        val token = "123456:ABC_DEF-ghi"
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"

        server.createContext("/bot$token/sendDocument") { ex ->
            telegramBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val resp = """{"ok":true}"""
            ex.sendResponseHeaders(200, resp.toByteArray().size.toLong())
            ex.responseBody.use { it.write(resp.toByteArray()) }
        }
        server.createContext("/webhook") { ex ->
            webhookBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            ex.sendResponseHeaders(204, -1)
        }
        server.start()

        try {
            val tg = AlertService.sendTelegramDocument(
                token = token,
                chatId = "-100999",
                fileName = "devices.csv",
                bytes = "IP,MAC\n10.0.0.1,AA:BB:CC:DD:EE:FF".toByteArray(),
                caption = "Hachihi",
                baseUrl = baseUrl
            )
            assertTrue(tg.isSuccess)
            assertTrue(telegramBody.contains("filename=\"devices.csv\""))
            assertTrue(telegramBody.contains("name=\"chat_id\""))
            assertTrue(telegramBody.contains("-100999"))

            val wh = AlertService.sendWebhook("$baseUrl/webhook", "Router down", allowInsecureForTest = true)
            assertTrue(wh.isSuccess)
            assertTrue(webhookBody.contains("\"text\":\"Router down\""))
            assertTrue(webhookBody.contains("\"content\":\"Router down\""))

            val insecureRejected = AlertService.sendWebhook("http://192.168.1.10/webhook", "Router down")
            assertTrue(insecureRejected.isFailure)
            assertTrue(insecureRejected.exceptionOrNull()?.message?.contains("https", ignoreCase = true) == true)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun appUpdater_fetchText_enforcesRedirectHostValidationAndSizeLimit() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"

        server.createContext("/ok_redirect") { ex ->
            ex.responseHeaders.add("Location", "$baseUrl/target")
            ex.sendResponseHeaders(302, -1)
        }
        server.createContext("/target") { ex ->
            val body = """{"tag_name":"v5.0.18"}""".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/evil_redirect") { ex ->
            ex.responseHeaders.add("Location", "https://evil.example.com/release.json")
            ex.sendResponseHeaders(302, -1)
        }
        server.createContext("/loop") { ex ->
            ex.responseHeaders.add("Location", "$baseUrl/loop")
            ex.sendResponseHeaders(302, -1)
        }
        server.createContext("/large") { ex ->
            val body = "A".repeat(2048).toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val localOnlyValidator: (String) -> Boolean = { it.startsWith(baseUrl) }
            val ok = AppUpdater.fetchText("$baseUrl/ok_redirect", urlValidator = localOnlyValidator)
            assertTrue(ok.contains("v5.0.18"))

            val evilErr = runCatching {
                AppUpdater.fetchText("$baseUrl/evil_redirect", urlValidator = localOnlyValidator)
            }.exceptionOrNull()
            assertTrue(evilErr is SecurityException)

            val loopErr = runCatching {
                AppUpdater.fetchText("$baseUrl/loop", maxRedirects = 2, urlValidator = localOnlyValidator)
            }.exceptionOrNull()
            assertTrue(loopErr is IllegalStateException)

            val sizeErr = runCatching {
                AppUpdater.fetchText("$baseUrl/large", maxBytes = 512, urlValidator = localOnlyValidator)
            }.exceptionOrNull()
            assertTrue(sizeErr is IllegalStateException)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun ouiUpdater_updateAll_preservesExistingIeeeFileOnTruncatedDownloadAndSkipsUnchangedCustom() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val dataDir = File(app.filesDir, "hachihi_data").apply { mkdirs() }
        val ieeeFile = File(dataDir, "oui_ieee.csv")
        val sentinel = "MA-L,AABBCC,SentinelVendor,Addr\n"
        ieeeFile.writeText(sentinel)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        server.createContext("/ieee.csv") { ex ->
            val body = "MA-L,001122,SmallA,Addr\nMA-L,001123,SmallB,Addr\n".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/custom.csv") { ex ->
            val body = "MA-L,DDEEFF,CustomVendor,Addr\n".toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val first = OuiUpdater.updateAll(
                context = app,
                allowMetered = true,
                ieeeUrl = "$baseUrl/ieee.csv",
                githubUrl = "$baseUrl/custom.csv",
                urlValidator = { it.startsWith(baseUrl) }
            )
            assertFalse(first.ieeeOk)
            assertTrue(first.customOk)
            assertEquals(sentinel, ieeeFile.readText())
            assertTrue(first.customSha256.isNotBlank())

            val second = OuiUpdater.updateAll(
                context = app,
                existingCustomSha256 = first.customSha256,
                allowMetered = true,
                ieeeUrl = "$baseUrl/ieee.csv",
                githubUrl = "$baseUrl/custom.csv",
                urlValidator = { it.startsWith(baseUrl) }
            )
            assertFalse(second.ieeeOk)
            assertTrue(second.customOk)
            assertTrue(second.alreadyLatest)
            assertFalse(second.updated)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun periodicMonitorEvaluator_enforcesWifiAnchorTransitionsAndCooldown() {
        val init = PeriodicMonitorState()

        val cellular = PeriodicMonitorEvaluator.evaluate(
            isWifi = false,
            currentGatewayIp = "10.0.0.1",
            currentSsid = "",
            anchorGatewayIp = "192.168.1.1",
            anchorSsid = "HomeWifi",
            isReachable = false,
            prevState = init,
            nowMillis = 1_000L
        )
        assertEquals(PeriodicDecision.SKIP_NOT_WIFI, cellular.decision)

        val wrongNet = PeriodicMonitorEvaluator.evaluate(
            isWifi = true,
            currentGatewayIp = "172.16.0.1",
            currentSsid = "CafeWifi",
            anchorGatewayIp = "192.168.1.1",
            anchorSsid = "HomeWifi",
            isReachable = false,
            prevState = init,
            nowMillis = 2_000L
        )
        assertEquals(PeriodicDecision.SKIP_WRONG_NETWORK, wrongNet.decision)

        val firstOffline = PeriodicMonitorEvaluator.evaluate(
            isWifi = true,
            currentGatewayIp = "192.168.1.1",
            currentSsid = "HomeWifi",
            anchorGatewayIp = "192.168.1.1",
            anchorSsid = "HomeWifi",
            isReachable = false,
            prevState = init,
            nowMillis = 10_000L
        )
        assertEquals(PeriodicDecision.ALERT_OFFLINE, firstOffline.decision)
        assertTrue(firstOffline.nextState.wasOffline)

        val withinCooldown = PeriodicMonitorEvaluator.evaluate(
            isWifi = true,
            currentGatewayIp = "192.168.1.1",
            currentSsid = "HomeWifi",
            anchorGatewayIp = "192.168.1.1",
            anchorSsid = "HomeWifi",
            isReachable = false,
            prevState = firstOffline.nextState,
            nowMillis = 10_000L + 5 * 60_000L
        )
        assertEquals(PeriodicDecision.STILL_OFFLINE_COOLDOWN, withinCooldown.decision)

        val recovered = PeriodicMonitorEvaluator.evaluate(
            isWifi = true,
            currentGatewayIp = "192.168.1.1",
            currentSsid = "HomeWifi",
            anchorGatewayIp = "192.168.1.1",
            anchorSsid = "HomeWifi",
            isReachable = true,
            prevState = withinCooldown.nextState,
            nowMillis = 10_000L + 10 * 60_000L
        )
        assertEquals(PeriodicDecision.ALERT_RECOVERED, recovered.decision)
        assertFalse(recovered.nextState.wasOffline)

        val steadyOnline = PeriodicMonitorEvaluator.evaluate(
            isWifi = true,
            currentGatewayIp = "192.168.1.1",
            currentSsid = "HomeWifi",
            anchorGatewayIp = "192.168.1.1",
            anchorSsid = "HomeWifi",
            isReachable = true,
            prevState = recovered.nextState,
            nowMillis = 10_000L + 20 * 60_000L
        )
        assertEquals(PeriodicDecision.NO_CHANGE_ONLINE, steadyOnline.decision)
    }

    @Test
    fun appUpdater_and_ouiUpdater_and_localNotifier_validation() {
        assertTrue(AppUpdater.compareVersions("v5.0.18", "5.0.17") > 0)
        assertEquals(0, AppUpdater.compareVersions("5.0.17", "v5.0.17"))
        assertTrue(AppUpdater.compareVersions("5.0.16", "5.0.17") < 0)

        assertTrue(AppUpdater.isAllowedDownloadUrl("https://github.com/haihoanggmail/scanip/releases/latest"))
        assertTrue(AppUpdater.isAllowedDownloadUrl("https://objects.githubusercontent.com/file.apk"))
        assertFalse(AppUpdater.isAllowedDownloadUrl("http://github.com/file.apk"))
        assertFalse(AppUpdater.isAllowedDownloadUrl("https://evil.example.com/file.apk"))

        val payload = "hachihi-release-artifact".toByteArray()
        val expectedHex = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        assertTrue(AppUpdater.verifySha256(payload, expectedHex))
        assertFalse(AppUpdater.verifySha256(payload, "0".repeat(64)))

        val parsedSha = AppUpdater.parseSha256FromSumsText(
            "$expectedHex  HachihiNetworkScanner-5.0.18.apk\n",
            "HachihiNetworkScanner-5.0.18.apk"
        )
        assertEquals(expectedHex, parsedSha)

        val rel = AppUpdater.parseReleaseJson(
            """
            {
              "tag_name": "v5.0.18",
              "html_url": "https://github.com/haihoanggmail/scanip/releases/tag/v5.0.18",
              "body": "Bug fixes",
              "assets": [
                {"name": "HachihiNetworkScanner-5.0.18.apk", "browser_download_url": "https://github.com/haihoanggmail/scanip/releases/download/v5.0.18/HachihiNetworkScanner-5.0.18.apk", "digest": "sha256:$expectedHex"},
                {"name": "evil.apk", "browser_download_url": "https://evil.example.com/evil.apk"}
              ]
            }
            """.trimIndent()
        )
        assertEquals("5.0.18", rel?.version)
        assertEquals(expectedHex, rel?.expectedSha256)
        assertTrue(rel?.apkUrl?.contains("github.com") == true)

        assertTrue(AppUpdater.shouldAutoCheck(0L, 1000L))
        assertFalse(AppUpdater.shouldAutoCheck(1000L, 2000L))
        assertTrue(AppUpdater.shouldAutoCheck(1000L, 1000L + AppUpdater.AUTO_CHECK_INTERVAL_MS))

        assertTrue(OuiUpdater.isAllowedHttpsUrl("https://standards-oui.ieee.org/oui/oui.csv"))
        assertFalse(OuiUpdater.isAllowedHttpsUrl("http://standards-oui.ieee.org/oui/oui.csv"))
        assertTrue(OuiUpdater.looksLikeValidOuiCsv("MA-L,001122,Vendor A,Addr\n".toByteArray(), 1))

        assertTrue(LocalNotifier.shouldEmit("test_key", nowMs = 1_000L, cooldownMs = 60_000L))
        assertFalse(LocalNotifier.shouldEmit("test_key", nowMs = 30_000L, cooldownMs = 60_000L))
        assertTrue(LocalNotifier.shouldEmit("test_key", nowMs = 62_000L, cooldownMs = 60_000L))
    }
}
