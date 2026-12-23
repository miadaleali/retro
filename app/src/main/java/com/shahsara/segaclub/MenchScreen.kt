package com.shahsara.segaclub

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import kotlinx.coroutines.delay

internal val menchColors = listOf(Color(0xFFFF565D), Color(0xFF31D698), Color(0xFFFFC544), Color(0xFF519FFF))
internal val menchNames = listOf("قرمز", "سبز", "زرد", "آبی")

@Composable
internal fun MenchLobby(controller: SegaAppController) {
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
    var seconds by remember(deadline) { mutableIntStateOf(0) }
    LaunchedEffect(deadline) {
        do {
            seconds = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
            delay(200)
        } while (seconds > 0)
    }
    var panel by rememberSaveable(room.id) { mutableStateOf("") }
    BackHandler { panel = if (panel.isEmpty()) "leave" else "" }
    fun name(i: Int) = when {
        i == me -> "شما"
        room.seats[i].isEmpty -> "ربات"
        else -> room.seats[i].displayName.orEmpty()
    }
    val playable = controller.canPlayHokm && me == turn && winner < 0 && seconds > 0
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
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (row in 0..1) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (seat in row * 2..row * 2 + 1) {
                        val color = menchColors[seat]
                        Row(Modifier.weight(1f).background(color.copy(alpha = if (seat == turn) .32f else .09f),
                            SegaDimens.ShapeSm).padding(6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(12.dp).background(color, CircleShape))
                            Text(name(seat), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = SegaTypography.BodyBold)
                            Text("${pieces[seat].count { it >= 40 }}/۴", style = SegaTypography.Caption)
                        }
                    }
                }
            }
            Text(when {
                winner >= 0 -> "🏆 برندهٔ بازی • ${name(winner)} (${menchNames[winner]})"
                else -> "نوبت ${name(turn)} • ${menchNames[turn]} • $seconds ثانیه"
            }, style = SegaTypography.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (winner < 0) {
                val face = last?.optInt("die") ?: 0
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenchDie(face)
                    SegaButton(when {
                        die > 0 && game.getJSONArray("moves").length() == 0 -> "حرکتی نیست"
                        turn != me -> "در انتظار ${menchNames[turn]}"
                        die == 0 -> "تاس بریز"
                        moves.size == 1 -> "حرکت مهره"
                        else -> "مهرهٔ روشن را لمس کنید"
                    }, { controller.menchAction(game, moves.singleOrNull()) }, Modifier.weight(1f),
                        enabled = playable && (die == 0 || moves.size == 1))
                }
                val note = when {
                    last == null -> "با تاس ۶ یک مهره وارد بازی کنید."
                    last.has("hit") -> "مهرهٔ ${menchNames[last.getJSONObject("hit").getInt("seat")]} به پایگاه برگشت."
                    last.optBoolean("pass") -> "حرکت مجاز نبود."
                    last.optBoolean("auto") -> "بازی خودکار"
                    else -> ""
                }
                Text(if (last == null) note else "${menchNames[last.getInt("seat")]} • تاس $face  $note",
                    style = SegaTypography.Caption)
            } else Text("بازگشت به میز تا $seconds ثانیه", style = SegaTypography.Body)
        }
    }
    val board: @Composable () -> Unit = {
        MenchBoard(pieces, turn, if (playable) moves else emptyList(), last) { controller.menchAction(game, it) }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(Modifier.fillMaxSize().background(SegaColors.CanvasGradient).padding(6.dp)) {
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
private fun MenchDie(value: Int) {
    Canvas(Modifier.size(44.dp).background(Color(0xFFFFF3DB), SegaDimens.ShapeMd)) {
        fun pip(x: Int, y: Int) {
            drawCircle(Color(0xFF18283C), size.width * .075f, center + Offset(x * size.width, y * size.width) * .25f)
        }
        if (value % 2 == 1) pip(0, 0)
        if (value >= 2) { pip(-1, -1); pip(1, 1) }
        if (value >= 4) { pip(1, -1); pip(-1, 1) }
        if (value == 6) { pip(1, 0); pip(-1, 0) }
        if (value == 0) drawCircle(Color(0xFFB09872), size.width * .1f)
    }
}
