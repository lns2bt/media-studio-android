package dev.bit.media

import org.junit.Assert.*
import org.junit.Test

class EditsTest {
    @Test fun speedChangesBothTracksAndFadesFollowOutputTime() {
        val e = Edits(speed = 4.0, volume = 75, fadeIn = 250, fadeOut = 500, height = 720)
        assertEquals(1000L, e.outputMs(4000))
        assertEquals("atrim=duration=4000ms,asetpts=PTS-STARTPTS,atempo=2.0,atempo=2.0,volume=0.75," +
            "afade=t=in:d=250ms,afade=t=out:st=500ms:d=500ms", e.audioFilter(4000))
        assertTrue(e.videoFilter(4000).startsWith("trim=duration=4000ms,setpts=(PTS-STARTPTS)/4.0,scale=-2:'min(ih,720)'"))
    }

    @Test fun slowClipAndFadesStayInBounds() {
        val e = Edits(speed = 0.25, fadeOut = 3000)
        assertEquals(2000L, e.outputMs(500))
        assertTrue(e.audioFilter(500).endsWith("atempo=0.5,atempo=0.5,afade=t=out:st=0ms:d=2000ms"))
        assertFalse(Edits(mute = true).needsEncoder)
        assertTrue(Edits(volume = 99).needsEncoder)
    }

    @Test fun presetEndsAtFileBoundaryAndAcceptsDecimalComma() {
        assertEquals(8000L, selectionEnd(3000, 5, 12000))
        assertEquals(12000L, selectionEnd(9000, 15, 12000))
        assertEquals(62500L, LocalTime.parse("1:02,5"))
    }
}
