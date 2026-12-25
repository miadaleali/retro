package com.shahsara.segaclub

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*

private val chessNames = listOf("سرباز","اسب","فیل","رخ","وزیر","شاه")

// Original silhouettes on a 48-unit grid. Index matches the wire order p,n,b,r,q,k.
private val silhouettes = listOf(
    "M13 38 Q19 33 20 24 Q13 20 17 13 Q24 4 31 13 Q35 20 28 24 Q29 33 35 38 Z",
    "M10 38 Q11 31 22 23 L24 18 L14 23 L8 21 L7 17 L16 8 L16 3 L22 7 L28 5 Q42 13 38 38 Z",
    "M11 38 Q21 34 19 29 Q7 21 24 6 Q41 21 29 29 Q27 34 37 38 Z",
    "M10 38 L14 32 L15 18 L10 14 L10 6 H16 V11 H21 V6 H27 V11 H32 V6 H38 V14 L33 18 L34 32 L38 38 Z",
    "M11 38 L14 31 L6 11 L17 22 L24 7 L31 22 L42 11 L34 31 L37 38 Z",
    "M11 38 L14 31 Q0 11 18 15 L22 18 V11 H18 V7 H22 V3 H26 V7 H30 V11 H26 V18 L30 15 Q48 11 34 31 L37 38 Z"
).map { PathParser().parsePathString(it).toPath() }

private fun DrawScope.chessPiece(code: Int) {
    val type = code/2
    val pale = code%2 == 0
    val ink = if (pale) Color(0xFF533824) else Color(0xFFEDD3A1)
    val fill = Brush.verticalGradient(if (pale) listOf(Color.White,Color(0xFFF9E2B2))
        else listOf(Color(0xFF35465D),Color(0xFF0A1424)),0f,44f)
    scale(size.minDimension/48f, pivot=Offset.Zero) {
        fun line(x:Float,y:Float,u:Float,v:Float) =
            drawLine(ink,Offset(x,y),Offset(u,v),1.7f,StrokeCap.Round)
        fun bead(x:Float,y:Float) {
            drawCircle(fill,2.7f,Offset(x,y))
            drawCircle(ink,2.7f,Offset(x,y),style=Stroke(1.3f))
        }
        drawPath(silhouettes[type],fill)
        drawPath(silhouettes[type],ink,style=Stroke(1.65f,join=StrokeJoin.Round))
        when (type) {
            0 -> line(19f,25f,29f,25f)
            1 -> {
                drawCircle(ink,1.8f,Offset(17f,13f))
                line(28f,11f,34f,23f)
            }
            2 -> { bead(24f,6f); line(29f,13f,23f,21f); line(17f,29f,31f,29f) }
            3 -> { line(15f,18f,33f,18f); line(14f,32f,34f,32f) }
            4 -> { bead(6f,11f); bead(24f,7f); bead(42f,11f); line(14f,30f,34f,30f) }
            5 -> { line(24f,17f,24f,27f); line(14f,31f,34f,31f) }
        }
        val base = androidx.compose.ui.geometry.Size(32f,5f)
        drawRect(fill,Offset(8f,38f),base)
        drawRect(ink,Offset(8f,38f),base,style=Stroke(1.6f))
    }
}

@Composable
internal fun ChessBoard(board: List<Int>, flipped: Boolean, selected: Int, origins: Set<Int>,
                        targets: Set<Int>, from: Int, to: Int, checkedKing: Int, choose: (Int) -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF9D693B),Color(0xFF38251B))))
            .padding(6.dp).border(1.dp,Color(0xFFE2BE7F)).padding(1.dp)) {
            repeat(8) { row ->
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    repeat(8) { col ->
                        val i = if (flipped) 63-row*8-col else row*8+col
                        val code = board[i]
                        val file = 'a'+i%8
                        val rank = 8-i/8
                        val label = if (code<0) "خالی" else chessNames[code/2] + if (code%2==0) " سفید" else " سیاه"
                        val pale = (row+col)%2==0
                        val square = when {
                            code == checkedKing && code >= 0 -> Color(0xFFCB5654)
                            i == selected -> Color(0xFFE4AD48)
                            i == from || i == to -> if (pale) Color(0xFFE0D78E) else Color(0xFF989E58)
                            pale -> Color(0xFFEFDDBD)
                            else -> Color(0xFF477268)
                        }
                        val ink = if (pale) Color(0xFF254D46) else Color(0xFFF4E4C6)
                        Box(Modifier.weight(1f).fillMaxHeight().background(square)
                            .clickable(enabled=i in origins || i in targets) { choose(i) }
                            .semantics { contentDescription = "$file$rank، $label" }) {
                            Canvas(Modifier.fillMaxSize()) {
                                if (code>=0) chessPiece(code)
                                if (i in targets) {
                                    val u = size.minDimension
                                    if (code<0) drawCircle(Color(0xAB162F32),u*.14f)
                                    else drawCircle(Color(0xFFB63D31),u*.45f,style=Stroke(u*.065f))
                                }
                            }
                            if (col==0) Text(rank.toString(),Modifier.align(Alignment.TopStart),color=ink,fontSize=8.sp,lineHeight=8.sp)
                            if (row==7) Text(file.toString(),Modifier.align(Alignment.BottomEnd),color=ink,fontSize=8.sp,lineHeight=8.sp)
                        }
                    }
                }
            }
        }
    }
}
