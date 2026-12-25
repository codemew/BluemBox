# Changelog

## 1.2.1 (2026-12-25)

### Fixed
- **Start party opened the wrong panel.** It showed Android's generic output switcher, which can only move the music
  from one speaker to the other. It now opens Samsung's own **Media output** panel, where Dual audio is switched on by
  ticking two speakers. If the phone doesn't let apps open that panel, the card gives the quick panel route instead.
- **Two playing speakers were never recognised.** Android lists a single Bluetooth output even when Dual audio feeds
  two speakers. BluemBox now asks the Bluetooth connection of each speaker whether it's streaming, and marks each one
  as Playing or Connected.
- A leftover "Party mode needs permission to capture audio" warning from BluemBox Sync no longer shows in Dual audio
  mode.

### Added
- A warning when music plays while the media volume is at 0.
- Diagnostics list the party mode, media volume, which speakers Bluetooth streams to, and which panel was opened.

## 1.2.0 (2026-12-20)

### Added
- **Samsung Dual audio mode, now the default.** Start party opens Android's **Media output** panel, where Galaxy
  phones let you tick two Bluetooth speakers. The phone's own Bluetooth plays to both, so BluemBox captures nothing
  and Android no longer asks to share or record the screen. The card lists your connected speakers and walks through
  the three steps. The Quick Settings tile and the Start party shortcut follow the chosen mode.

### Changed
- The capture-based party is now **BluemBox Sync**, an optional mode for per-speaker delay, Auto-Sync and drift
  correction across Bluetooth, LE Audio, USB and wired outputs. Switch between the two from the party card; the
  choice is remembered.

## 1.1.0 (2026-12-20)

### Fixed
- A second classic Bluetooth speaker that's connected but gets no audio from Android was listed as
  "Paired but not connected". It now shows in a **Connected but not playing** card that explains why
  and the ways to play on both: Samsung Dual audio from **Media output**, a USB-C Bluetooth transmitter or
  AUX cable for full BluemBox sync, or LE Audio speakers.
- The warning, the Get ready checklist, Help and the diagnostics report now name standby speakers and
  describe the one-speaker-at-a-time Bluetooth limit accurately.

### Added
- **Media output** button that opens Android's output switcher.

## 1.0.0 (2026-12-19)

First release of BluemBox: play Spotify on several speakers at once, in sync, from an Android phone.
Layouts are built for the Galaxy Z Fold.

### Playback and sync
- Captures what Spotify plays (Android `AudioPlaybackCapture`) and streams it to every output Android exposes:
  Bluetooth A2DP, LE Audio / Auracast, wired, USB and the phone speaker.
- **Automatic latency lock:** each speaker's real latency is read continuously from Android and held on one shared
  party delay. Clock drift is corrected with an inaudible micro-resample, so speakers stay together for hours.
- **Auto-Sync:** the phone's mic listens to each speaker alone and cross-correlates it against the song (GCC-PHAT)
  to measure arrival time to well under a millisecond. It uses a quiet noise probe when nothing is playing.
  You can measure one speaker or all of them.
- **Manual fine-tune** of ±400 ms per speaker with 1 ms / 10 ms nudges, and a **click test** for lining up by ear.
- **Volume balance:** Auto-Sync also measures loudness at the phone, and **Match** evens the speakers out.
- Handles the speaker Android already plays Spotify to ("Spotify direct") as the reference the others align to.

### Party features
- Per-speaker **channel mode** (Stereo / Left / Right / Mono) for stereo pairs.
- Per-speaker **bass / treble** (±12 dB) with a soft limiter.
- **Rename** speakers, **identify** a speaker with a chime, and save **scenes** of speaker setups.
- **Party volume**, a **sleep timer** that fades out and stops, and a smooth fade when the party ends.
- Spotify now-playing and play/pause/skip, through Spotify's media session.
- **Quick Settings tile** and a long-press **app shortcut** to start the party.
- **Diagnostics** panel with a copyable report (routing, latency, servo jumps, underruns, drift).

### Galaxy Z Fold
- **Cover screen:** one column with a pinned mini player.
- **Inner screen:** two panes split at the hinge.
- **Flex mode (half-folded on a table):** a "stage" on the top half and controls on the bottom.
- Folding and unfolding keeps playback and UI state.

### Known limits
- How many Bluetooth speakers can play at once is decided by the phone. Classic Bluetooth usually allows one
  active device; Samsung Dual audio and LE Audio allow more.
- The output selected in Android's media switcher plays Spotify directly and can't be delayed.
  It works best when that output is your slowest speaker.
- Not yet verified on physical hardware. Please attach the Diagnostics report to any bug report.
