package com.example.core

import com.example.model.DeviceInfo

enum class TopoRole {
    INTERNET,
    PRIMARY_ROUTER,
    SUB_ROUTER,
    DEVICE
}

data class TopoNodeData(
    val id: String,
    val label: String,
    val sub: String,
    val role: TopoRole,
    val layer: Int,
    val x: Float,
    val y: Float,
    val parentId: String? = null,
    val device: DeviceInfo? = null
)

data class TopologyGraphResult(
    val nodes: List<TopoNodeData>,
    val routerChain: List<String>,
    val upstreamDetected: Boolean
)

object TopologyBuilder {
    /**
     * Resolves router chain from outermost Primary Router to local gateway.
     * - If manualPrimaryIp is set and valid: ensures manualPrimaryIp leads the chain.
     * - Else if hops is empty or hops[0] != osGw (e.g. VPN active): returns [osGw].
     * - Else returns reversed hops so hops.last() is chain[0] (Primary Router).
     */
    fun resolveRouterChain(
        osGw: String,
        hops: List<String>,
        manualPrimaryIp: String = ""
    ): List<String> {
        val cleanGw = osGw.trim()
        val manual = manualPrimaryIp.trim()
        if (manual.isNotEmpty() && NetworkUtils.isValidIpv4(manual)) {
            if (cleanGw.isEmpty() || manual == cleanGw) return listOf(manual)
            val middle = if (hops.isNotEmpty() && hops.first() == cleanGw) {
                hops.reversed().filter { it != manual && it != cleanGw }
            } else {
                emptyList()
            }
            return (listOf(manual) + middle + listOf(cleanGw)).distinct()
        }

        if (hops.isEmpty()) {
            return if (cleanGw.isNotEmpty()) listOf(cleanGw) else emptyList()
        }
        if (cleanGw.isNotEmpty() && hops.first() != cleanGw) {
            return listOf(cleanGw)
        }
        return hops.reversed().distinct()
    }

    fun slash24Prefix(ip: String): String {
        val parts = ip.trim().split(".")
        return if (parts.size == 4) "${parts[0]}.${parts[1]}.${parts[2]}." else ""
    }

    fun buildTopologyNodes(
        devices: List<DeviceInfo>,
        gatewayIp: String,
        hops: List<String> = emptyList(),
        manualPrimaryIp: String = "",
        invert: Boolean = false,
        horizontal: Boolean = false,
        internetLabel: String = "INTERNET CLOUD",
        primaryTitlePrefix: String = "PRIMARY",
        subTitlePrefix: String = "Sub-Router",
        unknownBrandLabel: String = "Unknown"
    ): TopologyGraphResult {
        val chain = resolveRouterChain(gatewayIp, hops, manualPrimaryIp)
        if (devices.isEmpty() && chain.isEmpty()) {
            return TopologyGraphResult(emptyList(), emptyList(), upstreamDetected = false)
        }

        val devByIp = devices.associateBy { it.ipAddress }
        val sign = if (invert) -1f else 1f
        val tierStep = 140f
        val nodeSpacingX = 185f
        val leafRowStep = 92f

        fun pos(across: Float, tier: Float): Pair<Float, Float> {
            return if (horizontal) (tier * sign) to across else across to (tier * sign)
        }

        val nodes = mutableListOf<TopoNodeData>()
        val usedRouterIps = LinkedHashSet<String>()

        // Layer 0: INTERNET CLOUD
        val (ix, iy) = pos(0f, -260f)
        nodes += TopoNodeData(
            id = "INTERNET",
            label = internetLabel,
            sub = "WAN",
            role = TopoRole.INTERNET,
            layer = 0,
            x = ix,
            y = iy,
            parentId = null,
            device = null
        )

        // Effective router chain: chain[0] is PRIMARY, chain[i>=1] are SUB routers
        val effectiveChain = if (chain.isNotEmpty()) {
            chain
        } else {
            val gwFallback = gatewayIp.trim().takeIf { it.isNotEmpty() }
            if (gwFallback != null) listOf(gwFallback) else emptyList()
        }

        // Layer 1..k: Chain routers (supporting arbitrarily deep chains, >= 5 tiers)
        var prevRouterId = "INTERNET"
        var maxRouterLayer = 1
        effectiveChain.forEachIndexed { idx, routerIp ->
            usedRouterIps += routerIp
            val layer = idx + 1
            maxRouterLayer = maxOf(maxRouterLayer, layer)
            val matchedDev = devByIp[routerIp]
            val brand = matchedDev?.brand?.takeIf { it.isNotBlank() } ?: unknownBrandLabel
            val host = matchedDev?.hostname?.takeIf { it.isNotBlank() }
            val isPrimary = idx == 0
            val title = if (isPrimary) {
                "$primaryTitlePrefix $routerIp"
            } else {
                val suffix = host ?: brand
                "$subTitlePrefix ($suffix)"
            }
            val tierY = -260f + layer * tierStep
            val (rx, ry) = pos(0f, tierY)
            nodes += TopoNodeData(
                id = routerIp,
                label = title,
                sub = if (isPrimary) brand else "$routerIp · $brand",
                role = if (isPrimary) TopoRole.PRIMARY_ROUTER else TopoRole.SUB_ROUTER,
                layer = layer,
                x = rx,
                y = ry,
                parentId = prevRouterId,
                device = matchedDev ?: DeviceInfo(
                    ipAddress = routerIp,
                    brand = "",
                    deviceType = "Router / Gateway",
                    topologyRole = if (isPrimary) "Gateway" else "SubRouter"
                )
            )
            prevRouterId = routerIp
        }

        val primaryId = effectiveChain.firstOrNull() ?: "INTERNET"
        val chainPrefixes = effectiveChain.mapNotNull { ip ->
            slash24Prefix(ip).takeIf { it.isNotEmpty() }?.let { it to ip }
        }.toMap()

        // Add heuristic SubRouters from scanned devices only if their /24 prefix is NOT already in chain
        // and their IP is NOT already in chain
        val extraSubRouters = devices.filter { d ->
            d.ipAddress !in usedRouterIps &&
                d.topologyRole.equals("SubRouter", ignoreCase = true) &&
                slash24Prefix(d.ipAddress) !in chainPrefixes
        }

        val routerIdsOrder = effectiveChain.toMutableList()
        if (extraSubRouters.isNotEmpty()) {
            val extraLayer = maxRouterLayer + 1
            val extraTierY = -260f + extraLayer * tierStep
            extraSubRouters.forEachIndexed { idx, subDev ->
                usedRouterIps += subDev.ipAddress
                routerIdsOrder += subDev.ipAddress
                val across = (idx - (extraSubRouters.size - 1) / 2f) * (nodeSpacingX * 2f)
                val (sx, sy) = pos(across, extraTierY)
                val brand = subDev.brand.ifBlank { unknownBrandLabel }
                val label = "$subTitlePrefix (${subDev.hostname.ifBlank { brand }})"
                nodes += TopoNodeData(
                    id = subDev.ipAddress,
                    label = label,
                    sub = "${subDev.ipAddress} · $brand",
                    role = TopoRole.SUB_ROUTER,
                    layer = extraLayer,
                    x = sx,
                    y = sy,
                    parentId = primaryId,
                    device = subDev
                )
            }
            maxRouterLayer = extraLayer
        }

        // Prefix -> Router lookup (prefers chain routers, then extra sub routers)
        val prefixToRouter = linkedMapOf<String, String>()
        for (rId in routerIdsOrder) {
            val pfx = slash24Prefix(rId)
            if (pfx.isNotEmpty() && pfx !in prefixToRouter) {
                prefixToRouter[pfx] = rId
            }
        }

        // Leaf devices: attach to router sharing same /24 prefix, else primaryId
        val leavesByParent = linkedMapOf<String, MutableList<DeviceInfo>>()
        for (d in devices) {
            if (d.ipAddress in usedRouterIps) continue
            val pfx = slash24Prefix(d.ipAddress)
            val parentId = prefixToRouter[pfx] ?: primaryId
            leavesByParent.getOrPut(parentId) { mutableListOf() }.add(d)
        }

        // Position leaf groups sequentially across horizontal slots so subtrees never overlap
        val colsPerParent = 3
        val baseLeafLayer = maxRouterLayer + 1
        val parentIdsWithLeaves = leavesByParent.keys.toList()
        val groupWidths = parentIdsWithLeaves.map { pid ->
            val count = leavesByParent[pid]?.size ?: 0
            minOf(colsPerParent, count).coerceAtLeast(1) * nodeSpacingX
        }
        val groupGap = 50f
        val totalSpan = groupWidths.sum() + (groupWidths.size - 1).coerceAtLeast(0) * groupGap
        var cursorAcross = -totalSpan / 2f

        parentIdsWithLeaves.forEachIndexed { gIdx, pid ->
            val groupDevs = leavesByParent[pid].orEmpty()
            val gWidth = groupWidths[gIdx]
            val groupCenter = cursorAcross + gWidth / 2f
            val parentNode = nodes.firstOrNull { it.id == pid }
            val parentMinTierY = (parentNode?.let { if (horizontal) it.x * sign else it.y * sign } ?: (-260f + maxRouterLayer * tierStep))
            val startTierY = maxOf(-260f + baseLeafLayer * tierStep, parentMinTierY + leafRowStep + 35f)

            val cols = minOf(colsPerParent, groupDevs.size).coerceAtLeast(1)
            groupDevs.forEachIndexed { idx, d ->
                val row = idx / cols
                val col = idx % cols
                val rowCount = minOf(cols, groupDevs.size - row * cols)
                val across = groupCenter + (col - (rowCount - 1) / 2f) * nodeSpacingX
                val tier = startTierY + row * leafRowStep
                val (nx, ny) = pos(across, tier)
                val title = d.hostname.ifBlank { d.ipAddress }
                val brand = d.brand.ifBlank { unknownBrandLabel }
                nodes += TopoNodeData(
                    id = d.ipAddress,
                    label = title,
                    sub = "${d.ipAddress} · $brand",
                    role = TopoRole.DEVICE,
                    layer = baseLeafLayer + row,
                    x = nx,
                    y = ny,
                    parentId = pid,
                    device = d
                )
            }
            cursorAcross += gWidth + groupGap
        }

        val upstreamDetected = chain.size > 1
        return TopologyGraphResult(
            nodes = nodes,
            routerChain = effectiveChain,
            upstreamDetected = upstreamDetected
        )
    }
}
