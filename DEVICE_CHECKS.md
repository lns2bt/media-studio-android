# Pixel 8a device checks

These are manual acceptance checks, not a record of passing device tests. Record the app build, Android version, extractor version, source and date alongside results. Use public on-demand items available from the device's location. Source availability changes over time.

**Emulator result, 2026-11-19:** Native x86_64 debug build on Android 36 accepted the shared fixture URL, displayed its title, and published all four exports to Downloads. The direct file did not advertise a duration. Independent inspection found a 16.008 s original WebM with audio and video, a 16.007 s H.264/AAC MP4, a 16.000 s MP3, and a 4.994 s MP3 for the requested `0:03`–`0:08` excerpt. The ARM64 build launched on the emulator but its translation layer failed to load a native library; testing on physical ARM64 hardware and public providers is still outstanding.

| Case | Steps | Expected result |
| --- | --- | --- |
| First export | Share a YouTube URL. Set the range to `0:10`–`0:25`, choose audio only and MP3. | Duration is initially filled in. For a non-MP3 source, conversion is visible. A playable audio file of approximately 15 seconds appears in Downloads. |
| Source coverage | Repeat metadata and excerpt download with one X/Twitter, ARD and ZDF link each. | Correct single item; unsupported or unavailable items show a useful error. Note any source-specific failure. |
| Original tracks | Export each track mode with original format selected. | Result has exactly the requested stream types. Merging or copying is not reported as conversion. |
| Video compatibility | Choose MP4 with and without sound using a source with incompatible codecs. | Output opens on the phone. Video-only output has no audio track. |
| Lifecycle | Rotate during metadata loading; then start a download, lock the screen, unlock and reopen the app. | No duplicate job; progress still belongs to the original item. |
| Cancellation | Cancel during download and again during conversion on a sufficiently long item. | Status becomes cancelled, the notification goes away, no incomplete visible download remains. |
| Input errors | Try an unavailable link, reversed bounds and a timestamp beyond the known duration. | Meaningful error; invalid bounds do not launch a job. |

For independent stream verification, copy a saved output to a workstation and inspect it:

```sh
ffprobe -v error -show_entries stream=codec_type,codec_name:format=format_name,duration -of json output.mp4
```

To assert the expected streams, container, codecs and duration in one step:

```sh
python3 tools/check_export.py output.mp3 --mode audio --format mp3 --seconds 15
```

For partial-transfer testing, compare device app-data usage for an excerpt and the full item over the same network. Use the same track selection and avoid other concurrent downloads. Record the actual bytes and cut boundaries rather than assuming that the shorter output proves a partial transfer.

### Optional controlled source over USB

To isolate media processing from changing public sites, run `python3 tools/serve_fixture.py` on a workstation with FFmpeg. It generates a 16-second VP9/Opus WebM with a test pattern and a tone, then serves it on loopback. In another terminal, run `adb reverse tcp:8765 tcp:8765` and paste `http://127.0.0.1:8765/fixture.webm` into the app. Direct-file metadata can omit duration or codecs, unlike a provider-specific extractor.

Try a full original export, an MP4 video export and an MP3 audio export. Both explicit formats require an actual encoder for this source. Use `tools/check_export.py` on the exported files. The fixture server is for functional checks, not measuring partial transfer efficiency. Stop it with Ctrl+C and run `adb reverse --remove tcp:8765` when finished.

### Local converter checks

**First public release feature set, Android 36 x86_64:** Fine trimming an 8-second
WAV to 0:00.100–0:07.900 produced a 7.802-second file. Rename preserved the
extension and Continue editing opened the renamed result. After a cache hit,
reopening the original took 25 ms and reopening the export took 31 ms.
The emulator's cold first open took 156 seconds; these are editor timings,
not Pixel benchmarks.

**0.2.0 acceptance, Android 36 x86_64:** Dragging the two markers selected
0:00.855–0:05.136 of a video. Enabling Audio only selected MP3; the exported
file had one MP3 stream, no video, and a duration of 4.281 seconds. A full
original-format export of an 8-second WAV matched the source SHA-256.
The waveform reflected the volume increase at four seconds. The first cold
import took over two minutes on this emulator; Pixel timing is not measured.

Use a local video with sound, an audio-only file and a silent video. Include a recording with alternating sound and silence so a uniform or decorative waveform cannot pass.

- Open each through Android's document picker. Check the duration, source name, audio preview and stream-appropriate formats; a silent video should still be exportable.
- Drag each waveform boundary, then edit each text field. Check that both representations agree, the range stays valid and preview playback stops at the end boundary. Rotate with a file selected.
- Select audio only on the video; check that MP3 is selected. Export a short excerpt, pull the result from Downloads and verify that only an audio stream exists and its duration matches the selection.
- Test one original-format export and one explicit video conversion. Check that the source is unchanged, that progress is shared when switching destinations, and that cancellation removes incomplete output.

### Regression checks for sharing, cancellation and editing

- Share text containing only `https://?broken`. Expect a short error and a return to the sender. Repeat with a valid URL in German quotation marks after the invalid one. The sheet should load the valid link and all controls should be reachable in landscape with large text.
- Background the share sheet, let Android reclaim the process, and restore the task. Check that the shared link loads again. Rotating with a live process should retain the existing metadata.
- Choose a short X/Twitter excerpt with a known 720p MP4 and a higher variant. Select 720p, export with and without sound, and check that neither video exceeds 720 pixels in height.
- Start a long export and immediately cancel, including while a yt-dlp update is in progress. Check that the export never resumes after the update and no new file appears.
- Open a long uncached video with audio. While the waveform is building, edit the times, name and format, then tap Reset and Undo. After the scan resumes, check that all edits remain intact.
- From a long moving video, export 0:03–0:05 as GIF and WebP at 10 fps. Verify a two-second loop with no audio. The GIF should finish without processing the remainder of the video.

### 0.9 Smart Converter

**Pixel 8a emulator, Android 16 (API 36), x86_64:** Results from files exported through the editor, inspected with FFprobe and FFmpeg.

| Workflow | Result |
| --- | --- |
| Volume only | 18 s H.264/AAC MP4, volume 50%: video payload SHA-256 unchanged. AAC stayed mono at 48 kHz. Mean volume changed from −26.1 to −32.1 dB. |
| Target size | Same file, 10 MB two-pass video target: 9,831,708 bytes. Both streams were 18.000 s; AAC payload SHA-256 unchanged. |
| Remux and keyframe trim | 4–16 s from a 30 fps H.264/AAC MP4 with reordered frames, exported to MKV. FFprobe reported 12.000 s and 360 pictures. All 360 video and 563 audio packet hashes matched contiguous sequences from the source. |
| Draft | After a force-stop, reopening the shared URI restored the 4–12 s range, cursor at 8.351 s, Snap and size target. Located the file through Android's document picker, force-stopped again and resumed directly from the saved edit. |
| Preset | Applied the saved 10 MB preset to a second video: its own 4–16 s selection remained intact. The planned video rate changed to 6474 kb/s for this clip. Undo restored stream copy. |

- Test a source with additional streams. Check the omission count before remuxing and that an unchanged file copy retains everything.
- Set Copy only and add a conflicting effect. Verify export is blocked until the conflict is resolved. Try a target too small for the audio and a multichannel MP3 without downmixing.
- On a physical ARM64 device, check two-pass cancellation, very short selections, variable-rate media and providers that refuse persistent access.

### 0.8 precision editing

**Pixel 8a emulator, Android 16 (API 36), x86_64, 2026-12-15:** On an 18-second numbered H.264/AAC clip with sync samples every two seconds, Snap aligned the handles at 4 and 12 seconds. OUT showed frame 359 at 30 fps, including after a full-screen round trip and rotation. On a silent variable-rate H.264 clip switching from 30 to 10 fps at 3 seconds, stepping from frame 90 reached 91 at 3.100 seconds. Setting OUT there showed 90; stepping forward showed 91 again.

- Compare the frame counter with burnt-in numbers. Step in both directions across a rate change, jump to keyframes and check that manual adjustments can override Snap.
- Pinch the timeline, drag the overview and switch tracks. In full screen, pinch the picture, pan, reset zoom and swipe. Check that the selected range survives Back.
- Play a WAV with 150% volume, compare A/B and check mute on a video. Confirm speed is collapsed under Extended options on first opening Effects.

### 0.7 editor

**Pixel 8a emulator, Android 16 (API 36), x86_64, 2026-12-15:** A numbered 30 fps
H.264/AAC source trimmed from 4.055 to 9.055 seconds and re-encoded as MP4
produced 150 frames in 5.000 seconds. The source monitor at IN and OUT showed
122 and 271; the exported first and last pictures matched. This check is for
constant frame rate with encoding, not keyframe-aligned stream copy.

- Drag both edge handles inward from full range. Android Back must not dismiss the editor. Undo and redo should move one entire drag at a time.
- Pinch with a moving midpoint, pan the zoomed waveform, scrub the playhead, then tap the zoom value to reset. Hold a handle to zoom into it. Double-tap a handle and enter decimal seconds.
- Hold inside a five-second selection, slide to the left and right limits and verify the duration stays fixed. Two-finger tap undoes the slide. Hold a nudge button, release, and undo the whole repeat.
- Try audio, video with sound and silent video. Rotate during playback. Verify the edits survive, audio stops in the background, and Back → Resume editing restores the edit.
- Leave the initial notification explanation open through a short export. Verify the result sheet appears after dismissing the prompt and the file can be opened or shared.

### 0.6 checks

| Workflow | Check |
| --- | --- |
| HTTPS page | Scan a page with relative images, an article and navigation. Compare Article with Full page. Edit, rotate and switch tabs. Save TXT and confirm the draft and UTF-8 accents survive. |
| Direct image | Download a JPEG or PNG and compare its checksum with the source. Try a broken URL and a non-image response. Check that no partial export is visible. |
| Image editing | Continue editing, rotate once, cap the longest side and save JPEG. Check orientation and dimensions. Repeat with PNG and transparency. |
| Source streams | Compare automatic quality with an exact stream ID and with separate video/audio IDs. Verify the chosen tracks and codecs with ffprobe. |
| Progress | Check elapsed time during analysis, per-stream percentage, transport rate and remaining time where available. Temporarily interrupt the network and check the quiet interval and cancellation. |
| Local video | Select 5 s, export muted in original format, then copy audio only. Confirm one stream each. Export a PNG from the start marker. Loop the selected source audio and verify the end and restart. |
| Effects | Select four seconds and export H.264 at 400%, 75% volume, 250 ms fade-in, 500 ms fade-out and a reduced height. Check for one second of synchronized audio/video. Check 25% with a short clip. |
| Persistence | Reopen sources with and without video. Verify last format per track mode, neutral effects on new files, remembered loop preference and motion settings. |
