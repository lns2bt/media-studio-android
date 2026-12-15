package dev.bit.media

import org.junit.Assert.*
import org.junit.Test

class FrameIndexTest {
    private val video = FrameIndex(400, 25.0,
        longArrayOf(0, 33, 75, 110, 183, 270, 350), longArrayOf(0, 110, 270))

    @Test fun irregularPresentationTimesOverrideTheAverageRate() {
        assertEquals(75L, video.step(33, true))
        assertEquals(110L, video.step(183, false))
        assertEquals(350L, video.step(350, true))
        assertEquals(0L, video.step(0, false))
        assertEquals(3, video.number(105))
        assertEquals(2, video.number(105, playing = true))
        assertEquals(75L, video.playingFrameTime(105))
        assertEquals(110L, video.playingFrameTime(110))
        assertEquals(110L, video.firstIncluded(76))
        assertEquals(75L, video.lastIncluded(0, 110))
        assertEquals(110L, video.lastIncluded(0, 111))
        assertEquals(110L, video.step(110, true, out = true))
        assertEquals(270L, video.step(400, false, out = true))
    }

    @Test fun keyframeNavigationIsStrictAndSnapIsLocal() {
        assertNull(video.key(0, false))
        assertEquals(110L, video.key(109, true))
        assertEquals(270L, video.key(110, true))
        assertEquals(110L, video.key(270, false))
        assertNull(video.key(275, true))
        assertEquals(110L, video.snap(103, 7))
        assertEquals(103L, video.snap(103, 6))
        assertEquals(400L, video.snap(400, 200))
        assertEquals(listOf(110L), video.visibleKeys(TimelineWindow(400, 60.0, 180.0), 200))
    }

    @Test fun estimatedStepsDoNotAccumulateRoundingError() {
        val estimated = FrameIndex(100_000, 30_000.0 / 1001)
        var ms = 0L
        repeat(1500) { ms = estimated.step(ms, true) }
        assertEquals(50_050L, ms)
        repeat(1500) { ms = estimated.step(ms, false) }
        assertEquals(0L, ms)
        assertFalse(FrameIndex(500, 0.0).canStep)
    }
}
