package com.shahsara.segaclub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

private val covers = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

@Composable
internal fun CartridgeLibrary(controller: SegaAppController, history: Boolean, pick: (SegaGame) -> Unit) {
    val console = controller.retroConsole
    val sega = console == RetroConsole.SEGA
    val games = remember { mutableStateListOf<SearchableGame>() }
    var next by remember { mutableStateOf<Int?>(0) }
    var requested by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var limited by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var popular by rememberSaveable { mutableStateOf(false) }
    val session = if (sega) emptyList() else controller.gamesCatalog.filter { it.console == console }
    val completeSearch = popular || query.isNotBlank()

    LaunchedEffect(history, next, requested, completeSearch, attempt, session) {
        if (history) return@LaunchedEffect
        if (session.isNotEmpty()) {
            games.clear()
            games.addAll(session.distinctBy { it.id }.map(::SearchableGame))
            error = false
            next = null
            return@LaunchedEffect
        }
        val offset = next ?: return@LaunchedEffect
        if (error || (!completeSearch && offset != requested)) return@LaunchedEffect
        try {
            val page = if (sega) controller.libraryPage(offset) else {
                val catalog = controller.fetchRetroCatalog() ?: throw java.io.IOException()
                LibraryPage(catalog.filter { it.console == console })
            }
            val existing = games.mapTo(mutableSetOf()) { it.game.id }
            val entries = page.games.filter { it.console == console && existing.add(it.id) }
            games.addAll(withContext(Dispatchers.Default) { entries.map(::SearchableGame) })
            limited = page.limited
            next = page.next
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }

    val shown = if (history) controller.recentCartridges() else
        remember(games.size, session, query, popular) { games.filterGames(query, popular) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!history) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("همهٔ بازی‌ها", "محبوب‌ترین‌ها").forEachIndexed { index, label ->
                    val active = popular == (index == 1)
                    Box(Modifier.weight(1f).height(42.dp).arcadeTab(active) { popular = index == 1 },
                        contentAlignment = Alignment.Center) {
                        Text(label, style = SegaTypography.BodyBold,
                            color = if (active) Color.White else SegaColors.TextSecondary)
                    }
                }
            }
            SegaTextField(query, { query = it }, "جست‌وجوی بازی به فارسی یا انگلیسی", Modifier.fillMaxWidth())
        }
        key(history, popular, query) {
            LazyVerticalGrid(columns = GridCells.Adaptive(140.dp), modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!history && limited) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("فهرست کامل سرور در دسترس نیست. فقط ${games.size} بازی اولیه نمایش داده می‌شود.",
                                style = SegaTypography.Body)
                            SegaOutlinedButton("تلاش دوباره", {
                                games.clear()
                                limited = false
                                requested = 0
                                next = 0
                                attempt++
                            })
                        }
                    }
                }
                items(shown, key = { it.id }) { game -> CartridgeTile(game) { pick(game) } }
                if (!history && next != null) {
                    val offset = next!!
                    item(key = "page-$offset", span = { GridItemSpan(maxLineSpan) }) {
                        if (error) SegaOutlinedButton("دریافت دوبارهٔ فهرست", { error = false; attempt++ })
                        else {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                            if (!completeSearch) LaunchedEffect(offset) { requested = offset }
                        }
                    }
                } else if (shown.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(if (history) "بازی‌هایی که باز می‌کنی اینجا نمایش داده می‌شوند." else when {
                            query.isNotBlank() -> "بازی‌ای پیدا نشد."
                            popular -> "هنوز بازی محبوبی برای این کنسول ثبت نشده است."
                            else -> "هنوز کارتریجی ثبت نشده است."
                        },
                            modifier = Modifier.padding(12.dp), style = SegaTypography.Body)
                    }
                }
            }
        }
    }
}

@Composable
private fun CartridgeTile(game: SegaGame, select: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, game.coverUrl) {
        value = covers.get(game.coverUrl)
        if (value == null && (game.coverUrl.startsWith(ROM_BASE + "covers/") ||
                game.coverUrl.startsWith(ROM_BASE + "library/covers/"))) {
            value = withContext(Dispatchers.IO) {
                try {
                    val connection = URL(game.coverUrl).openConnection().apply { connectTimeout = 8000; readTimeout = 10000 }
                    connection.getInputStream().use { BitmapFactory.decodeStream(it) }?.also { covers.put(game.coverUrl, it) }
                } catch (_: java.io.IOException) { null }
            }
        }
    }
    Column(Modifier.fillMaxWidth()
        .arcadeKey(SegaColors.SurfacePrimary, SegaColors.BorderStrong, onClick = select)
        .padding(2.dp).clip(SegaDimens.ShapeMd)) {
        Box(Modifier.fillMaxWidth().aspectRatio(.84f).background(Brush.linearGradient(listOf(
            parseHexColor(game.coverColor), Color(0xFF18252E)))), contentAlignment = Alignment.Center) {
            val cover = bitmap
            if (cover != null) Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.VideogameAsset, null, tint = Color(0xFFF4CD88), modifier = Modifier.size(40.dp))
                Text(game.console.titleFa, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }
        Column(Modifier.padding(10.dp)) {
            Text(game.titleFa, style = SegaTypography.BodyBold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (game.variant.isNotBlank()) Text(game.variant, style = SegaTypography.Caption,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
