package com.codemew.bluembox.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.projection.MediaProjection
import android.os.Process
import com.codemew.bluembox.devices.ChannelMode
import com.codemew.bluembox.devices.DeviceKind
import com.codemew.bluembox.devices.DeviceRepository
import com.codemew.bluembox.devices.OutputDevice
import com.codemew.bluembox.devices.PairedSpeaker
import com.codemew.bluembox.devices.PartyMode
import com.codemew.bluembox.devices.SpeakerMatch
import com.codemew.bluembox.spotify.SpotifyBridge
import com.codemew.bluembox.service.PartyService
import com.codemew.bluembox.sync.AutoSync
import com.codemew.bluembox.sync.SyncMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

enum class TestSignal { NONE, CLICKS, PROBE }

sealed interface CalibrationState {
    data object Idle : CalibrationState
    data class Running(val step: Int, val total: Int, val label: String) : CalibrationState
    data class Done(val summary: String) : CalibrationState
    data class Failed(val message: String) : CalibrationState
}

data class SpeakerStatus(
    val device: OutputDevice,
    /** Nickname if the user set one, otherwise the device name. */
    val displayName: String = device.name,
    val channelMode: ChannelMode = ChannelMode.STEREO,
    val enabled: Boolean,
    val volume: Float,
    val userOffsetMs: Double,
    val acousticOffsetMs: Double,
    val directLagMs: Double,
    val active: Boolean,
    /** What Android reports for capture -> speaker. */
    val measuredLatencyMs: Double,
    val targetLatencyMs: Double,
    val minLatencyMs: Double,
    /** Estimated moment the sound reaches the room, relative to the capture clock. */
    val arrivalMs: Double,
    /** arrival - party target. 0 = perfectly in sync. */
    val offsetFromPartyMs: Double,
    val atFloor: Boolean,
    val hasTimestamps: Boolean,
    val routingProblem: String?,
    val error: String?,
    // ---- diagnostics ----
    val routedName: String? = null,
    val jumps: Int = 0,
    val underruns: Int = 0,
    val driftPpm: Double = Double.NaN,
    val bassDb: Double = 0.0,
    val trebleDb: Double = 0.0,
    val calibratedAtMs: Long = 0L,
)

data class PartyState(
    val running: Boolean = false,
    val captureLevelDb: Float = -90f,
    val silentSeconds: Float = 0f,
    val partyLagMs: Double = Double.NaN,
    val speakers: List<SpeakerStatus> = emptyList(),
    val warnings: List<String> = emptyList(),
    val calibration: CalibrationState = CalibrationState.Idle,
    val testSignal: TestSignal = TestSignal.NONE,
    val spotifyOnly: Boolean = true,
    val masterVolume: Float = 1f,
    /** Milliseconds until the sleep timer ends the party; null = no timer. */
    val sleepRemainingMs: Long? = null,
    /** Loudness per speaker from the last Auto-Sync (dB at the mic, adjusted for volume changes since). */
    val loudnessDb: Map<String, Double> = emptyMap(),
    /** True right after the user matched volumes, until the next Auto-Sync. */
    val volumesMatched: Boolean = false,
    /** Speakers connected over Bluetooth that Android gives no audio output (classic Bluetooth plays to one at a time). */
    val standby: List<PairedSpeaker> = emptyList(),
    val mode: PartyMode = PartyMode.DUAL_AUDIO,
    /** Speakers the Bluetooth stack is streaming to right now: two when Dual audio is on, none while paused. */
    val bluetoothPlaying: List<String> = emptyList(),
    /** Media volume of the current output, 0..1. */
    val mediaVolume: Float = 1f,
    /** Samsung's own Media output panel can be opened from here. */
    val samsungPanel: Boolean = false,
) {
    val playingOnBoth: Boolean get() = bluetoothPlaying.size >= 2
    /** Standby speakers that really are silent. With Dual audio on, the second speaker plays without an output of its own. */
    val silentStandby: List<PairedSpeaker> get() = standby.filter { it.name !in bluetoothPlaying }

    /** Bluetooth speakers connected to the phone, whether or not Android gives them an audio output. */
    val connectedBluetooth: List<String>
        get() = speakers.filter { it.device.kind == DeviceKind.BLUETOOTH || it.device.kind == DeviceKind.LE_AUDIO }
            .map { it.displayName } + standby.map { it.name }

    val loudnessSpreadDb: Double get() = SyncMath.loudnessSpreadDb(loudnessDb.values)
    /** Playing speakers that Auto-Sync hasn't measured yet. */
    val uncalibrated: List<SpeakerStatus>
        get() = speakers.filter { it.active && if (it.device.isSpotifyDirect) it.directLagMs.isNaN() else it.acousticOffsetMs.isNaN() }
}

/**
 * The heart of the app.
 *
 *   Spotify --(AudioPlaybackCapture)--> CaptureHistory --> SpeakerSink #1 --> speaker 1
 *                                                     \--> SpeakerSink #2 --> speaker 2 ...
 *
 * All speakers share one "party lag" target T (ms after capture at which sound should reach the room).
 * Each sink is servoed to  T - acousticOffset + userOffset, so speakers with a short Bluetooth
 * latency are held back and the slowest one sets the pace.
 */
class PartyEngine(
    private val context: Context,
    val devices: DeviceRepository,
    val spotify: SpotifyBridge,
) {
    val history = CaptureHistory()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sinks = HashMap<String, SpeakerSink>()
    private val sinkDeviceIds = HashMap<String, Int>()

    private val _state = MutableStateFlow(PartyState(mode = devices.partyMode))
    val state: StateFlow<PartyState> = _state.asStateFlow()

    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    private var captureThread: Thread? = null
    @Volatile private var capturing = false
    @Volatile var testSignal: TestSignal = TestSignal.NONE
        private set
    @Volatile private var levelDb = -90f
    @Volatile var masterVolume: Float = devices.masterVolume
        set(v) { field = v.coerceIn(0f, 1f); devices.masterVolume = field }
    @Volatile private var silentSeconds = 0f

    private var lag = SyncMath.LagState()
    private val partyLag: Double get() = lag.lagMs
    @Volatile private var sleepAtMs = 0L
    private var calibrationJob: Job? = null

    /** Calibration solo/mute control: when non-null only this sink is audible ("" = all muted). */
    @Volatile var soloKey: String? = null


    // ---------------------------------------------------------------- lifecycle

    @SuppressLint("MissingPermission")
    fun start(mp: MediaProjection): String? {
        if (capturing) return null
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return "Microphone permission is required to capture Spotify's audio."
        }
        projection = mp
        val r = openCapture(mp, _state.value.spotifyOnly) ?: return "Android refused to capture media audio on this device."
        record = r
        history.clock.reset()
        capturing = true
        r.startRecording()
        captureThread = Thread({ captureLoop(r) }, "capture").also { it.start() }
        lag = SyncMath.LagState()
        _state.update { it.copy(running = true) }
        return null
    }

    fun stop() {
        calibrationJob?.cancel()
        capturing = false
        captureThread?.join(500)
        captureThread = null
        record?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        record = null
        sleepAtMs = 0
        // Fade out instead of cutting off mid-note (the sinks ramp gain over each 5 ms block).
        synchronized(sinks) { sinks.values.forEach { it.volume = 0f } }
        if (synchronized(sinks) { sinks.isNotEmpty() }) Thread.sleep(80)
        synchronized(sinks) { sinks.values.forEach { it.stop() }; sinks.clear(); sinkDeviceIds.clear() }
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        soloKey = null
        _state.update { PartyState(spotifyOnly = it.spotifyOnly, mode = it.mode) }
    }

    val isRunning: Boolean get() = capturing

    fun setPartyMode(mode: PartyMode) {
        devices.partyMode = mode
        _state.update { it.copy(mode = mode) }
    }

    fun setSpotifyOnly(only: Boolean) {
        _state.update { it.copy(spotifyOnly = only) }
        val mp = projection ?: return
        // Re-open capture with the new filter; sinks keep running.
        capturing = false
        captureThread?.join(500)
        record?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        val r = openCapture(mp, only) ?: return
        record = r
        capturing = true
        r.startRecording()
        captureThread = Thread({ captureLoop(r) }, "capture").also { it.start() }
    }

    fun setTestSignal(signal: TestSignal) {
        testSignal = signal
        _state.update { it.copy(testSignal = signal) }
    }

    @SuppressLint("MissingPermission")
    private fun openCapture(mp: MediaProjection, spotifyOnly: Boolean): AudioRecord? {
        val uid = spotify.spotifyUid
        val config = AudioPlaybackCaptureConfiguration.Builder(mp).apply {
            addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            addMatchingUsage(AudioAttributes.USAGE_GAME)
            addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            if (spotifyOnly && uid != null) addMatchingUid(uid) else excludeUid(Process.myUid())
        }.build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(AudioSpec.SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .build()
        val minBuf = AudioRecord.getMinBufferSize(AudioSpec.SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        return try {
            AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(max(minBuf * 2, AudioSpec.SAMPLE_RATE * 4 / 10))
                .setAudioPlaybackCaptureConfig(config)
                .build()
                .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
        } catch (_: Exception) { null }
    }

    // ---------------------------------------------------------------- capture

    private fun captureLoop(r: AudioRecord) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frames = AudioSpec.BLOCK_FRAMES
        val pcm = ShortArray(frames * 2)
        val f = FloatArray(frames * 2)
        val ts = AudioTimestamp()
        var recordFrames = 0L
        var rng = 0x1234567L
        var energy = 0.0; var energyN = 0
        while (capturing) {
            val n = r.read(pcm, 0, pcm.size)
            if (n <= 0) { Thread.sleep(2); continue }
            val got = n / 2
            val now = System.nanoTime()
            recordFrames += got
            val endTime = if (r.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                ts.nanoTime + AudioSpec.framesToNs(recordFrames - ts.framePosition)
            } else now
            for (i in 0 until got * 2) {
                val v = pcm[i] / 32768f
                f[i] = v
                energy += v * v
            }
            energyN += got * 2

            val startFrame = history.writeHead
            when (testSignal) {
                TestSignal.CLICKS -> for (i in 0 until got) {
                    // 3 ms, 2 kHz decaying burst every 500 ms - easy to judge by ear.
                    val p = ((startFrame + i) % (AudioSpec.SAMPLE_RATE / 2)).toInt()
                    val v = if (p < 144) (kotlin.math.sin(p * 2 * Math.PI * 2000 / AudioSpec.SAMPLE_RATE) * (1 - p / 144.0) * 0.6).toFloat() else 0f
                    f[i * 2] = v; f[i * 2 + 1] = v
                }
                TestSignal.PROBE -> for (i in 0 until got) {
                    rng = (rng * 6364136223846793005L + 1442695040888963407L)
                    val v = ((rng ushr 40).toInt() / 8388608f - 1f) * 0.12f
                    f[i * 2] = v; f[i * 2 + 1] = v
                }
                TestSignal.NONE -> Unit
            }
            history.write(f, got, endTime)

            if (energyN >= AudioSpec.SAMPLE_RATE / 5) { // ~100 ms
                val rms = sqrt(energy / energyN)
                levelDb = (20 * log10(rms + 1e-9)).toFloat()
                silentSeconds = if (levelDb < -60f) silentSeconds + 0.1f else 0f
                energy = 0.0; energyN = 0
            }
        }
    }

    // ---------------------------------------------------------------- control loop

    private fun control() {
        val outputs = devices.outputs.value
        val settings = devices.settings.value
        val desired = outputs.filter { !it.isSpotifyDirect && (settings[it.key]?.enabled ?: true) }

        // ---- reconcile sinks ----
        synchronized(sinks) {
            val desiredKeys = if (capturing) desired.associateBy { it.key } else emptyMap()
            val iter = sinks.entries.iterator()
            while (iter.hasNext()) {
                val (k, s) = iter.next()
                val d = desiredKeys[k]
                if (d == null || d.info.id != sinkDeviceIds[k]) {
                    s.stop(); iter.remove(); sinkDeviceIds.remove(k)
                }
            }
            for (d in desiredKeys.values) if (d.key !in sinks) {
                val s = SpeakerSink(d.key, d.info, history, if (partyLag.isNaN()) 250.0 else partyLag)
                s.start()
                sinks[d.key] = s
                sinkDeviceIds[d.key] = d.info.id
            }
        }

        // ---- party target ----
        val sinkSnapshot = synchronized(sinks) { sinks.toMap() }
        val directs = outputs.filter { it.isSpotifyDirect }
        val required = SyncMath.requiredPartyLag(
            sinks = sinkSnapshot.mapNotNull { (k, s) ->
                settings[k]?.let { SyncMath.SinkInput(s.minLatencyMs, it.acousticOffsetMs, it.userOffsetMs) }
            },
            directLagsMs = directs.map { settings[it.key]?.directLagMs ?: Double.NaN },
        )
        lag = SyncMath.nextPartyLag(lag, required, System.currentTimeMillis())

        // ---- sleep timer ----
        val nowMs = System.currentTimeMillis()
        val sleepRemaining = if (capturing && sleepAtMs > 0) sleepAtMs - nowMs else null
        val fade = sleepRemaining?.let { SyncMath.sleepFade(it) } ?: 1f
        if (sleepRemaining != null && sleepRemaining <= 0) {
            sleepAtMs = 0
            scope.launch(Dispatchers.Main) {
                runCatching { spotify.pause() }
                PartyService.stop(context)
            }
        }

        // ---- drive sinks ----
        val solo = soloKey
        val routed = HashMap<Int, String>()
        val problems = HashMap<String, String>()
        val directIds = directs.map { it.info.id }.toSet()
        for ((k, s) in sinkSnapshot) {
            val st = settings[k] ?: continue
            if (!partyLag.isNaN()) s.targetLatencyMs = SyncMath.sinkTarget(partyLag, st.acousticOffsetMs, st.userOffsetMs)
            s.volume = st.volume * masterVolume * fade
            s.channelMode = st.channelMode
            s.bassDb = st.bassDb
            s.trebleDb = st.trebleDb
            val r = s.routedDevice
            if (r != null && r.id != s.device.id) {
                problems[k] = if (r.id in directIds)
                    "Android sent this stream to ${r.productName} instead (it already plays Spotify)."
                else "Android routed this stream to ${r.productName}. This phone may not allow several Bluetooth outputs at once."
            } else if (r != null) {
                val other = routed[r.id]
                if (other != null) problems[k] = "Shares an output with another speaker." else routed[r.id] = k
            }
            s.muted = (solo != null && solo != k) || problems.containsKey(k)
        }

        // ---- publish ----
        val statuses = outputs.map { d ->
            val st = settings[d.key] ?: devices.settingsFor(d.key)
            val s = sinkSnapshot[d.key]
            val e = st.acousticOffsetMs.takeUnless { it.isNaN() } ?: 0.0
            val arrival = when {
                d.isSpotifyDirect -> st.directLagMs
                s != null -> s.measuredLatencyMs + e
                else -> Double.NaN
            }
            SpeakerStatus(
                device = d,
                displayName = st.nickname?.takeIf { it.isNotBlank() } ?: d.name,
                channelMode = st.channelMode,
                enabled = st.enabled,
                volume = st.volume,
                userOffsetMs = st.userOffsetMs,
                acousticOffsetMs = st.acousticOffsetMs,
                directLagMs = st.directLagMs,
                active = s != null || d.isSpotifyDirect,
                measuredLatencyMs = s?.measuredLatencyMs ?: Double.NaN,
                targetLatencyMs = s?.targetLatencyMs ?: Double.NaN,
                minLatencyMs = s?.minLatencyMs ?: Double.NaN,
                arrivalMs = arrival,
                offsetFromPartyMs = if (partyLag.isNaN() || arrival.isNaN()) Double.NaN else arrival - partyLag,
                atFloor = s?.atFloor ?: false,
                hasTimestamps = s?.hasTimestamps ?: false,
                routingProblem = problems[d.key],
                error = s?.error,
                routedName = s?.routedDevice?.productName?.toString(),
                jumps = s?.jumps ?: 0,
                underruns = s?.underruns ?: 0,
                driftPpm = s?.driftPpm ?: Double.NaN,
                bassDb = st.bassDb,
                trebleDb = st.trebleDb,
                calibratedAtMs = st.calibratedAtMs,
            )
        }
        _state.update {
            it.copy(
                running = capturing,
                captureLevelDb = levelDb,
                silentSeconds = silentSeconds,
                partyLagMs = partyLag,
                speakers = statuses,
                warnings = warnings(statuses),
                testSignal = testSignal,
                masterVolume = masterVolume,
                sleepRemainingMs = sleepRemaining?.coerceAtLeast(0),
                loudnessDb = currentLoudness(settings),
                volumesMatched = volumesMatched,
                standby = devices.standby.value,
                mode = devices.partyMode,
                bluetoothPlaying = bluetoothPlaying(statuses),
                mediaVolume = devices.mediaVolume(),
                samsungPanel = devices.outputPanel.samsungPanel != null,
            )
        }
    }

    /** Names of the speakers Bluetooth streams to, as the speaker list shows them (nicknames included). */
    private fun bluetoothPlaying(statuses: List<SpeakerStatus>): List<String> = devices.streaming.value.map { bt ->
        statuses.firstOrNull {
            it.device.kind == DeviceKind.BLUETOOTH && SpeakerMatch.same(bt.address, bt.name, it.device.info.address, it.device.info.productName.toString())
        }?.displayName ?: bt.name
    }.distinct()

    private fun warnings(statuses: List<SpeakerStatus>): List<String> {
        val w = ArrayList<String>()
        val np = spotify.nowPlaying.value
        if (capturing && np.isPlaying && silentSeconds > 4f && testSignal == TestSignal.NONE) {
            w += "Spotify is playing but no audio is reaching BluemBox. Some Spotify versions block audio capture - try toggling \"Spotify only\" off, or update Spotify."
        }
        for (s in statuses) {
            if (s.device.isSpotifyDirect && !s.offsetFromPartyMs.isNaN() && s.offsetFromPartyMs < -15) {
                w += "${s.displayName} gets Spotify directly from Android and is ${(-s.offsetFromPartyMs).toInt()} ms ahead of the party. It can't be delayed - in the output switcher, make the slowest speaker (or the phone) the active output."
            }
        }
        val streaming = bluetoothPlaying(statuses)
        if (streaming.isNotEmpty() && devices.mediaVolume() == 0f) {
            val muted = statuses.firstOrNull { it.device.isSpotifyDirect }?.displayName ?: streaming.first()
            w += "Media volume is at 0 on $muted, so it's silent. Turn it up with the volume keys."
        }
        // Dual audio mode doesn't capture or delay anything; the Dual audio card explains what to do.
        if (devices.partyMode == PartyMode.DUAL_AUDIO && !capturing) return w
        val bt = statuses.count { it.device.kind == DeviceKind.BLUETOOTH || it.device.kind == DeviceKind.LE_AUDIO }
        val standby = devices.standby.value.filter { it.name !in streaming }
        if (standby.isNotEmpty()) {
            val names = standby.joinToString { it.name }
            val playing = statuses.firstOrNull { it.device.isSpotifyDirect && it.device.kind == DeviceKind.BLUETOOTH }?.displayName
            w += "$names ${if (standby.size == 1) "is" else "are"} connected, but Android plays media to only one classic Bluetooth speaker at a time" +
                (playing?.let { " (now $it)" } ?: "") + ". See \"Connected but not playing\" for ways to use both."
        } else if (bt <= 1 && streaming.size < 2) {
            w += "Only $bt Bluetooth audio output is available. Classic Bluetooth plays to one speaker at a time; LE Audio, USB and wired outputs can join it. See Help for details."
        }
        if (statuses.any { it.device.isSpotifyDirect } && statuses.any { it.device.isSpotifyDirect && it.directLagMs.isNaN() }) {
            w += "Run Auto-Sync so the speaker Spotify plays to directly can be measured and matched."
        }
        return w
    }

    // ---------------------------------------------------------------- sync controls

    fun sinkFor(key: String): SpeakerSink? = synchronized(sinks) { sinks[key] }
    fun activeSinks(): Map<String, SpeakerSink> = synchronized(sinks) { sinks.toMap() }
    val levelDbNow: Float get() = levelDb

    /** Forget everything measured and let the engine re-derive the party target. */
    fun resetSync() {
        devices.outputs.value.forEach { d ->
            devices.update(d.key) { it.copy(acousticOffsetMs = Double.NaN, directLagMs = Double.NaN, userOffsetMs = 0.0) }
        }
        lag = SyncMath.LagState()
    }

    /** Allow the target to fall straight away (after a calibration). */
    fun recomputeTarget() { lag = SyncMath.LagState() }

    /** Fade out and end the party after [minutes]; null cancels. */
    fun setSleepTimer(minutes: Int?) {
        sleepAtMs = if (minutes == null || minutes <= 0) 0 else System.currentTimeMillis() + minutes * 60_000L
    }

    fun identify(key: String) { sinkFor(key)?.identify() }

    /** Measure every speaker, or only [onlyKey] (e.g. one that just joined). */
    fun runAutoSync(onlyKey: String? = null) {
        if (calibrationJob?.isActive == true || !capturing) return
        calibrationJob = scope.launch {
            val result = AutoSync(context, this@PartyEngine, onlyKey?.let { setOf(it) }) { cs ->
                _state.update { it.copy(calibration = cs) }
            }.run() ?: return@launch
            val settings = devices.settings.value
            val newLevels = result.speakers.mapValues { (k, db) -> db to (settings[k]?.volume ?: 1f) }
            loudness = if (onlyKey == null) newLevels else loudness + newLevels
            if (onlyKey == null || result.directDb != null) directLoudness = result.directDb
            volumesMatched = false
        }
    }

    // ---- loudness matching ----
    /** dB measured at the mic and the speaker volume it was measured at. */
    @Volatile private var loudness: Map<String, Pair<Double, Float>> = emptyMap()
    @Volatile private var directLoudness: Double? = null
    @Volatile private var volumesMatched = false

    /** Loudness now, accounting for volume changes since it was measured. */
    private fun currentLoudness(settings: Map<String, com.codemew.bluembox.devices.SpeakerSettings>): Map<String, Double> =
        loudness.mapNotNull { (k, v) ->
            val vol = settings[k]?.takeIf { it.enabled }?.volume ?: return@mapNotNull null
            if (vol <= 0.001f || v.second <= 0.001f) null else k to v.first + 20 * kotlin.math.log10((vol / v.second).toDouble())
        }.toMap()

    /** Set speaker volumes so they all sound equally loud where the phone was during Auto-Sync. */
    fun matchVolumes() {
        val settings = devices.settings.value
        val levels = currentLoudness(settings)
        val vols = levels.keys.associateWith { settings[it]?.volume ?: 1f }
        SyncMath.matchVolumes(levels, vols, directLoudness).forEach { (k, v) -> devices.update(k) { it.copy(volume = v) } }
        volumesMatched = true
    }

    fun cancelAutoSync() { calibrationJob?.cancel(); soloKey = null; setTestSignal(TestSignal.NONE); _state.update { it.copy(calibration = CalibrationState.Idle) } }

    // Declared last so every property above is initialised before the loop first reads it.
    init {
        // Always running: shows the speaker list before the party starts and drives sinks during it.
        scope.launch { while (isActive) { runCatching { control() }; delay(200) } }
    }
}
