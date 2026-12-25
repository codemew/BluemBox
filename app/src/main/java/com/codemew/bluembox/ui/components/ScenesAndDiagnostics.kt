package com.codemew.bluembox.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.devices.MediaOutputPanel
import com.codemew.bluembox.devices.PanelActivity
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.devices.Scene
import com.codemew.bluembox.ui.theme.Party
import java.util.Locale

// ---------------------------------------------------------------- Scenes

@Composable
fun ScenesCard(scenes: List<Scene>, onApply: (String) -> Unit, onSave: (String) -> Unit, onDelete: (String) -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    PartyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Dashboard, null, tint = Party.Muted, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Scenes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        if (scenes.isEmpty()) {
            Text(
                "Save which speakers play, their channels and volumes as a scene (\"Backyard\", \"Living room\") and switch in one tap.",
                style = MaterialTheme.typography.bodySmall, color = Party.Muted,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            scenes.forEach { sc ->
                InputChip(
                    selected = false,
                    onClick = { onApply(sc.name) },
                    label = { Text(sc.name) },
                    trailingIcon = {
                        Icon(
                            Icons.Rounded.Close, "Delete ${sc.name}",
                            modifier = Modifier.size(18.dp).clickableNoRipple { onDelete(sc.name) },
                        )
                    },
                    modifier = Modifier.heightIn(min = 40.dp),
                )
            }
            AssistChip(
                onClick = { naming = true },
                label = { Text("Save current") },
                leadingIcon = { Icon(Icons.Rounded.Add, null) },
                modifier = Modifier.heightIn(min = 40.dp),
            )
        }
    }
    if (naming) {
        var text by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save scene") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(24) }, singleLine = true,
                    label = { Text("Name, e.g. Backyard") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) { onSave(text); naming = false } }),
                )
            },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSave(text); naming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.clickable(interactionSource = source, indication = null, onClick = onClick)
}

// ---------------------------------------------------------------- Sleep timer

private val SLEEP_OPTIONS = listOf(15, 30, 45, 60, 90, 120)

@Composable
fun SleepTimerRow(remainingMs: Long?, onSet: (Int?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Bedtime, null, tint = if (remainingMs != null) Party.Cyan else Party.Muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("Sleep timer", style = MaterialTheme.typography.bodyMedium)
            Text(
                remainingMs?.let { "Fades out and stops in ${formatRemaining(it)}" } ?: "Off",
                style = MaterialTheme.typography.bodySmall, color = if (remainingMs != null) Party.Cyan else Party.Muted,
            )
        }
        Box {
            TextButton(onClick = { open = true }) { Text(if (remainingMs != null) "Change" else "Set") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                SLEEP_OPTIONS.forEach { m ->
                    DropdownMenuItem(text = { Text(if (m < 60) "$m min" else "${m / 60} h${if (m % 60 != 0) " ${m % 60} min" else ""}") }, onClick = { onSet(m); open = false })
                }
                if (remainingMs != null) DropdownMenuItem(text = { Text("Turn off") }, onClick = { onSet(null); open = false })
            }
        }
    }
}

fun formatRemaining(ms: Long): String {
    val totalSec = (ms + 999) / 1000
    val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
    return when {
        h > 0 -> "${h} h ${m} min"
        m >= 5 -> "$m min"
        m > 0 -> "$m min ${s}s"
        else -> "${s}s"
    }
}

// ---------------------------------------------------------------- Diagnostics

/** Plain-text report for bug reports: everything needed to understand a sync problem on a real device. */
fun buildDiagnosticsReport(
    state: PartyState, panelActivities: List<PanelActivity> = emptyList(), lastPanel: MediaOutputPanel.Opened? = null,
): String = buildString {
    fun f(v: Double, unit: String = " ms") = if (v.isNaN()) "—" else String.format(Locale.US, "%.1f%s", v, unit)
    appendLine("BluemBox diagnostics")
    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
    appendLine("Party: ${if (state.running) "running" else "stopped"} | party delay ${f(state.partyLagMs)} | capture ${String.format(Locale.US, "%.0f", state.captureLevelDb)} dBFS | Spotify only: ${state.spotifyOnly}")
    appendLine("Master volume: ${(state.masterVolume * 100).toInt()}% | test signal: ${state.testSignal}")
    appendLine("Mode: ${state.mode} | media volume: ${(state.mediaVolume * 100).toInt()}%")
    appendLine("Bluetooth streaming to: ${state.bluetoothPlaying.joinToString().ifEmpty { "nobody (nothing playing?)" }}")
    appendLine("Samsung panel: ${MediaOutputPanel.pick(panelActivities)?.name ?: "not found"} | last opened: ${lastPanel ?: "—"}")
    panelActivities.forEach { appendLine("    ${it.name} exported=${it.exported} enabled=${it.enabled} permission=${it.permission ?: "none"}") }
    appendLine()
    state.speakers.forEach { s ->
        appendLine("• ${s.displayName} [${s.device.kind}${if (s.device.isSpotifyDirect) ", Spotify direct" else ""}]")
        if (s.device.isSpotifyDirect) {
            appendLine("    direct lag ${f(s.directLagMs)}")
        } else {
            appendLine("    enabled=${s.enabled} active=${s.active} channel=${s.channelMode} vol=${(s.volume * 100).toInt()}%")
            appendLine("    routed to: ${s.routedName ?: "—"} | timestamps: ${if (s.hasTimestamps) "yes" else "no (estimated)"}")
            appendLine("    latency ${f(s.measuredLatencyMs)} (min ${f(s.minLatencyMs)}, target ${f(s.targetLatencyMs)})")
            appendLine("    acoustic ${f(s.acousticOffsetMs)} | user ${f(s.userOffsetMs)} | vs party ${f(s.offsetFromPartyMs)}")
            appendLine("    jumps ${s.jumps} | underruns ${s.underruns} | drift ${f(s.driftPpm, " ppm")}")
            appendLine("    tone bass ${f(s.bassDb, " dB")} treble ${f(s.trebleDb, " dB")} | loudness ${state.loudnessDb[s.device.key]?.let { f(it, " dB") } ?: "—"} | calibrated ${if (s.calibratedAtMs > 0) ago(s.calibratedAtMs) else "never"}")
            s.routingProblem?.let { appendLine("    routing: $it") }
            s.error?.let { appendLine("    error: $it") }
        }
    }
    state.standby.forEach { appendLine("• ${it.name} [BLUETOOTH, connected, no audio output of its own]") }
    if (state.warnings.isNotEmpty()) {
        appendLine()
        state.warnings.forEach { appendLine("! $it") }
    }
}

@Composable
fun DiagnosticsDialog(state: PartyState, panelActivities: List<PanelActivity>, lastPanel: MediaOutputPanel.Opened?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val report = buildDiagnosticsReport(state, panelActivities, lastPanel)
    var copied by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Diagnostics") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Live numbers from the sync engine. If something sounds off, copy this and attach it to a bug report.",
                    style = MaterialTheme.typography.bodySmall, color = Party.Muted,
                )
                Text(report, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("BluemBox diagnostics", report))
                copied = true
            }) { Text(if (copied) "Copied ✓" else "Copy report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
