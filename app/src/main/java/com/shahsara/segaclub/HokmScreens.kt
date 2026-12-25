package com.shahsara.segaclub

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ─────────────────────────────────────────────────────────────────────────────
// UNIFIED PROFESSIONAL COLOR PALETTE FOR HOKM & CASINO TABLE
// ─────────────────────────────────────────────────────────────────────────────
object HokmCasinoColors {
    val AccentBlue = Color(0xFF345D91)
    val AccentBlueGlow get() = if (SegaColors.isDark) Color(0xFFA3DED0) else Color(0xFF1F6756)
    val MyTeamBlue get() = if (SegaColors.isDark) Color(0xFF9ACAEF) else Color(0xFF295F89)
    val OpponentRed get() = if (SegaColors.isDark) Color(0xFFF49C9C) else Color(0xFF943B49)
    val AwayYellow get() = if (SegaColors.isDark) Color(0xFFFFCF78) else Color(0xFF875517)
    val InactiveGray get() = SegaColors.BorderStrong
    val CardIvory = Color(0xFFFFFDF8)
    val CardCrimson = Color(0xFFC91A25)
    val CardCharcoal = Color(0xFF1E2229)
}

// ─────────────────────────────────────────────────────────────────────────────
// 1. HOKM LOBBY SCREEN (Active 4-Seat Hokm Tables + Rejoin Own Seat Card)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun HokmLobbyScreen(controller: SegaAppController, nard: Boolean = false,
                    extraActions: (@Composable () -> Unit)? = null) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var passwordPromptRoom by remember { mutableStateOf<HokmRoomInfo?>(null) }
    var passwordSeat by remember { mutableIntStateOf(-1) }
    var roomPasswordInput by remember { mutableStateOf("") }

    val gameName = if (nard) "تخته‌نرد" else if (controller.dominoLobby) "دومینو" else if (controller.chessLobby) "شطرنج" else if (controller.checkersLobby) "چکرز" else if (controller.doozLobby) "دوز" else if (controller.pasurLobby) "یازده" else if (controller.menchLobby) "منچ" else if (controller.spadesLobby) "اسپیدز" else if (controller.shelemLobby) "شلم" else "حکم"
    val rooms = if (nard) controller.activeRooms.filter { it.isNard }.map { it.tableInfo() }
        else controller.hokmRooms.filter { it.domino == controller.dominoLobby && it.chess == controller.chessLobby && it.checkers == controller.checkersLobby && (it.dooz != null && !it.chess && !it.checkers) == controller.doozLobby && it.pasur == controller.pasurLobby && it.mench == controller.menchLobby && it.spades == controller.spadesLobby && (it.shelem != null) == controller.shelemLobby }
    val myUserId = controller.currentUser?.id ?: ""
    val myOpenRoom = remember(rooms.toList(), myUserId) {
        if (myUserId.isBlank()) null
        else rooms.find { r -> r.seats.any { it.userId == myUserId } }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SegaColors.CanvasGradient)
                .padding(SegaDimens.md),
            verticalArrangement = Arrangement.spacedBy(SegaDimens.sm)
        ) {
            LobbyMarquee(true, rooms.size, controller.onlineUsers.size, cardTitle = gameName,
                back = { controller.currentScreen = AppScreen.CONSOLE_HUB }, create = { showCreateDialog = true })

            extraActions?.invoke()
            // ─── REJOIN OWN ACTIVE TABLE CARD (If User Was Seated in an Open Table) ──
            if (myOpenRoom != null) {
                val mySeatInRoom = myOpenRoom.seats.first { it.userId == myUserId }.seatIndex
                SegaSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = SegaColors.SurfaceElevated,
                    borderColor = SegaColors.SegaBlueLight,
                    borderWidth = 1.6.dp,
                    shape = SegaDimens.ShapeMd,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "میز باز شما: ${myOpenRoom.name}",
                                style = SegaTypography.Title,
                                color = SegaColors.SegaBlueGlow,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "بازگشت مستقیم به صندلی قبلی شما در این میز",
                                style = SegaTypography.Caption,
                                fontSize = 11.sp
                            )
                        }
                        SegaButton(
                            text = "بازگشت به صندلی من",
                            icon = Icons.AutoMirrored.Filled.Login,
                            containerColor = SegaColors.SegaBlue,
                            onClick = {
                                controller.joinHokmRoom(
                                    roomId = myOpenRoom.id,
                                    preferredSeat = mySeatInRoom
                                )
                            },
                            height = 38.dp,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            // ─── ACTIVE 4-PLAYER HOKM TABLES LIST ───────────────────────────
            SegaSurfaceCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                containerColor = SegaColors.SurfacePrimary,
                borderColor = SegaColors.BorderSubtle,
                shape = SegaDimens.ShapeLg,
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TableRestaurant,
                            contentDescription = null,
                            tint = SegaColors.SegaBlueGlow,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "میزهای آنلاین $gameName",
                            style = SegaTypography.BodyBold,
                            fontSize = 12.sp
                        )
                    }
                    SegaStatusPill(
                        text = "${rooms.size} میز",
                        color = SegaColors.SegaBlueGlow
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (rooms.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(SegaDimens.ShapeMd)
                            .background(SegaColors.BackgroundDeep.copy(alpha = 0.7f))
                            .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(SegaColors.SurfaceElevated)
                                    .border(1.2.dp, SegaColors.BorderStrong, RoundedCornerShape(16.dp))
                                    .padding(8.dp)
                            ) {
                                ShahsaraAssetImage(
                                    assetPath = if (nard) "game_icons/backgammon.png" else if (controller.dominoLobby) "game_icons/domino.png" else if (controller.chessLobby) "game_icons/chess.png" else if (controller.checkersLobby) "game_icons/checkers.png" else if (controller.doozLobby) "game_icons/dooz.png" else if (controller.pasurLobby) "game_icons/11.png" else if (controller.menchLobby) "game_icons/mench.png" else if (controller.spadesLobby) "game_icons/spades.png" else if (controller.shelemLobby) "game_icons/shelem.png" else "game_icons/hokm.png",
                                    contentDescription = "$gameName",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            Text(
                                text = "هنوز هیچ میز آنلاین $gameName ساخته نشده است",
                                style = SegaTypography.Title,
                                color = SegaColors.TextPrimary
                            )
                            Text(
                                text = "میز جدید بسازید و با دوستان خود یا ربات‌های هوشمند شاه‌سرا بازی کنید.",
                                style = SegaTypography.Caption,
                                textAlign = TextAlign.Center
                            )
                            SegaButton(
                                text = "ساخت میز جدید $gameName",
                                icon = Icons.Default.Add,
                                onClick = { showCreateDialog = true },
                                containerColor = SegaColors.SegaBlue,
                                contentColor = Color.White
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(rooms) { room ->
                            val myExistingSeat = room.seats.find { it.userId == myUserId }
                            HokmRoomRowCard(
                                room = room,
                                isMyActiveRoom = myExistingSeat != null,
                                onJoinClick = { seatIdx ->
                                    val targetSeat = myExistingSeat?.seatIndex ?: seatIdx
                                    if (room.isPrivate && myExistingSeat == null) {
                                        roomPasswordInput = ""
                                        passwordSeat = targetSeat
                                        passwordPromptRoom = room
                                    } else {
                                        controller.joinHokmRoom(room.id, preferredSeat = targetSeat)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateHokmRoomDialog(
            controller = controller,
            nard = nard, onDismiss = { showCreateDialog = false }
        )
    }

    if (passwordPromptRoom != null) {
        SegaModalDialog(
            title = "میز خصوصی VIP $gameName",
            subtitle = "برای ورود به این میز رمز عبور را وارد کنید",
            icon = Icons.Default.Lock,
            onDismiss = { passwordPromptRoom = null }
        ) {
            SegaTextField(
                value = roomPasswordInput,
                onValueChange = { roomPasswordInput = it },
                placeholder = "رمز عبور میز $gameName...",
                leadingIcon = Icons.Default.Key,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaOutlinedButton(
                    text = "انصراف",
                    onClick = { passwordPromptRoom = null },
                    modifier = Modifier.weight(1f)
                )
                SegaButton(
                    text = "ورود به میز $gameName",
                    icon = Icons.AutoMirrored.Filled.Login,
                    containerColor = SegaColors.SegaBlue,
                    onClick = {
                        val r = passwordPromptRoom
                        passwordPromptRoom = null
                        if (r != null) controller.joinHokmRoom(r.id, roomPasswordInput, passwordSeat)
                    },
                    modifier = Modifier.weight(1.3f)
                )
            }
        }
    }
}

@Composable
internal fun HokmRoomRowCard(
    room: HokmRoomInfo,
    isMyActiveRoom: Boolean,
    onJoinClick: (Int) -> Unit
) {
    SegaSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = SegaColors.SurfaceElevated,
        borderColor = if (isMyActiveRoom) SegaColors.SegaBlueLight else SegaColors.BorderStrong,
        shape = SegaDimens.ShapeMd,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Text(
                    text = room.name,
                    style = SegaTypography.Title,
                    color = SegaColors.TextPrimary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(room.targetLabel, room.shelem?.let { if (it.jokers) "با جوکر" else "بی‌جوکر" },
                        "هوایی".takeIf { room.shelem?.aerial == true }, "سه پاس".takeIf { room.shelem?.threePass == true },
                        "خصوصی".takeIf { room.isPrivate }, "سطح ${room.minLevel}+".takeIf { room.minLevel > 0 }
                    ).joinToString(" · "),
                    style = SegaTypography.Caption
                )
            }

            SegaButton(
                text = when {
                    isMyActiveRoom -> "بازگشت به صندلی من"
                    room.isFull -> if (room.seats.size == 2) "تکمیل (۲/۲)" else "تکمیل (۴/۴)"
                    room.status == "playing" -> "نشستن جای ربات"
                    else -> if (room.seats.size == 2) "ورود (۱/۲)" else "ورود (${room.occupiedCount}/۴)"
                },
                onClick = { onJoinClick(-1) },
                enabled = isMyActiveRoom || !room.isFull,
                containerColor = if (!isMyActiveRoom && room.isFull) SegaColors.SurfaceInteractive else SegaColors.SegaBlue,
                height = 34.dp,
                fontSize = 11.sp
            )
        }

        if (room.status == "playing") {
            Text(if (room.domino || room.dooz != null || room.pasur || room.nard || room.mench) "در حال بازی" else "در حال بازی · تیم آبی ${room.teamScore[0]}  |  تیم قرمز ${room.teamScore[1]}",
                style = SegaTypography.BodyBold, color = SegaColors.TextPrimary)
        }
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            room.seats.forEach { slot ->
                val teamColor = if (room.mench) menchColors[slot.seatIndex] else if (slot.seatIndex % 2 == 0) HokmCasinoColors.MyTeamBlue else HokmCasinoColors.OpponentRed
                val borderCol = if (slot.isOccupied && !slot.isConnected) HokmCasinoColors.AwayYellow else teamColor.copy(alpha = 0.6f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(SegaDimens.ShapeSm)
                        .background(SegaColors.BackgroundDeep)
                        .border(1.2.dp, borderCol, SegaDimens.ShapeSm)
                        .clickable(enabled = isMyActiveRoom || slot.isEmpty) { onJoinClick(slot.seatIndex) }
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (slot.isOccupied) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SegaAvatar(
                                displayName = slot.displayName ?: "P",
                                avatarColorHex = slot.avatarColor,
                                photoUrl = slot.photoUrl ?: "",
                                size = 20.dp
                            )
                            Text(
                                text = slot.displayName ?: "بازیکن",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!slot.isConnected) HokmCasinoColors.AwayYellow else SegaColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = if (room.status == "playing") "ربات · ورود" else "صندلی خالی",
                            fontSize = 10.sp,
                            color = teamColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. CREATE HOKM ROOM DIALOG (Persists Settings Across Sessions)
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun CreateHokmRoomDialog(
    controller: SegaAppController,
    nard: Boolean = false,
    onDismiss: () -> Unit
) {
    val domino = !nard && controller.dominoLobby
    val chess = !nard && controller.chessLobby
    val checkers = !nard && controller.checkersLobby
    val dooz = !nard && (controller.doozLobby || checkers || chess)
    var doozMode by remember { mutableStateOf(controller.savedDoozMode) }
    val pasur = !nard && controller.pasurLobby
    val mench = !nard && controller.menchLobby
    val shelem = !nard && controller.shelemLobby
    val spades = !nard && controller.spadesLobby
    val gameName = if (nard) "تخته‌نرد" else if (domino) "دومینو" else if (chess) "شطرنج" else if (checkers) "چکرز" else if (dooz) "دوز" else if (pasur) "یازده" else if (mench) "منچ" else if (spades) "اسپیدز" else if (shelem) "شلم" else "حکم"
    var jokers by remember { mutableStateOf(true) }
    var aerial by remember { mutableStateOf(false) }
    var threePass by remember { mutableStateOf(false) }
    var roomName by remember {
        mutableStateOf("میز $gameName ${controller.currentUser?.displayName ?: "شاه‌سرا"}")
    }
    var selectedHandCount by remember { mutableIntStateOf(if (nard) controller.nardTarget else if (spades) controller.savedSpadesTarget else if (shelem) 400 else controller.savedHokmHandCount) }
    var scoreInput by remember { mutableStateOf((if (domino) controller.savedDominoTarget else controller.savedPasurTarget).toString()) }
    val scoreTarget = scoreInput.toIntOrNull()?.takeIf { it in 1..999 }
    var selectedMinLevel by remember { mutableIntStateOf(controller.savedHokmMinLevel) }
    var isPrivate by remember { mutableStateOf(controller.savedHokmIsPrivate) }
    var password by remember { mutableStateOf(controller.savedHokmPassword) }
    var chatEnabled by remember { mutableStateOf(controller.savedHokmChatEnabled) }
    var voiceEnabled by remember { mutableStateOf(nard || domino || dooz || pasur || mench || controller.savedHokmVoiceEnabled) }

    SegaModalDialog(
        title = "ساخت میز جدید $gameName شاه‌سرا",
        subtitle = "تنظیمات انتخابی شما برای ساخت‌های بعدی در حافظه ذخیره می‌شود",
        icon = Icons.Default.Style,
        onDismiss = onDismiss
    ) {
        SegaTextField(
            value = roomName,
            onValueChange = { roomName = it },
            placeholder = "نام میز $gameName",
            leadingIcon = Icons.Default.TableRestaurant,
            modifier = Modifier.fillMaxWidth()
        )

        if (nard) NardTargetPicker(selectedHandCount) { selectedHandCount = it }
        else if (chess) Text("شطرنج استاندارد · میزبان سفید است. برای هر حرکت ۳۰ ثانیه فرصت دارید.")
        else if (checkers) Text("چکرز ۸×۸ · هر نفر ۱۲ مهره دارد. زدن اجباری است و مهره در انتهای مسیر شاه می‌شود.")
        else if (dooz) {
            Text("نوع دوز", style = SegaTypography.BodyBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("classic" to "سه‌درسه", "nine" to "۹ مهره‌ای").forEach { (mode, label) ->
                    val active = doozMode == mode
                    Box(Modifier.weight(1f).height(44.dp).arcadeTab(active) { doozMode = mode },
                        contentAlignment = Alignment.Center) {
                        Text(label, color = if (active) Color.White else SegaColors.TextPrimary)
                    }
                }
            }
            Text(if (doozMode == "nine") "سه مهره را در یک خط بگذارید و یک مهرهٔ حریف را بردارید."
                else "با سه علامت یکسان در یک ردیف، ستون یا قطر برنده شوید.", style = SegaTypography.Body)
        } else if (domino || pasur) {
            Text("سقف امتیاز بازی", style = SegaTypography.BodyBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (if (domino) listOf(50, 100, 150) else listOf(31, 62, 100)).forEach { value ->
                    val active = scoreTarget == value
                    Box(Modifier.weight(1f).height(42.dp).arcadeTab(active) { scoreInput = value.toString() },
                        contentAlignment = Alignment.Center) {
                        Text(shelemNumber(value), color = if (active) Color.White else SegaColors.TextPrimary)
                    }
                }
            }
            SegaTextField(scoreInput, { input ->
                if (input.length <= 3 && input.all { it.isDigit() }) {
                    scoreInput = input.map { it.digitToInt().digitToChar() }.joinToString("")
                }
            }, "امتیاز دلخواه از ۱ تا ۹۹۹", Modifier.fillMaxWidth())
            Text("برای سقف دلخواه، عددی از ۱ تا ۹۹۹ وارد کنید.", style = SegaTypography.Caption)
        } else if (mench) {
            Text("۴ رنگ، هر رنگ ۴ مهره. ربات‌ها جای بازیکنان غایب بازی می‌کنند.", style = SegaTypography.Body)
        } else {
            if (shelem) {
                ShelemSwitch("بازی با جوکر", jokers) { jokers = it; selectedHandCount = 400 }
                ShelemSwitch("شلم هوایی", aerial) { aerial = it }
                ShelemSwitch("قانون سه پاس", threePass) { threePass = it }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (spades || shelem) "امتیاز پایان بازی" else "تعداد دست بازی (سقف برد)",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )
                SegaStatusPill(
                    text = if (spades || shelem) "$selectedHandCount امتیاز" else "$selectedHandCount دستی",
                    color = SegaColors.SegaBlueGlow
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (if (spades) listOf(250, 500, 750) else if (!shelem) HokmConstants.VALID_HAND_COUNTS else if (jokers) listOf(400,800,1200,1600) else listOf(400,665,1165)).forEach { count ->
                    val isSelected = selectedHandCount == count
                    Box(Modifier.weight(1f).height(54.dp)
                        .arcadeTab(isSelected) { selectedHandCount = count }, contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "$count",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = if (isSelected) Color.White else SegaColors.TextPrimary
                            )
                            Text(
                                text = if (spades || shelem) "امتیاز" else "دستی",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) Color.White else SegaColors.TextSecondary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "حداقل سطح ورود به میز:",
                    style = SegaTypography.BodyBold,
                    color = SegaColors.SegaBlueGlow,
                    fontSize = 12.sp
                )
                SegaStatusPill(
                    text = if (selectedMinLevel == 0) "آزاد برای همه" else "سطح $selectedMinLevel+",
                    color = SegaColors.SegaBlueGlow
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HokmConstants.MIN_LEVEL_OPTIONS.forEach { lvl ->
                    val isSelected = selectedMinLevel == lvl
                    Box(Modifier.weight(1f).height(36.dp)
                        .arcadeTab(isSelected) { selectedMinLevel = lvl }, contentAlignment = Alignment.Center) {
                        Text(
                            text = if (lvl == 0) "آزاد" else "+$lvl",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) Color.White else SegaColors.TextPrimary
                        )
                    }
                }
            }

        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SegaSwitchRow(
                title = "میز خصوصی VIP (با رمز عبور)",
                checked = isPrivate,
                onCheckedChange = { isPrivate = it },
                icon = Icons.Default.Lock,
                iconTint = SegaColors.SegaBlueGlow
            )
            SegaSwitchRow(
                title = "گفتگوی متنی و پیام‌های سریع سر میز",
                checked = chatEnabled,
                onCheckedChange = { chatEnabled = it },
                icon = Icons.Default.ChatBubbleOutline,
                iconTint = SegaColors.SegaBlueGlow
            )
            SegaSwitchRow(
                title = if (domino || dooz || pasur || mench) "گفتگوی صوتی بازیکنان" else "گفتگوی صوتی همزمان با یار و رقبا",
                checked = voiceEnabled,
                onCheckedChange = { voiceEnabled = it },
                icon = Icons.Default.Mic,
                iconTint = SegaColors.SegaBlueGlow
            )
        }

        AnimatedVisibility(visible = isPrivate) {
            SegaTextField(
                value = password,
                onValueChange = { password = it },
                placeholder = "رمز عبور میز خصوصی...",
                leadingIcon = Icons.Default.Key,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SegaOutlinedButton(
                text = "انصراف",
                onClick = onDismiss,
                accentColor = SegaColors.TextSecondary,
                modifier = Modifier.weight(1f),
                height = 46.dp
            )
            SegaButton(
                text = "ساخت میز و ورود به اتاق",
                enabled = (!nard && !domino && !dooz && !pasur && !mench) || (((!domino && !pasur) || scoreTarget != null) && controller.roomConnectionReady && roomName.isNotBlank() && (!isPrivate || password.isNotBlank())),
                icon = Icons.Default.AddCircleOutline,
                containerColor = SegaColors.SegaBlue,
                contentColor = Color.White,
                onClick = {
                    if (nard) controller.createNardRoom(roomName.trim(), if (isPrivate) password.trim() else "",
                        chatEnabled, voiceEnabled, selectedHandCount)
                    else controller.createHokmRoom(
                        roomName = roomName,
                        targetScore = if (pasur || domino) requireNotNull(scoreTarget) else selectedHandCount,
                        minLevel = selectedMinLevel,
                        isPrivate = isPrivate,
                        password = password,
                        chatEnabled = chatEnabled,
                        voiceEnabled = voiceEnabled,
                        doozMode = doozMode,
                        shelem = if (shelem) ShelemRules(jokers,aerial,threePass) else null
                    )
                    onDismiss()
                },
                modifier = Modifier.weight(1.6f),
                height = 46.dp
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. HOKM 4-SEAT WAITING ROOM SCREEN
//    - Does NOT auto-start when full; requires all 4 players to press "آماده‌ام".
//    - Disconnected/away players turn Yellow.
// ─────────────────────────────────────────────────────────────────────────────
@Composable
fun HokmWaitingRoomScreen(controller: SegaAppController, nardRoom: GameRoom? = null,
                          onMic: (() -> Unit)? = null, onExit: (() -> Unit)? = null) {
    val room = nardRoom?.tableInfo() ?: controller.currentHokmRoom ?: return
    val mySeat = if (room.nard) controller.myController - 1 else controller.myHokmSeat
    val isHost = room.hostId == controller.currentUser?.id || controller.isLocalHokmRoom
    val ctx = LocalContext.current

    var showShareMenuModal by remember { mutableStateOf(false) }
    var showInviteFriendsModal by remember { mutableStateOf(false) }
    var showLobbyChatModal by remember { mutableStateOf(false) }
    var clickedSeatedPlayer by remember { mutableStateOf<HokmPlayerSlot?>(null) }

    val mySlot = room.seats.getOrNull(mySeat)
    val myReady = mySlot?.isReady == true
    val readyCount = room.seats.count { it.isOccupied && it.isReady }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SegaColors.CanvasGradient)
                .padding(SegaDimens.md),
            verticalArrangement = Arrangement.spacedBy(SegaDimens.sm)
        ) {
            TableToolbar("${room.name} · ${room.targetLabel}") {
                TableAction(Icons.Rounded.Share, "اشتراک میز", { showShareMenuModal = true })
                TableAction(Icons.Rounded.PersonAdd, "دعوت از دوستان", {
                    controller.fetchFriends()
                    showInviteFriendsModal = true
                })
                if (room.chatEnabled) TableAction(Icons.Rounded.Forum, "گفتگوی میز", { showLobbyChatModal = true })
                if (room.voiceEnabled) TableAction(if (controller.isVoiceActive) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    "صحبت صوتی", { onMic?.invoke() ?: controller.toggleVoiceChat(!controller.isVoiceActive) }, controller.isVoiceActive)
                TableAction(Icons.AutoMirrored.Filled.ExitToApp, "ترک میز", onExit ?: controller::leaveHokmRoom)
            }

            nardRoom?.nardScore?.let { score ->
                Text("نتیجهٔ مسابقه   ·   سفید ${score[0]}   –   مشکی ${score[1]}",
                    style = SegaTypography.BodyBold, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            HokmTable(Modifier.fillMaxWidth().weight(1f)) {
                val positions = if (room.seats.size == 2) listOf(Alignment.BottomCenter, Alignment.TopCenter) else listOf(Alignment.BottomCenter, Alignment.CenterEnd, Alignment.TopCenter, Alignment.CenterStart)
                positions.forEachIndexed { offset, position ->
                    val index = (mySeat + offset) % room.seats.size
                    val slot = room.seats.getOrElse(index) { HokmPlayerSlot(index) }
                    HokmWaitingSeatCard(
                        slot = slot,
                        teamColor = if (room.mench) menchColors[index] else if (offset % 2 == 0) HokmCasinoColors.MyTeamBlue else HokmCasinoColors.OpponentRed,
                        isMe = index == mySeat,
                        bubbleText = controller.hokmSeatBubbles[index],
                        onClickEmpty = {
                            if (room.seats.size == 2) {
                                controller.fetchFriends()
                                showInviteFriendsModal = true
                            } else controller.switchHokmSeat(index)
                        },
                        onClickOccupied = { clickedSeatedPlayer = slot },
                        modifier = Modifier.align(position)
                    )
                }
            }

            // ─── BOTTOM 2 BUTTONS (Requires All 4 Players Ready Before 4-Human Start) ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaOutlinedButton(
                    text = if (myReady) "لغو آمادگی" else "آماده‌ام",
                    icon = Icons.Default.CheckCircleOutline,
                    onClick = { if (room.nard) controller.nardTable("ready", !myReady) else controller.toggleHokmReady() },
                    modifier = Modifier.weight(1f),
                    height = 48.dp
                )
                SegaButton(
                    text = when {
                        room.nard && !room.isFull -> "در انتظار حریف"
                        !room.readyToStart || !isHost -> "آماده: $readyCount از ${room.occupiedCount}"
                        room.isFull -> "شروع بازی"
                        else -> "شروع با ربات"
                    },
                    icon = if (isHost && room.readyToStart) Icons.Default.PlayArrow else Icons.Default.HourglassEmpty,
                    enabled = isHost && room.readyToStart,
                    onClick = { if (room.nard) controller.startMultiplayerGame() else controller.startHokmMultiplayerGame() },
                    modifier = Modifier.weight(1f),
                    height = 48.dp
                )
            }
        }
    }

    // ─── 1. SHARE 2-OPTION POPUP MODAL ──────────────────────────────────────
    if (showShareMenuModal) {
        SegaModalDialog(
            title = "اشتراک‌گذاری میز ${room.gameName}",
            subtitle = "روش دعوت بازیکنان به این میز را انتخاب کنید",
            icon = Icons.Default.Share,
            onDismiss = { showShareMenuModal = false }
        ) {
            SegaButton(
                text = "اشتراک در چت عمومی باشگاه",
                icon = Icons.Default.Forum,
                containerColor = SegaColors.SegaBlue,
                onClick = {
                    showShareMenuModal = false
                    if (room.nard) controller.shareRoomToPublicChat() else controller.shareHokmRoomToPublicChat()
                },
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp
            )
            SegaOutlinedButton(
                text = "اشتراک در شبکه‌های اجتماعی",
                icon = Icons.Default.Share,
                accentColor = SegaColors.SegaBlueGlow,
                onClick = {
                    showShareMenuModal = false
                    val txt = "بیا سر میز ${room.gameName} ${room.targetLabel} در شاه‌سرا!\nکد میز: ${room.id}\nhttps://shahsara.com"
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, txt)
                    }
                    ctx.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری میز ${room.gameName}"))
                },
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp
            )
        }
    }

    // ─── 2. INVITE FRIENDS TO HOKM ROOM MODAL ───────────────────────────────
    if (showInviteFriendsModal) {
        TableInviteDialog(controller, room) { showInviteFriendsModal = false }
    }

    // ─── 3. WAITING ROOM LOBBY CHAT MODAL ───────────────────────────────────
    if (showLobbyChatModal) {
        HokmTableChatModal(
            controller = controller,
            nard = room.nard, onDismiss = { showLobbyChatModal = false }
        )
    }

    // ─── 4. SEATED PLAYER PROFILE & ADMIN KICK MODAL ────────────────────────
    val seated = clickedSeatedPlayer
    if (seated != null && seated.isOccupied) {
        val isSeatedMe = seated.userId == controller.currentUser?.id
        SegaModalDialog(
            title = seated.displayName ?: "بازیکن",
            subtitle = if (room.domino || room.dooz != null || room.pasur) room.gameName else if (room.mench) menchNames[seated.seatIndex] else if (room.nard) (if (seated.seatIndex == 0) "سفید" else "مشکی") else if (seated.seatIndex % 2 == 0) "تیم آبی" else "تیم قرمز",
            icon = Icons.Default.Person,
            onDismiss = { clickedSeatedPlayer = null }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SegaAvatar(
                    displayName = seated.displayName ?: "P",
                    avatarColorHex = seated.avatarColor,
                    photoUrl = seated.photoUrl ?: "",
                    size = 68.dp,
                    isOnline = seated.isConnected,
                    ringColor = if (!seated.isConnected) HokmCasinoColors.AwayYellow
                    else if (seated.seatIndex % 2 == 0) HokmCasinoColors.MyTeamBlue
                    else HokmCasinoColors.OpponentRed
                )

                if (isSeatedMe) {
                    SegaButton(
                        text = "ویرایش پروفایل من",
                        icon = Icons.Default.Settings,
                        containerColor = SegaColors.SegaBlue,
                        onClick = {
                            clickedSeatedPlayer = null
                            controller.showEditProfileModal = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SegaButton(
                            text = "مشاهده پروفایل و دوستی",
                            icon = Icons.Default.PersonSearch,
                            containerColor = SegaColors.SegaBlue,
                            onClick = {
                                val uid = seated.userId
                                clickedSeatedPlayer = null
                                if (!uid.isNullOrBlank()) {
                                    controller.openUserProfile(uid)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (isHost) {
                            SegaButton(
                                text = "اخراج از میز (Kick)",
                                icon = Icons.Default.PersonRemove,
                                containerColor = SegaColors.RubyDanger,
                                onClick = {
                                    val uid = seated.userId
                                    clickedSeatedPlayer = null
                                    if (!uid.isNullOrBlank()) {
                                        if (room.nard) controller.nardTable("kick", target = uid) else controller.kickHokmPlayer(uid)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HokmWaitingSeatCard(
    slot: HokmPlayerSlot,
    teamColor: Color,
    isMe: Boolean,
    bubbleText: String?,
    onClickEmpty: () -> Unit,
    onClickOccupied: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAwayYellow = slot.isOccupied && !slot.isConnected
    val activeBorderColor = if (isAwayYellow) HokmCasinoColors.AwayYellow else teamColor

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(
            visible = !bubbleText.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .widthIn(max = 160.dp),
                color = SegaColors.SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, activeBorderColor)
            ) {
                Text(
                    text = bubbleText ?: "",
                    color = SegaColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Surface(
            modifier = Modifier
                .width(92.dp)
                .clip(RoundedCornerShape(18.dp))
                .clickable {
                    if (slot.isEmpty) onClickEmpty() else onClickOccupied()
                },
            color = SegaColors.SurfacePrimary,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(
                width = 2.2.dp,
                color = activeBorderColor
            )
        ) {
            Column(
                modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (slot.isOccupied) {
                    SegaAvatar(
                        displayName = slot.displayName ?: "P",
                        avatarColorHex = slot.avatarColor,
                        photoUrl = slot.photoUrl ?: "",
                        size = 44.dp,
                        isOnline = slot.isConnected,
                        ringColor = activeBorderColor
                    )
                    Text(
                        text = if (isMe) "${slot.displayName} (شما)" else (slot.displayName ?: "بازیکن"),
                        style = SegaTypography.BodyBold,
                        color = SegaColors.TextPrimary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isAwayYellow -> "⚠️ موقتاً خارج"
                            slot.isReady -> "✓ آماده"
                            else -> "منتظر آمادگی..."
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isAwayYellow -> HokmCasinoColors.AwayYellow
                            slot.isReady -> SegaColors.EmeraldSuccess
                            else -> SegaColors.TextSecondary
                        }
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.EventSeat,
                        contentDescription = null,
                        tint = teamColor,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "نشستن",
                        fontSize = 11.sp,
                        color = teamColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. FULL HOKM GAMEPLAY SCREEN
//    - Dynamic 7s / 3s (yellow) / 2s (red) slider countdown border
//    - Yellow indicator when player closes app or disconnects (first 10 turns)
//    - Automatic red flag after 10 inactive turns; kicked & game over after 20 turns
//    - Remaining cards of all 4 players revealed at end of each hand
//    - Highlighted playable cards on turn
//    - Top scoreboard shows ONLY suit symbol without "حکم ..." text
//    - Trump cards in hand do NOT have a crown icon
//    - Zero toast messages on non-turn or illegal suit clicks
// ─────────────────────────────────────────────────────────────────────────────
private data class HandThrow(val card: HokmCard, val source: Rect)

internal fun LayoutCoordinates.cardRect() = Rect(positionInRoot(), size.toSize())

@Composable
fun HokmGameplayScreen(controller: SegaAppController) {
    val state = controller.currentHokmGame ?: return
    val mySeat = controller.myHokmSeat
    var flight by remember(state.matchId, state.handsPlayed, state.completedTricks.size) { mutableStateOf<HandThrow?>(null) }
    var landing by remember(flight) { mutableStateOf<Rect?>(null) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val myTeam = HokmGameState.teamFor(mySeat)
    val oppTeam = 1 - myTeam
    var showChatSheet by remember { mutableStateOf(false) }
    var profileSeat by remember(state.matchId) { mutableStateOf<Int?>(null) }
    var showVoteEndDialog by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = state.phase != HokmPhase.GAME_OVER && !showExitConfirmDialog) {
        showExitConfirmDialog = true
    }

    val activeTurnSeat = if (state.phase == HokmPhase.SELECTING_TRUMP) {
        state.hakemSeatIndex
    } else {
        state.currentTurnSeatIndex
    }
    val activeSlot = state.players.getOrNull(activeTurnSeat)
    val activeHasRedFlag = state.voteEndSeats.contains(activeTurnSeat)
    val turnTimeoutMs = remember(activeTurnSeat, activeSlot?.isConnected, activeSlot?.botRoundsPlayed, activeHasRedFlag) {
        HokmConstants.getTurnTimeoutMs(activeSlot, activeHasRedFlag).toInt()
    }

    val turnProgressAnim = remember { Animatable(1f) }

    LaunchedEffect(controller.canPlayHokm, activeTurnSeat, state.phase, state.currentTrickPlays.size, state.handsPlayed) {
        if (!controller.canPlayHokm) return@LaunchedEffect
        turnProgressAnim.snapTo(1f)
        if (state.phase == HokmPhase.PLAYING || state.phase == HokmPhase.BIDDING || state.phase == HokmPhase.SELECTING_TRUMP) {
            turnProgressAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = turnTimeoutMs,
                    easing = LinearEasing
                )
            )
            if (controller.isLocalHokmRoom) return@LaunchedEffect
            // Auto-play if local player's timer finishes
            val cur = controller.currentHokmGame ?: return@LaunchedEffect
            if (cur.phase == HokmPhase.BIDDING && cur.currentTurnSeatIndex == mySeat) {
                HokmEngine.bid(cur, mySeat, estimateSpadesBid(cur.playerHands[mySeat]), auto = true)
                    ?.let { controller.updateHokmGameState(it) }
            } else if (cur.phase == HokmPhase.SELECTING_TRUMP && cur.hakemSeatIndex == mySeat) {
                val myHand = cur.playerHands.getOrNull(mySeat).orEmpty()
                val autoSuit = HokmBot.chooseTrump(myHand)
                val (next, _) = HokmEngine.selectTrump(cur, mySeat, autoSuit, isAutoPlay = true)
                if (next != null) controller.updateHokmGameState(next)
            } else if (cur.phase == HokmPhase.PLAYING && cur.currentTurnSeatIndex == mySeat) {
                val myHand = cur.playerHands.getOrNull(mySeat).orEmpty()
                if (myHand.isNotEmpty()) {
                    val autoCard = HokmBot.chooseCard(cur)
                    val (next, _) = HokmEngine.playCard(cur, mySeat, autoCard, isAutoPlay = true)
                    if (next != null) controller.updateHokmGameState(next)
                }
            }
        }
    }

    val topSeat = (mySeat + 2) % 4
    val rightSeat = (mySeat + 1) % 4
    val leftSeat = (mySeat + 3) % 4

    val myHand = state.playerHands.getOrNull(mySeat).orEmpty()
    val isMyTurnToPlay = state.phase == HokmPhase.PLAYING && state.currentTurnSeatIndex == mySeat
    val legalCards = remember(myHand, state.currentTrickPlays, state.completedTricks, state.spades) {
        HokmEngine.legalCards(state, myHand)
    }

    val turnClockActive = state.phase == HokmPhase.PLAYING || state.phase == HokmPhase.BIDDING || state.phase == HokmPhase.SELECTING_TRUMP

    val finalHand = state.phase == HokmPhase.GAME_OVER && state.gameResult?.reason == GameEndReason.SCORE_REACHED
    val revealHands = state.phase == HokmPhase.HAND_COMPLETE || finalHand

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { overlayOrigin = it.positionInRoot() }) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SegaColors.CanvasGradient)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TableToolbar(if (state.spades != null) "اسپیدز ${state.targetScore}" else "حکم ${state.targetScore.toString().map { "۰۱۲۳۴۵۶۷۸۹"[it.digitToInt()] }.joinToString("")} دستی") {
                    if (state.phase in listOf(HokmPhase.SELECTING_TRUMP, HokmPhase.PLAYING, HokmPhase.TRICK_COMPLETE)) {
                        val ownFlag = mySeat in controller.concessionSeats
                        TableAction(Icons.Rounded.OutlinedFlag, if (ownFlag) "پس گرفتن پرچم سفید" else "پرچم سفید برای واگذاری این دور",
                            controller::toggleWhiteFlag, selected = ownFlag, badge = if (controller.concessionSeat >= 0) "۱/۲" else null, glyph = "🏳️")
                    }
                    TableAction(Icons.Rounded.Flag, "رأی پایان بازی، ${state.voteEndSeats.size} رأی", { showVoteEndDialog = true },
                        selected = mySeat in state.voteEndSeats, badge = "${state.voteEndSeats.size}/${HokmConstants.VOTES_TO_END_REQUIRED}", glyph = "🚩")
                    if (state.chatEnabled) TableAction(Icons.Rounded.Forum, "پیام‌های سریع", { showChatSheet = true })
                    if (state.voiceEnabled) {
                        TableAction(if (controller.isVoiceActive) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                            "گفتگوی صوتی", { controller.toggleVoiceChat(!controller.isVoiceActive) }, controller.isVoiceActive)
                    }
                    TableAction(Icons.AutoMirrored.Filled.ExitToApp, "خروج از بازی", { showExitConfirmDialog = true })
                }
                HokmScoreBoardHud(state, myTeam, oppTeam)

                HokmTable(Modifier.fillMaxWidth().weight(1f)) {
                    val seat: @Composable (Int, Modifier) -> Unit = { index, placement ->
                        val partnerTeam = index == mySeat || index == topSeat
                        HokmTablePlayerBadge(
                            slot = state.players.getOrElse(index) { HokmPlayerSlot(index) },
                            teamColor = if (partnerTeam) HokmCasinoColors.MyTeamBlue else HokmCasinoColors.OpponentRed,
                            isHakem = state.spades == null && state.hakemSeatIndex == index,
                            bid = state.spades?.bids?.get(index),
                            isCurrentTurn = turnClockActive && activeTurnSeat == index,
                            turnProgress = if (activeTurnSeat == index) turnProgressAnim.value else 0f,
                            hasVotedEnd = index in state.voteEndSeats,
                            hasWhiteFlag = index in controller.concessionSeats || (revealHands &&
                                state.lastHandResult?.let { it.conceded && it.winnerTeamIndex != HokmGameState.teamFor(index) } == true),
                            remainingCards = if (revealHands) state.playerHands.getOrNull(index).orEmpty() else null,
                            bubbleText = controller.hokmSeatBubbles[index],
                            onProfileClick = {
                                val slot = state.players[index]
                                when {
                                    slot.isBot -> profileSeat = index
                                    index == mySeat && controller.currentUser != null -> controller.selectedProfile = controller.currentUser
                                    else -> slot.userId?.let(controller::openUserProfile)
                                }
                            },
                            compact = !partnerTeam,
                            modifier = placement
                        )
                    }
                    if (revealHands) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween) {
                            seat(topSeat, Modifier.fillMaxWidth(.78f))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                seat(leftSeat, Modifier.weight(1f))
                                seat(rightSeat, Modifier.weight(1f))
                            }
                            seat(mySeat, Modifier.fillMaxWidth(.78f))
                        }
                    } else {
                        seat(topSeat, Modifier.align(Alignment.TopCenter))
                        seat(rightSeat, Modifier.align(Alignment.CenterEnd))
                        seat(leftSeat, Modifier.align(Alignment.CenterStart))
                        seat(mySeat, Modifier.align(Alignment.BottomCenter))
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .then(
                                if (state.phase == HokmPhase.SELECTING_TRUMP || state.phase == HokmPhase.BIDDING)
                                    Modifier.fillMaxWidth(.90f).fillMaxHeight(.76f)
                                else Modifier.fillMaxSize().padding(horizontal = 70.dp, vertical = 67.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        when (state.phase) {
                            HokmPhase.BIDDING -> {
                                if (activeTurnSeat == mySeat) {
                                    SpadesBidPicker { value ->
                                        if (controller.currentHokmGame === state) {
                                            HokmEngine.bid(state, mySeat, value)?.let { controller.updateHokmGameState(it) }
                                        }
                                    }
                                } else {
                                    Text("اعلام دست · ${activeSlot?.displayName.orEmpty()}", color = Color.White,
                                        style = SegaTypography.BodyBold)
                                }
                            }
                            HokmPhase.SELECTING_TRUMP -> {
                                if (state.hakemSeatIndex == mySeat) {
                                    ShahsaraTrumpSelectorCard(
                                        onSelectSuit = { chosenSuit ->
                                            val (next, _) = HokmEngine.selectTrump(state, mySeat, chosenSuit)
                                            if (next != null) {
                                                controller.showHokmSeatBubble(
                                                    mySeat,
                                                    chosenSuit.symbol
                                                )
                                                controller.updateHokmGameState(next)
                                            }
                                        }
                                    )
                                } else {
                                    val hakemName = state.players.getOrNull(state.hakemSeatIndex)?.displayName ?: "حاکم"
                                    Surface(
                                        color = SegaColors.SurfaceElevated,
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.5.dp, SegaColors.SegaBlueLight)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text("👑", fontSize = 18.sp)
                                            Text(
                                                text = "در حال تعیین خال حکم توسط $hakemName...",
                                                style = SegaTypography.BodyBold,
                                                color = SegaColors.TextPrimary,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }

                            HokmPhase.HAND_COMPLETE, HokmPhase.GAME_OVER -> Unit
                            else -> {
                                HokmCenterTrickCards(
                                    plays = state.currentTrickPlays,
                                    mySeat = mySeat,
                                    flyingCard = flight?.card,
                                    onLandingMeasured = { landing = it }
                                )
                            }
                        }
                    }
                }

                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val compactHeight = LocalConfiguration.current.screenHeightDp < 540 || WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    val cardWidth = ((maxWidth - 12.dp) * .22f).coerceIn(68.dp, 90.dp)
                    val rowsHeight = (cardWidth * 1.43f + 8.dp) * (if (compactHeight) 1 else 2) + 10.dp
                    Box(Modifier.fillMaxWidth().height(rowsHeight)) {
                        if (revealHands) {
                            if (state.spades != null) {
                                val round = state.spades
                                SegaSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
                                    val heading = when {
                                        finalHand -> if (state.gameResult?.winnerTeamIndex == myTeam) "بردید" else "باختید"
                                        state.lastHandResult?.conceded == true -> "واگذاری دور"
                                        else -> "نتیجهٔ دور"
                                    }
                                    Text(heading, style = SegaTypography.Title)
                                    listOf(myTeam, oppTeam).forEach { team ->
                                        val label = if (team == myTeam) "شما" else "حریف"
                                        Text("$label  ·  ${round.delta[team]} امتیاز  ·  اضافه: ${round.bags[team]}",
                                            style = SegaTypography.BodyBold)
                                    }
                                }
                            } else state.lastHandResult?.let { result ->
                                SegaSurfaceCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        val winner = if (result.winnerTeamIndex == myTeam) "تیم شما" else "تیم حریف"
                                        val bonus = when {
                                            result.conceded -> "واگذاری دور"
                                            result.isHakemKoot -> "حاکم‌کوت"
                                            result.isKoot -> "کوت"
                                            else -> "برد دست"
                                        }
                                        Text("$winner · $bonus (+${result.pointsAwarded})", Modifier.weight(1f), style = SegaTypography.Title)
                                    }
                                }
                            }
                        } else {
                            val rowSize = if (compactHeight) 13 else 7
                            val rows = remember(myHand, state.trumpSuit, rowSize) {
                                HokmEngine.sortHand(myHand, state.trumpSuit).chunked(rowSize)
                            }
                            SegaSurfaceCard(
                                modifier = Modifier.fillMaxWidth(),
                                borderColor = if (isMyTurnToPlay) brass else SegaColors.BorderStrong,
                                shape = RoundedCornerShape(18.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                rows.forEach { cards ->
                                    CardFan(cards.asReversed(), cardWidth, minStep = 44.dp, startAtRight = true) { _, card ->
                                        var placement by remember(card.key) { mutableStateOf<LayoutCoordinates?>(null) }
                                        val legal = card in legalCards
                                        HokmVectorPlayingCard(
                                            card = card,
                                            modifier = Modifier.onGloballyPositioned { placement = it },
                                            isHighlightedPlayable = isMyTurnToPlay && legal,
                                            isDimmedIllegal = isMyTurnToPlay && !legal,
                                            width = cardWidth,
                                            height = cardWidth * 1.43f,
                                            onClick = if (isMyTurnToPlay && legal) ({
                                                val (next, _) = HokmEngine.playCard(state, mySeat, card)
                                                if (next != null) {
                                                    placement?.takeIf { it.isAttached }?.let { flight = HandThrow(card, it.cardRect()) }
                                                    controller.updateHokmGameState(next)
                                                }
                                            }) else null
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.chatEnabled) HokmGameChatBar(controller)
            }
            flight?.let { moving ->
                TableCardFlight(moving.source, landing, overlayOrigin,
                    modifier = Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft),
                    onDone = { flight = null }) { width, height ->
                    HokmVectorPlayingCard(moving.card, false, false, width, height)
                }
            }
        }
    }

    if (showChatSheet) {
        HokmTableChatModal(
            controller = controller,
            quickOnly = true, onDismiss = { showChatSheet = false }
        )
    }

    profileSeat?.let { index ->
        val slot = state.players[index]
        val name = slot.displayName ?: "بازیکن"
        UserProfileDialog(UserProfile(id = slot.userId.orEmpty(), username = name, displayName = name,
            photoUrl = slot.photoUrl.orEmpty(), avatarColor = slot.avatarColor), controller,
            onDismiss = { profileSeat = null }, bot = true)
    }

    if (showVoteEndDialog && state.phase != HokmPhase.GAME_OVER) {
        val hasVoted = state.voteEndSeats.contains(mySeat)
        SegaModalDialog(
            title = "رای پایان بازی (پرچم قرمز 🚩)",
            subtitle = "در صورت موافقت ۳ بازیکن از ۴ بازیکن، بازی بدون امتیاز منفی پایان می‌یابد",
            icon = Icons.Default.Flag,
            onDismiss = { showVoteEndDialog = false }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(HokmConstants.VOTES_TO_END_REQUIRED) { idx ->
                    val filled = idx < state.voteEndSeats.size
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (filled) SegaColors.RubyDanger else SegaColors.SurfacePrimary)
                            .border(1.5.dp, SegaColors.RubyDanger, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (filled) Text("🚩", fontSize = 14.sp)
                    }
                }
            }
            Text(
                text = "${state.voteEndSeats.size} از ${HokmConstants.VOTES_TO_END_REQUIRED} رای ثبت شده است",
                style = SegaTypography.Title,
                color = SegaColors.TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaOutlinedButton(
                    text = "بستن",
                    onClick = { showVoteEndDialog = false },
                    modifier = Modifier.weight(1f)
                )
                if (!hasVoted) {
                    SegaButton(
                        text = "🚩 ثبت رای پایان",
                        containerColor = SegaColors.RubyDanger,
                        onClick = {
                            val next = HokmEngine.voteToEnd(state, mySeat)
                            controller.updateHokmGameState(next)
                            showVoteEndDialog = false
                        },
                        modifier = Modifier.weight(1.3f)
                    )
                } else {
                    SegaOutlinedButton(
                        text = "لغو رای من",
                        accentColor = SegaColors.SegaBlueGlow,
                        onClick = {
                            val next = HokmEngine.unvoteToEnd(state, mySeat)
                            controller.updateHokmGameState(next)
                            showVoteEndDialog = false
                        },
                        modifier = Modifier.weight(1.3f)
                    )
                }
            }
        }
    }

    if (showExitConfirmDialog && state.phase != HokmPhase.GAME_OVER) {
        SegaModalDialog(
            title = if (state.spades != null) "خروج از میز اسپیدز" else "خروج از میز حکم",
            subtitle = "آیا مطمئن هستید که می‌خواهید میز بازی را ترک کنید؟",
            icon = Icons.AutoMirrored.Filled.ExitToApp,
            onDismiss = { showExitConfirmDialog = false }
        ) {
            Text(
                text = "با خروج از بازی، یک امتیاز از شما کم می‌شود. اگر بازیکن دیگری سر میز باشد، ربات با برگ‌های شما ادامه می‌دهد و بازیکن جدید می‌تواند جای آن بنشیند.",
                style = SegaTypography.Body,
                color = SegaColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SegaOutlinedButton(
                    text = "ادامه بازی",
                    onClick = { showExitConfirmDialog = false },
                    modifier = Modifier.weight(1f)
                )
                SegaButton(
                    text = "خروج از میز",
                    containerColor = SegaColors.RubyDanger,
                    onClick = {
                        showExitConfirmDialog = false
                        controller.leaveHokmRoom()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }


}

// ─────────────────────────────────────────────────────────────────────────────
// 5. HOKM TABLE SUB-COMPONENTS
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun HokmScoreBoardHud(
    state: HokmGameState,
    myTeam: Int,
    oppTeam: Int
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TeamScore(spadesLabel(state, myTeam, "تیم شما"), state.teamScore.getOrElse(myTeam) { 0 }, state.targetScore,
            state.teamTricksThisHand.getOrElse(myTeam) { 0 }, HokmCasinoColors.MyTeamBlue, Modifier.weight(1f))
        val trump = state.trumpSuit
        Box(Modifier.size(36.dp).semantics {
            contentDescription = trump?.let { "حکم ${it.nameFa}" } ?: "در انتظار تعیین حکم"
        }, contentAlignment = Alignment.Center) {
            if (trump != null) Text(trump.symbol, color = if (trump.isRed) SegaColors.RubyDanger else SegaColors.TextPrimary,
                fontSize = 30.sp, lineHeight = 32.sp)
        }
        TeamScore(spadesLabel(state, oppTeam, "تیم حریف"), state.teamScore.getOrElse(oppTeam) { 0 }, state.targetScore,
            state.teamTricksThisHand.getOrElse(oppTeam) { 0 }, HokmCasinoColors.OpponentRed, Modifier.weight(1f))
    }
}

/**
 * Player seat badge on the Hokm table with:
 * - Slider-Highlight Countdown Border emptying around the frame when `isCurrentTurn == true`.
 * - Yellow state when player closed app / disconnected or is in first 10 auto-played turns (`botRoundsPlayed in 1..9`).
 * - Red Flagged state when `botRoundsPlayed >= 10` (last 10 turns before kick).
 * - Grayscale state when `isCurrentTurn == false` and connected.
 */
@Composable
internal fun HokmTablePlayerBadge(
    slot: HokmPlayerSlot,
    teamColor: Color,
    isHakem: Boolean,
    isCurrentTurn: Boolean,
    turnProgress: Float,
    hasVotedEnd: Boolean,
    hasWhiteFlag: Boolean,
    onProfileClick: () -> Unit,
    bubbleText: String?,
    remainingCards: List<HokmCard>?,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    bid: Int? = null
) {
    val isYellowAway = !slot.isBot &&
        (!slot.isConnected || slot.botRoundsPlayed in 1 until HokmConstants.AUTO_RED_FLAG_TURN_THRESHOLD)
    val isAutoRedFlag = !slot.isBot &&
        slot.botRoundsPlayed >= HokmConstants.AUTO_RED_FLAG_TURN_THRESHOLD

    val accent = when {
        isAutoRedFlag -> HokmCasinoColors.OpponentRed
        isYellowAway -> HokmCasinoColors.AwayYellow
        else -> teamColor
    }
    val seatWidth = if (remainingCards == null) Modifier.widthIn(max = if (compact) 72.dp else 148.dp)
        else Modifier
    Column(modifier.then(seatWidth),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (!bubbleText.isNullOrBlank()) {
            Surface(color = SegaColors.SurfacePrimary, shape = RoundedCornerShape(9.dp),
                border = BorderStroke(1.dp, brass)) {
                Text(bubbleText, Modifier.padding(4.dp), style = SegaTypography.Caption,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val size = when {
            remainingCards != null -> 30.dp
            compact -> 40.dp
            else -> 44.dp
        }
        Box(Modifier.size(size + 30.dp, (size + 6.dp).coerceAtLeast(48.dp))
            .clickable(onClickLabel = "مشاهدهٔ تصویر ${slot.displayName.orEmpty()}", onClick = onProfileClick),
            contentAlignment = Alignment.Center) {
            Box(Modifier.size(size + 6.dp), contentAlignment = Alignment.Center) {
                TablePlayerAvatar(slot, size, accent, isCurrentTurn, isYellowAway || isAutoRedFlag) { turnProgress }
                if (bid != null && bid >= 0) Text("$bid", Modifier.align(Alignment.TopEnd)
                    .background(Color(0xFF422F27), CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color(0xFFFFDA92), style = SegaTypography.Caption)
                if (isHakem) Icon(crownIcon, "حاکم", Modifier.align(Alignment.TopEnd).size(17.dp)
                    .background(Color(0xFF422F27), CircleShape), tint = Color(0xFFFFDA92))
            }
            if (hasWhiteFlag) SeatFlag(false, Modifier.align(Alignment.BottomStart))
            if (hasVotedEnd || isAutoRedFlag) SeatFlag(true, Modifier.align(Alignment.BottomEnd))
        }
        Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onProfileClick).background(SegaColors.SurfacePrimary)
            .border(1.dp, accent, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(slot.displayName ?: "بازیکن", style = SegaTypography.Caption, fontWeight = FontWeight.Bold,
                color = SegaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (isYellowAway || isAutoRedFlag) Text("غایب ${slot.botRoundsPlayed}/20", style = SegaTypography.Micro)
        }
        if (remainingCards != null) {
            if (remainingCards.isEmpty()) {
                Surface(color = SegaColors.SurfacePrimary, shape = RoundedCornerShape(6.dp)) {
                    Text("بدون برگ", Modifier.padding(horizontal = 5.dp), style = SegaTypography.Caption)
                }
            } else {
                CardFan(remainingCards, 46.dp, minStep = 16.dp) { _, card ->
                    HokmVectorPlayingCard(card, false, false, width = 46.dp, height = 66.dp)
                }
            }
        }
    }
}

@Composable
private fun SeatFlag(red: Boolean, modifier: Modifier) {
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            tilt.animateTo(0f, keyframes {
                durationMillis = 500
                0f at 0
                -14f at 120
                10f at 255
                -5f at 380
            })
            kotlinx.coroutines.delay(2500)
        }
    }
    Box(modifier.size(24.dp).background(Color(0xFF302C35), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Flag, if (red) "پرچم قرمز، رأی پایان بازی" else "پرچم سفید، واگذاری دست",
            Modifier.size(20.dp).graphicsLayer {
                transformOrigin = TransformOrigin(.25f, .90f)
                rotationZ = tilt.value
            }, tint = if (red) Color(0xFFFF676D) else Color.White)
    }
}

@Composable
internal fun TablePlayerAvatar(
    slot: HokmPlayerSlot, size: Dp, accent: Color, active: Boolean,
    keepColor: Boolean = false, progress: () -> Float
) {
    HokmTurnAwareAvatar(slot.displayName ?: "بازیکن", slot.avatarColor, slot.photoUrl.orEmpty(),
        size, active || keepColor, accent)
    if (active) {
        Canvas(Modifier.size(size + 6.dp).semantics { contentDescription = "نوبت بازی" }) {
            val left = progress().coerceIn(0f, 1f)
            drawCircle(Color(0xFF443A30), style = Stroke(3.dp.toPx()))
            drawArc(if (left > .2f) Color(0xFFFFCF82) else Color(0xFFEF8978),
                -90f, left * 360f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun HokmTurnAwareAvatar(
    displayName: String,
    avatarColorHex: String,
    photoUrl: String,
    size: Dp,
    isCurrentTurn: Boolean,
    teamColor: Color
) {
    val photoBitmap = rememberResolvedPhotoBitmap(photoUrl)
    val grayFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }
    val ringCol = if (isCurrentTurn) teamColor else HokmCasinoColors.InactiveGray

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(SegaColors.SurfacePrimary)
            .border(1.6.dp, ringCol, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (photoBitmap != null) {
            Image(
                bitmap = photoBitmap,
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                colorFilter = if (isCurrentTurn) null else grayFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = (displayName.trim().take(1).ifEmpty { "S" }).uppercase(),
                color = SegaColors.TextPrimary,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

@Composable
private fun ShahsaraTrumpSelectorCard(
    onSelectSuit: (CardSuit) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(20.dp, RoundedCornerShape(20.dp)),
        color = SegaColors.SurfaceElevated,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.8.dp, SegaColors.SegaBlueLight)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(crownIcon, null, tint = brass, modifier = Modifier.size(20.dp))
                Text(
                    text = "حاکم گرامی، خال حکم را برگزینید",
                    style = SegaTypography.Title,
                    color = SegaColors.TextPrimary,
                    fontSize = 13.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CardSuit.entries.forEach { suit ->
                    BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        val width = maxWidth.coerceAtMost(54.dp)
                        HokmVectorPlayingCard(HokmCard(suit, CardRank.ACE), false, false,
                            width = width, height = width * 1.43f, onClick = { onSelectSuit(suit) })
                    }
                }
            }
        }
    }
}

@Composable
private fun HokmCenterTrickCards(
    plays: List<TrickPlay>,
    mySeat: Int,
    flyingCard: HokmCard?,
    onLandingMeasured: (Rect) -> Unit
) {
    CenterTrickCards(plays, mySeat, flyingCard?.key, onLandingMeasured,
        seatOf = { it.seatIndex }, keyOf = { it.card.key }) { play, width ->
        HokmVectorPlayingCard(play.card, false, false, width, width * 1.43f)
    }
}

@Composable
internal fun TableCardFlight(source: Rect, destination: Rect?, origin: Offset, modifier: Modifier,
                             onDone: () -> Unit, content: @Composable (Dp, Dp) -> Unit) {
    val progress = remember(source) { Animatable(0f) }
    val finish by rememberUpdatedState(onDone)
    LaunchedEffect(source, destination != null) {
        if (destination == null) kotlinx.coroutines.delay(1800)
        else progress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        finish()
    }
    val rect = lerp(source, destination ?: source, progress.value)
    val density = LocalDensity.current
    Box(modifier.absoluteOffset { IntOffset((rect.left-origin.x).roundToInt(), (rect.top-origin.y).roundToInt()) }) {
        content(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
    }
}

@Composable
internal fun <T> CenterTrickCards(plays: List<T>, mySeat: Int, flyingKey: String?,
                                  onLandingMeasured: (Rect) -> Unit,
                                  modifier: Modifier = Modifier.size(190.dp), maxCardWidth: Dp = 58.dp,
                                  heightFraction: Float = .34f,
                                  seatOf: (T) -> Int, keyOf: (T) -> String, face: @Composable (T, Dp) -> Unit) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val cardWidth = minOf(maxCardWidth, maxWidth * .32f, maxHeight * heightFraction)
        plays.forEach { play ->
            val cardKey = keyOf(play)
            val relPos = (seatOf(play) - mySeat + 4) % 4
            val align = when (relPos) {
                0 -> Alignment.BottomCenter
                1 -> Alignment.CenterEnd
                2 -> Alignment.TopCenter
                else -> Alignment.CenterStart
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                contentAlignment = align
            ) {
                val throwProgress = remember(cardKey) { Animatable(0f) }
                LaunchedEffect(cardKey) {
                    throwProgress.animateTo(1f, tween(durationMillis = 380, easing = FastOutSlowInEasing))
                }
                val startX = when (relPos) { 1 -> -140f; 3 -> 140f; else -> 0f }
                val startY = when (relPos) { 0 -> 260f; 2 -> -160f; else -> 0f }
                val spin = when (relPos) { 0 -> -14f; 1 -> 18f; 2 -> 10f; else -> -18f }
                Box(
                    modifier = Modifier.onGloballyPositioned {
                        if (cardKey == flyingKey) onLandingMeasured(it.cardRect())
                    }.graphicsLayer {
                        val t = if (relPos == 0) 1f else throwProgress.value
                        translationX = startX * (1f - t) * density
                        translationY = startY * (1f - t) * density
                        rotationZ = spin * (1f - t)
                        val sc = 1.3f - 0.3f * t
                        scaleX = sc
                        scaleY = sc
                        alpha = if (cardKey == flyingKey) 0f else (t * 3f).coerceAtMost(1f)
                    }
                ) {
                    face(play, cardWidth)
                }
            }
        }
    }
}

@Composable
internal fun <T : Any> CardFan(
    cards: List<T>,
    cardWidth: Dp,
    minStep: Dp,
    startAtRight: Boolean = false,
    cardContent: @Composable (Int, T) -> Unit
) {
    // The rank and suit are printed at the upper left on every face.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val step = if (cards.size < 2) cardWidth else
                ((maxWidth - cardWidth) / (cards.size - 1)).coerceIn(minStep, cardWidth)
            Row(
                Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = startAtRight).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(step - cardWidth)
            ) {
                cards.forEachIndexed { index, card ->
                    key(card) { cardContent(index, card) }
                }
            }
        }
    }
}

@Composable
fun HokmVectorPlayingCard(
    card: HokmCard,
    isHighlightedPlayable: Boolean,
    isDimmedIllegal: Boolean,
    width: Dp = 50.dp,
    height: Dp = 72.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val shade by animateFloatAsState(
        targetValue = if (isDimmedIllegal) 0.42f else 0f,
        label = "cardAlpha"
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(
            modifier = modifier
                .width(width)
                .height(height)
                .shadow(
                    elevation = if (isHighlightedPlayable) 2.dp else 1.dp,
                    shape = RoundedCornerShape(8.dp)
                )
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (onClick != null) Modifier.clickable(onClick = onClick)
                    else Modifier
                ),
            color = HokmCasinoColors.CardIvory,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(
                width = if (isHighlightedPlayable) 2.2.dp else 1.dp,
                color = if (isHighlightedPlayable) brass else Color(0xFFCABDA4)
            )
        ) {
            HokmCardFace(card, Modifier.fillMaxSize())
            if (shade > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shade)))
        }
    }
}

@Composable
internal fun HokmTableChatModal(
    controller: SegaAppController,
    quickOnly: Boolean = false,
    nard: Boolean = false,
    onDismiss: () -> Unit
) {
    var chatInput by remember { mutableStateOf("") }
    val history = if (nard) controller.roomChat else controller.hokmTableChat
    fun send(text: String) {
        if (nard) controller.sendRoomChat(text) else controller.sendHokmTableChat(text)
    }
    val phase = controller.currentHokmGame?.phase
    val shelemPhase = controller.shelemState?.optString("phase")
    val messages = remember(phase, shelemPhase) {
        buildList {
            if (phase == HokmPhase.PLAYING || phase == HokmPhase.TRICK_COMPLETE || shelemPhase in listOf("play","trick"))
                add("🏳️ یار، موافقی با پرچم سفید این دست رو واگذار کنیم؟")
            if ((phase != null && phase != HokmPhase.GAME_OVER) || shelemPhase != null)
                add("🚩 اگه موافق پایان بازی هستید، پرچم قرمز بزنید.")
            addAll(HokmConstants.DEFAULT_QUICK_MESSAGES)
        }
    }

    SegaModalDialog(
        title = if (quickOnly) "پیام‌های سریع" else if (nard) "گفتگوی سر میز تخته‌نرد" else "گفتگوی سر میز ${controller.currentHokmRoom?.gameName ?: "حکم"}",
        subtitle = null,
        icon = talkIcon,
        onDismiss = onDismiss
    ) {
        if (!quickOnly && history.isNotEmpty()) {
            LazyColumn(
                reverseLayout = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 110.dp)
                    .clip(SegaDimens.ShapeMd)
                    .background(SegaColors.BackgroundDeep)
                    .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(history.asReversed()) { msg ->
                    PlayerMessage(msg, controller.currentUser?.id)

                }
            }
        }

        Text(
            text = "پیام‌های سریع سر میز:",
            style = SegaTypography.Caption,
            color = SegaColors.SegaBlueGlow
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(135.dp)
                .clip(SegaDimens.ShapeMd)
                .background(SegaColors.BackgroundDeep)
                .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            items(messages) { phrase ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SegaDimens.ShapeSm)
                        .clickable {
                            send(phrase)
                            onDismiss()
                        },
                    color = SegaColors.SurfacePrimary,
                    shape = SegaDimens.ShapeSm,
                    border = BorderStroke(1.dp, SegaColors.BorderSubtle)
                ) {
                    Text(
                        text = phrase,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = SegaColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(HokmConstants.TABLE_EMOJIS) { emoji ->
                Surface(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable {
                            send(emoji)
                            onDismiss()
                        },
                    color = SegaColors.SurfacePrimary,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, SegaColors.BorderSubtle)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(text = emoji, fontSize = 18.sp)
                    }
                }
            }
        }

        if (!quickOnly) Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SegaTextField(
                value = chatInput,
                onValueChange = { chatInput = it },
                placeholder = "پیام دلخواه سر میز...",
                modifier = Modifier.weight(1f)
            )
            SegaIconButton(
                icon = Icons.AutoMirrored.Filled.Send,
                contentDescription = "ارسال پیام",
                onClick = {
                    if (chatInput.isNotBlank()) {
                        send(chatInput)
                        chatInput = ""
                        onDismiss()
                    }
                },
                containerColor = SegaColors.SegaBlue,
                contentColor = Color.White,
                borderColor = SegaColors.SegaBlueLight,
                size = 46.dp
            )
        }
    }
}

@Composable
internal fun HokmGameChatBar(controller: SegaAppController) {
    TableChatBar(controller.currentHokmRoom?.id, controller.hokmTableChat, controller::sendHokmTableChat)
}

@Composable
internal fun TableChatBar(roomId: String?, messages: List<ChatMessage>, sendMessage: (String) -> Unit) {
    var draft by remember(roomId) { mutableStateOf("") }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun send() {
        if (draft.isBlank()) return
        sendMessage(draft)
        draft = ""
        keyboard?.hide()
    }
    Surface(color = SegaColors.SurfacePrimary, shape = SegaDimens.ShapeMd,
        border = BorderStroke(1.dp, SegaColors.BorderSubtle)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
            val history = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(messages.lastOrNull()) {
                if (messages.isNotEmpty()) history.scrollToItem(0)
            }
            val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            LazyColumn(Modifier.fillMaxWidth().height(if (typing) 48.dp else 22.dp), state = history, reverseLayout = true) {
                items(messages.asReversed()) { message ->
                    Text("${message.senderName} · ${message.text}", style = SegaTypography.Caption,
                        modifier = Modifier.fillMaxWidth(), color = SegaColors.TextPrimary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.text.BasicTextField(draft, { draft = it.take(240) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "پیام سر میز" },
                    textStyle = SegaTypography.Body.copy(color = SegaColors.TextPrimary), singleLine = true,
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(SegaColors.SegaBlueGlow),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Send),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSend = { send() }),
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) Text("پیام سر میز…", style = SegaTypography.Caption)
                            field()
                        }
                    })
                SegaIconButton(Icons.AutoMirrored.Filled.Send, ::send, size = 40.dp,
                    enabled = draft.isNotBlank(), contentDescription = "ارسال پیام")
            }
        }
    }
}

private fun spadesLabel(state: HokmGameState, team: Int, fallback: String): String {
    val round = state.spades ?: return fallback
    val contract = listOf(team, team + 2).sumOf { round.bids[it].coerceAtLeast(0) }
    val name = fallback.removePrefix("تیم ")
    return "$name ${state.teamTricksThisHand[team]}/$contract · +${round.bags[team]}"
}

@Composable
private fun SpadesBidPicker(onBid: (Int) -> Unit) {
    Column(Modifier.widthIn(max = 350.dp).clip(RoundedCornerShape(14.dp))
        .background(SegaColors.SurfacePrimary).verticalScroll(rememberScrollState()).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("چند دست می‌برید؟  ·  صفر یعنی نیل", style = SegaTypography.Caption)
        (0..13).chunked(7).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { value ->
                    Box(Modifier.weight(1f).padding(vertical = 2.dp).height(40.dp)
                        .clip(RoundedCornerShape(8.dp)).background(SegaColors.SurfaceElevated)
                        .clickable { onBid(value) }, contentAlignment = Alignment.Center) {
                        Text("$value", style = SegaTypography.BodyBold, color = SegaColors.TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
internal fun TableInviteDialog(controller: SegaAppController, room: HokmRoomInfo, onDismiss: () -> Unit) {
    SegaModalDialog(
        title = "دعوت از لیست دوستان",
        subtitle = "دوستان خود را به این میز ${room.gameName} دعوت کنید",
        icon = Icons.Default.GroupAdd,
        onDismiss = { onDismiss() }
    ) {
        if (controller.friendsList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "لیست دوستان شما هنوز خالی است. می‌توانید از چت عمومی روی نام بازیکنان بزنید و آن‌ها را به لیست دوستان اضافه کنید.",
                    style = SegaTypography.Caption,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(controller.friendsList) { friend ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SegaDimens.ShapeMd)
                            .background(SegaColors.SurfacePrimary)
                            .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapeMd)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SegaAvatar(
                                displayName = friend.displayName,
                                avatarColorHex = friend.avatarColor,
                                photoUrl = friend.photoUrl,
                                size = 36.dp,
                                isOnline = friend.online
                            )
                            Column {
                                Text(friend.displayName, style = SegaTypography.BodyBold)
                                Text(
                                    text = if (friend.online) "آنلاین" else "آفلاین",
                                    color = if (friend.online) SegaColors.EmeraldSuccess else SegaColors.TextMuted,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                        SegaButton(
                            text = "دعوت به میز",
                            icon = Icons.AutoMirrored.Filled.Send,
                            onClick = {
                                if (room.nard) controller.inviteFriendToRoom(friend.id) else controller.inviteFriendToHokmRoom(friend.id)
                                onDismiss()
                            },
                            containerColor = SegaColors.SegaBlue,
                            height = 36.dp,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}
