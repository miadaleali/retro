package com.shahsara.segaclub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.*

internal fun Modifier.nardRoomLight(): Modifier = drawWithCache {
    val top = Brush.radialGradient(listOf(Color(0x779E693B),Color.Transparent),
        Offset(size.width*.85f,0f),size.maxDimension*.78f)
    val felt = Brush.radialGradient(listOf(Color(0x99268B77),Color.Transparent),
        Offset(size.width*.1f,size.height*.68f),size.maxDimension*.8f)
    onDrawBehind { drawRect(top); drawRect(felt) }
}

@Composable
internal fun GlassDiceButton(enabled: Boolean, roll: () -> Unit) {
    val shape = CircleShape
    Box(Modifier.padding(4.dp).size(60.dp).alpha(if(enabled) 1f else .5f)
        .shadow(7.dp,shape).clip(shape)
        .background(Brush.linearGradient(listOf(Color(0xFF96CFC0),Color(0xFF255C59),Color(0xFF102E33),Color(0xFF417C72))))
        .border(1.5.dp,Brush.linearGradient(listOf(Color(0xFFFFE7AA),Color(0xFF856036),Color(0xFFEACD96))),shape)
        .clickable(enabled=enabled,role=Role.Button,onClick=roll)
        .semantics { contentDescription="ریختن تاس" },contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r=size.minDimension/2
            drawOval(Brush.verticalGradient(listOf(Color.White.copy(alpha=.46f),Color.Transparent),endY=r),
                Offset(r*.28f,r*.12f),Size(r*1.44f,r*.88f))
            rotate(-15f,center) {
                val half=r*.44f
                drawRoundRect(Color(0xFFFFEDCD),center-Offset(half,half),Size(half*2,half*2),CornerRadius(half*.26f))
                for(i in -1..1) for(j in -1..1) if(abs(i)==abs(j))
                    drawCircle(Color(0xFF204645),half*.135f,center+Offset(i*half*.52f,j*half*.52f))
            }
        }
    }
}

private val inlayBrass = Color(0xFFD5A460)
private val bone = Color(0xFFF0DBAB)
private val ebony = Color(0xFF35241D)
private val jade = Color(0xFF165F57)

// Six radial rhombi with alternating bone, inlayBrass and ebony triangular inlays.
private fun DrawScope.khatam(c:Offset, r:Float) {
    fun vertex(angle:Double, radius:Float) = c+Offset(cos(angle).toFloat()*radius,sin(angle).toFloat()*radius)
    for (i in 0..5) {
        val angle=i*PI/3
        val tip=vertex(angle,r)
        for(sign in listOf(-1,1)) {
            val valley=vertex(angle+sign*PI/6,r*.57f)
            val path=Path().apply { moveTo(c.x,c.y);lineTo(tip.x,tip.y);lineTo(valley.x,valley.y);close() }
            drawPath(path,if(sign<0) bone else if(i%2==0) jade else ebony)
            drawPath(path,inlayBrass,style=Stroke(r*.034f))
        }
    }
    drawCircle(inlayBrass,r*.12f,c)
}

internal fun DrawScope.nardInlay() {
    val seam = Color(0xFF51331F)
    for(left in listOf(32f,532f)) {
        val field=Size(436f,546f)
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xBBD8A571),Color(0x88DAA76E),Color(0xADA97955)),
            endY=580f),Offset(left,27f),field,CornerRadius(5f))
        drawRoundRect(inlayBrass,Offset(left,27f),field,CornerRadius(5f),style=Stroke(2.5f))
        val center=Offset(left+218f,300f)
        drawCircle(seam.copy(alpha=.5f),34f,center)
        drawCircle(inlayBrass,32f,center,style=Stroke(1.4f))
        khatam(center,29f)
    }
    for(point in 0..23) {
        val x=nardFileX(point)
        val edge=if(point<12) 571f else 29f
        val dy=if(point<12) -1 else 1
        val path=Path().apply { moveTo(x-34f,edge); lineTo(x,edge+dy*231f);lineTo(x+34f,edge);close() }
        val colors=if(point%2==0) listOf(Color(0xFF123D39),jade,Color(0xFF113832))
            else listOf(Color(0xFF49232A),Color(0xFF894C3D),Color(0xFF522E27))
        drawPath(path,Brush.horizontalGradient(colors,x-34f,x+34f))
        drawPath(path,bone.copy(alpha=.9f),style=Stroke(1.5f))
        drawLine(inlayBrass.copy(alpha=.6f),Offset(x-21f,edge+dy*3),Offset(x,edge+dy*177),1f)
        drawLine(inlayBrass.copy(alpha=.6f),Offset(x+21f,edge+dy*3),Offset(x,edge+dy*177),1f)
    }
    for(x in listOf(481f,519f,978f)) drawLine(inlayBrass,Offset(x,25f),Offset(x,575f),1.6f)
    for(y in 43..558 step 21) khatam(Offset(500f,y.toFloat()),9f)
    for(y in listOf(28f,307f)) {
        val bounds=Size(66f,265f)
        drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF0F1817),Color(0xFF36443C),Color(0xFF212921),Color(0xFF141915)),
            988f,1054f),Offset(988f,y),bounds,CornerRadius(15f))
        drawRoundRect(inlayBrass,Offset(988f,y),bounds,CornerRadius(15f),style=Stroke(2f))
    }
    drawRect(Brush.radialGradient(listOf(Color(0x30FFE6AD),Color.Transparent),Offset(160f,10f),480f),size=Size(1080f,600f))
}
