package com.codemew.bluembox.ui.components

import androidx.compose.foundation.layout.Arrangement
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

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Let's party") } },
        title = { Text("How BluemBox works") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Para("1. You play music in Spotify as usual. BluemBox captures what Spotify plays (Android asks you to allow capture when the party starts).")
                Para("2. It streams that audio to every connected speaker at once, each through its own stream.")
                Para("3. Every Bluetooth speaker has a different delay. BluemBox reads each speaker's latency from Android continuously and holds the faster speakers back so all of them land on the same beat, correcting clock drift for as long as the party runs.")
                Para("4. Auto-Sync listens through the microphone while each speaker plays alone, and measures exactly when its sound reaches the room. This catches delays Android can't see.")
                Para("5. Still not perfect? Use Delay fine-tune on any speaker, or Clicks to line the speakers up by ear.")
                Text("Good to know", style = MaterialTheme.typography.titleSmall)
                Para("• How many Bluetooth speakers can play at once depends on the phone. On Galaxy phones turn on Dual audio or LE Audio (Auracast) in Bluetooth settings. You can also raise \"Maximum connected Bluetooth audio devices\" in Developer options. Wired, USB and the phone's own speaker work too.")
                Para("• The output you pick in Android's media output switcher gets Spotify directly. It can't be delayed, so it becomes the reference. It works best when that output is your slowest speaker.")
                Para("• For Auto-Sync, keep the phone roughly in the middle of the speakers. Sound travels about 3 ms per metre.")
            }
        },
    )
}

@Composable
private fun Para(t: String) = Text(t, style = MaterialTheme.typography.bodyMedium)
