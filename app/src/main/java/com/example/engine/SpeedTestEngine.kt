package com.example.engine

import android.content.Context
import com.example.R
import com.example.core.AppInfo
import com.example.core.SpeedMath
import com.example.model.SpeedResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

data class SpeedProgress(
    val phase: String,
    val liveMbps: Double = 0.0,
    val livePingMs: Double = 0.0,
    val fraction: Float = 0f
)

object SpeedTestEngine {
    suspend fun runCloudflareTest(
        context: Context,
        ssid: String,
        rssi: Int,
        onProgress: suspend (SpeedProgress) -> Unit
    ): SpeedResult = withContext(Dispatchers.IO) {
        onProgress(SpeedProgress(context.getString(R.string.speed_phase_ping), fraction = 0.05f))
        val idleRtts = mutableListOf<Double>()
        repeat(10) { i ->
            measureHttpTracePing()?.let { idleRtts += it }
            val (med, _) = SpeedMath.medianAndJitter(idleRtts)
            onProgress(
                SpeedProgress(
                    context.getString(R.string.speed_phase_ping_step, i + 1, 10),
                    livePingMs = med,
                    fraction = 0.05f + i * 0.01f
                )
            )
            delay(60)
        }
        val (idlePing, jitter) = SpeedMath.medianAndJitter(idleRtts)

        onProgress(SpeedProgress(context.getString(R.string.speed_phase_download), livePingMs = idlePing, fraction = 0.18f))
        val downSamples = Collections.synchronizedList(mutableListOf<Pair<Double, Long>>())
        val loadedDownRtts = Collections.synchronizedList(mutableListOf<Double>())
        val downStartNs = System.nanoTime()
        val downDurationSec = 6.0

        coroutineScope {
            val probeJob = async {
                while ((System.nanoTime() - downStartNs) / 1e9 < downDurationSec && currentCoroutineContext().isActive) {
                    measureHttpTracePing()?.let { loadedDownRtts += it }
                    delay(350)
                }
            }
            val streams = (0 until 3).map {
                async {
                    while ((System.nanoTime() - downStartNs) / 1e9 < downDurationSec && currentCoroutineContext().isActive) {
                        try {
                            val conn = (URL("https://speed.cloudflare.com/__down?bytes=10000000").openConnection() as HttpURLConnection).apply {
                                connectTimeout = 4000
                                readTimeout = 4000
                                setRequestProperty("User-Agent", AppInfo.USER_AGENT)
                            }
                            conn.inputStream.use { stream ->
                                val buf = ByteArray(16384)
                                while ((System.nanoTime() - downStartNs) / 1e9 < downDurationSec) {
                                    val n = stream.read(buf)
                                    if (n <= 0) break
                                    val t = (System.nanoTime() - downStartNs) / 1e9
                                    downSamples.add(t to n.toLong())
                                }
                            }
                            conn.disconnect()
                        } catch (_: Exception) {
                            break
                        }
                    }
                }
            }
            val monitorJob = async {
                while ((System.nanoTime() - downStartNs) / 1e9 < downDurationSec && currentCoroutineContext().isActive) {
                    val nowSec = (System.nanoTime() - downStartNs) / 1e9
                    val liveMbps = SpeedMath.trimmedSliceMean(downSamples.toList(), (nowSec - 1.2).coerceAtLeast(0.0), nowSec)
                    val p = (0.18f + (nowSec / downDurationSec).toFloat() * 0.38f).coerceIn(0.18f, 0.56f)
                    onProgress(SpeedProgress(context.getString(R.string.speed_phase_download), liveMbps = liveMbps, livePingMs = idlePing, fraction = p))
                    delay(200)
                }
            }
            streams.awaitAll()
            probeJob.cancel()
            monitorJob.cancel()
        }
        val downMbps = SpeedMath.trimmedSliceMean(downSamples.toList(), 0.5, downDurationSec)

        onProgress(SpeedProgress(context.getString(R.string.speed_phase_upload), liveMbps = 0.0, livePingMs = idlePing, fraction = 0.58f))
        val upSamples = Collections.synchronizedList(mutableListOf<Pair<Double, Long>>())
        val loadedUpRtts = Collections.synchronizedList(mutableListOf<Double>())
        val upStartNs = System.nanoTime()
        val upDurationSec = 5.0
        val payload = ByteArray(262_144) { 0x48 }

        coroutineScope {
            val probeJob = async {
                while ((System.nanoTime() - upStartNs) / 1e9 < upDurationSec && currentCoroutineContext().isActive) {
                    measureHttpTracePing()?.let { loadedUpRtts += it }
                    delay(350)
                }
            }
            val streams = (0 until 2).map {
                async {
                    while ((System.nanoTime() - upStartNs) / 1e9 < upDurationSec && currentCoroutineContext().isActive) {
                        try {
                            val conn = (URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                doOutput = true
                                connectTimeout = 4000
                                readTimeout = 4000
                                setFixedLengthStreamingMode(payload.size)
                                setRequestProperty("Content-Type", "application/octet-stream")
                                setRequestProperty("User-Agent", AppInfo.USER_AGENT)
                            }
                            conn.outputStream.use { os ->
                                os.write(payload)
                                os.flush()
                            }
                            val code = conn.responseCode
                            conn.disconnect()
                            if (code in 200..299) {
                                val t = (System.nanoTime() - upStartNs) / 1e9
                                upSamples.add(t to payload.size.toLong())
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                }
            }
            val monitorJob = async {
                while ((System.nanoTime() - upStartNs) / 1e9 < upDurationSec && currentCoroutineContext().isActive) {
                    val nowSec = (System.nanoTime() - upStartNs) / 1e9
                    val liveMbps = SpeedMath.trimmedSliceMean(upSamples.toList(), (nowSec - 1.2).coerceAtLeast(0.0), nowSec)
                    val p = (0.58f + (nowSec / upDurationSec).toFloat() * 0.38f).coerceIn(0.58f, 0.96f)
                    onProgress(SpeedProgress(context.getString(R.string.speed_phase_upload), liveMbps = liveMbps, livePingMs = idlePing, fraction = p))
                    delay(200)
                }
            }
            streams.awaitAll()
            probeJob.cancel()
            monitorJob.cancel()
        }
        val upMbps = SpeedMath.trimmedSliceMean(upSamples.toList(), 0.4, upDurationSec)

        val (loadedDownMed, _) = SpeedMath.medianAndJitter(loadedDownRtts.toList())
        val (loadedUpMed, _) = SpeedMath.medianAndJitter(loadedUpRtts.toList())
        val maxLoaded = maxOf(loadedDownMed, loadedUpMed)
        val bloat = if (idlePing > 0 && maxLoaded > 0) (maxLoaded - idlePing).coerceAtLeast(0.0) else -1.0
        val grade = SpeedMath.bufferbloatGrade(bloat)

        onProgress(SpeedProgress(context.getString(R.string.speed_phase_done), liveMbps = downMbps, livePingMs = idlePing, fraction = 1f))
        SpeedResult(
            timeMillis = System.currentTimeMillis(),
            downMbps = downMbps,
            upMbps = upMbps,
            pingMs = idlePing,
            jitterMs = jitter,
            loadedDownPingMs = loadedDownMed,
            loadedUpPingMs = loadedUpMed,
            bloatMs = bloat,
            grade = grade,
            ssid = ssid,
            rssi = rssi,
            server = "Cloudflare Edge"
        )
    }

    private fun measureHttpTracePing(): Double? {
        return try {
            val t0 = System.nanoTime()
            val conn = (URL("https://speed.cloudflare.com/cdn-cgi/trace").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
                setRequestProperty("User-Agent", AppInfo.USER_AGENT)
            }
            conn.inputStream.use { s: InputStream -> s.read(ByteArray(512)) }
            conn.disconnect()
            (System.nanoTime() - t0) / 1_000_000.0
        } catch (_: Exception) {
            null
        }
    }
}
