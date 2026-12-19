package com.shahsara.segaclub

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ClubConnectionTest {
    @Test fun loginAndOnboardingDoNotRequireASocketSnapshot() {
        for (screen in listOf(AppScreen.AUTH, AppScreen.PROFILE_ONBOARDING)) {
            assertEquals(ConnectionPrompt.NONE, connectionPrompt(screen, InternetState.ONLINE, false))
        }
        assertEquals(ConnectionPrompt.SYNC_BANNER, connectionPrompt(AppScreen.CONSOLE_HUB, InternetState.ONLINE, false))
    }

    @Test fun lostInternetIsReportedEverywhereAndLivePlayWaitsForRoomState() {
        for (screen in AppScreen.entries) {
            assertEquals(ConnectionPrompt.OFFLINE, connectionPrompt(screen, InternetState.OFFLINE, true))
        }
        for (screen in listOf(AppScreen.HOKM_GAME, AppScreen.IN_GAME)) {
            assertEquals(ConnectionPrompt.SYNC_ROOM, connectionPrompt(screen, InternetState.ONLINE, false))
            assertEquals(ConnectionPrompt.NONE, connectionPrompt(screen, InternetState.ONLINE, true))
        }
    }

    @Test fun validationOrAnActiveSessionDoesNotDependOnAHealthEndpoint() = runBlocking {
        assertTrue(hasInternet(true, true, false) { error("unexpected probe") })
        assertTrue(hasInternet(true, false, true) { error("unexpected probe") })
        assertFalse(hasInternet(false, false, true) { error("no network to probe") })
        assertTrue(hasInternet(true, false, false) { true })
        assertFalse(hasInternet(true, false, false) { false })
    }
}
