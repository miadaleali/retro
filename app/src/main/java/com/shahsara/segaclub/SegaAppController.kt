package com.shahsara.segaclub

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class AppScreen {
    AUTH,
    PROFILE_ONBOARDING,
    CONSOLE_HUB,
    SEGA_LOBBY,
    ROOM_LOBBY,
    IN_GAME,
    HOKM_LOBBY,
    HOKM_WAITING_ROOM,
    HOKM_GAME,
    BACKGAMMON, BACKGAMMON_GAME
}

class SegaAppController(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("sega_club_prefs", Context.MODE_PRIVATE)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var webSocket: WebSocket? = null

    val baseUrl = "https://shahsara.com/sega-api"
    val wsUrl = "wss://shahsara.com/sega-ws"

    var currentScreen by mutableStateOf(AppScreen.AUTH)
    var authToken by mutableStateOf(prefs.getString("jwt_token", "") ?: "")
    var currentUser by mutableStateOf<UserProfile?>(null)
    var isLoading by mutableStateOf(false)
    var toastMessage by mutableStateOf<String?>(null)

    // Lobby data
    var retroConsole by mutableStateOf(RetroConsole.SEGA)
    val gamesCatalog = mutableStateListOf<SegaGame>()
    val activeRooms = mutableStateListOf<GameRoom>()
    val onlineUsers = mutableStateListOf<UserProfile>()
    val publicChat = mutableStateListOf<ChatMessage>()
    val blockedUserIds = mutableStateListOf<String>()

    // Friends & profile modal + Private Chat
    val friendsList = mutableStateListOf<UserProfile>()
    val friendRequests = mutableStateListOf<UserProfile>()
    var selectedProfile by mutableStateOf<UserProfile?>(null)
    var showEditProfileModal by mutableStateOf(false)
    var showFriendsModal by mutableStateOf(false)
    var activePrivateChatFriend by mutableStateOf<UserProfile?>(null)
    val privateChatMessages = mutableStateListOf<ChatMessage>()

    // Room & Multiplayer State (Sega)
    var currentRoom by mutableStateOf<GameRoom?>(null)
    var myController by mutableIntStateOf(1) // 1 = Host (Player 1), 2 = Guest (Player 2)
    val roomChat = mutableStateListOf<ChatMessage>()
    var incomingRoomInvite by mutableStateOf<Pair<UserProfile, GameRoom>?>(null)
    var incomingInvitePassword by mutableStateOf("")

    // Shahsara 4-Player Hokm State
    var nardServerRules by mutableStateOf(false)
        private set
    var nardTarget: Int
        get() = prefs.getInt("nard_target", 3)
        set(value) = prefs.edit().putInt("nard_target", value).apply()
    var localNardTarget = 1
    var nardSound by mutableStateOf(true)
    var nardMode by mutableStateOf("bot")
    var nardFreshRoom: String? = null
    var onNardPacket: ((JSONObject) -> Unit)? = null

    fun createNardRoom(name: String, password: String, chat: Boolean, voice: Boolean, target: Int) {
        nardTarget = target
        savedHokmIsPrivate = password.isNotBlank()
        savedHokmPassword = password
        savedHokmChatEnabled = chat
        savedHokmVoiceEnabled = voice
        sendWsJson(JSONObject().put("type","create_room").put("gameId","backgammon")
            .put("targetScore", target).put("roomName",NARD_ROOM_PREFIX + name).put("password",password)
            .put("voiceEnabled",voice).put("chatEnabled",chat))
    }

    fun nardTable(action: String, value: Boolean = true, target: String? = null) {
        val room = currentRoom?.takeIf { it.isNard } ?: return
        sendWsJson(JSONObject().put("type", "nard_table").put("roomId", room.id)
            .put("round", room.nardRound).put("action", action).put("value", value).put("target", target))
    }

    fun sendNardPacket(packet: JSONObject) {
        val room = currentRoom ?: return
        if (!room.isNard || room.status!="playing") return
        if (nardServerRules) {
            sendWsJson(JSONObject().put("type","nard_shared_action").put("roomId",room.id).put("packet",packet.put("round", room.nardRound)))
        } else {
            val signal=JSONObject().put("roomId",room.id).put("kind","nard-turn").put("packet",packet)
            sendWsJson(JSONObject().put("type","webrtc_signal").put("roomId",room.id).put("signal",signal))
        }
    }

    private fun nardRoomScreen(room: GameRoom): AppScreen {
        nardMode = "net"
        return if (room.status=="playing") AppScreen.BACKGAMMON_GAME else AppScreen.BACKGAMMON
    }

    private var serverSupportsShelem = false
    private val roomRules = ShelemRoomPlay(appContext)
    private var shelemWire: JSONObject? = null
    var shelemTurnDeadline by mutableStateOf(0L)
        private set
    private var shelemClockKey = ""
    private var lastShelemResult = ""
    private var shelemOperation = 0L
    private data class FlagIntent(val match: String, val round: Int, val color: String, val raised: Boolean)
    private var roomFlagIntent: FlagIntent? = null
    var dominoLobby by mutableStateOf(false)
    private var serverSupportsDomino = false
    var savedDominoTarget: Int
        get() = prefs.getInt("pref_domino_target", 100)
        set(value) = prefs.edit().putInt("pref_domino_target", value).apply()
    var dominoState by mutableStateOf<JSONObject?>(null)
        private set
    var dominoDeadline by mutableStateOf(0L)
        private set

    internal fun receiveDominoState(packet: JSONObject) {
        val room = currentHokmRoom ?: return
        val state = packet.optJSONObject("state") ?: return
        if (!room.domino || room.id != packet.optString("roomId")) return
        dominoDeadline = android.os.SystemClock.elapsedRealtime() + packet.optLong("remaining")
        dominoState = state.put("duration", packet.optLong("duration", 15000))
        currentScreen = AppScreen.HOKM_GAME
    }

    internal fun playDomino(state: JSONObject, tile: Int, side: String, send: (JSONObject) -> Boolean) {
        val room = currentHokmRoom ?: return
        if (!room.domino || state !== dominoState || state.optInt("turn") != myHokmSeat ||
            android.os.SystemClock.elapsedRealtime() >= dominoDeadline) return
        val packet = JSONObject().put("type", "domino_action").put("roomId", room.id)
            .put("match", state.getString("match")).put("version", state.getInt("version"))
            .put("tile", tile).put("side", side)
        if (!send(packet)) showToast("حرکت ارسال نشد. اتصال میز را بررسی کنید.")
    }

    internal var matchResult by mutableStateOf<MatchResult?>(null)
    var chessLobby by mutableStateOf(false)
    private var serverSupportsChess = false
    var checkersLobby by mutableStateOf(false)
    private var serverSupportsCheckers = false
    var doozLobby by mutableStateOf(false)
    private var serverSupportsDooz = false
    var savedDoozMode: String
        get() = prefs.getString("pref_dooz_mode", "classic") ?: "classic"
        set(value) = prefs.edit().putString("pref_dooz_mode", value).apply()
    var doozState by mutableStateOf<JSONObject?>(null)
        private set
    var doozDeadline by mutableStateOf(0L)
        private set

    internal fun receiveDoozState(packet: JSONObject) {
        val room = currentHokmRoom ?: return
        val state = packet.optJSONObject("state") ?: return
        if (room.dooz != state.optString("mode") || room.id != packet.optString("roomId")) return
        doozDeadline = android.os.SystemClock.elapsedRealtime() + packet.optLong("remaining")
        doozState = state.put("duration", packet.optLong("duration", 15000))
        currentScreen = AppScreen.HOKM_GAME
    }

    internal fun sendTableAction(packet: JSONObject): Boolean = webSocket?.send(packet.toString()) == true

    internal fun playDooz(state: JSONObject, from: Int, to: Int, send: (JSONObject) -> Boolean, promotion: String? = null) {
        val room = currentHokmRoom ?: return
        if (room.dooz == null || state !== doozState || state.optInt("turn") != myHokmSeat ||
            android.os.SystemClock.elapsedRealtime() >= doozDeadline) return
        val packet = JSONObject().put("type", if (room.chess) "chess_action" else if (room.checkers) "checkers_action" else "dooz_action").put("roomId", room.id)
            .put("match", state.getString("match")).put("version", state.getInt("version"))
            .put("from", from).put("to", to)
        if (promotion != null) packet.put("promotion", promotion)
        if (!send(packet)) showToast("حرکت ارسال نشد. اتصال میز را بررسی کنید.")
    }

    var pasurLobby by mutableStateOf(false)
    private var serverSupportsPasur = false
    var pasurState by mutableStateOf<JSONObject?>(null)
        private set
    var pasurDeadline by mutableStateOf(0L)
        private set

    internal fun receivePasurState(packet: JSONObject) {
        val room = currentHokmRoom ?: return
        if (!room.pasur || room.id != packet.optString("roomId")) return
        val state = packet.optJSONObject("state") ?: return
        pasurDeadline = android.os.SystemClock.elapsedRealtime() + packet.optLong("remaining")
        pasurState = state.put("duration", packet.optLong("duration", 15000))
        currentScreen = AppScreen.HOKM_GAME
    }

    fun playPasur(state: JSONObject, card: String, take: List<String>) {
        val room = currentHokmRoom ?: return
        if (!room.pasur || state !== pasurState || !canPlayHokm || state.optInt("turn") != myHokmSeat) return
        sendWsJson(JSONObject().put("type", "pasur_action").put("roomId", room.id)
            .put("match", state.getString("match")).put("version", state.getInt("version"))
            .put("card", card).put("take", JSONArray(take)))
    }

    var menchLobby by mutableStateOf(false)
    private var serverSupportsMench = false
    var menchState by mutableStateOf<JSONObject?>(null)
        private set
    var menchDeadline by mutableStateOf(0L)
        private set

    internal fun receiveMenchState(obj: JSONObject) {
        val room = currentHokmRoom ?: return
        if (!room.mench || room.id != obj.optString("roomId")) return
        val state = obj.optJSONObject("state") ?: return
        menchDeadline = android.os.SystemClock.elapsedRealtime() + obj.optLong("remaining")
        menchState = state
        currentScreen = AppScreen.HOKM_GAME
    }

    fun menchAction(state: JSONObject, piece: Int? = null) {
        val room = currentHokmRoom ?: return
        if (!room.mench || !canPlayHokm || state !== menchState) return
        sendWsJson(JSONObject().put("type", "mench_action").put("roomId", room.id)
            .put("match", state.getString("match")).put("version", state.getInt("version"))
            .put("action", if (piece == null) "roll" else "move").put("piece", piece))
    }

    var spadesLobby by mutableStateOf(false)
    private var serverSupportsSpades = false
    var shelemLobby by mutableStateOf(false)
    var shelemState by mutableStateOf<JSONObject?>(null)
        private set
    val hokmRooms = mutableStateListOf<HokmRoomInfo>()
    var currentHokmRoom by mutableStateOf<HokmRoomInfo?>(null)
    val isLocalHokmRoom: Boolean get() = currentHokmRoom?.id?.startsWith("local-") == true
    var currentHokmGame by mutableStateOf<HokmGameState?>(null)
    var myHokmSeat by mutableIntStateOf(0)
    var isWaitingForFullHokmTable by mutableStateOf(false)
    var incomingHokmInvite by mutableStateOf<Pair<UserProfile, HokmRoomInfo>?>(null)
    var incomingHokmInvitePassword by mutableStateOf("")
    val hokmTableChat = mutableStateListOf<ChatMessage>()
    val hokmSeatBubbles = androidx.compose.runtime.mutableStateMapOf<Int, String>()
    var concessionSeats by mutableStateOf(emptySet<Int>())
        private set
    val concessionSeat: Int
        get() = concessionSeats.firstOrNull { it % 2 == myHokmSeat % 2 } ?: -1
    private var concessionId = 0
    private var localFlagReply: kotlinx.coroutines.Job? = null
    private var appActive = true
    private var hokmActionJob: kotlinx.coroutines.Job? = null

    // Persisted Room Creation Preferences (Remembered across sessions)
    var savedPasurTarget: Int
        get() = prefs.getInt("pref_pasur_target", 62)
        set(value) = prefs.edit().putInt("pref_pasur_target", value).apply()

    var savedSpadesTarget: Int
        get() = prefs.getInt("pref_spades_target", 500)
        set(value) = prefs.edit().putInt("pref_spades_target", value).apply()

    var savedHokmHandCount: Int
        get() = prefs.getInt("pref_hokm_hand_count", 7)
        set(value) = prefs.edit().putInt("pref_hokm_hand_count", value).apply()

    var savedHokmMinLevel: Int
        get() = prefs.getInt("pref_hokm_min_level", 0)
        set(value) = prefs.edit().putInt("pref_hokm_min_level", value).apply()

    var savedHokmIsPrivate: Boolean
        get() = prefs.getBoolean("pref_hokm_is_private", false)
        set(value) = prefs.edit().putBoolean("pref_hokm_is_private", value).apply()

    var savedHokmPassword: String
        get() = prefs.getString("pref_hokm_password", "") ?: ""
        set(value) = prefs.edit().putString("pref_hokm_password", value).apply()

    var savedHokmChatEnabled: Boolean
        get() = prefs.getBoolean("pref_hokm_chat_enabled", true)
        set(value) = prefs.edit().putBoolean("pref_hokm_chat_enabled", value).apply()

    var savedHokmVoiceEnabled: Boolean
        get() = prefs.getBoolean("pref_hokm_voice_enabled", true)
        set(value) = prefs.edit().putBoolean("pref_hokm_voice_enabled", value).apply()

    var savedSegaGameId: String
        get() = prefs.getString("pref_sega_game_id", "") ?: ""
        set(value) = prefs.edit().putString("pref_sega_game_id", value).apply()

    var savedSegaChatEnabled: Boolean
        get() = prefs.getBoolean("pref_sega_chat_enabled", true)
        set(value) = prefs.edit().putBoolean("pref_sega_chat_enabled", value).apply()

    var savedSegaVoiceEnabled: Boolean
        get() = prefs.getBoolean("pref_sega_voice_enabled", true)
        set(value) = prefs.edit().putBoolean("pref_sega_voice_enabled", value).apply()

    var savedSegaIsPrivate: Boolean
        get() = prefs.getBoolean("pref_sega_is_private", false)
        set(value) = prefs.edit().putBoolean("pref_sega_is_private", value).apply()

    var savedSegaPassword: String
        get() = prefs.getString("pref_sega_password", "") ?: ""
        set(value) = prefs.edit().putString("pref_sega_password", value).apply()

    // Real-time Emulator Synchronization Callbacks
    var onRemotePadInput: ((controller: Int, mask: Int) -> Unit)? = null
    var onRemoteVideoFrame: ((Long, String) -> Unit)? = null
    var onRemoteGameAudio: ((String) -> Unit)? = null
    var onLockstepPacket: ((JSONObject) -> Unit)? = null
    var onFramePresented: ((Long) -> Unit)? = null
    var onSaveRequested: ((Int) -> Unit)? = null
    var onRemoteEmuState: ((String, Boolean, Int) -> Unit)? = null

    // Voice Chat Engine
    var isVoiceActive by mutableStateOf(false)
    var isMicMuted by mutableStateOf(false)
    @Volatile private var voiceEngine: VoiceChatEngine? = null
    private var separateVoice = false

    internal data class NativeRoute(val room: String, val peer: String, val receive: (JSONObject) -> Unit)
    @Volatile internal var nativeRoute: NativeRoute? = null

    private fun closeVoice() {
        voiceEngine?.close()
        voiceEngine = null
        isVoiceActive = false
        isMicMuted = false
    }

    private fun syncVoiceRoom() {
        val socket = webSocket
        val card = currentHokmRoom
        val retro = currentRoom
        val key = when {
            !roomConnectionReady || !appActive -> null
            card != null && !isLocalHokmRoom && card.voiceEnabled -> "card:${card.id}"
            retro != null && retro.voiceEnabled && !retro.localSolo -> "retro:${retro.id}"
            else -> null
        }
        if (voiceEngine?.room == key) return
        closeVoice()
        if (key == null || socket == null) return
        val engine = VoiceChatEngine(key, scope, socket) {
            isVoiceActive = false
            showToast("میکروفون در دسترس نیست.")
        }
        voiceEngine = engine
        if (separateVoice) engine.connect(http, wsUrl, socketSession, authToken)
    }

    // The native receiver posts directly to the core worker; WebView still runs on the UI thread.
    private fun routeMedia(obj: JSONObject): Boolean {
        when (obj.optString("type")) {
            "voice_chunk" -> {
                voiceEngine?.legacyAudio(obj.optString("fromId"), obj.optString("pcmBase64"))
                return true
            }
            "webrtc_signal" -> {
                val route = nativeRoute ?: return false
                val signal = obj.optJSONObject("signal") ?: return false
                if (signal.optString("kind") != "lockstep-v1") return false
                if (signal.optString("roomId") == route.room && obj.optString("roomId", route.room) == route.room &&
                    obj.optString("fromId") == route.peer) {
                    signal.optJSONObject("packet")?.let(route.receive)
                }
                return true
            }
        }
        return false
    }

    private var restoringToken: String? = null
    private var initialStateTimeout: kotlinx.coroutines.Job? = null

    init {
        SegaColors.isDark = prefs.getBoolean("pref_is_dark_theme", true)
        if (authToken.isNotBlank()) {
            fetchMeAndConnect()
        }
    }

    var clubReachable by mutableStateOf(false)
        private set
    val canPlayHokm get() = clubReachable && (isLocalHokmRoom || roomConnectionReady)

    fun setClubConnection(online: Boolean) {
        if (clubReachable == online) return
        clubReachable = online
        if (!online) {
            hokmActionJob?.cancel()
            if (isLocalHokmRoom) leaveHokmRoomAfterRemoval()
        }
        else if (shelemWire != null) scheduleRoomShelem()
        else currentHokmGame?.let(::scheduleHokmAutomatedSteps)
    }

    fun toggleTheme() {
        val next = !SegaColors.isDark
        SegaColors.isDark = next
        prefs.edit().putBoolean("pref_is_dark_theme", next).apply()
    }

    fun notifyAppForegroundState(isActive: Boolean) {
        appActive = isActive
        syncVoiceRoom()
        if (shelemWire != null) scheduleRoomShelem()
        if (!isActive && isLocalHokmRoom) leaveHokmRoomAfterRemoval()
        if (authToken.isBlank()) return
        sendWsJson(JSONObject().apply {
            put("type", "player_app_state")
            put("isActive", isActive)
        })
    }

    fun changePassword(currentPassword: String, newPassword: String, onSuccess: () -> Unit = {}) {
        if (newPassword.trim().length < 4) {
            showToast("رمز عبور جدید باید حداقل ۴ کاراکتر باشد")
            return
        }
        isLoading = true
        scope.launch {
            val body = JSONObject().apply {
                put("currentPassword", currentPassword)
                put("newPassword", newPassword.trim())
            }
            val res = apiPost("/users/profile/change-password", body)
            isLoading = false
            if (res != null) {
                showToast(res.optString("message", "رمز عبور با موفقیت تغییر یافت 🔒"))
                onSuccess()
            }
        }
    }

    fun showToast(msg: String) {
        toastMessage = msg
    }

    private fun saveToken(token: String) {
        if (token.isEmpty() || authToken != token) ClubAlerts.signedOut(appContext)
        authToken = token
        prefs.edit().putString("jwt_token", token).apply()
    }

    fun dispose() {
        clearRoomShelem()
        roomRules.close()
        val socket = webSocket
        webSocket = null
        socket?.close(1000, "Activity closed")
        closeVoice()
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    fun logout() {
        cancelCartridge()
        clearRoomShelem()
        initialStateTimeout?.cancel()
        roomConnectionReady = false
        closeVoice()
        webSocket?.close(1000, "Logout")
        webSocket = null
        saveToken("")
        currentUser = null
        currentRoom = null
        currentScreen = AppScreen.AUTH
    }

    fun handleDeepLinkToken(token: String) {
        if (token.isNotBlank()) {
            saveToken(token)
            fetchMeAndConnect()
        }
    }

    private fun resolvePostAuthScreen(user: UserProfile): AppScreen {
        val localCompleted = prefs.getBoolean("profile_completed_${user.id}", false)
        return if (user.profileCompleted || localCompleted) {
            AppScreen.CONSOLE_HUB
        } else {
            AppScreen.PROFILE_ONBOARDING
        }
    }

    fun retrySession() {
        if (authToken.isBlank()) return
        if (currentUser == null) fetchMeAndConnect()
        else if (!roomConnectionReady) connectWebSocket()
    }

    fun fetchMeAndConnect() {
        val token = authToken
        if (token.isBlank() || restoringToken == token) return
        restoringToken = token
        scope.launch {
            try {
                val res = apiGet("/auth/me")
                if (authToken != token || res == null || !res.has("user")) return@launch
                val u = parseUser(res.getJSONObject("user"))
                currentUser = u
                parseBlockedIds(res.getJSONObject("user"))
                currentScreen = resolvePostAuthScreen(u)
                connectWebSocket()
                fetchFriends()
            } finally {
                if (restoringToken == token) restoringToken = null
            }
        }
    }

    fun loginWithEmail(email: String, pass: String) {
        if (email.isBlank() || pass.isBlank()) {
            showToast("لطفا ایمیل/نام کاربری و رمز عبور را وارد کنید")
            return
        }
        isLoading = true
        scope.launch {
            val body = JSONObject().apply {
                put("email", email.trim())
                put("password", pass)
            }
            val res = apiPost("/auth/login", body)
            isLoading = false
            if (res != null && res.has("token")) {
                saveToken(res.getString("token"))
                val u = parseUser(res.getJSONObject("user"))
                currentUser = u
                parseBlockedIds(res.getJSONObject("user"))
                currentScreen = resolvePostAuthScreen(u)
                connectWebSocket()
                fetchFriends()
            }
        }
    }

    fun registerWithEmail(email: String, username: String, displayName: String, pass: String) {
        if (email.isBlank() || username.isBlank() || pass.isBlank()) {
            showToast("لطفا همه فیلدها را کامل کنید")
            return
        }
        isLoading = true
        scope.launch {
            val body = JSONObject().apply {
                put("email", email.trim())
                put("username", username.trim())
                put("displayName", displayName.ifBlank { username }.trim())
                put("password", pass)
            }
            val res = apiPost("/auth/register", body)
            isLoading = false
            if (res != null && res.has("token")) {
                saveToken(res.getString("token"))
                val u = parseUser(res.getJSONObject("user"))
                currentUser = u
                showToast(res.optString("message", "ثبت‌نام انجام شد! اطلاعات اولیه پروفایل خود را تکمیل کنید."))
                currentScreen = AppScreen.PROFILE_ONBOARDING
                connectWebSocket()
            }
        }
    }

    fun loginWithGoogleNative(idToken: String?, googleId: String?, email: String?, displayName: String?, photoUrl: String?) {
        isLoading = true
        scope.launch {
            val body = JSONObject().apply {
                if (!idToken.isNullOrBlank()) put("idToken", idToken)
                if (!googleId.isNullOrBlank()) put("googleId", googleId)
                if (!email.isNullOrBlank()) put("email", email)
                if (!displayName.isNullOrBlank()) put("displayName", displayName)
                if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl)
            }
            val res = apiPost("/auth/google", body)
            isLoading = false
            if (res != null && res.has("token")) {
                saveToken(res.getString("token"))
                val u = parseUser(res.getJSONObject("user"))
                currentUser = u
                parseBlockedIds(res.getJSONObject("user"))
                showToast("ورود سریع با گوگل انجام شد ✨")
                currentScreen = resolvePostAuthScreen(u)
                connectWebSocket()
                fetchFriends()
            }
        }
    }

    fun saveUserProfile(
        username: String,
        displayName: String,
        age: Int,
        gender: String,
        photoUrl: String,
        onComplete: () -> Unit = {}
    ) {
        val cleanUser = username.trim()
        val cleanName = displayName.trim().ifBlank { cleanUser }
        if (cleanUser.length < 2) {
            showToast("نام کاربری باید حداقل ۲ حرف باشد")
            return
        }
        if (age < 4 || age > 120) {
            showToast("لطفاً سن معتبر (بین ۴ تا ۱۲۰ سال) وارد کنید")
            return
        }
        if (gender.isBlank()) {
            showToast("لطفاً جنسیت خود را انتخاب کنید")
            return
        }
        isLoading = true
        scope.launch {
            val body = JSONObject().apply {
                put("username", cleanUser)
                put("displayName", cleanName)
                put("age", age)
                put("gender", gender)
                put("photoUrl", photoUrl)
            }
            val res = apiPost("/users/profile/update", body)
            isLoading = false
            if (res != null && res.has("user")) {
                val updated = parseUser(res.getJSONObject("user"))
                currentUser = updated
                prefs.edit().putBoolean("profile_completed_${updated.id}", true).apply()
                showToast(res.optString("message", "اطلاعات پروفایل با موفقیت ذخیره شد ✅"))
                showEditProfileModal = false
                if (currentScreen == AppScreen.PROFILE_ONBOARDING) {
                    currentScreen = AppScreen.CONSOLE_HUB
                }
                if (webSocket == null) {
                    connectWebSocket()
                }
                onComplete()
            }
        }
    }

    fun resendVerificationEmail() {
        scope.launch {
            val res = apiPost("/auth/resend-verification", JSONObject())
            if (res != null) {
                showToast(res.optString("message", "ایمیل فعال‌سازی مجدداً ارسال شد"))
            }
        }
    }

    fun verifyOtpCode(code: String) {
        scope.launch {
            val body = JSONObject().apply { put("otpCode", code.trim()) }
            val res = apiPost("/auth/verify-otp", body)
            if (res != null && res.has("user")) {
                currentUser = parseUser(res.getJSONObject("user"))
                showToast("ایمیل شما با موفقیت تایید شد ✅")
            }
        }
    }

    // ─── PROFILE, FRIENDS & BLOCK ───────────────────────────────────────────────

    fun openAlert(id: String) {
        if (!id.matches(Regex("[a-f0-9]{24}"))) return
        scope.launch {
            val alert = apiGet("/alerts/$id") ?: return@launch
            when (alert.optString("type")) {
                "private_chat_message" -> alert.optJSONObject("fromUser")?.let { showFriendsModal = true; openPrivateChat(parseUser(it)) }
                "friend_request" -> { activePrivateChatFriend = null; fetchFriends(); showFriendsModal = true }
                "room_invitation", "hokm_room_invitation" -> handleWsMessage(alert)
            }
        }
    }

    fun openUserProfile(userId: String) {
        scope.launch {
            val res = apiGet("/users/$userId/profile")
            if (res != null && res.has("profile")) {
                selectedProfile = parseUser(res.getJSONObject("profile"))
            }
        }
    }

    fun sendFriendRequest(targetId: String) {
        scope.launch {
            val res = apiPost("/users/$targetId/friend-request", JSONObject())
            if (res != null) {
                showToast(res.optString("message", "درخواست دوستی ارسال شد"))
                openUserProfile(targetId)
                fetchFriends()
            }
        }
    }

    fun acceptFriendRequest(targetId: String) {
        scope.launch {
            val res = apiPost("/users/$targetId/accept-friend", JSONObject())
            if (res != null) {
                showToast(res.optString("message", "درخواست دوستی تایید شد"))
                fetchFriends()
            }
        }
    }

    fun removeFriend(targetId: String) {
        scope.launch {
            val res = apiPost("/users/$targetId/remove-friend", JSONObject())
            if (res != null) {
                showToast(res.optString("message", "کاربر از لیست دوستان حذف شد"))
                if (activePrivateChatFriend?.id == targetId) {
                    activePrivateChatFriend = null
                }
                fetchFriends()
            }
        }
    }

    fun openPrivateChat(friend: UserProfile) {
        activePrivateChatFriend = friend
        privateChatMessages.clear()
        scope.launch {
            val res = apiGet("/users/${friend.id}/private-messages")
            val arr = res?.optJSONArray("messages") ?: JSONArray()
            privateChatMessages.clear()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                privateChatMessages.add(
                    ChatMessage(
                        id = m.optString("id"),
                        senderId = m.optString("senderId"),
                        senderName = m.optString("senderName"),
                        senderPhotoUrl = m.optString("senderPhotoUrl"),
                        avatarColor = m.optString("avatarColor", "#2563EB"),
                        text = m.optString("text"),
                        timestamp = m.optLong("timestamp")
                    )
                )
            }
        }
    }

    fun sendPrivateChat(targetUserId: String, text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        sendWsJson(JSONObject().apply {
            put("type", "private_chat")
            put("targetUserId", targetUserId)
            put("text", clean)
        })
    }

    fun toggleBlockUser(targetId: String) {
        scope.launch {
            val res = apiPost("/users/$targetId/block", JSONObject())
            if (res != null) {
                showToast(res.optString("message", "وضعیت مسدودسازی تغییر کرد"))
                val arr = res.optJSONArray("blockedUsers")
                if (arr != null) {
                    blockedUserIds.clear()
                    for (i in 0 until arr.length()) {
                        blockedUserIds.add(arr.getString(i))
                    }
                }
                openUserProfile(targetId)
                fetchFriends()
            }
        }
    }

    fun fetchFriends() {
        scope.launch {
            val res = apiGet("/users/friends/list")
            if (res != null) {
                friendsList.clear()
                val fArr = res.optJSONArray("friends") ?: JSONArray()
                for (i in 0 until fArr.length()) {
                    friendsList.add(parseUser(fArr.getJSONObject(i)))
                }
                friendRequests.clear()
                val rArr = res.optJSONArray("requests") ?: JSONArray()
                for (i in 0 until rArr.length()) {
                    friendRequests.add(parseUser(rArr.getJSONObject(i)))
                }
            }
        }
    }

    // ─── WEBSOCKET REALTIME LOBBY & ROOMS ───────────────────────────────────────

    private var socketSession = ""
    private var lostSession = ""

    fun onClubNetworkLost(network: android.net.Network) {
        if (network != sessionNetwork) return
        lostSession = socketSession
        sessionNetwork = null
        initialStateTimeout?.cancel()
        val previous = webSocket
        webSocket = null
        previous?.cancel()
        roomConnectionReady = false
        closeVoice()
        if (isLocalHokmRoom) leaveHokmRoomAfterRemoval()
    }

    fun connectWebSocket() {
        soloAfterLeaving = null
        initialStateTimeout?.cancel()
        roomConnectionReady = false
        closeVoice()
        val previousWs = webSocket
        webSocket = null
        try {
            previousWs?.close(1000, "Replacing connection")
        } catch (_: Exception) {}

        if (authToken.isBlank()) return
        socketSession = java.util.UUID.randomUUID().toString()
        val req = Request.Builder()
            .url("$wsUrl?session=$socketSession&voiceV=1&lost=$lostSession&token=$authToken&appActive=$appActive&nard=2&domino=1&chess=1&rematch=1&checkers=1&dooz=1&pasur=1&mench=1&spades=1&shelem=1&nintendo=${if (SegaCore.available) 1 else 0}")
            .build()

        sessionNetwork = appContext.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork
        val socket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(ws: WebSocket, text: String) {
                val message = try { JSONObject(text) } catch (_: Exception) { return }
                if (ws !== this@SegaAppController.webSocket || routeMedia(message)) return
                scope.launch {
                    if (ws !== this@SegaAppController.webSocket) return@launch
                    handleWsMessage(message)
                    syncVoiceRoom()
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                scope.launch {
                    if (ws !== this@SegaAppController.webSocket) return@launch
                    initialStateTimeout?.cancel()
                    roomConnectionReady = false
                    closeVoice()
                    if (code == 4001) { logout(); return@launch }
                    kotlinx.coroutines.delay(3000)
                    if (ws === this@SegaAppController.webSocket && authToken.isNotBlank()) connectWebSocket()
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                // Ignore failure events from old/closed sockets so they NEVER cancel the active socket!
                scope.launch {
                    if (ws !== this@SegaAppController.webSocket) return@launch
                    initialStateTimeout?.cancel()
                    roomConnectionReady = false
                    closeVoice()
                    kotlinx.coroutines.delay(3000)
                    if (ws === this@SegaAppController.webSocket && authToken.isNotBlank()) {
                        connectWebSocket()
                    }
                }
            }
        })
        webSocket = socket
        initialStateTimeout = scope.launch {
            kotlinx.coroutines.delay(12000)
            if (webSocket === socket && !roomConnectionReady && authToken.isNotBlank()) {
                socket.cancel()
                connectWebSocket()
            }
        }
    }

    internal var sessionNetwork: android.net.Network? = null
        private set
    var roomConnectionReady by mutableStateOf(false)
        private set
    private val segaPeerMessages = setOf("remote_pad_input", "audio_frame", "video_frame", "emu_state", "webrtc_signal")

    internal fun handleWsMessage(obj: JSONObject) {
        if (obj.has("roomId") && obj.optString("roomId") != currentRoom?.id &&
            obj.optString("type") in segaPeerMessages) return
        when (obj.optString("type")) {
            "init_state" -> {
                lostSession = ""
                initialStateTimeout?.cancel()
                separateVoice = obj.optInt("voiceChannel") == 1
                nardServerRules = obj.optInt("nardRoomVersion") >= 1
                serverSupportsShelem = obj.optInt("shelemTableVersion") >= 2
                roomConnectionReady = true
                obj.optJSONObject("user")?.let { user ->
                    if (user.has("hokmPoints")) currentUser = currentUser?.copy(hokmPoints = user.optInt("hokmPoints"))
                }
                ClubAlerts.signedIn(appContext, obj.optJSONObject("user")?.optString("id").orEmpty())
                gamesCatalog.clear()
                parseRetroCatalog(obj)?.let { gamesCatalog.addAll(it) }
                updateRoomsAndUsers(obj)
                val userId = obj.optJSONObject("user")?.optString("id") ?: currentUser?.id
                val seatedRoom = activeRooms.firstOrNull {
                    userId != null && (it.seat1?.id == userId || it.seat2?.id == userId)
                }
                if (seatedRoom != null && obj.optJSONObject("activeHokmRoom") == null) {
                    currentRoom = seatedRoom
                    if (!seatedRoom.isNard) retroConsole=seatedRoom.game.console
                    myController = if (seatedRoom.hostId == userId) 1 else 2
                    currentScreen = if (seatedRoom.isNard) nardRoomScreen(seatedRoom) else if (seatedRoom.status == "playing") AppScreen.IN_GAME else AppScreen.ROOM_LOBBY
                } else if (seatedRoom == null && currentRoom?.isNard == true) {
                    toggleVoiceChat(false)
                    currentRoom = null
                    currentScreen = AppScreen.BACKGAMMON
                } else if (seatedRoom == null && (currentScreen == AppScreen.IN_GAME || currentScreen == AppScreen.ROOM_LOBBY)) {
                    closeVoice()
                    currentRoom = null
                    currentScreen = AppScreen.SEGA_LOBBY
                }
                val cArr = obj.optJSONArray("publicChat") ?: JSONArray()
                publicChat.clear()
                for (i in 0 until cArr.length()) {
                    publicChat.add(parseChatMessage(cArr.getJSONObject(i)))
                }
                // Automatically restore player to their exact seat if they were in an open Hokm room/game!
                val activeHokmObj = obj.optJSONObject("activeHokmRoom")
                if (activeHokmObj != null) {
                    concessionSeats = emptySet()
                    val restoredRoom = parseHokmRoom(activeHokmObj)
                    selectCardLobby(restoredRoom)
                    currentHokmRoom = restoredRoom
                    myHokmSeat = obj.optInt("myHokmSeat", 0).coerceIn(0, 3)
                    val activeGameObj = obj.optJSONObject("activeHokmGameState")
                    if (activeGameObj != null && restoredRoom.status == "playing") {
                        if (receiveRoomShelem(activeGameObj)) return
                        val gs = HokmGameState.fromJson(activeGameObj)
                        currentHokmGame = gs
                        currentScreen = AppScreen.HOKM_GAME
                        scheduleHokmAutomatedSteps(gs)
                    } else {
                        enterHokmWaitingRoom(restoredRoom)
                    }
                } else if (currentHokmRoom != null && !isLocalHokmRoom) {
                    leaveHokmRoomAfterRemoval()
                }
            }
            "lobby_update" -> {
                updateRoomsAndUsers(obj)
            }
            "public_chat_message" -> {
                val msgObj = obj.optJSONObject("message") ?: return
                val chat = parseChatMessage(msgObj)
                if (!blockedUserIds.contains(chat.senderId)) {
                    publicChat.add(chat)
                }
            }
            "room_joined" -> {
                val rObj = obj.optJSONObject("room") ?: return
                currentRoom = parseRoom(rObj)
                myController = obj.optInt("myController", 1)
                roomChat.clear()
                val joined=currentRoom ?: return
                if (joined.isNard) hokmSeatBubbles.clear()
                if (!joined.isNard) rememberCartridge(joined.game)
                if (!joined.isNard) retroConsole=joined.game.console
                currentScreen = if (joined.isNard) nardRoomScreen(joined) else AppScreen.ROOM_LOBBY
            }
            "room_updated" -> {
                val rObj = obj.optJSONObject("room") ?: return
                currentRoom = parseRoom(rObj)
                myController = if (currentRoom?.hostId == currentUser?.id) 1 else 2
                currentRoom?.takeIf { it.isNard }?.let { currentScreen=nardRoomScreen(it) }
                if (currentScreen == AppScreen.IN_GAME && currentRoom?.status != "playing") currentScreen = AppScreen.ROOM_LOBBY
                val notice = obj.optString("notice", "")
                if (currentRoom?.isNard == true && (obj.has("matchWinner") || obj.optBoolean("matchDraw"))) {
                    val win = if (obj.optBoolean("matchDraw")) null else obj.optString("matchWinner") == currentUser?.id
                    matchResult = MatchResult("تخته‌نرد", win, notice, if (win == null) "پایان توافقی" else null)
                } else if (notice.isNotBlank()) showToast(notice)
            }
            "room_left" -> {
                val soloRoom = soloAfterLeaving
                soloAfterLeaving = null
                closeVoice()
                val wasNard=currentRoom?.isNard == true
                val startSolo = soloRoom != null && soloRoom.id == currentRoom?.id &&
                    currentScreen == AppScreen.ROOM_LOBBY && currentRoom?.seat2 == null
                currentRoom = null
                currentScreen = if (wasNard) AppScreen.BACKGAMMON else AppScreen.SEGA_LOBBY
                if (startSolo && soloRoom != null) startLocalSolo(soloRoom.game)
            }
            "room_closed" -> {
                soloAfterLeaving = null
                closeVoice()
                val wasNard=currentRoom?.isNard == true
                currentRoom = null
                showToast(obj.optString("message", "میز بازی بسته شد"))
                currentScreen = if (wasNard) AppScreen.BACKGAMMON else AppScreen.SEGA_LOBBY
            }
            "room_invitation" -> {
                val fromUser = parseUser(obj.getJSONObject("fromUser"))
                val room = parseRoom(obj.getJSONObject("room"))
                incomingInvitePassword = obj.optString("password", "")
                incomingRoomInvite = Pair(fromUser, room)
            }
            "club_alert" -> obj.optJSONObject("alert")?.let { ClubAlerts.show(appContext, it) }
            "friend_request" -> {
                val fromUser = parseUser(obj.getJSONObject("fromUser"))
                showToast("درخواست دوستی جدید از ${fromUser.displayName} 🤝")
                fetchFriends()
            }
            "game_started" -> {
                val rObj = obj.optJSONObject("room")
                if (rObj != null) currentRoom = parseRoom(rObj)
                val started=currentRoom ?: return
                if (started.isNard) nardFreshRoom=started.id
                currentScreen = if (started.isNard) nardRoomScreen(started) else AppScreen.IN_GAME
            }
            "room_chat_message" -> {
                val mObj = obj.optJSONObject("message") ?: return
                if (currentRoom?.isNard == true) {
                    val index = if (mObj.optString("senderId") == currentRoom?.seat1?.id) 0 else 1
                    showHokmSeatBubble(index, mObj.optString("text"))
                }
                roomChat.add(
                    ChatMessage(
                        id = mObj.optString("id"),
                        senderId = mObj.optString("senderId"),
                        senderName = mObj.optString("senderName"),
                        controller = mObj.optInt("controller", 1),
                        text = mObj.optString("text"),
                        timestamp = mObj.optLong("timestamp")
                    )
                )
            }
            "remote_pad_input" -> {
                if (myController == 1 && obj.optInt("controller") == 2) {
                    onRemotePadInput?.invoke(2, obj.optInt("mask") and 0xfff)
                }
            }
            "video_frame" -> if (myController == 2) {
                val frame = obj.optLong("frame", -1)
                val data = obj.optString("jpegBase64")
                if (frame >= 0 && data.isNotEmpty()) onRemoteVideoFrame?.invoke(frame, data)
            }
            "audio_frame" -> if (myController == 2) onRemoteGameAudio?.invoke(obj.optString("pcmBase64"))
            "webrtc_signal" -> {
                val signal = obj.optJSONObject("signal") ?: return
                val room = currentRoom ?: return
                if (signal.optString("roomId") != room.id) return
                val peerId = if (myController == 1) room.seat2?.id else room.seat1?.id
                if (obj.optString("fromId") != peerId) return
                if (room.isNard && signal.optString("kind")=="nard-turn" && !nardServerRules) {
                    signal.optJSONObject("packet")?.let { onNardPacket?.invoke(it) }; return
                }
                if (signal.optString("kind") == "lockstep-v1") {
                    signal.optJSONObject("packet")?.let { onLockstepPacket?.invoke(it) }
                    return
                }
                if (myController != 1) return
                when (signal.optString("kind")) {
                    "presented" -> onFramePresented?.invoke(signal.optLong("frame"))
                    "save" -> onSaveRequested?.invoke(signal.optInt("slot").coerceIn(1, 3))
                }
            }
            "emu_state" -> {
                val data = obj.optString("stateBase64")
                if (data.isNotEmpty()) onRemoteEmuState?.invoke(data, obj.optBoolean("isManualLoad"), obj.optInt("slot", 1))
            }
            "nard_shared_state" -> if (currentRoom?.isNard == true && currentRoom?.id==obj.optString("roomId")) {
                obj.optJSONObject("packet")?.let { onNardPacket?.invoke(it) }
            }
            "domino_state" -> receiveDominoState(obj)
            "chess_state", "checkers_state", "dooz_state" -> receiveDoozState(obj)
            "pasur_state" -> receivePasurState(obj)
            "mench_state" -> receiveMenchState(obj)
            "shelem_state" -> {
                val r = parseHokmRoom(obj.optJSONObject("room") ?: return)
                if (r.id != currentHokmRoom?.id) return
                currentHokmRoom = r
                shelemLobby = true
                myHokmSeat = obj.optInt("mySeat")
                presentShelem(obj.optJSONObject("state") ?: return)
            }
            "hokm_room_joined" -> {
                val rObj = obj.optJSONObject("room") ?: return
                currentHokmRoom = parseHokmRoom(rObj).also { selectCardLobby(it) }
                myHokmSeat = obj.optInt("mySeat", 0)
                concessionSeats = emptySet()
                hokmTableChat.clear()
                hokmSeatBubbles.clear()
                val gObj = obj.optJSONObject("gameState")
                if (gObj != null) {
                    if (receiveRoomShelem(gObj)) return
                    val gs = HokmGameState.fromJson(gObj)
                    currentHokmGame = gs
                    currentScreen = AppScreen.HOKM_GAME
                    scheduleHokmAutomatedSteps(gs)
                } else {
                    enterHokmWaitingRoom(currentHokmRoom ?: return)
                    if (obj.optBoolean("quickStart")) startHokmMultiplayerGame()
                }
            }
            "hokm_room_updated" -> {
                val rObj = obj.optJSONObject("room") ?: return
                val updatedRoom = parseHokmRoom(rObj)
                if (updatedRoom.id != currentHokmRoom?.id) return
                if (updatedRoom.status == "waiting") enterHokmWaitingRoom(updatedRoom)
                else currentHokmRoom = updatedRoom
                val notice = obj.optString("notice", "")
                if (notice.isNotBlank()) showToast(notice)
            }
            "hokm_room_invitation" -> {
                val fromUser = parseUser(obj.getJSONObject("fromUser"))
                val room = parseHokmRoom(obj.getJSONObject("room"))
                incomingHokmInvitePassword = obj.optString("password", "")
                incomingHokmInvite = Pair(fromUser, room)
            }
            "private_chat_message" -> {
                val mObj = obj.optJSONObject("message") ?: return
                val senderId = mObj.optString("senderId")
                val targetId = mObj.optString("targetUserId")
                val msg = ChatMessage(
                    id = mObj.optString("id"),
                    senderId = senderId,
                    senderName = mObj.optString("senderName"),
                    senderPhotoUrl = mObj.optString("senderPhotoUrl"),
                    avatarColor = mObj.optString("avatarColor", "#2563EB"),
                    text = mObj.optString("text"),
                    timestamp = mObj.optLong("timestamp")
                )
                val activeFriendId = activePrivateChatFriend?.id
                if (activeFriendId != null && (senderId == activeFriendId || targetId == activeFriendId)) {
                    privateChatMessages.add(msg)
                } else if (senderId != currentUser?.id) {
                    showToast("💬 پیام جدید از ${msg.senderName}: ${msg.text}")
                }
            }
            "hokm_points" -> {
                currentUser = currentUser?.copy(hokmPoints = obj.optInt("points"))
            }
            "hokm_room_left" -> {
                leaveHokmRoomAfterRemoval()
            }
            "hokm_room_closed" -> {
                leaveHokmRoomAfterRemoval()
                showToast(obj.optString("message", "میز حکم بسته شد"))
            }
            "hokm_game_started" -> {
                concessionSeats = emptySet()
                val rObj = obj.optJSONObject("room")
                if (rObj != null) currentHokmRoom = parseHokmRoom(rObj)
                val gObj = obj.optJSONObject("gameState")
                if (gObj != null) {
                    if (receiveRoomShelem(gObj)) return
                    val gs = HokmGameState.fromJson(gObj)
                    currentHokmGame = gs
                    currentScreen = AppScreen.HOKM_GAME
                    scheduleHokmAutomatedSteps(gs)
                }
            }
            "hokm_state_sync" -> {
                val gObj = obj.optJSONObject("gameState") ?: return
                if (receiveRoomShelem(gObj)) return
                val gs = HokmGameState.fromJson(gObj)
                val active = currentHokmGame ?: return
                if (gs.roomId != active.roomId || gs.matchId != active.matchId) return
                if (gs.handsPlayed != active.handsPlayed || gs.phase !in listOf(HokmPhase.SELECTING_TRUMP, HokmPhase.PLAYING, HokmPhase.TRICK_COMPLETE)) concessionSeats = emptySet()
                currentHokmGame = gs
                scheduleHokmAutomatedSteps(gs)
            }
            "hokm_hand_offer" -> {
                val g = currentHokmGame ?: return
                if (obj.optString("roomId") != g.roomId || obj.optString("matchId") != g.matchId ||
                    obj.optInt("hand", -1) != g.handsPlayed || g.phase !in listOf(HokmPhase.SELECTING_TRUMP, HokmPhase.PLAYING, HokmPhase.TRICK_COMPLETE)) return
                val flags = obj.optJSONArray("flagSeats")
                concessionSeats = if (flags == null) setOf(obj.optInt("seat", -1)).filter { it in 0..3 }.toSet()
                else (0 until flags.length()).map { flags.optInt(it, -1) }.filter { it in 0..3 }.toSet()
                concessionId = obj.optInt("offerId")
            }
            "hokm_table_chat_message" -> {
                val mObj = obj.optJSONObject("message") ?: return
                val seatIdx = mObj.optInt("controller", 0)
                val msg = ChatMessage(
                    id = mObj.optString("id"),
                    senderId = mObj.optString("senderId"),
                    senderName = mObj.optString("senderName"),
                    senderPhotoUrl = mObj.optString("senderPhotoUrl"),
                    avatarColor = mObj.optString("avatarColor", "#2563EB"),
                    controller = seatIdx,
                    text = mObj.optString("text"),
                    timestamp = mObj.optLong("timestamp")
                )
                hokmTableChat.add(msg)
                if (currentHokmGame == null) showHokmSeatBubble(seatIdx, msg.text)
            }
            "toast" -> {
                showToast(obj.optString("message"))
            }
            "error" -> {
                showToast(obj.optString("message"))
            }
        }
    }

    private fun updateRoomsAndUsers(obj: JSONObject) {
        val rArr = obj.optJSONArray("rooms")
        if (rArr != null) {
            activeRooms.clear()
            for (i in 0 until rArr.length()) {
                activeRooms.add(parseRoom(rArr.getJSONObject(i)))
            }
        }
        val hkArr = obj.optJSONArray("hokmRooms")
        if (hkArr != null) {
            hokmRooms.clear()
            serverSupportsDomino = obj.has("dominoRooms")
            obj.optJSONArray("dominoRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            serverSupportsChess = obj.has("chessRooms")
            obj.optJSONArray("chessRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            serverSupportsCheckers = obj.has("checkersRooms")
            obj.optJSONArray("checkersRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            serverSupportsDooz = obj.has("doozRooms")
            obj.optJSONArray("doozRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            serverSupportsPasur = obj.has("pasurRooms")
            obj.optJSONArray("pasurRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            serverSupportsMench = obj.has("menchRooms")
            obj.optJSONArray("menchRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            serverSupportsSpades = obj.has("spadesRooms")
            obj.optJSONArray("spadesRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            obj.optJSONArray("shelemRooms")?.let { tables ->
                for (i in 0 until tables.length()) hokmRooms.add(parseHokmRoom(tables.getJSONObject(i)))
            }
            for (i in 0 until hkArr.length()) {
                hokmRooms.add(parseHokmRoom(hkArr.getJSONObject(i)))
            }
        }
        val uArr = obj.optJSONArray("onlineUsers")
        if (uArr != null) {
            onlineUsers.clear()
            for (i in 0 until uArr.length()) {
                onlineUsers.add(parseUser(uArr.getJSONObject(i)))
            }
        }
    }

    private fun parseHokmRoom(o: JSONObject): HokmRoomInfo {
        val sArr = o.optJSONArray("seats") ?: JSONArray()
        val dooz = if (o.optBoolean("chess")) "chess" else if (o.optBoolean("checkers")) "checkers" else o.optString("dooz").takeIf { it == "classic" || it == "nine" }
        val domino = o.optBoolean("domino")
        val seats = MutableList(if (domino || dooz != null || o.optBoolean("pasur")) 2 else 4) { HokmPlayerSlot(seatIndex = it) }
        for (i in 0 until sArr.length()) {
            val s = HokmPlayerSlot.fromJson(sArr.getJSONObject(i))
            if (s.seatIndex in seats.indices) seats[s.seatIndex] = s
        }
        val rawName = o.optString("name", "میز حکم")
        val label = if (!domino && dooz == null && !o.optBoolean("pasur") && !o.optBoolean("mench") && !o.optBoolean("spades") && o.optJSONObject("shelemRules") == null) ShelemRoomLabel.parse(rawName) else null
        return HokmRoomInfo(
            id = o.optString("id"),
            name = label?.name ?: rawName,
            hostId = o.optString("hostId"),
            targetScore = label?.target ?: o.optInt("targetScore", 7),
            minLevel = o.optInt("minLevel", 0),
            isPrivate = o.optBoolean("isPrivate", false),
            chatEnabled = o.optBoolean("chatEnabled", true),
            voiceEnabled = o.optBoolean("voiceEnabled", true),
            status = o.optString("status", "waiting"),
            seats = seats,
            domino = domino,
            dooz = dooz,
            pasur = o.optBoolean("pasur"),
            mench = o.optBoolean("mench"),
            spades = o.optBoolean("spades"),
            usesRoomShelem = label != null,
            shelem = label?.rules ?: o.optJSONObject("shelemRules")?.let { ShelemRules(it.optBoolean("jokers"), it.optBoolean("aerial"), it.optBoolean("threePass")) },
            teamScore = List(2) { o.optJSONArray("teamScore")?.optInt(it) ?: 0 }
        )
    }

    // ─── SHAHSARA HOKM ROOMS & GAMEPLAY ACTIONS ─────────────────────────────────

    fun createHokmRoom(
        roomName: String,
        targetScore: Int,
        minLevel: Int,
        isPrivate: Boolean,
        password: String,
        chatEnabled: Boolean,
        voiceEnabled: Boolean,
        shelem: ShelemRules? = null,
        doozMode: String = "classic"
    ) {
        if (dominoLobby && !serverSupportsDomino) {
            showToast("برای ساخت میز دومینو، سرور باشگاه باید به‌روز شود.")
            return
        }
        if (chessLobby && !serverSupportsChess) {
            showToast("برای ساخت میز شطرنج، سرور باشگاه باید به‌روز شود.")
            return
        }
        if (checkersLobby && !serverSupportsCheckers) {
            showToast("برای ساخت میز چکرز، سرور باشگاه باید به‌روز شود.")
            return
        }
        if (doozLobby && !serverSupportsDooz) {
            showToast("برای ساخت میز دوز، سرور باشگاه باید به‌روز شود.")
            return
        }
        if (pasurLobby && !serverSupportsPasur) {
            showToast("برای ساخت میز یازده، سرور باشگاه باید به‌روز شود.")
            return
        }
        if (menchLobby && !serverSupportsMench) {
            showToast("برای ساخت میز منچ، سرور باشگاه باید به‌روز شود.")
            return
        }
        if (spadesLobby && !serverSupportsSpades) {
            showToast("برای ساخت میز اسپیدز، سرور باشگاه باید به‌روز شود.")
            return
        }
        val roomLabel = if (shelem != null && !serverSupportsShelem) {
            ShelemRoomLabel(targetScore, shelem, roomName.trim().ifEmpty { "میز شلم" }).encode()
        } else roomName
        // Persist user's room creation settings for next time
        if (dominoLobby) savedDominoTarget = targetScore
        else if (doozLobby) savedDoozMode = doozMode
        else if (pasurLobby) savedPasurTarget = targetScore
        else if (spadesLobby) savedSpadesTarget = targetScore
        else if (!chessLobby && !checkersLobby && !pasurLobby && !menchLobby && shelem == null) savedHokmHandCount = targetScore
        savedHokmMinLevel = minLevel
        savedHokmIsPrivate = isPrivate
        savedHokmPassword = password
        savedHokmChatEnabled = chatEnabled
        savedHokmVoiceEnabled = voiceEnabled
        isWaitingForFullHokmTable = false

        sendWsJson(JSONObject().apply {
            put("type", "create_hokm_room")
            if (dominoLobby) put("gameType", "domino")
            if (chessLobby) put("gameType", "chess")
            if (checkersLobby) put("gameType", "checkers")
            if (doozLobby) put("gameType", "dooz").put("mode", doozMode)
            if (pasurLobby) put("gameType", "pasur").put("pasurTarget", targetScore)
            if (menchLobby) put("gameType", "mench")
            if (spadesLobby) put("gameType", "spades")
            if (shelem != null && serverSupportsShelem) {
                put("gameType", "shelem")
                put("jokers", shelem.jokers)
                put("aerial", shelem.aerial)
                put("threePass", shelem.threePass)
            }
            put("roomName", roomLabel)
            put("targetScore", targetScore)
            put("minLevel", minLevel)
            put("password", if (isPrivate) password else "")
            put("chatEnabled", chatEnabled)
            put("voiceEnabled", voiceEnabled)
        })
    }

    fun kickHokmPlayer(targetUserId: String) {
        if (targetUserId.isBlank()) return
        sendWsJson(JSONObject().apply {
            put("type", "kick_hokm_player")
            put("targetUserId", targetUserId)
        })
    }

    fun inviteFriendToHokmRoom(friendUserId: String) {
        if (friendUserId.isBlank()) return
        sendWsJson(JSONObject().apply {
            put("type", "invite_friend_hokm")
            put("targetUserId", friendUserId)
        })
    }

    fun joinHokmRoom(roomId: String, password: String = "", preferredSeat: Int = -1) {
        if (roomId.startsWith("HK") && activeRooms.none { it.id == roomId && it.isNard }) {
            sendWsJson(JSONObject().apply {
                put("type", "join_hokm_room")
                put("roomId", roomId)
                put("password", password)
                put("preferredSeat", preferredSeat)
            })
        } else {
            joinRoom(roomId, password)
        }
    }

    fun switchHokmSeat(targetSeat: Int) {
        sendWsJson(JSONObject().apply {
            put("type", "switch_hokm_seat")
            put("targetSeat", targetSeat)
        })
    }

    fun toggleWhiteFlag() {
        val game = currentHokmGame ?: return
        if (game.phase !in listOf(HokmPhase.SELECTING_TRUMP, HokmPhase.PLAYING, HokmPhase.TRICK_COMPLETE)) return
        val seat = myHokmSeat
        val action = when (concessionSeat) {
            seat -> "cancel"
            HokmGameState.partnerOf(seat) -> "accept"
            else -> "offer"
        }
        if (isLocalHokmRoom) {
            localFlagReply?.cancel()
            concessionSeats = if (action == "cancel") emptySet() else setOf(seat)
            if (action == "offer" && game.players[HokmGameState.partnerOf(seat)].isBot) {
                localFlagReply = scope.launch {
                    kotlinx.coroutines.delay(1200)
                    val current = currentHokmGame ?: return@launch
                    if (current.matchId == game.matchId && current.handsPlayed == game.handsPlayed &&
                        seat in concessionSeats) updateHokmGameState(HokmEngine.concedeHand(current, seat))
                }
            }
        } else {
            val sent = webSocket?.send(JSONObject().put("type", "hokm_hand_offer").put("action", action)
                .put("roomId", game.roomId).put("matchId", game.matchId)
                .put("hand", game.handsPlayed).put("offerId", concessionId).toString()) == true
            if (sent) {
                if (action == "offer") concessionId = 0
                concessionSeats = if (action == "cancel") concessionSeats - seat else concessionSeats + seat
            }
        }
    }

    fun shelemMove(action: String, data: JSONObject = JSONObject()) {
        val state = shelemState ?: return
        if (currentHokmRoom?.usesRoomShelem == true) {
            if (!canPlayHokm) return
            if (action == "white" || action == "red") {
                val votes = state.getJSONArray(action)
                roomFlagIntent = FlagIntent(state.getString("id"), state.getInt("round"), action,
                    (0 until votes.length()).none { votes.getInt(it) == myHokmSeat })
            }
            runRoomShelem("action", myHokmSeat, data.put("action", action))
            return
        }
        if (action == "red" || action == "white") {
            val votes = state.optJSONArray(action) ?: return
            data.put("raised", (0 until votes.length()).none { votes.optInt(it) == myHokmSeat })
        }
        data.put("round", state.optInt("round"))
        sendWsJson(data.put("type","shelem_action").put("action",action)
            .put("gameId",state.optString("id")).put("version",state.optInt("version")))
    }

    private fun presentShelem(game: JSONObject) {
        val room = currentHokmRoom ?: return
        val phase = game.getString("phase")
        val turn = game.getInt("turn")
        val slot = room.seats[turn].copy(botRoundsPlayed = game.optJSONArray("missed")?.optInt(turn) ?: 0)
        val clockKey = listOf(game.getString("id"), game.getInt("round"), phase, turn,
            game.optString("tricks"), game.optInt("bid"), game.getJSONArray("table").length(),
            slot.userId, slot.isConnected).joinToString("/")
        val duration = game.optLong("turnTimeoutMs", if (room.usesRoomShelem)
            ShelemRoomState.turnTimeoutMs(game, slot) else 45000L)
        val now = android.os.SystemClock.elapsedRealtime()
        val left = game.optLong("turnRemainingMs", duration).coerceIn(0,duration)
        if (clockKey != shelemClockKey) {
            shelemClockKey = clockKey
            shelemTurnDeadline = now + left
        } else if (game.has("turnRemainingMs")) {
            shelemTurnDeadline = minOf(shelemTurnDeadline, now + left)
        }
        if (!game.has("handPoints")) ShelemRoomState.handPoints(game,shelemState)?.let { game.put("handPoints",it) }
        shelemState = game.put("turnTimeoutMs",duration)
        val result = game.optJSONObject("result")
        val over = phase == "ended" || result?.optBoolean("over") == true
        if (!over) {
            currentScreen = AppScreen.HOKM_GAME
        }
        if (result == null && !over) return
        val resultKey = listOf(game.optString("id"),game.optInt("round"),phase).joinToString("/")
        if (lastShelemResult != resultKey) {
            val mine = myHokmSeat % 2
            val scores = game.getJSONArray("score")
            val flags = game.optJSONArray("white")
            val conceded = result?.optInt("concession",-1)?.takeIf { it in 0..1 }
                ?: flags?.takeIf { it.length() >= 2 }?.let { votes ->
                    (0 until votes.length()).map { votes.getInt(it) }.firstOrNull { seat ->
                        (0 until votes.length()).any { votes.getInt(it) == (seat+2)%4 }
                    }?.rem(2)
                }
            val message = buildList {
                if (conceded != null) add(if (conceded == mine) "تیم شما این دست را واگذار کرد." else "حریف این دست را واگذار کرد.")
                if (over) add(when {
                    phase == "ended" -> "بازی با رأی بازیکنان پایان یافت."
                    scores.getInt(mine) > scores.getInt(1-mine) -> "تیم شما بازی را برد."
                    else -> "تیم حریف بازی را برد."
                }) else add("پایان دست")
                add("امتیاز کل · ما ${shelemNumber(scores.getInt(mine))} | حریف ${shelemNumber(scores.getInt(1-mine))}")
            }
            if (over) matchResult = MatchResult("شلم",
                if (phase == "ended" || scores.getInt(0) == scores.getInt(1)) null
                else scores.getInt(mine) > scores.getInt(1-mine), message.last(),
                if (phase == "ended") "پایان با رأی بازیکنان" else null)
            else showToast(message.joinToString(" "))
            lastShelemResult = resultKey
        }
        // The final room update keeps each seat and resets readiness on the server.
    }

    private fun clearRoomShelem() {
        shelemClockKey = ""
        roomFlagIntent = null
        shelemOperation++
        hokmActionJob?.cancel()
        shelemState = null
        shelemWire = null
    }

    private fun receiveRoomShelem(wire: JSONObject): Boolean {
        val room = currentHokmRoom ?: return false
        if (!room.usesRoomShelem || wire.optString("roomId") != room.id) return false
        val game = wire.optJSONObject("roomShelem") ?: return true
        val players = wire.getJSONArray("players")
        val owners = game.optJSONArray("owners")
        for (color in listOf("red", "white")) {
            val votes = game.getJSONArray(color)
            val remaining = (0 until votes.length()).map { votes.getInt(it) }.filter { i ->
                owners == null || owners.optString(i) == players.getJSONObject(i).optString("userId")
            }
            game.put(color, JSONArray(remaining))
        }
        game.put("owners", JSONArray(List(4) { players.getJSONObject(it).optString("userId") }))
        game.put("idleRed", JSONArray((0..3).filter {
            players.getJSONObject(it).optInt("botRoundsPlayed") >= HokmConstants.AUTO_RED_FLAG_TURN_THRESHOLD
        }))
        shelemOperation++
        shelemWire = wire
        currentHokmGame = null
        shelemLobby = true
        val view = ShelemRoomState.view(game, myHokmSeat)
        view.put("missed",JSONArray(List(4) { players.getJSONObject(it).optInt("botRoundsPlayed") }))
        if (wire.has("shelemTurnStartedAt") && wire.optString("shelemTurnOwner") == room.seats[game.getInt("turn")].userId.orEmpty()) {
            val current = HokmPlayerSlot.fromJson(players.getJSONObject(game.getInt("turn")))
            val duration = ShelemRoomState.turnTimeoutMs(game,current)
            view.put("turnTimeoutMs",duration)
            // Elapsed time across two devices needs a common clock. Only use our own wall timestamp.
            if (wire.optString("shelemClockWriter") == currentUser?.id) {
                val age = System.currentTimeMillis() - wire.getLong("shelemTurnStartedAt")
                view.put("turnRemainingMs",(duration-age).coerceIn(0,duration))
            } else if (wire.has("shelemTimeLeft")) {
                view.put("turnRemainingMs",wire.getLong("shelemTimeLeft").coerceIn(0,duration))
            }
        }
        presentShelem(view)
        scheduleRoomShelem()
        val intent = roomFlagIntent
        if (intent != null) {
            val phase = game.getString("phase")
            val valid = game.getString("id") == intent.match && game.getInt("round") == intent.round &&
                phase !in listOf("result","ended") && (intent.color == "red" || phase in listOf("play","trick"))
            if (!valid) roomFlagIntent = null
            else {
                val votes = game.getJSONArray(intent.color)
                val raised = (0 until votes.length()).any { votes.getInt(it) == myHokmSeat }
                if (raised != intent.raised) runRoomShelem("action",myHokmSeat,JSONObject().put("action",intent.color))
            }
        }
        return true
    }

    private fun runRoomShelem(step: String, seat: Int, move: JSONObject? = null) {
        val room = currentHokmRoom ?: return
        val rules = room.shelem ?: return
        val previous = shelemWire
        if (!room.usesRoomShelem || !canPlayHokm || (step != "start" && previous == null)) return
        val request = JSONObject().put("step", step).put("seat", seat).put("move", move)
            .put("game", previous?.optJSONObject("roomShelem"))
            .put("rules", JSONObject().put("targetScore", room.targetScore).put("jokers", rules.jokers)
                .put("aerial", rules.aerial).put("threePass", rules.threePass))
        val operation = ++shelemOperation
        roomRules.step(request) { game, error ->
            if (operation != shelemOperation || currentHokmRoom?.id != room.id || !canPlayHokm) return@step
            if (game == null) {
                showToast(error ?: "اجرای قوانین شلم روی دستگاه ممکن نشد")
                return@step
            }
            val base = previous ?: HokmGameState(room.id, HokmPhase.PLAYING, HokmEngine.gameSeats(room),
                adminSeatIndex = myHokmSeat, targetScore = room.targetScore).toJson()
            val wire = ShelemRoomState.update(base, game)
            if (previous?.optString("shelemTurnKey") != wire.optString("shelemTurnKey")) {
                wire.put("shelemClockWriter",currentUser?.id)
                wire.remove("shelemTimeLeft")
            } else {
                wire.put("shelemTimeLeft",(shelemTurnDeadline-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            }
            val player = wire.getJSONArray("players").getJSONObject(seat)
            if (step == "timeout" && !player.optBoolean("isBot")) {
                player.put("botRoundsPlayed", player.optInt("botRoundsPlayed") + 1)
                if (player.optInt("botRoundsPlayed") >= HokmConstants.MAX_INACTIVE_TURNS_BEFORE_KICK) {
                    wire.put("phase", "GAME_OVER").put("gameResult", JSONObject()
                        .put("reason","BOT_TIMEOUT").put("loserSeatIndex",seat))
                }
            } else if (step == "action" && move?.optString("action") !in listOf("red","white")) player.put("botRoundsPlayed", 0)
            val message = JSONObject().put("gameState", wire)
            if (previous == null) message.put("type", "start_hokm_game")
            else message.put("type", "hokm_state_sync").put("baseVersion", previous.optLong("stateVersion"))
            if (webSocket?.send(message.toString()) == true && previous != null &&
                wire.optJSONObject("gameResult")?.optString("reason") != "BOT_TIMEOUT") receiveRoomShelem(wire)
        }
    }

    private fun scheduleRoomShelem() {
        hokmActionJob?.cancel()
        val wire = shelemWire ?: return
        if (!canPlayHokm || !appActive || wire.optInt("adminSeatIndex") != myHokmSeat ||
            wire.optString("phase") == "GAME_OVER") return
        val game = wire.getJSONObject("roomShelem")
        val phase = game.getString("phase")
        val turn = game.getInt("turn")
        val players = wire.getJSONArray("players")
        val flags = game.getJSONArray("white")
        val botPartner = (0 until flags.length()).map { (flags.getInt(it) + 2) % 4 }
            .firstOrNull { players.getJSONObject(it).optBoolean("isBot") }
        val step = when {
            botPartner != null && phase in listOf("play","trick") -> "action"
            phase == "result" -> "deal"
            phase == "trick" -> "collect"
            else -> "timeout"
        }
        val wait = when {
            step == "deal" -> 3500L
            step != "timeout" -> 1100L
            else -> (shelemTurnDeadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        }
        hokmActionJob = scope.launch {
            kotlinx.coroutines.delay(wait)
            if (wire !== shelemWire || !canPlayHokm) return@launch
            if (step == "action" && botPartner != null) runRoomShelem(step, botPartner, JSONObject().put("action","white"))
            else runRoomShelem(step, turn)
        }
    }

    private fun selectCardLobby(room: HokmRoomInfo) {
        dominoLobby = room.domino
        chessLobby = room.chess
        checkersLobby = room.checkers
        doozLobby = room.dooz != null && !room.chess && !room.checkers
        pasurLobby = room.pasur
        menchLobby = room.mench
        spadesLobby = room.spades
        shelemLobby = room.shelem != null
    }

    private fun enterHokmWaitingRoom(room: HokmRoomInfo) {
        dominoState = null
        doozState = null
        pasurState = null
        menchState = null
        clearRoomShelem()
        selectCardLobby(room)
        concessionSeats = emptySet()
        hokmActionJob?.cancel()
        currentHokmGame = null
        currentHokmRoom = room
        currentScreen = AppScreen.HOKM_WAITING_ROOM
    }

    fun toggleHokmReady() {
        val room = currentHokmRoom ?: return
        if (room.status != "waiting") return
        if (isLocalHokmRoom) {
            currentHokmRoom = room.copy(seats = room.seats.map {
                if (it.seatIndex == myHokmSeat) it.copy(isReady = !it.isReady) else it
            })
            return
        }
        sendWsJson(JSONObject().apply {
            put("type", "toggle_hokm_ready")
        })
    }

    fun shareHokmRoomToPublicChat() {
        sendWsJson(JSONObject().apply {
            put("type", "share_hokm_room_to_lobby")
        })
    }

    fun startHokmMultiplayerGame() {
        val room = currentHokmRoom ?: return
        if (!room.readyToStart) return
        if (room.usesRoomShelem) {
            runRoomShelem("start", myHokmSeat)
            return
        }
        if (room.domino || room.dooz != null || room.pasur || room.mench || room.shelem != null) {
            sendWsJson(JSONObject().put("type", "start_hokm_game"))
            return
        }
        val initialGame = HokmEngine.createInitialGame(room)
        if (isLocalHokmRoom) {
            currentHokmRoom = room.copy(status = "playing")
            currentHokmGame = initialGame
            currentScreen = AppScreen.HOKM_GAME
            scheduleHokmAutomatedSteps(initialGame)
        } else {
            sendWsJson(JSONObject().apply {
                put("type", "start_hokm_game")
                put("gameState", initialGame.toJson())
            })
        }
    }

    fun startQuickHokmWithBots(targetScore: Int = 7) {
        sendWsJson(JSONObject().put("type", "create_hokm_room")
            .put("targetScore", targetScore).put("quickStart", true))
    }

    fun leaveHokmRoom() {
        if (currentHokmRoom != null && !isLocalHokmRoom) sendWsJson(JSONObject().put("type", "leave_hokm_room"))
        leaveHokmRoomAfterRemoval()
    }

    private fun leaveHokmRoomAfterRemoval() {
        dominoState = null
        doozState = null
        pasurState = null
        menchState = null
        clearRoomShelem()
        hokmActionJob?.cancel()
        closeVoice()
        concessionSeats = emptySet()
        currentHokmRoom = null
        currentHokmGame = null
        currentScreen = AppScreen.HOKM_LOBBY
    }

    fun sendHokmTableChat(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val me = currentUser
        // If we are in a server-hosted Hokm room (waiting room or game), broadcast via WS
        if (currentHokmRoom != null && !isLocalHokmRoom) {
            sendWsJson(JSONObject().apply {
                put("type", "hokm_table_chat")
                put("seatIndex", myHokmSeat)
                put("text", clean)
            })
        } else {
            val msg = ChatMessage(
                id = System.currentTimeMillis().toString(),
                senderId = me?.id ?: "local_me",
                senderName = me?.displayName ?: "شما",
                senderPhotoUrl = me?.photoUrl ?: "",
                avatarColor = me?.avatarColor ?: "#2563EB",
                controller = myHokmSeat,
                text = clean
            )
            hokmTableChat.add(msg)
            if (currentHokmGame == null) showHokmSeatBubble(myHokmSeat, clean)
        }
    }

    private val bubbleJobs = mutableMapOf<Int, kotlinx.coroutines.Job>()

    fun showHokmSeatBubble(seatIndex: Int, text: String) {
        bubbleJobs[seatIndex]?.cancel()
        hokmSeatBubbles[seatIndex] = text
        bubbleJobs[seatIndex] = scope.launch {
            kotlinx.coroutines.delay(if (text.length > 32) 6500L else 3800L)
            bubbleJobs.remove(seatIndex)
            if (hokmSeatBubbles[seatIndex] == text) {
                hokmSeatBubbles.remove(seatIndex)
            }
        }
    }

    fun updateHokmGameState(newState: HokmGameState, broadcastToPeers: Boolean = true) {
        val active = currentHokmGame ?: return
        if (!canPlayHokm) return
        if (active.roomId != newState.roomId || active.matchId != newState.matchId || active.phase == HokmPhase.GAME_OVER) return
        if (newState.handsPlayed != active.handsPlayed || newState.phase !in listOf(HokmPhase.SELECTING_TRUMP, HokmPhase.PLAYING, HokmPhase.TRICK_COMPLETE)) {
            concessionSeats = emptySet()
        }
        val awaitingSeatRemoval = !isLocalHokmRoom && newState.gameResult?.reason == GameEndReason.BOT_TIMEOUT
        if (!awaitingSeatRemoval) currentHokmGame = newState
        if (broadcastToPeers && !isLocalHokmRoom) {
            sendWsJson(JSONObject().apply {
                put("type", "hokm_state_sync")
                put("baseVersion", active.stateVersion)
                put("gameState", newState.toJson())
            })
        }
        if (!awaitingSeatRemoval) scheduleHokmAutomatedSteps(newState)
    }

    private fun scheduleHokmAutomatedSteps(state: HokmGameState) {
        hokmActionJob?.cancel()
        // A vote can return the room to waiting before Compose draws the last hand.
        if (state.phase == HokmPhase.GAME_OVER) state.gameResult?.let { result ->
            val team = HokmGameState.teamFor(myHokmSeat)
            val ended = result.winnerTeamIndex < 0
            matchResult = MatchResult(currentHokmRoom?.gameName ?: "حکم",
                if (ended) null else result.winnerTeamIndex == team,
                "تیم شما ${result.finalScore.getOrNull(team) ?: 0}  ·  حریف ${result.finalScore.getOrNull(1-team) ?: 0}",
                if (ended) "پایان با رأی بازیکنان" else null)
        }
        val isDriver = myHokmSeat == state.adminSeatIndex
        if (!canPlayHokm || !isDriver) return

        hokmActionJob = scope.launch {
            when (state.phase) {
                HokmPhase.GAME_OVER -> if (isLocalHokmRoom) {
                    if (state.gameResult?.reason == GameEndReason.BOT_TIMEOUT) {
                        showToast("به دلیل غیبت از میز خارج شدید؛ تیم مقابل برنده شد.")
                        leaveHokmRoomAfterRemoval()
                        return@launch
                    }
                    if (state.gameResult?.reason == GameEndReason.SCORE_REACHED) kotlinx.coroutines.delay(3800)
                    val room = currentHokmRoom ?: return@launch
                    if (room.id == state.roomId && currentHokmGame == state) {
                        enterHokmWaitingRoom(room.copy(status = "waiting", seats = room.seats.map { it.copy(isReady = false) }))
                    }
                }
                HokmPhase.TRICK_COMPLETE -> {
                    // Keep all 4 played cards visible on the table felt for 1.15s before sweeping to winner
                    kotlinx.coroutines.delay(1150)
                    val cur = currentHokmGame ?: return@launch
                    if (cur.phase == HokmPhase.TRICK_COMPLETE) {
                        val next = HokmEngine.finalizeCompletedTrick(cur)
                        updateHokmGameState(next, broadcastToPeers = true)
                    }
                }
                HokmPhase.HAND_COMPLETE -> {
                    kotlinx.coroutines.delay(if (state.lastHandResult?.conceded == true) 1800 else 3800)
                    val cur = currentHokmGame ?: return@launch
                    if (cur.phase == HokmPhase.HAND_COMPLETE) {
                        val next = HokmEngine.startNewHand(cur)
                        updateHokmGameState(next, broadcastToPeers = true)
                    }
                }
                HokmPhase.BIDDING -> {
                    val seat = state.currentTurnSeatIndex
                    val player = state.players[seat]
                    if (player.isBot || isLocalHokmRoom || (seat != myHokmSeat &&
                            (!player.isConnected || player.botRoundsPlayed > 0))) {
                        kotlinx.coroutines.delay(if (player.isBot) 750L else
                            HokmConstants.getTurnTimeoutMs(player, seat in state.voteEndSeats))
                        if (currentHokmGame != state) return@launch
                        HokmEngine.bid(state, seat, estimateSpadesBid(state.playerHands[seat]), auto = !player.isBot)
                            ?.let { updateHokmGameState(it) }
                    }
                }
                HokmPhase.SELECTING_TRUMP -> {
                    val hakemPlayer = state.players.getOrNull(state.hakemSeatIndex)
                    if (hakemPlayer?.isBot == true) {
                        kotlinx.coroutines.delay(1100)
                        val cur = currentHokmGame ?: return@launch
                        if (cur.phase == HokmPhase.SELECTING_TRUMP) {
                            val hakemHand = cur.playerHands.getOrNull(cur.hakemSeatIndex).orEmpty()
                            val chosenSuit = HokmBot.chooseTrump(hakemHand)
                            val (next, _) = HokmEngine.selectTrump(cur, cur.hakemSeatIndex, chosenSuit)
                            if (next != null) {
                                showHokmSeatBubble(cur.hakemSeatIndex, "${chosenSuit.symbol}")
                                updateHokmGameState(next, broadcastToPeers = true)
                            }
                        }
                    } else if (hakemPlayer != null && (isLocalHokmRoom || ((!hakemPlayer.isConnected || hakemPlayer.botRoundsPlayed > 0) && state.hakemSeatIndex != myHokmSeat))) {
                        val waitMs = HokmConstants.getTurnTimeoutMs(hakemPlayer, state.voteEndSeats.contains(state.hakemSeatIndex))
                        kotlinx.coroutines.delay(waitMs)
                        val cur = currentHokmGame ?: return@launch
                        if (cur.phase == HokmPhase.SELECTING_TRUMP && cur.hakemSeatIndex == state.hakemSeatIndex) {
                            val hakemHand = cur.playerHands.getOrNull(cur.hakemSeatIndex).orEmpty()
                            val chosenSuit = HokmBot.chooseTrump(hakemHand)
                            val (next, _) = HokmEngine.selectTrump(cur, cur.hakemSeatIndex, chosenSuit, isAutoPlay = true)
                            if (next != null) {
                                updateHokmGameState(next, broadcastToPeers = true)
                            }
                        }
                    }
                }
                HokmPhase.PLAYING -> {
                    val turnPlayer = state.players.getOrNull(state.currentTurnSeatIndex)
                    if (turnPlayer?.isBot == true) {
                        kotlinx.coroutines.delay(750)
                        val cur = currentHokmGame ?: return@launch
                        if (cur.phase == HokmPhase.PLAYING && cur.currentTurnSeatIndex == state.currentTurnSeatIndex) {
                            val botHand = cur.playerHands.getOrNull(cur.currentTurnSeatIndex).orEmpty()
                            if (botHand.isNotEmpty()) {
                                val chosenCard = HokmBot.chooseCard(cur)
                                val (next, _) = HokmEngine.playCard(cur, cur.currentTurnSeatIndex, chosenCard)
                                if (next != null) {
                                    updateHokmGameState(next, broadcastToPeers = true)
                                }
                            }
                        }
                    } else if (turnPlayer != null && (isLocalHokmRoom || ((!turnPlayer.isConnected || turnPlayer.botRoundsPlayed > 0) && state.currentTurnSeatIndex != myHokmSeat))) {
                        val waitMs = HokmConstants.getTurnTimeoutMs(turnPlayer, state.voteEndSeats.contains(state.currentTurnSeatIndex))
                        kotlinx.coroutines.delay(waitMs)
                        val cur = currentHokmGame ?: return@launch
                        if (cur.phase == HokmPhase.PLAYING && cur.currentTurnSeatIndex == state.currentTurnSeatIndex) {
                            val pHand = cur.playerHands.getOrNull(cur.currentTurnSeatIndex).orEmpty()
                            if (pHand.isNotEmpty()) {
                                val chosenCard = HokmBot.chooseCard(cur)
                                val (next, _) = HokmEngine.playCard(cur, cur.currentTurnSeatIndex, chosenCard, isAutoPlay = true)
                                if (next != null) {
                                    updateHokmGameState(next, broadcastToPeers = true)
                                }
                            }
                        }
                    }
                }
                else -> {}
            }
        }
    }

    fun sendPublicChat(text: String) {
        if (text.isBlank()) return
        sendWsJson(JSONObject().apply {
            put("type", "public_chat")
            put("text", text.trim())
        })
    }

    fun createRoom(gameId: String, roomName: String, chatEnabled: Boolean, voiceEnabled: Boolean, password: String) {
        savedSegaGameId = gameId
        savedSegaChatEnabled = chatEnabled
        savedSegaVoiceEnabled = voiceEnabled
        savedSegaIsPrivate = password.isNotBlank()
        savedSegaPassword = password

        sendWsJson(JSONObject().apply {
            put("type", "create_room")
            put("gameId", gameId)
            put("roomName", roomName)
            put("chatEnabled", chatEnabled)
            put("voiceEnabled", voiceEnabled)
            put("password", password)
        })
    }

    var preparingGame by mutableStateOf<SegaGame?>(null)
        private set
    var cartridgeProgress by mutableIntStateOf(-1)
        private set
    var cartridgeError by mutableStateOf(false)
        private set
    private var preparation: kotlinx.coroutines.Job? = null
    private var retryCartridge: (() -> Unit)? = null
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun cancelCartridge() {
        preparation?.cancel()
        preparation = null
        preparingGame = null
        retryCartridge = null
    }

    fun retryDownload() { retryCartridge?.invoke() }

    fun prepareGame(game: SegaGame, onReady: () -> Unit) {
        cancelCartridge()
        val account = currentUser?.id ?: return
        val screen = currentScreen
        preparingGame = game
        cartridgeError = false
        cartridgeProgress = -1
        retryCartridge = { prepareGame(game, onReady) }
        preparation = scope.launch {
            val job = coroutineContext[kotlinx.coroutines.Job]!!
            try {
                withContext(Dispatchers.IO) {
                    CartridgeStore.obtain(appContext.filesDir, game) { percent ->
                        job.ensureActive()
                        if (percent >= 0) uiHandler.post { if (preparation === job) cartridgeProgress = percent }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { cartridgeError = true; return@launch }
            preparingGame = null
            retryCartridge = null
            if (currentUser?.id != account || currentScreen != screen) return@launch
            onReady()
        }
    }

    private fun historyKey() = "cartridge_history_" + currentUser?.id.orEmpty()
    fun recentCartridges(): List<SegaGame> = runCatching {
        val array = JSONArray(prefs.getString(historyKey(), "[]"))
        List(array.length()) { parseGame(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun rememberCartridge(game: SegaGame) {
        if (game.console != RetroConsole.SEGA || game.id == "backgammon") return
        val list = (listOf(game) + recentCartridges()).distinctBy { it.id }.take(30)
        prefs.edit().putString(historyKey(), JSONArray(list.map { it.catalogJson() }).toString()).apply()
    }

    fun joinRoom(roomId: String, password: String = "") {
        val room = activeRooms.firstOrNull { it.id == roomId } ?: incomingRoomInvite?.second?.takeIf { it.id == roomId }
        if (room == null) { showToast("این میز دیگر در فهرست اتاق‌ها نیست."); return }
        if (room.solo) { showToast("میزبان در حال بازی تک‌نفره است."); return }
        fun join() {
            if (!roomConnectionReady) { showToast("اتصال باشگاه قطع شده است. دوباره تلاش کنید."); return }
            sendWsJson(JSONObject().put("type", "join_room").put("roomId", roomId).put("password", password)
                .put("gameId", room.game.id).put("romSha256", room.game.sha256))
        }
        if (room.isNard) join() else prepareGame(room.game) { join() }
    }

    fun leaveRoom() {
        closeVoice()
        sendWsJson(JSONObject().apply {
            put("type", "leave_room")
        })
    }

    fun inviteFriendToRoom(friendUserId: String) {
        sendWsJson(JSONObject().apply {
            put("type", "invite_friend")
            put("targetUserId", friendUserId)
        })
    }

    fun shareRoomToPublicChat() {
        sendWsJson(JSONObject().apply {
            put("type", "share_room_to_lobby")
        })
    }

    private var soloAfterLeaving by mutableStateOf<GameRoom?>(null)
    val leavingForSolo get() = soloAfterLeaving != null

    fun startLocalSolo(game: SegaGame) {
        val user = currentUser ?: return
        if (currentRoom != null || currentScreen != AppScreen.SEGA_LOBBY) return
        prepareGame(game) {
            if (currentRoom != null || !roomConnectionReady) return@prepareGame
            rememberCartridge(game)
            roomChat.clear()
            myController = 1
            currentRoom = localSoloRoom(user, game)
            currentScreen = AppScreen.IN_GAME
        }
    }

    fun startConsoleGame(solo: Boolean) {
        val room = currentRoom ?: return
        if (!roomConnectionReady || leavingForSolo || room.hostId != currentUser?.id ||
            room.isNard || room.status == "playing" || solo != (room.seat2 == null)) return
        // Legacy servers require a guest for every start_game. Release the public seat first.
        if (solo && !room.supportsSolo) {
            soloAfterLeaving = room
            leaveRoom()
            return
        }
        sendWsJson(JSONObject().put("type", "start_game").put("roomId", room.id).put("solo", solo))
    }

    fun setConsoleReady(ready: Boolean) {
        val room = currentRoom ?: return
        val round = room.consoleRound ?: return
        sendWsJson(JSONObject().put("type","console_ready").put("roomId",room.id)
            .put("round",round).put("ready",ready))
    }

    fun exitConsoleGame() {
        val room = currentRoom ?: return
        if (room.localSolo) {
            currentRoom = null
            currentScreen = AppScreen.SEGA_LOBBY
        } else if (room.solo) sendWsJson(JSONObject().put("type", "end_solo_game").put("roomId", room.id))
        else if (room.consoleRound != null) sendWsJson(JSONObject().put("type","end_console_game")
            .put("roomId",room.id).put("round",room.consoleRound))
        else leaveRoom()
    }

    fun startMultiplayerGame() {
        sendWsJson(JSONObject().apply {
            put("type", "start_game")
        })
    }

    fun sendRoomChat(text: String) {
        if (text.isBlank()) return
        sendWsJson(JSONObject().apply {
            put("type", "room_chat")
            put("text", text.trim())
        })
    }

    fun sendPadInput(roomId: String, mask: Int) {
        sendWsJson(JSONObject().apply {
            put("type", "pad_input")
            put("roomId", roomId)
            put("controller", 2)
            put("mask", mask)
            put("t", System.currentTimeMillis())
        })
    }

    fun sendGameMedia(roomId: String, data: JSONObject): Boolean {
        val socket = webSocket ?: return false
        // Leave capacity for button edges. Queuing old pictures only adds latency.
        if (socket.queueSize() > 64 * 1024) return false
        return socket.send(data.put("roomId", roomId).toString())
    }

    fun sendLockstepPacket(roomId: String, packet: JSONObject) {
        val signal = JSONObject().put("roomId", roomId).put("kind", "lockstep-v1").put("packet", packet)
        sendWsJson(JSONObject().put("type", "webrtc_signal").put("roomId", roomId).put("signal", signal))
    }

    fun sendConsoleSignal(roomId: String, kind: String, valueKey: String, value: Long) {
        sendWsJson(JSONObject().put("type", "webrtc_signal").put("roomId", roomId).put("signal",
            JSONObject().put("roomId", roomId).put("kind", kind).put(valueKey, value)))
    }

    fun sendHostEmuState(roomId: String, stateBase64: String, isManualLoad: Boolean = false, slot: Int = 1) {
        sendWsJson(JSONObject().apply {
            put("type", "emu_state")
            put("roomId", roomId)
            put("stateBase64", stateBase64)
            put("isManualLoad", isManualLoad)
            put("slot", slot)
        })
    }

    // ─── SAVE & LOAD GAME STATE SLOTS ───────────────────────────────────────────

    data class SaveSlotInfo(
        val slot: Int,
        val hasData: Boolean,
        val savedAt: String
    )

    fun saveGameStateSlot(gameId: String, slot: Int, stateBase64: String) {
        val sdf = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss", java.util.Locale.US)
        val timeStr = sdf.format(java.util.Date())
        prefs.edit()
            .putString("savestate_${gameId}_slot_$slot", stateBase64)
            .putString("savetime_${gameId}_slot_$slot", timeStr)
            .apply()
        scope.launch {
            showToast("💾 بازی در اسلات $slot ذخیره شد")
        }
    }

    fun getSavedGameStateSlot(gameId: String, slot: Int): String? {
        val data = prefs.getString("savestate_${gameId}_slot_$slot", null)
        return if (data.isNullOrBlank()) null else data
    }

    fun getSaveSlotsForGame(gameId: String): List<SaveSlotInfo> {
        return (1..3).map { slot ->
            val data = prefs.getString("savestate_${gameId}_slot_$slot", null)
            val time = prefs.getString("savetime_${gameId}_slot_$slot", "") ?: ""
            SaveSlotInfo(
                slot = slot,
                hasData = !data.isNullOrBlank(),
                savedAt = time
            )
        }
    }

    fun toggleVoiceChat(enabled: Boolean) {
        if (enabled && appContext.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            showToast("برای گفتگوی صوتی، دسترسی میکروفون را در تنظیمات برنامه فعال کنید.")
            return
        }
        syncVoiceRoom()
        val engine = voiceEngine ?: return
        isVoiceActive = enabled
        isMicMuted = false
        engine.muted = false
        if (enabled) engine.start() else engine.stop()
    }

    fun toggleMicMute() {
        isMicMuted = !isMicMuted
        voiceEngine?.muted = isMicMuted
    }

    private fun sendWsJson(obj: JSONObject) {
        webSocket?.send(obj.toString())
    }

    // ─── REST HELPERS & PARSERS ─────────────────────────────────────────────────

    internal suspend fun libraryPage(offset: Int): LibraryPage {
        val sessionGames = gamesCatalog.toList()
        return withContext(Dispatchers.IO) {
            loadLibraryPage(offset, sessionGames) { path ->
                coroutineContext.ensureActive()
                val request = Request.Builder().url(baseUrl + path).cacheControl(okhttp3.CacheControl.FORCE_NETWORK).build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
                    response.body?.string() ?: throw java.io.IOException("Empty response")
                }
            }
        }
    }

    internal suspend fun fetchRetroCatalog(): List<SegaGame>? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(baseUrl + retroCatalogPath(SegaCore.available)).build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                parseRetroCatalog(JSONObject(body))
            }
        } catch (_: java.io.IOException) {
            null
        } catch (_: org.json.JSONException) {
            null
        }
    }

    private suspend fun apiGet(path: String): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$baseUrl$path")
                .addHeader("Authorization", "Bearer $authToken")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.code == 401 && path == "/auth/me") {
                    withContext(Dispatchers.Main) { if (req.header("Authorization") == "Bearer $authToken") logout() }
                    return@withContext null
                }
                val str = resp.body?.string() ?: return@withContext null
                val json = JSONObject(str)
                if (!resp.isSuccessful) {
                    withContext(Dispatchers.Main) {
                        showToast(json.optString("message", "خطا در ارتباط با سرور"))
                    }
                    return@withContext null
                }
                json
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                showToast("خطا در اتصال به اینترنت یا سرور")
            }
            null
        }
    }

    private suspend fun apiPost(path: String, bodyObj: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val reqBody = bodyObj.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$baseUrl$path")
                .addHeader("Authorization", "Bearer $authToken")
                .post(reqBody)
                .build()
            http.newCall(req).execute().use { resp ->
                val str = resp.body?.string() ?: return@withContext null
                val json = JSONObject(str)
                if (!resp.isSuccessful) {
                    withContext(Dispatchers.Main) {
                        showToast(json.optString("message", "خطا در انجام عملیات"))
                    }
                    return@withContext null
                }
                json
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                showToast("خطا در اتصال به سرور")
            }
            null
        }
    }

    private fun parseBlockedIds(uObj: JSONObject) {
        blockedUserIds.clear()
        val arr = uObj.optJSONArray("blockedUsers") ?: return
        for (i in 0 until arr.length()) {
            blockedUserIds.add(arr.getString(i))
        }
    }

    private fun parseUser(o: JSONObject) = UserProfile(
        id = o.optString("id"),
        email = o.optString("email"),
        username = o.optString("username"),
        displayName = o.optString("displayName", o.optString("username")),
        photoUrl = o.optString("photoUrl"),
        avatarColor = o.optString("avatarColor", "#FF5722"),
        bio = o.optString("bio", "بازیکن کلوپ سگا 🎮"),
        age = o.optInt("age", 0),
        gender = o.optString("gender", ""),
        profileCompleted = o.optBoolean("profileCompleted", false),
        emailVerified = o.optBoolean("emailVerified", false),
        wins = o.optInt("wins", 0),
        gamesPlayed = o.optInt("gamesPlayed", 0),
        hokmPoints = o.optInt("hokmPoints"),
        online = o.optBoolean("online", true),
        inRoom = o.optBoolean("inRoom", false),
        isFriend = o.optBoolean("isFriend", false),
        requestSent = o.optBoolean("requestSent", false),
        requestReceived = o.optBoolean("requestReceived", false),
        isBlocked = o.optBoolean("isBlocked", false)
    )

    private fun parseSeat(o: JSONObject?): RoomSeat? {
        if (o == null) return null
        return RoomSeat(
            id = o.optString("id"),
            username = o.optString("username"),
            displayName = o.optString("displayName"),
            photoUrl = o.optString("photoUrl"),
            avatarColor = o.optString("avatarColor", "#FF5722"),
            controller = o.optInt("controller", 1),
            ready = o.optBoolean("ready", true),
            endVote = o.optBoolean("endVote")
        )
    }

    private fun parseRoom(o: JSONObject) = GameRoom(
        id = o.optString("id"),
        name = o.optString("name"),
        game = parseGame(o.optJSONObject("game") ?: JSONObject()),
        hostId = o.optString("hostId"),
        isPrivate = o.optBoolean("isPrivate", false),
        chatEnabled = o.optBoolean("chatEnabled", true),
        voiceEnabled = o.optBoolean("voiceEnabled", true),
        status = o.optString("status", "waiting"),
        seat1 = parseSeat(o.optJSONObject("seat1")),
        seat2 = parseSeat(o.optJSONObject("seat2")),
        solo = o.optBoolean("solo"),
        nardRound = o.optInt("nardRound"),
        nardTarget = o.optInt("nardTarget", 1),
        nardScore = o.optJSONArray("nardScore")?.let { listOf(it.optInt(0), it.optInt(1)) },
        supportsSolo = o.has("solo"),
        consoleRound = if (o.isNull("consoleRound")) null else o.getInt("consoleRound")
    )

    private fun parseChatMessage(o: JSONObject): ChatMessage {
        val invObj = o.optJSONObject("roomInvite")
        val invite = if (invObj != null) {
            RoomInvitePayload(
                roomId = invObj.optString("roomId"),
                gameTitle = invObj.optString("gameTitle"),
                isPrivate = invObj.optBoolean("isPrivate", false)
            )
        } else null
        return ChatMessage(
            id = o.optString("id"),
            senderId = o.optString("senderId"),
            senderName = o.optString("senderName"),
            senderUsername = o.optString("senderUsername"),
            senderPhotoUrl = o.optString("senderPhotoUrl"),
            avatarColor = o.optString("avatarColor", "#FF5722"),
            text = o.optString("text"),
            roomInvite = invite,
            timestamp = o.optLong("timestamp", System.currentTimeMillis())
        )
    }
}
