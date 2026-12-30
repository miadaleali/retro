package com.shahsara.segaclub

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

internal class VoiceChatEngine(
    val room: String,
    parent: CoroutineScope,
    private val control: WebSocket,
    private val onRecorderFailure: () -> Unit
) {
    companion object {
        private const val rate = 16000
        private const val encoding = AudioFormat.ENCODING_PCM_16BIT
        private val microphone = Mutex()
    }

    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO)
    private val mixer = VoiceMixer()
    private val available = Channel<Unit>(Channel.CONFLATED)
    private var recorder: Job? = null
    @Volatile private var media: WebSocket? = null
    @Volatile private var separate = false
    @Volatile var muted = false

    init {
        scope.launch { play() }
    }

    fun connect(http: OkHttpClient, url: String, session: String, token: String) {
        separate = true
        val request = Request.Builder().url("$url?channel=voice&session=$session&room=$room")
            .header("Authorization", "Bearer $token").build()
        scope.launch {
            while (isActive) {
                val ended = CompletableDeferred<Unit>()
                val socket = http.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        if (scope.isActive) media = webSocket else webSocket.cancel()
                    }
                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        if (media !== webSocket || (bytes.size != 401 && bytes.size != 1601)) return
                        val speaker = bytes[0].toInt()
                        if (speaker !in 0..3) return
                        enqueue(speaker.toString(), bytes.substring(1).toByteArray(), bytes.size == 401)
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                        ended.complete(Unit)
                    }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        ended.complete(Unit)
                    }
                })
                try {
                    ended.await()
                } finally {
                    media = null
                    socket.cancel()
                }
                delay(2000)
            }
        }
    }

    fun legacyAudio(sender: String, encoded: String) {
        if (encoded.length !in 1..2136) return
        val bytes = try { Base64.decode(encoded, Base64.DEFAULT) } catch (_: IllegalArgumentException) { return }
        if (bytes.size in 2..RoomAudio.pcmBytes && bytes.size % 2 == 0) enqueue(sender, bytes, false)
    }

    private fun enqueue(sender: String, bytes: ByteArray, compact: Boolean) {
        if (!scope.isActive) return
        mixer.offer(sender, RoomAudio.decode(bytes, compact))
        available.trySend(Unit)
    }

    private suspend fun play() {
        var track: AudioTrack? = null
        try {
            for (signal in available) {
                if (track == null) {
                    val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, encoding)
                    track = AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(AudioFormat.Builder().setEncoding(encoding).setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(maxOf(min, RoomAudio.pcmBytes * 2))
                        .setTransferMode(AudioTrack.MODE_STREAM).build()
                    track.play()
                }
                while (scope.isActive) {
                    val output = track ?: break
                    val block = mixer.poll() ?: break
                    var offset = 0
                    while (offset < block.size && scope.isActive) {
                        val written = output.write(block, offset, block.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                        if (written < 0) {
                            output.release()
                            track = null
                            break
                        }
                        offset += written
                        if (offset < block.size) delay(5)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("RoomVoice", "Audio output unavailable")
        } finally {
            track?.release()
        }
    }

    fun start() {
        if (recorder?.isActive == true) return
        recorder = scope.launch {
            try {
                microphone.withLock { capture() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onRecorderFailure() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openMicrophone(): AudioRecord {
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, encoding)
        for (source in listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC)) {
            val input = try {
                AudioRecord(source, rate, AudioFormat.CHANNEL_IN_MONO, encoding, maxOf(min, RoomAudio.pcmBytes * 3))
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (input.state == AudioRecord.STATE_INITIALIZED) return input
            input.release()
        }
        error("Unable to initialize audio capture")
    }

    private suspend fun capture() {
        val input = openMicrophone()
        try {
            currentCoroutineContext().ensureActive()
            input.startRecording()
            check(input.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val samples = ShortArray(RoomAudio.samples)
            while (currentCoroutineContext().isActive) {
                var filled = 0
                var discard = muted
                while (filled < samples.size) {
                    val read = input.read(samples, filled, samples.size - filled, AudioRecord.READ_BLOCKING)
                    currentCoroutineContext().ensureActive()
                    check(read > 0)
                    filled += read
                    discard = discard || muted
                }
                if (discard) continue
                if (separate) {
                    val socket = media ?: continue
                    if (socket.queueSize() < 800) socket.send(RoomAudio.encode(samples, true).toByteString())
                } else if (control.queueSize() < 2200) {
                    val encoded = Base64.encodeToString(RoomAudio.encode(samples, false), Base64.NO_WRAP)
                    control.send(JSONObject().put("type", "voice_chunk").put("pcmBase64", encoded).toString())
                }
            }
        } finally {
            runCatching { input.stop() }
            input.release()
        }
    }

    fun stop() {
        recorder?.cancel()
        recorder = null
    }

    fun close() {
        scope.cancel()
        media?.cancel()
    }
}
