package com.shahsara.segaclub

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import java.security.SecureRandom
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Metadata kept in the room name by servers that only know four-seat Hokm rooms. */
internal data class ShelemRoomLabel(val target: Int, val rules: ShelemRules, val name: String) {
    fun encode(): String {
        val flags = (if (rules.jokers) 1 else 0) + (if (rules.aerial) 2 else 0) + (if (rules.threePass) 4 else 0)
        return "شلم [$target/$flags] ${name.lineSequence().joinToString(" ")}".take(40).trimEnd()
    }

    companion object {
        private val pattern = Regex("""شلم \[(400|665|800|1165|1200|1600)/([0-7])] (.+)""")
        fun parse(value: String): ShelemRoomLabel? {
            val groups = pattern.matchEntire(value)?.groupValues ?: return null
            val flags = groups[2].toInt()
            return ShelemRoomLabel(groups[1].toInt(), ShelemRules(flags and 1 != 0, flags and 2 != 0, flags and 4 != 0), groups[3])
        }
    }
}

/** Runs bundled rules only. No page, network requests or JavaScript-to-Android bridge. */
@SuppressLint("SetJavaScriptEnabled")
internal class ShelemRoomPlay(private val context: Context) {
    private var runtime: WebView? = null
    private val random = SecureRandom()
    private val source by lazy {
        fun read(path: String) = context.assets.open(path).bufferedReader().use { it.readText() }
        val rules = read("shelem.js")
        val adapter = read("shelem/table.js")
        """
        (function(request, entropy, matchId) {
          try {
            const module = {exports:{}};
            const require = () => ({ randomInt: n => entropy[n], randomUUID: () => matchId });
            $rules
            $adapter
            return JSON.stringify({game:stepShelem(module.exports,request)});
          } catch (e) { return JSON.stringify({error:String(e.message || e)}); }
        })
        """.trimIndent()
    }

    fun step(request: JSONObject, result: (JSONObject?, String?) -> Unit) {
        try {
            val js = runtime ?: WebView(context).also {
                it.settings.javaScriptEnabled = true
                it.settings.allowFileAccess = false
                it.settings.allowContentAccess = false
                it.settings.blockNetworkLoads = true
                runtime = it
            }
            // Fisher-Yates draws once for each bound per deal.
            val entropy = JSONArray(List(55) { if (it > 1) random.nextInt(it) else 0 })
            val argument = JSONObject.quote(request.toString()).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
            js.evaluateJavascript("$source(JSON.parse($argument),$entropy,'${UUID.randomUUID()}')") { raw ->
                val response = runCatching { JSONObject(JSONTokener(raw).nextValue() as String) }.getOrNull()
                result(response?.optJSONObject("game"), response?.optString("error")?.takeIf { it.isNotBlank() })
            }
        } catch (_: RuntimeException) {
            result(null, null)
        }
    }

    fun close() {
        runtime?.destroy()
        runtime = null
    }
}

internal object ShelemRoomState {
    fun turnTimeoutMs(game: JSONObject, slot: HokmPlayerSlot): Long {
        if (slot.isBot || slot.isEmpty) return 800L
        val red = game.optJSONArray("red")
        val voted = red != null && (0 until red.length()).any { red.getInt(it) == slot.seatIndex }
        val normal = HokmConstants.getTurnTimeoutMs(slot, voted)
        return normal + when (game.optString("phase")) {
            "bid" -> 8000L
            "exchange" -> 13000L
            else -> 0L
        }
    }

    private fun cardPoints(card: String): Int = when {
        card == "JR" -> 25
        card == "JB" -> 20
        card.dropLast(1) in listOf("A","10") -> 10
        card.dropLast(1) == "5" -> 5
        else -> 0
    }

    // Older snapshots only publish completed tricks. Recover their running total when observable.
    fun handPoints(game: JSONObject, previous: JSONObject?): JSONArray? {
        game.optJSONObject("result")?.optJSONArray("points")?.let { return it }
        game.optJSONArray("handPoints")?.let { return it }
        val tricks = game.getJSONArray("tricks")
        val captured = game.optJSONArray("captured")
        if (captured != null) return JSONArray(List(2) { team ->
            val cards = captured.getJSONArray(team)
            tricks.getInt(team)*5 + (0 until cards.length()).sumOf { cardPoints(cards.getString(it)) }
        })
        if (tricks.getInt(0)+tricks.getInt(1)==0) return JSONArray(listOf(0,0))
        if (previous == null || previous.optString("id") != game.optString("id") ||
            previous.optInt("round") != game.optInt("round")) return null
        val before = previous.optJSONArray("handPoints") ?: return null
        val oldTricks = previous.getJSONArray("tricks")
        if ((0..1).all { oldTricks.getInt(it)==tricks.getInt(it) }) return before
        val table = previous.getJSONArray("table")
        val team = previous.getInt("turn") % 2
        if (previous.getString("phase") != "trick" || table.length()!=4 ||
            tricks.getInt(team)!=oldTricks.getInt(team)+1 || tricks.getInt(1-team)!=oldTricks.getInt(1-team)) return null
        val won = 5 + (0 until 4).sumOf { cardPoints(table.getJSONObject(it).getString("card")) }
        return JSONArray(List(2) { before.getInt(it) + if (it==team) won else 0 })
    }

    fun view(game: JSONObject, seat: Int): JSONObject {
        val view = JSONObject()
        for (key in game.keys()) if (key !in setOf("hands","kitty","captured")) view.put(key,game.get(key))
        val hands = game.getJSONArray("hands")
        val hand = hands.getJSONArray(seat)
        val kitty = game.getJSONArray("kitty")
        val phase = game.getString("phase")
        handPoints(game,null)?.let { view.put("handPoints",it) }
        view.put("hand",hand).put("counts",JSONArray(List(4) { hands.getJSONArray(it).length() }))
        view.put("kittySize",kitty.length()).put("kitty",
            if (phase == "exchange" && game.getInt("declarer") == seat) kitty else JSONArray())
        val legal = JSONArray()
        if (phase == "play" && game.getInt("turn") == seat) {
            val table = game.getJSONArray("table")
            val cards = List(hand.length()) { hand.getString(it) }
            fun suit(card: String) = if (card == "JB" || card == "JR") game.optString("trump") else card.takeLast(1)
            val lead = table.optJSONObject(0)?.getString("card")?.let(::suit)
            val follows = cards.filter { suit(it) == lead }
            for (card in follows.ifEmpty { cards }) legal.put(card)
        }
        return view.put("legal",legal)
    }

    fun update(base: JSONObject, game: JSONObject): JSONObject {
        val wire = JSONObject(base.toString())
        val score = game.getJSONArray("score")
        val phase = game.getString("phase")
        val over = phase == "ended" || game.optJSONObject("result")?.optBoolean("over") == true
        wire.put("phase",when {
            over -> "GAME_OVER"
            phase == "result" -> "HAND_COMPLETE"
            phase == "trick" -> "TRICK_COMPLETE"
            else -> "PLAYING"
        })
        wire.put("roomShelem",game).put("matchId",game.getString("id"))
            .put("teamScore",score).put("handsPlayed",game.getInt("round"))
            .put("currentTurnSeatIndex",game.getInt("turn"))
            .put("currentTrickPlays",game.getJSONArray("table"))
            .put("stateVersion", maxOf(System.currentTimeMillis(),base.optLong("stateVersion")+1))
        val player = wire.optJSONArray("players")?.optJSONObject(game.getInt("turn"))
        val owner = player?.takeUnless { it.optBoolean("isBot") }?.optString("userId").orEmpty()
        val key = listOf(game.getString("id"),game.getInt("round"),phase,game.getInt("turn"),game.optInt("bid"),
            game.optString("tricks"),game.getJSONArray("table").length(),owner).joinToString("/")
        if (base.optString("shelemTurnKey") != key) wire.put("shelemTurnStartedAt",System.currentTimeMillis())
        wire.put("shelemTurnKey",key).put("shelemTurnOwner",owner)
        if (over) wire.put("gameResult",JSONObject().put("reason",if (phase == "ended") "VOTE_END" else "SCORE_REACHED")
            .put("winnerTeamIndex",if (phase == "ended") -1 else if (score.getInt(0)>score.getInt(1)) 0 else 1)
            .put("finalScore",score))
        return wire
    }
}
