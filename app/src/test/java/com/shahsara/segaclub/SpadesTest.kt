package com.shahsara.segaclub

import org.junit.Assert.*
import org.junit.Test

class SpadesTest {
    private val room = HokmRoomInfo("table", "Spades", "host", targetScore = 500, spades = true,
        seats = List(4) { if (it == 0) HokmPlayerSlot(it, userId = "host") else HokmPlayerSlot(it) })

    @Test fun botsFinishAllThirteenTricksAndRotateOpener() {
        var state = HokmEngine.createInitialGame(room)
        assertEquals(3, state.players.count { it.isBot })
        assertEquals(52, state.playerHands.flatten().distinct().size)
        assertEquals(CardSuit.SPADE, state.trumpSuit)
        assertNull(HokmEngine.bid(state, 1, 2))
        assertNull(HokmEngine.bid(state, 0, 14))
        for (seat in listOf(0, 3, 2, 1)) {
            state = HokmEngine.bid(state, seat, estimateSpadesBid(state.playerHands[seat]))!!
            state = HokmGameState.fromJson(state.toJson())
        }
        repeat(13) {
            repeat(4) {
                val seat = state.currentTurnSeatIndex
                val legal = HokmEngine.legalCards(state, state.playerHands[seat])
                val card = HokmBot.chooseCard(state)
                assertTrue(card in legal)
                state = HokmEngine.playCard(state, seat, card).first!!
            }
            assertEquals(HokmPhase.TRICK_COMPLETE, state.phase)
            state = HokmEngine.finalizeCompletedTrick(state)
        }
        assertEquals(HokmPhase.HAND_COMPLETE, state.phase)
        assertEquals(13, state.teamTricksThisHand.sum())
        val next = HokmEngine.startNewHand(HokmGameState.fromJson(state.toJson()))
        assertEquals(state.teamScore, next.teamScore)
        assertEquals(state.spades!!.bags, next.spades!!.bags)
        assertEquals(3, next.currentTurnSeatIndex)
        assertEquals(List(4) { -1 }, next.spades!!.bids)
        assertEquals(HokmPhase.BIDDING, next.phase)
    }

    @Test fun breakSpadesAndFollowSuit() {
        val spade = HokmCard(CardSuit.SPADE, CardRank.TWO)
        val ace = HokmCard(CardSuit.HEART, CardRank.ACE)
        val hand = listOf(spade, ace)
        val game = HokmEngine.createInitialGame(room).copy(phase = HokmPhase.PLAYING)
        assertEquals(listOf(ace), HokmEngine.legalCards(game, hand))
        assertEquals(listOf(spade), HokmEngine.legalCards(game, listOf(spade)))
        val lead = listOf(TrickPlay(0, ace))
        assertEquals(listOf(ace), HokmEngine.legalCards(game.copy(currentTrickPlays = lead), hand))
        val broken = game.copy(completedTricks = listOf(CompletedTrick(lead + TrickPlay(3, spade), 3)))
        assertEquals(hand, HokmEngine.legalCards(broken, hand))
        assertTrue(HokmEngine.beats(spade, ace, CardSuit.HEART, CardSuit.SPADE))
    }

    @Test fun nilBagsAndFailedContract() {
        val round = SpadesRound(listOf(0, 4, 5, 3), listOf(9, 0))
        assertEquals(51 to 0, round.score(0, listOf(0, 3, 6, 4)))
        assertEquals(-50 to 9, round.score(0, listOf(1, 4, 4, 4)))
        assertEquals(-70 to 0, round.score(1, listOf(0, 3, 7, 3)))
    }

    @Test fun hokmStillStartsWithFiveCards() {
        val state = HokmEngine.createInitialGame(room.copy(spades = false, targetScore = 7))
        assertNull(state.spades)
        assertEquals(HokmPhase.SELECTING_TRUMP, state.phase)
        assertTrue(state.playerHands.all { it.size == 5 })
    }
}
