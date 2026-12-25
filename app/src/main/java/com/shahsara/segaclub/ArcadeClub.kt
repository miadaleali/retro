package com.shahsara.segaclub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Draw the cabinet controls on a sixteen-pixel grid so each glyph scales cleanly.
private fun pixelIcon(name: String, vararg rows: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 16f, 16f).apply {
        path(fill = SolidColor(Color.Black)) {
            val left = (16 - rows.maxOf { it.length }) / 2f
            val top = (16 - rows.size) / 2f
            rows.forEachIndexed { y, row ->
                row.forEachIndexed { x, cell ->
                    if (cell == '#') {
                        moveTo(left + x, top + y)
                        horizontalLineToRelative(1f)
                        verticalLineToRelative(1f)
                        horizontalLineToRelative(-1f)
                        close()
                    }
                }
            }
        }
    }.build()

internal val cabinetIcon = pixelIcon("Cabinet",
    "..##########..", ".############.", ".##........##.", ".##........##.",
    ".##........##.", ".############.", "..##########..", "..#..#..#..#..",
    ".############.", "##..........##", ".############.", "..##......##..")
internal val talkIcon = pixelIcon("Talk",
    ".###########.", "#############", "##.........##", "##.#.#.#...##",
    "##.........##", "#############", ".#####.......", ".###.........", ".#...........")
internal val crownIcon = pixelIcon("Crown",
    "......#......", "#....###....#", "##..#####..##", "#############",
    ".###########.", ".##..###..##.", "..#########..", ".............", "..#########..")

@Composable
internal fun PalaceBanner(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().heightIn(min = 148.dp)) {
        Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = Brush.verticalGradient(0f to Color.Black, .58f to Color.Black, 1f to Color.Transparent)
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            }) {
            ShahsaraAssetImage(
                assetPath = if (SegaColors.isDark) "arcade/night.png" else "arcade/day.png",
                modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop
            )
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                listOf(Color.Transparent, Color(0x55211A32), Color(0xF0211933)))))
        }
        Column(Modifier.align(Alignment.CenterStart).padding(start = 18.dp, bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(crownIcon, null, tint = Color(0xFFFFCF80), modifier = Modifier.size(26.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 25.sp)
            Text(subtitle, color = Color(0xFFFFDFB4), fontSize = 12.sp)
        }
    }
}

@Composable
internal fun ClubNavigation(chat: Boolean, selectChat: (Boolean) -> Unit, libraryLabel: String = "بازی‌ها") {
    Row(Modifier.fillMaxWidth().clip(SegaDimens.ShapeMd).background(SegaColors.SurfacePrimary)
        .border(1.dp, SegaColors.BorderStrong, SegaDimens.ShapeMd).selectableGroup().padding(4.dp)) {
        listOf(false, true).forEach { channel ->
            val selected = channel == chat
            val ink = if (selected) Color.White else SegaColors.TextSecondary
            Row(Modifier.weight(1f).padding(horizontal = 2.dp)
                .arcadeTab(selected) { selectChat(channel) }.heightIn(min = 44.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(if (channel) talkIcon else cabinetIcon, null, tint = ink)
                Spacer(Modifier.width(8.dp))
                Text(if (channel) "گفت‌وگو" else libraryLabel, style = SegaTypography.BodyBold, color = ink)
            }
        }
    }
}

@Composable
internal fun ArcadeLibrary(controller: SegaAppController, modifier: Modifier = Modifier, featured: Boolean = false) {
    val retro = SHAHSARA_RETRO_GAMES.first { it.isSegaConsole }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!featured) Text("بازی‌ها", style = SegaTypography.Headline)
        val cards = listOf("hokm", "shelem", "spades", "backgammon", "mench", "11", "dooz", "domino", "checkers", "chess").map { id ->
            SHAHSARA_CARD_GAMES.first { it.id == id }
        }
        GameGrid(listOf(retro) + cards, controller)
        if (!featured) {
            Text("کنسول‌های دیگر", style = SegaTypography.Title)
            GameGrid(SHAHSARA_RETRO_GAMES.filterNot { it.isSegaConsole }, controller)
            val upcoming = SHAHSARA_CARD_GAMES.filterNot { it in cards }
            if (upcoming.isNotEmpty()) {
                Text("بازی‌های دیگر · به‌زودی", style = SegaTypography.Title)
                GameGrid(upcoming, controller)
            }
        }
    }
}

@Composable
private fun GameGrid(games: List<ShahsaraGameCatalogItem>, controller: SegaAppController) {
    games.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            row.forEach { game ->
                val rim = when (game.id) {
                    "hokm", "spades" -> SegaColors.EmeraldSuccess
                    "backgammon" -> SegaColors.GenesisGold
                    "shelem" -> SegaColors.RubyDanger
                    else -> SegaColors.SegaBlueLight
                }
                Column(Modifier.weight(1f).aspectRatio(1f)
                    .arcadeKey(SegaColors.SurfacePrimary, rim, SegaDimens.ShapeLg) {
                        val console = RetroConsole.entries.firstOrNull { it.key == game.id }
                        when {
                            game.id == "backgammon" -> controller.currentScreen = AppScreen.BACKGAMMON
                            game.id in listOf("hokm", "shelem", "spades", "mench", "11", "dooz", "domino", "checkers", "chess") -> {
                                controller.dominoLobby = game.id == "domino"
                                controller.chessLobby = game.id == "chess"
                                controller.checkersLobby = game.id == "checkers"
                                controller.doozLobby = game.id == "dooz"
                                controller.pasurLobby = game.id == "11"
                                controller.menchLobby = game.id == "mench"
                                controller.spadesLobby = game.id == "spades"
                                controller.shelemLobby = game.id == "shelem"
                                controller.currentScreen = AppScreen.HOKM_LOBBY
                            }
                            game.isSegaConsole || console != null -> {
                                if (!game.isSegaConsole && !SegaCore.available)
                                    controller.showToast("این کنسول به نسخهٔ بومی ARM64 نیاز دارد.")
                                else {
                                    controller.retroConsole = console ?: RetroConsole.SEGA
                                    controller.currentScreen = AppScreen.SEGA_LOBBY
                                }
                            }
                            else -> controller.showToast("«${game.titleFa}» به‌زودی به باشگاه می‌آید")
                        }
                    }.background(Brush.verticalGradient(listOf(rim.copy(alpha = .23f), Color.Transparent)))
                    .padding(bottom = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ShahsaraAssetImage(game.iconAsset, modifier = Modifier.fillMaxWidth().weight(1f),
                        contentScale = ContentScale.Fit)
                    Text(game.titleFa, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold,
                        color = SegaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun MessageBubble(mine: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterStart else Alignment.CenterEnd) {
        Column(Modifier.fillMaxWidth(.90f).clip(SegaDimens.ShapeMd)
            .background(if (mine) SegaColors.SurfaceInteractive else SegaColors.SurfacePrimary)
            .border(1.dp, if (mine) SegaColors.SegaBlueGlow.copy(alpha = .55f) else SegaColors.BorderSubtle, SegaDimens.ShapeMd)
            .padding(horizontal = 12.dp, vertical = 8.dp), content = content)
    }
}

@Composable
internal fun PlayerMessage(message: ChatMessage, currentUserId: String?, showSeat: Boolean = false) {
    MessageBubble(message.senderId == currentUserId) {
        Text(if (showSeat) "${message.senderName} · دسته ${message.controller}" else message.senderName,
            style = SegaTypography.Caption, color = SegaColors.SegaBlueGlow)
        Text(message.text, style = SegaTypography.Body)
    }
}

@Composable
internal fun LobbyMarquee(hokm: Boolean, roomCount: Int, onlineCount: Int, cardTitle: String = "حکم", consoleTitle: String = "سگا", back: () -> Unit, create: () -> Unit) {
    val ink = if (SegaColors.isDark) Color(0xFFFFEED7) else SegaColors.TextPrimary
    val ground = if (!SegaColors.isDark) SegaColors.SurfaceInteractive else if (hokm) Color(0xFF17463E) else Color(0xFF453058)
    Row(Modifier.fillMaxWidth().clip(SegaDimens.ShapeLg).background(ground)
        .border(1.dp, SegaColors.BorderStrong, SegaDimens.ShapeLg).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SegaIconButton(Icons.AutoMirrored.Filled.ArrowBack, back, contentDescription = "بازگشت به باشگاه",
            containerColor = if (SegaColors.isDark) Color.Black.copy(alpha = .2f) else SegaColors.SurfacePrimary, contentColor = ink, borderColor = ink.copy(alpha = .35f))
        Column(Modifier.weight(1f)) {
            Text(if (hokm) "تالار $cardTitle" else "آرکید $consoleTitle", color = ink, fontWeight = FontWeight.Black, fontSize = 19.sp)
            Text("$roomCount میز · $onlineCount آنلاین", color = ink, fontSize = 11.sp)
        }
        SegaButton(if (hokm) "ساخت میز" else "ساخت اتاق", create, icon = if (hokm) crownIcon else cabinetIcon,
            containerColor = Color(0xFFFFD397), contentColor = Color(0xFF38223B), height = 42.dp)
    }
}
