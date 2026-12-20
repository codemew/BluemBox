package com.codemew.bluembox.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.audio.CalibrationState
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.audio.TestSignal
import com.codemew.bluembox.ui.theme.Party

@Composable
fun PartyControlsCard(
    state: PartyState,
    compact: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onAutoSync: () -> Unit,
    onCancelAutoSync: () -> Unit,
    onClicks: () -> Unit,
    onReset: () -> Unit,
    onSpotifyOnly: (Boolean) -> Unit,
    onMasterVolume: (Float) -> Unit,
    onSleepTimer: (Int?) -> Unit,
    onMatchVolumes: () -> Unit,
    onUseDualAudio: () -> Unit,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    PartyCard {
        // ---- the big button ----
        val shape = RoundedCornerShape(20.dp)
        GradientBox(
            if (state.running) Party.Cool else Party.Glow,
            Modifier.fillMaxWidth().height(if (compact) 60.dp else 68.dp).clip(shape)
                .clickable(role = Role.Button, onClick = if (state.running) onStop else onStart),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
                if (state.running) LiveBars(state.captureLevelDb, active = state.captureLevelDb > -55f)
                else Icon(Icons.Rounded.Celebration, null)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        if (state.running) "Stop party" else "Start party",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    )
                    if (state.running) {
                        val live = state.speakers.count { it.active }
                        Text(
                            "$live speaker${if (live == 1) "" else "s"} • in lock-step",
                            style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
                if (state.running) { Spacer(Modifier.width(12.dp)); Icon(Icons.Rounded.Stop, null) }
            }
        }

        if (state.running) {
            LevelRow(state)
            MasterVolumeRow(state.masterVolume, onMasterVolume)
            SleepTimerRow(state.sleepRemainingMs, onSleepTimer)
            // ---- sync actions ----
            val cal = state.calibration
            val busy = cal is CalibrationState.Running
            val pending = state.uncalibrated
            if (!busy && pending.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Party.Amber.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, null, tint = Party.Amber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (pending.size == 1) "${pending[0].displayName} hasn't been measured yet. Play a song and tap Auto-Sync."
                        else "${pending.size} speakers haven't been measured yet. Play a song and tap Auto-Sync.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = if (busy) onCancelAutoSync else onAutoSync, modifier = Modifier.weight(1.4f)) {
                    Icon(if (busy) Icons.Rounded.Close else Icons.Rounded.AutoFixHigh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (busy) "Cancel" else "Auto-Sync", maxLines = 1)
                }
                OutlinedButton(onClick = onClicks, modifier = Modifier.weight(1f), enabled = !busy) {
                    Icon(Icons.Rounded.Timer, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.testSignal == TestSignal.CLICKS) "Stop" else "Clicks", maxLines = 1)
                }
                if (!compact) OutlinedButton(onClick = { confirmReset = true }, enabled = !busy) {
                    Icon(Icons.Rounded.RestartAlt, "Reset sync", Modifier.size(18.dp))
                }
            }
            AnimatedVisibility(cal != CalibrationState.Idle) {
                CalibrationStatus(cal)
            }
            if (!busy) VolumeBalance(state, onMatchVolumes)
            if (state.testSignal == TestSignal.CLICKS) {
                Text(
                    "Click test: every speaker ticks twice a second. Pause Spotify, stand in the middle, and nudge each speaker's delay until the clicks merge into one.",
                    style = MaterialTheme.typography.bodySmall, color = Party.Cyan,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Capture Spotify only", style = MaterialTheme.typography.bodyMedium)
                    Text("Off = any app's media (games, YouTube…)", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
                }
                Switch(checked = state.spotifyOnly, onCheckedChange = onSpotifyOnly)
            }
            if (compact) {
                Text(
                    "Reset all sync settings",
                    style = MaterialTheme.typography.labelSmall, color = Party.Muted,
                    modifier = Modifier.clickable { confirmReset = true }.padding(vertical = 6.dp),
                )
            }
            if (confirmReset) {
                AlertDialog(
                    onDismissRequest = { confirmReset = false },
                    title = { Text("Reset sync?") },
                    text = { Text("This forgets Auto-Sync measurements and every manual delay. Run Auto-Sync again afterwards.") },
                    confirmButton = { TextButton(onClick = { confirmReset = false; onReset() }) { Text("Reset") } },
                    dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
                )
            }
        } else {
            Text(
                "BluemBox Sync: play music in Spotify, then start the party. BluemBox captures the phone's audio (Android asks to share or record your screen; only audio is used) and keeps every speaker in lock-step.",
                style = MaterialTheme.typography.bodySmall, color = Party.Muted,
            )
            TextButton(onClick = onUseDualAudio, modifier = Modifier.heightIn(min = 44.dp)) { Text("Use Samsung Dual audio instead (no screen sharing)") }
        }
    }
}

@Composable
private fun VolumeBalance(state: PartyState, onMatch: () -> Unit) {
    val spread = state.loudnessSpreadDb
    if (spread.isNaN()) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Party.SurfaceHigh).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Equalizer, null, tint = if (spread < 1.5) Party.Green else Party.Pink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("Volume balance", style = MaterialTheme.typography.bodyMedium)
            Text(
                when {
                    spread < 1.5 -> "Speakers sound equally loud ✓"
                    else -> String.format(java.util.Locale.US, "Loudness differs by %.1f dB where the phone was", spread)
                },
                style = MaterialTheme.typography.bodySmall, color = if (spread < 1.5) Party.Green else Party.Muted,
            )
        }
        if (spread >= 1.5) TextButton(onClick = onMatch) { Text("Match") }
    }
}

@Composable
private fun MasterVolumeRow(volume: Float, onChange: (Float) -> Unit) {
    var local by remember(volume) { mutableFloatStateOf(volume) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Party volume", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(104.dp))
        Slider(
            value = local, onValueChange = { local = it; onChange(it) },
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Party.Pink, activeTrackColor = Party.Pink),
        )
        Text("${(local * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp).padding(start = 8.dp))
    }
}

@Composable
private fun LevelRow(state: PartyState) {
    val level = ((state.captureLevelDb + 60f) / 60f).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.GraphicEq, null, tint = if (level > 0.05f) Party.Green else Party.Muted, modifier = Modifier.size(20.dp))
        LinearProgressIndicator(
            progress = { level },
            modifier = Modifier.weight(1f).height(8.dp).clip(CircleShape),
            color = Party.Green, trackColor = Party.SurfaceHigh, drawStopIndicator = {},
        )
        Column(horizontalAlignment = Alignment.End) {
            Text("Party delay", style = MaterialTheme.typography.labelSmall, color = Party.Muted)
            Text(fmtMs(state.partyLagMs), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun CalibrationStatus(cal: CalibrationState) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (cal) {
            is CalibrationState.Running -> {
                Text("Auto-Sync ${cal.step}/${cal.total}: ${cal.label}", style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(
                    progress = { cal.step / cal.total.coerceAtLeast(1).toFloat() },
                    modifier = Modifier.fillMaxWidth().clip(CircleShape),
                    drawStopIndicator = {},
                )
                Text("Keep the room quiet and the phone roughly between the speakers.", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
            }
            is CalibrationState.Done -> {
                Text("Synced ✓", style = MaterialTheme.typography.titleMedium, color = Party.Green)
                Text(cal.summary, style = MaterialTheme.typography.bodySmall, color = Party.Muted)
            }
            is CalibrationState.Failed -> Text(cal.message, style = MaterialTheme.typography.bodySmall, color = Party.Red)
            CalibrationState.Idle -> Unit
        }
    }
}
