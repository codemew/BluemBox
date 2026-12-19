package com.codemew.bluembox.ui.components

import android.graphics.Bitmap
import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.devices.DeviceKind
import com.codemew.bluembox.spotify.NowPlaying
import com.codemew.bluembox.ui.theme.Party

/** A vivid accent colour pulled from the album art, used for the ambient background glow. */
@Composable
fun rememberArtAccent(art: Bitmap?): Color = remember(art) {
    if (art == null) return@remember Party.Violet
    try {
        val px = Bitmap.createScaledBitmap(art, 8, 8, true)
        // Pick the most saturated of the 64 averaged cells, then make sure it glows on a dark background.
        var best = FloatArray(3); var bestScore = -1f
        val hsv = FloatArray(3)
        for (y in 0 until 8) for (x in 0 until 8) {
            colorToHSV(px.getPixel(x, y), hsv)
            val score = hsv[1] * (0.4f + hsv[2])
            if (score > bestScore) { bestScore = score; best = hsv.copyOf() }
        }
        if (best[1] < 0.15f) return@remember Party.Violet // greyscale cover: keep brand colour
        best[1] = best[1].coerceAtLeast(0.55f)
        best[2] = best[2].coerceIn(0.75f, 1f)
        Color(HSVToColor(best))
    } catch (_: Exception) { Party.Violet }
}

/** Equaliser bars that dance with the captured signal level. Purely decorative. */
@Composable
fun LiveBars(levelDb: Float, active: Boolean, modifier: Modifier = Modifier, color: Color = Color.White, barWidth: Dp = 4.dp) {
    val level by animateFloatAsState(if (active) ((levelDb + 60f) / 60f).coerceIn(0.08f, 1f) else 0.08f, label = "level")
    val t = rememberInfiniteTransition(label = "bars")
    val phases = listOf(520, 380, 610, 450, 330)
    Row(modifier.height(20.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        phases.forEachIndexed { i, ms ->
            val wobble by t.animateFloat(
                0.6f, 1f,
                infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bar$i",
            )
            // Each bar has its own resting shape so it reads as an equaliser even between frames.
            val shape = floatArrayOf(0.55f, 0.9f, 0.7f, 1f, 0.6f)[i]
            val h = if (active) (0.2f + 0.8f * shape * (0.5f + 0.5f * level) * wobble).coerceIn(0.2f, 1f) else 0.2f
            Box(Modifier.width(barWidth).fillMaxHeight(h).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

/** First-run checklist shown until the party starts. */
@Composable
fun SetupChecklistCard(
    state: PartyState,
    spotifyInstalled: Boolean,
    hasAccess: Boolean,
    onInstallSpotify: () -> Unit,
    onGrantAccess: () -> Unit,
    onOpenBluetooth: () -> Unit,
) {
    val outputs = state.speakers.count { it.device.kind != DeviceKind.PHONE_SPEAKER }
    val bt = state.speakers.count { it.device.kind == DeviceKind.BLUETOOTH || it.device.kind == DeviceKind.LE_AUDIO }
    PartyCard {
        Text("Get ready", style = MaterialTheme.typography.titleMedium)
        CheckRow(Icons.Rounded.MusicNote, "Spotify installed", spotifyInstalled, if (spotifyInstalled) null else "Get it" to onInstallSpotify)
        CheckRow(Icons.Rounded.NotificationsActive, "Show what's playing (optional)", hasAccess, if (hasAccess) null else "Allow" to onGrantAccess)
        CheckRow(
            Icons.Rounded.Bluetooth,
            when {
                state.standby.isNotEmpty() -> "${bt + state.standby.size} Bluetooth speakers connected, $bt can play"
                bt == 0 -> "Connect a Bluetooth speaker"
                bt == 1 -> "1 Bluetooth speaker connected"
                else -> "$bt Bluetooth speakers connected"
            },
            bt > 0, "Bluetooth" to onOpenBluetooth,
        )
        CheckRow(Icons.Rounded.Speaker, "$outputs speaker output${if (outputs == 1) "" else "s"} ready for the party", outputs > 1, null)
        if (bt == 1) {
            Text(
                "Tip: classic Bluetooth plays to one speaker at a time. Add LE Audio, USB or wired speakers to sync more, or tick two speakers in Media output (Dual audio) to mirror without tuning.",
                style = MaterialTheme.typography.bodySmall, color = Party.Muted,
            )
        }
    }
}

@Composable
private fun CheckRow(icon: ImageVector, label: String, done: Boolean, action: Pair<String, () -> Unit>?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 40.dp)) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
            tint = if (done) Party.Green else Party.Muted, modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Icon(icon, null, tint = Party.Muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        action?.let { (text, onClick) -> TextButton(onClick = onClick) { Text(text) } }
    }
}

/** Pinned mini player for the cover screen: always-reachable play/pause and party switch. */
@Composable
fun MiniPlayerBar(
    np: NowPlaying,
    state: PartyState,
    accent: Color,
    onPlayPause: () -> Unit,
    onParty: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(Party.SurfaceHigh)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val art = np.art
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
            if (art != null) Image(art.asImageBitmap(), null, Modifier.size(44.dp), contentScale = ContentScale.Crop)
            else Icon(Icons.Rounded.MusicNote, null)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(np.title ?: "Nothing playing", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.running) {
                    LiveBars(state.captureLevelDb, np.isPlaying, Modifier.height(12.dp), color = Party.Green, barWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (state.running) "${state.speakers.count { it.active }} speakers live" else "Party off",
                    style = MaterialTheme.typography.labelSmall, color = Party.Muted, maxLines = 1,
                )
            }
        }
        FilledIconButton(
            onClick = onPlayPause, shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Party.Green, contentColor = Party.Bg),
        ) { Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play") }
        Spacer(Modifier.width(6.dp))
        FilledIconButton(
            onClick = onParty, shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (state.running) Party.Cyan else Party.Violet, contentColor = Party.Bg),
        ) { Icon(if (state.running) Icons.Rounded.Stop else Icons.Rounded.Celebration, if (state.running) "Stop party" else "Start party") }
    }
}

/** Shown when Android reports no usable outputs at all. */
@Composable
fun EmptySpeakersCard(onOpenBluetooth: () -> Unit) {
    PartyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientBox(Party.Cool, Modifier.size(48.dp).clip(CircleShape)) { Icon(Icons.Rounded.Speaker, null) }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("No speakers yet", style = MaterialTheme.typography.titleMedium)
                Text("Connect Bluetooth speakers and they'll pop up here.", style = MaterialTheme.typography.bodySmall, color = Party.Muted)
            }
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Party.SurfaceHigh)
                .clickable(role = Role.Button, onClick = onOpenBluetooth).padding(12.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Open Bluetooth settings", color = Party.Cyan) }
    }
}
