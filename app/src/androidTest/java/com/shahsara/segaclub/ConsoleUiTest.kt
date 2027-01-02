package com.shahsara.segaclub

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue

class ConsoleUiTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun controller(): SegaAppController {
        val window = ui.activity.window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val user = UserProfile("local", username = "host", displayName = "میزبان")
        val game = SegaGame("sonic2", "Test", "بازی آزمایشی", "", "", "", "#435899", "")
        return SegaAppController(ui.activity).apply {
            currentUser = user
            currentRoom = localSoloRoom(user, game).copy(chatEnabled = true, voiceEnabled = true, supportsSolo = true)
        }
    }

    private fun snapshot(name: String) {
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("screens") != "yes") return
        ui.waitForIdle()
        Thread.sleep(if (name == "full") 5200 else 850)
        val img = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(ui.activity.cacheDir, "$name.png").outputStream().use {
            img.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        img.recycle()
    }

    @Test fun googleAlternativeRequiresAnExplicitTap() {
        val c = ui.runOnUiThread { controller() }
        val offer = androidx.compose.runtime.mutableStateOf(false)
        var requests = 0
        ui.setContent {
            AuthScreen(c, onGoogleSignInClick = { offer.value = true },
                offerGoogleAlternative = offer.value, onAlternativeGoogleClick = { requests++ })
        }
        val alternative = ui.onNodeWithText("روش دوم ورود با گوگل")
        alternative.assertDoesNotExist()
        ui.onNodeWithText("انتخاب حساب گوگل (ورود و ثبت‌نام آنی)").performScrollTo().performClick()
        alternative.performScrollTo().assertIsDisplayed()
        ui.runOnIdle { assertTrue(requests == 0) }
        alternative.performClick()
        ui.runOnIdle { assertTrue(requests == 1) }
    }

    @Test fun composerStaysAboveKeyboard() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent { Box(Modifier.fillMaxSize().safeDrawingPadding()) { RoomLobbyScreen(c) } }
        snapshot("waiting")
        val field = ui.onNode(hasSetTextAction())
        field.performClick().assertIsFocused()
        val root = ui.activity.window.decorView
        ui.waitUntil(30000) { ui.runOnUiThread { root.hasWindowFocus() } }
        ui.runOnIdle {
            WindowCompat.getInsetsController(ui.activity.window, root).show(WindowInsetsCompat.Type.ime())
        }
        ui.waitUntil(15000) {
            ui.runOnUiThread {
                ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            }
        }
        field.performTextInput("سلام همبازی")
        ui.waitUntil(5000) {
            ui.onAllNodesWithText("شروع بازی تک‌نفره").fetchSemanticsNodes().isEmpty()
        }
        snapshot("typing")
        field.assertIsDisplayed().assertTextContains("سلام همبازی")
        val ime = ViewCompat.getRootWindowInsets(root)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
        assertTrue(ime > 0 && field.fetchSemanticsNode().boundsInWindow.bottom <= root.height - ime + 1)
        ui.onNodeWithText("ارسال").assertIsDisplayed()
    }

    @Test fun spadesOpensTheSharedLobbyWithItsOwnTables() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent {
            if (c.currentScreen == AppScreen.HOKM_LOBBY) HokmLobbyScreen(c)
            else ArcadeLibrary(c)
        }
        ui.onNodeWithText("اسپیدز").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین اسپیدز").assertIsDisplayed()
        ui.onNodeWithText("میزهای آنلاین حکم").assertDoesNotExist()
    }

    @Test fun menchSurvivesRollsAndAnOrdinaryMoveWithNullCapture() {
        val c = ui.runOnUiThread {
            controller().apply {
                currentHokmRoom = HokmRoomInfo("HK1", "منچ", "local", mench = true,
                    seats = List(4) { HokmPlayerSlot(it, userId = "p$it", displayName = "P$it") })
            }
        }
        fun update(version: Int, die: Int, step: Int) {
            val packet = org.json.JSONObject("""
                {"roomId":"HK1","remaining":10000,"state":{
                  "version":$version,"winner":-1,"turn":0,"die":$die,"moves":[],
                  "pieces":[[$step,-1,-1,-1],[-1,-1,-1,-1],[-1,-1,-1,-1],[-1,-1,-1,-1]],
                  "last":{"seat":0,"die":6,"piece":0,"hit":null}}}
            """)
            ui.runOnIdle { c.receiveMenchState(packet) }
        }
        ui.setContent { MenchScreen(c) }
        update(1, 2, -1)
        ui.onNodeWithContentDescription("تاس 2").assertIsDisplayed()
        update(3, 6, -1)
        ui.onNodeWithContentDescription("تاس 6").assertIsDisplayed()
        update(4, 0, 0)
        ui.onNodeWithContentDescription("ریختن تاس").assertIsDisplayed()
        ui.onNodeWithContentDescription("نوبت بازی", useUnmergedTree = true).assertIsDisplayed()
        listOf("شما", "P1", "P2", "P3").forEach {
            ui.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test fun pasurRoomSupportsPresetsAndCustomPersianDigits() {
        val c = ui.runOnUiThread { controller().apply { pasurLobby = true } }
        ui.setContent { CreateHokmRoomDialog(c, onDismiss = {}) }
        ui.onNodeWithText("۳۱").performClick()
        ui.onNode(hasSetTextAction() and hasText("31")).performTextReplacement("۸۸")
        ui.onNode(hasSetTextAction() and hasText("88")).assertExists()
        ui.onNodeWithText("۱۰۰").performClick()
        ui.onNode(hasSetTextAction() and hasText("100")).assertExists()
    }

    @Test fun doozLobbyOpensBothBoards() {
        var sent: org.json.JSONObject? = null
        val c = ui.runOnUiThread { controller() }
        ui.setContent {
            when {
                c.currentScreen == AppScreen.HOKM_GAME -> DoozScreen(c) { sent = it; true }
                c.doozLobby -> SocialTableLobby(c)
                else -> ArcadeLibrary(c)
            }
        }
        ui.onNodeWithText("دوز").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین دوز").assertIsDisplayed()
        for (mode in listOf("classic","nine")) {
            val count = if (mode == "classic") 9 else 24
            ui.runOnIdle {
                c.currentHokmRoom = HokmRoomInfo("HKT", "دوز", "local", dooz = mode,
                    seats = listOf(HokmPlayerSlot(0, userId = "local"), HokmPlayerSlot(1)))
                val board = List(count) { -1 }
                c.receiveDoozState(org.json.JSONObject("""
                    {"roomId":"HKT","remaining":15000,"duration":15000,"state":{
                    "match":"$mode","mode":"$mode","version":0,"turn":0,"winner":-1,
                    "stock":[9,9],"line":[],"capture":false,"board":$board,"actions":[[-1,0]]}}
                """))
            }
            ui.onNodeWithContentDescription("خانه $count، خالی").assertIsDisplayed()
            ui.onNodeWithContentDescription("خانه 1، خالی").assertIsEnabled().assertHasClickAction()
            ui.onNodeWithTag("dooz-board").performTouchInput {
                click(center * (if (mode == "classic") .12f else .19f))
            }
            ui.runOnIdle {
                val msg = requireNotNull(sent) { "No move in $mode, remaining=${c.doozDeadline - android.os.SystemClock.elapsedRealtime()}" }
                assertTrue(msg.getString("type") == "dooz_action" && msg.getString("match") == mode &&
                    msg.getInt("from") == -1 && msg.getInt("to") == 0 && msg.getInt("version") == 0)
                sent = null
                val updated = org.json.JSONObject(c.doozState.toString()).put("turn",1)
                    .put("version",1).put("actions",org.json.JSONArray())
                updated.getJSONArray("board").put(0,0)
                c.receiveDoozState(org.json.JSONObject().put("roomId","HKT").put("remaining",15000).put("state",updated))
            }
            ui.onNodeWithContentDescription(if (mode == "classic") "خانه 1، ضربدر" else "خانه 1، سبز").assertIsDisplayed()
            ui.onNodeWithContentDescription("گفتگوی میز").assertIsDisplayed()
        }
    }

    @Test fun shelemResultReturnsToOwnSeatAndRequiresReadiness() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent {
            if (c.currentScreen == AppScreen.HOKM_WAITING_ROOM) HokmWaitingRoomScreen(c)
            MatchResultDialog(c)
        }
        ui.runOnIdle {
            val room = org.json.JSONObject("""
                {"id":"SH","name":"شلم","hostId":"friend","shelemRules":{},"status":"playing",
                 "seats":[{"seatIndex":0,"userId":"friend"},{"seatIndex":2,"userId":"local"}]}
            """)
            c.currentHokmRoom = HokmRoomInfo("SH","شلم","friend")
            c.currentScreen = AppScreen.HOKM_GAME
            c.handleWsMessage(org.json.JSONObject("""
                {"type":"shelem_state","mySeat":2,"state":{"id":"g","round":2,"phase":"result",
                 "turn":0,"table":[],"score":[400,50],"result":{"points":[165,0],"over":true}}}
            """).put("room",room))
            assertTrue(c.currentScreen != AppScreen.HOKM_LOBBY)
            c.handleWsMessage(org.json.JSONObject().put("type","hokm_room_updated")
                .put("room",room.put("status","waiting")))
            assertTrue(c.currentScreen == AppScreen.HOKM_WAITING_ROOM && c.myHokmSeat == 2)
            assertTrue(c.currentHokmRoom?.seats?.get(2)?.userId == "local")
        }
        ui.onNodeWithText("پیروز شدید!").assertIsDisplayed()
        ui.onNodeWithText("باشه").performClick()
        ui.onNodeWithText("آماده‌ام").assertIsDisplayed()
    }

    @Test fun chessOpensAndSendsPawnMove() {
        val c = ui.runOnUiThread { controller() }
        var sent: org.json.JSONObject? = null
        ui.setContent {
            when {
                c.currentScreen == AppScreen.HOKM_GAME -> DoozScreen(c) { sent = it; true }
                c.chessLobby -> SocialTableLobby(c)
                else -> ArcadeLibrary(c)
            }
        }
        ui.onNodeWithText("شطرنج").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین شطرنج").assertIsDisplayed()
        ui.runOnIdle {
            c.currentHokmRoom = HokmRoomInfo("CH","شطرنج","local",dooz="chess",
                seats=listOf(HokmPlayerSlot(0,userId="local"),HokmPlayerSlot(1)))
            val board = MutableList(64) { -1 }
            board[52] = 0
            board[60] = 10
            board[4] = 11
            c.handleWsMessage(org.json.JSONObject("""
                {"type":"chess_state","roomId":"CH","remaining":30000,"duration":30000,
                 "state":{"match":"game","mode":"chess","version":0,"white":0,"turn":0,
                 "winner":-1,"capture":false,"board":$board,"actions":[[52,36],[52,44]]}}
            """))
        }
        ui.onNodeWithContentDescription("e2، سرباز سفید").performTouchInput { click() }
        ui.onNodeWithContentDescription("e4، خالی").performTouchInput { click() }
        ui.runOnIdle {
            val packet = requireNotNull(sent)
            assertTrue(packet.getString("type") == "chess_action" &&
                packet.getInt("from")==52 && packet.getInt("to")==36)
        }
    }

    @Test fun checkersMoveIncomingMessageAndResult() {
        val c = ui.runOnUiThread { controller() }
        var sent: org.json.JSONObject? = null
        ui.setContent {
            when {
                c.currentScreen == AppScreen.HOKM_GAME -> DoozScreen(c) { sent = it; true }
                c.checkersLobby -> SocialTableLobby(c)
                else -> ArcadeLibrary(c)
            }
            MatchResultDialog(c)
        }
        ui.onNodeWithText("چکرز").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین چکرز").assertIsDisplayed()
        ui.runOnIdle {
            c.currentHokmRoom = HokmRoomInfo("CHK", "چکرز", "local", dooz = "checkers",
                seats = listOf(HokmPlayerSlot(0, userId = "local"), HokmPlayerSlot(1, userId = "peer")))
            val board = MutableList(64) { -1 }
            board[40] = 0
            board[33] = 1
            c.receiveDoozState(org.json.JSONObject("""
                {"roomId":"CHK","remaining":15000,"state":{"mode":"checkers","match":"demo","version":0,
                "turn":0,"winner":-1,"board":$board,"actions":[[40,26]],"capture":true}}
            """))
        }
        ui.onNodeWithContentDescription("خانه 41، خودی").performTouchInput { click() }
        ui.onNodeWithContentDescription("خانه 27، خالی").performTouchInput { click() }
        ui.runOnIdle {
            val msg = requireNotNull(sent)
            assertTrue(msg.getString("type") == "checkers_action" && msg.getInt("from")==40 && msg.getInt("to")==26)
            c.hokmTableChat.add(ChatMessage("1","peer","کیان",text="آفرین",controller=1))
            c.showHokmSeatBubble(1,"آفرین")
        }
        ui.onNodeWithText("کیان  •  آفرین").assertIsDisplayed().assertHasClickAction()
        ui.runOnIdle {
            val end = org.json.JSONObject(c.doozState.toString()).put("winner",0).put("version",1)
                .put("turn",1).put("actions",org.json.JSONArray())
            end.getJSONArray("board").put(40,-1).put(33,-1).put(26,0)
            c.receiveDoozState(org.json.JSONObject().put("roomId","CHK").put("state",end))
        }
        ui.onNodeWithText("پیروز شدید!").assertIsDisplayed()
        ui.onNodeWithText("باشه").performClick()
        ui.onNodeWithText("پیروز شدید!").assertDoesNotExist()
    }

    @Test fun lossAndDrawUseDistinctDismissibleResults() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent { MatchResultDialog(c) }
        ui.runOnIdle { c.matchResult = MatchResult("دومینو", false, "حریف ۱۰۰") }
        ui.onNodeWithText("این بار باختید").assertIsDisplayed()
        ui.onNodeWithText("باشه").performClick()
        ui.runOnIdle { c.matchResult = MatchResult("دوز", null, "سه‌درسه") }
        ui.onNodeWithText("بازی مساوی شد").assertIsDisplayed()
        ui.onNodeWithText("باشه").performClick()
        ui.runOnIdle { assertTrue(c.matchResult == null) }
    }

    @Test fun dominoOpeningMove() {
        val c = ui.runOnUiThread { controller() }
        var sent: org.json.JSONObject? = null
        ui.setContent {
            when {
                c.currentScreen == AppScreen.HOKM_GAME -> DominoScreen(c) { sent = it; true }
                c.dominoLobby -> SocialTableLobby(c)
                else -> ArcadeLibrary(c)
            }
        }
        ui.onNodeWithText("دومینو").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین دومینو").assertIsDisplayed()
        ui.runOnIdle {
            c.currentHokmRoom = HokmRoomInfo("HKT", "دومینو", "local", domino = true, targetScore = 100,
                seats = listOf(HokmPlayerSlot(0, userId = "local"), HokmPlayerSlot(1)))
            c.receiveDominoState(org.json.JSONObject("""
                {"roomId":"HKT","remaining":15000,"duration":15000,"state":{
                "match":"demo","version":1,"winner":-1,"turn":0,"round":1,"score":[0,0],
                "opponentCount":7,"bankCount":14,"hand":[66,15],"chain":[],"moves":[[66,"right"]]}}
            """))
        }
        ui.onNodeWithContentDescription("مهره 6 و 6").performClick()
        ui.onNodeWithText("شروع زنجیره").performClick()
        ui.runOnIdle {
            val msg = requireNotNull(sent)
            assertTrue(msg.getString("type") == "domino_action" && msg.getInt("tile") == 66 &&
                msg.getString("side") == "right")
        }
    }

    @Test fun pasurOpensTwoSeatLobbyAndShowsOnlyMyCards() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent {
            when {
                c.currentScreen == AppScreen.HOKM_GAME -> PasurScreen(c)
                c.pasurLobby -> SocialTableLobby(c)
                else -> ArcadeLibrary(c)
            }
        }
        ui.onNodeWithText("یازده").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین یازده").assertIsDisplayed()
        ui.runOnIdle {
            c.currentHokmRoom = HokmRoomInfo("HK1", "یازده", "local", pasur = true,
                seats = listOf(HokmPlayerSlot(0, userId = "local"), HokmPlayerSlot(1, userId = "p", displayName = "حریف")))
            c.receivePasurState(org.json.JSONObject("""
                {"roomId":"HK1","remaining":15000,"duration":15000,"state":{
                "version":1,"turn":0,"round":1,"deal":1,"opponentCount":4,"score":[0,0],
                "sur":[0,0],"clubs":[0,0],"hand":["Ac","Ks","4h","Jd"],"winner":-1,
                "table":["10d","2s","8c","5h"],"choices":{"Ac":[["10d"]]}}}
            """))
        }
        ui.onNodeWithContentDescription("آس گشنیز", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("گفتگوی میز").assertIsDisplayed()
        ui.onNodeWithContentDescription("صحبت صوتی").assertIsDisplayed()
        ui.onNodeWithText("حریف", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun menchOpensItsOwnLobbyWithFriendsAndChat() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent {
            if (c.currentScreen == AppScreen.HOKM_LOBBY && c.menchLobby) SocialTableLobby(c)
            else ArcadeLibrary(c)
        }
        ui.onNodeWithText("منچ").performScrollTo().performClick()
        ui.onNodeWithText("میزهای آنلاین منچ").assertIsDisplayed()
        ui.onNodeWithText("دوستان").assertIsDisplayed()
        ui.onNodeWithText("گفتگوی باشگاه").assertIsDisplayed()
        ui.onNodeWithText("میزهای آنلاین حکم").assertDoesNotExist()
    }

    @Test fun clubMenu() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent { Box(Modifier.fillMaxSize().safeDrawingPadding()) { ConsoleHubScreen(c) } }
        ui.onNodeWithText("باشگاه شاه‌سرا").assertIsDisplayed()
        snapshot("night")
        ui.runOnIdle { SegaColors.isDark = false }
        snapshot("day")
        ui.runOnIdle { SegaColors.isDark = true }
    }

    @Test fun clubDockKeepsHomeCenteredAndSwitchesPages() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent { Box(Modifier.fillMaxSize().safeDrawingPadding()) { ConsoleHubScreen(c) } }
        val labels = listOf("بازی‌ها", "دوستان", "خانه", "تنظیمات", "چت")
        fun tab(label: String) = ui.onNode(hasText(label) and hasClickAction())
        val centers = labels.map { tab(it).fetchSemanticsNode().boundsInRoot.center.x }
        assertTrue(centers.zipWithNext().all { (right, left) -> right > left })
        tab("خانه").assertIsSelected()
        tab("تنظیمات").performClick().assertIsSelected()
        ui.onNodeWithText("تنظیمات باشگاه").assertIsDisplayed()
        ui.onNodeWithText("ویرایش پروفایل").assertIsDisplayed()
        tab("چت").performClick().assertIsSelected()
        tab("بازی‌ها").performClick().assertIsSelected()
        ui.onNodeWithText("اسپیدز").performScrollTo().assertIsDisplayed()
        tab("خانه").performClick().assertIsSelected()
        ui.onNodeWithText("باشگاه شاه‌سرا").assertIsDisplayed()
    }

    @Test fun nardUsesSharedWaitingSeatsAndChat() {
        val c = ui.runOnUiThread {
            controller().apply {
                currentScreen = AppScreen.BACKGAMMON
                currentRoom = currentRoom!!.copy(name = NARD_ROOM_PREFIX + "تست", localSolo = false,
                    solo = false, status = "waiting")
            }
        }
        ui.setContent { BackgammonScreen(c) }
        ui.onNodeWithText("در انتظار حریف").assertIsDisplayed()
        ui.onNodeWithContentDescription("دعوت از دوستان").assertIsDisplayed()
        ui.onNodeWithContentDescription("صحبت صوتی").assertIsDisplayed()
        ui.onNodeWithContentDescription("گفتگوی میز").performClick()
        ui.onNodeWithText("گفتگوی سر میز تخته‌نرد").assertIsDisplayed()
    }

    @Test fun nardShowsOpponentAboveMyProfileAndVoiceControl() {
        val c = ui.runOnUiThread {
            controller().apply {
                currentScreen = AppScreen.BACKGAMMON_GAME
                nardMode = "net"
                currentRoom = currentRoom!!.copy(name = NARD_ROOM_PREFIX + "تست", localSolo = false,
                    solo = false, status = "playing", nardTarget = 5,
                    seat2 = RoomSeat("other","other","حریف",avatarColor = "#123456",controller = 2))
            }
        }
        ui.setContent { BackgammonScreen(c) }
        val opponent = ui.onNodeWithText("حریف").fetchSemanticsNode().boundsInRoot
        val me = ui.onNodeWithText("میزبان").fetchSemanticsNode().boundsInRoot
        assertTrue(opponent.bottom < me.top)
        ui.onNodeWithContentDescription("صحبت صوتی").assertIsDisplayed()
    }

    @Test fun doubleTapAndDragUseLegalBackgammonMoves() {
        val game = NardGame.start().copy(phase = NardPhase.MOVE, left = listOf(1, 2))
        val moves = game.legal()
        val played = mutableListOf<NardMove>()
        ui.setContent {
            NardSurface(game, null, moves, Modifier.size(300.dp, 167.dp).testTag("board"),
                select = {}, commit = { played.add(it) }, pick = {})
        }
        val board = ui.onNodeWithTag("board")
        board.performTouchInput {
            doubleClick(Offset(width * nardFileX(23) / 1080f, height * .09f))
        }
        board.performTouchInput {
            swipe(Offset(width * nardFileX(23) / 1080f, height * .09f),
                Offset(width * nardFileX(22) / 1080f, height * .09f), 250)
        }
        ui.runOnIdle {
            assertTrue(played == listOf(NardMove(23, 21, 2), NardMove(23, 22, 1)))
        }
    }

    @Test fun gameControls() {
        val c = ui.runOnUiThread {
            WindowCompat.getInsetsController(ui.activity.window, ui.activity.window.decorView)
                .hide(WindowInsetsCompat.Type.systemBars())
            ui.activity.getSharedPreferences("console_controls",0).edit().putInt("volume",80)
                .putBoolean("fullscreen", true).apply()
            controller()
        }
        ui.setContent { SegaGameplayScreen(c) }
        fun key(label: String) = ui.onNodeWithContentDescription(label)
        key("ذخیرهٔ سریع").assertDoesNotExist()
        for (letter in "XYZABC") key(letter.toString()).assertIsDisplayed()
        key("کاهش صدای بازی").performClick()
        ui.onNodeWithText("70%").assertIsDisplayed()
        key("قطع یا وصل صدای بازی").performClick()
        ui.onNodeWithText("0%").assertIsDisplayed()
        key("قطع یا وصل صدای بازی").performClick()
        ui.onNodeWithText("70%").assertIsDisplayed()
        snapshot("full")
        key("نمایش نوار بازی").performClick()
        snapshot("hud")
        key("خروج از تمام‌صفحه").performClick()
        snapshot("normal")
        key("نمایش نوار بازی").performClick()
        key("تمام‌صفحه").performClick()
        key("نمایش نوار بازی").assertIsDisplayed()
    }
}
