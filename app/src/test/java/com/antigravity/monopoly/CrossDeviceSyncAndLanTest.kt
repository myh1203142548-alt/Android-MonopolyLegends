package com.antigravity.monopoly

import com.antigravity.monopoly.data.*
import com.antigravity.monopoly.engine.MonopolyEngine
import com.antigravity.monopoly.lan.*
import com.antigravity.monopoly.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference

class CrossDeviceSyncAndLanTest {

    private fun samplePayload(nickname: String, saveId: String, historyMatchId: String, savedAt: Long): AppDatabasePayload {
        val gs = MonopolyEngine.createNewGame(
            config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 40),
            playerSlots = listOf(
                PlayerSetupSlot(0, nickname, "🎩", 0, isAi = false),
                PlayerSetupSlot(1, "对手AI", "🚗", 1, isAi = true)
            )
        )
        return AppDatabasePayload(
            profile = PlayerProfileAndSettings(
                nickname = nickname,
                avatar = "👑",
                cloudEndpointUrl = "https://dav.example.com/backup.json",
                cloudUsername = "user1",
                cloudAppPassword = "SUPER_SECRET_PASSWORD"
            ),
            statistics = PlayerStatistics(totalPlayed = 5, totalWins = 3, highestNetWorth = 38500),
            manualSaves = listOf(
                SavedGameSlot(
                    id = saveId,
                    title = "测试存档-$nickname",
                    savedAtEpochMs = savedAt,
                    modeLabel = "人机对战",
                    roundNumber = 12,
                    playerSummaries = listOf("🎩$nickname (净值¥19800)"),
                    gameState = gs
                )
            ),
            matchHistory = listOf(
                MatchHistoryRecord(
                    matchId = historyMatchId,
                    playedAtEpochMs = savedAt,
                    mode = GameMode.VS_AI,
                    totalRounds = 30,
                    winnerName = nickname,
                    winnerAvatar = "👑",
                    localPlayerWon = true,
                    winReason = "垄断夺冠",
                    standings = listOf(
                        MatchPlayerStanding(1, nickname, "👑", false, 38500, 12000, 8, false)
                    )
                )
            )
        )
    }

    @Test
    fun `compact backup code verifies sha256, scrubs cloud password, and smart-merges across devices`() {
        val phoneA = samplePayload("旧手机富豪", saveId = "slot_a", historyMatchId = "match_a", savedAt = 1_700_000_100L)
        val phoneB = samplePayload("新手机富豪", saveId = "slot_b", historyMatchId = "match_b", savedAt = 1_700_000_200L)

        val compactCode = BackupCodec.encodeToCompactCode(phoneA, deviceLabel = "Pixel 9 Pro")
        assertTrue(compactCode.startsWith(BackupEnvelope.COMPACT_PREFIX))
        // Secret password must NEVER be serialized into shareable backup code!
        val prettyJson = BackupCodec.encodeToPrettyJson(phoneA, deviceLabel = "Pixel 9 Pro")
        assertFalse(prettyJson.contains("SUPER_SECRET_PASSWORD"))

        val preview = BackupCodec.decodeAndValidate(compactCode).getOrThrow()
        assertTrue(preview.checksumVerified)
        assertEquals("旧手机富豪", preview.nickname)
        assertEquals(1, preview.manualSaveCount)

        // Tamper detection
        val tampered = prettyJson.replace("旧手机富豪", "黑客篡改者")
        assertTrue(BackupCodec.decodeAndValidate(tampered).isFailure)

        // Smart MERGE keeps both phoneA & phoneB unique saves and history while preserving phoneB's local cloud password
        val merged = BackupCodec.applyRestore(
            current = phoneB,
            imported = preview.envelope.payload,
            mode = RestoreMode.MERGE
        )
        assertEquals(2, merged.manualSaves.size)
        assertEquals(2, merged.matchHistory.size)
        assertEquals("SUPER_SECRET_PASSWORD", merged.profile.cloudAppPassword)
    }

    @Test
    fun `LAN direct device-to-device P2P sync transfers backup over live TCP socket`() = runBlocking {
        val receiver = LanDirectSyncManager(udpPort = 45691)
        val sender = LanDirectSyncManager(udpPort = 45692)
        try {
            receiver.startReceiverMode("ReceiverPhone", "新机玩家")
            withTimeout(4_000L) {
                receiver.uiState.first { it.isReceiving }
            }
            val port = receiver.uiState.value.boundPort

            val payload = samplePayload("跨机发送方", "slot_lan", "match_lan", 1_800_000_000L)
            val code = BackupCodec.encodeToCompactCode(payload, "OldPhone")

            val pushRes = sender.pushBackupToPeer("127.0.0.1", port, code)
            assertTrue("LAN direct push failed: ${pushRes.exceptionOrNull()}", pushRes.isSuccess)

            val receivedPreview = withTimeout(4_000L) {
                receiver.uiState.first { it.incomingPreview != null }.incomingPreview!!
            }
            assertEquals("跨机发送方", receivedPreview.nickname)
            assertEquals(1, receivedPreview.manualSaveCount)
        } finally {
            receiver.stopAll()
            sender.stopAll()
        }
    }

    @Test
    fun `WebDAV HTTP cloud sync uploads with Basic Auth and downloads checksummed backup`() = runBlocking {
        val storedBody = AtomicReference<String>("")
        val storedAuth = AtomicReference<String>("")

        val serverSocket = ServerSocket(0, 10, InetSocketAddress("127.0.0.1", 0).address)
        val serverJob = launch(Dispatchers.IO) {
            fun readAsciiHeaderLine(ins: java.io.InputStream): String {
                val bos = java.io.ByteArrayOutputStream()
                while (true) {
                    val b = ins.read()
                    if (b == -1 || b == '\n'.code) break
                    if (b != '\r'.code) bos.write(b)
                }
                return bos.toString(StandardCharsets.UTF_8.name())
            }

            repeat(2) {
                val sock = serverSocket.accept()
                sock.use { client ->
                    val ins = client.getInputStream()
                    val reqLine = readAsciiHeaderLine(ins)
                    val method = reqLine.substringBefore(" ")
                    var contentLength = 0
                    while (true) {
                        val header = readAsciiHeaderLine(ins)
                        if (header.isEmpty()) break
                        if (header.startsWith("Authorization:", ignoreCase = true)) {
                            storedAuth.set(header.substringAfter(":").trim())
                        } else if (header.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    val out = client.getOutputStream()
                    if (method == "PUT") {
                        val bodyBytes = ByteArray(contentLength)
                        var readTotal = 0
                        while (readTotal < contentLength) {
                            val n = ins.read(bodyBytes, readTotal, contentLength - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                        storedBody.set(String(bodyBytes, 0, readTotal, StandardCharsets.UTF_8))
                        val resp = "HTTP/1.1 201 Created\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        out.write(resp.toByteArray(StandardCharsets.UTF_8))
                        out.flush()
                    } else if (method == "GET") {
                        val bodyBytes = storedBody.get().toByteArray(StandardCharsets.UTF_8)
                        val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
                        out.write(header.toByteArray(StandardCharsets.UTF_8))
                        out.write(bodyBytes)
                        out.flush()
                    }
                }
            }
        }

        try {
            val port = serverSocket.localPort
            val directoryUrl = "http://127.0.0.1:$port/dav/"
            val payload = samplePayload("云端同步玩家", "slot_cloud", "match_cloud", 1_900_000_000L)
            val json = BackupCodec.encodeToPrettyJson(payload, "CloudDevice")

            val upRes = WebDavCloudSync.uploadBackup(directoryUrl, "alice", "app_pass_123", json)
            assertTrue("Upload failed: ${upRes.exceptionOrNull()}", upRes.isSuccess)
            assertTrue(storedAuth.get().startsWith("Basic "))

            val downRes = WebDavCloudSync.downloadBackup(directoryUrl, "alice", "app_pass_123")
            val preview = downRes.getOrThrow()
            assertEquals("云端同步玩家", preview.nickname)
            assertTrue(preview.checksumVerified)
            serverJob.join()
        } finally {
            runCatching { serverSocket.close() }
            serverJob.cancel()
        }
    }

    @Test
    fun `LAN multiplayer supports 3 networked devices plus 1 AI seat and authoritative state sync`() = runBlocking {
        val host = LanSessionManager(enableUdpDiscovery = false)
        val guest1 = LanSessionManager(enableUdpDiscovery = false)
        val guest2 = LanSessionManager(enableUdpDiscovery = false)

        try {
            host.startHosting("测试四人房", "房主阿明", "🎩", preferredPort = 0)
            withTimeout(4_000L) {
                host.uiState.first { it.state == LanConnectionState.HOSTING_LOBBY }
            }
            val tcpPort = host.uiState.value.boundTcpPort

            // Host adds 1 AI filler bot
            host.addAiBotToLobby(AiDifficulty.HARD)

            // Two Guests connect concurrently
            guest1.connectToHost("127.0.0.1", tcpPort, "客机小红", "🚗")
            guest2.connectToHost("127.0.0.1", tcpPort, "客机小刚", "🐱")

            withTimeout(5_000L) {
                host.uiState.first { it.seats.size == 4 }
                guest1.uiState.first { it.state == LanConnectionState.GUEST_IN_LOBBY && it.seats.size == 4 }
                guest2.uiState.first { it.state == LanConnectionState.GUEST_IN_LOBBY && it.seats.size == 4 }
            }

            // Host starts 4-player match
            val slots = host.buildLobbyPlayerSetupSlots()
            assertEquals(4, slots.size)
            val initialGame = MonopolyEngine.createNewGame(
                config = MatchConfig(mode = GameMode.LAN_MULTIPLAYER, startingCash = 15000, maxRounds = 30),
                playerSlots = slots
            )

            var guest1StartedState: GameState? = null
            val g1Collector = launch {
                val ev = guest1.events.first { it is LanSessionEvent.GuestStartedMatch } as LanSessionEvent.GuestStartedMatch
                guest1StartedState = ev.initialState
            }
            delay(80L)
            host.hostBroadcastMatchStart(initialGame)
            withTimeout(4_000L) { g1Collector.join() }
            assertEquals(4, guest1StartedState?.players?.size)

            // Advance turn to Guest 1 and verify Guest 1 -> Host command -> Guest 2 state sync!
            val guest1SeatIndex = initialGame.players.indexOfFirst { it.name == "客机小红" }
            assertTrue(guest1SeatIndex >= 0)
            val stateOnGuest1Turn = initialGame.copy(currentPlayerIndex = guest1SeatIndex)

            var hostReceivedCmd: GameCommand? = null
            val hostCollector = launch {
                val ev = host.events.first { it is LanSessionEvent.HostReceivedGuestCommand } as LanSessionEvent.HostReceivedGuestCommand
                hostReceivedCmd = ev.command
            }
            delay(80L)
            guest1.sendGuestCommandToHost(GameCommand.rollDice(guest1SeatIndex))
            withTimeout(4_000L) { hostCollector.join() }
            assertEquals(GameCommand.CMD_ROLL_DICE, hostReceivedCmd?.type)

            val updatedByHost = MonopolyEngine.execute(stateOnGuest1Turn, hostReceivedCmd!!)
            var guest2SyncedState: GameState? = null
            val g2SyncCollector = launch {
                val ev = guest2.events.first { it is LanSessionEvent.GuestReceivedStateSync } as LanSessionEvent.GuestReceivedStateSync
                guest2SyncedState = ev.syncedState
            }
            delay(80L)
            host.hostBroadcastStateSync(updatedByHost)
            withTimeout(4_000L) { g2SyncCollector.join() }
            assertEquals(updatedByHost.stateSeq, guest2SyncedState?.stateSeq)
        } finally {
            guest1.stopAll(silent = true)
            guest2.stopAll(silent = true)
            host.stopAll(silent = true)
        }
    }
}
