package com.codemew.bluembox.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.codemew.bluembox.BluemBoxApp
import com.codemew.bluembox.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Quick Settings tile: start or stop the party from the notification shade. Useful on the
 * Fold's cover screen, where opening the full app takes more taps.
 * Starting goes through the activity: in Dual audio mode it opens Media output; in Sync mode
 * Android must ask for capture consent there.
 */
class PartyTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val engine get() = (application as BluemBoxApp).engine

    override fun onStartListening() {
        job = scope.launch {
            engine.state.map { it.running to it.speakers.count { s -> s.active } }.distinctUntilChanged().collect { (running, n) ->
                qsTile?.apply {
                    state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    subtitle = if (running) "$n speaker${if (n == 1) "" else "s"}" else "Off"
                    updateTile()
                }
            }
        }
    }

    override fun onStopListening() { job?.cancel(); job = null }

    override fun onClick() {
        if (engine.isRunning) { PartyService.stop(this); return }
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_START_PARTY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
