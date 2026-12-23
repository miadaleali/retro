package com.shahsara.segaclub

import org.json.JSONObject
import org.json.JSONArray

internal enum class NardPhase { OPENING, ROLL, MOVE, WON }
internal data class NardMove(val from: Int, val to: Int, val die: Int)
internal data class NardGame(val points: List<Int>, val bar: List<Int>, val off: List<Int>, val turn: Int, val phase: NardPhase, val dice: List<Int>, val left: List<Int>, val version: Int, val passed: Boolean = false, val last: NardMove? = null, val lastPlayer: Int = 0,
    val target: Int = 1, val score: List<Int> = listOf(0,0), val cube: Int = 1,
    val owner: Int = -1, val offered: Boolean = false, val crawford: Boolean = target == 1,
    val usedCrawford: Boolean = crawford, val missed: List<Int> = listOf(0,0), val counted: Boolean = false
) {
    val actor get() = if (offered) 1 - turn else turn
    val canDouble get() = phase == NardPhase.ROLL && !offered && !crawford && cube < 64 &&
        (owner == -1 || owner == turn)
    val finished get() = phase == NardPhase.WON && score[turn] >= target

    fun nextHand(): NardGame {
        val noCube = !usedCrawford && target - 1 in score
        return start(target).copy(score = score, version = version + 1, missed = missed,
            crawford = noCube, usedCrawford = usedCrawford || noCube)
    }

    private fun won(multiplier: Int) = copy(phase = NardPhase.WON, offered = false, left = emptyList(),
        score = score.mapIndexed { i, n -> if (i == turn) n + cube * multiplier else n })

    fun doubleAction(kind: String): NardGame {
        val next = copy(version = version + 1, last = null)
        return when {
            kind == "double" && canDouble -> next.copy(offered = true)
            kind == "take" && offered -> next.copy(offered = false, owner = actor, cube = cube * 2)
            kind == "drop" && offered -> next.won(1)
            else -> this
        }
    }

    fun recordAction(next: NardGame, auto: Boolean): NardGame {
        val counts = missed.toMutableList()
        if (!auto) counts[actor] = 0 else if (!counted) counts[actor]++
        return next.copy(missed = counts, counted = auto && next.actor == actor && next.phase == NardPhase.MOVE)
    }

    companion object {
        fun start(target: Int = 1) = NardGame(listOf(-2,0,0,0,0,5,0,3,0,0,0,-5,5,0,0,0,-3,0,-5,0,0,0,0,2), listOf(0,0), listOf(0,0), 0, NardPhase.OPENING, emptyList(), emptyList(), 0, target = target)
        fun fromJson(o: JSONObject): NardGame {
            fun array(key: String) = o.getJSONArray(key).let { a -> List(a.length()) { a.getInt(it) } }
            val last = o.optJSONObject("last")
            val state = NardGame(array("points"), array("bar"), array("off"), o.getInt("turn"),
                NardPhase.valueOf(o.getString("phase").uppercase()), array("dice"), array("left"),
                o.getInt("version"), o.optBoolean("passed"), last?.let {
                    NardMove(it.getInt("from"), it.getInt("to"), it.getInt("die"))
                }, last?.getInt("player") ?: 0,
                target = o.optInt("target", 1), score = if (o.has("score")) array("score") else listOf(0,0),
                cube = o.optInt("cube", 1), owner = o.optInt("owner", -1), offered = o.optBoolean("offered"),
                crawford = o.optBoolean("crawford", true), usedCrawford = o.optBoolean("usedCrawford", true),
                missed = if (o.has("missed")) array("missed") else listOf(0,0), counted = o.optBoolean("counted"))
            require(state.score.size == 2 && state.missed.size == 2)
            require(state.turn in 0..1 && state.lastPlayer in 0..1 && state.points.size == 24)
            require(state.bar.size == 2 && state.off.size == 2 && state.points.all { it in -15..15 })
            require((state.bar + state.off).all { it in 0..15 })
            require(state.dice.size <= 2 && state.left.size <= 4 && (state.left + state.dice).all { it in 1..6 })
            state.last?.let { require(it.from in 0..24 && (it.to in 0..23 || it.to == 25)) }
            return state
        }
    }
    private fun home(i: Int) = if (turn == 0) i < 6 else i >= 18
    private fun candidates(die: Int): List<NardMove> {
        val sign = if (turn == 0) 1 else -1
        val allHome = bar[turn] == 0 && points.indices.none { points[it] * sign > 0 && !home(it) }
        val sources = if (bar[turn] > 0) listOf(24) else points.indices.filter { points[it] * sign > 0 }
        return sources.mapNotNull { from -> var to = if (from == 24) (if (turn == 0) 24 - die else die - 1) else from - sign * die
            if (to !in 0..23) { if (!allHome) return@mapNotNull null; val distance = if (turn == 0) from + 1 else 24 - from; if (die > distance && points.indices.any { points[it] * sign > 0 && (it - from) * sign > 0 }) return@mapNotNull null; to = 25 }
            if (to in 0..23 && points[to] * sign < -1) null else NardMove(from, to, die)
        }
    }
    private fun choices() = left.distinct().flatMap(::candidates)
    private fun step(m: NardMove): NardGame {
        val sign = if (turn == 0) 1 else -1; val p = points.toMutableList(); val b = bar.toMutableList(); val o = off.toMutableList()
        if (m.from == 24) b[turn]-- else p[m.from] -= sign
        if (m.to == 25) o[turn]++ else { if (p[m.to] == -sign) { b[1-turn]++; p[m.to] = 0 }; p[m.to] += sign }
        val l = left.toMutableList().apply { remove(m.die) }
        return copy(points=p, bar=b, off=o, left=l, version=version+1, last=m, lastPlayer=turn)
    }
    private fun depth(memo: MutableMap<String, Int>): Int {
        if (left.isEmpty()) return 0
        val key = "${points}/${bar}/${left}"
        memo[key]?.let { return it }
        var best = 0
        for (m in choices()) { best = maxOf(best, 1 + step(m).depth(memo)); if (best == left.size) break }
        memo[key] = best
        return best
    }
    fun legal(): List<NardMove> {
        if (phase != NardPhase.MOVE) return emptyList()
        val moves = choices(); if (moves.isEmpty()) return emptyList()
        val memo = mutableMapOf<String, Int>(); val counts = moves.map { 1 + step(it).depth(memo) }; val longest = counts.maxOrNull() ?: 0
        var result = moves.filterIndexed { i, _ -> counts[i] == longest }
        if (longest == 1) { val high = result.maxOf { it.die }; result = result.filter { it.die == high } }
        return result
    }
    fun roll(next: () -> Int): NardGame {
        require(!offered && (phase == NardPhase.OPENING || phase == NardPhase.ROLL))
        val a = next()
        val b = next()
        val opening = phase == NardPhase.OPENING
        val rolled = copy(dice = listOf(a,b), version = version + 1, passed = false, last = null, lastPlayer = 0)
        if (opening && a == b) return rolled
        val first = if (opening && b > a) 1 else turn
        val nextGame = rolled.copy(turn = first, phase = NardPhase.MOVE,
            left = if (a == b) List(4) { a } else rolled.dice)
        return if (nextGame.choices().isEmpty()) nextGame.endTurn().copy(passed = true) else nextGame
    }

    private fun endTurn() = copy(turn = 1 - turn, phase = NardPhase.ROLL, left = emptyList())

    fun move(m: NardMove): NardGame {
        require(m in legal())
        val next = step(m)
        if (next.off[turn] == 15) {
            val loser = 1 - turn
            val back = next.bar[loser] > 0 || next.points.indices.any {
                home(it) && next.points[it] * (if (loser == 0) 1 else -1) > 0
            }
            return next.won(if (next.off[loser] > 0) 1 else if (back) 3 else 2)
        }
        return if (next.choices().isEmpty()) next.endTurn() else next
    }

    fun snapshot() = JSONObject().put("points", JSONArray(points)).put("bar", JSONArray(bar))
        .put("off", JSONArray(off)).put("turn", turn).put("phase", phase.name.lowercase())
        .put("dice", JSONArray(dice)).put("left", JSONArray(left)).put("version", version)
        .put("target",target).put("score", JSONArray(score)).put("cube",cube).put("owner",owner)
        .put("offered",offered).put("crawford",crawford).put("usedCrawford",usedCrawford)
        .put("missed",JSONArray(missed)).put("counted",counted)
        .put("passed", passed).put("last", last?.let {
            JSONObject().put("from",it.from).put("to",it.to).put("die",it.die).put("player",lastPlayer)
        })
}
