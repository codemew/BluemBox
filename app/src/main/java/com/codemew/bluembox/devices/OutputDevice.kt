package com.codemew.bluembox.devices

import android.media.AudioDeviceInfo

enum class DeviceKind { BLUETOOTH, LE_AUDIO, PHONE_SPEAKER, WIRED, USB, OTHER }

/** An audio output Android currently exposes and that we can route a stream to. */
data class OutputDevice(
    val key: String,
    val name: String,
    val kind: DeviceKind,
    val info: AudioDeviceInfo,
    /**
     * Android is already sending Spotify straight to this device (it is the system's active media
     * route). We can't delay that path, so it becomes the reference the others align to.
     */
    val isSpotifyDirect: Boolean,
)

/** Which part of the stereo signal a speaker plays. LEFT + RIGHT on two speakers = a stereo pair. */
/**
 * How the party plays.
 * - [DUAL_AUDIO]: Samsung's built-in Dual audio sends the phone's media to two Bluetooth speakers.
 *   No screen-capture consent; Samsung keeps the pair together, BluemBox can't delay them one by one.
 * - [SYNC]: BluemBox captures the audio (needs Android's screen-capture consent) and streams it to every
 *   output with per-speaker delay, Auto-Sync and drift correction.
 */
enum class PartyMode { DUAL_AUDIO, SYNC }

enum class ChannelMode(val label: String) { STEREO("Stereo"), LEFT("Left"), RIGHT("Right"), MONO("Mono") }

/** A saved speaker setup ("Backyard", "Living room"): which speakers play, on which channel, how loud. */
data class Scene(val name: String, val speakers: Map<String, SceneSpeaker>)
data class SceneSpeaker(val enabled: Boolean, val channelMode: ChannelMode, val volume: Float)

/** Paired Bluetooth audio device that is not connected right now. */
data class PairedSpeaker(val address: String, val name: String)

/** Everything the user (or Auto-Sync) set for one speaker. Persisted. */
data class SpeakerSettings(
    val enabled: Boolean = true,
    /** Manual fine-tune. Positive = this speaker plays later. */
    val userOffsetMs: Double = 0.0,
    val volume: Float = 1f,
    /**
     * Auto-Sync result: acoustic delay that Android's timestamps don't see
     * (speaker DSP, codec buffering, mic/room). NaN = not measured yet.
     */
    val acousticOffsetMs: Double = Double.NaN,
    /** Auto-Sync result for a Spotify-direct device: when its sound reaches the room. NaN = unknown. */
    val directLagMs: Double = Double.NaN,
    val channelMode: ChannelMode = ChannelMode.STEREO,
    /** User-chosen name, e.g. "Kitchen". */
    val nickname: String? = null,
    /** Tone controls, dB (±12). */
    val bassDb: Double = 0.0,
    val trebleDb: Double = 0.0,
    /** When Auto-Sync last measured this speaker (epoch ms, 0 = never). */
    val calibratedAtMs: Long = 0L,
)

fun AudioDeviceInfo.kind(): DeviceKind = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> DeviceKind.BLUETOOTH
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID -> DeviceKind.LE_AUDIO
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> DeviceKind.PHONE_SPEAKER
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE -> DeviceKind.WIRED
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> DeviceKind.USB
    else -> DeviceKind.OTHER
}

val SUPPORTED_OUTPUT_TYPES = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_BROADCAST,
    AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_LINE_ANALOG,
    AudioDeviceInfo.TYPE_AUX_LINE,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_HDMI,
)

/**
 * Matches Bluetooth speakers (as the Bluetooth stack reports them) against Android's audio outputs.
 *
 * Classic Bluetooth (A2DP) plays media to one speaker at a time, so a speaker can be connected over
 * Bluetooth while Android offers no audio output for it. Those are "standby" speakers: worth showing,
 * because otherwise they silently vanish from the app.
 */
object SpeakerMatch {
    /**
     * True when a Bluetooth device and an audio output are the same speaker. Android may anonymise the
     * address it puts in an audio output ("XX:XX:XX:XX:A1:B2"), so the last two octets count, then the name.
     */
    fun same(btAddress: String, btName: String, outAddress: String, outName: String): Boolean {
        val a = btAddress.trim().uppercase()
        val b = outAddress.trim().uppercase()
        if (a.length == 17 && a == b) return true
        if (a.length == 17 && b.length == 17 && b.startsWith("XX:") && a.takeLast(5) == b.takeLast(5)) return true
        return btName.isNotBlank() && btName.trim().equals(outName.trim(), ignoreCase = true)
    }

    /** Connected Bluetooth speakers that have no audio output; [outputs] holds (address, name) pairs. */
    fun standby(connected: List<PairedSpeaker>, outputs: List<Pair<String, String>>): List<PairedSpeaker> =
        connected
            .distinctBy { it.address.uppercase() }
            .filter { c -> outputs.none { (addr, name) -> same(c.address, c.name, addr, name) } }
            .sortedBy { it.name.lowercase() }
}
