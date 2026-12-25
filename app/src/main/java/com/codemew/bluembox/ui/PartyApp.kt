package com.codemew.bluembox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.codemew.bluembox.devices.Scene
import com.codemew.bluembox.ui.components.DiagnosticsDialog
import com.codemew.bluembox.ui.components.EmptySpeakersCard
import com.codemew.bluembox.ui.components.ScenesCard
import com.codemew.bluembox.ui.components.MiniPlayerBar
import com.codemew.bluembox.ui.components.SetupChecklistCard
import com.codemew.bluembox.ui.components.rememberArtAccent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.devices.DeviceKind
import com.codemew.bluembox.devices.MediaOutputPanel
import com.codemew.bluembox.devices.PanelActivity
import com.codemew.bluembox.devices.PartyMode
import com.codemew.bluembox.ui.components.ConnectedSpeakersCard
import com.codemew.bluembox.ui.components.DualAudioCard
import com.codemew.bluembox.devices.PairedSpeaker
import com.codemew.bluembox.spotify.NowPlaying
import com.codemew.bluembox.ui.components.HelpDialog
import com.codemew.bluembox.ui.components.Header
import com.codemew.bluembox.ui.components.NowPlayingCard
import com.codemew.bluembox.ui.components.PairedSpeakersCard
import com.codemew.bluembox.ui.components.StandbySpeakersCard
import com.codemew.bluembox.ui.components.PartyControlsCard
import com.codemew.bluembox.ui.components.SectionTitle
import com.codemew.bluembox.ui.components.SpeakerCard
import com.codemew.bluembox.ui.components.SyncTimelineCard
import com.codemew.bluembox.ui.components.WarningsCard
import com.codemew.bluembox.ui.theme.Party

/**
 * How the screen is arranged. Galaxy Z Fold:
 *  - Cover screen (~ 6.5", tall & narrow)  -> [Compact]   one scrolling column, thumb-reachable controls
 *  - Inner screen open flat (~ 8")          -> [TwoPane]   party/now-playing pane + speaker grid, split at the hinge
 *  - Inner screen half-folded like a book   -> [TwoPane]   same, each pane on its own half
 *  - Half-folded on a table (Flex Mode)     -> [Tabletop]  stage on the top half, controls on the bottom half
 */
sealed interface PartyLayout {
    data object Compact : PartyLayout
    data class TwoPane(val firstPaneWidth: Dp?, val gap: Dp) : PartyLayout
    data class Tabletop(val topHeight: Dp, val gap: Dp) : PartyLayout
}

@Composable
fun PartyApp(vm: PartyViewModel, layoutInfo: WindowLayoutInfo?, onStartParty: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val np by vm.nowPlaying.collectAsStateWithLifecycle()
    val access by vm.spotifyAccess.collectAsStateWithLifecycle()
    val paired by vm.paired.collectAsStateWithLifecycle()
    val startError by vm.startError.collectAsStateWithLifecycle()
    val scenes by vm.scenes.collectAsStateWithLifecycle()
    val lastPanel by vm.lastPanel.collectAsStateWithLifecycle()
    val panelActivities = remember { vm.devices.outputPanel.samsungActivities() }
    PartyScreen(
        content = ContentModel(state, np, access, paired, startError, vm.spotify.isInstalled, scenes, panelActivities, lastPanel),
        actions = vm,
        layoutInfo = layoutInfo,
        onStartParty = onStartParty,
    )
}

@Composable
fun PartyScreen(content: ContentModel, actions: PartyActions, layoutInfo: WindowLayoutInfo?, onStartParty: () -> Unit) {
    var showHelp by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    val accent by animateColorAsState(rememberArtAccent(content.np.art), tween(900), label = "accent")
    Surface(color = Party.Bg, contentColor = MaterialTheme.colorScheme.onSurface) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .drawBehind {
                // Soft glow tinted by the album art: the room "lights up" with the song.
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = if (content.state.running) 0.30f else 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.15f, 0f),
                        radius = maxOf(size.width, size.height) * 0.75f,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(Party.Cyan.copy(alpha = if (content.state.running) 0.10f else 0.05f), Color.Transparent),
                        center = Offset(size.width, size.height),
                        radius = maxOf(size.width, size.height) * 0.6f,
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
    ) {
        val fold = layoutInfo?.displayFeatures.orEmpty().filterIsInstance<FoldingFeature>().firstOrNull()
        val layout: PartyLayout = with(density) {
            when {
                fold != null && fold.orientation == FoldingFeature.Orientation.HORIZONTAL &&
                    fold.state == FoldingFeature.State.HALF_OPENED ->
                    PartyLayout.Tabletop(fold.bounds.top.toDp(), (fold.bounds.height().toDp()).coerceAtLeast(16.dp))
                fold != null && fold.orientation == FoldingFeature.Orientation.VERTICAL && maxWidth >= 560.dp ->
                    PartyLayout.TwoPane(fold.bounds.left.toDp(), fold.bounds.width().toDp().coerceAtLeast(24.dp))
                maxWidth >= 600.dp -> PartyLayout.TwoPane(null, 24.dp)
                else -> PartyLayout.Compact
            }
        }
        val a = Actions(vm = actions, onStartParty = onStartParty, onHelp = { showHelp = true }, onDiagnostics = { showDiagnostics = true }, accent = accent)
        when (layout) {
            PartyLayout.Compact -> CompactLayout(content, a)
            is PartyLayout.TwoPane -> TwoPaneLayout(content, a, layout, maxWidth)
            is PartyLayout.Tabletop -> TabletopLayout(content, a, layout)
        }
    }
    }
    if (showHelp) HelpDialog { showHelp = false }
    if (showDiagnostics) DiagnosticsDialog(content.state, content.panelActivities, content.lastPanel) { showDiagnostics = false }
}

data class ContentModel(
    val state: PartyState,
    val np: NowPlaying,
    val access: Boolean,
    val paired: List<PairedSpeaker>,
    val startError: String?,
    val spotifyInstalled: Boolean,
    val scenes: List<Scene> = emptyList(),
    val panelActivities: List<PanelActivity> = emptyList(),
    val lastPanel: MediaOutputPanel.Opened? = null,
) {
    /** Dual audio mode, and no Sync party left running. */
    val dualAudio: Boolean get() = state.mode == PartyMode.DUAL_AUDIO && !state.running
}

private class Actions(
    val vm: PartyActions,
    val onStartParty: () -> Unit,
    val onHelp: () -> Unit,
    val onDiagnostics: () -> Unit,
    val accent: Color,
)

private val horizontalInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)

// ---------------------------------------------------------------- Cover screen

@Composable
private fun CompactLayout(c: ContentModel, a: Actions) {
    val listState = rememberLazyListState()
    // Once the big controls scroll away, a mini player keeps play/pause and the party switch under the thumb.
    val showMini by remember { derivedStateOf { listState.firstVisibleItemIndex >= 3 } }
    Box(Modifier.fillMaxSize().windowInsetsPadding(horizontalInsets)) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(c.state.running, a.onHelp, a.onDiagnostics) }
            warnings(c)
            item { NowPlayingCard(c.np, c.access, c.spotifyInstalled, a.vm, large = false) }
            item { PartyControls(c, a, compact = true) }
            setup(c, a)
            if (c.state.running) item { SyncTimelineCard(c.state) }
            speakers(c, a)
        }
        AnimatedVisibility(
            visible = showMini,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            MiniPlayerBar(
                np = c.np, state = c.state, accent = a.accent,
                onPlayPause = a.vm::playPause,
                onParty = if (c.state.running) a.vm::stopParty else a.onStartParty,
            )
        }
    }
}

// ---------------------------------------------------------------- Inner screen

@Composable
private fun TwoPaneLayout(c: ContentModel, a: Actions, layout: PartyLayout.TwoPane, totalWidth: Dp) {
    val first = (layout.firstPaneWidth ?: (totalWidth * 0.42f)).coerceIn(300.dp, totalWidth - 300.dp)
    Row(Modifier.fillMaxSize().windowInsetsPadding(horizontalInsets)) {
        LazyColumn(
            Modifier.width(first).fillMaxHeight(),
            contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(c.state.running, a.onHelp, a.onDiagnostics) }
            item { NowPlayingCard(c.np, c.access, c.spotifyInstalled, a.vm, large = true) }
            item { PartyControls(c, a, compact = false) }
            setup(c, a)
            if (c.state.running) item { SyncTimelineCard(c.state) }
        }
        Spacer(Modifier.width(layout.gap))
        val rightWidth = totalWidth - first - layout.gap
        LazyVerticalGrid(
            columns = if (rightWidth >= 640.dp) GridCells.Fixed(2) else GridCells.Fixed(1),
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            c.state.warnings.takeIf { it.isNotEmpty() }?.let { w ->
                item(span = { GridItemSpan(maxLineSpan) }) { WarningsCard(w) }
            }
            c.startError?.takeUnless { c.dualAudio }?.let { e -> item(span = { GridItemSpan(maxLineSpan) }) { WarningsCard(listOf(e)) } }
            if (c.dualAudio) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Speakers", "${c.state.connectedBluetooth.size} connected") }
                item(span = { GridItemSpan(maxLineSpan) }) { ConnectedSpeakersCard(c.state, a.vm::openBluetoothSettings) }
                item(span = { GridItemSpan(maxLineSpan) }) { PairedSpeakersCard(c.paired, a.vm::openBluetoothSettings) }
                return@LazyVerticalGrid
            }
            item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Speakers", "${c.state.speakers.count { it.active }} live") }
            if (c.state.speakers.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptySpeakersCard(a.vm::openBluetoothSettings) }
            items(c.state.speakers, key = { it.device.key }) { s -> SpeakerCard(s, a.vm, expandedByDefault = true) }
            if (c.state.silentStandby.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Standby(c, a) }
            item(span = { GridItemSpan(maxLineSpan) }) { Scenes(c, a) }
            item(span = { GridItemSpan(maxLineSpan) }) { PairedSpeakersCard(c.paired, a.vm::openBluetoothSettings) }
        }
    }
}

// ---------------------------------------------------------------- Flex mode (half folded on a table)

@Composable
private fun TabletopLayout(c: ContentModel, a: Actions, layout: PartyLayout.Tabletop) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(horizontalInsets)) {
        Row(
            Modifier.fillMaxWidth().height(layout.topHeight)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                NowPlayingCard(c.np, c.access, c.spotifyInstalled, a.vm, large = false, stage = true)
            }
            if (c.state.running) Box(Modifier.weight(1f).fillMaxHeight()) { SyncTimelineCard(c.state, Modifier.fillMaxHeight()) }
        }
        Spacer(Modifier.height(layout.gap))
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { PartyControls(c, a, compact = true) }
            setup(c, a)
            warnings(c)
            speakers(c, a)
        }
    }
}

// ---------------------------------------------------------------- shared pieces

@Composable
private fun PartyControls(c: ContentModel, a: Actions, compact: Boolean) {
    if (c.dualAudio) {
        DualAudioCard(c.state, compact, onStart = a.onStartParty, onUseSync = { a.vm.setPartyMode(PartyMode.SYNC) })
        return
    }
    PartyControlsCard(
        state = c.state,
        compact = compact,
        onStart = a.onStartParty,
        onStop = a.vm::stopParty,
        onAutoSync = a.vm::autoSync,
        onCancelAutoSync = a.vm::cancelAutoSync,
        onClicks = a.vm::toggleClicks,
        onReset = a.vm::resetSync,
        onSpotifyOnly = a.vm::setSpotifyOnly,
        onMasterVolume = a.vm::setMasterVolume,
        onSleepTimer = a.vm::setSleepTimer,
        onMatchVolumes = a.vm::matchVolumes,
        onUseDualAudio = { a.vm.setPartyMode(PartyMode.DUAL_AUDIO) },
    )
}

@Composable
private fun Standby(c: ContentModel, a: Actions) = StandbySpeakersCard(
    standby = c.state.silentStandby,
    playingName = c.state.speakers.firstOrNull { it.device.isSpotifyDirect && it.device.kind == DeviceKind.BLUETOOTH }?.displayName,
    onOutputSwitcher = a.vm::openOutputSwitcher,
    onOpenBluetooth = a.vm::openBluetoothSettings,
)

@Composable
private fun Scenes(c: ContentModel, a: Actions) =
    ScenesCard(c.scenes, onApply = a.vm::applyScene, onSave = a.vm::saveScene, onDelete = a.vm::deleteScene)

private fun LazyListScope.warnings(c: ContentModel) {
    val all = listOfNotNull(c.startError?.takeUnless { c.dualAudio }) + c.state.warnings
    if (all.isNotEmpty()) item { WarningsCard(all) }
}

private fun LazyListScope.setup(c: ContentModel, a: Actions) {
    if (!c.state.running && !c.dualAudio) item {
        SetupChecklistCard(
            state = c.state, spotifyInstalled = c.spotifyInstalled, hasAccess = c.access,
            onInstallSpotify = a.vm::openSpotify, onGrantAccess = a.vm::grantSpotifyAccess,
            onOpenBluetooth = a.vm::openBluetoothSettings,
        )
    }
}

private fun LazyListScope.speakers(c: ContentModel, a: Actions) {
    if (c.dualAudio) {
        item { SectionTitle("Speakers", "${c.state.connectedBluetooth.size} connected") }
        item { ConnectedSpeakersCard(c.state, a.vm::openBluetoothSettings) }
        item { PairedSpeakersCard(c.paired, a.vm::openBluetoothSettings) }
        return
    }
    item { SectionTitle("Speakers", "${c.state.speakers.count { it.active }} live") }
    if (c.state.speakers.isEmpty()) item { EmptySpeakersCard(a.vm::openBluetoothSettings) }
    items(c.state.speakers, key = { it.device.key }) { s -> SpeakerCard(s, a.vm, expandedByDefault = false) }
    if (c.state.silentStandby.isNotEmpty()) item { Standby(c, a) }
    item { Scenes(c, a) }
    item { PairedSpeakersCard(c.paired, a.vm::openBluetoothSettings) }
}
