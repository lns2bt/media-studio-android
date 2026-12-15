package dev.bit.media

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Presentation order, not decode order. Use the same millisecond grid as the editor and FFmpeg. */
internal class FrameIndex(
    private val duration: Long,
    private val fps: Double,
    private val frames: LongArray = longArrayOf(),
    val keys: LongArray = longArrayOf(),
) {
    val indexed get() = frames.isNotEmpty()
    val canStep get() = indexed || fps in 0.1..1000.0
    val count = if (indexed) frames.size else if (canStep) ceil(duration * fps / 1000).toInt() else 0

    private fun time(frame: Int) = if (indexed) frames[frame] else (frame * 1000.0 / fps).toLong()

    // Paused seeks decode the first sample at/after the time. OUT is exclusive.
    fun number(ms: Long, out: Boolean = false, playing: Boolean = false): Int {
        if (!canStep) return -1
        val at = if (indexed) {
            val i = frames.binarySearch(ms)
            if (i < 0) -i - 1 else i
        } else ceil(ms * fps / 1000.0 - 1e-8).toInt()
        val before = out || (playing && at < count && time(at) > ms)
        return (if (before) at - 1 else at).coerceIn(0, count - 1)
    }

    fun firstIncluded(start: Long) = if (indexed) time(number(start)) else start

    fun lastIncluded(start: Long, end: Long) = if (indexed)
        time(number(end, out = true)).coerceIn(start, end - 1)
    else endPreviewMs(start, end, fps)

    fun playingFrameTime(ms: Long) = if (canStep) time(number(ms, playing = true)) else ms

    fun step(ms: Long, forward: Boolean, out: Boolean = false, playing: Boolean = false): Long {
        if (!canStep) return ms
        val n = number(ms, out, playing) + if (forward) 1 else -1
        return if (n in 0 until count) time(n) else ms
    }

    fun key(ms: Long, forward: Boolean): Long? {
        val i = keys.binarySearch(ms)
        val next = if (i >= 0) i + 1 else -i - 1
        return keys.getOrNull(if (forward) next else if (i >= 0) i - 1 else next - 1)
    }

    fun snap(ms: Long, tolerance: Long): Long {
        if (ms <= 0 || ms >= duration || keys.isEmpty()) return ms
        val i = keys.binarySearch(ms)
        if (i >= 0) return ms
        val right = -i - 1
        val before = keys.getOrNull(right - 1)
        val after = keys.getOrNull(right)
        val nearest = when {
            before == null -> after
            after == null || ms - before <= after - ms -> before
            else -> after
        }
        return nearest?.takeIf { abs(it - ms) <= tolerance } ?: ms
    }

    /** Bound drawing work on intra-only video and on long, zoomed-out sources. */
    fun visibleKeys(window: TimelineWindow, pixels: Int): List<Long> {
        if (keys.isEmpty()) return emptyList()
        val spacing = maxOf(1L, floor(window.span / pixels.coerceIn(1, 200)).toLong())
        val marks = mutableListOf<Long>()
        var target = window.time(0f)
        while (target <= window.right) {
            val i = keys.binarySearch(target)
            val mark = keys.getOrNull(if (i >= 0) i else -i - 1) ?: break
            if (mark > window.right) break
            marks.add(mark)
            target = mark + spacing
        }
        return marks
    }
}
