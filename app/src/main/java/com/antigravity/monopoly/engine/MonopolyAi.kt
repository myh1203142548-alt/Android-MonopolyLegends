package com.antigravity.monopoly.engine

import com.antigravity.monopoly.model.*

/**
 * Strategic 3-tier AI controller for Monopoly / Richman.
 * Always produces a legal [GameCommand] for `state.currentPlayer` so AI turns progress smoothly.
 */
object MonopolyAi {

    fun chooseNextCommand(state: GameState): GameCommand {
        val ai = state.currentPlayer
        val difficulty = ai.aiDifficulty

        return when (state.phase) {
            TurnPhase.PRE_ROLL -> choosePreRollCommand(state, ai, difficulty)
            TurnPhase.AWAITING_BUY_OR_SKIP -> chooseBuyDecision(state, ai, difficulty)
            TurnPhase.AWAITING_UPGRADE_OR_END -> chooseUpgradeOrEnd(state, ai, difficulty)
            TurnPhase.AWAITING_RENT_SHIELD_DECISION -> chooseRentShieldDecision(state, ai, difficulty)
            TurnPhase.DEBT_SETTLEMENT -> GameCommand.autoSettleDebt(ai.id)
            TurnPhase.TURN_END -> chooseTurnEndManagementOrFinish(state, ai, difficulty)
            TurnPhase.GAME_OVER -> GameCommand.endTurn(ai.id)
        }
    }

    private fun choosePreRollCommand(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): GameCommand {
        // 1. Always redeem wealth god card immediately for free liquidity
        if (ai.cards.contains(TacticalCardType.WEALTH_GOD)) {
            return GameCommand.useWealthGod(ai.id)
        }

        // 2. Handle Jail escape decisions
        if (ai.jailTurnsRemaining > 0) {
            if (ai.cards.contains(TacticalCardType.JAIL_FREE)) {
                return GameCommand.useJailFree(ai.id)
            }
            val unownedCount = state.tiles.count {
                it.ownerId == null && MonopolyBoardConfig.specAt(it.tileIndex).isPurchasable
            }
            // Escape early when properties are still up for grabs; stay safe late-game if map is dangerous
            val shouldBail = when (difficulty) {
                AiDifficulty.EASY -> ai.cash >= 2600
                AiDifficulty.MEDIUM -> unownedCount >= 4 && ai.cash >= 1800
                AiDifficulty.HARD -> unownedCount >= 3 && ai.cash >= 1500
            }
            if (shouldBail && ai.cash >= MonopolyBoardConfig.JAIL_BAIL_COST) {
                return GameCommand.payJailBail(ai.id)
            }
            return GameCommand.rollDice(ai.id)
        }

        // 3. Tactical Roadblock trap deployment (Medium & Hard AI)
        if (difficulty != AiDifficulty.EASY && ai.cards.contains(TacticalCardType.ROADBLOCK)) {
            val bestTrapTile = findBestRoadblockTile(state, ai, difficulty)
            if (bestTrapTile != null) {
                return GameCommand.placeRoadblock(ai.id, bestTrapTile)
            }
        }

        // 4. Remote Dice sniper targeting (Medium & Hard AI)
        if (difficulty != AiDifficulty.EASY && ai.cards.contains(TacticalCardType.REMOTE_DICE)) {
            val bestStep = findBestRemoteDiceStep(state, ai, difficulty)
            if (bestStep != null) {
                return GameCommand.useRemoteDice(ai.id, bestStep)
            }
        }

        return GameCommand.rollDice(ai.id)
    }

    private fun chooseBuyDecision(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): GameCommand {
        val spec = MonopolyBoardConfig.specAt(ai.position)
        val remainingCash = ai.cash - spec.purchasePrice
        if (remainingCash < 0) return GameCommand.skipBuy(ai.id)

        val completesMyMonopoly = completesDistrictFor(state, ai.id, spec)
        val blocksOpponentMonopoly = state.players.any { opp ->
            opp.id != ai.id && !opp.isBankrupt && completesDistrictFor(state, opp.id, spec)
        }

        val safetyReserve = when (difficulty) {
            AiDifficulty.EASY -> 1600
            AiDifficulty.MEDIUM -> 700
            AiDifficulty.HARD -> {
                val maxEnemyRent = estimateMaxEnemyRent(state, ai.id)
                if (completesMyMonopoly || blocksOpponentMonopoly) 150
                else (maxEnemyRent * 0.35).toInt().coerceIn(250, 1100)
            }
        }

        return if (remainingCash >= safetyReserve || (difficulty == AiDifficulty.HARD && completesMyMonopoly)) {
            GameCommand.buyProperty(ai.id)
        } else {
            GameCommand.skipBuy(ai.id)
        }
    }

    private fun chooseUpgradeOrEnd(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): GameCommand {
        val spec = MonopolyBoardConfig.specAt(ai.position)
        val rt = state.tiles[ai.position]
        if (spec.type == TileType.PROPERTY && rt.ownerId == ai.id && !rt.isMortgaged &&
            rt.buildingLevel < MonopolyBoardConfig.MAX_BUILDING_LEVEL
        ) {
            val reserve = when (difficulty) {
                AiDifficulty.EASY -> 2000
                AiDifficulty.MEDIUM -> 900
                AiDifficulty.HARD -> (estimateMaxEnemyRent(state, ai.id) * 0.4).toInt().coerceIn(400, 1400)
            }
            if (ai.cash - spec.upgradeCost >= reserve) {
                return GameCommand.upgradeProperty(ai.id, ai.position)
            }
        }
        return chooseTurnEndManagementOrFinish(state, ai, difficulty)
    }

    private fun chooseRentShieldDecision(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): GameCommand {
        val rent = state.pendingRentAmount
        val threshold = when (difficulty) {
            AiDifficulty.EASY -> 600
            AiDifficulty.MEDIUM -> 1100
            AiDifficulty.HARD -> if (rent > ai.cash * 0.45) 700 else 1400
        }
        return GameCommand.decideRentShield(ai.id, useShield = rent >= threshold || rent > ai.cash)
    }

    private fun chooseTurnEndManagementOrFinish(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): GameCommand {
        // 1. Redeem high-value mortgaged properties when cash is healthy
        val reserve = if (difficulty == AiDifficulty.HARD) 1200 else 1800
        val redeemable = state.tiles
            .filter { it.ownerId == ai.id && it.isMortgaged }
            .sortedByDescending { MonopolyBoardConfig.specAt(it.tileIndex).purchasePrice }
            .firstOrNull { ai.cash - MonopolyEngine.redeemCost(MonopolyBoardConfig.specAt(it.tileIndex)) >= reserve }
        if (redeemable != null) {
            return GameCommand.redeemProperty(ai.id, redeemable.tileIndex)
        }

        // 2. Remote upgrade on monopolized districts once per turn (Medium & Hard AI)
        if (difficulty != AiDifficulty.EASY && !state.remoteUpgradeUsedThisTurn) {
            val monopolyUpgradeTarget = state.tiles
                .filter { rt ->
                    val spec = MonopolyBoardConfig.specAt(rt.tileIndex)
                    rt.ownerId == ai.id && !rt.isMortgaged &&
                        spec.type == TileType.PROPERTY &&
                        rt.buildingLevel < MonopolyBoardConfig.MAX_BUILDING_LEVEL &&
                        MonopolyEngine.hasActiveMonopoly(state, ai.id, spec.district) &&
                        ai.cash - spec.upgradeCost >= reserve
                }
                .maxByOrNull { MonopolyBoardConfig.specAt(it.tileIndex).purchasePrice }

            if (monopolyUpgradeTarget != null) {
                return GameCommand.upgradeProperty(ai.id, monopolyUpgradeTarget.tileIndex)
            }
        }

        return GameCommand.endTurn(ai.id)
    }

    private fun findBestRoadblockTile(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): Int? {
        // Place roadblock on our highest-rent tile that an opponent is 1..9 steps behind!
        val opponents = state.players.filter { it.id != ai.id && !it.isBankrupt && it.jailTurnsRemaining == 0 }
        if (opponents.isEmpty()) return null

        val candidateTiles = state.tiles.filter { rt ->
            rt.ownerId == ai.id && !rt.isMortgaged && !rt.hasRoadblock &&
                rt.tileIndex != MonopolyBoardConfig.JAIL_TILE_INDEX &&
                rt.tileIndex != MonopolyBoardConfig.GO_TO_JAIL_TILE_INDEX
        }

        var bestIdx: Int? = null
        var bestScore = 0
        val minRentRequired = if (difficulty == AiDifficulty.HARD) 900 else 1400

        for (rt in candidateTiles) {
            val rent = MonopolyEngine.calculateRent(state, rt.tileIndex, 7)
            if (rent < minRentRequired) continue
            // Don't trap ourselves right ahead (1..7 steps ahead of AI)
            val distFromAi = forwardDistance(ai.position, rt.tileIndex)
            if (distFromAi in 1..7) continue

            val approachingOpponents = opponents.count { opp ->
                forwardDistance(opp.position, rt.tileIndex) in 2..9
            }
            if (approachingOpponents > 0) {
                val score = rent * approachingOpponents
                if (score > bestScore) {
                    bestScore = score
                    bestIdx = rt.tileIndex
                }
            }
        }
        return bestIdx
    }

    private fun findBestRemoteDiceStep(
        state: GameState,
        ai: PlayerState,
        difficulty: AiDifficulty
    ): Int? {
        var bestStep: Int? = null
        var bestValue = if (difficulty == AiDifficulty.HARD) 1600 else 2100

        for (step in 1..6) {
            // Ensure no roadblock blocks earlier step onto enemy trap
            var blockedEarly = false
            for (mid in 1 until step) {
                val midIdx = (ai.position + mid) % MonopolyBoardConfig.BOARD_SIZE
                if (state.tiles[midIdx].hasRoadblock) {
                    blockedEarly = true
                    break
                }
            }
            if (blockedEarly) continue

            val targetIdx = (ai.position + step) % MonopolyBoardConfig.BOARD_SIZE
            val spec = MonopolyBoardConfig.specAt(targetIdx)
            val rt = state.tiles[targetIdx]
            var score = 0

            when {
                spec.type == TileType.JACKPOT -> {
                    score = state.jackpotPool
                }
                spec.isPurchasable && rt.ownerId == null && ai.cash >= spec.purchasePrice + 500 -> {
                    if (completesDistrictFor(state, ai.id, spec)) {
                        score = spec.purchasePrice + 1500
                    } else if (spec.district == DistrictGroup.GOLD || spec.district == DistrictGroup.RED) {
                        score = spec.purchasePrice - 700
                    }
                }
                spec.type == TileType.PROPERTY && rt.ownerId == ai.id && !rt.isMortgaged &&
                    rt.buildingLevel in 1 until MonopolyBoardConfig.MAX_BUILDING_LEVEL &&
                    ai.cash >= spec.upgradeCost + 900 -> {
                    score = 1750
                }
            }

            if (score > bestValue) {
                bestValue = score
                bestStep = step
            }
        }
        return bestStep
    }

    private fun completesDistrictFor(
        state: GameState,
        playerId: Int,
        targetSpec: BoardTileSpec
    ): Boolean {
        val group = MonopolyBoardConfig.tilesInDistrict(targetSpec.district)
        if (group.size < 2 || targetSpec.type != TileType.PROPERTY) return false
        return group.all { s ->
            s.index == targetSpec.index || state.tiles[s.index].ownerId == playerId
        }
    }

    private fun estimateMaxEnemyRent(state: GameState, myId: Int): Int {
        var maxRent = 0
        for (rt in state.tiles) {
            if (rt.ownerId != null && rt.ownerId != myId && !rt.isMortgaged) {
                val rent = MonopolyEngine.calculateRent(state, rt.tileIndex, 8)
                if (rent > maxRent) maxRent = rent
            }
        }
        return maxRent
    }

    private fun forwardDistance(from: Int, to: Int): Int {
        return ((to - from) + MonopolyBoardConfig.BOARD_SIZE) % MonopolyBoardConfig.BOARD_SIZE
    }
}
