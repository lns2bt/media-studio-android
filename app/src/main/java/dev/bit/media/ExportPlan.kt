package dev.bit.media

import dev.bit.media.LocalFormat.*
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One decision for the editor, presets, command preview and service. ORIGINAL means
 * automatic; COPY is a hard constraint. A null track is deliberately not mapped. */
internal class ExportPlan(
    val info: LocalInfo, val start: Long, val end: Long,
    val format: LocalFormat, val audioOnly: Boolean, val edits: Edits, val motion: Motion,
    val aligned: Boolean = false,
) {
    val source = info.tracks
    val length = end - start
    val duration = edits.outputMs(length)
    val clipped = start != 0L || end != info.durationMs
    val animated = format.animated
    private val videoOn = info.video && !audioOnly
    private val audioOn = info.audio && !edits.mute && !animated
    private val container = if (videoOn && !animated) edits.container else ContainerMode.AUTO
    private val requestedAudio = if (audioOnly) format else edits.audioCodec
    private val target = !animated && edits.quality == QualityMode.SIZE
    private val problems = mutableListOf<String>()
    val problem get() = problems.firstOrNull()

    private fun accepts(codec: String, video: Boolean, mode: ContainerMode = container): Boolean = when (mode) {
        ContainerMode.AUTO, ContainerMode.MKV -> true
        ContainerMode.MP4 -> if (video) codec in listOf("h264", "hevc", "av1", "mpeg4", "vp9")
            else codec in listOf("aac", "mp3", "alac", "ac3", "eac3", "opus")
        ContainerMode.WEBM -> if (video) codec in listOf("vp8", "vp9", "av1") else codec in listOf("opus", "vorbis")
        ContainerMode.MOV -> if (video) codec in listOf("h264", "hevc", "prores", "mpeg4", "mjpeg")
            else codec in listOf("aac", "alac", "mp3", "ac3") || codec.startsWith("pcm_")
    }

    private val resize = edits.height > 0 && (source.height <= 0 || edits.height < source.height)
    private val videoChange = resize || edits.fps > 0 || edits.speed != 1.0 || edits.quality != QualityMode.AUTO
    private val audioChange = edits.filtersAudio || edits.bitrate != 0 || (audioOnly && target) ||
        (edits.sampleRate != 0 && edits.sampleRate != source.sampleRate) ||
        (edits.channels != 0 && edits.channels != source.channels)
    val video = when {
        !videoOn -> null
        format != ORIGINAL -> format
        !videoChange && accepts(source.videoCodec, true) -> COPY
        container == ContainerMode.WEBM -> VP9
        else -> H264
    }
    val audio = when {
        !audioOn -> null
        requestedAudio != ORIGINAL -> requestedAudio
        !audioChange && accepts(source.audioCodec, false) -> COPY
        container == ContainerMode.WEBM -> OPUS
        container == ContainerMode.MP4 || container == ContainerMode.MOV -> AAC
        video == VP9 || video == COPY && source.extension == "webm" -> OPUS
        audioOnly && !target && edits.bitrate == 0 &&
            (source.audioCodec == "flac" || source.audioCodec.startsWith("pcm_")) -> FLAC
        audioOnly && source.audioCodec == "mp3" -> MP3
        else -> AAC
    }
    val videoName = if (video == COPY) source.videoCodec else video?.name?.lowercase()
    val audioName = when (audio) {
        COPY -> source.audioCodec
        WAV -> "pcm_s16le"
        else -> audio?.name?.lowercase()
    }
    val direct = !clipped && (container == ContainerMode.AUTO || container.name.lowercase() == source.extension) &&
        source.extension.isNotEmpty() &&
        (!info.video || video == COPY) && (!info.audio || audio == COPY)
    private fun fits(mode: ContainerMode) = (videoName == null || accepts(videoName, true, mode)) &&
        (audioName == null || accepts(audioName, false, mode))

    val extension = when {
        direct -> source.extension
        animated -> AnimatedImage.extension(format)
        container != ContainerMode.AUTO -> container.name.lowercase()
        video == null && !info.video && audio == COPY && source.extension !in listOf("", "ape") -> source.extension
        video == null -> when (audioName) {
            "aac", "alac" -> "m4a"
            "mp3", "flac", "opus", "ac3", "eac3" -> audioName
            "vorbis" -> "ogg"
            "pcm_s16le" -> "wav"
            else -> "mka"
        }
        video == COPY && (audio == COPY || audio == null) && source.extension.isNotEmpty() -> source.extension
        video == COPY && source.extension == "mov" && fits(ContainerMode.MOV) -> "mov"
        video == COPY && source.extension == "mkv" -> "mkv"
        (video == VP9 || source.extension == "webm") && fits(ContainerMode.WEBM) -> "webm"
        fits(ContainerMode.MP4) -> "mp4"
        else -> "mkv"
    }

    val videoEncode = video != null && video != COPY
    val audioEncode = audio != null && audio != COPY
    val twoPass = target && videoEncode
    val constantQuality = edits.quality == QualityMode.AUTO || edits.quality == QualityMode.CRF
    val keyCut = clipped && video == COPY
    val omittedStreams = if (direct) 0 else (source.streamCount - listOfNotNull(video, audio).size).coerceAtLeast(0)
    private val totalKbps = source.bytes * 8.0 / info.durationMs
    private val sourceAudioKbps = when {
        !info.audio -> 0.0
        source.audioBps > 0 -> source.audioBps / 1000.0
        !info.video -> totalKbps
        source.videoBps > 0 -> (totalKbps - source.videoBps / 1000.0).coerceAtLeast(0.0)
        else -> 160.0
    }
    private val sourceVideoKbps = if (source.videoBps > 0) source.videoBps / 1000.0
        else (totalKbps - sourceAudioKbps).coerceAtLeast(0.0)
    val channels = if (audioEncode && edits.channels != 0) edits.channels else source.channels
    private val supportedRates = when (audio) {
        MP3 -> listOf(8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000)
        OPUS -> listOf(8000, 12000, 16000, 24000, 48000)
        AAC -> listOf(7350, 8000, 11025, 12000, 16000, 22050, 24000, 32000, 44100, 48000, 64000, 88200, 96000)
        else -> emptyList()
    }
    val sampleRate = when {
        !audioEncode -> source.sampleRate
        edits.sampleRate > 0 -> edits.sampleRate
        supportedRates.isNotEmpty() && source.sampleRate !in supportedRates -> 48000
        else -> source.sampleRate
    }
    // Decimal kB and kb/s. Reserve two percent for container and packet overhead.
    private val budget = edits.targetKb * 8000.0 * .98 / duration
    private val mp3Rates = if (sampleRate >= 32000) listOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        else listOf(8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
    private val maxAudioKbps = when (audio) {
        MP3 -> mp3Rates.last()
        OPUS -> 510
        else -> minOf(512, sampleRate * 6 * channels.coerceAtLeast(1) / 1000)
    }
    val audioKbps = when {
        audio == null -> 0
        audio == COPY -> sourceAudioKbps.roundToInt()
        audio == WAV || audio == FLAC -> (sampleRate * channels * (if (audio == WAV) .016 else .010)).roundToInt()
        target && audioOnly && audio == MP3 -> mp3Rates.lastOrNull { it <= budget } ?: 0
        target && audioOnly -> budget.toInt()
        edits.bitrate != 0 -> edits.bitrate
        audio == OPUS -> if (channels == 1) 80 else 128
        audio == MP3 -> if (sampleRate < 32000) 128 else 192
        else -> minOf(maxAudioKbps, if (channels == 1) 96 else 192)
    }
    val videoKbps = when {
        video == null || animated -> 0
        video == COPY -> sourceVideoKbps.roundToInt()
        target -> (budget - audioKbps).toInt()
        edits.quality == QualityMode.BITRATE -> edits.videoKbps
        else -> {
            // CRF has no fixed size. Scale a source-rate reference for resolution,
            // frame rate and quality, and label this as a rough estimate in the UI.
            val scale = if (edits.height > 0 && source.height > 0)
                minOf(1.0, edits.height.toDouble() / source.height) else 1.0
            val fps = if (edits.fps > 0 && info.fps > 0) edits.fps / info.fps else 1.0
            val reference = if (video == VP9) 33 else 21
            (sourceVideoKbps * scale * scale * fps * 2.0.pow((reference - edits.crf) / 6.0)).roundToInt()
        }
    }
    val rough = (videoEncode && constantQuality) || audio == FLAC ||
        (audio == COPY && source.audioBps <= 0) || keyCut
    val estimatedBytes: Long? get() = when {
        direct -> source.bytes
        animated || problem != null || (video != null && videoKbps <= 0) || (audio != null && audioKbps <= 0) -> null
        else -> ((videoKbps.toDouble() + audioKbps) * duration / 8 * 1.015).roundToLong()
    }

    init {
        if (start < 0 || end > info.durationMs || length <= 0) problems += "Invalid time range."
        if (video == null && audio == null) problems += "Select at least one track."
        if (video == COPY && videoChange) problems += "Video copy conflicts with processing. Choose Auto or reset video settings."
        if (audio == COPY && audioChange) problems += "Audio copy conflicts with processing. Choose Auto or reset audio settings."
        if (!fits(container)) problems += "These codecs do not fit $container. Choose Auto or MKV for the container."
        if (video == H264 && constantQuality && edits.crf !in 1..51) problems += "H.264 requires a CRF between 1 and 51."
        if (audio == MP3 && channels > 2) problems += "MP3 supports mono or stereo. Choose a channel mix."
        if (audio in listOf(FLAC, OPUS) && channels > 8) problems += "Choose a mono or stereo mix for $audio."
        if (supportedRates.isNotEmpty() && sampleRate !in supportedRates) problems += "Unsupported sample rate for $audio. Choose Auto."
        if (audioOnly && target && audio in listOf(WAV, FLAC)) problems += "Target size requires a lossy audio codec."
        if (twoPass && audio == FLAC) problems += "FLAC has no predictable bitrate. Select another audio codec for target size."
        if (twoPass && videoKbps !in 50..200000) problems += "Target leaves ${videoKbps} kb/s for video. Adjust size or audio rate (video: 50–200000 kb/s)."
        if (audioEncode && audio !in listOf(WAV, FLAC)) {
            if (audioKbps !in 8..maxAudioKbps || (target && audioOnly && budget > maxAudioKbps + 1))
                problems += "Audio rate outside 8–$maxAudioKbps kb/s. Adjust the target size or bitrate."
            if (audio == MP3 && audioKbps !in mp3Rates) problems += "Choose a standard MP3 bitrate: ${mp3Rates.joinToString()} kb/s."
        }
    }

    fun reason(isVideo: Boolean): String {
        val codec = if (isVideo) video else audio
        return when {
            codec == null -> "Removed"
            codec == COPY -> "Compatible stream · no encoding"
            animated -> "Animated image"
            target && (isVideo || audioOnly) -> "Target size"
            (if (isVideo) format else requestedAudio) != ORIGINAL -> "Encoder selected"
            if (isVideo) videoChange else audioChange -> "Processing requires encoding"
            else -> "Source codec incompatible with $container"
        }
    }
}
