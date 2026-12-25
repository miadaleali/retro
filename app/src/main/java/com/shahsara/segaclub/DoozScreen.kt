package com.shahsara.segaclub

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.disabled
import org.json.JSONObject
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import org.json.JSONArray

private val jade = Color(0xFF55E2BD)
private val amber = Color(0xFFFFBD67)
private val gold = Color(0xFFEAC890)
private val felt = Color(0xFF0B3034)
private val ring = listOf(-1 to -1, 0 to -1, 1 to -1, 1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0)

internal fun doozPoint(i: Int, nine: Boolean): Offset {
    if (!nine) return Offset((i % 3 + .5f) / 3, (i / 3 + .5f) / 3)
    val (x, y) = ring[i % 8]
    val radius = (3 - i / 8) * .135f
    return Offset(.5f + radius * x, .5f + radius * y)
}

private fun JSONArray.values() = List(length()) { getInt(it) }

@Composable
internal fun DoozScreen(controller: SegaAppController,
                        send: (JSONObject) -> Boolean = controller::sendTableAction) {
    val room = controller.currentHokmRoom ?: return
    val game = controller.doozState ?: return
    val me = controller.myHokmSeat
    if (room.dooz == null || room.seats.size != 2 || me !in 0..1) return
    val chess = room.chess
    val white = game.optInt("white",0)
    val checkers = room.checkers
    val nine = room.dooz == "nine"
    val turn = game.getInt("turn")
    val winner = game.getInt("winner")
    val version = game.getInt("version")
    val capture = game.getBoolean("capture")
    val stock = if (nine) game.getJSONArray("stock").values() else emptyList()
    val board = game.getJSONArray("board").values()
    val line = game.optJSONArray("line")?.values().orEmpty()
    val actions = remember(game) {
        val moves = game.getJSONArray("actions")
        List(moves.length()) { moves.getJSONArray(it).values() }
    }
    val deadline = controller.doozDeadline
    val duration = game.optLong("duration", 15000).coerceAtLeast(1)
    val left = remember(deadline) { mutableLongStateOf((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)) }
    LaunchedEffect(deadline) {
        while (left.longValue > 0) {
            delay(40)
            left.longValue = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        }
    }
    val seconds by remember(left) { derivedStateOf { (left.longValue + 999) / 1000 } }
    var selected by rememberSaveable(game.getString("match"), version) { mutableIntStateOf(game.optInt("forced",-1)) }
    var promoting by rememberSaveable(game.getString("match"), version) { mutableIntStateOf(-1) }
    var panel by rememberSaveable(room.id) { mutableStateOf("") }
    LaunchedEffect(game.getString("match"), winner) {
        if (winner >= 0) controller.matchResult = MatchResult(room.gameName,
            if (winner == 2) null else winner == me, when {
                chess -> game.optString("reason") + "  ·  " + game.optJSONObject("last")?.optString("san").orEmpty()
                winner == 2 -> "هر دو بازیکن مساوی شدند"
                checkers -> "مهره‌های باقی‌مانده  ·  شما ${board.count { it%2 == me }}  ·  حریف ${board.count { it%2 == 1-me }}"
                nine -> "دوز ۹ مهره‌ای"
                winner == 0 -> "سه ضربدر در یک ردیف"
                else -> "سه دایره در یک ردیف"
            })
    }
    val active = me == turn && winner < 0 && seconds > 0
    val origins = if (active) actions.map { it[0] }.filter { it >= 0 }.toSet() else emptySet()
    val targets = if (active) actions.filter { it[0] == selected }.map { it[1] }.toSet() else emptySet()
    fun name(i: Int) = if (i == me) "شما" else room.seats[i].displayName?.ifBlank { "ربات" } ?: "ربات"
    val choose: (Int) -> Unit = { i ->
        when {
            chess && i in targets && board[selected] in 0..1 && (i<8 || i>=56) -> promoting = i
            i in targets -> controller.playDooz(game, selected, i, send)
            i in origins -> selected = if (selected == i && game.optInt("forced",-1) < 0) -1 else i
            else -> Unit
        }
    }
    BackHandler { when {
        panel.isNotEmpty() -> panel = ""
        selected >= 0 -> selected = -1
        else -> panel = "leave"
    } }
    val toolbar: @Composable () -> Unit = {
        TableToolbar(room.gameName) {
            if (!room.isFull) TableAction(Icons.Rounded.PersonAdd, "دعوت از دوستان", {
                controller.fetchFriends()
                panel = "invite"
            })
            if (room.chatEnabled) TableAction(Icons.Rounded.Forum, "گفتگوی میز", { panel = "chat" })
            if (room.voiceEnabled) TableAction(if (controller.isVoiceActive) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                "صحبت صوتی", { controller.toggleVoiceChat(!controller.isVoiceActive) }, controller.isVoiceActive)
            TableAction(Icons.Rounded.MoreVert, "منوی ${room.gameName}", { panel = "menu" })
            TableAction(Icons.AutoMirrored.Filled.ExitToApp, "ترک میز", { panel = "leave" })
        }
    }
    val players: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (i in listOf(1-me, me)) {
                val slot = room.seats[i]
                val color = if (checkers) (if (i == 0) Color(0xFFFFEDC1) else Color(0xFFFF6872)) else if (i == 0) jade else amber
                val playing = winner < 0 && turn == i
                Row(Modifier.fillMaxWidth().background(felt, SegaDimens.ShapeMd)
                    .border(1.dp, color.copy(alpha = if (playing) .9f else .24f), SegaDimens.ShapeMd)
                    .padding(6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(42.dp).clickable(enabled = slot.isOccupied) {
                        slot.userId?.let(controller::openUserProfile)
                    }, contentAlignment = Alignment.Center) {
                        TablePlayerAvatar(slot.copy(displayName = name(i)), 34.dp, color, playing) {
                            left.longValue.toFloat() / duration
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name(i), color = Color.White, style = SegaTypography.BodyBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(if (chess) (if (i == white) "سفید" else "سیاه")
                            else if (checkers) "${board.count { it%2 == i }} مهره · ${board.count { it == i+2 }} شاه"
                            else if (nine) "ذخیره ${stock[i]}  •  روی میز ${board.count { it == i }}"
                            else if (i == 0) "ضربدر  ×" else "دایره  ○", color = color, style = SegaTypography.Caption)
                    }
                    if (playing) Text("$seconds ثانیه", color = gold, style = SegaTypography.Caption)
                }
            }
        }
    }
    val status: @Composable () -> Unit = {
        TableStatus(controller, when {
            winner == 2 -> "بازی مساوی شد"
            winner >= 0 -> "🏆 برندهٔ بازی • ${name(winner)}"
            chess && game.optBoolean("check") -> "کیش  ·  نوبت ${name(turn)}"
            chess && selected >= 0 -> "مقصد حرکت را انتخاب کنید"
            chess -> "نوبت ${name(turn)}  ·  " + (game.optJSONObject("last")?.optString("san") ?: "سفید شروع می‌کند")
            turn != me -> if (capture && !checkers) "حریف یک مهره برمی‌دارد" else "نوبت ${name(turn)}"
            checkers && game.optInt("forced",-1) >= 0 -> "با همین مهره پرش را ادامه دهید"
            checkers && capture -> "زدن اجباری است · مهرهٔ روشن را انتخاب کنید"
            checkers && selected >= 0 -> "مقصد طلایی را انتخاب کنید"
            checkers -> "نوبت شماست · یک مهره انتخاب کنید"
            capture -> "دوز ساختید! یک مهرهٔ حریف را بردارید"
            !nine || stock[turn] > 0 -> "یک جای خالی را انتخاب کنید"
            selected >= 0 -> "مقصد روشن را انتخاب کنید"
            board.count { it == me } == 3 -> "پرش آزاد • یک مهره انتخاب کنید"
            else -> "یکی از مهره‌های خود را انتخاب کنید"
        }, openChat = { panel = "chat" })
    }
    val surface: @Composable () -> Unit = {
        if (chess) {
            val last = game.optJSONObject("last")
            val checked = if (!game.optBoolean("check")) -1 else if (turn == white) 10 else 11
            ChessBoard(board, me != white, selected, origins, targets,
                last?.optInt("from") ?: -1, last?.optInt("to") ?: -1, checked, choose)
        } else if (checkers) CheckersBoard(board, me, selected, origins, targets, game.optJSONObject("last")?.optInt("to") ?: -1, choose)
        else DoozBoard(nine, board, line, selected, origins, targets, capture, game.optJSONObject("last")?.optInt("to") ?: -1, choose)
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(Modifier.fillMaxSize().background(SegaColors.CanvasGradient).nardRoomLight().padding(6.dp)) {
            if (maxWidth > maxHeight) {
                val rail = (maxWidth * .4f).coerceIn(245.dp, 355.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { surface() }
                    TableSidePanel(rail, toolbar, status, players)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    toolbar()
                    players()
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { surface() }
                    status()
                    if (room.chatEnabled) HokmGameChatBar(controller)
                }
            }
        }
        if (promoting >= 0 && active) {
            SegaModalDialog("ارتقای سرباز", onDismiss = { promoting = -1 }) {
                for ((piece,title) in listOf("q" to "وزیر","r" to "رخ","b" to "فیل","n" to "اسب")) {
                    SegaOutlinedButton(title, {
                        controller.playDooz(game,selected,promoting,send,piece)
                        promoting = -1
                    })
                }
            }
        }
        when (panel) {
            "invite" -> TableInviteDialog(controller, room) { panel = "" }
            "chat" -> HokmTableChatModal(controller) { panel = "" }
            "menu" -> SegaModalDialog("${room.gameName} ${room.targetLabel}", onDismiss = { panel = "" }) {
                if (chess) {
                    Text("ابتدا مهره و سپس مقصد را لمس کنید. نقطه‌ها حرکت مجاز و حلقه‌های قرمز گرفتن مهره را نشان می‌دهند.")
                    Text("برای قلعه، شاه را دو خانه به سمت رخ حرکت دهید. آن‌پاسان و انتخاب مهره در ارتقای سرباز فعال است.")
                    Text("مات پایان بازی است. پات، کمبود مهره، تکرار سه‌باره و قانون پنجاه حرکت مساوی محسوب می‌شوند.")
                } else if (checkers) {
                    Text("مهره‌ها روی خانه‌های تیره یک خانه مورب به جلو می‌روند. اگر امکان زدن باشد باید از روی مهرهٔ حریف بپرید و پرش‌های همان مهره را ادامه دهید.")
                    Text("رسیدن به ردیف آخر نوبت را تمام می‌کند. شاه می‌تواند به عقب هم حرکت کند. با گرفتن همهٔ مهره‌ها یا بستن راه حریف برنده می‌شوید.")
                    Text("تکرار سه‌بارهٔ وضعیت یا ۸۰ نوبت بدون زدن یا حرکت مهرهٔ عادی مساوی است.")
                } else if (nine) {
                    Text("هر نفر ۹ مهره می‌گذارد. با ساختن یک ردیف سه‌تایی روی خطوط، مهره‌ای از حریف بردارید. مهره‌های داخل دوز محافظت می‌شوند مگر همهٔ مهره‌ها در دوز باشند.")
                    Text("بعد از چیدن مهره‌ها فقط به نقطهٔ خالی مجاور حرکت کنید. با سه مهره به هر جای خالی بپرید. کمتر از سه مهره یا نداشتن حرکت یعنی باخت.")
                    Text("تکرار سه‌بارهٔ وضعیت یا ۱۰۰ حرکت بدون زدن مهره مساوی است.")
                } else Text("سه علامت خود را در یک ردیف، ستون یا قطر قرار دهید. اگر زمین پر شود و خطی شکل نگیرد، بازی مساوی است.")
                Text(if (chess) "پس از ۳۰ ثانیه، ربات حرکت می‌کند." else "پس از ۱۵ ثانیه، ربات حرکت را انجام می‌دهد.")
                if (!room.isFull) SegaOutlinedButton("اشتراک میز در باشگاه", {
                    controller.shareHokmRoomToPublicChat()
                    panel = ""
                })
                SegaButton("ادامهٔ بازی", { panel = "" })
            }
            "leave" -> SegaModalDialog("از میز دوز خارج می‌شوید؟", onDismiss = { panel = "" }) {
                SegaButton("ادامهٔ بازی", { panel = "" })
                SegaOutlinedButton("ترک میز", controller::leaveHokmRoom)
            }
        }
    }
}

@Composable
private fun DoozBoard(nine: Boolean, board: List<Int>, line: List<Int>, selected: Int,
                      origins: Set<Int>, targets: Set<Int>, capture: Boolean, last: Int, choose: (Int) -> Unit) {
    val currentChoice by rememberUpdatedState(choose)
    val landing = remember(last) { Animatable(if (last < 0) 1f else .35f) }
    LaunchedEffect(last) { landing.animateTo(1f, tween(220)) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.aspectRatio(1f).clip(RoundedCornerShape(22.dp)).background(felt)
            .border(2.dp, gold, RoundedCornerShape(22.dp))
            .testTag("dooz-board")
            .pointerInput(nine) {
                detectTapGestures { tap ->
                    val p = Offset(tap.x / size.width, tap.y / size.height)
                    if (nine) {
                        val nearest = (0 until 24).minBy { (p - doozPoint(it, true)).getDistance() }
                        if ((p - doozPoint(nearest, true)).getDistance() <= .085f) currentChoice(nearest)
                    } else {
                        val col = (p.x * 3).toInt().coerceIn(0, 2)
                        val row = (p.y * 3).toInt().coerceIn(0, 2)
                        currentChoice(row * 3 + col)
                    }
                }
            }) {
            ShahsaraAssetImage("nard/walnut.jpg", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                if (w <= 0f) return@Canvas
                fun point(i: Int) = doozPoint(i, nine) * w
                fun rail(a: Offset, b: Offset) {
                    drawLine(Color(0xFF241711), a, b, w * .015f, StrokeCap.Round)
                    drawLine(gold, a, b, w * .006f, StrokeCap.Round)
                }
                drawRoundRect(Brush.radialGradient(listOf(Color(0xEB1F554C), Color(0xF40A272B)), center, w * .7f),
                    Offset(w*.035f,w*.035f), androidx.compose.ui.geometry.Size(w*.93f,w*.93f),
                    androidx.compose.ui.geometry.CornerRadius(w*.04f))
                if (nine) {
                    for (base in listOf(0,8,16)) for (i in 0..7) rail(point(base+i), point(base+(i+1)%8))
                    for (i in listOf(1,3,5,7)) rail(point(i), point(i+16))
                } else for (i in 1..2) {
                    rail(Offset(w*i/3,w*.09f),Offset(w*i/3,w*.91f))
                    rail(Offset(w*.09f,w*i/3),Offset(w*.91f,w*i/3))
                }
                if (line.size == 3) drawLine(Color(0xFFFFEA98), point(line.first()), point(line.last()), w*.021f, StrokeCap.Round)
                board.forEachIndexed { i, owner ->
                    val p = point(i)
                    val color = if (owner == 0) jade else amber
                    val scale = if (last == i) landing.value else 1f
                    if (nine) {
                        drawCircle(Color(0xFF071E20),w*.043f,p)
                        drawCircle(gold,w*.041f,p,style=Stroke(w*.004f))
                        if (owner >= 0) {
                            val glow = p - Offset(w*.013f,w*.014f)
                            drawCircle(Brush.radialGradient(listOf(Color.White,color,lerp(color,Color.Black,.55f)),glow,w*.062f),
                                w*.043f*scale,p)
                        }
                        if (i in origins || i == selected || (capture && i in targets)) {
                            drawCircle(if (i == selected) Color.White else if (capture) Color(0xFFFF706E) else color,
                                w*.054f,p,style=Stroke(w*if(i==selected) .009f else .004f))
                        }
                    } else if (owner >= 0) {
                        val r = w*.082f*scale
                        if (owner == 1) drawCircle(color,r,p,style=Stroke(w*.031f))
                        else for (sign in listOf(-1,1)) {
                            val d = Offset(r,r*sign)
                            drawLine(color,p-d,p+d,w*.032f,StrokeCap.Round)
                        }
                    }
                    if (owner < 0 && i in targets) drawCircle(gold,w*if(nine) .017f else .013f,p)
                }
            }
            val hit = maxWidth * if (nine) .134f else .32f
            board.forEachIndexed { i, owner ->
                val p = doozPoint(i,nine)
                val label = when {
                    owner < 0 -> "خالی"
                    nine -> if (owner == 0) "سبز" else "نارنجی"
                    else -> if (owner == 0) "ضربدر" else "دایره"
                }
                Box(Modifier.absoluteOffset(maxWidth*p.x - hit/2, maxWidth*p.y - hit/2).size(hit)
                    .semantics {
                        contentDescription = "خانه ${i+1}، $label"
                        if (i in origins || i in targets) onClick { currentChoice(i); true }
                        else disabled()
                    })
            }
        }
    }
}
