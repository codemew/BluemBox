package com.codemew.bluembox.ui.components

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codemew.bluembox.spotify.NowPlaying
import com.codemew.bluembox.ui.PartyActions
import com.codemew.bluembox.ui.theme.Party
import kotlinx.coroutines.delay

@Composable
fun NowPlayingCard(
    np: NowPlaying,
    hasAccess: Boolean,
    spotifyInstalled: Boolean,
    actions: PartyActions,
    large: Boolean,
    stage: Boolean = false,
) {
    PartyCard(if (stage) Modifier.fillMaxHeight() else Modifier) {
        if (stage) {
            // Flex mode: album art + titles centred on the upper half, like a little stage.
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Art(np, Modifier.size(150.dp))
                    Column(Modifier.weight(1f, fill = false)) { Titles(np, spotifyInstalled, large = true) }
                }
            }
        } else if (large) {
            Art(np, Modifier.fillMaxWidth(0.8f).widthIn(max = 280.dp).aspectRatio(1f).align(Alignment.CenterHorizontally))
            Titles(np, spotifyInstalled, large = true)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Art(np, Modifier.size(64.dp))
                Column(Modifier.weight(1f)) { Titles(np, spotifyInstalled, large = false) }
            }
        }
        Progress(np)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions::previous, enabled = hasAccess) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(30.dp)) }
            FilledIconButton(
                onClick = actions::playPause,
                modifier = Modifier.size(if (large) 64.dp else 52.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Party.Green, contentColor = Party.Bg),
            ) {
                Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Pause" else "Play", Modifier.size(32.dp))
            }
            IconButton(onClick = actions::next, enabled = hasAccess) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(30.dp)) }
        }
        if (!hasAccess) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Allow notification access to see and control what Spotify is playing.",
                    style = MaterialTheme.typography.bodySmall, color = Party.Muted, modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = actions::grantSpotifyAccess) { Text("Allow") }
            }
        }
    }
}

@Composable
private fun Art(np: NowPlaying, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val art = np.art
    if (art != null) {
        Image(art.asImageBitmap(), null, modifier.clip(shape), contentScale = ContentScale.Crop)
    } else {
        GradientBox(Party.Glow, modifier.clip(shape)) {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(36.dp))
        }
    }
}

@Composable
private fun Titles(np: NowPlaying, spotifyInstalled: Boolean, large: Boolean) {
    Column {
        Text(
            np.title ?: if (spotifyInstalled) "Play something on Spotify" else "Spotify isn't installed",
            style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(np.artist, np.album).joinToString(" • ").ifEmpty { "BluemBox sends it to every speaker" },
            style = MaterialTheme.typography.bodyMedium, color = Party.Muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Progress(np: NowPlaying) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(np.isPlaying) {
        while (np.isPlaying) { now = SystemClock.elapsedRealtime(); delay(500) }
    }
    if (np.durationMs <= 0) return
    val pos = if (np.isPlaying) np.positionMs + ((now - np.positionUpdatedAt) * np.speed).toLong() else np.positionMs
    Box(Modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = { (pos.toFloat() / np.durationMs).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().clip(CircleShape),
            color = Party.Green,
            trackColor = Party.SurfaceHigh,
            drawStopIndicator = {},
        )
    }
}
