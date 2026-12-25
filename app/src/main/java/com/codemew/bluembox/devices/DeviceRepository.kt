package com.codemew.bluembox.devices

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Tracks available outputs, which one Spotify plays to directly, and the saved per-speaker settings. */
class DeviceRepository(private val context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val prefs = context.getSharedPreferences("speakers", Context.MODE_PRIVATE)

    private val _outputs = MutableStateFlow<List<OutputDevice>>(emptyList())
    val outputs: StateFlow<List<OutputDevice>> = _outputs.asStateFlow()

    private val _paired = MutableStateFlow<List<PairedSpeaker>>(emptyList())
    val paired: StateFlow<List<PairedSpeaker>> = _paired.asStateFlow()

    /** Connected over Bluetooth, but Android gives them no audio output (classic Bluetooth plays to one at a time). */
    private val _standby = MutableStateFlow<List<PairedSpeaker>>(emptyList())
    val standby: StateFlow<List<PairedSpeaker>> = _standby.asStateFlow()

    /**
     * Speakers the Bluetooth stack is streaming music to right now. This is the only place Samsung Dual audio
     * shows up per speaker: AudioManager lists a single Bluetooth output however many speakers it feeds.
     */
    private val _streaming = MutableStateFlow<List<PairedSpeaker>>(emptyList())
    val streaming: StateFlow<List<PairedSpeaker>> = _streaming.asStateFlow()

    val outputPanel = MediaOutputPanel(context)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val btProxies = java.util.concurrent.ConcurrentHashMap<Int, BluetoothProfile>()
    private var proxiesRequested = false

    private val _settings = MutableStateFlow<Map<String, SpeakerSettings>>(emptyMap())
    val settings: StateFlow<Map<String, SpeakerSettings>> = _settings.asStateFlow()

    private val _scenes = MutableStateFlow(loadScenes())
    val scenes: StateFlow<List<Scene>> = _scenes.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    fun start(scope: CoroutineScope) {
        audioManager.registerAudioDeviceCallback(callback, mainHandler)
        refresh()
        // The active media route can change without a device being added/removed (output switcher).
        scope.launch { while (isActive) { delay(2000); refresh() } }
    }

    fun refresh() {
        val direct = try {
            audioManager.getAudioDevicesForAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            ).map { it.type to it.address }.toSet()
        } catch (_: Exception) { emptySet() }

        val seen = HashSet<String>()
        val list = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && it.type in SUPPORTED_OUTPUT_TYPES }
            .mapNotNull { d ->
                val key = keyOf(d)
                if (!seen.add(key)) return@mapNotNull null // same device exposed twice (e.g. different encodings)
                OutputDevice(
                    key = key,
                    name = displayName(d),
                    kind = d.kind(),
                    info = d,
                    isSpotifyDirect = (d.type to d.address) in direct,
                )
            }
            .sortedWith(compareBy({ it.kind == DeviceKind.PHONE_SPEAKER }, { it.name }))
        if (list.map { Triple(it.key, it.isSpotifyDirect, it.info.id) } !=
            _outputs.value.map { Triple(it.key, it.isSpotifyDirect, it.info.id) }
        ) {
            _outputs.value = list
        }
        list.forEach { ensureLoaded(it.key, it.kind) }
        requestBluetoothProfiles()
        val outputIds = list.map { it.info.address to (it.info.productName?.toString() ?: it.name) }
        val standby = SpeakerMatch.standby(connectedBluetoothAudio(), outputIds)
        _standby.value = standby
        _streaming.value = streamingBluetoothAudio()
        _paired.value = pairedNotConnected(outputIds, standby)
    }

    // ---------------------------------------------------------------- Bluetooth connections

    /** Binds to the A2DP and LE Audio profiles once, to learn which speakers are connected over Bluetooth. */
    private fun requestBluetoothProfiles() {
        if (proxiesRequested) return
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        proxiesRequested = true
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                btProxies[profile] = proxy
                mainHandler.post { refresh() }
            }
            override fun onServiceDisconnected(profile: Int) { btProxies.remove(profile) }
        }
        for (profile in listOf(BluetoothProfile.A2DP, BluetoothProfile.LE_AUDIO)) {
            try { adapter.getProfileProxy(context, listener, profile) } catch (_: Exception) { /* profile not on this phone */ }
        }
    }

    private fun connectedBluetoothAudio(): List<PairedSpeaker> {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return try {
            btProxies.values.flatMap { it.connectedDevices }.map { PairedSpeaker(it.address, it.name ?: it.address) }
        } catch (_: SecurityException) { emptyList() }
    }

    private fun streamingBluetoothAudio(): List<PairedSpeaker> {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val a2dp = btProxies[BluetoothProfile.A2DP] as? BluetoothA2dp ?: return emptyList()
        return try {
            a2dp.connectedDevices.filter { a2dp.isA2dpPlaying(it) }.map { PairedSpeaker(it.address, it.name ?: it.address) }
        } catch (_: SecurityException) { emptyList() }
    }

    /** Media volume of the current output, 0..1. */
    fun mediaVolume(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun update(key: String, transform: (SpeakerSettings) -> SpeakerSettings) {
        _settings.update { m ->
            val next = transform(m[key] ?: SpeakerSettings())
            save(key, next)
            m + (key to next)
        }
    }

    // ---------------------------------------------------------------- scenes

    /** Saves the current setup of every speaker Android shows right now (replaces a scene of the same name). */
    fun saveScene(name: String) {
        val clean = name.trim().take(24).ifEmpty { return }
        val speakers = _outputs.value.associate { d ->
            val s = settingsFor(d.key)
            d.key to SceneSpeaker(s.enabled, s.channelMode, s.volume)
        }
        _scenes.value = (_scenes.value.filterNot { it.name.equals(clean, ignoreCase = true) } + Scene(clean, speakers))
        persistScenes()
    }

    /** Applies a scene. Speakers in the scene that aren't connected now keep their saved setup for later. */
    fun applyScene(name: String) {
        val scene = _scenes.value.firstOrNull { it.name == name } ?: return
        scene.speakers.forEach { (key, sp) ->
            update(key) { it.copy(enabled = sp.enabled, channelMode = sp.channelMode, volume = sp.volume) }
        }
        // Speakers that weren't part of the scene sit this one out (the phone speaker included).
        _outputs.value.filter { it.key !in scene.speakers }.forEach { d -> update(d.key) { it.copy(enabled = false) } }
    }

    fun deleteScene(name: String) {
        _scenes.value = _scenes.value.filterNot { it.name == name }
        persistScenes()
    }

    private fun persistScenes() {
        val arr = JSONArray()
        _scenes.value.forEach { sc ->
            val sp = JSONObject()
            sc.speakers.forEach { (k, v) ->
                sp.put(k, JSONObject().put("enabled", v.enabled).put("channel", v.channelMode.name).put("volume", v.volume.toDouble()))
            }
            arr.put(JSONObject().put("name", sc.name).put("speakers", sp))
        }
        prefs.edit { putString("scenes", arr.toString()) }
    }

    private fun loadScenes(): List<Scene> = try {
        val arr = JSONArray(prefs.getString("scenes", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val sp = o.getJSONObject("speakers")
            Scene(o.getString("name"), sp.keys().asSequence().associateWith { k ->
                val v = sp.getJSONObject(k)
                SceneSpeaker(
                    v.optBoolean("enabled", true),
                    runCatching { ChannelMode.valueOf(v.optString("channel")) }.getOrDefault(ChannelMode.STEREO),
                    v.optDouble("volume", 1.0).toFloat(),
                )
            })
        }
    } catch (_: Exception) { emptyList() }

    /** Party-wide volume multiplier (0..1). */
    var partyMode: PartyMode
        get() = prefs.getString("party.mode", null)?.let { runCatching { PartyMode.valueOf(it) }.getOrNull() } ?: PartyMode.DUAL_AUDIO
        set(v) { prefs.edit { putString("party.mode", v.name) } }

    var masterVolume: Float
        get() = prefs.getFloat("master.volume", 1f)
        set(v) { prefs.edit { putFloat("master.volume", v.coerceIn(0f, 1f)) } }

    fun settingsFor(key: String): SpeakerSettings = _settings.value[key] ?: SpeakerSettings()

    private fun ensureLoaded(key: String, kind: DeviceKind) {
        if (_settings.value.containsKey(key)) return
        val s = SpeakerSettings(
            // The phone's own speaker is opt-in; everything else joins the party by default.
            enabled = prefs.getBoolean("$key.enabled", kind != DeviceKind.PHONE_SPEAKER),
            userOffsetMs = prefs.getFloat("$key.offset", 0f).toDouble(),
            volume = prefs.getFloat("$key.volume", 1f),
            acousticOffsetMs = prefs.getFloat("$key.acoustic", Float.NaN).toDouble(),
            directLagMs = prefs.getFloat("$key.directLag", Float.NaN).toDouble(),
            channelMode = prefs.getString("$key.channel", null)
                ?.let { runCatching { ChannelMode.valueOf(it) }.getOrNull() } ?: ChannelMode.STEREO,
            nickname = prefs.getString("$key.nickname", null),
            bassDb = prefs.getFloat("$key.bass", 0f).toDouble(),
            trebleDb = prefs.getFloat("$key.treble", 0f).toDouble(),
            calibratedAtMs = prefs.getLong("$key.calibratedAt", 0L),
        )
        _settings.update { it + (key to s) }
    }

    private fun save(key: String, s: SpeakerSettings) {
        prefs.edit {
            putBoolean("$key.enabled", s.enabled)
            putFloat("$key.offset", s.userOffsetMs.toFloat())
            putFloat("$key.volume", s.volume)
            putFloat("$key.acoustic", s.acousticOffsetMs.toFloat())
            putFloat("$key.directLag", s.directLagMs.toFloat())
            putString("$key.channel", s.channelMode.name)
            putFloat("$key.bass", s.bassDb.toFloat())
            putFloat("$key.treble", s.trebleDb.toFloat())
            putLong("$key.calibratedAt", s.calibratedAtMs)
            if (s.nickname.isNullOrBlank()) remove("$key.nickname") else putString("$key.nickname", s.nickname)
        }
    }

    private fun keyOf(d: AudioDeviceInfo): String {
        val kind = d.kind()
        val id = d.address.takeIf { it.isNotBlank() } ?: d.productName.toString()
        return "${kind.name}|$id"
    }

    private fun displayName(d: AudioDeviceInfo): String = when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Auracast broadcast"
        else -> d.productName?.toString()?.takeIf { it.isNotBlank() && it != android.os.Build.MODEL } ?: when (d.kind()) {
            DeviceKind.WIRED -> "Wired output"
            DeviceKind.USB -> "USB audio"
            else -> "Audio device"
        }
    }

    /** Paired audio devices that are neither an output nor connected on standby. */
    private fun pairedNotConnected(outputs: List<Pair<String, String>>, standby: List<PairedSpeaker>): List<PairedSpeaker> {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
            val standbyAddresses = standby.map { it.address.uppercase() }.toSet()
            adapter.bondedDevices
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO }
                .filter { it.address.uppercase() !in standbyAddresses }
                .filter { d -> outputs.none { (addr, name) -> SpeakerMatch.same(d.address, d.name ?: "", addr, name) } }
                .map { PairedSpeaker(it.address, it.name ?: it.address) }
                .sortedBy { it.name }
        } catch (_: SecurityException) { emptyList() }
    }

    fun hasMultipleBluetoothOutputs(): Boolean =
        _outputs.value.count { it.kind == DeviceKind.BLUETOOTH || it.kind == DeviceKind.LE_AUDIO } > 1
}
