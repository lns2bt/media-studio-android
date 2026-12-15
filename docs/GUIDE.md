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
2. Follow the waveform, preview the sound, then drag the start and end markers or enter precise times in the text fields. Video files use the same audio-only preview.
3. Keep the original format or choose a target codec. For a video with sound, turn on **Audio only** to switch to audio formats. MP3 is the initial default. Select **Keep original codec** to extract the audio without transcoding.
4. Export to Downloads. The original document is never overwritten. Both destinations share the active export and its cancellation control.

### Quick actions and advanced output

- Tap **Full length** to reset just the markers. The duration buttons extend from the current start, stopping at the end of the source. Local times accept decimal points and commas.
- **Loop selection** repeats the source audio. **Save frame…** exports the closest frame at the start or shortly before the end as JPEG or PNG.
- Choose **Mute video** to remove audio. Use **Keep original codec** for stream copy. Re-encoding enables precise cuts and effects.
- Expand **Advanced settings**. Tap a preset or **Edit** beside a parameter for a number. Speed ranges from 25% to 400%. Volume, fades in output milliseconds, audio bitrate, maximum video height and codec quality (CRF) depend on which tracks and codec you selected. A lower CRF generally yields a larger, higher quality file. Speed and filters automatically select H.264 or MP3 when starting in copy mode. Audition plays the original, so check the saved result for effects.
- Each track mode remembers the last exported format. Loop preference and animated-image size and rate are remembered too. Effects start neutral on each new file.

### File-to-file workflow

- Open or share an audio or video file from Android's Files app to send it directly to Converter. Shared web links still open Extractor.
- For videos, the frames at the start and end markers appear above the timeline, so you can see where the cut lands. Tap a frame to fine-tune that marker.
- To make a GIF or animated WebP, open a video, select a few seconds and choose **GIF** or **WebP** in the format menu. Pick the longest side and the frame rate; the result loops without sound. WebP files are usually smaller and more colourful, GIF plays almost everywhere.
- Tap a trim boundary to refine it. Step the selection in tenths of a second and audition just the start or the end of the clip.
- After an export, rename the file in Downloads, share it, or choose **Continue editing** to open the result as a new converter source. Excerpts include their selected time range in the suggested filename.
- Long-press the app icon for shortcuts to paste a link or pick a local file.

### Naming, resetting and versions

- Tap the pencil next to the title in Extractor or Converter to choose the file name before exporting. **Saves as** shows the resulting name; a custom name replaces the automatic time-range label. The extension is added when saving.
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
