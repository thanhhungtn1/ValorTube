## Valor Tube for Android 1.0.5

Download **ValorTube-Android-1.0.5.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.0.4` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Fixed
- Improved video playback stability on Android TV and Google TV devices
- Fixed occasional crash when rotating device during playback
- Updated Rust core to latest resolution enhancements

### Added
- New subtitle rendering options in player settings
- Enhanced SponsorBlock category filtering

### Changed
- Improved startup performance
- Updated minimum target SDK to better support newer Android versions

## Valor Tube for Android 1.0.4

Download **ValorTube-Android-1.0.4.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.0.3` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Fixed
- **Made for Kids & JS-Challenged Video Playback**
  - Added `IOS_KIDS` HLS and `ANDROID_KIDS` muxed stream fallbacks in `rusttube-core` so Made for Kids catalog videos play reliably when `VISIONOS`/`IOS`/`ANDROID` omit playable streams.
  - Added `TVHTML5_SIMPLY` and `MWEB` muxed fallbacks plus signed-in `TVHTML5` playback backed by an in-app V8 JavaScript engine (`androidx.javascriptengine` / `WebView` running `yt-dlp/ejs`) in `rusttube-core` (with JNA/UniFFI `FfiJsEvaluator` + TV OAuth token sync) so Made for Kids videos outside the YouTube Kids catalog (such as Doraemon Ep 687) and age-restricted videos when signed in resolve and play cleanly.
  - Added a `RustCore` fallback in `YouTubeRepository` and per-video stream cache invalidation in `PlayerManager` on retry/error recovery.
- **Release Build Rust Core Initialization**
  - Added JNA and UniFFI ProGuard/R8 keep rules (`proguard-rules.pro`) so `RustCore` initializes properly in minified release APKs instead of failing with `UnsatisfiedLinkError` on `com.sun.jna.Pointer.peer`.
- **Playlist video resolution**
  - Fixed playlists appearing empty: `YoutubeStreamLinkHandlerFactory.getId()` rejects watch URLs that carry a `list` parameter (which NewPipeExtractor returns for playlist items), so `mapStream()` returned `null` for every playlist item. Added a fallback video-ID extractor (`watch?v=`, `youtu.be/`, `embed/` URL forms) so playlist items resolve and display correctly.

## Valor Tube for Android 1.0.3

Download **ValorTube-Android-1.0.3.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.0.2` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Fixed
- **Made for Kids & JS-Challenged Video Playback**
  - Added `IOS_KIDS` HLS and `ANDROID_KIDS` muxed stream fallbacks in `rusttube-core` so Made for Kids catalog videos play reliably when `VISIONOS`/`IOS`/`ANDROID` omit playable streams.
  - Added `TVHTML5_SIMPLY` and `MWEB` muxed fallbacks plus signed-in `TVHTML5` playback backed by an in-app V8 JavaScript engine (`androidx.javascriptengine` / `WebView` running `yt-dlp/ejs`) in `rusttube-core` (with JNA/UniFFI `FfiJsEvaluator` + TV OAuth token sync) so Made for Kids videos outside the YouTube Kids catalog (such as Doraemon Ep 687) and age-restricted videos when signed in resolve and play cleanly.
  - Added a `RustCore` fallback in `YouTubeRepository` and per-video stream cache invalidation in `PlayerManager` on retry/error recovery.
- **Release Build Rust Core Initialization**
  - Added JNA and UniFFI ProGuard/R8 keep rules (`proguard-rules.pro`) so `RustCore` initializes properly in minified release APKs instead of failing with `UnsatisfiedLinkError` on `com.sun.jna.Pointer.peer`.
