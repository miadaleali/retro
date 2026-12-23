package com.shahsara.segaclub

import org.json.JSONArray
import org.json.JSONObject

data class SpadesRound(
    val bids: List<Int> = List(4) { -1 },
    val bags: List<Int> = listOf(0, 0),
    val delta: List<Int> = listOf(0, 0)
) {
    fun toJson() = JSONObject().put("bids", JSONArray(bids))
        .put("bags", JSONArray(bags)).put("delta", JSONArray(delta))

    companion object {
        fun read(data: JSONObject) = SpadesRound(
            List(4) { data.optJSONArray("bids")?.optInt(it, -1) ?: -1 },
            List(2) { data.optJSONArray("bags")?.optInt(it) ?: 0 },
            List(2) { data.optJSONArray("delta")?.optInt(it) ?: 0 }
        )
    }

    fun score(team: Int, wins: List<Int>): Pair<Int, Int> {
        val seats = listOf(team, team + 2)
        val contract = seats.sumOf { bids[it] }
        val taken = seats.sumOf { wins[it] }
        val extra = (taken - contract).coerceAtLeast(0)
        val totalBags = bags[team] + extra
        val nil = seats.filter { bids[it] == 0 }.fold(0) { n, seat -> n + (if (wins[seat] == 0) 100 else -100) }
        val points = if (taken >= contract) contract * 10 + extra else -contract * 10
        return (points + nil - 100 * (totalBags / 10)) to (totalBags % 10)
    }

    fun finish(state: HokmGameState): HokmGameState {
        val wins = List(4) { seat -> state.completedTricks.count { it.winnerSeatIndex == seat } }
        val scores = List(2) { score(it, wins) }
        val totals = List(2) { state.teamScore[it] + scores[it].first }
        val leader = if (totals[0] > totals[1]) 0 else 1
        val over = totals[leader] >= state.targetScore && totals[0] != totals[1]
        return state.copy(
            phase = if (over) HokmPhase.GAME_OVER else HokmPhase.HAND_COMPLETE,
            spades = copy(bags = scores.map { it.second }, delta = scores.map { it.first }),
            teamScore = totals,
            gameResult = if (over) GameResult(leader, totals, GameEndReason.SCORE_REACHED) else null
        )
    }
}

internal fun estimateSpadesBid(hand: List<HokmCard>): Int {
    val high = hand.count { card ->
        card.rank == CardRank.ACE || (card.rank == CardRank.KING && hand.count { it.suit == card.suit } >= 2)
    }
    val trumps = hand.count { it.suit == CardSuit.SPADE }
    return (high + (trumps - 3).coerceAtLeast(0)).coerceIn(1, 13)
}
