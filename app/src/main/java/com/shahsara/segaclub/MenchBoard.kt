package com.shahsara.segaclub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.json.JSONObject

// Rotate a quarter of the track to keep board coordinates in sync with server distances.
private fun Offset.rotateSeat(seat: Int): Offset {
    var p = this
    repeat(seat) { p = Offset(10f - p.y, p.x) }
    return p
}

private val track = List(40) { step ->
    val i = step % 10
    when {
        i < 4 -> Offset(i.toFloat(), 4f)
        i < 9 -> Offset(4f, 8f - i)
        else -> Offset(5f, 0f)
    }.rotateSeat(step / 10)
}

internal fun menchPoint(seat: Int, piece: Int, step: Int): Offset = when {
    step < 0 -> {
        val x = .78f + 1.44f * (piece % 2)
        val y = 1.83f + 1.1f * (piece / 2)
        Offset(if (seat == 1 || seat == 2) 10f - x else x, if (seat >= 2) 10f - y else y)
    }
    step < 40 -> track[(seat * 10 + step) % 40]
    else -> Offset(step - 39f, 5f).rotateSeat(seat)
}

@Composable
internal fun MenchBoard(pieces: List<List<Int>>, turn: Int, moves: List<Int>, last: JSONObject?, move: (Int) -> Unit) {
    val ink = Color(0xFF112338)
    val ivory = Color(0xFFFFF1D2)
    val gold = Color(0xFFFFCD74)
    val pulse = rememberInfiniteTransition(label = "mench").animateFloat(
        .25f, .85f, infiniteRepeatable(tween(840), RepeatMode.Reverse), label = "legal move")
    val progress = remember { pieces.map { row -> row.map { Animatable(it.toFloat()) } } }
    pieces.forEachIndexed { seat, row ->
        row.forEachIndexed { i, step ->
            LaunchedEffect(step) {
                val position = progress[seat][i]
                if (position.value < 0 || step < position.value) position.snapTo(step.toFloat())
                else if (position.value != step.toFloat()) {
                    position.animateTo(step.toFloat(), tween(90 * (step - position.value.toInt())))
                }
            }
        }
    }
    val onMove by rememberUpdatedState(move)
    Canvas(Modifier.aspectRatio(1f).background(Brush.linearGradient(listOf(Color(0xFF174942), Color(0xFF092C31), Color(0xFF132630))), SegaDimens.ShapeLg)
        .border(2.dp, gold, SegaDimens.ShapeLg)
        .pointerInput(pieces, turn, moves) {
            detectTapGestures { tap ->
                val unit = size.width / 11.6f
                val point = tap / unit - Offset(.8f, .8f)
                fun distance(i: Int) = (point - menchPoint(turn, i, pieces[turn][i])).getDistance()
                moves.minByOrNull { distance(it) }?.takeIf { distance(it) < .68f }?.let { onMove(it) }
            }
        }) {
        val unit = size.width / 11.6f
        fun px(p: Offset) = (p + Offset(.8f, .8f)) * unit
        if (unit <= 0f) return@Canvas
        val shadow = Color(0x8803121A)
        val dash = PathEffect.dashPathEffect(floatArrayOf(.13f * unit, .09f * unit))
        // Inlaid brass links sit below the raised squares of the shared circuit.
        track.forEachIndexed { index, point ->
            val start = px(point)
            val end = px(track[(index + 1) % track.size])
            drawLine(shadow, start, end, unit * .24f)
            drawLine(gold.copy(alpha = .7f), start, end, unit * .07f)
            drawCircle(ivory, unit * .064f, (start + end) / 2f)
        }
        for (seat in 0..3) {
            val color = menchColors[seat]
            val base = px(Offset(1.5f, 1.5f).rotateSeat(seat))
            val corner = base - Offset(1.86f, 1.89f) * unit
            val radius = CornerRadius(unit * .5f)
            val extent = Size(3.72f * unit, 3.78f * unit)
            drawRoundRect(shadow, corner, extent, radius)
            drawRoundRect(color.copy(alpha = if (seat == turn) .14f else .055f), corner, extent, radius)
            drawRoundRect(color.copy(alpha = if (seat == turn) .9f else .32f), corner, extent, radius,
                style = Stroke(unit * .045f))
            val divider = if (seat >= 2) 8.82f else 1.18f
            drawLine(color.copy(alpha = .28f), Offset(base.x - unit * 1.54f, px(Offset(0f, divider)).y),
                Offset(base.x + unit * 1.54f, px(Offset(0f, divider)).y), unit * .035f)
            repeat(4) { i ->
                val reserve = px(menchPoint(seat, i, -1))
                drawCircle(color.copy(alpha = .055f), unit * .42f, reserve)
                drawCircle(color.copy(alpha = .38f), unit * .42f, reserve,
                    style = Stroke(unit * .045f, pathEffect = dash))
                val home = px(menchPoint(seat, i, 40 + i))
                drawCircle(shadow, unit * .455f, home)
                drawCircle(color.copy(alpha = .36f + i * .12f), unit * .40f, home)
                drawCircle(color, unit * .39f, home, style = Stroke(.055f * unit))
                drawCircle(ivory.copy(alpha = .55f), unit * .09f, home)
            }
            repeat(10) { i ->
                val center = px(track[seat * 10 + i])
                val at = center - Offset(.4f, .4f) * unit
                val tile = Size(.8f * unit, .8f * unit)
                val bevel = CornerRadius(.21f * unit)
                val tint = if (i == 0) color else if (i % 2 == 0) ivory else Color(0xFFEAD5AE)
                drawRoundRect(shadow, at + Offset(0f, .085f * unit), tile, bevel)
                drawRoundRect(Brush.verticalGradient(listOf(lerp(tint, Color.White, .24f), tint,
                    lerp(tint, ink, .18f)), at.y, at.y + tile.height), at, tile, bevel)
                drawRoundRect(Color.White.copy(alpha = .52f), at, tile, bevel, style = Stroke(unit * .024f))
            }
            val arrow = Path().apply {
                val tip = px(Offset(.23f, 4f).rotateSeat(seat))
                val a = px(Offset(-.14f, 3.8f).rotateSeat(seat))
                val b = px(Offset(-.14f, 4.2f).rotateSeat(seat))
                moveTo(tip.x, tip.y)
                lineTo(a.x, a.y)
                lineTo(b.x, b.y)
                close()
            }
            drawPath(arrow, ink)
        }
        drawCircle(gold, unit * .35f)
        drawCircle(menchColors[turn], unit * .23f)
        pieces.forEachIndexed { seat, row ->
            val color = menchColors[seat]
            row.forEachIndexed piece@{ i, step ->
                val distance = progress[seat][i].value
                val from = distance.toInt()
                val a = menchPoint(seat, i, from)
                val b = menchPoint(seat, i, minOf(from + 1, step))
                val p = px(a + (b - a) * (distance - from))
                val active = seat == turn && i in moves
                val recent = last?.optInt("seat", -1) == seat && last.optInt("piece", -1) == i
                if (active) {
                    drawCircle(color.copy(alpha = pulse.value * .46f), .54f * unit, p)
                }
                if (active || recent) {
                    drawCircle(if (active) Color.White else gold, .45f * unit, p, style = Stroke(.08f * unit))
                }
                if (step < 0 && !active) {
                    drawCircle(color.copy(alpha = .27f), .29f * unit, p)
                    drawCircle(color.copy(alpha = .48f), .27f * unit, p, style = Stroke(.035f * unit))
                    drawCircle(ivory.copy(alpha = .32f), .06f * unit, p - Offset(.08f, .1f) * unit)
                    return@piece
                }
                drawCircle(Color.Black.copy(alpha = .58f), .35f * unit, p + Offset(.03f, .08f) * unit)
                drawCircle(ink, .35f * unit, p)
                val glint = p - Offset(.11f, .14f) * unit
                drawCircle(Brush.radialGradient(listOf(lerp(color, Color.White, .7f), color,
                    lerp(color, Color.Black, .55f)), glint, .5f * unit), .31f * unit, p)
                drawCircle(Color.White.copy(alpha = .8f), .055f * unit, glint)
            }
        }
    }
}
