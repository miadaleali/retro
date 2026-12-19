package com.shahsara.segaclub

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray
import org.json.JSONObject

data class ShelemRules(val jokers: Boolean, val aerial: Boolean, val threePass: Boolean)

@Composable
internal fun ShelemSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = SegaTypography.BodyBold)
        Switch(checked = checked, onCheckedChange = change)
    }
}

private fun JSONObject.cards(key: String): List<String> {
    val items = optJSONArray(key) ?: return emptyList()
    return List(items.length()) { items.getString(it) }
}

private fun JSONObject.seats(key: String): List<Int> {
    val items = optJSONArray(key) ?: return emptyList()
    return List(items.length()) { items.getInt(it) }
}

internal fun shelemNumber(value: Int) = value.toString().map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

private data class ShelemThrow(val key: String, val rect: Rect)

@Composable
private fun ShelemCard(key: String, width: Dp, height: Dp = width * 1.43f, selected: Boolean = false,
                       dim: Boolean = false, modifier: Modifier = Modifier, tap: (() -> Unit)? = null) {
    val card = HokmCard.fromKey(key)
    if (card != null) {
        HokmVectorPlayingCard(card, selected, dim, width, height, tap, modifier)
        return
    }
    val shape = RoundedCornerShape(7.dp)
    val ink = if (key == "JR") Color(0xFFA22338) else Color(0xFF252132)
    Box(modifier.size(width,height).background(if (dim) Color.LightGray else Color(0xFFFFF8E8), shape)
        .border(if (selected) 2.dp else 1.dp, if (selected) SegaColors.GenesisGold else Color.Gray, shape)
        .then(if (tap == null) Modifier else Modifier.clickable(onClick = tap)).padding(4.dp)) {
        Text("J★", Modifier.align(AbsoluteAlignment.TopLeft), color = ink, fontWeight = FontWeight.Black, fontSize = (width.value*.23f).sp)
        Text("★", Modifier.align(Alignment.Center), color = ink, fontSize = (width.value*.51f).sp)
        Text(if (key == "JR") "قرمز" else "مشکی", Modifier.align(Alignment.BottomCenter), color = ink, fontSize = 11.sp)
    }
}

@Composable
private fun ShelemHand(cards: List<String>, rows: Int, columns: Int, selected: Set<String>, legal: Set<String>,
                       exchange: Boolean, flyingKey: String?, tap: ((String,Rect) -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = ((maxWidth - 12.dp) * .22f).coerceIn(68.dp,90.dp)
        val height = width * 1.43f
        SegaSurfaceCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
            borderColor = if (tap != null) SegaColors.GenesisGold else SegaColors.BorderStrong,
            contentPadding = PaddingValues(horizontal=6.dp,vertical=3.dp)) {
            repeat(rows) { row ->
                val slice = cards.drop(row*columns).take(columns)
                Box(Modifier.fillMaxWidth().height(height + if (exchange) 19.dp else 8.dp), contentAlignment = Alignment.BottomCenter) {
                    CardFan(slice.asReversed(), width, if (exchange) 25.dp else 44.dp, startAtRight = true) { _, key ->
                        var rect by remember { mutableStateOf<Rect?>(null) }
                        val lift by animateDpAsState(if (key in selected) (-10).dp else 0.dp, label = "discard")
                        // Reserve space within the scroll viewport so lifted cards remain fully visible.
                        Box(Modifier.padding(top = if (exchange) 11.dp else 0.dp).offset(y=lift)) {
                            ShelemCard(key, width, height, key in selected || (tap != null && !exchange && key in legal),
                                key !in legal, Modifier.onGloballyPositioned { rect = it.cardRect() }
                                    .then(if (key == flyingKey) Modifier.graphicsLayer { alpha = 0f } else Modifier),
                                if (tap != null && key in legal) ({ rect?.let { tap(key,it) } }) else null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BidPanel(base: Int, max: Int, aerial: Boolean, pass: () -> Unit, bid: (Int) -> Unit, fly: () -> Unit) {
    var amount by remember(base) { mutableIntStateOf(base) }
    Surface(shape = RoundedCornerShape(16.dp), color = SegaColors.SurfacePrimary, tonalElevation = 6.dp) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    SegaButton("−", { amount -= 5 }, Modifier.size(40.dp), enabled = amount > base, fontSize = 21.sp)
                    Text(shelemNumber(amount),Modifier.padding(horizontal = 12.dp),fontSize = 26.sp,fontWeight = FontWeight.Black)
                    SegaButton("+", { amount += 5 }, Modifier.size(40.dp), enabled = amount < max, fontSize = 21.sp)
                }
            }
            Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                SegaOutlinedButton("پاس", pass)
                SegaButton("اعلام", { bid(amount) }, enabled = amount > base, height = 40.dp)
                if (aerial) SegaOutlinedButton("شلم هوایی", fly, accentColor = SegaColors.GenesisGold)
            }
        }
    }
}

@Composable
private fun TeamScore(label: String, hand: Int?, total: Int, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$label  ·  دست ${hand?.let(::shelemNumber) ?: "—"}", color=color, fontWeight=FontWeight.Bold, fontSize=15.sp)
        Text("کل  ${shelemNumber(total)}",style=SegaTypography.Caption)
    }
}

@Composable
internal fun ShelemTableScreen(controller: SegaAppController) {
    val room = controller.currentHokmRoom ?: return
    val rules = room.shelem ?: return
    val g = controller.shelemState ?: return
    val me = controller.myHokmSeat
    val phase = g.getString("phase")
    val turn = g.getInt("turn")
    val maker = g.getInt("declarer")
    val myTurn = me == turn && controller.canPlayHokm
    val round = g.getInt("round")
    val id = g.getString("id")
    val kitty = g.cards("kitty")
    val exchange = phase == "exchange" && myTurn
    val trump = g.optString("trump").firstOrNull()?.let(CardSuit::fromChar)
    val pool = g.cards("hand") + if (exchange) kitty else emptyList()
    val hand = listOf("JR","JB").filter(pool::contains) + HokmEngine.sortHand(pool.mapNotNull(HokmCard::fromKey),trump).map { it.key }
    val mine = me % 2
    val score = g.seats("score")
    val points = g.seats("handPoints")
    val whites = g.seats("white")
    val reds = g.seats("red")
    val passed = g.seats("passed")
    val bidBase = maxOf(if (rules.jokers) 120 else 100,g.getInt("bid"))
    var joker by remember(id,round,phase,turn) { mutableStateOf<ShelemThrow?>(null) }
    var flying by remember(id,round) { mutableStateOf<ShelemThrow?>(null) }
    var landing by remember(flying) { mutableStateOf<Rect?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var confirmAerial by remember(id,round,phase) { mutableStateOf(false) }
    var discard by remember(id,round,exchange) { mutableStateOf(emptySet<String>()) }
    var chat by remember { mutableStateOf(false) }
    var exit by remember { mutableStateOf(false) }
    val duration = g.optLong("turnTimeoutMs",7000).coerceAtLeast(1)
    val deadline = controller.shelemTurnDeadline
    val remaining by produceState(1f, deadline, duration) {
        do {
            value = ((deadline-SystemClock.elapsedRealtime()).toFloat()/duration).coerceIn(0f,1f)
            if (value > 0) kotlinx.coroutines.delay(100)
        } while (value > 0)
    }
    val short = LocalConfiguration.current.screenHeightDp < (if (phase=="bid" || exchange) 710 else 590) || WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    fun name(i: Int) = room.seats[i].displayName ?: "ربات ${shelemNumber(i+1)}"
    fun play(source: ShelemThrow, suit: String = "") {
        flying = source
        controller.shelemMove("play",JSONObject().put("card",source.key).put("trump",suit))
    }
    BackHandler(enabled = !exit) { exit = true }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { origin=it.positionInRoot() }) {
        Column(Modifier.fillMaxSize().background(SegaColors.CanvasGradient).padding(5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            TableToolbar("شلم · ${shelemNumber(room.targetScore)}") {
                if (phase == "bid" && !myTurn && rules.aerial && me !in passed)
                    TableAction(Icons.Rounded.Star,"شلم هوایی",{ confirmAerial = true })
                if (phase in listOf("play","trick")) TableAction(Icons.Rounded.Flag, "واگذاری با موافقت یار",
                    { controller.shelemMove("white") }, me in whites, glyph = "🏳️")
                if (phase !in listOf("result","ended")) TableAction(Icons.Rounded.Flag, "رأی پایان بازی",
                    { controller.shelemMove("red") }, me in reds, glyph = "🚩")
                if (room.chatEnabled) TableAction(Icons.Rounded.Forum,"پیام سریع",{ chat = true })
                if (room.voiceEnabled) TableAction(Icons.Rounded.Mic,"گفتگوی صوتی",
                    { controller.toggleVoiceChat(!controller.isVoiceActive) },controller.isVoiceActive)
                TableAction(Icons.AutoMirrored.Filled.ExitToApp,"ترک میز",{ exit = true })
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.SpaceBetween,
                verticalAlignment=Alignment.CenterVertically) {
                TeamScore("ما",points.getOrNull(mine),score[mine],HokmCasinoColors.MyTeamBlue)
                if (phase != "bid" && maker >= 0) Text(
                    (if (g.optBoolean("aerial")) "شلم هوایی" else "تعهد ${shelemNumber(g.getInt("bid"))}") + "  " + (trump?.symbol ?: ""),
                    fontWeight=FontWeight.Bold)
                TeamScore("حریف",points.getOrNull(1-mine),score[1-mine],HokmCasinoColors.OpponentRed)
            }
            HokmTable(Modifier.fillMaxWidth().weight(1f)) {
                val positions = listOf(Alignment.BottomCenter,Alignment.CenterEnd,Alignment.TopCenter,Alignment.CenterStart)
                val table = g.getJSONArray("table")
                if (table.length() > 0) CenterTrickCards(List(table.length()) { table.getJSONObject(it) }, me,
                    flying?.key,{ landing=it },Modifier.align(Alignment.Center).fillMaxWidth(.65f).fillMaxHeight(.66f),
                    76.dp,.42f,{ it.getInt("seat") },{ it.getString("card") }) { p,w -> ShelemCard(p.getString("card"),w) }
                positions.forEachIndexed { offset,pos ->
                    val i = (me+offset)%4
                    val slot = room.seats[i]
                    val bids = g.optJSONArray("bids")
                    val bidText = if (phase == "bid") listOfNotNull(
                        bids?.takeUnless { it.isNull(i) }?.let { shelemNumber(it.getInt(i)) },
                        "پاس".takeIf { i in passed }).joinToString(" · ") else ""
                    Column(Modifier.align(pos), horizontalAlignment=Alignment.CenterHorizontally) {
                        if (phase=="bid" && i==turn && i!=me) {
                            Surface(shape=RoundedCornerShape(10.dp),color=SegaColors.SurfacePrimary) {
                                Text("خواندن  ${shelemNumber(bidBase)}",Modifier.padding(horizontal=8.dp,vertical=2.dp),
                                    fontSize=16.sp,fontWeight=FontWeight.Bold,color=SegaColors.TextPrimary)
                            }
                        }
                        if (bidText.isNotEmpty()) Surface(shape=RoundedCornerShape(8.dp),color=Color(0xFF382D16)) {
                            Text(bidText,Modifier.padding(horizontal=8.dp),color=Color(0xFFFFDA82),fontWeight=FontWeight.Bold)
                        }
                        HokmTablePlayerBadge(slot.copy(displayName=name(i),isBot=slot.isEmpty || slot.isBot,
                            isConnected=slot.isEmpty || slot.isConnected,botRoundsPlayed=g.optJSONArray("missed")?.optInt(i) ?: slot.botRoundsPlayed),
                            if (offset%2==0) HokmCasinoColors.MyTeamBlue else HokmCasinoColors.OpponentRed,
                            i==maker && phase!="bid",i==turn && phase in listOf("bid","play","exchange"),remaining,
                            i in reds,i in whites,{ slot.userId?.let(controller::openUserProfile) },
                            controller.hokmSeatBubbles[i],null,offset%2==1 || short)
                    }
                }
                if (phase == "exchange" && !myTurn) {
                    Text("انتخاب کف · ${name(turn)}",
                        Modifier.align(Alignment.Center),color=Color.White,fontWeight=FontWeight.Bold)
                }
                if (phase == "result") Text("پایان دست",Modifier.align(Alignment.Center),color=Color.White,fontWeight=FontWeight.Bold)
            }
            if (phase=="bid" && myTurn) Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                key(id,round,turn) { BidPanel(bidBase,if (rules.jokers) 200 else 165,
                    rules.aerial,{ controller.shelemMove("pass") },
                    { controller.shelemMove("bid",JSONObject().put("amount",it)) },{ confirmAerial=true }) }
            }
            if (exchange) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
                Text("برگ‌های کف را انتخاب کنید",style=SegaTypography.BodyBold)
                SegaButton("تأیید  ${shelemNumber(discard.size)} / ${shelemNumber(kitty.size)}",
                    { controller.shelemMove("exchange",JSONObject().put("cards",JSONArray(discard.toList()))) },
                    enabled=discard.size==kitty.size, height = 40.dp)
            }
            val playable = phase=="play" && myTurn
            ShelemHand(hand,if (short) 1 else 2,if (short) maxOf(1,hand.size) else if (exchange) (hand.size+1)/2 else 6,
                discard, if (playable) g.cards("legal").toSet() else hand.toSet(),exchange,flying?.key,
                if (exchange || playable) ({ k,rect ->
                    if (exchange) {
                        if (k in discard) discard -= k else if (discard.size<kitty.size) discard += k
                    } else if (flying==null) {
                        val source=ShelemThrow(k,rect)
                        if (k in listOf("JR","JB") && trump==null) joker=source else play(source)
                    }
                }) else null)
            if (room.chatEnabled) HokmGameChatBar(controller)
        }
        flying?.let { card -> TableCardFlight(card.rect,landing,origin,Modifier.align(AbsoluteAlignment.TopLeft),
            { flying=null }) { w,h -> ShelemCard(card.key,w,h) } }
        }
        if (confirmAerial && phase=="bid" && me !in passed) {
            val reward=when (room.targetScore) { 400->400; 665,800->600; 1165,1200->800; else->1200 }
            SegaModalDialog("اعلام شلم هوایی","با همین ۱۲ برگ و بدون برداشتن کف، باید هر ۱۲ دست را بگیرید. برد ${shelemNumber(reward)} امتیاز دارد. اگر حریف حتی یک دست بگیرد، ${shelemNumber(reward)} امتیاز از تیم شما کم می‌شود.",onDismiss={confirmAerial=false}) {
                SegaButton("تأیید شلم هوایی",{ confirmAerial=false; controller.shelemMove("aerial") })
                SegaOutlinedButton("انصراف",{confirmAerial=false})
            }
        }
        joker?.let { card ->
            SegaModalDialog("خال حکم را انتخاب کنید",onDismiss = { joker = null }) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceEvenly) {
                    CardSuit.entries.forEach { s ->
                        SegaButton(s.symbol, { joker = null; play(card,s.keyChar.toString()) },
                            containerColor = SegaColors.SurfaceElevated,
                            contentColor = if (s.isRed) HokmCasinoColors.CardCrimson else SegaColors.TextPrimary,
                            fontSize = 28.sp)
                    }
                }
            }
        }
        if (chat) HokmTableChatModal(controller,true) { chat = false }
        if (exit) SegaModalDialog("ترک میز شلم","خروج از بازی در جریان یک امتیاز منفی دارد.",onDismiss = {exit=false}) {
            SegaButton("ترک میز",controller::leaveHokmRoom)
            SegaOutlinedButton("ادامهٔ بازی",{exit=false})
        }
    }
}
