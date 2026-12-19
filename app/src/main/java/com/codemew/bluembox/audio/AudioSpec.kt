package com.codemew.bluembox.audio

/** One audio format for the whole pipeline: 48 kHz interleaved stereo float. */
object AudioSpec {
    const val SAMPLE_RATE = 48_000
    const val CHANNELS = 2

    /** Frames per processing block (5 ms). Small blocks keep added latency low. */
    const val BLOCK_FRAMES = 240

    /** How much captured audio we keep so any speaker can be delayed (or rewound) freely. */
    const val HISTORY_SECONDS = 8

    fun msToFrames(ms: Double): Long = Math.round(ms * SAMPLE_RATE / 1000.0)
    fun framesToMs(frames: Long): Double = frames * 1000.0 / SAMPLE_RATE
    fun framesToNs(frames: Long): Long = frames * 1_000_000_000L / SAMPLE_RATE
}
