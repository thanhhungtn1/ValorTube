## Valor Tube for Android 1.0.2

Download **ValorTube-Android-1.0.2.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0` or `1.0.1` can update in place via *Settings › About › Updates* or by installing the APK directly.

### New
- **Android TV Search & Focus**
  - Redesigned TV search with a compact top search bar (query field, Clear, Search, and voice mic), giving the full screen width to D-pad-navigable history/search suggestions and a responsive multi-column results grid with pagination.
  - Pressing Left from TV search opens the navigation drawer; improved TV focus memory registration and compact video cards with reliable D-pad center activation.
- **Smaller APK & Build Optimizations**
  - Separated `uniffi-bindgen` from the Android FFI crate and stripped native `.so` libraries with NDK `llvm-strip`, reducing the release APK size by ~600 KB (~15.7 MB).
  - Faster, cleaner Android CI builds with Rust caching, no redundant host FFI rebuild, and zero `rusttube-core` compiler warnings.
