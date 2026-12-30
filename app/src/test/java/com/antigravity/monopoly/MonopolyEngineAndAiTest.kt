package com.antigravity.monopoly

import com.antigravity.monopoly.engine.MonopolyAi
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.engine.MonopolyEngine
import com.antigravity.monopoly.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MonopolyEngineAndAiTest {

    private fun twoPlayerGame(startingCash: Int = 15000, maxRounds: Int = 30): GameState {
        return MonopolyEngine.createNewGame(
            config = MatchConfig(
                mode = GameMode.VS_AI,
                startingCash = startingCash,
                maxRounds = maxRounds,
                useDualDice = true
            ),
            playerSlots = listOf(
                PlayerSetupSlot(0, "玩家A", "🎩", 0, isAi = false),
                PlayerSetupSlot(1, "大亨AI", "🚗", 1, isAi = true, aiDifficulty = AiDifficulty.HARD)
            ),
            rng = Random(42)
        )
    }

    @Test
    fun `board geometry maps 28 unique perimeter coordinates`() {
        assertEquals(28, MonopolyBoardConfig.TILES.size)
        val coords = (0 until MonopolyBoardConfig.BOARD_SIZE).map { MonopolyBoardConfig.tileToGridCoord(it) }
        assertEquals(28, coords.toSet().size)
        assertEquals(0 to 0, coords[0])
        assertEquals(7 to 0, coords[7])
        assertEquals(7 to 7, coords[14])
        assertEquals(0 to 7, coords[21])
        assertTrue(coords.all { (c, r) -> c == 0 || c == 7 || r == 0 || r == 7 })
    }

    @Test
    fun `remote dice, property purchase, monopoly bonus, and roadblock interception work deterministically`() {
        var state = twoPlayerGame()
        // Grant player 0 REMOTE_DICE and ROADBLOCK
        state = state.copy(
            players = state.players.map {
                if (it.id == 0) it.copy(cards = listOf(TacticalCardType.REMOTE_DICE, TacticalCardType.ROADBLOCK))
                else it
            }
        )

        // Player 0 places roadblock at tile 3 (香港, BROWN) and uses remote dice for 5 steps -> must be intercepted at tile 3!
        state = MonopolyEngine.execute(state, GameCommand.placeRoadblock(0, 3), Random(1))
        assertTrue(state.tiles[3].hasRoadblock)

        state = MonopolyEngine.execute(state, GameCommand.useRemoteDice(0, 5), Random(1))
        assertEquals(3, state.players[0].position)
        assertFalse(state.tiles[3].hasRoadblock)
        assertEquals(TurnPhase.AWAITING_BUY_OR_SKIP, state.phase)

        // Buy tile 3 (香港 ¥1000)
        state = MonopolyEngine.execute(state, GameCommand.buyProperty(0), Random(1))
        assertEquals(0, state.tiles[3].ownerId)
        assertEquals(14000, state.players[0].cash)

        // Also assign tile 1 (台北, other BROWN property) to player 0 to form BROWN monopoly
        state = state.copy(
            tiles = state.tiles.map { if (it.tileIndex == 1) it.copy(ownerId = 0) else it }
        )
        assertTrue(MonopolyEngine.hasActiveMonopoly(state, 0, DistrictGroup.BROWN))

        // Base rent of 香港 lv0 is 200 -> with monopoly +50% = 300!
        assertEquals(300, MonopolyEngine.calculateRent(state, 3, 6))

        // Player 0 can perform remote monopoly upgrade once during TURN_END
        state = MonopolyEngine.execute(state, GameCommand.upgradeProperty(0, 3), Random(1))
        assertEquals(1, state.tiles[3].buildingLevel)
        assertTrue(state.remoteUpgradeUsedThisTurn)
    }

    @Test
    fun `rent shield and bankruptcy asset transfer to creditor work accurately`() {
        var state = twoPlayerGame(startingCash = 1000)
        // Player 1 owns tile 27 (北京 lv4 rent = 17800) and tile 26 (上海) -> monopoly!
        state = state.copy(
            tiles = state.tiles.map {
                when (it.tileIndex) {
                    26 -> it.copy(ownerId = 1, buildingLevel = 2)
                    27 -> it.copy(ownerId = 1, buildingLevel = 4)
                    1 -> it.copy(ownerId = 0, buildingLevel = 0) // Player 0 owns Taipei
                    else -> it
                }
            },
            players = state.players.map {
                if (it.id == 0) it.copy(position = 25, cash = 500, cards = listOf(TacticalCardType.REMOTE_DICE, TacticalCardType.RENT_SHIELD))
                else it
            }
        )

        // Step 2 onto tile 27 (北京) with RENT_SHIELD in hand -> prompts shield decision
        state = MonopolyEngine.execute(state, GameCommand.useRemoteDice(0, 2), Random(7))
        assertEquals(TurnPhase.AWAITING_RENT_SHIELD_DECISION, state.phase)

        // Decline shield -> enters DEBT_SETTLEMENT since 500 < rent
        state = MonopolyEngine.execute(state, GameCommand.decideRentShield(0, useShield = false), Random(7))
        assertEquals(TurnPhase.DEBT_SETTLEMENT, state.phase)

        // Auto settle debt -> liquidating Taipei (+400) gives 900, still < 26700 -> Player 0 goes BANKRUPT and deeds transfer to Player 1!
        state = MonopolyEngine.execute(state, GameCommand.autoSettleDebt(0), Random(7))
        assertTrue(state.players[0].isBankrupt)
        assertEquals(1, state.tiles[1].ownerId)
        assertEquals(TurnPhase.GAME_OVER, state.phase)
        assertEquals(1, state.winnerPlayerId)
    }

    @Test
    fun `four AI bots complete full 35-round game without stalling`() {
        var state = MonopolyEngine.createNewGame(
            config = MatchConfig(mode = GameMode.VS_AI, startingCash = 12000, maxRounds = 35, useDualDice = true),
            playerSlots = listOf(
                PlayerSetupSlot(0, "简单AI", "🎩", 0, isAi = true, aiDifficulty = AiDifficulty.EASY),
                PlayerSetupSlot(1, "标准AI", "🚗", 1, isAi = true, aiDifficulty = AiDifficulty.MEDIUM),
                PlayerSetupSlot(2, "大亨AI-1", "🐱", 2, isAi = true, aiDifficulty = AiDifficulty.HARD),
                PlayerSetupSlot(3, "大亨AI-2", "🚀", 3, isAi = true, aiDifficulty = AiDifficulty.HARD)
            ),
            rng = Random(2026)
        )

        val rng = Random(999)
        var safetySteps = 0
        while (state.phase != TurnPhase.GAME_OVER && safetySteps < 2500) {
            val cmd = MonopolyAi.chooseNextCommand(state)
            val next = MonopolyEngine.execute(state, cmd, rng)
            assertNotSame("AI command must advance game state ($cmd at phase ${state.phase})", state, next)
            state = next
            safetySteps++
        }

        assertEquals(TurnPhase.GAME_OVER, state.phase)
        assertNotNull(state.winnerPlayerId)
        assertTrue("Game finished cleanly in $safetySteps actions", safetySteps in 10..2499)
    }
}
