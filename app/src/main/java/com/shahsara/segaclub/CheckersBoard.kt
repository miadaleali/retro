package com.shahsara.segaclub

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*

@Composable
internal fun CheckersBoard(board: List<Int>, me: Int, selected: Int, origins: Set<Int>,
                           targets: Set<Int>, last: Int, choose: (Int) -> Unit) {
    val gold = Color(0xFFFFD479)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFA46C40),Color(0xFF412219))))
            .padding(7.dp).border(1.dp,gold).padding(1.dp)) {
            repeat(8) { row ->
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    repeat(8) { col ->
                        val i = if (me == 0) row*8+col else 63-row*8-col
                        val piece = board[i]
                        val playable = i in origins || i in targets
                        val square = when {
                            i == selected -> Color(0xFFA17332)
                            i == last -> Color(0xFF42786C)
                            (row+col)%2 == 0 -> Color(0xFFEBD5AF)
                            else -> Color(0xFF20443F)
                        }
                        val label = when {
                            piece < 0 -> "خالی"
                            piece%2 == me -> "خودی"
                            else -> "حریف"
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().background(square)
                            .clickable(enabled=playable) { choose(i) }
                            .semantics { contentDescription = "خانه ${i+1}، $label" + if (piece>=2) "، شاه" else "" },
                            contentAlignment=Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) {
                                val u = size.minDimension
                                if (i in targets) {
                                    drawCircle(gold,u*.13f)
                                    drawCircle(gold,u*.26f,style=Stroke(u*.035f))
                                }
                                if (piece >= 0) {
                                    val light = piece%2 == 0
                                    val rim = if (light) Color(0xFF96642E) else Color(0xFF680F25)
                                    val face = if (light) Color(0xFFFFEDC1) else Color(0xFFE94B57)
                                    drawCircle(Color.Black.copy(alpha=.42f),u*.405f,center+Offset(0f,u*.06f))
                                    drawCircle(rim,u*.394f,center+Offset(0f,u*.025f))
                                    val top = center-Offset(0f,u*.032f)
                                    drawCircle(Brush.radialGradient(listOf(lerp(face,Color.White,.45f),face,rim),
                                        top-Offset(u*.1f,u*.13f),u*.61f),u*.38f,top)
                                    drawCircle(rim.copy(alpha=.7f),u*.28f,top,style=Stroke(u*.033f))
                                    drawCircle(Color.White.copy(alpha=.5f),u*.32f,top,style=Stroke(u*.016f))
                                    if (playable) drawCircle(if (i==selected) gold else Color(0xFF71F0CC),
                                        u*.45f, style=Stroke(u*.045f))
                                }
                            }
                            if (piece >= 2) Icon(Icons.Rounded.Star,null,Modifier.fillMaxSize(.46f),
                                tint=if (piece==2) Color(0xFF81471C) else gold)
                        }
                    }
                }
            }
        }
    }
}
