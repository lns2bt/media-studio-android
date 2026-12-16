# Releases

## v0.9 — Smart Converter

Android version code 14. Android 10 or later.

**Download** the debug-signed ARM64 APK below. SHA256SUMS contains its checksum.

- Set video and audio codecs independently. **Auto** copies compatible, unchanged streams; **Copy only** blocks conflicting edits. Changing volume no longer forces a video encode or a stereo mix.
- Choose MP4, MKV, WebM or MOV for video. Change containers without transcoding compatible streams. The export bar shows which tracks will be copied, encoded or removed.
- Set video quality, average bitrate, maximum height, frame rate and encoder effort. Adjust audio bitrate, sample rate or channels, or export 16-bit PCM WAV.
- Preview estimated sizes and set an approximate target in MB. Video targets use two passes and budget for audio and container overhead.
- Review stream choices and the generated commands in **Output → Details · FFmpeg**. Save named presets and resume the last saved audio/video edit after reopening the app.
- Improve stream-copy trims at detected keyframes by excluding reordered pictures from the following group and dropping complete audio packets before the selection.

## v0.8 — Precision editing

Android version code 13. Android 10 or later.

**Download** the debug-signed ARM64 APK below. SHA256SUMS contains its checksum.

This release includes the 0.7 Converter redesign. Play local video with sound, trim with touch gestures or 1 ms nudges, and undo or redo edits. The export bar shows whether the selected clip will be copied or re-encoded.

- Switch between filmstrip, waveform and both. Pinch to zoom and drag the overview to move through a recording.
- Step one frame at a time, tap the video timecode for the frame number and use detected keyframes for navigation or optional snapping. IN and OUT previews use indexed timestamps when available.
- Scrub with Media3's scrubbing mode. Open the full-screen monitor to swipe through video or pinch and pan the picture.
- Compare original and edited playback for volume and mute. Playback speed is under **Effects → Extended options**.
- Use a consistent dark editor with mint IN and amber OUT markers.

## v0.7 — Converter timeline and source monitor

Android version code 12. Android 10 or later.

- Play local video with sound or edit audio on a larger waveform. The preview plays the source; processing settings apply when exporting.
- Pinch to zoom, pan, scrub, set IN and OUT at the playhead or hold and slide the entire selection. Tap **?** for the gesture guide.
- Hold a marker for a closer view, double-tap it for a precise time, or nudge by 100, 10 or 1 ms. The OUT preview estimates the last included frame from the source frame rate.
- Undo and redo edits, including complete drags. Switch between Trim, Output, Effects and File without losing sight of the timeline. Landscape places the monitor and tools side by side.
- The export bar shows output duration, track mode and whether the file will be copied or encoded. Back returns to Converter with an option to resume the edit.

## v0.6 — Web images, text and advanced editing

Android version code 11. The Android 10 minimum and ARM64 build are unchanged.

**Download** the debug-signed ARM64 APK below. SHA256SUMS contains its checksum.

- **Extractor** can now scan an HTTPS page for image candidates and article or page text. Preview a selected image, download its original bytes or edit the extracted text and save a UTF-8 file. Direct image and plain-text links work too.
- **Advanced stream selection** shows provider IDs, codecs, frame rates, languages and estimated sizes when available. Choose separate video and audio streams or keep automatic selection.
- **Converter** opens images and UTF-8 text. Resize or rotate a still, save JPEG or PNG, or capture a frame near either video marker.
- **Video and audio** support muting, audio stream copy, fixed-duration selections, looping the source preview, speed, volume, fades, resolution limits, CRF and audio bitrate. The editor remembers recent output formats by track mode.
- **Progress** now shows elapsed time and reports gaps in engine updates. Transfers can include speed and estimated time remaining. Local reads and waveform generation report progress where measurable.
- Fixed excess GIF palette processing, cancellation before startup, restoration during waveform analysis, malformed shared links, preview resource cleanup and resolution preference for X excerpts.

## v0.5 — GIFs, WebP and frames at the markers

Android's internal version code is now 10, so earlier installations update in place.

- Converter exports video selections as **GIF** or **animated WebP**. Choose the longest side (320, 480 or 720 px) and the frame rate (10, 15 or 24 fps). GIFs use one optimized palette for the whole clip; WebP is smaller and keeps more colour. Long selections get a size hint.
- For videos, Converter shows the frames at the start and end markers above the timeline. They update when a marker settles; tap one to fine-tune that marker.

**Artifact:** ARM64 debug APK, Android 10+. The release also includes its SHA-256 checksum.

## v0.4 — New look and safer downloads

Android's internal version code is now 9, so earlier installations update in place.

- New look: a launcher icon that shows a waveform cut by two trim brackets, with a themed (monochrome) variant for Android 13+, matching notification and shortcut icons, and the mark next to the app name.
- Empty Extractor and Converter screens show a small animated picture of what they do. It follows the system colours and stays still when animations are turned off.
- Security: FFmpeg reads downloaded media with the same restrictions as picked files (local file protocol, known media formats only), so a download disguised as a playlist cannot make it read other files or addresses.
- Links shared inside a sentence work: trailing punctuation and closing brackets are dropped, and `HTTPS://` links are accepted.
- Changing or clearing the link stops the previous metadata read and its yt-dlp process instead of letting it run in the background.
- Very long custom file names are shortened to fit Android's limit instead of failing when the file is saved.
- Starting an export while another one runs now says so instead of doing nothing.
- Malformed data shared by another app no longer crashes Media Studio.
- Releases are built and published by GitHub Actions from a version tag, signed with the same key as before.

**Artifact:** ARM64 debug APK, Android 10+. The release also includes its SHA-256 checksum.

## v0.3 — yt-dlp updates and clearer errors

Android's internal version code is now 8, so earlier installations update in place.

- **Update yt-dlp** at the bottom of the page downloads the latest stable yt-dlp from GitHub when you tap it. Media Studio never checks or updates on its own. The version line shows the yt-dlp in use, and the update is unavailable while an export runs.
- Failures are explained in plain words: private, removed, age-restricted, members-only or region-locked videos, unsupported sites, no connection, full storage, and site changes. **Details** shows the original message. Where a newer yt-dlp often helps, the message offers **Update yt-dlp**.
- In-app messages appear as snackbars instead of toasts.
- Before Android asks for notification permission, a short note explains what the notifications are for. **Not now** keeps the app from asking again.
- CI uses `actions/setup-java@v5`.

**Artifact:** ARM64 debug APK, Android 10+. The release also includes its SHA-256 checksum.

## v0.2 — Share sheet, notifications and richer links

Android's internal version code is now 7, so v0.1 installations update in place.

- Sharing a link opens a quick sheet over the sending app: tap **Audio** (MP3) or **Video** (up to 1080p) to download without leaving it, or **More options…** for the full Extractor. The last choice is remembered.
- A finished export posts a notification with **Open**, **Share** and **Edit**. A failed link export offers **Retry**. While the app is on screen, these notifications stay silent.
- Extractor shows the thumbnail, channel and duration of a link, plus its chapters as one-tap time ranges.
- Choose a maximum video quality, and see an estimated download size before starting.
- A start time in the link (`?t=90`, `&t=1m30s`, `#t=1:30`) prefills **From**.
- Rename the export where the title is shown, in Extractor and Converter. A preview shows the file name the export will get; a custom name replaces the automatic time-range label.
- Clear Extractor or Converter with one tap (✕ in the link field, **Reset** next to the file). A snackbar offers **Undo**. A running download continues; cancel it separately.
- Progress notifications use the app's own icon and show the link's thumbnail.
- The bottom of the page shows the app, yt-dlp and FFmpeg versions; tap it to open the releases page.

**Artifact:** ARM64 debug APK, Android 10+. The release also includes its SHA-256 checksum.

## v0.1 — First public release

This is the first GitHub release of Media Studio. It includes the features from the private development builds. Android's internal version code has advanced to 6 so earlier test installations signed with the same key can update in place.

- Extract a complete item or an excerpt from a shared link.
- Open, trim and convert local media with waveform boundaries, fine adjustments and audio preview.
- Keep source codecs, export video as MP4 or WebM, or extract a soundtrack as MP3, AAC, Opus or FLAC.
- Rename, open, share or continue editing an export directly from the result card.
- Launch the link and file workflows from home screen shortcuts.

**Artifact:** ARM64 debug APK, Android 10+. The release also includes its SHA-256 checksum.
