package com.antigravity.monopoly.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.antigravity.monopoly.audio.GameSfx
import com.antigravity.monopoly.audio.SoundAndHapticFeedback
import com.antigravity.monopoly.data.*
import com.antigravity.monopoly.engine.DynamicEndgameStage
import com.antigravity.monopoly.engine.EndgameScenarios
import com.antigravity.monopoly.engine.MonopolyAi
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.engine.MonopolyEngine
import com.antigravity.monopoly.lan.*
import com.antigravity.monopoly.model.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

enum class AppScreen {
    HOME,
    SOLO_SETUP,
    ENDGAME_HUB,
    LAN_LOBBY,
    GAME,
    SAVES_AND_HISTORY,
    SYNC_CENTER,
    SETTINGS_AND_RULES
}

data class QuickChatBubble(
    val senderName: String,
    val senderAvatar: String,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

class MonopolyViewModel(application: Application) : AndroidViewModel(application) {

    val repository = DataRepository(application.applicationContext)
    val lanManager = LanSessionManager(application.applicationContext)
    val lanDirectSyncManager = LanDirectSyncManager()
    private val feedback = SoundAndHapticFeedback(application.applicationContext)

    val database: StateFlow<AppDatabasePayload> = repository.database
    val lanUiState: StateFlow<LanLobbyUiState> = lanManager.uiState
    val directSyncUiState: StateFlow<LanDirectSyncUiState> = lanDirectSyncManager.uiState

    private val _currentScreen = MutableStateFlow(AppScreen.HOME)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _gameState = MutableStateFlow<GameState?>(null)
    val gameState: StateFlow<GameState?> = _gameState.asStateFlow()

    private val _isRollingDice = MutableStateFlow(false)
    val isRollingDice: StateFlow<Boolean> = _isRollingDice.asStateFlow()

    private val _roadblockTargetingMode = MutableStateFlow(false)
    val roadblockTargetingMode: StateFlow<Boolean> = _roadblockTargetingMode.asStateFlow()

    private val _inspectedTileIndex = MutableStateFlow<Int?>(null)
    val inspectedTileIndex: StateFlow<Int?> = _inspectedTileIndex.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _pendingImportPreview = MutableStateFlow<BackupPreviewInfo?>(null)
    val pendingImportPreview: StateFlow<BackupPreviewInfo?> = _pendingImportPreview.asStateFlow()

    private val _isCloudSyncBusy = MutableStateFlow(false)
    val isCloudSyncBusy: StateFlow<Boolean> = _isCloudSyncBusy.asStateFlow()

    private val _quickChatBubble = MutableStateFlow<QuickChatBubble?>(null)
    val quickChatBubble: StateFlow<QuickChatBubble?> = _quickChatBubble.asStateFlow()

    private val _chatHistory = MutableStateFlow<List<QuickChatBubble>>(emptyList())
    val chatHistory: StateFlow<List<QuickChatBubble>> = _chatHistory.asStateFlow()

    private val _preselectedLanSaveSlot = MutableStateFlow<SavedGameSlot?>(null)
    val preselectedLanSaveSlot: StateFlow<SavedGameSlot?> = _preselectedLanSaveSlot.asStateFlow()

    private var aiLoopJob: Job? = null

    init {
        observeLanEvents()
        observeDirectSyncIncoming()
    }

    fun navigateTo(screen: AppScreen) {
        if (screen != AppScreen.SYNC_CENTER) {
            lanDirectSyncManager.stopAll()
        }
        if (screen != AppScreen.LAN_LOBBY) {
            _preselectedLanSaveSlot.value = null
        }
        _roadblockTargetingMode.value = false
        _inspectedTileIndex.value = null
        _currentScreen.value = screen
    }

    fun exitCurrentMatchToHome() {
        val gs = _gameState.value
        if (gs != null && gs.phase != TurnPhase.GAME_OVER) {
            repository.archiveUnfinishedEndgame(gs)
        }
        if (gs?.config?.mode == GameMode.LAN_MULTIPLAYER) {
            lanManager.stopAll(silent = false)
        }
        navigateTo(AppScreen.HOME)
    }

    fun navigateToLanWithEndgame(slot: SavedGameSlot) {
        _roadblockTargetingMode.value = false
        _inspectedTileIndex.value = null
        _preselectedLanSaveSlot.value = slot
        _currentScreen.value = AppScreen.LAN_LOBBY
        showToast("已挂载残局【${slot.title}】，建房后可直接开启联机续战！")
    }

    fun clearPreselectedLanEndgame() {
        _preselectedLanSaveSlot.value = null
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun inspectTile(tileIndex: Int?) {
        val gs = _gameState.value
        if (_roadblockTargetingMode.value && tileIndex != null && gs != null) {
            if (tileIndex == MonopolyBoardConfig.JAIL_TILE_INDEX || tileIndex == MonopolyBoardConfig.GO_TO_JAIL_TILE_INDEX) {
                showToast("进修院与稽查局不可放置路障，请选择其他格子")
                return
            }
            _roadblockTargetingMode.value = false
            dispatchPlayerCommand(GameCommand.placeRoadblock(gs.currentPlayer.id, tileIndex))
            return
        }
        _inspectedTileIndex.value = tileIndex
    }

    fun toggleRoadblockTargeting(enable: Boolean) {
        _roadblockTargetingMode.value = enable
        if (enable) {
            showToast("🚧 请点击棋盘上任意目标格以架设路障")
        }
    }

    // =========================================================================
    // SOLO VS AI & LOCAL PASS-AND-PLAY START / RESUME
    // =========================================================================

    fun startLocalMatch(config: MatchConfig, slots: List<PlayerSetupSlot>) {
        lanManager.stopAll(silent = true)
        val initial = MonopolyEngine.createNewGame(config = config, playerSlots = slots)
        _chatHistory.value = emptyList()
        _gameState.value = initial
        repository.saveAutoGame(initial)
        _currentScreen.value = AppScreen.GAME
        playSfx(GameSfx.CARD_USE)
        scheduleAiTurnIfApplicable()
    }

    fun quickStartVsAi() {
        val profile = database.value.profile
        val defaultDiff = runCatching { AiDifficulty.valueOf(profile.defaultAiDifficulty) }
            .getOrDefault(AiDifficulty.MEDIUM)
        val slots = listOf(
            PlayerSetupSlot(0, profile.nickname, profile.avatar, 0, isAi = false),
            PlayerSetupSlot(1, "钱夫人AI", "🚗", 1, isAi = true, aiDifficulty = defaultDiff),
            PlayerSetupSlot(2, "阿土伯AI", "🐱", 2, isAi = true, aiDifficulty = defaultDiff),
            PlayerSetupSlot(3, "华尔街AI", "🚀", 3, isAi = true, aiDifficulty = AiDifficulty.HARD)
        )
        startLocalMatch(
            config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 40, useDualDice = true),
            slots = slots
        )
    }

    fun loadSavedGame(
        slot: SavedGameSlot,
        extraRoundsMode: Int? = null,
        overrideAiDifficulty: AiDifficulty? = null
    ) {
        lanManager.stopAll(silent = true)
        val adapted = adaptStateForLocalPlay(slot.gameState)
        val customized = MonopolyEngine.customizeResumedEndgame(
            state = adapted,
            extraRoundsMode = extraRoundsMode,
            overrideAiDifficulty = overrideAiDifficulty
        )
        _chatHistory.value = emptyList()
        _gameState.value = customized
        repository.saveAutoGame(customized)
        _currentScreen.value = AppScreen.GAME
        showToast("▶️ 已继续残局：${slot.title}")
        playSfx(GameSfx.CARD_USE)
        scheduleAiTurnIfApplicable()
    }

    private fun adaptStateForLocalPlay(raw: GameState): GameState {
        if (raw.config.mode != GameMode.LAN_MULTIPLAYER) return raw
        val myCid = lanUiState.value.localClientId
        val myNickname = database.value.profile.nickname
        val targetHumanIndex = raw.players.indexOfFirst { !it.isAi && it.networkClientId == myCid }
            .takeIf { it >= 0 }
            ?: raw.players.indexOfFirst { !it.isAi && it.name == myNickname }.takeIf { it >= 0 }
            ?: raw.players.indexOfFirst { it.networkClientId == LanConstants.HOST_CLIENT_ID }.takeIf { it >= 0 }
            ?: 0

        val updatedPlayers = raw.players.mapIndexed { idx, p ->
            if (idx == targetHumanIndex && !p.isBankrupt) {
                p.copy(isAi = false, networkClientId = null)
            } else {
                p.copy(isAi = true, networkClientId = null)
            }
        }
        return raw.copy(
            config = raw.config.copy(mode = GameMode.VS_AI),
            players = updatedPlayers,
            logs = (raw.logs + "📂 已从残局恢复单机续玩（原远程联机席位自动转为 AI 陪练）。").takeLast(45)
        )
    }

    fun continueCurrentMatchOvertime(extraRounds: Int) {
        val gs = _gameState.value ?: return
        if (!gs.canContinueOvertimeEndgame) {
            showToast("场上仅剩 1 名未破产玩家，无法继续加时")
            return
        }
        if (gs.config.mode == GameMode.LAN_MULTIPLAYER && !lanUiState.value.isHost) {
            showToast("请等待房主开启残局加时续战")
            return
        }
        val continued = MonopolyEngine.continueEndgameOvertime(gs, extraRounds)
        _gameState.value = continued
        repository.saveAutoGame(continued)
        if (continued.config.mode == GameMode.LAN_MULTIPLAYER && lanUiState.value.isHost) {
            lanManager.hostBroadcastStateSync(continued)
        }
        playSfx(GameSfx.CARD_USE)
        showToast(if (extraRounds > 0) "🔥 已开启残局加时 (+$extraRounds 回合)！" else "♾️ 已切换为无限回合残局决战！")
        scheduleAiTurnIfApplicable()
    }

    fun continueHistoryMatchOvertime(record: MatchHistoryRecord, extraRounds: Int = 20) {
        val snap = record.finalEndgameState
        if (snap == null || !snap.canContinueOvertimeEndgame) {
            showToast("该历史对局为破产淘汰终局，无可续玩的残局快照")
            return
        }
        lanManager.stopAll(silent = true)
        val localBase = adaptStateForLocalPlay(snap)
        val continued = MonopolyEngine.continueEndgameOvertime(localBase, extraRounds)
        _chatHistory.value = emptyList()
        _gameState.value = continued
        repository.saveAutoGame(continued)
        _currentScreen.value = AppScreen.GAME
        playSfx(GameSfx.CARD_USE)
        showToast("🔥 已从历史终局开启残局加时继续游戏！")
        scheduleAiTurnIfApplicable()
    }

    fun startPresetEndgameScenario(scenarioId: String) {
        lanManager.stopAll(silent = true)
        val p = database.value.profile
        val state = EndgameScenarios.buildPresetScenarioGame(
            scenarioId = scenarioId,
            playerNickname = p.nickname,
            playerAvatar = p.avatar
        )
        _chatHistory.value = emptyList()
        _gameState.value = state
        repository.saveAutoGame(state)
        _currentScreen.value = AppScreen.GAME
        playSfx(GameSfx.CARD_USE)
        scheduleAiTurnIfApplicable()
    }

    fun startDynamicRandomEndgame(
        stage: DynamicEndgameStage,
        playerCount: Int,
        aiDifficulty: AiDifficulty
    ) {
        lanManager.stopAll(silent = true)
        val p = database.value.profile
        val state = EndgameScenarios.generateDynamicEndgame(
            stage = stage,
            playerCount = playerCount,
            aiDifficulty = aiDifficulty,
            playerNickname = p.nickname,
            playerAvatar = p.avatar
        )
        _chatHistory.value = emptyList()
        _gameState.value = state
        repository.saveAutoGame(state)
        _currentScreen.value = AppScreen.GAME
        playSfx(GameSfx.CARD_USE)
        showToast("⚡ 已生成【${stage.label}】第 ${state.roundNumber} 回合残局！")
        scheduleAiTurnIfApplicable()
    }

    fun importAndImmediatelyPlayEndgameCode(rawText: String) {
        val result = BackupCodec.decodeAndValidate(rawText)
        result.onSuccess { preview ->
            repository.applyCrossDeviceRestore(preview.envelope.payload, RestoreMode.MERGE)
            val imported = preview.envelope.payload
            val targetSlot = imported.manualSaves.firstOrNull()
                ?: imported.autoSaveGame
                ?: imported.unfinishedEndgames.firstOrNull()
            if (targetSlot != null) {
                loadSavedGame(targetSlot)
            } else {
                val historySnap = imported.matchHistory.firstOrNull { it.finalEndgameState != null }
                if (historySnap != null) {
                    continueHistoryMatchOvertime(historySnap, 20)
                } else {
                    showToast("✅ 数据已合并，但该备份中不含可续玩的对局残局")
                }
            }
        }.onFailure { err ->
            showToast("❌ 残局码校验失败：${err.message ?: "格式不正确"}")
        }
    }

    fun saveCurrentMatchManually(customTitle: String) {
        val gs = _gameState.value ?: return
        val saved = repository.saveManualGame(customTitle, gs)
        showToast("✅ 已保存至存档库：${saved.title}")
    }

    // =========================================================================
    // LAN MULTIPLAYER ORCHESTRATION (2~4 Players + AI Fillers + Resume Save)
    // =========================================================================

    fun hostLanRoom(roomName: String) {
        val p = database.value.profile
        lanManager.startHosting(
            roomName = roomName,
            hostName = p.nickname,
            hostAvatar = p.avatar,
            preferredPort = p.preferredLanPort
        )
    }

    fun scanLanRooms() {
        lanManager.startScanning()
    }

    fun joinLanRoom(hostIp: String, tcpPort: Int) {
        val p = database.value.profile
        lanManager.connectToHost(
            hostIp = hostIp,
            tcpPort = tcpPort,
            guestName = p.nickname,
            guestAvatar = p.avatar
        )
    }

    fun hostLaunchLanMatch(fromSavedSlot: SavedGameSlot? = null) {
        val lobby = lanUiState.value
        if (!lobby.isHost) return
        if (lobby.seats.size < 2 && fromSavedSlot == null) {
            showToast("请至少等待 1 位好友加入，或点击【+ 添加 AI 补位】满 2~4 人后再开局！")
            return
        }

        val initialState = if (fromSavedSlot != null) {
            // Map connected lobby seats onto saved players so friends can resume a saved match over LAN!
            val rawBase = fromSavedSlot.gameState
            val base = if (rawBase.phase == TurnPhase.GAME_OVER && rawBase.canContinueOvertimeEndgame) {
                MonopolyEngine.continueEndgameOvertime(rawBase, extraRounds = 20)
            } else rawBase
            val seats = lobby.seats
            val remappedPlayers = base.players.mapIndexed { idx, p ->
                val matchingSeat = seats.getOrNull(idx)
                if (matchingSeat != null && !matchingSeat.isAi) {
                    p.copy(
                        name = matchingSeat.name,
                        avatar = matchingSeat.avatar,
                        isAi = false,
                        networkClientId = matchingSeat.clientId
                    )
                } else {
                    p.copy(isAi = true, networkClientId = "AI_RESUMED_$idx")
                }
            }
            _preselectedLanSaveSlot.value = null
            base.copy(
                config = base.config.copy(mode = GameMode.LAN_MULTIPLAYER),
                players = remappedPlayers,
                logs = (base.logs + "🌐 房主从残局开启了局域网联机续战！").takeLast(45)
            )
        } else {
            val slots = lanManager.buildLobbyPlayerSetupSlots()
            val cfg = MatchConfig(
                mode = GameMode.LAN_MULTIPLAYER,
                startingCash = lobby.startingCash,
                maxRounds = lobby.maxRounds,
                useDualDice = lobby.useDualDice
            )
            MonopolyEngine.createNewGame(config = cfg, playerSlots = slots)
        }

        _chatHistory.value = emptyList()
        _gameState.value = initialState
        repository.saveAutoGame(initialState)
        lanManager.hostBroadcastMatchStart(initialState)
        _currentScreen.value = AppScreen.GAME
        playSfx(GameSfx.CARD_USE)
        scheduleAiTurnIfApplicable()
    }

    fun sendLanQuickChat(message: String) {
        val p = database.value.profile
        val bubble = QuickChatBubble(p.nickname, p.avatar, message)
        pushChatBubble(bubble)
        lanManager.sendQuickChat(p.nickname, p.avatar, message)
    }

    private fun pushChatBubble(bubble: QuickChatBubble) {
        _quickChatBubble.value = bubble
        _chatHistory.update { (it + bubble).takeLast(30) }
        viewModelScope.launch {
            delay(3_500L)
            if (_quickChatBubble.value?.timestampMs == bubble.timestampMs) {
                _quickChatBubble.value = null
            }
        }
    }

    private fun observeLanEvents() {
        viewModelScope.launch {
            lanManager.events.collect { event ->
                when (event) {
                    is LanSessionEvent.GuestStartedMatch -> {
                        _chatHistory.value = emptyList()
                        _gameState.value = event.initialState
                        repository.saveAutoGame(event.initialState)
                        _currentScreen.value = AppScreen.GAME
                        playSfx(GameSfx.CARD_USE)
                    }

                    is LanSessionEvent.HostReceivedGuestCommand -> {
                        val gs = _gameState.value ?: return@collect
                        if (!lanUiState.value.isHost) return@collect
                        val currentOwnerClientId = gs.currentPlayer.networkClientId
                        if (currentOwnerClientId == event.senderClientId && gs.currentPlayer.id == event.command.playerId) {
                            applyAuthoritativeCommand(event.command)
                        }
                    }

                    is LanSessionEvent.GuestReceivedStateSync -> {
                        val incoming = event.syncedState
                        _gameState.value = incoming
                        repository.saveAutoGame(incoming)
                        checkAndRecordIfGameOver(incoming)
                    }

                    is LanSessionEvent.GuestDisconnectedDuringGame -> {
                        val gs = _gameState.value ?: return@collect
                        if (!lanUiState.value.isHost) return@collect
                        val updatedPlayers = gs.players.map { p ->
                            if (p.networkClientId == event.clientId) {
                                p.copy(isAi = true, aiDifficulty = AiDifficulty.MEDIUM)
                            } else p
                        }
                        val updated = gs.copy(
                            players = updatedPlayers,
                            logs = (gs.logs + "⚠️ ${event.guestName} 网络断开，已自动切换为 AI 托管继续对局。").takeLast(45),
                            stateSeq = gs.stateSeq + 1
                        )
                        _gameState.value = updated
                        repository.saveAutoGame(updated)
                        lanManager.hostBroadcastStateSync(updated)
                        showToast("${event.guestName} 已断开，自动转为 AI 托管")
                        scheduleAiTurnIfApplicable()
                    }

                    is LanSessionEvent.HostDisconnected -> {
                        val gs = _gameState.value
                        if (gs != null && gs.phase != TurnPhase.GAME_OVER) {
                            repository.archiveUnfinishedEndgame(gs, customTag = "联机中断残局")
                        }
                        showToast("⚠️ ${event.reason}（已自动归档至【残局继续】列表，可随时单机或重连续战）")
                    }

                    is LanSessionEvent.QuickChatReceived -> {
                        pushChatBubble(QuickChatBubble(event.senderName, event.senderAvatar, event.message))
                        playSfx(GameSfx.STEP_TICK)
                    }
                }
            }
        }
    }

    // =========================================================================
    // COMMAND DISPATCH & AI LOOP
    // =========================================================================

    /**
     * Checks whether the local user on this device is allowed to control `state.currentPlayer`.
     */
    fun canLocalUserAct(state: GameState): Boolean {
        if (state.phase == TurnPhase.GAME_OVER || _isRollingDice.value) return false
        val cp = state.currentPlayer
        if (cp.isAi || cp.isBankrupt) return false

        return when (state.config.mode) {
            GameMode.VS_AI, GameMode.LOCAL_PASS_PLAY -> true
            GameMode.LAN_MULTIPLAYER -> {
                val myClientId = lanUiState.value.localClientId
                cp.networkClientId == myClientId
            }
        }
    }

    fun dispatchPlayerCommand(cmd: GameCommand) {
        val gs = _gameState.value ?: return
        if (!canLocalUserAct(gs)) return

        if (gs.config.mode == GameMode.LAN_MULTIPLAYER && !lanUiState.value.isHost) {
            // Guest forwards command to Host; Host executes authoritatively and broadcasts STATE_SYNC
            playSfxForCommand(cmd)
            lanManager.sendGuestCommandToHost(cmd)
            return
        }

        viewModelScope.launch {
            if (cmd.type == GameCommand.CMD_ROLL_DICE || cmd.type == GameCommand.CMD_USE_REMOTE_DICE) {
                _isRollingDice.value = true
                playSfx(GameSfx.DICE_ROLL)
                delay(360L)
                _isRollingDice.value = false
            }
            applyAuthoritativeCommand(cmd)
        }
    }

    private fun applyAuthoritativeCommand(cmd: GameCommand) {
        val before = _gameState.value ?: return
        val after = MonopolyEngine.execute(before, cmd)
        if (after === before) return

        _gameState.value = after
        playSfxForTransition(before, after, cmd)

        // Persist auto-save on turn changes or key milestones
        if (after.phase != TurnPhase.GAME_OVER) {
            repository.saveAutoGame(after)
        }

        if (after.config.mode == GameMode.LAN_MULTIPLAYER && lanUiState.value.isHost) {
            lanManager.hostBroadcastStateSync(after)
        }

        checkAndRecordIfGameOver(after)
        scheduleAiTurnIfApplicable()
    }

    private fun scheduleAiTurnIfApplicable() {
        aiLoopJob?.cancel()
        val gs = _gameState.value ?: return
        if (gs.phase == TurnPhase.GAME_OVER) return
        // In LAN mode, ONLY the Host drives AI turns
        if (gs.config.mode == GameMode.LAN_MULTIPLAYER && !lanUiState.value.isHost) return
        if (!gs.currentPlayer.isAi || gs.currentPlayer.isBankrupt) return

        aiLoopJob = viewModelScope.launch {
            while (true) {
                val current = _gameState.value ?: break
                if (current.phase == TurnPhase.GAME_OVER) break
                if (!current.currentPlayer.isAi || current.currentPlayer.isBankrupt) break

                delay(620L)
                val latest = _gameState.value ?: break
                if (latest.phase == TurnPhase.GAME_OVER || !latest.currentPlayer.isAi) break

                val aiCmd = MonopolyAi.chooseNextCommand(latest)
                val next = MonopolyEngine.execute(latest, aiCmd)
                if (next === latest) {
                    // Safety fallback so AI never stalls
                    val forcedEnd = MonopolyEngine.execute(latest, GameCommand.endTurn(latest.currentPlayer.id))
                    if (forcedEnd !== latest) {
                        _gameState.value = forcedEnd
                        if (forcedEnd.config.mode == GameMode.LAN_MULTIPLAYER && lanUiState.value.isHost) {
                            lanManager.hostBroadcastStateSync(forcedEnd)
                        }
                    }
                    break
                }

                _gameState.value = next
                playSfxForTransition(latest, next, aiCmd)
                if (next.phase != TurnPhase.GAME_OVER) {
                    repository.saveAutoGame(next)
                }
                if (next.config.mode == GameMode.LAN_MULTIPLAYER && lanUiState.value.isHost) {
                    lanManager.hostBroadcastStateSync(next)
                }
                checkAndRecordIfGameOver(next)
            }
        }
    }

    private fun checkAndRecordIfGameOver(state: GameState) {
        if (state.phase != TurnPhase.GAME_OVER) return
        playSfx(GameSfx.VICTORY)
        val localPlayerIds = when (state.config.mode) {
            GameMode.VS_AI -> state.players.filter { !it.isAi }.map { it.id }.toSet()
            GameMode.LOCAL_PASS_PLAY -> setOf(0)
            GameMode.LAN_MULTIPLAYER -> {
                val myCid = lanUiState.value.localClientId
                state.players.filter { it.networkClientId == myCid }.map { it.id }.toSet()
            }
        }.ifEmpty { setOf(0) }

        repository.recordCompletedMatch(state, localPlayerIds)
    }

    private fun playSfxForCommand(cmd: GameCommand) {
        when (cmd.type) {
            GameCommand.CMD_ROLL_DICE, GameCommand.CMD_USE_REMOTE_DICE -> playSfx(GameSfx.DICE_ROLL)
            GameCommand.CMD_BUY_PROPERTY, GameCommand.CMD_UPGRADE_PROPERTY -> playSfx(GameSfx.BUY_OR_UPGRADE)
            else -> playSfx(GameSfx.STEP_TICK)
        }
    }

    private fun playSfxForTransition(before: GameState, after: GameState, cmd: GameCommand) {
        val delta = after.latestPopup?.amountDelta ?: 0
        when {
            after.phase == TurnPhase.GAME_OVER -> playSfx(GameSfx.VICTORY)
            cmd.type == GameCommand.CMD_BUY_PROPERTY || cmd.type == GameCommand.CMD_UPGRADE_PROPERTY ->
                playSfx(GameSfx.BUY_OR_UPGRADE)
            delta > 0 -> playSfx(GameSfx.CASH_GAIN)
            delta < 0 -> playSfx(GameSfx.RENT_OR_TAX)
            before.currentPlayerIndex != after.currentPlayerIndex -> playSfx(GameSfx.STEP_TICK)
            else -> playSfx(GameSfx.CARD_USE)
        }
    }

    private fun playSfx(sfx: GameSfx) {
        val p = database.value.profile
        feedback.play(sfx, soundEnabled = p.soundEnabled, hapticEnabled = p.hapticEnabled)
    }

    // =========================================================================
    // CROSS-DEVICE BACKUP, LAN DIRECT SYNC & WEBDAV CLOUD SYNC
    // =========================================================================

    private fun observeDirectSyncIncoming() {
        viewModelScope.launch {
            lanDirectSyncManager.uiState.collect { st ->
                val incoming = st.incomingPreview
                if (incoming != null) {
                    _pendingImportPreview.value = incoming
                    lanDirectSyncManager.clearIncomingPreview()
                }
            }
        }
    }

    fun generateFullCompactBackupCode(): String {
        return BackupCodec.encodeToCompactCode(
            payload = database.value,
            deviceLabel = repository.deviceLabel,
            isSingleSaveExport = false
        )
    }

    fun generateFullPrettyJsonBackup(): String {
        return BackupCodec.encodeToPrettyJson(
            payload = database.value,
            deviceLabel = repository.deviceLabel,
            isSingleSaveExport = false
        )
    }

    fun generateSingleSaveCompactCode(slot: SavedGameSlot): String {
        val payload = BackupCodec.createSingleSavePayload(database.value.profile, slot)
        return BackupCodec.encodeToCompactCode(
            payload = payload,
            deviceLabel = repository.deviceLabel,
            isSingleSaveExport = true
        )
    }

    fun prepareShareableBackupFile(singleSlot: SavedGameSlot? = null): File {
        return if (singleSlot != null) {
            val payload = BackupCodec.createSingleSavePayload(database.value.profile, singleSlot)
            val json = BackupCodec.encodeToPrettyJson(payload, repository.deviceLabel, isSingleSaveExport = true)
            repository.writeTempShareBackupFile(json, filePrefix = "monopoly_save")
        } else {
            val json = generateFullPrettyJsonBackup()
            repository.writeTempShareBackupFile(json, filePrefix = "monopoly_full_backup")
        }
    }

    fun stageImportForValidation(rawText: String) {
        val result = BackupCodec.decodeAndValidate(rawText)
        result.onSuccess { preview ->
            _pendingImportPreview.value = preview
        }.onFailure { err ->
            showToast("❌ 存档校验未通过：${err.message ?: "格式错误"}")
        }
    }

    fun dismissImportPreview() {
        _pendingImportPreview.value = null
    }

    fun confirmImportRestore(mode: RestoreMode) {
        val preview = _pendingImportPreview.value ?: return
        repository.applyCrossDeviceRestore(preview.envelope.payload, mode)
        _pendingImportPreview.value = null
        showToast("✅ 跨机数据已成功${mode.label.substringBefore("（")}！")
        playSfx(GameSfx.CASH_GAIN)
    }

    fun startLanSyncReceiver() {
        lanDirectSyncManager.startReceiverMode(
            deviceLabel = repository.deviceLabel,
            nickname = database.value.profile.nickname
        )
    }

    fun startLanSyncScanner() {
        lanDirectSyncManager.startScanningReceivers()
    }

    fun pushFullBackupOverLan(targetIp: String, targetPort: Int) {
        viewModelScope.launch {
            val code = generateFullCompactBackupCode()
            val res = lanDirectSyncManager.pushBackupToPeer(targetIp, targetPort, code)
            res.onSuccess { msg ->
                showToast("✅ $msg")
                playSfx(GameSfx.CASH_GAIN)
            }.onFailure { err ->
                showToast("❌ 推送失败：${err.message}")
            }
        }
    }

    fun updateCloudConfig(url: String, username: String, password: String) {
        repository.updateProfile {
            it.copy(
                cloudEndpointUrl = url.trim(),
                cloudUsername = username.trim(),
                cloudAppPassword = password
            )
        }
        showToast("已保存云端同步配置")
    }

    fun uploadBackupToCloud() {
        val p = database.value.profile
        if (p.cloudEndpointUrl.isBlank()) {
            showToast("请先填写 WebDAV 或 HTTP 云端同步地址")
            return
        }
        if (_isCloudSyncBusy.value) return
        _isCloudSyncBusy.value = true
        viewModelScope.launch {
            val json = generateFullPrettyJsonBackup()
            val res = WebDavCloudSync.uploadBackup(
                endpointUrl = p.cloudEndpointUrl,
                username = p.cloudUsername,
                password = p.cloudAppPassword,
                backupJson = json
            )
            _isCloudSyncBusy.value = false
            res.onSuccess { msg ->
                repository.updateProfile { it.copy(lastCloudSyncEpochMs = System.currentTimeMillis()) }
                showToast("☁️ $msg")
                playSfx(GameSfx.CASH_GAIN)
            }.onFailure { err ->
                showToast("☁️ 上传失败：${err.message}")
            }
        }
    }

    fun pullBackupFromCloud() {
        val p = database.value.profile
        if (p.cloudEndpointUrl.isBlank()) {
            showToast("请先填写 WebDAV 或 HTTP 云端同步地址")
            return
        }
        if (_isCloudSyncBusy.value) return
        _isCloudSyncBusy.value = true
        viewModelScope.launch {
            val res = WebDavCloudSync.downloadBackup(
                endpointUrl = p.cloudEndpointUrl,
                username = p.cloudUsername,
                password = p.cloudAppPassword
            )
            _isCloudSyncBusy.value = false
            res.onSuccess { preview ->
                repository.updateProfile { it.copy(lastCloudSyncEpochMs = System.currentTimeMillis()) }
                _pendingImportPreview.value = preview
                playSfx(GameSfx.CARD_USE)
            }.onFailure { err ->
                showToast("☁️ 拉取失败：${err.message}")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        lanManager.stopAll(silent = true)
        lanDirectSyncManager.stopAll()
        feedback.release()
    }
}
