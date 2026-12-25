package com.shahsara.segaclub

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// 1. CARD SUITS & RANKS (Exact Shahsara Hokm Definitions)
// ─────────────────────────────────────────────────────────────────────────────
enum class CardSuit(
    val keyChar: Char,
    val symbol: String,
    val nameFa: String,
    val isRed: Boolean
) {
    SPADE('s', "♠", "پیک", false),
    HEART('h', "♥", "دل", true),
    DIAMOND('d', "♦", "خشت", true),
    CLUB('c', "♣", "گشنیز", false);

    val suitColor: Color
        get() = if (isRed) Color(0xFFD32F2F) else Color(0xFF1E2229)

    companion object {
        fun fromName(name: String?): CardSuit? = entries.find {
            it.name.equals(name, ignoreCase = true)
        }

        fun fromChar(c: Char): CardSuit? = entries.find { it.keyChar == c }
    }
}

enum class CardRank(
    val display: String,
    val nameFa: String
) {
    TWO("2", "۲"),
    THREE("3", "۳"),
    FOUR("4", "۴"),
    FIVE("5", "۵"),
    SIX("6", "۶"),
    SEVEN("7", "۷"),
    EIGHT("8", "۸"),
    NINE("9", "۹"),
    TEN("10", "۱۰"),
    JACK("J", "سرباز"),
    QUEEN("Q", "بی‌بی"),
    KING("K", "شاه"),
    ACE("A", "آس");

    val rankValue: Int get() = ordinal

    companion object {
        fun fromName(name: String?): CardRank? = entries.find {
            it.name.equals(name, ignoreCase = true)
        }

        fun fromDisplay(disp: String): CardRank? = entries.find { it.display == disp }
    }
}

data class HokmCard(
    val suit: CardSuit,
    val rank: CardRank
) {
    val rankValue: Int get() = rank.rankValue
    val isRed: Boolean get() = suit.isRed
    val suitColor: Color get() = suit.suitColor
    val suitSymbol: String get() = suit.symbol
    val suitNameFa: String get() = suit.nameFa
    val rankDisplay: String get() = rank.display
    val rankNameFa: String get() = rank.nameFa
    val key: String get() = "${rank.display}${suit.keyChar}"

    fun toJson(): JSONObject = JSONObject().apply {
        put("suit", suit.name.lowercase())
        put("rank", rank.name.lowercase())
        put("key", key)
    }

    companion object {
        fun fromKey(key: String): HokmCard? {
            if (key.length < 2) return null
            val suitChar = key.last()
            val rankStr = key.substring(0, key.length - 1)
            val suit = CardSuit.fromChar(suitChar) ?: return null
            val rank = CardRank.fromDisplay(rankStr) ?: return null
            return HokmCard(suit, rank)
        }

        fun fromJson(obj: JSONObject?): HokmCard? {
            if (obj == null) return null
            val k = obj.optString("key", "")
            if (k.isNotBlank()) {
                fromKey(k)?.let { return it }
            }
            val suit = CardSuit.fromName(obj.optString("suit")) ?: return null
            val rank = CardRank.fromName(obj.optString("rank")) ?: return null
            return HokmCard(suit, rank)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. HOKM DECK (52 Cards, Deal First 5 + Deal Remaining 8)
// ─────────────────────────────────────────────────────────────────────────────
object HokmDeck {
    fun shuffled(): List<HokmCard> {
        val deck = mutableListOf<HokmCard>()
        for (suit in CardSuit.entries) {
            for (rank in CardRank.entries) {
                deck.add(HokmCard(suit, rank))
            }
        }
        deck.shuffle()
        return deck
    }

    fun dealFirst5(deck: List<HokmCard>): Pair<List<List<HokmCard>>, List<HokmCard>> {
        val hands = List(4) { mutableListOf<HokmCard>() }
        var index = 0
        for (round in 0 until 5) {
            for (player in 0 until 4) {
                hands[player].add(deck[index++])
            }
        }
        return Pair(hands.map { it.toList() }, deck.subList(20, deck.size))
    }

    fun dealRemaining(
        first5Hands: List<List<HokmCard>>,
        remaining: List<HokmCard>
    ): List<List<HokmCard>> {
        val hands = first5Hands.map { it.toMutableList() }
        var index = 0
        for (round in 0 until 8) {
            for (player in 0 until 4) {
                if (index < remaining.size) {
                    hands[player].add(remaining[index++])
                }
            }
        }
        return hands.map { it.toList() }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. SHAHSARA HOKM CONSTANTS, BOT PERSONAS & QUICK MESSAGES
// ─────────────────────────────────────────────────────────────────────────────
object HokmConstants {
    const val TRICK_COUNT_TO_WIN_HAND = 7
    const val TOTAL_TRICKS_PER_HAND = 13
    const val NORMAL_WIN_SCORE = 1
    const val KOOT_BY_NON_HAKEM_SCORE = 2 // Hakem's team koots opponent -> +2
    const val KOOT_BY_HAKEM_SCORE = 3     // Opponent koots Hakem (حاکم‌کوت) -> +3
    const val VOTES_TO_END_REQUIRED = 3

    // Dynamic Turn Timers: 7s normal -> 3s yellow (away/1..9 turns) -> 2s red (10..19 turns)
    const val TURN_TIMEOUT_NORMAL_MS = 7000L
    const val TURN_TIMEOUT_YELLOW_MS = 3000L
    const val TURN_TIMEOUT_RED_MS = 2000L
    const val MAX_INACTIVE_TURNS_BEFORE_KICK = 20
    const val AWAY_FORFEIT_MS = 180_000L
    const val AUTO_RED_FLAG_TURN_THRESHOLD = 10

    fun getTurnTimeoutMs(slot: HokmPlayerSlot?, hasRedFlag: Boolean): Long {
        if (slot == null) return TURN_TIMEOUT_NORMAL_MS
        return when {
            slot.botRoundsPlayed >= AUTO_RED_FLAG_TURN_THRESHOLD ||
                (hasRedFlag && (!slot.isConnected || slot.botRoundsPlayed > 0)) -> TURN_TIMEOUT_RED_MS
            !slot.isConnected || slot.botRoundsPlayed > 0 -> TURN_TIMEOUT_YELLOW_MS
            else -> TURN_TIMEOUT_NORMAL_MS
        }
    }

    val VALID_HAND_COUNTS = listOf(1, 3, 5, 7)
    val MIN_LEVEL_OPTIONS = listOf(0, 5, 10, 20, 50)

    val DEFAULT_QUICK_MESSAGES = listOf(
        "سلام به همگی، امیدوارم بازی خوبی داشته باشیم! 👋",
        "دست خوش یار، عالی بازی کردی! 🔥",
        "حواست به برگ‌های برنده باشه، دست مال ماست! 💪",
        "لطفاً کمی سریع‌تر بازی کنید دوستان عزیز ⏳",
        "حکم رو بکش تا دست رو جمع کنیم! 👑",
        "رد کن یار، این دست رو من می‌برم! ✨",
        "ایول، چه برگ قشنگی انداختی! 👏",
        "حیف شد، این دست شانس با ما یار نبود 😅",
        "دمت گرم، واقعاً حرفه‌ای بازی می‌کنی! 🌟",
        "خسته نباشید دوستان، بازی خیلی جذابی بود ❤️"
    )

    val TABLE_EMOJIS = listOf(
        "😂", "😍", "🔥", "👑", "👏", "💪", "😎", "🥳", "🤔", "😅", "😭", "😡", "❤️", "🌹"
    )
}

data class ShahsaraBotPersona(
    val name: String,
    val photoUrl: String,
    val level: Int,
    val isVip: Boolean = false
)

object ShahsaraPersonas {
    val list = listOf(
        ShahsaraBotPersona("سهراب", "avatars/150470-OU12FF-601.png", 24, true),
        ShahsaraBotPersona("نیما صبوری", "avatars/150470-OU12FF-601d.png", 19, false),
        ShahsaraBotPersona("باران", "avatars/150470-OU12FF-601d1.png", 31, true),
        ShahsaraBotPersona("پریناز رضایی", "avatars/150470-OU12FF-601e.png", 14, false),
        ShahsaraBotPersona("شایان", "avatars/150470-OU12FF-601j.png", 27, false),
        ShahsaraBotPersona("آرتین کریمی", "avatars/150470-OU12FF-601jk.png", 22, true),
        ShahsaraBotPersona("کوروش", "avatars/150470-OU12FF-601lk.png", 38, true),
        ShahsaraBotPersona("مهسا راد", "avatars/150470-OU12FF-601mm.png", 16, false),
        ShahsaraBotPersona("امیرعلی", "avatars/150470-OU12FF-601vb.png", 29, false),
        ShahsaraBotPersona("الناز", "avatars/155151-OV6OA6-666.png", 18, false),
        ShahsaraBotPersona("فرزاد شمس", "avatars/155151-OV6OA6-666bh.png", 25, true),
        ShahsaraBotPersona("آناهیتا", "avatars/155151-OV6OA6-666d.png", 33, true),
        ShahsaraBotPersona("میلاد تهرانی", "avatars/155151-OV6OA6-666dtu.png", 20, false),
        ShahsaraBotPersona("نازنین", "avatars/155151-OV6OA6-666e.png", 15, false),
        ShahsaraBotPersona("کامران کیا", "avatars/155151-OV6OA6-666k.png", 36, true),
        ShahsaraBotPersona("هدیه", "avatars/155151-OV6OA6-666l.png", 12, false),
        ShahsaraBotPersona("بهزاد", "avatars/155151-OV6OA6-666re.png", 21, false),
        ShahsaraBotPersona("ترانه", "avatars/155151-OV6OA6-666v.png", 17, false),
        ShahsaraBotPersona("کیان", "avatars/155152-OUKZLX-283.png", 28, true),
        ShahsaraBotPersona("پوریا صباغ", "avatars/155152-OUKZLX-2832b.png", 26, false),
        ShahsaraBotPersona("مهران", "avatars/155152-OUKZLX-28334.png", 30, true),
        ShahsaraBotPersona("بردیا", "avatars/155152-OUKZLX-283d.png", 35, true)
    )

    fun forSeat(roomId: String, seatIndex: Int): ShahsaraBotPersona {
        val idx = (kotlin.math.abs(roomId.hashCode()) + seatIndex * 7) % list.size
        return list[idx]
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. HOKM GAME STATE & MODELS
// ─────────────────────────────────────────────────────────────────────────────
enum class HokmPhase {
    WAITING_FOR_PLAYERS,
    SELECTING_HAKEM,
    SELECTING_TRUMP,
    BIDDING,
    PLAYING,
    TRICK_COMPLETE,
    HAND_COMPLETE,
    GAME_OVER
}

data class TrickPlay(
    val seatIndex: Int,
    val card: HokmCard
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("seatIndex", seatIndex)
        put("card", card.toJson())
    }

    companion object {
        fun fromJson(obj: JSONObject): TrickPlay? {
            val card = HokmCard.fromJson(obj.optJSONObject("card")) ?: return null
            return TrickPlay(
                seatIndex = obj.optInt("seatIndex", 0),
                card = card
            )
        }
    }
}

data class CompletedTrick(
    val plays: List<TrickPlay>,
    val winnerSeatIndex: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("winnerSeatIndex", winnerSeatIndex)
        put("plays", JSONArray().apply { plays.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): CompletedTrick {
            val arr = obj.optJSONArray("plays") ?: JSONArray()
            val list = mutableListOf<TrickPlay>()
            for (i in 0 until arr.length()) {
                TrickPlay.fromJson(arr.getJSONObject(i))?.let { list.add(it) }
            }
            return CompletedTrick(
                plays = list,
                winnerSeatIndex = obj.optInt("winnerSeatIndex", 0)
            )
        }
    }
}

data class HokmPlayerSlot(
    val seatIndex: Int,
    val userId: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val avatarColor: String = "#2563EB",
    val isBot: Boolean = false,
    val isConnected: Boolean = true,
    val botRoundsPlayed: Int = 0,
    val isReady: Boolean = false,
    val level: Int = 1
) {
    val isEmpty: Boolean get() = userId.isNullOrBlank()
    val isOccupied: Boolean get() = !userId.isNullOrBlank()
    val teamIndex: Int get() = seatIndex % 2

    fun toJson(): JSONObject = JSONObject().apply {
        put("seatIndex", seatIndex)
        put("userId", userId ?: "")
        put("displayName", displayName ?: "")
        put("photoUrl", photoUrl ?: "")
        put("avatarColor", avatarColor)
        put("isBot", isBot)
        put("isConnected", isConnected)
        put("botRoundsPlayed", botRoundsPlayed)
        put("isReady", isReady)
        put("level", level)
    }

    companion object {
        fun fromJson(obj: JSONObject): HokmPlayerSlot {
            val uid = obj.optString("userId", "").ifBlank { null }
            val dName = obj.optString("displayName", "").ifBlank { null }
            return HokmPlayerSlot(
                seatIndex = obj.optInt("seatIndex", 0),
                userId = uid,
                displayName = dName,
                photoUrl = obj.optString("photoUrl", ""),
                avatarColor = obj.optString("avatarColor", "#2563EB"),
                isBot = obj.optBoolean("isBot", false),
                isConnected = obj.optBoolean("isConnected", true),
                botRoundsPlayed = obj.optInt("botRoundsPlayed", 0),
                isReady = obj.optBoolean("isReady", false),
                level = obj.optInt("level", 1)
            )
        }
    }
}

data class HandResult(
    val winnerTeamIndex: Int,
    val teamTricks0: Int,
    val teamTricks1: Int,
    val isKoot: Boolean,
    val isHakemKoot: Boolean,
    val pointsAwarded: Int,
    val newHakemSeatIndex: Int,
    val conceded: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("winnerTeamIndex", winnerTeamIndex)
        put("teamTricks0", teamTricks0)
        put("teamTricks1", teamTricks1)
        put("isKoot", isKoot)
        put("isHakemKoot", isHakemKoot)
        put("pointsAwarded", pointsAwarded)
        put("newHakemSeatIndex", newHakemSeatIndex)
        put("conceded", conceded)
    }

    companion object {
        fun fromJson(obj: JSONObject?): HandResult? {
            if (obj == null) return null
            return HandResult(
                winnerTeamIndex = obj.optInt("winnerTeamIndex", 0),
                teamTricks0 = obj.optInt("teamTricks0", 0),
                teamTricks1 = obj.optInt("teamTricks1", 0),
                isKoot = obj.optBoolean("isKoot", false),
                isHakemKoot = obj.optBoolean("isHakemKoot", false),
                pointsAwarded = obj.optInt("pointsAwarded", 1),
                newHakemSeatIndex = obj.optInt("newHakemSeatIndex", 0),
                conceded = obj.optBoolean("conceded")
            )
        }
    }
}

enum class GameEndReason {
    SCORE_REACHED,
    VOTE_END,
    PLAYER_EXIT,
    BOT_TIMEOUT
}

data class GameResult(
    val winnerTeamIndex: Int,
    val finalScore: List<Int>,
    val reason: GameEndReason,
    val loserSeatIndex: Int? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("winnerTeamIndex", winnerTeamIndex)
        put("finalScore", JSONArray(finalScore))
        put("reason", reason.name)
        if (loserSeatIndex != null) put("loserSeatIndex", loserSeatIndex)
    }

    companion object {
        fun fromJson(obj: JSONObject?): GameResult? {
            if (obj == null) return null
            val fArr = obj.optJSONArray("finalScore")
            val scores = if (fArr != null && fArr.length() >= 2) {
                listOf(fArr.optInt(0, 0), fArr.optInt(1, 0))
            } else listOf(0, 0)
            val reasonStr = obj.optString("reason", GameEndReason.SCORE_REACHED.name)
            val reason = try {
                GameEndReason.valueOf(reasonStr)
            } catch (_: Exception) {
                GameEndReason.SCORE_REACHED
            }
            return GameResult(
                winnerTeamIndex = obj.optInt("winnerTeamIndex", 0),
                finalScore = scores,
                reason = reason,
                loserSeatIndex = if (obj.has("loserSeatIndex")) obj.optInt("loserSeatIndex") else null
            )
        }
    }
}

data class HokmRoomInfo(
    val id: String,
    val name: String,
    val hostId: String,
    val targetScore: Int = 7, // 1, 3, 5, 7 hands
    val minLevel: Int = 0,
    val isPrivate: Boolean = false,
    val chatEnabled: Boolean = true,
    val voiceEnabled: Boolean = true,
    val status: String = "waiting", // "waiting", "playing"
    val seats: List<HokmPlayerSlot> = List(4) { HokmPlayerSlot(seatIndex = it) },
    val teamScore: List<Int> = listOf(0, 0),
    val shelem: ShelemRules? = null,
    val usesRoomShelem: Boolean = false,
    val spades: Boolean = false,
    val domino: Boolean = false,
    val dooz: String? = null,
    val pasur: Boolean = false,
    val mench: Boolean = false,
    val nard: Boolean = false
) {
    val chess get() = dooz == "chess"
    val checkers get() = dooz == "checkers"
    val gameName get() = if (chess) "شطرنج" else if (checkers) "چکرز" else if (domino) "دومینو" else if (dooz != null) "دوز" else if (pasur) "یازده" else if (mench) "منچ" else if (nard) "تخته‌نرد" else if (spades) "اسپیدز" else if (shelem == null) "حکم" else "شلم"
    val targetLabel get() = if (chess || checkers) "۲ نفره · ۸×۸" else if (dooz != null) (if (dooz == "nine") "۹ مهره‌ای" else "سه‌درسه") else if (domino || pasur) "۲ نفره · $targetScore امتیاز" else if (mench) "۴ نفره" else if (nard) "تا $targetScore امتیاز" else if (!spades && shelem == null) "$targetScore دستی" else "$targetScore امتیازی"
    val occupiedCount: Int get() = seats.count { it.isOccupied }
    val isFull: Boolean get() = occupiedCount == seats.size
    val readyToStart: Boolean get() = status == "waiting" && (!nard || isFull) && occupiedCount > 0 && seats.all { it.isEmpty || it.isReady }
}

data class HokmGameState(
    val roomId: String,
    val phase: HokmPhase,
    val players: List<HokmPlayerSlot>,
    val adminSeatIndex: Int = 0,
    val targetScore: Int = 7,
    val minLevel: Int = 0,
    val isPrivate: Boolean = false,
    val chatEnabled: Boolean = true,
    val voiceEnabled: Boolean = true,
    val hakemSeatIndex: Int = 0,
    val trumpSuit: CardSuit? = null,
    val handsPlayed: Int = 0,
    val teamScore: List<Int> = listOf(0, 0),
    val playerHands: List<List<HokmCard>> = List(4) { emptyList() },
    val remainingDeck: List<HokmCard> = emptyList(),
    val currentTrickPlays: List<TrickPlay> = emptyList(),
    val leadSeatIndex: Int = 0,
    val currentTurnSeatIndex: Int = 0,
    val teamTricksThisHand: List<Int> = listOf(0, 0),
    val completedTricks: List<CompletedTrick> = emptyList(),
    val voteEndSeats: Set<Int> = emptySet(),
    val lastHandResult: HandResult? = null,
    val gameResult: GameResult? = null,
    val stateVersion: Long = System.currentTimeMillis(),
    val rosterVersion: Int = 0,
    val matchId: String = "",
    val spades: SpadesRound? = null
) {
    companion object {
        fun teamFor(seatIndex: Int): Int = seatIndex % 2
        fun partnerOf(seatIndex: Int): Int = (seatIndex + 2) % 4
        // Reversed turn rotation direction (0 -> 3 -> 2 -> 1 -> 0)
        fun nextSeat(seatIndex: Int): Int = (seatIndex + 3) % 4

        fun fromJson(obj: JSONObject): HokmGameState {
            val phase = try {
                HokmPhase.valueOf(obj.optString("phase", HokmPhase.SELECTING_TRUMP.name))
            } catch (_: Exception) {
                HokmPhase.SELECTING_TRUMP
            }
            val pArr = obj.optJSONArray("players") ?: JSONArray()
            val players = MutableList(4) { HokmPlayerSlot(seatIndex = it) }
            for (i in 0 until pArr.length()) {
                val p = HokmPlayerSlot.fromJson(pArr.getJSONObject(i))
                if (p.seatIndex in 0..3) players[p.seatIndex] = p
            }

            val handsArr = obj.optJSONArray("playerHands") ?: JSONArray()
            val playerHands = List(4) { seat ->
                val hArr = handsArr.optJSONArray(seat) ?: JSONArray()
                val cards = mutableListOf<HokmCard>()
                for (j in 0 until hArr.length()) {
                    HokmCard.fromKey(hArr.optString(j, ""))?.let { cards.add(it) }
                }
                cards.toList()
            }

            val remArr = obj.optJSONArray("remainingDeck") ?: JSONArray()
            val remainingDeck = mutableListOf<HokmCard>()
            for (i in 0 until remArr.length()) {
                HokmCard.fromKey(remArr.optString(i, ""))?.let { remainingDeck.add(it) }
            }

            val playsArr = obj.optJSONArray("currentTrickPlays") ?: JSONArray()
            val currentPlays = mutableListOf<TrickPlay>()
            for (i in 0 until playsArr.length()) {
                TrickPlay.fromJson(playsArr.getJSONObject(i))?.let { currentPlays.add(it) }
            }

            val compArr = obj.optJSONArray("completedTricks") ?: JSONArray()
            val completedTricks = mutableListOf<CompletedTrick>()
            for (i in 0 until compArr.length()) {
                completedTricks.add(CompletedTrick.fromJson(compArr.getJSONObject(i)))
            }

            val tsArr = obj.optJSONArray("teamScore")
            val teamScore = if (tsArr != null && tsArr.length() >= 2) {
                listOf(tsArr.optInt(0, 0), tsArr.optInt(1, 0))
            } else listOf(0, 0)

            val ttArr = obj.optJSONArray("teamTricksThisHand")
            val teamTricks = if (ttArr != null && ttArr.length() >= 2) {
                listOf(ttArr.optInt(0, 0), ttArr.optInt(1, 0))
            } else listOf(0, 0)

            val vArr = obj.optJSONArray("voteEndSeats") ?: JSONArray()
            val votes = mutableSetOf<Int>()
            for (i in 0 until vArr.length()) votes.add(vArr.optInt(i))

            val trumpStr = obj.optString("trumpSuit", "")
            val trumpSuit = if (trumpStr.isNotBlank()) CardSuit.fromName(trumpStr) else null

            return HokmGameState(
                roomId = obj.optString("roomId", "HOKM"),
                phase = phase,
                players = players,
                adminSeatIndex = obj.optInt("adminSeatIndex", 0),
                targetScore = obj.optInt("targetScore", 7),
                minLevel = obj.optInt("minLevel", 0),
                isPrivate = obj.optBoolean("isPrivate", false),
                chatEnabled = obj.optBoolean("chatEnabled", true),
                voiceEnabled = obj.optBoolean("voiceEnabled", true),
                hakemSeatIndex = obj.optInt("hakemSeatIndex", 0),
                trumpSuit = trumpSuit,
                handsPlayed = obj.optInt("handsPlayed", 0),
                teamScore = teamScore,
                playerHands = playerHands,
                remainingDeck = remainingDeck,
                currentTrickPlays = currentPlays,
                leadSeatIndex = obj.optInt("leadSeatIndex", 0),
                currentTurnSeatIndex = obj.optInt("currentTurnSeatIndex", 0),
                teamTricksThisHand = teamTricks,
                completedTricks = completedTricks,
                voteEndSeats = votes,
                lastHandResult = HandResult.fromJson(obj.optJSONObject("lastHandResult")),
                gameResult = GameResult.fromJson(obj.optJSONObject("gameResult")),
                rosterVersion = obj.optInt("rosterVersion"),
                matchId = obj.optString("matchId"),
                spades = obj.optJSONObject("spades")?.let { SpadesRound.read(it) },
                stateVersion = obj.optLong("stateVersion", System.currentTimeMillis())
            )
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("roomId", roomId)
        put("phase", phase.name)
        put("matchId", matchId)
        spades?.let { put("spades", it.toJson()) }
        put("rosterVersion", rosterVersion)
        put("players", JSONArray().apply { players.forEach { put(it.toJson()) } })
        put("adminSeatIndex", adminSeatIndex)
        put("targetScore", targetScore)
        put("minLevel", minLevel)
        put("isPrivate", isPrivate)
        put("chatEnabled", chatEnabled)
        put("voiceEnabled", voiceEnabled)
        put("hakemSeatIndex", hakemSeatIndex)
        put("trumpSuit", trumpSuit?.name?.lowercase() ?: "")
        put("handsPlayed", handsPlayed)
        put("teamScore", JSONArray(teamScore))
        put("playerHands", JSONArray().apply {
            playerHands.forEach { hand ->
                put(JSONArray().apply { hand.forEach { c -> put(c.key) } })
            }
        })
        put("remainingDeck", JSONArray().apply { remainingDeck.forEach { put(it.key) } })
        put("currentTrickPlays", JSONArray().apply { currentTrickPlays.forEach { put(it.toJson()) } })
        put("leadSeatIndex", leadSeatIndex)
        put("currentTurnSeatIndex", currentTurnSeatIndex)
        put("teamTricksThisHand", JSONArray(teamTricksThisHand))
        put("completedTricks", JSONArray().apply { completedTricks.forEach { put(it.toJson()) } })
        put("voteEndSeats", JSONArray(voteEndSeats.toList()))
        if (lastHandResult != null) put("lastHandResult", lastHandResult.toJson())
        if (gameResult != null) put("gameResult", gameResult.toJson())
        put("stateVersion", stateVersion)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 5. HOKM ENGINE (100% Faithful Port of Shahsara HokmEngine)
// ─────────────────────────────────────────────────────────────────────────────
object HokmEngine {

    fun gameSeats(room: HokmRoomInfo): List<HokmPlayerSlot> = List(4) { seatIdx ->
        val existing = room.seats.getOrNull(seatIdx)
        if (existing != null && existing.isOccupied) {
            existing.copy(isConnected = true, isReady = true)
        } else {
            val persona = ShahsaraPersonas.forSeat(room.id, seatIdx)
            HokmPlayerSlot(
                seatIndex = seatIdx,
                userId = "bot_${room.id}_$seatIdx",
                displayName = persona.name,
                photoUrl = persona.photoUrl,
                isBot = true,
                isConnected = true,
                isReady = true,
                level = persona.level
            )
        }
    }

    fun createInitialGame(room: HokmRoomInfo): HokmGameState {
        val filledSeats = gameSeats(room)
        val adminSeat = filledSeats.firstOrNull { it.userId == room.hostId }?.seatIndex ?: 0
        val initialHakem = adminSeat
        val baseState = HokmGameState(
            matchId = java.util.UUID.randomUUID().toString(),
            roomId = room.id,
            spades = if (room.spades) SpadesRound() else null,
            phase = HokmPhase.WAITING_FOR_PLAYERS,
            players = filledSeats,
            adminSeatIndex = adminSeat,
            targetScore = room.targetScore,
            minLevel = room.minLevel,
            isPrivate = room.isPrivate,
            chatEnabled = room.chatEnabled,
            voiceEnabled = room.voiceEnabled,
            hakemSeatIndex = initialHakem,
            leadSeatIndex = initialHakem,
            currentTurnSeatIndex = initialHakem
        )
        return startNewHand(baseState)
    }

    fun startNewHand(state: HokmGameState): HokmGameState {
        val deck = HokmDeck.shuffled()
        state.spades?.let { previous ->
            val subsequent = state.phase == HokmPhase.HAND_COMPLETE
            val first = if (subsequent) HokmGameState.nextSeat(state.hakemSeatIndex) else state.adminSeatIndex
            return state.copy(
                phase = HokmPhase.BIDDING, trumpSuit = CardSuit.SPADE,
                spades = SpadesRound(bags = previous.bags),
                handsPlayed = state.handsPlayed + if (subsequent) 1 else 0,
                hakemSeatIndex = first, leadSeatIndex = first, currentTurnSeatIndex = first,
                playerHands = deck.chunked(13).map { sortHand(it, CardSuit.SPADE) },
                currentTrickPlays = emptyList(), completedTricks = emptyList(),
                teamTricksThisHand = listOf(0, 0), lastHandResult = null,
                stateVersion = System.currentTimeMillis()
            )
        }
        val (rawHands, remaining) = HokmDeck.dealFirst5(deck)
        val hands = rawHands.map { sortHand(it) }
        val hakem = state.hakemSeatIndex
        val nextHandsPlayed = if (state.phase == HokmPhase.HAND_COMPLETE) {
            state.handsPlayed + 1
        } else {
            state.handsPlayed
        }

        // Preserve automatic red flags for players who have >= 10 inactive auto-played turns
        val preservedVotes = mutableSetOf<Int>()
        state.players.forEach { p ->
            if (p.botRoundsPlayed >= HokmConstants.AUTO_RED_FLAG_TURN_THRESHOLD ||
                state.voteEndSeats.contains(p.seatIndex)
            ) {
                preservedVotes.add(p.seatIndex)
            }
        }

        return state.copy(
            phase = HokmPhase.SELECTING_TRUMP,
            playerHands = hands,
            remainingDeck = remaining,
            currentTrickPlays = emptyList(),
            completedTricks = emptyList(),
            teamTricksThisHand = listOf(0, 0),
            hakemSeatIndex = hakem,
            handsPlayed = nextHandsPlayed,
            leadSeatIndex = hakem,
            currentTurnSeatIndex = hakem,
            trumpSuit = null,
            lastHandResult = null,
            voteEndSeats = preservedVotes,
            stateVersion = System.currentTimeMillis()
        )
    }

    fun selectTrump(
        state: HokmGameState,
        seatIndex: Int,
        trump: CardSuit,
        isAutoPlay: Boolean = false
    ): Pair<HokmGameState?, String?> {
        if (state.phase != HokmPhase.SELECTING_TRUMP) {
            return Pair(null, null)
        }
        if (seatIndex != state.hakemSeatIndex) {
            return Pair(null, null)
        }

        val (updatedPlayers, updatedVotes, timedOutState) = applyPlayerTurnActivity(
            state = state,
            seatIndex = seatIndex,
            isAutoPlay = isAutoPlay
        )
        if (timedOutState != null) {
            return Pair(timedOutState, null)
        }

        val fullHands = HokmDeck.dealRemaining(state.playerHands, state.remainingDeck)
        val sortedHands = fullHands.map { sortHand(it, trump) }

        return Pair(
            state.copy(
                phase = HokmPhase.PLAYING,
                trumpSuit = trump,
                playerHands = sortedHands,
                remainingDeck = emptyList(),
                players = updatedPlayers,
                voteEndSeats = updatedVotes,
                leadSeatIndex = state.hakemSeatIndex,
                currentTurnSeatIndex = state.hakemSeatIndex,
                stateVersion = System.currentTimeMillis()
            ),
            null
        )
    }

    private fun applyPlayerTurnActivity(
        state: HokmGameState,
        seatIndex: Int,
        isAutoPlay: Boolean
    ): Triple<List<HokmPlayerSlot>, Set<Int>, HokmGameState?> {
        val updatedPlayers = state.players.toMutableList()
        val updatedVotes = state.voteEndSeats.toMutableSet()
        val slot = updatedPlayers.getOrNull(seatIndex) ?: return Triple(updatedPlayers, updatedVotes, null)

        if (!slot.isBot && !slot.userId.isNullOrBlank()) {
            if (isAutoPlay) {
                val newRounds = slot.botRoundsPlayed + 1
                if (newRounds >= HokmConstants.MAX_INACTIVE_TURNS_BEFORE_KICK) {
                    val exitTeam = HokmGameState.teamFor(seatIndex)
                    val opponentTeam = 1 - exitTeam
                    val finalScore = state.teamScore.toMutableList()
                    finalScore[opponentTeam] = state.targetScore
                    updatedPlayers[seatIndex] = slot.copy(
                        botRoundsPlayed = HokmConstants.MAX_INACTIVE_TURNS_BEFORE_KICK,
                        isConnected = false
                    )
                    val gameOverState = state.copy(
                        phase = HokmPhase.GAME_OVER,
                        players = updatedPlayers,
                        voteEndSeats = updatedVotes + seatIndex,
                        teamScore = finalScore,
                        gameResult = GameResult(
                            winnerTeamIndex = opponentTeam,
                            finalScore = finalScore,
                            reason = GameEndReason.BOT_TIMEOUT,
                            loserSeatIndex = seatIndex
                        ),
                        stateVersion = System.currentTimeMillis()
                    )
                    return Triple(updatedPlayers, updatedVotes, gameOverState)
                }
                updatedPlayers[seatIndex] = slot.copy(botRoundsPlayed = newRounds)
                if (newRounds >= HokmConstants.AUTO_RED_FLAG_TURN_THRESHOLD) {
                    updatedVotes.add(seatIndex)
                }
            } else {
                // Human played manually -> clear yellow/red inactivity state
                val hadAutoRedFlag = slot.botRoundsPlayed >= HokmConstants.AUTO_RED_FLAG_TURN_THRESHOLD
                updatedPlayers[seatIndex] = slot.copy(
                    botRoundsPlayed = 0,
                    isConnected = true
                )
                if (hadAutoRedFlag) {
                    updatedVotes.remove(seatIndex)
                }
            }
        }
        return Triple(updatedPlayers, updatedVotes, null)
    }

    fun sortHand(hand: List<HokmCard>, trumpSuit: CardSuit? = null): List<HokmCard> {
        val suitOrder = when (trumpSuit) {
            CardSuit.SPADE -> listOf(CardSuit.SPADE, CardSuit.HEART, CardSuit.CLUB, CardSuit.DIAMOND)
            CardSuit.HEART -> listOf(CardSuit.HEART, CardSuit.SPADE, CardSuit.DIAMOND, CardSuit.CLUB)
            CardSuit.CLUB -> listOf(CardSuit.CLUB, CardSuit.DIAMOND, CardSuit.SPADE, CardSuit.HEART)
            CardSuit.DIAMOND -> listOf(CardSuit.DIAMOND, CardSuit.CLUB, CardSuit.HEART, CardSuit.SPADE)
            null -> listOf(CardSuit.SPADE, CardSuit.HEART, CardSuit.CLUB, CardSuit.DIAMOND)
        }
        return hand.sortedWith { a, b ->
            val suitCmp = suitOrder.indexOf(a.suit).compareTo(suitOrder.indexOf(b.suit))
            if (suitCmp != 0) suitCmp else b.rankValue.compareTo(a.rankValue)
        }
    }

    fun legalCards(hand: List<HokmCard>, currentPlays: List<TrickPlay>): List<HokmCard> {
        if (currentPlays.isEmpty()) return hand
        val ledSuit = currentPlays.first().card.suit
        val sameSuit = hand.filter { it.suit == ledSuit }
        return if (sameSuit.isNotEmpty()) sameSuit else hand
    }

    fun bid(state: HokmGameState, seat: Int, value: Int, auto: Boolean = false): HokmGameState? {
        val round = state.spades ?: return null
        if (state.phase != HokmPhase.BIDDING || seat !in 0..3 || seat != state.currentTurnSeatIndex ||
            value !in 0..13 || round.bids[seat] != -1) return null
        val (players, votes, timeout) = applyPlayerTurnActivity(state, seat, auto)
        if (timeout != null) return timeout
        val bids = round.bids.toMutableList().apply { set(seat, value) }
        return state.copy(
            spades = round.copy(bids = bids), players = players, voteEndSeats = votes,
            currentTurnSeatIndex = HokmGameState.nextSeat(seat),
            phase = if (-1 in bids) HokmPhase.BIDDING else HokmPhase.PLAYING,
            stateVersion = System.currentTimeMillis()
        )
    }

    fun legalCards(state: HokmGameState, hand: List<HokmCard>): List<HokmCard> {
        if (state.spades != null && state.currentTrickPlays.isEmpty() &&
            state.completedTricks.none { trick -> trick.plays.any { it.card.suit == CardSuit.SPADE } }) {
            return hand.filter { it.suit != CardSuit.SPADE }.ifEmpty { hand }
        }
        return legalCards(hand, state.currentTrickPlays)
    }

    fun playCard(
        state: HokmGameState,
        seatIndex: Int,
        card: HokmCard,
        isAutoPlay: Boolean = false
    ): Pair<HokmGameState?, String?> {
        if (state.phase != HokmPhase.PLAYING) {
            return Pair(null, null)
        }
        if (seatIndex != state.currentTurnSeatIndex) {
            return Pair(null, null)
        }
        val hand = state.playerHands.getOrNull(seatIndex)?.toMutableList()
            ?: return Pair(null, null)
        if (!hand.contains(card)) {
            return Pair(null, null)
        }

        if (card !in legalCards(state, hand)) return Pair(null, null)

        val (updatedPlayers, updatedVotes, timedOutState) = applyPlayerTurnActivity(
            state = state,
            seatIndex = seatIndex,
            isAutoPlay = isAutoPlay
        )
        if (timedOutState != null) {
            return Pair(timedOutState, null)
        }

        hand.remove(card)
        val newHands = state.playerHands.mapIndexed { idx, old ->
            if (idx == seatIndex) hand.toList() else old
        }
        val newPlays = state.currentTrickPlays + TrickPlay(seatIndex, card)

        // If 4th card of the trick is played, pause briefly in TRICK_COMPLETE so all 4 cards are visible
        if (newPlays.size == 4) {
            return Pair(
                state.copy(
                    phase = HokmPhase.TRICK_COMPLETE,
                    currentTrickPlays = newPlays,
                    playerHands = newHands,
                    players = updatedPlayers,
                    voteEndSeats = updatedVotes,
                    stateVersion = System.currentTimeMillis()
                ),
                null
            )
        }

        // Reversed turn rotation order within each trick
        val nextTurn = (state.leadSeatIndex - newPlays.size + 16) % 4
        return Pair(
            state.copy(
                currentTrickPlays = newPlays,
                playerHands = newHands,
                players = updatedPlayers,
                voteEndSeats = updatedVotes,
                currentTurnSeatIndex = nextTurn,
                stateVersion = System.currentTimeMillis()
            ),
            null
        )
    }

    /**
     * Resolves a 4-card completed trick after the brief table display pause.
     */
    fun finalizeCompletedTrick(state: HokmGameState): HokmGameState {
        val plays = state.currentTrickPlays
        if (plays.size < 4) return state

        val trump = state.trumpSuit
        val ledSuit = plays.first().card.suit

        var winnerIdx = 0
        var winnerCard = plays.first().card
        for (i in 1 until 4) {
            val candidate = plays[i].card
            if (beats(candidate, winnerCard, ledSuit, trump)) {
                winnerCard = candidate
                winnerIdx = i
            }
        }

        val winnerSeat = plays[winnerIdx].seatIndex
        val winnerTeam = HokmGameState.teamFor(winnerSeat)

        val completedTrick = CompletedTrick(plays = plays, winnerSeatIndex = winnerSeat)
        val newCompleted = state.completedTricks + completedTrick
        val newTeamTricks = state.teamTricksThisHand.toMutableList()
        newTeamTricks[winnerTeam] = newTeamTricks[winnerTeam] + 1

        // Hand ends as soon as any team reaches 7 tricks!
        if (state.spades == null && (newTeamTricks[0] >= HokmConstants.TRICK_COUNT_TO_WIN_HAND ||
            newTeamTricks[1] >= HokmConstants.TRICK_COUNT_TO_WIN_HAND)
        ) {
            return resolveHand(state, state.playerHands, newCompleted, newTeamTricks)
        }

        val collected = state.copy(
            phase = HokmPhase.PLAYING,
            currentTrickPlays = emptyList(),
            leadSeatIndex = winnerSeat,
            currentTurnSeatIndex = winnerSeat,
            teamTricksThisHand = newTeamTricks,
            completedTricks = newCompleted,
            stateVersion = System.currentTimeMillis()
        )
        return if (state.spades != null && newCompleted.size == 13) state.spades.finish(collected) else collected
    }

    fun beats(
        candidate: HokmCard,
        current: HokmCard,
        ledSuit: CardSuit,
        trump: CardSuit?
    ): Boolean {
        val cIsTrump = trump != null && candidate.suit == trump
        val wIsTrump = trump != null && current.suit == trump

        if (cIsTrump && !wIsTrump) return true
        if (!cIsTrump && wIsTrump) return false
        if (cIsTrump && wIsTrump) return candidate.rankValue > current.rankValue

        if (candidate.suit == ledSuit && current.suit == ledSuit) {
            return candidate.rankValue > current.rankValue
        }
        if (candidate.suit == ledSuit) return true
        return false
    }

    fun concedeHand(state: HokmGameState, seat: Int): HokmGameState {
        if (state.phase !in listOf(HokmPhase.PLAYING, HokmPhase.TRICK_COMPLETE)) return state
        val tricks = state.teamTricksThisHand.toMutableList()
        tricks[1 - HokmGameState.teamFor(seat)] = HokmConstants.TRICK_COUNT_TO_WIN_HAND
        return resolveHand(state, state.playerHands, state.completedTricks, tricks, conceded = true)
    }

    private fun resolveHand(
        state: HokmGameState,
        finalHands: List<List<HokmCard>>,
        allTricks: List<CompletedTrick>,
        teamTricks: List<Int>,
        conceded: Boolean = false
    ): HokmGameState {
        val hakemTeam = HokmGameState.teamFor(state.hakemSeatIndex)
        val nonHakemTeam = 1 - hakemTeam

        val hakemTricks = teamTricks[hakemTeam]

        val hakemWon = hakemTricks >= HokmConstants.TRICK_COUNT_TO_WIN_HAND
        val winnerTeam = if (hakemWon) hakemTeam else nonHakemTeam
        val isKoot = !conceded && teamTricks[1 - winnerTeam] == 0
        val isHakemKoot = isKoot && !hakemWon
        val pointsAwarded = when {
            isHakemKoot -> HokmConstants.KOOT_BY_HAKEM_SCORE
            isKoot -> HokmConstants.KOOT_BY_NON_HAKEM_SCORE
            else -> HokmConstants.NORMAL_WIN_SCORE
        }
        val newScore = state.teamScore.toMutableList()
        newScore[winnerTeam] += pointsAwarded
        val newHakemSeat = if (hakemWon) state.hakemSeatIndex else HokmGameState.nextSeat(state.hakemSeatIndex)
        val handResult = HandResult(
            winnerTeamIndex = winnerTeam,
            teamTricks0 = teamTricks[0],
            teamTricks1 = teamTricks[1],
            isKoot = isKoot,
            isHakemKoot = isHakemKoot,
            pointsAwarded = pointsAwarded,
            newHakemSeatIndex = newHakemSeat,
            conceded = conceded
        )

        val gameOver = newScore[0] >= state.targetScore || newScore[1] >= state.targetScore
        if (gameOver) {
            val gameWinner = if (newScore[0] >= state.targetScore) 0 else 1
            return state.copy(
                phase = HokmPhase.GAME_OVER,
                currentTrickPlays = emptyList(),
                playerHands = finalHands,
                completedTricks = allTricks,
                teamTricksThisHand = teamTricks,
                teamScore = newScore,
                hakemSeatIndex = newHakemSeat,
                lastHandResult = handResult,
                gameResult = GameResult(
                    winnerTeamIndex = gameWinner,
                    finalScore = newScore,
                    reason = GameEndReason.SCORE_REACHED
                ),
                stateVersion = System.currentTimeMillis()
            )
        }

        return state.copy(
            phase = HokmPhase.HAND_COMPLETE,
            currentTrickPlays = emptyList(),
            playerHands = finalHands,
            completedTricks = allTricks,
            teamTricksThisHand = teamTricks,
            teamScore = newScore,
            hakemSeatIndex = newHakemSeat,
            lastHandResult = handResult,
            stateVersion = System.currentTimeMillis()
        )
    }

    fun voteToEnd(state: HokmGameState, seatIndex: Int): HokmGameState {
        val newVotes = state.voteEndSeats + seatIndex
        if (newVotes.size >= HokmConstants.VOTES_TO_END_REQUIRED) {
            return state.copy(
                phase = HokmPhase.GAME_OVER,
                voteEndSeats = newVotes,
                gameResult = GameResult(
                    winnerTeamIndex = -1,
                    finalScore = state.teamScore,
                    reason = GameEndReason.VOTE_END
                ),
                stateVersion = System.currentTimeMillis()
            )
        }
        return state.copy(
            voteEndSeats = newVotes,
            stateVersion = System.currentTimeMillis()
        )
    }

    fun unvoteToEnd(state: HokmGameState, seatIndex: Int): HokmGameState {
        return state.copy(
            voteEndSeats = state.voteEndSeats - seatIndex,
            stateVersion = System.currentTimeMillis()
        )
    }

    fun playerExit(state: HokmGameState, seatIndex: Int): HokmGameState {
        val exitTeam = HokmGameState.teamFor(seatIndex)
        val opponentTeam = 1 - exitTeam
        val finalScore = state.teamScore.toMutableList()
        finalScore[opponentTeam] = state.targetScore

        return state.copy(
            phase = HokmPhase.GAME_OVER,
            gameResult = GameResult(
                winnerTeamIndex = opponentTeam,
                finalScore = finalScore,
                reason = GameEndReason.PLAYER_EXIT,
                loserSeatIndex = seatIndex
            ),
            stateVersion = System.currentTimeMillis()
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 6. HOKM BOT AI (Exact Port of Shahsara HokmBot)
// ─────────────────────────────────────────────────────────────────────────────
object HokmBot {

    fun chooseTrump(hand: List<HokmCard>): CardSuit {
        val counts = mutableMapOf<CardSuit, Int>()
        val highCounts = mutableMapOf<CardSuit, Int>()

        for (suit in CardSuit.entries) {
            val suitCards = hand.filter { it.suit == suit }
            counts[suit] = suitCards.size
            highCounts[suit] = suitCards.count { it.rankValue >= CardRank.JACK.rankValue }
        }

        return CardSuit.entries.reduce { a, b ->
            val ca = counts[a] ?: 0
            val cb = counts[b] ?: 0
            if (ca != cb) {
                if (ca > cb) a else b
            } else {
                val ha = highCounts[a] ?: 0
                val hb = highCounts[b] ?: 0
                if (ha >= hb) a else b
            }
        }
    }

    fun chooseCard(state: HokmGameState): HokmCard {
        val seat = state.currentTurnSeatIndex
        val legal = HokmEngine.legalCards(state, state.playerHands[seat])
        val plays = state.currentTrickPlays
        val round = state.spades
        if (round != null) {
            val team = seat % 2
            val partner = HokmGameState.partnerOf(seat)
            val fulfilled = state.teamTricksThisHand[team] >= round.bids[seat] + round.bids[partner]
            val avoidTrick = round.bids[seat] == 0 || (fulfilled && round.bids[partner] != 0)
            if (plays.isEmpty()) {
                return if (avoidTrick) legal.minBy { it.rankValue } else legal.maxBy { it.rankValue }
            }
            val winner = currentWinner(plays, state.trumpSuit)
            val winning = legal.filter { HokmEngine.beats(it, winner.card, plays.first().card.suit, state.trumpSuit) }
            if (winner.seatIndex == partner && round.bids[partner] == 0) {
                winning.minByOrNull { it.rankValue }?.let { return it }
            }
            if (avoidTrick) {
                legal.filterNot { it in winning }.maxByOrNull { it.rankValue }?.let { return it }
            }
        }
        return chooseCard(legal, plays, state.trumpSuit, seat)
    }

    fun chooseCard(
        hand: List<HokmCard>,
        currentPlays: List<TrickPlay>,
        trump: CardSuit?,
        mySeat: Int
    ): HokmCard {
        val legal = HokmEngine.legalCards(hand, currentPlays)
        if (legal.isEmpty()) return hand.first()
        if (currentPlays.isEmpty()) {
            return chooseLead(legal, trump)
        }
        return chooseFollow(legal, currentPlays, trump, mySeat)
    }

    private fun chooseLead(legal: List<HokmCard>, trump: CardSuit?): HokmCard {
        val nonTrump = if (trump == null) legal else legal.filter { it.suit != trump }
        if (nonTrump.isNotEmpty()) {
            return nonTrump.maxByOrNull { it.rankValue } ?: nonTrump.first()
        }
        return legal.minByOrNull { it.rankValue } ?: legal.first()
    }

    private fun chooseFollow(
        legal: List<HokmCard>,
        currentPlays: List<TrickPlay>,
        trump: CardSuit?,
        mySeat: Int
    ): HokmCard {
        val currentWinnerPlay = currentWinner(currentPlays, trump)
        val partnerSeat = HokmGameState.partnerOf(mySeat)
        val partnerIsWinning = currentWinnerPlay.seatIndex == partnerSeat

        if (partnerIsWinning) {
            return legal.minByOrNull { it.rankValue } ?: legal.first()
        }

        val ledSuit = currentPlays.first().card.suit
        val canBeat = legal.filter { c ->
            HokmEngine.beats(c, currentWinnerPlay.card, ledSuit, trump)
        }
        if (canBeat.isNotEmpty()) {
            return canBeat.minByOrNull { it.rankValue } ?: canBeat.first()
        }

        return legal.minByOrNull { it.rankValue } ?: legal.first()
    }

    private fun currentWinner(plays: List<TrickPlay>, trump: CardSuit?): TrickPlay {
        val ledSuit = plays.first().card.suit
        var winner = plays.first()
        for (i in 1 until plays.size) {
            if (HokmEngine.beats(plays[i].card, winner.card, ledSuit, trump)) {
                winner = plays[i]
            }
        }
        return winner
    }
}
