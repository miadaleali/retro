package com.shahsara.segaclub

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

private const val Up = 1
private const val Down = 2
private const val Left = 4
private const val Right = 8
internal const val SegaDirectionBits = Up or Down or Left or Right

internal fun segaDirectionAt(x: Float, y: Float, width: Int, height: Int): Int {
    val radius = min(width, height) * 0.5f
    if (radius <= 0f) return 0
    val dx = (x - width * 0.5f) / radius
    val dy = (y - height * 0.5f) / radius
    val distanceSquared = dx * dx + dy * dy
    if (distanceSquared < 0.18f * 0.18f || distanceSquared > 1f) return 0

    // Eight equal angular sectors, including the diagonals between rocker arms.
    val sectorSlope = 0.41421356f // tan(22.5 degrees)
    var direction = 0
    if (abs(dx) > abs(dy) * sectorSlope) direction = if (dx < 0f) Left else Right
    if (abs(dy) > abs(dx) * sectorSlope) direction = direction or if (dy < 0f) Up else Down
    return direction
}

internal fun resolveSegaDirections(bits: Int): Int {
    var result = bits
    if (bits and (Left or Right) == (Left or Right)) result = result and (Left or Right).inv()
    if (bits and (Up or Down) == (Up or Down)) result = result and (Up or Down).inv()
    return result
}

@Composable
internal fun SegaDirectionPad(mask: Int, diameter: androidx.compose.ui.unit.Dp = 144.dp, onDirectionChange: (Int) -> Unit) {
    val update by rememberUpdatedState(onDirectionChange)
    val pressed = rememberUpdatedState(mask)
    val view = LocalView.current
    Spacer(Modifier.size(diameter)
        .semantics { contentDescription = "دستهٔ جهت هشت‌طرفه" }
        .pointerInput(Unit) {
            var previous = 0
            try {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        var bits = 0
                        for (touch in event.changes) {
                            if (touch.pressed) bits = bits or segaDirectionAt(
                                touch.position.x, touch.position.y, size.width, size.height
                            )
                            touch.consume()
                        }
                        val next = resolveSegaDirections(bits)
                        if (next != previous) {
                            if (previous == 0 && next != 0) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            previous = next
                            update(next)
                        }
                    }
                }
            } finally {
                if (previous != 0) update(0)
            }
        }
        .drawWithCache {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            fun pt(x: Float, y: Float) = c + Offset(x*r, y*r)
            val rim = Brush.linearGradient(listOf(Color(0xFF747C83), Color(0xFF31353D), Color(0xFF111318)), pt(-.7f,-.8f), pt(.6f,.9f))
            val disc = Brush.radialGradient(listOf(Color(0xFF4F535B), Color(0xFF34373E), Color(0xFF22242A)), pt(-.26f,-.35f), 1.24f*r)
            val rubber = Brush.linearGradient(listOf(Color(0xFF52565B), Color(0xFF313439), Color(0xFF24262A)), pt(-.45f,-.7f), pt(.36f,.73f))
            // A single molded cross. Round the twelve changes of direction to keep
            // both the inside shoulders and the four thumb rests continuous.
            val verts = listOf(pt(-.23f,-.79f),pt(.23f,-.79f),pt(.23f,-.23f),pt(.79f,-.23f),
                pt(.79f,.23f),pt(.23f,.23f),pt(.23f,.79f),pt(-.23f,.79f),
                pt(-.23f,.23f),pt(-.79f,.23f),pt(-.79f,-.23f),pt(-.23f,-.23f))
            val rocker = Path().apply {
                for (i in verts.indices) {
                    val corner = verts[i]
                    val before = corner + (verts[(i+11)%12]-corner) * .16f
                    val after = corner + (verts[(i+1)%12]-corner) * .16f
                    if (i==0) moveTo(before.x,before.y) else lineTo(before.x,before.y)
                    quadraticBezierTo(corner.x,corner.y,after.x,after.y)
                }
                close()
            }
            val arrow = Path().apply {
                val tip = pt(0f,-.70f); val left = pt(-.082f,-.60f); val right = pt(.082f,-.60f)
                moveTo(tip.x,tip.y); lineTo(right.x,right.y); lineTo(left.x,left.y); close()
            }
            val axes = intArrayOf(Up,Right,Down,Left)
            val bevel = Stroke(width = r*.014f)
            onDrawBehind {
                drawCircle(rim,r,c)
                drawCircle(Color(0xFF101115),r*.946f,c)
                drawCircle(disc,r*.885f,c)
                val bits = pressed.value
                val dx = (if (bits and Right != 0) 1 else 0) - (if (bits and Left != 0) 1 else 0)
                val dy = (if (bits and Down != 0) 1 else 0) - (if (bits and Up != 0) 1 else 0)
                translate(top=r*.037f) { drawPath(rocker,Color(0xFF121317)) }
                translate(left=dx*r*.026f,top=dy*r*.026f) {
                    drawPath(rocker,rubber)
                    drawPath(rocker,Color(0xFF64686B),style=bevel)
                    for (i in axes.indices) rotate(90f*i,c) {
                        val active = bits and axes[i] != 0
                        drawPath(arrow,if (active) Color(0xFFF9AB84) else Color(0xFFB2B4B5))
                        for (j in 0..1) {
                            val y = -.49f + j*.075f
                            drawLine(Color(0xFF202226),pt(-.123f,y),pt(.123f,y),r*.033f,StrokeCap.Round)
                            drawLine(Color(0xFF5C6064),pt(-.12f,y+.014f),pt(.12f,y+.014f),r*.012f,StrokeCap.Round)
                        }
                    }
                    drawCircle(Color(0xFF26282C),r*.169f,c)
                    drawCircle(Color(0xFF424549),r*.15f,c)
                }
            }
        })
}
