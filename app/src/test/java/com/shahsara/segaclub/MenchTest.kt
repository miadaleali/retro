package com.shahsara.segaclub

import org.junit.Assert.*
import org.junit.Test

class MenchTest {
    @Test fun trackIsSharedAndFinishLanesAndBasesAreSeparate() {
        val track = List(40) { menchPoint(0, 0, it) }
        assertEquals(40, track.distinct().size)
        val privateCells = mutableSetOf<androidx.compose.ui.geometry.Offset>()
        for (seat in 0..3) {
            for (step in 0..39) {
                val point = menchPoint(seat, 0, step)
                assertEquals(track[(step + 10 * seat) % 40], point)
                assertEquals(1f, (point - menchPoint(seat, 0, step + 1)).getDistance(), .001f)
            }
            repeat(4) {
                assertTrue(privateCells.add(menchPoint(seat, it, -1)))
                assertTrue(privateCells.add(menchPoint(seat, it, 40 + it)))
            }
        }
        assertTrue(privateCells.none { it in track })
    }
}
