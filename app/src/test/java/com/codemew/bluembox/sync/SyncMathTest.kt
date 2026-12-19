package com.codemew.bluembox.sync

import com.codemew.bluembox.sync.SyncMath.LagState
import com.codemew.bluembox.sync.SyncMath.SinkInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMathTest {
    private val h = SyncMath.HEADROOM_MS

    @Test fun slowestSpeakerSetsThePace() {
        val req = SyncMath.requiredPartyLag(
            listOf(SinkInput(150.0, 10.0, 0.0), SinkInput(220.0, Double.NaN, 0.0), SinkInput(Double.NaN, 0.0, 0.0)),
            emptyList(),
        )
        assertEquals(220.0 + h, req, 1e-9)
    }

    @Test fun userOffsetAndDirectSpeakerCount() {
        // A -20 ms fine-tune asks the speaker to play earlier, so the party must allow 20 ms more.
        assertEquals(170.0 + h, SyncMath.requiredPartyLag(listOf(SinkInput(150.0, 0.0, -20.0)), emptyList()), 1e-9)
        // A slow direct (undelayable) speaker dominates.
        assertEquals(300.0 + h, SyncMath.requiredPartyLag(listOf(SinkInput(150.0, 0.0, 0.0)), listOf(300.0, Double.NaN)), 1e-9)
    }

    @Test fun nothingKnownYet() {
        assertTrue(SyncMath.requiredPartyLag(emptyList(), listOf(Double.NaN)).isNaN())
        assertEquals(LagState(), SyncMath.nextPartyLag(LagState(), Double.NaN, 0))
    }

    @Test fun raisesImmediatelyLowersOnlyAfterHold() {
        var s = SyncMath.nextPartyLag(LagState(), 200.0, 0)
        assertEquals(200.0, s.lagMs, 0.0)
        s = SyncMath.nextPartyLag(s, 230.0, 100)
        assertEquals(230.0, s.lagMs, 0.0)
        // Small dips are ignored entirely.
        s = SyncMath.nextPartyLag(s, 215.0, 200)
        assertEquals(230.0, s.lagMs, 0.0)
        // A big dip has to persist for LOWER_HOLD_MS.
        s = SyncMath.nextPartyLag(s, 150.0, 1_000)
        assertEquals(230.0, s.lagMs, 0.0)
        s = SyncMath.nextPartyLag(s, 150.0, 1_000 + SyncMath.LOWER_HOLD_MS / 2)
        assertEquals(230.0, s.lagMs, 0.0)
        s = SyncMath.nextPartyLag(s, 150.0, 1_001 + SyncMath.LOWER_HOLD_MS)
        assertEquals(150.0, s.lagMs, 0.0)
    }

    @Test fun dipThatRecoversResetsTheHold() {
        var s = LagState(230.0)
        s = SyncMath.nextPartyLag(s, 150.0, 0)
        s = SyncMath.nextPartyLag(s, 228.0, 3_000)   // back to normal
        s = SyncMath.nextPartyLag(s, 150.0, 4_000)   // dips again: hold restarts
        s = SyncMath.nextPartyLag(s, 150.0, 6_000)
        assertEquals(230.0, s.lagMs, 0.0)
    }

    @Test fun sinkTargetAppliesOffsets() {
        assertEquals(262.0 - 14.0 + 6.0, SyncMath.sinkTarget(262.0, 14.0, 6.0), 1e-9)
        assertEquals(262.0, SyncMath.sinkTarget(262.0, Double.NaN, 0.0), 1e-9)
    }

    @Test fun sleepFadeRampsInTheLastSeconds() {
        assertEquals(1f, SyncMath.sleepFade(60_000), 0f)
        assertEquals(0.5f, SyncMath.sleepFade(7_500), 1e-6f)
        assertEquals(0f, SyncMath.sleepFade(-10), 0f)
    }

    @Test fun driftPpm() {
        assertEquals(20.0, SyncMath.driftPpm(96, 4_800_000), 1e-9)
        assertTrue(SyncMath.driftPpm(5, 0).isNaN())
    }
}

class VolumeMatchTest {
    @Test fun quietestCeilingBecomesTarget() {
        // A is 6 dB louder than B at equal volume; B is already at full volume -> A comes down 6 dB.
        val out = SyncMath.matchVolumes(mapOf("A" to -20.0, "B" to -26.0), mapOf("A" to 1f, "B" to 1f))
        assertEquals(0.501f, out.getValue("A"), 0.01f)
        assertEquals(1f, out.getValue("B"), 1e-6f)
    }

    @Test fun quietSpeakerWithHeadroomIsTurnedUp() {
        // B measured quieter only because its volume is at 50 %: both can meet at A's level.
        val out = SyncMath.matchVolumes(mapOf("A" to -20.0, "B" to -26.0), mapOf("A" to 1f, "B" to 0.5f))
        assertEquals(1f, out.getValue("A"), 1e-6f)
        assertEquals(0.998f, out.getValue("B"), 0.01f)
    }

    @Test fun fixedDirectSpeakerCapsTarget() {
        val out = SyncMath.matchVolumes(mapOf("A" to -20.0), mapOf("A" to 1f), fixedLevelDb = -30.0)
        assertEquals(0.316f, out.getValue("A"), 0.01f)
    }

    @Test fun unknownLevelsIgnored() {
        assertTrue(SyncMath.matchVolumes(mapOf("A" to Double.NaN), mapOf("A" to 1f)).isEmpty())
        assertEquals(6.0, SyncMath.loudnessSpreadDb(listOf(-20.0, -26.0, Double.NaN)), 1e-9)
        assertTrue(SyncMath.loudnessSpreadDb(listOf(-20.0)).isNaN())
    }
}
