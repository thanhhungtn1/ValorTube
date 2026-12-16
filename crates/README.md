# Rust core for Android

Shared Rust engine for the Android client (phone, Google TV, car box),
following the ytm-rs workflow: the desktop app's pure API logic extracted
into a platform-free crate, exposed to Kotlin through UniFFI.

- `rusttube-core/` — ureq/rustls HTTP with proxy/IPv4 config, InnerTube
  player-response parsing, stream extraction (visionOS/iOS HLS,
  Android VR/Android adaptive formats with init/index ranges),
  SponsorBlock/DeArrow/Return YouTube Dislike services. Settings are
  injected (`CoreConfig`) instead of read from the desktop store.
- `rusttube-android-ffi/` — UniFFI cdylib (`librusttube_android_ffi.so`)
  with `Ffi*` records and synchronous exports: `initCore`,
  `resolveStreams`, `sponsorSegments`, `dearrowBranding`, `rydVotes`, …

Build (from the repo root, needs Android NDK + rustup Android targets):

```powershell
cd Android\StreamTube-Android
.\build-rust.ps1            # debug .so files, or -Release for release
.\gradlew.bat assembleDebug # or assembleRelease
```

`build-rust.ps1` runs cargo-ndk for arm64-v8a/armeabi-v7a/x86_64
(platform 26) into `app/src/main/jniLibs/` and generates Kotlin bindings
into `app/src/main/java/uniffi/`. Both outputs are gitignored; CI
(`.github/workflows/android.yml`) regenerates them on every Android build.

Host tests: `cargo test --manifest-path crates/Cargo.toml -p rusttube-core`
