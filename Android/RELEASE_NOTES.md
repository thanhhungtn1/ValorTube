## Valor Tube for Android 1.0.6

Download **ValorTube-Android-1.0.6.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.0.5` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Fixed
- **Made for Kids & age-restricted playback with the Google sign-in**
  - Signed-in playback now also uses the Google session's cookies, so Made for Kids videos resolve to their full-quality streams instead of the 360p fallback — the TV sign-in is no longer required for this.
  - Added a signed-in web HLS path (144p–1080p, no PO token) alongside the existing TV sign-in path; age-restricted videos are retried when either sign-in is connected.
- **Watch history not recorded / not synced**
  - Fixed the TV sign-in's watch-history reporter: its player request now sends the correct `TVHTML5` client and YouTube's `signatureTimestamp`. Without them YouTube answered `UNPLAYABLE` and returned no tracking URLs, so no playback was ever recorded to the account's history.
  - History is now also reported for the Google (browser) sign-in, as youtube.com's own web player, and the account's history is imported on sync as before.

### Added
- **Watch later sync**
  - The account's Watch later playlist is imported on sync, in YouTube's order, keeping videos saved on this device while offline.
  - Saving or removing Watch later (phone menu, watch page and TV Save button) updates the account's YouTube playlist too; if YouTube refuses, the local change is kept and the message says so.

### Changed
- Account sync now also brings Watch later in, mentions it in the result, and runs whenever a sign-in is added or changes (it previously ran only on a signed-out → signed-in flip).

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
