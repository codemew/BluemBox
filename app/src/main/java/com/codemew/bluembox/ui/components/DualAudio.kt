package com.codemew.bluembox.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.ui.theme.Party

/**
 * Party card for Samsung Dual audio: the phone's own Bluetooth sends media to two speakers, so
 * BluemBox needs no capture consent. "Start party" opens Android's Media output panel, where
 * Galaxy phones let you tick two speakers.
 */
@Composable
fun DualAudioCard(state: PartyState, compact: Boolean, onStart: () -> Unit, onUseSync: () -> Unit) {
    val connected = state.connectedBluetooth.size
    val playing = state.bluetoothPlaying
    val onBoth = playing.size >= 2
    PartyCard {
        GradientBox(
            Party.Glow,
            Modifier.fillMaxWidth().height(if (compact) 60.dp else 68.dp).clip(RoundedCornerShape(20.dp))
                .clickable(role = Role.Button, onClick = onStart),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
                Icon(Icons.Rounded.SpeakerGroup, null)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(if (onBoth) "Party on" else "Start party", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (onBoth) "Playing on ${playing.joinToString(" + ")}" else "Follow step 2 to add the second speaker",
                        style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f),
                    )
                }
            }
        }
        Text("Samsung Dual audio", style = MaterialTheme.typography.titleSmall)
        Step(
            1,
            when (connected) {
                0 -> "Connect two Bluetooth speakers"
                1 -> "1 speaker connected – connect one more"
                else -> "$connected speakers connected"
            },
            done = connected >= 2,
        )
        Step(
            2,
            if (onBoth) "Dual audio is on: Android plays to both speakers"
            else "Swipe down the quick panel, tap Media output under the music player, and tick both speakers",
            done = onBoth,
        )
        Step(3, "Play music in Spotify or any app", done = onBoth && state.speakers.isNotEmpty())
        Text(
            when {
                onBoth -> "Samsung keeps the two speakers together. If one still lags, BluemBox Sync can delay each speaker separately."
                playing.isNotEmpty() -> "Right now Android plays only to ${playing.first()}. Start party opens Android's output switcher, which " +
                    "picks one speaker at a time; the Dual audio tick boxes are in the quick panel's Media output. If they don't " +
                    "appear there, this phone doesn't offer Dual audio for these speakers. BluemBox Sync with a USB or AUX " +
                    "output is then the way to use both."
                else -> "No screen sharing needed. Samsung keeps the two speakers together; their delays can't be tuned one by one."
            },
            style = MaterialTheme.typography.bodySmall, color = Party.Muted,
        )
        TextButton(onClick = onUseSync, modifier = Modifier.heightIn(min = 44.dp)) { Text("Use BluemBox Sync instead") }
    }
}

@Composable
private fun Step(n: Int, text: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp)) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(if (done) Party.Green.copy(alpha = 0.18f) else Party.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Rounded.CheckCircle, null, tint = Party.Green, modifier = Modifier.size(18.dp))
            else Text("$n", style = MaterialTheme.typography.labelMedium, color = Party.Cyan)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The Bluetooth speakers connected to the phone, for Dual audio mode. */
@Composable
fun ConnectedSpeakersCard(state: PartyState, onOpenBluetooth: () -> Unit) {
    val names = state.connectedBluetooth
    PartyCard {
        if (names.isEmpty()) {
            Text("No Bluetooth speakers connected", style = MaterialTheme.typography.titleMedium)
            Text("Connect two speakers in Bluetooth settings; they show up here.", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
        }
        names.forEach { name ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                GradientBox(Party.Cool, Modifier.size(40.dp).clip(CircleShape)) { Icon(Icons.Rounded.BluetoothAudio, null) }
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    Text("Connected", style = MaterialTheme.typography.bodySmall, color = Party.Green)
                }
            }
        }
        TextButton(onClick = onOpenBluetooth, modifier = Modifier.heightIn(min = 44.dp)) { Text("Open Bluetooth settings") }
    }
}
