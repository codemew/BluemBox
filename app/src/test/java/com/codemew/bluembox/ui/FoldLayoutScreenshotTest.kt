package com.codemew.bluembox.ui

import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioDeviceInfo
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import com.codemew.bluembox.audio.CalibrationState
import com.codemew.bluembox.audio.PartyState
import com.codemew.bluembox.audio.SpeakerStatus
import com.codemew.bluembox.devices.DeviceKind
import com.codemew.bluembox.devices.OutputDevice
import com.codemew.bluembox.devices.PairedSpeaker
import com.codemew.bluembox.spotify.NowPlaying
import com.codemew.bluembox.ui.theme.BluemBoxTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.AudioDeviceInfoBuilder
import java.io.File

/**
 * Renders the party screen at Galaxy Z Fold screen sizes so layouts can be reviewed without a device.
 * Output: PNG files in app/build/screenshots
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class FoldLayoutScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun dev(type: Int, name: String) =
        AudioDeviceInfoBuilder.newBuilder().setType(type).build()

    private fun speaker(
        name: String, kind: DeviceKind, type: Int, direct: Boolean = false, enabled: Boolean = true,
        offset: Double = Double.NaN, user: Double = 0.0, lat: Double = 180.0,
        nickname: String? = null, channel: com.codemew.bluembox.devices.ChannelMode = com.codemew.bluembox.devices.ChannelMode.STEREO,
        calibrated: Boolean = true,
    ) = SpeakerStatus(
        device = OutputDevice("k-$name", name, kind, dev(type, name), direct),
        displayName = nickname ?: name, channelMode = channel,
        enabled = enabled, volume = 0.85f, userOffsetMs = user, acousticOffsetMs = if (calibrated) 14.0 else Double.NaN,
        directLagMs = if (direct) 262.0 else Double.NaN, active = enabled,
        measuredLatencyMs = lat, targetLatencyMs = 248.0, minLatencyMs = 151.0,
        arrivalMs = 262.0 + offset, offsetFromPartyMs = offset, atFloor = false, hasTimestamps = true,
        routingProblem = null, error = null,
        bassDb = if (channel == com.codemew.bluembox.devices.ChannelMode.LEFT) 4.0 else 0.0,
        calibratedAtMs = if (calibrated) System.currentTimeMillis() - 7 * 60_000L else 0L,
    )

    private val content = ContentModel(
        state = PartyState(
            mode = com.codemew.bluembox.devices.PartyMode.SYNC,
            running = true, captureLevelDb = -14f, partyLagMs = 262.0, masterVolume = 0.8f, sleepRemainingMs = 42 * 60_000L,
            loudnessDb = mapOf("k-Sony ULT Field 1" to -18.0, "k-Galaxy Buds Core" to -24.5),
            speakers = listOf(
                speaker("JBL Flip 6", DeviceKind.BLUETOOTH, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, direct = true, offset = 0.0),
                speaker("Sony ULT Field 1", DeviceKind.BLUETOOTH, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, offset = 0.8, nickname = "Left tower", channel = com.codemew.bluembox.devices.ChannelMode.LEFT),
                speaker("Galaxy Buds Core", DeviceKind.LE_AUDIO, AudioDeviceInfo.TYPE_BLE_HEADSET, offset = 7.0, user = 6.0, calibrated = false),
                speaker("Phone speaker", DeviceKind.PHONE_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, enabled = false),
            ),
            calibration = CalibrationState.Done("Spotify direct: 262 ms\nSony ULT Field 1: 263 ms (+14 ms beyond Android's estimate)"),
        ),
        np = NowPlaying(title = "Midnight Frequencies", artist = "The Wavelengths", album = "Afterglow", art = fakeArt(), isPlaying = false, durationMs = 214_000, positionMs = 81_000),
        access = true,
        paired = listOf(PairedSpeaker("00:11", "Marshall Emberton"), PairedSpeaker("00:22", "UE Boom 3")),
        startError = null,
        spotifyInstalled = true,
        scenes = listOf(
            com.codemew.bluembox.devices.Scene("Backyard", emptyMap()),
            com.codemew.bluembox.devices.Scene("Living room", emptyMap()),
        ),
    )

    /** Sunset-coloured stand-in for album art, to exercise the ambient glow. */
    private fun fakeArt(): Bitmap {
        val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 64f, 64f, 0xFFFF6B35.toInt(), 0xFFB5179E.toInt(), android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, 64f, 64f, p)
        c.drawCircle(40f, 26f, 12f, android.graphics.Paint().apply { color = 0xFFFFD166.toInt() })
        return b
    }

    private val noop = object : PartyActions {
        override fun stopParty() {}
        override fun autoSync() {}
        override fun cancelAutoSync() {}
        override fun resetSync() {}
        override fun toggleClicks() {}
        override fun setSpotifyOnly(v: Boolean) {}
        override fun setPartyMode(mode: com.codemew.bluembox.devices.PartyMode) {}
        override fun setEnabled(key: String, v: Boolean) {}
        override fun setVolume(key: String, v: Float) {}
        override fun setOffset(key: String, ms: Double) {}
        override fun nudgeOffset(key: String, deltaMs: Double) {}
        override fun openBluetoothSettings() {}
        override fun openOutputSwitcher() {}
        override fun grantSpotifyAccess() {}
        override fun openSpotify() {}
        override fun setChannelMode(key: String, mode: com.codemew.bluembox.devices.ChannelMode) {}
        override fun rename(key: String, name: String) {}
        override fun setMasterVolume(v: Float) {}
        override fun setSleepTimer(minutes: Int?) {}
        override fun setTone(key: String, bassDb: Double, trebleDb: Double) {}
        override fun measureSpeaker(key: String) {}
        override fun matchVolumes() {}
        override fun identify(key: String) {}
        override fun saveScene(name: String) {}
        override fun applyScene(name: String) {}
        override fun deleteScene(name: String) {}
        override fun playPause() {}
        override fun next() {}
        override fun previous() {}
    }

    private fun fold(bounds: Rect, orientation: FoldingFeature.Orientation, state: FoldingFeature.State) = object : FoldingFeature {
        override val bounds = bounds
        override val isSeparating = state == FoldingFeature.State.HALF_OPENED
        override val occlusionType = FoldingFeature.OcclusionType.NONE
        override val orientation = orientation
        override val state = state
    }

    private fun shoot(
        name: String, qualifiers: String, layout: WindowLayoutInfo?,
        model: ContentModel = content, scrollTo: Int? = null,
    ) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        rule.setContent { BluemBoxTheme { PartyScreen(model, noop, layout) {} } }
        rule.waitForIdle()
        if (scrollTo != null) {
            rule.onNode(hasScrollToIndexAction()).performScrollToIndex(scrollTo)
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
        }
        val view = rule.activity.window.decorView.rootView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // Cover screen: ~6.5", 21:9 -> about 412 x 915 dp.
    @Test fun coverScreen() = shoot("cover", "w412dp-h915dp-xxhdpi", null)

    @Test fun coverScreenBeforeParty() = shoot(
        "cover_setup", "w412dp-h915dp-xxhdpi", null,
        model = content.copy(state = content.state.copy(running = false, calibration = CalibrationState.Idle), access = false),
    )

    // The common real-world case: two classic Bluetooth speakers connected, Android plays to only one.
    @Test fun coverScreenSpeakerOnStandby() = shoot(
        "cover_standby", "w412dp-h2000dp-xxhdpi", null,
        model = content.copy(
            state = PartyState(
                mode = com.codemew.bluembox.devices.PartyMode.SYNC,
                speakers = listOf(
                    speaker("Fenda F550X", DeviceKind.BLUETOOTH, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, direct = true, calibrated = false),
                    speaker("Phone speaker", DeviceKind.PHONE_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, enabled = false),
                ),
                standby = listOf(PairedSpeaker("AA:BB:CC:DD:EE:FF", "JBL SB510")),
                warnings = listOf("JBL SB510 is connected, but Android plays media to only one classic Bluetooth speaker at a time (now Fenda F550X). See \"Connected but not playing\" for ways to use both."),
            ),
            paired = emptyList(),
        ),
    )

    // Samsung Dual audio mode (the default): no capture, the phone's Bluetooth plays to both speakers.
    private val dualAudio = content.copy(
        state = PartyState(
            mode = com.codemew.bluembox.devices.PartyMode.DUAL_AUDIO,
            samsungPanel = true,
            speakers = listOf(
                speaker("Fenda F550X", DeviceKind.BLUETOOTH, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, direct = true),
                speaker("Phone speaker", DeviceKind.PHONE_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, enabled = false),
            ),
            standby = listOf(PairedSpeaker("AA:BB:CC:DD:EE:FF", "JBL CINEMA SB510")),
        ),
        paired = emptyList(),
        startError = "Party mode needs permission to capture audio playing on the phone.",
    )

    @Test fun coverScreenDualAudio() = shoot("cover_dual", "w412dp-h1400dp-xxhdpi", null, model = dualAudio)

    // Dual audio on: AudioManager still lists one Bluetooth output, but Bluetooth streams to both speakers.
    @Test fun coverScreenDualAudioOn() = shoot(
        "cover_dual_on", "w412dp-h1400dp-xxhdpi", null,
        model = dualAudio.copy(state = dualAudio.state.copy(bluetoothPlaying = listOf("Fenda F550X", "JBL CINEMA SB510"))),
    )

    @Test fun coverScreenDualAudioOneSpeakerMuted() = shoot(
        "cover_dual_one", "w412dp-h1400dp-xxhdpi", null,
        model = dualAudio.copy(
            state = dualAudio.state.copy(
                bluetoothPlaying = listOf("Fenda F550X"), mediaVolume = 0f,
                warnings = listOf("Media volume is at 0 on Fenda F550X, so it's silent. Turn it up with the volume keys."),
            ),
        ),
    )

    @Test fun secondSpeakerFedByDualAudioIsNotReportedSilent() {
        val on = dualAudio.state.copy(bluetoothPlaying = listOf("Fenda F550X", "JBL CINEMA SB510"))
        org.junit.Assert.assertTrue(on.playingOnBoth)
        org.junit.Assert.assertTrue(on.silentStandby.isEmpty())
        org.junit.Assert.assertEquals(1, on.copy(bluetoothPlaying = listOf("Fenda F550X")).silentStandby.size)
    }

    @Test fun innerScreenDualAudio() = shoot(
        "inner_dual", "w884dp-h832dp-xhdpi",
        WindowLayoutInfo(listOf(fold(Rect(884, 0, 884, 1664), FoldingFeature.Orientation.VERTICAL, FoldingFeature.State.FLAT))),
        model = dualAudio,
    )

    @Test fun coverScreenScrolledMiniPlayer() = shoot("cover_scrolled", "w412dp-h915dp-xxhdpi", null, scrollTo = 6)

    @Test fun coverScreenFullLength() = shoot("cover_full", "w412dp-h2200dp-xxhdpi", null)

    // Inner screen open flat: ~8", near square -> about 884 x 832 dp; hinge down the middle.
    @Test fun innerScreenFlat() = shoot(
        "inner_flat", "w884dp-h832dp-xhdpi",
        WindowLayoutInfo(listOf(fold(Rect(884, 0, 884, 1664), FoldingFeature.Orientation.VERTICAL, FoldingFeature.State.FLAT))),
    )

    @Test fun innerScreenFullLength() = shoot(
        "inner_full", "w884dp-h2000dp-xhdpi",
        WindowLayoutInfo(listOf(fold(Rect(884, 0, 884, 4000), FoldingFeature.Orientation.VERTICAL, FoldingFeature.State.FLAT))),
    )

    // Half folded, landscape on a table (Flex mode): hinge across the middle.
    @Test fun innerScreenTabletop() = shoot(
        "inner_tabletop", "w832dp-h884dp-land-xhdpi",
        WindowLayoutInfo(listOf(fold(Rect(0, 884, 1664, 884), FoldingFeature.Orientation.HORIZONTAL, FoldingFeature.State.HALF_OPENED))),
    )
}
