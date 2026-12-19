package com.shahsara.segaclub

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal object CartridgeStore {
    private const val LIMIT = 16L * 1024 * 1024

    private fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(32768)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                digest.update(bytes, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    // Shared by room entry, the native frontend and WebView's resource loader.
    @Synchronized
    fun obtain(root: File, game: SegaGame,
               connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
               progress: (Int) -> Unit = {}): File {
        require(game.id.matches(Regex("[a-zA-Z0-9_-]{1,128}")))
        val dir = File(root, "cartridges").apply { mkdirs() }
        val file = File(dir, "${game.id}.${game.console.extension}")
        val checksum = File(dir, file.name + ".sha256")
        val expected = game.sha256.ifBlank { checksum.takeIf { it.isFile }?.readText().orEmpty() }
        if (file.isFile && file.length() in 1..LIMIT && expected.isNotBlank() && hash(file) == expected) return file
        val staticUrl = ROM_BASE + "library/" + file.name
        val url = URL(if (game.romUrl == staticUrl) staticUrl else ROM_BASE + file.name)
        val conn = connect(url)
        conn.connectTimeout = 12000
        conn.readTimeout = 20000
        val tmp = File.createTempFile("download-", ".part", dir)
        try {
            if (conn.responseCode != 200) throw IOException("فایل بازی روی سرور در دسترس نیست.")
            require(conn.contentType?.contains("text/html", ignoreCase = true) != true) { "پاسخ سرور فایل بازی نیست." }
            val size = conn.contentLength.toLong()
            require(size <= LIMIT)
            var copied = 0L
            var percent = -1
            conn.inputStream.use { input -> tmp.outputStream().use { output ->
                val buffer = ByteArray(32768)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    copied += n
                    require(copied <= LIMIT)
                    output.write(buffer, 0, n)
                    val value = if (size > 0) (copied * 100 / size).toInt() else -1
                    if (value != percent || value < 0) progress(value)
                    percent = value
                }
            } }
            require(copied > 0 && (size < 0 || size == copied) && (game.byteSize == 0L || game.byteSize == copied))
            val digest = hash(tmp)
            require(game.sha256.isEmpty() || digest == game.sha256) { "فایل بازی با نسخهٔ میز مطابقت ندارد." }
            if (!tmp.renameTo(file)) throw IOException("ذخیرهٔ کارتریج روی گوشی انجام نشد.")
            checksum.writeText(digest)
            return file
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }
}
