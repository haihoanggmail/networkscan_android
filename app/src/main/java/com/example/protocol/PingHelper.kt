package com.example.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class PingGroup {
    LAN_SCAN,
    MONITOR,
    TRACE,
    GENERAL
}

data class PingResult(
    val isAlive: Boolean,
    val ttl: Int? = null,
    val rttMs: Double? = null
)

object PingHelper {
    private val ttlRegex = Regex("""ttl=(\d+)""", RegexOption.IGNORE_CASE)
    private val timeRegex = Regex("""time=([0-9.]+)\s*ms""", RegexOption.IGNORE_CASE)
    private val activeProcesses = ConcurrentHashMap<PingGroup, MutableSet<Process>>()
    private val icmpSem = Semaphore(12)

    private fun groupSet(group: PingGroup): MutableSet<Process> =
        activeProcesses.getOrPut(group) { ConcurrentHashMap.newKeySet<Process>() }

    fun cancelProcesses(group: PingGroup) {
        val set = activeProcesses[group] ?: return
        val it = set.iterator()
        while (it.hasNext()) {
            val proc = it.next()
            runCatching { proc.destroyForcibly() }
            it.remove()
        }
    }

    fun cancelAllActiveProcesses() {
        PingGroup.entries.forEach { cancelProcesses(it) }
    }

    /**
     * Parallel alive probe for LAN sweeps: fires throttled ICMP ping alongside common TCP
     * handshake probes (80, 443, 445, 22, 139) and returns on the FIRST success, cancelling siblings.
     */
    suspend fun ping(
        ipAddress: String,
        timeoutMs: Int = 500,
        group: PingGroup = PingGroup.GENERAL
    ): PingResult = withContext(Dispatchers.IO) {
        val winner = CompletableDeferred<PingResult>()
        val res = withTimeoutOrNull(timeoutMs.toLong() + 350L) {
            coroutineScope {
                val jobs = mutableListOf<Job>()

                jobs += launch {
                    val icmp = tryIcmpPing(ipAddress, timeoutMs, group)
                    if (icmp.isAlive) {
                        winner.complete(icmp)
                    }
                }

                for (port in intArrayOf(80, 443, 445, 22, 139)) {
                    jobs += launch {
                        val t0 = System.nanoTime()
                        val open = tryTcpConnect(ipAddress, port, minOf(timeoutMs, 320))
                        if (open) {
                            val rtt = (System.nanoTime() - t0) / 1_000_000.0
                            winner.complete(PingResult(isAlive = true, ttl = null, rttMs = rtt))
                        }
                    }
                }

                val watcher = launch {
                    jobs.forEach { it.join() }
                    winner.complete(PingResult(isAlive = false))
                }

                val found = winner.await()
                watcher.cancel()
                jobs.forEach { it.cancel() }
                found
            }
        }
        res ?: PingResult(isAlive = false)
    }

    /**
     * Pure ICMP ping returning TTL + RTT when reachable via ICMP (used for OS fingerprinting & NetProbe).
     */
    suspend fun pingIcmpOnly(
        ipAddress: String,
        timeoutMs: Int = 800,
        group: PingGroup = PingGroup.GENERAL
    ): PingResult = withContext(Dispatchers.IO) {
        tryIcmpPing(ipAddress, timeoutMs, group)
    }

    private suspend fun tryIcmpPing(ipAddress: String, timeoutMs: Int, group: PingGroup): PingResult {
        val procSet = groupSet(group)
        icmpSem.withPermit {
            var proc: Process? = null
            try {
                val sec = ((timeoutMs + 999) / 1000).coerceAtLeast(1)
                val pb = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", sec.toString(), ipAddress)
                    .redirectErrorStream(true)
                proc = pb.start()
                procSet.add(proc)
                val finished = proc.waitFor((timeoutMs + 300).toLong(), TimeUnit.MILLISECONDS)
                if (finished) {
                    val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
                    if (proc.exitValue() == 0) {
                        val ttl = ttlRegex.find(out)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        val rtt = timeRegex.find(out)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                        return PingResult(isAlive = true, ttl = ttl, rttMs = rtt)
                    }
                } else {
                    proc.destroyForcibly()
                }
            } catch (ce: CancellationException) {
                proc?.destroyForcibly()
                throw ce
            } catch (_: Exception) {
            } finally {
                if (proc != null) procSet.remove(proc)
            }
        }

        // Fallback if /system/bin/ping is unavailable or permission-restricted
        return try {
            val t0 = System.nanoTime()
            val ok = InetAddress.getByName(ipAddress).isReachable(minOf(timeoutMs, 350))
            val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
            if (ok) PingResult(isAlive = true, ttl = null, rttMs = elapsedMs) else PingResult(isAlive = false)
        } catch (_: Exception) {
            PingResult(isAlive = false)
        }
    }

    private fun tryTcpConnect(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Executes /system/bin/ping with specified TTL for local router hop discovery.
     */
    fun pingWithTtlRaw(
        targetIp: String,
        ttl: Int,
        timeoutMs: Int = 900,
        group: PingGroup = PingGroup.TRACE
    ): String {
        val procSet = groupSet(group)
        var proc: Process? = null
        return try {
            val sec = ((timeoutMs + 999) / 1000).coerceAtLeast(1)
            val pb = ProcessBuilder(
                "/system/bin/ping",
                "-c", "1",
                "-t", ttl.toString(),
                "-W", sec.toString(),
                targetIp
            ).redirectErrorStream(true)
            proc = pb.start()
            procSet.add(proc)
            val done = proc.waitFor((timeoutMs + 350).toLong(), TimeUnit.MILLISECONDS)
            val text = if (done) {
                BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            } else {
                proc.destroyForcibly()
                ""
            }
            text
        } catch (_: Exception) {
            ""
        } finally {
            if (proc != null) procSet.remove(proc)
        }
    }
}
