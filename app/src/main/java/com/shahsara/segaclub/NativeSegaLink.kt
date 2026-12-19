package com.shahsara.segaclub

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.ceil

/** The emulation thread owns frame history. Only confirmed frames are acknowledged and hashed. */
internal class NativeSegaLink(
    private val host: Boolean, private val game: String, private val digest: String, private val core: String,
    private val send: (JSONObject) -> Unit, private val snapshot: () -> String,
    private val restore: (String) -> Unit, private val checksum: () -> Long,
    private val clock: () -> Long,
    private val rollback: RollbackCore? = null
) {
    interface RollbackCore {
        fun capture(): ByteArray?
        fun rewind(state: ByteArray)
        fun replay(first: Int, second: Int)
    }

    companion object {
        const val protocol = 3
        private const val maxLead = 18
        private const val maxPrediction = 6
    }
    private val id = UUID.randomUUID().toString().take(24)
    private var peer = ""
    var epoch = 0
        private set
    var frame = 0
        private set
    var rtt = -1L
        private set
    private var pingStamp = -1L
    private var lead = 6
    private var held = 0
    private var edges = 0
    private var next = 0
    private var peerFrame = 0
    private var lastRemote = 0
    private var checkpoint: ByteArray? = null
    var confirmed = 0
        private set
    var corrections = 0
        private set
    private var lateAt = -1L
    private var initialState = ""
    private var initialHash = -1L
    private var peerReady = false
    private val own = HashMap<Int,Int>()
    private val other = HashMap<Int,Int>()
    private val checks = HashMap<Int,Long>()
    private val peerChecks = HashMap<Int,Long>()

    private fun packet(type: String) = JSONObject().put("type",type).put("id",id)
        .put("to",peer).put("epoch",epoch).put("protocol",protocol)

    fun setMask(mask: Int) {
        edges = edges or (mask and held.inv())
        held = mask and 4095
    }
    private fun identity(type: String) = packet(type).put("gameId",game).put("romHash",digest).put("core",core)
    private fun sendStart() = send(identity("start").put("state",initialState))
    private fun ready() = send(packet("ready").put("hash",initialHash))
    private fun reset(state: String, number: Int) {
        restore(state)
        initialHash = checksum()
        check(initialHash >= 0)
        epoch = number
        frame = 0; next = 0; peerFrame = 0; edges = 0
        checkpoint = null
        lastRemote = 0
        confirmed = 0
        corrections = 0
        lateAt = -1L
        own.clear(); other.clear(); checks.clear(); peerChecks.clear()
        peerReady = false; lead = 6; pingStamp = -1; rtt = -1
    }
    private fun start(state: String) {
        reset(state,epoch+1)
        initialState = state
        sendStart()
    }
    fun requestLoad(state: String) {
        if (epoch == 0) return
        if (host) start(state) else send(packet("load").put("state",state))
    }
    private fun offer() {
        while (next < frame + lead) {
            own[next++] = held or edges
            edges = 0
        }
        val masks = JSONArray()
        for (i in peerFrame until next) masks.put(own.getValue(i))
        send(packet("input").put("at",confirmed).put("base",peerFrame).put("masks",masks))
    }
    fun heartbeat() {
        if (epoch == 0) { send(identity("hello")); return }
        if (!peerReady) {
            if (host) sendStart() else ready()
        } else offer()
        if (pingStamp < 0 || clock()-pingStamp >= 1200) {
            pingStamp = clock()
            send(packet("ping").put("stamp",pingStamp))
        }
    }
    fun receive(p: JSONObject) {
        val sender = p.optString("id")
        if (sender.isBlank() || sender.length > 32 || p.optString("to").let { it.isNotEmpty() && it!=id }) return
        val type = p.optString("type")
        if (type=="hello" || type=="start") {
            require(p.optInt("protocol")==protocol && p.optString("core")==core && p.optString("romHash")==digest &&
                    p.optString("gameId")==game) { "هر دو بازیکن باید همین نسخهٔ بومی و همین بازی را باز کنند." }
            require(peer.isEmpty() || peer==sender) { "هم‌بازی دوباره وارد شد. هر دو اتاق را دوباره باز کنید." }
            peer = sender
            if (type=="hello") {
                if (host && epoch==0) start(snapshot())
                else if (host && !peerReady) sendStart()
                return
            }
            if (!host && p.optInt("epoch") > epoch && p.optString("to")==id) {
                reset(p.getString("state"),p.getInt("epoch")); ready()
            } else if (!host && epoch==p.optInt("epoch") && !peerReady) ready()
            return
        }
        if (peer.isEmpty() || sender!=peer || p.optInt("epoch")!=epoch || epoch==0 || p.optString("to")!=id) return
        when (type) {
            "stop" -> error("بازی روی دستگاه دیگر متوقف شد.")
            "load" -> if (host) start(p.getString("state"))
            "ready" -> {
                check(p.getLong("hash")==initialHash) { "وضعیت شروع دو دستگاه یکسان نیست." }
                if (!peerReady || host) {
                    peerReady = true
                    if (host) ready()
                    offer()
                }
            }
            "ping" -> send(packet("pong").put("stamp",p.optLong("stamp")))
            "pong" -> if (pingStamp>=0 && p.optLong("stamp")==pingStamp) {
                rtt = clock()-pingStamp
                val target = ceil(rtt.coerceIn(0,600)*0.03).toInt() + 4
                val decay = if (lateAt < 0 || clock() - lateAt > 4000) 1 else 0
                lead = maxOf(lead - decay, target).coerceIn(4,maxLead)
            }
            "check" -> {
                val at = p.getInt("at")
                if (at in (frame-240)..(frame+240)) {
                    peerChecks[at] = p.getLong("hash"); compare(at)
                }
            }
            "input" -> {
                val at = p.getInt("at")
                val base = p.getInt("base")
                val masks = p.getJSONArray("masks")
                if (at !in 0..next || base !in 0..(frame+maxLead) || masks.length()>3*maxLead) return
                while (peerFrame < minOf(at,confirmed)) own.remove(peerFrame++)
                // An acknowledgement may cover our next locally unplayed inputs.
                // Keep those masks until both our core and our peer have used them.
                for (i in 0 until masks.length()) {
                    val n = base+i
                    val mask = masks.getInt(i)
                    if (n in confirmed until frame+2*maxLead && mask in 0..4095) {
                        val old = other.put(n,mask)
                        check(old==null || old==mask) { "ورودی متناقض برای یک فریم دریافت شد." }
                    }
                }
            }
        }
    }
    private fun execute(index: Int, remote: Int, run: (Int, Int) -> Unit) {
        val mine = own.getValue(index)
        if (host) run(mine, remote) else run(remote, mine)
    }

    private fun commit() {
        confirmed = frame
        if (frame % 120 == 0) {
            val hash = checksum()
            checks[frame] = hash
            send(packet("check").put("at",frame).put("hash",hash))
            compare(frame)
            checks.keys.removeAll { it < frame-240 }
            peerChecks.keys.removeAll { it < frame-240 }
        }
    }

    // One raw checkpoint per burst. Re-simulate silently only if a prediction was wrong.
    private fun reconcile() {
        val saved = checkpoint ?: return
        val core = checkNotNull(rollback)
        val pending = confirmed until frame
        if (pending.any { it !in other }) return
        if (pending.any { other[it] != lastRemote }) {
            core.rewind(saved)
            for (index in pending) execute(index, other.getValue(index), core::replay)
            corrections++
        }
        for (index in pending) lastRemote = other.remove(index)!!
        checkpoint = null
        commit()
    }

    fun tick(run: (Int,Int)->Unit): Boolean {
        if (!peerReady) return false
        reconcile()
        if (checkpoint == null && other.containsKey(frame)) {
            lastRemote = other.remove(frame)!!
            execute(frame, lastRemote, run)
            frame++
            commit()
        } else {
            // Do not cross a checksum boundary or predict before seeing the first real input.
            if (rollback == null || frame == 0 || frame - confirmed >= maxPrediction ||
                (checkpoint != null && frame % 120 == 0) || frame >= peerFrame + maxLead) return false
            if (checkpoint == null) {
                checkpoint = rollback.capture() ?: return false
                if (lateAt < 0 || clock() - lateAt >= 1000) lead = minOf(maxLead, lead + 1)
                lateAt = clock()
            }
            execute(frame, lastRemote, run)
            frame++
        }
        if (frame % 2 == 0) offer()
        return true
    }

    fun confirmedSnapshot(): ByteArray? = checkpoint

    private fun compare(at: Int) {
        val a = checks[at] ?: return
        val b = peerChecks[at] ?: return
        check(a==b) { "وضعیت دو دستگاه متفاوت شد. بازی متوقف شد." }
        checks.remove(at); peerChecks.remove(at)
    }
    fun stop() { if (peer.isNotEmpty()) send(packet("stop")) }
}
