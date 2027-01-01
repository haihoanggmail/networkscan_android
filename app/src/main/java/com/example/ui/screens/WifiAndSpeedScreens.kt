package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ChannelAdvisor
import com.example.core.SignalQualityTier
import com.example.model.WifiApInfo
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private fun estimateDistanceMeters(rssi: Int, freqMhz: Int): Double {
    if (freqMhz <= 0 || rssi >= 0) return 0.0
    val exp = (27.55 - 20.0 * Math.log10(freqMhz.toDouble()) + Math.abs(rssi)) / 20.0
    return Math.pow(10.0, exp)
}

private fun formatDistance(m: Double): String =
    if (m < 10.0) String.format(Locale.US, "%.1f", m) else String.format(Locale.US, "%.0f", m)

@Composable
private fun proximityLabel(rssi: Int): String = stringResource(
    when {
        rssi >= -50 -> R.string.wifi_prox_very_near
        rssi >= -65 -> R.string.wifi_prox_near
        rssi >= -78 -> R.string.wifi_prox_mid
        else -> R.string.wifi_prox_far
    }
)

@Composable
private fun tierLabelAndColor(rssi: Int, weakThresholdDbm: Int): Pair<String, Color> {
    val tier = ChannelAdvisor.rssiToTier(rssi, weakThresholdDbm)
    return when (tier) {
        SignalQualityTier.Strong -> stringResource(R.string.wifi_tier_strong) to HachihiColors.Success
        SignalQualityTier.Good -> stringResource(R.string.wifi_tier_good) to HachihiColors.Accent
        SignalQualityTier.Fair -> stringResource(R.string.wifi_tier_fair) to HachihiColors.Warning
        SignalQualityTier.Weak -> stringResource(R.string.wifi_tier_weak) to HachihiColors.Danger
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiProScreen(
    state: MainUiState,
    onRefreshWifi: () -> Unit,
    onLiveTick: () -> Unit = {},
    onTogglePause: (Boolean) -> Unit = {},
    onCycleInterval: (Int) -> Unit = {},
    onCycleWeakThreshold: (Int) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onExportWifiCsv: () -> Unit = {},
    onQuickSaveAp: (WifiApInfo) -> Unit = {}
) {
    val context = LocalContext.current
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshWifi()
    }

    LaunchedEffect(Unit) {
        onRefreshWifi()
    }

    // Live meter: re-read the connection signal every second, only while this screen is open and not paused.
    val liveTick by rememberUpdatedState(onLiveTick)
    LaunchedEffect(state.wifiPollingPaused) {
        while (!state.wifiPollingPaused) {
            delay(1000L)
            liveTick()
        }
    }

    var filterQuery by remember { mutableStateOf("") }
    var bandFilter by remember { mutableStateOf("ALL") } // ALL, 2.4, 5, 6
    var isTableView by remember { mutableStateOf(true) }
    var activeSubTab by remember { mutableIntStateOf(0) } // 0=Signal, 1=2.4G, 2=5G, 3=6G, 4=Advisor, 5=Log

    val w = state.wifiSnapshot
    val adv = state.channelAdvice
    val weakThresh = state.wifiWeakThresholdDbm
    val (_, sigColor) = if (w.connected) tierLabelAndColor(w.rssi, weakThresh) else ("" to HachihiColors.TextMuted)
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val cnt24 = remember(w.aps) { w.aps.count { it.band == "2.4" } }
    val cnt5 = remember(w.aps) { w.aps.count { it.band == "5" } }
    val cnt6 = remember(w.aps) { w.aps.count { it.band == "6" } }

    val filteredAps = remember(w.aps, filterQuery, bandFilter) {
        w.aps.filter { ap ->
            val bandOk = bandFilter == "ALL" || ap.band == bandFilter
            val q = filterQuery.trim()
            val qOk = q.isBlank() ||
                ap.ssid.contains(q, ignoreCase = true) ||
                ap.bssid.contains(q, ignoreCase = true) ||
                ap.vendor.contains(q, ignoreCase = true) ||
                ap.standard.contains(q, ignoreCase = true) ||
                ap.security.contains(q, ignoreCase = true)
            bandOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!w.hasPermission) {
            item(key = "wifi_perm_card") {
                val missingRes = when {
                    !w.hasFineLocationPermission && !w.hasNearbyWifiPermission -> R.string.wifi_perm_missing_both
                    !w.hasFineLocationPermission -> R.string.wifi_perm_missing_location
                    else -> R.string.wifi_perm_missing_nearby
                }
                Spacer(Modifier.height(4.dp))
                HachihiCard(borderColor = HachihiColors.Warning) {
                    Text(stringResource(R.string.wifi_perm_title), style = MaterialTheme.typography.titleMedium, color = HachihiColors.Warning)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(missingRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val missing = buildList {
                                    if (!w.hasFineLocationPermission) add(Manifest.permission.ACCESS_FINE_LOCATION)
                                    if (Build.VERSION.SDK_INT >= 33 && !w.hasNearbyWifiPermission) {
                                        add(Manifest.permission.NEARBY_WIFI_DEVICES)
                                    }
                                }.ifEmpty {
                                    listOf(Manifest.permission.ACCESS_FINE_LOCATION)
                                }
                                permLauncher.launch(missing.toTypedArray())
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("wifi_grant_permission_button")
                        ) {
                            Text(stringResource(R.string.wifi_perm_btn))
                        }
                        OutlinedButton(
                            onClick = {
                                try {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                }
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("wifi_open_app_settings_button")
                        ) {
                            Text(stringResource(R.string.wifi_open_app_settings_btn))
                        }
                    }
                }
            }
        } else if (!w.locationServiceEnabled) {
            item(key = "wifi_location_off_card") {
                Spacer(Modifier.height(4.dp))
                HachihiCard(borderColor = HachihiColors.Warning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = HachihiColors.Warning)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wifi_location_off_title), style = MaterialTheme.typography.titleMedium, color = HachihiColors.Warning)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.wifi_location_off_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_enable_location_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Warning, contentColor = HachihiColors.Deep)
                    ) {
                        Text(stringResource(R.string.wifi_enable_location_btn))
                    }
                }
            }
        } else if (!w.wifiEnabled) {
            item(key = "wifi_disabled_card") {
                Spacer(Modifier.height(4.dp))
                HachihiCard(borderColor = HachihiColors.Warning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = HachihiColors.Warning)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wifi_enable_hint), style = MaterialTheme.typography.titleMedium, color = HachihiColors.Warning)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(stringResource(R.string.wifi_open_settings_btn))
                    }
                }
            }
        }

        // Toolbar matching Windows Wi-Fi Meter
        item(key = "wifi_toolbar") {
            Spacer(Modifier.height(2.dp))
            HachihiCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onRefreshWifi,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_refresh_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_refresh))
                    }
                    OutlinedButton(
                        onClick = { onTogglePause(!state.wifiPollingPaused) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_pause_button")
                    ) {
                        Icon(
                            if (state.wifiPollingPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(if (state.wifiPollingPaused) R.string.wifi_resume_btn else R.string.wifi_pause_btn))
                    }
                    OutlinedButton(
                        onClick = {
                            val next = when (state.wifiPollingIntervalSec) {
                                2 -> 5
                                5 -> 10
                                else -> 2
                            }
                            onCycleInterval(next)
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_interval_button")
                    ) {
                        Text(stringResource(R.string.wifi_cycle_fmt, state.wifiPollingIntervalSec))
                    }
                    OutlinedButton(
                        onClick = {
                            val next = when (weakThresh) {
                                -70 -> -75
                                -75 -> -80
                                else -> -70
                            }
                            onCycleWeakThreshold(next)
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_threshold_button")
                    ) {
                        Text(stringResource(R.string.wifi_weak_thresh_fmt, weakThresh))
                    }
                    OutlinedButton(
                        onClick = onExportWifiCsv,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("export_wifi_csv_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_export_csv))
                    }
                    OutlinedButton(
                        onClick = onClearHistory,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_clear_history_button")
                    ) {
                        Icon(Icons.Filled.ClearAll, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.wifi_clear_history_btn))
                    }
                }
            }
        }

        // Current connection + Gradient RSSI Meter Gauge (-100 to -30 dBm)
        item(key = "wifi_status_card") {
            val tierText = if (w.connected) tierLabelAndColor(w.rssi, weakThresh).first else stringResource(R.string.wifi_disconnected)
            HachihiCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Wifi, contentDescription = null, tint = sigColor, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val displaySsid = when {
                            !w.connected -> stringResource(R.string.wifi_disconnected)
                            w.ssid == "PERMISSION_REQUIRED" -> stringResource(R.string.wifi_ssid_needs_location)
                            w.ssid == "HIDDEN_SSID" || w.ssid.isBlank() -> stringResource(R.string.wifi_hidden_ssid)
                            else -> w.ssid
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(displaySsid, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (w.connected) {
                                Text("${w.rssi} dBm", style = MaterialTheme.typography.titleMedium, fontFamily = MonoFont, color = sigColor, fontWeight = FontWeight.Bold)
                                StatusPill(tierText, sigColor)
                            }
                        }
                        Text(
                            if (w.connected) {
                                stringResource(R.string.wifi_signal_meta, w.rssi, w.quality, w.channel, w.band)
                            } else {
                                w.statusNote.ifBlank { stringResource(R.string.wifi_enable_hint) }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = HachihiColors.TextSub
                        )
                        if (!w.connected && w.diagnostics.isNotBlank()) {
                            Text(
                                w.diagnostics,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFont,
                                color = HachihiColors.TextMuted
                            )
                        }
                    }
                }

                if (w.connected) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "${w.rssi}",
                            style = MaterialTheme.typography.displayMedium,
                            fontFamily = MonoFont,
                            fontWeight = FontWeight.Bold,
                            color = sigColor
                        )
                        Text(
                            "dBm",
                            style = MaterialTheme.typography.titleMedium,
                            color = HachihiColors.TextSub,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${w.quality}%",
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = MonoFont,
                            fontWeight = FontWeight.SemiBold,
                            color = sigColor
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    WifiSignalGaugeBar(rssi = w.rssi, weakThresholdDbm = weakThresh)
                    Spacer(Modifier.height(10.dp))

                    val hist = state.wifiRssiHistory
                    val minD = hist.minOrNull() ?: w.rssi
                    val avgD = if (hist.isNotEmpty()) hist.average().toInt() else w.rssi
                    val maxD = hist.maxOrNull() ?: w.rssi

                    InfoRow("BSSID", w.bssid)
                    InfoRow(
                        stringResource(R.string.wifi_standard_label),
                        w.standard.ifBlank { "802.11" }
                    )
                    InfoRow(stringResource(R.string.wifi_freq_sec), "${w.frequencyMhz} MHz · ${w.security}")
                    InfoRow(
                        stringResource(R.string.wifi_stats_label),
                        stringResource(R.string.wifi_stats_fmt, w.quality, minD, avgD, maxD, hist.size.coerceAtLeast(1))
                    )
                    InfoRow(stringResource(R.string.wifi_link_speed), "Rx ${w.rxMbps} Mbps · Tx ${w.txMbps} Mbps")
                    InfoRow("IP / Gateway", "${w.localIp} / ${w.gatewayIp}")
                }
            }
        }

        // Analytics Tabs (Signal History / 2.4 GHz / 5 GHz / 6 GHz / Channel Advisor / Connection Log)
        item(key = "wifi_analytics_tabs") {
            val tabTitles = listOf(
                stringResource(R.string.wifi_tab_signal),
                stringResource(R.string.wifi_tab_24g),
                stringResource(R.string.wifi_tab_5g),
                stringResource(R.string.wifi_tab_6g),
                stringResource(R.string.wifi_tab_advisor),
                stringResource(R.string.wifi_tab_log)
            )
            HachihiCard {
                ScrollableTabRow(
                    selectedTabIndex = activeSubTab,
                    containerColor = HachihiColors.Deep,
                    contentColor = HachihiColors.Accent,
                    edgePadding = 4.dp
                ) {
                    tabTitles.forEachIndexed { idx, title ->
                        Tab(
                            selected = activeSubTab == idx,
                            onClick = { activeSubTab = idx },
                            text = { Text(title, maxLines = 1) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when (activeSubTab) {
                    0 -> {
                        Text(stringResource(R.string.wifi_rssi_chart), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        DualLineChart(
                            primaryValues = state.wifiRssiHistory.map { it.toFloat() },
                            primaryColor = sigColor,
                            minFloor = -95f,
                            unit = "dBm"
                        )
                    }
                    1 -> WifiChannelSpectrumChart(band = "2.4", aps = w.aps.filter { it.band == "2.4" })
                    2 -> WifiChannelSpectrumChart(band = "5", aps = w.aps.filter { it.band == "5" })
                    3 -> WifiChannelSpectrumChart(band = "6", aps = w.aps.filter { it.band == "6" })
                    4 -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.WifiFind, contentDescription = null, tint = HachihiColors.Accent)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.wifi_advisor_title), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(adv.summary.ifBlank { stringResource(R.string.wifi_channel_no_data) }, style = MaterialTheme.typography.bodyMedium, color = HachihiColors.Accent)
                        if (adv.currentAdvice.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(adv.currentAdvice, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub)
                        }
                        if (adv.scores24.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                adv.scores24.forEach { s ->
                                    StatusPill(
                                        "CH ${s.channel}: ${s.overlappingAps} AP",
                                        if (s.channel == adv.best24) HachihiColors.Success else HachihiColors.TextMuted
                                    )
                                }
                            }
                        }
                    }
                    5 -> {
                        if (state.wifiLogs.isEmpty()) {
                            Text(stringResource(R.string.wifi_log_empty), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.wifiLogs.take(15).forEach { log ->
                                    val logCol = when (log.eventType) {
                                        "CONNECTED" -> HachihiColors.Success
                                        "ROAMED" -> HachihiColors.Accent
                                        "WEAK_SIGNAL" -> HachihiColors.Warning
                                        else -> HachihiColors.Danger
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(timeFmt.format(Date(log.timeMillis)), style = MaterialTheme.typography.labelSmall, fontFamily = MonoFont, color = HachihiColors.TextMuted)
                                        StatusPill(log.eventType, logCol)
                                        Text(log.detail, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMain, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // AP List Filter & Band Summary Header
        item(key = "wifi_aps_filter") {
            HachihiCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.wifi_nearby_aps, filteredAps.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        stringResource(R.string.wifi_band_summary_fmt, w.aps.size, cnt24, cnt5, cnt6),
                        style = MaterialTheme.typography.labelSmall,
                        color = HachihiColors.Accent
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = { Text(stringResource(R.string.wifi_filter_placeholder)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wifi_filter_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(
                        "ALL" to stringResource(R.string.lan_filter_all),
                        "2.4" to "2.4 GHz ($cnt24)",
                        "5" to "5 GHz ($cnt5)",
                        "6" to "6 GHz ($cnt6)"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = bandFilter == key,
                            onClick = { bandFilter = key },
                            label = { Text(label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                    FilterChip(
                        selected = isTableView,
                        onClick = { isTableView = true },
                        leadingIcon = { Icon(Icons.Filled.TableRows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.wifi_view_table)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("wifi_view_table_chip")
                    )
                    FilterChip(
                        selected = !isTableView,
                        onClick = { isTableView = false },
                        leadingIcon = { Icon(Icons.Filled.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.wifi_view_cards)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("wifi_view_cards_chip")
                    )
                }
            }
        }

        if (filteredAps.isEmpty()) {
            item(key = "wifi_aps_empty") {
                val emptyHint = stringResource(R.string.wifi_aps_empty_hint)
                HachihiCard {
                    Text(
                        when {
                            !w.hasFineLocationPermission -> stringResource(R.string.wifi_perm_missing_location)
                            !w.locationServiceEnabled -> stringResource(R.string.wifi_location_off_body)
                            !w.wifiEnabled -> stringResource(R.string.wifi_enable_hint)
                            else -> w.statusNote.ifBlank { emptyHint }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub
                    )
                }
            }
        } else if (isTableView) {
            item(key = "wifi_aps_desktop_table") {
                WifiApDesktopTable(
                    aps = filteredAps,
                    weakThresholdDbm = weakThresh,
                    onQuickSaveAp = onQuickSaveAp
                )
            }
        } else {
            itemsIndexed(filteredAps, key = { idx, ap -> "${ap.bssid}_$idx" }) { _, ap ->
                val (tierText, col) = tierLabelAndColor(ap.rssi, weakThresh)
                val apSsid = if (ap.ssid == "HIDDEN_SSID" || ap.ssid.isBlank()) stringResource(R.string.wifi_hidden_ssid) else ap.ssid
                val frac = ((ap.rssi + 100f) / 70f).coerceIn(0.05f, 1f)
                HachihiCard(borderColor = if (ap.connected) HachihiColors.Accent else HachihiColors.Border) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    if (ap.connected) "★ $apSsid" else apSsid,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (ap.connected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (ap.connected) HachihiColors.Accent else HachihiColors.TextMain,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                StatusPill(tierText, col)
                            }
                            Text(
                                "${ap.bssid} · ${ap.vendor.ifBlank { stringResource(R.string.label_unknown) }}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFont,
                                color = HachihiColors.TextMuted
                            )
                            Text(
                                "CH ${ap.channel} (${ap.frequencyMhz} MHz · ${ap.band} GHz · ${ap.channelWidthMhz} MHz)",
                                style = MaterialTheme.typography.bodySmall,
                                color = HachihiColors.TextSub
                            )
                            Text(
                                "📍 ${proximityLabel(ap.rssi)} · ~${formatDistance(estimateDistanceMeters(ap.rssi, ap.frequencyMhz))} m",
                                style = MaterialTheme.typography.bodySmall,
                                color = HachihiColors.Accent
                            )
                            Text(
                                "${ap.standard} · ${ap.security}${if (ap.encryption.isNotBlank() && ap.encryption != "None") " (${ap.encryption})" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HachihiColors.TextMain
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            StatusPill("${ap.rssi} dBm · ${ap.quality}%", col)
                            IconButton(onClick = { onQuickSaveAp(ap) }) {
                                Icon(
                                    Icons.Filled.BookmarkAdd,
                                    contentDescription = stringResource(R.string.wifi_save_profile_cd),
                                    tint = HachihiColors.Accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { frac },
                        color = col,
                        trackColor = HachihiColors.Deep,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                    )
                }
            }
        }
        item(key = "wifi_footer") {
            Text(
                stringResource(R.string.wifi_footer_fmt, w.aps.size, cnt24, cnt5, cnt6, timeFmt.format(Date(w.lastUpdatedMillis))),
                style = MaterialTheme.typography.labelSmall,
                color = HachihiColors.TextMuted
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun WifiSignalGaugeBar(rssi: Int, weakThresholdDbm: Int) {
    val labelColor = HachihiColors.TextMuted.toArgb()
    val density = LocalDensity.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val barTop = 8.dp.toPx()
            val barHeight = 10.dp.toPx()
            val w = size.width

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        HachihiColors.Danger,
                        HachihiColors.Warning,
                        Color(0xFFEAB308),
                        HachihiColors.Success
                    )
                ),
                topLeft = Offset(0f, barTop),
                size = Size(w, barHeight),
                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
            )

            // Weak threshold vertical marker
            val weakFrac = ((weakThresholdDbm + 100f) / 70f).coerceIn(0f, 1f)
            val weakX = weakFrac * w
            drawLine(
                color = Color.White.copy(alpha = 0.65f),
                start = Offset(weakX, barTop - 3.dp.toPx()),
                end = Offset(weakX, barTop + barHeight + 3.dp.toPx()),
                strokeWidth = 1.5.dp.toPx()
            )

            // Pointer triangle for current RSSI (-100 to -30)
            val frac = ((rssi + 100f) / 70f).coerceIn(0f, 1f)
            val px = frac * w
            val tri = Path().apply {
                moveTo(px, barTop - 1.dp.toPx())
                lineTo(px - 5.dp.toPx(), 0f)
                lineTo(px + 5.dp.toPx(), 0f)
                close()
            }
            drawPath(tri, color = Color.White)
            drawLine(
                color = Color.White,
                start = Offset(px, barTop),
                end = Offset(px, barTop + barHeight),
                strokeWidth = 2.dp.toPx()
            )

            // Scale labels -100 to -30
            val paint = android.graphics.Paint().apply {
                color = labelColor
                textSize = with(density) { 9.dp.toPx() }
                isAntiAlias = true
            }
            val ticks = listOf(-100, -90, -80, -70, -60, -50, -40, -30)
            ticks.forEach { t ->
                val f = (t + 100f) / 70f
                val x = (f * w).coerceIn(10f, w - 28f)
                drawContext.canvas.nativeCanvas.drawText(
                    t.toString(),
                    x,
                    barTop + barHeight + 13.dp.toPx(),
                    paint
                )
            }
        }
    }
}

@Composable
private fun WifiApDesktopTable(
    aps: List<WifiApInfo>,
    weakThresholdDbm: Int,
    onQuickSaveAp: (WifiApInfo) -> Unit
) {
    HachihiCard {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .background(HachihiColors.Deep, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Text(stringResource(R.string.wifi_col_ssid), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(156.dp))
                Text(stringResource(R.string.wifi_col_bssid), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(136.dp))
                Text(stringResource(R.string.wifi_col_vendor), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(114.dp))
                Text(stringResource(R.string.wifi_col_signal), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(72.dp))
                Text(stringResource(R.string.wifi_col_quality), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(76.dp))
                Text(stringResource(R.string.wifi_col_channel), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(50.dp))
                Text(stringResource(R.string.wifi_col_freq), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(68.dp))
                Text(stringResource(R.string.wifi_col_band), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(52.dp))
                Text(stringResource(R.string.wifi_col_standard), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(134.dp))
                Text(stringResource(R.string.wifi_col_security), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(102.dp))
                Text(stringResource(R.string.wifi_col_distance), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(120.dp))
                Spacer(Modifier.width(48.dp))
            }
            HorizontalDivider(color = HachihiColors.Border)

            aps.forEachIndexed { idx, ap ->
                val (_, sigCol) = tierLabelAndColor(ap.rssi, weakThresholdDbm)
                val apSsid = if (ap.ssid == "HIDDEN_SSID" || ap.ssid.isBlank()) stringResource(R.string.wifi_hidden_ssid) else ap.ssid
                val rowBg = when {
                    ap.connected -> HachihiColors.Accent.copy(alpha = 0.14f)
                    idx % 2 == 1 -> HachihiColors.Deep.copy(alpha = 0.45f)
                    else -> Color.Transparent
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(rowBg)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (ap.connected) "★ $apSsid" else apSsid,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (ap.connected) FontWeight.Bold else FontWeight.Medium,
                        color = if (ap.connected) HachihiColors.Accent else HachihiColors.TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(156.dp).padding(end = 6.dp)
                    )
                    Text(
                        ap.bssid.ifBlank { "-" },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFont,
                        color = HachihiColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(136.dp).padding(end = 6.dp)
                    )
                    Text(
                        ap.vendor.ifBlank { stringResource(R.string.label_unknown) },
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(114.dp).padding(end = 6.dp)
                    )
                    Text(
                        "${ap.rssi} dBm",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.Bold,
                        color = sigCol,
                        maxLines = 1,
                        modifier = Modifier.width(72.dp)
                    )
                    Text(
                        "${ap.quality}%",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFont,
                        fontWeight = FontWeight.SemiBold,
                        color = sigCol,
                        maxLines = 1,
                        modifier = Modifier.width(76.dp)
                    )
                    Text(
                        ap.channel.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFont,
                        color = HachihiColors.TextMain,
                        maxLines = 1,
                        modifier = Modifier.width(50.dp)
                    )
                    Text(
                        "${ap.frequencyMhz}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFont,
                        color = HachihiColors.TextSub,
                        maxLines = 1,
                        modifier = Modifier.width(68.dp)
                    )
                    Text(
                        "${ap.band}G",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFont,
                        color = HachihiColors.TextMain,
                        maxLines = 1,
                        modifier = Modifier.width(52.dp)
                    )
                    Text(
                        ap.standard.ifBlank { "802.11" },
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(134.dp).padding(end = 6.dp)
                    )
                    Text(
                        ap.security.ifBlank { "-" },
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(102.dp).padding(end = 4.dp)
                    )
                    Text(
                        "${proximityLabel(ap.rssi)} ~${formatDistance(estimateDistanceMeters(ap.rssi, ap.frequencyMhz))} m",
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.Accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(120.dp).padding(end = 4.dp)
                    )
                    IconButton(onClick = { onQuickSaveAp(ap) }) {
                        Icon(
                            Icons.Filled.BookmarkAdd,
                            contentDescription = stringResource(R.string.wifi_save_profile_cd),
                            tint = HachihiColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (idx < aps.lastIndex) {
                    HorizontalDivider(color = HachihiColors.Border.copy(alpha = 0.45f))
                }
            }
        }
    }
}

@Composable
private fun WifiChannelSpectrumChart(band: String, aps: List<WifiApInfo>) {
    val axisColor = HachihiColors.TextMuted.toArgb()
    val density = LocalDensity.current
    val palette = listOf(
        HachihiColors.Accent,
        HachihiColors.Success,
        HachihiColors.Warning,
        HachihiColors.Purple,
        Color(0xFFF472B6),
        Color(0xFFFB923C),
        Color(0xFF2DD4BF)
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.wifi_spectrum_header, band, aps.size),
            style = MaterialTheme.typography.titleSmall,
            color = HachihiColors.Accent
        )
        Spacer(Modifier.height(6.dp))
        if (aps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .background(HachihiColors.Deep, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.wifi_spectrum_empty, band), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(232.dp)
                    .background(HachihiColors.Deep, RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val leftPad = 30.dp.toPx()
                    val bottomPad = 18.dp.toPx()
                    val topPad = 18.dp.toPx()
                    val plotW = (size.width - leftPad - 6.dp.toPx()).coerceAtLeast(10f)
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(10f)

                    val (minCh, maxCh, ticks) = when (band) {
                        "2.4" -> Triple(1f, 14f, listOf(1, 3, 6, 9, 11, 13))
                        "5" -> Triple(34f, 167f, listOf(36, 44, 52, 64, 100, 116, 132, 149, 165))
                        else -> Triple(1f, 233f, listOf(1, 33, 65, 97, 129, 161, 193, 229))
                    }

                    val axisPaint = android.graphics.Paint().apply {
                        color = axisColor
                        textSize = with(density) { 9.dp.toPx() }
                        isAntiAlias = true
                    }

                    // Horizontal RSSI grid (-20 to -100 step 10)
                    for (dbm in -20 downTo -100 step 10) {
                        val normY = ((-20f - dbm) / 80f).coerceIn(0f, 1f)
                        val y = topPad + normY * plotH
                        val major = dbm % 20 == 0
                        drawLine(
                            color = HachihiColors.Border.copy(alpha = if (major) 0.55f else 0.22f),
                            start = Offset(leftPad, y),
                            end = Offset(leftPad + plotW, y),
                            strokeWidth = if (major) 1.dp.toPx() else 0.6.dp.toPx()
                        )
                        if (major) {
                            drawContext.canvas.nativeCanvas.drawText(
                                dbm.toString(),
                                0f,
                                y + 3.dp.toPx(),
                                axisPaint
                            )
                        }
                    }

                    // Vertical channel guides and axis labels
                    val baseY = topPad + plotH
                    ticks.forEach { ch ->
                        val frac = ((ch - minCh) / (maxCh - minCh)).coerceIn(0f, 1f)
                        val x = leftPad + frac * plotW
                        drawLine(
                            color = HachihiColors.Border.copy(alpha = 0.22f),
                            start = Offset(x, topPad),
                            end = Offset(x, baseY),
                            strokeWidth = 0.7.dp.toPx()
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            ch.toString(),
                            (x - 6.dp.toPx()).coerceIn(leftPad, leftPad + plotW - 18.dp.toPx()),
                            baseY + 14.dp.toPx(),
                            axisPaint
                        )
                    }

                    // Draw spectral lobe per AP with exact Bezier apex at peakY and anti-overlap labels
                    val placedLabels = mutableListOf<Pair<Float, Float>>()
                    val minSepX = 64.dp.toPx()
                    val minSepY = 12.dp.toPx()

                    aps.take(20).forEachIndexed { idx, ap ->
                        val col = if (ap.connected) HachihiColors.Accent else palette[idx % palette.size]
                        val chCenter = ap.channel.toFloat().coerceIn(minCh, maxCh)
                        val halfSpan = when (band) {
                            "2.4" -> if (ap.channelWidthMhz >= 40) 2.2f else 1.3f
                            "5" -> (ap.channelWidthMhz / 10f).coerceIn(2.0f, 8.0f)
                            else -> (ap.channelWidthMhz / 10f).coerceIn(2.5f, 12.0f)
                        }
                        val peakNorm = ((-20f - ap.rssi.coerceIn(-100, -20)) / 80f).coerceIn(0f, 1f)
                        val peakY = topPad + peakNorm * plotH
                        val ctrlY = (2f * peakY - baseY).coerceAtLeast(topPad - 12f)
                        val leftX = leftPad + (((chCenter - halfSpan) - minCh) / (maxCh - minCh)).coerceIn(0f, 1f) * plotW
                        val midX = leftPad + ((chCenter - minCh) / (maxCh - minCh)).coerceIn(0f, 1f) * plotW
                        val rightX = leftPad + (((chCenter + halfSpan) - minCh) / (maxCh - minCh)).coerceIn(0f, 1f) * plotW

                        val fill = Path().apply {
                            moveTo(leftX, baseY)
                            quadraticTo(midX, ctrlY, rightX, baseY)
                            close()
                        }
                        val stroke = Path().apply {
                            moveTo(leftX, baseY)
                            quadraticTo(midX, ctrlY, rightX, baseY)
                        }
                        drawPath(fill, color = col.copy(alpha = if (ap.connected) 0.30f else 0.20f))
                        drawPath(stroke, color = col, style = Stroke(width = if (ap.connected) 2.6.dp.toPx() else 1.7.dp.toPx()))
                        drawCircle(color = col, radius = if (ap.connected) 3.dp.toPx() else 2.dp.toPx(), center = Offset(midX, peakY))

                        val lblPaint = android.graphics.Paint().apply {
                            color = col.toArgb()
                            textSize = with(density) { 9.dp.toPx() }
                            isFakeBoldText = ap.connected
                            isAntiAlias = true
                        }
                        val shortName = (if (ap.connected) "★ " else "") + ap.ssid.take(14)
                        val labelX = (midX - 24.dp.toPx()).coerceIn(leftPad, leftPad + plotW - 64.dp.toPx())
                        var labelY = (peakY - 4.dp.toPx()).coerceIn(topPad + 2.dp.toPx(), baseY - 6.dp.toPx())
                        var attempts = 0
                        while (attempts < 4 && placedLabels.any { (px, py) ->
                                kotlin.math.abs(px - labelX) < minSepX && kotlin.math.abs(py - labelY) < minSepY
                            }
                        ) {
                            labelY = (labelY + minSepY).coerceAtMost(baseY - 4.dp.toPx())
                            attempts++
                        }
                        placedLabels += labelX to labelY
                        drawContext.canvas.nativeCanvas.drawText(shortName, labelX, labelY, lblPaint)
                    }
                }
            }
        }
    }
}

@Composable
fun SpeedTestScreen(
    state: MainUiState,
    onToggleSpeedTest: () -> Unit,
    onExportSpeedCsv: () -> Unit
) {
    val last = state.speedHistory.lastOrNull()
    val liveMbps = if (state.isTestingSpeed) state.speedProgress.liveMbps else (last?.downMbps ?: 0.0)
    val gaugeFrac = (liveMbps / 300.0).toFloat().coerceIn(0f, 1f)
    val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "speed_gauge") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.size(164.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawArc(
                                color = HachihiColors.Border,
                                startAngle = 135f,
                                sweepAngle = 270f,
                                useCenter = false,
                                style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = HachihiColors.Accent,
                                startAngle = 135f,
                                sweepAngle = 270f * gaugeFrac,
                                useCenter = false,
                                style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(String.format(Locale.US, "%.1f", liveMbps), style = MaterialTheme.typography.headlineLarge, color = HachihiColors.Accent)
                            Text("Mbps", style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextMuted)
                        }
                    }
                    Text(
                        if (state.isTestingSpeed) state.speedProgress.phase else stringResource(R.string.speed_server_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub
                    )
                    if (state.isTestingSpeed) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { state.speedProgress.fraction }, modifier = Modifier.fillMaxWidth(), color = HachihiColors.Accent)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onToggleSpeedTest,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("speed_test_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isTestingSpeed) HachihiColors.Danger else HachihiColors.Primary
                            )
                        ) {
                            Icon(if (state.isTestingSpeed) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(if (state.isTestingSpeed) R.string.speed_stop_btn else R.string.speed_start_btn))
                        }
                        OutlinedButton(
                            onClick = onExportSpeedCsv,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("export_speed_csv_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.action_export_csv), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        item(key = "speed_kpis") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiStatCard(
                    label = stringResource(R.string.speed_down_up_label),
                    value = if (last != null) "${String.format(Locale.US, "%.1f", last.downMbps)} / ${String.format(Locale.US, "%.1f", last.upMbps)}" else "--",
                    subtitle = "Mbps",
                    accent = HachihiColors.Accent,
                    icon = Icons.Filled.Speed,
                    modifier = Modifier.weight(1f)
                )
                KpiStatCard(
                    label = stringResource(R.string.speed_ping_bloat_label),
                    value = if (last != null) "${last.pingMs.toInt()} ms · ${last.grade}" else "--",
                    subtitle = if (last != null && last.bloatMs >= 0) "Jitter ${String.format(Locale.US, "%.1f", last.jitterMs)}ms (+${last.bloatMs.toInt()}ms)"
                    else stringResource(R.string.speed_bloat_empty),
                    accent = HachihiColors.Purple,
                    icon = Icons.Filled.NetworkCheck,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (state.speedHistory.isNotEmpty()) {
            item(key = "speed_trend") {
                HachihiCard {
                    Text(stringResource(R.string.speed_trend_title, state.speedHistory.size), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    DualLineChart(
                        primaryValues = state.speedHistory.takeLast(20).map { it.downMbps.toFloat() },
                        secondaryValues = state.speedHistory.takeLast(20).map { it.upMbps.toFloat() },
                        primaryColor = HachihiColors.Accent,
                        secondaryColor = HachihiColors.Purple,
                        unit = "Mbps"
                    )
                }
            }
            items(state.speedHistory.reversed().take(12), key = { it.timeMillis }) { r ->
                HachihiCard {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(fmt.format(Date(r.timeMillis)), style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextMuted)
                        StatusPill("Grade ${r.grade}", if (r.grade.startsWith("A")) HachihiColors.Success else HachihiColors.Warning)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "↓ ${String.format(Locale.US, "%.1f", r.downMbps)} Mbps · ↑ ${String.format(Locale.US, "%.1f", r.upMbps)} Mbps · Ping ${r.pingMs.toInt()} ms",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = MonoFont
                    )
                    if (r.ssid.isNotBlank()) {
                        Text("Wi-Fi: ${r.ssid} (${r.rssi} dBm)", style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                    }
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}
