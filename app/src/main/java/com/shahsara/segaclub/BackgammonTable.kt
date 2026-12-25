package com.shahsara.segaclub

import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BackgammonTable(controller: SegaAppController, room: GameRoom?, wide: Boolean,
                             actions: @Composable () -> Unit) {
    val context = LocalContext.current
    val pool = remember {
        SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()).build()
    }
    val sounds = remember(pool) {
        listOf(R.raw.nard_dice, R.raw.nard_checker, R.raw.nard_capture).map { pool.load(context, it, 1) }
    }
    DisposableEffect(pool) { onDispose { pool.release() } }
    val mode = controller.nardMode
    val seat = if (room == null) 0 else controller.myController - 1
    val peerHost = room != null && !controller.nardServerRules && seat == 0
    val authority = peerHost || room == null
    val prefs = LocalContext.current.getSharedPreferences("nard-native", 0)
    val target = room?.nardTarget ?: controller.localNardTarget
    val key = listOf(controller.currentUser?.id, mode, target, room?.id, room?.seat2?.id).joinToString("/")
    var game by remember(key) {
        val restore = authority && (room == null || room.id != controller.nardFreshRoom)
        mutableStateOf(if (restore) runCatching { NardGame.fromJson(JSONObject(prefs.getString(key,null)!!)) }
            .getOrDefault(NardGame.start(target)) else NardGame.start(target))
    }
    var ready by remember { mutableStateOf(authority) }
    var pending by remember { mutableStateOf(false) }
    val moves = remember(game) { game.legal() }
    var selected by remember(game) { mutableStateOf(if (moves.any { it.from == 24 }) 24 else null) }
    val connected = room == null || controller.roomConnectionReady
    var deadline by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(7000L) }
    val progress = remember { Animatable(1f) }
    val mine = mode == "pair" || game.actor == seat
    val enabled = mine && ready && connected && !pending
    fun broadcast() = controller.sendNardPacket(JSONObject().put("kind","state").put("game",game.snapshot()))
    fun accept(next: NardGame) {
        if (controller.nardSound && ready && next.version == game.version + 1 && (next.last != null || next.dice != game.dice)) {
            val effect = when {
                next.last == null -> 0
                next.bar.sum() > game.bar.sum() -> 2
                else -> 1
            }
            pool.play(sounds[effect], .74f, .74f, 1, 0, 1f)
        }
        game = next
        pending = false
        if (authority) prefs.edit().putString(key, next.snapshot().toString()).apply()
        if (peerHost) broadcast()
    }
    fun play(move: NardMove?) {
        if (!enabled || game.offered) return
        if (authority) accept(game.recordAction(if (move == null) game.roll { (1..6).random() } else game.move(move), false))
        else {
            pending = true
            val packet = JSONObject().put("version",game.version)
            if (move == null) packet.put("kind","roll") else packet.put("kind","move")
                .put("from",move.from).put("to",move.to).put("die",move.die)
            controller.sendNardPacket(packet)
        }
    }
    fun cubeAction(kind: String) {
        if (!enabled) return
        if (authority) accept(game.recordAction(game.doubleAction(kind), false))
        else {
            pending = true
            controller.sendNardPacket(JSONObject().put("version", game.version).put("kind", kind))
        }
    }
    DisposableEffect(room?.id, room?.nardRound, peerHost) {
        if (room != null) {
            controller.nardFreshRoom = null
            if (peerHost) prefs.edit().putString(key,game.snapshot().toString()).apply()
            controller.onNardPacket = { p ->
                val kind = p.optString("kind")
                if (peerHost) {
                    val valid = p.optInt("version",-1) == game.version && game.turn == 1
                    val next = if (!valid) null else runCatching {
                        when (kind) {
                            "roll" -> game.roll { (1..6).random() }
                            "move" -> game.move(NardMove(p.getInt("from"),p.getInt("to"),p.getInt("die")))
                            else -> null
                        }
                    }.getOrNull()
                    if (next != null) accept(next) else broadcast()
                } else if (kind == "state" && p.optInt("round", room.nardRound) == room.nardRound) {
                    p.optJSONObject("game")?.let { json ->
                        val next = runCatching { NardGame.fromJson(json) }.getOrNull()
                        if (next != null && (!ready || next.version >= game.version)) {
                            duration = p.optLong("duration", 7000).coerceIn(1L, 7000L)
                            deadline = SystemClock.elapsedRealtime() + p.optLong("remaining", duration).coerceIn(0L,duration)
                            accept(next)
                            ready = true
                        }
                    }
                }
            }
        }
        onDispose { if (room != null) controller.onNardPacket = null }
    }
    LaunchedEffect(connected, room?.id, peerHost) {
        if (room != null && !authority) {
            ready = false
            pending = false
            while (connected && !ready) {
                controller.sendNardPacket(JSONObject().put("kind","hello"))
                delay(1800)
            }
        }
    }
    LaunchedEffect(pending) {
        while (pending) {
            delay(2200)
            if (pending && connected) controller.sendNardPacket(JSONObject().put("kind","hello"))
        }
    }
    val bot = room == null && mode == "bot" && game.actor == 1
    val slots = room?.tableInfo()?.seats ?: listOf(
        HokmPlayerSlot(0, displayName = controller.currentUser?.displayName ?: "سفید",
            photoUrl = controller.currentUser?.photoUrl, avatarColor = controller.currentUser?.avatarColor ?: "#2563EB"),
        HokmPlayerSlot(1, displayName = if (mode == "bot") "رایانه" else "مشکی", isBot = mode == "bot")
    )
    val names = slots.map { it.displayName.orEmpty() }
    LaunchedEffect(game, mode) {
        if (game.phase == NardPhase.WON && game.finished && (room == null || !controller.nardServerRules)) {
            controller.matchResult = MatchResult("تخته‌نرد", if (mode == "pair") null else game.turn == seat,
                "سفید ${game.score[0]}  ·  مشکی ${game.score[1]}",
                if (mode == "pair") "${names[game.turn]} برنده شد" else null)
        }
        if (room != null) return@LaunchedEffect
        val current = game
        if (current.phase == NardPhase.WON) {
            delay(3200)
            if (current.finished) {
                prefs.edit().remove(key).apply()
                controller.currentScreen = AppScreen.BACKGAMMON
            } else accept(current.nextHand())
            return@LaunchedEffect
        }
        val slot = slots[current.actor].copy(botRoundsPlayed = current.missed[current.actor])
        duration = if (bot) 750L else HokmConstants.getTurnTimeoutMs(slot, false)
        deadline = SystemClock.elapsedRealtime() + duration
        delay(duration)
        if (current != game) return@LaunchedEffect
        if (!bot && !current.counted && slot.botRoundsPlayed >= 19) {
            prefs.edit().remove(key).apply()
            controller.showToast("مسابقه به دلیل ۲۰ نوبت غیبت تمام شد.")
            controller.currentScreen = AppScreen.BACKGAMMON
            return@LaunchedEffect
        }
        val next = when {
            current.offered -> current.doubleAction(if (bot) "take" else "drop")
            bot && current.canDouble && current.off[1] > current.off[0] + 3 -> current.doubleAction("double")
            current.phase == NardPhase.MOVE -> current.move(moves.random())
            else -> current.roll { (1..6).random() }
        }
        accept(current.recordAction(next, !bot))
    }
    LaunchedEffect(deadline, ready) {
        if (ready && deadline > 0) {
            val left = (deadline - SystemClock.elapsedRealtime()).coerceIn(0L, duration)
            progress.snapTo(left.toFloat() / duration)
            if (left > 0) progress.animateTo(0f, tween(left.toInt(), easing = LinearEasing))
        }
    }
    val badge: @Composable (Int) -> Unit = { index ->
        val slot = slots[index].copy(botRoundsPlayed = game.missed[index])
        HokmTablePlayerBadge(slot, if (index == seat) HokmCasinoColors.MyTeamBlue else HokmCasinoColors.OpponentRed,
            isHakem = false, isCurrentTurn = ready && game.actor == index && game.phase != NardPhase.WON,
            turnProgress = progress.value, hasVotedEnd = (if (index == 0) room?.seat1 else room?.seat2)?.endVote == true,
            hasWhiteFlag = false, onProfileClick = {
                if (room != null) slot.userId?.let(controller::openUserProfile)
            }, bubbleText = if (room != null && !wide) controller.hokmSeatBubbles[index] else null,
            remainingCards = null, compact = true)
    }
    if (game.offered && enabled) {
        SegaModalDialog("پیشنهاد دوبل ×${game.cube * 2}", onDismiss = {}) {
            Text("در صورت رد، حریف ${game.cube} امتیاز می‌گیرد. پایان زمان به معنی رد است.")
            androidx.compose.material3.LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SegaButton("قبول", { cubeAction("take") }, Modifier.weight(1f))
                SegaOutlinedButton("رد", { cubeAction("drop") }, Modifier.weight(1f))
            }
        }
    }
    val status = when {
        !connected || !ready -> "در انتظار اتصال به میز"
        game.offered -> "در انتظار پاسخ دوبل"
        game.phase == NardPhase.WON -> "${names[game.turn]} برنده شد"
        game.phase == NardPhase.OPENING -> if (game.dice.isEmpty()) "تاس آغاز" else "تاس مساوی شد · دوباره بریزید"
        game.phase == NardPhase.ROLL && game.passed -> "راه بسته بود · نوبت ${names[game.turn]}"
        selected != null && enabled -> "خانهٔ روشن را انتخاب کنید"
        else -> "نوبت ${names[game.turn]}"
    }
    val bear = moves.firstOrNull { it.from == selected && it.to == 25 }
    val hud: @Composable () -> Unit = {
        if (wide && room != null) TableStatus(controller, status, nard = true)
        else Text(status, style = SegaTypography.BodyBold, maxLines = 2)
        Text("سفید ${game.score[0]} · مشکی ${game.score[1]}  /  ${game.target}", style = SegaTypography.BodyBold)
        Text(when {
            game.crawford && game.target > 1 -> "کرافورد · بدون دوبل"
            game.owner < 0 -> "ضریب ×${game.cube}"
            else -> "دوبل ×${game.cube} · ${names[game.owner]}"
        }, style = SegaTypography.Caption, maxLines = 1)
        when {
            game.offered || game.phase == NardPhase.WON -> Unit
            bear != null -> SegaButton("برداشتن مهره", { play(bear) }, enabled = enabled,
                containerColor=SegaColors.GenesisGold,shape=SegaDimens.ShapePill)
            game.phase == NardPhase.OPENING || game.phase == NardPhase.ROLL -> {
                GlassDiceButton(enabled) { play(null) }
                if (enabled && game.canDouble) SegaOutlinedButton("دوبل ×${game.cube*2}", { cubeAction("double") })
            }
            game.phase == NardPhase.MOVE -> Text("تاس باقی‌مانده  " + game.left.joinToString(" · ") { shelemNumber(it) },style=SegaTypography.Caption)
        }
    }
    val board: @Composable (Modifier) -> Unit = { modifier ->
        NardSurface(game, selected, if (enabled) moves else emptyList(), modifier,
            select = { selected = it }, commit = { if(enabled && it in moves) play(it) }) { point ->
            val dest = moves.firstOrNull { it.from == selected && it.to == point }
            if (enabled && dest != null) play(dest)
            else selected = point.takeIf { enabled && it != selected && moves.any { m -> m.from == it } }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(74.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally) {
                badge(1 - seat)
                badge(seat)
            }
            board(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(146.dp).fillMaxHeight().padding(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(4.dp), maxItemsInEachRow = 3) { actions() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    hud()
                    if (room != null) controller.roomChat.lastOrNull()?.let {
                        Text("${it.senderName} · ${it.text}", style = SegaTypography.Caption, maxLines = 2)
                    }
                }
            }
        }
    } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        badge(1 - seat)
        board(Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly) {
            badge(seat)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { hud() }
        }
    }
}
