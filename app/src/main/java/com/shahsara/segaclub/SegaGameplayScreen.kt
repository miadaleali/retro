package com.shahsara.segaclub

import android.annotation.SuppressLint
import android.net.Uri
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.view.SurfaceView
import android.view.SurfaceHolder
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

// Bit flags matching the bundled Sega console:
// 0:UP, 1:DOWN, 2:LEFT, 3:RIGHT, 4:A, 5:B, 6:C, 7:START, 8:X, 9:Y, 10:Z, 11:MODE
@OptIn(ExperimentalComposeUiApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SegaGameplayScreen(
    controller: SegaAppController
) {
    val room = controller.currentRoom ?: return
    val console = room.game.console
    val isHost = controller.myController == 1
    var localMask by remember { mutableIntStateOf(0) }
    var showChatOverlay by remember { mutableStateOf(false) }
    var showSaveLoadOverlay by remember { mutableStateOf(false) }
    var saveSlotsRefresh by remember { mutableIntStateOf(0) }
    var chatInput by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewReadyToMount by remember { mutableStateOf(false) }
    val rootView = LocalView.current
    val context = rootView.context.applicationContext
    val controlPrefs = remember { context.getSharedPreferences("console_controls", 0) }
    var volume by remember { mutableIntStateOf(controlPrefs.getInt("volume", 80).coerceIn(0, 100)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(controlPrefs.getBoolean("fullscreen", true)) }
    var diagnostics by remember { mutableStateOf("") }
    var nativeStatus by remember(room.id) { mutableStateOf("در حال آماده‌سازی ${console.titleFa}…") }
    val native = remember(room.id,isHost,room.solo) {
        if (SegaCore.available) NativeSegaSession(context,room.game,isHost,room.solo,
            { controller.sendLockstepPacket(room.id,it) }, { nativeStatus=it }, { nativeStatus = ""; diagnostics = it }) else null
    }
    val slotGame = if (native!=null) room.game.id+".native1" else room.game.id
    DisposableEffect(native) {
        native?.open()
        native?.setGameVolume(volume)
        onDispose { native?.close() }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(150)
        webViewReadyToMount = true
    }

    val saveSlots = remember(slotGame, saveSlotsRefresh, showSaveLoadOverlay) {
        controller.getSaveSlotsForGame(slotGame)
    }

    val live = remember(room.id, isHost) { AtomicBoolean(true) }
    fun saveSlot(slot: Int) {
        if (native!=null) native.save { state ->
            controller.saveGameStateSlot(slotGame,slot,state); saveSlotsRefresh++
        } else webViewRef?.evaluateJavascript("window.requestManualSave?.($slot)", null)
    }

    val peerId = if (isHost) room.seat2?.id else room.seat1?.id
    DisposableEffect(webViewRef, room.id, isHost, native, peerId) {
        controller.nativeRoute = if (native != null && peerId != null && !room.solo)
            SegaAppController.NativeRoute(room.id, peerId, native::receive) else null
        val view = webViewRef
        fun js(script: String) { view?.evaluateJavascript(script, null) }
        controller.onLockstepPacket = { packet ->
            if (native!=null) native.receive(packet)
            else js("window.receiveLockstep?.(JSON.parse(${JSONObject.quote(packet.toString())}))")
        }
        val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused) {
                localMask = 0
                native?.setMask(0)
                js("window.setLocalMask?.(0)")
            }
        }
        rootView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            if (rootView.viewTreeObserver.isAlive) rootView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            controller.nativeRoute = null
            controller.onLockstepPacket = null
        }
    }

    fun publishMask(newMask: Int) {
        if (newMask == localMask) return
        localMask = newMask
        native?.setMask(newMask)
        webViewRef?.evaluateJavascript("window.setLocalMask?.($newMask)", null)
    }

    fun updateButtonBit(bit: Int, pressed: Boolean) {
        val flag = 1 shl bit
        publishMask(if (pressed) localMask or flag else localMask and flag.inv())
    }

    fun changeVolume(percent: Int) {
        volume = percent.coerceIn(0, 100)
        controlPrefs.edit().putInt("volume", volume).apply()
        native?.setGameVolume(volume)
        webViewRef?.evaluateJavascript("window.setGameVolume?.($volume)", null)
    }

    BackHandler(expanded) {
        when {
            showChatOverlay -> showChatOverlay = false
            showSaveLoadOverlay -> showSaveLoadOverlay = false
            else -> expanded = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(SegaColors.CanvasGradient)
        .displayCutoutPadding().systemBarsPadding()) {
        val deck = consoleLayout(maxWidth.value, maxHeight.value, console)
        ConsoleShell(deck)
        val screen = Modifier.align(Alignment.Center).fillMaxSize()
            .absolutePadding(left = deck.left.dp, right = deck.right.dp)
        val viewport = Modifier.fillMaxSize(if (fullscreen) 1f else .86f)
        // Keep the emulator mounted while toggling the display or opening the HUD.
        Box(screen, contentAlignment = Alignment.Center) {
            Box(viewport, contentAlignment = Alignment.Center) {
                if (native != null) {
                    AndroidView(modifier = Modifier.aspectRatio(4f / 3f), factory={ ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(h: SurfaceHolder) = native.setSurface(h.surface)
                                override fun surfaceChanged(h: SurfaceHolder, format:Int, w:Int, hgt:Int) {}
                                override fun surfaceDestroyed(h: SurfaceHolder) = native.setSurface(null)
                            })
                        }
                    })
                    if (nativeStatus.isNotEmpty()) Text(nativeStatus,
                        Modifier.background(Color.Black.copy(alpha=.78f), SegaDimens.ShapeMd).padding(10.dp),
                        color=Color.White,fontSize=12.sp)
                } else if (console != RetroConsole.SEGA) {
                    Text("برای این کنسول نسخهٔ بومی ARM64 را نصب کنید.", color = SegaColors.TextPrimary)
                } else if (webViewReadyToMount) {
                    AndroidView(
                        modifier = Modifier.aspectRatio(4f / 3f),
                        factory = { ctx ->
                            live.set(true)
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(android.graphics.Color.BLACK)
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                webChromeClient = object : WebChromeClient() {
                                    override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                                        return true
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest) = true
                                    override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest): android.webkit.WebResourceResponse? {
                                        val uri = request.url
                                        if (uri.scheme != "https" || uri.port !in listOf(-1,443) ||
                                            (uri.host != "shahsara.com" && !(uri.host == "cdn.emulatorjs.org" &&
                                                uri.path.orEmpty().startsWith("/4.2.3/data/")))) {
                                            return android.webkit.WebResourceResponse("text/plain","UTF-8",403,"Forbidden",emptyMap(),null)
                                        }
                                        val path = "/sega-api/roms/${room.game.id}.md"
                                        if (request.url.host != "shahsara.com" || request.url.path != path) return null
                                        return try {
                                            val file = CartridgeStore.obtain(ctx.filesDir, room.game)
                                            android.webkit.WebResourceResponse("application/octet-stream", null, file.inputStream())
                                        } catch (_: Exception) {
                                            android.webkit.WebResourceResponse("text/plain", "UTF-8", 503, "Unavailable", emptyMap(), null)
                                        }
                                    }
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        if (live.get()) view.evaluateJavascript("window.setLocalMask?.($localMask);window.setGameVolume?.($volume)", null)
                                    }
                                }

                                addJavascriptInterface(object {
                                    @JavascriptInterface
                                    fun onLockstepPacket(raw: String) {
                                        if (!live.get() || raw.length > 4 * 1024 * 1024) return
                                        val packet = runCatching { JSONObject(raw) }.getOrNull() ?: return
                                        controller.sendLockstepPacket(room.id, packet)
                                    }

                                    @JavascriptInterface
                                    fun onManualSaveState(slot: Int, data: String) {
                                        if (!live.get() || slot !in 1..3 || data.length !in 1..(6*1024*1024)) return
                                        post {
                                            if (live.get()) {
                                                controller.saveGameStateSlot(room.game.id, slot, data)
                                                saveSlotsRefresh++
                                            }
                                        }
                                    }
                                }, "AndroidBridge")

                                val role = if (isHost) "host" else "guest"
                                val base = "https://shahsara.com/sega-api/public/console.html?rom=${Uri.encode(room.game.id)}&role=$role&solo=${if (room.solo) 1 else 0}"
                                val asset = "sega/lockstep.html"
                                val page = ctx.assets.open(asset).bufferedReader().use { it.readText() }
                                loadDataWithBaseURL(base, page, "text/html", "UTF-8", null)
                                webViewRef = this
                            }
                        },
                        onRelease = { view ->
                            live.set(false)
                            view.removeJavascriptInterface("AndroidBridge")
                            view.stopLoading()
                            view.destroy()
                        }
                    )
                }

            }
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.align(AbsoluteAlignment.BottomLeft)
                .padding(start = 7.dp, bottom = deck.bottom.dp).width(deck.pad.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                GameVolume(volume, ::changeVolume)
                SegaPadButton(if (console == RetroConsole.SEGA) "MODE" else "SELECT",
                    11, 76.dp, 32.dp, Color(0xFF484A50), Color.White, ::updateButtonBit)
                SegaDirectionPad(localMask and SegaDirectionBits, deck.pad.dp) { directions ->
                    publishMask((localMask and SegaDirectionBits.inv()) or directions)
                }
            }

            Column(Modifier.align(AbsoluteAlignment.BottomRight)
                .padding(end = deck.inset.dp, bottom = deck.bottom.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SegaPadButton("START", 7, 86.dp, 34.dp, Color(0xFFA73536),
                    Color(0xFFFFDFD2), ::updateButtonBit)
                if (console == RetroConsole.SEGA) {
                    // Rotate the complete touch grid so hit testing matches the caps.
                    Box(Modifier.size(deck.gridWidth.dp, deck.gridHeight.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.rotate(KeyTilt), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("XYZ" to 8, "ABC" to 4).forEach { (labels, firstBit) ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    labels.forEachIndexed { index, label ->
                                        SegaPadButton(label.toString(), firstBit + index, deck.key.dp, deck.key.dp,
                                            if (firstBit == 8) Color(0xFF585569) else Color(0xFF343446),
                                            if (firstBit == 8) Color(0xFFAEF5EE) else Color(0xFFFFC58C),
                                            ::updateButtonBit, isCircle = true)
                                    }
                                }
                            }
                        }
                    }
                } else NintendoFaceButtons(console, ::updateButtonBit)
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (!expanded) {
                Box(Modifier.align(Alignment.TopCenter).size(68.dp, 40.dp)
                    .clickable { expanded = true }, contentAlignment = Alignment.TopCenter) {
                    val tab = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
                    Box(Modifier.size(54.dp, 20.dp).background(SegaColors.SurfaceElevated, tab)
                        .border(1.dp, SegaColors.BorderStrong, tab), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.ExpandMore, "نمایش نوار بازی", tint = SegaColors.GenesisGold)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().background(SegaColors.SurfaceGlass, SegaDimens.ShapeMd)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    SegaIconButton(Icons.AutoMirrored.Filled.ExitToApp, { controller.exitConsoleGame() },
                        contentDescription = if ((room.solo && !room.localSolo) || room.consoleRound != null) "بازگشت به اتاق" else "خروج",
                        containerColor = SegaColors.RubyDanger, contentColor = Color.White)
                    Column(Modifier.weight(1f)) {
                        Text(room.game.titleFa + if (room.solo) " • تک‌نفره" else " • دسته ${controller.myController}",
                            color = SegaColors.TextPrimary, fontWeight = FontWeight.Bold,
                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(diagnostics.ifEmpty {
                            listOfNotNull(room.seat1?.displayName, room.seat2?.displayName).joinToString(" × ")
                        }, color = SegaColors.TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SegaIconButton(if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, {
                        fullscreen = !fullscreen
                        controlPrefs.edit().putBoolean("fullscreen", fullscreen).apply()
                        expanded = false
                        showChatOverlay = false
                        showSaveLoadOverlay = false
                    }, contentDescription = if (fullscreen) "خروج از تمام‌صفحه" else "تمام‌صفحه")
                    SegaIconButton(Icons.Default.Save, { saveSlot(1) }, contentDescription = "ذخیرهٔ سریع",
                        containerColor = SegaColors.EmeraldDark, contentColor = Color.White)
                    SegaIconButton(Icons.Default.FolderOpen, {
                        showSaveLoadOverlay = !showSaveLoadOverlay
                        showChatOverlay = false
                    }, contentDescription = "ذخیره و بارگذاری")
                    if (room.voiceEnabled) {
                        val active = controller.isVoiceActive && !controller.isMicMuted
                        SegaIconButton(if (active) Icons.Default.Mic else Icons.Default.MicOff, {
                            if (!controller.isVoiceActive) controller.toggleVoiceChat(true)
                            else controller.toggleMicMute()
                        }, contentDescription = "میکروفون",
                            containerColor = if (active) SegaColors.EmeraldDark else SegaColors.SurfaceElevated,
                            contentColor = if (active) Color.White else SegaColors.TextPrimary)
                    }
                    if (room.chatEnabled) SegaIconButton(Icons.Default.Forum, {
                        showChatOverlay = !showChatOverlay
                        showSaveLoadOverlay = false
                    }, contentDescription = "گفت‌وگو")
                    SegaIconButton(Icons.Default.ExpandLess, {
                        expanded = false
                        showChatOverlay = false
                        showSaveLoadOverlay = false
                    }, contentDescription = "پنهان کردن نوار بازی")
                }
            }

            // ─── 5. SAVE & LOAD SLOTS FLOATING DRAWER ───────────────────────
            AnimatedVisibility(
                visible = showSaveLoadOverlay,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 50.dp, end = 12.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SegaSurfaceCard(
                        modifier = Modifier
                            .width(340.dp)
                            .shadow(20.dp, SegaDimens.ShapeLg),
                        containerColor = SegaColors.SurfaceGlass,
                        borderColor = SegaColors.BorderStrong,
                        borderWidth = 1.5.dp,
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = null,
                                    tint = SegaColors.SegaBlueGlow,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "ذخیره و بارگذاری همزمان (${room.game.titleFa})",
                                    style = SegaTypography.BodyBold,
                                    color = SegaColors.SegaBlueGlow,
                                    fontSize = 12.sp
                                )
                            }
                            SegaIconButton(
                                icon = Icons.Default.Close,
                                onClick = { showSaveLoadOverlay = false },
                                size = 28.dp,
                                containerColor = SegaColors.SurfacePrimary
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            saveSlots.forEach { slotInfo ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(SegaDimens.ShapeMd)
                                        .background(SegaColors.SurfacePrimary)
                                        .border(
                                            1.dp,
                                            if (slotInfo.hasData) SegaColors.EmeraldSuccess.copy(alpha = 0.4f)
                                            else SegaColors.BorderSubtle,
                                            SegaDimens.ShapeMd
                                        )
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "اسلات شماره ${slotInfo.slot}",
                                            style = SegaTypography.BodyBold,
                                            fontSize = 12.sp
                                        )
                                        Text(
                                            text = if (slotInfo.hasData) "ذخیره: ${slotInfo.savedAt}" else "خالی (ذخیره نشده)",
                                            color = if (slotInfo.hasData) SegaColors.EmeraldSuccess else SegaColors.TextMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SegaButton(
                                            text = "ذخیره",
                                            onClick = {
                                                saveSlot(slotInfo.slot)
                                            },
                                            containerColor = SegaColors.EmeraldDark,
                                            height = 32.dp,
                                            fontSize = 11.sp
                                        )
                                        SegaButton(
                                            text = "بارگذاری",
                                            enabled = slotInfo.hasData,
                                            onClick = {
                                                val stateB64 = controller.getSavedGameStateSlot(slotGame, slotInfo.slot)
                                                if (!stateB64.isNullOrBlank()) {
                                                    if (native!=null) native.load(stateB64) else webViewRef?.evaluateJavascript(
                                                        "window.loadSaveSlot?.(${JSONObject.quote(stateB64)})", null)
                                                    showSaveLoadOverlay = false
                                                } else {
                                                    controller.showToast("این اسلات هنوز خالی است!")
                                                }
                                            },
                                            containerColor = SegaColors.SegaBlue,
                                            height = 32.dp,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ─── 6. IN-GAME FLOATING CHAT DRAWER ────────────────────────────
            val imeOpen = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            fun submitChat() {
                if (chatInput.isBlank()) return
                controller.sendRoomChat(chatInput)
                chatInput = ""
            }
            AnimatedVisibility(
                visible = showChatOverlay && room.chatEnabled,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .imePadding().padding(top = if (imeOpen) 0.dp else 50.dp, end = 12.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SegaSurfaceCard(
                        modifier = Modifier
                            .width(290.dp)
                            .height(235.dp)
                            .shadow(20.dp, SegaDimens.ShapeLg),
                        containerColor = SegaColors.SurfaceGlass,
                        borderColor = SegaColors.BorderStrong,
                        borderWidth = 1.5.dp,
                        shape = SegaDimens.ShapeLg,
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        if (!imeOpen) Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Forum,
                                    contentDescription = null,
                                    tint = SegaColors.SegaBlueGlow,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "چت حین بازی",
                                    style = SegaTypography.BodyBold,
                                    color = SegaColors.SegaBlueGlow,
                                    fontSize = 12.sp
                                )
                            }
                            SegaIconButton(
                                icon = Icons.Default.Close,
                                onClick = { showChatOverlay = false },
                                size = 26.dp,
                                containerColor = SegaColors.SurfacePrimary
                            )
                        }

                        LazyColumn(
                            reverseLayout = true,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(controller.roomChat.asReversed()) { msg ->
                                PlayerMessage(msg, controller.currentUser?.id, showSeat = true)
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SegaTextField(
                                value = chatInput,
                                onValueChange = { chatInput = it },
                                placeholder = "پیام...",
                                onSend = ::submitChat,
                                modifier = Modifier.weight(1f)
                            )
                            SegaIconButton(
                                icon = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "ارسال پیام",
                                onClick = ::submitChat,
                                enabled = chatInput.isNotBlank(),
                                containerColor = SegaColors.SegaBlue,
                                contentColor = Color.White,
                                size = 42.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

// Paint the casing behind the controls once per layout or theme change.
@Composable
private fun ConsoleShell(deck: ConsoleLayout) {
    val left = SegaColors.SegaCyan
    val right = SegaColors.SegaBlueLight
    val dark = SegaColors.isDark
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val x1 = deck.left.dp.toPx() / 2
        val x2 = size.width - deck.right.dp.toPx() / 2
        val socket = if (dark) Color(0xFF0C0D17) else Color(0xFFABBFBD)
        val light = Color.White.copy(alpha = if (dark) .11f else .75f)
        fun glow(x: Float, color: Color) = Brush.radialGradient(
            listOf(color.copy(alpha = .17f), Color.Transparent),
            center = Offset(x, size.height * .76f), radius = size.height * .65f)
        val glowL = glow(x1, left)
        val glowR = glow(x2, right)
        val vents = listOf(x1, x2).flatMap { x ->
            (-3..3).map { index ->
                val origin = Offset(x + index * 8.dp.toPx(), 22.dp.toPx())
                origin to origin + Offset(-5.dp.toPx(), 12.dp.toPx())
            }
        }
        onDrawBehind {
            drawRect(glowL)
            drawRect(glowR)
            if (size.height > 290.dp.toPx()) for ((a,b) in vents) {
                val lip = Offset(0f, 1.dp.toPx())
                drawLine(light, a + lip, b + lip, 3.dp.toPx(), StrokeCap.Round)
                drawLine(socket, a, b, 3.dp.toPx(), StrokeCap.Round)
            }
        }
    })
}

@Composable
private fun GameVolume(volume: Int, change: (Int) -> Unit) {
    var previous by rememberSaveable { mutableIntStateOf(80) }
    Row(Modifier.fillMaxWidth().background(SegaColors.SurfacePrimary, SegaDimens.ShapePill)
        .border(1.dp, SegaColors.BorderSubtle, SegaDimens.ShapePill).padding(2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        SegaIconButton(Icons.Default.Remove, { change(volume - 10) }, size = 34.dp,
            contentDescription = "کاهش صدای بازی", enabled = volume > 0)
        Column(Modifier.weight(1f).clickable {
            if (volume == 0) change(previous) else { previous = volume; change(0) }
        }, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (volume == 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                "قطع یا وصل صدای بازی", Modifier.size(16.dp), tint = SegaColors.GenesisGold)
            Text("$volume%", fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1,
                color = SegaColors.TextPrimary, fontWeight = FontWeight.Bold)
        }
        SegaIconButton(Icons.Default.Add, { change(volume + 10) }, size = 34.dp,
            contentDescription = "افزایش صدای بازی", enabled = volume < 100)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SegaPadButton(
    label: String,
    bit: Int,
    width: Dp,
    height: Dp,
    baseColor: Color,
    accentColor: Color,
    onStateChange: (Int, Boolean) -> Unit,
    isCircle: Boolean = false
) {
    var pressed by remember { mutableStateOf(false) }
    val update by rememberUpdatedState(onStateChange)
    val view = LocalView.current
    val shape = if (isCircle) CircleShape else RoundedCornerShape(percent = 50)
    val capScale by animateFloatAsState(
        targetValue = if (pressed) .93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh), label = "buttonCap"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(width, height)
            .semantics { contentDescription = label }
            .pointerInput(bit) {
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val down = event.changes.any { it.pressed }
                            if (pressed != down) {
                                pressed = down
                                if (down) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                update(bit, down)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                } finally {
                    if (pressed) {
                        pressed = false
                        update(bit, false)
                    }
                }
            }
    ) {
        // Keep the touch surface stationary while the cap moves inside its socket.
        Box(Modifier.fillMaxSize().background(Color(0xFF14151A), shape)
            .border(1.dp, Brush.verticalGradient(listOf(Color(0xFF27282D),Color(0xFF73767B))), shape))
        Box(
            Modifier.fillMaxSize().padding(3.dp).scale(capScale)
                .offset(y = if (pressed) 1.dp else (-1).dp)
                .background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(baseColor, Color.White, .28f), baseColor, androidx.compose.ui.graphics.lerp(baseColor, Color.Black, .34f))),shape)
                .border(1.dp, Brush.verticalGradient(listOf(Color(0xFF87898D),Color(0xFF313235))),shape),
            contentAlignment = Alignment.Center
        ) {
            Text(label, color = if (pressed) Color.White else accentColor,
                fontWeight = FontWeight.Bold, fontSize = if (isCircle) 20.sp else 11.sp)
        }
    }
}

@Composable
private fun NintendoFaceButtons(console: RetroConsole, update: (Int, Boolean) -> Unit) {
    val ink = Color.White
    val red = Color(0xFFA72B43)
    if (console == RetroConsole.NES) {
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            SegaPadButton("B",5,54.dp,54.dp,red,ink,update,true)
            SegaPadButton("A",4,54.dp,54.dp,red,ink,update,true)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SegaPadButton("L",6,54.dp,28.dp,Color.DarkGray,ink,update)
            SegaPadButton("R",10,54.dp,28.dp,Color.DarkGray,ink,update)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SegaPadButton("X",8,39.dp,39.dp,Color(0xFF365BB4),ink,update,true)
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                SegaPadButton("Y",9,39.dp,39.dp,Color(0xFF25845D),ink,update,true)
                SegaPadButton("A",4,39.dp,39.dp,red,ink,update,true)
            }
            SegaPadButton("B",5,39.dp,39.dp,Color(0xFFAF841D),ink,update,true)
        }
    }
}
