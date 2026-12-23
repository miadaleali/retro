package com.shahsara.segaclub

import java.io.IOException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal fun retroCatalogPath(native: Boolean) = if (native) "/games?nintendo=1" else "/games"

internal data class LibraryPage(
    val games: List<SegaGame>,
    val next: Int? = null,
    val limited: Boolean = false
)

internal const val ROM_BASE = "https://shahsara.com/sega-api/roms/"

// The importer publishes the index and its files under the existing static ROM route.
private fun staticCartridges(index: String): List<SegaGame> {
    val catalog = JSONObject().put("games", JSONArray(index))
    return parseRetroCatalog(catalog).orEmpty().map { game ->
        val path = if (game.id.startsWith("md_")) "library/" else ""
        val cover = game.coverUrl.replaceFirst(ROM_BASE + "covers/", ROM_BASE + "library/covers/")
        game.copy(romUrl = "$ROM_BASE$path${game.id}.md", coverUrl = cover)
    }
}

internal fun loadLibraryPage(offset: Int, sessionGames: List<SegaGame>, get: (String) -> String): LibraryPage {
    var defaults = sessionGames.filter { it.console == RetroConsole.SEGA }
    try {
        val response = JSONObject(get("/library?offset=$offset"))
        val games = parseRetroCatalog(response) ?: throw IOException("Invalid catalog")
        if (games.isNotEmpty() && response.optInt("importedCount", -1) != 0) {
            val next = response.optInt("nextOffset", -1).takeIf { it > offset }
            return LibraryPage(games, next)
        }
        if (games.isNotEmpty()) defaults = games
    } catch (e: IOException) {
        if (offset > 0) throw e
    } catch (e: JSONException) {
        if (offset > 0) throw e
    }
    if (offset > 0) throw IOException("Missing catalog page")

    val imported = try {
        staticCartridges(get("/roms/library/catalog.json"))
    } catch (_: IOException) {
        emptyList()
    } catch (_: JSONException) {
        emptyList()
    }
    if (imported.isNotEmpty()) return LibraryPage((imported + defaults).distinctBy { it.id })
    if (defaults.isEmpty()) throw IOException("No cartridges available")
    return LibraryPage(defaults, limited = true)
}

internal fun parseRetroCatalog(payload: JSONObject): List<SegaGame>? {
    val entries = payload.optJSONArray("games") ?: return null
    val games = buildList {
        for (index in 0 until entries.length()) {
            val item = entries.optJSONObject(index) ?: continue
            if (item.optString("id").isBlank() || item.optString("romUrl").isBlank()) continue
            val console = item.optString("consoleType")
            if (console.isNotEmpty() && RetroConsole.entries.none { it.key == console }) continue
            add(parseGame(item))
        }
    }
    if (entries.length() > 0 && games.isEmpty()) return null
    return games.distinctBy { it.id }
}

internal fun parseGame(o: JSONObject) = SegaGame(
    id = o.optString("id", "umk3"),
    title = o.optString("title").ifBlank { o.optString("titleFa").ifBlank { o.optString("id") } },
    titleFa = o.optString("titleFa").ifBlank { o.optString("title").ifBlank { o.optString("id") } },
    genre = o.optString("genre", "اکشن"),
    players = o.optString("players", "2 نفره"),
    romUrl = o.optString("romUrl"),
    coverColor = o.optString("coverColor", "#B71C1C"),
    badge = o.optString("badge", "🔥"),
    coverUrl = o.optString("coverUrl"),
    variant = o.optString("variant"),
    sha256 = o.optString("sha256"),
    byteSize = o.optLong("byteSize"),
    console = RetroConsole.entries.firstOrNull { it.key == o.optString("consoleType") } ?: RetroConsole.SEGA
)


internal fun SegaGame.catalogJson() = JSONObject().put("id", id).put("title", title)
    .put("titleFa", titleFa).put("players", players).put("genre", genre).put("badge", badge)
    .put("romUrl", romUrl).put("consoleType", console.key).put("coverColor", coverColor)
    .put("coverUrl", coverUrl).put("variant", variant).put("sha256", sha256).put("byteSize", byteSize)
