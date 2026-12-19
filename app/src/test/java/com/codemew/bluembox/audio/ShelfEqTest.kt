package com.codemew.bluembox.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ShelfEqTest {
    private val fs = 48_000

    @Test fun lowShelfBoostsBassOnly() {
        val b = Biquad().apply { setShelf(high = false, freqHz = 120.0, gainDb = 9.0, sampleRate = fs) }
        assertEquals(9.0, b.responseDb(20.0, fs), 0.3)
        assertEquals(0.0, b.responseDb(5000.0, fs), 0.2)
    }

    @Test fun highShelfCutsTrebleOnly() {
        val b = Biquad().apply { setShelf(high = true, freqHz = 6000.0, gainDb = -6.0, sampleRate = fs) }
        assertEquals(-6.0, b.responseDb(20000.0, fs), 0.5)
        assertEquals(0.0, b.responseDb(100.0, fs), 0.1)
    }

    @Test fun flatIsBitExact() {
        val eq = ShelfEq(fs).apply { update(0.0, 0.0) }
        val buf = FloatArray(480) { sin(it * 0.1).toFloat() }
        val orig = buf.copyOf()
        eq.process(buf, 240)
        assertTrue(buf.contentEquals(orig))
    }

    @Test fun processingMatchesResponse() {
        // A 60 Hz tone through +6 dB bass should come out about twice as loud.
        val eq = ShelfEq(fs).apply { update(6.0, 0.0) }
        val n = fs
        val buf = FloatArray(n * 2) { i -> (0.1 * sin(2 * PI * 60 * (i / 2) / fs)).toFloat() }
        eq.process(buf, n)
        var peak = 0f
        for (i in n until n * 2) peak = maxOf(peak, abs(buf[i]))
        assertEquals(0.1 * 1.95, peak.toDouble(), 0.02)
    }
}
