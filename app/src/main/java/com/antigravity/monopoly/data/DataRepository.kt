package com.antigravity.monopoly.data

import android.content.Context
import android.os.Build
import com.antigravity.monopoly.engine.MonopolyEngine
import com.antigravity.monopoly.model.GameMode
import com.antigravity.monopoly.model.GameState
import com.antigravity.monopoly.model.TurnPhase
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Atomic JSON repository managing profile settings, auto-save, multi-match unfinished endgames,
 * manual save slots, match history standings (with overtime snapshots), cleared scenario badges,
 * and shareable cross-device backup files.
 */
class DataRepository(private val appContext: Context) {

    private val gson = GsonBuilder().create()
    private val ioMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val dbFile = File(appContext.filesDir, "monopoly_database_v1.json")
    private val tmpFile = File(appContext.filesDir, "monopoly_database_v1.json.tmp")

    private val _database = MutableStateFlow(loadInitialFromDisk())
    val database: StateFlow<AppDatabasePayload> = _database.asStateFlow()

    val deviceLabel: String
        get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" }

    private fun loadInitialFromDisk(): AppDatabasePayload {
        return try {
            val source = when {
                dbFile.exists() && dbFile.length() > 0L -> dbFile
                tmpFile.exists() && tmpFile.length() > 0L -> tmpFile
                else -> null
            } ?: return AppDatabasePayload()
            val text = source.readText(StandardCharsets.UTF_8)
            val parsed = gson.fromJson(text, AppDatabasePayload::class.java)
            BackupCodec.sanitizePayload(parsed)
        } catch (_: Exception) {
            AppDatabasePayload()
        }
    }

    private fun persistAsync(payload: AppDatabasePayload) {
        val clean = BackupCodec.sanitizePayload(payload)
        _database.value = clean
        scope.launch {
            ioMutex.withLock {
                runCatching {
                    val json = gson.toJson(clean)
                    tmpFile.writeText(json, StandardCharsets.UTF_8)
                    if (dbFile.exists()) {
                        dbFile.delete()
                    }
                    tmpFile.renameTo(dbFile)
                }
            }
        }
    }

    fun updateProfile(transform: (PlayerProfileAndSettings) -> PlayerProfileAndSettings) {
        val current = _database.value
        persistAsync(current.copy(profile = transform(current.profile)))
    }

    /**
     * Saves the active game into `autoSaveGame` while automatically preserving any previously active
     * unfinished match into `unfinishedEndgames` so starting a new match NEVER loses a previous unfinished game!
     */
    fun saveAutoGame(state: GameState?) {
        val current = _database.value
        val previousAuto = current.autoSaveGame
        var updatedUnfinished = current.unfinishedEndgames

        // If switching away from an active unfinished match, archive it automatically into unfinishedEndgames
        if (previousAuto != null &&
            previousAuto.gameState.matchId != state?.matchId &&
            isWorthArchivingAsEndgame(previousAuto.gameState)
        ) {
            val prevGs = previousAuto.gameState
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(previousAuto.savedAtEpochMs))
            val archivedSlot = createSlotFromState(
                id = "endgame_${prevGs.matchId}",
                title = buildEndgameTitle(prevGs, fmt),
                state = prevGs,
                timestampMs = previousAuto.savedAtEpochMs
            )
            updatedUnfinished = (listOf(archivedSlot) + updatedUnfinished.filterNot {
                it.gameState.matchId == prevGs.matchId
            }).take(20)
        }

        if (state == null) {
            persistAsync(current.copy(autoSaveGame = null, unfinishedEndgames = updatedUnfinished))
            return
        }

        // Remove the newly active match from the archived background list since it is now the top live autoSaveGame
        updatedUnfinished = updatedUnfinished.filterNot { it.gameState.matchId == state.matchId }

        val slot = createSlotFromState(
            id = "autosave_slot",
            title = buildEndgameTitle(state, "最近进行"),
            state = state
        )
        persistAsync(
            current.copy(
                autoSaveGame = slot,
                unfinishedEndgames = updatedUnfinished
            )
        )
    }

    /**
     * Explicitly archives an unfinished / interrupted match (e.g. LAN disconnect or manual pause) into `unfinishedEndgames`.
     */
    fun archiveUnfinishedEndgame(state: GameState, customTag: String? = null) {
        if (state.phase == TurnPhase.GAME_OVER) return
        val current = _database.value
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())
        val title = if (!customTag.isNullOrBlank()) {
            "$customTag · 第 ${state.roundNumber} 回合 ($fmt)"
        } else {
            buildEndgameTitle(state, fmt)
        }
        val slot = createSlotFromState(
            id = "endgame_${state.matchId}",
            title = title,
            state = state
        )
        val filtered = current.unfinishedEndgames.filterNot { it.gameState.matchId == state.matchId }
        val updatedAuto = if (current.autoSaveGame?.gameState?.matchId == state.matchId) slot.copy(id = "autosave_slot") else current.autoSaveGame
        persistAsync(
            current.copy(
                autoSaveGame = updatedAuto,
                unfinishedEndgames = (listOf(slot) + filtered).take(20)
            )
        )
    }

    fun deleteUnfinishedEndgame(slotId: String) {
        val current = _database.value
        val updatedAuto = if (slotId == "autosave_slot") null else current.autoSaveGame
        val updatedList = current.unfinishedEndgames.filterNot { it.id == slotId }
        persistAsync(current.copy(autoSaveGame = updatedAuto, unfinishedEndgames = updatedList))
    }

    fun saveManualGame(customTitle: String, state: GameState, overwriteSlotId: String? = null): SavedGameSlot {
        val current = _database.value
        val id = overwriteSlotId ?: UUID.randomUUID().toString()
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date())
        val finalTitle = customTitle.trim().ifBlank { "${state.config.mode.label} · 第${state.roundNumber}回合 ($fmt)" }
        val newSlot = createSlotFromState(id = id, title = finalTitle, state = state)
        val filtered = current.manualSaves.filterNot { it.id == id }
        val updatedList = (listOf(newSlot) + filtered).take(30)
        persistAsync(current.copy(manualSaves = updatedList))
        return newSlot
    }

    fun deleteManualSave(slotId: String) {
        val current = _database.value
        persistAsync(current.copy(manualSaves = current.manualSaves.filterNot { it.id == slotId }))
    }

    fun recordCompletedMatch(
        state: GameState,
        localControlledPlayerIds: Set<Int>
    ) {
        val current = _database.value
        val matchRecordKey = if (state.overtimeCount > 0) "${state.matchId}_ot${state.overtimeCount}" else state.matchId
        if (current.matchHistory.any { it.matchId == matchRecordKey }) return

        val sortedPlayers = state.players.sortedWith(
            compareBy<com.antigravity.monopoly.model.PlayerState> { it.isBankrupt }
                .thenByDescending { MonopolyEngine.calculateNetWorth(state, it.id) }
        )

        val standings = sortedPlayers.mapIndexed { idx, p ->
            MatchPlayerStanding(
                rank = idx + 1,
                name = p.name,
                avatar = p.avatar,
                isAi = p.isAi,
                finalNetWorth = MonopolyEngine.calculateNetWorth(state, p.id),
                finalCash = p.cash,
                propertiesOwned = state.tiles.count { it.ownerId == p.id },
                isBankrupt = p.isBankrupt
            )
        }

        val winner = state.players.firstOrNull { it.id == state.winnerPlayerId } ?: sortedPlayers.first()
        val localWon = winner.id in localControlledPlayerIds
        val bestLocalWorth = state.players
            .filter { it.id in localControlledPlayerIds }
            .maxOfOrNull { MonopolyEngine.calculateNetWorth(state, it.id) } ?: 0
        val localRentEarned = state.players
            .filter { it.id in localControlledPlayerIds }
            .sumOf { it.totalRentCollected.toLong() }

        val record = MatchHistoryRecord(
            matchId = matchRecordKey,
            playedAtEpochMs = System.currentTimeMillis(),
            mode = state.config.mode,
            totalRounds = state.roundNumber,
            winnerName = winner.name,
            winnerAvatar = winner.avatar,
            localPlayerWon = localWon,
            winReason = state.winReason ?: "${winner.name} 获胜",
            standings = standings,
            finalEndgameState = if (state.canContinueOvertimeEndgame) state else null
        )

        val oldStats = current.statistics
        val updatedStats = oldStats.copy(
            totalPlayed = oldStats.totalPlayed + 1,
            totalWins = oldStats.totalWins + if (localWon) 1 else 0,
            highestNetWorth = maxOf(oldStats.highestNetWorth, bestLocalWorth),
            totalRentEarned = oldStats.totalRentEarned + localRentEarned,
            vsAiRecord = if (state.config.mode == GameMode.VS_AI) {
                ModeRecord(
                    played = oldStats.vsAiRecord.played + 1,
                    wins = oldStats.vsAiRecord.wins + if (localWon) 1 else 0
                )
            } else oldStats.vsAiRecord,
            localPassPlayGames = oldStats.localPassPlayGames + if (state.config.mode == GameMode.LOCAL_PASS_PLAY) 1 else 0,
            lanRecord = if (state.config.mode == GameMode.LAN_MULTIPLAYER) {
                ModeRecord(
                    played = oldStats.lanRecord.played + 1,
                    wins = oldStats.lanRecord.wins + if (localWon) 1 else 0
                )
            } else oldStats.lanRecord
        )

        val updatedAutoSave = if (current.autoSaveGame?.gameState?.matchId == state.matchId) {
            null
        } else {
            current.autoSaveGame
        }
        val updatedUnfinished = current.unfinishedEndgames.filterNot { it.gameState.matchId == state.matchId }

        val updatedClearedScenarios = if (localWon && !state.scenarioId.isNullOrBlank()) {
            (current.clearedScenarioIds + state.scenarioId).distinct()
        } else {
            current.clearedScenarioIds
        }

        persistAsync(
            current.copy(
                statistics = updatedStats,
                autoSaveGame = updatedAutoSave,
                unfinishedEndgames = updatedUnfinished,
                matchHistory = (listOf(record) + current.matchHistory).take(120),
                clearedScenarioIds = updatedClearedScenarios
            )
        )
    }

    fun applyCrossDeviceRestore(importedPayload: AppDatabasePayload, mode: RestoreMode) {
        val merged = BackupCodec.applyRestore(
            current = _database.value,
            imported = importedPayload,
            mode = mode
        )
        persistAsync(merged)
    }

    fun writeTempShareBackupFile(jsonContent: String, filePrefix: String = "monopoly_backup"): File {
        val dir = File(appContext.cacheDir, "backups").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(dir, "${filePrefix}_$stamp.json")
        outFile.writeText(jsonContent, StandardCharsets.UTF_8)
        return outFile
    }

    private fun isWorthArchivingAsEndgame(state: GameState): Boolean {
        if (state.phase == TurnPhase.GAME_OVER) return false
        return state.roundNumber >= 2 ||
            state.stateSeq > 2L ||
            state.tiles.any { it.ownerId != null } ||
            !state.scenarioId.isNullOrBlank()
    }

    private fun buildEndgameTitle(state: GameState, timeLabel: String): String {
        val ownedCount = state.tiles.count { it.ownerId != null }
        val prefix = if (!state.scenarioId.isNullOrBlank()) "残局挑战" else "${state.config.mode.label}残局"
        return "$prefix · 第${state.roundNumber}回合 (${ownedCount}地 · $timeLabel)"
    }

    fun createSlotFromState(
        id: String,
        title: String,
        state: GameState,
        timestampMs: Long = System.currentTimeMillis()
    ): SavedGameSlot {
        val summaries = state.players.map { p ->
            val status = if (p.isBankrupt) "破产" else "净值¥${MonopolyEngine.calculateNetWorth(state, p.id)}"
            "${p.avatar}${p.name} ($status)"
        }
        return SavedGameSlot(
            id = id,
            title = title,
            savedAtEpochMs = timestampMs,
            modeLabel = state.config.mode.label,
            roundNumber = state.roundNumber,
            playerSummaries = summaries,
            gameState = state
        )
    }
}
