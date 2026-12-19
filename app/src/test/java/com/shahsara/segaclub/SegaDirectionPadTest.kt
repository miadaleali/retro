package com.shahsara.segaclub

import org.junit.Assert.assertEquals
import org.junit.Test

class SegaDirectionPadTest {
    @Test fun rollingFromUpToRightPassesThroughTheDiagonal() {
        for (size in listOf(96, 144, 432)) {
            fun direction(x: Float, y: Float) = segaDirectionAt(x * size, y * size, size, size)
            assertEquals(1, direction(.50f, .10f))
            assertEquals(9, direction(.77f, .23f))
            assertEquals(8, direction(.90f, .50f))
            assertEquals(10, direction(.77f, .77f))
            assertEquals(2, direction(.50f, .90f))
            assertEquals(6, direction(.23f, .77f))
            assertEquals(4, direction(.10f, .50f))
            assertEquals(5, direction(.23f, .23f))
            assertEquals(0, direction(.52f, .50f))
            assertEquals(0, direction(.99f, .99f))
        }
    }

    @Test fun oppositeContactsCancelOnlyTheirSharedAxis() {
        assertEquals(1, resolveSegaDirections(1 or 4 or 8))
        assertEquals(8, resolveSegaDirections(8 or 1 or 2))
        assertEquals(0, resolveSegaDirections(15))
        assertEquals(10, resolveSegaDirections(2 or 8))
    }
}
