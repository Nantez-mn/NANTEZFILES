# NANTEZFILES

NANTEZFILES is a fast, modern Android file manager, document editor, universal format converter, and audio/video media player built with Kotlin, Jetpack Compose, and Material Design 3.

## Key Features
- **Fast Cached Storage & Media Indexing**: Room-cached scanning with 15-minute background rescan intervals, zero-byte re-verification before skipping, and low-RAM thumbnail generation.
- **Photos, Videos, Audio, Documents & Folders**: Dedicated category views with auto-detected folder filter chips (`Camera`, `Screenshots`, `Downloads`, `Pictures`, `Movies`, `Recordings`, and discovered device folders), persistent sorting (`Name`, `Date`, `Size`, `Random`), and custom audio playlists.
- **In-App Video & Audio Player**:
  - Hardware-accelerated video rendering with surface readiness checks, 3-back / 5-front preloading while playing, and seamless next/previous transitions.
  - Background playback with lock-screen and system media notification controls, playback speed, mute, equalizer/effects, and last-played audio bar restoration on launch.
  - Persistent play mode cycling (`Off` -> `Loop` -> `Order` -> `Shuffle`), including automatic advancement when a video completes even if Auto-Scroll is off.
- **High-Resolution Photo Viewer**: Full `ARGB_8888` image decoding with live brightness/saturation adjustments, Sticker (`.webp`) / GIF export, and adjacent image preloading.
- **Document & LaTeX Editors + Converter**: Edit `.docx`, `.xlsx`, `.pptx`, `.pdf`, `.txt`, `.md`, `.tex`, CSV, and ZIP/GZIP archives directly inside the app, plus batch image-to-PDF and ZIP compression.
- **Safe Folder & 48-Hour Trash**: PIN-protected Safe Folder and recoverable Trash queue with 48-hour retention.

## Gestures & Controls Guide
All interactive gesture tips are documented here to keep the in-app interface clean:

### Video Player Gestures
- **Double-Tap Left / Right**: Double-tap near the left side of the video to rewind **-10s**, or near the right side to fast-forward **+10s**. Consecutive taps stack (`-20s`, `-30s` / `+20s`, `+30s`).
- **Left Vertical Swipe**: Swipe up or down on the left half of the screen to adjust **Screen Brightness**.
- **Right Vertical Swipe**: Swipe up or down on the right half of the screen to adjust **Media Volume**.
- **Center Tap**: Tap the center area of the video to toggle the floating playback controls and love/star bar (auto-hides after 4 seconds of inactivity, and stays open while scrolling controls).
- **Horizontal Swipe / Auto-Scroll Drag**: Swipe horizontally (from right to left for next video, left to right for previous video). Enable **Auto** to use vertical swipe navigation between videos.
- **Play Mode Chip (`Off` / `Loop` / `Order` / `Shuffle`)**: Tap to cycle repeat, sequential playback, and shuffle modes; your selection is saved automatically.

### Audio Player & Mini Bar Gestures
- **Swipe Artwork Left / Right**: Skip to the next or previous audio track in the active queue (`All Tracks` or a custom Playlist).
- **Left / Right Vertical Swipe**: Adjust **Screen Brightness** (left side) or **Media Volume** (right side).
- **Direct Track Play & Bottom Resume Bar**: Tap any song in the list to start playing immediately; open full player & equalizer controls by tapping the floating mini bar at the bottom. On app reopen, your last played track stays docked in the bottom bar so tapping Play resumes from where you paused.

### Photo Viewer Gestures
- **Pinch to Zoom & Pan**: Pinch with two fingers to zoom in (`1x` up to `5x`) and drag to pan around high-resolution photos and screenshots.
- **Double-Tap Zoom**: Double-tap anywhere on a photo to toggle `2.5x` zoom in and out.
- **Swipe Left / Right (when unzoomed)**: Swipe from right to view the next photo or swipe from left to view the previous photo.
- **Single Tap**: Show or hide the floating action bar (Previous, Star/Love heart, Next, Share, Delete).

### Browsing & Selection
- **Right-Edge Fast Scrollbar**: Drag or tap along the right side of any list or grid to jump smoothly through large collections; it automatically fades out 2 seconds after scrolling stops.
- **Per-Section Independent Sorting**: Each section (`Videos`, `Images`, `Audio`, `Documents`, `Recent`, `Folders`) remembers its own sort order independently without affecting other sections.
- **Bluetooth & Wired Audio Auto-Routing**: Connecting or disconnecting Bluetooth speakers/headphones or wired audio automatically routes media playback and updates volume cleanly.
- **Long-Press File or Trash Item**: Enter multi-select mode to batch-copy, batch-move to folders, add songs to playlists, combine images to PDF, compress to ZIP, or move items to Trash.
- **Top-Right 3-Dots Menu**: Access `Delete (Move to Trash)`, `Preview`, `Convert`, `Star`, `Rename`, `Copy to`, `Move to`, `Save to Downloads`, `Share`, and `File Info`. Menus auto-close when left idle and remain open while scrolling.
