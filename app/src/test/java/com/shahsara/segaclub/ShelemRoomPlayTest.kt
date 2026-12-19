package com.shahsara.segaclub

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShelemRoomPlayTest {
    @Test fun roomSettingsSurviveTheExistingFortyCharacterNameLimit() {
        for (jokers in listOf(false, true)) for (aerial in listOf(false, true)) for (passes in listOf(false,true)) {
            val rules = ShelemRules(jokers, aerial, passes)
            for (target in if (jokers) listOf(400,800,1200,1600) else listOf(400,665,1165)) {
                val text = ShelemRoomLabel(target,rules,"دوستان ".repeat(12)).encode()
                assertTrue(text.length <= 40)
                val restored = ShelemRoomLabel.parse(text)!!
                assertEquals(target,restored.target)
                assertEquals(rules,restored.rules)
                assertTrue(restored.name.startsWith("دوستان"))
            }
        }
        assertNull(ShelemRoomLabel.parse("شلم دوستان"))
    }

    private fun game() = JSONObject("""{
        "id":"match","round":3,"version":19,"declarer":2,"turn":1,"phase":"play",
        "score":[-145,60],"tricks":[1,2],"hands":[["Ac"],["JR","Ks","5d"],["JB"],["9h"]],
        "kitty":["3d","7c","2s","10h"],"captured":[[],[]],"trump":"s","table":[{"seat":2,"card":"10s"}]
    }""")

    @Test fun theScreenGetsOnlyItsHandAndFollowsTrumpWithAJoker() {
        val state = game()
        val own = ShelemRoomState.view(state,1)
        assertFalse(own.has("hands"))
        assertFalse(own.has("captured"))
        assertEquals(0,own.getJSONArray("kitty").length())
        assertEquals("""["JR","Ks"]""",own.getJSONArray("legal").toString())
        state.put("phase","exchange").put("turn",2)
        assertEquals(4,ShelemRoomState.view(state,2).getJSONArray("kitty").length())
        assertEquals(0,ShelemRoomState.view(state,1).getJSONArray("kitty").length())
    }

    @Test fun finalScoreAndRosterSurviveTransportAndReconnect() {
        val state = game().put("phase","result").put("result",JSONObject().put("over",true))
        val seats = JSONArray().put(JSONObject().put("seatIndex",1).put("userId","me"))
        val base = JSONObject().put("roomId","HKAB").put("stateVersion",25L)
            .put("adminSeatIndex",1).put("rosterVersion",4).put("players",seats)
        val wire = ShelemRoomState.update(base,state)
        val received = JSONObject(wire.toString())
        assertEquals("GAME_OVER",received.getString("phase"))
        assertEquals("SCORE_REACHED",received.getJSONObject("gameResult").getString("reason"))
        assertEquals(1,received.getJSONObject("gameResult").getInt("winnerTeamIndex"))
        assertEquals("match",received.getString("matchId"))
        assertEquals(4,received.getInt("rosterVersion"))
        assertEquals(seats.toString(),received.getJSONArray("players").toString())
        assertTrue(received.getLong("stateVersion") > base.getLong("stateVersion"))
        assertEquals("Ks",ShelemRoomState.view(received.getJSONObject("roomShelem"),1).getJSONArray("hand").getString(1))
    }

    @Test fun clockUsesHokmInactivityThresholdsAndAllowsTimeForDecisions() {
        val game=game()
        val slot=HokmPlayerSlot(1,userId="me")
        assertEquals(7000L,ShelemRoomState.turnTimeoutMs(game,slot))
        assertEquals(3000L,ShelemRoomState.turnTimeoutMs(game,slot.copy(botRoundsPlayed=1)))
        assertEquals(2000L,ShelemRoomState.turnTimeoutMs(game,slot.copy(botRoundsPlayed=10)))
        assertEquals(15000L,ShelemRoomState.turnTimeoutMs(game.put("phase","bid"),slot))
        assertEquals(20000L,ShelemRoomState.turnTimeoutMs(game.put("phase","exchange"),slot))
        assertEquals(800L,ShelemRoomState.turnTimeoutMs(game,slot.copy(isBot=true)))
    }

    @Test fun legacyViewsRecoverPointsAcrossACollectedTrickAndDuplicateUpdates() {
        val before=game().put("phase","trick").put("turn",1)
            .put("table",JSONArray(listOf("JR","5s","As","7h").map { JSONObject().put("card",it) }))
            .put("handPoints",JSONArray(listOf(10,25)))
        val after=game().put("tricks",JSONArray(listOf(1,3)))
        after.remove("captured")
        assertEquals("[10,70]",ShelemRoomState.handPoints(after,before).toString())
        after.put("handPoints",ShelemRoomState.handPoints(after,before))
        assertEquals("[10,70]",ShelemRoomState.handPoints(after,after).toString())
    }
}
