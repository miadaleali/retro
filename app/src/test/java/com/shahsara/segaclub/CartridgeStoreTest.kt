package com.shahsara.segaclub

import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class CartridgeStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val bytes = ByteArray(1500) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val game = SegaGame("test", "Test", "Test", "", "", "", "", "", sha256 = hash, byteSize = bytes.size.toLong())

    private fun response(url: URL, payload: ByteArray) = object : HttpURLConnection(url) {
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getContentLength() = bytes.size
        override fun getContentType() = "application/octet-stream"
        override fun getInputStream() = payload.inputStream()
    }

    @Test fun usesOnlyTrustedStaticPathAndReusesDownloadAcrossCatalogRoutes() {
        val staticGame = game.copy(romUrl = ROM_BASE + "library/test.md")
        CartridgeStore.obtain(folder.root, staticGame, { url ->
            assertEquals(staticGame.romUrl, url.toString())
            response(url, bytes)
        })
        CartridgeStore.obtain(folder.root, game, { error("Expected a cache hit") })
        CartridgeStore.obtain(folder.root, game.copy(id = "other", romUrl = "https://example.org/other.md"), { url ->
            assertEquals(ROM_BASE + "other.md", url.toString())
            response(url, bytes)
        })
    }

    @Test fun reuseVerifiedCartridgeAndRepairCorruption() {
        var requests = 0
        fun fetch() = CartridgeStore.obtain(folder.root, game, { url -> requests++; response(url, bytes) })
        val file = fetch()
        assertArrayEquals(bytes, fetch().readBytes())
        assertEquals(1, requests)
        file.writeBytes(ByteArray(bytes.size))
        assertArrayEquals(bytes, fetch().readBytes())
        assertEquals(2, requests)
    }

    @Test fun interruptedOrIncorrectDownloadCannotCompleteEntry() {
        for (invalid in listOf(bytes.copyOf(100), ByteArray(bytes.size))) {
            val result = runCatching { CartridgeStore.obtain(folder.root, game, { response(it, invalid) }) }
            assertTrue(result.isFailure)
            assertTrue(folder.root.resolve("cartridges").listFiles()!!.isEmpty())
        }
    }
}
