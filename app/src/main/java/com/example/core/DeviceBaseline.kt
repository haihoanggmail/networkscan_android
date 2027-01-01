package com.example.core

import android.content.Context
import com.example.R
import com.example.model.BaselineDiffResult
import com.example.model.BaselineEntry
import com.example.model.DeviceInfo
import com.example.model.NetworkBaseline
import com.example.model.RogueFinding
import com.example.model.RogueKind

data class BaselineStrings(
    val gatewayChangedFmt: String = "Gateway MAC changed: %1\$s -> %2\$s",
    val randomMacFmt: String = "Unapproved random MAC (%1\$s)",
    val unknownDevice: String = "Unknown device not in approved baseline"
) {
    companion object {
        fun fromContext(context: Context): BaselineStrings = BaselineStrings(
            gatewayChangedFmt = context.getString(R.string.baseline_gateway_changed),
            randomMacFmt = context.getString(R.string.baseline_random_mac),
            unknownDevice = context.getString(R.string.baseline_unknown_device)
        )
    }
}

object DeviceBaseline {
    fun networkKey(gatewayIp: String, gatewayMac: String, subnet: String): String {
        val cleanMac = gatewayMac.uppercase().trim()
        if (cleanMac.length == 17 && cleanMac != "00:00:00:00:00:00") {
            return "gw_$cleanMac"
        }
        if (gatewayIp.isNotBlank()) return "ip_$gatewayIp"
        return "sub_${NetworkUtils.normalizeSubnetKey(subnet)}"
    }

    fun createFromDevices(
        devices: List<DeviceInfo>,
        networkKey: String,
        networkName: String,
        gatewayIp: String,
        gatewayMac: String
    ): NetworkBaseline {
        val entries = devices
            .filter { it.status.equals("Online", ignoreCase = true) }
            .map { d ->
                BaselineEntry(
                    mac = d.macAddress.uppercase(),
                    lastIp = d.ipAddress,
                    hostname = d.hostname,
                    brand = d.brand,
                    note = d.note
                )
            }
        return NetworkBaseline(
            networkKey = networkKey,
            networkName = networkName,
            gatewayIp = gatewayIp,
            gatewayMac = gatewayMac.uppercase(),
            entries = entries
        )
    }

    fun diff(
        baseline: NetworkBaseline?,
        devices: List<DeviceInfo>,
        currentGatewayIp: String,
        currentGatewayMac: String,
        strings: BaselineStrings = BaselineStrings()
    ): BaselineDiffResult {
        if (baseline == null || baseline.entries.isEmpty()) {
            return BaselineDiffResult(hasBaseline = false)
        }

        val findings = mutableListOf<RogueFinding>()
        var gwChanged = false
        val expectedGwMac = baseline.gatewayMac.uppercase()
        val actualGwMac = currentGatewayMac.uppercase()

        if (expectedGwMac.length == 17 && actualGwMac.length == 17 && expectedGwMac != actualGwMac) {
            gwChanged = true
            val gwDev = devices.firstOrNull { it.ipAddress == currentGatewayIp }
                ?: DeviceInfo(ipAddress = currentGatewayIp, macAddress = actualGwMac, topologyRole = "Gateway")
            findings += RogueFinding(
                kind = RogueKind.GatewayChanged,
                device = gwDev,
                detail = String.format(strings.gatewayChangedFmt, expectedGwMac, actualGwMac)
            )
        }

        val knownMacs = baseline.entries.map { it.mac.uppercase() }.filter { it.length == 17 }.toSet()
        val knownIps = baseline.entries.map { it.lastIp }.filter { it.isNotBlank() }.toSet()

        var unknownCount = 0
        var randomMacCount = 0

        for (d in devices) {
            if (!d.status.equals("Online", ignoreCase = true)) continue
            val mac = d.macAddress.uppercase()
            val hasValidMac = mac.length == 17 && mac != "00:00:00:00:00:00"
            val matched = if (hasValidMac) mac in knownMacs else d.ipAddress in knownIps
            if (!matched) {
                val isRand = hasValidMac && NetworkUtils.isRandomMac(mac)
                if (isRand) randomMacCount++ else unknownCount++
                findings += RogueFinding(
                    kind = if (isRand) RogueKind.UnknownRandomMac else RogueKind.UnknownDevice,
                    device = d,
                    detail = if (isRand) String.format(strings.randomMacFmt, mac) else strings.unknownDevice
                )
            }
        }

        return BaselineDiffResult(
            hasBaseline = true,
            gatewayChanged = gwChanged,
            expectedGatewayMac = expectedGwMac,
            actualGatewayMac = actualGwMac,
            unknownCount = unknownCount,
            randomMacCount = randomMacCount,
            findings = findings
        )
    }
}
