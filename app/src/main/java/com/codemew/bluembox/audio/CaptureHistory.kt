package com.codemew.bluembox.audio

import java.util.concurrent.atomic.AtomicLong

/**
 * Single-writer / multi-reader history of captured audio, addressed by absolute frame index.
 *
 * Every speaker owns a read cursor into this buffer. A speaker's delay is simply how far
 * behind the write head its cursor is, so changing a delay is just moving a cursor -
 * no per-speaker copies of the stream are needed and all speakers stay sample-aligned.
 */
class CaptureHistory(seconds: Int = AudioSpec.HISTORY_SECONDS) {
    private val capacityFrames: Int
    private val mask: Int
    private val data: FloatArray

    /** Absolute index of the next frame to be written (= number of frames ever written). */
    private val head = AtomicLong(0)

    val clock = CaptureClock()

    init {
        var cap = 1
        while (cap < seconds * AudioSpec.SAMPLE_RATE) cap = cap shl 1
        capacityFrames = cap
        mask = cap - 1
        data = FloatArray(cap * AudioSpec.CHANNELS)
    }

    val writeHead: Long get() = head.get()

    /** Oldest frame that is still safe to read. Keep a 1 s guard band from the writer. */
    val oldestReadable: Long get() = maxOf(0L, head.get() - capacityFrames + AudioSpec.SAMPLE_RATE)

    fun write(src: FloatArray, frames: Int, captureTimeNs: Long) {
        var pos = head.get()
        for (i in 0 until frames) {
            val idx = ((pos and mask.toLong()).toInt()) * 2
            data[idx] = src[i * 2]
            data[idx + 1] = src[i * 2 + 1]
            pos++
        }
        head.set(pos)
        clock.onBlock(pos, captureTimeNs)
    }

    /**
     * Copies [frames] stereo frames starting at absolute [start] into [dst].
     * Frames that are not (or no longer) available are returned as silence.
     */
    fun read(start: Long, frames: Int, dst: FloatArray, dstOffsetFrames: Int = 0) {
        val h = head.get()
        val oldest = h - capacityFrames
        for (i in 0 until frames) {
            val f = start + i
            val o = (dstOffsetFrames + i) * 2
            if (f < 0 || f >= h || f < oldest) {
                dst[o] = 0f; dst[o + 1] = 0f
            } else {
                val idx = ((f and mask.toLong()).toInt()) * 2
                dst[o] = data[idx]
                dst[o + 1] = data[idx + 1]
            }
        }
    }

    /** Mono copy (for correlation), averaged L/R. */
    fun readMono(start: Long, frames: Int, dst: FloatArray) {
        val h = head.get()
        val oldest = h - capacityFrames
        for (i in 0 until frames) {
            val f = start + i
            dst[i] = if (f < 0 || f >= h || f < oldest) 0f else {
                val idx = ((f and mask.toLong()).toInt()) * 2
                (data[idx] + data[idx + 1]) * 0.5f
            }
        }
    }
}

/**
 * Maps absolute capture frame index -> System.nanoTime() at which that frame left Spotify's mixer
 * (as seen by our capture). Read call returns are jittery and only ever *late*, so we keep a
 * sliding minimum of (time - frames/rate) which converges to the true, jitter-free offset.
 */
class CaptureClock {
    private val windowNs = 3_000_000_000L
    private val times = LongArray(1024)
    private val offsets = LongArray(1024)
    private var n = 0
    private var start = 0

    @Volatile var offsetNs: Long = Long.MIN_VALUE
        private set

    val isValid: Boolean get() = offsetNs != Long.MIN_VALUE

    @Synchronized
    fun onBlock(endFrame: Long, endTimeNs: Long) {
        val off = endTimeNs - AudioSpec.framesToNs(endFrame)
        // push
        if (n == times.size) { start = (start + 1) % times.size; n-- }
        val idx = (start + n) % times.size
        times[idx] = endTimeNs; offsets[idx] = off; n++
        // expire
        while (n > 1 && endTimeNs - times[start] > windowNs) { start = (start + 1) % times.size; n-- }
        var min = Long.MAX_VALUE
        for (i in 0 until n) min = minOf(min, offsets[(start + i) % times.size])
        offsetNs = min
    }

    @Synchronized
    fun reset() { n = 0; start = 0; offsetNs = Long.MIN_VALUE }

    fun timeOfFrame(frame: Long): Long = offsetNs + AudioSpec.framesToNs(frame)

    /** Fractional frame captured at [timeNs]. */
    fun frameAt(timeNs: Long): Double = (timeNs - offsetNs) * AudioSpec.SAMPLE_RATE / 1e9
}
