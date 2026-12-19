package com.shahsara.segaclub

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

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
    fun openLocal(mode: String) {
        controller.nardMode=mode
        controller.currentScreen=AppScreen.BACKGAMMON_GAME
    }
    BackHandler { back() }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(Modifier.fillMaxSize().background(SegaColors.CanvasGradient)
            .then(if(playing || room != null) Modifier.nardRoomLight() else Modifier).padding(SegaDimens.md),
            verticalArrangement=Arrangement.spacedBy(SegaDimens.sm)) {
            if (room != null || playing) TableToolbar(if (playing) "تخته‌نرد" else room?.name.orEmpty()) {
                TableAction(Icons.Rounded.People,"دوستان",{
                    controller.fetchFriends()
                    controller.showFriendsModal=true
                })
                if (room!=null && room.seat2==null) TableAction(Icons.Rounded.PersonAdd,"دعوت از دوستان",{panel="invite";controller.fetchFriends()})
                TableAction(Icons.Rounded.Forum,if(room==null) "گفتگوی باشگاه" else "گفتگوی میز",{panel="chat"})
                if (room!=null) TableAction(
                    if (controller.isVoiceActive) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                    "صحبت صوتی",
                    {
                        if (controller.isVoiceActive) controller.toggleVoiceChat(false)
                        else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)
                            controller.toggleVoiceChat(true)
                        else mic.launch(Manifest.permission.RECORD_AUDIO)
                    }, controller.isVoiceActive)
                if (playing) TableAction(Icons.Rounded.MoreVert,"منوی بازی",{panel="menu"})
                TableAction(Icons.AutoMirrored.Filled.ExitToApp,"بازگشت",{back()})
            }
            when {
                playing -> {
                    if(room != null) NardSeats(room,controller)
                    Box(Modifier.weight(1f)) {
                        key(room?.id,controller.nardMode) { BackgammonTable(controller,room) }
                    }
                    if(room != null) TableChatBar(room.id,controller.roomChat,controller::sendRoomChat)
                }
                room!=null -> {
                    Spacer(Modifier.weight(1f))
                    SegaSurfaceCard(Modifier.fillMaxWidth()) {
                        Text(room.name.removePrefix(NARD_ROOM_PREFIX),style=SegaTypography.Title)
                        NardSeats(room,controller)
                        Spacer(Modifier.height(8.dp))
                        if (room.seat2==null) SegaButton("دعوت هم‌بازی",{panel="invite";controller.fetchFriends()},Modifier.fillMaxWidth(),
                            icon=Icons.Rounded.PersonAdd,containerColor=SegaColors.GenesisGold,shape=SegaDimens.ShapePill)
                        else if (room.hostId==controller.currentUser?.id) SegaButton("شروع بازی",controller::startMultiplayerGame,Modifier.fillMaxWidth(),
                            icon=Icons.Rounded.PlayArrow,containerColor=SegaColors.GenesisGold,shape=SegaDimens.ShapePill)
                        else Text("در انتظار شروع بازی توسط میزبان")
                        if(room.seat2 == null) SegaOutlinedButton("دعوت در چت باشگاه",controller::shareRoomToPublicChat,Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.weight(1f))
                    TableChatBar(room.id,controller.roomChat,controller::sendRoomChat)
                }
                else -> {
                    val rooms = controller.activeRooms.filter { it.isNard }
                    LobbyMarquee(true,rooms.size,controller.onlineUsers.size,cardTitle="تخته‌نرد",
                        back=::back,create={panel="create"})
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        SegaOutlinedButton("دوستان",{
                            controller.fetchFriends()
                            controller.showFriendsModal=true
                        },Modifier.weight(1f))
                        SegaOutlinedButton("گفتگوی باشگاه",{panel="chat"},Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        SegaOutlinedButton("بازی با رایانه",{openLocal("bot")},Modifier.weight(1f))
                        SegaOutlinedButton("دو نفر روی یک گوشی",{openLocal("pair")},Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("میزهای باشگاه",style=SegaTypography.Title)
                    if (rooms.isEmpty()) Text("هنوز میزی ساخته نشده است.",style=SegaTypography.Caption)
                    LazyColumn(Modifier.fillMaxWidth().weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        items(rooms,key={it.id}) { r ->
                            SegaSurfaceCard(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(r.name.removePrefix(NARD_ROOM_PREFIX),style=SegaTypography.BodyBold)
                                        Text(if (r.status=="playing") "در حال بازی" else if (r.seat2==null) "یک صندلی خالی" else "میز کامل",style=SegaTypography.Caption)
                                    }
                                    SegaOutlinedButton(if(r.isPrivate) "ورود با رمز" else "پیوستن",{
                                        if(r.isPrivate) panel="join/"+r.id else controller.joinRoom(r.id)
                                    },enabled=r.seat2==null)
                                }
                            }
                        }
                    }
                }
            }
        }
        when (panel) {
            "create" -> SegaModalDialog("ساخت میز تخته‌نرد",onDismiss={panel=""}) {
                var name by rememberSaveable { mutableStateOf(controller.currentUser?.displayName.orEmpty()) }
                var password by rememberSaveable { mutableStateOf("") }
                OutlinedTextField(name,{name=it.take(30)},label={Text("نام میز")},singleLine=true)
                OutlinedTextField(password,{password=it.take(24)},label={Text("رمز میز (اختیاری)")},singleLine=true)
                SegaButton("ساخت میز",{
                    controller.createNardRoom(name.trim(),password.trim())
                    panel=""
                },enabled=controller.roomConnectionReady && name.isNotBlank())
            }
            "leave" -> SegaModalDialog("از میز خارج می‌شوید؟",onDismiss={panel=""}) {
                SegaButton("ترک میز",{panel="";controller.leaveRoom()})
                SegaOutlinedButton("ماندن در اتاق",{panel=""})
            }
            "menu" -> SegaModalDialog("منوی تخته‌نرد",onDismiss={panel=""}) {
                SegaButton("ادامهٔ بازی",{panel=""})
                if(room!=null) SegaOutlinedButton("چت میز",{panel="chat"})
                SegaOutlinedButton(if(room==null) "بازگشت به لابی" else "ترک میز",{
                    if(room==null){panel="";controller.currentScreen=AppScreen.BACKGAMMON} else panel="leave"
                })
            }
            "invite" -> SegaModalDialog("دعوت هم‌بازی",onDismiss={panel=""}) {
                val people=(controller.friendsList + controller.onlineUsers).distinctBy { it.id }.filter { it.id!=controller.currentUser?.id }
                if(people.isEmpty()) Text("دوست یا بازیکن آنلاینی برای دعوت پیدا نشد.")
                LazyColumn(Modifier.heightIn(max=300.dp)) { items(people,key={it.id}) { person ->
                    SegaOutlinedButton("دعوت ${person.displayName}",{controller.inviteFriendToRoom(person.id);panel=""},Modifier.fillMaxWidth())
                } }
            }
            "chat" -> if(room != null) NardChat(controller) { panel="" } else {
                var input by rememberSaveable { mutableStateOf("") }
                SegaModalDialog("گفتگوی باشگاه",onDismiss={panel=""}) {
                    ClubChatPanel(controller,Modifier.heightIn(min=180.dp,max=380.dp),input,{input=it}) { id ->
                        panel=""
                        if(controller.activeRooms.any { it.id==id }) controller.joinRoom(id) else controller.joinHokmRoom(id)
                    }
                }
            }
        }
        if(panel.startsWith("join/")) SegaModalDialog("ورود به میز خصوصی",onDismiss={panel=""}) {
            var password by rememberSaveable(panel) { mutableStateOf("") }
            OutlinedTextField(password,{password=it},label={Text("رمز میز")},singleLine=true)
            SegaButton("پیوستن",{controller.joinRoom(panel.substringAfter('/'),password.trim());panel=""},enabled=password.isNotBlank())
        }
    }
}

@Composable
private fun NardSeats(room: GameRoom,controller: SegaAppController) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(room.seat1,room.seat2).forEachIndexed { index, seat ->
            Row(Modifier.weight(1f).clickable(enabled=seat!=null) { seat?.let { controller.openUserProfile(it.id) } },
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                if(seat!=null) SegaAvatar(seat.displayName,seat.avatarColor,photoUrl=seat.photoUrl,size=34.dp)
                Column {
                    Text(if(index==0) "بازیکن سفید" else "بازیکن مشکی",style=SegaTypography.Caption)
                    Text(seat?.displayName ?: "صندلی خالی",style=SegaTypography.BodyBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun NardChat(controller: SegaAppController, close: ()->Unit) {
    SegaModalDialog("گفتگوی میز",icon=Icons.Rounded.Forum,onDismiss=close) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=180.dp),reverseLayout=true) {
            items(controller.roomChat.asReversed()) { PlayerMessage(it,controller.currentUser?.id) }
        }
        Text("پیام سریع",style=SegaTypography.BodyBold)
        listOf("سلام، بازی خوبی باشه!", "نوبت شماست", "خوب بازی کردی!").forEach { phrase ->
            SegaOutlinedButton(phrase,{controller.sendRoomChat(phrase);close()},Modifier.fillMaxWidth())
        }
    }
}
