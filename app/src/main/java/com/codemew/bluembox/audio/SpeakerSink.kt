package com.codemew.bluembox.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import com.codemew.bluembox.devices.ChannelMode
import com.codemew.bluembox.sync.SyncMath
import kotlin.math.abs
import kotlin.math.floor

/**
 * Plays the shared [CaptureHistory] to ONE output device and keeps that device's latency locked
 * to [targetLatencyMs] (capture-clock -> sound leaving the device, as Android reports it).
 *
 * A closed-loop servo measures the real presentation time of the stream with
 * [AudioTrack.getTimestamp] (which on most Bluetooth stacks already includes the speaker's
 * AVDTP delay report) and corrects:
 *   - big errors (> 25 ms, e.g. a delay change or underrun) with a fast, faded cursor jump;
 *   - small errors (clock drift between phone and speaker) with an inaudible 0.4-0.8 %
 *     micro-resample, so a speaker never slowly drifts out of sync during a long party.
 */
class SpeakerSink(
    val key: String,
    val device: AudioDeviceInfo,
    private val history: CaptureHistory,
    initialTargetMs: Double,
) {
    @Volatile var targetLatencyMs: Double = initialTargetMs
    @Volatile var volume: Float = 1f
    @Volatile var channelMode: ChannelMode = ChannelMode.STEREO
    @Volatile var bassDb: Double = 0.0
    @Volatile var trebleDb: Double = 0.0
    private val eq = ShelfEq()
    /** Used by Auto-Sync to solo speakers. */
    @Volatile var muted: Boolean = false

    // ---- read-outs (written by the audio thread, read by the UI) ----
    /** Smoothed measured pipeline latency in ms, NaN until known. */
    @Volatile var measuredLatencyMs: Double = Double.NaN; private set
    /** Lowest latency this speaker could reach right now (when fed with the freshest audio). */
    @Volatile var minLatencyMs: Double = Double.NaN; private set
    /** True when the target is lower than this device can physically do. */
    @Volatile var atFloor: Boolean = false; private set
    /** Whether presentation timestamps are available (true closed loop) or only estimates. */
    @Volatile var hasTimestamps: Boolean = false; private set
    @Volatile var routedDevice: AudioDeviceInfo? = null; private set
    @Volatile var error: String? = null; private set
    @Volatile var jumps: Int = 0; private set
    @Volatile var underruns: Int = 0; private set
    /** Recent clock drift between phone and speaker, from the servo's corrections. */
    @Volatile var driftPpm: Double = Double.NaN; private set

    /** Play a short three-note chime on this speaker only, so people can tell which one it is. */
    fun identify() { identifyFrame = 0 }
    @Volatile private var identifyFrame = -1

    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    private val block = AudioSpec.BLOCK_FRAMES
    private val safetyLeadFrames = block * 2L

    // Map "track frame" -> "capture frame" for the last ~5 s of written blocks.
    private val mapSize = 1024
    private val mapCursor = LongArray(mapSize)
    private val mapSrc = IntArray(mapSize)
    private var blocksWritten = 0L

    fun start() {
        if (running) return
        val bufferBytes = maxOf(
            AudioTrack.getMinBufferSize(AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT),
            AudioSpec.SAMPLE_RATE * 2 * 4 * 40 / 1000,
        )
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        // never let our own output loop back into the capture
                        .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(AudioSpec.SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            error = "Could not open audio output: ${e.message}"
            return
        }
        t.preferredDevice = device
        t.addOnRoutingChangedListener({ r -> routedDevice = r.routedDevice }, null)
        track = t
        running = true
        thread = Thread({ loop(t) }, "sink-${device.productName}").also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
        track?.let {
            try { it.pause(); it.flush(); it.release() } catch (_: Exception) {}
        }
        track = null
    }

    private fun loop(t: AudioTrack) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val clock = history.clock
        val readBuf = FloatArray((block + 8) * 2)
        val out = FloatArray(block * 2)
        val ts = AudioTimestamp()
        val window = DoubleArray(7)
        var windowN = 0
        var smoothed = Double.NaN
        var lastMeasureNs = 0L
        var firstTimestampNs = 0L
        var correcting = 0 // -1 slower, +1 faster, 0 idle (hysteresis)
        var gain = 0f
        var corrSinceMark = 0L
        var framesSinceMark = 0L
        var lastDriftNs = System.nanoTime()

        // Pre-roll silence, then start.
        t.write(FloatArray(block * 4), 0, block * 4, AudioTrack.WRITE_BLOCKING)
        t.play()
        routedDevice = t.routedDevice
        val bufferMs = t.bufferSizeInFrames * 1000.0 / AudioSpec.SAMPLE_RATE

        // Start somewhere sensible; the servo converges within a second.
        while (running && !clock.isValid) Thread.sleep(5)
        var cursor = history.writeHead - AudioSpec.msToFrames((targetLatencyMs - bufferMs - 20).coerceAtLeast(10.0))

        while (running) {
            val head = history.writeHead
            if (cursor < history.oldestReadable) {
                cursor = head - safetyLeadFrames - block
                windowN = 0
            }
            if (cursor + block + 2 + safetyLeadFrames / 2 > head) {
                // Waiting for fresh capture data.
                Thread.sleep(1)
                continue
            }

            // ---------------- measure ----------------
            val now = System.nanoTime()
            if (now - lastMeasureNs > 40_000_000L) {
                lastMeasureNs = now
                var sample = Double.NaN
                if (t.getTimestamp(ts) && ts.framePosition > 0) {
                    val capFrame = captureFrameForTrackFrame(ts.framePosition)
                    if (!capFrame.isNaN()) {
                        sample = (ts.nanoTime - clock.timeOfFrame(0) - capFrame * 1e9 / AudioSpec.SAMPLE_RATE) / 1e6
                        if (firstTimestampNs == 0L) firstTimestampNs = now
                        hasTimestamps = true
                    }
                }
                if (sample.isNaN() && (!hasTimestamps)) {
                    // Fallback estimate: how old the audio we are writing is + what sits in the track buffer.
                    sample = (now - clock.timeOfFrame(cursor)) / 1e6 + bufferMs
                }
                if (!sample.isNaN()) {
                    window[windowN % window.size] = sample; windowN++
                    val n = minOf(windowN, window.size)
                    smoothed = window.copyOf(n).sorted()[n / 2]
                    measuredLatencyMs = smoothed
                    val leadMs = AudioSpec.framesToMs(head - cursor - safetyLeadFrames)
                    minLatencyMs = smoothed - leadMs
                }
            }

            // ---------------- decide correction ----------------
            var srcFrames = block
            var jumpFrames = 0L
            if (!smoothed.isNaN() && windowN >= 3) {
                val err = smoothed - targetLatencyMs // > 0: we are late -> consume faster
                if (abs(err) > 25.0) {
                    var newCursor = cursor + block + AudioSpec.msToFrames(err)
                    newCursor = newCursor.coerceIn(history.oldestReadable, head - safetyLeadFrames - block)
                    jumpFrames = newCursor - (cursor + block)
                    // Already as close as physically possible: don't keep jumping.
                    if (abs(jumpFrames) < block) jumpFrames = 0
                } else {
                    correcting = when {
                        err > 2.0 -> 1
                        err < -2.0 -> -1
                        abs(err) < 0.5 -> 0
                        else -> correcting
                    }
                    val step = if (abs(err) > 8.0) 2 else 1
                    srcFrames = block + correcting * step
                }
                atFloor = err > 3.0 && cursor + srcFrames + safetyLeadFrames + block >= head
            }
            if (cursor + srcFrames + 1 + safetyLeadFrames / 2 > head) srcFrames = block

            // ---------------- render ----------------
            if (srcFrames == block) {
                history.read(cursor, block, out)
            } else {
                history.read(cursor, srcFrames + 1, readBuf)
                val ratio = srcFrames.toDouble() / block
                for (i in 0 until block) {
                    val p = i * ratio
                    val i0 = floor(p).toInt()
                    val f = (p - i0).toFloat()
                    out[i * 2] = readBuf[i0 * 2] * (1 - f) + readBuf[(i0 + 1) * 2] * f
                    out[i * 2 + 1] = readBuf[i0 * 2 + 1] * (1 - f) + readBuf[(i0 + 1) * 2 + 1] * f
                }
            }
            eq.update(bassDb, trebleDb)
            eq.process(out, block)
            val targetGain = if (jumpFrames != 0L || muted) 0f else volume
            val g0 = gain
            for (i in 0 until block) {
                val g = g0 + (targetGain - g0) * (i + 1) / block
                out[i * 2] *= g; out[i * 2 + 1] *= g
            }
            gain = targetGain
            when (channelMode) {
                ChannelMode.STEREO -> Unit
                ChannelMode.LEFT -> for (i in 0 until block) out[i * 2 + 1] = out[i * 2]
                ChannelMode.RIGHT -> for (i in 0 until block) out[i * 2] = out[i * 2 + 1]
                ChannelMode.MONO -> for (i in 0 until block) {
                    val m = (out[i * 2] + out[i * 2 + 1]) * 0.5f
                    out[i * 2] = m; out[i * 2 + 1] = m
                }
            }

            if (identifyFrame >= 0) identifyFrame = addChime(out, identifyFrame)
            softLimit(out)

            val idx = (blocksWritten % mapSize).toInt()
            mapCursor[idx] = cursor
            mapSrc[idx] = srcFrames
            val written = t.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING)
            if (written < 0) {
                error = "Audio output error $written"
                Log.w(TAG, "write failed $written for ${device.productName}")
                Thread.sleep(20)
                continue
            }
            blocksWritten++
            cursor += srcFrames
            corrSinceMark += srcFrames - block
            framesSinceMark += block
            if (now - lastDriftNs > 10_000_000_000L) {
                val ppm = SyncMath.driftPpm(corrSinceMark, framesSinceMark)
                driftPpm = if (driftPpm.isNaN()) ppm else driftPpm * 0.7 + ppm * 0.3
                corrSinceMark = 0; framesSinceMark = 0; lastDriftNs = now
                underruns = t.underrunCount
            }
            if (jumpFrames != 0L) {
                cursor += jumpFrames
                jumps++
                windowN = 0
                smoothed = Double.NaN
            }
        }
    }

    /** Gentle limiter so EQ boosts and loud masters bend instead of hard-clipping. */
    private fun softLimit(buf: FloatArray) {
        for (i in buf.indices) {
            val x = buf[i]
            val a = kotlin.math.abs(x)
            if (a > KNEE) buf[i] = kotlin.math.sign(x) * (KNEE + (1 - KNEE) * kotlin.math.tanh((a - KNEE) / (1 - KNEE)))
        }
    }

    /** Mixes the identify chime into [out]; returns the next chime frame or -1 when finished. */
    private fun addChime(out: FloatArray, startFrame: Int): Int {
        val notes = doubleArrayOf(784.0, 1047.0, 1319.0) // G5 C6 E6
        val noteLen = AudioSpec.SAMPLE_RATE * 28 / 100   // 280 ms each
        val total = noteLen * notes.size
        var f = startFrame
        for (i in 0 until block) {
            if (f >= total) return -1
            val n = f / noteLen
            val p = (f % noteLen).toDouble()
            val env = kotlin.math.min(1.0, p / 240) * kotlin.math.exp(-p / (noteLen * 0.35))
            val v = (kotlin.math.sin(2 * Math.PI * notes[n] * p / AudioSpec.SAMPLE_RATE) * env * 0.35).toFloat()
            out[i * 2] += v; out[i * 2 + 1] += v
            f++
        }
        return f
    }

    /** Fractional capture frame that was written at absolute track frame [p] (p counted after pre-roll). */
    private fun captureFrameForTrackFrame(pRaw: Long): Double {
        val p = pRaw - block * 2 // pre-roll
        if (p < 0) return Double.NaN
        val b = p / block
        if (b >= blocksWritten || b < blocksWritten - mapSize + 8) return Double.NaN
        val idx = (b % mapSize).toInt()
        val within = (p - b * block).toDouble()
        return mapCursor[idx] + within * mapSrc[idx] / block
    }

    private companion object {
        const val TAG = "SpeakerSink"
        const val KNEE = 0.85f
    }
}
