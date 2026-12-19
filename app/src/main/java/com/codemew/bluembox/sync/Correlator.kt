package com.codemew.bluembox.sync

import kotlin.math.sqrt

/**
 * Finds how much later a signal arrives in [mic] than in [ref] using GCC-PHAT
 * (phase-transform weighted cross-correlation). PHAT whitens the spectrum so the
 * result is a sharp spike even for bass-heavy music in a reverberant room.
 */
object Correlator {

    data class Peak(val offsetSamples: Double, val confidence: Double, val value: Double)

    /**
     * c[s] = sum_n mic[n] * ref[n + s] for s in [0, maxShift].
     * Returns the best shift (sub-sample) among allowed shifts.
     * @param excluded optional shift ranges to ignore (e.g. an already-known direct path).
     */
    fun bestShift(
        mic: FloatArray,
        ref: FloatArray,
        maxShift: Int,
        sampleRate: Int,
        bandLowHz: Double = 150.0,
        bandHighHz: Double = 3800.0,
        excluded: List<IntRange> = emptyList(),
    ): Peak? {
        val n = Fft.nextPow2(mic.size + ref.size)
        val mr = DoubleArray(n); val mi = DoubleArray(n)
        val rr = DoubleArray(n); val ri = DoubleArray(n)
        val micMean = mic.average(); val refMean = ref.average()
        for (i in mic.indices) mr[i] = mic[i] - micMean
        for (i in ref.indices) rr[i] = ref[i] - refMean
        Fft.transform(mr, mi, false)
        Fft.transform(rr, ri, false)
        val lo = (bandLowHz * n / sampleRate).toInt()
        val hi = (bandHighHz * n / sampleRate).toInt().coerceAtMost(n / 2)
        val cr = DoubleArray(n); val ci = DoubleArray(n)
        for (k in 0 until n) {
            val f = if (k <= n / 2) k else n - k
            if (f < lo || f > hi) continue
            // conj(M) * R
            val xr = mr[k] * rr[k] + mi[k] * ri[k]
            val xi = mr[k] * ri[k] - mi[k] * rr[k]
            val mag = sqrt(xr * xr + xi * xi) + 1e-12
            cr[k] = xr / mag; ci[k] = xi / mag
        }
        Fft.transform(cr, ci, true)

        val limit = minOf(maxShift, n - 1)
        var best = -1; var bestV = Double.NEGATIVE_INFINITY
        var sum = 0.0; var sumSq = 0.0; var cnt = 0
        for (s in 0..limit) {
            val v = cr[s]
            sum += v; sumSq += v * v; cnt++
            if (excluded.any { s in it }) continue
            if (v > bestV) { bestV = v; best = s }
        }
        if (best < 0 || cnt < 3) return null
        val mean = sum / cnt
        val std = sqrt((sumSq / cnt - mean * mean).coerceAtLeast(1e-18))
        // Parabolic interpolation for sub-sample precision.
        var frac = 0.0
        if (best in 1 until limit) {
            val a = cr[best - 1]; val b = cr[best]; val c = cr[best + 1]
            val d = a - 2 * b + c
            if (d != 0.0) frac = (0.5 * (a - c) / d).coerceIn(-0.5, 0.5)
        }
        return Peak(best + frac, (bestV - mean) / std, bestV)
    }

    /** Box-filter + decimate. 48 kHz / 6 = 8 kHz is plenty for 0.1 ms timing. */
    fun decimate(src: FloatArray, factor: Int): FloatArray {
        val out = FloatArray(src.size / factor)
        for (i in out.indices) {
            var s = 0f
            val base = i * factor
            for (k in 0 until factor) s += src[base + k]
            out[i] = s / factor
        }
        return out
    }
}
