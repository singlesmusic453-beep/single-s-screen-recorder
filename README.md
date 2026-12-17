# Single S Capture — Android

A native, offline screen recorder by Single S Music. Android 10+ (API 29), targeting Android 15 (API 35). No network permission, ads, sign-in, watermark, or subscription. V3.0 adds quality-first native resolution negotiation, optional exact-size capture, transposed GPU encoder path and configurable stereo/mono AAC audio; real-device verification is still required.

## 6.0 beta

Studio or Settings → Recording tools. New options default off. Separate WAVs require Internal + microphone. PCM16/48 kHz files go to Music/Single S Capture, in parts around 4 GB. Offset affects MP4 audio only. The limiter cannot repair already clipped input. Mic noise suppression depends on device support.
Replay queues the most recent 15/30/60 seconds of an active recording for keyframe-aligned export when it ends. The full video is retained. Rescue stores extra completed segments privately until successful finalization. Restore them as individual clips via Recording tools. Incomplete segments can be lost.
Camera and drawing are overlays for whole display capture. Facecam requires camera and overlay permission. Ghost hides overlay controls, leaving notification controls. Zoom and drawing need the floating toolbar. Fixed blur is approximate and must be checked before sharing. Thermal mode requests lower encoder bitrate and stops at critical heat. Silence cut remuxes a separate copy at video keyframes. Wallpaper softening uses image scaling. Device testing required.

## V5.1 compatibility hotfix

- Restore framework Activity construction ordering and manifest theme; apply color palettes without recreating the activity, and defer system-bar appearance until the window attaches.
- Validate stored settings with safe defaults for unexpected types/ranges. A recovery screen is available after interrupted startup or synchronous layout exceptions, with retry/default palette, recording control, and a copyable local report. Recording files are not deleted.
- Prevent zero-size custom gradient drawing, and add an Android 15 emulator smoke job (fresh installation and persisted Ivory theme where KVM is available). Device-specific Vivo launch confirmation is still required.

## V5.0 Creator Studio

- Eight persistent, app-wide palettes: Obsidian, Monochrome, Royal Gold, Aurora, Midnight, Crimson, Ocean, Ivory, with themed dialogs and recording control.
- Moment timeline: mark timestamps during recording via notification, floating control or app; rename, seek, manually add/delete, share chapter time list, extract screenshots or keyframe-aligned highlight copies.
- Quality inspector scans saved MP4 sample timing and size without decoding. Reports measured average video sample cadence/bitrate, long timestamp gaps, audio stream format and start timestamp difference. A gap does not necessarily indicate stutter, and track channels do not prove stereo separation.
- Storyboard creates a six-frame PNG contact sheet in Pictures/Single S Capture; preview frames are approximate keyframes.
- Profile vault saves and restores complete recorder settings, creator notes, favorites, and library sorting. Metadata remains app-local (not embedded in MP4).
- The V4 recording/audio pipeline is unchanged; actual theme layout, export behavior and notification markers need device testing.

## V4.0 smooth capture update

- Hardware-only video negotiation; no software encoder fallback. Native smooth defaults to 30 FPS / 16 Mbps; higher quality presets and manual controls remain available.
- Explicit surface encoder FPS cap, GPU rotation pacing, no B-frame reordering request, and direct codec-to-muxer buffer writes after initialization.
- Separate high-priority PCM capture readers, larger native buffers, bounded reusable PCM block pools, independent AAC encoder thread, and serialized MP4 muxer operations. Saturated audio queues stop with an explicit warning instead of silently dropping samples.
- Automatic native smooth migration for the old standard native preset; mono/stereo selections remain available. Local preview starts after preparation and can delegate playback to the device player.
- Validate on target phones: smooth native video, sustained stereo music, high-refresh display, mixed audio, pause/resume and long sessions. No device testing is performed by CI.

## Implemented in 3.0 and retained

- System-authorized MediaProjection screen capture; foreground notification with pause/resume and stop/save.
- MP4 output; AVC/HEVC negotiation prioritizing display resolution, direct or rotated GPU encoding, exact-resolution mode with no size downgrade, and explicit active bitrate/resolution. Native quality depends on device encoder support.
- Native/aspect-preserving size or presets up to 2160p (not upscaled beyond native display); 24–120 FPS requests and custom bitrate. The actual maximum depends on display and codec support. GPU rotation is used only if transposed encoder dimensions are selected; the MP4 orientation metadata restores portrait playback.
- Silent, microphone, eligible internal playback and mixed microphone/internal audio (48 kHz mono or stereo AAC).
- Countdown after screen consent, optional session timeout, stop when screen turns off, optional draggable floating recording controls, Quick Settings tile.
- Premium obsidian/coral native interface and original Single S monogram adaptive launcher icon.
- Library with thumbnail previews, search, playback, share, rename, details and confirmed deletion.
- Lossless keyframe-aligned trim copies, PNG frame export and AAC audio extraction to M4A.
- Persistent settings and on-device shared Movies/Pictures storage.

## Build

GitHub Actions workflow **Build Android APK** builds and runs lint on pushes to main/master and supports manual dispatch. Download the APK from the run's artifact. Uses Java 17, Gradle 8.11.1, AGP 8.9.2, Android SDK 35. Locally: install SDK 35, Gradle 8.11.1 and Java 17, then run `gradle :app:assembleDebug`. The artifact is debug-signed for testing; a release keystore is required for distribution.

## Device validation checklist

1. Grant notifications and screen capture, try silent 720p/30 first, verify saved MP4 plays.
2. Test microphone and permitted media/game internal playback individually, then combined. Check A/V sync, pause/resume and finalization.
3. Try 1080p/60 and HEVC; verify that unsupported settings select a lower compatible profile, report the chosen dimensions/FPS/codec, or return an explicit encoder error.
4. Stop from app, notification, floating control and Quick Settings tile. Check screen-off / Android projection revocation.
5. Preview, rename, share, trim, export PNG and delete. Rotate screen and test single-app sharing on Android 14+.
6. Verify long sessions, storage-full behavior, thermal/codec constraints and interrupted recording recovery on real devices.

## Constraints / next releases

- Protected content, apps that opt out of audio capture, calls and DRM may not be recordable. Android must approve each session.
- Output dimensions are fixed per recording and orientation changes may letterbox; floating controls may appear in full-screen recordings. Frame rate is a request, not guaranteed.
- Countdown remains in app before it moves to background. This version uses notification/tile controls; no secret recording.
- Live screenshots, streaming, GIF export, cropping, advanced multi-clip timeline and touch indicators are not implemented. Device recording and A/V synchronization tests are still required.

## 7.0 visual editor
Tap Edit beside a recording, or open Studio and import a local video. The source ruler shows elapsed source time, while the transport shows the edited duration. Drag the colored handles to trim. Tap inside a segment to select it, split twice to isolate a section and delete it. Zoom with +/− for finer control. Effects and mute apply to the whole edit. PNG saves the original frame. Export creates a separate MP4 in Movies/Single S Capture. Keep the editor open while exporting and allow space for a temporary copy. Single-source projects are held in memory.
