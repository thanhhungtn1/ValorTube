# Stream Tube on Android — phone, Google TV, and car AI-box

Plan and analysis for shipping one Stream Tube Android app on three form
factors: **phone** (exists, verified), **Google TV / Android TV with a
remote** (new), and **car Android AI-boxes / touchscreen head units**
(landscape polish of the phone app). Android Auto projection and Android
Automotive OS are explicitly out of scope for now — see
[What "car" means here](#what-car-means-here).

Status: **Phases 1–2 implemented** (2026-12-15) following the ytm-rs
workflow studied in the [appendix](#appendix-reference-study--ytm-rs-fworkingworkspaceytm-rs):

- `crates/rusttube-core` — Rust core extracted from `src/api` (ureq/rustls
  HTTP, InnerTube player parsing, stream resolution via the
  visionOS/iOS/Android VR/Android clients, SponsorBlock/DeArrow/RYD),
  exposed through `crates/rusttube-android-ffi` (UniFFI). Build with
  `Android/StreamTube-Android/build-rust.ps1` (cargo-ndk, 3 ABIs +
  generated Kotlin bindings; outputs gitignored, built in CI).
  `PlayerManager` tries the core first for playback streams and
  SponsorBlock segments, falling back to the existing NewPipe/Kotlin paths.
- `ui/DeviceFormFactor.kt` — runtime detection (TV uiMode/Leanback,
  wide-landscape/automotive car box, else phone) with a manual override
  in Settings → Form factor.
- `ui/tv/` — complete Google TV redesign (see
  [TV redesign analysis](#tv-redesign-analysis-2026-12-15)): expanding
  overlay drawer, focus-memory navigation, YouTube-style shelves with
  hover previews, D-pad player with seekbar/info panel/Up Next/comments,
  search with preview pane, channel & playlist pages, Shorts viewer,
  You/library page and a TV sign-in (device-code) page. Manifest carries
  the leanback features, `LEANBACK_LAUNCHER` and a 320×180 `tv_banner`.
- Phone + car rebuilt on the ytm-rs design system (2026-12-15): Inter
  typography, dark tokens (#0C0A0E/#16121C/#18141E glass, #B2ACBA dim
  text, default accent #FF3048), artwork-tinted backdrop
  (`ui/components/GlassBackdrop.kt`, crossfade+drift of the current
  thumbnail — an original implementation, not ytm-rs's GPL AGSL shader)
  and artwork-sampled dynamic accent (`rememberArtworkAccent`).
  Phone shell: floating 64dp glass bottom nav (12dp inset, 18dp radius,
  translucent surface + hairline border) and glass top bars in
  `HideOnScrollScaffold`. Car shell (`ui/car/CarBoxApp.kt`, ground-up):
  216dp glass sidebar (72–80dp rail under 520dp height), pill search top
  bar with back/account, shared phone screens as destinations, floating
  glass player bar (84dp, 68dp ultra-short) via the shared `PlayerSheet`.
- **In-app updater disabled**: `AppUpdater` deleted (no startup check, no
  dialog, no Settings entries, no `REQUEST_INSTALL_PACKAGES`); releases
  are sideloaded from GitHub as before, just without the in-app prompt.

Verified on the connected Chromecast (Sabrina): leanback launch, TV home
shelves + D-pad focus, rail/drawer navigation, search with the TV
keyboard, subscriptions/You pages, player open/play/pause/error/retry
(some videos play; others hit YouTube's bot check from this TV's IP on
both the core and legacy paths — sign-in is the fix, as with ytm-rs on
the same device). Channel loading shows an error+retry state when the
fetch fails.

---

## TV redesign analysis (2026-12-15)

The first TV shell (kiosk shelves in a phone grid) was replaced wholesale
after studying YouTube TV's 10-foot patterns and ytm-rs's `TvApp`
(4,696 lines — patterns copied, monolith not). Files:
`ui/tv/TvApp.kt` (shell), `TvHome.kt`, `TvCards.kt`, `TvPlayer.kt`,
`TvSearch.kt`, `TvChannel.kt`, `TvLibrary.kt`, `TvFocus.kt`.

| YouTube TV / ytm-rs pattern | Adaptation here |
|---|---|
| Collapsed 72dp rail; expands on Left; content never relayouts | Rail always visible; expanded 300dp panel is an overlay slid by layout offset (`Animatable`), opened by LEFT/MENU, closed by focus leaving it. Rail focus alone no longer opens it (that caused auto-open at launch via the landing fallback). |
| Focus memory: restore the exact card on Back; landing item per route | `TvFocusMemory` registry (`tvFocusKey`): cards register stable keys (`home:first`, `search:field`, `channel:subscribe`, `playlist:play`, …); route-change effect retries remembered/landing keys for ~3s while shelves load, then falls back to the rail item. |
| Shelves: Continue watching → For you → subscriptions → topical rows | Continue watching (real progress bars from Room history) → For you (phone `HomeViewModel` pager) → channel circles → Latest subscriptions → Shorts → trending kiosks. Rows use `focusRestorer`/`saveFocusedChild`. |
| Focused card grows, preview plays muted after a dwell | Card scale 1.07 (110ms tween, ytm's weak-GPU tuning), accent ring + elevation, fixed-height text block so rows never jump. After 900ms focus dwell a shared muted ExoPlayer plays a looping preview from 15% in (`TvPreviewHolder`). |
| Player: seekbar scrubbing, transport, info/actions below, Up next | Auto-hiding controls (3.5s), SponsorBlock-coloured seekbar with time bubble, big play/pause, captions/quality/speed/audio menus, loop; paused state shows title/channel/Subscribe/Like/Dislike/Save/Share/Channel, chapter chips, comments panel and an Up next shelf. Center/Left/Right are zoned (video vs seekbar vs buttons) so Center never activates the wrong control. |
| Search: keyboard left, results + preview right | Field + voice (RecognizerIntent) + filter chips + live suggestions on the left; focused-result preview pane (thumbnail/meta, channel/playlist variants) above a 2-column result grid. |
| Sign-in without a keyboard | Device-code page (`AccountRepository.startTvSignIn`/`pollTvSignIn`): big code + activate URL, polling with slow-down backoff; WebView sign-in as fallback. |
| Perf on low-end TV GPUs | 110ms focus zoom tween, overscan-safe 48/27dp padding, splash with animated logo, no relayout on drawer open. (ytm's 120ms BringIntoViewSpec was dropped — the CompositionLocal isn't in this Compose version.) |

Interaction map (remote): Left/MENU = drawer · Center = activate /
play-pause (on video or seekbar) · Left/Right on seekbar or video =
∓10s · Up (video) = seekbar · Down (video) = Up next · Back = menu →
comments → player → pop destination → Home.

Known limitations: channel pages for `@handle` URLs can fail to load
(NewPipe + this IP's bot flagging; error+retry shown, phone app has the
same constraint); comments are read-only on TV; the Shorts viewer and
playlist pages share verified components but were not device-exercised
end-to-end in this pass; playback from flagged IPs needs sign-in.

### Performance adaptations from ytm-rs (2026-12-15)

Agent rules now live in the repo-root `AGENTS.md` (adapted from ytm-rs's:
build the Rust core first, JDK 21 for tests, push to the TV and smoke-test
with D-pad keyevents, wake the device before blaming the app, and never
judge TV performance from a debug build — ART interpreter vs JIT; ours
needs CI signing secrets for a local release build, so call that out).

Code adaptations applied from ytm-rs's TV tuning:

- `LocalBringIntoViewSpec` provided at `TvApp` root with a 120ms tween
  (`TvBringIntoViewSpec`), so D-pad scroll-to-focused settles in a few
  frames instead of the platform ~300ms redraw.
- Drawer progress is read inside `TvDrawerPanel` (Animatable passed in),
  not in `TvApp` — the shell no longer recomposes per animation frame;
  the panel mounts/unmounts via a mounted flag after its animation.
- Per-destination `rememberSaveableStateHolder` in the shell, so lazy
  scroll/focus state survives leaving and returning to a destination.
- `player/VideoDeviceCapabilities.kt` (ytm's profile, adapted): low-RAM /
  pre-API-29 / ≤4-core devices cap *auto* quality at 720p30 (else
  1080p60, small displays capped at 720p), applied via
  `setMaxVideoSize` in `PlayerManager.applyQuality(0)`; explicit user
  quality always wins. Pure `computeVideoHardwareProfile` is unit-tested
  (`VideoProfileTest`).
- Hover previews use the cheapest suitable stream — a single muxed
  progressive file at ≤720p — instead of a full DASH manifest build, and
  stop the instant focus leaves the card.
- Coil on TV/low-RAM: memory cache 20% → 12% and crossfades disabled
  (`StreamTubeApp`), removing per-thumbnail fade animation cost on weak
  TV GPUs.

---

## TL;DR decisions

| Decision | Choice | Why |
|---|---|---|
| Android codebase | The existing Kotlin app in `Android/StreamTube-Android/` | It is already a complete, released client (v1.2.0): Compose + Media3/ExoPlayer + Room + NewPipeExtractor + its own InnerTube client. See [Why not port the Rust app](#why-not-port-the-rust-desktop-app). |
| Number of APKs | **One universal APK** for all three form factors, chosen at runtime | The in-app updater and the release workflow assume a single `StreamTube-Android-<version>.apk` asset (`data/update/AppUpdater.kt`, `.github/workflows/android-release.yml`). Flavours with different `applicationId`s would break update checks and double the QA/signing surface. |
| TV entry point | Same `MainActivity`, second intent-filter (`LEANBACK_LAUNCHER`) + banner, root composable dispatched by detected form factor | `PlayerManager` lives in the application-scoped `AppContainer`, and `MainActivity` already owns PiP/fullscreen/MediaSession wiring. A separate `TvActivity` would duplicate that lifecycle for no benefit. |
| TV widgets | `androidx.tv:tv-material` (Compose TV Material 3 cards) + existing `material3` for shared screens | No Leanback (Views) library. D-pad focus patterns (`focusRestorer`, `saveFocusedChild`, focus groups) come from Compose TV samples. |
| Car AI-box | Landscape-first variant of the phone UI (`CarRoot` adjustments), not a new app | AI-boxes run stock Android with a touchscreen; the app already has a wide-screen player layout (`PlayerSheet`, `>700dp` branch). |
| Android Auto / Automotive OS | Deferred, separate phase | Different platform rules (templated media, driver-distraction policy: no launchable video UI while driving). The existing `MediaSessionService` is a head start for an audio-only Auto experience later. |

---

## What "car" means here

"Car Android box" is ambiguous and the three meanings are different builds:

1. **AI-box / touchscreen head unit (chosen).** A standalone box or
   head unit (Ottocast/Carlinkit-style AI boxes, Dasaita-type units)
   running regular Android 11–13 with a landscape touchscreen. Users
   sideload an APK and watch/listen while parked or as a passenger.
   → Same APK as phone; needs landscape layouts and car-sized targets.
2. **Android Auto (phone projection).** The app runs inside Google's
   templated car interface. Policy DD-2: video apps must not be
   launchable or visible while driving. → Audio browsing/playback via
   MediaLibraryService + Car App Library templates only. Deferred.
3. **Android Automotive OS.** The car's built-in OS. Same distraction
   rules plus `FEATURE_AUTOMOTIVE`, cluster/deep-link requirements.
   → Deferred; detect it (`FEATURE_AUTOMOTIVE`) so a future phase can
   branch without rework.

Safety note for form factor 1: a car box can technically play video while
moving. The car variant should default to **audio-focused behaviour**
(big transport controls, audio-only while driving when a `Car mode`
toggle is on) and show a "use video only when parked" notice. This plan
does not design around defeating driving restrictions.

---

## Repository analysis

There are **two independent clients** in this repo; they share no code.

| | Desktop (repo root) | Android (`Android/StreamTube-Android/`) |
|---|---|---|
| Language / UI | Rust + GPUI (`gpui-kit 0.10`), 66 files, ~42k LOC | Kotlin + Jetpack Compose (Material 3), 76 files, ~15.7k LOC |
| Player | libmpv loaded dynamically (`src/player/mpv.rs`) | Media3 ExoPlayer (`player/PlayerManager.kt`) |
| API | Own InnerTube client (`src/api/`) | Own InnerTube port (`data/innertube/`) + NewPipeExtractor for streams |
| Storage | rusqlite + `settings.json` (`src/store.rs`) | Room + DataStore (`data/db/`, `data/prefs/`) |
| Version | 1.3.0 (`Cargo.toml`) | 1.2.0 (`app/build.gradle.kts`) — drift; release notes say versions are now shared |
| Extras | yt-dlp/FFmpeg/Deno/Node subprocesses, QuickJS | WorkManager downloads, in-app APK updater, MediaSessionService |

Both implement the same feature set competently (SponsorBlock, DeArrow,
Return YouTube Dislike, comments, live chat, Shorts, downloads, import/
export). The maintenance cost is real: every protocol change must be made
twice. Budget for that; do not try to eliminate it in this project (next
section).

### Why not port the Rust desktop app?

The desktop app is welded to desktop platforms:

- **GPUI with local patches.** `Cargo.toml` `[patch.crates-io]` replaces
  five crates with vendored forks (`vendor/gpui-pre{,-windows,-wgpu,-linux}`,
  `vendor/xim-ctext`), each carrying platform-specific fixes. GPUI's
  Android support is upstream-experimental; none of these patches cover it.
- **libmpv + render API** (`src/player/mpv.rs`) assumes a desktop GL/Vulkan
  surface and a loadable `libmpv-2.dll`/`.so`; there is no mpv Android
  build in the repo (`third_party/mpv/` holds the Windows DLL).
- **OS integrations behind `cfg`:** Windows tray + SMTC media controls
  (`src/tray.rs`, `src/media_controls.rs`), Linux MPRIS/Wayland
  (`src/mpris.rs`, `wayland-client`), macOS pointer hiding (`objc2`),
  single-instance IPC and `streamtube://` scheme registration
  (`src/links.rs`), `embed-resource` Windows icon, `dirs`-based data paths.
- **External processes:** yt-dlp and FFmpeg are shelled out to for
  downloads (`src/downloads.rs`), and Deno/Node are spawned to solve
  YouTube's JS stream challenges (`src/api/jsc.rs`), with QuickJS
  (`rquickjs`) as fallback. None of that exists on Android (no shell, no
  user-installed binaries); the Kotlin app already solves it differently
  (NewPipeExtractor + `data/net/NewPipeDowngrade.kt`).

Porting would mean rebuilding the player, windowing, input, storage and
process layers — i.e. writing the Android app again, worse. **Keep the
Kotlin app as the Android codebase.** The only Rust↔Kotlin sharing worth
doing is test fixtures (InnerTube JSON samples, SponsorBlock category
lists) copied into `src/test/`.

---

## Phone: current state (verified)

`Android/StreamTube-Android/app/build.gradle.kts`:

- `namespace`/`applicationId` `com.valortube.android`, `minSdk 26`,
  `targetSdk/compileSdk 36`, `versionCode 4`, `versionName 1.2.0`.
- Kotlin 2.2.21, AGP 8.13.2, Gradle 8.14.3, Compose BOM 2025.10.01,
  Media3 1.8.0, Room 2.8.3, Coil 3.3.0, OkHttp 5.2.1, WorkManager 2.10.5
  (`gradle/libs.versions.toml`). Java 17 source level.
- Signing: env vars `ANDROID_KEYSTORE_PATH` / `ANDROID_STORE_PASSWORD` /
  `ANDROID_KEY_ALIAS` / `ANDROID_KEY_PASSWORD`, or an uncommitted
  `keystore/keystore.properties`. CI supplies secrets
  (`.github/workflows/android.yml`).
- Debug builds get `.debug` applicationId suffix — safe to install
  alongside a release build (used for the TV baseline below).
- `splits.abi.isEnable = false`: one universal APK. The only native
  libraries are two small AndroidX ones (`libandroidx.graphics.path.so`,
  `libdatastore_shared_counter.so`) × 4 ABIs, so the APK runs on
  `arm64-v8a`, `armeabi-v7a` and x86 — important for cheap TV/car boxes.

App structure worth reusing for TV/car:

- `AppContainer` (hand-wired DI, application scope): settings, Room DB,
  `YouTubeRepository`, `PlayerManager`, downloads, services, updater.
  Form-factor UI variants should consume this unchanged.
- `ui/Routes.kt`: type-safe serializable routes (`HomeRoute`,
  `SearchRoute`, `ChannelRoute`, …) — TV and car roots can host their own
  `NavHost` over the same graph.
- `data/account/AccountRepository.kt` already implements the **TV sign-in
  device flow** (`tvSignIn`, best-sign-in selection at lines ~94–250) and
  `AccountScreen` exposes a "TV sign-in" entry. On a television the user
  has no convenient keyboard for web sign-in; this flow is the way in.
- `player/PlaybackService.kt`: `MediaSessionService` with a
  `ForwardingPlayer` that routes next/previous to the app queue —
  steering-wheel media buttons and Bluetooth controls already work.
  This is also the seed of any future Android Auto audio support.
- `ui/screens/watch/PlayerSheet.kt` already has a wide layout branch
  (`fullW > 700.dp` → video 62% + details column). On a 1080p TV this
  renders correctly (verified, screenshot in session notes).

### Verified baseline (2026-12-15, this machine)

Environment fixes needed first — both are undocumented upstream:

1. **JDK 21 is mandatory for tests.** Local JDK 17 builds the APK fine,
   but Robolectric's SDK-36 sandbox throws
   `UnsupportedOperationException: Android SDK 36 requires Java 21`.
   CI always used 21. Installed Temurin 21.0.13 via winget and set
   `JAVA_HOME` per shell.
2. **Install the SDK 36 platform** (`android sdk install
   platforms/android-36`; `sdkmanager` is not on PATH here). Build-tools
   36.0.0 was already present.

Commands (from `Android/StreamTube-Android/`):

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
.\gradlew.bat assembleDebug --no-daemon
.\gradlew.bat testDebugUnitTest --no-daemon `
  --tests "com.valortube.android.AppUpdaterTest" `
  --tests "com.valortube.android.LibraryDbTest" `
  --tests "com.valortube.android.LogicTest" `
  --tests "com.valortube.android.NewFeaturesTest" `
  --tests "com.valortube.android.ScreensTest" `
  --tests "com.valortube.android.AccountSyncTest" `
  --tests "com.valortube.android.LiveChatTest" `
  --tests "com.valortube.android.EndScreenTest" --no-daemon
```

Results:

- `assembleDebug` — **BUILD SUCCESSFUL**; `app-debug.apk` ≈ **27.2 MB**,
  `versionName 1.2.0-debug`, `minSdk 26`, universal ABIs.
- Unit tests (the exact CI subset from `android.yml`) — **all pass on
  JDK 21**; 4 Robolectric classes fail on JDK 17 for the reason above
  (9 pure-JVM tests pass on both).
- Installed on the connected **Chromecast (Sabrina), Google TV,
  SDK 34, Leanback feature present, 1920×1080**: launches, Home renders
  and loads the feed; opening a video renders the watch page; end-to-end
  network works from the device.

Baseline TV behaviour of the *phone* UI (evidence for the gap analysis):

- 2-column grid of enormous cards (`GridCells.Adaptive(340.dp)` at TV
  density). Bottom nav spans the full width with 10sp labels.
- D-pad events *do* move Compose focus (cards are `CLICKABLE+FOCUSABLE`),
  but the only feedback is a faint unbounded ripple (36.dp) — effectively
  invisible from 10 feet. No initial-focus guarantee, no focus scaling.
- Long-press menus (video ⋮), pull-to-refresh, swipe gestures
  (brightness/volume, swipe-to-dismiss, Shorts paging), drag seekbar:
  all touch-only concepts; remotes have no equivalent wired up.
- Playback of the tapped video was blocked by YouTube's
  "confirm you're not a bot" wall from this network/IP — a known,
  documented failure mode (README "Known issues"; `PlayerManager
  .friendlyError` maps it). Sign-in avoids it. Expect this on some TV
  IPs; the TV sign-in flow is therefore a Phase-2 requirement, not a
  nicety. (Metadata, thumbnails, comments and live chat worked.)
- Gotcha: a "black screen" on first launch was the Chromecast itself
  asleep (`mWakefulness=Asleep`); `adb shell input keyevent
  KEYCODE_WAKEUP` fixed it. Not an app bug.
- The debug APK is still installed as `com.valortube.android.debug`;
  remove with `adb uninstall com.valortube.android.debug`.

Reproduce on the TV:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell input keyevent KEYCODE_WAKEUP
adb shell am start -n com.valortube.android.debug/com.valortube.android.MainActivity
adb shell input keyevent KEYCODE_DPAD_DOWN   # probe focus movement
```

---

## Google TV / Android TV: gap analysis

Target: remote-only devices (Chromecast with Google TV, Google TV
Streamer, Sony/Samsung/TCL Google TVs). Input is D-pad + Center + Back
(+ voice button). No touch, no hover, viewed from ~10 ft.

| Requirement | Current state | Evidence |
|---|---|---|
| Discoverable on TV launcher | ❌ No `LEANBACK_LAUNCHER`, no banner, no `<uses-feature>` | `AndroidManifest.xml` has only `LAUNCHER`; aapt shows implied `android.hardware.faketouch` (must declare `touchscreen required=false` or TV/Play filtering hides the app) |
| Banner asset (320×180) | ❌ None | `res/` has launcher icons only |
| 10-foot layout | ❌ Phone layout stretched: 56.dp bottom bar, 10sp labels, content to the edges (no 5% overscan-safe padding ≈48dp sides / 27dp top-bottom at 960×540dp) | `StreamTubeRoot.kt`, `VideoCards.kt` |
| Visible D-pad focus | ❌ Default ripple only; no scale/border/glow, no `focusRestorer` | No `onKeyEvent`/`Key.` handlers anywhere in `app/src/main/java` (grep: zero); only 2 `FocusRequester` uses (search/comment text fields) |
| Browse model | ❌ Phone grids + bottom nav | TV wants vertical shelves of horizontal rows (`LazyRow` cards), focus preserved when returning from details |
| Player transport | ❌ Tap/drag/swipe only; seekbar is `detectHorizontalDragGestures` | `ui/screens/watch/PlayerControls.kt`, `Seekbar.kt`. Media keys work via MediaSession. |
| Search | ⚠️ Text field works with TV IME, but no voice search, no D-pad-friendly suggestions row | `ui/screens/search/SearchScreen.kt` |
| Sign-in | ✅ TV device-flow sign-in already implemented | `AccountRepository.tvSignIn`, `AccountScreen` "TV sign-in" |
| Codec defaults | ⚠️ `preferredCodec = "auto"` (no restriction), `qualityWifi = 0` (auto) | `data/prefs/Settings.kt:92-96`, `PlayerManager.applyTrackPreferences()`. On low-end TV boxes an AV1-first preference can force software decode → stutter. Needs capability-based default (see Phase 2). |
| PiP / rotation tricks | ❌ Phone-only (PiP params, orientation listener in `MainActivity.setFullscreen`) | Must be disabled on TV form factor |
| Performance on 2 GB boxes | ⚠️ Full-size thumbnails via Coil; no TV-specific sizing | Acceptable for MVP; revisit if jank on Sabrina-class hardware (2 GB RAM, quad A53) |

Non-goals for TV MVP: Shorts vertical player, downloads manager,
comments posting, picture-in-picture. (Keep the code paths; just don't
surface them in the TV root.)

## Car AI-box: gap analysis

Target: regular Android (typically 11–13, API 30–33), landscape
touchscreen (1280×720 up to 1920×1080), often split-screen with maps.
The phone app *mostly* works here today — this is polish, not a port.

| Requirement | Current state | Evidence |
|---|---|---|
| Landscape layouts | ⚠️ Player has a wide branch; feeds use `Adaptive(340.dp)` grids that do adapt. Rotation-to-fullscreen logic is portrait-phone-shaped (`MainActivity.setFullscreen`, portrait-video heuristics) | `PlayerSheet.kt:169`, `MainActivity.kt:105-131` |
| Touch targets | ❌ Phone sizes (car quality guidelines: ≥64dp targets, ≥24sp primary text, ≥24dp spacing) | Bottom bar 56.dp, labels 10sp (`StreamTubeRoot.kt`) |
| Distraction-simple home | ❌ Full phone UI incl. Shorts, comments, deep settings | Car root should lead with Subscriptions / History / Downloads / playlists and big transport |
| Audio-first driving mode | ❌ `audioOnly` exists as a setting but no driving mode; background playback drops the video track (good) | `PlayerManager` onStop handling; needs a Car-mode default + first-run parked-use notice |
| Steering-wheel / media keys | ✅ Works: `MediaSessionService` + queue-aware next/prev | `PlaybackService.kt` |
| Split-screen | ✅ `resizeableActivity=true`; grids adapt | `AndroidManifest.xml` |

---

## Recommended architecture (phases 1–2)

### Form-factor detection (new, small)

```kotlin
enum class FormFactor { PHONE, TV, CAR_BOX }

fun detectFormFactor(context: Context): FormFactor {
    val um = context.getSystemService(UiModeManager::class.java)
    val pm = context.packageManager
    val isTv = um?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    if (isTv) return FormFactor.TV
    val swDp = context.resources.configuration.smallestScreenWidthDp
    val landscape = context.resources.configuration.orientation ==
        Configuration.ORIENTATION_LANDSCAPE
    val isAuto = pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) // future AAOS
    return if (isAuto || (landscape && swDp >= 600)) FormFactor.CAR_BOX
           else FormFactor.PHONE
}
```

Plus a **manual override** in Settings → General (Auto / Phone / TV / Car):
AI-boxes misreport features often enough that users must be able to force
the right UI. Persist in DataStore next to the other preferences
(`data/prefs/Settings.kt`, `object K`).

`MainActivity.onCreate` computes it once and dispatches:

```kotlin
setContent {
    when (formFactor) {
        FormFactor.TV      -> TvRoot(container, this, links, ...)
        FormFactor.CAR_BOX -> StreamTubeRoot(container, this, links, ..., carMode = true)
        FormFactor.PHONE   -> StreamTubeRoot(container, this, links, ...)
    }
}
```

### TV root (`ui/tv/TvRoot.kt`, new)

- Own `NavHost` over the existing `Routes.kt` destinations; start at a
  shelves home: rows for Continue watching / Subscriptions / Trending
  per chip, built from the same `FeedRepository`/`YouTubeRepository`
  the phone screens use.
- Cards: `androidx.tv:tv-material` `CompactCard`/`ClassicCard` with
  `CardDefaults.scale/border/glow` focus states; `focusGroup()` +
  `focusRestorer { firstItem }` + `saveFocusedChild()` on row selection
  (canonical Compose TV pattern).
- Overscan-safe content padding: 5% (48dp horizontal at 960dp width),
  larger type scale (10-foot), initial focus requested on the first card.
- No bottom navigation bar; sections reached by scrolling rows and a
  top-left menu/search cluster. Back always goes to browse; focus is
  restored to the row/card you left.
- D-pad player surface: reuse `VideoSurface` + `PlayerManager`, add a
  `TvPlayerControls` overlay — Center = play/pause + toggle transport,
  Left/Right = ∓10s seek (repeat while held), Up = focus transport row,
  Down = focus "up next" row, Back = exit fullscreen → details → browse.
  SponsorBlock "ask" prompts become a focusable button, not a toast.
- Search: large field (system TV IME) + voice via `RecognizerIntent`
  when the device supports it; suggestions as a focusable row.

### Car adjustments (inside existing root, gated by `carMode`)

- `LocalSettings`-style flag or a `carMode` param threaded like
  `hooks.isInPictureInPicture`: bigger bottom bar (≥64dp), larger labels,
  enlarge `VideoCard` touch areas, hide Shorts tab and comments entry
  points, default `audioOnly` in the new Car driving mode, first-run
  "video only when parked" dialog.
- Do not fork screens; keep changes to `StreamTubeRoot` chrome,
  `PlayerSheet` wide branch, and settings defaults.

### Manifest + build changes (Phase 2, do not land early)

```xml
<!-- android:banner is REQUIRED for Leanback launcher visibility -->
<uses-feature android:name="android.software.leanback" android:required="false" />
<uses-feature android:name="android.hardware.touchscreen" android:required="false" />
<uses-feature android:name="android.hardware.faketouch" android:required="false" />

<activity android:name=".MainActivity" android:banner="@drawable/tv_banner" ...>
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
    </intent-filter>
    ...
</activity>
```

- `res/drawable/tv_banner.xml` (or PNG) at **320×180**, landscape-safe
  artwork from `assets/logo.png` lineage — needs a designer/source asset,
  add alongside the icon set.
- `gradle/libs.versions.toml`: add `tv-material =
  androidx.tv:tv-material:<current>`; keep `material3` (shared screens).
  (Can coexist with the phone Compose deps; APK size impact is small —
  measure with `assembleRelease`.)
- TV codec default: in `PlayerManager.applyTrackPreferences()`, when
  form factor is TV and the user has not chosen a codec, prefer
  H.264/VP9 unless `MediaCodecList` reports a hardware AV1 decoder;
  cap default quality at 1080p on devices without 4K decode. ExoPlayer
  already has `setEnableDecoderFallback(true)`.

### Updater/release implications (all phases)

- One APK keeps `AppUpdater` working unchanged **except** one landmine:
  `AppUpdater.REPO`/`ALLOWED_REPOS` are hardcoded to
  `Avaneesh-Inamdar/Stream-Tube-Desktop` and
  `StreamTubeProject/Stream-Tube-Desktop`. If releases are published
  from a different repo, users will check the wrong place. Point these
  at the publishing repo before advertising TV/car builds.
- Release flow stays `.github/workflows/android-release.yml`
  (tag `android-v<versionName>` must match `app/build.gradle.kts`).

---

## Phased roadmap

| Phase | Scope | Acceptance criteria | Rough effort |
|---|---|---|---|
| **0. Baseline** (done) | This doc; local JDK 21 + SDK 36; verified `assembleDebug`, CI unit tests, install/run on Sabrina | Commands above pass on a clean machine | — |
| **1. Car-box mode** | Form-factor detection + Settings override; `carMode` chrome (targets/labels, hide Shorts/comments entries, audio-first driving default + parked-use notice); landscape QA at 1280×720 and 1920×1080 | APK sideloads on a 720p landscape device/emulator; media keys skip/pause; video two-pane layout intact; phone UI regression-free (Roborazzi + unit tests green) | 2–4 days |
| **2. TV MVP** | Manifest leanback entries + banner; `TvRoot` shelves home; TV cards with focus states; D-pad player controls; search + voice; TV codec/quality defaults; disable PiP/rotation on TV | App appears in Google TV launcher on Sabrina; fully navigable by remote alone (browse → search → play → seek → back); sign-in via device flow; 1080p playback smooth on Sabrina | 1–3 weeks |
| **3. TV/car hardening** | Sabrina + one cheap 2 GB box + 720p car emulator matrix; Coil thumbnail sizing per form factor; overscan pass; Roborazzi TV previews; CI: add a TV system-image install smoke test | No clipped content at 5% overscan; no ANR/jank on 2 GB box; CI green incl. new previews | ~1 week |
| **4. (optional) Android Auto audio** | `MediaLibraryService` browsing (subscriptions/playlists/downloads) on top of existing `PlaybackService`; Car App Library templates | Audiable browsing/playback in Android Auto; video UI never shown while driving (DD-2) | 1–2 weeks + review |
| **4′. (optional) Automotive OS** | `FEATURE_AUTOMOTIVE` branch, parked-only video gating, deep links | Passes car quality checks for video category | separate project |

Efforts are rough person-day ranges for a developer already familiar
with this codebase, assuming design assets (banner) exist.

### Testing matrix (from Phase 1 on)

| Target | How |
|---|---|
| Phone | Existing unit tests + Roborazzi (`ScreensTest`); manual Pixel-class device |
| Google TV | Connected Sabrina: `adb shell input keyevent KEYCODE_DPAD_*`, `android layout`/`android screen` inspection; TV emulator image (`google_apis` TV) for CI-less runs |
| Car box | Emulator 1280×720 landscape tablet image + `wm size` overrides on Sabrina as a proxy; real AI-box before release |

---

## Risks & open questions

1. **YouTube bot-wall from TV/car IPs** — observed on the baseline run.
   Mitigated by signed-in playback (TV device flow exists). Lean on it;
   do not promise anonymous playback on TVs.
2. **Publishing policy.** Sideloading via GitHub releases (current model)
   avoids Play review. Google Play TV/car programs impose extra content
   and quality reviews, incl. a featured-app bar for Google TV. Decide
   distribution before Phase 3; the single-APK design works for both.
3. **Fire TV is out of scope.** Amazon's fork has no standard Leanback
   launcher; sideloaded leanback apps run, but discovery/remote UX differs.
   Revisit only on demand.
4. **Version drift** between desktop 1.3.0 and Android 1.2.0, and the
   duplicated InnerTube logic, are standing maintenance costs of the
   two-client structure. Shared JSON fixtures in tests reduce surprises.
5. **Car safety.** The car variant must not encourage video watching
   while driving; audio-first default + explicit parked-use notice.
   Do not ship features whose purpose is bypassing driving restrictions.
6. **Cheap-box variance.** `armeabi-v7a`/2 GB Android 11 boxes are the
   worst case for codec and thumbnail performance. The universal APK
   installs there today; smoothness needs the Phase-3 matrix.

---

## Concrete next steps (in order)

1. Bump Android `versionName`/`versionCode` to match desktop 1.3.0
   semantics and fix `AppUpdater` repo constants to the real publishing
   repo (`data/update/AppUpdater.kt:268-270`).
2. Add `FormFactor` detection + Settings override
   (`data/prefs/Settings.kt`, `MainActivity.kt`) — no UI change yet.
3. Phase 1 car chrome behind the flag; test at 720p landscape.
4. Produce `tv_banner` asset (320×180) from `assets/logo.png` art.
5. Add `tv-material` dependency; build `ui/tv/TvRoot.kt` + TV cards;
   wire D-pad player controls over the existing `PlayerManager`.
6. Manifest leanback entries **in the same commit** as the TV root
   becoming usable — never before.
7. TV codec/quality defaults in `PlayerManager.applyTrackPreferences()`.
8. Extend `.github/workflows/android.yml`: keep JDK 21; add
   `assembleRelease` smoke on PRs (unsigned is fine) and, in Phase 3,
   a TV-emulator install/launch job.

---

## Appendix: reference study — ytm-rs (`F:\working\Workspace\ytm-rs`)

Studied 2026-12-15 as a working example of the pattern this document
soft-pedalled ("keep the Kotlin data layer"). Verdict: **the pattern
applies, with one correction** — see the last row of the table.

### How ytm-rs compiles its Rust core for Android

Two-crate workspace under `crates/` (separate from the desktop binary,
which does **not** depend on it):

- **`ytm-core`** — pure-Rust engine (~14.8k LOC, 22 files): copies/adaptations
  of desktop modules (`innertube`, `ytm`, `ytmapi`, `webmusic`, `jsc`,
  `lyrics`, `model`, `art`, `vault`, `sponsorblock`, …) plus a new
  `CoreEngine` facade (`crates/ytm-core/src/lib.rs`) owning a tokio
  runtime, reqwest client and the APIs the UI needs. TLS is
  `rustls-tls` (webpki roots), not desktop's `default-tls`;
  `rquickjs` gets the `bindgen` feature on Android (needs libclang).
- **`ytm-android-ffi`** — UniFFI 0.29 crate (`crate-type = ["cdylib","rlib"]`):
  a global `OnceLock<CoreEngine>`, `Ffi*` mirror records with manual
  `From` mapping (~1.4k LOC of FFI), and synchronous `#[uniffi::export]`
  free functions that `block_on` the core runtime. Kotlin calls them all
  from `Dispatchers.IO` (`YtmRepository`), after `initCore(filesDir,
  cacheDir)` and pre-init setters (`setStartupProxy`, locale, …).

Build pipeline (`android/build-rust.ps1`, mirrored in
`.github/workflows/android-release.yml`):

```powershell
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o android/app/src/main/jniLibs `
  --platform 26 build --manifest-path crates/Cargo.toml -p ytm-android-ffi --release
cargo build --manifest-path crates/Cargo.toml -p ytm-android-ffi   # host, unstripped:
                                             # bindgen cannot read metadata from a stripped .so
cargo run --manifest-path crates/Cargo.toml --bin uniffi-bindgen -- generate `
  --library <lib> --language kotlin --out-dir android/app/src/main/java
.\gradlew.bat :app:assembleRelease    # jniLibs packaged; JNA taken as @aar
```

Verified on this machine: NDK 27.3.13750724 and the three Android rust
targets are already installed; `cargo test --manifest-path
crates/Cargo.toml` → **228 passed, 10 ignored**; prebuilt `.so`s are
8.5 MB (arm64) / 5.5 MB (armv7) / 9.6 MB (x86_64), release APK 28.7 MB
for all three ABIs — comparable to RustTube's current 27.2 MB debug APK.

### How ytm-rs designs the Android app around it

Exactly the shape recommended above, already implemented:

- **One APK, one `MainActivity`, runtime dispatch.**
  `ui/DeviceFormFactor.kt`: `UI_MODE_TYPE_TELEVISION` → Tv, width <600dp
  → Phone, else CarBox (+ `isUltraWideShort` when height <520dp).
  `MainActivity` switches `PhoneApp` / `TvApp` / `CarBoxApp` and handles
  media keys in `dispatchKeyEvent`. Manifest carries leanback +
  touchscreen-not-required + automotive features, `tv_banner.png`,
  `LEANBACK_LAUNCHER`, and even Android Auto metadata
  (`automotive_app_desc.xml`, `MediaLibraryService` in `PlaybackService`).
- **Kotlin still owns playback and UI.** Despite the plan doc proposing
  rodio/Oboe behind a `SimpleBasePlayer`, the shipped code uses Media3
  ExoPlayer (`media/PlaybackService.kt`); Rust resolves stream URLs and
  the Kotlin side plays them. Lesson: don't put the audio engine in Rust.
- **TV specifics worth copying:** `tv-material` dependency, 48dp/27dp
  overscan padding, accent focus borders + scale, `onPreviewKeyEvent`
  keymaps (long-press Center / MENU for context menus), voice search via
  `RecognizerIntent`, QR/LAN handoff for TV sign-in. Their `TvApp.kt` is
  one 4,696-line file — copy the patterns, not the monolith.
- **Process lesson** (`ytm-rs/AGENTS.md`): judge TV performance only from
  the **release** APK on the Chromecast; debug builds run in the ART
  interpreter and give false "lag" diagnoses.

### Can RustTube apply the same pattern?

| Aspect | ytm-rs | RustTube fit |
|---|---|---|
| Core extraction | Copies desktop modules into `ytm-core`; desktop `src/` (114k LOC) does **not** use it | RustTube's candidate surface is smaller: `src/api/` 8.9k LOC + `feed`/`recommend`/`import` ~0.8k. But ytm's approach *moves* duplication (desktop↔core copies drift — e.g. `innertube.rs` 372 LOC desktop vs 592 core), it doesn't remove it. **Do better:** extract `src/api` into a shared crate the desktop binary also depends on, behind a settings-provider trait (68 `crate::store` refs in api/feed/recommend/import). |
| Async model | tokio core + `block_on` in sync UniFFI exports | Easier: RustTube's api is synchronous `ureq`. Keep ureq (rustls feature) and sync exports; no tokio needed. `rquickjs 0.14` is already the same version ytm pins (same `bindgen`+libclang requirement). |
| Stream resolution | Core returns URL + UA (+HLS/adaptive pair); ExoPlayer plays | RustTube needs richer records (formats with codec/size/fps, captions, chapters, storyboards, DASH data — desktop generates the manifest in `player/proxy.rs`). FFI record design is the main cost. `streams.rs` side-effects into `player::proxy`/`shorts_preload` become return values. |
| Platform resets | `login.rs`/`ytdlp.rs`/`node.rs`/tray dropped; WebView cookie handoff; `jsc` QuickJS-only | Same list applies verbatim: yt-dlp/FFmpeg/Deno/Node subprocesses (`downloads.rs`, `api/jsc.rs`) cannot run on Android (app-data `noexec`); browser-session auth (`api/web.rs`) becomes Kotlin WebView → cookie string into core (RustTube Android already has `WebSignInScreen` precedent). Downloads become in-process ranged fetches of core-resolved URLs. |
| Build/CI | cargo-ndk + host unstripped bindgen step + JNA `@aar`; CI job already written | Copy `build-rust.ps1` + the workflow steps almost verbatim. This machine already has NDK 27.3 + targets. RustTube's in-app updater must keep accepting the single-APK asset name. |

**Recommended adoption order** (revises Phase 1/2 above if taken):

1. **Spike (days):** `crates/rusttube-core` with `api/http`+`innertube`+
   `types`+`jsc` (QuickJS-only) + `services`, a `CoreConfig{data_dir,
   proxy, ipv4_only, hl/gl, stream_backend}` injected at init, and one
   exported `resolve_stream(video_id) -> formats`. Prove it on Sabrina
   behind a flag in the existing app, replacing NewPipeExtractor for
   playback only.
2. **Migrate browse data** (home/search/channel/comments/live chat) onto
   core; retire the Kotlin `InnerTube.kt` port incrementally. Desktop and
   Android then share one parser/solvers — fixing the drift noted in
   Risk 4 and giving Android desktop-grade JS-challenge solving (the
   bot-wall seen in the baseline).
3. **TV/Car shells** as planned in Phases 1–2, borrowing ytm's
   `DeviceFormFactor`, overscan/focus/keymap patterns and release-APK
   verification rule.

Costs to accept up front: build complexity (NDK/libclang/cargo-ndk,
generated Kotlin bindings to regenerate on API changes, ~6–10 MB per ABI
in the APK), a verbose FFI surface to maintain, and JNI debugging.
Benefit: one InnerTube/stream implementation instead of three
(desktop Rust, Android Kotlin, NewPipeExtractor).

## Search enhancements (ytm-rs patterns, adapted) — done

Phone/car (`ui/screens/search/SearchScreen.kt`, shared by both shells):
glass pill with mic (voice search) and × clear; "Recent searches" header
with Clear-all and per-item remove (confirm dialog); Top result hero +
Shorts shelf; sectioned results (Videos / Channels / Playlists headers
with "Show all …" switching the filter chip); keyboard dismissed on
submit; "Showing results for …" / clickable "Did you mean: …" lines
(parsed from the Innertube web-search path in `Items.collect`, shown
when present); signed-in scope chips (Everywhere / Your library — local
DB search over history, subscriptions, saved playlists and playlist
videos). "Your uploads" is **not** offered: no data API here exposes the
signed-in channel (`AccountInfo` has no channel id; the desktop search
filters have no uploads scope either). The while-typing hits row is also
skipped — our suggestion endpoints return terms only, no rich hits.

TV (`ui/tv/TvSearch.kt`): recents with Clear history when the field is
empty; submit dismisses the keyboard and lands focus on the first
result (retry loop until the card's own gain confirms, or the user
lands elsewhere); Clear pill appears when the query is non-empty;
grid highlights are driven from the single `focusedItem` source
(`forceFocused`) so a missed blur callback can't wedge a border, and
`onFocusLost` is only honoured after a real gain (onFocusChanged also
fires once on attach with false).

### Root cause found en route (Sabrina-verified)

Programmatic `FocusRequester.requestFocus()` on our TV cards returned
`false` forever. Bisected with probe boxes + logcat: placement in the
chain, lazy vs non-lazy containers, focus groups and restorers were
all innocent — the requester only grants when it sits before an
**explicit `.focusable()`** element; in front of `clickable`'s implicit
focusable it never grants on this Compose version. Fix: `.focusable()`
before `.clickable()` in TvCard/TvShortCard/TvRowCard and the TV search
result rows (comments in TvCards.kt/TvSearch.kt). Also hardened
`VideoSurface` (`isFocusable = false` on the PlayerView + surface view)
so a hover-preview AndroidView can never steal card focus.

Verified on devices (debug builds — functional checks only, per the
release-performance rule): Sabrina TV (submit → land on first result →
RIGHT moves border+preview → CENTER plays; playlist first-result too),
SM-G998B car (recents/Clear/×, Top result, Videos section), AVD phone
portrait (Top result, Videos header, Videos-chip filter switch).
CI unit subset incl. ScreensTest passes.

## Landscape player + live chat — done

Landscape (wide) watch page: the comments/chat panel docked under the
video was starved (~20dp list viewport: header + sort chips + composer
ate the panel height), so comments were effectively invisible after
exiting fullscreen. Fixes: wide video height cap 0.62 → 0.45 of screen
height; compact PanelScaffold for the docked panel (no drag-handle
strip); compact comments drop the composer and slim the chips; compact
chat drops the Top/Live chips row and (signed-out) the sign-in row, so
the message list keeps the height. Fullscreen side panel and portrait
overlay keep the full chrome.

Opening a video while already landscape now starts fullscreen
(`PlayerSheet`'s `autoFullscreenOnOpen`, gated by the existing
rotate-to-fullscreen setting on both shells; the phone shell's rotate
effect also re-keys on `hasPlayer`). Entering fullscreen on a live
stream auto-opens the chat side panel (manual close sticks for that
entry). Live chat verified end-to-end on the AVD with the lofi radio
live stream: side panel auto-open with polling messages in fullscreen,
docked panel with messages + input on the wide page, and the
LiveChatTeaser in WatchDetails. CI unit subset incl. ScreensTest and
LiveChatTest passes.

Fourth fix while testing that flow: `MainActivity.setFullscreen(false)`
applied its USER_PORTRAIT lock on every form factor. On a car box
(fixed landscape, sensor never "upright") exiting fullscreen flipped
the config portrait→phone shell→landscape→car shell, and the fresh car
sheet state re-fired auto-fullscreen-on-open — an endless rotation loop
that made the wide page/home unreachable (logcat-confirmed port/land
config flap). The portrait lock is now gated to the Phone form factor
(`detectFormFactor` + the settings override); car/TV simply go back to
UNSPECIFIED. Verified on SM-G998B: fullscreen → down/BACK → stable
landscape wide page, mini collapse/expand, Home reachable.

TV fixes (same verification session): drawer DOWN collapsed the panel
because focus transfers inside it report a transient
`hasFocus=false` (outgoing item loses before incoming gains) — the
close is now debounced 200ms and only fires if focus stays out.
First Center press on shelf cards was eaten downstream (shelves,
preview surfaces), needing a second press — cards and every custom
clickable TV surface now activate Center in the preview phase
(`tvActivateOnCenter`, TvFocus.kt); the shelf `focusRestorer` was also
removed (its preview handling ate presses; shell landing covers
return-focus). TvPlayer gained a real control-focus model: Center on
the video toggles play and moves focus into the controls (pause →
seekbar, resume → video root for auto-hide), Up/Down switch rows
(via a `pendingFocus` flag consumed by an effect — grants issued inside
key handlers get dropped, same lesson as search landing), Back first
hides the controls, second exits. The paused info panel is now a
bounded scroll region above a fixed seekbar/transport block (it used
to push them off-screen). Missing phone parity added: autoplay switch,
actions row while playing (Like/Dislike/Comments-or-Live-chat/Save/
Download/Audio-only/Share/Queue), SponsorBlock skip pill, settings
root menu (Quality/Speed/Captions/Audio/Sleep/Zoom/Loop/Audio-only/
Stats), queue and live-chat side panels. Note: the MENU key is
intercepted by Google TV's system UI, so the gear button is the
settings entry point on Sabrina.

TV Home gained the desktop/phone category chips (All, Recently
uploaded, Music, Gaming, News, Sports, Live, Fashion & Beauty,
Learning, Podcasts, Movies & trailers). All keeps the shelf stack;
other chips swap in that category's shelves. Kiosk chips reuse the
phone feeds; News/Sports/Fashion/Learning use the desktop's EXPLORE
channel list via a new `YouTubeWeb.exploreShelves` (browse → titled
shelves, flat fallback). The same four categories were added to the
phone Home tabs (`HomeTab.ExploreTopic`). Verified on Sabrina
(Sports explore shelves load with real content) and on SM/AVD homes.
