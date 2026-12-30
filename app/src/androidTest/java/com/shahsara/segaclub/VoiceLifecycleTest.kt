package com.shahsara.segaclub

import android.Manifest
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class VoiceLifecycleTest {
    @Test fun emulatorCanMuteStopAndReopenMicrophone() {
        assumeTrue(Build.VERSION.SDK_INT >= 28 && Build.FINGERPRINT.contains("generic") ||
            Build.VERSION.SDK_INT >= 28 && Build.MODEL.contains("sdk", ignoreCase = true))
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.uiAutomation.grantRuntimePermission(inst.targetContext.packageName, Manifest.permission.RECORD_AUDIO)
        val frames = AtomicInteger()
        val failure = AtomicBoolean()
        // Consume only counts. Never transmit or retain captured samples.
        val sink = object : WebSocket {
            override fun request() = Request.Builder().url("https://example.invalid").build()
            override fun queueSize() = 0L
            override fun send(text: String): Boolean { frames.incrementAndGet(); return true }
            override fun send(bytes: ByteString) = false
            override fun close(code: Int, reason: String?) = true
            override fun cancel() {}
        }
        runBlocking {
            repeat(2) {
                val engine = VoiceChatEngine("retro:fixture", this, sink) { failure.set(true) }
                suspend fun awaitFrames() {
                    val before = frames.get()
                    withTimeout(10000) {
                        while (frames.get() < before + 3) {
                            assertFalse(failure.get())
                            delay(50)
                        }
                    }
                }
                suspend fun awaitSilence() {
                    delay(250)
                    val before = frames.get()
                    delay(350)
                    assertEquals(before, frames.get())
                }
                try {
                    engine.start()
                    awaitFrames()
                    engine.muted = true
                    awaitSilence()
                    engine.muted = false
                    awaitFrames()
                    engine.stop()
                    awaitSilence()
                    engine.start()
                    awaitFrames()
                } finally {
                    engine.close()
                }
                awaitSilence()
                assertFalse(failure.get())
            }
        }
    }
}
