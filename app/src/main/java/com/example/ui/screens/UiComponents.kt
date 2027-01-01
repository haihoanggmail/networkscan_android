package com.example.ui.screens

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.NetworkUtils
import com.example.model.DeviceInfo
import com.example.model.MacSource
import com.example.model.SnmpExtendedInfo
import com.example.model.SslCertInfo
import com.example.ui.I18n
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.HostPingSummary
import java.util.Locale

fun deviceBrandDisplay(brand: String, mac: String, context: Context): String {
    if (mac.isNotBlank() && NetworkUtils.isRandomMac(mac)) {
        return context.getString(R.string.lan_badge_random_mac)
    }
    return brand.ifBlank { context.getString(R.string.label_unknown) }
}

@Composable
fun HachihiCard(
    modifier: Modifier = Modifier,
    borderColor: Color = HachihiColors.Border,
    containerColor: Color = HachihiColors.Panel,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun KpiStatCard(
    label: String,
    value: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = HachihiColors.Panel),
        border = BorderStroke(1.dp, HachihiColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.16f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = MaterialTheme.typography.titleLarge, color = HachihiColors.TextMain, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun deviceTypeIcon(deviceType: String): ImageVector {
    val t = deviceType.lowercase()
    return when {
        t.contains("router") || t.contains("gateway") || t.contains("access point") || t.contains("modem") -> Icons.Filled.Router
        t.contains("camera") || t.contains("nvr") -> Icons.Filled.CameraAlt
        t.contains("iphone") || t.contains("ipad") || t.contains("phone") || t.contains("tablet") || t.contains("android") -> Icons.Filled.PhoneAndroid
        t.contains("nas") || t.contains("server") -> Icons.Filled.Dns
        t.contains("printer") -> Icons.Filled.Print
        t.contains("tv") || t.contains("cast") || t.contains("media") -> Icons.Filled.Tv
        t.contains("iot") -> Icons.Filled.Sensors
        else -> Icons.Filled.Computer
    }
}

fun deviceTypeColor(deviceType: String): Color {
    val t = deviceType.lowercase()
    return when {
        t.contains("router") || t.contains("gateway") || t.contains("access point") -> HachihiColors.Accent
        t.contains("camera") || t.contains("nvr") -> HachihiColors.Warning
        t.contains("nas") || t.contains("server") -> HachihiColors.Purple
        t.contains("iphone") || t.contains("android") || t.contains("phone") -> HachihiColors.Success
        else -> HachihiColors.TextSub
    }
}

@Composable
fun DualLineChart(
    primaryValues: List<Float?>,
    secondaryValues: List<Float?> = emptyList(),
    primaryColor: Color = HachihiColors.Accent,
    secondaryColor: Color = HachihiColors.Success,
    minFloor: Float = 0f,
    unit: String = "ms",
    modifier: Modifier = Modifier
) {
    val allNums = (primaryValues + secondaryValues).filterNotNull()
    val maxVal = (allNums.maxOrNull() ?: 50f).coerceAtLeast(minFloor + 10f)
    val minVal = if (minFloor < 0f) (allNums.minOrNull() ?: -90f).coerceAtMost(minFloor) else minFloor
    val range = (maxVal - minVal).coerceAtLeast(1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .background(HachihiColors.Deep, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            for (i in 0..3) {
                val y = h * i / 3f
                drawLine(
                    color = HachihiColors.Border.copy(alpha = 0.5f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            fun drawSeries(vals: List<Float?>, col: Color) {
                if (vals.size < 2) return
                val step = w / (vals.size - 1).coerceAtLeast(1)
                val path = Path()
                val fillPath = Path()
                var started = false
                var lastX = 0f
                vals.forEachIndexed { idx, v ->
                    if (v != null) {
                        val x = idx * step
                        val norm = ((v - minVal) / range).coerceIn(0f, 1f)
                        val y = h - norm * h
                        if (!started) {
                            path.moveTo(x, y)
                            fillPath.moveTo(x, h)
                            fillPath.lineTo(x, y)
                            started = true
                        } else {
                            path.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        lastX = x
                        drawCircle(col, radius = 2.5.dp.toPx(), center = Offset(x, y))
                    }
                }
                if (started) {
                    fillPath.lineTo(lastX, h)
                    fillPath.close()
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(listOf(col.copy(alpha = 0.25f), Color.Transparent))
                    )
                    drawPath(
                        path = path,
                        color = col,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            drawSeries(secondaryValues, secondaryColor)
            drawSeries(primaryValues, primaryColor)
        }
        val latest = primaryValues.lastOrNull()
        Text(
            text = if (latest != null) "${latest.toInt()} $unit" else "-- $unit",
            style = MaterialTheme.typography.labelSmall,
            color = primaryColor,
            modifier = Modifier.align(Alignment.TopEnd)
        )
    }
}

@Composable
fun MacExplainDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HachihiColors.Panel,
        title = { Text(stringResource(R.string.mac_explain_title)) },
        text = { Text(stringResource(R.string.mac_explain_body), style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceInspectionSheet(
    device: DeviceInfo,
    sslInfo: SslCertInfo?,
    snmpInfo: SnmpExtendedInfo?,
    isLoading: Boolean,
    hasBaseline: Boolean,
    onDismiss: () -> Unit,
    onWakeOnLan: (String) -> Unit,
    onSaveNote: (String, String) -> Unit,
    onApproveBaseline: (DeviceInfo) -> Unit,
    onOpenWeb: (String) -> Unit,
    pingSummary: HostPingSummary? = null,
    onPingHost: ((String) -> Unit)? = null,
    onCopyText: ((String, String) -> Unit)? = null
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = HachihiColors.Panel,
        contentColor = HachihiColors.TextMain
    ) {
        DeviceInspectionContent(
            device = device,
            sslInfo = sslInfo,
            snmpInfo = snmpInfo,
            isLoading = isLoading,
            hasBaseline = hasBaseline,
            onDismissAfterSave = onDismiss,
            onWakeOnLan = onWakeOnLan,
            onSaveNote = onSaveNote,
            onApproveBaseline = onApproveBaseline,
            onOpenWeb = onOpenWeb,
            pingSummary = pingSummary,
            onPingHost = onPingHost,
            onCopyText = onCopyText,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .padding(bottom = 28.dp)
        )
    }
}

@Composable
fun DeviceInspectionContent(
    device: DeviceInfo,
    sslInfo: SslCertInfo?,
    snmpInfo: SnmpExtendedInfo?,
    isLoading: Boolean,
    hasBaseline: Boolean,
    onDismissAfterSave: () -> Unit,
    onWakeOnLan: (String) -> Unit,
    onSaveNote: (String, String) -> Unit,
    onApproveBaseline: (DeviceInfo) -> Unit,
    onOpenWeb: (String) -> Unit,
    pingSummary: HostPingSummary? = null,
    onPingHost: ((String) -> Unit)? = null,
    onCopyText: ((String, String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var noteDraft by remember(device.ipAddress) { mutableStateOf(device.note) }
    var showMacExplain by remember { mutableStateOf(false) }

    val hasMac = device.macAddress.isNotBlank()
    val isRandomMac = hasMac && NetworkUtils.isRandomMac(device.macAddress)
    val typeLocalized = I18n.localizeDeviceType(context, device.deviceType)
    val brandDisplay = deviceBrandDisplay(device.brand, device.macAddress, context)
    val statusText = if (device.status == "Online") stringResource(R.string.status_online) else device.status

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = deviceTypeColor(device.deviceType).copy(alpha = 0.16f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(deviceTypeIcon(device.deviceType), contentDescription = typeLocalized, tint = deviceTypeColor(device.deviceType))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    device.ipAddress,
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = MonoFont,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "$brandDisplay · $typeLocalized",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HachihiColors.Accent
                )
            }
            StatusPill(statusText, if (device.status == "Online") HachihiColors.Success else HachihiColors.Warning)
        }

        if (isRandomMac) {
            StatusPill(stringResource(R.string.lan_badge_random_mac), HachihiColors.Purple)
        }

        HachihiCard(containerColor = HachihiColors.Deep) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    InfoRow(stringResource(R.string.field_ip), device.ipAddress)
                }
                if (onCopyText != null) {
                    IconButton(
                        onClick = { onCopyText("IP", device.ipAddress) },
                        modifier = Modifier.testTag("copy_ip_button")
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.action_copy_ip),
                            tint = HachihiColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (hasMac) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        InfoRow(stringResource(R.string.inspect_mac), device.macAddress)
                    }
                    if (onCopyText != null) {
                        IconButton(
                            onClick = { onCopyText("MAC", device.macAddress) },
                            modifier = Modifier.testTag("copy_mac_button")
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.action_copy_mac),
                                tint = HachihiColors.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (device.macSource != MacSource.NONE) {
                    InfoRow(stringResource(R.string.inspect_mac_source), device.macSource.uppercase())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.inspect_mac), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted, modifier = Modifier.width(108.dp))
                    Text(
                        stringResource(R.string.mac_blocked_by_android),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.Warning,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { showMacExplain = true },
                        modifier = Modifier.testTag("mac_explain_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.HelpOutline,
                            contentDescription = stringResource(R.string.mac_explain_cd),
                            tint = HachihiColors.Accent
                        )
                    }
                }
            }
            InfoRow(stringResource(R.string.inspect_hostname), device.hostname)
            InfoRow(stringResource(R.string.inspect_os), device.operatingSystem)
            InfoRow(stringResource(R.string.inspect_ping), device.pingMs)
            InfoRow(stringResource(R.string.inspect_ports), device.openPorts.ifBlank { stringResource(R.string.label_no_open_ports) })
            if (device.webTitle.isNotBlank()) InfoRow(stringResource(R.string.inspect_web_title), device.webTitle)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (onPingHost != null) {
                OutlinedButton(
                    onClick = { onPingHost(device.ipAddress) },
                    enabled = pingSummary?.isRunning != true,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("quick_ping_host_button")
                ) {
                    Icon(Icons.Filled.NetworkPing, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.inspect_ping_now))
                }
            }
            if (device.openPorts.contains("80") || device.openPorts.contains("443") || device.openPorts.contains("8080")) {
                val scheme = if (device.openPorts.contains("443")) "https" else "http"
                Button(
                    onClick = { onOpenWeb("$scheme://${device.ipAddress}") },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("open_web_admin_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                ) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.inspect_open_web))
                }
            }
            if (device.macAddress.length == 17) {
                OutlinedButton(
                    onClick = { onWakeOnLan(device.macAddress) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("wol_button")
                ) {
                    Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.inspect_wol))
                }
            }
        }
        if (pingSummary != null) {
            val avgText = pingSummary.avgMs?.let { String.format(Locale.US, "%.1f ms", it) } ?: "--"
            HachihiCard(containerColor = HachihiColors.Deep) {
                Text(
                    stringResource(R.string.inspect_ping_summary, pingSummary.received, pingSummary.sent, avgText),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = MonoFont,
                    color = if (pingSummary.received > 0) HachihiColors.Success else HachihiColors.Warning
                )
            }
        }

        if (hasBaseline && device.isInBaseline == false) {
            Button(
                onClick = { onApproveBaseline(device) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("approve_baseline_button"),
                colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Success, contentColor = HachihiColors.Deep)
            ) {
                Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.inspect_approve_baseline))
            }
        }

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = HachihiColors.Accent)
            Text(stringResource(R.string.inspect_loading), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
        }
        if (sslInfo != null) {
            HachihiCard(containerColor = HachihiColors.Deep) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (sslInfo.isSuccess) Icons.Filled.CheckCircle else Icons.Filled.Error,
                        contentDescription = stringResource(R.string.inspect_ssl_title),
                        tint = if (sslInfo.isSuccess) HachihiColors.Success else HachihiColors.Warning
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.inspect_ssl_title), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                if (sslInfo.isSuccess) {
                    InfoRow(stringResource(R.string.inspect_ssl_subject), sslInfo.subject)
                    InfoRow(stringResource(R.string.inspect_ssl_issuer), sslInfo.issuer)
                    InfoRow(
                        stringResource(R.string.inspect_ssl_expires),
                        stringResource(R.string.inspect_ssl_expires_fmt, sslInfo.validTo, sslInfo.daysRemaining)
                    )
                    InfoRow(
                        stringResource(R.string.inspect_ssl_self_signed),
                        if (sslInfo.isSelfSigned) stringResource(R.string.yes) else stringResource(R.string.no)
                    )
                } else {
                    Text(sslInfo.errorMessage, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                }
            }
        }
        if (snmpInfo != null && snmpInfo.isSuccess) {
            HachihiCard(containerColor = HachihiColors.Deep) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Security, contentDescription = stringResource(R.string.inspect_snmp_title), tint = HachihiColors.Accent)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.inspect_snmp_title), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                InfoRow("SysName", snmpInfo.sysName)
                InfoRow("Uptime", snmpInfo.uptime)
                InfoRow("SysDescr", snmpInfo.sysDescr)
                snmpInfo.macAddress?.takeIf { it.isNotBlank() }?.let { InfoRow("SNMP MAC", it) }
                if (snmpInfo.cpuLoad >= 0) InfoRow("CPU", "${snmpInfo.cpuLoad}%")
                if (snmpInfo.ramTotalMb > 0) InfoRow("RAM", "${snmpInfo.ramTotalMb} MB")
            }
        }

        HorizontalDivider(color = HachihiColors.Border)
        OutlinedTextField(
            value = noteDraft,
            onValueChange = { noteDraft = it },
            label = { Text(stringResource(R.string.inspect_note_label)) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("device_note_input")
        )
        Button(
            onClick = {
                onSaveNote(device.ipAddress, noteDraft)
                onDismissAfterSave()
            },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("save_device_note_button")
        ) {
            Text(stringResource(R.string.inspect_save_note))
        }
    }

    if (showMacExplain) {
        MacExplainDialog(onDismiss = { showMacExplain = false })
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted, modifier = Modifier.width(108.dp))
        Text(
            text = value.ifBlank { "--" },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = MonoFont,
            color = HachihiColors.TextMain,
            modifier = Modifier.weight(1f)
        )
    }
}
