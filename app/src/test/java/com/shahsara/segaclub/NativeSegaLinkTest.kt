package com.shahsara.segaclub

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NativeSegaLinkTest {
    private data class Message(val due: Int, val peer: Int, val packet: JSONObject)

    @Test fun delayedPacketsShortTapAndGuestReloadUseIdenticalControllerPorts() {
        var time = 0
        val wire = mutableListOf<Message>()
        val states = longArrayOf(1234,9876)
        val pictures = List(2) { mutableListOf<Triple<Int,Int,Long>>() }
        val peers = List(2) { seat ->
            NativeSegaLink(seat==0,"sor3","digest","gx-20723c106d23177d",{ packet ->
                wire += Message(time+3+seat,1-seat,packet)
            },{ states[seat].toString() },{ states[seat]=it.toLong() },{ states[seat] },{ time*17L })
        }
        for (t in 0 until 1500) {
            time=t
            if (t==345) peers[1].setMask(32)
            if (t==346) peers[1].setMask(0)
            if (t==500) peers[0].setMask(8)
            if (t==530) peers[0].setMask(0)
            if (t==800) peers[1].requestLoad("4567")
            if (t !in 330..370) {
                val ready=wire.filter { it.due<=t }
                wire.removeAll(ready.toSet())
                for (p in ready) peers[p.peer].receive(p.packet)
            }
            for ((seat,peer) in peers.withIndex()) {
                if (t%20==0) peer.heartbeat()
                peer.tick { a,b ->
                    states[seat]=(states[seat]*31+a+257*b) and 0xffffffffL
                    pictures[seat].add(Triple(peer.epoch,peer.frame,states[seat]))
                    if (a==0 && b==32) guestTap[seat]=peer.frame
                    if (a==8 && b==0) hostHeld[seat]++
                }
            }
        }
        for (epoch in 1..2) {
            val a=pictures[0].filter { it.first==epoch }
            val b=pictures[1].filter { it.first==epoch }
            val common=minOf(a.size,b.size)
            assertTrue(common>500)
            assertEquals(a.take(common),b.take(common))
        }
        assertTrue(guestTap[0]>0); assertEquals(guestTap[0],guestTap[1])
        assertTrue(hostHeld[0]>0); assertEquals(hostHeld[0],hostHeld[1])
    }
    private val guestTap=IntArray(2)
    private val hostHeld=IntArray(2)

    @Test fun mismatchedCoreIsRejectedBeforeSharingAState() {
        lateinit var hello: JSONObject
        val guest = NativeSegaLink(false,"game","rom","other-build",{ hello=it },
            { error("unexpected snapshot") },{ error("unexpected restore") },{ 0L },{ 0L })
        val host = NativeSegaLink(true,"game","rom","local-build",{ error("unexpected packet") },
            { error("unexpected snapshot") },{ error("unexpected restore") },{ 0L },{ 0L })
        guest.heartbeat()
        assertThrows(IllegalArgumentException::class.java) { host.receive(hello) }
        assertEquals(0,host.epoch)
    }

    @Test fun lateGuestPressIsReplayedWithoutSkippingOrCommittingGuessedInputs() {
        var time = 0
        val wire = mutableListOf<Message>()
        class Machine : NativeSegaLink.RollbackCore {
            val history = mutableListOf<Int>()
            var hash = 0L
            fun step(a: Int, b: Int) {
                history.add(a + 4096 * b)
                hash = (hash * 31 + history.last()) and 0xffffffffL
            }
            override fun capture() = "${history.size}:$hash".toByteArray()
            override fun rewind(state: ByteArray) {
                val (size, saved) = String(state).split(":")
                history.subList(size.toInt(), history.size).clear()
                hash = saved.toLong()
            }
            override fun replay(first: Int, second: Int) = step(first, second)
        }
        val machines = List(2) { Machine() }
        val peers = machines.mapIndexed { seat, machine ->
            NativeSegaLink(seat == 0, "test", "rom", "core", { packet ->
                wire += Message(time + 3, 1 - seat, packet)
            }, { "initial" }, {}, { machine.hash }, { time * 17L }, machine)
        }
        var maxAhead = 0
        var stalled = false
        for (tick in 0..1100) {
            time = tick
            if (tick == 199 || tick == 465) peers[1].setMask(32)
            if (tick == 201 || tick == 467) peers[1].setMask(0)
            val deliver = wire.filter { it.due <= time && !(it.peer == 0 && (time in 200..209 || time in 465..510)) }
            wire.removeAll(deliver.toSet())
            deliver.forEach { peers[it.peer].receive(it.packet) }
            for ((seat, link) in peers.withIndex()) {
                if (time % 20 == 0) link.heartbeat()
                val ran = link.tick(machines[seat]::step)
                if (seat == 0 && time in 480..505 && !ran) stalled = true
                maxAhead = maxOf(maxAhead, link.frame - link.confirmed)
                assertEquals(link.frame, machines[seat].history.size)
            }
        }
        assertTrue(peers[0].corrections > 0)
        assertEquals(6, maxAhead)
        assertTrue(stalled)
        val common = peers.minOf { it.confirmed }
        assertTrue(common > 950)
        assertEquals(machines[0].history.take(common), machines[1].history.take(common))
        assertEquals(4, machines[0].history.take(common).count { it == 4096 * 32 })
    }
}
