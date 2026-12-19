package com.shahsara.segaclub

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.PathParser

// All faces share a 168 × 240 design grid. Keep both indices inside the
// exposed strip of an overlapping card, including the two-digit ten.
private val suitOutlines = mapOf(
    CardSuit.DIAMOND to "M15,0 L28,15 L15,30 L2,15 Z",
    CardSuit.HEART to "M15,29 C10,24 0,17 0,9 C0,0 11,-2 15,8 C20,-2 30,0 30,9 C30,17 20,25 15,29 Z",
    CardSuit.SPADE to "M15,0 C12,5 1,13 1,19 C1,26 9,28 13,22 Q13,26 9,30 L21,30 Q17,26 17,22 C22,28 29,26 29,19 C29,13 18,5 15,0 Z",
    CardSuit.CLUB to "M15,0 C8,0 6,7 11,13 C4,8 0,13 0,18 C0,25 9,28 13,21 Q13,27 9,30 L21,30 Q17,27 17,21 C22,28 30,25 30,18 C30,12 24,9 19,13 C24,6 21,0 15,0 Z"
).mapValues { PathParser.createPathFromPathData(it.value)!! }

@Composable
internal fun HokmCardFace(card: HokmCard, modifier: Modifier = Modifier) {
    val bitmap = rememberAssetImageBitmap("hokm/${card.key}.png")?.asAndroidBitmap()
    Spacer(modifier.semantics { contentDescription = "${card.rankNameFa} ${card.suitNameFa}" }
        .drawWithCache {
            val face = RectF(0f, 0f, 168f, 240f)
            val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (card.isRed) 0xFFA81D36.toInt() else 0xFF192633.toInt()
                typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                textSize = 42f
                textScaleX = (34f / measureText(card.rankDisplay)).coerceAtMost(1f)
            }
            val suit = suitOutlines.getValue(card.suit)
            val center = if (card.rank == CardRank.TEN) 22f else 20f
            // Extend a strip of the card's own paper over its original printed index.
            // Court artwork begins at x=35, just outside the single-rank index.
            val indexWidth = if (card.rank == CardRank.TEN) 40 else 34
            val topPaper = Rect(1, 0, 3, 62)
            val bottomPaper = Rect(165, 178, 167, 240)
            val topIndex = RectF(0f, 0f, indexWidth.toFloat(), 62f)
            val bottomIndex = RectF(168f-indexWidth, 178f, 168f, 240f)
            onDrawBehind {
                drawIntoCanvas { composeCanvas ->
                    val canvas = composeCanvas.nativeCanvas
                    canvas.save()
                    canvas.scale(size.width / face.width(), size.height / face.height())
                    if (bitmap != null) {
                        canvas.drawBitmap(bitmap, null, face, photoPaint)
                        canvas.drawBitmap(bitmap, topPaper, topIndex, photoPaint)
                        canvas.drawBitmap(bitmap, bottomPaper, bottomIndex, photoPaint)
                    }
                    repeat(2) {
                        canvas.drawText(card.rankDisplay, center, 39f, ink)
                        canvas.save()
                        canvas.translate(center-15f, 44f)
                        canvas.drawPath(suit, ink)
                        canvas.restore()
                        canvas.rotate(180f, 84f, 120f)
                    }
                    canvas.restore()
                }
            }
        })
}
