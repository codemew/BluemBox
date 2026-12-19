package com.codemew.bluembox.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Cable
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.codemew.bluembox.devices.ChannelMode
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.audio.SpeakerStatus
import com.codemew.bluembox.devices.DeviceKind
import com.codemew.bluembox.ui.PartyActions
import com.codemew.bluembox.ui.PartyViewModel
import com.codemew.bluembox.ui.theme.Party
import kotlin.math.roundToInt

@Composable
fun SpeakerCard(s: SpeakerStatus, vm: PartyActions, expandedByDefault: Boolean) {
    var expanded by rememberSaveable(s.device.key) { mutableStateOf(expandedByDefault) }
    val haptic = LocalHapticFeedback.current
    var renaming by rememberSaveable(s.device.key) { mutableStateOf(false) }
    if (renaming) RenameDialog(s, onDismiss = { renaming = false }) { vm.rename(s.device.key, it); renaming = false }
    val direct = s.device.isSpotifyDirect
    PartyCard {
        // ---- title row ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(if (s.active) Party.Violet.copy(alpha = 0.25f) else Party.SurfaceHigh),
                contentAlignment = Alignment.Center,
            ) { Icon(iconFor(s.device.kind), null, tint = if (s.active) Party.Violet else Party.Muted) }
            Column(
                Modifier.weight(1f).padding(start = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClickLabel = "Rename") { renaming = true },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(Icons.Rounded.Edit, null, tint = Party.Muted, modifier = Modifier.padding(start = 6.dp).size(14.dp))
                }
                Text(
                    if (s.displayName != s.device.name) "${s.device.name} • ${subtitle(s)}" else subtitle(s), style = MaterialTheme.typography.bodySmall, color = Party.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (direct) StatusPill("SPOTIFY DIRECT", Party.Green)
            else {
                if (s.active) IconButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    vm.identify(s.device.key)
                }) { Icon(Icons.Rounded.Campaign, "Play a chime on ${s.displayName}", tint = Party.Cyan) }
                Switch(checked = s.enabled, onCheckedChange = {
                haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                vm.setEnabled(s.device.key, it)
            })
            }
        }

        // ---- status ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            statusLine(s)?.let { (text, color) ->
                Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
            } ?: Spacer(Modifier.weight(1f))
            if (s.active && (if (direct) s.directLagMs.isNaN() else s.acousticOffsetMs.isNaN())) {
                StatusPill("NOT CALIBRATED", Party.Amber)
                if (!direct) TextButton(onClick = { vm.measureSpeaker(s.device.key) }) { Text("Measure") }
            } else if (s.calibratedAtMs > 0 && (s.enabled || direct)) {
                Text(
                    "Synced ${ago(s.calibratedAtMs)}", style = MaterialTheme.typography.labelSmall, color = Party.Muted,
                    modifier = Modifier.clickable(enabled = s.active && !direct, onClickLabel = "Measure again") { vm.measureSpeaker(s.device.key) },
                )
            }
        }

        if (direct) {
            Text(
                "Android already plays Spotify here, so this speaker is the reference: every other speaker is delayed to land on its beat." +
                    if (s.directLagMs.isNaN()) " Run Auto-Sync (with music playing) to measure it." else " Measured: ${fmtMs(s.directLagMs)}.",
                style = MaterialTheme.typography.bodySmall, color = Party.Muted,
            )
            return@PartyCard
        }
        if (!s.enabled) return@PartyCard

        // ---- volume & channel ----
        VolumeRow(s.volume) { vm.setVolume(s.device.key, it) }
        ChannelRow(s.channelMode) {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            vm.setChannelMode(s.device.key, it)
        }

        // ---- delay fine-tune ----
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
            Text("Delay fine-tune", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(fmtMs(s.userOffsetMs, signed = true), style = MaterialTheme.typography.titleMedium, color = if (s.userOffsetMs == 0.0) Party.Muted else Party.Cyan)
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Collapse" else "Expand")
        }
        AnimatedVisibility(expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OffsetSlider(s.userOffsetMs) { vm.setOffset(s.device.key, it) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-10.0, -1.0, 1.0, 10.0).forEach { d ->
                        OutlinedButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                vm.nudgeOffset(s.device.key, d)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier.heightIn(min = 40.dp).widthIn(min = 64.dp),
                        ) { Text((if (d > 0) "+" else "") + d.roundToInt() + " ms") }
                    }
                    OutlinedButton(
                        onClick = { vm.setOffset(s.device.key, 0.0) },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.heightIn(min = 40.dp),
                    ) { Text("0") }
                }
                Text(
                    "Hear this speaker early? Add delay (+). Late? Remove delay (−).",
                    style = MaterialTheme.typography.bodySmall, color = Party.Muted,
                )
                ToneControls(s) { b, t -> vm.setTone(s.device.key, b, t) }
                Details(s)
            }
        }
    }
}

@Composable
private fun ChannelRow(mode: ChannelMode, onChange: (ChannelMode) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.SurroundSound, "Channel", tint = Party.Muted, modifier = Modifier.size(20.dp))
        ChannelMode.entries.forEach { m ->
            FilterChip(
                selected = m == mode,
                onClick = { onChange(m) },
                label = { Text(m.label, maxLines = 1) },
                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Party.Violet.copy(alpha = 0.3f),
                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    }
}

@Composable
private fun RenameDialog(s: SpeakerStatus, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (s.displayName != s.device.name) s.displayName else "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name this speaker") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(32) }, singleLine = true,
                    placeholder = { Text(s.device.name) },
                    label = { Text("e.g. Kitchen, Left tower") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(text) }),
                )
                Text("Leave empty to use \"${s.device.name}\".", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ToneControls(s: SpeakerStatus, onChange: (Double, Double) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Party.SurfaceHigh).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tone", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (s.bassDb != 0.0 || s.trebleDb != 0.0) TextButton(onClick = { onChange(0.0, 0.0) }) { Text("Flat") }
        }
        ToneSlider("Bass", s.bassDb) { onChange(it, s.trebleDb) }
        ToneSlider("Treble", s.trebleDb) { onChange(s.bassDb, it) }
    }
}

@Composable
private fun ToneSlider(label: String, db: Double, onChange: (Double) -> Unit) {
    var local by remember(db) { mutableFloatStateOf(db.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Party.Muted, modifier = Modifier.widthIn(min = 52.dp))
        Slider(
            value = local,
            onValueChange = { local = (it * 2).roundToInt() / 2f },
            onValueChangeFinished = { onChange(local.toDouble()) },
            valueRange = -12f..12f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Party.Pink, activeTrackColor = Party.Pink),
        )
        Text(
            (if (local > 0) "+" else "") + String.format(java.util.Locale.US, "%.1f dB", local),
            style = MaterialTheme.typography.labelSmall, modifier = Modifier.widthIn(min = 58.dp).padding(start = 6.dp),
        )
    }
}

/** "just now", "7 min ago", "3 h ago", "2 days ago". */
fun ago(epochMs: Long, now: Long = System.currentTimeMillis()): String {
    val min = (now - epochMs) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 48 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} days ago"
    }
}

@Composable
private fun VolumeRow(volume: Float, onChange: (Float) -> Unit) {
    var local by remember(volume) { mutableFloatStateOf(volume) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Volume", tint = Party.Muted, modifier = Modifier.size(20.dp))
        Slider(
            value = local, onValueChange = { local = it }, onValueChangeFinished = { onChange(local) },
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            colors = SliderDefaults.colors(thumbColor = Party.Violet, activeTrackColor = Party.Violet),
        )
        Text("${(local * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.widthIn(min = 40.dp).padding(start = 6.dp))
    }
}

@Composable
private fun OffsetSlider(offset: Double, onChange: (Double) -> Unit) {
    var local by remember(offset) { mutableFloatStateOf(offset.toFloat()) }
    Slider(
        value = local,
        onValueChange = { local = it.roundToInt().toFloat() },
        onValueChangeFinished = { onChange(local.toDouble()) },
        valueRange = -PartyViewModel.MAX_OFFSET.toFloat()..PartyViewModel.MAX_OFFSET.toFloat(),
        colors = SliderDefaults.colors(thumbColor = Party.Cyan, activeTrackColor = Party.Cyan),
    )
}

@Composable
private fun Details(s: SpeakerStatus) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Party.SurfaceHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DetailRow("Android-reported latency", fmtMs(s.measuredLatencyMs) + if (!s.hasTimestamps && s.active) " (est.)" else "")
        DetailRow("Acoustic correction (Auto-Sync)", fmtMs(s.acousticOffsetMs, signed = true))
        DetailRow("Holding back to match party", fmtMs(s.targetLatencyMs - s.minLatencyMs))
        DetailRow("Sound reaches the room at", fmtMs(s.arrivalMs))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Party.Muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

private fun subtitle(s: SpeakerStatus): String = when (s.device.kind) {
    DeviceKind.BLUETOOTH -> "Bluetooth"
    DeviceKind.LE_AUDIO -> "Bluetooth LE Audio"
    DeviceKind.PHONE_SPEAKER -> "Built-in"
    DeviceKind.WIRED -> "Wired"
    DeviceKind.USB -> "USB"
    DeviceKind.OTHER -> "Output"
} + when {
    s.device.isSpotifyDirect -> ""
    s.active -> " • playing"
    s.enabled -> " • ready"
    else -> " • off"
}

private fun statusLine(s: SpeakerStatus): Pair<String, androidx.compose.ui.graphics.Color>? = when {
    s.error != null -> s.error to Party.Red
    s.routingProblem != null -> s.routingProblem to Party.Red
    !s.active -> null
    s.atFloor -> "Can't play any earlier – the other speakers wait for this one." to Party.Amber
    s.offsetFromPartyMs.isNaN() -> "Measuring latency…" to Party.Muted
    else -> {
        val off = s.offsetFromPartyMs - (if (s.device.isSpotifyDirect) 0.0 else s.userOffsetMs)
        (if (kotlin.math.abs(off) < 3) "In sync (${fmtMs(off, true)})" else "Settling (${fmtMs(off, true)})") to syncColor(off)
    }
}

private fun iconFor(kind: DeviceKind): ImageVector = when (kind) {
    DeviceKind.BLUETOOTH -> Icons.Rounded.Speaker
    DeviceKind.LE_AUDIO -> Icons.Rounded.BluetoothAudio
    DeviceKind.PHONE_SPEAKER -> Icons.Rounded.PhoneAndroid
    DeviceKind.WIRED -> Icons.Rounded.Cable
    DeviceKind.USB -> Icons.Rounded.Usb
    DeviceKind.OTHER -> Icons.Rounded.Bluetooth
}

