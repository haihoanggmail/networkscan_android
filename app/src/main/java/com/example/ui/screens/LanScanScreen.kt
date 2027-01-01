package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.NetworkUtils
import com.example.model.DeviceInfo
import com.example.model.MacSource
import com.example.model.ScanMode
import com.example.ui.I18n
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState

private enum class LanCategoryFilter {
    ALL, ROUTER, CAMERA, PC_PHONE, UNKNOWN
}

@Composable
fun LanScanScreen(
    state: MainUiState,
    onRangeChange: (String) -> Unit,
    onModeChange: (ScanMode) -> Unit,
    onIncludeArpChange: (Boolean) -> Unit,
    onStartOrStopScan: () -> Unit,
    onExportCsv: () -> Unit,
    onSetBaseline: () -> Unit,
    onDeviceClick: (DeviceInfo) -> Unit,
    onWakeOnLan: (String) -> Unit = {},
    onSaveNote: (String, String) -> Unit = { _, _ -> },
    onApproveBaseline: (DeviceInfo) -> Unit = {},
    onOpenWeb: (String) -> Unit = {},
    onPingHost: ((String) -> Unit)? = null,
    onCopyText: ((String, String) -> Unit)? = null
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf(LanCategoryFilter.ALL) }
    var showMacExplain by remember { mutableStateOf(false) }
    var showSubnetCalc by remember { mutableStateOf(false) }
    var selectedTabletDeviceIp by remember { mutableStateOf<String?>(null) }

    val filtered = remember(state.lanDevices, searchQuery, categoryFilter) {
        state.lanDevices.filter { d ->
            val matchesCat = when (categoryFilter) {
                LanCategoryFilter.ROUTER -> d.deviceType.contains("Router", true) ||
                    d.deviceType.contains("Gateway", true) ||
                    d.deviceType.contains("Access Point", true)
                LanCategoryFilter.CAMERA -> d.deviceType.contains("Camera", true) ||
                    d.deviceType.contains("NVR", true)
                LanCategoryFilter.PC_PHONE -> d.deviceType.contains("PC", true) ||
                    d.deviceType.contains("Mac", true) ||
                    d.deviceType.contains("Phone", true) ||
                    d.deviceType.contains("Tablet", true) ||
                    d.deviceType.contains("Laptop", true)
                LanCategoryFilter.UNKNOWN -> d.brand.isBlank()
                LanCategoryFilter.ALL -> true
            }
            val q = searchQuery.trim()
            val matchesText = q.isEmpty() ||
                d.ipAddress.contains(q, true) ||
                d.macAddress.contains(q, true) ||
                d.brand.contains(q, true) ||
                d.hostname.contains(q, true) ||
                d.openPorts.contains(q, true)
            matchesCat && matchesText
        }
    }

    val selectedTabletDevice = remember(selectedTabletDeviceIp, state.lanDevices) {
        selectedTabletDeviceIp?.let { ip -> state.lanDevices.firstOrNull { it.ipAddress == ip } }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= 840.dp

        @Composable
        fun MasterList(listModifier: Modifier) {
            LazyColumn(
                modifier = listModifier.padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "scan_controls") {
                    Spacer(Modifier.height(4.dp))
                    HachihiCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = state.scanRangeInput,
                                onValueChange = onRangeChange,
                                label = { Text(stringResource(R.string.lan_range_label)) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("lan_range_input")
                            )
                            IconButton(
                                onClick = { showSubnetCalc = true },
                                modifier = Modifier.testTag("subnet_calculator_button")
                            ) {
                                Icon(
                                    Icons.Filled.Calculate,
                                    contentDescription = stringResource(R.string.subnet_calc_title),
                                    tint = HachihiColors.Accent
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = state.scanMode == ScanMode.Fast,
                                onClick = { onModeChange(ScanMode.Fast) },
                                label = { Text(stringResource(R.string.lan_mode_fast)) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("mode_fast_chip")
                            )
                            FilterChip(
                                selected = state.scanMode == ScanMode.Deep,
                                onClick = { onModeChange(ScanMode.Deep) },
                                label = { Text(stringResource(R.string.lan_mode_deep)) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("mode_deep_chip")
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onIncludeArpChange(!state.includeArpOffline) }
                        ) {
                            Checkbox(
                                checked = state.includeArpOffline,
                                onCheckedChange = onIncludeArpChange
                            )
                            Text(
                                stringResource(R.string.lan_include_arp),
                                style = MaterialTheme.typography.bodySmall,
                                color = HachihiColors.TextSub
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onStartOrStopScan,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("lan_scan_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.isScanningLan) HachihiColors.Danger else HachihiColors.Primary
                                )
                            ) {
                                Icon(
                                    if (state.isScanningLan) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(if (state.isScanningLan) R.string.lan_stop_scan else R.string.lan_scan_now))
                            }
                            OutlinedButton(
                                onClick = onExportCsv,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("lan_export_csv_button")
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.action_export_csv), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_export_csv))
                            }
                            OutlinedButton(
                                onClick = onSetBaseline,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("lan_set_baseline_button")
                            ) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = stringResource(R.string.sec_set_baseline), modifier = Modifier.size(18.dp))
                            }
                        }
                        if (state.isScanningLan || state.lanDevices.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { state.lanProgressFraction },
                                modifier = Modifier.fillMaxWidth(),
                                color = HachihiColors.Accent,
                                trackColor = HachihiColors.Deep
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${state.lanProgressText} · ${stringResource(R.string.lan_total_suffix, state.lanDevices.size)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HachihiColors.TextSub
                            )
                        }
                    }
                }

                item(key = "filter_search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = { Text(stringResource(R.string.lan_search_placeholder)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lan_search_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val filters = listOf(
                            LanCategoryFilter.ALL to R.string.lan_filter_all,
                            LanCategoryFilter.ROUTER to R.string.lan_filter_router,
                            LanCategoryFilter.CAMERA to R.string.lan_filter_camera,
                            LanCategoryFilter.PC_PHONE to R.string.lan_filter_pc_phone,
                            LanCategoryFilter.UNKNOWN to R.string.lan_filter_unknown
                        )
                        filters.forEach { (key, resId) ->
                            FilterChip(
                                selected = categoryFilter == key,
                                onClick = { categoryFilter = key },
                                label = { Text(stringResource(resId)) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "empty_state") {
                        HachihiCard {
                            Text(
                                stringResource(if (state.isScanningLan) R.string.lan_empty_scanning else R.string.lan_empty_idle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = HachihiColors.TextMuted
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.ipAddress }) { dev ->
                        val accent = deviceTypeColor(dev.deviceType)
                        val isRandom = dev.macAddress.isNotBlank() && NetworkUtils.isRandomMac(dev.macAddress)
                        val isSelected = twoPane && selectedTabletDevice?.ipAddress == dev.ipAddress
                        val typeLabel = I18n.localizeDeviceType(context, dev.deviceType)
                        val brandLabel = deviceBrandDisplay(dev.brand, dev.macAddress, context)

                        HachihiCard(
                            borderColor = if (isSelected) HachihiColors.Accent else HachihiColors.Border,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (twoPane) selectedTabletDeviceIp = dev.ipAddress
                                    onDeviceClick(dev)
                                }
                                .testTag("device_card_${dev.ipAddress}")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = accent.copy(alpha = 0.16f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(deviceTypeIcon(dev.deviceType), contentDescription = typeLabel, tint = accent, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(dev.ipAddress, style = MaterialTheme.typography.titleMedium, fontFamily = MonoFont, fontWeight = FontWeight.Bold)
                                        if (dev.isInBaseline == false) {
                                            StatusPill(stringResource(R.string.lan_badge_rogue), HachihiColors.Warning)
                                        }
                                        if (isRandom) {
                                            StatusPill(stringResource(R.string.lan_badge_random_mac), HachihiColors.Purple)
                                        }
                                    }
                                    Text(
                                        "$brandLabel · $typeLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HachihiColors.Accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill(dev.pingMs, if (dev.status == "Online") HachihiColors.Success else HachihiColors.Warning)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (dev.macAddress.isNotBlank()) {
                                    val srcTag = if (dev.macSource != MacSource.NONE) " (${dev.macSource.uppercase()})" else ""
                                    Text(
                                        "MAC: ${dev.macAddress}$srcTag",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFont,
                                        color = HachihiColors.TextMuted
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.mac_blocked_by_android),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = HachihiColors.Warning
                                        )
                                        IconButton(
                                            onClick = { showMacExplain = true },
                                            modifier = Modifier.testTag("card_mac_explain_${dev.ipAddress}")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.HelpOutline,
                                                contentDescription = stringResource(R.string.mac_explain_cd),
                                                tint = HachihiColors.Accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                if (dev.hostname.isNotBlank()) {
                                    Text(dev.hostname, style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (dev.openPorts.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "${stringResource(R.string.field_ports)}: ${dev.openPorts}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFont,
                                    color = HachihiColors.TextSub,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }

        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                MasterList(Modifier.weight(0.55f).fillMaxHeight())
                Box(
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                        .padding(end = 14.dp, top = 4.dp, bottom = 14.dp)
                ) {
                    val dev = selectedTabletDevice ?: state.inspectedDevice
                    HachihiCard(modifier = Modifier.fillMaxSize()) {
                        if (dev != null) {
                            DeviceInspectionContent(
                                device = dev,
                                sslInfo = if (state.inspectedDevice?.ipAddress == dev.ipAddress) state.inspectedSsl else null,
                                snmpInfo = if (state.inspectedDevice?.ipAddress == dev.ipAddress) state.inspectedSnmp else null,
                                isLoading = state.inspectedDevice?.ipAddress == dev.ipAddress && state.isInspectingDevice,
                                hasBaseline = state.baselineDiff.hasBaseline,
                                onDismissAfterSave = {},
                                onWakeOnLan = onWakeOnLan,
                                onSaveNote = onSaveNote,
                                onApproveBaseline = onApproveBaseline,
                                onOpenWeb = onOpenWeb,
                                pingSummary = if (state.inspectedDevice?.ipAddress == dev.ipAddress) state.inspectedPing else null,
                                onPingHost = onPingHost,
                                onCopyText = onCopyText,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(R.string.lan_detail_prompt_tablet),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = HachihiColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        } else {
            MasterList(Modifier.fillMaxSize())
        }
    }

    if (showMacExplain) {
        MacExplainDialog(onDismiss = { showMacExplain = false })
    }

    if (showSubnetCalc) {
        SubnetCalculatorDialog(
            initialCidr = state.scanRangeInput,
            onApplyRange = { cidr ->
                onRangeChange(cidr)
                showSubnetCalc = false
            },
            onDismiss = { showSubnetCalc = false }
        )
    }
}

@Composable
private fun SubnetCalculatorDialog(
    initialCidr: String,
    onApplyRange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var cidrInput by remember {
        mutableStateOf(
            if (initialCidr.trim().endsWith(".")) "${initialCidr.trim()}0/24" else initialCidr.trim()
        )
    }
    val calc = remember(cidrInput) { NetworkUtils.calculateSubnetInfo(cidrInput) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HachihiColors.Panel,
        title = { Text(stringResource(R.string.subnet_calc_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cidrInput,
                    onValueChange = { cidrInput = it },
                    label = { Text(stringResource(R.string.subnet_calc_input_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("/24", "/23", "/22", "/16").forEach { suffix ->
                        FilterChip(
                            selected = cidrInput.trim().endsWith(suffix),
                            onClick = {
                                val baseIp = cidrInput.substringBefore("/").trim().ifBlank { "192.168.1.0" }
                                cidrInput = "$baseIp$suffix"
                            },
                            label = { Text(suffix) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                if (calc == null) {
                    Text(
                        stringResource(R.string.subnet_calc_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.Warning
                    )
                } else {
                    HachihiCard(containerColor = HachihiColors.Deep) {
                        InfoRow(stringResource(R.string.subnet_calc_network), calc.networkAddress)
                        InfoRow(stringResource(R.string.subnet_calc_netmask), calc.netmask)
                        InfoRow(stringResource(R.string.subnet_calc_wildcard), calc.wildcardMask)
                        InfoRow(stringResource(R.string.subnet_calc_broadcast), calc.broadcastAddress)
                        InfoRow(stringResource(R.string.subnet_calc_usable), "${calc.firstUsableIp} - ${calc.lastUsableIp}")
                        InfoRow(stringResource(R.string.subnet_calc_hosts), calc.usableHostCount.toString())
                        InfoRow(
                            stringResource(R.string.subnet_calc_scope),
                            stringResource(if (calc.isPrivateRfc1918) R.string.subnet_scope_rfc1918 else R.string.subnet_scope_public)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { calc?.let { onApplyRange(it.cidr) } },
                enabled = calc != null
            ) {
                Text(stringResource(R.string.subnet_calc_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}
