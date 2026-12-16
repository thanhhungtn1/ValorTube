## Valor Tube for Android 1.0.1

Download **ValorTube-Android-1.0.1.apk** below and open it to install (Android 8.0 or newer). Users already on `1.0.0` can update in place via *Settings › About › Updates* or by installing the APK directly.

### New
- **Player & Mini Player**
  - Uncovered live video preview in the Phone and CarBox mini player (the translucent glass container now sits behind the video surface instead of covering it).
  - Swiping down in fullscreen collapses directly into the mini player, while the top-left down-arrow button preserves the 2-step flow (fullscreen → video details → mini player).
  - Reopening a playing video from the mini player or playback notification now opens directly into fullscreen.
  - Optional floating YouTube-style mini player on Phone and Tablet (*Settings › Player*).
  - Inline seekbar kept inside player bounds, refreshed rounded player controls, compact landscape settings sheet, live-width tap/double-tap/hold gestures, smooth fullscreen swipe and upright-rotation exit on Phone, and tablet fullscreen exit fix.
- **Playback, Feeds & Services**
  - Dead HLS audio playlist liveness fallback and rejection of video-only `android_vr` streams for more reliable playback.
  - Improved DeArrow thumbnail selection (locked/top-voted priority and random-frame fallback).
  - Multi-language view-count and relative publish-date parsing for non-English locales.
  - Added **Not interested** action (with Undo and reset option in Settings) and fixed video-menu / download coroutine cancellation.
  - YouTube watch history reporting when signed in via TV code, plus clearer error messages for age-restricted videos.
- **Live Chat & Comments**
  - Improved live chat sending (`sendParams`, `@handle` channel ID resolution, and anonymous/Google sign-in fallback), inline custom channel emoji images, creator heart avatar badges, and compact comment counts.
