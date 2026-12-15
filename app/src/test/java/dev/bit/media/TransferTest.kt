package dev.bit.media

import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    @Test fun progressHandlesMissingMeasurements() {
        assertEquals(Transfer(32, "12MiB · 4MiB/s · ≈ 1:05 left"), Transfer.parse("TRANSFER: 32.2%|12MiB| 4MiB/s|65"))
        assertEquals(Transfer(null, ""), Transfer.parse("TRANSFER:NA|NA|Unknown|NA"))
        assertEquals(Transfer(100, ""), Transfer.parse("TRANSFER:100%|||0"))
    }

    @Test fun streamChoicesCombineOnlyWhenNeeded() {
        val video = SourceFormat(1080, true, false, 100, "137")
        val audio = SourceFormat(null, false, true, 10, "140")
        val combined = SourceFormat(720, true, true, 80, "22")
        assertEquals("137+ba", Streams(video).selector(Mode.BOTH))
        assertEquals("137+140", Streams(video, audio).selector(Mode.BOTH))
        assertEquals(110L, Streams(video, audio).bytes(Mode.BOTH))
        assertNull(Streams(video).bytes(Mode.BOTH))
        assertEquals("22", Streams(combined).selector(Mode.BOTH))
        assertEquals("22", Streams(combined).selector(Mode.AUDIO))
        assertNull(Streams(audio).selector(Mode.VIDEO))
    }
}
