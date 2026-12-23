package com.shahsara.segaclub

private fun String.searchKey() = lowercase().mapNotNull { c ->
    when (c) {
        'ي', 'ى' -> 'ی'
        'ك' -> 'ک'
        'ـ' -> null
        else -> c.digitToIntOrNull()?.digitToChar() ?: c.takeIf { it.isLetterOrDigit() }
    }
}.joinToString("")

private val featuredSeries = listOf(
    listOf("mortalkombat", "مورتالکامبت", "مارتالکامبت", "مورتالکمبت", "مارتالکمبت"),
    listOf("comix", "کمیکس", "کومیکس"),
    listOf("sunsetriders", "سانسترایدرز", "کابویها"),
    listOf("tinytoon", "تاینیتون"),
    listOf("sonic", "سونیک"),
    listOf("goldenax", "گلدناکس", "تبرطلایی"),
    listOf("streetsofrage", "bareknuckle", "شورشدرشهر"),
    listOf("contra", "کنترا"),
    listOf("tmnt", "teenagemutantninjaturtles", "لاکپشتهاینینجا"),
    listOf("gunstarheroes"), listOf("aladdin"), listOf("earthwormjim"),
    listOf("streetfighter"), listOf("battletoads"), listOf("bomberman")
)

internal class SearchableGame(val game: SegaGame) {
    private val titles = listOf(game.title, game.titleFa).map { it.searchKey() }
    private val aliases = featuredSeries.firstOrNull { names ->
        names.any { name -> titles.any { name in it } }
    }.orEmpty()
    val popular = aliases.isNotEmpty()
    private val fields = titles + aliases + listOf(game.id.searchKey(), game.variant.searchKey())

    fun matches(key: String) = fields.any { key in it }
}

internal fun List<SearchableGame>.filterGames(query: String, popularOnly: Boolean): List<SegaGame> {
    val key = query.searchKey()
    return filter { (!popularOnly || it.popular) && it.matches(key) }.map { it.game }
}
