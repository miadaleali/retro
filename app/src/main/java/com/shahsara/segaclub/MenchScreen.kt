package com.shahsara.segaclub

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.delay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val menchColors = listOf(Color(0xFFFF565D), Color(0xFF31D698), Color(0xFFFFC544), Color(0xFF519FFF))
internal val menchNames = listOf("قرمز", "سبز", "زرد", "آبی")

@Composable
internal fun SocialTableLobby(controller: SegaAppController) {
    var chat by rememberSaveable { mutableStateOf(false) }
    HokmLobbyScreen(controller) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SegaOutlinedButton("دوستان", {
                controller.fetchFriends()
                controller.showFriendsModal = true
            }, Modifier.weight(1f), Icons.Rounded.People)
            SegaOutlinedButton("گفتگوی باشگاه", { chat = true }, Modifier.weight(1f), Icons.Rounded.Forum)
        }
    }
    if (chat) {
        var input by rememberSaveable { mutableStateOf("") }
        SegaModalDialog("گفتگوی باشگاه", onDismiss = { chat = false }) {
            ClubChatPanel(controller, Modifier.heightIn(180.dp, 380.dp), input, { input = it }) {
                chat = false
                controller.joinHokmRoom(it)
            }
        }
    }
}

@Composable
internal fun MenchScreen(controller: SegaAppController) {
    val room = controller.currentHokmRoom ?: return
    val game = controller.menchState ?: return
    val me = controller.myHokmSeat
    val turn = game.getInt("turn")
    val winner = game.getInt("winner")
    val die = game.getInt("die")
    val last = game.optJSONObject("last")
    val pieces = remember(game) {
        val rows = game.getJSONArray("pieces")
        List(4) { seat -> List(4) { rows.getJSONArray(seat).getInt(it) } }
    }
    val moves = remember(game, me) {
        val indices = game.getJSONArray("moves")
        if (me == turn) List(indices.length()) { indices.getInt(it) } else emptyList()
    }
    val deadline = controller.menchDeadline
    val duration = when {
        winner >= 0 -> 10000L
        room.seats[turn].isEmpty || game.optBoolean("auto") ||
            (die > 0 && game.getJSONArray("moves").length() == 0) -> 900L
        die > 0 -> 10000L
        else -> 15000L
    }
    fun timeLeft() = (deadline - SystemClock.elapsedRealtime()).coerceIn(0L, duration)
    val clock = remember(deadline, duration) { mutableLongStateOf(timeLeft()) }
    LaunchedEffect(clock) {
        while (clock.longValue > 0) {
            delay(40)
            clock.longValue = timeLeft()
        }
    }
    val seconds by remember(clock) { derivedStateOf { (clock.longValue + 999) / 1000 } }
    val version = game.getInt("version")
    val tumble = remember(version) { Animatable(if (die > 0) 1f else 0f) }
    LaunchedEffect(version) {
        if (die > 0) tumble.animateTo(0f, tween(490))
    }
    val rolling by remember(tumble) { derivedStateOf { tumble.value > 0f } }
    var panel by rememberSaveable(room.id) { mutableStateOf("") }
    BackHandler { panel = if (panel.isEmpty()) "leave" else "" }
    fun name(i: Int) = when {
        i == me -> "شما"
        room.seats[i].isEmpty -> "ربات"
        else -> room.seats[i].displayName.orEmpty()
    }
    val playable = controller.canPlayHokm && me == turn && winner < 0 && seconds > 0 && !rolling
    val toolbar: @Composable () -> Unit = {
        TableToolbar("منچ") {
            if (!room.isFull) TableAction(Icons.Rounded.PersonAdd, "دعوت از دوستان", {
                controller.fetchFriends()
                panel = "invite"
            })
            if (room.chatEnabled) TableAction(Icons.Rounded.Forum, "گفتگوی میز", { panel = "chat" })
            if (room.voiceEnabled) TableAction(if (controller.isVoiceActive) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                "صحبت صوتی", { controller.toggleVoiceChat(!controller.isVoiceActive) }, controller.isVoiceActive)
            TableAction(Icons.Rounded.MoreVert, "منوی بازی", { panel = "menu" })
            TableAction(Icons.AutoMirrored.Filled.ExitToApp, "ترک میز", { panel = "leave" })
        }
    }
    LaunchedEffect(winner) {
        if (winner >= 0) controller.matchResult = MatchResult("منچ", winner == me,
            "${name(winner)} هر چهار مهرهٔ ${menchNames[winner]} را به خانه رساند")
    }
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            TableStatus(controller, when {
                winner >= 0 -> "🏆 برندهٔ بازی • ${name(winner)} (${menchNames[winner]})"
                else -> "نوبت ${name(turn)} • ${menchNames[turn]} • $seconds ثانیه"
            })
            if (winner < 0) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    if (die == 0 && me == turn) {
                        GlassDiceButton(playable) { controller.menchAction(game) }
                        Text("تاس بریز", style = SegaTypography.BodyBold)
                    } else {
                        val face = if (die > 0) die else last?.optInt("die") ?: 0
                        if (face in 1..6) MenchDie(face, version) { tumble.value }
                        when {
                            rolling -> Unit
                            die > 0 && game.getJSONArray("moves").length() == 0 ->
                                Text("حرکتی نیست", style = SegaTypography.Body)
                            turn != me -> Text("در انتظار ${menchNames[turn]}", style = SegaTypography.Body)
                            moves.size == 1 -> SegaButton("حرکت مهره", {
                                controller.menchAction(game, moves.single())
                            }, Modifier.weight(1f), enabled = playable)
                            else -> Text("مهرهٔ روشن را لمس کنید", style = SegaTypography.BodyBold)
                        }
                    }
                }
            } else Text("بازگشت به میز تا $seconds ثانیه", style = SegaTypography.Body)
        }
    }
    val board: @Composable () -> Unit = {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BoxWithConstraints(Modifier.aspectRatio(1f)) {
                val cell = maxWidth / 11.6f
                MenchBoard(pieces, turn, if (playable) moves else emptyList(), last) { controller.menchAction(game, it) }
                for (seat in 0..3) {
                    val slot = room.seats[seat]
                    val right = seat == 1 || seat == 2
                    val bottom = seat >= 2
                    val label = name(seat)
                    val color = menchColors[seat]
                    Row(Modifier.absoluteOffset(x = cell * if (right) 7.45f else .45f,
                        y = cell * if (bottom) 9.65f else .35f)
                        .size(cell * 3.7f, cell * 1.6f)
                        .clickable(enabled = slot.isOccupied) { slot.userId?.let(controller::openUserProfile) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Box(Modifier.size(cell * 1.55f), contentAlignment = Alignment.Center) {
                            TablePlayerAvatar(slot.copy(displayName = label), (cell * 1.55f - 9.dp).coerceAtLeast(1.dp),
                                color, seat == turn && winner < 0, keepColor = true) { clock.longValue.toFloat() / duration }
                        }
                        Column(Modifier.width(cell * 1.95f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, color = Color.White, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontSize = (cell.value * .37f).coerceIn(9f, 14f).sp)
                            Text("${pieces[seat].count { it >= 40 }}/۴", color = color, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(Modifier.fillMaxSize().background(SegaColors.CanvasGradient).nardRoomLight().padding(6.dp)) {
            if (maxWidth > maxHeight) {
                val panelWidth = (maxWidth * .45f).coerceIn(260.dp, 390.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { board() }
                    Column(Modifier.width(panelWidth).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        toolbar()
                        controls()
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    toolbar()
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { board() }
                    controls()
                    if (room.chatEnabled) HokmGameChatBar(controller)
                }
            }
        }
        when (panel) {
            "chat" -> HokmTableChatModal(controller) { panel = "" }
            "invite" -> TableInviteDialog(controller, room) { panel = "" }
            "menu" -> SegaModalDialog("منوی منچ", onDismiss = { panel = "" }) {
                Text("با ۶ وارد شوید و دوباره تاس بریزید. روی مهرهٔ حریف بنشینید تا به پایگاه برگردد. برای برد هر چهار خانهٔ رنگی مسیر پایانی را پر کنید.")
                Text("برای تاس ۱۵ ثانیه و برای انتخاب مهره ۱۰ ثانیه فرصت دارید. بعد از پایان زمان، بازی خودکار ادامه دارد.")
                SegaButton("ادامهٔ بازی", { panel = "" })
                if (!room.isFull) SegaOutlinedButton("اشتراک میز در باشگاه", {
                    controller.shareHokmRoomToPublicChat()
                    panel = ""
                })
                SegaOutlinedButton("ترک میز", { panel = "leave" })
            }
            "leave" -> SegaModalDialog("از میز منچ خارج می‌شوید؟", onDismiss = { panel = "" }) {
                if (winner < 0) Text("در صورت خروج، ربات جای شما بازی می‌کند.")
                SegaButton("ادامهٔ بازی", { panel = "" })
                SegaOutlinedButton("ترک میز", controller::leaveHokmRoom)
            }
        }
    }
}

@Composable
private fun MenchDie(value: Int, version: Int, tumble: () -> Float) {
    Canvas(Modifier.size(100.dp, 68.dp).semantics { contentDescription = "تاس $value" }) {
        val direction = if (version % 4 == 1) 1f else -1f
        val cast = Cast(center + Offset(-direction * 10f, 4f), direction * 38f, 18f, direction * 380f, direction * 9f)
        scale(size.height / 86f, pivot = center) { drawRollingDie(value, tumble(), cast) }
    }
}
