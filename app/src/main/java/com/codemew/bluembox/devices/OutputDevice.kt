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
