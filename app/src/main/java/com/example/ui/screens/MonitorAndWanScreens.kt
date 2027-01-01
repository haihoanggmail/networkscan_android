package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState
import java.util.Locale

@Composable
fun WanScanScreen(
    state: MainUiState,
    onTargetChange: (String) -> Unit,
    onRangeModeChange: (Int) -> Unit,
    onCustomPortsChange: (String) -> Unit,
    onStartOrStopScan: () -> Unit,
    onExportCsv: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "wan_controls") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Text(stringResource(R.string.wan_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.wanTargetInput,
                    onValueChange = onTargetChange,
                    label = { Text(stringResource(R.string.wan_target_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wan_target_input")
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val wanPresets = buildList {
                        if (state.publicWanIp.any(Char::isDigit)) add(state.publicWanIp to "My WAN")
                        add("1.1.1.1" to "1.1.1.1")
                        add("8.8.8.8" to "8.8.8.8")
                        add("hachihi.vn" to "hachihi.vn")
                    }
                    wanPresets.forEach { (preset, label) ->
                        FilterChip(
                            selected = state.wanTargetInput.trim().equals(preset, ignoreCase = true),
                            onClick = { onTargetChange(preset) },
                            label = { Text(label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.wanRangeMode == 0,
                        onClick = { onRangeModeChange(0) },
                        label = { Text(stringResource(R.string.wan_mode_top100)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = state.wanRangeMode == 1,
                        onClick = { onRangeModeChange(1) },
                        label = { Text(stringResource(R.string.wan_mode_webadmin)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = state.wanRangeMode == 2,
                        onClick = { onRangeModeChange(2) },
                        label = { Text(stringResource(R.string.wan_mode_custom)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
                if (state.wanRangeMode == 2) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = state.wanCustomPorts,
                        onValueChange = onCustomPortsChange,
                        label = { Text(stringResource(R.string.wan_custom_ports_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wan_custom_ports_input")
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onStartOrStopScan,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wan_scan_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isScanningWan) HachihiColors.Danger else HachihiColors.Primary
                        )
                    ) {
                        Icon(if (state.isScanningWan) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (state.isScanningWan) R.string.lan_stop_scan else R.string.wan_start_btn))
                    }
                    OutlinedButton(
                        onClick = onExportCsv,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wan_export_csv_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.action_export_csv), modifier = Modifier.size(18.dp))
                    }
                }
                if (state.isScanningWan) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { state.wanProgressFraction }, modifier = Modifier.fillMaxWidth(), color = HachihiColors.Accent)
                }
            }
        }

        state.wanGeoIp?.let { geo ->
            item(key = "wan_geo") {
                HachihiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Public, contentDescription = null, tint = HachihiColors.Accent)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.wan_geo_title, state.wanResolvedIp), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    if (geo.error.isNotBlank()) {
                        val errText = when (geo.error) {
                            "ERR_EMPTY_IP" -> stringResource(R.string.wan_err_target)
                            "ERR_GEOIP_UNAVAILABLE" -> stringResource(R.string.wan_err_geoip)
                            else -> geo.error
                        }
                        Text(errText, style = MaterialTheme.typography.bodySmall, color = HachihiColors.Warning)
                    } else {
                        InfoRow(stringResource(R.string.wan_country), geo.country)
                        if (geo.city.isNotBlank()) InfoRow(stringResource(R.string.wan_city), geo.city)
                        InfoRow(stringResource(R.string.wan_isp), geo.isp)
                        if (geo.asn.isNotBlank()) InfoRow("ASN", geo.asn)
                    }
                    if (state.wanResolvedAll.size > 1) {
                        InfoRow(stringResource(R.string.wan_dns_records), state.wanResolvedAll.take(4).joinToString(", "))
                    }
                }
            }
        }

        if (state.wanResults.isNotEmpty()) {
            val openCount = state.wanResults.count { it.isOpen }
            item(key = "wan_results_header") {
                Text(stringResource(R.string.wan_ports_result, openCount, state.wanResults.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            val visiblePorts = state.wanResults.filter { it.isOpen }.ifEmpty { state.wanResults.take(25) }
            items(visiblePorts, key = { it.port }) { portRes ->
                val col = if (portRes.isOpen) HachihiColors.Success else HachihiColors.TextMuted
                HachihiCard(borderColor = if (portRes.isOpen) HachihiColors.Success.copy(alpha = 0.45f) else HachihiColors.Border) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                            Text("Port ${portRes.port} · ${portRes.serviceName}", style = MaterialTheme.typography.titleMedium, fontFamily = MonoFont)
                            Text(portRes.banner.ifBlank { portRes.statusText }, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub)
                        }
                        StatusPill(if (portRes.isOpen) "OPEN · ${portRes.latencyMs}ms" else "CLOSED", col)
                    }
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun MonitorScreen(
    state: MainUiState,
    onTargetIpChange: (String) -> Unit,
    onToggleMonitor: () -> Unit
) {
    val m = state.monitor
    val lossPct = if (m.sentCount > 0) (m.lostCount * 100.0 / m.sentCount) else 0.0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "monitor_controls") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Text(stringResource(R.string.mon_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = m.targetIp,
                    onValueChange = onTargetIpChange,
                    label = { Text(stringResource(R.string.mon_target_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monitor_ip_input")
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val gw = state.netContext.gatewayIp
                    val presets = buildList {
                        if (gw.isNotBlank()) add(gw to "GW ($gw)")
                        add("1.1.1.1" to "1.1.1.1")
                        add("8.8.8.8" to "8.8.8.8")
                    }
                    presets.forEach { (preset, label) ->
                        FilterChip(
                            selected = m.targetIp.trim() == preset,
                            onClick = { onTargetIpChange(preset) },
                            label = { Text(label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onToggleMonitor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("monitor_toggle_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (m.isRunning) HachihiColors.Danger else HachihiColors.Primary
                    )
                ) {
                    Icon(if (m.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (m.isRunning) R.string.mon_stop_btn else R.string.mon_start_btn))
                }
            }
        }

        item(key = "monitor_kpis") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiStatCard(
                    label = stringResource(R.string.mon_status_label),
                    value = when (m.lastIsUp) {
                        true -> "${m.lastRttMs?.toInt() ?: 1} ms"
                        false -> stringResource(R.string.mon_status_down)
                        null -> "--"
                    },
                    subtitle = stringResource(if (m.isRunning) R.string.mon_running_sub else R.string.mon_stopped_sub),
                    accent = when (m.lastIsUp) {
                        true -> HachihiColors.Success
                        false -> HachihiColors.Danger
                        null -> HachihiColors.TextMuted
                    },
                    icon = Icons.Filled.NetworkPing,
                    modifier = Modifier.weight(1f)
                )
                KpiStatCard(
                    label = stringResource(R.string.mon_loss_label),
                    value = "${String.format(Locale.US, "%.1f", lossPct)}%",
                    subtitle = stringResource(R.string.mon_loss_sub, m.lostCount, m.sentCount, m.downtimeSeconds),
                    accent = if (lossPct > 5.0) HachihiColors.Danger else HachihiColors.Accent,
                    icon = Icons.Filled.NetworkPing,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "monitor_chart") {
            HachihiCard {
                Text(stringResource(R.string.mon_chart_title, m.targetIp), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                DualLineChart(
                    primaryValues = m.samples.map { if (it.isUp) it.rttMs?.toFloat() else null },
                    primaryColor = HachihiColors.Accent,
                    unit = "ms"
                )
                val validRtts = m.samples.mapNotNull { if (it.isUp) it.rttMs else null }
                if (validRtts.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(
                            R.string.mon_rtt_stats_fmt,
                            String.format(Locale.US, "%.1f", validRtts.min()),
                            String.format(Locale.US, "%.1f", validRtts.average()),
                            String.format(Locale.US, "%.1f", validRtts.max())
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonoFont,
                        color = HachihiColors.Accent
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.mon_alert_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = HachihiColors.TextMuted
                )
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}
