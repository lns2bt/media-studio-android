package dev.bit.media

import dev.bit.media.LocalFormat.*
import org.junit.Assert.*
import org.junit.Test

class ExportPlanTest {
    private val source = SourceTracks("mp4", 10_400_000, 2, "h264", 8_000_000, 1920, 1080,
        3, "aac", 128_000, 44100, 1, 4)
    private val info = LocalInfo("Study", 10000, true, true, "", 30.0, source)
    private fun plan(e: Edits = Edits(), format: LocalFormat = ORIGINAL, audioOnly: Boolean = false,
                     media: LocalInfo = info, start: Long = 0, end: Long = media.durationMs) =
        ExportPlan(media, start, end, format, audioOnly, e, Motion())

    @Test fun untouchedInputIsAnExactFileCopyButTrimAndRemuxMapRealStreams() {
        assertTrue(plan().commands().isEmpty())
        assertEquals(source.bytes, plan().estimatedBytes)
        val trim = plan(start = 2000, end = 6000)
        assertTrue(trim.keyCut)
        assertTrue(trim.commands().single().containsAll(listOf("0:2", "0:3", "2000ms", "4000ms")))
        val remux = plan(Edits(container = ContainerMode.MKV))
        assertEquals("mkv", remux.extension)
        assertEquals(2, remux.commands().single().count { it == "copy" })
    }

    @Test fun gainOnlyLeavesVideoAndOriginalMonoRateIntact() {
        val export = plan(Edits(volume = 50))
        assertEquals(COPY, export.video)
        assertEquals(AAC, export.audio)
        val args = export.commands().single()
        assertTrue(args.any { "volume=0.5" in it })
        assertFalse(args.any { it in listOf("-ac", "-ar", "-vf") })
        assertEquals(1, export.channels)
        assertEquals(44100, export.sampleRate)
    }

    @Test fun redundantConstraintsStayLosslessWhileExplicitQualityForcesVideoOnly() {
        val noOp = plan(Edits(height = 2160, channels = 1, sampleRate = 44100, container = ContainerMode.MP4))
        assertTrue(noOp.direct)
        val quality = plan(Edits(quality = QualityMode.CRF, crf = 19))
        assertEquals(H264, quality.video)
        assertEquals(COPY, quality.audio)
        assertTrue(quality.commands().single().containsAll(listOf("-crf", "19")))
        val abr = plan(Edits(quality = QualityMode.BITRATE, videoKbps = 2500))
        assertTrue(abr.commands().single().contains("2500k"))
        assertFalse(abr.commands().single().contains("-crf"))
    }

    @Test fun videoFilterAndAudioRemovalNeverForceAudioEncoding() {
        val resize = plan(Edits(height = 720, fps = 24))
        assertEquals(H264, resize.video)
        assertEquals(COPY, resize.audio)
        assertTrue(resize.commands().single().any { "fps=24" in it })
        val mute = plan(Edits(mute = true, volume = 50))
        assertNull(mute.audio)
        assertEquals(COPY, mute.video)
        assertFalse(mute.commands().single().contains("0:3"))
    }

    @Test fun copyCutsFilterPrerollAndReorderedFramesOnlyWhereSafe() {
        val exact = ExportPlan(info, 2000, 8000, ORIGINAL, false, Edits(container = ContainerMode.MKV),
            Motion(), aligned = true)
        assertTrue(exact.commands().single().containsAll(listOf("-bsf:v", "-bsf:a", "-avoid_negative_ts")))
        val arbitrary = plan(start = 2171, end = 8328)
        assertFalse(arbitrary.commands().single().contains("-bsf:v"))
        val encoded = plan(format = H264, start = 2171, end = 8328)
        assertTrue(encoded.commands().single().contains("-bsf:a"))
        assertFalse(encoded.commands().single().contains("-bsf:v"))
    }

    @Test fun automaticContainerPrefersRemuxButLockedCodecsAreNeverSilentlyChanged() {
        val mixed = plan(Edits(audioCodec = FLAC))
        assertEquals(COPY, mixed.video)
        assertEquals("mkv", mixed.extension)
        val webm = plan(Edits(container = ContainerMode.WEBM))
        assertEquals(VP9, webm.video)
        assertEquals(OPUS, webm.audio)
        assertEquals(48000, webm.sampleRate)
        assertNotNull(plan(Edits(container = ContainerMode.WEBM), COPY).problem)
        assertNotNull(plan(Edits(volume = 50, audioCodec = COPY)).problem)
        assertNotNull(plan(Edits(quality = QualityMode.SIZE), COPY).problem)
    }

    @Test fun twoPassBudgetSubtractsAudioAndUsesOutputDuration() {
        val target = plan(Edits(quality = QualityMode.SIZE, targetKb = 1000), start = 2500, end = 7500)
        assertEquals(1440, target.videoKbps)
        val (first, last) = target.commands()
        assertTrue(first.containsAll(listOf("-an", "1440k", "null", "-pass", "1")))
        assertFalse(first.contains("0:3"))
        assertTrue(last.containsAll(listOf("0:3", "copy", "1440k", "-pass", "2")))
        assertFalse(last.contains("-crf"))
        val fast = plan(Edits(speed = 2.0, quality = QualityMode.SIZE, targetKb = 1000, bitrate = 128))
        assertEquals(target.videoKbps, fast.videoKbps)
        assertNotNull(plan(Edits(quality = QualityMode.SIZE, targetKb = 20)).problem)
    }

    @Test fun extractionRemovesVideoAndRespectsStrictCopyAndSizeLimits() {
        val copy = plan(format = COPY, audioOnly = true)
        assertEquals("m4a", copy.extension)
        assertFalse(copy.commands().single().contains("0:2"))
        val target = plan(Edits(quality = QualityMode.SIZE, targetKb = 200), MP3, true)
        assertEquals(128, target.audioKbps)
        assertFalse(target.twoPass)
        assertNotNull(plan(Edits(quality = QualityMode.SIZE, targetKb = 10000), AAC, true).problem)
        val surround = info.copy(tracks = source.copy(channels = 6))
        assertNotNull(plan(format = MP3, audioOnly = true, media = surround).problem)
        val stereo = plan(Edits(channels = 2, sampleRate = 48000), MP3, true, surround)
        assertTrue(stereo.commands().single().containsAll(listOf("-ac", "2", "-ar", "48000")))
    }

    @Test fun silentAndAnimatedSourcesNeverMapAudio() {
        val silent = info.copy(audio = false, tracks = source.copy(audioIndex = -1, audioCodec = "", audioBps = 0))
        assertNull(plan(Edits(speed = 2.0), media = silent).audio)
        val gif = plan(format = GIF, end = 1000)
        assertNull(gif.estimatedBytes)
        assertTrue(gif.commands().single().any { "trim=duration=1000ms" in it })
        assertFalse(gif.commands().single().contains("-c:a"))
    }
}
