package com.shahsara.segaclub

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class NardRulesTest {
    @Test fun cubeChangesHandsAndCrawfordHappensOnce() {
        val game = NardGame.start(3).copy(phase = NardPhase.ROLL)
        val offer = game.doubleAction("double")
        assertEquals(1, offer.actor)
        val taken = NardGame.fromJson(offer.snapshot()).doubleAction("take")
        assertEquals(2, taken.cube)
        assertFalse(taken.canDouble)
        val dropped = taken.copy(turn = 1).doubleAction("double").doubleAction("drop")
        assertEquals(listOf(0,2), dropped.score)
        val crawford = dropped.nextHand()
        assertTrue(crawford.crawford)
        assertFalse(crawford.copy(phase = NardPhase.ROLL).canDouble)
        assertFalse(crawford.copy(score = listOf(1,2)).nextHand().crawford)
    }

    @Test fun boardTouchesMatchBothRowsBarAndSeparateBearingOffTrays() {
        for (seat in 0..1) {
            for (point in 0..23) {
                val y = if (point < 12) 545f else 55f
                assertEquals(point,nardHitPoint(nardFileX(point),y,seat))
            }
            assertEquals(24,nardHitPoint(500f,55f,seat))
            assertEquals(25,nardHitPoint(1021f,if(seat==0) 545f else 55f,seat))
            assertNull(nardHitPoint(1021f,if(seat==0) 55f else 545f,seat))
            assertNull(nardHitPoint(1021f,300f,seat))
            assertNull(nardHitPoint(-1f,100f,seat))
        }
    }
    @Test fun openingTieAndForcedHigherDie() {
        val tied = NardGame.start().roll { 4 }
        assertEquals(NardPhase.OPENING, tied.phase)
        assertTrue(tied.left.isEmpty())
        val points = MutableList(24) { 0 }
        points[5] = 1
        points[0] = -2
        val position = tied.copy(phase=NardPhase.MOVE, points=points, left=listOf(2,3))
        assertEquals(listOf(NardMove(5,2,3)),position.legal())
    }

    @Test fun playedGamesFinishAndSnapshotsRestoreEveryMove() {
        repeat(8) { seed ->
            val random = Random(seed)
            var g = NardGame.start()
            while (g.phase != NardPhase.WON) {
                assertTrue(g.version < 4000)
                g = if (g.phase == NardPhase.MOVE) {
                    val m = g.legal().random(random)
                    if (g.bar[g.turn] > 0) assertEquals(24,m.from)
                    g.move(m)
                } else g.roll { random.nextInt(1,7) }
                for (side in 0..1) {
                    val pieces = g.points.sumOf { (it * if (side == 0) 1 else -1).coerceAtLeast(0) }
                    assertEquals(15,pieces + g.bar[side] + g.off[side])
                }
                assertEquals(g,NardGame.fromJson(g.snapshot()))
            }
            assertEquals(15,g.off[g.turn])
        }
    }
}
