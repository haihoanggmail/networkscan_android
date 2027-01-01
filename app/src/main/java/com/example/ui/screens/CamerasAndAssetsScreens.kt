package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AssetInfo
import com.example.model.DeviceInfo
import com.example.ui.I18n
import com.example.ui.theme.HachihiColors
import com.example.ui.theme.MonoFont
import com.example.viewmodel.MainUiState

@Composable
fun CamerasScreen(
    state: MainUiState,
    onScanCameras: () -> Unit,
    onOpenWeb: (String) -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "cam_header") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Text(stringResource(R.string.cam_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.cam_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = HachihiColors.TextMuted
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onScanCameras,
                    enabled = !state.isScanningCameras,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("scan_cameras_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = HachihiColors.Primary)
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (state.isScanningCameras) R.string.cam_scanning else R.string.cam_scan_btn))
                }
                if (state.isScanningCameras) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = HachihiColors.Warning)
                }
            }
        }
        if (state.cameraDevices.isEmpty()) {
            item(key = "cam_empty") {
                HachihiCard {
                    Text(stringResource(R.string.cam_empty, state.scanRangeInput), color = HachihiColors.TextMuted)
                }
            }
        } else {
            items(state.cameraDevices, key = { it.ipAddress }) { cam ->
                val typeLabel = I18n.localizeDeviceType(context, cam.deviceType)
                val brandLabel = deviceBrandDisplay(cam.brand, cam.macAddress, context)
                HachihiCard(borderColor = HachihiColors.Warning.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = typeLabel, tint = HachihiColors.Warning)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cam.ipAddress, style = MaterialTheme.typography.titleMedium, fontFamily = MonoFont)
                            Text("$brandLabel · $typeLabel", style = MaterialTheme.typography.bodySmall, color = HachihiColors.Accent)
                        }
                        StatusPill(stringResource(R.string.status_online), HachihiColors.Success)
                    }
                    Spacer(Modifier.height(6.dp))
                    InfoRow(stringResource(R.string.inspect_mac), cam.macAddress.ifBlank { stringResource(R.string.mac_blocked_by_android) })
                    InfoRow(stringResource(R.string.inspect_os), cam.operatingSystem)
                    InfoRow(stringResource(R.string.inspect_ports), cam.openPorts.ifBlank { stringResource(R.string.label_no_open_ports) })
                    InfoRow("RTSP", cam.hostname)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onOpenWeb("http://${cam.ipAddress}") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.cam_open_web))
                    }
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun AssetsScreen(
    state: MainUiState,
    onSaveAsset: (DeviceInfo, AssetInfo) -> Unit,
    onExportAssetsCsv: () -> Unit
) {
    val context = LocalContext.current
    var editingDevice by remember { mutableStateOf<DeviceInfo?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "assets_header") {
            Spacer(Modifier.height(4.dp))
            HachihiCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.assets_title, state.lanDevices.size), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.assets_desc), style = MaterialTheme.typography.bodySmall, color = HachihiColors.TextMuted)
                    }
                    OutlinedButton(
                        onClick = onExportAssetsCsv,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("export_assets_csv_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.action_export_csv), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_export_csv))
                    }
                }
            }
        }

        if (state.lanDevices.isEmpty()) {
            item(key = "assets_empty") {
                HachihiCard {
                    Text(stringResource(R.string.assets_empty), color = HachihiColors.TextMuted)
                }
            }
        } else {
            items(state.lanDevices, key = { it.ipAddress }) { dev ->
                val key = dev.macAddress.takeIf { it.length == 17 } ?: dev.ipAddress
                val asset = state.assets[key] ?: AssetInfo(key = key)
                val brandLabel = deviceBrandDisplay(dev.brand, dev.macAddress, context)
                val typeLabel = I18n.localizeDeviceType(context, dev.deviceType)
                val macText = dev.macAddress.ifBlank { stringResource(R.string.mac_not_available_short) }
                HachihiCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${dev.ipAddress} · $brandLabel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("$typeLabel ($macText)", style = MaterialTheme.typography.labelSmall, fontFamily = MonoFont, color = HachihiColors.TextMuted)
                        }
                        OutlinedButton(
                            onClick = { editingDevice = dev },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("edit_asset_${dev.ipAddress}")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_edit))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    InfoRow(stringResource(R.string.assets_owner), asset.owner)
                    InfoRow(stringResource(R.string.assets_dept), asset.department)
                    InfoRow(stringResource(R.string.assets_location), asset.location)
                    InfoRow(stringResource(R.string.assets_code), asset.assetCode)
                    InfoRow(stringResource(R.string.assets_warranty), asset.warrantyUntil)
                    if (asset.notes.isNotBlank()) InfoRow(stringResource(R.string.assets_notes), asset.notes)
                }
            }
        }
        item(key = "bottom_spacer") { Spacer(Modifier.height(16.dp)) }
    }

    editingDevice?.let { dev ->
        val key = dev.macAddress.takeIf { it.length == 17 } ?: dev.ipAddress
        val cur = state.assets[key] ?: AssetInfo(key = key)
        var owner by remember(key) { mutableStateOf(cur.owner) }
        var dept by remember(key) { mutableStateOf(cur.department) }
        var loc by remember(key) { mutableStateOf(cur.location) }
        var code by remember(key) { mutableStateOf(cur.assetCode) }
        var warranty by remember(key) { mutableStateOf(cur.warrantyUntil) }
        var notes by remember(key) { mutableStateOf(cur.notes) }

        AlertDialog(
            onDismissRequest = { editingDevice = null },
            containerColor = HachihiColors.Panel,
            title = { Text(stringResource(R.string.assets_dialog_title, dev.ipAddress)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = owner, onValueChange = { owner = it }, label = { Text(stringResource(R.string.assets_owner)) }, singleLine = true)
                    OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text(stringResource(R.string.assets_dept)) }, singleLine = true)
                    OutlinedTextField(value = loc, onValueChange = { loc = it }, label = { Text(stringResource(R.string.assets_location)) }, singleLine = true)
                    OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text(stringResource(R.string.assets_code)) }, singleLine = true)
                    OutlinedTextField(value = warranty, onValueChange = { warranty = it }, label = { Text(stringResource(R.string.assets_warranty)) }, singleLine = true)
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(stringResource(R.string.assets_notes)) })
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveAsset(dev, AssetInfo(key, owner, dept, loc, code, warranty, notes))
                    editingDevice = null
                }) {
                    Text(stringResource(R.string.assets_save_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingDevice = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
