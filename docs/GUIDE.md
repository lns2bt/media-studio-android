# Media Studio for Android

A two-part media toolbox for the Pixel 8a: **Extractor** saves media from shared links; **Converter** trims or converts local media without uploading the file.

## Extractor

1. Share a media link as text to **Media Studio**. A sheet opens over the app you shared from and shows the item's thumbnail, title and duration. Tap **Audio** (MP3) or **Video** (original format, up to 1080p) to start right away; the sheet closes and a notification reports the saved file. Your last choice is highlighted next time. Tap **More options…** for the steps below, or paste the URL into Extractor directly.
2. Check the title and duration. Keep the prefilled bounds for the whole item, or edit the start and end times. For example, `0:30` to `1:00` saves about 30 seconds.
3. Choose video with audio, video only, or audio only. Keep the original format to avoid re-encoding. Choose MP4 for a compatible video file or MP3 for an audio file.
4. Start the download. The current stage distinguishes transferring data from processing it locally. When it finishes, open or share the file from Downloads.

Source formats and stream layouts vary. A section download can still transfer more data than the duration suggests, and lossless cuts can start at a nearby keyframe. The app is intended for on-demand media, not live recordings.

### Exact streams and progress

Under **Output → Advanced**, choose an exact source stream instead of automatic quality. When the video stream has no audio and you requested both tracks, choose a second audio stream or leave it at Best. Exact IDs apply only to this link. If a provider rejects a combination, use **Use automatic quality**. The app remembers the last conversion choice and resolution cap when that height is available again.

The indicator at the bottom shows the current operation, elapsed time, and measured progress when available. Percentages and download estimates apply to the current step or stream. They can restart when the engine moves on to audio, encoding or saving. After ten seconds without a report the timer shows how long the engine has been quiet. This can happen during a network wait or a long codec operation. Cancel remains available. The foreground notification also has a timer.

### Images and text from a website

1. Choose **Images & text** in Extractor or in the share sheet. Paste an HTTPS web page, direct image link or plain-text link. Tap **Scan link**.
2. **Images** lists up to 200 distinct HTTPS sources from image tags, lazy-loading attributes, responsive variants and social cover metadata. Select an entry, check its host or full URL, and turn on **Preview** if desired. Preview requests contact the selected image host. A preview is limited to 4 MiB. **Download original image** saves the original image bytes (up to 64 MiB) after checking the format.
3. **Text** offers the first article or main section when available, plus the full page text. Edit the result and save as UTF-8 TXT. Texts over 131,072 characters have a short read-only preview and can still be saved in full.
4. Use **Continue editing** on a saved file, or pick an image or UTF-8 text file in Converter. Rotate by 90° steps, cap the longest side and choose JPEG quality or PNG. JPEG flattens transparency onto white. Animated images export as a single still. For outputs above 16 megapixels select a smaller side. Text drafts stay in memory while switching tabs and rotating. Save before changing sources or leaving the app.

HTML and plain-text scans are limited to 3 MiB. This mode reads the initial document without running JavaScript or using browser logins. Images rendered by scripts, CSS backgrounds, protected files and some hosts that require cookies may be unavailable. A failed preview does not necessarily mean the original is unavailable.

## Converter

1. Open **Converter** and choose a local audio or video document using Android's file picker.
2. The editor opens when the source has been inspected. Tap **Play** to watch or listen. Drag **IN** and **OUT**, or tap their time fields to enter exact times.
3. Under **Output**, tap **Video** or **Audio** to change that track. For a video with sound, select **Audio only** to remove video. MP3 is the initial extraction default. Choose **Audio → Codec → Copy only** to extract the original audio.
4. Check the duration and track summary at the bottom, then tap **Export**. The original document is never overwritten. Both destinations share the active export and its cancellation control.

### Moving around the editor

- Tap the timeline to seek. Drag the white playhead to scrub, then use **Set IN** or **Set OUT**. Tap the picture to play or pause; double-tap its left or right side to skip five seconds.
- With video and sound, tap **Film + wave** to choose the filmstrip, waveform or both. Pinch or use **− / +** to zoom. Swipe away from the playhead to pan, or drag the overview under the timeline. Tap the zoom value to see the whole file again.
- Use **−1f / +1f** to step through video. Tap the video timecode to switch to a zero-based frame number. **≈** means the number is estimated from the frame rate. Audio uses five-second jumps instead.
- Diamonds indicate detected keyframes. Tap **‹◆ / ◆›** to jump to one. **Snap** attracts timeline taps, the playhead and dragged trim handles to nearby keyframes. Exact time entry, nudges and single-frame steps still work between keyframes.
- Expand the picture for full screen. Tap to show or hide controls, swipe horizontally to scrub or pinch to zoom in and drag to inspect details. **Reset zoom** restores swipe seeking. Back returns to editing. Zoom affects only the monitor.
- Drag a handle to move a boundary. Hold it for a closer view, or double-tap it for exact entry. **Step** cycles between 100, 10 and 1 ms. Hold a nudge button to repeat. **Play start** and **Play end** preview up to two seconds at that edge.
- Hold inside the selection and slide to move both boundaries at once. Tap with two fingers to undo. The top bar also provides undo, redo and a **?** gesture guide.
- Tap the title or **File** for details, naming and the last result. Back returns to the file screen. Choose **Resume editing** to return to the current session, **Change file** for a new source or **Reset** to clear it.
- Android indexes video timestamps in the background. OUT is exclusive: its preview shows the last included frame, whereas **Set OUT** excludes the frame at the chosen timestamp. The editor works in milliseconds. If the index is unavailable or too large, frame navigation uses the average rate when known, which can drift on variable-rate video. Keyframe controls require detected sync samples. Stream copy may cut differently from the preview; re-encode for precise cuts. Unsupported Android playback formats can still be exported if FFmpeg can read them.

### Quick actions and effects

- Tap **Full length** to reset just the markers. The duration buttons extend from the current start, stopping at the end of the source. Local times accept decimal points and commas.
- The loop button repeats the selected source. **Save frame…** exports the closest frame at the start or shortly before the end as JPEG or PNG.
- Choose **Effects → Mute video** to remove audio. Under **Effects**, tap a volume or fade preset, or **Edit** to enter a number. Fades use output milliseconds.
- After changing volume or mute, tap **B Edited** to hear **A Original** and tap again to return. This only changes monitoring. **Effects → Extended options** contains speed (25–400%), which also participates in A/B playback. Fades, resizing and encoding apply on export.
- Each track mode remembers the last exported format. Loop preference and animated-image size and rate are remembered too. Effects start neutral on each new file.

### Smart output

<img src="images/output.png" width="300" alt="Output showing a copied H.264 video stream and modified AAC audio stream">

- **Auto · prefer copy** keeps an unchanged stream when its codec fits the destination. For example, set both codecs to Auto and change only **Effects → Volume**: **V Copy** keeps the video, while **A Encode** processes the audio. **Copy only** blocks export if a setting or container requires encoding. Choose Auto to resolve the conflict or undo the change. Choosing an encoder explicitly forces encoding, even for the same codec.
- Choose **Container** for a video output: Auto, MP4, MKV, WebM or MOV. Auto can choose another container to avoid encoding. For example, selecting MKV for an H.264/AAC MP4 can copy both tracks. **Audio only** switches to audio file formats and resets track settings and effects; Undo restores them.
- Under **Video**, choose constant quality (lower CRF generally means better quality and larger files), average bitrate in kb/s or target size. Set encoder effort, a height limit or a fixed frame rate. **Original** leaves the frame rate unchanged. Height limits never enlarge a smaller source.
- Under **Audio**, select the original channel count, mono or stereo. Auto prefers the source sample rate and uses a supported rate if necessary. MP3 supports mono or stereo. Opus uses a 48 kHz playback clock. **PCM · 16-bit** gives WAV for audio-only output. **Remove audio** and **Mute video** control the same setting.
- **Video → Quality → Target size** accepts decimal MB (1 MB = 1,000,000 bytes). The encoder reserves 2% for overhead, subtracts the audio budget and runs two video passes. **Audio → Rate control → Target size** is available for lossy audio-only exports. MP3 rounds down to a supported bitrate. Invalid budgets block export. Sizes are estimates, not hard limits: short selections, variable bitrates, very simple images and unknown source rates can affect accuracy. Constant-quality estimates use the source bitrate as a rough reference.
- **Details · FFmpeg** explains the decisions and shows the commands, including both passes where applicable. Long-press to copy. `input` and `result.ext` refer to temporary local files. A full, unchanged file copy preserves all original streams and metadata. Other exports map the first selected video and/or audio stream only, omitting additional streams and chapters.

### Presets and saved edits

- **Output → Presets** saves track mode, codec choices, quality, effects and animation settings under a name. Tap a preset to apply it without changing the source, selection or filename. Applying a preset is one undo step. Saving under the same name replaces it.
- The last audio/video edit is saved on the device, including trim bounds, output name, effects, output settings, playhead and Snap. After a restart, open **Converter → Resume saved edit**. If the original app granted only temporary access, use **Locate source** to select the same file. The editor checks title, size and duration before applying the draft.
- Opening another audio/video file replaces the saved edit. **Reset** clears the current edit; **Discard edit** removes a saved draft. Undo history is session-only. Presets survive both actions.

### File-to-file workflow

- Open or share an audio or video file from Android's Files app to send it directly to Converter. Shared web links still open Extractor.
- Scroll inside **Trim** to compare the frames at the start and end markers. Tap a frame to fine-tune that marker.
- To make a GIF or animated WebP, open a video, select a few seconds and choose **GIF** or **WebP** under **Output → Video → Codec**. Pick the longest side and the frame rate; the result loops without sound. WebP files are usually smaller and more colourful, GIF plays almost everywhere.
- After an export, rename the file in Downloads, share it, or choose **Continue editing** to open the result as a new converter source. Excerpts include their selected time range in the suggested filename.
- Long-press the app icon for shortcuts to paste a link or pick a local file.

### Naming, resetting and versions

- Tap the pencil next to the title in Extractor or under **File** in the editor to choose the file name before exporting. **Saves as** shows the resulting name; a custom name replaces the automatic time-range label. The extension is added when saving.
- Tap ✕ in the link field (Extractor) or **Reset** next to the file (Converter) to start over. The snackbar offers **Undo**. A running export continues; use its own **Cancel** button to stop it.
- The bottom of the page shows the app, yt-dlp and FFmpeg versions. Tap it to open the releases page.
- Sites change often, and a newer yt-dlp usually follows within days. Tap **Update yt-dlp** below the versions to install the latest stable release from GitHub. It runs only when you tap it and is unavailable while an export is running.
- When something fails, Media Studio says why in plain words. **Details** shows the engine's original message; failures that a newer yt-dlp often fixes offer **Update yt-dlp** right there.

Media Studio keeps a bounded cache of waveform peaks for recently opened, identifiable files. It reads the current file descriptor and matches the file's identity, size and timestamps before reusing the peaks. Streaming providers without a stable identity are scanned on each open. For device timing, use `adb logcat -s StudioWave:D` to compare an initial open with a repeat; messages include elapsed times, not filenames.

## Build and install

The debug build targets ARM64, including the Pixel 8a, and requires Android 10 or newer. Open the project directory in Android Studio, sync Gradle and select the Pixel 8a as the run target. Alternatively, with JDK 17 or 21, Android SDK 36 installed, USB debugging enabled and the device authorized:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To publish a release, raise `versionCode` and `versionName` in `app/build.gradle.kts`, add a `## vX.Y — Title` section to the [changelog](../CHANGELOG.md), push, then push the tag (`git tag vX.Y && git push origin vX.Y`). The Release workflow checks that the tag, version and changelog agree, runs the tests, verifies the signing certificate and publishes the APK with its checksum. Signing uses the debug keystore stored in the `DEBUG_KEYSTORE_BASE64` repository secret, so updates install over earlier versions.

The [implementation plan](../IMPLEMENTATION_PLAN.md) contains the original architecture, format rules and device acceptance criteria. See [device checks](../DEVICE_CHECKS.md) for a reproducible first run.

## Backend projects

- [youtubedl-android](https://github.com/yausername/youtubedl-android) supplies the Android runtime and native packaging. Its upstream repository provides the [wrapper license](https://github.com/yausername/youtubedl-android/blob/master/LICENSE) and native build instructions.
- [yt-dlp](https://github.com/yt-dlp/yt-dlp) resolves links, selects streams and retrieves media sections.
- [FFmpeg](https://ffmpeg.org/) handles copying, merging and encoding streams. The licenses of native components depend on the configuration of the bundled build.

For a backend upgrade, update the pinned wrapper version in `app/build.gradle.kts` for **both** artifacts, rebuild and rerun the source matrix. A successful Gradle build alone does not establish provider compatibility.
