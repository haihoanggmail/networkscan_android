package com.example.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object SpeedMath {
    /**
     * Exact port of Core/SpeedMath.cs TrimmedSliceMean:
     * Combines sliding throughput samples over [t0, t1], trims top 10% and bottom 20%, returns Mbps.
     */
    fun trimmedSliceMean(samples: List<Pair<Double, Long>>, t0: Double, t1: Double): Double {
        if (samples.isEmpty() || t1 <= t0) return 0.0
        val win = 0.25
        val rates = mutableListOf<Double>()
        var t = t0 + win
        while (t <= t1 + 1e-9) {
            val bytes = samples
                .filter { it.first >= t - win && it.first <= t }
                .sumOf { it.second }
            if (bytes > 0) {
                rates.add(bytes * 8.0 / win / 1_000_000.0)
            }
            t += 0.125
        }
        if (rates.isEmpty()) {
            val totalBytes = samples.filter { it.first >= t0 && it.first <= t1 }.sumOf { it.second }
            return totalBytes * 8.0 / max(0.001, t1 - t0) / 1_000_000.0
        }
        rates.sort()
        val n = rates.size
        val lo = min(n - 1, (n * 0.20).toInt())
        val hi = max(lo + 1, n - ceil(n * 0.10).toInt())
        var sum = 0.0
        for (i in lo until hi) sum += rates[i]
        return sum / (hi - lo)
    }

    fun medianAndJitter(rtts: List<Double>): Pair<Double, Double> {
        if (rtts.isEmpty()) return 0.0 to 0.0
        val sorted = rtts.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2]
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        var jitter = 0.0
        if (rtts.size > 1) {
            var diffSum = 0.0
            for (i in 1 until rtts.size) {
                diffSum += abs(rtts[i] - rtts[i - 1])
            }
            jitter = diffSum / (rtts.size - 1)
        }
        return median to jitter
    }

    fun bufferbloatGrade(bloatMs: Double): String {
        if (bloatMs < 0) return "--"
        return when {
            bloatMs < 5 -> "A+"
            bloatMs < 30 -> "A"
            bloatMs < 60 -> "B"
            bloatMs < 200 -> "C"
            bloatMs < 400 -> "D"
            else -> "F"
        }
    }
}
