package com.shahsara.segaclub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
    step < 0 -> Offset(.8f + 1.4f * (piece % 2), .8f + 1.4f * (piece / 2)).rotateSeat(seat)
    step < 40 -> track[(seat * 10 + step) % 40]
    else -> Offset(step - 39f, 5f).rotateSeat(seat)
}

@Composable
internal fun MenchBoard(pieces: List<List<Int>>, turn: Int, moves: List<Int>, last: JSONObject?, move: (Int) -> Unit) {
    val ink = Color(0xFF112338)
    val ivory = Color(0xFFFFF1D2)
    val gold = Color(0xFFFFCD74)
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
    Canvas(Modifier.aspectRatio(1f).background(Brush.linearGradient(listOf(Color(0xFF25405A), ink)), SegaDimens.ShapeLg)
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
        fun socket(p: Offset, color: Color) {
            drawCircle(ink, .465f * unit, px(p))
            drawCircle(color, .408f * unit, px(p))
            drawCircle(Color.Black.copy(alpha = .14f), .31f * unit, px(p), style = Stroke(.035f * unit))
        }
        for (seat in 0..3) {
            val color = menchColors[seat]
            val base = px(Offset(1.5f, 1.5f).rotateSeat(seat))
            val corner = base - Offset(1.81f, 1.81f) * unit
            val radius = CornerRadius(unit * .6f)
            val extent = Size(3.62f * unit, 3.62f * unit)
            drawRoundRect(color.copy(alpha = .18f), corner, extent, radius)
            drawRoundRect(if (turn == seat) ivory else color, corner, extent, radius,
                style = Stroke(unit * if (turn == seat) .105f else .045f))
            repeat(4) { i ->
                socket(menchPoint(seat, i, -1), ink)
                socket(menchPoint(seat, i, 40 + i), color.copy(alpha = .72f))
            }
            repeat(10) { i -> socket(track[seat * 10 + i], if (i == 0) color else ivory) }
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
            row.forEachIndexed { i, step ->
                val distance = progress[seat][i].value
                val from = distance.toInt()
                val a = menchPoint(seat, i, from)
                val b = menchPoint(seat, i, minOf(from + 1, step))
                val p = px(a + (b - a) * (distance - from))
                val active = seat == turn && i in moves
                val recent = last?.optInt("seat", -1) == seat && last.optInt("piece", -1) == i
                if (active || recent) {
                    drawCircle(if (active) Color.White else gold, .45f * unit, p, style = Stroke(.08f * unit))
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
