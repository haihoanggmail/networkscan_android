package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.RiskAnalyzer
import com.example.model.AlertLevel
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState
import com.example.viewmodel.NavTab
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material3.IconButton

@Composable
fun OverviewScreen(
    state: MainUiState,
    onNavigate: (NavTab) -> Unit,
    onQuickScanLan: () -> Unit,
    onQuickSpeedTest: () -> Unit,
    onExportSurvey: () -> Unit,
    onCopyText: (String, String) -> Unit = { _, _ -> },
    onClearAlerts: () -> Unit = {}
) {
    val lastSpeed = state.speedHistory.lastOrNull()
    val crit = RiskAnalyzer.criticalCount(state.risks)
    val warn = RiskAnalyzer.warningCount(state.risks)
    val healthLevel = when {
        state.lanDevices.isNotEmpty() && (state.securityScore < 50 || crit > 0) -> AlertLevel.Critical
        (state.wifiSnapshot.connected && state.wifiSnapshot.rssi < -76) || warn > 0 -> AlertLevel.Warning
        else -> AlertLevel.Info
    }
    val healthTitle = when (healthLevel) {
        AlertLevel.Critical -> stringResource(R.string.overview_health_critical, crit)
        AlertLevel.Warning -> stringResource(R.string.overview_health_warning, warn)
        AlertLevel.Info -> stringResource(R.string.overview_health_ok)
    }
    val healthColor = when (healthLevel) {
        AlertLevel.Critical -> HachihiColors.Danger
        AlertLevel.Warning -> HachihiColors.Warning
        AlertLevel.Info -> HachihiColors.Success
    }
    val lastInetMs = state.probeHistory.lastOrNull()?.internetMs
    val lastGwMs = state.probeHistory.lastOrNull()?.gatewayMs
    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hero_card") {
            Spacer(Modifier.height(4.dp))
            HachihiCard(borderColor = healthColor.copy(alpha = 0.6f)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(10.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.hero_network_banner),
                        contentDescription = stringResource(R.string.app_brand_title),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            StatusPill(healthTitle, healthColor, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(6.dp))
                            StatusPill(state.settings.branchName, HachihiColors.Accent)
                        }
                        Column(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable {
                                    val copyVal = state.publicWanIp.takeIf { it.any(Char::isDigit) } ?: state.netContext.gatewayIp
                                    if (copyVal.isNotBlank()) onCopyText("IP", copyVal)
                                }
                        ) {
                            Text(
                                "LAN ${state.netContext.localIp.ifBlank { "--" }} · GW ${state.netContext.gatewayIp.ifBlank { "--" }}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFont,
                                color = HachihiColors.TextMain
                            )
                            Text(
                                "WAN IP: ${state.publicWanIp.ifBlank { stringResource(R.string.overview_fetching_wan) }}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = MonoFont,
                                color = HachihiColors.Accent
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            onQuickScanLan()
                            onNavigate(NavTab.LanScan)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("overview_quick_scan"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.overview_quick_scan))
                    }
                    OutlinedButton(
                        onClick = {
                            onQuickSpeedTest()
                            onNavigate(NavTab.SpeedTest)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("overview_quick_speed")
                    ) {
                        Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.overview_quick_speed))
                    }
                    OutlinedButton(
                        onClick = onExportSurvey,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("overview_export_survey")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.overview_cd_export_survey), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        item(key = "kpi_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiStatCard(
                        label = stringResource(R.string.kpi_lan_devices),
                        value = if (state.lanDevices.isEmpty()) "--" else state.lanDevices.size.toString(),
                        subtitle = if (state.lanDevices.isEmpty()) stringResource(R.string.label_not_scanned)
                        else stringResource(R.string.kpi_lan_online_sub, state.lanDevices.count { it.status == "Online" }),
                        accent = HachihiColors.Accent,
                        icon = Icons.Filled.Devices,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(NavTab.LanScan) }
                    )
                    KpiStatCard(
                        label = stringResource(R.string.kpi_security_score),
                        value = if (state.lanDevices.isEmpty()) "--" else "${state.securityScore}/100",
                        subtitle = stringResource(R.string.kpi_security_sub, crit, warn),
                        accent = if (state.securityScore >= 80) HachihiColors.Success else if (state.securityScore >= 50) HachihiColors.Warning else HachihiColors.Danger,
                        icon = Icons.Filled.Security,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(NavTab.Security) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    val w = state.wifiSnapshot
                    KpiStatCard(
                        label = stringResource(R.string.kpi_wifi_signal),
                        value = if (w.connected) "${w.rssi} dBm" else "--",
                        subtitle = if (w.connected) "${w.ssid} (${w.quality}%)" else stringResource(R.string.kpi_wifi_disconnected),
                        accent = if (w.connected && w.rssi >= -65) HachihiColors.Success else HachihiColors.Warning,
                        icon = Icons.Filled.Wifi,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(NavTab.WifiPro) }
                    )
                    KpiStatCard(
                        label = stringResource(R.string.kpi_ping_internet),
                        value = if (lastInetMs != null) "${lastInetMs.toInt()} ms" else "--",
                        subtitle = if (lastGwMs != null) stringResource(R.string.kpi_ping_gw_sub, lastGwMs.toInt())
                        else stringResource(R.string.kpi_ping_probing),
                        accent = if (lastInetMs != null && lastInetMs < 60) HachihiColors.Success else HachihiColors.Accent,
                        icon = Icons.Filled.Public,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(NavTab.Monitor) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiStatCard(
                        label = stringResource(R.string.kpi_download),
                        value = if (lastSpeed != null) "${String.format(Locale.US, "%.1f", lastSpeed.downMbps)} Mbps" else "--",
                        subtitle = if (lastSpeed != null) stringResource(R.string.kpi_upload_sub, String.format(Locale.US, "%.1f", lastSpeed.upMbps))
                        else stringResource(R.string.label_not_measured),
                        accent = HachihiColors.Accent,
                        icon = Icons.Filled.Download,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(NavTab.SpeedTest) }
                    )
                    KpiStatCard(
                        label = stringResource(R.string.kpi_bufferbloat),
                        value = lastSpeed?.grade ?: "--",
                        subtitle = if (lastSpeed != null && lastSpeed.bloatMs >= 0) {
                            stringResource(R.string.kpi_bufferbloat_sub, lastSpeed.bloatMs.toInt())
                        } else stringResource(R.string.label_not_measured),
                        accent = if (lastSpeed?.grade?.startsWith("A") == true) HachihiColors.Success else HachihiColors.Purple,
                        icon = Icons.Filled.NetworkCheck,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(NavTab.SpeedTest) }
                    )
                }
            }
        }

        item(key = "latency_chart") {
            HachihiCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.overview_latency_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("1.1.1.1 / GW", style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextMuted)
                }
                Spacer(Modifier.height(8.dp))
                DualLineChart(
                    primaryValues = state.probeHistory.map { it.internetMs?.toFloat() },
                    secondaryValues = state.probeHistory.map { it.gatewayMs?.toFloat() },
                    primaryColor = HachihiColors.Accent,
                    secondaryColor = HachihiColors.Success,
                    unit = "ms"
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("● Internet (1.1.1.1)", style = MaterialTheme.typography.labelSmall, color = HachihiColors.Accent)
                    Text("● Gateway (${state.netContext.gatewayIp.ifBlank { "GW" }})", style = MaterialTheme.typography.labelSmall, color = HachihiColors.Success)
                }
            }
        }

        item(key = "alerts_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.overview_recent_alerts, state.alerts.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (state.alerts.isNotEmpty()) {
                    IconButton(onClick = onClearAlerts, modifier = Modifier.testTag("clear_alerts_button")) {
                        Icon(
                            Icons.Filled.ClearAll,
                            contentDescription = stringResource(R.string.action_clear_alerts),
                            tint = HachihiColors.TextMuted
                        )
                    }
                }
            }
        }
        if (state.alerts.isEmpty()) {
            item(key = "alerts_empty") {
                HachihiCard {
                    Text(stringResource(R.string.overview_no_alerts), style = MaterialTheme.typography.bodyMedium, color = HachihiColors.TextMuted)
                }
            }
        } else {
            val recent = state.alerts.take(6)
            itemsIndexed(recent, key = { idx, a -> "${a.timeMillis}_${a.title}_$idx" }) { _, alert ->
                val col = when (alert.level) {
                    AlertLevel.Critical -> HachihiColors.Danger
                    AlertLevel.Warning -> HachihiColors.Warning
                    AlertLevel.Info -> HachihiColors.Accent
                }
                HachihiCard(borderColor = col.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = col, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(alert.title, style = MaterialTheme.typography.titleMedium, color = col, modifier = Modifier.weight(1f))
                        Text(timeFmt.format(Date(alert.timeMillis)), style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextMuted)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(alert.message, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub)
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}
