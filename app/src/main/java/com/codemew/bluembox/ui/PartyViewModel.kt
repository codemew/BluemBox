package com.codemew.bluembox.ui

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import com.codemew.bluembox.BluemBoxApp
import com.codemew.bluembox.audio.TestSignal
import com.codemew.bluembox.devices.ChannelMode
import com.codemew.bluembox.devices.MediaOutputPanel
import com.codemew.bluembox.devices.PartyMode
import com.codemew.bluembox.service.PartyService
import kotlinx.coroutines.flow.MutableStateFlow

class PartyViewModel(app: Application) : AndroidViewModel(app), PartyActions {
    private val a = app as BluemBoxApp
    val engine = a.engine
    val spotify = a.spotify
    val devices = a.devices

    val state = engine.state
    val nowPlaying = spotify.nowPlaying
    val spotifyAccess = spotify.hasAccess
    val paired = devices.paired
    val startError = PartyService.lastError
    /** Which panel the last tap really opened, for the diagnostics report. */
    val lastPanel = MutableStateFlow<MediaOutputPanel.Opened?>(null)

    fun onResume() { spotify.refresh(); devices.refresh() }

    override fun stopParty() = PartyService.stop(a)
    override fun autoSync() = engine.runAutoSync()
    override fun cancelAutoSync() = engine.cancelAutoSync()
    override fun resetSync() = engine.resetSync()
    override fun toggleClicks() = engine.setTestSignal(if (engine.testSignal == TestSignal.CLICKS) TestSignal.NONE else TestSignal.CLICKS)
    override fun setSpotifyOnly(v: Boolean) = engine.setSpotifyOnly(v)
    override fun setPartyMode(mode: PartyMode) {
        // Dual audio needs no capture, so a running Sync party ends when switching to it.
        if (mode == PartyMode.DUAL_AUDIO && engine.isRunning) PartyService.stop(a)
        if (mode == PartyMode.DUAL_AUDIO) PartyService.lastError.value = null
        engine.setPartyMode(mode)
    }

    override fun setEnabled(key: String, v: Boolean) = devices.update(key) { it.copy(enabled = v) }
    override fun setVolume(key: String, v: Float) = devices.update(key) { it.copy(volume = v) }
    override fun setOffset(key: String, ms: Double) = devices.update(key) { it.copy(userOffsetMs = ms.coerceIn(-MAX_OFFSET, MAX_OFFSET)) }
    override fun nudgeOffset(key: String, deltaMs: Double) = setOffset(key, devices.settingsFor(key).userOffsetMs + deltaMs)

    override fun setChannelMode(key: String, mode: ChannelMode) = devices.update(key) { it.copy(channelMode = mode) }
    override fun rename(key: String, name: String) = devices.update(key) { it.copy(nickname = name.trim().take(32).ifEmpty { null }) }
    override fun setMasterVolume(v: Float) { engine.masterVolume = v }

    override fun setSleepTimer(minutes: Int?) = engine.setSleepTimer(minutes)
    override fun identify(key: String) = engine.identify(key)
    override fun saveScene(name: String) = devices.saveScene(name)
    override fun applyScene(name: String) = devices.applyScene(name)
    override fun deleteScene(name: String) = devices.deleteScene(name)
    val scenes = devices.scenes

    override fun setTone(key: String, bassDb: Double, trebleDb: Double) = devices.update(key) {
        it.copy(bassDb = bassDb.coerceIn(-12.0, 12.0), trebleDb = trebleDb.coerceIn(-12.0, 12.0))
    }
    override fun measureSpeaker(key: String) = engine.runAutoSync(onlyKey = key)
    override fun matchVolumes() = engine.matchVolumes()

    override fun grantSpotifyAccess() { a.startActivity(spotify.accessSettingsIntent()) }
    override fun openSpotify() = spotify.openSpotify()
    override fun playPause() = spotify.playPause()
    override fun next() = spotify.next()
    override fun previous() = spotify.previous()

    override fun openBluetoothSettings() {
        a.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun openOutputSwitcher() {
        lastPanel.value = devices.outputPanel.open()
    }

    companion object { const val MAX_OFFSET = 400.0 }
}
