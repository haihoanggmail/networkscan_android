package com.example.model

enum class ScanMode {
    Fast,
    Deep
}

object MacSource {
    const val SADP = "sadp"
    const val SNMP = "snmp"
    const val NBNS = "nbns"
    const val ARP = "arp"
    const val NONE = "none"
}

data class DeviceInfo(
    val stt: Int = 0,
    val status: String = "Online",
    val ipAddress: String = "",
    val macAddress: String = "",
    val macSource: String = MacSource.NONE,
    val brand: String = "",
    val brandFromInference: Boolean = false,
    val brandHintSource: String = "",
    val deviceType: String = "",
    val operatingSystem: String = "",
    val openPorts: String = "",
    val webTitle: String = "",
    val hostname: String = "",
    val pingMs: String = "N/A",
    val note: String = "",
    val parentRouterIp: String = "",
    val topologyRole: String = "Client",
    val isInBaseline: Boolean? = null
)

data class ScanSnapshot(
    val id: String,
    val timestampMillis: Long,
    val subnet: String,
    val mode: String,
    val totalOnline: Int,
    val completed: Boolean = true,
    val gatewayIp: String = "",
    val gatewayMac: String = "",
    val devices: List<DeviceInfo> = emptyList()
)

enum class ChangeKind {
    New,
    Missing,
    IpChanged,
    Changed,
    Unchanged,
    Unmatched
}

data class FieldChange(
    val field: String,
    val label: String,
    val oldValue: String,
    val newValue: String
)

data class DeviceComparison(
    val kind: ChangeKind,
    val oldDevice: DeviceInfo? = null,
    val newDevice: DeviceInfo? = null,
    val changes: List<FieldChange> = emptyList(),
    val matchRule: String = "",
    val matchBasis: String = "",
    val note: String = "",
    val summary: String = ""
) {
    val any: DeviceInfo? get() = newDevice ?: oldDevice
}

data class SnapshotComparison(
    val oldSnap: ScanSnapshot,
    val newSnap: ScanSnapshot,
    val items: List<DeviceComparison>,
    val oldTotal: Int,
    val newTotal: Int,
    val newCount: Int,
    val missingCount: Int,
    val ipChangedCount: Int,
    val changedCount: Int,
    val unchangedCount: Int,
    val unmatchedCount: Int,
    val sameSubnet: Boolean,
    val warnings: List<String>,
    val observations: List<String>,
    val conclusion: String
)

enum class RiskSeverity(val order: Int) {
    Critical(0),
    Warning(1),
    Low(2),
    Safe(3)
}

data class RiskItem(
    val severity: RiskSeverity,
    val ip: String,
    val host: String,
    val port: String,
    val title: String,
    val recommendation: String,
    val penalty: Int
)

data class WanPortResult(
    val port: Int,
    val serviceName: String,
    val isOpen: Boolean,
    val latencyMs: Long,
    val banner: String = "",
    val statusText: String = ""
)

data class GeoIpResult(
    val ip: String = "",
    val country: String = "",
    val city: String = "",
    val isp: String = "",
    val asn: String = "",
    val org: String = "",
    val isBogon: Boolean = false,
    val error: String = ""
)

data class SslCertInfo(
    val isSuccess: Boolean = false,
    val subject: String = "",
    val issuer: String = "",
    val validFrom: String = "",
    val validTo: String = "",
    val daysRemaining: Int = 0,
    val isSelfSigned: Boolean = false,
    val sanList: List<String> = emptyList(),
    val errorMessage: String = ""
)

data class SnmpExtendedInfo(
    val isSuccess: Boolean = false,
    val sysDescr: String = "N/A",
    val sysName: String = "N/A",
    val uptime: String = "N/A",
    val cpuLoad: Int = -1,
    val ramTotalMb: Int = -1,
    val macAddress: String? = null
)

data class AssetInfo(
    val key: String = "",
    val owner: String = "",
    val department: String = "",
    val location: String = "",
    val assetCode: String = "",
    val warrantyUntil: String = "",
    val notes: String = ""
)

data class SpeedResult(
    val timeMillis: Long = System.currentTimeMillis(),
    val downMbps: Double = 0.0,
    val upMbps: Double = 0.0,
    val pingMs: Double = 0.0,
    val jitterMs: Double = 0.0,
    val loadedDownPingMs: Double = -1.0,
    val loadedUpPingMs: Double = -1.0,
    val bloatMs: Double = -1.0,
    val grade: String = "--",
    val ssid: String = "",
    val rssi: Int = 0,
    val server: String = "Cloudflare Edge",
    val isp: String = ""
)

data class WifiApInfo(
    val ssid: String = "",
    val bssid: String = "",
    val rssi: Int = -100,
    val quality: Int = ((rssi + 100) * 2).coerceIn(0, 100),
    val frequencyMhz: Int = 0,
    val channel: Int = 0,
    val band: String = "",
    val security: String = "",
    val encryption: String = "",
    val channelWidthMhz: Int = 20,
    val standard: String = "",
    val vendor: String = "",
    val connected: Boolean = false
)

data class WifiSnapshot(
    val hasPermission: Boolean = false,
    val hasFineLocationPermission: Boolean = false,
    val hasNearbyWifiPermission: Boolean = true,
    val locationServiceEnabled: Boolean = true,
    val wifiEnabled: Boolean = false,
    val connected: Boolean = false,
    val ssid: String = "",
    val bssid: String = "",
    val rssi: Int = 0,
    val quality: Int = 0,
    val frequencyMhz: Int = 0,
    val channel: Int = 0,
    val band: String = "",
    val standard: String = "",
    val linkSpeedMbps: Int = 0,
    val rxMbps: Int = 0,
    val txMbps: Int = 0,
    val security: String = "",
    val localIp: String = "",
    val gatewayIp: String = "",
    val aps: List<WifiApInfo> = emptyList(),
    val statusNote: String = "",
    val diagnostics: String = "",
    val lastUpdatedMillis: Long = System.currentTimeMillis()
)

data class WifiConnectionLogEntry(
    val timeMillis: Long = System.currentTimeMillis(),
    val eventType: String,
    val ssid: String = "",
    val bssid: String = "",
    val rssi: Int = 0,
    val detail: String = ""
)

data class ChannelScore(
    val channel: Int,
    val band: String,
    val overlappingAps: Int,
    val score: Int
)

data class ChannelAdvice(
    val best24: Int = 1,
    val best5: Int = 36,
    val summary: String = "",
    val currentAdvice: String = "",
    val scores24: List<ChannelScore> = emptyList(),
    val scores5: List<ChannelScore> = emptyList()
)

data class BaselineEntry(
    val mac: String = "",
    val lastIp: String = "",
    val hostname: String = "",
    val brand: String = "",
    val note: String = "",
    val approvedAtMillis: Long = System.currentTimeMillis()
)

data class NetworkBaseline(
    val networkKey: String,
    val networkName: String = "",
    val gatewayIp: String = "",
    val gatewayMac: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val entries: List<BaselineEntry> = emptyList()
)

enum class RogueKind {
    GatewayChanged,
    UnknownDevice,
    UnknownRandomMac
}

data class RogueFinding(
    val kind: RogueKind,
    val device: DeviceInfo,
    val detail: String
)

data class BaselineDiffResult(
    val hasBaseline: Boolean,
    val gatewayChanged: Boolean = false,
    val expectedGatewayMac: String = "",
    val actualGatewayMac: String = "",
    val unknownCount: Int = 0,
    val randomMacCount: Int = 0,
    val findings: List<RogueFinding> = emptyList()
)

enum class AlertLevel {
    Info,
    Warning,
    Critical
}

data class AlertItem(
    val timeMillis: Long = System.currentTimeMillis(),
    val level: AlertLevel = AlertLevel.Info,
    val title: String = "",
    val message: String = ""
)

data class MonitorSample(
    val timeMillis: Long = System.currentTimeMillis(),
    val isUp: Boolean = false,
    val rttMs: Double? = null
)

data class MonitorUiState(
    val targetIp: String = "1.1.1.1",
    val isRunning: Boolean = false,
    val sentCount: Int = 0,
    val lostCount: Int = 0,
    val consecutiveFailures: Int = 0,
    val downtimeSeconds: Int = 0,
    val lastRttMs: Double? = null,
    val lastIsUp: Boolean? = null,
    val samples: List<MonitorSample> = emptyList()
)

data class NetProbePoint(
    val timeMillis: Long = System.currentTimeMillis(),
    val gatewayMs: Double? = null,
    val internetMs: Double? = null
)

data class SavedWifiNote(
    val ssid: String,
    val security: String = "WPA2/WPA3",
    val band: String = "",
    val note: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val password: String = "",
    val encryption: String = "AES (CCMP)",
    val connectMode: String = "Auto",
    val isHidden: Boolean = false,
    val scope: String = "Personal",
    val fromOsConfig: Boolean = false,
    val decryptFailed: Boolean = false,
    val rawEncryptedPassword: String = ""
)

data class AppSettingsData(
    val language: String = "vi",
    val branchName: String = "HQ",
    val telegramEnabled: Boolean = false,
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
    val slackEnabled: Boolean = false,
    val slackBotToken: String = "",
    val slackChannelId: String = "",
    val webhookEnabled: Boolean = false,
    val webhookUrl: String = "",
    val alertOnOffline: Boolean = true,
    val alertOnUnknownDevice: Boolean = true,
    val alertOnWeakWifi: Boolean = true,
    val periodicMonitorEnabled: Boolean = false,
    val periodicAnchorGatewayIp: String = "",
    val periodicAnchorSsid: String = "",
    val ouiAutoUpdateEnabled: Boolean = true,
    val appAutoUpdateEnabled: Boolean = true,
    val lastAppUpdateCheckMillis: Long = 0L,
    val ouiSha256: String = "",
    val hasAcceptedDisclaimer: Boolean = false,
    val manualPrimaryRouterIp: String = ""
)
