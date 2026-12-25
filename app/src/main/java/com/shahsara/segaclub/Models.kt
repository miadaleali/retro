package com.shahsara.segaclub

data class UserProfile(
    val id: String,
    val email: String = "",
    val username: String,
    val displayName: String,
    val photoUrl: String = "",
    val avatarColor: String = "#FF5722",
    val bio: String = "بازیکن کلوپ سگا 🎮",
    val age: Int = 0,
    val gender: String = "",
    val profileCompleted: Boolean = false,
    val emailVerified: Boolean = false,
    val wins: Int = 0,
    val gamesPlayed: Int = 0,
    val online: Boolean = true,
    val inRoom: Boolean = false,
    val isFriend: Boolean = false,
    val requestSent: Boolean = false,
    val requestReceived: Boolean = false,
    val isBlocked: Boolean = false,
    val hokmPoints: Int = 0
)

enum class RetroConsole(val key: String, val titleFa: String, val extension: String,
                       val nativeId: Int, val coreBuild: String) {
    SEGA("sega","سگا","md",0,"gx-20723c106d23177d"),
    NES("nintendo_nes","میکرو","nes",1,"fceumm-dbf81a1e9dcc1610"),
    SNES("super_nintendo","سوپر نینتندو","sfc",2,"snes9x-ec951653ffb6c888")
}

data class SegaGame(
    val id: String,
    val title: String,
    val titleFa: String,
    val genre: String,
    val players: String,
    val romUrl: String,
    val coverColor: String,
    val badge: String,
    val console: RetroConsole = RetroConsole.SEGA,
    val coverUrl: String = "",
    val variant: String = "",
    val sha256: String = "",
    val byteSize: Long = 0
)

data class RoomSeat(
    val id: String,
    val username: String,
    val displayName: String,
    val photoUrl: String = "",
    val avatarColor: String,
    val controller: Int, // 1 or 2
    val ready: Boolean = true,
    val endVote: Boolean = false
)

data class GameRoom(
    val id: String,
    val name: String,
    val game: SegaGame,
    val hostId: String,
    val isPrivate: Boolean,
    val chatEnabled: Boolean,
    val voiceEnabled: Boolean,
    val status: String, // "waiting", "ready", "playing"
    val seat1: RoomSeat?,
    val seat2: RoomSeat?,
    val solo: Boolean = false,
    val supportsSolo: Boolean = false,
    val localSolo: Boolean = false,
    val nardRound: Int = 0,
    val nardTarget: Int = 1,
    val nardScore: List<Int>? = null,
    val consoleRound: Int? = null
)

internal fun localSoloRoom(user: UserProfile, game: SegaGame) = GameRoom(
    id = "local-${game.id}", name = game.titleFa, game = game, hostId = user.id,
    isPrivate = true, chatEnabled = false, voiceEnabled = false, status = "playing",
    seat1 = RoomSeat(user.id, user.username, user.displayName, user.photoUrl, user.avatarColor, 1),
    seat2 = null, solo = true, localSolo = true
)

data class RoomInvitePayload(
    val roomId: String,
    val gameTitle: String,
    val isPrivate: Boolean
)

data class ChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderUsername: String = "",
    val senderPhotoUrl: String = "",
    val avatarColor: String = "#FF5722",
    val text: String,
    val controller: Int = 0,
    val roomInvite: RoomInvitePayload? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class ShahsaraGameCatalogItem(
    val id: String,
    val titleFa: String,
    val subtitleFa: String,
    val iconAsset: String,
    val isSegaConsole: Boolean = false,
    val badgeText: String = "آنلاین"
)

val SHAHSARA_AVATARS = listOf(
    "150470-OU12FF-601.png",
    "150470-OU12FF-601d.png",
    "150470-OU12FF-601d1.png",
    "150470-OU12FF-601e.png",
    "150470-OU12FF-601j.png",
    "150470-OU12FF-601jk.png",
    "150470-OU12FF-601lk.png",
    "150470-OU12FF-601mm.png",
    "150470-OU12FF-601vb.png",
    "155151-OV6OA6-666.png",
    "155151-OV6OA6-666bh.png",
    "155151-OV6OA6-666d.png",
    "155151-OV6OA6-666dtu.png",
    "155151-OV6OA6-666e.png",
    "155151-OV6OA6-666k.png",
    "155151-OV6OA6-666l.png",
    "155151-OV6OA6-666re.png",
    "155151-OV6OA6-666v.png",
    "155152-OUKZLX-283.png",
    "155152-OUKZLX-28323.png",
    "155152-OUKZLX-2832b.png",
    "155152-OUKZLX-2833.png",
    "155152-OUKZLX-28334.png",
    "155152-OUKZLX-2838.png",
    "155152-OUKZLX-283d.png",
    "155152-OUKZLX-283dg.png",
    "155152-OUKZLX-283q.png"
)

val SHAHSARA_RETRO_GAMES = listOf(
    ShahsaraGameCatalogItem(
        id = "sega",
        titleFa = "سگا",
        subtitleFa = "SEGA GENESIS",
        iconAsset = "game_icons/sega.png",
        isSegaConsole = true,
        badgeText = "فعال • ۲ نفره"
    ),
    ShahsaraGameCatalogItem(
        id = "super_nintendo",
        titleFa = "سوپر نینتندو",
        subtitleFa = "SUPER NINTENDO",
        iconAsset = "game_icons/super_nintendo.png",
        isSegaConsole = false,
        badgeText = "نوستالژی"
    ),
    ShahsaraGameCatalogItem(
        id = "nintendo_nes",
        titleFa = "میکرو",
        subtitleFa = "NINTENDO NES",
        iconAsset = "game_icons/nintendo_nes.png",
        isSegaConsole = false,
        badgeText = "نوستالژی"
    ),
    ShahsaraGameCatalogItem(
        id = "ps1",
        titleFa = "پلی‌استیشن ۱",
        subtitleFa = "PLAYSTATION 1",
        iconAsset = "game_icons/ps1.png",
        isSegaConsole = false,
        badgeText = "نوستالژی"
    )
)

val SHAHSARA_CARD_GAMES = listOf(
    ShahsaraGameCatalogItem(
        id = "hokm",
        titleFa = "حکم",
        subtitleFa = "HOKM",
        iconAsset = "game_icons/hokm.png"
    ),
    ShahsaraGameCatalogItem(
        id = "shelem",
        titleFa = "شلم",
        subtitleFa = "SHELEM",
        iconAsset = "game_icons/shelem.png"
    ),
    ShahsaraGameCatalogItem(
        id = "11",
        titleFa = "یازده",
        subtitleFa = "PASOR 11",
        iconAsset = "game_icons/11.png"
    ),
    ShahsaraGameCatalogItem(
        id = "backgammon",
        titleFa = "تخته‌نرد",
        subtitleFa = "BACKGAMMON",
        iconAsset = "game_icons/backgammon.png"
    ),
    ShahsaraGameCatalogItem(
        id = "spades",
        titleFa = "اسپیدز",
        subtitleFa = "SPADES",
        iconAsset = "game_icons/spades.png"
    ),
    ShahsaraGameCatalogItem(
        id = "mench",
        titleFa = "منچ",
        subtitleFa = "LUDO",
        iconAsset = "game_icons/mench.png"
    ),
    ShahsaraGameCatalogItem(
        id = "chess",
        titleFa = "شطرنج",
        subtitleFa = "CHESS",
        iconAsset = "game_icons/chess.png"
    ),
    ShahsaraGameCatalogItem(
        id = "domino",
        titleFa = "دومینو",
        subtitleFa = "DOMINO",
        iconAsset = "game_icons/domino.png"
    ),
    ShahsaraGameCatalogItem(
        id = "dooz",
        titleFa = "دوز",
        subtitleFa = "MEN'S MORRIS",
        iconAsset = "game_icons/dooz.png"
    ),
    ShahsaraGameCatalogItem(
        id = "checkers",
        titleFa = "چکرز",
        subtitleFa = "CHECKERS",
        iconAsset = "game_icons/checkers.png"
    )
)

internal const val NARD_ROOM_PREFIX = "تخته‌نرد · "
internal val GameRoom.isNard get() = game.id=="backgammon" || name.startsWith(NARD_ROOM_PREFIX)
