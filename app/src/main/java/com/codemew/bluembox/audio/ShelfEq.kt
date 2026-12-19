package com.codemew.bluembox.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * RBJ "Audio EQ Cookbook" shelving biquad (transposed direct form II), stereo.
 * Used as a per-speaker Bass (low shelf) and Treble (high shelf) control.
 */
class Biquad {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
    private var a1 = 0.0; private var a2 = 0.0
    private val z1 = DoubleArray(2); private val z2 = DoubleArray(2)
    var gainDb = 0.0; private set
    val isFlat get() = gainDb == 0.0

    fun setShelf(high: Boolean, freqHz: Double, gainDb: Double, sampleRate: Int, slope: Double = 1.0) {
        this.gainDb = gainDb
        if (gainDb == 0.0) { b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0; return }
        val a = 10.0.pow(gainDb / 40)
        val w0 = 2 * PI * freqHz / sampleRate
        val cw = cos(w0); val sw = sin(w0)
        val alpha = sw / 2 * sqrt((a + 1 / a) * (1 / slope - 1) + 2)
        val k = 2 * sqrt(a) * alpha
        val (nb0, nb1, nb2, na0, na1, na2) = if (!high) Six(
            a * ((a + 1) - (a - 1) * cw + k), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - k),
            (a + 1) + (a - 1) * cw + k, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - k,
        ) else Six(
            a * ((a + 1) + (a - 1) * cw + k), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - k),
            (a + 1) - (a - 1) * cw + k, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - k,
        )
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
    }

    /** Filters interleaved stereo [buf] in place. */
    fun process(buf: FloatArray, frames: Int) {
        if (isFlat) return
        for (i in 0 until frames) for (c in 0..1) {
            val x = buf[i * 2 + c].toDouble()
            val y = b0 * x + z1[c]
            z1[c] = b1 * x - a1 * y + z2[c]
            z2[c] = b2 * x - a2 * y
            buf[i * 2 + c] = y.toFloat()
        }
    }

    /** Magnitude response in dB at [freqHz] (for tests and UI). */
    fun responseDb(freqHz: Double, sampleRate: Int): Double {
        val w = 2 * PI * freqHz / sampleRate
        fun mag(c0: Double, c1: Double, c2: Double): Double {
            val re = c0 + c1 * cos(w) + c2 * cos(2 * w)
            val im = -(c1 * sin(w) + c2 * sin(2 * w))
            return sqrt(re * re + im * im)
        }
        return 20 * kotlin.math.log10(mag(b0, b1, b2) / mag(1.0, a1, a2))
    }

    private data class Six(val a: Double, val b: Double, val c: Double, val d: Double, val e: Double, val f: Double)
}

/** Bass + treble for one speaker. Coefficients are only recomputed when a setting changes. */
class ShelfEq(private val sampleRate: Int = AudioSpec.SAMPLE_RATE) {
    private val bass = Biquad()
    private val treble = Biquad()

    fun update(bassDb: Double, trebleDb: Double) {
        if (bassDb != bass.gainDb) bass.setShelf(high = false, freqHz = BASS_HZ, gainDb = bassDb, sampleRate = sampleRate)
        if (trebleDb != treble.gainDb) treble.setShelf(high = true, freqHz = TREBLE_HZ, gainDb = trebleDb, sampleRate = sampleRate)
    }

    fun process(buf: FloatArray, frames: Int) {
        bass.process(buf, frames)
        treble.process(buf, frames)
    }

    /** Boosting can clip; this is how much headroom the current settings need (dB, >= 0). */
    val boostDb: Double get() = maxOf(0.0, bass.gainDb, treble.gainDb)

    companion object {
        const val BASS_HZ = 120.0
        const val TREBLE_HZ = 6000.0
        const val MAX_DB = 12.0
    }
}
