package com.codemew.bluembox.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.devices.PairedSpeaker
import com.codemew.bluembox.ui.theme.Party

@Composable
fun PairedSpeakersCard(paired: List<PairedSpeaker>, onOpenBluetooth: () -> Unit) {
    PartyCard {
        Text("Add more speakers", style = MaterialTheme.typography.titleMedium)
        if (paired.isEmpty()) {
            Text(
                "Pair and connect speakers in Bluetooth settings. Every connected speaker shows up above automatically.",
                style = MaterialTheme.typography.bodySmall, color = Party.Muted,
            )
        } else {
            Text("Paired but not connected – tap to connect:", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                paired.forEach { p ->
                    AssistChip(
                        onClick = onOpenBluetooth,
                        label = { Text(p.name) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null) },
                        modifier = Modifier.heightIn(min = 40.dp),
                    )
                }
            }
        }
        TextButton(onClick = onOpenBluetooth) { Text("Open Bluetooth settings") }
    }
}

/**
 * Speakers that are connected over Bluetooth but get no audio output from Android. Classic Bluetooth
 * plays media to one speaker at a time, so the second one simply never appears as an output. Explain
 * that and offer the routes that do work.
 */
@Composable
fun StandbySpeakersCard(
    standby: List<PairedSpeaker>,
    playingName: String?,
    onOutputSwitcher: () -> Unit,
    onOpenBluetooth: () -> Unit,
) {
    val names = standby.joinToString { it.name }
    PartyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientBox(Party.Glow, Modifier.size(44.dp).clip(CircleShape)) { Icon(Icons.Rounded.BluetoothDisabled, null) }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("Connected but not playing", style = MaterialTheme.typography.titleMedium)
                Text(names, style = MaterialTheme.typography.bodySmall, color = Party.Amber)
            }
        }
        Text(
            "Android plays media to one classic Bluetooth speaker at a time" +
                (playingName?.let { ", right now $it" } ?: "") +
                ". No app can open a second Bluetooth stream, so BluemBox can't reach $names on its own. Ways to play on both:",
            style = MaterialTheme.typography.bodySmall, color = Party.Muted,
        )
        Option(
            "Quick: Dual audio",
            "In Media output, tick both speakers. Samsung plays the same audio on both and keeps them roughly together. Their delays can't be tuned one by one in this mode.",
        )
        Option(
            "Full sync with BluemBox",
            "Give the second speaker its own output: a USB-C Bluetooth audio transmitter that works as a USB sound card, or a USB-C audio adapter cabled to its AUX input. It then shows up here as its own speaker, and BluemBox syncs it to " +
                (playingName ?: "the Bluetooth speaker") + ".",
        )
        Option("LE Audio speakers", "Speakers with LE Audio each get their own stream and join the party directly.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onOutputSwitcher,
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Party.Violet),
            ) { Text("Media output") }
            OutlinedButton(onClick = onOpenBluetooth, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) { Text("Bluetooth") }
        }
    }
}

@Composable
private fun Option(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Party.SurfaceHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = Party.Cyan)
        Text(body, style = MaterialTheme.typography.bodySmall, color = Party.Muted)
    }
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Let's party") } },
        title = { Text("How BluemBox works") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Samsung Dual audio (default)", style = MaterialTheme.typography.titleSmall)
                Para("Connect two Bluetooth speakers, tap Start party and tick the circles next to both in Samsung's Media output panel. The same panel is in the quick panel under Media output. The phone's own Bluetooth plays to both, so nothing is captured and no screen sharing is asked for. Samsung keeps the pair together; their delays can't be tuned one by one.")
                Text("BluemBox Sync", style = MaterialTheme.typography.titleSmall)
                Para("1. You play music in Spotify as usual. BluemBox captures what Spotify plays. Android shows its screen-sharing consent for this; only audio is used.")
                Para("2. It streams that audio to every connected speaker at once, each through its own stream.")
                Para("3. Every Bluetooth speaker has a different delay. BluemBox reads each speaker's latency from Android continuously and holds the faster speakers back so all of them land on the same beat, correcting clock drift for as long as the party runs.")
                Para("4. Auto-Sync listens through the microphone while each speaker plays alone, and measures exactly when its sound reaches the room. This catches delays Android can't see.")
                Para("5. Still not perfect? Use Delay fine-tune on any speaker, or Clicks to line the speakers up by ear.")
                Text("Good to know", style = MaterialTheme.typography.titleSmall)
                Para("• Classic Bluetooth speakers: Android plays media to one at a time, however many are connected, and no app can open a second Bluetooth stream. Galaxy phones can mirror to two with Dual audio (tick both in Media output), but their delays can't be tuned one by one there.")
                Para("• To sync more speakers with BluemBox, give each its own output: LE Audio speakers, a USB-C Bluetooth audio transmitter that works as a USB sound card, a USB-C audio adapter cabled to a speaker's AUX input, or the phone's own speaker.")
                Para("• The output you pick in Android's media output switcher gets Spotify directly. It can't be delayed, so it becomes the reference. It works best when that output is your slowest speaker.")
                Para("• For Auto-Sync, keep the phone roughly in the middle of the speakers. Sound travels about 3 ms per metre.")
            }
        },
    )
}

@Composable
private fun Para(t: String) = Text(t, style = MaterialTheme.typography.bodyMedium)
