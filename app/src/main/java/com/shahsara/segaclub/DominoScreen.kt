package com.shahsara.segaclub

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
internal fun DominoScreen(controller: SegaAppController,
                          send: (JSONObject) -> Boolean = controller::sendTableAction) {
    val room = controller.currentHokmRoom ?: return
    val state = controller.dominoState ?: return
    val me = controller.myHokmSeat
    if (!room.domino || room.seats.size != 2 || me !in 0..1) return
    val deadline = controller.dominoDeadline
    val duration = state.optLong("duration",15000).coerceAtLeast(1)
    val left = remember(deadline) { mutableLongStateOf((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)) }
    LaunchedEffect(deadline) {
        while (left.longValue > 0) {
            delay(50)
            left.longValue = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        }
    }
    val seconds by remember(left) { derivedStateOf { (left.longValue + 999) / 1000 } }
    val hand = remember(state) {
        val tiles = state.getJSONArray("hand")
        List(tiles.length()) { tiles.getInt(it) }
    }
    val chain = remember(state) {
        val tiles = state.getJSONArray("chain")
        List(tiles.length()) { tiles.getJSONArray(it).let { pair -> pair.getInt(0) to pair.getInt(1) } }
    }
    val moves = remember(state) {
        val actions = state.getJSONArray("moves")
        List(actions.length()) { actions.getJSONArray(it).let { pair -> pair.getInt(0) to pair.getString(1) } }
    }
    val result = state.optJSONObject("result")
    val bank = state.getInt("bankCount")
    val active = state.getInt("turn") == me && seconds > 0 && result == null
    var selected by rememberSaveable(state.getString("match"), state.getInt("version")) { mutableIntStateOf(-1) }
    fun play(side: String) = controller.playDomino(state, selected, side, send)
    val controls: @Composable () -> Unit = {
        when {
            result != null -> Text("بازگشت تا $seconds ثانیه", style = SegaTypography.BodyBold)
            !active -> Text("در انتظار حرکت حریف", style = SegaTypography.BodyBold)
            moves.isEmpty() -> SegaButton(if (bank > 0) "برداشتن از بانک ($bank)" else "رد کردن نوبت",
                { play(if (bank > 0) "draw" else "pass") }, Modifier.fillMaxWidth())
            chain.isEmpty() -> SegaButton("شروع زنجیره", { play("right") }, Modifier.fillMaxWidth(), enabled = selected >= 0)
            else -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SegaButton("سر · ${chain.first().first}", { play("left") }, Modifier.weight(1f),
                        enabled = (selected to "left") in moves)
                    SegaButton("ته · ${chain.last().second}", { play("right") }, Modifier.weight(1f),
                        enabled = (selected to "right") in moves)
                }
            }
        }
    }
    val surface: @Composable (Modifier) -> Unit = { modifier ->
        HokmTable(modifier) {
            Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("دور ${state.getInt("round")}   •   بانک $bank مهره", color = Color.White, style = SegaTypography.BodyBold)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (result != null) {
                        val winner = result.getInt("winner")
                        val title = when (winner) {
                            -1 -> "مساوی"
                            me -> "شما برنده شدید"
                            else -> "حریف برنده شد"
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(title, style = SegaTypography.Title, color = Color.White)
                            Text("${result.getInt("points")} امتیاز • " +
                                if (state.getInt("winner") >= 0) "پایان بازی" else "پایان دور", color = Color.White)
                        }
                    } else if (chain.isEmpty()) Text(if (active) "مهرهٔ روشن را انتخاب کنید" else "حریف شروع می‌کند",
                        style = SegaTypography.Title, color = Color.White)
                    else DominoChain(chain, state.optJSONObject("last")?.optString("side"))
                }
                if (hand.isNotEmpty()) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(hand.size) { if (hand.size > 7) scroll.animateScrollTo(scroll.maxValue) }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            val unit = ((maxWidth - 30.dp) / 7).coerceIn(34.dp, 48.dp)
                            Row(Modifier.horizontalScroll(scroll).padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                hand.forEach { id ->
                                    val legal = active && moves.any { it.first == id }
                                    DominoTile(id/10, id%10, true, unit, Modifier
                                        .offset(y = if (selected == id) (-5).dp else 0.dp)
                                        .graphicsLayer { alpha = if (active && !legal) .48f else 1f }
                                        .clickable(enabled = legal) { selected = if (selected == id) -1 else id },
                                        selected == id)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    DuelTable(controller, room, state, left, duration, seconds, controls, surface)
}

@Composable
private fun DominoChain(chain: List<Pair<Int,Int>>, side: String?) {
    val fall = remember(chain) { Animatable(.4f) }
    LaunchedEffect(chain) { fall.animateTo(1f, tween(230)) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val columns = (1..minOf(chain.size, 10)).maxBy { n ->
                minOf(maxWidth/(2*n), maxHeight/((chain.size+n-1)/n))
            }
            val rows = (chain.size+columns-1)/columns
            val unit = minOf((maxWidth / columns - 3.dp)/2, maxHeight / rows - 6.dp, 44.dp).coerceAtLeast(6.dp)
            Column(Modifier.width((unit*2 + 3.dp)*columns), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chain.chunked(columns).forEachIndexed { row, tiles ->
                    val reversed = row % 2 == 1
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp,
                        if (reversed) Alignment.End else Alignment.Start)) {
                        val ordered = if (reversed) tiles.reversed() else tiles
                        ordered.forEachIndexed { j, pair ->
                            val index = row*columns + if (reversed) tiles.lastIndex-j else j
                            val fresh = (side == "left" && index == 0) || (side == "right" && index == chain.lastIndex)
                            DominoTile(if (reversed) pair.second else pair.first, if (reversed) pair.first else pair.second,
                                false, unit, Modifier.graphicsLayer {
                                    if (fresh) { scaleX = fall.value; scaleY = fall.value }
                                }, index == 0 || index == chain.lastIndex)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DominoTile(a: Int, b: Int, vertical: Boolean, unit: Dp, modifier: Modifier, marked: Boolean) {
    val shape = RoundedCornerShape(unit * .16f)
    val ink = Color(0xFF1E2A3B)
    Canvas(modifier.size(if (vertical) unit else unit*2, if (vertical) unit*2 else unit)
        .semantics { contentDescription = "مهره $a و $b" }
        .shadow(2.dp, shape).background(Brush.linearGradient(if (marked)
            listOf(Color(0xFFFFEDB0),Color(0xFFEAB752)) else listOf(Color.White,Color(0xFFE4DECD))), shape)
        .border(if (marked) 2.dp else 1.dp, if (marked) Color(0xFFFFDB7A) else Color(0xFFB5A68B), shape)) {
        val u = size.minDimension
        fun half(number: Int, origin: Offset) {
            fun dot(x: Int, y: Int) = drawCircle(ink, u*.077f, origin + Offset(x*u*.24f,y*u*.24f))
            if (number % 2 == 1) dot(0,0)
            if (number >= 2) { dot(-1,-1); dot(1,1) }
            if (number >= 4) { dot(1,-1); dot(-1,1) }
            if (number == 6) { dot(-1,0); dot(1,0) }
        }
        val delta = if (vertical) Offset(0f,u/2) else Offset(u/2,0f)
        val divider = Offset(delta.y,delta.x)*.78f
        drawLine(ink.copy(alpha=.45f),center-divider,center+divider,u*.035f)
        half(a,center-delta)
        half(b,center+delta)
    }
}
