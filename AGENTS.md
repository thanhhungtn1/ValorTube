# Notes for coding agents

Read [CONTRIBUTING.md](CONTRIBUTING.md) before you change anything or open a
pull request. In short: one change per PR, run `cargo fmt`, run the app and
say what you tried — a build alone is not a check.

## CodeGraph first — always

This repo is indexed (`.codegraph/`). **Explore code with CodeGraph before
anything else** — always, not just when grep/read would be slow:

- `codegraph explore "<symbol names or question>"` on the shell, or the
  `codegraph_codegraph_explore` MCP tool when it is available.
- That one call returns the relevant symbols' verbatim, line-numbered source
  (safe to edit from) plus the call path and blast radius. Ask it "how does X
  work", "where is X", "how does X reach Y" instead of hunting by hand.
- Use `grep`/`find`/`Read` only to confirm a detail CodeGraph did not cover,
  or for things it does not index (configs, manifests, docs, Gradle/CI files).
- Trust CodeGraph's results — do not re-verify them with grep — but check the
  staleness banner after edits and re-read any file it lists as changed.

## Desktop (Rust/GPUI)

- Build and test: `cargo build --release`, `cargo test --release`
  (needs Rust 1.92+, libmpv per the README). CI builds with `--locked`;
  keep `Cargo.lock` in the PR if dependencies changed.

## Android skills — load them, don't improvise

The installed skills in `~/.config/opencode/skills` (see `<available_skills>`)
are the source of truth for current Android APIs, build config and Play rules.
Load the matching one with the `skill` tool **before the first edit** of a task,
not after a build fails — a skill read late is a rewrite.

- Load eagerly and follow it; if two overlap, load both. Open only the
  `references/` files its `SKILL.md` points at, not the whole folder.
- Stale assumptions are the usual cause of "it compiles but is wrong": read the
  real versions from `Android/StreamTube-Android/gradle/libs.versions.toml`
  and `app/build.gradle.kts` (API 36, minSdk 26) instead of memory, and take
  API/Play requirements from the skill.
- A skill is guidance, not proof. Still build and check per this file
  (`build-rust.ps1`, `assembleRelease`, unit tests, device smoke test).
- Do not load unrelated ones (Wear, XR/glasses, inking, credential-*, ML Kit,
  LiteRT, Play Billing) unless the task is actually about them.

Paths below are relative to
`Android/StreamTube-Android/app/src/main/java/com/valortube/android/`.

| You are touching | Load first |
| --- | --- |
| Playback, ExoPlayer/Media3, Cast (`player/`) | `media3-cast-integration` |
| Compose UI, state, lists, animations (`ui/`) | `jetpack-compose-performance` |
| TV focus, D-pad, carousels, 10-foot layout (`ui/tv/`) | `leanback-to-compose-tv-migration` (Compose TV patterns), `adaptive` |
| Car boxes (`ui/car/`, `hardware.type.automotive`) | `android-for-cars-parked-apps` |
| Insets, system bars, foldables, large screens | `edge-to-edge`, `adaptive` |
| Manifest components, intents, deep links, `exported` | `android-intent-security` |
| Runtime/custom permissions, services, providers | `android-permissions-security` |
| Rust↔Kotlin boundary (`jniLibs/`, `uniffi/` bindings, `data/core/RustCore.kt`) | `android-jni-security` |
| Jank, lag, slow startup, ANR reports | `jetpack-compose-performance`, then `android-profiler` / `anr-audit-and-fix` |
| APK size, R8/keep rules, release build config | `r8-analyzer` |
| Adding or extending Robolectric/Compose tests | `testing-setup` |
| Play policy, data safety, permissions hygiene | `play-policy-insights` |
| Device/emulator, install, screenshot, layout dump, SDK packages | `android-cli` |
| Moving to AGP 9, or Navigation 3 / predictive back | `agp-9-upgrade`, `navigation-3`, `navigation-event` |

## Android (Kotlin + Rust core)

- **Build the Rust core first.** The APK needs `jniLibs/*.so` and the
  generated UniFFI bindings, both gitignored:
  `Android/StreamTube-Android/build-rust.ps1 [-Release]` (cargo-ndk,
  NDK 27.x, Android targets installed), then Gradle. CI does the same
  steps in `.github/workflows/android.yml`.
- **Tests need JDK 21** (Robolectric's SDK 36 sandbox refuses JDK 17;
  the APK itself builds on 17). Set `JAVA_HOME` to a Temurin 21 install
  and install SDK platform 36 (`android sdk install platforms/android-36`).
- Unit tests: the subset in `android.yml`
  (`testDebugUnitTest --tests …`, includes the live-network `ScreensTest`
  — a timeout there is usually YouTube rate-limiting, so re-run once
  before calling it a regression).
- Rust core host tests: `cargo test --manifest-path crates/Cargo.toml -p rusttube-core`.

## Android TV device checks

- When verification is done, push the APK to the TV/Chromecast before
  reporting done: **always build the final release** for device checks
  (`assembleRelease` in `Android/StreamTube-Android`, never
  `assembleDebug`). If the signing secrets aren't available locally,
  sign the release APK with the debug key
  (`apksigner sign --ks ~/.android/debug.keystore`) for device
  installation only. Then `adb install -r`, launch with the leanback intent
  (`-a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER`),
  and smoke-check the flows you changed with `adb shell input keyevent`
  (DPAD_*, CENTER, BACK) plus `android screen capture` / `android layout`.
- **Never judge TV performance from a debug build** — a debuggable APK
  runs in the ART interpreter and is several times slower, which produces
  false "lag" diagnoses (adapted from ytm-rs's rule).
- Wake the device first (`KEYCODE_WAKEUP`) — a black first screenshot is
  usually the Chromecast asleep, not the app.
- Beware other media apps on the same TV (e.g. ytm-rs playing in the
  background): check `dumpsys media_session` package names before
  attributing playback state, and note that `KEYCODE_MENU` may be
  intercepted by Google TV's system UI.

## Performance rules of thumb (from ytm-rs's TV tuning)

- Focus/zoom animations on TV use short tweens (~110ms), never the
  platform springs that keep animating across several D-pad presses.
- Lazy-list scroll-to-focused settles fast (`TvBringIntoViewSpec`, 120ms).
- The drawer is an overlay slid by offset — never relayout browse content
  to open/close it — and animated values are read inside the small
  composable that draws them, not in the shell.
- Automatic video quality is capped by device capability
  (`player/VideoDeviceCapabilities.kt`); explicit user quality wins.
- Hover previews use a single shared muted player and the cheapest
  suitable stream (muxed ≤720p); stop it the moment focus leaves.
