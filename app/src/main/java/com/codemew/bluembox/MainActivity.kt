package com.codemew.bluembox

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.window.layout.WindowInfoTracker
import com.codemew.bluembox.service.PartyService
import com.codemew.bluembox.ui.PartyApp
import com.codemew.bluembox.ui.PartyViewModel
import com.codemew.bluembox.devices.PartyMode
import com.codemew.bluembox.ui.theme.BluemBoxTheme

class MainActivity : ComponentActivity() {
    private val vm: PartyViewModel by viewModels()

    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) PartyService.start(this, r.resultCode, data)
        else PartyService.lastError.value = "Party mode needs permission to capture audio playing on the phone."
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.RECORD_AUDIO] == true) launchProjection()
        else PartyService.lastError.value = "BluemBox needs the microphone permission: Android uses it to allow capturing Spotify's audio, and Auto-Sync listens to the speakers with it."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val layoutInfo = WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this)
        setContent {
            val info by layoutInfo.collectAsState(initial = null)
            BluemBoxTheme {
                PartyApp(vm = vm, layoutInfo = info, onStartParty = ::startParty)
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Quick Settings tile / app shortcut: jump straight into starting the party. */
    private fun handleIntent(intent: Intent?) {
        if (intent?.action != ACTION_START_PARTY) return
        intent.action = null // don't re-trigger after rotation / fold
        if (!(application as BluemBoxApp).engine.isRunning) startParty()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    private val bluetoothPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.devices.refresh()
        vm.openOutputSwitcher()
    }

    private fun startParty() {
        if (vm.state.value.mode == PartyMode.DUAL_AUDIO) {
            // Samsung Dual audio: the phone's own Bluetooth plays to both speakers. No capture, no screen sharing.
            PartyService.lastError.value = null
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) vm.openOutputSwitcher()
            else bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        val needed = listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) launchProjection() else permissionLauncher.launch(needed.toTypedArray())
    }

    companion object { const val ACTION_START_PARTY = "com.codemew.bluembox.START_PARTY" }

    private fun launchProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val intent = if (android.os.Build.VERSION.SDK_INT >= 34) {
            // Whole-device capture: single-app sharing would not include Spotify's audio.
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else mpm.createScreenCaptureIntent()
        projectionLauncher.launch(intent)
    }
}
