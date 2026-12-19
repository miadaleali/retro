package com.shahsara.segaclub

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.Surface
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread
import kotlin.math.roundToInt

internal object SegaCore {
    val available by lazy {
        try { System.loadLibrary("segaclub"); true } catch (_: UnsatisfiedLinkError) { false }
    }
    external fun open(filename: String, directory: String, console: Int, rom: ByteArray): DoubleArray?
    external fun step(a: Int,b: Int,output: ShortArray?): Int
    external fun surface(target: Surface?)
    external fun checksum(): Long
    external fun save(): ByteArray?
    external fun load(data: ByteArray): Boolean
    external fun close()
}

internal class NativeSegaSession(
    private val context: Context, private val cartridge: SegaGame, private val host: Boolean, private val solo: Boolean,
    private val transmit: (JSONObject)->Unit, private val report: (String)->Unit, private val metrics: (String)->Unit
) : NativeSegaLink.RollbackCore {
    companion object {
        // The core is a singleton. Serializing release/open also covers rapid room changes.
        private val worker = Handler(HandlerThread("Sega core").apply { start() }.looper)
        private val ui = Handler(Looper.getMainLooper())
        private var owner: NativeSegaSession? = null
    }
    private var link: NativeSegaLink? = null
    private var track: AudioTrack? = null
    private var gain = 1f

    // Only the emulator owns this track. Leave the voice track and device mixer alone.
    fun setGameVolume(percent: Int) = task {
        gain = percent.coerceIn(0, 100) / 100f
        track?.setVolume(gain)
    }
    private val game get() = cartridge.id
    private val console get() = cartridge.console
    private val pcm = ShortArray(8192)
    private var failed = false
    @Volatile private var closed = false
    private var visible = false
    @Volatile private var targetSurface: Surface? = null
    private var held = 0
    private var pressed = 0
    private var coreReady = false
    private var warming = 120
    private var localFps = 0
    private var warmStart = 0L
    private var deadline = 0.0
    private var period = 1000.0 / 60
    private var heartbeatAt = 0L
    private var metricAt = 0L
    private var rendered = 0
    private var missed = 0

    private fun stats(text: String) = ui.post { if (!closed) metrics(text) }
    private fun status(text: String) = ui.post { if (!closed) report(text) }
    private fun task(block: ()->Unit) = worker.post {
        if (!closed && !failed && owner===this) {
            try { block() } catch (e: Exception) {
                failed = true; link?.stop(); track?.pause(); status(e.localizedMessage ?: "خطای هستهٔ بازی")
            }
        }
    }
    private fun readBounded(input: InputStream, limit: Int): ByteArray = input.use {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            val n = it.read(buffer)
            if (n < 0) break
            require(out.size()+n <= limit) { "اندازهٔ دادهٔ بازی معتبر نیست." }
            out.write(buffer,0,n)
        }
        out.toByteArray()
    }
    fun open() {
        worker.post {
            if (closed) return@post
            owner?.releaseCore()
            owner = this
            val surface = targetSurface
            SegaCore.surface(surface)
            visible = surface?.isValid==true
        }
        thread(name="Sega ROM") {
            try {
                val file = CartridgeStore.obtain(context.filesDir, cartridge)
                val rom = file.readBytes()
                val digest = MessageDigest.getInstance("SHA-256").digest(rom).joinToString("") { "%02x".format(it) }
                task {
                    val av = checkNotNull(SegaCore.open(file.absolutePath,context.cacheDir.path,console.nativeId,rom)) { "هسته فایل بازی را باز نکرد." }
                    require(av[0] in 40.0..70.0 && av[1] in 8000.0..192000.0)
                    period = 1000.0 / av[0]
                    val rate = av[1].roundToInt()
                    val channels = AudioFormat.CHANNEL_OUT_STEREO
                    val encoding = AudioFormat.ENCODING_PCM_16BIT
                    val min = AudioTrack.getMinBufferSize(rate,channels,encoding)
                    track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding)
                            .setChannelMask(channels).build()).setBufferSizeInBytes(maxOf(min,rate/10*4))
                        .setTransferMode(AudioTrack.MODE_STREAM).build().also { it.setVolume(gain); it.play() }
                    coreReady = true
                    if (solo) stats("بازی تک‌نفره • دسته ۱")
                    else link = NativeSegaLink(host,game,digest,console.coreBuild,transmit,::snapshot,::restore,SegaCore::checksum,SystemClock::uptimeMillis,this)
                    link?.setMask(held)
                    deadline = SystemClock.uptimeMillis().toDouble(); pump.run()
                }
            } catch (e: Exception) { task { error("دریافت فایل بازی ناموفق بود. ${e.localizedMessage}") } }
        }
    }
    override fun capture() = SegaCore.save()
    override fun rewind(state: ByteArray) {
        check(SegaCore.load(state)) { "بازیابی وضعیت بازی ممکن نشد." }
    }
    override fun replay(first: Int, second: Int) {
        // A null output suppresses both presentation and audio in the native frontend.
        SegaCore.step(first, second, null)
    }

    private fun snapshot(): String {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(link?.confirmedSnapshot() ?: checkNotNull(SegaCore.save())) }
        return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
    }
    private fun restore(encoded: String) {
        require(encoded.length in 1..5600000)
        val data = readBounded(GZIPInputStream(Base64.decode(encoded,Base64.DEFAULT).inputStream()),4194304)
        check(SegaCore.load(data)) { "وضعیت ذخیره‌شده با این هسته سازگار نیست." }
        track?.apply { pause(); flush(); play() }
    }
    private fun step(a: Int,b: Int) {
        val n = SegaCore.step(a,b,pcm)
        if (n>0) track?.write(pcm,0,n,AudioTrack.WRITE_NON_BLOCKING)
    }
    private val pump = object : Runnable {
        override fun run() {
            if (owner!==this@NativeSegaSession || closed || failed) return
            val l = link
            try {
                val now = SystemClock.uptimeMillis()
                if (solo) {
                    if (visible) { step(held or pressed, 0); pressed = 0 }
                } else if (visible && warming>0) {
                    if (warming==90) warmStart = now
                    step(0,0)
                    if (--warming==0) {
                        localFps = (89000.0 / (now-warmStart).coerceAtLeast(1)).roundToInt()
                        status("اجرای بومی $localFps فریم/ثانیه • منتظر هم‌بازی")
                    }
                } else if (warming==0 && l != null) {
                    if (now >= heartbeatAt) { l.heartbeat(); heartbeatAt=now+350 }
                    if (visible && l.epoch>0) {
                        if (l.tick(::step)) rendered++ else missed++
                        if (now-metricAt>=1000) {
                            if (metricAt>0) {
                                val fps=(rendered*1000.0/(now-metricAt)).roundToInt()
                                val wait=(100.0*missed/(rendered+missed).coerceAtLeast(1)).roundToInt()
                                val latency = if (l.rtt >= 0) " • رفت‌وبرگشت ${l.rtt}ms" else ""
                                stats("محلی $localFps • بازی $fps • انتظار $wait٪$latency • اصلاح ${l.corrections}")
                            }
                            metricAt=now; rendered=0; missed=0
                        }
                    }
                }
                deadline += period
                // Drop accumulated wall-clock debt after suspend; never skip a game frame.
                if (deadline < now-period) deadline = now+period
                worker.postAtTime(this,deadline.toLong())
            } catch (e: Exception) {
                failed=true; l?.stop(); track?.pause(); status(e.localizedMessage ?: "اجرای بومی متوقف شد.")
            }
        }
    }
    fun setSurface(s: Surface?) {
        targetSurface=s
        task { SegaCore.surface(s); visible = s?.isValid==true }
    }
    fun setMask(mask: Int) { task { if (solo && visible) pressed = pressed or (mask and held.inv()); held=mask; link?.setMask(mask) } }
    fun receive(p: JSONObject) { task { if (warming==0) link?.receive(p) } }
    fun save(done:(String)->Unit) { task {
        if ((solo && coreReady) || (link?.epoch ?: 0)>0) { val state=snapshot(); ui.post { if (!closed) done(state) } }
    } }
    fun load(state:String) { task { if (solo && coreReady) restore(state) else link?.requestLoad(state) } }
    private fun releaseCore() {
        worker.removeCallbacks(pump); track?.release(); track=null; SegaCore.close(); owner=null
    }
    fun close() {
        closed=true
        worker.post { if (owner===this) { link?.stop(); releaseCore() } }
    }
}
