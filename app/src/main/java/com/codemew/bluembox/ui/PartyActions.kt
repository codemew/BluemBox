package com.codemew.bluembox.ui

import com.codemew.bluembox.devices.ChannelMode
import com.codemew.bluembox.devices.PartyMode

/** Everything the party screen can ask for. Implemented by [PartyViewModel]; faked in screenshot tests. */
interface PartyActions {
    fun stopParty()
    fun autoSync()
    fun cancelAutoSync()
    fun resetSync()
    fun toggleClicks()
    fun setSpotifyOnly(v: Boolean)
    fun setPartyMode(mode: PartyMode)
    fun setEnabled(key: String, v: Boolean)
    fun setVolume(key: String, v: Float)
    fun setOffset(key: String, ms: Double)
    fun nudgeOffset(key: String, deltaMs: Double)
    fun setChannelMode(key: String, mode: ChannelMode)
    fun rename(key: String, name: String)
    fun setMasterVolume(v: Float)
    fun setSleepTimer(minutes: Int?)
    fun identify(key: String)
    fun saveScene(name: String)
    fun applyScene(name: String)
    fun deleteScene(name: String)
    fun setTone(key: String, bassDb: Double, trebleDb: Double)
    fun measureSpeaker(key: String)
    fun matchVolumes()
    fun openBluetoothSettings()
    /** Samsung's Media output panel (where Dual audio picks two speakers), else Android's switcher, else Bluetooth settings. */
    fun openOutputSwitcher()
    fun grantSpotifyAccess()
    fun openSpotify()
    fun playPause()
    fun next()
    fun previous()
}
