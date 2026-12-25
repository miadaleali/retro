package com.shahsara.segaclub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog

internal data class MatchResult(val game: String, val won: Boolean?, val detail: String,
                               val title: String? = null)

@Composable
internal fun MatchResultDialog(controller: SegaAppController) {
    val result = controller.matchResult ?: return
    val accent = when (result.won) {
        true -> Color(0xFFFFD477)
        false -> Color(0xFFFF958A)
        null -> Color(0xFF80DEDC)
    }
    val reveal = remember(result) { Animatable(0f) }
    LaunchedEffect(result) { reveal.animateTo(1f, tween(360)) }
    Dialog(onDismissRequest = { controller.matchResult = null }) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            val shape = RoundedCornerShape(26.dp)
            Column(Modifier.fillMaxWidth().graphicsLayer {
                alpha = reveal.value
                scaleX = .88f + reveal.value*.12f
                scaleY = scaleX
            }.background(Brush.verticalGradient(listOf(lerp(Color(0xFF102334),accent,.16f), Color(0xFF0C1726))),shape)
                .border(1.dp,accent.copy(alpha=.65f),shape).verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("پایان بازی  ·  ${result.game}",color=Color.White,style=SegaTypography.BodyBold)
                Icon(when (result.won) {
                    true -> Icons.Rounded.EmojiEvents
                    false -> Icons.Rounded.SportsEsports
                    null -> Icons.Rounded.Handshake
                }, null, tint=accent, modifier=Modifier.size(78.dp)
                    .background(accent.copy(alpha=.12f),CircleShape).border(1.dp,accent, CircleShape).padding(14.dp))
                Text(result.title ?: when (result.won) {
                    true -> "پیروز شدید!"
                    false -> "این بار باختید"
                    null -> "بازی مساوی شد"
                }, color=accent, style=SegaTypography.Headline, textAlign=TextAlign.Center)
                Text(result.detail, color=Color.White, style=SegaTypography.BodyBold, textAlign=TextAlign.Center)
                SegaButton("باشه", { controller.matchResult = null }, Modifier.fillMaxWidth())
            }
        }
    }
}

// Use the status area for incoming chat so pieces and touch targets stay clear.
@Composable
internal fun TableStatus(controller: SegaAppController, status: String, nard: Boolean = false, openChat: () -> Unit) {
    val messages = if (nard) controller.roomChat else controller.hokmTableChat
    val seat = if (nard) controller.myController-1 else controller.myHokmSeat
    val latest = messages.lastOrNull { it.senderId != controller.currentUser?.id }
    val index = if (nard) (if (latest?.senderId == controller.currentRoom?.seat1?.id) 0 else 1)
        else latest?.controller
    val chat = latest?.takeIf { index != null && index != seat && controller.hokmSeatBubbles[index] == it.text }
    val tint = if (chat == null) Color(0xFFF4D398) else Color(0xFF7DE6CC)
    Row(Modifier.fillMaxWidth().height(46.dp)
        .then(if (chat != null) Modifier.clickable(onClick = openChat) else Modifier)
        .background(Color(0xFF112638),SegaDimens.ShapeMd)
        .border(1.dp,tint.copy(alpha=.45f),SegaDimens.ShapeMd).padding(horizontal=10.dp),
        verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Icon(if (chat == null) Icons.Rounded.Info else Icons.Rounded.Forum,null,tint=tint,modifier=Modifier.size(18.dp))
        Text(if (chat == null) status else "${chat.senderName}  •  ${chat.text}",
            Modifier.weight(1f).semantics { if (chat != null) liveRegion = LiveRegionMode.Polite },color=tint,
            style=SegaTypography.BodyBold, maxLines=2,overflow=TextOverflow.Ellipsis)
    }
}

// Keep the incoming message in view even when the controls need scrolling.
@Composable
internal fun TableSidePanel(width: Dp, toolbar: @Composable () -> Unit,
                            status: @Composable () -> Unit, controls: @Composable () -> Unit) {
    Column(Modifier.width(width).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        toolbar()
        status()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            controls()
        }
    }
}
