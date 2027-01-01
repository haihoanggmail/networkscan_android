package com.example.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.R
import com.example.core.AppInfo
import com.example.core.ChannelAdvisor
import com.example.core.RiskAnalyzer
import com.example.core.RiskStrings
import com.example.core.SecretVault
import com.example.core.SignalQualityTier
import com.example.model.AssetInfo
import com.example.model.DeviceInfo
import com.example.model.RiskSeverity
import com.example.model.SavedWifiNote
import com.example.model.SnapshotComparison
import com.example.model.SpeedResult
import com.example.model.WanPortResult
import com.example.model.WifiSnapshot
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportStrings(
    val unknownMac: String = "N/A",
    val noOpenPorts: String = "None",
    val surveyTitle: String = "HACHIHI Network Survey",
    val surveyMetaFmt: String = "Time: %1\$s · LAN Devices: %2\$d · Security Score: %3\$d/100",
    val wifiLineFmt: String = "Wi-Fi: %1\$s (%2\$d dBm, Ch %3\$d / %4\$s GHz)",
    val speedLineFmt: String = "Latest Speed Test: Down %1\$s Mbps · Up %2\$s Mbps · Ping %3\$d ms · Grade %4\$s",
    val sectionDevicesFmt: String = "Network Devices (%1\$d)",
    val sectionRisksFmt: String = "Security Risks (%1\$d)",
    val colIp: String = "IP",
    val colMac: String = "MAC",
    val colBrand: String = "Brand",
    val colType: String = "Type",
    val colPorts: String = "Open Ports",
    val colSeverity: String = "Severity",
    val colDevice: String = "Device",
    val colPort: String = "Port",
    val colRecommendation: String = "Recommendation",
    val compareTitle: String = "Scan Comparison Report",
    val compareSummaryFmt: String = "New: %1\$d · Missing: %2\$d · IP Changed: %3\$d · Changed: %4\$d · Unchanged: %5\$d",
    val colCategory: String = "Category",
    val colHostname: String = "Hostname",
    val colBasis: String = "Match Basis",
    val colDetails: String = "Details",
    val shareTitleFmt: String = "Share report %1\$s"
) {
    companion object {
        fun fromContext(context: Context): ExportStrings = ExportStrings(
            unknownMac = context.getString(R.string.mac_not_available_short),
            noOpenPorts = context.getString(R.string.label_no_open_ports),
            surveyTitle = context.getString(R.string.export_survey_title),
            surveyMetaFmt = context.getString(R.string.export_survey_meta),
            wifiLineFmt = context.getString(R.string.export_wifi_line),
            speedLineFmt = context.getString(R.string.export_speed_line),
            sectionDevicesFmt = context.getString(R.string.export_section_devices),
            sectionRisksFmt = context.getString(R.string.export_section_risks),
            colIp = context.getString(R.string.field_ip),
            colMac = context.getString(R.string.field_mac),
            colBrand = context.getString(R.string.field_brand),
            colType = context.getString(R.string.field_type),
            colPorts = context.getString(R.string.field_ports),
            colSeverity = context.getString(R.string.field_severity),
            colDevice = context.getString(R.string.field_device),
            colPort = context.getString(R.string.field_port),
            colRecommendation = context.getString(R.string.field_recommendation),
            compareTitle = context.getString(R.string.export_compare_title),
            compareSummaryFmt = context.getString(R.string.export_compare_summary),
            colCategory = context.getString(R.string.field_category),
            colHostname = context.getString(R.string.field_hostname),
            colBasis = context.getString(R.string.field_match_basis),
            colDetails = context.getString(R.string.field_details),
            shareTitleFmt = context.getString(R.string.export_share_title)
        )
    }
}

object ReportExporter {
    private val stampFmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val humanFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    fun q(s: String?): String {
        var v = s.orEmpty()
        if (v.isNotEmpty()) {
            val c = v[0]
            val risky = c == '=' || c == '+' || c == '@' || c == '\t' || c == '\r' ||
                (c == '-' && v.toDoubleOrNull() == null)
            if (risky) v = "'$v"
        }
        return "\"${v.replace("\"", "\"\"")}\""
    }

    fun escapeHtml(s: String?): String = (s ?: "")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    fun devicesCsv(devices: List<DeviceInfo>, strings: ExportStrings = ExportStrings()): String {
        val sb = StringBuilder()
        sb.appendLine("STT,TrangThai,IP,MAC,Hang,LoaiThietBi,HDH,CongMo,WebTitle,Hostname,PingMs,GhiChu")
        for (d in devices) {
            sb.appendLine(listOf(
                q(d.stt.toString()),
                q(d.status),
                q(d.ipAddress),
                q(d.macAddress.ifBlank { strings.unknownMac }),
                q(d.brand.ifBlank { "-" }),
                q(d.deviceType),
                q(d.operatingSystem),
                q(d.openPorts.ifBlank { strings.noOpenPorts }),
                q(d.webTitle),
                q(d.hostname),
                q(d.pingMs),
                q(d.note)
            ).joinToString(","))
        }
        return sb.toString()
    }

    fun devicesCsvBytesWithBom(devices: List<DeviceInfo>, strings: ExportStrings = ExportStrings()): ByteArray {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        return bom + devicesCsv(devices, strings).toByteArray(Charsets.UTF_8)
    }

    fun assetsCsv(devices: List<DeviceInfo>, assets: Map<String, AssetInfo>): String {
        val sb = StringBuilder()
        sb.appendLine("IP,MAC,ThietBi,Hang,NguoiDung,PhongBan,ViTri,MaTaiSan,BaoHanh,GhiChu")
        for (d in devices) {
            val key = d.macAddress.takeIf { it.length == 17 } ?: d.ipAddress
            val a = assets[key] ?: AssetInfo(key = key)
            sb.appendLine(listOf(
                q(d.ipAddress), q(d.macAddress), q(d.hostname), q(d.brand),
                q(a.owner), q(a.department), q(a.location), q(a.assetCode),
                q(a.warrantyUntil), q(a.notes)
            ).joinToString(","))
        }
        return sb.toString()
    }

    fun wanCsv(target: String, ports: List<WanPortResult>): String {
        val sb = StringBuilder()
        sb.appendLine("Target,Port,Service,Open,LatencyMs,Status,Banner")
        for (p in ports) {
            sb.appendLine(listOf(
                q(target), q(p.port.toString()), q(p.serviceName),
                q(if (p.isOpen) "OPEN" else "CLOSED"), q(p.latencyMs.toString()),
                q(p.statusText), q(p.banner)
            ).joinToString(","))
        }
        return sb.toString()
    }

    fun speedCsv(list: List<SpeedResult>): String {
        val sb = StringBuilder()
        sb.appendLine("Time,SSID,RSSI,DownMbps,UpMbps,PingMs,JitterMs,BufferbloatMs,Grade,Server")
        for (s in list) {
            sb.appendLine(listOf(
                q(humanFmt.format(Date(s.timeMillis))), q(s.ssid), q(s.rssi.toString()),
                q(String.format(Locale.US, "%.2f", s.downMbps)),
                q(String.format(Locale.US, "%.2f", s.upMbps)),
                q(String.format(Locale.US, "%.1f", s.pingMs)),
                q(String.format(Locale.US, "%.1f", s.jitterMs)),
                q(String.format(Locale.US, "%.1f", s.bloatMs)),
                q(s.grade), q(s.server)
            ).joinToString(","))
        }
        return sb.toString()
    }

    fun wifiScanCsv(snapshot: WifiSnapshot, weakThresholdDbm: Int = -75): String {
        val sb = StringBuilder()
        sb.appendLine("SSID,BSSID,Hang,TinHieuDbm,ChatLuongPct,MucSong,Kenh,TanSoMhz,BangTanGhz,DoRongKenhMhz,ChuanWifi,BaoMat,MaHoa,DangKetNoi")
        for (ap in snapshot.aps) {
            val tier = when (ChannelAdvisor.rssiToTier(ap.rssi, weakThresholdDbm)) {
                SignalQualityTier.Strong -> "Strong"
                SignalQualityTier.Good -> "Good"
                SignalQualityTier.Fair -> "Fair"
                SignalQualityTier.Weak -> "Weak"
            }
            sb.appendLine(listOf(
                q(ap.ssid),
                q(ap.bssid),
                q(ap.vendor.ifBlank { "-" }),
                q(ap.rssi.toString()),
                q("${ap.quality}%"),
                q(tier),
                q(ap.channel.toString()),
                q(ap.frequencyMhz.toString()),
                q(ap.band),
                q(ap.channelWidthMhz.toString()),
                q(ap.standard),
                q(ap.security),
                q(ap.encryption.ifBlank { "-" }),
                q(if (ap.connected) "Yes" else "No")
            ).joinToString(","))
        }
        return sb.toString()
    }

    fun savedWifiCsv(
        profiles: List<SavedWifiNote>,
        includePasswords: Boolean,
        connectedSsid: String = ""
    ): String {
        val sb = StringBuilder()
        sb.appendLine("STT,SSID,MatKhau,BaoMat,MaHoa,CheDoKetNoi,SSIDAn,PhamVi,DangKetNoi,GhiChu")
        profiles.forEachIndexed { idx, p ->
            val pwdOut = when {
                p.security.equals("Open", ignoreCase = true) -> "(Open)"
                p.password.isBlank() -> "(Not stored)"
                includePasswords -> p.password
                else -> SecretVault.maskToken(p.password)
            }
            val isConnected = connectedSsid.isNotBlank() && p.ssid.equals(connectedSsid, ignoreCase = true)
            sb.appendLine(listOf(
                q((idx + 1).toString()),
                q(p.ssid),
                q(pwdOut),
                q(p.security),
                q(p.encryption),
                q(p.connectMode),
                q(if (p.isHidden) "Yes" else "No"),
                q(p.scope),
                q(if (isConnected) "Connected" else ""),
                q(p.note)
            ).joinToString(","))
        }
        return sb.toString()
    }

    fun surveyHtml(
        devices: List<DeviceInfo>,
        wifi: WifiSnapshot,
        speeds: List<SpeedResult>,
        strings: ExportStrings = ExportStrings(),
        riskStrings: RiskStrings = RiskStrings()
    ): String {
        val risks = RiskAnalyzer.analyze(devices, riskStrings)
        val score = RiskAnalyzer.score(risks)
        val last = speeds.lastOrNull()
        val sb = StringBuilder()
        sb.append("<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
        sb.append("<title>${escapeHtml(strings.surveyTitle)}</title><style>")
        sb.append("body{font-family:sans-serif;background:#0f172a;color:#f1f5f9;margin:0;padding:20px}")
        sb.append(".card{background:#1e293b;border:1px solid #334155;border-radius:10px;padding:16px;margin-bottom:16px}")
        sb.append("table{width:100%;border-collapse:collapse;font-size:13px}th,td{padding:8px;border-bottom:1px solid #334155;text-align:left}")
        sb.append("th{color:#38bdf8}</style></head><body>")
        sb.append("<div class='card'><h1>${escapeHtml(strings.surveyTitle)} (${escapeHtml(AppInfo.FULL_LABEL)})</h1>")
        sb.append("<p>${escapeHtml(String.format(strings.surveyMetaFmt, humanFmt.format(Date()), devices.size, score))}</p>")
        if (wifi.connected) {
            sb.append("<p>${escapeHtml(String.format(strings.wifiLineFmt, wifi.ssid, wifi.rssi, wifi.channel, wifi.band))}</p>")
        }
        if (last != null) {
            sb.append("<p>${escapeHtml(String.format(strings.speedLineFmt, String.format(Locale.US, "%.1f", last.downMbps), String.format(Locale.US, "%.1f", last.upMbps), last.pingMs.toInt(), last.grade))}</p>")
        }
        sb.append("</div><div class='card'><h2>${escapeHtml(String.format(strings.sectionDevicesFmt, devices.size))}</h2>")
        sb.append("<table><tr><th>${escapeHtml(strings.colIp)}</th><th>${escapeHtml(strings.colMac)}</th><th>${escapeHtml(strings.colBrand)}</th><th>${escapeHtml(strings.colType)}</th><th>${escapeHtml(strings.colPorts)}</th></tr>")
        for (d in devices) {
            sb.append("<tr><td>${escapeHtml(d.ipAddress)}</td><td>${escapeHtml(d.macAddress.ifBlank { strings.unknownMac })}</td><td>${escapeHtml(d.brand)}</td><td>${escapeHtml(d.deviceType)}</td><td>${escapeHtml(d.openPorts.ifBlank { strings.noOpenPorts })}</td></tr>")
        }
        sb.append("</table></div><div class='card'><h2>${escapeHtml(String.format(strings.sectionRisksFmt, risks.size))}</h2>")
        sb.append("<table><tr><th>${escapeHtml(strings.colSeverity)}</th><th>${escapeHtml(strings.colDevice)}</th><th>${escapeHtml(strings.colPort)}</th><th>${escapeHtml(strings.colRecommendation)}</th></tr>")
        for (r in risks) {
            val badge = when (r.severity) {
                RiskSeverity.Critical -> "CRITICAL"
                RiskSeverity.Warning -> "WARNING"
                RiskSeverity.Low -> "LOW"
                RiskSeverity.Safe -> "SAFE"
            }
            sb.append("<tr><td>$badge</td><td>${escapeHtml(r.host)}</td><td>${escapeHtml(r.port)}</td><td>${escapeHtml(r.recommendation)}</td></tr>")
        }
        sb.append("</table></div></body></html>")
        return sb.toString()
    }

    fun comparisonHtml(
        cmp: SnapshotComparison,
        strings: ExportStrings = ExportStrings()
    ): String {
        val sb = StringBuilder()
        sb.append("<!doctype html><html><head><meta charset='utf-8'><title>${escapeHtml(strings.compareTitle)}</title><style>")
        sb.append("body{font-family:sans-serif;background:#0f172a;color:#f1f5f9;padding:20px}table{width:100%;border-collapse:collapse}th,td{padding:8px;border-bottom:1px solid #334155;text-align:left}th{color:#38bdf8}</style></head><body>")
        sb.append("<h1>${escapeHtml(strings.compareTitle)}</h1><p>${escapeHtml(cmp.conclusion)}</p>")
        sb.append("<p>${escapeHtml(String.format(strings.compareSummaryFmt, cmp.newCount, cmp.missingCount, cmp.ipChangedCount, cmp.changedCount, cmp.unchangedCount))}</p>")
        sb.append("<table><tr><th>${escapeHtml(strings.colCategory)}</th><th>${escapeHtml(strings.colIp)}</th><th>${escapeHtml(strings.colHostname)}</th><th>${escapeHtml(strings.colMac)}</th><th>${escapeHtml(strings.colBasis)}</th><th>${escapeHtml(strings.colDetails)}</th></tr>")
        for (it in cmp.items) {
            val d = it.any ?: continue
            val det = if (it.changes.isNotEmpty()) {
                it.changes.joinToString("; ") { c -> "${c.label}: ${c.oldValue} -> ${c.newValue}" }
            } else {
                it.summary
            }
            sb.append(
                "<tr><td>${escapeHtml(it.kind.name)}</td>" +
                    "<td>${escapeHtml(d.ipAddress)}</td>" +
                    "<td>${escapeHtml(d.hostname)}</td>" +
                    "<td>${escapeHtml(d.macAddress)}</td>" +
                    "<td>${escapeHtml(it.matchBasis.ifBlank { "-" })}</td>" +
                    "<td>${escapeHtml(det)}</td></tr>"
            )
        }
        sb.append("</table></body></html>")
        return sb.toString()
    }

    fun shareTextFile(
        context: Context,
        prefix: String,
        extension: String,
        mimeType: String,
        content: String,
        withBom: Boolean = true,
        strings: ExportStrings = ExportStrings.fromContext(context)
    ) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "${prefix}_${stampFmt.format(Date())}.$extension")
        val bytes = if (withBom) {
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + content.toByteArray(Charsets.UTF_8)
        } else {
            content.toByteArray(Charsets.UTF_8)
        }
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, String.format(strings.shareTitleFmt, prefix)))
    }
}
