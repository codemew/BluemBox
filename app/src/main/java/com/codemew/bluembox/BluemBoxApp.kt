package com.codemew.bluembox

import android.app.Application
import com.codemew.bluembox.audio.PartyEngine
import com.codemew.bluembox.devices.DeviceRepository
import com.codemew.bluembox.spotify.SpotifyBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class BluemBoxApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var devices: DeviceRepository; private set
    lateinit var spotify: SpotifyBridge; private set
    lateinit var engine: PartyEngine; private set

    override fun onCreate() {
        super.onCreate()
        devices = DeviceRepository(this).also { it.start(appScope) }
        spotify = SpotifyBridge(this).also { it.refresh() }
        engine = PartyEngine(this, devices, spotify)
    }
}
