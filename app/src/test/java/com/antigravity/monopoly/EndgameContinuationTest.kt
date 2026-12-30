package com.antigravity.monopoly

import com.antigravity.monopoly.data.*
import com.antigravity.monopoly.engine.*
import com.antigravity.monopoly.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class EndgameContinuationTest {

    @Test
    fun `completed round-limit match can continue into overtime endgame preserving all assets`() {
        var state = MonopolyEngine.createNewGame(
            config = MatchConfig(mode = GameMode.VS_AI, startingCash = 20000, maxRounds = 6, useDualDice = true),
            playerSlots = listOf(
                PlayerSetupSlot(0, "富豪A", "🎩", 0, isAi = true, aiDifficulty = AiDifficulty.MEDIUM),
                PlayerSetupSlot(1, "富豪B", "🚗", 1, isAi = true, aiDifficulty = AiDifficulty.HARD)
            ),
            rng = Random(101)
        )

        val rng = Random(202)
        var steps = 0
        while (state.phase != TurnPhase.GAME_OVER && steps < 400) {
            state = MonopolyEngine.execute(state, MonopolyAi.chooseNextCommand(state), rng)
            steps++
        }

        assertEquals(TurnPhase.GAME_OVER, state.phase)
        assertTrue("At least 2 players should survive a 6-round high-cash game", state.canContinueOvertimeEndgame)

        val preOvertimeCash0 = state.players[0].cash
        val preOvertimeOwnedCount = state.tiles.count { it.ownerId != null }

        // Continue endgame with +10 overtime rounds
        val continued = MonopolyEngine.continueEndgameOvertime(state, extraRounds = 10)
        assertEquals(TurnPhase.PRE_ROLL, continued.phase)
        assertNull(continued.winnerPlayerId)
        assertEquals(1, continued.overtimeCount)
        assertEquals(7, continued.roundNumber)
        assertEquals(16, continued.config.maxRounds)
        assertEquals(preOvertimeCash0, continued.players[0].cash)
        assertEquals(preOvertimeOwnedCount, continued.tiles.count { it.ownerId != null })

        // Switch to endless elimination mode via customizeResumedEndgame and override AI difficulty
        val endless = MonopolyEngine.customizeResumedEndgame(
            state = continued,
            extraRoundsMode = 0,
            overrideAiDifficulty = AiDifficulty.EASY
        )
        assertEquals(0, endless.config.maxRounds)
        assertTrue(endless.players.filter { it.isAi }.all { it.aiDifficulty == AiDifficulty.EASY })
    }

    @Test
    fun `all 5 preset endgame scenarios load legally and execute tactical commands cleanly`() {
        assertEquals(5, EndgameScenarios.PRESET_SCENARIOS.size)
        for (spec in EndgameScenarios.PRESET_SCENARIOS) {
            val gs = EndgameScenarios.buildPresetScenarioGame(spec.id, "测试玩家", "👑")
            assertEquals(28, gs.tiles.size)
            assertEquals(TurnPhase.PRE_ROLL, gs.phase)
            assertEquals(0, gs.currentPlayerIndex)
            assertFalse(gs.players[0].isAi)
            assertEquals(spec.id, gs.scenarioId)
            assertTrue("Preset scenario ${spec.id} should have pre-owned tiles", gs.tiles.any { it.ownerId != null })

            // Verify first human roll or jail escape executes cleanly
            val firstCmd = if (gs.players[0].jailTurnsRemaining > 0 && gs.players[0].cards.contains(TacticalCardType.JAIL_FREE)) {
                GameCommand.useJailFree(0)
            } else {
                GameCommand.rollDice(0)
            }
            val after = MonopolyEngine.execute(gs, firstCmd, Random(55))
            assertNotSame(gs, after)
        }
    }

    @Test
    fun `dynamic endgame generator produces playable mid and late endgames for all stages`() {
        for (stage in DynamicEndgameStage.entries) {
            val generated = EndgameScenarios.generateDynamicEndgame(
                stage = stage,
                playerCount = 4,
                aiDifficulty = AiDifficulty.HARD,
                playerNickname = "闯关者",
                playerAvatar = "🎩",
                rng = Random(20261229)
            )
            assertEquals(TurnPhase.PRE_ROLL, generated.phase)
            assertEquals(0, generated.currentPlayerIndex)
            assertFalse(generated.players[0].isAi)
            assertFalse(generated.players[0].isBankrupt)
            assertTrue(generated.roundNumber >= stage.targetRounds)
            assertTrue("Generated endgame should have developed properties", generated.tiles.count { it.ownerId != null } >= 3)
        }
    }

    @Test
    fun `cross-device smart merge preserves multiple unfinished endgames and cleared scenarios without loss`() {
        val g1 = EndgameScenarios.buildPresetScenarioGame("SCENARIO_DESPERATE_COMEBACK", "设备A", "🎩")
        val g2 = EndgameScenarios.buildPresetScenarioGame("SCENARIO_TYCOON_DUEL", "设备A", "🎩")
        val g3 = EndgameScenarios.buildPresetScenarioGame("SCENARIO_TRANSIT_EMPIRE", "设备B", "🚗")
        val g4 = EndgameScenarios.buildPresetScenarioGame("SCENARIO_FOUR_WAY_SIEGE", "设备B", "🚗")

        val slot1 = SavedGameSlot("autosave_slot", "A最近残局", 1000L, "人机对战", 26, listOf("A"), g1)
        val slot2 = SavedGameSlot("endgame_${g2.matchId}", "A归档残局", 900L, "人机对战", 30, listOf("A"), g2)
        val slot3 = SavedGameSlot("autosave_slot", "B最新残局", 2000L, "人机对战", 22, listOf("B"), g3)
        val slot4 = SavedGameSlot("endgame_${g4.matchId}", "B归档残局", 1500L, "人机对战", 25, listOf("B"), g4)

        val payloadA = AppDatabasePayload(
            autoSaveGame = slot1,
            unfinishedEndgames = listOf(slot2),
            clearedScenarioIds = listOf("SCENARIO_DESPERATE_COMEBACK")
        )
        val payloadB = AppDatabasePayload(
            autoSaveGame = slot3,
            unfinishedEndgames = listOf(slot4),
            clearedScenarioIds = listOf("SCENARIO_TRANSIT_EMPIRE", "SCENARIO_DESPERATE_COMEBACK")
        )

        val merged = BackupCodec.applyRestore(current = payloadA, imported = payloadB, mode = RestoreMode.MERGE)
        // Newer autoSave (slot3) stays as autoSaveGame, while displaced older autoSave (slot1) + slot2 + slot4 are all kept in unfinishedEndgames!
        assertEquals(g3.matchId, merged.autoSaveGame?.gameState?.matchId)
        assertEquals(3, merged.unfinishedEndgames.size)
        assertEquals(2, merged.clearedScenarioIds.size)
    }
}
