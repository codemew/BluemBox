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
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Acoustic auto-calibration: "listen with the phone's mic, then line everything up".
 *
 * 1. Baseline: every BluemBox speaker is muted. The mic hears only the room plus any speaker that
 *    Spotify plays to directly. With music, that speaker's timing is measured here.
 * 2. Then each speaker plays alone. Cross-correlating the mic against the exact captured audio
 *    (GCC-PHAT) gives when its sound reaches the room, to a fraction of a millisecond, including
 *    delays Android can't see (speaker DSP, codec buffering).
 * 3. The mic level in each phase, minus the baseline, gives how loud each speaker is where the
 *    phone is, which [SyncMath.matchVolumes] can use to balance them.
 *
 * With music playing the song itself is the test signal. With nothing playing, a short quiet noise
 * probe is used instead. Speakers Spotify plays to directly can only be measured with music.
 *
 * @param onlyKeys measure just these speakers (e.g. one that just joined). null = everything.
 */
class AutoSync(
    private val context: Context,
    private val engine: PartyEngine,
    private val onlyKeys: Set<String>? = null,
    private val report: (CalibrationState) -> Unit,
) {
    private val settleMs = 900L
    private val recordMs = 2600L
    private val analyseMs = 2300
    private val minLagMs = -250.0
    private val maxLagMs = 1250.0
    private val decim = 6
    private val fs = AudioSpec.SAMPLE_RATE / decim

    /** One listening window. key == null is the baseline (all of ours muted). */
    private data class Phase(val key: String?, val label: String, val startNs: Long, val avgLatencyMs: Double)

    /** Measured loudness at the mic, dB relative to full scale; NaN when too quiet to tell. */
    data class Loudness(val speakers: Map<String, Double>, val directDb: Double?)

    suspend fun run(): Loudness? {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            report(CalibrationState.Failed("Microphone permission needed for Auto-Sync.")); return null
        }
        val sinks = engine.activeSinks().filterKeys { onlyKeys == null || it in onlyKeys }
        val directs = engine.devices.outputs.value.filter { it.isSpotifyDirect && (onlyKeys == null || it.key in onlyKeys) }
        if (sinks.isEmpty() && directs.isEmpty()) {
            report(CalibrationState.Failed("No speakers to sync.")); return null
        }
        val musicPlaying = engine.levelDbNow > -50f && engine.testSignal == TestSignal.NONE
        val measureDirect = directs.isNotEmpty() && musicPlaying
        val total = sinks.size + 1
        val mic = MicRecorder(maxSeconds = (total + 1) * 5)
        val am = context.getSystemService(AudioManager::class.java)
        val unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        if (!mic.start(unprocessed)) {
            report(CalibrationState.Failed("Couldn't open the microphone.")); return null
        }
        val previousSignal = engine.testSignal
        if (!musicPlaying) engine.setTestSignal(TestSignal.PROBE)

        val phases = ArrayList<Phase>()
        try {
            report(CalibrationState.Running(1, total,
                if (measureDirect) "Listening to ${directs.joinToString { name(it.key, it.name) }} (Spotify direct)" else "Listening to the room"))
            engine.soloKey = "" // mute all of ours
            phases += listen(null, "baseline")
            var step = 1
            for ((key, sink) in sinks) {
                step++
                val name = name(key, sink.device.productName.toString())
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
        val basePower = phases.first().let { power(mic, it.startNs) }
        val levels = HashMap<String, Double>()
        val now = System.currentTimeMillis()
        for (p in phases) {
            yield()
            if (p.key == null && !measureDirect) continue
            val excluded = if (p.key != null && !directLag.isNaN()) directLag else Double.NaN
            val r = measure(mic, p.startNs, excluded)
            if (r == null || r.second < 6.0) {
                failures++
                lines += "${if (p.key == null) "Spotify direct" else p.label}: couldn't hear it clearly"
                continue
            }
            val lag = r.first
            if (p.key == null) {
                directLag = lag
                directs.forEach { d -> engine.devices.update(d.key) { it.copy(directLagMs = lag, calibratedAtMs = now) } }
                lines += "Spotify direct: ${lag.roundToInt()} ms"
            } else {
                val hidden = lag - p.avgLatencyMs
                engine.devices.update(p.key) { it.copy(acousticOffsetMs = hidden, userOffsetMs = 0.0, calibratedAtMs = now) }
                lines += "${p.label}: ${lag.roundToInt()} ms (${if (hidden >= 0) "+" else ""}${hidden.roundToInt()} ms beyond Android's estimate)"
                // Loudness: this speaker's share of what the mic heard (powers of uncorrelated sources add).
                val pw = power(mic, p.startNs)
                if (!pw.isNaN() && !basePower.isNaN() && pw > basePower * 1.26) levels[p.key] = 10 * log10(pw - basePower)
            }
        }
        engine.recomputeTarget()
        val measured = phases.count { it.key != null || measureDirect }
        if (measured == 0 || failures == measured) {
            report(CalibrationState.Failed("Couldn't hear the speakers. Turn the volume up, keep the phone between the speakers and try again."))
            return null
        }
        report(CalibrationState.Done(lines.joinToString("\n")))
        return Loudness(levels, if (measureDirect && !basePower.isNaN()) 10 * log10(basePower) else null)
    }

    private fun name(key: String, fallback: String) = engine.devices.settingsFor(key).nickname?.takeIf { it.isNotBlank() }
        ?: engine.devices.outputs.value.firstOrNull { it.key == key }?.name ?: fallback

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

    /** Mean square of the mic signal during a phase's analysis window. */
    private fun power(mic: MicRecorder, startNs: Long): Double {
        val seg = mic.segment(startNs + 100_000_000L, analyseMs) ?: return Double.NaN
        var s = 0.0
        for (v in seg.first) s += v * v
        return s / seg.first.size
    }

    /** Returns (lagMs, confidence) for the audio heard right after [startNs]. */
    private fun measure(mic: MicRecorder, startNs: Long, excludeLagMs: Double): Pair<Double, Double>? {
        val seg = mic.segment(startNs + 100_000_000L, analyseMs) ?: return null
        val (micRaw, segStartNs) = seg
        val clock = engine.history.clock
        if (!clock.isValid) return null
        val refStartFrame = Math.round(clock.frameAt(segStartNs - (maxLagMs * 1e6).toLong()))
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
}
