package com.example

import com.example.engine.ReportExporter
import com.example.engine.SnapshotComparer
import com.example.model.ChangeKind
import com.example.model.DeviceInfo
import com.example.model.ScanSnapshot
import com.example.model.WifiSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotComparerTests {

    private fun snap(id: String, time: Long, devices: List<DeviceInfo>) = ScanSnapshot(
        id = id,
        timestampMillis = time,
        subnet = "192.168.1.0/24",
        mode = "Fast",
        totalOnline = devices.size,
        devices = devices
    )

    @Test
    fun sameBrandWithoutMacDifferentHostnames_neverMatchesByBrand() {
        val oldSnap = snap("1", 1000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.10", macAddress = "", brand = "ASUS", hostname = "PC-A")
        ))
        val newSnap = snap("2", 2000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.20", macAddress = "", brand = "ASUS", hostname = "PC-B")
        ))
        val res = SnapshotComparer.compare(oldSnap, newSnap)
        assertEquals(1, res.newCount)
        assertEquals(1, res.missingCount)
        assertEquals(0, res.unchangedCount)
        assertEquals(0, res.changedCount)
    }

    @Test
    fun uniqueMacChangingOnlyIp_emitsIpChangedKindAndMatchBasis() {
        val oldSnap = snap("1", 1000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.10", macAddress = "D8:5D:4C:00:11:22", hostname = "laptop-1")
        ))
        val newSnap = snap("2", 2000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.55", macAddress = "D8:5D:4C:00:11:22", hostname = "laptop-1")
        ))
        val res = SnapshotComparer.compare(oldSnap, newSnap)
        assertEquals(1, res.ipChangedCount)
        assertEquals(0, res.changedCount)
        val item = res.items.first { it.kind == ChangeKind.IpChanged }
        assertEquals("MAC", item.matchBasis)
        assertTrue(item.summary.contains("192.168.1.10"))
        assertTrue(item.summary.contains("192.168.1.55"))
    }

    @Test
    fun differentMacsOnSameIp_neverMatched() {
        val oldSnap = snap("1", 1000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.50", macAddress = "AA:BB:CC:00:00:01", hostname = "")
        ))
        val newSnap = snap("2", 2000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.50", macAddress = "AA:BB:CC:00:00:02", hostname = "")
        ))
        val res = SnapshotComparer.compare(oldSnap, newSnap)
        assertEquals(1, res.newCount)
        assertEquals(1, res.missingCount)
        assertEquals(0, res.unchangedCount)
    }

    @Test
    fun duplicateHostnamesWithoutMac_doNotCollideAcrossDifferentIps() {
        val oldSnap = snap("1", 1000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.10", macAddress = "", hostname = "android"),
            DeviceInfo(ipAddress = "192.168.1.11", macAddress = "", hostname = "android")
        ))
        val newSnap = snap("2", 2000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.12", macAddress = "", hostname = "android")
        ))
        val res = SnapshotComparer.compare(oldSnap, newSnap)
        assertEquals(0, res.ipChangedCount)
        assertEquals(0, res.unchangedCount)
        assertTrue(res.unmatchedCount >= 2)
    }

    @Test
    fun missingWordingUsesNoLongerDetectedAndHtmlReportsEscapeXss() {
        val oldSnap = snap("1", 1000L, listOf(
            DeviceInfo(ipAddress = "192.168.1.33", macAddress = "11:22:33:44:55:66", hostname = "<script>alert(1)</script>", brand = "<b>XSS</b>")
        ))
        val newSnap = snap("2", 2000L, emptyList())
        val res = SnapshotComparer.compare(oldSnap, newSnap)
        val missing = res.items.first { it.kind == ChangeKind.Missing }
        assertTrue(missing.summary.contains("No longer detected"))

        val cmpHtml = ReportExporter.comparisonHtml(res)
        assertFalse(cmpHtml.contains("<script>alert(1)</script>"))
        assertTrue(cmpHtml.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))

        val surveyHtml = ReportExporter.surveyHtml(oldSnap.devices, WifiSnapshot(), emptyList())
        assertFalse(surveyHtml.contains("<b>XSS</b>"))
        assertTrue(surveyHtml.contains("&lt;b&gt;XSS&lt;/b&gt;"))
    }
}
