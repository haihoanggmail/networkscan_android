package com.example

import com.example.core.NetworkUtils
import com.example.core.TopoRole
import com.example.core.TopologyBuilder
import com.example.model.DeviceInfo
import com.example.protocol.OnvifDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopologyChainTests {

    @Test
    fun resolveRouterChain_handlesDoubleNatAndVpnMismatch() {
        // Double-NAT: trace sees [192.168.10.1, 192.168.1.1], OS gateway is 192.168.10.1
        val doubleNat = TopologyBuilder.resolveRouterChain(
            osGw = "192.168.10.1",
            hops = listOf("192.168.10.1", "192.168.1.1")
        )
        assertEquals(listOf("192.168.1.1", "192.168.10.1"), doubleNat)

        // VPN mismatch: hops[0] != osGw -> collapse safely to [osGw]
        val vpnMismatch = TopologyBuilder.resolveRouterChain(
            osGw = "192.168.10.1",
            hops = listOf("10.8.0.1", "10.0.0.1")
        )
        assertEquals(listOf("192.168.10.1"), vpnMismatch)

        // Empty hops -> only [osGw]
        val emptyHops = TopologyBuilder.resolveRouterChain("192.168.10.1", emptyList())
        assertEquals(listOf("192.168.10.1"), emptyHops)

        // Manual primary override prepends selected primary
        val manual = TopologyBuilder.resolveRouterChain(
            osGw = "192.168.10.1",
            hops = listOf("192.168.10.1", "192.168.2.1", "192.168.1.1"),
            manualPrimaryIp = "192.168.2.1"
        )
        assertEquals("192.168.2.1", manual.first())
        assertEquals("192.168.10.1", manual.last())
    }

    @Test
    fun buildTopologyNodes_supportsFiveTierChainAndSlash24Parenting() {
        val hops = listOf("192.168.40.1", "192.168.30.1", "192.168.20.1", "192.168.10.1")
        val devices = listOf(
            DeviceInfo(ipAddress = "192.168.10.1", brand = "MikroTik", hostname = "core-gw"),
            DeviceInfo(ipAddress = "192.168.40.1", brand = "TP-Link", hostname = "floor4-ap"),
            DeviceInfo(ipAddress = "192.168.40.25", brand = "Dell", hostname = "ws-40"),
            DeviceInfo(ipAddress = "192.168.10.50", brand = "Synology", hostname = "nas-10")
        )

        val graph = TopologyBuilder.buildTopologyNodes(
            devices = devices,
            gatewayIp = "192.168.40.1",
            hops = hops
        )

        assertTrue(graph.upstreamDetected)
        assertEquals(listOf("192.168.10.1", "192.168.20.1", "192.168.30.1", "192.168.40.1"), graph.routerChain)
        // Layers: 0 INTERNET + 4 router tiers + leaves (layer 5) => 6 tiers total
        val maxLayer = graph.nodes.maxOf { it.layer }
        assertTrue("Expected >= 5 tiers, maxLayer=$maxLayer", maxLayer >= 5)

        val primary = graph.nodes.first { it.role == TopoRole.PRIMARY_ROUTER }
        assertEquals("192.168.10.1", primary.id)
        assertEquals("INTERNET", primary.parentId)

        val ws40 = graph.nodes.first { it.id == "192.168.40.25" }
        assertEquals("192.168.40.1", ws40.parentId)

        val nas10 = graph.nodes.first { it.id == "192.168.10.50" }
        assertEquals("192.168.10.1", nas10.parentId)

        // Leaves across two groups must not share identical coordinates
        assertTrue(ws40.x != nas10.x || ws40.y != nas10.y)
    }

    @Test
    fun buildTopologyNodes_neverFallsBackToFirstScannedDeviceAsPrimaryRouter() {
        val devices = listOf(
            DeviceInfo(ipAddress = "192.168.1.5", brand = "Xiaomi", hostname = "phone-a"),
            DeviceInfo(ipAddress = "192.168.1.20", brand = "HP", hostname = "printer")
        )
        val graph = TopologyBuilder.buildTopologyNodes(
            devices = devices,
            gatewayIp = "192.168.1.1",
            hops = emptyList()
        )
        assertFalse(graph.upstreamDetected)
        val primary = graph.nodes.first { it.role == TopoRole.PRIMARY_ROUTER }
        assertEquals("192.168.1.1", primary.id)
        assertTrue(graph.nodes.any { it.id == "192.168.1.5" && it.role == TopoRole.DEVICE })
    }

    @Test
    fun buildTopologyNodes_allFourOrientationsKeepChildNodesStrictlyDownstreamOfParents() {
        val devices = listOf(
            DeviceInfo(ipAddress = "192.168.1.1", brand = "MikroTik"),
            DeviceInfo(ipAddress = "192.168.1.10", brand = "TP-Link", topologyRole = "SubRouter"),
            DeviceInfo(ipAddress = "192.168.1.50", brand = "Dell", hostname = "pc-1"),
            DeviceInfo(ipAddress = "192.168.2.50", brand = "HP", hostname = "pc-2")
        )
        val hops = listOf("192.168.1.1", "10.0.0.1")

        for (horizontal in listOf(false, true)) {
            for (invert in listOf(false, true)) {
                val sign = if (invert) -1f else 1f
                val graph = TopologyBuilder.buildTopologyNodes(
                    devices = devices,
                    gatewayIp = "192.168.1.1",
                    hops = hops,
                    invert = invert,
                    horizontal = horizontal
                )
                val byId = graph.nodes.associateBy { it.id }
                for (node in graph.nodes) {
                    val parentId = node.parentId ?: continue
                    val parent = byId[parentId]!!
                    val childAxis = if (horizontal) node.x * sign else node.y * sign
                    val parentAxis = if (horizontal) parent.x * sign else parent.y * sign
                    assertTrue(
                        "Expected child ${node.id} ($childAxis) downstream of ${parent.id} ($parentAxis) " +
                            "for horizontal=$horizontal invert=$invert",
                        childAxis > parentAxis
                    )
                }
            }
        }
    }

    @Test
    fun onvifDiscovery_parsesValidProbeMatchAndRejectsBlankOrNonOnvifXml() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope" xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery">
              <s:Body>
                <d:ProbeMatches>
                  <d:ProbeMatch>
                    <d:Scopes>onvif://www.onvif.org/type/video_encoder onvif://www.onvif.org/hardware/IPC-HFW2431S onvif://www.onvif.org/name/Dahua%20Cam</d:Scopes>
                    <d:XAddrs>http://192.168.1.108:8080/onvif/device_service</d:XAddrs>
                  </d:ProbeMatch>
                </d:ProbeMatches>
              </s:Body>
            </s:Envelope>
        """.trimIndent()

        val parsed = OnvifDiscovery.parseWsDiscoveryResponse(sampleXml, "192.168.1.108")
        assertNotNull(parsed)
        assertEquals("192.168.1.108", parsed!!.ip)
        assertEquals("IPC-HFW2431S", parsed.hardware)
        assertEquals("Dahua Cam", parsed.name)
        assertEquals(8080, parsed.port)

        assertNull(OnvifDiscovery.parseWsDiscoveryResponse("", "192.168.1.1"))
        assertNull(OnvifDiscovery.parseWsDiscoveryResponse("<ProbeMatch><Scopes>http://example.com</Scopes></ProbeMatch>", "192.168.1.1"))
    }

    @Test
    fun parsePingHopIp_parsesTtlExceededAndRejectsNonIp() {
        val sample = """
            PING 1.1.1.1 (1.1.1.1) 56(84) bytes of data.
            From 192.168.1.1 icmp_seq=1 Time to live exceeded
        """.trimIndent()
        assertEquals("192.168.1.1", NetworkUtils.parsePingHopIp(sample))
        assertNull(NetworkUtils.parsePingHopIp("Request timed out."))
        assertNull(NetworkUtils.parsePingHopIp("From 999.1.1.1 icmp_seq=1"))
    }
}
