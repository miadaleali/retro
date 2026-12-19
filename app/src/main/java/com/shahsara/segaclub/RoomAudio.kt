package com.shahsara.segaclub

import java.util.ArrayDeque
import kotlin.math.abs

// One independent 50 ms packet. Older servers expect 16 kHz little-endian PCM.
internal object RoomAudio {
    const val samples = 800
    const val compactBytes = samples / 2
    const val pcmBytes = samples * 2

    fun encode(input: ShortArray, compact: Boolean): ByteArray {
        if (!compact) return ByteArray(pcmBytes) { i ->
            (input[i / 2].toInt() shr (8 * (i % 2))).toByte()
        }
        // Low-pass paired samples before downsampling to 8 kHz, then G.711 µ-law.
        return ByteArray(compactBytes) { i ->
            val sample = (input[2 * i].toInt() + input[2 * i + 1]) / 2
            val biased = abs(sample).coerceAtMost(32635) + 132
            val exponent = 24 - Integer.numberOfLeadingZeros(biased)
            val mantissa = (biased shr (exponent + 3)) and 15
            val sign = if (sample < 0) 128 else 0
            (sign or (exponent shl 4) or mantissa).inv().toByte()
        }
    }

    fun decode(bytes: ByteArray, compact: Boolean): ShortArray {
        if (!compact) {
            require(bytes.size in 2..pcmBytes && bytes.size % 2 == 0)
            val result = ShortArray(samples)
            for (i in 0 until bytes.size / 2) {
                val low = bytes[2 * i].toInt() and 255
                result[i] = (low or (bytes[2 * i + 1].toInt() shl 8)).toShort()
            }
            return result
        }
        require(bytes.size == compactBytes)
        val result = ShortArray(samples)
        for (i in bytes.indices) {
            val code = bytes[i].toInt().inv() and 255
            val magnitude = (((code and 15) * 8 + 132) shl ((code shr 4) and 7)) - 132
            val value = if ((code and 128) != 0) -magnitude else magnitude
            result[2 * i] = value.toShort()
            result[2 * i + 1] = value.toShort()
        }
        return result
    }
}

// Read one block per speaker at the same instant, instead of playing speakers sequentially.
internal class VoiceMixer {
    private val speakers = mutableMapOf<String, ArrayDeque<ShortArray>>()

    @Synchronized fun offer(speaker: String, audio: ShortArray) {
        if (speaker !in speakers && speakers.size >= 4) return
        val queue = speakers.getOrPut(speaker) { ArrayDeque() }
        if (queue.size == 3) queue.removeFirst()
        queue.addLast(audio)
    }

    @Synchronized fun poll(): ShortArray? {
        if (speakers.isEmpty()) return null
        val blocks = speakers.values.map { it.removeFirst() }
        speakers.values.removeAll { it.isEmpty() }
        if (blocks.size == 1) return blocks.single()
        return ShortArray(RoomAudio.samples) { i ->
            blocks.sumOf { it[i].toInt() }.coerceIn(-32768, 32767).toShort()
        }
    }
}
