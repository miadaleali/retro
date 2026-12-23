package com.shahsara.segaclub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val brass: Color
    get() = if (SegaColors.isDark) Color(0xFFE2C08B) else Color(0xFF805C2F)

@Composable
internal fun HokmTable(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(RoundedCornerShape(22.dp))) {
        if (!SegaColors.isDark) DaylightTable(Modifier.matchParentSize())
        else ShahsaraAssetImage(
            assetPath = "hokm/table_night.png",
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.FillBounds
        )
        Box(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 4.dp), content = content)
    }
}

// Keep the width of the rail and its brass inlays consistent across table shapes.
@Composable
private fun DaylightTable(modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val rail = minOf(11.dp.toPx(), size.minDimension * .045f)
        val radius = 22.dp.toPx()
        val feltSize = Size(size.width - 2*rail, size.height - 2*rail)
        val feltCorner = CornerRadius((radius - rail).coerceAtLeast(0f))
        val rim = Brush.linearGradient(listOf(Color(0xFF64412C), Color(0xFFC39156), Color(0xFF815338), Color(0xFF54382A)))
        val felt = Brush.radialGradient(listOf(Color(0xFF419486), Color(0xFF287B70), Color(0xFF145B54)),
            center = Offset(size.width * .42f, size.height * .32f), radius = size.maxDimension * .81f)
        val random = kotlin.random.Random(137)
        val grain = IntArray(64 * 64) { index ->
            val warp = if ((index / 64 + index % 64) % 4 == 0) 7 else 0
            android.graphics.Color.argb(random.nextInt(3, 17) + warp, 255, 252, 221)
        }
        val tile = android.graphics.Bitmap.createBitmap(grain, 64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val weave = ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
        val gold = Color(0xFFF0CB87)
        onDrawBehind {
            drawRoundRect(rim, cornerRadius = CornerRadius(radius))
            drawRoundRect(gold, cornerRadius = CornerRadius(radius), style = Stroke(1.6.dp.toPx()))
            val lip = rail - 1.3.dp.toPx()
            drawRoundRect(gold, Offset(lip,lip), Size(size.width-2*lip, size.height-2*lip),
                CornerRadius((radius-lip).coerceAtLeast(0f)))
            drawRoundRect(felt, Offset(rail,rail), feltSize, feltCorner)
            drawRoundRect(weave, Offset(rail,rail), feltSize, feltCorner)
            val seam = rail + 4.dp.toPx()
            if (size.minDimension > 2*seam) {
                drawRoundRect(Color(0x609DCEAF), Offset(seam,seam), Size(size.width-2*seam,size.height-2*seam),
                    CornerRadius((radius-seam).coerceAtLeast(0f)), style = Stroke(.7.dp.toPx()))
            }
            val inlay = rail * .32f
            fun inlayAt(x: Float, y: Float) {
                rotate(45f, Offset(x,y)) {
                    drawRect(gold, Offset(x-inlay/2, y-inlay/2), Size(inlay,inlay))
                }
            }
            for (step in 1..3) {
                val fraction = step / 4f
                inlayAt(size.width*fraction, rail/2)
                inlayAt(size.width*fraction, size.height-rail/2)
                inlayAt(rail/2, size.height*fraction)
                inlayAt(size.width-rail/2, size.height*fraction)
            }
        }
    })
}

@Composable
internal fun TableToolbar(title: String, actions: @Composable RowScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = SegaColors.SurfacePrimary,
        border = BorderStroke(1.dp, brass.copy(alpha = .46f))) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(Icons.Rounded.Style, null, tint = brass, modifier = Modifier.padding(start = 4.dp).size(23.dp))
            Text(title, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                style = SegaTypography.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            actions()
        }
    }
}

@Composable
internal fun TableAction(icon: ImageVector, label: String, onClick: () -> Unit,
                        selected: Boolean = false, badge: String? = null, glyph: String? = null) {
    Box(Modifier.heightIn(min = 40.dp).arcadeKey(if (selected) brass else SegaColors.SurfaceElevated, brass.copy(alpha = .55f), CircleShape, onClick = onClick).semantics { contentDescription = label }
        .padding(2.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 34.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            val ink = if (selected) arcadeInk(brass) else SegaColors.TextPrimary
            if (glyph == null) Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
            else Text(glyph, color = ink, fontSize = 16.sp)
            if (badge != null) Text(badge, color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun TeamScore(label: String, score: Int, target: Int, tricks: Int, accent: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(SegaColors.SurfacePrimary)
        .border(1.dp, accent.copy(alpha = .52f), RoundedCornerShape(12.dp))
        .clearAndSetSemantics { contentDescription = "$label، $score امتیاز از $target، $tricks دور برده" }
        .padding(horizontal = 9.dp, vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(label, style = SegaTypography.Caption, modifier = Modifier.weight(1f),
                color = SegaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$score", color = accent, fontSize = 21.sp, lineHeight = 22.sp,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Black)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(if (target >= 250) 13 else 7) { index ->
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape)
                    .background(if (index < tricks) accent else SegaColors.BorderSubtle))
            }
        }
    }
}
