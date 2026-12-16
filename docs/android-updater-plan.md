# Android in-app updater — implementation plan

**Status:** Draft for review · **Date:** 2026-12-16 · **Scope:** `Android/StreamTube-Android` + release CI

This plan restores the in-app APK updater that shipped in the original Android
app (`cd470b7`, `com.streamtube.app.data.update.AppUpdater`) in the current
`com.valortube.android` build, points it at the renamed repository, and moves
release signing onto a dedicated key.

It is a plan only — nothing below is implemented yet.

---

## 1. Context

### What existed

The original app had a self-contained updater (no third-party library):

| Piece | Location at `cd470b7` (pre-rename) |
| --- | --- |
| State machine, GitHub fetch, download, verify, install | `…/com/streamtube/app/data/update/AppUpdater.kt` (312 lines) |
| JVM tests | `…/com/streamtube/app/AppUpdaterTest.kt` |
| Wiring | `AppContainer.kt:39`, `StreamTubeRoot.kt:133-140`, `StreamTubeRoot.kt:383-465` |
| Settings | `SettingsScreen.kt:432-500`, `Settings.kt` (`checkUpdates`, `deleteApkAfterInstall`) |
| Manifest / resources | `REQUEST_INSTALL_PACKAGES`, `FileProvider` `${applicationId}.files`, `file_paths.xml` → `updates/` |
| Release CI | `.github/workflows/android-release.yml` |

How it worked:

1. `GET https://api.github.com/repos/<repo>/releases?per_page=15`.
2. Skip drafts; take the first `.apk` asset whose `browser_download_url` is on
   an allowlisted `https://github.com/<repo>/releases/download/` prefix.
3. Version from the APK filename (`StreamTube-Android-1.2.3-beta.1.apk`), else
   the tag; compare with a 5-part comparator (`major.minor.patch.stage.preNum`,
   stable > rc > beta > alpha) against `BuildConfig.VERSION_NAME`.
4. SHA-256 from the GitHub asset `digest` field or from the release’s
   `SHA256SUMS.txt`; **refuse the update when no checksum exists**.
5. Stream the APK to `filesDir/updates/`, hash while writing, verify size and
   digest (delete on mismatch), publish progress through a `StateFlow`.
6. Install with `REQUEST_INSTALL_PACKAGES` + the per-app “install unknown apps”
   screen, then `FileProvider` URI → `ACTION_VIEW`
   (`application/vnd.android.package-archive`).
7. Clean the download on the next start when `deleteApkAfterInstall` is on.
8. Release workflow: tag `android-v*`, tag must equal `versionName`, signed APK
   renamed `StreamTube-Android-<version>.apk`, `SHA256SUMS.txt`, provenance
   attestation, `gh release create`.

### Verified facts about the current tree

| Fact | Source |
| --- | --- |
| Repository renamed **`thanhhungtn1/RustTubeAndroid` → `thanhhungtn1/ValorTube`** | GitHub API: `301` → `full_name: "thanhhungtn1/ValorTube"` |
| The renamed repo currently has **0 releases** | `GET /repos/thanhhungtn1/ValorTube/releases` → `[]` |
| The package rename (`a6c7add`) stripped the updater | no `data/update/`, no `updater` in `AppContainer` |
| `README.md` + local remote still reference old slugs | `README.md` links `amitskr/RustTube` & `Avaneesh-Inamdar/Stream-Tube-Desktop`; `origin` is `thanhhungtn1/RustTubeAndroid.git` |
| `Settings.kt:160` has an empty `// Updates` marker | current tree |
| About screen has no Updates group | `SettingsScreen.kt:436` |
| Manifest has no `REQUEST_INSTALL_PACKAGES` | current `AndroidManifest.xml` |
| `FileProvider` + scoped paths exist | `AndroidManifest.xml:98-106`, `file_paths.xml` |
| Release CI still publishes `StreamTube-Android-<version>.apk` | `.github/workflows/android.yml:74-80` |
| App identity | `com.valortube.android`, `versionName 1.2.0`, `versionCode 4`, minSdk 26, target/compile 36 |
| Label | `@string/app_name` = `Valor Tube` |
| Toolchain | AGP 8.13.2, Kotlin 2.2.21, OkHttp 5.2.1, kotlinx-serialization 1.9.0, Compose BOM 2025.10.01 |

Because there are no published releases, **now is the cheapest point to change
the signing key**: there is no installed public user base to break.

### Skills to load before editing (repo `AGENTS.md`)

| Phase | Skill |
| --- | --- |
| Manifest, install intent, receiver | `android-intent-security` |
| Permissions, provider, install flow | `android-permissions-security` |
| Release/R8 config | `r8-analyzer` |
| Tests | `testing-setup` |
| Compose dialog, state hoisting | `jetpack-compose-performance` |
| TV focus / D-pad | `leanback-to-compose-tv-migration`, `adaptive` |
| Car shell | `android-for-cars-parked-apps` |

---

## 2. Decisions (proposed — please confirm)

| # | Decision | Proposed |
| --- | --- | --- |
| D1 | Signing key | **New** dedicated key `valor-release.jks`, alias `valortube`; do not reuse `keystore/release-local.keystore` |
| D2 | Update source | `thanhhungtn1/ValorTube`, injected at build time so future renames need no code change (no legacy `RustTubeAndroid` fallback) |
| D3 | Next version | `1.3.0`, `versionCode 10300` (derived from the version name) |
| D4 | Prereleases | **Not** offered by default (the original offered them) |
| D5 | Automatic checks | Enabled by default (`checkUpdates = true`), at most once per 6 h; never in debug builds; deferred past first-launch location prompt; manual check always available |
| D6 | Artifact name | Keep `StreamTube-Android-<version>.apk` (rename to `ValorTube-…` is cosmetic and can be a follow-up) |
| D7 | Key-rotation lineage | **Not** used (v3 lineage only helps Android 9+; there is nothing shipped to migrate) |

**Resolved / open questions**

1. **Open:** Is any APK signed with `release-local.keystore` installed on a device you
   cannot uninstall (e.g. a TV you do not control)? If not, D1 has no cost.
2. **Resolved — No:** Do not keep `thanhhungtn1/RustTubeAndroid` as an extra
   download prefix. Zero releases exist there, and GitHub only redirects a
   renamed slug until another repository takes the old name.
3. **Resolved — Auto-check on startup (deferred):** Keep `checkUpdates = true`
   on first launch so users do not have to discover the manual button, but defer
   the startup check by a few seconds (and skip while the first-launch location
   permission prompt is pending) so dialogs never collide.

---

## 3. Phase 0 — Signing key

### 3.1 Create the key

```powershell
cd Android/StreamTube-Android
keytool -genkeypair -v `
  -keystore keystore/valor-release.jks `
  -alias valortube `
  -keyalg RSA -keysize 4096 -validity 10000 `
  -dname "CN=Valor Tube, O=thanhhungtn1, C=VN"
```

Record the certificate fingerprints; they are used by CI and documented in the
release notes:

```powershell
keytool -list -v -keystore keystore/valor-release.jks -alias valortube
# Certificate fingerprints: SHA256: …
```

### 3.2 Handling rules

- `keystore/` is gitignored (`.gitignore`). Keep **two copies outside the repo**
  (password manager attachment + offline disk) and the passwords in a password
  manager. A lost key permanently blocks in-place updates.
- Update `keystore/keystore.properties` (local, gitignored):

  ```properties
  storeFile=keystore/valor-release.jks
  storePassword=…
  keyAlias=valortube
  keyPassword=…
  ```

  Env vars `ANDROID_KEYSTORE_PATH` / `ANDROID_STORE_PASSWORD` /
  `ANDROID_KEY_ALIAS` / `ANDROID_KEY_PASSWORD` take precedence when set.
- Delete `keystore/release-local.keystore` only after the last device holding
  an old-key build is wiped.
- **Do not** change `applicationId` to work around the key change: that creates
  a second app and abandons the installed app’s data.
- Any device with a build signed by the old key needs **one uninstall** before
  installing the first new-key release. Android enforces signer equality in the
  installer; the app cannot bypass it.

### 3.3 Migration note

No releases exist on `thanhhungtn1/ValorTube`, so the only affected installs are
local test builds. If any were shared, the release notes must say “uninstall
once, then install 1.3.0”.

---

## 4. Phase 1 — Build config: repo, version, rename-proofing

### 4.1 Repo slug as a build input

`app/build.gradle.kts`, above `android {}`:

```kotlin
val appVersion = "1.3.0"
val appVersionCode = appVersion.substringBefore('-').split('.')
    .let { p ->
        (p.getOrNull(0)?.toIntOrNull() ?: 0) * 10_000 +
        (p.getOrNull(1)?.toIntOrNull() ?: 0) * 100 +
        (p.getOrNull(2)?.toIntOrNull() ?: 0)
    }

val updateRepo = (findProperty("updateRepo") as String?)
    ?.takeIf { it.matches(Regex("""[\w.-]+/[\w.-]+""")) }
    ?: "thanhhungtn1/ValorTube"
```

> Note: `substringBefore('-')` assumes stable `X.Y.Z` releases only — if
> prereleases (`1.3.0-beta.1` → `1.3.0`) are ever shipped, reserve a trailing
> prerelease slot (e.g. `major * 1_000_000 + minor * 10_000 + patch * 100 + preOffset`,
> with `+99` for stable) so stable always outranks prereleases in `versionCode`.

In `defaultConfig`:

```kotlin
versionCode = appVersionCode        // 10300, greater than the current 4
versionName = appVersion
buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
```

`buildConfig = true` is already enabled.

CI passes the current slug explicitly:

```bash
./gradlew assembleRelease -PupdateRepo="$GITHUB_REPOSITORY"
```

`github.repository` in a reusable workflow resolves to the caller’s repository,
so a future rename needs no code change. The fallback keeps local builds
working.

### 4.2 Fix the release tag check

Both workflows currently do:

```bash
version=$(grep -m1 'versionName' app/build.gradle.kts | cut -d'"' -f2)
```

With `versionName = appVersion` this returns the literal `appVersion`. Change to:

```bash
version=$(grep -m1 '^val appVersion' app/build.gradle.kts | cut -d'"' -f2)
```

### 4.3 Repo-name references

- `README.md` links: explicitly update the Android release / project links from
  `Avaneesh-Inamdar/Stream-Tube-Desktop` and `amitskr/RustTube` to
  `thanhhungtn1/ValorTube` (those upstream slugs do not redirect here), and point
  the local `origin` remote at `thanhhungtn1/ValorTube.git`.
- Updater URLs and the download allowlist derive solely from
  `BuildConfig.UPDATE_REPO` (no legacy `RustTubeAndroid` fallback per §2).

---

## 5. Phase 2 — Updater module

New package `app/src/main/java/com/valortube/android/data/update/`:

| File | Responsibility |
| --- | --- |
| `AppRelease.kt` | `AppRelease`, `UpdateState`, `InstallResult` |
| `UpdateSource.kt` | `interface UpdateSource` + `GitHubUpdateSource` |
| `UpdateInstaller.kt` | `interface UpdateInstaller` + `AndroidUpdateInstaller` |
| `AppUpdater.kt` | State machine, throttled check, download, cleanup |
| `InstallReceiver.kt` | `MY_PACKAGE_REPLACED` cleanup |

The interfaces keep network and `Context` out of the state machine so it can be
unit-tested without Robolectric.

### 5.1 Check

- Endpoint: `https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=15`
- Headers: `Accept: application/vnd.github+json`,
  `User-Agent: Http.BROWSER_UA` (GitHub rejects requests without one).
- Parse with `Json { ignoreUnknownKeys = true }`; skip `draft`.
- Asset filters:
  - name ends with `.apk`;
  - no `/`, `\`, leading `.`;
  - `browser_download_url` starts with
    `https://github.com/${BuildConfig.UPDATE_REPO}/releases/download/`.
- Version: filename regex
  `(\d+\.\d+\.\d+(?:-[A-Za-z0-9.]+)?)`, else tag minus `v`.
- Checksum: **non-nullable** `AppRelease.sha256: String`. Extract from asset
  `digest` (`sha256:…`) or `SHA256SUMS.txt` (validating `[0-9a-f]{64}` in both
  paths — the original `fetchSha256FromSums` only checked length 64); **reject
  and skip the release at parse time** if no valid checksum exists so we never
  download an unverified APK. Same comparator and `android-*` tie-break as the
  original.
- Skip `prerelease == true` unless D4 changes.
- Automatic checks are throttled (persist `lastUpdateCheck` ms, 6 h) and skipped
  when `BuildConfig.DEBUG`.

### 5.2 Download

- `Http.mediaClient` (already proxy- and IPv4-aware via `NetworkOptions`).
- Target `cacheDir/updates/<asset name>` (automatically excluded from cloud
  backup and device-to-device transfer, and OS-reclaimable; alternatively keep
  `filesDir/updates/` and exclude `updates/` in `data_extraction_rules.xml`'s
  `<device-transfer>`). Reject path separators in the name and clear the folder
  before starting.
- Stream into `<asset name>.tmp`, hash while writing, verify size and SHA-256
  digest, and atomically rename to `<asset name>` only on match (delete `.tmp` on
  failure); publish progress in `UpdateState.Downloading`.
- Support cancellation via the active coroutine `Job` and OkHttp `Call.cancel()`
  so the user can abort an in-progress download.
- No WorkManager: a user-initiated download that dies with the process is
  acceptable; background downloads would need a foreground service.

### 5.3 Install

1. **Pre-flight the APK** (new hardening):
   - `getPackageArchiveInfo` → non-null `PackageInfo` (`InstallResult.CorruptApk`
     otherwise);
   - `packageName == BuildConfig.APPLICATION_ID` (`InstallResult.WrongPackage`);
   - `PackageInfoCompat.getLongVersionCode(info) >` installed app’s
     `longVersionCode` (`InstallResult.VersionDowngrade`);
   - signer SHA-256 set equals the running app’s signer set: on API 28+ use
     `GET_SIGNING_CERTIFICATES` and compare the full `apkContentsSigners` set
     (handling `hasMultipleSigners()`), and on API 26–27 use `GET_SIGNATURES`
     with a null-safe `packageInfo.signatures ?: emptyArray()` guard (`InstallResult.WrongSigner`).
   - Any pre-flight failure deletes the downloaded APK immediately and surfaces
     a clear message instead of an opaque installer error. (Note: in `debug`
     builds with `applicationIdSuffix = ".debug"`, a manual check sees release
     APKs as newer and cleanly hits `WrongPackage`.)
2. `canRequestPackageInstalls()`:
   - false → open `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` for the package;
     catch `ActivityNotFoundException` (some TV/car builds) and fall back to
     `ACTION_APPLICATION_DETAILS_SETTINGS`;
   - return `InstallResult.NeedsPermission`.
3. Install intent:

   ```kotlin
   val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
   Intent(Intent.ACTION_VIEW).apply {
       setDataAndType(uri, "application/vnd.android.package-archive")
       clipData = ClipData.newRawUri("", uri)
       addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
   }
   ```

4. `ActivityNotFoundException` → `InstallResult.NoHandler`; offer open-in-files
   or a `PackageInstaller` session fallback.

### 5.4 Lifecycle

- `cleanupDownloadedApks()` at startup when `deleteApkAfterInstall` is on.
- `InstallReceiver` (`MY_PACKAGE_REPLACED`, `exported="false"`) deletes the
  downloaded APK right after an update, reading `deleteApkAfterInstall` from
  `(context.applicationContext as StreamTubeApp).container.settings` (never a
  second `DataStore` instance) and finishing `goAsync()` inside a `try/finally`
  after the `Dispatchers.IO` delete.
- Track a one-shot `pendingPermissionRetry` flag, set **only** when
  `launchInstaller` returns `InstallResult.NeedsPermission`. On `ON_RESUME`,
  consume/clear the flag immediately and retry `launchInstaller` **only** if
  `canRequestPackageInstalls()` is now `true` (prevents infinite Settings loops
  when the user declines permission and avoids re-opening the installer if the
  user tapped Cancel).
- Always require explicit user confirmation; Android forbids silent installs.

### 5.5 Security constraints

- Provider stays `exported="false"`, `grantUriPermissions="true"`, with a
  scoped `<cache-path path="updates/">` (or `<files-path path="updates/">` +
  device-transfer exclusion); no wildcard `pathPrefix`.
- Receiver is not exported; `MY_PACKAGE_REPLACED` is a protected broadcast.
- No nested intents, no `PendingIntent`, no untrusted input reaches the URL or
  file path.
- Only `REQUEST_INSTALL_PACKAGES` is added; no storage permissions.
- HTTPS-only is already enforced by
  `android:usesCleartextTraffic="false"` + the system-CA network config.

---

## 6. Phase 3 — UI (phone, TV, car)

### 6.1 Shared host above the shell dispatch

`StreamTubeRoot.kt:158-166` returns early for TV and car, which is why the
original updater never ran there. Insert a host **before** the early returns:

```kotlin
CompositionLocalProvider(LocalFormFactor provides formFactor) {
    UpdateHost(container, hooks)             // Dialog window, no layout impact
    if (formFactor == FormFactor.Tv) { TvApp(…); return@CompositionLocalProvider }
    if (formFactor == FormFactor.CarBox) { CarBoxApp(…); return@CompositionLocalProvider }
    // existing phone shell unchanged
}
```

`UpdateHost(container, hooks)` owns the `collectAsState` calls, the startup
check, `ON_RESUME` permission-return retry, and the dialog:

- **No shell locals:** `LocalSettings` and `LocalActions` are provided inside
  each shell (below `UpdateHost`), so `UpdateHost` must read
  `container.settings.settings.collectAsState()` directly.
- **No PiP / location-prompt collisions:** suppress auto-showing the dialog
  while `hooks.isInPictureInPicture` is `true`, and defer the automatic startup
  check by a few seconds (skipping if `!settings.locationAsked &&
  settings.region.isBlank()`) so it does not collide with the first-launch
  location prompt.
- **Scoped recomposition:** because `UpdateHost` is its own composable call
  site, download-progress ticks recompose only the dialog, not the shells.

### 6.2 Dialog

Port `AppUpdateDialog` from `cd470b7`:

- title / release notes (inside a `verticalScroll(rememberScrollState())` body so
  notes + checkbox fit on ultra-short car displays where `screenHeightDp < 520`) /
  progress bar / error / Retry / Install / Cancel (during `Downloading`) /
  “Update later”;
- “Delete APK after installation” as a single D-pad focus stop matching
  `ToggleRow`: put `focusable()`, focus highlight, `tvActivateOnCenter`, and
  `clickable(role = Role.Checkbox)` on the row, and pass `onCheckedChange = null`
  to `Checkbox` (avoids nested focus stops on TV);
- apply `tvActivateOnCenter` + visible focus styling to all dialog action
  buttons (`Update`, `Install`, `Retry`, `Cancel`, `Update later`), and enforce
  `Modifier.heightIn(min = 56.dp)` on buttons when
  `LocalFormFactor.current == FormFactor.CarBox`;
- match the current app’s hardcoded-English style (or add strings to
  `strings.xml`).

### 6.3 Settings → About

`SettingsScreen.kt:436` `aboutItems()`, before “Built with”:

```kotlin
PrefItem.Group("Updates"),
PrefItem.Custom("App updates", "check update") { UpdateStatusRow(e) },
PrefItem.Toggle("Check for updates at startup", …, s.checkUpdates) { e.set(K.checkUpdates, it) },
PrefItem.Toggle("Delete APK after installation", …, s.deleteApkAfterInstall) { e.set(K.deleteApkAfterInstall, it) },
```

Build `UpdateStatusRow` on `BaseRow` (or apply matching TV focus highlight +
`tvActivateOnCenter`) rather than a raw `Row` + `TextButton`, so the row is
D-pad focusable and activatable on TV. Also add `"update"` / `"delete apk"` icon
rules in `SettingIcons.kt` so the new rows do not fall back to the generic icon.
`SettingsScreen` is shared by all shells, so these rows appear on phone, TV and
car.

### 6.4 Preferences

`Settings.kt:160` (the empty `// Updates` marker):

```kotlin
val checkUpdates: Boolean = true,
val deleteApkAfterInstall: Boolean = true,
val lastUpdateCheck: Long = 0L,
```

plus `K.checkUpdates`, `K.deleteApkAfterInstall`, `K.lastUpdateCheck` keys and
the three `toSettings()` mappings (originals for the two booleans are in `cd470b7`).
Exclude `last_update_check` in `FullBackup` (`Backup.kt`) so restoring a backup
from another device does not suppress update checks.

### 6.5 Container

`AppContainer.kt`:

```kotlin
val updater = com.valortube.android.data.update.AppUpdater(context, scope, settings)
```

### 6.6 TV and car checks

- TV: D-pad focus order, dialog buttons reachable, no touch-only row; test on a
  **release** build, never a debuggable one.
- Car: 56dp+ targets, dialog fits the car shell, Back dismisses.
- Verify the About row and the dialog on all three shells.

---

## 7. Phase 4 — Manifest and resources

`AndroidManifest.xml`:

```xml
<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />

<receiver android:name=".data.update.InstallReceiver" android:exported="false">
    <intent-filter>
        <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
    </intent-filter>
</receiver>
```

`res/xml/file_paths.xml`:

```xml
<cache-path name="updates" path="updates/" />
```

(Using `cacheDir/updates/` keeps downloaded APKs out of cloud backup and
device-to-device transfer automatically; if `filesDir/updates/` is used instead,
use `<files-path name="updates" path="updates/" />` and add
`<exclude domain="file" path="updates/" />` under `<device-transfer>` in
`res/xml/data_extraction_rules.xml`.)

The existing `FileProvider` block (lines 98-106) is already correct. No new
exported components, no `QUERY_ALL_PACKAGES`, no storage permissions.

The PR must include the `android-intent-security` / `android-permissions-security`
“Security hardening and alignment update” summary (area, impact, files,
implementation, diff, verification).

---

## 8. Phase 5 — Tests

Under `app/src/test/java/com/valortube/android/`:

**`AppUpdaterTest.kt`** — pure JVM:

- `extractApkVersion`, `isNewer`, `compareVersions` (ported cases);
- release parsing from fixtures: draft skipped, `.apk` only, allowlist enforced,
  `digest` vs `SHA256SUMS.txt` (including invalid hex rejected), missing
  checksum rejected at parse time, prerelease policy;
- state machine with fake `UpdateSource` / `UpdateInstaller`: UpToDate,
  Available, Downloading + cancellation, checksum mismatch, `WrongPackage`,
  `VersionDowngrade`, `CorruptApk`, `WrongSigner`, `NeedsPermission` +
  one-shot `pendingPermissionRetry` gating, `NoHandler`.

**`UpdateDialogTest.kt`** — Robolectric + Compose (follow `ScreensTest`):

- Available → notes + Update;
- Downloading → not dismissible + progress + Cancel;
- Error → Retry;
- optional Roborazzi screenshot of the About “Updates” row.

Add both classes to the `android.yml` `--tests` list. Tests need JDK 21 and SDK
platform 36, per `AGENTS.md`.

---

## 9. Phase 6 — CI and release pipeline

### 9.1 Secrets on `thanhhungtn1/ValorTube`

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | base64 of `valor-release.jks` |
| `ANDROID_STORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | `valortube` |
| `ANDROID_KEY_PASSWORD` | key password |
| `ANDROID_CERT_SHA256` (new, **required** for release CI) | certificate SHA-256 digest (e.g. from `apksigner verify --print-certs`) |

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("Android\StreamTube-Android\keystore\valor-release.jks")) | Set-Clipboard
```

(`gh` is not installed on the current machine; use the GitHub web UI or install
the CLI.)

### 9.2 `android.yml`

> **Sequencing:** `android.yml` runs the keystore decode and release APK steps
> on every `push` to `main` (`if: github.event_name != 'pull_request'`). Configure
> all five GitHub secrets **before** merging these CI enforcement changes, or
> `main` pushes will fail.

1. Fail loudly when a release build has no keystore:

   ```bash
   if [ -z "$ANDROID_KEYSTORE_PATH" ]; then
     echo "::error::release build without a signing keystore"; exit 1
   fi
   ```

2. Build with `-PupdateRepo="$GITHUB_REPOSITORY"`.
3. Pin the certificate — require `ANDROID_CERT_SHA256` to be non-empty (an
   empty string causes `grep -qi ""` to silently pass) and strip colons so
   either `keytool` (`AA:BB:...`) or `apksigner` (`aabb...`) format works:

   ```bash
   expected=$(printf '%s' "$ANDROID_CERT_SHA256" | tr -d ':' | tr '[:upper:]' '[:lower:]')
   if [ -z "$expected" ]; then
     echo "::error::ANDROID_CERT_SHA256 secret is empty"; exit 1
   fi
   "$apksigner" verify --print-certs dist/*.apk | tr '[:upper:]' '[:lower:]' | grep -qF "$expected"
   ```

4. Add `AppUpdaterTest` / `UpdateDialogTest` to `testDebugUnitTest --tests …`.

### 9.3 `android-release.yml`

- Keep the `android-v*` + `versionName` gate (fix the grep — §4.2).
- Add a concrete **versionCode guard**: compute `appVersionCode` from
  `appVersion`, assert `> 4` (legacy manual `versionCode`), and assert it is
  strictly greater than the highest `versionCode` derived from existing
  `android-v*` git tags. This prevents “downloads fine, fails with
  `INSTALL_FAILED_VERSION_DOWNGRADE`”.
- Update the release title from `Stream Tube for Android $VERSION` to
  `Valor Tube for Android $VERSION`.
- `GH_REPO: ${{ github.repository }}` is already rename-proof; keep it.
- First release: `git tag android-v1.3.0 && git push origin android-v1.3.0`.

### 9.4 R8 / APK size

No new dependencies and no reflection in the new code (manual `JsonObject`
parsing; manifest-declared receiver is kept automatically), so no new keep
rules. AGP 8.13 makes the `r8-analyzer` full analysis the heavier Path B and it
is not warranted for this change; verify with `assembleRelease` and an
on-device smoke test instead, since R8 only applies to release.

---

## 10. Phase 7 — Verification matrix

| Check | How |
| --- | --- |
| Unit tests | `gradlew testDebugUnitTest --tests "com.valortube.android.AppUpdaterTest"` (+ the existing CI subset), JDK 21 |
| Rust core | `cargo test --manifest-path crates/Cargo.toml -p rusttube-core` |
| Signed release | `gradlew assembleRelease`; `apksigner verify --print-certs`; digest matches `keytool` |
| No debug-key APK | CI `--print-certs` grep; local `keytool -printcert -jarfile` |
| Phone E2E | Install 1.3.0 → publish 1.3.1 → prompt → download → grant unknown sources → install → version 1.3.1 |
| TV E2E | Same with `KEYCODE_WAKEUP`, D-pad only, **release** build |
| Car E2E | Dialog fits, 56dp targets, Back dismisses |
| No network | Error + Retry |
| Bad checksum | Unit test (optionally a throwaway test release) |
| Wrong signer | Pre-flight returns `WrongSigner` |
| Debug build | No automatic prompt |
| GitHub rate limit | 403 fixture → clear message |

Device steps follow `AGENTS.md`: `adb install -r`, leanback intent, screenshots
and layout dumps.

---

## 11. Phase 8 — Rollout

1. Generate `valor-release.jks` (§3.1) and add all five GitHub secrets
   (`ANDROID_KEYSTORE_BASE64`, `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
   `ANDROID_KEY_PASSWORD`, `ANDROID_CERT_SHA256`) on `thanhhungtn1/ValorTube`
   before merging CI enforcement (§9.2).
2. Land code + Gradle + CI changes; verify a local release is signed with the
   new key and `main` CI passes cert pinning.
3. Publish `android-v1.3.0` (first release on `thanhhungtn1/ValorTube`).
4. Install on phone/TV/car. Devices with an old-key build: uninstall once.
5. Bump to `1.3.1` (versionCode 10301), publish `android-v1.3.1`, and verify the
   in-app prompt → download → install from a 1.3.0 install.
6. Update `Android/RELEASE_NOTES.md` heading to `Valor Tube for Android` and
   document: new signing key, one-time reinstall if coming from a pre-1.3.0
   build, and updates now coming from `thanhhungtn1/ValorTube`.
7. Keep `valor-release.jks` backed up indefinitely; delete `release-local.keystore`
   when no device needs it.
8. If the app ever ships on Play, remove the updater (or move to Play Core):
   `REQUEST_INSTALL_PACKAGES` is restricted there and self-update conflicts with
   the Play policy.

---

## 12. Risks and non-goals

**Risks**

- **Key loss** → no more in-place updates. Mitigation: two offline backups.
- **Key change** → one uninstall for any old-key install (none public today).
- **GitHub API limits** (60/h per IP unauthenticated) → throttle automatic
  checks and keep a manual button with a clear error message.
- **OEM/TV installer missing** for `application/vnd.android.package-archive` →
  `NoHandler` result with fallback.
- **Missing checksum** on a future release → updater refuses by design.
- **VersionCode regressions** → CI guard.

**Non-goals**

- Background/silent updates (Android forbids silent installs without device
  owner privileges).
- Play Store distribution (different update mechanism).
- Delta/patch updates.
- Signing-key rotation lineage (v3, Android 9+ only, not needed with zero
  releases).

---

## 13. Definition of done

- [ ] `AppUpdater` + `UpdateSource` + `UpdateInstaller` + `InstallReceiver`
      exist in `com.valortube.android.data.update`, pointed at
      `BuildConfig.UPDATE_REPO`.
- [ ] `UpdateHost` renders on phone, TV and car; About has the Updates group.
- [ ] `REQUEST_INSTALL_PACKAGES`, receiver and `updates/` FileProvider path
      (`cacheDir/updates/`, or `filesDir/updates/` with device-transfer exclusion)
      are in the manifest/resources; no wildcard grants.
- [ ] `AppUpdaterTest` + `UpdateDialogTest` pass in the `android.yml` subset.
- [ ] `assembleRelease` is signed with `valor-release.jks`; CI pins the cert
      with non-empty `ANDROID_CERT_SHA256`.
- [ ] `android-v1.3.0` published with `SHA256SUMS.txt`; 1.3.1 E2E update works on
      phone, TV and car.
- [ ] `README.md` links and `Android/RELEASE_NOTES.md` use `thanhhungtn1/ValorTube`
      / `Valor Tube`; release notes explain the key change and the one-time
      reinstall.
