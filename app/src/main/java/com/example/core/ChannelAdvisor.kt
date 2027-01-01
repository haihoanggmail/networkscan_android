package com.example.core

import android.content.Context
import com.example.R
import com.example.model.ChannelAdvice
import com.example.model.ChannelScore
import com.example.model.WifiApInfo
import kotlin.math.abs

data class ChannelStrings(
    val noData: String = "No nearby AP data available for channel recommendation.",
    val cleanFormat: String = "Channel %1\$d (%2\$s GHz) is clean: no strong overlapping APs.",
    val overlapFormat: String = "Channel %1\$d (%2\$s GHz) has %3\$d overlapping APs -> switch to channel %4\$d.",
    val optimalFormat: String = "Currently using optimal channel %1\$d (%2\$s GHz).",
    val summaryFormat: String = "2.4 GHz: use ch %1\$d · 5 GHz: use ch %2\$d"
) {
    companion object {
        fun fromContext(context: Context): ChannelStrings = ChannelStrings(
            noData = context.getString(R.string.wifi_channel_no_data),
            cleanFormat = context.getString(R.string.wifi_channel_clean),
            overlapFormat = context.getString(R.string.wifi_channel_overlap),
            optimalFormat = context.getString(R.string.wifi_channel_optimal),
            summaryFormat = context.getString(R.string.wifi_channel_summary)
        )
    }
}

enum class SignalQualityTier {
    Strong,
    Good,
    Fair,
    Weak
}

object ChannelAdvisor {
    private val channels24 = listOf(1, 6, 11)
    private val channels5 = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)

    fun rssiToQuality(rssi: Int): Int {
        if (rssi <= -120) return 0
        return ((rssi + 100) * 2).coerceIn(0, 100)
    }

    fun rssiToTier(rssi: Int, weakThresholdDbm: Int = -75): SignalQualityTier {
        return when {
            rssi >= -55 -> SignalQualityTier.Strong
            rssi >= -67 -> SignalQualityTier.Good
            rssi > weakThresholdDbm -> SignalQualityTier.Fair
            else -> SignalQualityTier.Weak
        }
    }

    fun wifiStandardLabel(standardCode: Int, band: String = "", freqMhz: Int = 0): String {
        return when (standardCode) {
            8 -> "802.11be (Wi-Fi 7)" // ScanResult.WIFI_STANDARD_11BE
            6 -> if (band == "6" || freqMhz > 5900) "802.11ax (Wi-Fi 6E)" else "802.11ax (Wi-Fi 6)" // WIFI_STANDARD_11AX
            5 -> "802.11ac (Wi-Fi 5)" // WIFI_STANDARD_11AC
            4 -> "802.11n (Wi-Fi 4)"  // WIFI_STANDARD_11N
            1 -> "802.11a/b/g"        // WIFI_STANDARD_LEGACY
            else -> if (freqMhz > 5900) "802.11ax (Wi-Fi 6E)" else "802.11"
        }
    }

    fun parseCapabilities(capabilities: String): Pair<String, String> {
        val c = capabilities.uppercase()
        val hasWpa3 = c.contains("SAE") || c.contains("WPA3")
        val hasWpa2 = c.contains("WPA2") || c.contains("RSN")
        val hasWpa = Regex("\\[WPA[-_]").containsMatchIn(c)
        val hasEap = c.contains("EAP")
        val sec = when {
            hasWpa3 && hasWpa2 -> if (hasEap) "WPA2/WPA3-Enterprise" else "WPA2/WPA3"
            hasWpa3 -> if (hasEap) "WPA3-Enterprise" else "WPA3-Personal"
            hasWpa2 -> if (hasEap) "WPA2-Enterprise" else "WPA2-Personal"
            hasWpa -> "WPA"
            c.contains("WEP") -> "WEP"
            c.contains("OWE") -> "OWE (Enhanced Open)"
            else -> "Open"
        }
        val enc = when {
            sec == "Open" -> "None"
            c.contains("GCMP") -> "AES (GCMP)"
            c.contains("CCMP") && c.contains("TKIP") -> "TKIP + AES (CCMP)"
            c.contains("CCMP") -> "AES (CCMP)"
            c.contains("TKIP") -> "TKIP"
            c.contains("WEP") -> "WEP"
            hasWpa3 || hasWpa2 -> "AES (CCMP)"
            else -> "None"
        }
        return sec to enc
    }

    fun frequencyToChannel(freqMhz: Int): Int {
        return when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
            freqMhz in 5170..5825 -> (freqMhz - 5000) / 5
            freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
            else -> 0
        }
    }

    fun bandFromFreq(freqMhz: Int): String {
        return when {
            freqMhz in 2400..2500 -> "2.4"
            freqMhz in 5000..5900 -> "5"
            freqMhz > 5900 -> "6"
            else -> ""
        }
    }

    fun analyze(
        aps: List<WifiApInfo>,
        currentChannel: Int = 0,
        currentBand: String = "",
        strings: ChannelStrings = ChannelStrings()
    ): ChannelAdvice {
        if (aps.isEmpty()) {
            return ChannelAdvice(summary = strings.noData)
        }

        val scores24 = channels24.map { ch ->
            var overlap = 0
            var weight = 0
            for (ap in aps) {
                if (ap.band != "2.4" || ap.connected) continue
                val dist = abs(ap.channel - ch)
                if (dist <= 3) {
                    overlap++
                    val strength = (ap.rssi + 100).coerceIn(5, 70)
                    weight += if (dist == 0) strength * 2 else strength
                }
            }
            ChannelScore(ch, "2.4", overlap, weight)
        }

        val scores5 = channels5.map { ch ->
            var overlap = 0
            var weight = 0
            for (ap in aps) {
                if (ap.band != "5" || ap.connected) continue
                val dist = abs(ap.channel - ch)
                if (dist <= 2) {
                    overlap++
                    weight += (ap.rssi + 100).coerceIn(5, 70)
                }
            }
            ChannelScore(ch, "5", overlap, weight)
        }

        val best24 = scores24.minByOrNull { it.score }?.channel ?: 1
        val best5 = scores5.minByOrNull { it.score }?.channel ?: 36

        val currentAdv = if (currentChannel > 0 && (currentBand == "2.4" || currentBand == "5")) {
            val is24 = currentBand == "2.4"
            val activeList = if (is24) scores24 else scores5
            val best = if (is24) best24 else best5
            // The connected channel may not be one of the recommended candidates (e.g. 5 GHz DFS channels
            // 52-144, or 2.4 GHz ch 2-5): score it the same way instead of calling it "optimal".
            val cur = activeList.firstOrNull { it.channel == currentChannel } ?: run {
                var overlap = 0
                var weight = 0
                val maxDist = if (is24) 3 else 2
                for (ap in aps) {
                    if (ap.band != currentBand || ap.connected) continue
                    val dist = abs(ap.channel - currentChannel)
                    if (dist <= maxDist) {
                        overlap++
                        val strength = (ap.rssi + 100).coerceIn(5, 70)
                        weight += if (is24 && dist == 0) strength * 2 else strength
                    }
                }
                ChannelScore(currentChannel, currentBand, overlap, weight)
            }
            if (cur.overlappingAps == 0) {
                String.format(strings.cleanFormat, currentChannel, currentBand)
            } else if (best != currentChannel) {
                String.format(strings.overlapFormat, currentChannel, currentBand, cur.overlappingAps, best)
            } else {
                String.format(strings.optimalFormat, currentChannel, currentBand)
            }
        } else {
            ""
        }

        val summary = String.format(strings.summaryFormat, best24, best5)
        return ChannelAdvice(
            best24 = best24,
            best5 = best5,
            summary = summary,
            currentAdvice = currentAdv,
            scores24 = scores24,
            scores5 = scores5
        )
    }
}
