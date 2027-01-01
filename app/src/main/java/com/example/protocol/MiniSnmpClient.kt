package com.example.protocol

import com.example.core.NetworkUtils
import com.example.model.SnmpExtendedInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.random.Random

object MiniSnmpClient {
    const val OID_SYS_DESCR = "1.3.6.1.2.1.1.1.0"
    const val OID_SYS_UPTIME = "1.3.6.1.2.1.1.3.0"
    const val OID_SYS_NAME = "1.3.6.1.2.1.1.5.0"
    const val OID_IF_PHYS_ADDR_1 = "1.3.6.1.2.1.2.2.1.6.1"
    const val OID_IF_PHYS_ADDR_2 = "1.3.6.1.2.1.2.2.1.6.2"
    const val OID_DOT1D_BRIDGE_MAC = "1.3.6.1.2.1.17.1.1.0"
    const val OID_HR_CPU_LOAD = "1.3.6.1.2.1.25.3.3.1.2.1"
    const val OID_HR_MEM_TOTAL = "1.3.6.1.2.1.25.2.2.0"

    suspend fun query(ip: String, community: String = "public", timeoutMs: Int = 2200): SnmpExtendedInfo =
        withContext(Dispatchers.IO) {
            try {
                val oids = listOf(
                    OID_SYS_DESCR,
                    OID_SYS_NAME,
                    OID_SYS_UPTIME,
                    OID_DOT1D_BRIDGE_MAC,
                    OID_IF_PHYS_ADDR_1,
                    OID_HR_CPU_LOAD,
                    OID_HR_MEM_TOTAL
                )
                val packetBytes = buildSnmpGet(oids, community, version = 1, requestId = Random.nextInt(1, 65000))
                val respData = DatagramSocket().use { sock ->
                    sock.soTimeout = timeoutMs
                    val addr = InetAddress.getByName(ip)
                    sock.send(DatagramPacket(packetBytes, packetBytes.size, addr, 161))
                    val buf = ByteArray(4096)
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    pkt.data.copyOf(pkt.length)
                }
                val map = parseSnmpResponse(respData)
                if (map.isEmpty()) return@withContext SnmpExtendedInfo(isSuccess = false)
                val uptimeTicks = (map[OID_SYS_UPTIME] as? Number)?.toLong()
                val cpu = (map[OID_HR_CPU_LOAD] as? Number)?.toInt() ?: -1
                val memKb = (map[OID_HR_MEM_TOTAL] as? Number)?.toLong() ?: -1L
                val mac = extractMac(map[OID_DOT1D_BRIDGE_MAC]) ?: extractMac(map[OID_IF_PHYS_ADDR_1])
                SnmpExtendedInfo(
                    isSuccess = true,
                    sysDescr = map[OID_SYS_DESCR]?.let { decodeText(it) } ?: "N/A",
                    sysName = map[OID_SYS_NAME]?.let { decodeText(it) } ?: "N/A",
                    uptime = formatUptime(uptimeTicks),
                    cpuLoad = cpu,
                    ramTotalMb = if (memKb > 0) (memKb / 1024L).toInt() else -1,
                    macAddress = mac
                )
            } catch (_: Exception) {
                SnmpExtendedInfo(isSuccess = false)
            }
        }

    suspend fun queryMac(ip: String, community: String = "public", timeoutMs: Int = 1100): String? =
        withContext(Dispatchers.IO) {
            try {
                val oids = listOf(OID_DOT1D_BRIDGE_MAC, OID_IF_PHYS_ADDR_1, OID_IF_PHYS_ADDR_2)
                val packetBytes = buildSnmpGet(oids, community, version = 1, requestId = Random.nextInt(1, 65000))
                val respData = DatagramSocket().use { sock ->
                    sock.soTimeout = timeoutMs
                    sock.send(DatagramPacket(packetBytes, packetBytes.size, InetAddress.getByName(ip), 161))
                    val buf = ByteArray(2048)
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    pkt.data.copyOf(pkt.length)
                }
                val map = parseSnmpResponse(respData)
                extractMac(map[OID_DOT1D_BRIDGE_MAC])
                    ?: extractMac(map[OID_IF_PHYS_ADDR_1])
                    ?: extractMac(map[OID_IF_PHYS_ADDR_2])
            } catch (_: Exception) {
                null
            }
        }

    private fun decodeText(v: Any): String = when (v) {
        is ByteArray -> String(v, Charsets.UTF_8).trim()
        else -> v.toString().trim()
    }

    private fun extractMac(v: Any?): String? {
        val bytes = v as? ByteArray ?: return null
        if (bytes.size != 6) return null
        if (bytes.all { it.toInt() == 0 } || bytes.all { (it.toInt() and 0xFF) == 0xFF }) return null
        return NetworkUtils.formatMac(bytes.joinToString(":") { String.format("%02X", it.toInt() and 0xFF) })
    }

    private fun formatUptime(ticks: Long?): String {
        if (ticks == null || ticks < 0) return "N/A"
        val totalSec = ticks / 100L
        val days = totalSec / 86400
        val hours = (totalSec % 86400) / 3600
        val mins = (totalSec % 3600) / 60
        return "${days}d ${hours}h ${mins}m"
    }

    private fun berLength(n: Int): ByteArray {
        if (n < 0x80) return byteArrayOf(n.toByte())
        val bytes = mutableListOf<Byte>()
        var tmp = n
        while (tmp > 0) {
            bytes.add(0, (tmp and 0xFF).toByte())
            tmp = tmp shr 8
        }
        bytes.add(0, (0x80 or bytes.size).toByte())
        return bytes.toByteArray()
    }

    private fun berTlv(tag: Int, value: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        out.write(berLength(value.size))
        out.write(value)
        return out.toByteArray()
    }

    private fun berInt(n: Int): ByteArray {
        val bytes = mutableListOf<Byte>()
        if (n == 0) {
            bytes.add(0)
        } else {
            var tmp = n
            while (tmp != 0 && tmp != -1) {
                bytes.add(0, (tmp and 0xFF).toByte())
                tmp = tmp shr 8
            }
            if (n > 0 && (bytes[0].toInt() and 0x80) != 0) bytes.add(0, 0)
        }
        return berTlv(0x02, bytes.toByteArray())
    }

    private fun berOid(oidStr: String): ByteArray {
        val parts = oidStr.trim('.').split('.').map { it.toInt() }
        val out = ByteArrayOutputStream()
        out.write(parts[0] * 40 + parts[1])
        for (i in 2 until parts.size) {
            var p = parts[i]
            if (p == 0) {
                out.write(0)
                continue
            }
            val chunk = mutableListOf<Byte>()
            while (p > 0) {
                chunk.add(0, (p and 0x7F).toByte())
                p = p shr 7
            }
            for (c in 0 until chunk.size - 1) {
                chunk[c] = (chunk[c].toInt() or 0x80).toByte()
            }
            out.write(chunk.toByteArray())
        }
        return berTlv(0x06, out.toByteArray())
    }

    private fun berSequence(vararg chunks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (c in chunks) out.write(c)
        return berTlv(0x30, out.toByteArray())
    }

    private fun buildSnmpGet(oids: List<String>, community: String, version: Int, requestId: Int): ByteArray {
        val nullTlv = byteArrayOf(0x05, 0x00)
        val varbinds = berSequence(*oids.map { berSequence(berOid(it), nullTlv) }.toTypedArray())
        val pduBody = ByteArrayOutputStream().apply {
            write(berInt(requestId))
            write(berInt(0))
            write(berInt(0))
            write(varbinds)
        }.toByteArray()
        val pdu = berTlv(0xA0, pduBody)
        return berSequence(berInt(version), berTlv(0x04, community.toByteArray(Charsets.US_ASCII)), pdu)
    }

    private class Cursor(val data: ByteArray, var idx: Int = 0) {
        fun readTlv(): Pair<Int, ByteArray> {
            val tag = data[idx++].toInt() and 0xFF
            val first = data[idx++].toInt() and 0xFF
            val len = if ((first and 0x80) == 0) {
                first
            } else {
                val n = first and 0x7F
                var l = 0
                repeat(n) { l = (l shl 8) or (data[idx++].toInt() and 0xFF) }
                l
            }
            val valBytes = data.copyOfRange(idx, (idx + len).coerceAtMost(data.size))
            idx += len
            return tag to valBytes
        }
    }

    private fun decodeOid(value: ByteArray): String {
        if (value.isEmpty()) return ""
        val parts = mutableListOf<Int>()
        val first = value[0].toInt() and 0xFF
        parts.add(first / 40)
        parts.add(first % 40)
        var n = 0
        for (i in 1 until value.size) {
            val b = value[i].toInt() and 0xFF
            n = (n shl 7) or (b and 0x7F)
            if ((b and 0x80) == 0) {
                parts.add(n)
                n = 0
            }
        }
        return parts.joinToString(".")
    }

    private fun parseSnmpResponse(data: ByteArray): Map<String, Any> {
        val map = mutableMapOf<String, Any>()
        try {
            val (_, msgBody) = Cursor(data).readTlv()
            val mc = Cursor(msgBody)
            mc.readTlv() // version
            mc.readTlv() // community
            val (_, pduBody) = mc.readTlv()
            val pc = Cursor(pduBody)
            pc.readTlv() // reqId
            pc.readTlv() // errStatus
            pc.readTlv() // errIndex
            val (_, varbindsBody) = pc.readTlv()
            val vc = Cursor(varbindsBody)
            while (vc.idx < varbindsBody.size) {
                val (_, vbBody) = vc.readTlv()
                val vbc = Cursor(vbBody)
                val (_, oidBytes) = vbc.readTlv()
                val (valTag, valBytes) = vbc.readTlv()
                val oid = decodeOid(oidBytes)
                when (valTag) {
                    0x02, 0x41, 0x42, 0x43, 0x46 -> {
                        var v = 0L
                        for (b in valBytes) v = (v shl 8) or (b.toLong() and 0xFF)
                        map[oid] = v
                    }
                    0x04 -> map[oid] = valBytes
                }
            }
        } catch (_: Exception) {
        }
        return map
    }
}
