package com.antigravity.monopoly.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Checksummed cross-device backup serializer supporting:
 * 1. Pretty UTF-8 JSON backup files (`.json`)
 * 2. Compact GZIP + Base64 clipboard migration codes (`DFWBAK1:...`)
 * 3. Single-save-slot / single-endgame cross-device export & full career export
 * 4. Smart Merge & Full Overwrite restoration without leaking local cloud credentials.
 */
object BackupCodec {

    private val compactGson: Gson = Gson()
    private val prettyGson: Gson = GsonBuilder().setPrettyPrinting().create()

    private const val MAX_MANUAL_SAVES = 30
    private const val MAX_UNFINISHED_ENDGAMES = 20
    private const val MAX_MATCH_HISTORY = 120
    private const val MAX_HISTORY_SNAPSHOTS = 15

    fun createEnvelope(
        payload: AppDatabasePayload,
        deviceLabel: String = "Android Richman Device",
        isSingleSaveExport: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): BackupEnvelope {
        val scrubbed = sanitizePayload(payload).let {
            it.copy(profile = it.profile.copy(cloudAppPassword = ""))
        }
        val checksum = computePayloadSha256(scrubbed)
        return BackupEnvelope(
            appId = BackupEnvelope.APP_ID,
            schemaVersion = BackupEnvelope.CURRENT_SCHEMA_VERSION,
            createdAtEpochMs = nowEpochMs,
            deviceLabel = deviceLabel,
            isSingleSaveExport = isSingleSaveExport,
            sha256Checksum = checksum,
            payload = scrubbed
        )
    }

    fun createSingleSavePayload(
        currentProfile: PlayerProfileAndSettings,
        slot: SavedGameSlot
    ): AppDatabasePayload {
        return AppDatabasePayload(
            profile = currentProfile.copy(cloudAppPassword = ""),
            statistics = PlayerStatistics(),
            autoSaveGame = null,
            unfinishedEndgames = emptyList(),
            manualSaves = listOf(slot),
            matchHistory = emptyList(),
            clearedScenarioIds = emptyList()
        )
    }

    fun encodeToPrettyJson(
        payload: AppDatabasePayload,
        deviceLabel: String = "Android Richman Device",
        isSingleSaveExport: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val envelope = createEnvelope(payload, deviceLabel, isSingleSaveExport, nowEpochMs)
        return prettyGson.toJson(envelope)
    }

    fun encodeToCompactCode(
        payload: AppDatabasePayload,
        deviceLabel: String = "Android Richman Device",
        isSingleSaveExport: Boolean = false,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val envelope = createEnvelope(payload, deviceLabel, isSingleSaveExport, nowEpochMs)
        val rawJsonBytes = compactGson.toJson(envelope).toByteArray(StandardCharsets.UTF_8)
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { gzip ->
            gzip.write(rawJsonBytes)
        }
        return BackupEnvelope.COMPACT_PREFIX + PureBase64.encode(bos.toByteArray())
    }

    fun decodeAndValidate(rawInput: String): Result<BackupPreviewInfo> {
        return runCatching {
            val trimmed = rawInput.trim()
            require(trimmed.isNotEmpty()) { "跨机存档或残局码内容为空" }

            val jsonText = if (trimmed.startsWith(BackupEnvelope.COMPACT_PREFIX)) {
                val b64 = trimmed.removePrefix(BackupEnvelope.COMPACT_PREFIX).trim()
                val compressed = PureBase64.decode(b64)
                GZIPInputStream(ByteArrayInputStream(compressed)).use { gis ->
                    gis.readBytes().toString(StandardCharsets.UTF_8)
                }
            } else {
                trimmed
            }

            val parsed = compactGson.fromJson(jsonText, BackupEnvelope::class.java)
                ?: throw IllegalArgumentException("无法识别的存档 JSON 结构")

            require(parsed.appId == BackupEnvelope.APP_ID) {
                "应用标识不匹配 (${parsed.appId})，请确认是环球大富翁存档"
            }
            require(parsed.schemaVersion in 1..BackupEnvelope.CURRENT_SCHEMA_VERSION) {
                "存档协议版本过高 (v${parsed.schemaVersion})，请升级客户端"
            }

            val sanitizedPayload = sanitizePayload(parsed.payload)
            val expectedHash = computePayloadSha256(sanitizedPayload)
            require(parsed.sha256Checksum.equals(expectedHash, ignoreCase = true)) {
                "SHA-256 校验和不匹配，存档或残局码可能损坏或粘贴不完整"
            }

            val normalizedEnvelope = parsed.copy(payload = sanitizedPayload)
            BackupPreviewInfo(
                envelope = normalizedEnvelope,
                checksumVerified = true,
                nickname = sanitizedPayload.profile.nickname,
                isSingleSaveExport = normalizedEnvelope.isSingleSaveExport,
                totalPlayed = sanitizedPayload.statistics.totalPlayed,
                unfinishedEndgameCount = sanitizedPayload.unfinishedEndgames.size,
                manualSaveCount = sanitizedPayload.manualSaves.size,
                hasAutoSave = sanitizedPayload.autoSaveGame != null,
                matchHistoryCount = sanitizedPayload.matchHistory.size,
                clearedScenarioCount = sanitizedPayload.clearedScenarioIds.size,
                createdAtEpochMs = normalizedEnvelope.createdAtEpochMs,
                deviceLabel = normalizedEnvelope.deviceLabel
            )
        }
    }

    fun applyRestore(
        current: AppDatabasePayload,
        imported: AppDatabasePayload,
        mode: RestoreMode
    ): AppDatabasePayload {
        val cleanCurrent = sanitizePayload(current)
        val cleanImported = sanitizePayload(imported)

        fun preserveCloudConfig(targetProfile: PlayerProfileAndSettings): PlayerProfileAndSettings {
            return targetProfile.copy(
                cloudEndpointUrl = targetProfile.cloudEndpointUrl.ifBlank { cleanCurrent.profile.cloudEndpointUrl },
                cloudUsername = targetProfile.cloudUsername.ifBlank { cleanCurrent.profile.cloudUsername },
                cloudAppPassword = cleanCurrent.profile.cloudAppPassword,
                lastCloudSyncEpochMs = cleanCurrent.profile.lastCloudSyncEpochMs
            )
        }

        if (mode == RestoreMode.OVERWRITE) {
            return cleanImported.copy(profile = preserveCloudConfig(cleanImported.profile))
        }

        // MERGE manual saves by slot ID (keep newer savedAtEpochMs)
        val mergedSavesMap = LinkedHashMap<String, SavedGameSlot>()
        for (slot in cleanCurrent.manualSaves + cleanImported.manualSaves) {
            val existing = mergedSavesMap[slot.id]
            if (existing == null || slot.savedAtEpochMs > existing.savedAtEpochMs) {
                mergedSavesMap[slot.id] = slot
            }
        }
        val mergedSaves = mergedSavesMap.values
            .sortedByDescending { it.savedAtEpochMs }
            .take(MAX_MANUAL_SAVES)

        // MERGE unfinished endgames by gameState.matchId (keep newer savedAtEpochMs)
        val mergedAutoSave = listOfNotNull(cleanCurrent.autoSaveGame, cleanImported.autoSaveGame)
            .maxByOrNull { it.savedAtEpochMs }
        val olderAutoSave = listOfNotNull(cleanCurrent.autoSaveGame, cleanImported.autoSaveGame)
            .firstOrNull { it !== mergedAutoSave && it.gameState.matchId != mergedAutoSave?.gameState?.matchId }

        val mergedUnfinishedMap = LinkedHashMap<String, SavedGameSlot>()
        val allUnfinishedCandidates = cleanCurrent.unfinishedEndgames +
            cleanImported.unfinishedEndgames +
            listOfNotNull(olderAutoSave)
        for (slot in allUnfinishedCandidates) {
            val matchKey = slot.gameState.matchId.ifBlank { slot.id }
            if (matchKey == mergedAutoSave?.gameState?.matchId) continue
            val existing = mergedUnfinishedMap[matchKey]
            if (existing == null || slot.savedAtEpochMs > existing.savedAtEpochMs) {
                mergedUnfinishedMap[matchKey] = slot.copy(id = "endgame_$matchKey")
            }
        }
        val mergedUnfinished = mergedUnfinishedMap.values
            .sortedByDescending { it.savedAtEpochMs }
            .take(MAX_UNFINISHED_ENDGAMES)

        // MERGE match history by matchId or record id
        val mergedHistoryMap = LinkedHashMap<String, MatchHistoryRecord>()
        for (rec in cleanCurrent.matchHistory + cleanImported.matchHistory) {
            val key = rec.matchId.ifBlank { rec.id }
            val existing = mergedHistoryMap[key]
            if (existing == null) {
                mergedHistoryMap[key] = rec
            } else if (existing.finalEndgameState == null && rec.finalEndgameState != null) {
                mergedHistoryMap[key] = existing.copy(finalEndgameState = rec.finalEndgameState)
            }
        }
        val mergedHistory = mergedHistoryMap.values
            .sortedByDescending { it.playedAtEpochMs }
            .take(MAX_MATCH_HISTORY)
            .mapIndexed { index, rec ->
                if (index >= MAX_HISTORY_SNAPSHOTS) rec.copy(finalEndgameState = null) else rec
            }

        val mergedClearedScenarios = (cleanCurrent.clearedScenarioIds + cleanImported.clearedScenarioIds)
            .filter { it.isNotBlank() }
            .distinct()

        val s1 = cleanCurrent.statistics
        val s2 = cleanImported.statistics
        val historyWins = mergedHistory.count { it.localPlayerWon }
        val mergedStats = PlayerStatistics(
            totalPlayed = maxOf(s1.totalPlayed, s2.totalPlayed, mergedHistory.size),
            totalWins = maxOf(s1.totalWins, s2.totalWins, historyWins),
            highestNetWorth = maxOf(s1.highestNetWorth, s2.highestNetWorth),
            totalRentEarned = maxOf(s1.totalRentEarned, s2.totalRentEarned),
            vsAiRecord = mergeModeRecord(s1.vsAiRecord, s2.vsAiRecord),
            localPassPlayGames = maxOf(s1.localPassPlayGames, s2.localPassPlayGames),
            lanRecord = mergeModeRecord(s1.lanRecord, s2.lanRecord)
        )

        val baseProfile = if (cleanCurrent.profile.nickname == "大富豪" && cleanImported.profile.nickname.isNotBlank()) {
            cleanCurrent.profile.copy(
                nickname = cleanImported.profile.nickname,
                avatar = cleanImported.profile.avatar
            )
        } else {
            cleanCurrent.profile
        }

        return AppDatabasePayload(
            profile = preserveCloudConfig(baseProfile),
            statistics = mergedStats,
            autoSaveGame = mergedAutoSave,
            unfinishedEndgames = mergedUnfinished,
            manualSaves = mergedSaves,
            matchHistory = mergedHistory,
            clearedScenarioIds = mergedClearedScenarios
        )
    }

    private fun mergeModeRecord(a: ModeRecord, b: ModeRecord): ModeRecord {
        val wins = maxOf(a.wins, b.wins)
        return ModeRecord(
            played = maxOf(a.played, b.played, wins),
            wins = wins
        )
    }

    @Suppress("SENSELESS_COMPARISON")
    fun sanitizePayload(raw: AppDatabasePayload?): AppDatabasePayload {
        if (raw == null) return AppDatabasePayload()
        val safeProfile = (raw.profile ?: PlayerProfileAndSettings()).let { p ->
            p.copy(
                nickname = (p.nickname ?: "大富豪").trim().ifBlank { "大富豪" }.take(16),
                avatar = (p.avatar ?: "🎩").ifBlank { "🎩" },
                defaultAiDifficulty = p.defaultAiDifficulty ?: "MEDIUM",
                preferredLanPort = p.preferredLanPort.coerceIn(1025, 65534),
                cloudEndpointUrl = (p.cloudEndpointUrl ?: "").trim(),
                cloudUsername = (p.cloudUsername ?: "").trim(),
                cloudAppPassword = p.cloudAppPassword ?: ""
            )
        }
        val safeStats = raw.statistics ?: PlayerStatistics()
        val safeUnfinished = (raw.unfinishedEndgames ?: emptyList())
            .sortedByDescending { it.savedAtEpochMs }
            .distinctBy { it.gameState.matchId.ifBlank { it.id } }
            .take(MAX_UNFINISHED_ENDGAMES)
        val safeSaves = (raw.manualSaves ?: emptyList())
            .sortedByDescending { it.savedAtEpochMs }
            .take(MAX_MANUAL_SAVES)
        val safeHistory = (raw.matchHistory ?: emptyList())
            .sortedByDescending { it.playedAtEpochMs }
            .take(MAX_MATCH_HISTORY)
            .mapIndexed { index, rec ->
                if (index >= MAX_HISTORY_SNAPSHOTS) rec.copy(finalEndgameState = null) else rec
            }
        val safeCleared = (raw.clearedScenarioIds ?: emptyList())
            .filter { !it.isNullOrBlank() }
            .distinct()
        return AppDatabasePayload(
            profile = safeProfile,
            statistics = safeStats,
            autoSaveGame = raw.autoSaveGame,
            unfinishedEndgames = safeUnfinished,
            manualSaves = safeSaves,
            matchHistory = safeHistory,
            clearedScenarioIds = safeCleared
        )
    }

    fun computePayloadSha256(payload: AppDatabasePayload): String {
        val canonicalJson = compactGson.toJson(payload)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalJson.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    /**
     * Pure Kotlin RFC-4648 Base64 codec working identically on Android API 24+ and JVM unit tests.
     */
    object PureBase64 {
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        private val DECODE_TABLE = IntArray(128) { -1 }.apply {
            for (i in ALPHABET.indices) {
                this[ALPHABET[i].code] = i
            }
            this['-'.code] = 62
            this['_'.code] = 63
        }

        fun encode(data: ByteArray): String {
            val sb = StringBuilder(((data.size + 2) / 3) * 4)
            var i = 0
            while (i < data.size) {
                val b0 = data[i].toInt() and 0xFF
                val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
                val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
                val triple = (b0 shl 16) or (b1 shl 8) or b2

                sb.append(ALPHABET[(triple ushr 18) and 0x3F])
                sb.append(ALPHABET[(triple ushr 12) and 0x3F])
                sb.append(if (i + 1 < data.size) ALPHABET[(triple ushr 6) and 0x3F] else '=')
                sb.append(if (i + 2 < data.size) ALPHABET[triple and 0x3F] else '=')
                i += 3
            }
            return sb.toString()
        }

        fun decode(input: String): ByteArray {
            val clean = input.filterNot { it.isWhitespace() || it == '=' }
            if (clean.isEmpty()) return ByteArray(0)
            val outLen = (clean.length * 3) / 4
            val out = ByteArray(outLen)
            var outIdx = 0
            var acc = 0
            var bits = 0
            for (ch in clean) {
                val code = ch.code
                val v = if (code in 0 until 128) DECODE_TABLE[code] else -1
                require(v >= 0) { "无效的存档编码字符: $ch" }
                acc = (acc shl 6) or v
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    if (outIdx < out.size) {
                        out[outIdx++] = ((acc ushr bits) and 0xFF).toByte()
                    }
                }
            }
            return if (outIdx == out.size) out else out.copyOf(outIdx)
        }
    }
}
