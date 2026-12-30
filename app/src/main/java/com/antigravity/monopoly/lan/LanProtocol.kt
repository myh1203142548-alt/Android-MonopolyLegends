package com.antigravity.monopoly.lan

import com.antigravity.monopoly.model.AiDifficulty
import com.antigravity.monopoly.model.GameCommand
import com.antigravity.monopoly.model.GameState

object LanConstants {
    const val MAGIC = "DFW_LAN_GAME_V1"
    const val DEFAULT_TCP_PORT = 39688
    const val DEFAULT_UDP_PORT = 39689
    const val BEACON_INTERVAL_MS = 1_400L
    const val HEARTBEAT_INTERVAL_MS = 3_500L
    const val ROOM_STALE_TIMEOUT_MS = 5_500L
    const val HOST_CLIENT_ID = "HOST"
}

data class LanLobbySeat(
    val seatIndex: Int,
    val clientId: String,
    val name: String,
    val avatar: String,
    val colorSlot: Int,
    val isHost: Boolean = false,
    val isAi: Boolean = false,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val isConnected: Boolean = true
)

data class DiscoveredLanRoom(
    val roomId: String,
    val roomName: String,
    val hostName: String,
    val hostAvatar: String,
    val hostIp: String,
    val tcpPort: Int,
    val currentPlayers: Int,
    val maxPlayers: Int = 4,
    val startingCash: Int = 15000,
    val maxRounds: Int = 40,
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class UdpRoomBeacon(
    val magic: String = LanConstants.MAGIC,
    val type: String = "BEACON",
    val roomId: String = "",
    val roomName: String = "",
    val hostName: String = "",
    val hostAvatar: String = "🎩",
    val tcpPort: Int = LanConstants.DEFAULT_TCP_PORT,
    val currentPlayers: Int = 1,
    val maxPlayers: Int = 4,
    val startingCash: Int = 15000,
    val maxRounds: Int = 40
)

data class LanTcpPacket(
    val magic: String = LanConstants.MAGIC,
    val type: String,
    val clientId: String? = null,
    val playerName: String? = null,
    val playerAvatar: String? = null,
    val roomName: String? = null,
    val seats: List<LanLobbySeat>? = null,
    val startingCash: Int? = null,
    val maxRounds: Int? = null,
    val useDualDice: Boolean? = null,
    val command: GameCommand? = null,
    val gameState: GameState? = null,
    val chatText: String? = null,
    val sentAtMs: Long? = null
) {
    companion object {
        const val TYPE_HELLO = "HELLO"
        const val TYPE_LOBBY_UPDATE = "LOBBY_UPDATE"
        const val TYPE_ROOM_FULL = "ROOM_FULL"
        const val TYPE_START_MATCH = "START_MATCH"
        const val TYPE_GAME_COMMAND = "GAME_COMMAND"
        const val TYPE_STATE_SYNC = "STATE_SYNC"
        const val TYPE_QUICK_CHAT = "QUICK_CHAT"
        const val TYPE_PING = "PING"
        const val TYPE_PONG = "PONG"
        const val TYPE_BYE = "BYE"
    }
}
