# BluemBox

Play Spotify on **several Bluetooth speakers at once, in sync**, so they sound like one big party system.
It is an Android app (Kotlin + Jetpack Compose) with layouts for the **Galaxy Z Fold** cover screen and inner screen.

You keep using Spotify as normal. There are two ways to run the party:

- **Samsung Dual audio (default).** Tap **Start party** and tick the circles next to both speakers in Samsung's
  **Media output** panel (also in the quick panel). The phone's own Bluetooth plays to both, and BluemBox shows which
  speakers really receive the music. BluemBox doesn't capture anything, so Android doesn't ask to share or record the
  screen. Samsung keeps the pair together; the delay of each speaker can't be tuned. If the panel shows no circles,
  the phone doesn't offer Dual audio for those speakers; use BluemBox Sync with a USB or AUX output instead.
- **BluemBox Sync.** BluemBox captures what Spotify plays and sends it to every output Android exposes. It delays each
  speaker by the right amount so all of them hit the beat together, with Auto-Sync and manual fine-tuning. Android
  asks for screen-capture consent to allow this (only audio is used).

| Dual audio (cover) | Dual audio (inner screen) |
|---|---|
| ![](docs/screenshots/cover_dual.png) | ![](docs/screenshots/inner_dual.png) |

BluemBox Sync:

| Cover: before the party | Cover: live | Cover: scrolled (mini player) |
|---|---|---|
| ![](docs/screenshots/cover_setup.png) | ![](docs/screenshots/cover.png) | ![](docs/screenshots/cover_scrolled.png) |

| Inner screen (open) | Inner screen (Flex / tabletop) |
|---|---|
| ![](docs/screenshots/inner_flat.png) | ![](docs/screenshots/inner_tabletop.png) |

## How it works

```
Spotify ──(AudioPlaybackCapture)──► CaptureHistory (8 s ring, frame-indexed, timestamped)
                                        │
                     ┌──────────────────┼──────────────────┐
                SpeakerSink 1      SpeakerSink 2      SpeakerSink N   (one AudioTrack per output,
                     │                  │                  │            setPreferredDevice)
                 speaker 1          speaker 2          speaker N
```

The rest of this section describes BluemBox Sync.

1. **Capture.** When you start the party, Android asks for permission to capture. BluemBox then records Spotify's output
   with `AudioPlaybackCaptureConfiguration`, limited to Spotify's UID by default (toggle "Capture Spotify only").
2. **Fan-out.** Each output device gets its own `AudioTrack` pinned to that device. All tracks read from one shared,
   frame-indexed history buffer. A speaker's delay is simply how far its read cursor sits behind the write head.
3. **Sync in three layers.** These match "calculate → auto-sync → let the user tune":
   - **Automatic latency servo** (`SpeakerSink`). The app keeps measuring each speaker's real presentation latency with
     `AudioTrack.getTimestamp()`, which on most Bluetooth stacks includes the speaker's AVDTP delay report, and
     holds it on a common *party delay*. A large error (a delay change or an underrun) is fixed with a faded cursor jump.
     Slow clock drift between the phone and a speaker is fixed with an inaudible 0.4–0.8 % micro-resample.
     This keeps speakers locked during a long party.
   - **Auto-Sync** (`AutoSync` + `Correlator`). The phone's mic listens while each speaker plays alone. The recording is
     cross-correlated (GCC-PHAT) against the exact captured audio, which gives the speaker's true acoustic arrival time
     to well under 1 ms. This includes delays Android can't see, such as speaker DSP and codec buffering. The song
     itself is the test signal. With nothing playing, a short, quiet noise probe is used instead.
   - **Manual fine-tune.** Each speaker has a ±400 ms slider, ±1/±10 ms nudge buttons, and a **Click test** mode
     (clicks twice a second on all speakers) for lining speakers up by ear.
4. **Party features.**
   - **Channel mode** per speaker (Stereo / Left / Right / Mono). Set one speaker to Left and another to Right for a
     stereo pair, or use Mono for a speaker in another room.
   - **Rename speakers** ("Kitchen", "Left tower"). Tap the name on any speaker card.
   - **Party volume** scales every speaker at once and keeps their relative balance.
   - A **"Not calibrated"** badge and a hint appear when a playing speaker hasn't been measured by Auto-Sync yet.
   - **Volume balance:** Auto-Sync also measures how loud each speaker is where the phone is. **Match** sets the
     volumes so all speakers sound equally loud. Speakers can't go above 100 %, and the Spotify-direct speaker can't
     change, so the quietest one sets the level.
   - **Tone** per speaker: Bass (low shelf at 120 Hz) and Treble (high shelf at 6 kHz), ±12 dB, to blend small and
     big speakers. A soft limiter keeps boosts from clipping.
   - **Measure one speaker:** a speaker that joins later shows a "Measure" button that runs Auto-Sync for just that
     speaker. Each card shows when it was last synced.
   - **Identify:** the megaphone button on a speaker card plays a short chime on that speaker only, so you can
     tell which physical box is which.
   - **Scenes:** save which speakers play, their channels and volumes ("Backyard", "Living room") and switch
     between them in one tap.
   - **Sleep timer:** the music fades out over the last 15 seconds, then Spotify pauses and the party ends.
   - **Diagnostics:** the graph icon in the header shows live per-speaker numbers (routing, latency, servo jumps,
     underruns, clock drift in ppm) with a **Copy report** button for bug reports.
   - When the party stops, every speaker fades out instead of cutting off with a pop.
   - **Quick Settings tile** ("Party mode") and a long-press **app shortcut** ("Start party") start or stop the party
     in one tap. This is handy on the Fold's cover screen.
5. **Spotify controls.** If you allow notification access, the app shows the current track and controls Spotify's media
   session (play/pause/skip). The music always comes from the Spotify app itself.

## Galaxy Z Fold layouts

`PartyApp.kt` chooses a layout from the window size and the `FoldingFeature` reported by Jetpack WindowManager:

| Posture | Layout |
|---|---|
| Cover screen (~412 dp wide) | One column with thumb-reachable controls. Speaker fine-tune folds away. |
| Inner screen, flat or book | Two panes split **at the hinge**: now playing and party controls on the left, speaker grid on the right. |
| Half-folded on a table (Flex mode) | "Stage" (art and live sync timeline) on the top half, controls and speakers on the bottom half. |

Other UI details:
- **Ambient glow:** the background takes its colour from the current album art and gets brighter while the party is live.
- **Get ready checklist** before the party starts: Spotify installed, now-playing access, and connected speakers, each with a one-tap fix.
- **Cover-screen mini player:** once you scroll past the big controls, play/pause and the party switch stay pinned under your thumb.
- **Live feedback:** a pulsing LIVE indicator, an equaliser in the party button, and a sync timeline with a spread
  summary ("Tight · 1.0 ms spread").
- Haptic ticks on delay nudges and speaker switches, a confirmation before resetting sync, and an empty state
  when no speakers are connected.

Folding and unfolding is handled without recreating the activity (`configChanges`), so playback and UI state carry
over between the two screens.

## What Android allows (please read)

- **How many Bluetooth speakers at once.** Classic Bluetooth (A2DP) on Android plays media to **one** speaker at a
  time, however many are connected, and no app can open a second Bluetooth stream. A second classic speaker shows up
  in BluemBox as **Connected but not playing**, with these options:
  - **Samsung Dual audio:** tick both speakers in **Media output**. Samsung mirrors the audio to both, but their delays
    can't be tuned one by one.
  - **Full BluemBox sync:** give each extra speaker its own output. That can be an LE Audio speaker, a USB-C Bluetooth
    audio transmitter that works as a USB sound card, a USB-C audio adapter cabled to the speaker's AUX input, or the
    phone speaker. BluemBox sends a stream to every output Android exposes and syncs them all.

  If Android re-routes a stream to a different device, the speaker card says so, and BluemBox mutes that stream
  instead of playing it twice.
- **The "Spotify direct" speaker.** Android also keeps playing Spotify on the output selected in the media output
  switcher, and an app cannot mute or delay that path. BluemBox treats that speaker as the reference and delays every
  other speaker to match it, after measuring it with Auto-Sync. This only works if the reference is not faster than
  the captured path. Selecting your **slowest** speaker (or the phone) as the active output works best. If the
  reference is too early, the app tells you by how many ms.
- **Capture permission.** Spotify must allow its audio to be captured. If Spotify is playing but no signal arrives,
  the app warns you. Turning "Capture Spotify only" off can help.

## Install

Download the APK from the [latest release](https://github.com/codemew/BluemBox/releases/latest), open it on the
phone, and allow installing from your browser or file manager when Android asks. Requires Android 13+.

If Play Protect says **"App blocked to protect your device"**, that's because BluemBox can use notification access
(to show what Spotify is playing). Google blocks apps with that access when they're installed from outside the Play
Store. Either install from a computer with `adb install <apk>`, or briefly turn off **Play Store → Play Protect →
Scan apps with Play Protect**, install, and turn it back on.
See [CHANGELOG.md](CHANGELOG.md) for what's in each version.

## Build

Requirements: JDK 17+ and Android SDK 36.

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # correlator + sync-math tests, Fold layout screenshots (app/build/screenshots)
```

Min SDK 33 (Android 13). Target SDK 36.

Release build (R8-minified, about 2.5 MB):

```bash
./gradlew assembleRelease \
  -Pbluembox.keystore=/path/to/release.jks -Pbluembox.store_password=... \
  -Pbluembox.key_alias=... -Pbluembox.key_password=...
```

Without those properties (or the `BLUEMBOX_KEYSTORE`, `BLUEMBOX_STORE_PASSWORD`, `BLUEMBOX_KEY_ALIAS` and
`BLUEMBOX_KEY_PASSWORD` environment variables), the release APK is signed with the debug key. That's fine for testing,
but use one permanent key for builds you distribute, because Android only installs an update signed with the same key.

### Publishing a release

The **Release** workflow (`.github/workflows/release.yml`) tests, builds and publishes a GitHub release with the APK
attached. Open **Actions → Release → Run workflow** and run it. Leave the version empty to release the app's
current `versionName`; `CHANGELOG.md` must have a matching `## <version>` heading. It creates the `v<version>` tag on the selected branch.
To sign with your own key, add the repository secrets `BLUEMBOX_KEYSTORE_BASE64` (output of `base64 -w0 release.jks`),
`BLUEMBOX_STORE_PASSWORD`, `BLUEMBOX_KEY_ALIAS` and `BLUEMBOX_KEY_PASSWORD`; without them it uses a debug key.

## Code map

| Path | What |
|---|---|
| `audio/CaptureHistory.kt` | Shared frame-indexed ring buffer and a jitter-free capture clock |
| `audio/SpeakerSink.kt` | Per-speaker output, latency servo, drift correction, channel mode, EQ, limiter |
| `audio/ShelfEq.kt` | Bass/treble shelving biquads |
| `audio/PartyEngine.kt` | Capture, sink lifecycle, party-delay target, routing-conflict detection |
| `sync/AutoSync.kt`, `sync/Correlator.kt`, `sync/Fft.kt` | Acoustic calibration (GCC-PHAT) |
| `sync/SyncMath.kt` | Pure party-delay arithmetic (unit-tested) |
| `devices/DeviceRepository.kt` | Output discovery, the Spotify-direct route, saved per-speaker settings |
| `spotify/SpotifyBridge.kt` | Now playing and transport controls through Spotify's media session |
| `service/PartyService.kt` | Foreground service (media projection and playback) |
| `service/PartyTileService.kt` | Quick Settings tile |
| `ui/` | Compose UI: `PartyApp.kt` (fold-aware layouts) and `components/` |
