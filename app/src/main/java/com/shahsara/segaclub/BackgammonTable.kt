package com.shahsara.segaclub

import android.media.AudioAttributes
import android.media.SoundPool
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
    val key = listOf(controller.currentUser?.id, mode, room?.id, room?.seat2?.id).joinToString("/")
    var game by remember(key) {
        val restore = authority && (room == null || room.id != controller.nardFreshRoom)
        mutableStateOf(if (restore) runCatching { NardGame.fromJson(JSONObject(prefs.getString(key,null)!!)) }
            .getOrDefault(NardGame.start()) else NardGame.start())
    }
    var ready by remember { mutableStateOf(authority) }
    var pending by remember { mutableStateOf(false) }
    val moves = remember(game) { game.legal() }
    var selected by remember(game) { mutableStateOf(if (moves.any { it.from == 24 }) 24 else null) }
    val connected = room == null || controller.roomConnectionReady
    val mine = mode == "pair" || game.turn == seat
    val enabled = mine && ready && connected && !pending
    fun broadcast() = controller.sendNardPacket(JSONObject().put("kind","state").put("game",game.snapshot()))
    fun accept(next: NardGame) {
        if (controller.nardSound && ready && next.version == game.version + 1) {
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
        if (!enabled) return
        if (authority) accept(if (move == null) game.roll { (1..6).random() } else game.move(move))
        else {
            pending = true
            val packet = JSONObject().put("version",game.version)
            if (move == null) packet.put("kind","roll") else packet.put("kind","move")
                .put("from",move.from).put("to",move.to).put("die",move.die)
            controller.sendNardPacket(packet)
        }
    }
    DisposableEffect(room?.id, peerHost) {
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
                } else if (kind == "state") {
                    p.optJSONObject("game")?.let { json ->
                        val next = runCatching { NardGame.fromJson(json) }.getOrNull()
                        if (next != null && (!ready || next.version >= game.version)) {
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
    LaunchedEffect(game,mode) {
        if (room == null && mode == "bot" && game.turn == 1 && game.phase != NardPhase.WON) {
            delay(750)
            accept(if (game.phase == NardPhase.MOVE) game.move(moves.random()) else game.roll { (1..6).random() })
        }
    }
    val names = listOf(room?.seat1?.displayName ?: "بازیکن سفید", room?.seat2?.displayName ?: "بازیکن مشکی")
    val status = when {
        !connected || !ready -> "در انتظار اتصال به میز"
        game.phase == NardPhase.WON -> "${names[game.turn]} برنده شد"
        game.phase == NardPhase.OPENING -> if (game.dice.isEmpty()) "تاس آغاز" else "تاس مساوی شد · دوباره بریزید"
        game.phase == NardPhase.ROLL && game.passed -> "راه بسته بود · نوبت ${names[game.turn]}"
        selected != null && enabled -> "خانهٔ روشن را انتخاب کنید"
        else -> "نوبت ${names[game.turn]}"
    }
    val bear = moves.firstOrNull { it.from == selected && it.to == 25 }
    val hud: @Composable () -> Unit = {
        Text(status, style = SegaTypography.BodyBold, maxLines = 2)
        Text(names.indices.joinToString("   •   ") { "${names[it]}  ${shelemNumber(game.off[it])}" }, style = SegaTypography.Caption)
        when {
            game.phase == NardPhase.WON && room == null -> SegaButton("دست تازه", { accept(NardGame.start()) },
                containerColor=SegaColors.GenesisGold,shape=SegaDimens.ShapePill)
            bear != null -> SegaButton("برداشتن مهره", { play(bear) }, enabled = enabled,
                containerColor=SegaColors.GenesisGold,shape=SegaDimens.ShapePill)
            game.phase == NardPhase.OPENING || game.phase == NardPhase.ROLL -> GlassDiceButton(enabled) { play(null) }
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
    Box(Modifier.fillMaxSize()) {
        if (wide) Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically) {
            board(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(146.dp).verticalScroll(rememberScrollState()).padding(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                hud()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(4.dp), maxItemsInEachRow = 3) { actions() }
                if (room != null) controller.roomChat.lastOrNull()?.let {
                    Text("${it.senderName} · ${it.text}", style = SegaTypography.Caption, maxLines = 2)
                }
            }
        } else Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
            board(Modifier.weight(1f).fillMaxWidth())
            hud()
        }
    }
}
