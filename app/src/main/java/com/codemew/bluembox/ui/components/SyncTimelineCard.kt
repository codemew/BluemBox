package com.codemew.bluembox.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.ui.theme.Party
import kotlin.math.abs

/** Where each speaker's sound lands relative to the party beat (centre line). */
@Composable
fun SyncTimelineCard(state: PartyState, modifier: Modifier = Modifier) {
    val rows = state.speakers.filter { it.active }
    PartyCard(modifier) {
        val offsets = rows.map { it.offsetFromPartyMs - (if (it.device.isSpotifyDirect) 0.0 else it.userOffsetMs) }.filter { !it.isNaN() }
        val spread = if (offsets.size >= 2) offsets.max() - offsets.min() else Double.NaN
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sync", style = MaterialTheme.typography.titleMedium)
                Text("±$RANGE ms around the beat", style = MaterialTheme.typography.labelSmall, color = Party.Muted)
            }
            if (!spread.isNaN()) {
                val (label, color) = when {
                    spread < 3 -> "Tight" to Party.Green
                    spread < 15 -> "Close" to Party.Amber
                    else -> "Drifting" to Party.Red
                }
                StatusPill("$label • ${fmtMs(spread)} spread", color)
            }
        }
        if (rows.isEmpty()) {
            Text("No speakers playing yet.", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { s ->
                val off = s.offsetFromPartyMs
                val color = syncColor(off)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics { contentDescription = "${s.displayName} ${fmtMs(off, true)} from the beat" },
                ) {
                    Text(
                        s.displayName, style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(92.dp),
                    )
                    Box(Modifier.weight(1f).height(22.dp)) {
                        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
                            val cy = size.height / 2
                            drawLine(Party.SurfaceHigh, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 6f)
                            drawLine(
                                Party.Muted.copy(alpha = 0.6f), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height),
                                strokeWidth = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                            )
                            if (!off.isNaN()) {
                                val x = ((off.coerceIn(-RANGE.toDouble(), RANGE.toDouble()) / RANGE + 1) / 2 * size.width).toFloat()
                                drawCircle(color.copy(alpha = 0.25f), radius = 18f, center = Offset(x, cy))
                                drawCircle(color, radius = 9f, center = Offset(x, cy))
                            }
                        }
                    }
                    Text(
                        fmtMs(off, signed = true), style = MaterialTheme.typography.labelSmall, color = color,
                        modifier = Modifier.width(62.dp), maxLines = 1,
                    )
                }
            }
        }
    }
}

private const val RANGE = 60

fun syncColor(off: Double): Color = when {
    off.isNaN() -> Party.Muted
    abs(off) < 3 -> Party.Green
    abs(off) < 15 -> Party.Amber
    else -> Party.Red
}
