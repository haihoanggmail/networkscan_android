package com.example.engine

import android.content.Context
import com.example.R
import com.example.core.NetworkUtils
import com.example.model.ChangeKind
import com.example.model.DeviceComparison
import com.example.model.DeviceInfo
import com.example.model.FieldChange
import com.example.model.ScanSnapshot
import com.example.model.SnapshotComparison
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CompareStrings(
    val basisMac: String = "MAC",
    val basisHostname: String = "Hostname",
    val basisIp: String = "IP",
    val ruleMacFmt: String = "Unique MAC (%1\$s)",
    val ruleHostFmt: String = "Unique Hostname (%1\$s)",
    val ruleIpFmt: String = "IP (%1\$s)",
    val noChanges: String = "No changes",
    val changedPrefix: String = "Changed: ",
    val ipChangedFmt: String = "IP changed: %1\$s -> %2\$s",
    val noLongerDetectedFmt: String = "No longer detected (last seen at %1\$s)",
    val inconclusiveMissingId: String = "Inconclusive: missing or duplicate identifier",
    val detectedAtFmt: String = "Detected in scan at %1\$s",
    val warnDiffSubnetFmt: String = "Scans are from different subnets (%1\$s vs %2\$s).",
    val warnIncomplete: String = "One or both scans did not finish the full range.",
    val obsNewFmt: String = "%1\$d new device(s) detected compared to previous scan.",
    val obsMissingFmt: String = "%1\$d device(s) no longer detected (may be powered off or offline).",
    val obsIpChangedFmt: String = "%1\$d device(s) changed IP address.",
    val obsChangedFmt: String = "%1\$d device(s) had port, hostname, or OS changes.",
    val obsStableFmt: String = "Network stable: all %1\$d device(s) unchanged.",
    val conclusionStable: String = "No device changes between the two scans.",
    val conclusionDiffFmt: String = "Detected %1\$d new, %2\$d no longer detected, %3\$d IP changed, and %4\$d updated.",
    val labelIp: String = "IP",
    val labelHostname: String = "Hostname",
    val labelPorts: String = "Open Ports",
    val labelOs: String = "OS"
) {
    companion object {
        fun fromContext(context: Context): CompareStrings = CompareStrings(
            basisMac = context.getString(R.string.cmp_basis_mac),
            basisHostname = context.getString(R.string.cmp_basis_hostname),
            basisIp = context.getString(R.string.cmp_basis_ip),
            ruleMacFmt = context.getString(R.string.cmp_rule_mac),
            ruleHostFmt = context.getString(R.string.cmp_rule_host),
            ruleIpFmt = context.getString(R.string.cmp_rule_ip),
            noChanges = context.getString(R.string.cmp_no_changes),
            changedPrefix = context.getString(R.string.cmp_changed_prefix),
            ipChangedFmt = context.getString(R.string.cmp_ip_changed_fmt),
            noLongerDetectedFmt = context.getString(R.string.cmp_no_longer_detected),
            inconclusiveMissingId = context.getString(R.string.cmp_inconclusive_missing_id),
            detectedAtFmt = context.getString(R.string.cmp_detected_at),
            warnDiffSubnetFmt = context.getString(R.string.cmp_warn_diff_subnet),
            warnIncomplete = context.getString(R.string.cmp_warn_incomplete),
            obsNewFmt = context.getString(R.string.cmp_obs_new),
            obsMissingFmt = context.getString(R.string.cmp_obs_missing),
            obsIpChangedFmt = context.getString(R.string.cmp_obs_ip_changed),
            obsChangedFmt = context.getString(R.string.cmp_obs_changed),
            obsStableFmt = context.getString(R.string.cmp_obs_stable),
            conclusionStable = context.getString(R.string.cmp_conclusion_stable),
            conclusionDiffFmt = context.getString(R.string.cmp_conclusion_diff),
            labelIp = context.getString(R.string.field_ip),
            labelHostname = context.getString(R.string.field_hostname),
            labelPorts = context.getString(R.string.field_ports),
            labelOs = context.getString(R.string.field_os)
        )
    }
}

object SnapshotComparer {
    private val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

    private fun validMac(d: DeviceInfo): String {
        val m = NetworkUtils.formatMac(d.macAddress).uppercase()
        if (m.length != 17 || m == "00:00:00:00:00:00") return ""
        return m
    }

    private fun validHost(d: DeviceInfo): String {
        val h = d.hostname.trim()
        if (h.isBlank() ||
            h.equals("N/A", ignoreCase = true) ||
            h.equals("Unknown", ignoreCase = true) ||
            h.equals("--", ignoreCase = true)
        ) return ""
        return h.lowercase()
    }

    private fun validBrand(d: DeviceInfo): String {
        val b = d.brand.trim()
        if (b.isBlank() || b.equals("Unknown", ignoreCase = true) || b.equals("N/A", ignoreCase = true)) return ""
        return b.lowercase()
    }

    /**
     * Pass 2 corroboration for unique hostnames:
     * Never fails on same MAC; rejects conflicting non-empty MACs or conflicting known brands unless IP matches.
     */
    private fun hostnameCorroborates(a: DeviceInfo, b: DeviceInfo): Boolean {
        val ma = validMac(a)
        val mb = validMac(b)
        if (ma.isNotEmpty() && mb.isNotEmpty()) return ma == mb
        if (a.ipAddress.isNotBlank() && a.ipAddress == b.ipAddress) return true
        val ba = validBrand(a)
        val bb = validBrand(b)
        if (ba.isNotEmpty() && bb.isNotEmpty() && ba != bb) return false
        return true
    }

    /**
     * Pass 3 corroboration for same IP:
     * - Reject immediately if both have valid MACs and they differ (different NIC/device on same IP!).
     * - Otherwise require at least one matching attribute (brand, hostname, openPorts, deviceType)
     *   OR both sides lack strong identifiers (e.g. Android blocks MAC and neither reported hostname/brand).
     */
    private fun ipCorroborates(a: DeviceInfo, b: DeviceInfo): Boolean {
        val ma = validMac(a)
        val mb = validMac(b)
        if (ma.isNotEmpty() && mb.isNotEmpty()) return ma == mb
        if (ma.isNotEmpty() xor mb.isNotEmpty()) {
            // One has MAC, other doesn't: check hostname/brand don't conflict
            val ha = validHost(a)
            val hb = validHost(b)
            if (ha.isNotEmpty() && hb.isNotEmpty() && ha != hb) return false
            val ba = validBrand(a)
            val bb = validBrand(b)
            if (ba.isNotEmpty() && bb.isNotEmpty() && ba != bb) return false
        }
        val ha = validHost(a)
        val hb = validHost(b)
        if (ha.isNotEmpty() && hb.isNotEmpty()) return ha == hb

        val ba = validBrand(a)
        val bb = validBrand(b)
        if (ba.isNotEmpty() && bb.isNotEmpty()) return ba == bb

        if (a.openPorts.isNotBlank() && b.openPorts.isNotBlank() && a.openPorts == b.openPorts) return true
        // Both lack MAC, hostname, and brand (common on Android when MAC reading is blocked)
        return ma.isEmpty() && mb.isEmpty() && ha.isEmpty() && hb.isEmpty() && ba.isEmpty() && bb.isEmpty()
    }

    fun compare(
        oldSnap: ScanSnapshot,
        newSnap: ScanSnapshot,
        strings: CompareStrings = CompareStrings()
    ): SnapshotComparison {
        val oldList = oldSnap.devices
        val newList = newSnap.devices
        val usedOld = BooleanArray(oldList.size)
        val usedNew = BooleanArray(newList.size)
        data class MatchPair(val oi: Int, val ni: Int, val rule: String, val basis: String)
        val pairs = mutableListOf<MatchPair>()

        // Pass 1: Unique normalized MAC matching (highest precision)
        val oldByMac = oldList.indices.groupBy { validMac(oldList[it]) }.filterKeys { it.isNotEmpty() }
        val newByMac = newList.indices.groupBy { validMac(newList[it]) }.filterKeys { it.isNotEmpty() }
        for ((mac, oIdxs) in oldByMac) {
            val nIdxs = newByMac[mac] ?: continue
            if (oIdxs.size == 1 && nIdxs.size == 1) {
                val oi = oIdxs[0]
                val ni = nIdxs[0]
                usedOld[oi] = true
                usedNew[ni] = true
                pairs += MatchPair(oi, ni, String.format(strings.ruleMacFmt, mac), strings.basisMac)
            }
        }

        // Pass 2: Unique Hostname + corroboration (skips duplicate hostnames so two machines never collide)
        val duplicateOldHosts = oldList.indices.filter { !usedOld[it] }
            .groupBy { validHost(oldList[it]) }
            .filterKeys { it.isNotEmpty() }
            .filterValues { it.size > 1 }
            .keys
        val duplicateNewHosts = newList.indices.filter { !usedNew[it] }
            .groupBy { validHost(newList[it]) }
            .filterKeys { it.isNotEmpty() }
            .filterValues { it.size > 1 }
            .keys

        val oldByHost = oldList.indices.filter { !usedOld[it] }.groupBy { validHost(oldList[it]) }.filterKeys { it.isNotEmpty() }
        val newByHost = newList.indices.filter { !usedNew[it] }.groupBy { validHost(newList[it]) }.filterKeys { it.isNotEmpty() }
        for ((h, oIdxs) in oldByHost) {
            val nIdxs = newByHost[h] ?: continue
            if (oIdxs.size == 1 && nIdxs.size == 1) {
                val oi = oIdxs[0]
                val ni = nIdxs[0]
                if (hostnameCorroborates(oldList[oi], newList[ni])) {
                    usedOld[oi] = true
                    usedNew[ni] = true
                    pairs += MatchPair(oi, ni, String.format(strings.ruleHostFmt, h), strings.basisHostname)
                }
            }
        }

        // Pass 3: IP address + corroboration (never brand-only matching!)
        val oldByIp = oldList.indices.filter { !usedOld[it] }.groupBy { oldList[it].ipAddress }.filterKeys { it.isNotBlank() }
        val newByIp = newList.indices.filter { !usedNew[it] }.groupBy { newList[it].ipAddress }.filterKeys { it.isNotBlank() }
        for ((ip, oIdxs) in oldByIp) {
            val nIdxs = newByIp[ip] ?: continue
            if (oIdxs.size == 1 && nIdxs.size == 1) {
                val oi = oIdxs[0]
                val ni = nIdxs[0]
                if (ipCorroborates(oldList[oi], newList[ni])) {
                    usedOld[oi] = true
                    usedNew[ni] = true
                    pairs += MatchPair(oi, ni, String.format(strings.ruleIpFmt, ip), strings.basisIp)
                }
            }
        }

        val items = mutableListOf<DeviceComparison>()

        for (p in pairs) {
            val o = oldList[p.oi]
            val n = newList[p.ni]
            val changes = diffFields(o, n, strings)
            when {
                changes.isEmpty() -> {
                    items += DeviceComparison(
                        kind = ChangeKind.Unchanged,
                        oldDevice = o,
                        newDevice = n,
                        matchRule = p.rule,
                        matchBasis = p.basis,
                        summary = strings.noChanges
                    )
                }
                changes.size == 1 && changes.first().field == "ip" -> {
                    items += DeviceComparison(
                        kind = ChangeKind.IpChanged,
                        oldDevice = o,
                        newDevice = n,
                        changes = changes,
                        matchRule = p.rule,
                        matchBasis = p.basis,
                        summary = String.format(strings.ipChangedFmt, o.ipAddress, n.ipAddress)
                    )
                }
                else -> {
                    items += DeviceComparison(
                        kind = ChangeKind.Changed,
                        oldDevice = o,
                        newDevice = n,
                        changes = changes,
                        matchRule = p.rule,
                        matchBasis = p.basis,
                        summary = strings.changedPrefix + changes.joinToString(", ") { it.label }
                    )
                }
            }
        }

        // Unmatched old -> Missing (No longer detected) or Unmatched (inconclusive: e.g. duplicate hostname & no unique ID)
        for (oi in oldList.indices) {
            if (usedOld[oi]) continue
            val o = oldList[oi]
            val h = validHost(o)
            val isAmbiguousDuplicate = h.isNotEmpty() && h in duplicateOldHosts && validMac(o).isEmpty()
            val hasId = !isAmbiguousDuplicate && (validMac(o).isNotEmpty() || h.isNotEmpty() || o.ipAddress.isNotBlank())
            items += DeviceComparison(
                kind = if (hasId) ChangeKind.Missing else ChangeKind.Unmatched,
                oldDevice = o,
                summary = if (hasId) String.format(strings.noLongerDetectedFmt, fmt.format(Date(oldSnap.timestampMillis))) else strings.inconclusiveMissingId
            )
        }

        // Unmatched new -> New (or Unmatched if ambiguous duplicate hostname without unique IP/MAC)
        for (ni in newList.indices) {
            if (usedNew[ni]) continue
            val n = newList[ni]
            val h = validHost(n)
            val isAmbiguousDuplicate = h.isNotEmpty() && h in duplicateNewHosts && validMac(n).isEmpty() && n.ipAddress.isBlank()
            items += DeviceComparison(
                kind = if (isAmbiguousDuplicate) ChangeKind.Unmatched else ChangeKind.New,
                newDevice = n,
                summary = if (isAmbiguousDuplicate) strings.inconclusiveMissingId else String.format(strings.detectedAtFmt, fmt.format(Date(newSnap.timestampMillis)))
            )
        }

        val newCount = items.count { it.kind == ChangeKind.New }
        val missCount = items.count { it.kind == ChangeKind.Missing }
        val ipChgCount = items.count { it.kind == ChangeKind.IpChanged }
        val chgCount = items.count { it.kind == ChangeKind.Changed }
        val sameCount = items.count { it.kind == ChangeKind.Unchanged }
        val unmCount = items.count { it.kind == ChangeKind.Unmatched }

        val sameSubnet = oldSnap.subnet.equals(newSnap.subnet, ignoreCase = true)
        val warnings = mutableListOf<String>()
        if (!sameSubnet) {
            warnings += String.format(strings.warnDiffSubnetFmt, oldSnap.subnet, newSnap.subnet)
        }
        if (!oldSnap.completed || !newSnap.completed) {
            warnings += strings.warnIncomplete
        }

        val obs = mutableListOf<String>()
        if (newCount > 0) obs += String.format(strings.obsNewFmt, newCount)
        if (missCount > 0) obs += String.format(strings.obsMissingFmt, missCount)
        if (ipChgCount > 0) obs += String.format(strings.obsIpChangedFmt, ipChgCount)
        if (chgCount > 0) obs += String.format(strings.obsChangedFmt, chgCount)
        if (obs.isEmpty() && unmCount == 0) obs += String.format(strings.obsStableFmt, sameCount)

        val conclusion = if (newCount == 0 && missCount == 0 && ipChgCount == 0 && chgCount == 0) {
            strings.conclusionStable
        } else {
            String.format(strings.conclusionDiffFmt, newCount, missCount, ipChgCount, chgCount)
        }

        return SnapshotComparison(
            oldSnap = oldSnap,
            newSnap = newSnap,
            items = items,
            oldTotal = oldList.size,
            newTotal = newList.size,
            newCount = newCount,
            missingCount = missCount,
            ipChangedCount = ipChgCount,
            changedCount = chgCount,
            unchangedCount = sameCount,
            unmatchedCount = unmCount,
            sameSubnet = sameSubnet,
            warnings = warnings,
            observations = obs,
            conclusion = conclusion
        )
    }

    private fun diffFields(o: DeviceInfo, n: DeviceInfo, strings: CompareStrings): List<FieldChange> {
        val list = mutableListOf<FieldChange>()
        if (o.ipAddress != n.ipAddress) {
            list += FieldChange("ip", strings.labelIp, o.ipAddress, n.ipAddress)
        }
        val oh = validHost(o)
        val nh = validHost(n)
        if (oh.isNotEmpty() && nh.isNotEmpty() && !oh.equals(nh, ignoreCase = true)) {
            list += FieldChange("hostname", strings.labelHostname, o.hostname, n.hostname)
        }
        if (o.openPorts != n.openPorts) {
            list += FieldChange("ports", strings.labelPorts, o.openPorts.ifBlank { "-" }, n.openPorts.ifBlank { "-" })
        }
        if (o.operatingSystem != n.operatingSystem &&
            o.operatingSystem.isNotBlank() && n.operatingSystem.isNotBlank()
        ) {
            list += FieldChange("os", strings.labelOs, o.operatingSystem, n.operatingSystem)
        }
        return list
    }
}
