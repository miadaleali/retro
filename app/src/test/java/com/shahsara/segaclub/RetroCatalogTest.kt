package com.shahsara.segaclub

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RetroCatalogTest {
    private val starter = parseGame(JSONObject("""{"id":"starter","romUrl":"starter.md"}"""))

    @Test fun featuredGamesIncludeSeriesAndRegionalTitles() {
        val titles = listOf("Ultimate Mortal Kombat 3", "Mortal Kombat II", "Comix Zone",
            "Sunset Riders", "Tiny Toon Adventures", "Sonic & Knuckles", "Sonic Spinball",
            "Golden Axe III", "Streets of Rage 2", "Bare Knuckle III", "Contra: Hard Corps")
        val games = (titles + "Chess").map { title ->
            SearchableGame(parseGame(JSONObject().put("id", title).put("title", title)))
        }
        assertEquals(titles, games.filterGames("", true).map { it.title })
        assertEquals(2, games.filterGames("شورش در شهر", true).size)
        assertEquals(2, games.filterGames("مارتال کامبت", true).size)
        assertEquals(2, games.filterGames("سونيك", true).size)
        assertEquals("Tiny Toon Adventures", games.filterGames("tinyTOON", true).single().title)
        assertTrue(games.filterGames("chess", true).isEmpty())
        assertEquals("Chess", games.filterGames("chess", false).single().titleFa)
    }

    @Test fun searchNormalizesDigitsAndSpacingAcrossConsoles() {
        for (console in RetroConsole.entries) {
            val game = starter.copy(console = console, title = "Test-2", titleFa = "بازی ۲")
            val games = listOf(SearchableGame(game))
            assertEquals(listOf(game), games.filterGames("بازي2", false))
            assertEquals(listOf(game), games.filterGames("TEST ۲", false))
        }
    }

    @Test fun updateRequiresANewerVersionAndNotes() {
        val json = JSONObject("""{"versionCode":41,"versionName":"1.1.2","changes":["جست‌وجو"]}""")
        assertEquals(listOf("جست‌وجو"), parseUpdate(json, 40)?.changes)
        assertNull(parseUpdate(json, 41))
        assertNull(parseUpdate(json, 42))
        json.remove("changes")
        assertNull(parseUpdate(json, 40))
    }

    @Test fun localSoloStartsAsPlayerOneWithoutAnOnlineSeat() {
        val user = UserProfile("42", username = "host", displayName = "Host")
        val room = localSoloRoom(user, starter)
        assertTrue(room.localSolo && room.solo)
        assertEquals("playing", room.status)
        assertEquals(user.id, room.hostId)
        assertEquals(1, room.seat1?.controller)
        assertNull(room.seat2)
        assertFalse(room.voiceEnabled || room.chatEnabled)
    }

    @Test fun serverPagesRemainLazyAndFailuresDoNotAppendStarterGames() {
        val page = loadLibraryPage(0, listOf(starter)) { path ->
            assertEquals("/library?offset=0", path)
            """{"importedCount":2,"nextOffset":1,"games":[{"id":"a","romUrl":"a.md"}]}"""
        }
        assertEquals(1, page.next)
        assertEquals("a", page.games.single().id)
        assertFalse(page.limited)
        assertThrows(java.io.IOException::class.java) {
            loadLibraryPage(1, listOf(starter)) { throw java.io.IOException() }
        }
    }

    @Test fun missingApiReadsStaticIndexAndResolvesCoverAndCartridgePaths() {
        val page = loadLibraryPage(0, listOf(starter)) { path ->
            when (path) {
                "/library?offset=0" -> throw java.io.IOException("HTTP 404")
                "/roms/library/catalog.json" -> """[{"id":"md_123","romUrl":"md_123.md","coverUrl":"${ROM_BASE}covers/test.jpg"}]"""
                else -> error(path)
            }
        }
        assertFalse(page.limited)
        assertEquals(listOf("md_123","starter"), page.games.map { it.id })
        assertEquals("${ROM_BASE}library/md_123.md", page.games.first().romUrl)
        assertEquals("${ROM_BASE}library/covers/test.jpg", page.games.first().coverUrl)
    }

    @Test fun unavailableLibraryLabelsStarterGamesAsLimited() {
        val page = loadLibraryPage(0, listOf(starter)) { path ->
            if (path.startsWith("/library")) """{"importedCount":0,"games":[]}"""
            else "<html>Not found</html>"
        }
        assertTrue(page.limited)
        assertEquals(listOf(starter), page.games)
    }

    @Test fun nativeRequestsNintendoAndReadsMixedList() {
        assertEquals("/games?nintendo=1", retroCatalogPath(true))
        assertEquals("/games", retroCatalogPath(false))
        val catalog = parseRetroCatalog(JSONObject("""{"games":[
            {"id":"sonic2","romUrl":"sonic2.md"}, null,
            {"id":"nes_battletoads_dd","consoleType":"nintendo_nes","romUrl":"battle.nes"},
            {"id":"nes_battletoads_dd","consoleType":"nintendo_nes","romUrl":"battle.nes"},
            {"id":"snes_bomberman","consoleType":"super_nintendo","romUrl":"bomb.sfc"}
        ]}"""))
        assertEquals(listOf(RetroConsole.SEGA, RetroConsole.NES, RetroConsole.SNES), catalog?.map { it.console })
    }

    @Test fun distinguishesEmptyCatalogFromInvalidResponse() {
        assertEquals(emptyList<SegaGame>(), parseRetroCatalog(JSONObject("""{"games":[]}""")))
        assertNull(parseRetroCatalog(JSONObject("{}")))
        assertNull(parseRetroCatalog(JSONObject("""{"games":[{}]}""")))
    }
}
