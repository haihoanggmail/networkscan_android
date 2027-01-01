package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.core.AppInfo
import com.example.core.AppLogger
import com.example.core.BaselineStrings
import com.example.core.ChannelAdvisor
import com.example.core.ChannelStrings
import com.example.core.ClipboardHelper
import com.example.core.DeviceBaseline
import com.example.core.DeviceClassifier
import com.example.core.LocalNetworkContext
import com.example.core.NetworkUtils
import com.example.core.RiskAnalyzer
import com.example.core.RiskStrings
import com.example.engine.AlertService
import com.example.engine.AlertStrings
import com.example.engine.AppUpdateCheckResult
import com.example.engine.AppUpdater
import com.example.engine.CompareStrings
import com.example.engine.ExportStrings
import com.example.engine.LanScanEngine
import com.example.engine.OuiUpdater
import com.example.engine.ReportExporter
import com.example.engine.SnapshotComparer
import com.example.engine.SpeedProgress
import com.example.engine.SpeedTestEngine
import com.example.engine.StorageRepository
import com.example.engine.WanScanEngine
import com.example.engine.WifiScannerRepository
import com.example.model.AlertItem
import com.example.model.AlertLevel
import com.example.model.AppSettingsData
import com.example.model.AssetInfo
import com.example.model.BaselineDiffResult
import com.example.model.BaselineEntry
import com.example.model.ChannelAdvice
import com.example.model.DeviceInfo
import com.example.model.GeoIpResult
import com.example.model.MonitorSample
import com.example.model.MonitorUiState
import com.example.model.NetProbePoint
import com.example.model.NetworkBaseline
import com.example.model.RiskItem
import com.example.model.SavedWifiNote
import com.example.model.ScanMode
import com.example.model.ScanSnapshot
import com.example.model.SnapshotComparison
import com.example.model.SnmpExtendedInfo
import com.example.model.SpeedResult
import com.example.model.SslCertInfo
import com.example.model.WanPortResult
import com.example.model.WifiConnectionLogEntry
import com.example.model.WifiSnapshot
import com.example.protocol.MiniSnmpClient
import com.example.protocol.PingGroup
import com.example.protocol.PingHelper
import com.example.protocol.SslCertificateInspector
import com.example.service.LocalNotifier
import com.example.service.ScanCoordinator
import com.example.service.ScanForegroundService
import com.example.service.WorkScheduler
import com.example.ui.I18n
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

enum class NavTab(val route: String, @StringRes val titleRes: Int, @StringRes val groupRes: Int) {
    Overview("overview", R.string.tab_overview, R.string.nav_group_start),
    LanScan("lan_scan", R.string.tab_lan_scan, R.string.nav_group_devices),
    Topology("topology", R.string.tab_topology, R.string.nav_group_devices),
    Cameras("cameras", R.string.tab_cameras, R.string.nav_group_devices),
    Assets("assets", R.string.tab_assets, R.string.nav_group_devices),
    Security("security", R.string.tab_security, R.string.nav_group_security),
    Compare("compare", R.string.tab_compare, R.string.nav_group_security),
    WanScan("wan_scan", R.string.tab_wan_scan, R.string.nav_group_security),
    Monitor("monitor", R.string.tab_monitor, R.string.nav_group_monitor),
    WifiPro("wifi_pro", R.string.tab_wifi_pro, R.string.nav_group_monitor),
    SpeedTest("speed_test", R.string.tab_speed_test, R.string.nav_group_monitor),
    SavedWifi("saved_wifi", R.string.tab_saved_wifi, R.string.nav_group_system),
    Settings("settings", R.string.tab_settings, R.string.nav_group_system),
    About("about", R.string.tab_about, R.string.nav_group_system)
}

data class LargeRangePrompt(
    val displayRange: String,
    val hostCount: Int,
    val estimatedTime: String
)

data class HostPingSummary(
    val isRunning: Boolean = false,
    val sent: Int = 0,
    val received: Int = 0,
    val avgMs: Double? = null
)

data class MainUiState(
    val settings: AppSettingsData = AppSettingsData(),
    val netContext: LocalNetworkContext = LocalNetworkContext(),
    val publicWanIp: String = "",
    val wifiSnapshot: WifiSnapshot = WifiSnapshot(),
    val wifiRssiHistory: List<Int> = emptyList(),
    val wifiPollingPaused: Boolean = false,
    val wifiPollingIntervalSec: Int = 2,
    val wifiWeakThresholdDbm: Int = -75,
    val wifiLogs: List<WifiConnectionLogEntry> = emptyList(),
    val channelAdvice: ChannelAdvice = ChannelAdvice(),
    val probeHistory: List<NetProbePoint> = emptyList(),

    // LAN Scan
    val scanRangeInput: String = "192.168.1.",
    val scanMode: ScanMode = ScanMode.Deep,
    val includeArpOffline: Boolean = false,
    val isScanningLan: Boolean = false,
    val lanProgressText: String = "",
    val lanProgressFraction: Float = 0f,
    val lanDevices: List<DeviceInfo> = emptyList(),
    val lastScanCompleted: Boolean = true,
    val pendingLargeRange: LargeRangePrompt? = null,

    // Topology
    val localHops: List<String> = emptyList(),
    val upstreamProbed: Boolean = false,

    // Cameras
    val isScanningCameras: Boolean = false,
    val cameraDevices: List<DeviceInfo> = emptyList(),

    // Security & Baseline
    val risks: List<RiskItem> = emptyList(),
    val securityScore: Int = 100,
    val baselines: Map<String, NetworkBaseline> = emptyMap(),
    val baselineDiff: BaselineDiffResult = BaselineDiffResult(hasBaseline = false),

    // Assets
    val assets: Map<String, AssetInfo> = emptyMap(),

    // Device Inspection sheet (SSL / SNMP / Note / Quick Ping)
    val inspectedDevice: DeviceInfo? = null,
    val inspectedSsl: SslCertInfo? = null,
    val inspectedSnmp: SnmpExtendedInfo? = null,
    val inspectedPing: HostPingSummary? = null,
    val isInspectingDevice: Boolean = false,

    // Compare
    val snapshots: List<ScanSnapshot> = emptyList(),
    val comparison: SnapshotComparison? = null,

    // WAN Scan
    val wanTargetInput: String = "8.8.8.8",
    val wanRangeMode: Int = 0, // 0=Top100, 1=WebAdmin, 2=Custom
    val wanCustomPorts: String = "22, 80, 443, 3389, 8080",
    val isScanningWan: Boolean = false,
    val wanProgressFraction: Float = 0f,
    val wanResolvedIp: String = "",
    val wanResolvedAll: List<String> = emptyList(),
    val wanGeoIp: GeoIpResult? = null,
    val wanResults: List<WanPortResult> = emptyList(),

    // Realtime Monitor
    val monitor: MonitorUiState = MonitorUiState(),

    // Speed Test
    val isTestingSpeed: Boolean = false,
    val speedProgress: SpeedProgress = SpeedProgress(""),
    val speedHistory: List<SpeedResult> = emptyList(),

    // Saved WiFi notes & Alerts & OUI / App Updates
    val savedWifiNotes: List<SavedWifiNote> = emptyList(),
    val alerts: List<AlertItem> = emptyList(),
    val ouiCount: Int = 0,
    val isUpdatingOui: Boolean = false,
    val showMeteredOuiConfirm: Boolean = false,
    val isCheckingAppUpdate: Boolean = false,
    val appUpdateResult: AppUpdateCheckResult? = null,
    val hasKeystoreDecryptError: Boolean = false,
    val settingsDecryptErrorFields: Set<String> = emptySet(),

    // Permissions prompt
    val showNotificationRationale: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = StorageRepository(application)
    private val _state = MutableStateFlow(
        MainUiState(
            publicWanIp = application.getString(R.string.overview_fetching_wan),
            lanProgressText = application.getString(R.string.scan_ready),
            speedProgress = SpeedProgress(application.getString(R.string.speed_ready))
        )
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents = _toastEvents.asSharedFlow()

    private var lanScanJob: Job? = null
    private var wanScanJob: Job? = null
    private var monitorJob: Job? = null
    private var speedJob: Job? = null
    private var clipboardClearJob: Job? = null
    private var lastUpstreamTraceMillis = 0L
    private var lastActiveWifiScanMillis = 0L
    private var hasOfferedNotifPrompt = false
    private var pendingAfterNotifAction: (() -> Unit)? = null
    private var unregisterStopListener: (() -> Unit)? = null
    private var unregisterWifiScanReceiver: (() -> Unit)? = null
    private var unregisterWifiLiveMonitor: (() -> Unit)? = null

    init {
        unregisterStopListener = ScanCoordinator.registerStopListener {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                stopAllActiveTasks()
            }
        }
        unregisterWifiScanReceiver = WifiScannerRepository.observeScanResults(getApplication()) {
            refreshNetworkAndWifi(triggerWifiScan = false)
        }
        // Live RSSI: the connection signal changes as the user moves, refresh the meter right away
        // instead of waiting for the next polling tick.
        unregisterWifiLiveMonitor = WifiScannerRepository.startLiveMonitor(getApplication()) {
            if (!_state.value.wifiPollingPaused) refreshNetworkAndWifi(triggerWifiScan = false)
        }

        viewModelScope.launch {
            DeviceClassifier.ensureLoaded(getApplication())
            val settingsLoad = repo.loadSettingsDetailed()
            val settings = settingsLoad.settings
            I18n.applyLanguage(settings.language)
            val lCtx = localizedContext(settings.language)

            val snaps = repo.loadSnapshots()
            val assets = repo.loadAssets()
            val baselines = repo.loadBaselines()
            val speeds = repo.loadSpeedHistory()
            val wifiNotes = repo.loadSavedWifiNotes()
            val ctx = NetworkUtils.detectLocalNetwork(getApplication())

            _state.update {
                it.copy(
                    settings = settings,
                    hasKeystoreDecryptError = settingsLoad.hasDecryptError,
                    settingsDecryptErrorFields = settingsLoad.decryptErrorFields,
                    snapshots = snaps,
                    assets = assets,
                    baselines = baselines,
                    speedHistory = speeds,
                    savedWifiNotes = wifiNotes,
                    netContext = ctx,
                    scanRangeInput = ctx.suggestedScanRange,
                    monitor = it.monitor.copy(targetIp = ctx.gatewayIp.ifBlank { "1.1.1.1" }),
                    ouiCount = DeviceClassifier.loadedCount(),
                    lanProgressText = lCtx.getString(R.string.scan_ready),
                    publicWanIp = lCtx.getString(R.string.overview_fetching_wan),
                    speedProgress = SpeedProgress(lCtx.getString(R.string.speed_ready))
                )
            }
            if (snaps.isNotEmpty()) {
                val latest = snaps.first()
                applyDevices(latest.devices, completed = latest.completed, saveSnapshot = false)
                if (snaps.size >= 2) {
                    val cmp = SnapshotComparer.compare(snaps[1], snaps[0], CompareStrings.fromContext(lCtx))
                    _state.update { st -> st.copy(comparison = cmp) }
                }
            }
            WorkScheduler.syncPeriodicMonitor(getApplication(), settings.periodicMonitorEnabled)
            WorkScheduler.syncPeriodicOuiUpdate(getApplication(), settings.ouiAutoUpdateEnabled)
            refreshNetworkAndWifi(triggerWifiScan = true)
            refreshSavedWifi(showFeedback = false)
            refreshPublicWanIp()
            startNetProbeLoop()
            checkAppUpdate(manual = false)
        }
    }

    override fun onCleared() {
        unregisterStopListener?.invoke()
        unregisterWifiScanReceiver?.invoke()
        unregisterWifiLiveMonitor?.invoke()
        super.onCleared()
    }

    private fun localizedContext(lang: String = _state.value.settings.language): Context {
        val base = getApplication<Application>()
        val tag = if (lang == "en") "en" else "vi"
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(Locale(tag))
        return base.createConfigurationContext(cfg)
    }

    fun showToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    fun acceptDisclaimer() {
        val updated = _state.value.settings.copy(hasAcceptedDisclaimer = true)
        _state.update { it.copy(settings = updated) }
        viewModelScope.launch { repo.saveSettings(updated) }
    }

    fun dismissNotificationRationaleAndProceed(grantedOrSkipped: Boolean) {
        _state.update { it.copy(showNotificationRationale = false) }
        hasOfferedNotifPrompt = true
        val action = pendingAfterNotifAction
        pendingAfterNotifAction = null
        if (grantedOrSkipped) action?.invoke()
    }

    private fun guardNotificationBeforeBackgroundTask(action: () -> Unit): Boolean {
        val ctx = getApplication<Application>()
        if (!LocalNotifier.hasNotificationPermission(ctx) && !hasOfferedNotifPrompt) {
            pendingAfterNotifAction = action
            _state.update { it.copy(showNotificationRationale = true) }
            return false
        }
        return true
    }

    private fun stopAllActiveTasks() {
        lanScanJob?.cancel()
        monitorJob?.cancel()
        _state.update { st ->
            st.copy(
                isScanningLan = false,
                monitor = st.monitor.copy(isRunning = false)
            )
        }
    }

    private fun pushAlert(
        level: AlertLevel,
        title: String,
        message: String,
        dedupKey: String = "alert_${level.name}_${title.hashCode()}"
    ) {
        val item = AlertItem(System.currentTimeMillis(), level, title, message)
        _state.update { st -> st.copy(alerts = (listOf(item) + st.alerts).take(50)) }
        LocalNotifier.notifyAlert(
            context = getApplication(),
            dedupKey = dedupKey,
            title = title,
            message = message,
            isCritical = level == AlertLevel.Critical
        )

        val s = _state.value.settings
        if (level != AlertLevel.Info && (s.slackEnabled || s.telegramEnabled || s.webhookEnabled)) {
            val lCtx = localizedContext()
            val alertStrings = AlertStrings.fromContext(lCtx)
            viewModelScope.launch(Dispatchers.IO) {
                val text = "[${level.name.uppercase()}] $title\n$message"
                if (s.slackEnabled) AlertService.sendSlack(s.slackBotToken, s.slackChannelId, text, alertStrings)
                if (s.telegramEnabled) AlertService.sendTelegram(s.telegramBotToken, s.telegramChatId, text, alertStrings)
                if (s.webhookEnabled) AlertService.sendWebhook(s.webhookUrl, text, alertStrings)
            }
        }
    }

    fun setLanguage(lang: String) {
        val normalized = if (lang == "en") "en" else "vi"
        val prev = _state.value.settings.language
        val updated = _state.value.settings.copy(language = normalized)
        I18n.applyLanguage(normalized)
        val lCtx = localizedContext(normalized)
        _state.update { st ->
            val devs = st.lanDevices
            val risks = RiskAnalyzer.analyze(devs, RiskStrings.fromContext(lCtx))
            val gwIp = st.netContext.gatewayIp
            val gwMac = devs.firstOrNull { it.ipAddress == gwIp }?.macAddress ?: ""
            val netKey = DeviceBaseline.networkKey(gwIp, gwMac, st.scanRangeInput)
            val diff = DeviceBaseline.diff(st.baselines[netKey], devs, gwIp, gwMac, BaselineStrings.fromContext(lCtx))
            val cmp = if (st.snapshots.size >= 2 && st.comparison != null) {
                SnapshotComparer.compare(st.comparison.oldSnap, st.comparison.newSnap, CompareStrings.fromContext(lCtx))
            } else st.comparison
            val advice = ChannelAdvisor.analyze(st.wifiSnapshot.aps, st.wifiSnapshot.channel, st.wifiSnapshot.band, ChannelStrings.fromContext(lCtx))

            st.copy(
                settings = updated,
                risks = risks,
                baselineDiff = diff,
                comparison = cmp,
                channelAdvice = advice,
                lanProgressText = if (!st.isScanningLan && st.lanDevices.isEmpty()) lCtx.getString(R.string.scan_ready) else st.lanProgressText,
                speedProgress = if (!st.isTestingSpeed) SpeedProgress(lCtx.getString(R.string.speed_ready)) else st.speedProgress,
                publicWanIp = if (st.publicWanIp.isBlank() || !NetworkUtils.isValidIpv4(st.publicWanIp)) lCtx.getString(R.string.overview_wan_unavailable) else st.publicWanIp
            )
        }
        if (prev != normalized) {
            viewModelScope.launch { repo.saveSettings(updated) }
        }
    }

    private fun appendWifiTransitionLog(
        prev: WifiSnapshot,
        next: WifiSnapshot,
        weakThresholdDbm: Int,
        existingLogs: List<WifiConnectionLogEntry>,
        lCtx: Context
    ): List<WifiConnectionLogEntry> {
        val entries = mutableListOf<WifiConnectionLogEntry>()
        val now = System.currentTimeMillis()
        when {
            !prev.connected && next.connected -> {
                entries += WifiConnectionLogEntry(
                    timeMillis = now,
                    eventType = "CONNECTED",
                    ssid = next.ssid,
                    bssid = next.bssid,
                    rssi = next.rssi,
                    detail = lCtx.getString(R.string.wifi_log_connected, next.ssid, next.rssi, next.channel)
                )
            }
            prev.connected && !next.connected -> {
                entries += WifiConnectionLogEntry(
                    timeMillis = now,
                    eventType = "DISCONNECTED",
                    ssid = prev.ssid,
                    bssid = prev.bssid,
                    rssi = 0,
                    detail = lCtx.getString(R.string.wifi_log_disconnected, prev.ssid.ifBlank { "Wi-Fi" })
                )
            }
            prev.connected && next.connected && prev.bssid.isNotBlank() && next.bssid.isNotBlank() && prev.bssid != next.bssid -> {
                entries += WifiConnectionLogEntry(
                    timeMillis = now,
                    eventType = "ROAMED",
                    ssid = next.ssid,
                    bssid = next.bssid,
                    rssi = next.rssi,
                    detail = lCtx.getString(R.string.wifi_log_roamed, prev.bssid, next.bssid, next.channel)
                )
            }
        }
        if (next.connected && next.rssi < weakThresholdDbm &&
            (!prev.connected || prev.rssi >= weakThresholdDbm)
        ) {
            entries += WifiConnectionLogEntry(
                timeMillis = now,
                eventType = "WEAK_SIGNAL",
                ssid = next.ssid,
                bssid = next.bssid,
                rssi = next.rssi,
                detail = lCtx.getString(R.string.wifi_log_weak, next.ssid, next.rssi, weakThresholdDbm)
            )
        }
        return if (entries.isEmpty()) existingLogs else (entries + existingLogs).take(100)
    }

    fun setWifiPollingPaused(paused: Boolean) {
        _state.update { it.copy(wifiPollingPaused = paused) }
    }

    fun setWifiPollingIntervalSec(sec: Int) {
        _state.update { it.copy(wifiPollingIntervalSec = sec.coerceIn(2, 30)) }
    }

    fun setWifiWeakThresholdDbm(dbm: Int) {
        _state.update { it.copy(wifiWeakThresholdDbm = dbm.coerceIn(-90, -55)) }
    }

    fun clearWifiHistory() {
        _state.update { it.copy(wifiRssiHistory = emptyList(), wifiLogs = emptyList()) }
    }

    fun refreshNetworkAndWifi(triggerWifiScan: Boolean = true) {
        viewModelScope.launch {
            val lCtx = localizedContext()
            val (ctx, wifi) = withContext(Dispatchers.IO) {
                val netCtx = NetworkUtils.detectLocalNetwork(getApplication())
                if (triggerWifiScan) lastActiveWifiScanMillis = System.currentTimeMillis()
                val snap = WifiScannerRepository.readSnapshot(getApplication(), triggerScan = triggerWifiScan)
                netCtx to snap
            }
            val advice = ChannelAdvisor.analyze(wifi.aps, wifi.channel, wifi.band, ChannelStrings.fromContext(lCtx))
            val weakThresh = _state.value.wifiWeakThresholdDbm
            if (wifi.connected && wifi.rssi < weakThresh && _state.value.settings.alertOnWeakWifi) {
                LocalNotifier.notifyAlert(
                    context = getApplication(),
                    dedupKey = "weak_wifi_${wifi.ssid}",
                    title = lCtx.getString(R.string.notif_weak_wifi_title, wifi.rssi),
                    message = lCtx.getString(R.string.notif_weak_wifi_body, wifi.ssid.ifBlank { "Wi-Fi" })
                )
            }
            _state.update { st ->
                val hist = if (wifi.connected) (st.wifiRssiHistory + wifi.rssi).takeLast(60) else st.wifiRssiHistory
                val logs = appendWifiTransitionLog(st.wifiSnapshot, wifi, weakThresh, st.wifiLogs, lCtx)
                st.copy(
                    netContext = ctx,
                    wifiSnapshot = wifi,
                    wifiRssiHistory = hist,
                    wifiLogs = logs,
                    channelAdvice = advice,
                    scanRangeInput = if (st.lanDevices.isEmpty() && !st.isScanningLan) ctx.suggestedScanRange else st.scanRangeInput
                )
            }
        }
    }

    private fun refreshPublicWanIp() {
        viewModelScope.launch {
            val ip = WanScanEngine.fetchPublicWanIp()
            val lCtx = localizedContext()
            _state.update {
                it.copy(publicWanIp = ip.ifBlank { lCtx.getString(R.string.overview_wan_unavailable) })
            }
        }
    }

    private fun startNetProbeLoop() {
        viewModelScope.launch {
            while (isActive) {
                val gw = _state.value.netContext.gatewayIp
                val gwRes = if (gw.isNotBlank()) PingHelper.ping(gw, 700) else null
                val inetRes = PingHelper.ping("1.1.1.1", 900)
                val pt = NetProbePoint(
                    timeMillis = System.currentTimeMillis(),
                    gatewayMs = gwRes?.takeIf { it.isAlive }?.rttMs,
                    internetMs = inetRes.takeIf { it.isAlive }?.rttMs
                )
                val paused = _state.value.wifiPollingPaused
                if (paused) {
                    _state.update { st -> st.copy(probeHistory = (st.probeHistory + pt).takeLast(50)) }
                } else {
                    val now = System.currentTimeMillis()
                    val shouldScanAps = now - lastActiveWifiScanMillis >= 16_000L
                    if (shouldScanAps) lastActiveWifiScanMillis = now
                    val wifi = withContext(Dispatchers.IO) {
                        WifiScannerRepository.readSnapshot(getApplication(), triggerScan = shouldScanAps)
                    }
                    val lCtx = localizedContext()
                    val weakThresh = _state.value.wifiWeakThresholdDbm
                    _state.update { st ->
                        val rHist = if (wifi.connected) (st.wifiRssiHistory + wifi.rssi).takeLast(60) else st.wifiRssiHistory
                        val logs = appendWifiTransitionLog(st.wifiSnapshot, wifi, weakThresh, st.wifiLogs, lCtx)
                        st.copy(
                            probeHistory = (st.probeHistory + pt).takeLast(50),
                            wifiSnapshot = wifi,
                            wifiRssiHistory = rHist,
                            wifiLogs = logs,
                            channelAdvice = ChannelAdvisor.analyze(wifi.aps, wifi.channel, wifi.band, ChannelStrings.fromContext(lCtx))
                        )
                    }
                }
                val delayMs = (_state.value.wifiPollingIntervalSec * 1000L).coerceIn(2000L, 30000L)
                delay(delayMs)
            }
        }
    }

    // ---- LAN Scan & Topology ----
    fun setScanRange(value: String) {
        _state.update { it.copy(scanRangeInput = value) }
    }

    fun setScanMode(mode: ScanMode) {
        _state.update { it.copy(scanMode = mode) }
    }

    fun setIncludeArpOffline(v: Boolean) {
        _state.update { it.copy(includeArpOffline = v) }
    }

    fun dismissLargeRangePrompt() {
        _state.update { it.copy(pendingLargeRange = null) }
    }

    fun confirmLargeRangeScan() {
        _state.update { it.copy(pendingLargeRange = null) }
        startLanScan(confirmedLarge = true)
    }

    fun startLanScan(confirmedLarge: Boolean = false) {
        if (_state.value.isScanningLan) {
            stopLanScan()
            return
        }
        val lCtx = localizedContext()
        val parsed = NetworkUtils.parseIpRange(_state.value.scanRangeInput)
        if (!parsed.isValid) {
            showToast(parsed.localizedError(lCtx))
            return
        }
        if (!NetworkUtils.isPrivateLanRange(parsed.ips)) {
            showToast(lCtx.getString(R.string.err_lan_private_only))
            return
        }
        if (parsed.isLarge && !confirmedLarge) {
            val secPer100 = if (_state.value.scanMode == ScanMode.Deep) 12 else 4
            val estSec = (parsed.ips.size / 100.0 * secPer100).toInt().coerceAtLeast(10)
            val estLabel = if (estSec >= 60) "${estSec / 60}m ${estSec % 60}s" else "${estSec}s"
            _state.update {
                it.copy(pendingLargeRange = LargeRangePrompt(parsed.displayRange, parsed.ips.size, estLabel))
            }
            return
        }
        if (!guardNotificationBeforeBackgroundTask { startLanScan(confirmedLarge = true) }) {
            return
        }

        val ctx = NetworkUtils.detectLocalNetwork(getApplication())
        val startTime = System.currentTimeMillis()
        val startTitle = lCtx.getString(R.string.fgs_scanning_title)
        val startMsg = lCtx.getString(R.string.scan_starting, parsed.ips.size, parsed.displayRange)

        _state.update {
            it.copy(
                netContext = ctx,
                isScanningLan = true,
                lanDevices = emptyList(),
                lanProgressFraction = 0.02f,
                lanProgressText = startMsg
            )
        }
        ScanCoordinator.updateLanProgress(startTitle, startMsg, 0, parsed.ips.size, active = true)
        ScanForegroundService.start(getApplication())

        val job = viewModelScope.launch {
            try {
                val devs = LanScanEngine.scanRange(
                    context = lCtx,
                    ips = parsed.ips,
                    mode = _state.value.scanMode,
                    gatewayIp = ctx.gatewayIp,
                    includeArpOffline = _state.value.includeArpOffline,
                    onDeviceFound = { dev ->
                        _state.update { st ->
                            val updated = (st.lanDevices.filterNot { it.ipAddress == dev.ipAddress } + dev)
                                .sortedBy { NetworkUtils.ipv4ToLong(it.ipAddress) }
                                .mapIndexed { i, d -> d.copy(stt = i + 1) }
                            st.copy(lanDevices = updated)
                        }
                    },
                    onProgress = { prog ->
                        _state.update { st ->
                            st.copy(
                                lanProgressText = prog.message,
                                lanProgressFraction = prog.fraction.coerceIn(0f, 1f)
                            )
                        }
                        ScanCoordinator.updateLanProgress(
                            startTitle,
                            prog.message,
                            (prog.fraction * 100).toInt().coerceIn(0, 100),
                            100,
                            active = true
                        )
                    }
                )
                val sec = (System.currentTimeMillis() - startTime) / 1000.0
                applyDevices(devs, completed = true, saveSnapshot = true)
                refreshUpstreamHops(force = false)
                val doneMsg = lCtx.getString(R.string.scan_done, devs.size, String.format(Locale.US, "%.1f", sec))
                _state.update {
                    it.copy(
                        isScanningLan = false,
                        lanProgressFraction = 1f,
                        lanProgressText = doneMsg
                    )
                }
            } catch (_: CancellationException) {
                val partial = _state.value.lanDevices
                applyDevices(partial, completed = false, saveSnapshot = partial.isNotEmpty())
                _state.update {
                    it.copy(
                        isScanningLan = false,
                        lanProgressText = lCtx.getString(R.string.scan_stopped, partial.size)
                    )
                }
            } catch (e: Exception) {
                val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
                _state.update {
                    it.copy(
                        isScanningLan = false,
                        lanProgressText = lCtx.getString(R.string.scan_error, safeMsg)
                    )
                }
            } finally {
                ScanCoordinator.updateLanProgress(startTitle, "", 0, 100, active = false)
            }
        }
        lanScanJob = job
        ScanCoordinator.registerJob(job)
    }

    fun stopLanScan() {
        PingHelper.cancelProcesses(PingGroup.LAN_SCAN)
        lanScanJob?.cancel()
        ScanCoordinator.updateLanProgress("", "", 0, 100, active = false)
    }

    fun refreshUpstreamHops(force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && now - lastUpstreamTraceMillis < 90_000L) return
        lastUpstreamTraceMillis = now
        viewModelScope.launch(Dispatchers.IO) {
            val hops = NetworkUtils.traceLocalHops()
            _state.update { it.copy(localHops = hops, upstreamProbed = true) }
        }
    }

    fun setManualPrimaryRouter(ip: String) {
        val updated = _state.value.settings.copy(manualPrimaryRouterIp = ip.trim())
        _state.update { it.copy(settings = updated) }
        viewModelScope.launch { repo.saveSettings(updated) }
    }

    private fun applyDevices(devs: List<DeviceInfo>, completed: Boolean, saveSnapshot: Boolean) {
        val lCtx = localizedContext()
        val risks = RiskAnalyzer.analyze(devs, RiskStrings.fromContext(lCtx))
        val score = RiskAnalyzer.score(risks)
        val gwIp = _state.value.netContext.gatewayIp
        val gwDev = devs.firstOrNull { it.ipAddress == gwIp }
        val gwMac = gwDev?.macAddress ?: ""
        val netKey = DeviceBaseline.networkKey(gwIp, gwMac, _state.value.scanRangeInput)
        val baseline = _state.value.baselines[netKey]
        val diff = DeviceBaseline.diff(baseline, devs, gwIp, gwMac, BaselineStrings.fromContext(lCtx))

        val annotatedDevs = if (diff.hasBaseline) {
            val flagged = diff.findings.map { it.device.ipAddress }.toSet()
            devs.map { d -> d.copy(isInBaseline = d.ipAddress !in flagged) }
        } else devs

        if (diff.hasBaseline && diff.findings.isNotEmpty() && _state.value.settings.alertOnUnknownDevice) {
            pushAlert(
                AlertLevel.Warning,
                lCtx.getString(R.string.notif_new_devices_title, diff.findings.size),
                diff.findings.take(3).joinToString("; ") { "${it.device.ipAddress}: ${it.detail}" },
                dedupKey = "rogue_${netKey}_${diff.findings.size}"
            )
        }
        val crit = RiskAnalyzer.criticalCount(risks)
        if (crit > 0) {
            pushAlert(
                AlertLevel.Critical,
                lCtx.getString(R.string.notif_critical_risk_title, crit),
                risks.first().title,
                dedupKey = "crit_${risks.first().ip}_${crit}"
            )
        }

        _state.update { st ->
            st.copy(
                lanDevices = annotatedDevs,
                risks = risks,
                securityScore = score,
                baselineDiff = diff,
                lastScanCompleted = completed
            )
        }

        if (saveSnapshot && annotatedDevs.isNotEmpty()) {
            val snap = ScanSnapshot(
                id = UUID.randomUUID().toString().take(8),
                timestampMillis = System.currentTimeMillis(),
                subnet = NetworkUtils.normalizeSubnetKey(_state.value.scanRangeInput),
                mode = _state.value.scanMode.name,
                totalOnline = annotatedDevs.count { it.status == "Online" },
                completed = completed,
                gatewayIp = gwIp,
                gatewayMac = gwMac,
                devices = annotatedDevs
            )
            viewModelScope.launch {
                repo.saveSnapshot(snap)
                val all = repo.loadSnapshots()
                _state.update { st ->
                    val cmp = if (all.size >= 2) SnapshotComparer.compare(all[1], all[0], CompareStrings.fromContext(localizedContext())) else st.comparison
                    st.copy(snapshots = all, comparison = cmp)
                }
            }
        }
    }

    // ---- Device Actions ----
    fun inspectDevice(device: DeviceInfo) {
        _state.update {
            it.copy(
                inspectedDevice = device,
                inspectedSsl = null,
                inspectedSnmp = null,
                inspectedPing = null,
                isInspectingDevice = true
            )
        }
        viewModelScope.launch {
            val ssl = if (device.openPorts.contains("443") || device.openPorts.contains("8443")) {
                val p = if (device.openPorts.contains("8443") && !device.openPorts.contains("443(")) 8443 else 443
                SslCertificateInspector.inspect(device.ipAddress, p)
            } else null
            val snmp = MiniSnmpClient.query(device.ipAddress)
            _state.update {
                it.copy(
                    inspectedSsl = ssl,
                    inspectedSnmp = snmp,
                    isInspectingDevice = false
                )
            }
        }
    }

    fun pingInspectedHost(ip: String) {
        if (ip.isBlank()) return
        _state.update { it.copy(inspectedPing = HostPingSummary(isRunning = true)) }
        viewModelScope.launch {
            val rtts = mutableListOf<Double>()
            for (i in 1..3) {
                val res = PingHelper.ping(ip, 800)
                if (res.isAlive) rtts += (res.rttMs ?: 1.0)
                _state.update {
                    it.copy(
                        inspectedPing = HostPingSummary(
                            isRunning = i < 3,
                            sent = i,
                            received = rtts.size,
                            avgMs = if (rtts.isNotEmpty()) rtts.average() else null
                        )
                    )
                }
                if (i < 3) delay(250)
            }
        }
    }

    fun copyToClipboard(label: String, value: String, isSensitive: Boolean = false) {
        if (value.isBlank()) return
        val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(ClipboardHelper.buildClipData(label, value, isSensitive = isSensitive))
        val lCtx = localizedContext()
        if (isSensitive) {
            showToast(lCtx.getString(R.string.action_copied_sensitive_fmt, label))
            clipboardClearJob?.cancel()
            clipboardClearJob = viewModelScope.launch {
                delay(ClipboardHelper.AUTO_CLEAR_DELAY_MS)
                ClipboardHelper.clearIfMatches(cm, value)
            }
        } else {
            showToast(lCtx.getString(R.string.action_copied_fmt, value))
        }
    }

    fun clearAlerts() {
        _state.update { it.copy(alerts = emptyList()) }
    }

    fun dismissInspectDevice() {
        _state.update { it.copy(inspectedDevice = null, inspectedPing = null) }
    }

    fun sendWakeOnLan(mac: String) {
        val lCtx = localizedContext()
        viewModelScope.launch(Dispatchers.IO) {
            val res = NetworkUtils.sendWakeOnLan(mac)
            if (res.isSuccess) showToast(lCtx.getString(R.string.wol_sent, mac))
            else showToast(lCtx.getString(R.string.wol_error, res.exceptionOrNull()?.message.orEmpty()))
        }
    }

    fun updateDeviceNote(ip: String, note: String) {
        _state.update { st ->
            st.copy(lanDevices = st.lanDevices.map { if (it.ipAddress == ip) it.copy(note = note) else it })
        }
    }

    // ---- Baseline ----
    fun setCurrentAsBaseline() {
        val lCtx = localizedContext()
        val devs = _state.value.lanDevices
        if (devs.isEmpty()) {
            showToast(lCtx.getString(R.string.baseline_empty_toast))
            return
        }
        val gwIp = _state.value.netContext.gatewayIp
        val gwMac = devs.firstOrNull { it.ipAddress == gwIp }?.macAddress ?: ""
        val key = DeviceBaseline.networkKey(gwIp, gwMac, _state.value.scanRangeInput)
        val name = _state.value.wifiSnapshot.ssid.ifBlank { _state.value.scanRangeInput }
        val base = DeviceBaseline.createFromDevices(devs, key, name, gwIp, gwMac)
        viewModelScope.launch {
            val updated = _state.value.baselines + (key to base)
            repo.saveBaselines(updated)
            _state.update { it.copy(baselines = updated) }
            applyDevices(devs, completed = _state.value.lastScanCompleted, saveSnapshot = false)
            showToast(lCtx.getString(R.string.baseline_saved_toast, base.entries.size))
        }
    }

    fun approveDeviceToBaseline(dev: DeviceInfo) {
        val lCtx = localizedContext()
        val gwIp = _state.value.netContext.gatewayIp
        val gwMac = _state.value.lanDevices.firstOrNull { it.ipAddress == gwIp }?.macAddress ?: ""
        val key = DeviceBaseline.networkKey(gwIp, gwMac, _state.value.scanRangeInput)
        val existing = _state.value.baselines[key] ?: NetworkBaseline(
            networkKey = key,
            networkName = _state.value.wifiSnapshot.ssid,
            gatewayIp = gwIp,
            gatewayMac = gwMac
        )
        val entry = BaselineEntry(dev.macAddress.uppercase(), dev.ipAddress, dev.hostname, dev.brand, dev.note)
        val updatedBase = existing.copy(entries = existing.entries + entry)
        viewModelScope.launch {
            val updated = _state.value.baselines + (key to updatedBase)
            repo.saveBaselines(updated)
            _state.update { it.copy(baselines = updated) }
            applyDevices(_state.value.lanDevices, completed = _state.value.lastScanCompleted, saveSnapshot = false)
            showToast(lCtx.getString(R.string.baseline_approved_toast, dev.ipAddress))
        }
    }

    fun clearCurrentBaseline() {
        val lCtx = localizedContext()
        val gwIp = _state.value.netContext.gatewayIp
        val gwMac = _state.value.lanDevices.firstOrNull { it.ipAddress == gwIp }?.macAddress ?: ""
        val key = DeviceBaseline.networkKey(gwIp, gwMac, _state.value.scanRangeInput)
        viewModelScope.launch {
            val updated = _state.value.baselines - key
            repo.saveBaselines(updated)
            _state.update { it.copy(baselines = updated) }
            applyDevices(_state.value.lanDevices, completed = _state.value.lastScanCompleted, saveSnapshot = false)
            showToast(lCtx.getString(R.string.baseline_cleared_toast))
        }
    }

    // ---- Cameras ----
    fun scanCameras() {
        val lCtx = localizedContext()
        val parsed = NetworkUtils.parseIpRange(_state.value.scanRangeInput)
        if (!parsed.isValid) {
            showToast(parsed.localizedError(lCtx))
            return
        }
        val ips = parsed.ips.take(512)
        _state.update { it.copy(isScanningCameras = true) }
        viewModelScope.launch {
            val cams = LanScanEngine.scanCameras(lCtx, ips) { }
            _state.update { it.copy(isScanningCameras = false, cameraDevices = cams) }
            showToast(lCtx.getString(R.string.cam_found_toast, cams.size))
        }
    }

    fun openUrl(url: String) {
        val lCtx = localizedContext()
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        } catch (_: Exception) {
            showToast(lCtx.getString(R.string.action_open_link_failed, url))
        }
    }

    // ---- IT Assets ----
    fun updateAsset(device: DeviceInfo, asset: AssetInfo) {
        val lCtx = localizedContext()
        val key = device.macAddress.takeIf { it.length == 17 } ?: device.ipAddress
        val updated = _state.value.assets + (key to asset.copy(key = key))
        _state.update { it.copy(assets = updated) }
        viewModelScope.launch {
            repo.saveAssets(updated)
            showToast(lCtx.getString(R.string.assets_saved_toast, device.ipAddress))
        }
    }

    // ---- Compare ----
    fun compareSnapshots(oldId: String, newId: String) {
        val lCtx = localizedContext()
        val snaps = _state.value.snapshots
        val oldS = snaps.firstOrNull { it.id == oldId }
        val newS = snaps.firstOrNull { it.id == newId }
        if (oldS == null || newS == null || oldS.id == newS.id) {
            showToast(lCtx.getString(R.string.cmp_select_two_toast))
            return
        }
        val cmp = SnapshotComparer.compare(oldS, newS, CompareStrings.fromContext(lCtx))
        _state.update { it.copy(comparison = cmp) }
    }

    // ---- WAN Scan ----
    fun setWanTarget(target: String) = _state.update { it.copy(wanTargetInput = target) }
    fun setWanRangeMode(mode: Int) = _state.update { it.copy(wanRangeMode = mode) }
    fun setWanCustomPorts(ports: String) = _state.update { it.copy(wanCustomPorts = ports) }

    fun startWanScan() {
        val lCtx = localizedContext()
        if (_state.value.isScanningWan) {
            wanScanJob?.cancel()
            _state.update { it.copy(isScanningWan = false) }
            return
        }
        val target = _state.value.wanTargetInput.trim()
        if (target.isBlank()) {
            showToast(lCtx.getString(R.string.wan_err_target))
            return
        }
        val ports = when (_state.value.wanRangeMode) {
            0 -> com.example.core.Constants.TOP_100_PORTS.toList()
            1 -> com.example.core.Constants.WEB_ADMIN_PORTS.toList()
            else -> WanScanEngine.parseCustomPorts(_state.value.wanCustomPorts)
        }
        if (ports.isEmpty()) {
            showToast(lCtx.getString(R.string.wan_err_ports))
            return
        }

        _state.update {
            it.copy(
                isScanningWan = true,
                wanProgressFraction = 0.05f,
                wanResults = emptyList(),
                wanGeoIp = null,
                wanResolvedIp = "",
                wanResolvedAll = emptyList()
            )
        }
        wanScanJob = viewModelScope.launch {
            val (ip, _) = WanScanEngine.resolveTarget(target)
            if (ip.isBlank()) {
                _state.update { it.copy(isScanningWan = false) }
                showToast(lCtx.getString(R.string.wan_err_resolve, target))
                return@launch
            }
            val allRecs = WanScanEngine.resolveAllRecords(target)
            _state.update { it.copy(wanResolvedIp = ip, wanResolvedAll = allRecs) }
            launch {
                val geo = WanScanEngine.lookupGeoIp(ip)
                _state.update { it.copy(wanGeoIp = geo) }
            }
            val res = WanScanEngine.scanPorts(ip, ports) { done, total ->
                _state.update { it.copy(wanProgressFraction = done.toFloat() / total.coerceAtLeast(1)) }
            }
            _state.update {
                it.copy(
                    isScanningWan = false,
                    wanProgressFraction = 1f,
                    wanResults = res
                )
            }
        }
    }

    // ---- Realtime IP Monitor ----
    fun setMonitorTargetIp(ip: String) {
        _state.update { it.copy(monitor = it.monitor.copy(targetIp = ip)) }
    }

    fun toggleMonitor() {
        val lCtx = localizedContext()
        val running = _state.value.monitor.isRunning
        if (running) {
            PingHelper.cancelProcesses(PingGroup.MONITOR)
            monitorJob?.cancel()
            ScanCoordinator.updateMonitorStatus("", "", active = false)
            _state.update { it.copy(monitor = it.monitor.copy(isRunning = false)) }
            return
        }
        val ip = _state.value.monitor.targetIp.trim()
        if (ip.isBlank()) {
            showToast(lCtx.getString(R.string.mon_enter_ip_toast))
            return
        }
        if (!guardNotificationBeforeBackgroundTask { toggleMonitor() }) {
            return
        }

        _state.update {
            it.copy(
                monitor = MonitorUiState(
                    targetIp = ip,
                    isRunning = true,
                    samples = emptyList()
                )
            )
        }
        val fgsTitle = lCtx.getString(R.string.fgs_monitoring_title, ip)
        ScanCoordinator.updateMonitorStatus(fgsTitle, lCtx.getString(R.string.fgs_monitoring_subtitle, 0, 0), active = true)
        ScanForegroundService.start(getApplication())

        val job = viewModelScope.launch {
            var alertedDown = false
            try {
                while (isActive) {
                    val res = PingHelper.ping(ip, 900, PingGroup.MONITOR)
                    val now = System.currentTimeMillis()
                    _state.update { st ->
                        val m = st.monitor
                        val sent = m.sentCount + 1
                        val lost = if (res.isAlive) m.lostCount else m.lostCount + 1
                        val consec = if (res.isAlive) 0 else m.consecutiveFailures + 1
                        val downSec = if (res.isAlive) m.downtimeSeconds else m.downtimeSeconds + 2
                        val sample = MonitorSample(now, res.isAlive, res.rttMs)
                        if (consec == 3 && !alertedDown && st.settings.alertOnOffline) {
                            alertedDown = true
                            pushAlert(
                                AlertLevel.Critical,
                                lCtx.getString(R.string.notif_monitor_down_title, ip),
                                lCtx.getString(R.string.notif_monitor_down_body, ip),
                                dedupKey = "monitor_down_$ip"
                            )
                        } else if (res.isAlive && alertedDown) {
                            alertedDown = false
                            pushAlert(
                                AlertLevel.Info,
                                lCtx.getString(R.string.notif_monitor_up_title, ip),
                                lCtx.getString(R.string.notif_monitor_up_body, downSec),
                                dedupKey = "monitor_up_$ip"
                            )
                        }
                        ScanCoordinator.updateMonitorStatus(
                            fgsTitle,
                            lCtx.getString(R.string.fgs_monitoring_subtitle, sent, lost),
                            active = true
                        )
                        st.copy(
                            monitor = m.copy(
                                sentCount = sent,
                                lostCount = lost,
                                consecutiveFailures = consec,
                                downtimeSeconds = downSec,
                                lastRttMs = res.rttMs,
                                lastIsUp = res.isAlive,
                                samples = (m.samples + sample).takeLast(60)
                            )
                        )
                    }
                    delay(1500)
                }
            } finally {
                ScanCoordinator.updateMonitorStatus("", "", active = false)
            }
        }
        monitorJob = job
        ScanCoordinator.registerJob(job)
    }

    // ---- Speed Test ----
    fun toggleSpeedTest() {
        val lCtx = localizedContext()
        if (_state.value.isTestingSpeed) {
            speedJob?.cancel()
            _state.update { it.copy(isTestingSpeed = false, speedProgress = SpeedProgress(lCtx.getString(R.string.speed_cancelled))) }
            return
        }
        val wifi = _state.value.wifiSnapshot
        _state.update {
            it.copy(
                isTestingSpeed = true,
                speedProgress = SpeedProgress(lCtx.getString(R.string.speed_init), fraction = 0.02f)
            )
        }
        speedJob = viewModelScope.launch {
            try {
                val res = SpeedTestEngine.runCloudflareTest(
                    context = lCtx,
                    ssid = wifi.ssid,
                    rssi = wifi.rssi
                ) { prog ->
                    _state.update { it.copy(speedProgress = prog) }
                }
                val updated = repo.saveSpeedResult(res)
                _state.update { it.copy(isTestingSpeed = false, speedHistory = updated) }
                if (res.downMbps in 0.01..5.0) {
                    LocalNotifier.notifyAlert(
                        context = getApplication(),
                        dedupKey = "slow_speed_${System.currentTimeMillis() / 300_000L}",
                        title = lCtx.getString(R.string.notif_slow_speed_title),
                        message = lCtx.getString(
                            R.string.notif_slow_speed_body,
                            String.format(Locale.US, "%.1f", res.downMbps),
                            String.format(Locale.US, "%.1f", res.upMbps)
                        )
                    )
                }
            } catch (_: CancellationException) {
                _state.update { it.copy(isTestingSpeed = false, speedProgress = SpeedProgress(lCtx.getString(R.string.speed_ready))) }
            } catch (e: Exception) {
                val safeMsg = AppLogger.redact(e.message ?: e.javaClass.simpleName)
                _state.update { it.copy(isTestingSpeed = false, speedProgress = SpeedProgress(safeMsg)) }
                showToast(lCtx.getString(R.string.speed_error_toast, safeMsg))
            }
        }
    }

    // ---- Saved WiFi Notes & Profiles ----
    fun refreshSavedWifi(showFeedback: Boolean = true) {
        val lCtx = localizedContext()
        viewModelScope.launch {
            val discovered = withContext(Dispatchers.IO) {
                WifiScannerRepository.readOsConfiguredProfiles(getApplication())
            }
            val currentList = _state.value.savedWifiNotes
            val existingByKey = currentList.associateBy { it.ssid.trim().lowercase() }.toMutableMap()
            var added = 0
            for (d in discovered) {
                val key = d.ssid.trim().lowercase()
                if (!existingByKey.containsKey(key)) {
                    existingByKey[key] = d
                    added++
                }
            }
            val merged = existingByKey.values.sortedByDescending { it.updatedAtMillis }
            if (added > 0) {
                _state.update { it.copy(savedWifiNotes = merged) }
                repo.saveWifiNotes(merged)
            }
            if (showFeedback) {
                showToast(lCtx.getString(R.string.saved_wifi_refreshed_toast, merged.size))
            }
        }
    }

    fun upsertWifiNote(
        ssid: String,
        security: String,
        band: String,
        note: String,
        password: String = "",
        encryption: String = if (security.equals("Open", true)) "None" else "AES (CCMP)",
        connectMode: String = "Auto",
        isHidden: Boolean = false,
        scope: String = "Personal"
    ) {
        if (ssid.isBlank()) return
        val lCtx = localizedContext()
        val cleanSsid = ssid.trim()
        val prevExisting = _state.value.savedWifiNotes.firstOrNull { it.ssid.equals(cleanSsid, ignoreCase = true) }
        val resolvedPassword = password.ifBlank { "" }
        val keepRawEncrypted = if (resolvedPassword.isBlank() && prevExisting?.decryptFailed == true) prevExisting.rawEncryptedPassword else ""
        val stillDecryptFailed = resolvedPassword.isBlank() && prevExisting?.decryptFailed == true && keepRawEncrypted.isNotBlank()
        val item = SavedWifiNote(
            ssid = cleanSsid,
            security = security.trim().ifBlank { "WPA2/WPA3" },
            band = band.trim(),
            note = note.trim(),
            updatedAtMillis = System.currentTimeMillis(),
            password = resolvedPassword,
            encryption = encryption.trim().ifBlank { "AES (CCMP)" },
            connectMode = connectMode.trim().ifBlank { "Auto" },
            isHidden = isHidden,
            scope = scope.trim().ifBlank { "Personal" },
            fromOsConfig = false,
            decryptFailed = stillDecryptFailed,
            rawEncryptedPassword = keepRawEncrypted
        )
        val updated = (_state.value.savedWifiNotes.filterNot { it.ssid.equals(cleanSsid, ignoreCase = true) } + item)
            .sortedByDescending { it.updatedAtMillis }
        _state.update { it.copy(savedWifiNotes = updated) }
        viewModelScope.launch {
            repo.saveWifiNotes(updated)
            showToast(lCtx.getString(R.string.saved_wifi_saved_toast, cleanSsid))
        }
    }

    fun deleteWifiNote(ssid: String) {
        val updated = _state.value.savedWifiNotes.filterNot { it.ssid == ssid }
        _state.update { it.copy(savedWifiNotes = updated) }
        viewModelScope.launch { repo.saveWifiNotes(updated) }
    }

    // ---- Settings, OUI Updater, GitHub Release Checker & Alerts ----
    fun updateSettings(newSettings: AppSettingsData) {
        val lCtx = localizedContext(newSettings.language)
        val prev = _state.value.settings
        val langChanged = newSettings.language != prev.language
        val turningOnPeriodic = newSettings.periodicMonitorEnabled && (!prev.periodicMonitorEnabled || newSettings.periodicAnchorGatewayIp.isBlank())
        val currentNet = _state.value.netContext
        val currentWifi = _state.value.wifiSnapshot
        val anchoredSettings = when {
            turningOnPeriodic && currentNet.isWifi && currentNet.gatewayIp.isNotBlank() -> {
                val cleanSsid = currentWifi.ssid.takeIf { it.isNotBlank() && !it.startsWith("(") }.orEmpty()
                newSettings.copy(
                    periodicAnchorGatewayIp = currentNet.gatewayIp,
                    periodicAnchorSsid = cleanSsid
                )
            }
            !newSettings.periodicMonitorEnabled -> {
                newSettings.copy(periodicAnchorGatewayIp = "", periodicAnchorSsid = "")
            }
            else -> newSettings
        }
        val remainingErrors = _state.value.settingsDecryptErrorFields.filter { field ->
            when (field) {
                "telegramBotToken" -> anchoredSettings.telegramBotToken.isBlank()
                "slackBotToken" -> anchoredSettings.slackBotToken.isBlank()
                "webhookUrl" -> anchoredSettings.webhookUrl.isBlank()
                else -> false
            }
        }.toSet()

        _state.update {
            it.copy(
                settings = anchoredSettings,
                hasKeystoreDecryptError = remainingErrors.isNotEmpty(),
                settingsDecryptErrorFields = remainingErrors
            )
        }
        if (langChanged) setLanguage(anchoredSettings.language)
        WorkScheduler.syncPeriodicMonitor(getApplication(), anchoredSettings.periodicMonitorEnabled)
        WorkScheduler.syncPeriodicOuiUpdate(getApplication(), anchoredSettings.ouiAutoUpdateEnabled)
        viewModelScope.launch {
            if (!anchoredSettings.periodicMonitorEnabled || turningOnPeriodic) {
                repo.savePeriodicMonitorState(com.example.engine.PeriodicMonitorState())
            }
            val savedOk = repo.saveSettings(anchoredSettings)
            if (savedOk) {
                showToast(lCtx.getString(R.string.settings_saved_toast))
            } else {
                showToast(lCtx.getString(R.string.keystore_encrypt_error_toast))
            }
        }
    }

    fun testAlertChannels() {
        val lCtx = localizedContext()
        viewModelScope.launch {
            val (_, msg) = AlertService.testChannels(_state.value.settings, AlertStrings.fromContext(lCtx))
            showToast(msg)
        }
    }

    fun sendAdminSummaryReport() {
        val lCtx = localizedContext()
        viewModelScope.launch {
            val s = _state.value.settings
            val sent = AlertService.sendAdminSummaryWithCsv(
                settings = s,
                devices = _state.value.lanDevices,
                alerts = _state.value.alerts,
                monitorState = _state.value.monitor,
                strings = AlertStrings.fromContext(lCtx),
                riskStrings = RiskStrings.fromContext(lCtx),
                exportStrings = ExportStrings.fromContext(lCtx)
            )
            if (sent > 0) showToast(lCtx.getString(R.string.settings_admin_sent_toast, sent))
            else showToast(lCtx.getString(R.string.settings_admin_none_toast))
        }
    }

    fun triggerOuiUpdate(allowMetered: Boolean = false) {
        if (_state.value.isUpdatingOui) return
        val lCtx = localizedContext()
        _state.update { it.copy(isUpdatingOui = true, showMeteredOuiConfirm = false) }
        viewModelScope.launch {
            val outcome = OuiUpdater.updateAll(
                context = getApplication(),
                existingCustomSha256 = _state.value.settings.ouiSha256,
                allowMetered = allowMetered
            )
            if (outcome.requiresMeteredConsent) {
                _state.update { it.copy(isUpdatingOui = false, showMeteredOuiConfirm = true) }
                return@launch
            }
            val newSettings = if (outcome.customSha256.isNotBlank() && outcome.customSha256 != _state.value.settings.ouiSha256) {
                _state.value.settings.copy(ouiSha256 = outcome.customSha256).also { repo.saveSettings(it) }
            } else {
                _state.value.settings
            }
            _state.update {
                it.copy(
                    isUpdatingOui = false,
                    ouiCount = outcome.totalEntries,
                    settings = newSettings
                )
            }
            when {
                outcome.updated && outcome.errorSummary.isBlank() ->
                    showToast(lCtx.getString(R.string.oui_updated_toast, outcome.totalEntries))
                outcome.alreadyLatest && outcome.errorSummary.isBlank() ->
                    showToast(lCtx.getString(R.string.oui_already_latest_toast, outcome.totalEntries))
                outcome.errorSummary.isNotBlank() ->
                    showToast(lCtx.getString(R.string.oui_update_error_toast, outcome.totalEntries, outcome.errorSummary))
                else ->
                    showToast(lCtx.getString(R.string.oui_already_latest_toast, outcome.totalEntries))
            }
        }
    }

    fun dismissMeteredOuiDialog() {
        _state.update { it.copy(showMeteredOuiConfirm = false) }
    }

    fun checkAppUpdate(manual: Boolean) {
        val currentSettings = _state.value.settings
        if (!manual && (!currentSettings.appAutoUpdateEnabled || !AppUpdater.shouldAutoCheck(currentSettings.lastAppUpdateCheckMillis))) {
            return
        }
        val lCtx = localizedContext()
        _state.update { it.copy(isCheckingAppUpdate = true) }
        viewModelScope.launch {
            val res = AppUpdater.checkForUpdate(AppInfo.VERSION)
            val updatedSettings = _state.value.settings.copy(lastAppUpdateCheckMillis = System.currentTimeMillis())
            repo.saveSettings(updatedSettings)
            _state.update {
                it.copy(
                    isCheckingAppUpdate = false,
                    settings = updatedSettings,
                    appUpdateResult = if (res.hasUpdate) res else null
                )
            }
            if (res.error.isNotBlank()) {
                if (manual) showToast(lCtx.getString(R.string.app_update_error, res.error))
            } else if (res.hasUpdate) {
                LocalNotifier.notifyAlert(
                    context = getApplication(),
                    dedupKey = "app_update_${res.latestVersion}",
                    title = lCtx.getString(R.string.notif_update_available_title, res.latestVersion),
                    message = lCtx.getString(R.string.notif_update_available_body)
                )
            } else if (manual) {
                showToast(lCtx.getString(R.string.app_up_to_date, AppInfo.VERSION))
            }
        }
    }

    fun dismissAppUpdateDialog() {
        _state.update { it.copy(appUpdateResult = null) }
    }

    // ---- Exports ----
    fun exportLanCsv(context: Context) {
        val lCtx = localizedContext()
        val devs = _state.value.lanDevices
        if (devs.isEmpty()) { showToast(lCtx.getString(R.string.export_empty_lan)); return }
        val exp = ExportStrings.fromContext(lCtx)
        ReportExporter.shareTextFile(context, "lan_devices", "csv", "text/csv", ReportExporter.devicesCsv(devs, exp), withBom = true, strings = exp)
    }

    fun exportAssetsCsv(context: Context) {
        val lCtx = localizedContext()
        val devs = _state.value.lanDevices
        if (devs.isEmpty()) { showToast(lCtx.getString(R.string.export_empty_assets)); return }
        ReportExporter.shareTextFile(context, "it_assets", "csv", "text/csv", ReportExporter.assetsCsv(devs, _state.value.assets), withBom = true, strings = ExportStrings.fromContext(lCtx))
    }

    fun exportWanCsv(context: Context) {
        val lCtx = localizedContext()
        val res = _state.value.wanResults
        if (res.isEmpty()) { showToast(lCtx.getString(R.string.export_empty_wan)); return }
        ReportExporter.shareTextFile(context, "wan_scan", "csv", "text/csv", ReportExporter.wanCsv(_state.value.wanTargetInput, res), withBom = true, strings = ExportStrings.fromContext(lCtx))
    }

    fun exportSpeedCsv(context: Context) {
        val lCtx = localizedContext()
        val res = _state.value.speedHistory
        if (res.isEmpty()) { showToast(lCtx.getString(R.string.export_empty_speed)); return }
        ReportExporter.shareTextFile(context, "speed_history", "csv", "text/csv", ReportExporter.speedCsv(res), withBom = true, strings = ExportStrings.fromContext(lCtx))
    }

    fun exportWifiCsv(context: Context) {
        val lCtx = localizedContext()
        val snap = _state.value.wifiSnapshot
        if (snap.aps.isEmpty()) { showToast(lCtx.getString(R.string.export_empty_wifi)); return }
        ReportExporter.shareTextFile(
            context,
            "wifi_scan",
            "csv",
            "text/csv",
            ReportExporter.wifiScanCsv(snap, _state.value.wifiWeakThresholdDbm),
            withBom = true,
            strings = ExportStrings.fromContext(lCtx)
        )
    }

    fun exportSavedWifiCsv(context: Context, includePasswords: Boolean) {
        val lCtx = localizedContext()
        val profiles = _state.value.savedWifiNotes
        if (profiles.isEmpty()) { showToast(lCtx.getString(R.string.export_empty_saved_wifi)); return }
        ReportExporter.shareTextFile(
            context,
            "saved_wifi",
            "csv",
            "text/csv",
            ReportExporter.savedWifiCsv(profiles, includePasswords, _state.value.wifiSnapshot.ssid),
            withBom = true,
            strings = ExportStrings.fromContext(lCtx)
        )
    }

    fun exportSurveyHtml(context: Context) {
        val lCtx = localizedContext()
        val exp = ExportStrings.fromContext(lCtx)
        val html = ReportExporter.surveyHtml(
            devices = _state.value.lanDevices,
            wifi = _state.value.wifiSnapshot,
            speeds = _state.value.speedHistory,
            strings = exp,
            riskStrings = RiskStrings.fromContext(lCtx)
        )
        ReportExporter.shareTextFile(context, "network_survey", "html", "text/html", html, withBom = false, strings = exp)
    }

    fun exportCompareHtml(context: Context) {
        val lCtx = localizedContext()
        val cmp = _state.value.comparison ?: run { showToast(lCtx.getString(R.string.export_empty_compare)); return }
        val exp = ExportStrings.fromContext(lCtx)
        ReportExporter.shareTextFile(context, "scan_comparison", "html", "text/html", ReportExporter.comparisonHtml(cmp, exp), withBom = false, strings = exp)
    }
}
