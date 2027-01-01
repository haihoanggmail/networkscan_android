package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.RiskAnalyzer
import com.example.model.ChangeKind
import com.example.model.DeviceInfo
import com.example.model.RiskSeverity
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SecurityScreen(
    state: MainUiState,
    onSetBaseline: () -> Unit,
    onClearBaseline: () -> Unit,
    onApproveDevice: (DeviceInfo) -> Unit
) {
    val score = state.securityScore
    val scoreColor = when {
        score >= 80 -> HachihiColors.Success
        score >= 50 -> HachihiColors.Warning
        else -> HachihiColors.Danger
    }
    var severityFilter by remember { mutableStateOf<RiskSeverity?>(null) }
    val filteredRisks = remember(state.risks, severityFilter) {
        if (severityFilter == null) state.risks else state.risks.filter { it.severity == severityFilter }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "sec_score_card") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawArc(
                                color = HachihiColors.Border,
                                startAngle = 135f,
                                sweepAngle = 270f,
                                useCenter = false,
                                style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = scoreColor,
                                startAngle = 135f,
                                sweepAngle = 270f * (score / 100f),
                                useCenter = false,
                                style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$score", style = MaterialTheme.typography.headlineMedium, color = scoreColor, fontWeight = FontWeight.Bold)
                            Text("/100", style = MaterialTheme.typography.labelSmall, color = HachihiColors.TextMuted)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.sec_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.sec_summary_counts, RiskAnalyzer.criticalCount(state.risks), RiskAnalyzer.warningCount(state.risks)),
                            style = MaterialTheme.typography.bodySmall,
                            color = scoreColor
                        )
                        Text(
                            stringResource(R.string.sec_checked_ports),
                            style = MaterialTheme.typography.bodySmall,
                            color = HachihiColors.TextMuted
                        )
                    }
                }
            }
        }

        item(key = "baseline_card") {
            HachihiCard(borderColor = if (state.baselineDiff.findings.isNotEmpty()) HachihiColors.Warning else HachihiColors.Border) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = HachihiColors.Accent)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.sec_baseline_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
                val diff = state.baselineDiff
                Text(
                    when {
                        !diff.hasBaseline -> stringResource(R.string.sec_baseline_none)
                        diff.findings.isEmpty() -> stringResource(R.string.sec_baseline_clean)
                        else -> stringResource(R.string.sec_baseline_diff, diff.findings.size, diff.unknownCount, diff.randomMacCount)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = HachihiColors.TextSub
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSetBaseline,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("security_set_baseline"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                    ) {
                        Text(stringResource(R.string.sec_set_baseline))
                    }
                    if (diff.hasBaseline) {
                        OutlinedButton(
                            onClick = onClearBaseline,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("security_clear_baseline")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (state.baselineDiff.findings.isNotEmpty()) {
            itemsIndexed(state.baselineDiff.findings, key = { idx, f -> "rogue_${f.device.ipAddress}_${f.kind}_$idx" }) { _, f ->
                HachihiCard(borderColor = HachihiColors.Warning.copy(alpha = 0.6f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = HachihiColors.Warning)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val macTag = f.device.macAddress.ifBlank { stringResource(R.string.mac_not_available_short) }
                            Text("${f.device.ipAddress} ($macTag)", style = MaterialTheme.typography.titleMedium, fontFamily = MonoFont)
                            Text(f.detail, style = MaterialTheme.typography.bodySmall, color = HachihiColors.Warning)
                        }
                        OutlinedButton(
                            onClick = { onApproveDevice(f.device) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(stringResource(R.string.sec_approve))
                        }
                    }
                }
            }
        }

        item(key = "risks_header") {
            Text(stringResource(R.string.sec_risks_header, filteredRisks.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (state.risks.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = severityFilter == null,
                        onClick = { severityFilter = null },
                        label = { Text(stringResource(R.string.cmp_filter_all, state.risks.size)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = severityFilter == RiskSeverity.Critical,
                        onClick = { severityFilter = RiskSeverity.Critical },
                        label = { Text("Critical (${RiskAnalyzer.criticalCount(state.risks)})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = severityFilter == RiskSeverity.Warning,
                        onClick = { severityFilter = RiskSeverity.Warning },
                        label = { Text("Warning (${RiskAnalyzer.warningCount(state.risks)})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = severityFilter == RiskSeverity.Low,
                        onClick = { severityFilter = RiskSeverity.Low },
                        label = { Text("Low (${state.risks.count { it.severity == RiskSeverity.Low }})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }
        if (filteredRisks.isEmpty()) {
            item(key = "risks_empty") {
                HachihiCard(borderColor = HachihiColors.Success.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = HachihiColors.Success)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(if (state.lanDevices.isEmpty()) R.string.sec_empty_scan else R.string.sec_no_risks),
                            style = MaterialTheme.typography.bodyMedium,
                            color = HachihiColors.Success
                        )
                    }
                }
            }
        } else {
            itemsIndexed(filteredRisks, key = { idx, r -> "risk_${r.ip}_${r.port}_$idx" }) { _, r ->
                val col = when (r.severity) {
                    RiskSeverity.Critical -> HachihiColors.Danger
                    RiskSeverity.Warning -> HachihiColors.Warning
                    RiskSeverity.Low -> HachihiColors.Accent
                    RiskSeverity.Safe -> HachihiColors.Success
                }
                HachihiCard(borderColor = col.copy(alpha = 0.5f)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        StatusPill(r.severity.name.uppercase(), col)
                        Text(r.port, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFont, color = col)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(r.host, style = MaterialTheme.typography.titleMedium, fontFamily = MonoFont)
                    Text(r.title, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMain)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.sec_rec_prefix, r.recommendation), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun CompareScreen(
    state: MainUiState,
    onCompare: (String, String) -> Unit,
    onExportCompareHtml: () -> Unit
) {
    val context = LocalContext.current
    val snaps = state.snapshots
    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    var oldId by remember(snaps) { mutableStateOf(snaps.getOrNull(1)?.id ?: snaps.firstOrNull()?.id.orEmpty()) }
    var newId by remember(snaps) { mutableStateOf(snaps.firstOrNull()?.id.orEmpty()) }
    var oldExpanded by remember { mutableStateOf(false) }
    var newExpanded by remember { mutableStateOf(false) }
    var kindFilter by remember { mutableStateOf<ChangeKind?>(null) }
    var searchText by remember { mutableStateOf("") }

    LaunchedEffect(snaps) {
        if (snaps.size >= 2 && (oldId.isBlank() || newId.isBlank())) {
            newId = snaps[0].id
            oldId = snaps[1].id
            onCompare(oldId, newId)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "cmp_controls") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Text(stringResource(R.string.cmp_title, snaps.size), style = MaterialTheme.typography.titleMedium)
                if (snaps.size < 2) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.cmp_need_two),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextMuted
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f)) {
                            val oldSnap = snaps.firstOrNull { it.id == oldId }
                            OutlinedButton(
                                onClick = { oldExpanded = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(
                                    oldSnap?.let { stringResource(R.string.cmp_old_prefix, timeFmt.format(Date(it.timestampMillis)), it.devices.size) }
                                        ?: stringResource(R.string.cmp_select_old),
                                    maxLines = 1
                                )
                            }
                            DropdownMenu(expanded = oldExpanded, onDismissRequest = { oldExpanded = false }) {
                                snaps.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${timeFmt.format(Date(s.timestampMillis))} · ${s.subnet} (${s.devices.size})") },
                                        onClick = { oldId = s.id; oldExpanded = false }
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            val newSnap = snaps.firstOrNull { it.id == newId }
                            OutlinedButton(
                                onClick = { newExpanded = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(
                                    newSnap?.let { stringResource(R.string.cmp_new_prefix, timeFmt.format(Date(it.timestampMillis)), it.devices.size) }
                                        ?: stringResource(R.string.cmp_select_new),
                                    maxLines = 1
                                )
                            }
                            DropdownMenu(expanded = newExpanded, onDismissRequest = { newExpanded = false }) {
                                snaps.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${timeFmt.format(Date(s.timestampMillis))} · ${s.subnet} (${s.devices.size})") },
                                        onClick = { newId = s.id; newExpanded = false }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onCompare(oldId, newId) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("compare_now_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                        ) {
                            Icon(Icons.Filled.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.cmp_now_btn))
                        }
                        OutlinedButton(
                            onClick = onExportCompareHtml,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("export_compare_html_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.action_export_html), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_export_html))
                        }
                    }
                }
            }
        }

        state.comparison?.let { cmp ->
            item(key = "cmp_summary") {
                HachihiCard {
                    Text(cmp.conclusion, style = MaterialTheme.typography.titleMedium, color = HachihiColors.Accent)
                    Spacer(Modifier.height(6.dp))
                    cmp.warnings.forEach { w ->
                        Text("! $w", style = MaterialTheme.typography.bodySmall, color = HachihiColors.Warning)
                    }
                    cmp.observations.forEach { o ->
                        Text("• $o", style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = kindFilter == null,
                            onClick = { kindFilter = null },
                            label = { Text(stringResource(R.string.cmp_filter_all, cmp.items.size)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = kindFilter == ChangeKind.New,
                            onClick = { kindFilter = ChangeKind.New },
                            label = { Text(stringResource(R.string.cmp_filter_new, cmp.newCount)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = kindFilter == ChangeKind.Missing,
                            onClick = { kindFilter = ChangeKind.Missing },
                            label = { Text(stringResource(R.string.cmp_filter_missing, cmp.missingCount)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = kindFilter == ChangeKind.IpChanged,
                            onClick = { kindFilter = ChangeKind.IpChanged },
                            label = { Text(stringResource(R.string.cmp_filter_ip_changed, cmp.ipChangedCount)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = kindFilter == ChangeKind.Changed,
                            onClick = { kindFilter = ChangeKind.Changed },
                            label = { Text(stringResource(R.string.cmp_filter_changed, cmp.changedCount)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = kindFilter == ChangeKind.Unchanged,
                            onClick = { kindFilter = ChangeKind.Unchanged },
                            label = { Text(stringResource(R.string.cmp_filter_unchanged, cmp.unchangedCount)) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        placeholder = { Text(stringResource(R.string.cmp_search_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            val itemsList = cmp.items.filter { it ->
                val matchKind = kindFilter == null || it.kind == kindFilter
                val d = it.any
                val q = searchText.trim()
                val matchQ = q.isEmpty() || (d != null && (d.ipAddress.contains(q, true) || d.hostname.contains(q, true) || d.macAddress.contains(q, true)))
                matchKind && matchQ
            }

            itemsIndexed(itemsList, key = { idx, item -> "cmp_${item.kind}_${item.any?.ipAddress}_${item.any?.macAddress}_$idx" }) { _, item ->
                val d = item.any ?: return@itemsIndexed
                val (labelRes, col) = when (item.kind) {
                    ChangeKind.New -> R.string.cmp_kind_new to HachihiColors.Success
                    ChangeKind.Missing -> R.string.cmp_kind_missing to HachihiColors.Warning
                    ChangeKind.IpChanged -> R.string.cmp_kind_ip_changed to HachihiColors.Accent
                    ChangeKind.Changed -> R.string.cmp_kind_changed to HachihiColors.Accent
                    ChangeKind.Unchanged -> R.string.cmp_kind_unchanged to HachihiColors.TextMuted
                    ChangeKind.Unmatched -> R.string.cmp_kind_unmatched to HachihiColors.Purple
                }
                val brandLabel = deviceBrandDisplay(d.brand, d.macAddress, context)
                val hostLabel = d.hostname.ifBlank { stringResource(R.string.label_unknown_host) }
                val macText = d.macAddress.ifBlank { stringResource(R.string.mac_not_available_short) }

                HachihiCard(borderColor = col.copy(alpha = 0.45f)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        StatusPill(stringResource(labelRes), col)
                        Text(d.ipAddress, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFont, color = HachihiColors.TextMain)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("$hostLabel · $brandLabel", style = MaterialTheme.typography.titleMedium)
                    Text("MAC: $macText", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFont, color = HachihiColors.TextMuted)
                    if (item.matchRule.isNotBlank()) {
                        Text(
                            stringResource(R.string.cmp_match_basis_fmt, item.matchBasis.ifBlank { "-" }, item.matchRule),
                            style = MaterialTheme.typography.labelSmall,
                            color = HachihiColors.TextSub
                        )
                    }
                    if (item.changes.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        item.changes.forEach { ch ->
                            Text("• ${ch.label}: ${ch.oldValue} -> ${ch.newValue}", style = MaterialTheme.typography.bodySmall, color = HachihiColors.Accent)
                        }
                    } else {
                        Text(item.summary, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub)
                    }
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}
