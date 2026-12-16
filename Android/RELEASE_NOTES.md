## Valor Tube for Android 1.0.0

Download **ValorTube-Android-1.0.0.apk** below and open it to install (Android 8.0 or newer).

> **Upgrading from a pre-1.0.0 local build:** Release builds starting with `1.0.0` are signed with a new dedicated release key (`valor-release.jks`). Android requires a **one-time uninstall** of any prior local build before installing `1.0.0`. From `1.0.0` onward, in-app updates are fetched from `thanhhungtn1/ValorTube` and upgrade in place.

### New
- **In-app APK updater across phone, TV, and car.** Checks `thanhhungtn1/ValorTube` on startup (throttled to every 6 hours, deferred past the first-launch location prompt, and skipped in debug builds) or manually in *Settings › About › Updates*.
- **End-to-end verification before install.** Requires a valid SHA-256 checksum at release parse time, verifies download size and SHA-256 digest into a temporary file before promoting it, and pre-flights the APK's package ID, `versionCode`, and signing certificate against the installed app.
- **TV and car support.** Full D-pad focus and 56dp+ car touch targets in the update dialog and *Settings › About*, plus automatic cleanup after `MY_PACKAGE_REPLACED`.
