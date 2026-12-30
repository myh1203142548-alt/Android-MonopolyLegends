package com.antigravity.monopoly.data

import com.antigravity.monopoly.model.GameMode
import com.antigravity.monopoly.model.GameState
import java.util.UUID

data class PlayerProfileAndSettings(
    val nickname: String = "大富豪",
    val avatar: String = "🎩",
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val defaultAiDifficulty: String = "MEDIUM",
    val preferredLanPort: Int = 39688,
    val cloudEndpointUrl: String = "",
    val cloudUsername: String = "",
    val cloudAppPassword: String = "",
    val lastCloudSyncEpochMs: Long? = null
)

data class SavedGameSlot(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val savedAtEpochMs: Long = System.currentTimeMillis(),
    val modeLabel: String,
    val roundNumber: Int,
    val playerSummaries: List<String>,
    val gameState: GameState
)

data class MatchPlayerStanding(
    val rank: Int,
    val name: String,
    val avatar: String,
    val isAi: Boolean,
    val finalNetWorth: Int,
    val finalCash: Int,
    val propertiesOwned: Int,
    val isBankrupt: Boolean
)

data class MatchHistoryRecord(
    val id: String = UUID.randomUUID().toString(),
    val matchId: String,
    val playedAtEpochMs: Long = System.currentTimeMillis(),
    val mode: GameMode,
    val totalRounds: Int,
    val winnerName: String,
    val winnerAvatar: String,
    val localPlayerWon: Boolean,
    val winReason: String,
    val standings: List<MatchPlayerStanding>,
    val finalEndgameState: GameState? = null
)

data class ModeRecord(
    val played: Int = 0,
    val wins: Int = 0
)

data class PlayerStatistics(
    val totalPlayed: Int = 0,
    val totalWins: Int = 0,
    val highestNetWorth: Int = 0,
    val totalRentEarned: Long = 0L,
    val vsAiRecord: ModeRecord = ModeRecord(),
    val localPassPlayGames: Int = 0,
    val lanRecord: ModeRecord = ModeRecord()
)

data class AppDatabasePayload(
    val profile: PlayerProfileAndSettings = PlayerProfileAndSettings(),
    val statistics: PlayerStatistics = PlayerStatistics(),
    val autoSaveGame: SavedGameSlot? = null,
    val unfinishedEndgames: List<SavedGameSlot> = emptyList(),
    val manualSaves: List<SavedGameSlot> = emptyList(),
    val matchHistory: List<MatchHistoryRecord> = emptyList(),
    val clearedScenarioIds: List<String> = emptyList()
)

data class BackupEnvelope(
    val appId: String = APP_ID,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val deviceLabel: String = "Android Device",
    val isSingleSaveExport: Boolean = false,
    val sha256Checksum: String = "",
    val payload: AppDatabasePayload = AppDatabasePayload()
) {
    companion object {
        const val APP_ID = "com.antigravity.monopoly"
        const val CURRENT_SCHEMA_VERSION = 2
        const val COMPACT_PREFIX = "DFWBAK1:"
    }
}

data class BackupPreviewInfo(
    val envelope: BackupEnvelope,
    val checksumVerified: Boolean,
    val nickname: String,
    val isSingleSaveExport: Boolean,
    val totalPlayed: Int,
    val unfinishedEndgameCount: Int = 0,
    val manualSaveCount: Int,
    val hasAutoSave: Boolean,
    val matchHistoryCount: Int,
    val clearedScenarioCount: Int = 0,
    val createdAtEpochMs: Long,
    val deviceLabel: String
)

enum class RestoreMode(val label: String, val description: String) {
    MERGE("智能合并（推荐）", "保留最新进度存档与未完残局，合并所有不重复的历史对局记录与残局通关进度"),
    OVERWRITE("全量覆盖", "使用导入的数据完全替换本机现有存档、残局与历史战绩")
}
