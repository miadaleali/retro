package com.shahsara.segaclub

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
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

    @Test fun composerStaysAboveKeyboard() {
        val c = ui.runOnUiThread { controller() }
        ui.setContent { Box(Modifier.fillMaxSize().safeDrawingPadding()) { RoomLobbyScreen(c) } }
        snapshot("waiting")
        val field = ui.onNode(hasSetTextAction())
        field.performClick().assertIsFocused()
        val root = ui.activity.window.decorView
        ui.waitUntil(15000) { root.hasWindowFocus() }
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
        val labels = listOf("بازی‌ها", "دوستان", "خانه", "تنظیمات", "پروفایل")
        fun tab(label: String) = ui.onNode(hasText(label) and hasClickAction())
        val centers = labels.map { tab(it).fetchSemanticsNode().boundsInRoot.center.x }
        assertTrue(centers.zipWithNext().all { (right, left) -> right > left })
        tab("خانه").assertIsSelected()
        tab("تنظیمات").performClick().assertIsSelected()
        ui.onNodeWithText("تنظیمات باشگاه").assertIsDisplayed()
        tab("پروفایل").performClick().assertIsSelected()
        ui.onNodeWithText("ویرایش پروفایل").assertIsDisplayed()
        tab("بازی‌ها").performClick().assertIsSelected()
        ui.onNodeWithText("اسپیدز").performScrollTo().assertIsDisplayed()
        tab("خانه").performClick().assertIsSelected()
        ui.onNodeWithText("باشگاه شاه‌سرا").assertIsDisplayed()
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
