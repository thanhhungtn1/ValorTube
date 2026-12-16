<p align="center">
  <img src="Android/StreamTube-Android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="Valor Tube" width="128">
</p>

<h1 align="center">Valor Tube</h1>

<p align="center">
  An ad-free, privacy-first YouTube client for Android phones, tablets, Google TV, and car head units.<br>
  Built with Kotlin, Jetpack Compose, Media3, and a shared Rust core — no ads, no tracking, SponsorBlock, DeArrow, and Return YouTube Dislike built in.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/platform-Android%208.0%2B%20(Phone%20%7C%20TV%20%7C%20Car)-3DDC84" alt="Android 8.0+ Phone, TV, and Car">
  <img src="https://img.shields.io/github/v/release/thanhhungtn1/ValorTube?include_prereleases&sort=semver&label=release" alt="Latest release">
  <a href="https://github.com/thanhhungtn1/ValorTube/releases"><img src="https://img.shields.io/github/downloads/thanhhungtn1/ValorTube/total?label=downloads&color=FF3048&cacheSeconds=3600" alt="Total downloads"></a>
  <img src="https://img.shields.io/badge/built%20with-Kotlin%20%2B%20Rust-B7410E" alt="Kotlin + Rust">
  <img src="https://img.shields.io/badge/license-MIT-green" alt="MIT license">
</p>

## Why Valor Tube

Valor Tube is a native Android YouTube client (`com.valortube.android`, Android 8.0+ / API 26+) that ships **one APK across three form factors** — phone/tablet, Google TV / Android TV, and car AI-box touchscreens — backed by a shared Rust InnerTube/SponsorBlock core (`crates/rusttube-core` via UniFFI) with NewPipeExtractor fallback.

## One APK, Three Form Factors

Runtime detection in [`DeviceFormFactor.kt`](Android/StreamTube-Android/app/src/main/java/com/valortube/android/ui/DeviceFormFactor.kt) (with a manual override in *Settings → General → Form factor*) selects the shell best suited to the screen:

- **Phone & Tablet**: Floating glass bottom navigation, artwork-tinted dynamic backdrop and accent colors, draggable mini-player, Picture-in-Picture, double-tap/swipe/hold-2x player gestures, vertical Shorts viewer, and fullscreen swipe-up *More videos*.
- **Google TV & Android TV**: Dedicated 10-foot remote-first shell with a sliding overlay drawer, `TvFocusMemory` focus restoration, category shelves with muted hover previews, D-pad seekbar/transport/Up Next/comments player, search with live preview pane, and device-code sign-in without typing on a TV keyboard.
- **Car AI-Boxes & Head Units**: Landscape touchscreen shell with a collapsible glass sidebar/rail, pill search top bar, 56dp+ touch targets, and a floating glass player bar.

See [`Android/FORM_FACTORS.md`](Android/FORM_FACTORS.md) for the full form-factor architecture and TV/car design notes.

## Features

**Ad-free playback & Rust core**
- Direct stream playback through `crates/rusttube-core` (with NewPipeExtractor fallback) — pre-roll, mid-roll, and overlay ads are never loaded, and promoted cards are filtered out.
- Media3 (ExoPlayer) playback up to 4K (DASH/HLS/progressive), codec preference (AV1, VP9, H.264), audio-only mode, playback speed (with per-channel memory), chapters, seek-bar preview thumbnails, customizable captions, `MediaSessionService` background/lock-screen controls, and device-capability caps for *Auto* quality.

**Less noise**
- **SponsorBlock** with per-category actions (*Skip*, *Ask*, *Show in seek bar*, *Off*), timeline markers, private user ID support, and contribution stats.
- **DeArrow** community titles and thumbnails.
- **Return YouTube Dislike** counts.
- Hide Shorts, live streams, upcoming premieres, watched videos, comments, related videos, descriptions, chapters, avatars, view counts, subscriber counts, or Explore, plus channel and keyword filters.

**Browsing, comments & Shorts**
- Local *For you* Home feed built from your watch/search history and subscriptions, plus live streams with Top/All live chat.
- Comments sorted by **Top**, **Timed**, or **Newest** with expandable reply threads (and posting/replying/liking when signed in).
- Dedicated vertical Shorts player with seekbar, hold-for-2x speed, comments sheet, and auto-advance.

**Your data stays yours**
- Subscriptions, watch history, search history, and local playlists live in Room SQLite; no Google account required.
- Optional Google account sign-in (WebView on phone/car, device code on TV) syncs your subscriptions, watch history, and search history, with Android Keystore-backed token storage.
- Import from Google Takeout CSV, NewPipe JSON, FreeTube, or OPML; export to NewPipe JSON, Takeout CSV, OPML, or a full JSON backup.

**Offline downloads, network & privacy**
- Background downloads via WorkManager (video or M4A audio) to app storage or `Download/Valor Tube`.
- HTTPS-only (`usesCleartextTraffic="false"` with system CA trust only), optional IPv4-only mode, and HTTP or SOCKS5 proxy support.

**Verified in-app updater**
- Checks [`thanhhungtn1/ValorTube`](https://github.com/thanhhungtn1/ValorTube/releases) at startup (throttled to every 6 hours, deferred past first-launch permission prompts, and skipped in debug builds) or manually under *Settings → About → Updates*.
- Rejects releases without a valid SHA-256 checksum, verifies downloaded size and SHA-256 digest before staging, pre-flights the APK's package ID, `versionCode`, and signing certificate against the installed app, and optionally cleans up downloaded APKs after `MY_PACKAGE_REPLACED`.

## Screenshots

<p align="center">
  <img src="docs/screenshots/android.png" alt="Valor Tube — Watch Player" width="260" />
  <img src="docs/screenshots/android-comments.png" alt="Valor Tube — Comments" width="260" />
  <img src="docs/screenshots/android-channel.png" alt="Valor Tube — Channel & Mini-Player" width="260" />
</p>

## Install

Download the latest signed APK (**`ValorTube-Android-1.0.0.apk`**) from the [Releases page](https://github.com/thanhhungtn1/ValorTube/releases) and open it on Android 8.0+ (API 26+). If you have an issue, please [open an issue](https://github.com/thanhhungtn1/ValorTube/issues).

Once `1.0.0` (or newer) is installed, future releases can be updated directly inside the app via *Settings → About → Updates*. (If upgrading from an older local build signed with a different key, perform a one-time uninstall before installing `1.0.0`.)

### Verifying a download

Every release APK is built on GitHub Actions runners with `SHA256SUMS.txt` and a signed build provenance attestation. With the [GitHub CLI](https://cli.github.com):

```sh
gh attestation verify ValorTube-Android-1.0.0.apk --repo thanhhungtn1/ValorTube
```

You can also check the APK's SHA-256 against `SHA256SUMS.txt` or inspect its signing certificate (`CN=Valor Tube, O=thanhhungtn1, C=VN`, SHA-256 `3dbf24d1e0a1bd9223faa69ef428fd21a2b748959546289272a4c293449ff7b6`).

## Building from source

### Prerequisites
- **JDK 17+** for building the APK (**JDK 21** required for Robolectric API 36 unit tests)
- **Android SDK** (`platforms;android-36`, `build-tools;36.0.0`, **NDK 27.x**)
- **Rust** (`rustup.rs`) with targets `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, and `cargo-ndk`

### Build & test

```powershell
git clone https://github.com/thanhhungtn1/ValorTube.git
cd ValorTube

# 1. Build the shared Rust core (.so libraries + UniFFI Kotlin bindings)
.\Android\StreamTube-Android\build-rust.ps1 -Release

# 2. Run Rust core host tests
cargo test --manifest-path crates/Cargo.toml -p rusttube-core

# 3. Build Android APK & run unit tests (JDK 21)
cd Android\StreamTube-Android
.\gradlew.bat testDebugUnitTest --tests "com.valortube.android.AppUpdaterTest" --tests "com.valortube.android.UpdateDialogTest" --tests "com.valortube.android.LogicTest" --tests "com.valortube.android.LibraryDbTest" --tests "com.valortube.android.NewFeaturesTest"
.\gradlew.bat assembleDebug
```

For signed release builds (`assembleRelease`), configure `Android/StreamTube-Android/keystore/keystore.properties` (or `ANDROID_KEYSTORE_PATH`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). See [`.github/workflows/android.yml`](.github/workflows/android.yml) and [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml) for the full CI pipeline.

## Repository layout

```text
Android/
  StreamTube-Android/       Android app (Kotlin, Jetpack Compose, Media3, Room)
  FORM_FACTORS.md           Phone, Google TV, and Car AI-box architecture notes
  RELEASE_NOTES.md          Android release notes
crates/
  rusttube-core/            Shared Rust InnerTube, stream resolution & SponsorBlock core
  rusttube-android-ffi/     UniFFI bindings between Rust core and Kotlin
src/                        Inherited Rust/GPUI/libmpv desktop client (Cargo.toml at root)
docs/                       Implementation plans and screenshots
```

## Contributing

Pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for guidelines on keeping PRs focused and verified.

## Credits

Valor Tube builds upon [RustTube](https://github.com/amitskr/RustTube) and [Stream-Tube-Desktop](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop), along with:
[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), [AndroidX Media3](https://developer.android.com/media/media3), [SponsorBlock](https://sponsor.ajay.app), [DeArrow](https://dearrow.ajay.app), [Return YouTube Dislike](https://returnyoutubedislike.com), [UniFFI](https://mozilla.github.io/uniffi-rs/), [OkHttp](https://square.github.io/okhttp/), and [Coil](https://coil-kt.github.io/coil/).

It is an independent project and is not affiliated with or endorsed by YouTube or Google.

## License

[MIT](LICENSE)
