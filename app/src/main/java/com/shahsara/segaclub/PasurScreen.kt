package com.shahsara.segaclub

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.keysList() = List(length()) { getString(it) }

internal fun pasurOptions(state: JSONObject, card: String): List<List<String>> {
    val sets = state.optJSONObject("choices")?.optJSONArray(card) ?: return emptyList()
    return List(sets.length()) { sets.getJSONArray(it).keysList() }
}

@Composable
internal fun PasurScreen(controller: SegaAppController) {
    val room = controller.currentHokmRoom ?: return
    val state = controller.pasurState ?: return
    val me = controller.myHokmSeat
    if (!room.pasur || me !in 0..1 || room.seats.size != 2) return
    val version = state.getInt("version")
    val turn = state.getInt("turn")
    val result = state.optJSONArray("result")
    val winner = state.getInt("winner")
    val deadline = controller.pasurDeadline
    val duration = state.optLong("duration", 15000).coerceAtLeast(1)
    val left = remember(deadline) { mutableLongStateOf((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)) }
    LaunchedEffect(deadline) {
        while (left.longValue > 0) {
            delay(50)
            left.longValue = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        }
    }
    val seconds by remember(left) { derivedStateOf { (left.longValue + 999) / 1000 } }
    val hand = remember(state) { state.getJSONArray("hand").keysList() }
    val table = remember(state) { state.getJSONArray("table").keysList() }
    var card by remember(version) { mutableStateOf("") }
    var take by remember(version) { mutableStateOf(emptyList<String>()) }
    val options = remember(state, card) { pasurOptions(state, card) }
    val valid = options.any { it.size == take.size && it.containsAll(take) }
    val active = controller.canPlayHokm && me == turn && result == null && seconds > 0
    fun name(i: Int) = if (i == me) "شما" else room.seats[i].displayName?.ifBlank { "ربات" } ?: "ربات"
    val action: @Composable () -> Unit = {
        SegaButton(when {
            !controller.canPlayHokm -> "در انتظار اتصال"
            result != null -> "پایان دور"
            turn != me -> "نوبت حریف"
            card.isEmpty() -> "یک کارت از دست خود انتخاب کنید"
            !valid -> "کارت‌های زمین را انتخاب کنید"
            take.isEmpty() -> "گذاشتن کارت روی زمین"
            else -> "برداشتن ${take.size} کارت"
        }, { controller.playPasur(state, card, take) }, Modifier.fillMaxWidth(), enabled = active && valid)
    }
    val felt: @Composable (Modifier) -> Unit = { modifier ->
        HokmTable(modifier) {
            Column(Modifier.fillMaxSize().padding(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (result != null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (winner < 0) "امتیاز این دور" else "🏆 برندهٔ بازی • ${name(winner)}",
                                color = Color.White, style = SegaTypography.Title)
                            Text("شما ${result.getInt(me)}  •  حریف ${result.getInt(1-me)}", color = Color.White)
                        }
                    } else if (table.isEmpty()) Text("زمین خالی است", color = Color.White)
                    else PasurField(table, options, take, active) { take = it }
                    key(version) { state.optJSONObject("last")?.let { PasurFlight(it, me) } }
                }
                if (hand.isNotEmpty()) {
                    key(state.getInt("round"), state.getInt("deal")) {
                        PasurHand(hand, card, active) { key ->
                            card = if (card == key) "" else key
                            take = pasurOptions(state, card).singleOrNull().orEmpty()
                        }
                    }
                }
            }
        }
    }
    DuelTable(controller, room, state, left, duration, seconds, action, felt)
}

@Composable
internal fun DuelTable(controller: SegaAppController, room: HokmRoomInfo, state: JSONObject,
                       left: MutableLongState, duration: Long, seconds: Long,
                       action: @Composable () -> Unit, felt: @Composable (Modifier) -> Unit) {
    val me = controller.myHokmSeat
    val turn = state.getInt("turn")
    val winner = state.getInt("winner")
    LaunchedEffect(winner) {
        if (winner >= 0) {
            val score = state.getJSONArray("score")
            controller.matchResult = MatchResult(room.gameName, if (winner == 2) null else winner == me,
                "شما ${score.getInt(me)}  ·  حریف ${score.getInt(1-me)}")
        }
    }
    val status: @Composable () -> Unit = {
        val label = if (room.domino) "دور ${state.getInt("round")}  ·  بانک ${state.getInt("bankCount")} مهره"
            else "دور ${state.getInt("round")}  ·  پخش ${state.getInt("deal")} از ۶  ·  حریف ${state.getInt("opponentCount")} کارت"
        TableStatus(controller, label)
    }
    var panel by rememberSaveable(room.id) { mutableStateOf("") }
    BackHandler { panel = if (panel.isBlank()) "leave" else "" }
    fun name(i: Int) = if (i == me) "شما" else room.seats[i].displayName?.ifBlank { "ربات" } ?: "ربات"
    fun number(field: String, i: Int) = state.getJSONArray(field).getInt(i)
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
    val profiles: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in listOf(1-me, me)) {
                val slot = room.seats[i]
                val playing = state.isNull("result") && turn == i
                Row(Modifier.fillMaxWidth().background(SegaColors.SurfacePrimary, SegaDimens.ShapeMd)
                    .padding(5.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(42.dp).clickable(enabled = slot.isOccupied) {
                        slot.userId?.let(controller::openUserProfile)
                    }, contentAlignment = Alignment.Center) {
                        TablePlayerAvatar(slot.copy(displayName = name(i)), 34.dp,
                            if (i == me) SegaColors.SegaBlueGlow else brass, playing) {
                            left.longValue.toFloat() / duration
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name(i), style = SegaTypography.BodyBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (room.domino) {
                            val count = if (i == me) state.getJSONArray("hand").length() else state.getInt("opponentCount")
                            Text("$count مهره", style = SegaTypography.Caption)
                        } else Text("خاج ${number("clubs",i)}  •  سور ${number("sur",i)}", style = SegaTypography.Caption)
                    }
                    if (playing) Text("$seconds ثانیه", style = SegaTypography.Caption, color = brass)
                    Text("${number("score",i)}/${room.targetScore}", style = SegaTypography.BodyBold)
                }
            }
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(Modifier.fillMaxSize().background(SegaColors.CanvasGradient).padding(6.dp)) {
            if (maxWidth > maxHeight) {
                val rail = (maxWidth * .38f).coerceIn(236.dp, 328.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    felt(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(rail).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        toolbar()
                        status()
                        profiles()
                        action()
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    toolbar()
                    profiles()
                    felt(Modifier.weight(1f).fillMaxWidth())
                    status()
                    action()
                    if (room.chatEnabled) HokmGameChatBar(controller)
                }
            }
        }
        when (panel) {
            "invite" -> TableInviteDialog(controller, room) { panel = "" }
            "chat" -> HokmTableChatModal(controller) { panel = "" }
            "leave" -> SegaModalDialog("از میز ${room.gameName} خارج می‌شوید؟", onDismiss = { panel = "" }) {
                SegaButton("ادامهٔ بازی", { panel = "" })
                SegaOutlinedButton("ترک میز", controller::leaveHokmRoom)
            }
            "menu" -> SegaModalDialog("راهنمای ${room.gameName}", onDismiss = { panel = "" }) {
                if (room.domino) {
                    Text("هر نفر با ۷ مهره شروع می‌کند. در دور اول بزرگ‌ترین جفت و در نبود جفت، سنگین‌ترین مهره شروع می‌کند. دور بعد را برنده آغاز می‌کند.")
                    Text("مهره‌ای هم‌عدد با سر یا ته زنجیره انتخاب کنید. اگر حرکتی ندارید، تا رسیدن به مهرهٔ مناسب از بانک بردارید. وقتی بانک خالی باشد نوبت را رد کنید.")
                    Text("با تمام کردن مهره‌ها، مجموع نقطه‌های حریف را می‌گیرید. اگر بازی بسته شود، دست سبک‌تر اختلاف نقطه‌ها را می‌گیرد. سقف بازی ${room.targetScore} امتیاز است.")
                } else {
                    Text("با کارت خود و کارت‌های زمین مجموع ۱۱ بسازید. آس یک است. شاه و بی‌بی جفت هم‌رتبه را می‌گیرند. سرباز همهٔ کارت‌ها به‌جز شاه و بی‌بی را برمی‌دارد.")
                    Text("هر آس و سرباز ۱، دو خاج ۲، ده خشت ۳ و داشتن دست‌کم ۷ خاج ۷ امتیاز دارد.")
                    Text("خالی کردن زمین ۵ امتیاز دارد. سورهای دو نفر همدیگر را خنثی می‌کنند. با سرباز، در پخش آخر یا از امتیاز ۵۰ به بعد سور ندارید.")
                }
                Text("مهلت هر حرکت ۱۵ ثانیه است. پس از آن ربات حرکت می‌کند. امتیازها پایان هر دور محاسبه می‌شوند.")
                if (!room.isFull) SegaOutlinedButton("اشتراک میز در باشگاه", {
                    controller.shareHokmRoomToPublicChat()
                    panel = ""
                })
                SegaButton("ادامهٔ بازی", { panel = "" })
            }
        }
    }
}

@Composable
private fun PasurField(table: List<String>, options: List<List<String>>, take: List<String>,
                       active: Boolean, select: (List<String>) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val columns = (maxWidth.value / 53f).toInt().coerceIn(4, 8)
        val rows = (table.size + columns - 1) / columns
        val width = minOf(74.dp, maxWidth / columns - 4.dp, (maxHeight / rows - 4.dp) * .70f).coerceAtLeast(38.dp)
        Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            table.chunked(columns).forEach { row ->
                Row {
                    row.forEach { id ->
                        val candidate = if (id in take) take - id else take + id
                        val allowed = options.any { id in it }
                        val picked = id in take
                        HokmVectorPlayingCard(requireNotNull(HokmCard.fromKey(id)), picked,
                            options.isNotEmpty() && !allowed, width, width / .70f,
                            if (active && allowed && options.size > 1) ({
                                select(if (options.any { it.containsAll(candidate) }) candidate else listOf(id))
                            }) else null,
                            Modifier.padding(2.dp).then(if (picked) Modifier.border(2.dp, Color(0xFFFFCE60),
                                RoundedCornerShape(8.dp)) else Modifier))
                    }
                }
            }
        }
    }
}

@Composable
private fun PasurHand(hand: List<String>, selected: String, enabled: Boolean, choose: (String) -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(460)) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 9.dp), contentAlignment = Alignment.Center) {
        val width = minOf(69.dp, maxWidth / 4 - 6.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            hand.forEachIndexed { index, id ->
                val picked = selected == id
                HokmVectorPlayingCard(requireNotNull(HokmCard.fromKey(id)), picked, false, width, width / .70f,
                    if (enabled) ({ choose(id) }) else null, Modifier.graphicsLayer {
                        val t = (progress.value * 1.45f - index * .15f).coerceIn(0f,1f)
                        translationX = (1-t) * size.width * (index - 1.5f)
                        translationY = -(1-t) * size.height - if (picked) 8.dp.toPx() else 0f
                        rotationZ = (1-t) * 20f
                        alpha = t
                    })
            }
        }
    }
}

@Composable
private fun PasurFlight(last: JSONObject, me: Int) {
    val motion = remember { Animatable(0f) }
    LaunchedEffect(Unit) { motion.animateTo(1f, tween(650)) }
    val take = last.getJSONArray("take").keysList()
    val direction = if (last.getInt("seat") == me) 1f else -1f
    if (motion.value < 1f) {
        (take + last.getString("card")).forEachIndexed { i, id ->
            HokmVectorPlayingCard(requireNotNull(HokmCard.fromKey(id)), false, false, 44.dp, 63.dp,
                modifier = Modifier.graphicsLayer {
                    val t = motion.value
                    val gather = ((t - .35f) / .65f).coerceIn(0f, 1f)
                    translationX = (1 - gather) * (i - take.size / 2f) * size.width * .42f
                    translationY = direction * size.height * if (i == take.size && t < .35f)
                        (1 - t / .35f) else if (take.isNotEmpty()) gather * 1.4f else 0f
                    rotationZ = (1 - gather) * (i - take.size / 2f) * 6f
                    alpha = 1 - gather * gather
                })
        }
    }
}
