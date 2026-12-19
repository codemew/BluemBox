package com.codemew.bluembox.sync

import kotlin.math.max
import kotlin.math.pow

/**
 * The pure arithmetic behind the party delay, kept free of Android types so it can be unit-tested.
 *
 * Vocabulary (all in ms, on the capture clock):
 *  - party lag T: when sound should reach the room, measured from capture.
 *  - a sink's pipeline latency L: what Android reports for capture -> speaker output.
 *  - acoustic offset e: what Auto-Sync found on top of L (speaker DSP, codec, room). NaN = not measured, treated as 0.
 *  - user offset u: manual fine-tune, + = play later.
 * A sink must run at L = T - e + u. It can't go below its minimum latency, so T must be at least
 * minL + e - u for every sink, and at least the lag of any speaker Spotify plays to directly
 * (those can't be delayed).
 */
object SyncMath {
    const val HEADROOM_MS = 8.0
    const val LOWER_HYSTERESIS_MS = 30.0
    const val LOWER_HOLD_MS = 5_000L

    data class SinkInput(val minLatencyMs: Double, val acousticOffsetMs: Double, val userOffsetMs: Double)

    data class LagState(val lagMs: Double = Double.NaN, val lowerSinceMs: Long = 0L)

    private fun Double.orZero() = if (isNaN()) 0.0 else this

    /** Smallest party lag every speaker can meet, plus headroom. NaN when nothing is known yet. */
    fun requiredPartyLag(sinks: List<SinkInput>, directLagsMs: List<Double>): Double {
        var req = Double.NaN
        fun need(v: Double) { if (!v.isNaN()) req = if (req.isNaN()) v else max(req, v) }
        sinks.forEach { if (!it.minLatencyMs.isNaN()) need(it.minLatencyMs + it.acousticOffsetMs.orZero() - it.userOffsetMs) }
        directLagsMs.forEach { need(it) }
        return if (req.isNaN()) req else req + HEADROOM_MS
    }

    /**
     * Raise the party lag at once when a speaker needs more time. Only lower it after the requirement
     * has stayed clearly lower for a while, so the target doesn't hunt (each change makes every speaker jump).
     */
    fun nextPartyLag(prev: LagState, requiredMs: Double, nowMs: Long): LagState = when {
        requiredMs.isNaN() -> prev
        prev.lagMs.isNaN() || requiredMs > prev.lagMs + 1.0 -> LagState(requiredMs, 0L)
        requiredMs < prev.lagMs - LOWER_HYSTERESIS_MS ->
            if (prev.lowerSinceMs == 0L) prev.copy(lowerSinceMs = nowMs)
            else if (nowMs - prev.lowerSinceMs > LOWER_HOLD_MS) LagState(requiredMs, 0L)
            else prev
        else -> prev.copy(lowerSinceMs = 0L)
    }

    /** Pipeline latency a sink must hold. */
    fun sinkTarget(partyLagMs: Double, acousticOffsetMs: Double, userOffsetMs: Double): Double =
        partyLagMs - acousticOffsetMs.orZero() + userOffsetMs

    /** Volume multiplier for the last [fadeMs] before a sleep timer ends. */
    fun sleepFade(remainingMs: Long, fadeMs: Long = 15_000L): Float =
        if (remainingMs >= fadeMs) 1f else (remainingMs.coerceAtLeast(0L).toFloat() / fadeMs)

    /**
     * Loudness matching. [levelsDb] is how loud each speaker measured at the mic at its current [volumes]
     * (0..1). Speakers can only go as loud as volume 1.0 allows, and a speaker Spotify plays to directly
     * ([fixedLevelDb]) can't be changed at all, so the common target is the quietest of those ceilings.
     * Returns the new volume for every speaker that had a level.
     */
    fun matchVolumes(levelsDb: Map<String, Double>, volumes: Map<String, Float>, fixedLevelDb: Double? = null): Map<String, Float> {
        val usable = levelsDb.filter { (k, l) -> !l.isNaN() && (volumes[k] ?: 0f) > 0.001f }
        if (usable.isEmpty()) return emptyMap()
        var target = usable.minOf { (k, l) -> l - 20 * kotlin.math.log10(volumes.getValue(k).toDouble()) }
        if (fixedLevelDb != null && !fixedLevelDb.isNaN()) target = minOf(target, fixedLevelDb)
        return usable.mapValues { (k, l) ->
            (volumes.getValue(k) * 10.0.pow((target - l) / 20)).toFloat().coerceIn(0.02f, 1f)
        }
    }

    /** Largest loudness difference between speakers, in dB (NaN with fewer than two). */
    fun loudnessSpreadDb(levelsDb: Collection<Double>): Double {
        val v = levelsDb.filter { !it.isNaN() }
        return if (v.size < 2) Double.NaN else v.max() - v.min()
    }

    /** Clock drift implied by the servo's micro-resampling: frames added (-) or dropped (+) per million. */
    fun driftPpm(netCorrectionFrames: Long, framesWritten: Long): Double =
        if (framesWritten <= 0) Double.NaN else netCorrectionFrames * 1e6 / framesWritten
}
