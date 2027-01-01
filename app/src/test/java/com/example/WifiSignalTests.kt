package com.example

import com.example.core.ChannelAdvisor
import com.example.core.SignalQualityTier
import com.example.model.WifiApInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiSignalTests {

    @Test
    fun signalTiers_followThresholds() {
        assertEquals(SignalQualityTier.Strong, ChannelAdvisor.rssiToTier(-50))
        assertEquals(SignalQualityTier.Good, ChannelAdvisor.rssiToTier(-62))
        assertEquals(SignalQualityTier.Fair, ChannelAdvisor.rssiToTier(-70))
        assertEquals(SignalQualityTier.Weak, ChannelAdvisor.rssiToTier(-80))
        // custom weak threshold moves the Weak boundary
        assertEquals(SignalQualityTier.Weak, ChannelAdvisor.rssiToTier(-72, weakThresholdDbm = -70))
    }

    @Test
    fun quality_isClampedTo0to100() {
        assertEquals(100, ChannelAdvisor.rssiToQuality(-30))
        assertEquals(0, ChannelAdvisor.rssiToQuality(-127))
        assertEquals(60, ChannelAdvisor.rssiToQuality(-70))
    }

    @Test
    fun dfsChannel_withCongestion_isNotCalledOptimal() {
        // Connected on 5 GHz channel 100 (a DFS channel that is not in the recommendation list)
        // with a strong neighbour on the same channel: advice must warn, not say "optimal".
        val aps = listOf(
            WifiApInfo(ssid = "Home", bssid = "AA:00:00:00:00:01", rssi = -50, frequencyMhz = 5500, channel = 100, band = "5", connected = true),
            WifiApInfo(ssid = "N1", bssid = "AA:00:00:00:00:02", rssi = -55, frequencyMhz = 5500, channel = 100, band = "5"),
            WifiApInfo(ssid = "N2", bssid = "AA:00:00:00:00:03", rssi = -60, frequencyMhz = 5520, channel = 104, band = "5")
        )
        val adv = ChannelAdvisor.analyze(aps, currentChannel = 100, currentBand = "5")
        assertFalse(adv.currentAdvice.isBlank())
        assertTrue("expected overlap advice, got: ${adv.currentAdvice}", adv.currentAdvice.contains("overlapping"))
    }

    @Test
    fun dfsChannel_withoutNeighbours_isClean() {
        val aps = listOf(
            WifiApInfo(ssid = "Home", bssid = "AA:00:00:00:00:01", rssi = -50, frequencyMhz = 5500, channel = 100, band = "5", connected = true),
            WifiApInfo(ssid = "Far", bssid = "AA:00:00:00:00:02", rssi = -80, frequencyMhz = 5180, channel = 36, band = "5")
        )
        val adv = ChannelAdvisor.analyze(aps, currentChannel = 100, currentBand = "5")
        assertTrue("expected clean advice, got: ${adv.currentAdvice}", adv.currentAdvice.contains("clean"))
    }

    @Test
    fun sixGhz_hasNoChannelAdviceButDoesNotCrash() {
        val aps = listOf(
            WifiApInfo(ssid = "AX", bssid = "AA:00:00:00:00:09", rssi = -55, frequencyMhz = 6115, channel = 33, band = "6", connected = true)
        )
        val adv = ChannelAdvisor.analyze(aps, currentChannel = 33, currentBand = "6")
        assertEquals("", adv.currentAdvice)
    }
}
