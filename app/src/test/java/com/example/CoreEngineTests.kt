package com.example

import com.example.core.ChannelAdvisor
import com.example.core.DeviceBaseline
import com.example.core.NetworkUtils
import com.example.core.RiskAnalyzer
import com.example.core.SignalQualityTier
import com.example.core.SpeedMath
import com.example.engine.ReportExporter
import com.example.engine.SnapshotComparer
import com.example.model.ChangeKind
import com.example.model.DeviceInfo
import com.example.model.RiskSeverity
import com.example.model.RogueKind
import com.example.model.SavedWifiNote
import com.example.model.ScanSnapshot
import com.example.model.WifiApInfo
import com.example.model.WifiSnapshot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreEngineTests {

    @Test
    fun parseIpRange_handlesCidrDashPrefixAndSingleIp() {
        val cidr = NetworkUtils.parseIpRange("192.168.10.0/24")
        assertTrue(cidr.isValid)
        assertEquals(254, cidr.ips.size)
        assertEquals("192.168.10.1", cidr.ips.first())
        assertEquals("192.168.10.254", cidr.ips.last())

        val dash = NetworkUtils.parseIpRange("192.168.1.10-20")
        assertTrue(dash.isValid)
        assertEquals(11, dash.ips.size)
        assertEquals("192.168.1.10", dash.ips.first())
        assertEquals("192.168.1.20", dash.ips.last())

        val dotPrefix = NetworkUtils.parseIpRange("10.0.5.")
        assertTrue(dotPrefix.isValid)
        assertEquals(254, dotPrefix.ips.size)
        assertEquals("10.0.5.0/24", dotPrefix.displayRange)

        val single = NetworkUtils.parseIpRange("172.16.0.5")
        assertTrue(single.isValid)
        assertEquals(listOf("172.16.0.5"), single.ips)

        val invalid = NetworkUtils.parseIpRange("192.168.1.0/8")
        assertFalse(invalid.isValid)

        val large = NetworkUtils.parseIpRange("192.168.0.0/21")
        assertTrue(large.isValid)
        assertTrue(large.isLarge)
    }

    @Test
    fun isPrivateLanIp_enforcesRfc1918Only() {
        assertTrue(NetworkUtils.isPrivateLanIp("10.0.0.1"))
        assertTrue(NetworkUtils.isPrivateLanIp("172.16.0.1"))
        assertTrue(NetworkUtils.isPrivateLanIp("172.31.255.254"))
        assertTrue(NetworkUtils.isPrivateLanIp("192.168.1.1"))

        assertFalse(NetworkUtils.isPrivateLanIp("172.15.0.1"))
        assertFalse(NetworkUtils.isPrivateLanIp("172.32.0.1"))
        assertFalse(NetworkUtils.isPrivateLanIp("100.64.0.1")) // CGNAT
        assertFalse(NetworkUtils.isPrivateLanIp("169.254.1.1")) // Link-local
        assertFalse(NetworkUtils.isPrivateLanIp("8.8.8.8")) // Public
        assertFalse(NetworkUtils.isPrivateLanIp("127.0.0.1")) // Loopback

        assertTrue(NetworkUtils.isPrivateLanRange(listOf("192.168.1.1", "192.168.1.254")))
        assertFalse(NetworkUtils.isPrivateLanRange(listOf("8.8.8.1", "8.8.8.254")))
        assertFalse(NetworkUtils.isPrivateLanRange(emptyList()))
    }

    @Test
    fun calculateSubnetInfo_computesNetworkMaskWildcardBroadcastAndUsableHosts() {
        val slash23 = NetworkUtils.calculateSubnetInfo("192.168.11.42/23")
        assertEquals("192.168.10.0/23", slash23?.cidr)
        assertEquals("192.168.10.0", slash23?.networkAddress)
        assertEquals("192.168.11.255", slash23?.broadcastAddress)
        assertEquals("255.255.254.0", slash23?.netmask)
        assertEquals("0.0.1.255", slash23?.wildcardMask)
        assertEquals("192.168.10.1", slash23?.firstUsableIp)
        assertEquals("192.168.11.254", slash23?.lastUsableIp)
        assertEquals(510L, slash23?.usableHostCount)
        assertTrue(slash23?.isPrivateRfc1918 == true)

        val dotPrefix = NetworkUtils.calculateSubnetInfo("10.20.30.")
        assertEquals("10.20.30.0/24", dotPrefix?.cidr)
        assertEquals(254L, dotPrefix?.usableHostCount)

        val publicHost = NetworkUtils.calculateSubnetInfo("1.1.1.1/32")
        assertEquals(1L, publicHost?.usableHostCount)
        assertFalse(publicHost?.isPrivateRfc1918 == true)

        assertEquals(null, NetworkUtils.calculateSubnetInfo("not-an-ip/24"))
        assertEquals(null, NetworkUtils.calculateSubnetInfo("192.168.1.0/99"))
    }

    @Test
    fun isRandomMac_identifiesLocallyAdministeredUnicast() {
        assertTrue(NetworkUtils.isRandomMac("DA:A1:19:4E:12:01"))
        assertTrue(NetworkUtils.isRandomMac("02-11-22-33-44-55"))
        assertFalse(NetworkUtils.isRandomMac("D8:5D:4C:11:22:33"))
        assertFalse(NetworkUtils.isRandomMac("03:11:22:33:44:55"))
    }

    @Test
    fun reportExporter_sanitizesCsvFormulasEscapesHtmlAndPrependsBom() {
        assertEquals("\"'=cmd|' /C calc'!A0\"", ReportExporter.q("=cmd|' /C calc'!A0"))
        assertEquals("\"'+1+1\"", ReportExporter.q("+1+1"))
        assertEquals("\"'@SUM(1,2)\"", ReportExporter.q("@SUM(1,2)"))
        assertEquals("\"'-cmd\"", ReportExporter.q("-cmd"))
        assertEquals("\"'\tcmd\"", ReportExporter.q("\tcmd"))
        assertEquals("\"'\rcmd\"", ReportExporter.q("\rcmd"))
        assertEquals("\"-42.5\"", ReportExporter.q("-42.5"))
        assertEquals("\"he said \"\"hi\"\"\"", ReportExporter.q("he said \"hi\""))

        assertEquals(
            "&lt;script&gt;alert(&#39;x&#39; &amp; &quot;y&quot;)&lt;/script&gt;",
            ReportExporter.escapeHtml("<script>alert('x' & \"y\")</script>")
        )

        val xssDevice = DeviceInfo(
            stt = 1,
            ipAddress = "192.168.1.10",
            hostname = "<script>xss()</script>",
            brand = "A&B\"Co",
            openPorts = "80"
        )
        val surveyHtml = ReportExporter.surveyHtml(
            devices = listOf(xssDevice),
            wifi = WifiSnapshot(),
            speeds = emptyList()
        )
        assertFalse(surveyHtml.contains("<script>xss()"))
        assertTrue(surveyHtml.contains("A&amp;B&quot;Co"))

        val cmp = SnapshotComparer.compare(
            ScanSnapshot("1", 1L, "192.168.1.0/24", "Fast", 1, true, devices = listOf(xssDevice)),
            ScanSnapshot("2", 2L, "192.168.1.0/24", "Fast", 1, true, devices = listOf(xssDevice.copy(openPorts = "80, 443")))
        )
        val cmpHtml = ReportExporter.comparisonHtml(cmp)
        assertFalse(cmpHtml.contains("<script>xss()"))
        assertTrue(cmpHtml.contains("&lt;script&gt;xss()&lt;/script&gt;"))

        val bytes = ReportExporter.devicesCsvBytesWithBom(
            listOf(DeviceInfo(stt = 1, ipAddress = "192.168.1.10", hostname = "nas"))
        )
        assertArrayEquals(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()),
            bytes.copyOfRange(0, 3)
        )
        val csvText = String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        assertTrue(csvText.startsWith("STT,TrangThai,IP,MAC,Hang,LoaiThietBi,HDH,CongMo,WebTitle,Hostname,PingMs,GhiChu"))
    }

    @Test
    fun speedMath_trimmedMeanMedianJitterAndGrades() {
        val samples = listOf(
            0.10 to 1_000_000L,
            0.25 to 1_200_000L,
            0.40 to 1_250_000L,
            0.60 to 1_250_000L,
            0.80 to 1_250_000L,
            1.00 to 1_300_000L
        )
        val mbps = SpeedMath.trimmedSliceMean(samples, 0.0, 1.0)
        assertTrue("Expected positive Mbps, got $mbps", mbps > 20.0)

        val (median, jitter) = SpeedMath.medianAndJitter(listOf(10.0, 20.0, 12.0, 14.0))
        assertEquals(13.0, median, 0.001)
        assertTrue(jitter > 0.0)

        assertEquals("A+", SpeedMath.bufferbloatGrade(3.5))
        assertEquals("A", SpeedMath.bufferbloatGrade(18.0))
        assertEquals("B", SpeedMath.bufferbloatGrade(45.0))
        assertEquals("C", SpeedMath.bufferbloatGrade(120.0))
        assertEquals("D", SpeedMath.bufferbloatGrade(300.0))
        assertEquals("F", SpeedMath.bufferbloatGrade(500.0))
    }

    @Test
    fun riskAnalyzer_scoresCriticalAndWarningPorts() {
        val devices = listOf(
            DeviceInfo(ipAddress = "192.168.1.10", hostname = "nas-server", openPorts = "23, 445, 80"),
            DeviceInfo(ipAddress = "192.168.1.20", hostname = "workstation", openPorts = "22, 443")
        )
        val findings = RiskAnalyzer.analyze(devices)
        assertEquals(3, findings.size)
        assertEquals(RiskSeverity.Critical, findings.first().severity)
        assertEquals(45, RiskAnalyzer.score(findings))
        assertEquals(1, RiskAnalyzer.criticalCount(findings))
        assertEquals(1, RiskAnalyzer.warningCount(findings))
    }

    @Test
    fun snapshotComparer_matchesAcrossMacAndDetectsIpAndPortChanges() {
        val oldSnap = ScanSnapshot(
            id = "old",
            timestampMillis = 1_000L,
            subnet = "192.168.1.0/24",
            mode = "Fast",
            totalOnline = 3,
            devices = listOf(
                DeviceInfo(ipAddress = "192.168.1.1", macAddress = "AA:BB:CC:DD:EE:01", hostname = "router", openPorts = "80, 443"),
                DeviceInfo(ipAddress = "192.168.1.50", macAddress = "AA:BB:CC:DD:EE:02", hostname = "printer-hp", openPorts = "9100"),
                DeviceInfo(ipAddress = "192.168.1.99", macAddress = "AA:BB:CC:DD:EE:03", hostname = "old-laptop", openPorts = "22")
            )
        )
        val newSnap = ScanSnapshot(
            id = "new",
            timestampMillis = 2_000L,
            subnet = "192.168.1.0/24",
            mode = "Fast",
            totalOnline = 3,
            devices = listOf(
                DeviceInfo(ipAddress = "192.168.1.1", macAddress = "AA:BB:CC:DD:EE:01", hostname = "router", openPorts = "80, 443"),
                DeviceInfo(ipAddress = "192.168.1.51", macAddress = "AA:BB:CC:DD:EE:02", hostname = "printer-hp", openPorts = "9100, 631"),
                DeviceInfo(ipAddress = "192.168.1.77", macAddress = "AA:BB:CC:DD:EE:04", hostname = "new-cam", openPorts = "554")
            )
        )

        val result = SnapshotComparer.compare(oldSnap, newSnap)
        assertEquals(1, result.unchangedCount)
        assertEquals(1, result.changedCount)
        assertEquals(1, result.missingCount)
        assertEquals(1, result.newCount)

        val changed = result.items.first { it.kind == ChangeKind.Changed }
        assertTrue(changed.changes.any { it.field == "ip" })
        assertTrue(changed.changes.any { it.field == "ports" })
    }

    @Test
    fun deviceBaseline_detectsGatewayChangeAndRogueRandomMac() {
        val approved = listOf(
            DeviceInfo(ipAddress = "192.168.1.1", macAddress = "00:11:22:33:44:55", hostname = "gw"),
            DeviceInfo(ipAddress = "192.168.1.10", macAddress = "00:11:22:33:44:66", hostname = "pc1")
        )
        val baseline = DeviceBaseline.createFromDevices(
            devices = approved,
            networkKey = "gw_00:11:22:33:44:55",
            networkName = "Office",
            gatewayIp = "192.168.1.1",
            gatewayMac = "00:11:22:33:44:55"
        )

        val live = listOf(
            DeviceInfo(ipAddress = "192.168.1.1", macAddress = "00:11:22:33:44:99", hostname = "gw-spoof"),
            DeviceInfo(ipAddress = "192.168.1.10", macAddress = "00:11:22:33:44:66", hostname = "pc1"),
            DeviceInfo(ipAddress = "192.168.1.88", macAddress = "DA:A1:19:00:00:01", hostname = "phone")
        )

        val diff = DeviceBaseline.diff(baseline, live, "192.168.1.1", "00:11:22:33:44:99")
        assertTrue(diff.hasBaseline)
        assertTrue(diff.gatewayChanged)
        assertEquals(1, diff.randomMacCount)
        assertEquals(1, diff.unknownCount)
        assertTrue(diff.findings.any { it.kind == RogueKind.GatewayChanged })
        assertTrue(diff.findings.any { it.kind == RogueKind.UnknownRandomMac })
    }

    @Test
    fun wifiSignalHelpers_classifyStrengthStandardsCapabilitiesAndCsv() {
        assertEquals(100, ChannelAdvisor.rssiToQuality(-40))
        assertEquals(82, ChannelAdvisor.rssiToQuality(-59))
        assertEquals(SignalQualityTier.Strong, ChannelAdvisor.rssiToTier(-50, -75))
        assertEquals(SignalQualityTier.Good, ChannelAdvisor.rssiToTier(-62, -75))
        assertEquals(SignalQualityTier.Fair, ChannelAdvisor.rssiToTier(-71, -75))
        assertEquals(SignalQualityTier.Weak, ChannelAdvisor.rssiToTier(-80, -75))

        assertEquals("802.11ax (Wi-Fi 6)", ChannelAdvisor.wifiStandardLabel(6, "5", 5220))
        assertEquals("802.11ax (Wi-Fi 6E)", ChannelAdvisor.wifiStandardLabel(6, "6", 6115))
        assertEquals("802.11be (Wi-Fi 7)", ChannelAdvisor.wifiStandardLabel(8, "6", 6115))
        assertEquals("802.11ac (Wi-Fi 5)", ChannelAdvisor.wifiStandardLabel(5, "5", 5180))

        val (sec, enc) = ChannelAdvisor.parseCapabilities("[WPA2-PSK-CCMP][RSN-PSK+SAE-CCMP][ESS]")
        assertEquals("WPA2/WPA3", sec)
        assertEquals("AES (CCMP)", enc)

        val (openSec, openEnc) = ChannelAdvisor.parseCapabilities("[ESS]")
        assertEquals("Open", openSec)
        assertEquals("None", openEnc)

        val snap = WifiSnapshot(
            aps = listOf(
                WifiApInfo(
                    ssid = "aulacbay.com",
                    bssid = "02:10:41:3A:49:7E",
                    rssi = -59,
                    quality = 82,
                    frequencyMhz = 2432,
                    channel = 5,
                    band = "2.4",
                    security = "WPA2-Personal",
                    encryption = "AES (CCMP)",
                    standard = "802.11ax (Wi-Fi 6)",
                    vendor = "BRISTOL",
                    connected = true
                )
            )
        )
        val scanCsv = ReportExporter.wifiScanCsv(snap, -75)
        assertTrue(scanCsv.contains("aulacbay.com"))
        assertTrue(scanCsv.contains("802.11ax (Wi-Fi 6)"))
        assertTrue(scanCsv.contains("Good"))

        val saved = listOf(
            SavedWifiNote(ssid = "Office_5G", security = "WPA3-Personal", password = "MySecretPassword", encryption = "AES (CCMP)"),
            SavedWifiNote(ssid = "Guest_Open", security = "Open", password = "", encryption = "None")
        )
        val maskedCsv = ReportExporter.savedWifiCsv(saved, includePasswords = false, connectedSsid = "Office_5G")
        assertFalse(maskedCsv.contains("MySecretPassword"))
        assertTrue(maskedCsv.contains("Connected"))

        val revealedCsv = ReportExporter.savedWifiCsv(saved, includePasswords = true, connectedSsid = "Office_5G")
        assertTrue(revealedCsv.contains("MySecretPassword"))
    }
}
