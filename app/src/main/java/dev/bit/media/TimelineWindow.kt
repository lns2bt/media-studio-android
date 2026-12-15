package dev.bit.media

import kotlin.math.ceil
import kotlin.math.roundToLong

/** Source time in milliseconds. Use doubles until the last step, even for long recordings. */
internal data class TimelineWindow(val duration: Long, val left: Double = 0.0, val span: Double = duration.toDouble()) {
    val right get() = left + span
    val zoom get() = duration / span
    fun fraction(time: Long) = ((time - left) / span).toFloat()
    fun time(fraction: Float) = (left + span * fraction).roundToLong().coerceIn(0, duration)

    // Keep the source time under the fingers fixed across a combined pinch and pan.
    fun transform(anchor: Float, scale: Double, shift: Float = 0f): TimelineWindow {
        val width = (span / scale).coerceIn(minOf(duration.toDouble(), 250.0), duration.toDouble())
        val origin = left + anchor * span - (anchor + shift) * width
        return copy(left = origin.coerceIn(0.0, duration - width), span = width)
    }

    fun centered(time: Long) = copy(left = (time - span / 2).coerceIn(0.0, duration - span))
}

/** End is exclusive. Average frame rate is only an estimate on variable-rate material. */
internal fun endPreviewMs(start: Long, end: Long, fps: Double): Long {
    if (fps !in 0.1..1000.0) return maxOf(start, end - 40)
    val last = ceil(end * fps / 1000.0 - 1e-8) - 1
    // ExoPlayer decodes the first frame at or after the seek time. Rounding up
    // a fractional frame timestamp would already ask for the next frame.
    return (last * 1000.0 / fps).toLong().coerceIn(start, end - 1)
}
