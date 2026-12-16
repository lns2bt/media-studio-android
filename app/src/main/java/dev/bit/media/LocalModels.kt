package dev.bit.media

import android.net.Uri
import java.io.Serializable

data class SourceTracks(
    val extension: String, val bytes: Long,
    val videoIndex: Int, val videoCodec: String, val videoBps: Long, val width: Int, val height: Int,
    val audioIndex: Int, val audioCodec: String, val audioBps: Long, val sampleRate: Int, val channels: Int,
    val streamCount: Int,
) : Serializable

data class LocalInfo(val title: String, val durationMs: Long, val video: Boolean, val audio: Boolean,
                     val details: String, val fps: Double, val tracks: SourceTracks) : Serializable

data class LocalJob(
    val uri: Uri,
    val info: LocalInfo,
    val startMs: Long,
    val endMs: Long,
    val format: LocalFormat,
    val audioOnly: Boolean,
    /** File name chosen by the user, without extension; null derives it from the title. */
    val name: String? = null,
    /** Size and frame rate for GIF and animated WebP exports. */
    val motion: Motion = Motion(),
    val edits: Edits = Edits(),
    val aligned: Boolean = false,
)

/** Animated image settings: [size] caps the longer side, so small videos are never enlarged. */
data class Motion(val size: Int = 480, val fps: Int = 15) {
    companion object {
        val SIZES = listOf(320, 480, 720)
        val RATES = listOf(10, 15, 24)
    }
}

enum class LocalFormat(val animated: Boolean = false) {
    ORIGINAL, COPY, MP3, AAC, OPUS, FLAC, WAV, H264, VP9, GIF(animated = true), WEBP(animated = true);
}

enum class ContainerMode { AUTO, MP4, MKV, WEBM, MOV }
enum class QualityMode { AUTO, CRF, BITRATE, SIZE }
enum class EncoderEffort(val h264: String, val vp9: String) {
    FAST("veryfast", "5"), BALANCED("medium", "3"), SLOW("slow", "1")
}
