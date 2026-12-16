## Valor Tube for Android 1.0.3

Download **ValorTube-Android-1.0.3.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.0.2` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Fixed
- **Made for Kids Video Playback**
  - Added `IOS_KIDS` HLS and `ANDROID_KIDS` muxed stream fallbacks in `rusttube-core` so Made for Kids videos (which YouTube refuses on `VISIONOS`/`ANDROID_VR` and no longer serves with HLS on standard `IOS` or muxed formats on standard `ANDROID`) play cleanly.
  - Added a `RustCore` fallback in `YouTubeRepository` when NewPipeExtractor fails with `ContentNotAvailableException`, preserving `AgeRestricted`/`Private` error handling and refreshing per-video stream cache on retry/error recovery.
- **Release Build Rust Core Initialization**
  - Added JNA and UniFFI ProGuard/R8 keep rules (`proguard-rules.pro`) so `RustCore` initializes properly in minified release APKs instead of failing with `UnsatisfiedLinkError` on `com.sun.jna.Pointer.peer`.
