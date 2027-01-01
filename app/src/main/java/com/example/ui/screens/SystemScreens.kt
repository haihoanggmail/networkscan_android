package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AppInfo
import com.example.core.SecretVault
import com.example.model.AppSettingsData
import com.example.model.SavedWifiNote
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SavedWifiScreen(
    state: MainUiState,
    onRefreshSavedWifi: () -> Unit = {},
    onUpsertNote: (
        ssid: String,
        security: String,
        band: String,
        note: String,
        password: String,
        encryption: String,
        connectMode: String,
        isHidden: Boolean,
        scope: String
    ) -> Unit,
    onDeleteNote: (String) -> Unit,
    onCopyPassword: (String, String) -> Unit = { _, _ -> },
    onExportSavedWifiCsv: (Boolean) -> Unit = {}
) {
    var showPasswords by remember { mutableStateOf(false) }
    var revealedSsidSet by remember { mutableStateOf(setOf<String>()) }
    var selectedSsid by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isTableView by remember { mutableStateOf(true) }
    var editingProfile by remember { mutableStateOf<SavedWifiNote?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showCsvConfirmDialog by remember { mutableStateOf(false) }

    val connectedSsid = state.wifiSnapshot.ssid.takeIf { it.isNotBlank() && !it.startsWith("(") }.orEmpty()
    val filteredProfiles = remember(state.savedWifiNotes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) {
            state.savedWifiNotes
        } else {
            state.savedWifiNotes.filter {
                it.ssid.contains(q, ignoreCase = true) ||
                    it.security.contains(q, ignoreCase = true) ||
                    it.encryption.contains(q, ignoreCase = true) ||
                    it.note.contains(q, ignoreCase = true)
            }
        }
    }
    val readablePwdCount = remember(state.savedWifiNotes) {
        state.savedWifiNotes.count { it.password.isNotBlank() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Toolbar matching Windows Saved Wi-Fi tab
        item(key = "saved_wifi_toolbar") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onRefreshSavedWifi,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("saved_wifi_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_refresh))
                    }
                    OutlinedButton(
                        onClick = { showPasswords = !showPasswords },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("saved_wifi_toggle_pwd_button")
                    ) {
                        Icon(
                            if (showPasswords) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = null,
                            tint = if (showPasswords) HachihiColors.Warning else HachihiColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(if (showPasswords) R.string.saved_wifi_hide_pwd_btn else R.string.saved_wifi_show_pwd_btn))
                    }
                    OutlinedButton(
                        onClick = {
                            val target = state.savedWifiNotes.firstOrNull {
                                selectedSsid != null && it.ssid.equals(selectedSsid, ignoreCase = true)
                            } ?: state.savedWifiNotes.firstOrNull { it.password.isNotBlank() }
                            if (target != null && target.password.isNotBlank()) {
                                onCopyPassword(target.ssid, target.password)
                            }
                        },
                        enabled = readablePwdCount > 0,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("saved_wifi_copy_pwd_button")
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.saved_wifi_copy_pwd_btn))
                    }
                    Button(
                        onClick = {
                            if (readablePwdCount > 0) {
                                showCsvConfirmDialog = true
                            } else {
                                onExportSavedWifiCsv(false)
                            }
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("export_saved_wifi_csv_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_export_csv))
                    }
                    Button(
                        onClick = {
                            editingProfile = SavedWifiNote(
                                ssid = connectedSsid,
                                security = state.wifiSnapshot.security.ifBlank { "WPA2-Personal" },
                                band = state.wifiSnapshot.band,
                                encryption = if (state.wifiSnapshot.security.equals("Open", true)) "None" else "AES (CCMP)"
                            )
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("saved_wifi_add_dialog_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Success, contentColor = HachihiColors.Deep)
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.saved_wifi_add_short))
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.saved_wifi_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saved_wifi_search_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isTableView,
                        onClick = { isTableView = true },
                        leadingIcon = { Icon(Icons.Filled.TableRows, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.wifi_view_table)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("saved_wifi_view_table_chip")
                    )
                    FilterChip(
                        selected = !isTableView,
                        onClick = { isTableView = false },
                        leadingIcon = { Icon(Icons.Filled.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(stringResource(R.string.wifi_view_cards)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("saved_wifi_view_cards_chip")
                    )
                }
            }
        }

        item(key = "policy_notice") {
            HachihiCard(borderColor = HachihiColors.Warning.copy(alpha = 0.55f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = HachihiColors.Warning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.saved_wifi_policy_title), style = MaterialTheme.typography.titleSmall, color = HachihiColors.Warning)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.saved_wifi_policy_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = HachihiColors.TextSub
                )
            }
        }

        if (state.savedWifiNotes.any { it.decryptFailed }) {
            item(key = "saved_wifi_keystore_error") {
                HachihiCard(borderColor = HachihiColors.Danger.copy(alpha = 0.7f)) {
                    Text(
                        stringResource(R.string.keystore_wifi_decrypt_error_banner),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.Danger
                    )
                }
            }
        }

        if (filteredProfiles.isEmpty()) {
            item(key = "saved_wifi_empty") {
                HachihiCard {
                    Text(
                        stringResource(R.string.saved_wifi_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextMuted
                    )
                }
            }
        } else if (isTableView) {
            item(key = "saved_wifi_desktop_table") {
                HachihiCard {
                    Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(HachihiColors.Deep, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text("#", style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(34.dp))
                            Text(stringResource(R.string.wifi_col_ssid), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(152.dp))
                            Text(stringResource(R.string.saved_wifi_pwd_prefix), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(148.dp))
                            Text(stringResource(R.string.wifi_col_security), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(106.dp))
                            Text(stringResource(R.string.saved_wifi_col_encryption), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(96.dp))
                            Text(stringResource(R.string.saved_wifi_col_connect), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(68.dp))
                            Text(stringResource(R.string.saved_wifi_hidden_badge), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(68.dp))
                            Text(stringResource(R.string.saved_wifi_col_scope), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(82.dp))
                            Text(stringResource(R.string.saved_wifi_col_status), style = MaterialTheme.typography.labelMedium, color = HachihiColors.Accent, modifier = Modifier.width(90.dp))
                            Spacer(Modifier.width(192.dp))
                        }
                        HorizontalDivider(color = HachihiColors.Border)

                        filteredProfiles.forEachIndexed { idx, item ->
                            val isSelected = selectedSsid.equals(item.ssid, ignoreCase = true)
                            val isConnected = connectedSsid.isNotBlank() && item.ssid.equals(connectedSsid, ignoreCase = true)
                            val rowVisible = showPasswords || revealedSsidSet.contains(item.ssid)
                            val isOpen = item.security.equals("Open", ignoreCase = true)
                            val passwordDisplay = when {
                                item.decryptFailed -> stringResource(R.string.saved_wifi_pwd_decrypt_failed)
                                isOpen -> stringResource(R.string.saved_wifi_open_no_pwd)
                                item.password.isBlank() -> stringResource(R.string.saved_wifi_pwd_not_stored)
                                rowVisible -> item.password
                                else -> "••••••••"
                            }
                            val pwdColor = when {
                                item.decryptFailed -> HachihiColors.Danger
                                isOpen -> HachihiColors.TextMuted
                                item.password.isBlank() -> HachihiColors.Warning
                                rowVisible -> HachihiColors.Accent
                                else -> HachihiColors.TextMain
                            }
                            val rowBg = when {
                                isSelected -> HachihiColors.Accent.copy(alpha = 0.16f)
                                isConnected -> HachihiColors.Success.copy(alpha = 0.10f)
                                idx % 2 == 1 -> HachihiColors.Deep.copy(alpha = 0.45f)
                                else -> androidx.compose.ui.graphics.Color.Transparent
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(rowBg)
                                    .clickable { selectedSsid = item.ssid }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFont, color = HachihiColors.TextMuted, modifier = Modifier.width(34.dp))
                                Text(
                                    item.ssid,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isConnected || isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isConnected) HachihiColors.Accent else HachihiColors.TextMain,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(152.dp).padding(end = 6.dp)
                                )
                                Text(
                                    passwordDisplay,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = MonoFont,
                                    color = pwdColor,
                                    fontWeight = if (rowVisible && item.password.isNotBlank()) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(148.dp).padding(end = 6.dp)
                                )
                                Text(item.security, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(106.dp))
                                Text(item.encryption, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(96.dp))
                                Text(item.connectMode, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMain, maxLines = 1, modifier = Modifier.width(68.dp))
                                Text(if (item.isHidden) "✓" else "-", style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted, maxLines = 1, modifier = Modifier.width(68.dp))
                                Text(item.scope, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextSub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(82.dp))
                                Text(
                                    if (isConnected) "★ " + stringResource(R.string.saved_wifi_connected_badge) else "-",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isConnected) HachihiColors.Success else HachihiColors.TextMuted,
                                    maxLines = 1,
                                    modifier = Modifier.width(90.dp)
                                )
                                Row(modifier = Modifier.width(192.dp)) {
                                    if (item.password.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                revealedSsidSet = if (revealedSsidSet.contains(item.ssid)) {
                                                    revealedSsidSet - item.ssid
                                                } else {
                                                    revealedSsidSet + item.ssid
                                                }
                                            }
                                        ) {
                                            Icon(
                                                if (rowVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = stringResource(R.string.settings_show_secret),
                                                tint = HachihiColors.Accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(onClick = { onCopyPassword(item.ssid, item.password) }) {
                                            Icon(
                                                Icons.Filled.ContentCopy,
                                                contentDescription = stringResource(R.string.saved_wifi_copy_pwd_btn),
                                                tint = HachihiColors.Success,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        Spacer(Modifier.width(96.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            editingProfile = item
                                            showAddDialog = true
                                        }
                                    ) {
                                        Icon(
                                            Icons.Filled.Edit,
                                            contentDescription = stringResource(R.string.action_edit),
                                            tint = HachihiColors.Accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onDeleteNote(item.ssid) }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = HachihiColors.Danger,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            if (idx < filteredProfiles.lastIndex) {
                                HorizontalDivider(color = HachihiColors.Border.copy(alpha = 0.45f))
                            }
                        }
                    }
                }
            }
        } else {
            itemsIndexed(filteredProfiles, key = { _, it -> it.ssid }) { idx, item ->
                val isSelected = selectedSsid.equals(item.ssid, ignoreCase = true)
                val isConnected = connectedSsid.isNotBlank() && item.ssid.equals(connectedSsid, ignoreCase = true)
                val rowVisible = showPasswords || revealedSsidSet.contains(item.ssid)
                val isOpen = item.security.equals("Open", ignoreCase = true)
                val passwordDisplay = when {
                    item.decryptFailed -> stringResource(R.string.saved_wifi_pwd_decrypt_failed)
                    isOpen -> stringResource(R.string.saved_wifi_open_no_pwd)
                    item.password.isBlank() -> stringResource(R.string.saved_wifi_pwd_not_stored)
                    rowVisible -> item.password
                    else -> "••••••••"
                }
                val pwdColor = when {
                    item.decryptFailed -> HachihiColors.Danger
                    isOpen -> HachihiColors.TextMuted
                    item.password.isBlank() -> HachihiColors.Warning
                    rowVisible -> HachihiColors.Accent
                    else -> HachihiColors.TextMain
                }

                HachihiCard(
                    borderColor = when {
                        isSelected -> HachihiColors.Accent
                        isConnected -> HachihiColors.Success.copy(alpha = 0.7f)
                        else -> HachihiColors.Border
                    },
                    modifier = Modifier.clickable { selectedSsid = item.ssid }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "#${idx + 1} · ${item.ssid}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isConnected) {
                                    StatusPill(stringResource(R.string.saved_wifi_connected_badge), HachihiColors.Success)
                                }
                                if (item.isHidden) {
                                    StatusPill(stringResource(R.string.saved_wifi_hidden_badge), HachihiColors.Purple)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    stringResource(R.string.saved_wifi_pwd_prefix),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HachihiColors.TextMuted
                                )
                                Text(
                                    passwordDisplay,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = MonoFont,
                                    color = pwdColor,
                                    fontWeight = if (rowVisible && item.password.isNotBlank()) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${item.security} · ${item.encryption} · ${item.connectMode} · ${item.scope}${if (item.band.isNotBlank()) " · ${item.band} GHz" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = HachihiColors.TextSub
                            )
                            if (item.note.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(item.note, style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Row {
                                if (item.password.isNotBlank()) {
                                    IconButton(
                                        onClick = {
                                            revealedSsidSet = if (revealedSsidSet.contains(item.ssid)) {
                                                revealedSsidSet - item.ssid
                                            } else {
                                                revealedSsidSet + item.ssid
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (rowVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = stringResource(R.string.settings_show_secret),
                                            tint = HachihiColors.Accent
                                        )
                                    }
                                    IconButton(onClick = { onCopyPassword(item.ssid, item.password) }) {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = stringResource(R.string.saved_wifi_copy_pwd_btn),
                                            tint = HachihiColors.Success
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        editingProfile = item
                                        showAddDialog = true
                                    }
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = stringResource(R.string.action_edit),
                                        tint = HachihiColors.Accent
                                    )
                                }
                                IconButton(onClick = { onDeleteNote(item.ssid) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = HachihiColors.Danger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "saved_wifi_footer") {
            Text(
                stringResource(R.string.saved_wifi_footer_fmt, state.savedWifiNotes.size, readablePwdCount),
                style = MaterialTheme.typography.labelSmall,
                color = HachihiColors.TextMuted
            )
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showAddDialog) {
        val init = editingProfile ?: SavedWifiNote(ssid = connectedSsid)
        SavedWifiEditDialog(
            initial = init,
            onDismiss = { showAddDialog = false },
            onSave = { ssid, sec, band, note, pwd, enc, mode, hidden, scope ->
                onUpsertNote(ssid, sec, band, note, pwd, enc, mode, hidden, scope)
                showAddDialog = false
            }
        )
    }

    if (showCsvConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showCsvConfirmDialog = false },
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.saved_wifi_csv_dialog_title)) },
            text = { Text(stringResource(R.string.saved_wifi_csv_dialog_body), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = {
                        showCsvConfirmDialog = false
                        onExportSavedWifiCsv(true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Warning, contentColor = HachihiColors.Deep)
                ) {
                    Text(stringResource(R.string.saved_wifi_csv_include_pwd))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showCsvConfirmDialog = false
                        onExportSavedWifiCsv(false)
                    }
                ) {
                    Text(stringResource(R.string.saved_wifi_csv_masked))
                }
            }
        )
    }
}

@Composable
private fun SavedWifiEditDialog(
    initial: SavedWifiNote,
    onDismiss: () -> Unit,
    onSave: (
        ssid: String,
        security: String,
        band: String,
        note: String,
        password: String,
        encryption: String,
        connectMode: String,
        isHidden: Boolean,
        scope: String
    ) -> Unit
) {
    var ssid by remember(initial) { mutableStateOf(initial.ssid) }
    var password by remember(initial) { mutableStateOf(initial.password) }
    var showPwd by remember { mutableStateOf(false) }
    var security by remember(initial) { mutableStateOf(initial.security.ifBlank { "WPA2-Personal" }) }
    var encryption by remember(initial) { mutableStateOf(initial.encryption.ifBlank { "AES (CCMP)" }) }
    var band by remember(initial) { mutableStateOf(initial.band) }
    var connectMode by remember(initial) { mutableStateOf(initial.connectMode.ifBlank { "Auto" }) }
    var scope by remember(initial) { mutableStateOf(initial.scope.ifBlank { "Personal" }) }
    var isHidden by remember(initial) { mutableStateOf(initial.isHidden) }
    var note by remember(initial) { mutableStateOf(initial.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HachihiColors.Panel,
        title = { Text(stringResource(R.string.saved_wifi_form_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text(stringResource(R.string.saved_wifi_ssid_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("saved_wifi_ssid_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.saved_wifi_pwd_label)) },
                    singleLine = true,
                    visualTransformation = if (showPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPwd = !showPwd }) {
                            Icon(
                                if (showPwd) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(R.string.settings_show_secret)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("saved_wifi_pwd_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("WPA3-Personal", "WPA2-Personal", "WPA2/WPA3", "Open").forEach { sec ->
                        FilterChip(
                            selected = security == sec,
                            onClick = {
                                security = sec
                                encryption = if (sec == "Open") "None" else "AES (CCMP)"
                            },
                            label = { Text(sec) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Auto", "Manual").forEach { mode ->
                        FilterChip(
                            selected = connectMode == mode,
                            onClick = { connectMode = mode },
                            label = { Text(mode) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                    listOf("2.4", "5", "6").forEach { b ->
                        FilterChip(
                            selected = band == b,
                            onClick = { band = b },
                            label = { Text("$b GHz") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.saved_wifi_hidden_label), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.saved_wifi_note_label)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(ssid, security, band, note, password, encryption, connectMode, isHidden, scope) },
                enabled = ssid.isNotBlank(),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("save_wifi_note_button")
            ) {
                Text(stringResource(R.string.saved_wifi_add_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun SecretOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTagName: String
) {
    var visible by remember { mutableStateOf(false) }
    val maskedPreview = remember(value) { SecretVault.maskToken(value) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = if (maskedPreview.isNotBlank() && !visible) {
            { Text(stringResource(R.string.settings_saved_masked, maskedPreview)) }
        } else null,
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(R.string.settings_show_secret)
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTagName)
    )
}

@Composable
fun SettingsScreen(
    state: MainUiState,
    onLanguageSwitch: (String) -> Unit,
    onSaveSettings: (AppSettingsData) -> Unit,
    onTestAlerts: () -> Unit,
    onSendAdminReport: () -> Unit,
    onTriggerOuiUpdate: () -> Unit,
    onCheckAppUpdate: () -> Unit
) {
    var draft by remember(state.settings) { mutableStateOf(state.settings) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.hasKeystoreDecryptError) {
            item(key = "keystore_decrypt_error") {
                Spacer(Modifier.height(4.dp))
                HachihiCard(borderColor = HachihiColors.Danger.copy(alpha = 0.75f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = HachihiColors.Danger, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.keystore_settings_decrypt_error_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = HachihiColors.Danger
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.keystore_settings_decrypt_error_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = HachihiColors.TextSub
                    )
                }
            }
        }
        item(key = "lang_branch") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Text(stringResource(R.string.settings_lang_branch), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.settings.language != "en",
                        onClick = {
                            draft = draft.copy(language = "vi")
                            onLanguageSwitch("vi")
                        },
                        label = { Text(stringResource(R.string.settings_lang_vi)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = state.settings.language == "en",
                        onClick = {
                            draft = draft.copy(language = "en")
                            onLanguageSwitch("en")
                        },
                        label = { Text(stringResource(R.string.settings_lang_en)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.branchName,
                    onValueChange = { draft = draft.copy(branchName = it) },
                    label = { Text(stringResource(R.string.settings_branch_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "slack_card") {
            HachihiCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_slack_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = draft.slackEnabled, onCheckedChange = { draft = draft.copy(slackEnabled = it) })
                }
                SecretOutlinedField(
                    value = draft.slackBotToken,
                    onValueChange = { draft = draft.copy(slackBotToken = it) },
                    label = stringResource(R.string.settings_slack_token),
                    testTagName = "slack_token_input"
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = draft.slackChannelId,
                    onValueChange = { draft = draft.copy(slackChannelId = it) },
                    label = { Text(stringResource(R.string.settings_slack_channel)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("slack_channel_input")
                )
            }
        }

        item(key = "telegram_card") {
            HachihiCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_telegram_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = draft.telegramEnabled, onCheckedChange = { draft = draft.copy(telegramEnabled = it) })
                }
                SecretOutlinedField(
                    value = draft.telegramBotToken,
                    onValueChange = { draft = draft.copy(telegramBotToken = it) },
                    label = stringResource(R.string.settings_telegram_token),
                    testTagName = "telegram_token_input"
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = draft.telegramChatId,
                    onValueChange = { draft = draft.copy(telegramChatId = it) },
                    label = { Text(stringResource(R.string.settings_telegram_chatid)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "webhook_card") {
            HachihiCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_webhook_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(checked = draft.webhookEnabled, onCheckedChange = { draft = draft.copy(webhookEnabled = it) })
                }
                SecretOutlinedField(
                    value = draft.webhookUrl,
                    onValueChange = { draft = draft.copy(webhookUrl = it) },
                    label = stringResource(R.string.settings_webhook_url),
                    testTagName = "webhook_url_input"
                )
            }
        }

        item(key = "save_and_test_card") {
            HachihiCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveSettings(draft) },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("save_settings_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_save_btn))
                    }
                    OutlinedButton(
                        onClick = {
                            onSaveSettings(draft)
                            onTestAlerts()
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("test_alert_button")
                    ) {
                        Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.settings_test_btn))
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        onSaveSettings(draft)
                        onSendAdminReport()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("send_admin_report_button")
                ) {
                    Text(stringResource(R.string.settings_admin_report_btn))
                }
            }
        }

        item(key = "background_and_updates") {
            HachihiCard {
                Text(stringResource(R.string.settings_bg_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_periodic_monitor), style = MaterialTheme.typography.bodySmall)
                        if (draft.periodicMonitorEnabled && draft.periodicAnchorGatewayIp.isNotBlank()) {
                            Text(
                                stringResource(
                                    R.string.settings_periodic_anchor_fmt,
                                    draft.periodicAnchorSsid.ifBlank { "Wi-Fi" },
                                    draft.periodicAnchorGatewayIp
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = HachihiColors.Accent
                            )
                        }
                    }
                    Switch(checked = draft.periodicMonitorEnabled, onCheckedChange = {
                        draft = draft.copy(periodicMonitorEnabled = it)
                        onSaveSettings(draft)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_oui_auto), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = draft.ouiAutoUpdateEnabled, onCheckedChange = {
                        draft = draft.copy(ouiAutoUpdateEnabled = it)
                        onSaveSettings(draft)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_app_auto), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = draft.appAutoUpdateEnabled, onCheckedChange = {
                        draft = draft.copy(appAutoUpdateEnabled = it)
                        onSaveSettings(draft)
                    })
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.settings_oui_count, state.ouiCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = HachihiColors.TextMuted
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onTriggerOuiUpdate,
                        enabled = !state.isUpdatingOui,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("update_oui_button")
                    ) {
                        if (state.isUpdatingOui) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.oui_updating), maxLines = 1)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_update_oui_btn), maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onCheckAppUpdate,
                        enabled = !state.isCheckingAppUpdate,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("check_app_update_button")
                    ) {
                        if (state.isCheckingAppUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.app_checking_update), maxLines = 1)
                        } else {
                            Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_check_app_btn), maxLines = 1)
                        }
                    }
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun AboutScreen(
    onOpenUrl: (String) -> Unit
) {
    val features = listOf(
        R.string.about_feat_lan_title to R.string.about_feat_lan_desc,
        R.string.about_feat_topo_title to R.string.about_feat_topo_desc,
        R.string.about_feat_cam_title to R.string.about_feat_cam_desc,
        R.string.about_feat_sec_title to R.string.about_feat_sec_desc,
        R.string.about_feat_assets_title to R.string.about_feat_assets_desc,
        R.string.about_feat_cmp_title to R.string.about_feat_cmp_desc,
        R.string.about_feat_wan_title to R.string.about_feat_wan_desc,
        R.string.about_feat_mon_title to R.string.about_feat_mon_desc,
        R.string.about_feat_wifi_title to R.string.about_feat_wifi_desc,
        R.string.about_feat_speed_title to R.string.about_feat_speed_desc
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "about_hero") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Image(
                    painter = painterResource(id = R.drawable.hero_network_banner),
                    contentDescription = stringResource(R.string.app_brand_title),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.app_brand_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("ENTERPRISE", HachihiColors.Accent)
                    StatusPill("v${AppInfo.VERSION}", HachihiColors.Success)
                    StatusPill("Android", HachihiColors.Purple)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.about_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = HachihiColors.TextSub
                )
                Spacer(Modifier.height(10.dp))

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 420.dp
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onOpenUrl(AppInfo.WEBSITE_URL) },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("about_website_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                            ) {
                                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.about_website))
                            }
                            OutlinedButton(
                                onClick = { onOpenUrl(AppInfo.SUPPORT_URL) },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("about_support_button")
                            ) {
                                Icon(Icons.Filled.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.about_support))
                            }
                            Button(
                                onClick = { onOpenUrl(AppInfo.FEEDBACK_URL) },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("about_feedback_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Success, contentColor = HachihiColors.Deep)
                            ) {
                                Icon(Icons.Filled.Feedback, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.about_feedback))
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { onOpenUrl(AppInfo.WEBSITE_URL) },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("about_website_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                                ) {
                                    Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.about_website))
                                }
                                OutlinedButton(
                                    onClick = { onOpenUrl(AppInfo.SUPPORT_URL) },
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("about_support_button")
                                ) {
                                    Icon(Icons.Filled.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.about_support))
                                }
                            }
                            Button(
                                onClick = { onOpenUrl(AppInfo.FEEDBACK_URL) },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("about_feedback_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Success, contentColor = HachihiColors.Deep)
                            ) {
                                Icon(Icons.Filled.Feedback, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.about_feedback))
                            }
                        }
                    }
                }
            }
        }

        items(features, key = { it.first }) { (titleRes, descRes) ->
            HachihiCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = HachihiColors.Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(descRes), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                    }
                }
            }
        }

        item(key = "about_footer") {
            HachihiCard {
                Text(
                    stringResource(R.string.about_contacts_fmt, AppInfo.HOTLINE, AppInfo.SUPPORT_PHONE),
                    style = MaterialTheme.typography.bodySmall,
                    color = HachihiColors.TextSub
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.about_copyright_fmt, AppInfo.COPYRIGHT),
                    style = MaterialTheme.typography.labelSmall,
                    color = HachihiColors.TextMuted
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
