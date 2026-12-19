package com.shahsara.segaclub

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class RoomAudioTest {
    @Test fun packetSizeAndSpeechLevelsRoundTrip() {
        val audio = ShortArray(800) { index -> ((index / 2 - 200) * 160).toShort() }
        val compact = RoomAudio.encode(audio, true)
        assertEquals(400, compact.size)
        val decoded = RoomAudio.decode(compact, true)
        assertTrue(audio.indices.all { abs(audio[it] - decoded[it]) < 520 })
        assertArrayEquals(audio, RoomAudio.decode(RoomAudio.encode(audio, false), false))
        assertEquals(0, RoomAudio.decode(ByteArray(400) { -1 }, true)[0].toInt())
    }

    @Test fun simultaneousSpeakersMixAndLateAudioIsDiscarded() {
        val mixer = VoiceMixer()
        for (i in 1..30) mixer.offer("first", ShortArray(800) { i.toShort() })
        mixer.offer("second", ShortArray(800) { 100 })
        mixer.offer("third", ShortArray(800) { 10 })
        assertEquals(138, mixer.poll()!![0].toInt())
        assertEquals(29, mixer.poll()!![0].toInt())
        assertEquals(30, mixer.poll()!![0].toInt())
        assertNull(mixer.poll())
        repeat(3) { mixer.offer(it.toString(), ShortArray(800) { 20000 }) }
        assertEquals(32767, mixer.poll()!![0].toInt())
    }
}
