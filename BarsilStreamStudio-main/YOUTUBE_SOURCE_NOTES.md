# YouTube source (Song Request)

- Adds a third source tab: Audius, Spotify, YouTube.
- YouTube search uses YouTube Data API v3 and requires the user's own API key.
- Search results show video title, channel and thumbnail.
- Playback uses the official, visible YouTube embedded player in a WebView.
- YouTube is intentionally not passed into the app's audio-only SongPlayer. No audio extraction or background playback is implemented.
- In this first iteration, YouTube mode is browse-and-watch only. TikTok chat `!play` requests and the native audio queue are not enabled for YouTube.
- Audius and Spotify paths are retained.

Build verification: not run in this environment (Gradle executable/wrapper and Android SDK are not available).
