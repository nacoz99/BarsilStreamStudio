# YouTube source (Song Request)

- YouTube Data API v3 searches public videos using the user's API key.
- TikTok chat commands `!play <query>`, `!queue`, and `!song` are routed to the YouTube request queue when YouTube is selected and Song Request is enabled.
- The first accepted request becomes the current video; later requests are queued FIFO.
- Playback uses the official visible YouTube IFrame player inside a WebView. The player may require a user tap if Android/WebView or YouTube blocks autoplay.
- The official YouTube player may show ads. This app does not block or remove YouTube ads.
- Overlay feed now reports YouTube queue items/count and player state; progress/duration are supplied by the IFrame API while the player is running.
- YouTube iframe playback is not guaranteed to continue when the app is backgrounded or the screen is locked.
- No YouTube audio extraction is performed.

Build verification: not run in this environment (Android Gradle build unavailable).
