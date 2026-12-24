package com.shahsara.segaclub

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

private val gold = Color(0xFFFFCF78)
private val turquoise = Color(0xFF176B69)
private val ruby = Color(0xFF8A4142)
private val ivory = Color(0xFFF9E6B9)

private fun fileOf(point: Int) = if (point < 12) 11 - point else point - 12
internal fun nardFileX(point: Int): Float {
    val file = fileOf(point)
    return 70f + 72f * file + if (file >= 6) 68f else 0f
}
private fun place(point: Int, index: Int, count: Int, player: Int): Offset {
    if (point == 25) return Offset(1021f, if (player == 0) 550f-index*15f else 50f+index*15f)
    val top = if (point == 24) player == 1 else point >= 12
    val space = min(if (point == 24) 38f else 50f, 182f / max(1,count-1))
    val y = 55f + index * space
    return Offset(if (point == 24) 500f else nardFileX(point), if (top) y else 600f-y)
}
internal fun nardHitPoint(x: Float, y: Float, player:Int): Int? {
    if (y !in 18f..582f) return null
    if (x in 988f..1054f) return if ((player==0 && y in 307f..572f) || (player==1 && y in 28f..293f)) 25 else null
    if (x in 466f..534f) return 24
    return (if (y < 300f) 12..23 else 0..11).firstOrNull { abs(x-nardFileX(it)) <= 36f }
}
private fun DrawScope.checker(p: Offset, side: Int, radius: Float, lit: Boolean) {
    val rim = if (side == 0) Color(0xFF987449) else Color(0xFF14161A)
    drawCircle(Color.Black.copy(alpha=.45f),radius,p+Offset(1f,4f))
    drawCircle(rim,radius,p)
    val colors = if (side == 0) listOf(Color.White,Color(0xFFFAF8EF),Color(0xFFB4B1AD)) else listOf(Color(0xFF89929B),Color(0xFF292D34),Color(0xFF0A0B0F))
    drawCircle(Brush.radialGradient(colors, p-Offset(radius*.33f,radius*.45f),radius*1.6f),radius-2f,p)
    drawCircle(rim.copy(alpha=.58f),radius*.69f,p,style=Stroke(1.6f))
    drawCircle(Color.White.copy(alpha=.38f),radius*.77f,p,style=Stroke(1.3f))
    drawArc(Color.White.copy(alpha=.74f),210f,82f,false,p-Offset(radius*.85f,radius*.85f),
        Size(radius*1.7f,radius*1.7f),style=Stroke(radius*.068f,cap=StrokeCap.Round))
    if (lit) drawCircle(gold,radius+2f,p,style=Stroke(3.2f))
}
private fun DrawScope.die(value: Int, center: Offset, angle: Float) = rotate(angle,center) {
    val corner = CornerRadius(8f)
    drawRoundRect(Color(0xFF65462F),center-Offset(23f,19f),Size(46f,46f),corner)
    drawRoundRect(ivory,center-Offset(23f,23f),Size(46f,46f),corner)
    val dots = when (value) {
        1 -> listOf(4)
        2 -> listOf(0,8)
        3 -> listOf(0,4,8)
        4 -> listOf(0,2,6,8)
        5 -> listOf(0,2,4,6,8)
        else -> listOf(0,2,3,5,6,8)
    }
    for (d in dots) drawCircle(Color(0xFF4A3430),3.7f,center+Offset((d%3-1)*11f,(d/3-1)*11f))
}

@Composable
internal fun NardSurface(game: NardGame, selected: Int?, moves: List<NardMove>, modifier: Modifier,
                      select: (Int)->Unit, commit: (NardMove)->Unit, pick: (Int)->Unit) {
    val context = LocalContext.current
    val wood = remember { context.assets.open("nard/walnut.jpg").use { BitmapFactory.decodeStream(it).asImageBitmap() } }
    var previous by remember { mutableStateOf(game) }
    val start = remember(game) { previous }
    val motion = remember(game) { Animatable(if (game.version == start.version+1) 0f else 1f) }
    LaunchedEffect(game) {
        previous = game
        if (motion.value < 1f) motion.animateTo(1f,tween(if (game.last == null) 490 else 330))
    }
    val onTap by rememberUpdatedState(pick)
    val choose by rememberUpdatedState(select)
    val play by rememberUpdatedState(commit)
    var lifted by remember(game,moves) { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val pulse = remember { Animatable(.3f) }
    LaunchedEffect(selected, moves) {
        if (selected != null && moves.isNotEmpty()) {
            pulse.snapTo(.3f)
            pulse.animateTo(.95f, infiniteRepeatable(tween(520), RepeatMode.Reverse))
        }
    }
    val sessionSalt = remember(game.version == 0) { Random.nextInt() }
    var rollVersion by remember { mutableIntStateOf(game.version) }
    val seed = if (game.last == null) game.version else rollVersion
    SideEffect { rollVersion = seed }
    val casts = remember(seed) {
        val rng = Random(seed xor sessionSalt)
        List(2) { i -> Cast(Offset(365f+i*244f+rng.nextInt(-38,39),300f+rng.nextInt(-9,10)),
            rng.nextInt(-146,147).toFloat(),rng.nextInt(36,94).toFloat(),
            (if (rng.nextBoolean()) 1 else -1)*rng.nextInt(160,490).toFloat(),rng.nextInt(-18,19).toFloat()) }
    }
    BoxWithConstraints(modifier,contentAlignment=Alignment.Center) {
        val width = minOf(maxWidth,maxHeight*1.8f)
        Box(Modifier.size(width,width/1.8f).clip(RoundedCornerShape(10.dp))) {
            Image(wood,null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                withTransform({ scale(size.width/1080f,size.height/600f,Offset.Zero) }) { nardInlay() }
            }
            Canvas(Modifier.fillMaxSize().pointerInput(game,moves) {
                if(moves.isEmpty()) return@pointerInput
                fun logical(at:Offset) = Offset(at.x*1080f/size.width,at.y*600f/size.height)
                var lastPoint:Int? = null
                var lastUp = -10000L
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val at = logical(down.position)
                    val from = nardHitPoint(at.x,at.y,game.turn)
                    val choices = moves.filter { it.from == from }
                    down.consume()
                    var dragged = false
                    try {
                        while(true) {
                            val event = awaitPointerEvent()
                            val touch = event.changes.firstOrNull { it.id == down.id } ?: break
                            if(touch.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                            if(!dragged && (touch.position-down.position).getDistance() > viewConfiguration.touchSlop) {
                                dragged = true
                                lastPoint = null
                                if(from != null && choices.isNotEmpty()) { lifted=from; choose(from) }
                            }
                            finger=logical(touch.position)
                            touch.consume()
                            if(!touch.pressed) {
                                val to = nardHitPoint(finger.x,finger.y,game.turn)
                                if(dragged) {
                                    choices.firstOrNull { it.to==to }?.let(play)
                                } else if(from != null && from == to) {
                                    if(lastPoint==from && touch.uptimeMillis-lastUp in 0..viewConfiguration.doubleTapTimeoutMillis &&
                                        choices.isNotEmpty()) {
                                        play(choices.maxBy { it.die })
                                        lastPoint=null
                                    } else {
                                        onTap(from)
                                        lastPoint=from
                                        lastUp=touch.uptimeMillis
                                    }
                                }
                                break
                            }
                        }
                    } finally { lifted=null }
                }
            }) {
                withTransform({ scale(size.width/1080f,size.height/600f,Offset.Zero) }) {
                    val progress = motion.value
                    val flight = game.last?.takeIf { progress < 1f }
                    val player = game.lastPlayer
                    fun count(state: NardGame, point: Int, side: Int) = when(point) {
                        24 -> state.bar[side]
                        25 -> state.off[side]
                        else -> abs(state.points[point])
                    }
                    val hit = flight != null && flight.to < 24 && game.bar[1-player] > start.bar[1-player]
                    fun stack(point: Int, side: Int, n: Int) {
                        for (index in 0 until n) {
                            if (index == n-1 && point==lifted && side==game.turn) continue
                            if (index == n-1 && ((flight?.to == point && side == player) || (hit && point == 24 && side != player))) continue
                            checker(place(point,index,n,side),side,if(point==24) 22f else 29f,
                                index == n-1 && (point == selected || (selected == null && moves.any { it.from == point })))
                        }
                    }
                    game.points.forEachIndexed { i,n -> stack(i,if(n>=0) 0 else 1,abs(n)) }
                    game.bar.forEachIndexed { side,n -> stack(24,side,n) }
                    game.off.forEachIndexed { side,n ->
                        for(i in 0 until n) {
                            if(i==n-1 && flight?.to==25 && side==player) continue
                            val p=place(25,i,n,side)
                            val edge=if(side==0) Color(0xFFC8C2AF) else Color(0xFF41444A)
                            drawRoundRect(edge,p-Offset(24f,6f),Size(48f,12f),CornerRadius(5f))
                            drawLine(if(side==0) Color.White else Color.Gray,p-Offset(20f,3f),p+Offset(20f,-3f),2f)
                        }
                    }
                    val source=lifted ?: selected
                    if(source != null) {
                        val glow = if (game.turn == 0) Color(0xFFFFDB65) else Color(0xFF66FFEE)
                        for (to in moves.filter { it.from == source }.map { it.to }.distinct()) {
                            val x = if (to == 25) 1021f else nardFileX(to)
                            val top = if (to == 25) game.turn == 1 else to >= 12
                            val bounds = Offset(x - 31f, if (top) 27f else 328f)
                            val area = Size(62f, 245f)
                            drawRoundRect(glow.copy(alpha = pulse.value * .37f), bounds, area, CornerRadius(17f))
                            drawRoundRect(glow.copy(alpha = pulse.value), bounds, area,
                                CornerRadius(17f), style = Stroke(5f))
                            val hovered = lifted != null && nardHitPoint(finger.x, finger.y, game.turn) == to
                            drawCircle(glow, if (hovered) 17f else 9f, Offset(x, if (top) 253f else 347f))
                        }
                    }
                    if (flight != null) {
                        fun glide(from:Int,to:Int,side:Int) {
                            val n=count(start,from,side)
                            val end=count(game,to,side)
                            val a=place(from,n-1,n,side)
                            val b=place(to,end-1,end,side)
                            checker(lerp(a,b,progress)-Offset(0f,24f*sin(PI*progress).toFloat()),side,29f,false)
                        }
                        if(hit) glide(flight.to,24,1-player)
                        glide(flight.from,flight.to,player)
                    }
                    val tumble = if(game.last == null) 1f-progress else 0f
                    game.dice.forEachIndexed { i,d ->
                        val cast=casts[i]
                        drawRollingDie(d, tumble, cast, i)
                    }
                    if(lifted!=null) checker(finger-Offset(0f,9f),game.turn,32f,true)
                }
            }
        }
    }
}

internal data class Cast(val landing:Offset,val travel:Float,val height:Float,val spin:Float,val tilt:Float)

internal fun DrawScope.drawRollingDie(value: Int, tumble: Float, cast: Cast, index: Int = 0) {
    val bounce = abs(sin(tumble * PI * 2.35)).toFloat() * cast.height * tumble
    val position = cast.landing + Offset(tumble * cast.travel, -bounce)
    val face = if (tumble > .14f) 1 + (value + index + (tumble * 16).toInt()) % 6 else value
    die(face, position, cast.tilt + tumble * cast.spin)
}
