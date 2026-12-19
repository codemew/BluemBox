package com.codemew.bluembox.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import com.codemew.bluembox.audio.AudioSpec
import com.codemew.bluembox.audio.CalibrationState
import com.codemew.bluembox.audio.MicRecorder
import com.codemew.bluembox.audio.PartyEngine
import com.codemew.bluembox.audio.TestSignal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import kotlin.math.roundToInt

/**
 * Acoustic auto-calibration: "listen with the phone's mic, then line everything up".
 *
 * For each speaker in turn we let only that speaker play (the rest are muted inside BluemBox)
 * and cross-correlate what the microphone hears against the exact audio we captured from
 * Spotify. The correlation peak tells us - to a fraction of a millisecond - when that speaker's
 * sound actually reaches the room, including everything Android cannot see: the speaker's
 * own DSP and buffering, Bluetooth codec quirks, etc.
 *
 * With music playing the song itself is the test signal (no beeps!). With nothing playing we
 * fall back to a short, quiet noise probe. The speaker Spotify plays to directly can only be
 * measured with music, because we can't inject a probe into Spotify's own path.
 */
class AutoSync(
    private val context: Context,
    private val engine: PartyEngine,
    private val report: (CalibrationState) -> Unit,
) {
    private val settleMs = 900L
    private val recordMs = 2600L
    private val analyseMs = 2300
    private val minLagMs = -250.0
    private val maxLagMs = 1250.0
    private val decim = 6
    private val fs = AudioSpec.SAMPLE_RATE / decim

    private data class Phase(val key: String?, val label: String, val startNs: Long, val avgLatencyMs: Double)

    suspend fun run() {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            report(CalibrationState.Failed("Microphone permission needed for Auto-Sync.")); return
        }
        val sinks = engine.activeSinks()
        val directs = engine.devices.outputs.value.filter { it.isSpotifyDirect }
        if (sinks.isEmpty() && directs.isEmpty()) {
            report(CalibrationState.Failed("No speakers to sync.")); return
        }
        val musicPlaying = engine.levelDbNow > -50f && engine.testSignal == TestSignal.NONE
        val measureDirect = directs.isNotEmpty() && musicPlaying
        val total = sinks.size + (if (measureDirect) 1 else 0)
        val mic = MicRecorder(maxSeconds = (total + 1) * 5)
        val am = context.getSystemService(AudioManager::class.java)
        val unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        if (!mic.start(unprocessed)) {
            report(CalibrationState.Failed("Couldn't open the microphone.")); return
        }
        val previousSignal = engine.testSignal
        if (!musicPlaying) engine.setTestSignal(TestSignal.PROBE)

        val phases = ArrayList<Phase>()
        try {
            var step = 0
            if (measureDirect) {
                step++
                report(CalibrationState.Running(step, total, "Listening to ${directs.joinToString { it.name }} (Spotify direct)"))
                engine.soloKey = "" // mute all of ours
                phases += listen(null, "direct")
            }
            for ((key, sink) in sinks) {
                step++
                val name = engine.devices.settingsFor(key).nickname?.takeIf { it.isNotBlank() }
                    ?: engine.devices.outputs.value.firstOrNull { it.key == key }?.name ?: sink.device.productName.toString()
                report(CalibrationState.Running(step, total, "Listening to $name"))
                engine.soloKey = key
                phases += listen(key, name)
            }
        } catch (c: CancellationException) {
            engine.soloKey = null; mic.stop(); engine.setTestSignal(previousSignal); throw c
        } finally {
            engine.soloKey = null
        }
        mic.stop()
        engine.setTestSignal(previousSignal)
        report(CalibrationState.Running(total, total, "Crunching the numbers…"))

        // ---------------- analyse ----------------
        val lines = ArrayList<String>()
        var directLag = Double.NaN
        var failures = 0
        for (p in phases) {
            yield()
            val excluded = if (p.key != null && !directLag.isNaN()) directLag else Double.NaN
            val r = measure(mic, p.startNs, excluded)
            if (r == null || r.second < 6.0) {
                failures++
                lines += "${p.label}: couldn't hear it clearly"
                continue
            }
            val lag = r.first
            if (p.key == null) {
                directLag = lag
                directs.forEach { d -> engine.devices.update(d.key) { it.copy(directLagMs = lag) } }
                lines += "Spotify direct: ${lag.roundToInt()} ms"
            } else {
                val hidden = lag - p.avgLatencyMs
                engine.devices.update(p.key) { it.copy(acousticOffsetMs = hidden, userOffsetMs = 0.0) }
                lines += "${p.label}: ${lag.roundToInt()} ms (${if (hidden >= 0) "+" else ""}${hidden.roundToInt()} ms beyond Android's estimate)"
            }
        }
        engine.recomputeTarget()
        if (failures == phases.size) {
            report(CalibrationState.Failed("Couldn't hear the speakers. Turn the volume up, keep the phone between the speakers and try again."))
        } else {
            report(CalibrationState.Done(lines.joinToString("\n")))
        }
    }

    private suspend fun listen(key: String?, label: String): Phase {
        delay(settleMs)
        val start = System.nanoTime()
        var sum = 0.0; var n = 0
        val sink = key?.let { engine.sinkFor(it) }
        val end = start + recordMs * 1_000_000
        while (System.nanoTime() < end) {
            delay(100)
            val l = sink?.measuredLatencyMs ?: Double.NaN
            if (!l.isNaN()) { sum += l; n++ }
        }
        return Phase(key, label, start, if (n > 0) sum / n else (sink?.targetLatencyMs ?: 0.0))
    }

    /** Returns (lagMs, confidence) for the audio heard right after [startNs]. */
    private fun measure(mic: MicRecorder, startNs: Long, excludeLagMs: Double): Pair<Double, Double>? {
        val seg = mic.segment(startNs + 100_000_000L, analyseMs) ?: return null
        val (micRaw, segStartNs) = seg
        val clock = engine.history.clock
        if (!clock.isValid) return null
        val refStartFrame = clock.frameAt(segStartNs - (maxLagMs * 1e6).toLong()).roundToLong()
        val refStartNs = clock.timeOfFrame(refStartFrame)
        val refLen = micRaw.size + AudioSpec.msToFrames(maxLagMs - minLagMs).toInt()
        val refRaw = FloatArray(refLen)
        engine.history.readMono(refStartFrame, refLen, refRaw)
        val micD = Correlator.decimate(micRaw, decim)
        val refD = Correlator.decimate(refRaw, decim)
        val maxShift = ((maxLagMs - minLagMs) * fs / 1000).toInt()
        val excluded = if (excludeLagMs.isNaN()) emptyList() else {
            val s = ((segStartNs - refStartNs) / 1e9 - excludeLagMs / 1000) * fs
            listOf((s - 0.010 * fs).toInt()..(s + 0.010 * fs).toInt())
        }
        val peak = Correlator.bestShift(micD, refD, maxShift, fs, excluded = excluded) ?: return null
        val lagMs = (segStartNs - refStartNs) / 1e6 - peak.offsetSamples * 1000.0 / fs
        return lagMs to peak.confidence
    }

    private fun Double.roundToLong(): Long = Math.round(this)
}
