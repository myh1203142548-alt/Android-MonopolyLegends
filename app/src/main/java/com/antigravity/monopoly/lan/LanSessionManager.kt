package com.antigravity.monopoly.lan

import android.content.Context
import android.net.wifi.WifiManager
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.model.AiDifficulty
import com.antigravity.monopoly.model.GameCommand
import com.antigravity.monopoly.model.GameState
import com.antigravity.monopoly.model.PlayerSetupSlot
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.*
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class LanConnectionState {
    IDLE,
    HOSTING_LOBBY,
    SCANNING,
    CONNECTING,
    GUEST_IN_LOBBY,
    IN_GAME
}

data class LanLobbyUiState(
    val state: LanConnectionState = LanConnectionState.IDLE,
    val isHost: Boolean = false,
    val localClientId: String = UUID.randomUUID().toString().take(10),
    val roomName: String = "大富翁联机房",
    val localInterfaces: List<LocalInterfaceInfo> = emptyList(),
    val boundTcpPort: Int = LanConstants.DEFAULT_TCP_PORT,
    val hostIp: String? = null,
    val seats: List<LanLobbySeat> = emptyList(),
    val startingCash: Int = 15000,
    val maxRounds: Int = 40,
    val useDualDice: Boolean = true,
    val discoveredRooms: List<DiscoveredLanRoom> = emptyList(),
    val rttMs: Long? = null,
    val statusText: String = "未连接",
    val errorText: String? = null
)

sealed interface LanSessionEvent {
    data class GuestStartedMatch(
        val initialState: GameState,
        val localClientId: String
    ) : LanSessionEvent

    data class HostReceivedGuestCommand(
        val senderClientId: String,
        val command: GameCommand
    ) : LanSessionEvent

    data class GuestReceivedStateSync(
        val syncedState: GameState
    ) : LanSessionEvent

    data class GuestDisconnectedDuringGame(
        val clientId: String,
        val guestName: String
    ) : LanSessionEvent

    data class HostDisconnected(
        val reason: String
    ) : LanSessionEvent

    data class QuickChatReceived(
        val senderName: String,
        val senderAvatar: String,
        val message: String
    ) : LanSessionEvent
}

/**
 * Multi-client (2..4 players + optional AI bots) LAN Multiplayer session manager.
 * - Host runs an authoritative ServerSocket accepting up to 3 Guests + UDP discovery beacon.
 * - Guests discover rooms automatically via UDP or connect via IP:Port directly.
 */
class LanSessionManager(
    private val appContext: Context? = null,
    private val udpPort: Int = LanConstants.DEFAULT_UDP_PORT,
    private val enableUdpDiscovery: Boolean = true
) {
    private class ClientConnection(
        val clientId: String,
        var name: String,
        var avatar: String,
        val socket: Socket,
        val writer: BufferedWriter,
        val writeMutex: Mutex = Mutex()
    )

    private val gson = Gson()
    private val supervisor = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + supervisor)
    private val seatsLock = Any()
    private val hostBroadcastMutex = Mutex()

    private val guestClientId = "GUEST_" + UUID.randomUUID().toString().take(8)

    private val _uiState = MutableStateFlow(
        LanLobbyUiState(
            localClientId = guestClientId,
            localInterfaces = LanNetworkUtils.getActiveLanInterfaces()
        )
    )
    val uiState: StateFlow<LanLobbyUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<LanSessionEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<LanSessionEvent> = _events.asSharedFlow()

    private val hostConnections = ConcurrentHashMap<String, ClientConnection>()
    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var guestSocket: Socket? = null
    @Volatile
    private var guestWriter: BufferedWriter? = null
    private val guestWriteMutex = Mutex()
    @Volatile
    private var udpSocket: DatagramSocket? = null
    @Volatile
    private var multicastLock: WifiManager.MulticastLock? = null

    private var acceptJob: Job? = null
    private var discoveryJob: Job? = null
    private var heartbeatJob: Job? = null
    private var guestSessionJob: Job? = null

    private var currentRoomId: String = UUID.randomUUID().toString().take(8)

    fun refreshInterfaces() {
        _uiState.update { it.copy(localInterfaces = LanNetworkUtils.getActiveLanInterfaces()) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorText = null) }
    }

    // =========================================================================
    // HOST MODE (2~4 Players + AI Bot Fillers)
    // =========================================================================

    fun startHosting(
        roomName: String,
        hostName: String,
        hostAvatar: String,
        preferredPort: Int = LanConstants.DEFAULT_TCP_PORT,
        startingCash: Int = 15000,
        maxRounds: Int = 40,
        useDualDice: Boolean = true
    ) {
        stopAll(silent = true)
        currentRoomId = UUID.randomUUID().toString().take(8)
        val cleanHostName = hostName.trim().ifBlank { "房主" }
        val cleanRoomName = roomName.trim().ifBlank { "${cleanHostName}的大富翁房" }

        val hostSeat = LanLobbySeat(
            seatIndex = 0,
            clientId = LanConstants.HOST_CLIENT_ID,
            name = cleanHostName,
            avatar = hostAvatar.ifBlank { "🎩" },
            colorSlot = 0,
            isHost = true,
            isAi = false,
            isConnected = true
        )

        acceptJob = scope.launch {
            try {
                val srv = try {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(preferredPort))
                    }
                } catch (_: Exception) {
                    ServerSocket(0)
                }
                serverSocket = srv
                val actualPort = srv.localPort
                val interfaces = LanNetworkUtils.getActiveLanInterfaces()

                _uiState.update {
                    it.copy(
                        state = LanConnectionState.HOSTING_LOBBY,
                        isHost = true,
                        localClientId = LanConstants.HOST_CLIENT_ID,
                        roomName = cleanRoomName,
                        localInterfaces = interfaces,
                        boundTcpPort = actualPort,
                        hostIp = interfaces.firstOrNull()?.ipAddress,
                        seats = listOf(hostSeat),
                        startingCash = startingCash,
                        maxRounds = maxRounds,
                        useDualDice = useDualDice,
                        rttMs = null,
                        statusText = "房间已建立，等待好友加入或添加 AI 补位（最多 4 人）…",
                        errorText = null
                    )
                }

                if (enableUdpDiscovery) {
                    startHostBeaconLoop(actualPort)
                }

                startHostHeartbeatLoop()

                while (isActive && !srv.isClosed) {
                    val clientSock = srv.accept()
                    launch {
                        handleAcceptedClientOnHost(clientSock)
                    }
                }
            } catch (e: Exception) {
                if (isActive && _uiState.value.state == LanConnectionState.HOSTING_LOBBY) {
                    _uiState.update {
                        it.copy(
                            state = LanConnectionState.IDLE,
                            statusText = "建房失败",
                            errorText = "无法创建局域网房间: ${e.localizedMessage ?: "端口不可用"}"
                        )
                    }
                }
            }
        }
    }

    fun updateHostMatchConfig(
        startingCash: Int? = null,
        maxRounds: Int? = null,
        useDualDice: Boolean? = null
    ) {
        if (!_uiState.value.isHost || _uiState.value.state != LanConnectionState.HOSTING_LOBBY) return
        _uiState.update {
            it.copy(
                startingCash = startingCash ?: it.startingCash,
                maxRounds = maxRounds ?: it.maxRounds,
                useDualDice = useDualDice ?: it.useDualDice
            )
        }
        scope.launch { broadcastLobbyStateToGuests() }
    }

    fun addAiBotToLobby(difficulty: AiDifficulty = AiDifficulty.MEDIUM) {
        if (!_uiState.value.isHost || _uiState.value.state != LanConnectionState.HOSTING_LOBBY) return
        synchronized(seatsLock) {
            val currentSeats = _uiState.value.seats
            if (currentSeats.size >= 4) return
            val usedColors = currentSeats.map { it.colorSlot }.toSet()
            val colorSlot = (0..3).firstOrNull { it !in usedColors } ?: currentSeats.size
            val usedAvatars = currentSeats.map { it.avatar }.toSet()
            val avatar = MonopolyBoardConfig.AVATAR_OPTIONS.firstOrNull { it !in usedAvatars } ?: "🤖"
            val botIndex = currentSeats.count { it.isAi } + 1
            val aiNames = listOf("钱夫人AI", "阿土伯AI", "孙小美AI", "金贝贝AI")
            val botName = aiNames[(botIndex - 1) % aiNames.size]
            val aiSeat = LanLobbySeat(
                seatIndex = currentSeats.size,
                clientId = "AI_${UUID.randomUUID().toString().take(6)}",
                name = botName,
                avatar = avatar,
                colorSlot = colorSlot,
                isHost = false,
                isAi = true,
                aiDifficulty = difficulty,
                isConnected = true
            )
            val updated = (currentSeats + aiSeat).mapIndexed { idx, s -> s.copy(seatIndex = idx) }
            _uiState.update { it.copy(seats = updated) }
        }
        scope.launch { broadcastLobbyStateToGuests() }
    }

    fun removeSeatFromLobby(clientId: String) {
        if (!_uiState.value.isHost || _uiState.value.state != LanConnectionState.HOSTING_LOBBY) return
        if (clientId == LanConstants.HOST_CLIENT_ID) return
        var kickedConn: ClientConnection? = null
        synchronized(seatsLock) {
            kickedConn = hostConnections.remove(clientId)
            val updated = _uiState.value.seats
                .filterNot { it.clientId == clientId }
                .mapIndexed { idx, s -> s.copy(seatIndex = idx) }
            _uiState.update { it.copy(seats = updated) }
        }
        scope.launch {
            kickedConn?.let { conn ->
                sendToConnection(conn, LanTcpPacket(type = LanTcpPacket.TYPE_BYE, chatText = "已被房主移出座位"))
                runCatching { conn.socket.close() }
            }
            broadcastLobbyStateToGuests()
        }
    }

    fun buildLobbyPlayerSetupSlots(): List<PlayerSetupSlot> {
        return _uiState.value.seats.mapIndexed { idx, seat ->
            PlayerSetupSlot(
                id = idx,
                name = seat.name,
                avatar = seat.avatar,
                colorSlot = seat.colorSlot,
                isAi = seat.isAi,
                aiDifficulty = seat.aiDifficulty,
                networkClientId = seat.clientId
            )
        }
    }

    fun hostBroadcastMatchStart(initialState: GameState) {
        if (!_uiState.value.isHost) return
        stopDiscoveryOnly()
        _uiState.update {
            it.copy(
                state = LanConnectionState.IN_GAME,
                statusText = "联机对局进行中（共 ${initialState.players.size} 位玩家）"
            )
        }
        scope.launch {
            broadcastToAllGuests(
                LanTcpPacket(
                    type = LanTcpPacket.TYPE_START_MATCH,
                    gameState = initialState
                )
            )
        }
    }

    fun hostBroadcastStateSync(updatedState: GameState) {
        if (!_uiState.value.isHost) return
        scope.launch {
            broadcastToAllGuests(
                LanTcpPacket(
                    type = LanTcpPacket.TYPE_STATE_SYNC,
                    gameState = updatedState
                )
            )
        }
    }

    private suspend fun handleAcceptedClientOnHost(socket: Socket) {
        socket.tcpNoDelay = true
        socket.keepAlive = true
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
        var registeredClientId: String? = null

        try {
            val firstLine = withTimeoutOrNull(6_000L) { reader.readLine() } ?: run {
                socket.close()
                return
            }
            val hello = runCatching { gson.fromJson(firstLine, LanTcpPacket::class.java) }.getOrNull()
            if (hello == null || hello.magic != LanConstants.MAGIC || hello.type != LanTcpPacket.TYPE_HELLO) {
                socket.close()
                return
            }

            val cid = hello.clientId?.ifBlank { null } ?: ("GUEST_" + UUID.randomUUID().toString().take(6))
            val pName = hello.playerName?.trim()?.ifBlank { "玩家" } ?: "玩家"
            val pAvatar = hello.playerAvatar?.ifBlank { "🚗" } ?: "🚗"

            var rejectedReason: String? = null
            val conn = ClientConnection(cid, pName, pAvatar, socket, writer)

            synchronized(seatsLock) {
                val st = _uiState.value
                if (st.state != LanConnectionState.HOSTING_LOBBY) {
                    rejectedReason = "该房间对局已经开始"
                } else {
                    val existingIdx = st.seats.indexOfFirst { it.clientId == cid }
                    if (existingIdx >= 0) {
                        hostConnections[cid]?.let { old -> runCatching { old.socket.close() } }
                        hostConnections[cid] = conn
                        val updated = st.seats.toMutableList()
                        updated[existingIdx] = updated[existingIdx].copy(
                            name = pName,
                            avatar = pAvatar,
                            isConnected = true
                        )
                        _uiState.update { it.copy(seats = updated) }
                    } else if (st.seats.size >= 4) {
                        // If there is an AI filler bot, replace one AI bot automatically so real friend can join!
                        val aiSeatIdx = st.seats.indexOfLast { it.isAi }
                        if (aiSeatIdx >= 0) {
                            hostConnections[cid] = conn
                            val replacedColor = st.seats[aiSeatIdx].colorSlot
                            val updated = st.seats.toMutableList()
                            updated[aiSeatIdx] = LanLobbySeat(
                                seatIndex = aiSeatIdx,
                                clientId = cid,
                                name = pName,
                                avatar = pAvatar,
                                colorSlot = replacedColor,
                                isHost = false,
                                isAi = false,
                                isConnected = true
                            )
                            _uiState.update {
                                it.copy(
                                    seats = updated,
                                    statusText = "$pName 已加入房间（自动替补 AI 席位）"
                                )
                            }
                        } else {
                            rejectedReason = "房间人数已满 (4/4)"
                        }
                    } else {
                        hostConnections[cid] = conn
                        val usedColors = st.seats.map { it.colorSlot }.toSet()
                        val colorSlot = (0..3).firstOrNull { it !in usedColors } ?: st.seats.size
                        val newSeat = LanLobbySeat(
                            seatIndex = st.seats.size,
                            clientId = cid,
                            name = pName,
                            avatar = pAvatar,
                            colorSlot = colorSlot,
                            isHost = false,
                            isAi = false,
                            isConnected = true
                        )
                        val updated = st.seats + newSeat
                        _uiState.update {
                            it.copy(
                                seats = updated,
                                statusText = "$pName 已加入房间 (${updated.size}/4)"
                            )
                        }
                    }
                }
            }

            if (rejectedReason != null) {
                sendToConnection(conn, LanTcpPacket(type = LanTcpPacket.TYPE_ROOM_FULL, chatText = rejectedReason))
                socket.close()
                return
            }

            registeredClientId = cid
            broadcastLobbyStateToGuests()

            while (currentCoroutineContext().isActive && !socket.isClosed) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val pkt = runCatching { gson.fromJson(line, LanTcpPacket::class.java) }.getOrNull() ?: continue
                if (pkt.magic != LanConstants.MAGIC) continue
                onHostReceivedGuestPacket(cid, conn, pkt)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { socket.close() }
            if (registeredClientId != null) {
                onGuestSocketClosedOnHost(registeredClientId)
            }
        }
    }

    private suspend fun onHostReceivedGuestPacket(
        clientId: String,
        conn: ClientConnection,
        pkt: LanTcpPacket
    ) {
        when (pkt.type) {
            LanTcpPacket.TYPE_GAME_COMMAND -> {
                val cmd = pkt.command ?: return
                _events.emit(LanSessionEvent.HostReceivedGuestCommand(clientId, cmd))
            }
            LanTcpPacket.TYPE_QUICK_CHAT -> {
                val msg = pkt.chatText?.trim().orEmpty()
                if (msg.isNotEmpty()) {
                    val sName = pkt.playerName ?: conn.name
                    val sAvatar = pkt.playerAvatar ?: conn.avatar
                    _events.emit(LanSessionEvent.QuickChatReceived(sName, sAvatar, msg))
                    // Relay to all other guests too
                    for ((otherId, otherConn) in hostConnections) {
                        if (otherId != clientId) {
                            sendToConnection(
                                otherConn,
                                LanTcpPacket(
                                    type = LanTcpPacket.TYPE_QUICK_CHAT,
                                    playerName = sName,
                                    playerAvatar = sAvatar,
                                    chatText = msg
                                )
                            )
                        }
                    }
                }
            }
            LanTcpPacket.TYPE_PING -> {
                sendToConnection(conn, LanTcpPacket(type = LanTcpPacket.TYPE_PONG, sentAtMs = pkt.sentAtMs))
            }
            LanTcpPacket.TYPE_PONG -> {
                val sent = pkt.sentAtMs ?: return
                val rtt = (System.currentTimeMillis() - sent).coerceAtLeast(1L)
                _uiState.update { it.copy(rttMs = rtt) }
            }
            LanTcpPacket.TYPE_BYE -> {
                runCatching { conn.socket.close() }
            }
        }
    }

    private suspend fun onGuestSocketClosedOnHost(clientId: String) {
        val removed = hostConnections.remove(clientId) ?: return
        val st = _uiState.value
        if (st.state == LanConnectionState.HOSTING_LOBBY) {
            synchronized(seatsLock) {
                val updated = _uiState.value.seats
                    .filterNot { it.clientId == clientId }
                    .mapIndexed { idx, s -> s.copy(seatIndex = idx) }
                _uiState.update {
                    it.copy(
                        seats = updated,
                        statusText = "${removed.name} 已离开房间 (${updated.size}/4)"
                    )
                }
            }
            broadcastLobbyStateToGuests()
        } else if (st.state == LanConnectionState.IN_GAME) {
            synchronized(seatsLock) {
                val updated = _uiState.value.seats.map {
                    if (it.clientId == clientId) it.copy(isConnected = false, isAi = true) else it
                }
                _uiState.update {
                    it.copy(
                        seats = updated,
                        statusText = "${removed.name} 连接中断，已自动切换为 AI 托管"
                    )
                }
            }
            _events.emit(LanSessionEvent.GuestDisconnectedDuringGame(clientId, removed.name))
        }
    }

    private suspend fun broadcastLobbyStateToGuests() {
        hostBroadcastMutex.withLock {
            val st = _uiState.value
            val packet = LanTcpPacket(
                type = LanTcpPacket.TYPE_LOBBY_UPDATE,
                roomName = st.roomName,
                seats = st.seats,
                startingCash = st.startingCash,
                maxRounds = st.maxRounds,
                useDualDice = st.useDualDice
            )
            for (conn in hostConnections.values) {
                sendToConnection(conn, packet)
            }
        }
    }

    private suspend fun broadcastToAllGuests(packet: LanTcpPacket) {
        hostBroadcastMutex.withLock {
            for (conn in hostConnections.values) {
                sendToConnection(conn, packet)
            }
        }
    }

    private suspend fun sendToConnection(conn: ClientConnection, packet: LanTcpPacket) {
        val json = gson.toJson(packet)
        runCatching {
            conn.writeMutex.withLock {
                conn.writer.write(json)
                conn.writer.newLine()
                conn.writer.flush()
            }
        }
    }

    private fun startHostHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(LanConstants.HEARTBEAT_INTERVAL_MS)
                val now = System.currentTimeMillis()
                broadcastToAllGuests(LanTcpPacket(type = LanTcpPacket.TYPE_PING, sentAtMs = now))
            }
        }
    }

    private fun startHostBeaconLoop(tcpPort: Int) {
        acquireMulticastLock()
        discoveryJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = runCatching {
                    DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        soTimeout = 600
                        bind(InetSocketAddress(udpPort))
                    }
                }.getOrElse {
                    DatagramSocket().apply {
                        broadcast = true
                        soTimeout = 600
                    }
                }
                udpSocket = sock

                fun currentBeaconBytes(): ByteArray {
                    val st = _uiState.value
                    val hostSeat = st.seats.firstOrNull { it.isHost }
                    return gson.toJson(
                        UdpRoomBeacon(
                            type = "BEACON",
                            roomId = currentRoomId,
                            roomName = st.roomName,
                            hostName = hostSeat?.name ?: "房主",
                            hostAvatar = hostSeat?.avatar ?: "🎩",
                            tcpPort = tcpPort,
                            currentPlayers = st.seats.size,
                            maxPlayers = 4,
                            startingCash = st.startingCash,
                            maxRounds = st.maxRounds
                        )
                    ).toByteArray(StandardCharsets.UTF_8)
                }

                val responder = launch {
                    val buf = ByteArray(1024)
                    while (isActive) {
                        try {
                            val req = DatagramPacket(buf, buf.size)
                            sock.receive(req)
                            val str = String(req.data, req.offset, req.length, StandardCharsets.UTF_8)
                            val parsed = runCatching { gson.fromJson(str, UdpRoomBeacon::class.java) }.getOrNull()
                            if (parsed?.magic == LanConstants.MAGIC && parsed.type == "PROBE") {
                                val bytes = currentBeaconBytes()
                                runCatching { sock.send(DatagramPacket(bytes, bytes.size, req.address, udpPort)) }
                            }
                        } catch (_: SocketTimeoutException) {
                        } catch (_: Exception) {
                            break
                        }
                    }
                }

                while (isActive && _uiState.value.state == LanConnectionState.HOSTING_LOBBY) {
                    val bytes = currentBeaconBytes()
                    for (target in LanNetworkUtils.getBroadcastTargets()) {
                        runCatching { sock.send(DatagramPacket(bytes, bytes.size, target, udpPort)) }
                    }
                    delay(LanConstants.BEACON_INTERVAL_MS)
                }
                responder.cancel()
            } catch (_: Exception) {
            } finally {
                runCatching { sock?.close() }
                releaseMulticastLock()
            }
        }
    }

    // =========================================================================
    // GUEST MODE (Discovery & Connect)
    // =========================================================================

    fun startScanning() {
        stopAll(silent = true)
        _uiState.update {
            it.copy(
                state = LanConnectionState.SCANNING,
                isHost = false,
                localClientId = guestClientId,
                localInterfaces = LanNetworkUtils.getActiveLanInterfaces(),
                discoveredRooms = emptyList(),
                statusText = "正在搜索同一 Wi-Fi / 手机热点下的大富翁房间…",
                errorText = null
            )
        }
        if (!enableUdpDiscovery) return

        acquireMulticastLock()
        discoveryJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 700
                    bind(InetSocketAddress(udpPort))
                }
                udpSocket = sock

                val probeJob = launch {
                    val probeBytes = gson.toJson(UdpRoomBeacon(type = "PROBE")).toByteArray(StandardCharsets.UTF_8)
                    while (isActive) {
                        for (target in LanNetworkUtils.getBroadcastTargets()) {
                            runCatching { sock.send(DatagramPacket(probeBytes, probeBytes.size, target, udpPort)) }
                        }
                        delay(1_500L)
                    }
                }

                val buf = ByteArray(2048)
                while (isActive) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        sock.receive(packet)
                        val json = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                        val beacon = runCatching { gson.fromJson(json, UdpRoomBeacon::class.java) }.getOrNull()
                        if (beacon != null && beacon.magic == LanConstants.MAGIC && beacon.type == "BEACON") {
                            val senderIp = packet.address?.hostAddress ?: continue
                            val room = DiscoveredLanRoom(
                                roomId = beacon.roomId.ifBlank { "$senderIp:${beacon.tcpPort}" },
                                roomName = beacon.roomName.ifBlank { "大富翁联机房" },
                                hostName = beacon.hostName.ifBlank { "房主" },
                                hostAvatar = beacon.hostAvatar.ifBlank { "🎩" },
                                hostIp = senderIp,
                                tcpPort = beacon.tcpPort,
                                currentPlayers = beacon.currentPlayers,
                                maxPlayers = beacon.maxPlayers,
                                startingCash = beacon.startingCash,
                                maxRounds = beacon.maxRounds,
                                lastSeenMs = System.currentTimeMillis()
                            )
                            _uiState.update { st ->
                                val others = st.discoveredRooms.filterNot {
                                    it.roomId == room.roomId || (it.hostIp == room.hostIp && it.tcpPort == room.tcpPort)
                                }
                                st.copy(discoveredRooms = (others + room).sortedByDescending { it.lastSeenMs })
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                    val cutoff = System.currentTimeMillis() - LanConstants.ROOM_STALE_TIMEOUT_MS
                    _uiState.update { st ->
                        st.copy(discoveredRooms = st.discoveredRooms.filter { it.lastSeenMs >= cutoff })
                    }
                }
                probeJob.cancel()
            } catch (_: Exception) {
                if (isActive && _uiState.value.state == LanConnectionState.SCANNING) {
                    _uiState.update {
                        it.copy(
                            statusText = "广播扫描受限，可直接输入房主 IP 加入",
                            errorText = "部分路由器限制了 UDP 广播，请输入房主显示的 IP 地址直接连接"
                        )
                    }
                }
            } finally {
                runCatching { sock?.close() }
                releaseMulticastLock()
            }
        }
    }

    fun connectToHost(
        hostIp: String,
        tcpPort: Int,
        guestName: String,
        guestAvatar: String
    ) {
        val cleanIp = hostIp.trim()
        if (cleanIp.isBlank()) {
            _uiState.update { it.copy(errorText = "请输入有效的房主 IP 地址") }
            return
        }
        stopAll(silent = true)

        _uiState.update {
            it.copy(
                state = LanConnectionState.CONNECTING,
                isHost = false,
                localClientId = guestClientId,
                hostIp = cleanIp,
                boundTcpPort = tcpPort,
                statusText = "正在连接房主 $cleanIp:$tcpPort …",
                errorText = null
            )
        }

        guestSessionJob = scope.launch {
            try {
                val sock = Socket()
                sock.tcpNoDelay = true
                sock.keepAlive = true
                sock.connect(InetSocketAddress(cleanIp, tcpPort), 5_000)
                guestSocket = sock
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8))
                guestWriter = writer

                sendToHostFromGuest(
                    LanTcpPacket(
                        type = LanTcpPacket.TYPE_HELLO,
                        clientId = guestClientId,
                        playerName = guestName.trim().ifBlank { "玩家" },
                        playerAvatar = guestAvatar.ifBlank { "🚗" }
                    )
                )

                heartbeatJob = launch {
                    while (isActive && !sock.isClosed) {
                        delay(LanConstants.HEARTBEAT_INTERVAL_MS)
                        sendToHostFromGuest(
                            LanTcpPacket(type = LanTcpPacket.TYPE_PING, sentAtMs = System.currentTimeMillis())
                        )
                    }
                }

                while (isActive && !sock.isClosed) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val pkt = runCatching { gson.fromJson(line, LanTcpPacket::class.java) }.getOrNull() ?: continue
                    if (pkt.magic != LanConstants.MAGIC) continue
                    onGuestReceivedHostPacket(pkt)
                }

                onGuestDisconnectedFromHost("房主已关闭房间或网络连接断开")
            } catch (e: Exception) {
                if (isActive) {
                    _uiState.update {
                        it.copy(
                            state = LanConnectionState.IDLE,
                            statusText = "连接失败",
                            errorText = "无法连接到 $cleanIp:$tcpPort (${e.localizedMessage ?: "连接超时"})"
                        )
                    }
                }
            } finally {
                runCatching { guestSocket?.close() }
                guestSocket = null
                guestWriter = null
            }
        }
    }

    private suspend fun onGuestReceivedHostPacket(pkt: LanTcpPacket) {
        when (pkt.type) {
            LanTcpPacket.TYPE_ROOM_FULL -> {
                _uiState.update {
                    it.copy(
                        state = LanConnectionState.IDLE,
                        statusText = pkt.chatText ?: "无法加入房间",
                        errorText = pkt.chatText ?: "房间已满或已开局"
                    )
                }
                runCatching { guestSocket?.close() }
            }
            LanTcpPacket.TYPE_LOBBY_UPDATE -> {
                val seats = pkt.seats ?: emptyList()
                _uiState.update {
                    it.copy(
                        state = if (it.state == LanConnectionState.IN_GAME) LanConnectionState.IN_GAME else LanConnectionState.GUEST_IN_LOBBY,
                        roomName = pkt.roomName ?: it.roomName,
                        seats = seats,
                        startingCash = pkt.startingCash ?: it.startingCash,
                        maxRounds = pkt.maxRounds ?: it.maxRounds,
                        useDualDice = pkt.useDualDice ?: it.useDualDice,
                        statusText = "已加入房间【${pkt.roomName ?: "大富翁"}】（${seats.size}/4），等待房主开局…"
                    )
                }
            }
            LanTcpPacket.TYPE_START_MATCH -> {
                val gs = pkt.gameState ?: return
                _uiState.update {
                    it.copy(
                        state = LanConnectionState.IN_GAME,
                        statusText = "联机对局已开始！"
                    )
                }
                _events.emit(LanSessionEvent.GuestStartedMatch(gs, guestClientId))
            }
            LanTcpPacket.TYPE_STATE_SYNC -> {
                val gs = pkt.gameState ?: return
                _events.emit(LanSessionEvent.GuestReceivedStateSync(gs))
            }
            LanTcpPacket.TYPE_QUICK_CHAT -> {
                val msg = pkt.chatText?.trim().orEmpty()
                if (msg.isNotEmpty()) {
                    _events.emit(
                        LanSessionEvent.QuickChatReceived(
                            senderName = pkt.playerName ?: "玩家",
                            senderAvatar = pkt.playerAvatar ?: "🎩",
                            message = msg
                        )
                    )
                }
            }
            LanTcpPacket.TYPE_PING -> {
                sendToHostFromGuest(LanTcpPacket(type = LanTcpPacket.TYPE_PONG, sentAtMs = pkt.sentAtMs))
            }
            LanTcpPacket.TYPE_PONG -> {
                val sent = pkt.sentAtMs ?: return
                val rtt = (System.currentTimeMillis() - sent).coerceAtLeast(1L)
                _uiState.update { it.copy(rttMs = rtt) }
            }
            LanTcpPacket.TYPE_BYE -> {
                onGuestDisconnectedFromHost(pkt.chatText ?: "房主已解散房间")
                runCatching { guestSocket?.close() }
            }
        }
    }

    private suspend fun onGuestDisconnectedFromHost(reason: String) {
        val wasActive = _uiState.value.state == LanConnectionState.IN_GAME ||
            _uiState.value.state == LanConnectionState.GUEST_IN_LOBBY
        _uiState.update {
            it.copy(
                state = LanConnectionState.IDLE,
                rttMs = null,
                statusText = reason
            )
        }
        if (wasActive) {
            _events.emit(LanSessionEvent.HostDisconnected(reason))
        }
    }

    fun sendGuestCommandToHost(command: GameCommand) {
        scope.launch {
            sendToHostFromGuest(
                LanTcpPacket(
                    type = LanTcpPacket.TYPE_GAME_COMMAND,
                    clientId = guestClientId,
                    command = command
                )
            )
        }
    }

    fun sendQuickChat(senderName: String, senderAvatar: String, message: String) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        val pkt = LanTcpPacket(
            type = LanTcpPacket.TYPE_QUICK_CHAT,
            playerName = senderName,
            playerAvatar = senderAvatar,
            chatText = trimmed
        )
        scope.launch {
            if (_uiState.value.isHost) {
                broadcastToAllGuests(pkt)
            } else {
                sendToHostFromGuest(pkt)
            }
        }
    }

    private suspend fun sendToHostFromGuest(packet: LanTcpPacket) {
        val writer = guestWriter ?: return
        val json = gson.toJson(packet)
        runCatching {
            guestWriteMutex.withLock {
                writer.write(json)
                writer.newLine()
                writer.flush()
            }
        }
    }

    // =========================================================================
    // CLEANUP & MULTICAST LOCK
    // =========================================================================

    private fun stopDiscoveryOnly() {
        discoveryJob?.cancel()
        discoveryJob = null
        runCatching { udpSocket?.close() }
        udpSocket = null
        releaseMulticastLock()
    }

    fun stopAll(silent: Boolean = false) {
        if (!silent) {
            runBlocking {
                withTimeoutOrNull(350L) {
                    if (_uiState.value.isHost) {
                        broadcastToAllGuests(LanTcpPacket(type = LanTcpPacket.TYPE_BYE, chatText = "房主已关闭房间"))
                    } else if (guestWriter != null) {
                        sendToHostFromGuest(LanTcpPacket(type = LanTcpPacket.TYPE_BYE, chatText = "玩家已退出"))
                    }
                }
            }
        }
        acceptJob?.cancel()
        guestSessionJob?.cancel()
        heartbeatJob?.cancel()
        stopDiscoveryOnly()

        for (conn in hostConnections.values) {
            runCatching { conn.socket.close() }
        }
        hostConnections.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { guestSocket?.close() }
        guestSocket = null
        guestWriter = null

        if (!silent) {
            _uiState.update {
                it.copy(
                    state = LanConnectionState.IDLE,
                    isHost = false,
                    seats = emptyList(),
                    rttMs = null,
                    statusText = "未连接",
                    errorText = null
                )
            }
        }
    }

    private fun acquireMulticastLock() {
        try {
            val wm = appContext?.applicationContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            if (multicastLock == null) {
                multicastLock = wm.createMulticastLock("MonopolyLanDiscoveryLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
    }
}
