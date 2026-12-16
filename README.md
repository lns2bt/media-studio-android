<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-dark.svg">
  <img src="docs/images/banner-light.svg" width="100%" alt="Media Studio for Android: a waveform with the selected clip between two trim brackets">
</picture>

# Media Studio for Android

**Turn a shared link or a local recording into just the clip you want.** Drag two markers, listen to the cut, and save the result to Downloads. Media Studio runs yt-dlp and FFmpeg on your phone.

[![Build](https://github.com/lns2bt/media-studio-android/actions/workflows/android.yml/badge.svg)](https://github.com/lns2bt/media-studio-android/actions/workflows/android.yml)
[![Release](https://img.shields.io/github/v/release/lns2bt/media-studio-android)](https://github.com/lns2bt/media-studio-android/releases/latest)
![Android 10 or newer](https://img.shields.io/badge/Android-10%2B-186B59)
[![GPL v3](https://img.shields.io/badge/license-GPLv3-405F89)](LICENSE)

**[Download the ARM64 APK](https://github.com/lns2bt/media-studio-android/releases/download/v0.9/media-studio-v0.9-arm64-debug.apk)** · [User guide](docs/GUIDE.md) · [Release notes](CHANGELOG.md)

| <img src="docs/images/feature-extractor.svg" width="40" align="left" alt=""> **Extractor**<br>start with a link | <img src="docs/images/feature-converter.svg" width="40" align="left" alt=""> **Converter**<br>start with a file |
| --- | --- |
| Share a URL from another app. Read its duration, enter a time range, and choose video with sound, silent video, or audio only. | Open a file from Android's Files app. Hear the audio and trim on its waveform, even when the source is a video. |
| Keep the original codecs or convert to MP4 or MP3. If a source cannot deliver a usable excerpt, opt into downloading it in full and trimming locally. | Refine either boundary and audition the first or last two seconds to avoid clipping a word or including a breath. |

<details open>
<summary><strong>Inside the converter</strong></summary>
<p align="center"><img src="docs/images/converter.png" width="300" alt="Android converter showing a waveform, draggable start and end markers, and matching time fields" /></p>
</details>

### Try it: turn a video into a ringtone-length MP3

1. In Files, **share a video to Media Studio**. The converter opens with its audio waveform.
2. Drag the two boundaries and use the preview to check the cut.
3. Choose **Audio only** under **Output**, then select **MP3** in the audio settings. The app remembers your last format for audio extraction.
4. Tap **Export**. Rename or share the result, or choose **Continue editing**. The original file stays untouched.

For video exports, choose **H.264** or **VP9** to re-encode. Copying the original video avoids quality loss but cuts may start near a keyframe.

### New in 0.9

The [Smart Converter](docs/GUIDE.md#smart-output) decides separately whether to copy or encode each track. Change the volume without re-encoding video, switch containers, set a target size or inspect the FFmpeg commands before export. Save presets and resume the last audio/video edit after restarting.

### New in 0.8

The Converter shows a filmstrip and waveform together. Step through individual frames, jump between keyframes or enable **Snap** to line up a cut. Expand the preview and pinch to inspect details. Tap **?** for gestures or see the [guide](docs/GUIDE.md#moving-around-the-editor) for precise trimming, audio comparison and preview limits.

### New in 0.6

Choose **Images & text** to extract photos or text from an HTTPS page. The editor can resize and rotate images, edit text, export a video frame, mute video and copy an audio track. Expand the advanced controls to select exact source streams or adjust speed, fades, quality and resolution. See the [guide](docs/GUIDE.md) for workflow, preview behaviour and limits.

### Install or build

The [latest release](https://github.com/lns2bt/media-studio-android/releases/latest) is a **debug-signed** APK for ARM64 devices running Android 10 or later. Development and device testing have focused on the Pixel 8a. Download the APK and open it on your phone, or install via `adb install -r media-studio-v0.9-arm64-debug.apk`.

To build from source, use JDK 17 or 21 and Android SDK 36:

```sh
git clone https://github.com/lns2bt/media-studio-android.git
cd media-studio-android
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For an x86_64 emulator, add `-PmediaAbi=x86_64` to the Gradle command.

### How it works

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/pipeline-dark.svg">
  <img src="docs/images/pipeline-light.svg" width="100%" alt="A shared link goes through yt-dlp, a local file comes from the phone; FFmpeg trims and converts on the device, and the result lands in Downloads.">
</picture>

The Kotlin / Jetpack Compose app handles Android sharing, document access and waveform editing. [yt-dlp](https://github.com/yt-dlp/yt-dlp) selects and downloads streams; [FFmpeg](https://ffmpeg.org/) processes them locally via [youtubedl-android](https://github.com/yausername/youtubedl-android). Exports use Android's MediaStore and can continue in the background. Link availability and partial-transfer support depend on the provider; no account or hosted conversion service is required.

- [User guide and format choices](docs/GUIDE.md)
- [Device checks and export verification](DEVICE_CHECKS.md)
- [Third-party components and sources](docs/THIRD_PARTY.md)
- Icons and artwork come from one script: `python3 tools/brand.py` regenerates the launcher, notification and shortcut icons and the images on this page.
- [GPL-3.0-only license](LICENSE)
