package com.example.engine

import android.content.Context
import android.net.wifi.WifiManager
import com.example.R
import com.example.core.AppLogger
import com.example.core.Constants
import com.example.core.DeviceClassifier
import com.example.core.DiscoveryHints
import com.example.core.NetworkUtils
import com.example.core.VendorInference
import com.example.model.DeviceInfo
import com.example.model.MacSource
import com.example.model.ScanMode
import com.example.protocol.MdnsDiscovery
import com.example.protocol.MiniSnmpClient
import com.example.protocol.NbnsDiscovery
import com.example.protocol.NbnsInfo
import com.example.protocol.OnvifCameraInfo
import com.example.protocol.OnvifDiscovery
import com.example.protocol.PingGroup
import com.example.protocol.PingHelper
import com.example.protocol.SadpDiscovery
import com.example.protocol.SocketProbe
import com.example.protocol.SsdpDiscovery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

data class LanScanProgress(
    val completed: Int,
    val total: Int,
    val message: String,
    val fraction: Float = 0f,
    val phase: Int = 1
)

object LanScanEngine {
    suspend fun scanRange(
        context: Context,
        ips: List<String>,
        mode: ScanMode,
        gatewayIp: String,
        includeArpOffline: Boolean = false,
        onDeviceFound: suspend (DeviceInfo) -> Unit,
        onProgress: suspend (LanScanProgress) -> Unit
    ): List<DeviceInfo> = withContext(Dispatchers.IO) {
        DeviceClassifier.ensureLoaded(context)
        val total = ips.size.coerceAtLeast(1)
        val doneCount = AtomicInteger(0)

        val mdnsMap = mutableMapOf<String, String>()
        val ssdpMap = mutableMapOf<String, com.example.protocol.SsdpItem>()
        val nbnsMap = mutableMapOf<String, NbnsInfo>()
        val sadpMap = mutableMapOf<String, com.example.protocol.SadpCameraInfo>()
        val onvifMap = mutableMapOf<String, OnvifCameraInfo>()

        try {
            // Stage 1: Multicast/broadcast discovery with strict MulticastLock scoping
            onProgress(
                LanScanProgress(
                    completed = 0,
                    total = total,
                    message = context.getString(R.string.scan_phase1_multicast),
                    fraction = 0.03f,
                    phase = 1
                )
            )
            val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = runCatching {
                wifiMgr?.createMulticastLock("hachihi_lan_discovery")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.getOrNull()

            try {
                coroutineScope {
                    val mdnsJob = async { MdnsDiscovery.bulkDiscover(1100) }
                    val ssdpJob = async { SsdpDiscovery.discover(1100) }
                    val sadpJob = async { SadpDiscovery.discover(1100) }
                    val onvifJob = async { OnvifDiscovery.discover(1100) }
                    val nbnsJob = async {
                        if (ips.size <= 1024) NbnsDiscovery.bulkDiscover(ips, 1100) else emptyMap()
                    }
                    mdnsMap.putAll(mdnsJob.await())
                    ssdpMap.putAll(ssdpJob.await())
                    sadpJob.await().forEach { sadpMap[it.ip] = it }
                    onvifMap.putAll(onvifJob.await())
                    nbnsMap.putAll(nbnsJob.await())
                }
            } finally {
                runCatching {
                    if (multicastLock != null && multicastLock.isHeld) multicastLock.release()
                }
            }

            // Stage 2: Parallel ICMP + TCP alive sweep (phase 1: 0.05 -> 0.55)
            val sweepSem = Semaphore(if (ips.size > 512) 48 else 32)
            val aliveHosts = mutableMapOf<String, Pair<Int?, Double?>>()
            val aliveMutex = Mutex()
            val sweepTimeout = if (ips.size > 512) 320 else 450

            coroutineScope {
                ips.map { ip ->
                    async {
                        sweepSem.withPermit {
                            val res = PingHelper.ping(ip, timeoutMs = sweepTimeout, group = PingGroup.LAN_SCAN)
                            val isAlive = res.isAlive ||
                                mdnsMap.containsKey(ip) ||
                                ssdpMap.containsKey(ip) ||
                                sadpMap.containsKey(ip) ||
                                onvifMap.containsKey(ip) ||
                                nbnsMap.containsKey(ip) ||
                                ip == gatewayIp
                            if (isAlive) {
                                aliveMutex.withLock {
                                    aliveHosts[ip] = res.ttl to res.rttMs
                                }
                            }
                            val c = doneCount.incrementAndGet()
                            if (c == total || c % 12 == 0) {
                                val frac = 0.05f + 0.50f * (c.toFloat() / total.toFloat())
                                onProgress(
                                    LanScanProgress(
                                        completed = c,
                                        total = total,
                                        message = context.getString(R.string.scan_phase1_sweep, c, total),
                                        fraction = frac.coerceIn(0f, 0.55f),
                                        phase = 1
                                    )
                                )
                            }
                        }
                    }
                }.awaitAll()
            }

            val arpMap = NetworkUtils.readArpTableBestEffort()
            if (includeArpOffline) {
                for ((ip, _) in arpMap) {
                    if (ip in ips && !aliveHosts.containsKey(ip)) {
                        aliveHosts[ip] = null to null
                    }
                }
            }

            // Stage 3: Probe active hosts (phase 2: 0.55 -> 1.0)
            val portsToCheck = if (mode == ScanMode.Deep) Constants.FULL_PORTS else Constants.QUICK_PORTS
            val probeSem = Semaphore(16)
            val results = mutableListOf<DeviceInfo>()
            val resultsMutex = Mutex()
            val activeList = aliveHosts.keys.sortedBy { NetworkUtils.ipv4ToLong(it) }
            val activeTotal = activeList.size.coerceAtLeast(1)
            val probedCount = AtomicInteger(0)

            coroutineScope {
                activeList.mapIndexed { idx, ip ->
                    async {
                        probeSem.withPermit {
                            val (ttl, rtt) = aliveHosts[ip] ?: (null to null)
                            val nbnsInfo = nbnsMap[ip]
                            val hints = DiscoveryHints(
                                mdns = mdnsMap[ip],
                                ssdp = ssdpMap[ip]?.server,
                                nbns = nbnsInfo?.name,
                                ssdpLocation = ssdpMap[ip]?.location
                            )
                            val openPorts = mutableListOf<Int>()
                            for (p in portsToCheck) {
                                if (SocketProbe.isPortOpen(ip, p, timeoutMs = if (mode == ScanMode.Deep) 220 else 180)) {
                                    openPorts += p
                                }
                            }

                            // In Deep mode, probe SNMP MAC if UDP/161 or SNMP port open or router/gateway
                            val snmpMac = if (mode == ScanMode.Deep && (161 in openPorts || ip == gatewayIp)) {
                                MiniSnmpClient.queryMac(ip)?.takeIf { isValidNonZeroMac(it) }
                            } else null

                            val sadp = sadpMap[ip]
                            val sadpMac = sadp?.mac?.takeIf { isValidNonZeroMac(it) }
                            val nbnsMac = nbnsInfo?.mac?.takeIf { isValidNonZeroMac(it) }
                            val arpMac = arpMap[ip]?.takeIf { isValidNonZeroMac(it) }

                            // Priority: sadp > snmp > nbns > arp > none
                            val (mac, macSource) = when {
                                sadpMac != null -> sadpMac to MacSource.SADP
                                snmpMac != null -> snmpMac to MacSource.SNMP
                                nbnsMac != null -> nbnsMac to MacSource.NBNS
                                arpMac != null -> arpMac to MacSource.ARP
                                else -> "" to MacSource.NONE
                            }

                            var hostname = listOfNotNull(
                                nbnsInfo?.name,
                                mdnsMap[ip],
                                if (mode == ScanMode.Deep) MdnsDiscovery.reverseLookup(ip).takeIf { it.isNotBlank() } else null
                            ).firstOrNull { it.isNotBlank() } ?: ""

                            val upnpMeta = if (!hints.ssdpLocation.isNullOrBlank()) {
                                SsdpDiscovery.fetchUpnpXml(hints.ssdpLocation)
                            } else null

                            if (hostname.isBlank() && !upnpMeta?.friendlyName.isNullOrBlank()) {
                                hostname = upnpMeta!!.friendlyName
                            }

                            var webTitle = ""
                            var httpServer = ""
                            var httpRealm = ""
                            val webPort = openPorts.firstOrNull { it in listOf(443, 8443, 80, 8080, 8000, 5000, 5001) }
                            if (webPort != null) {
                                val banner = SocketProbe.grabHttpBanner(ip, webPort)
                                webTitle = banner.title
                                httpServer = banner.server
                                httpRealm = banner.realm
                            }

                            // Skip OUI lookup when MAC is absent or locally administered random MAC
                            val isRandom = mac.isNotBlank() && NetworkUtils.isRandomMac(mac)
                            var brand = if (mac.isNotBlank() && !isRandom) DeviceClassifier.lookupVendorByMac(mac) else ""
                            var brandInferred = false
                            var hintSource = ""
                            var osGuess = DeviceClassifier.guessOsByTtl(ttl)
                            var inferredType: String? = null

                            if (brand.isBlank()) {
                                val names = listOfNotNull(
                                    nbnsInfo?.name?.let { "NetBIOS" to it },
                                    mdnsMap[ip]?.let { "mDNS" to it },
                                    upnpMeta?.friendlyName?.takeIf { it.isNotBlank() }?.let { "UPnP" to it },
                                    hostname.takeIf { it.isNotBlank() }?.let { "Hostname" to it }
                                )
                                val banners = listOfNotNull(
                                    upnpMeta?.modelName?.takeIf { it.isNotBlank() }?.let { "UPnP" to it },
                                    ssdpMap[ip]?.server?.takeIf { it.isNotBlank() }?.let { "SSDP" to it },
                                    httpServer.takeIf { it.isNotBlank() }?.let { "HTTP" to it },
                                    httpRealm.takeIf { it.isNotBlank() }?.let { "HTTP" to it },
                                    webTitle.takeIf { it.isNotBlank() }?.let { "HTTP" to it }
                                )
                                val guess = VendorInference.infer(upnpMeta?.manufacturer, names, banners)
                                if (guess != null) {
                                    if (!guess.brand.isNullOrBlank()) {
                                        brand = guess.brand
                                        brandInferred = true
                                        hintSource = guess.source
                                    }
                                    if (!guess.os.isNullOrBlank() && osGuess.isBlank()) {
                                        osGuess = guess.os
                                    }
                                    inferredType = guess.deviceType
                                }
                            }

                            val onvif = onvifMap[ip]
                            if (sadp != null) {
                                brand = "Hikvision"
                                inferredType = sadp.deviceType
                            } else if (onvif != null) {
                                if (hostname.isBlank() && onvif.name.isNotBlank()) hostname = onvif.name
                                inferredType = "Camera / NVR"
                                if (brand.isBlank() && onvif.hardware.isNotBlank()) {
                                    brand = onvif.hardware
                                    brandInferred = true
                                    hintSource = "ONVIF"
                                }
                            }

                            val isGateway = ip == gatewayIp
                            val deviceType = inferredType ?: DeviceClassifier.classifyDeviceType(
                                brand = brand,
                                hostname = hostname,
                                openPortNumbers = openPorts,
                                webBanner = "$webTitle $httpServer $httpRealm",
                                isGateway = isGateway,
                                mac = mac
                            )
                            val portsStr = if (openPorts.isEmpty()) {
                                ""
                            } else {
                                openPorts.joinToString(", ") { p ->
                                    val nm = Constants.PORT_NAMES[p]
                                    if (nm != null) "$p($nm)" else p.toString()
                                }
                            }
                            val status = if (ttl == null && rtt == null && openPorts.isEmpty() && includeArpOffline && arpMap.containsKey(ip)) {
                                "ARP Cache"
                            } else {
                                "Online"
                            }
                            val pingStr = if (rtt != null) "${rtt.toInt().coerceAtLeast(1)} ms" else if (status == "Online") "< 5 ms" else "N/A"
                            val role = when {
                                isGateway -> "Gateway"
                                deviceType.contains("Router", ignoreCase = true) || deviceType.contains("Access Point", ignoreCase = true) -> "SubRouter"
                                else -> "Client"
                            }

                            val dev = DeviceInfo(
                                stt = idx + 1,
                                status = status,
                                ipAddress = ip,
                                macAddress = mac,
                                macSource = macSource,
                                brand = brand,
                                brandFromInference = brandInferred,
                                brandHintSource = hintSource,
                                deviceType = deviceType,
                                operatingSystem = osGuess,
                                openPorts = portsStr,
                                webTitle = webTitle,
                                hostname = hostname,
                                pingMs = pingStr,
                                parentRouterIp = if (isGateway) "INTERNET_CLOUD" else gatewayIp,
                                topologyRole = role
                            )
                            resultsMutex.withLock {
                                results.add(dev)
                            }
                            onDeviceFound(dev)
                            val pDone = probedCount.incrementAndGet()
                            val frac = 0.55f + 0.45f * (pDone.toFloat() / activeTotal.toFloat())
                            onProgress(
                                LanScanProgress(
                                    completed = pDone,
                                    total = activeTotal,
                                    message = context.getString(R.string.scan_phase2_probe, pDone, activeTotal, ip),
                                    fraction = frac.coerceIn(0.55f, 1f),
                                    phase = 2
                                )
                            )
                        }
                    }
                }.awaitAll()
            }

            results.sortedBy { NetworkUtils.ipv4ToLong(it.ipAddress) }
                .mapIndexed { index, d -> d.copy(stt = index + 1) }
        } catch (ce: CancellationException) {
            AppLogger.info("LAN_SCAN", "Cancelled by user; stopping ping subprocesses")
            PingHelper.cancelProcesses(PingGroup.LAN_SCAN)
            throw ce
        } finally {
            PingHelper.cancelProcesses(PingGroup.LAN_SCAN)
        }
    }

    suspend fun scanCameras(
        context: Context,
        ips: List<String>,
        onProgress: suspend (LanScanProgress) -> Unit
    ): List<DeviceInfo> = withContext(Dispatchers.IO) {
        DeviceClassifier.ensureLoaded(context)
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = runCatching {
            wifiMgr?.createMulticastLock("hachihi_cam_discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        var sadpCameras: Map<String, com.example.protocol.SadpCameraInfo> = emptyMap()
        var onvifCameras: Map<String, OnvifCameraInfo> = emptyMap()
        try {
            coroutineScope {
                val sadpJob = async { SadpDiscovery.discover(1600).associateBy { it.ip } }
                val onvifJob = async { OnvifDiscovery.discover(1500) }
                sadpCameras = sadpJob.await()
                onvifCameras = onvifJob.await()
            }
        } finally {
            runCatching { if (lock != null && lock.isHeld) lock.release() }
        }

        val arpMap = NetworkUtils.readArpTableBestEffort()
        val found = mutableListOf<DeviceInfo>()
        val mutex = Mutex()
        val sem = Semaphore(32)
        val done = AtomicInteger(0)

        coroutineScope {
            ips.map { ip ->
                async {
                    sem.withPermit {
                        val open = mutableListOf<Int>()
                        for (p in Constants.CAMERA_PORTS) {
                            if (SocketProbe.isPortOpen(ip, p, 220)) open += p
                        }
                        val sadp = sadpCameras[ip]
                        val onvif = onvifCameras[ip]
                        val isCam = sadp != null || onvif != null || open.any { it in listOf(554, 8000, 37777, 8899, 8554, 34567) }
                        if (isCam) {
                            val sadpMac = sadp?.mac?.takeIf { isValidNonZeroMac(it) }
                            val arpMac = arpMap[ip]?.takeIf { isValidNonZeroMac(it) }
                            val (mac, macSrc) = when {
                                sadpMac != null -> sadpMac to MacSource.SADP
                                arpMac != null -> arpMac to MacSource.ARP
                                else -> "" to MacSource.NONE
                            }
                            val brand = when {
                                sadp != null -> "Hikvision"
                                37777 in open -> "Dahua"
                                34567 in open -> "XMEye / Xiongmai"
                                mac.isNotBlank() -> DeviceClassifier.lookupVendorByMac(mac).ifBlank { onvif?.hardware.orEmpty().ifBlank { "IP Camera / ONVIF" } }
                                !onvif?.hardware.isNullOrBlank() -> onvif!!.hardware
                                else -> "IP Camera / ONVIF"
                            }
                            val banner = if (80 in open || 8080 in open) {
                                SocketProbe.grabHttpBanner(ip, if (80 in open) 80 else 8080, false)
                            } else null
                            val portsText = open.joinToString(", ") { p ->
                                val nm = Constants.PORT_NAMES[p]
                                if (nm != null) "$p($nm)" else p.toString()
                            }.ifBlank {
                                if (onvif != null) "ONVIF (UDP 3702)" else "SADP (9988)"
                            }
                            mutex.withLock {
                                found += DeviceInfo(
                                    status = "Online",
                                    ipAddress = ip,
                                    macAddress = mac,
                                    macSource = macSrc,
                                    brand = brand,
                                    deviceType = sadp?.deviceType ?: onvif?.name?.takeIf { it.isNotBlank() } ?: "Camera / NVR",
                                    operatingSystem = sadp?.firmware?.takeIf { it.isNotBlank() } ?: "Embedded Camera OS",
                                    openPorts = portsText,
                                    webTitle = banner?.title.orEmpty(),
                                    hostname = onvif?.xAddrs?.takeIf { it.isNotBlank() } ?: "rtsp://$ip:${if (8554 in open) 8554 else 554}/",
                                    pingMs = "Online"
                                )
                            }
                        }
                        val c = done.incrementAndGet()
                        if (c == ips.size || c % 20 == 0) {
                            onProgress(
                                LanScanProgress(
                                    completed = c,
                                    total = ips.size,
                                    message = context.getString(R.string.scan_cameras_progress, c, ips.size),
                                    fraction = c.toFloat() / ips.size.coerceAtLeast(1),
                                    phase = 1
                                )
                            )
                        }
                    }
                }
            }.awaitAll()
        }

        found.sortedBy { NetworkUtils.ipv4ToLong(it.ipAddress) }
            .mapIndexed { idx, d -> d.copy(stt = idx + 1) }
    }

    private fun isValidNonZeroMac(mac: String): Boolean {
        val u = NetworkUtils.formatMac(mac)
        return u.length == 17 && u != "00:00:00:00:00:00"
    }
}
