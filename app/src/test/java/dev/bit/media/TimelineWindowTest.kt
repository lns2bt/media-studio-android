package dev.bit.media

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineWindowTest {
    @Test fun pinchTracksTheMovingMidpointOnLongRecordings() {
        val full = TimelineWindow(7_200_000)
        val zoom = full.transform(.75f, 4.0, -.25f)
        assertEquals(5_400_000L, zoom.time(.5f))
        assertEquals(.5f, zoom.fraction(5_400_000), .00001f)
        assertEquals(1_800_000.0, zoom.span, .01)
    }

    @Test fun scrollingAndZoomCannotLeaveTheSource() {
        val full = TimelineWindow(18_000)
        val zoom = full.transform(.5f, 1000.0)
        assertEquals(250.0, zoom.span, 0.0)
        assertEquals(0L, zoom.transform(0f, 1.0, 100f).time(0f))
        assertEquals(18_000L, zoom.transform(0f, 1.0, -100f).time(1f))
        assertEquals(full, zoom.transform(.5f, .001))
        assertEquals(TimelineWindow(1), TimelineWindow(1).transform(.25f, 3.0))
    }

    @Test fun endPreviewTargetsLastIncludedFrameRatherThanNearestExcludedFrame() {
        assertEquals(9033L, endPreviewMs(4055, 9055, 30.0))
        assertEquals(8966L, endPreviewMs(4055, 9000, 30.0))
        assertEquals(17983L, endPreviewMs(0, 18000, 60.0))
        assertEquals(4055L, endPreviewMs(4055, 4056, 30.0))
        assertEquals(0L, endPreviewMs(0, 3, 0.0))
    }
}
