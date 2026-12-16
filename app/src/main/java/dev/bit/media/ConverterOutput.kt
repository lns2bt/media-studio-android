package dev.bit.media

/** Choices concern the output tracks, not the input container. */
internal class ConverterOutput(videoSource: Boolean, audioOnly: Boolean) {
    private val extracting = videoSource && audioOnly
    val default = if (extracting) LocalFormat.MP3 else LocalFormat.ORIGINAL
    val formats = buildList {
        add(LocalFormat.ORIGINAL)
        add(LocalFormat.COPY)
        if (audioOnly || !videoSource) addAll(listOf(LocalFormat.MP3, LocalFormat.AAC, LocalFormat.OPUS, LocalFormat.FLAC, LocalFormat.WAV))
        else addAll(listOf(LocalFormat.H264, LocalFormat.VP9, LocalFormat.GIF, LocalFormat.WEBP))
    }
}
