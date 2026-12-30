package com.shahsara.segaclub

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class SessionStorageTest {
    @Test fun migratesOnlyCredentialsAndRejectsMismatchedNames() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("isolated-session-test", 0)
        try {
            prefs.edit().clear().putString("jwt_token","fixture").putString("save","progress").commit()
            assertEquals("fixture",SessionStorage.read(prefs,"jwt_token"))
            assertFalse(prefs.contains("jwt_token"))
            val encrypted = requireNotNull(prefs.getString("protected.v1.jwt_token",null))
            assertNotEquals("fixture",encrypted)
            assertEquals("fixture",SessionStorage.read(prefs,"jwt_token"))
            prefs.edit().putString("protected.v1.other",encrypted).apply()
            assertEquals("",SessionStorage.read(prefs,"other"))
            SessionStorage.write(prefs,"jwt_token","")
            assertEquals("",SessionStorage.read(prefs,"jwt_token"))
            assertEquals("progress",prefs.getString("save",null))
        } finally {
            prefs.edit().clear().commit()
        }
    }
}
