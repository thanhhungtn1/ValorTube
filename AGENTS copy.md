## Android TV device checks

- When verification is done, always push the **release** APK to the TV/Chromecast before reporting done: build `:app:assembleRelease` in `android/`, install `app/build/outputs/apk/release/app-release.apk` (`adb install -r -d`), launch `com.ytmrs.android/.MainActivity`, and smoke-check the flows you changed. Find the TV with `adb devices -l` if its serial isn't given.
- Use the **debug** APK only while troubleshooting, when you specifically need a debuggable build. Never judge TV behavior from a debug build — especially performance: on the Chromecast a debuggable build runs in the ART interpreter and is several times slower, which produces false "lag" diagnoses.
- Compiling (`:app:compileDebugKotlin`) and unit tests for iteration are fine; just don't leave a debug APK installed on the TV as the final state.
