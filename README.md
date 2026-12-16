# Single S Capture — Android

A native, offline screen recorder by Single S Music. Android 10+ (API 29), targeting Android 15 (API 35). No network permission, ads, sign-in, watermark, or subscription. This is a first implementation, not a production-tested release.

## Implemented in 1.0

- System-authorized MediaProjection screen capture; foreground notification with pause/resume and stop/save.
- MP4 output, H.264 or H.265 where the selected hardware encoder is supported.
- Native/aspect-preserving size or presets up to 2160p (not upscaled beyond native display); 24–120 FPS requests and custom bitrate. The actual maximum depends on display and codec support.
- Silent, microphone, eligible internal playback and mixed microphone/internal audio (48 kHz mono AAC).
- Countdown after screen consent, optional session timeout, stop when screen turns off, optional draggable floating recording controls, Quick Settings tile.
- Library with search, preview, share, rename and confirmed deletion.
- Lossless keyframe-aligned trim copies and PNG export from recorded video.
- Persistent settings and on-device shared Movies/Pictures storage.

## Build

GitHub Actions workflow **Build Android APK** builds and runs lint on pushes to main/master and supports manual dispatch. Download the APK from the run's artifact. Uses Java 17, Gradle 8.11.1, AGP 8.9.2, Android SDK 35. Locally: install SDK 35, Gradle 8.11.1 and Java 17, then run `gradle :app:assembleDebug`. The artifact is debug-signed for testing; a release keystore is required for distribution.

## Device validation checklist

1. Grant notifications and screen capture, try silent 720p/30 first, verify saved MP4 plays.
2. Test microphone and permitted media/game internal playback individually, then combined. Check A/V sync, pause/resume and finalization.
3. Try 1080p/60 and HEVC; unsupported settings must report an error rather than silently returning an empty file.
4. Stop from app, notification, floating control and Quick Settings tile. Check screen-off / Android projection revocation.
5. Preview, rename, share, trim, export PNG and delete. Rotate screen and test single-app sharing on Android 14+.
6. Verify long sessions, storage-full behavior, thermal/codec constraints and interrupted recording recovery on real devices.

## Constraints / next releases

- Protected content, apps that opt out of audio capture, calls and DRM may not be recordable. Android must approve each session.
- Output dimensions are fixed per recording and orientation changes may letterbox; floating controls may appear in full-screen recordings. Frame rate is a request, not guaranteed.
- Countdown remains in app before it moves to background. This version uses notification/tile controls; no secret recording.
- Facecam, live drawing, live screenshots, streaming, GIF export, cropping, advanced multi-clip timeline and touch indicators are not implemented. Device recording and A/V synchronization tests are still required.
