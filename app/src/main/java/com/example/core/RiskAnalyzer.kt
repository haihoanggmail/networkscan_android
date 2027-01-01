package com.example.core

import android.content.Context
import com.example.R
import com.example.model.DeviceInfo
import com.example.model.RiskItem
import com.example.model.RiskSeverity

data class RiskStrings(
    val telnetTitle: String = "Open Telnet port 23 transmits unencrypted plaintext",
    val telnetRec: String = "Disable Telnet immediately and use SSH (Port 22)",
    val smbTitle: String = "Open SMB file sharing port 445 (EternalBlue / ransomware risk)",
    val smbRec: String = "Block port 445 at Router/Firewall and enforce SMBv3",
    val rdpTitle: String = "Direct Remote Desktop RDP port 3389 exposed",
    val rdpRec: String = "Use strong 12+ char passwords, enable NLA, and restrict via VPN",
    val ftpTitle: String = "Open FTP port 21 exposes unencrypted credentials",
    val ftpRec: String = "Switch to SFTP (SSH Port 22) or TLS-enabled FTPS",
    val vncTitle: String = "Open VNC remote control port 5900",
    val vncRec: String = "Restrict source IPs or tunnel through SSH / VPN",
    val dbTitleFmt: String = "Database port (%1\$s) exposed on LAN",
    val dbRec: String = "Bind to localhost or restrict Firewall to admin IPs only",
    val httpTitle: String = "HTTP admin interface lacks SSL/TLS certificate",
    val httpRec: String = "Enable HTTPS and install an SSL/TLS certificate"
) {
    companion object {
        fun fromContext(context: Context): RiskStrings = RiskStrings(
            telnetTitle = context.getString(R.string.risk_telnet_title),
            telnetRec = context.getString(R.string.risk_telnet_rec),
            smbTitle = context.getString(R.string.risk_smb_title),
            smbRec = context.getString(R.string.risk_smb_rec),
            rdpTitle = context.getString(R.string.risk_rdp_title),
            rdpRec = context.getString(R.string.risk_rdp_rec),
            ftpTitle = context.getString(R.string.risk_ftp_title),
            ftpRec = context.getString(R.string.risk_ftp_rec),
            vncTitle = context.getString(R.string.risk_vnc_title),
            vncRec = context.getString(R.string.risk_vnc_rec),
            dbTitleFmt = context.getString(R.string.risk_db_title),
            dbRec = context.getString(R.string.risk_db_rec),
            httpTitle = context.getString(R.string.risk_http_title),
            httpRec = context.getString(R.string.risk_http_rec)
        )
    }
}

object RiskAnalyzer {
    private val portRe = Regex("""\b(\d{1,5})\b""")

    fun analyze(devices: List<DeviceInfo>, strings: RiskStrings = RiskStrings()): List<RiskItem> {
        val list = mutableListOf<RiskItem>()
        for (d in devices) {
            val openPortsText = d.openPorts
            if (openPortsText.isBlank()) continue

            val ports = portRe.findAll(openPortsText).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet()
            if (ports.isEmpty()) continue
            val hostLabel = if (d.hostname.isNotBlank() && !d.hostname.equals("N/A", true) && !d.hostname.equals("Unknown", true)) {
                "${d.ipAddress} (${d.hostname})"
            } else {
                d.ipAddress
            }

            if (23 in ports) {
                list += RiskItem(
                    severity = RiskSeverity.Critical,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = "23 (Telnet)",
                    title = strings.telnetTitle,
                    recommendation = strings.telnetRec,
                    penalty = 30
                )
            }
            if (445 in ports) {
                list += RiskItem(
                    severity = RiskSeverity.Warning,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = "445 (SMB)",
                    title = strings.smbTitle,
                    recommendation = strings.smbRec,
                    penalty = 20
                )
            }
            if (3389 in ports) {
                list += RiskItem(
                    severity = RiskSeverity.Warning,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = "3389 (RDP)",
                    title = strings.rdpTitle,
                    recommendation = strings.rdpRec,
                    penalty = 18
                )
            }
            if (21 in ports) {
                list += RiskItem(
                    severity = RiskSeverity.Warning,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = "21 (FTP)",
                    title = strings.ftpTitle,
                    recommendation = strings.ftpRec,
                    penalty = 12
                )
            }
            if (5900 in ports) {
                list += RiskItem(
                    severity = RiskSeverity.Warning,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = "5900 (VNC)",
                    title = strings.vncTitle,
                    recommendation = strings.vncRec,
                    penalty = 12
                )
            }
            if (3306 in ports || 1433 in ports) {
                val p = if (3306 in ports) "3306 (MySQL)" else "1433 (MSSQL)"
                list += RiskItem(
                    severity = RiskSeverity.Warning,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = p,
                    title = String.format(strings.dbTitleFmt, p),
                    recommendation = strings.dbRec,
                    penalty = 12
                )
            }
            if ((80 in ports || 8080 in ports) && 443 !in ports && 8443 !in ports) {
                val pLabel = if (80 in ports) "80 (HTTP)" else "8080 (HTTP)"
                list += RiskItem(
                    severity = RiskSeverity.Low,
                    ip = d.ipAddress,
                    host = hostLabel,
                    port = pLabel,
                    title = strings.httpTitle,
                    recommendation = strings.httpRec,
                    penalty = 5
                )
            }
        }
        return list.sortedBy { it.severity.order }
    }

    fun score(items: List<RiskItem>): Int {
        var s = 100
        for (it in items) s -= it.penalty
        return s.coerceIn(0, 100)
    }

    fun criticalCount(items: List<RiskItem>): Int = items.count { it.severity == RiskSeverity.Critical }
    fun warningCount(items: List<RiskItem>): Int = items.count { it.severity == RiskSeverity.Warning }
}
