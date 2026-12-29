## Valor Tube for Android 1.2.2

Download **ValorTube-Android-1.2.2.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.2.1` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Fixed
- **Long Shorts freezing mid-playback**: Shorts longer than about a minute could freeze while retrying refused stream ranges. Playback now uses the HLS stream instead of the adaptive URLs that YouTube cuts off with HTTP 403, so long Shorts play through and loop normally.
