package com.shahsara.segaclub

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*

// Use the card-table presentation while keeping the two-seat room protocol.
internal fun GameRoom.tableInfo() = HokmRoomInfo(
    id = id, name = name.removePrefix(NARD_ROOM_PREFIX), hostId = hostId, nard = true, targetScore = nardTarget,
    status = if (status == "playing") status else "waiting", isPrivate = isPrivate,
    chatEnabled = chatEnabled, voiceEnabled = voiceEnabled,
    seats = listOf(seat1, seat2).mapIndexed { index, seat ->
        HokmPlayerSlot(index, userId = seat?.id, displayName = seat?.displayName,
            photoUrl = seat?.photoUrl, avatarColor = seat?.avatarColor ?: "#2563EB",
            isReady = seat?.ready == true, isConnected = true)
    }
)

@Composable
internal fun BackgammonScreen(controller: SegaAppController) {
    val room = controller.currentRoom?.takeIf { it.isNard }
    val playing = controller.currentScreen == AppScreen.BACKGAMMON_GAME
    var panel by rememberSaveable(room?.id,playing) { mutableStateOf("") }
    val context = LocalContext.current
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed && controller.currentRoom?.id==room?.id && room!=null) controller.toggleVoiceChat(true)
        else if (!allowed) controller.showToast("برای گفت‌وگوی صوتی، اجازهٔ میکروفون لازم است.")
    }
    fun back() {
        when {
            panel.isNotEmpty() -> panel=""
            room!=null -> panel="leave"
            playing -> controller.currentScreen=AppScreen.BACKGAMMON
            else -> controller.currentScreen=AppScreen.CONSOLE_HUB
        }
    }
    fun openLocal(mode: String) { panel = mode }
    fun toggleMic() {
        if (controller.isVoiceActive) controller.toggleVoiceChat(false)
        else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            controller.toggleVoiceChat(true)
        else mic.launch(Manifest.permission.RECORD_AUDIO)
    }
    BackHandler { back() }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        when {
            playing -> {
                val mine = if (controller.myController == 1) room?.seat1 else room?.seat2
                val votes = listOf(room?.seat1, room?.seat2).count { it?.endVote == true }
                val actions: @Composable () -> Unit = {
                    if (room != null) {
                        TableAction(Icons.Rounded.OutlinedFlag, "واگذاری بازی", { panel = "white" }, glyph = "🏳️")
                        TableAction(Icons.Rounded.Flag, "رأی پایان بازی", { panel = "red" },
                            selected = mine?.endVote == true, badge = "$votes/۲", glyph = "🚩")
                    }
                    if (room?.chatEnabled != false) TableAction(Icons.Rounded.Forum, "گفتگوی میز", { panel = "chat" })
                    if (room != null && room.voiceEnabled) TableAction(
                        if (controller.isVoiceActive) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        "صحبت صوتی", ::toggleMic, controller.isVoiceActive)
                    TableAction(Icons.Rounded.MoreVert, "منوی بازی", { panel = "menu" })
                    TableAction(Icons.AutoMirrored.Filled.ExitToApp, "خروج از بازی", ::back)
                }
                BoxWithConstraints(Modifier.fillMaxSize().background(SegaColors.CanvasGradient).nardRoomLight()) {
                    val wide = maxWidth > maxHeight
                    Column(Modifier.fillMaxSize().padding(if (wide) 2.dp else 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!wide) TableToolbar("تخته‌نرد") { actions() }
                        Box(Modifier.weight(1f)) {
                            key(room?.id, controller.nardMode) {
                                BackgammonTable(controller, room, wide, actions) { panel = "chat" }
                            }
                        }
                        if (!wide && room?.chatEnabled == true)
                            TableChatBar(room.id, controller.roomChat, controller::sendRoomChat)
                    }
                }
            }
            room != null -> HokmWaitingRoomScreen(controller, room, ::toggleMic, ::back)
            else -> HokmLobbyScreen(controller, nard = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SegaOutlinedButton("بازی با رایانه", { openLocal("bot") }, Modifier.weight(1f))
                    SegaOutlinedButton("دو نفر روی یک گوشی", { openLocal("pair") }, Modifier.weight(1f))
                    TableAction(Icons.Rounded.People, "دوستان", {
                        controller.fetchFriends()
                        controller.showFriendsModal = true
                    })
                    TableAction(Icons.Rounded.Forum, "گفتگوی باشگاه", { panel = "chat" })
                }
            }
        }
        when (panel) {
            "bot", "pair" -> SegaModalDialog("مسابقهٔ تخته‌نرد", onDismiss = { panel = "" }) {
                var target by rememberSaveable { mutableIntStateOf(controller.nardTarget) }
                NardTargetPicker(target) { target = it }
                SegaButton("شروع یا ادامهٔ مسابقه", {
                    controller.nardMode = panel
                    controller.localNardTarget = target
                    controller.nardTarget = target
                    panel = ""
                    controller.currentScreen = AppScreen.BACKGAMMON_GAME
                })
            }
            "leave" -> SegaModalDialog("از میز خارج می‌شوید؟",onDismiss={panel=""}) {
                if (playing) Text("با ترک مسابقه یک امتیاز از شما کم می‌شود و حریف برنده خواهد شد.")
                SegaButton("ترک میز",{panel="";controller.leaveRoom()})
                SegaOutlinedButton("ماندن در اتاق",{panel=""})
            }
            "menu" -> SegaModalDialog("منوی تخته‌نرد",onDismiss={panel=""}) {
                SegaButton("ادامهٔ بازی",{panel=""})
                if (room?.voiceEnabled == true) {
                    SegaOutlinedButton(if (controller.isVoiceActive) "خاموش کردن میکروفون" else "روشن کردن میکروفون",
                        { toggleMic(); panel = "" })
                }
                SegaOutlinedButton(if (controller.nardSound) "قطع صدای بازی" else "وصل صدای بازی", {
                    controller.nardSound = !controller.nardSound
                })
                SegaOutlinedButton("دوستان", {
                    controller.fetchFriends()
                    controller.showFriendsModal = true
                    panel = ""
                })
                if(room?.chatEnabled == true) SegaOutlinedButton("چت میز",{panel="chat"})
                SegaOutlinedButton(if(room==null) "بازگشت به لابی" else "ترک میز",{
                    if(room==null){panel="";controller.currentScreen=AppScreen.BACKGAMMON} else panel="leave"
                })
            }
            "white" -> SegaModalDialog("واگذاری بازی", onDismiss = { panel = "" }) {
                Text("با تأیید شما حریف برنده می‌شود.")
                SegaButton("واگذاری به حریف", { controller.nardTable("white"); panel = "" })
                SegaOutlinedButton("ادامهٔ بازی", { panel = "" })
            }
            "red" -> SegaModalDialog("رأی پایان بازی", onDismiss = { panel = "" }) {
                val voted = (if (controller.myController == 1) room?.seat1 else room?.seat2)?.endVote == true
                Text("با رأی هر دو بازیکن، بازی بدون تعیین برنده تمام می‌شود.")
                SegaButton(if (voted) "پس گرفتن رأی" else "رأی به پایان بازی",
                    { controller.nardTable("red", !voted); panel = "" })
            }
            "chat" -> if (room != null) HokmTableChatModal(controller, nard = true) { panel = "" } else {
                var input by rememberSaveable { mutableStateOf("") }
                SegaModalDialog("گفتگوی باشگاه",onDismiss={panel=""}) {
                    ClubChatPanel(controller,Modifier.heightIn(min=180.dp,max=380.dp),input,{input=it}) { id ->
                        panel=""
                        if(controller.activeRooms.any { it.id==id }) controller.joinRoom(id) else controller.joinHokmRoom(id)
                    }
                }
            }
        }
    }
}


@Composable
internal fun NardTargetPicker(target: Int, select: (Int) -> Unit) {
    Text("امتیاز لازم برای برد مسابقه", style = SegaTypography.BodyBold)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HokmConstants.VALID_HAND_COUNTS.forEach { count ->
            Box(Modifier.weight(1f).height(46.dp).arcadeTab(count == target) { select(count) },
                contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text(shelemNumber(count), style = SegaTypography.Title,
                    color = if (count == target) androidx.compose.ui.graphics.Color.White else SegaColors.TextPrimary)
            }
        }
    }
    Text(if (target == 1) "بازی تک‌دستی بدون دوبل" else
        "دوبل قبل از تاس · اولین دست در یک امتیازیِ برد بدون دوبل است.",
        style = SegaTypography.Caption)
}
