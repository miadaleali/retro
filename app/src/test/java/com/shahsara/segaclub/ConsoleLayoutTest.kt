package com.shahsara.segaclub

import org.junit.Assert.assertTrue
import org.junit.Test

class ConsoleLayoutTest {
    @Test fun controllerRailsLeaveAnUnobstructedViewport() {
        for ((width,height) in listOf(568 to 320, 640 to 360, 780 to 360, 900 to 412, 1024 to 768)) {
            for (console in RetroConsole.entries) {
                val deck = consoleLayout(width.toFloat(),height.toFloat(),console)
                assertTrue(deck.left + deck.right < width * .60f)
                assertTrue(deck.bottom + deck.pad + 84f < height)
                assertTrue(deck.bottom + deck.gridHeight + 43f < height)
                if (console == RetroConsole.SEGA) {
                    assertTrue(deck.key > 46f && deck.inset > 10f)
                    assertTrue(deck.gridWidth > deck.key * 3 + 12)
                    assertTrue(deck.gridHeight > deck.key * 2 + 6)
                }
            }
        }
    }
}
