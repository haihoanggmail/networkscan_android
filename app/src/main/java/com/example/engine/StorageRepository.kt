package com.example.engine

import android.content.Context
import com.example.core.AppLogger
import com.example.core.DecryptResult
import com.example.core.SecretVault
import com.example.model.AppSettingsData
import com.example.model.AssetInfo
import com.example.model.BaselineEntry
import com.example.model.DeviceInfo
import com.example.model.MacSource
import com.example.model.NetworkBaseline
import com.example.model.SavedWifiNote
import com.example.model.ScanSnapshot
import com.example.model.SpeedResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SettingsLoadResult(
    val settings: AppSettingsData = AppSettingsData(),
    val decryptErrorFields: Set<String> = emptySet()
) {
    val hasDecryptError: Boolean get() = decryptErrorFields.isNotEmpty()
}

data class PeriodicMonitorState(
    val wasOffline: Boolean = false,
    val lastAlertMillis: Long = 0L
)

class StorageRepository(private val context: Context) {
    private val dataDir: File by lazy {
        File(context.filesDir, "hachihi_data").apply { mkdirs() }
    }

    @Volatile
    private var preservedRawSecrets: Map<String, String> = emptyMap()

    private fun readJsonText(fileName: String): String? {
        val f = File(dataDir, fileName)
        return if (f.exists()) f.readText(Charsets.UTF_8) else null
    }

    private fun writeJsonText(fileName: String, content: String) {
        File(dataDir, fileName).writeText(content, Charsets.UTF_8)
    }

    suspend fun loadSettings(): AppSettingsData = loadSettingsDetailed().settings

    suspend fun loadSettingsDetailed(): SettingsLoadResult = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("settings.json") ?: return@withContext SettingsLoadResult()
            val j = JSONObject(txt)
            val rawTg = j.optString("telegramBotToken", "")
            val rawSlack = j.optString("slackBotToken", "")
            val rawWebhook = j.optString("webhookUrl", "")
            val needsMigration = listOf(rawTg, rawSlack, rawWebhook).any { it.isNotBlank() && !SecretVault.isEncrypted(it) }

            val failedFields = linkedSetOf<String>()
            val preserved = mutableMapOf<String, String>()

            fun unwrapSecret(field: String, raw: String): String {
                return when (val r = SecretVault.decryptSafe(raw)) {
                    is DecryptResult.Ok -> r.value
                    is DecryptResult.Empty -> ""
                    is DecryptResult.Failed -> {
                        failedFields += field
                        preserved[field] = raw
                        ""
                    }
                }
            }

            val loaded = AppSettingsData(
                language = j.optString("language", "vi"),
                branchName = j.optString("branchName", "HQ"),
                telegramEnabled = j.optBoolean("telegramEnabled", false),
                telegramBotToken = unwrapSecret("telegramBotToken", rawTg),
                telegramChatId = j.optString("telegramChatId", ""),
                slackEnabled = j.optBoolean("slackEnabled", false),
                slackBotToken = unwrapSecret("slackBotToken", rawSlack),
                slackChannelId = j.optString("slackChannelId", ""),
                webhookEnabled = j.optBoolean("webhookEnabled", false),
                webhookUrl = unwrapSecret("webhookUrl", rawWebhook),
                alertOnOffline = j.optBoolean("alertOnOffline", true),
                alertOnUnknownDevice = j.optBoolean("alertOnUnknownDevice", true),
                alertOnWeakWifi = j.optBoolean("alertOnWeakWifi", true),
                periodicMonitorEnabled = j.optBoolean("periodicMonitorEnabled", false),
                periodicAnchorGatewayIp = j.optString("periodicAnchorGatewayIp", ""),
                periodicAnchorSsid = j.optString("periodicAnchorSsid", ""),
                ouiAutoUpdateEnabled = j.optBoolean("ouiAutoUpdateEnabled", true),
                appAutoUpdateEnabled = j.optBoolean("appAutoUpdateEnabled", true),
                lastAppUpdateCheckMillis = j.optLong("lastAppUpdateCheckMillis", 0L),
                ouiSha256 = j.optString("ouiSha256", ""),
                hasAcceptedDisclaimer = j.optBoolean("hasAcceptedDisclaimer", false),
                manualPrimaryRouterIp = j.optString("manualPrimaryRouterIp", "")
            )
            preservedRawSecrets = preserved
            if (needsMigration && failedFields.isEmpty()) {
                AppLogger.info("VAULT", "Migrated legacy plaintext settings to Keystore AES-GCM")
                saveSettings(loaded)
            }
            SettingsLoadResult(loaded, failedFields)
        } catch (_: Exception) {
            SettingsLoadResult()
        }
    }

    suspend fun saveSettings(s: AppSettingsData): Boolean = withContext(Dispatchers.IO) {
        val nextPreserved = preservedRawSecrets.toMutableMap()
        var allEncrypted = true

        fun encodeSecret(field: String, plain: String): String {
            if (plain.isNotBlank()) {
                val enc = SecretVault.encryptResult(plain)
                if (enc.isSuccess) {
                    nextPreserved.remove(field)
                    return enc.getOrThrow()
                }
                allEncrypted = false
                return nextPreserved[field].orEmpty()
            }
            return nextPreserved[field].orEmpty()
        }

        val j = JSONObject().apply {
            put("language", s.language)
            put("branchName", s.branchName)
            put("telegramEnabled", s.telegramEnabled)
            put("telegramBotToken", encodeSecret("telegramBotToken", s.telegramBotToken))
            put("telegramChatId", s.telegramChatId)
            put("slackEnabled", s.slackEnabled)
            put("slackBotToken", encodeSecret("slackBotToken", s.slackBotToken))
            put("slackChannelId", s.slackChannelId)
            put("webhookEnabled", s.webhookEnabled)
            put("webhookUrl", encodeSecret("webhookUrl", s.webhookUrl))
            put("alertOnOffline", s.alertOnOffline)
            put("alertOnUnknownDevice", s.alertOnUnknownDevice)
            put("alertOnWeakWifi", s.alertOnWeakWifi)
            put("periodicMonitorEnabled", s.periodicMonitorEnabled)
            put("periodicAnchorGatewayIp", s.periodicAnchorGatewayIp)
            put("periodicAnchorSsid", s.periodicAnchorSsid)
            put("ouiAutoUpdateEnabled", s.ouiAutoUpdateEnabled)
            put("appAutoUpdateEnabled", s.appAutoUpdateEnabled)
            put("lastAppUpdateCheckMillis", s.lastAppUpdateCheckMillis)
            put("ouiSha256", s.ouiSha256)
            put("hasAcceptedDisclaimer", s.hasAcceptedDisclaimer)
            put("manualPrimaryRouterIp", s.manualPrimaryRouterIp)
        }
        preservedRawSecrets = nextPreserved
        writeJsonText("settings.json", j.toString())
        allEncrypted
    }

    suspend fun loadPeriodicMonitorState(): PeriodicMonitorState = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("periodic_monitor_state.json") ?: return@withContext PeriodicMonitorState()
            val j = JSONObject(txt)
            PeriodicMonitorState(
                wasOffline = j.optBoolean("wasOffline", false),
                lastAlertMillis = j.optLong("lastAlertMillis", 0L)
            )
        } catch (_: Exception) {
            PeriodicMonitorState()
        }
    }

    suspend fun savePeriodicMonitorState(st: PeriodicMonitorState) = withContext(Dispatchers.IO) {
        val j = JSONObject().apply {
            put("wasOffline", st.wasOffline)
            put("lastAlertMillis", st.lastAlertMillis)
        }
        writeJsonText("periodic_monitor_state.json", j.toString())
    }

    suspend fun loadSnapshots(): List<ScanSnapshot> = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("snapshots.json") ?: return@withContext emptyList()
            val arr = JSONArray(txt)
            val list = mutableListOf<ScanSnapshot>()
            for (i in 0 until arr.length()) {
                val j = arr.getJSONObject(i)
                val devArr = j.optJSONArray("devices") ?: JSONArray()
                val devs = mutableListOf<DeviceInfo>()
                for (k in 0 until devArr.length()) {
                    val dj = devArr.getJSONObject(k)
                    devs += DeviceInfo(
                        stt = dj.optInt("stt", k + 1),
                        status = dj.optString("status", "Online"),
                        ipAddress = dj.optString("ip", ""),
                        macAddress = dj.optString("mac", ""),
                        macSource = dj.optString("macSource", MacSource.NONE),
                        brand = dj.optString("brand", ""),
                        deviceType = dj.optString("type", "Network Device"),
                        operatingSystem = dj.optString("os", ""),
                        openPorts = dj.optString("ports", ""),
                        webTitle = dj.optString("webTitle", ""),
                        hostname = dj.optString("host", ""),
                        pingMs = dj.optString("ping", "N/A"),
                        note = dj.optString("note", "")
                    )
                }
                list += ScanSnapshot(
                    id = j.optString("id"),
                    timestampMillis = j.optLong("ts"),
                    subnet = j.optString("subnet"),
                    mode = j.optString("mode"),
                    totalOnline = j.optInt("totalOnline", devs.size),
                    completed = j.optBoolean("completed", true),
                    gatewayIp = j.optString("gatewayIp", ""),
                    gatewayMac = j.optString("gatewayMac", ""),
                    devices = devs
                )
            }
            list.sortedByDescending { it.timestampMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveSnapshot(snap: ScanSnapshot) = withContext(Dispatchers.IO) {
        val current = loadSnapshots().toMutableList()
        current.add(0, snap)
        val trimmed = current.take(40)
        val arr = JSONArray()
        for (s in trimmed) {
            val devArr = JSONArray()
            for (d in s.devices) {
                devArr.put(JSONObject().apply {
                    put("stt", d.stt)
                    put("status", d.status)
                    put("ip", d.ipAddress)
                    put("mac", d.macAddress)
                    put("macSource", d.macSource)
                    put("brand", d.brand)
                    put("type", d.deviceType)
                    put("os", d.operatingSystem)
                    put("ports", d.openPorts)
                    put("webTitle", d.webTitle)
                    put("host", d.hostname)
                    put("ping", d.pingMs)
                    put("note", d.note)
                })
            }
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("ts", s.timestampMillis)
                put("subnet", s.subnet)
                put("mode", s.mode)
                put("totalOnline", s.totalOnline)
                put("completed", s.completed)
                put("gatewayIp", s.gatewayIp)
                put("gatewayMac", s.gatewayMac)
                put("devices", devArr)
            })
        }
        writeJsonText("snapshots.json", arr.toString())
    }

    suspend fun loadAssets(): Map<String, AssetInfo> = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("assets.json") ?: return@withContext emptyMap()
            val arr = JSONArray(txt)
            val map = linkedMapOf<String, AssetInfo>()
            for (i in 0 until arr.length()) {
                val j = arr.getJSONObject(i)
                val a = AssetInfo(
                    key = j.optString("key"),
                    owner = j.optString("owner"),
                    department = j.optString("department"),
                    location = j.optString("location"),
                    assetCode = j.optString("assetCode"),
                    warrantyUntil = j.optString("warrantyUntil"),
                    notes = j.optString("notes")
                )
                if (a.key.isNotBlank()) map[a.key] = a
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun saveAssets(assets: Map<String, AssetInfo>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        for (a in assets.values) {
            arr.put(JSONObject().apply {
                put("key", a.key)
                put("owner", a.owner)
                put("department", a.department)
                put("location", a.location)
                put("assetCode", a.assetCode)
                put("warrantyUntil", a.warrantyUntil)
                put("notes", a.notes)
            })
        }
        writeJsonText("assets.json", arr.toString())
    }

    suspend fun loadBaselines(): Map<String, NetworkBaseline> = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("baselines.json") ?: return@withContext emptyMap()
            val arr = JSONArray(txt)
            val map = linkedMapOf<String, NetworkBaseline>()
            for (i in 0 until arr.length()) {
                val j = arr.getJSONObject(i)
                val entArr = j.optJSONArray("entries") ?: JSONArray()
                val entries = mutableListOf<BaselineEntry>()
                for (k in 0 until entArr.length()) {
                    val ej = entArr.getJSONObject(k)
                    entries += BaselineEntry(
                        mac = ej.optString("mac"),
                        lastIp = ej.optString("lastIp"),
                        hostname = ej.optString("hostname"),
                        brand = ej.optString("brand"),
                        note = ej.optString("note"),
                        approvedAtMillis = ej.optLong("approvedAt")
                    )
                }
                val b = NetworkBaseline(
                    networkKey = j.optString("networkKey"),
                    networkName = j.optString("networkName"),
                    gatewayIp = j.optString("gatewayIp"),
                    gatewayMac = j.optString("gatewayMac"),
                    createdAtMillis = j.optLong("createdAt"),
                    entries = entries
                )
                if (b.networkKey.isNotBlank()) map[b.networkKey] = b
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun saveBaselines(map: Map<String, NetworkBaseline>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        for (b in map.values) {
            val entArr = JSONArray()
            for (e in b.entries) {
                entArr.put(JSONObject().apply {
                    put("mac", e.mac)
                    put("lastIp", e.lastIp)
                    put("hostname", e.hostname)
                    put("brand", e.brand)
                    put("note", e.note)
                    put("approvedAt", e.approvedAtMillis)
                })
            }
            arr.put(JSONObject().apply {
                put("networkKey", b.networkKey)
                put("networkName", b.networkName)
                put("gatewayIp", b.gatewayIp)
                put("gatewayMac", b.gatewayMac)
                put("createdAt", b.createdAtMillis)
                put("entries", entArr)
            })
        }
        writeJsonText("baselines.json", arr.toString())
    }

    suspend fun loadSpeedHistory(): List<SpeedResult> = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("speeds.json") ?: return@withContext emptyList()
            val arr = JSONArray(txt)
            (0 until arr.length()).map { i ->
                val j = arr.getJSONObject(i)
                SpeedResult(
                    timeMillis = j.optLong("ts"),
                    downMbps = j.optDouble("down"),
                    upMbps = j.optDouble("up"),
                    pingMs = j.optDouble("ping"),
                    jitterMs = j.optDouble("jitter"),
                    loadedDownPingMs = j.optDouble("loadedDown", -1.0),
                    loadedUpPingMs = j.optDouble("loadedUp", -1.0),
                    bloatMs = j.optDouble("bloat", -1.0),
                    grade = j.optString("grade", "--"),
                    ssid = j.optString("ssid", ""),
                    rssi = j.optInt("rssi", 0),
                    server = j.optString("server", "Cloudflare Edge")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveSpeedResult(item: SpeedResult): List<SpeedResult> = withContext(Dispatchers.IO) {
        val list = (loadSpeedHistory() + item).takeLast(60)
        val arr = JSONArray()
        for (r in list) {
            arr.put(JSONObject().apply {
                put("ts", r.timeMillis)
                put("down", r.downMbps)
                put("up", r.upMbps)
                put("ping", r.pingMs)
                put("jitter", r.jitterMs)
                put("loadedDown", r.loadedDownPingMs)
                put("loadedUp", r.loadedUpPingMs)
                put("bloat", r.bloatMs)
                put("grade", r.grade)
                put("ssid", r.ssid)
                put("rssi", r.rssi)
                put("server", r.server)
            })
        }
        writeJsonText("speeds.json", arr.toString())
        list
    }

    suspend fun loadSavedWifiNotes(): List<SavedWifiNote> = withContext(Dispatchers.IO) {
        try {
            val txt = readJsonText("saved_wifi_notes.json") ?: return@withContext emptyList()
            val arr = JSONArray(txt)
            (0 until arr.length()).map { i ->
                val j = arr.getJSONObject(i)
                val rawPwd = j.optString("password", "")
                val dec = SecretVault.decryptSafe(rawPwd)
                val (plainPwd, failed, rawPreserved) = when (dec) {
                    is DecryptResult.Ok -> Triple(dec.value, false, "")
                    is DecryptResult.Empty -> Triple("", false, "")
                    is DecryptResult.Failed -> Triple("", true, rawPwd)
                }
                SavedWifiNote(
                    ssid = j.optString("ssid"),
                    security = j.optString("security", "WPA2/WPA3"),
                    band = j.optString("band", ""),
                    note = j.optString("note", ""),
                    updatedAtMillis = j.optLong("ts"),
                    password = plainPwd,
                    encryption = j.optString("encryption", "AES (CCMP)"),
                    connectMode = j.optString("connectMode", "Auto"),
                    isHidden = j.optBoolean("isHidden", false),
                    scope = j.optString("scope", "Personal"),
                    fromOsConfig = j.optBoolean("fromOsConfig", false),
                    decryptFailed = failed,
                    rawEncryptedPassword = rawPreserved
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveWifiNotes(list: List<SavedWifiNote>) = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        for (w in list) {
            val storedPwd = if (w.password.isNotBlank()) {
                SecretVault.encryptResult(w.password).getOrElse { w.rawEncryptedPassword }
            } else {
                w.rawEncryptedPassword
            }
            arr.put(JSONObject().apply {
                put("ssid", w.ssid)
                put("security", w.security)
                put("band", w.band)
                put("note", w.note)
                put("ts", w.updatedAtMillis)
                put("password", storedPwd)
                put("encryption", w.encryption)
                put("connectMode", w.connectMode)
                put("isHidden", w.isHidden)
                put("scope", w.scope)
                put("fromOsConfig", w.fromOsConfig)
            })
        }
        writeJsonText("saved_wifi_notes.json", arr.toString())
    }
}
