package dev.bit.media

import java.io.Serializable
import kotlin.math.roundToLong

/** Values are bounded by the controls. All times are source times except fades, in output ms. */
data class Edits(
    val mute: Boolean = false,
    val speed: Double = 1.0,
    val volume: Int = 100,
    val fadeIn: Int = 0,
    val fadeOut: Int = 0,
    val height: Int = 0,
    val crf: Int = 21,
    val bitrate: Int = 0,
    val audioCodec: LocalFormat = LocalFormat.ORIGINAL,
    val container: ContainerMode = ContainerMode.AUTO,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val fps: Int = 0,
    val effort: EncoderEffort = EncoderEffort.FAST,
    val quality: QualityMode = QualityMode.AUTO,
    val videoKbps: Int = 4000,
    val targetKb: Int = 10000,
) : Serializable {
    fun outputMs(inputMs: Long) = (inputMs / speed).roundToLong().coerceAtLeast(1)
    val filtersAudio get() = volume != 100 || fadeIn > 0 || fadeOut > 0 || speed != 1.0
    val altersAudio get() = filtersAudio || bitrate != 0 || sampleRate != 0 || channels != 0
    val altersVideo get() = speed != 1.0 || height != 0 || fps != 0 || quality != QualityMode.AUTO
    val needsEncoder get() = (!mute && altersAudio) || altersVideo

    fun audioFilter(length: Long): String = buildList {
        // Trim before time scaling, so a slow/fast clip ends on the selected source frame.
        add("atrim=duration=${length}ms")
        add("asetpts=PTS-STARTPTS")
        var rate = speed
        while (rate > 2.0) { add("atempo=2.0"); rate /= 2 }
        while (rate < 0.5) { add("atempo=0.5"); rate *= 2 }
        if (rate != 1.0) add("atempo=$rate")
        if (volume != 100) add("volume=${volume / 100.0}")
        val duration = outputMs(length)
        if (fadeIn > 0) add("afade=t=in:d=${minOf(duration, fadeIn.toLong())}ms")
        if (fadeOut > 0) {
            val fade = minOf(duration, fadeOut.toLong())
            add("afade=t=out:st=${duration - fade}ms:d=${fade}ms")
        }
    }.joinToString(",")

    fun videoFilter(length: Long): String = buildList {
        if (speed != 1.0) {
            add("trim=duration=${length}ms")
            add("setpts=(PTS-STARTPTS)/$speed")
        }
        if (height > 0) add("scale=-2:'min(ih,$height)'")
        if (fps > 0) add("fps=$fps")
        add("pad=ceil(iw/2)*2:ceil(ih/2)*2")
    }.joinToString(",")
}

internal fun selectionEnd(start: Long, seconds: Int, duration: Long) =
    start + minOf(duration - start, seconds * 1000L)
