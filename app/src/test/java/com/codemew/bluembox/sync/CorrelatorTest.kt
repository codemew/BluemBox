package com.codemew.bluembox.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.sin

class CorrelatorTest {
    private val fs = 8000

    /** Music-like reference: a few drifting tones plus noise bursts. */
    private fun reference(len: Int, seed: Long = 7): FloatArray {
        val r = Random(seed)
        return FloatArray(len) { i ->
            val t = i.toDouble() / fs
            (0.3 * sin(2 * PI * 110 * t) + 0.2 * sin(2 * PI * (440 + 30 * sin(t)) * t) +
                (if ((i / 900) % 3 == 0) 0.4 * r.nextGaussian() else 0.05 * r.nextGaussian())).toFloat()
        }
    }

    /** Mic hears ref delayed by [lagSamples] (fractional allowed via linear interp), plus room noise. */
    private fun mic(ref: FloatArray, refStartOffset: Int, len: Int, lagSamples: Double, gain: Float = 1f, noise: Double = 0.05): FloatArray {
        val r = Random(99)
        return FloatArray(len) { n ->
            val p = n + refStartOffset - lagSamples
            val i0 = p.toInt()
            val f = (p - i0).toFloat()
            val v = if (i0 >= 0 && i0 + 1 < ref.size) ref[i0] * (1 - f) + ref[i0 + 1] * f else 0f
            v * gain + (noise * r.nextGaussian()).toFloat()
        }
    }

    @Test
    fun findsDelayWithSubMillisecondAccuracy() {
        val maxLagMs = 1250.0; val minLagMs = -250.0
        val micLen = 2300 * fs / 1000
        val shiftRange = ((maxLagMs - minLagMs) * fs / 1000).toInt()
        val refAll = reference(micLen + shiftRange + 20000)
        val trueLagMs = 187.3
        // mic segment starts at absolute ref index 12000; the ref window starts maxLag earlier.
        val micStart = 12000
        val refStart = micStart - (maxLagMs * fs / 1000).toInt()
        val m = mic(refAll, micStart, micLen, trueLagMs * fs / 1000)
        val ref = refAll.copyOfRange(refStart, refStart + micLen + shiftRange)
        val peak = Correlator.bestShift(m, ref, shiftRange, fs)!!
        val lagMs = maxLagMs - peak.offsetSamples * 1000.0 / fs
        assertEquals(trueLagMs, lagMs, 0.3)
        assertTrue("confidence ${peak.confidence}", peak.confidence > 6)
    }

    @Test
    fun exclusionFindsSecondSpeakerBehindDirectPath() {
        val maxLagMs = 1250.0
        val micLen = 2300 * fs / 1000
        val shiftRange = (1500 * fs / 1000)
        val refAll = reference(micLen + shiftRange + 20000, seed = 3)
        val micStart = 12000
        val refStart = micStart - (maxLagMs * fs / 1000).toInt()
        val direct = mic(refAll, micStart, micLen, 60.0 * fs / 1000, gain = 1f, noise = 0.0)
        val sink = mic(refAll, micStart, micLen, 240.0 * fs / 1000, gain = 0.7f, noise = 0.05)
        val m = FloatArray(micLen) { direct[it] + sink[it] }
        val ref = refAll.copyOfRange(refStart, refStart + micLen + shiftRange)
        val sDirect = ((maxLagMs - 60.0) * fs / 1000)
        val excluded = listOf((sDirect - 80).toInt()..(sDirect + 80).toInt())
        val peak = Correlator.bestShift(m, ref, shiftRange, fs, excluded = excluded)!!
        val lagMs = maxLagMs - peak.offsetSamples * 1000.0 / fs
        assertEquals(240.0, lagMs, 0.5)
    }

    @Test
    fun fftRoundTrip() {
        val n = 1024
        val re = DoubleArray(n) { sin(it * 0.1) }
        val im = DoubleArray(n)
        val orig = re.copyOf()
        Fft.transform(re, im, false)
        Fft.transform(re, im, true)
        for (i in 0 until n) assertEquals(orig[i], re[i], 1e-9)
    }
}
