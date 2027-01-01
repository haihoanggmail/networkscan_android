package com.example

import com.example.core.DeviceClassifier
import com.example.protocol.NbnsDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream

class NbnsAndClassifierTests {

    private fun buildNbstatPacket(
        name: String,
        suffix: Int,
        unitMac: ByteArray,
        compressedPointerName: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        // 12-byte DNS/NBNS header
        out.write(byteArrayOf(0x12, 0x34, 0x84.toByte(), 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00))
        if (compressedPointerName) {
            out.write(byteArrayOf(0xC0.toByte(), 0x0C))
        } else {
            // Encoded NetBIOS name (1 + 32 + 1 = 34 bytes)
            out.write(0x20)
            for (i in 0 until 32) out.write(0x41)
            out.write(0x00)
        }
        // TYPE (00 21 = NBSTAT), CLASS (00 01), TTL (4 bytes), RDLEN (2 bytes)
        out.write(byteArrayOf(0x00, 0x21, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x40))

        // NUM_NAMES = 2 (one group name + one workstation <00>)
        out.write(0x02)
        // Entry 1: WORKGROUP <00> with group bit 0x80
        val grp = "WORKGROUP".padEnd(15, ' ').toByteArray(Charsets.US_ASCII)
        out.write(grp)
        out.write(0x00)
        out.write(0x84)
        out.write(0x00)

        // Entry 2: host name
        val host = name.take(15).padEnd(15, ' ').toByteArray(Charsets.US_ASCII)
        out.write(host)
        out.write(suffix)
        out.write(0x04)
        out.write(0x00)

        // First 6 bytes of statistics = Unit ID (MAC)
        out.write(unitMac)
        // Extra stats padding
        out.write(ByteArray(12))
        return out.toByteArray()
    }

    @Test
    fun nbnsParser_extractsNameAndNonZeroMac() {
        val mac = byteArrayOf(0x00, 0x11, 0x32, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte())
        val pkt = buildNbstatPacket("SYNOLOGY-NAS", 0x00, mac)
        val info = NbnsDiscovery.parseNbnsResponse(pkt, pkt.size)
        assertNotNull(info)
        assertEquals("SYNOLOGY-NAS", info?.name)
        assertEquals("00:11:32:AA:BB:CC", info?.mac)
    }

    @Test
    fun nbnsParser_handlesCompressedPointerAndZeroMac() {
        val zeroMac = ByteArray(6) { 0 }
        val pkt = buildNbstatPacket("FILESRV", 0x20, zeroMac, compressedPointerName = true)
        val info = NbnsDiscovery.parseNbnsResponse(pkt, pkt.size)
        assertNotNull(info)
        assertEquals("FILESRV", info?.name)
        assertNull(info?.mac)
    }

    @Test
    fun nbnsParser_returnsNullOnTruncatedOrGarbagePackets() {
        assertNull(NbnsDiscovery.parseNbnsResponse(byteArrayOf(1, 2, 3), 3))

        val mac = byteArrayOf(0xD8.toByte(), 0x5D, 0x4C, 0x11, 0x22, 0x33)
        val full = buildNbstatPacket("PC-01", 0x00, mac)
        val truncated = full.copyOf(65)
        assertNull(NbnsDiscovery.parseNbnsResponse(truncated, truncated.size))

        val garbage = ByteArray(100) { 0xFF.toByte() }
        assertNull(NbnsDiscovery.parseNbnsResponse(garbage, garbage.size))
    }

    @Test
    fun rfc4180OuiCsv_handlesQuotedCommasEscapedQuotesAndPrefixLengths() {
        val rowQuoted = DeviceClassifier.parseCsvPrefixAndVendor(
            """MA-L,D85D4C,"TP-Link Systems, Inc.","Shenzhen, CN""""
        )
        assertNotNull(rowQuoted)
        assertEquals("D85D4C", rowQuoted?.first)
        assertEquals("TP-Link", rowQuoted?.second)

        val rowEscapedQuote = DeviceClassifier.parseCsvPrefixAndVendor(
            """MA-M,001B1B5,"ACME ""Pro"", Corp.","USA""""
        )
        assertNotNull(rowEscapedQuote)
        assertEquals("001B1B5", rowEscapedQuote?.first)
        assertEquals("ACME \"Pro\"", rowEscapedQuote?.second)

        val rowMas = DeviceClassifier.parseCsvPrefixAndVendor(
            """MA-S,70B3D5123,"Custom IoT Lab Ltd.","VN""""
        )
        assertNotNull(rowMas)
        assertEquals("70B3D5123", rowMas?.first)
        assertEquals("Custom IoT Lab", rowMas?.second)

        val testMap = linkedMapOf<String, String>()
        DeviceClassifier.loadFromLines(
            sequenceOf(
                "Registry,Assignment,Organization Name,Organization Address",
                "MA-L,112233,\"Alpha, Inc.\",\"Addr\"",
                "MA-L,112233,\"Override Vendor\",\"Addr\""
            ),
            target = testMap
        )
        assertEquals("Override Vendor", testMap["112233"])
    }

    @Test
    fun lookupVendorByMac_skipsLocallyAdministeredRandomMac() {
        assertEquals("", DeviceClassifier.lookupVendorByMac("DA:A1:19:4E:12:01"))
        assertEquals("", DeviceClassifier.lookupVendorByMac("02:11:22:33:44:55"))
    }
}
