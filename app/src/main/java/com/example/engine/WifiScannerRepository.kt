package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.SupplicantState
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.R
import com.example.core.ChannelAdvisor
import com.example.core.DeviceClassifier
import com.example.core.NetworkUtils
import com.example.model.SavedWifiNote
import com.example.model.WifiApInfo
import com.example.model.WifiSnapshot

object WifiScannerRepository {

    fun hasFineLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    // Fine location alone is enough to read Wi-Fi scan results on every Android version;
    // NEARBY_WIFI_DEVICES (Android 13+) is optional here, so a denied/hidden "Nearby devices" prompt must not block the meter.
    fun hasWifiPermissions(context: Context): Boolean = hasFineLocationPermission(context)

    fun isLocationServiceEnabled(context: Context): Boolean {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
            LocationManagerCompat.isLocationEnabled(lm)
        } catch (_: Exception) {
            true
        }
    }

    fun observeScanResults(context: Context, onResultsAvailable: () -> Unit): () -> Unit {
        val appCtx = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                    onResultsAvailable()
                }
            }
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        ContextCompat.registerReceiver(appCtx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        return {
            try {
                appCtx.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    // Last non-empty scan list: Android sometimes returns an empty list right after a throttled/aborted scan.
    @Volatile private var cachedScanResults: List<ScanResult> = emptyList()
    @Volatile private var cachedScanMillis: Long = 0L
    @Volatile private var lastStartScanRejected: Boolean = false

    @Volatile private var liveWifiInfo: WifiInfo? = null
    @Volatile private var liveWifiInfoMillis: Long = 0L
    @Volatile private var lastLiveNotifyMillis: Long = 0L

    private fun isValidRssi(rssi: Int): Boolean = rssi in -126..-1

    private fun cleanSsid(raw: String?): String {
        val v = raw?.removeSurrounding("\"").orEmpty()
        return if (v == "<unknown ssid>" || v.isBlank()) "" else v
    }

    private fun cleanBssid(raw: String?): String {
        val v = raw?.uppercase().orEmpty()
        return if (v == "02:00:00:00:00:00" || v.isBlank()) "" else v
    }

    /**
     * Live Wi-Fi monitor. The connection RSSI changes while the user walks around, and Android reports it
     * through NetworkCapabilities updates of the Wi-Fi network. On Android 12+ the callback must be created
     * with FLAG_INCLUDE_LOCATION_INFO, otherwise SSID/BSSID are redacted even when location is granted.
     * Returns an unregister function. Safe to call when Wi-Fi permissions are missing.
     */
    fun startLiveMonitor(context: Context, onChanged: () -> Unit): () -> Unit {
        val appCtx = context.applicationContext
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return {}
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        fun handle(caps: NetworkCapabilities) {
            val info = if (Build.VERSION.SDK_INT >= 29) caps.transportInfo as? WifiInfo else null
            if (info != null) {
                liveWifiInfo = info
                liveWifiInfoMillis = System.currentTimeMillis()
            }
            val now = System.currentTimeMillis()
            if (now - lastLiveNotifyMillis >= 1500L) {
                lastLiveNotifyMillis = now
                onChanged()
            }
        }

        val callback: ConnectivityManager.NetworkCallback = if (Build.VERSION.SDK_INT >= 31) {
            object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    handle(networkCapabilities)
                }

                override fun onLost(network: Network) {
                    liveWifiInfo = null
                    lastLiveNotifyMillis = 0L
                    onChanged()
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    handle(networkCapabilities)
                }

                override fun onLost(network: Network) {
                    liveWifiInfo = null
                    lastLiveNotifyMillis = 0L
                    onChanged()
                }
            }
        }

        try {
            cm.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            return {}
        }
        return {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
            liveWifiInfo = null
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun readSnapshot(context: Context, triggerScan: Boolean = false): WifiSnapshot {
        DeviceClassifier.ensureLoaded(context)
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val finePerm = hasFineLocationPermission(context)
        val nearbyPerm = if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else true
        val hasPerm = finePerm
        val locEnabled = isLocationServiceEnabled(context)
        val wifiEnabled = wm?.isWifiEnabled == true
        val netCtx = NetworkUtils.detectLocalNetwork(context)

        // The default network is often NOT the Wi-Fi (mobile data preferred, VPN, Wi-Fi without Internet),
        // so look for the Wi-Fi network explicitly instead of trusting activeNetwork.
        val lanNet: Network? = cm?.let { NetworkUtils.findLanNetwork(it) }
        val lanCaps: NetworkCapabilities? = try { lanNet?.let { cm?.getNetworkCapabilities(it) } } catch (_: Exception) { null }
        val onWifiTransport = lanCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val capsInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= 29) lanCaps?.transportInfo as? WifiInfo else null
        val liveInfo: WifiInfo? = if (System.currentTimeMillis() - liveWifiInfoMillis < 15_000L) liveWifiInfo else null
        val legacyInfo: WifiInfo? = try { wm?.connectionInfo } catch (_: Exception) { null }

        val candidates = listOfNotNull(liveInfo, capsInfo, legacyInfo)
        // Pick each field from the first source that actually has a usable value.
        val ssid = candidates.map { cleanSsid(it.ssid) }.firstOrNull { it.isNotBlank() }.orEmpty()
        val bssid = candidates.map { cleanBssid(it.bssid) }.firstOrNull { it.isNotBlank() }.orEmpty()
        val infoRssi = candidates.map { it.rssi }.firstOrNull { isValidRssi(it) }
        val currentInfo: WifiInfo? = candidates.firstOrNull { isValidRssi(it.rssi) } ?: candidates.firstOrNull()
        val legacyLinked = legacyInfo != null &&
            (legacyInfo.supplicantState == SupplicantState.COMPLETED || legacyInfo.networkId != -1)
        // A valid RSSI is only ever reported while associated (disconnected = -127), so it proves the link by itself.
        val hasWifiLink = wifiEnabled && (onWifiTransport || bssid.isNotBlank() || ssid.isNotBlank() || legacyLinked || infoRssi != null)

        var rssi = infoRssi ?: -127
        val freq = candidates.map { it.frequency }.firstOrNull { it > 0 } ?: 0
        val channel = ChannelAdvisor.frequencyToChannel(freq)
        val band = ChannelAdvisor.bandFromFreq(freq)
        val linkSpeed = currentInfo?.linkSpeed?.takeIf { it > 0 } ?: 0
        val rxMbps = if (Build.VERSION.SDK_INT >= 30) (currentInfo?.rxLinkSpeedMbps?.takeIf { it > 0 } ?: linkSpeed) else linkSpeed
        val txMbps = if (Build.VERSION.SDK_INT >= 30) (currentInfo?.txLinkSpeedMbps?.takeIf { it > 0 } ?: linkSpeed) else linkSpeed

        val aps = mutableListOf<WifiApInfo>()
        var note = ""
        when {
            !finePerm -> note = context.getString(R.string.wifi_perm_missing_location)
            !locEnabled -> note = context.getString(R.string.wifi_location_off_body)
            !wifiEnabled -> note = context.getString(R.string.wifi_enable_hint)
        }

        if ((finePerm || nearbyPerm) && wm != null && wifiEnabled) {
            if (triggerScan && locEnabled) {
                lastStartScanRejected = try {
                    !wm.startScan()
                } catch (_: Exception) {
                    true
                }
            }
            val freshList: List<ScanResult> = try {
                wm.scanResults.orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
            val nowMs = System.currentTimeMillis()
            if (freshList.isNotEmpty()) {
                cachedScanResults = freshList
                cachedScanMillis = nowMs
            }
            val usingCache = freshList.isEmpty() && cachedScanResults.isNotEmpty() && nowMs - cachedScanMillis < 120_000L
            // One entry per BSSID (keep the strongest), Android can report duplicates.
            val scanList: List<ScanResult> = (if (usingCache) cachedScanResults else freshList)
                .groupBy { it.BSSID.orEmpty() }
                .map { (_, g) -> g.maxByOrNull { it.level }!! }
            if (scanList.isEmpty() && note.isBlank() && lastStartScanRejected) {
                note = context.getString(R.string.wifi_scan_throttled)
            }
            for (sr in scanList) {
                val srSsid = sr.SSID?.takeIf { it.isNotBlank() } ?: context.getString(R.string.wifi_hidden_ssid)
                val srBssid = sr.BSSID?.uppercase().orEmpty()
                val srChan = ChannelAdvisor.frequencyToChannel(sr.frequency)
                val srBand = ChannelAdvisor.bandFromFreq(sr.frequency)
                val caps = sr.capabilities.orEmpty()
                val (sec, enc) = ChannelAdvisor.parseCapabilities(caps)
                val std = if (Build.VERSION.SDK_INT >= 30) {
                    ChannelAdvisor.wifiStandardLabel(sr.wifiStandard, srBand, sr.frequency)
                } else {
                    "802.11"
                }
                val chWidth = when (sr.channelWidth) {
                    ScanResult.CHANNEL_WIDTH_40MHZ -> 40
                    ScanResult.CHANNEL_WIDTH_80MHZ -> 80
                    ScanResult.CHANNEL_WIDTH_160MHZ,
                    ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
                    5 -> 320 // CHANNEL_WIDTH_320MHZ on API 33+
                    else -> 20
                }
                val vendor = when {
                    srBssid.length < 8 -> ""
                    NetworkUtils.isRandomMac(srBssid) -> context.getString(R.string.wifi_private_mac)
                    else -> DeviceClassifier.lookupVendorByMac(srBssid)
                }
                aps += WifiApInfo(
                    ssid = srSsid,
                    bssid = srBssid,
                    rssi = sr.level,
                    quality = ChannelAdvisor.rssiToQuality(sr.level),
                    frequencyMhz = sr.frequency,
                    channel = srChan,
                    band = srBand,
                    security = sec,
                    encryption = enc,
                    channelWidthMhz = chWidth,
                    standard = std,
                    vendor = vendor,
                    connected = bssid.isNotBlank() && srBssid.equals(bssid, ignoreCase = true)
                )
            }
        }

        // BSSID/SSID can be redacted (no location): match the connected AP by SSID (+ frequency) instead.
        if (hasWifiLink && aps.none { it.connected } && ssid.isNotBlank()) {
            val sameSsid = aps.withIndex().filter { it.value.ssid == ssid }
            val pick = (sameSsid.filter { freq > 0 && it.value.frequencyMhz == freq }.maxByOrNull { it.value.rssi }
                ?: sameSsid.maxByOrNull { it.value.rssi })
            if (pick != null) aps[pick.index] = pick.value.copy(connected = true)
        }
        // Last resort: the connection reports no RSSI (rare), take the level of the matching scan entry.
        if (!isValidRssi(rssi) && hasWifiLink) {
            aps.firstOrNull { it.connected }?.let { rssi = it.rssi }
        }
        val connected = hasWifiLink && isValidRssi(rssi)
        val quality = ChannelAdvisor.rssiToQuality(rssi)
        val connectedAp = aps.firstOrNull { it.connected }
        val infoStandard = if (Build.VERSION.SDK_INT >= 30 && currentInfo != null) {
            ChannelAdvisor.wifiStandardLabel(currentInfo.wifiStandard, band, freq)
        } else "802.11"
        val currentStandard = connectedAp?.standard?.takeIf { it.isNotBlank() } ?: infoStandard
        val infoSecurity = if (Build.VERSION.SDK_INT >= 31 && currentInfo != null) {
            when (currentInfo.currentSecurityType) {
                WifiInfo.SECURITY_TYPE_SAE -> "WPA3-Personal"
                WifiInfo.SECURITY_TYPE_PSK -> "WPA2-Personal"
                WifiInfo.SECURITY_TYPE_EAP, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "Enterprise"
                WifiInfo.SECURITY_TYPE_OWE -> "OWE (Enhanced Open)"
                WifiInfo.SECURITY_TYPE_OPEN -> "Open"
                WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                else -> "WPA2/WPA3"
            }
        } else "WPA2/WPA3"
        val currentSecurity = connectedAp?.security?.takeIf { it.isNotBlank() } ?: infoSecurity

        val diag = "api=${Build.VERSION.SDK_INT} wifiOn=$wifiEnabled lanNet=${lanNet != null} wifiTransport=$onWifiTransport " +
            "rssi[live=${liveInfo?.rssi} caps=${capsInfo?.rssi} legacy=${legacyInfo?.rssi}] " +
            "ssid=${if (ssid.isBlank()) "-" else "ok"} bssid=${if (bssid.isBlank()) "-" else "ok"} " +
            "perm[fine=$finePerm nearby=$nearbyPerm loc=$locEnabled] aps=${aps.size}"
        return WifiSnapshot(
            hasPermission = hasPerm,
            hasFineLocationPermission = finePerm,
            hasNearbyWifiPermission = nearbyPerm,
            locationServiceEnabled = locEnabled,
            wifiEnabled = wifiEnabled,
            connected = connected,
            ssid = ssid.ifBlank {
                if (connected) context.getString(R.string.wifi_ssid_needs_location) else ""
            },
            bssid = bssid,
            rssi = if (connected) rssi else 0,
            quality = if (connected) quality else 0,
            frequencyMhz = freq,
            channel = channel,
            band = band,
            standard = currentStandard,
            linkSpeedMbps = linkSpeed,
            rxMbps = rxMbps,
            txMbps = txMbps,
            security = currentSecurity,
            localIp = netCtx.localIp,
            gatewayIp = netCtx.gatewayIp,
            aps = aps.sortedByDescending { it.rssi },
            statusNote = note,
            diagnostics = diag,
            lastUpdatedMillis = System.currentTimeMillis()
        )
    }

    /**
     * Best-effort discovery of OS-known Wi-Fi profiles (active connected SSID + configuredNetworks on Android <= 9).
     * Never returns system PSKs because Android blocks third-party apps from reading saved Wi-Fi passwords.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun readOsConfiguredProfiles(context: Context): List<SavedWifiNote> {
        val out = linkedMapOf<String, SavedWifiNote>()
        val snap = readSnapshot(context, triggerScan = false)
        if (snap.connected && snap.ssid.isNotBlank() && !snap.ssid.startsWith("(")) {
            val enc = if (snap.security.equals("Open", ignoreCase = true)) "None" else "AES (CCMP)"
            out[snap.ssid.lowercase()] = SavedWifiNote(
                ssid = snap.ssid,
                security = snap.security.ifBlank { "WPA2/WPA3" },
                band = snap.band,
                note = "",
                updatedAtMillis = System.currentTimeMillis(),
                password = "",
                encryption = enc,
                connectMode = "Auto",
                isHidden = false,
                scope = "Personal",
                fromOsConfig = true
            )
        }
        if (Build.VERSION.SDK_INT < 29 && hasWifiPermissions(context)) {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val configs = try { wm?.configuredNetworks.orEmpty() } catch (_: Exception) { emptyList() }
            for (cfg in configs) {
                val cleanSsid = cfg.SSID?.removeSurrounding("\"").orEmpty().trim()
                if (cleanSsid.isBlank()) continue
                val key = cleanSsid.lowercase()
                if (out.containsKey(key)) continue
                val sec = when {
                    cfg.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.SAE) -> "WPA3-Personal"
                    cfg.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.WPA_PSK) -> "WPA2-Personal"
                    cfg.allowedKeyManagement.get(android.net.wifi.WifiConfiguration.KeyMgmt.WPA_EAP) -> "Enterprise"
                    else -> "Open"
                }
                val enc = if (sec == "Open") "None" else "AES (CCMP)"
                out[key] = SavedWifiNote(
                    ssid = cleanSsid,
                    security = sec,
                    band = "",
                    note = "",
                    updatedAtMillis = System.currentTimeMillis(),
                    password = "",
                    encryption = enc,
                    connectMode = "Auto",
                    isHidden = cfg.hiddenSSID,
                    scope = "Personal",
                    fromOsConfig = true
                )
            }
        }
        return out.values.toList()
    }
}
