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
    val hokm = SHAHSARA_CARD_GAMES.first { it.id == "hokm" }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!featured) Text("بازی‌ها", style = SegaTypography.Headline)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(retro, hokm, SHAHSARA_CARD_GAMES.first { it.id == "shelem" }).forEach { game ->
                val console = game.isSegaConsole
                val deep = when {
                    !SegaColors.isDark -> SegaColors.BackgroundElevated
                    console -> Color(0xFF352448)
                    game.id == "hokm" -> Color(0xFF143D3C)
                    else -> Color(0xFF492536)
                }
                val light = when {
                    console -> if (SegaColors.isDark) Color(0xFF764D8F) else Color(0xFFDFEDF7)
                    game.id == "hokm" -> if (SegaColors.isDark) Color(0xFF316F62) else Color(0xFFC5F1DE)
                    else -> if (SegaColors.isDark) Color(0xFF924961) else Color(0xFFFFDFD2)
                }
                val ink = if (SegaColors.isDark) Color.White else SegaColors.TextPrimary
                Column(Modifier.weight(1f)
                    .arcadeKey(deep, light, SegaDimens.ShapeLg) {
                        if (console) controller.retroConsole = RetroConsole.SEGA
                        controller.spadesLobby = false
                        controller.shelemLobby = game.id == "shelem"
                        controller.currentScreen = if (console) AppScreen.SEGA_LOBBY else AppScreen.HOKM_LOBBY
                    }.background(Brush.verticalGradient(listOf(light.copy(alpha = .8f), Color.Transparent)))
                    .padding(10.dp)) {
                    Text(if (console) "GENESIS" else game.subtitleFa, color = ink, fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace, letterSpacing = 1.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ShahsaraAssetImage(game.iconAsset, modifier = Modifier.fillMaxWidth().height(78.dp),
                        contentScale = ContentScale.Fit)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(game.titleFa, fontSize = 21.sp, fontWeight = FontWeight.Black, color = ink)
                            Text(if (console) "دو نفره" else "چهار نفره", color = ink, fontSize = 11.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Default.PlayArrow, null, tint = SegaColors.GenesisGold)
                    }
                }
            }
        }
        val spades = SHAHSARA_CARD_GAMES.first { it.id == "spades" }
        Row(Modifier.fillMaxWidth()
            .arcadeKey(SegaColors.SurfaceElevated, SegaColors.GenesisGold, SegaDimens.ShapeLg) {
                controller.shelemLobby = false
                controller.spadesLobby = true
                controller.currentScreen = AppScreen.HOKM_LOBBY
            }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ShahsaraAssetImage(spades.iconAsset, modifier = Modifier.size(62.dp), contentScale = ContentScale.Fit)
            Column(Modifier.weight(1f)) {
                Text(spades.titleFa, style = SegaTypography.Title)
                Text("چهار نفره · تیمی با دوستان یا ربات", style = SegaTypography.Caption)
            }
            Icon(Icons.Default.PlayArrow, "ورود به اسپیدز", tint = SegaColors.GenesisGold)
        }
        val nard = SHAHSARA_CARD_GAMES.first { it.id == "backgammon" }
        Row(Modifier.fillMaxWidth()
            .arcadeKey(SegaColors.SurfaceElevated, SegaColors.GenesisGold, SegaDimens.ShapeLg) { controller.currentScreen=AppScreen.BACKGAMMON }
            .padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            ShahsaraAssetImage(nard.iconAsset,modifier=Modifier.size(62.dp),contentScale=ContentScale.Fit)
            Column(Modifier.weight(1f)) {
                Text("تخته‌نرد",style=SegaTypography.Title)
                Text("میز خاتم · دو نفره",style=SegaTypography.Caption)
            }
            Icon(Icons.Default.PlayArrow,"ورود به تخته‌نرد",tint=SegaColors.GenesisGold)
        }
        if (featured) return@Column
        CatalogShelf("کنسول‌های دیگر", SHAHSARA_RETRO_GAMES.filterNot { it.isSegaConsole }, controller)
        CatalogShelf("بازی‌های کارتی و فکری دیگر", SHAHSARA_CARD_GAMES.filterNot { it.id in setOf("hokm","shelem","spades","backgammon") }, controller)
    }
}

@Composable
private fun CatalogShelf(title: String, games: List<ShahsaraGameCatalogItem>, controller: SegaAppController) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = SegaTypography.Title)
            if (games.none { game -> RetroConsole.entries.any { it.key == game.id } }) Text("به‌زودی", style = SegaTypography.Caption)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(games, key = { it.id }) { game ->
                Column(Modifier.width(98.dp)
                    .arcadeKey(SegaColors.SurfaceElevated, SegaColors.BorderStrong) {
                        val console = RetroConsole.entries.firstOrNull { it.key == game.id }
                        if (console == null) controller.showToast("«${game.titleFa}» به‌زودی به باشگاه می‌آید")
                        else if (!SegaCore.available) controller.showToast("این کنسول به نسخهٔ بومی ARM64 نیاز دارد.")
                        else {
                            controller.retroConsole = console
                            controller.currentScreen = AppScreen.SEGA_LOBBY
                        }
                    }
                    .padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ShahsaraAssetImage(game.iconAsset, modifier = Modifier.size(48.dp), contentScale = ContentScale.Fit)
                    Text(game.titleFa, style = SegaTypography.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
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
