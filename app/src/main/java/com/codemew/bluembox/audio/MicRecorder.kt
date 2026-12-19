package com.codemew.bluembox.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.os.Process

/**
 * Records the room through the phone's microphone with an accurate frame -> nanoTime mapping.
 * Used only during Auto-Sync. Prefers the UNPROCESSED source (no AGC / noise suppression,
 * which would smear the timing).
 */
class MicRecorder(private val maxSeconds: Int = 60) {
    private val rate = AudioSpec.SAMPLE_RATE
    private val samples = FloatArray(maxSeconds * rate)
    @Volatile private var count = 0
    val clock = CaptureClock()
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    @SuppressLint("MissingPermission") // checked by caller
    fun start(unprocessed: Boolean): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val sources = if (unprocessed) intArrayOf(MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.VOICE_RECOGNITION)
        else intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (src in sources) {
            try {
                val r = AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 2, rate / 5 * 2))
                if (r.state == AudioRecord.STATE_INITIALIZED) { record = r; break } else r.release()
            } catch (_: Exception) {}
        }
        val r = record ?: return false
        count = 0
        clock.reset()
        running = true
        r.startRecording()
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buf = ShortArray(AudioSpec.BLOCK_FRAMES)
            val ts = AudioTimestamp()
            var total = 0L
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n <= 0) continue
                val now = System.nanoTime()
                for (i in 0 until n) {
                    if (count < samples.size) samples[count++] = buf[i] / 32768f
                }
                total += n
                val end = if (r.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                    ts.nanoTime + AudioSpec.framesToNs(total - ts.framePosition)
                } else now
                clock.onBlock(total, end)
            }
        }, "mic").also { it.start() }
        return true
    }

    fun stop() {
        running = false
        thread?.join(500)
        record?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        record = null
    }

    /** Copies the samples recorded between [startNs] and [startNs]+[durationMs]; returns null if not recorded. */
    fun segment(startNs: Long, durationMs: Int): Pair<FloatArray, Long>? {
        if (!clock.isValid) return null
        val first = clock.frameAt(startNs).toLong()
        val len = durationMs * rate / 1000
        if (first < 0 || first + len > count) return null
        val out = samples.copyOfRange(first.toInt(), first.toInt() + len)
        return out to clock.timeOfFrame(first)
    }
}
