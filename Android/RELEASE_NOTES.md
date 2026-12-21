## Valor Tube for Android 1.1.0

Download **ValorTube-Android-1.1.0.apk** below and open it to install (Android 8.0 or newer). Users on `1.0.0`–`1.0.9` can update in place via *Settings › About › Updates* or by installing the APK directly.

### Added
- **Auto-translate captions**
  - Pick a target language directly from the Captions menu on phone and Android TV (`tlang`), with DASH, HLS, and progressive stream support and saved preference.
- **A-B repeat**
  - Set loop start (A) and end (B) points from Player Settings on phone and Android TV, with shaded loop markers on the seekbar.
- **Live Watch Later playlist**
  - Signed-in accounts now open YouTube's live paginated Watch Later playlist (`VLWL`) with Play all, Shuffle, item removal with Undo, `list=WL` link routing, and separate access to Watch Later saved on this device.
- **Daily Shorts shelf in History**
  - Watch history groups each day's watched Shorts into a horizontal vertical-thumbnail shelf above regular videos and opens them in the Shorts player.
- **Server-side "Not interested" feedback**
  - Sends YouTube's session-scoped `NOT_INTERESTED` feedback signal when signed in, falling back to local hiding with Undo when signed out.
- **Language support (English, Russian, Vietnamese)**
  - Added Android per-app language picker support and localized navigation and settings labels.

### Fixed
- **Live streams & SponsorBlock**
  - Live streams now start at the live edge with a clickable `LIVE` pill to jump back to live when behind; SponsorBlock skips reset cleanly on loop, replay, and restart.
- **Expired Google session handling**
  - Detects logged-out YouTube web sessions, falls back to the TV sign-in where available, and prompts to sign in again in Account and Settings.
- **Non-English view counts & Shorts history**
  - Improved non-English view count and date parsing on channel lockups and TV tiles, preserved Shorts status across re-watches and history imports, and tightened Shorts overlay spacing.
- **Stream solver compatibility**
  - Updated the bundled `yt-dlp/ejs` JavaScript challenge loader in `rusttube-core` for nested `lib.lib` and default-export bundles.
