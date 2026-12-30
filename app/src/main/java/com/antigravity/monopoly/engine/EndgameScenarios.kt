package com.antigravity.monopoly.engine

import com.antigravity.monopoly.model.*
import java.util.UUID
import kotlin.random.Random

data class EndgameScenarioSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val difficultyStars: Int,
    val tag: String,
    val objectiveText: String,
    val tacticalHint: String
)

enum class DynamicEndgameStage(val label: String, val description: String, val targetRounds: Int) {
    MID_SCRAMBLE("中期圈地混战", "约第 14 回合，半数地皮已售，街区垄断初现雏形", 14),
    LATE_SKYSCRAPER("后期地王决战", "约第 26 回合，高星摩天楼林立，一步踏错万劫不复", 26),
    UNDERDOG_SURVIVAL("逆风绝境求生", "约第 22 回合，你的资金落后于 AI 巨头，但手握全套王牌道具", 22)
}

/**
 * Provides 5 curated Richman Endgame Challenge scenarios + a dynamic realistic endgame generator.
 */
object EndgameScenarios {

    val PRESET_SCENARIOS: List<EndgameScenarioSpec> = listOf(
        EndgameScenarioSpec(
            id = "SCENARIO_DESPERATE_COMEBACK",
            title = "第一关：绝境翻盘 · 虎口夺金",
            subtitle = "第 26/40 回合 · 1v1 巅峰残局",
            difficultyStars = 4,
            tag = "以弱胜强",
            objectiveText = "第 40 回合结束前总净值超越【华尔街大亨AI】，或直接令其破产！",
            tacticalHint = "你位于 25 号【国际空港】且已拥有【上海】，用 🎯遥控骰子 精准走 2 步抢下 27 号【北京】达成至尊金色垄断，再在自家地王上架设 🚧路障！"
        ),
        EndgameScenarioSpec(
            id = "SCENARIO_TRANSIT_EMPIRE",
            title = "第二关：交通水电 · 现金流绞杀",
            subtitle = "第 22/38 回合 · 3 人商业博弈",
            difficultyStars = 2,
            tag = "稳扎稳打",
            objectiveText = "利用全套交通枢纽与水电公用事业的密集过路费，拖垮重金囤积高价地皮的对手！",
            tacticalHint = "【地产狂人AI】虽坐拥上海北京但现金仅剩 ¥1,100，在你的三星香港或高铁总站设下 🚧路障 即可引爆其债务危机。"
        ),
        EndgameScenarioSpec(
            id = "SCENARIO_TYCOON_DUEL",
            title = "第三关：双雄争霸 · 摩天决战",
            subtitle = "第 30/45 回合 · 双巨头正面硬刚",
            difficultyStars = 3,
            tag = "势均力敌",
            objectiveText = "双方各垄断两大核心商业区且均手握万金，最后 15 回合决出环球首富！",
            tacticalHint = "善用每回合一次的【垄断街区远程加盖】特权优先拉满巴黎、伦敦、柏林的星级，并用 🛡️免租护盾 化解对手硅谷高额租金。"
        ),
        EndgameScenarioSpec(
            id = "SCENARIO_FINAL_FIVE_JACKPOT",
            title = "第四关：读秒绝杀 · 奖池狙击",
            subtitle = "第 36/40 回合 · 最后 5 轮极限冲刺",
            difficultyStars = 4,
            tag = "极限读秒",
            objectiveText = "仅剩最后 5 个回合，当前总资产落后首富 ¥5,800，必须在第 40 回合结束前完成反超！",
            tacticalHint = "14 号【中央奖池】已累积高达 ¥10,500 巨额彩金！你位于 9 号【东京】，果断使用 🎯遥控骰子 走 5 步独揽万吨奖池！"
        ),
        EndgameScenarioSpec(
            id = "SCENARIO_FOUR_WAY_SIEGE",
            title = "第五关：四面楚歌 · 禁闭突围",
            subtitle = "第 25/45 回合 · 4 人修罗场残局",
            difficultyStars = 5,
            tag = "大师挑战",
            objectiveText = "身处进修院禁闭且三大东亚地产全部抵押，从三位 AI 巨头的包围网中杀出重围夺冠！",
            tacticalHint = "先用 💰财神赐福 补充现金，再用 📜出狱许可 免费脱困，在资产管理中赎回首尔/新加坡/东京瞬间激活东亚街区垄断！"
        )
    )

    fun buildPresetScenarioGame(
        scenarioId: String,
        playerNickname: String,
        playerAvatar: String
    ): GameState {
        val cleanName = playerNickname.ifBlank { "大富豪" }
        val cleanAvatar = playerAvatar.ifBlank { "🎩" }
        val blankTiles = (0 until MonopolyBoardConfig.BOARD_SIZE).map { TileRuntimeState(tileIndex = it) }

        fun setOwned(
            list: MutableList<TileRuntimeState>,
            indices: List<Int>,
            ownerId: Int,
            level: Int = 0,
            mortgaged: Boolean = false
        ) {
            for (idx in indices) {
                val spec = MonopolyBoardConfig.specAt(idx)
                val safeLvl = if (spec.type == TileType.PROPERTY) level.coerceIn(0, 4) else 0
                list[idx] = TileRuntimeState(
                    tileIndex = idx,
                    ownerId = ownerId,
                    buildingLevel = safeLvl,
                    isMortgaged = mortgaged
                )
            }
        }

        return when (scenarioId) {
            "SCENARIO_DESPERATE_COMEBACK" -> {
                val tiles = blankTiles.toMutableList()
                // Player 0 owns Brown monopoly (1,3 lv2) + Shanghai (26 lv2) + Station 25; Beijing (27) is unowned!
                setOwned(tiles, listOf(1, 3), ownerId = 0, level = 2)
                setOwned(tiles, listOf(26), ownerId = 0, level = 2)
                setOwned(tiles, listOf(25), ownerId = 0)
                // AI 1 owns Orange monopoly (16,18,19 lv2) + Red monopoly (22,24 lv3) + Station 5, 15
                setOwned(tiles, listOf(16, 18, 19), ownerId = 1, level = 2)
                setOwned(tiles, listOf(22, 24), ownerId = 1, level = 3)
                setOwned(tiles, listOf(5, 15), ownerId = 1)

                val p0 = PlayerState(
                    id = 0, name = cleanName, avatar = cleanAvatar, colorSlot = 0, isAi = false,
                    cash = 4800, position = 25,
                    cards = listOf(TacticalCardType.REMOTE_DICE, TacticalCardType.ROADBLOCK, TacticalCardType.RENT_SHIELD)
                )
                val p1 = PlayerState(
                    id = 1, name = "华尔街大亨AI", avatar = "🚀", colorSlot = 1, isAi = true,
                    aiDifficulty = AiDifficulty.HARD,
                    cash = 11200, position = 19,
                    cards = listOf(TacticalCardType.WEALTH_GOD)
                )
                val spec = PRESET_SCENARIOS.first { it.id == scenarioId }
                GameState(
                    matchId = UUID.randomUUID().toString(),
                    config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 40, useDualDice = true),
                    roundNumber = 26,
                    currentPlayerIndex = 0,
                    phase = TurnPhase.PRE_ROLL,
                    tiles = tiles,
                    players = listOf(p0, p1),
                    jackpotPool = 4600,
                    scenarioId = scenarioId,
                    latestPopup = EventPopupInfo(spec.title, spec.tacticalHint, "SYSTEM"),
                    logs = listOf(
                        "♟️ 载入经典残局【${spec.title}】（第 26/40 回合）！",
                        "💡 破局锦囊：${spec.tacticalHint}"
                    )
                )
            }

            "SCENARIO_TRANSIT_EMPIRE" -> {
                val tiles = blankTiles.toMutableList()
                // Player 0 owns all 3 stations (5,15,25), both utilities (10,20), and Brown monopoly (1,3 lv3)
                setOwned(tiles, listOf(5, 15, 25, 10, 20), ownerId = 0)
                setOwned(tiles, listOf(1, 3), ownerId = 0, level = 3)
                // AI 1 owns Shanghai & Beijing (lv1) but low cash!
                setOwned(tiles, listOf(26, 27), ownerId = 1, level = 1)
                // AI 2 owns Pink monopoly (11,13 lv1)
                setOwned(tiles, listOf(11, 13), ownerId = 2, level = 1)

                val p0 = PlayerState(
                    id = 0, name = cleanName, avatar = cleanAvatar, colorSlot = 0, isAi = false,
                    cash = 5400, position = 0,
                    cards = listOf(TacticalCardType.ROADBLOCK, TacticalCardType.ROADBLOCK, TacticalCardType.RENT_SHIELD)
                )
                val p1 = PlayerState(
                    id = 1, name = "地产狂人AI", avatar = "👑", colorSlot = 1, isAi = true,
                    aiDifficulty = AiDifficulty.MEDIUM, cash = 1100, position = 27
                )
                val p2 = PlayerState(
                    id = 2, name = "钱夫人AI", avatar = "🚗", colorSlot = 2, isAi = true,
                    aiDifficulty = AiDifficulty.MEDIUM, cash = 4200, position = 10
                )
                val spec = PRESET_SCENARIOS.first { it.id == scenarioId }
                GameState(
                    matchId = UUID.randomUUID().toString(),
                    config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 38, useDualDice = true),
                    roundNumber = 22,
                    currentPlayerIndex = 0,
                    phase = TurnPhase.PRE_ROLL,
                    tiles = tiles,
                    players = listOf(p0, p1, p2),
                    jackpotPool = 3200,
                    scenarioId = scenarioId,
                    latestPopup = EventPopupInfo(spec.title, spec.tacticalHint, "SYSTEM"),
                    logs = listOf(
                        "♟️ 载入经典残局【${spec.title}】（第 22/38 回合）！",
                        "💡 破局锦囊：${spec.tacticalHint}"
                    )
                )
            }

            "SCENARIO_TYCOON_DUEL" -> {
                val tiles = blankTiles.toMutableList()
                // Player 0: Orange (16,18,19 lv2) + Pink (11,13 lv2) + Station 15
                setOwned(tiles, listOf(16, 18, 19), ownerId = 0, level = 2)
                setOwned(tiles, listOf(11, 13), ownerId = 0, level = 2)
                setOwned(tiles, listOf(15), ownerId = 0)
                // AI 1: Red (22,24 lv2) + Cyan (6,8,9 lv2) + Station 5, 25
                setOwned(tiles, listOf(22, 24), ownerId = 1, level = 2)
                setOwned(tiles, listOf(6, 8, 9), ownerId = 1, level = 2)
                setOwned(tiles, listOf(5, 25), ownerId = 1)

                val p0 = PlayerState(
                    id = 0, name = cleanName, avatar = cleanAvatar, colorSlot = 0, isAi = false,
                    cash = 11800, position = 14,
                    cards = listOf(TacticalCardType.RENT_SHIELD, TacticalCardType.REMOTE_DICE)
                )
                val p1 = PlayerState(
                    id = 1, name = "硅谷巨鳄AI", avatar = "🚀", colorSlot = 1, isAi = true,
                    aiDifficulty = AiDifficulty.HARD, cash = 12200, position = 7,
                    cards = listOf(TacticalCardType.ROADBLOCK, TacticalCardType.RENT_SHIELD)
                )
                val spec = PRESET_SCENARIOS.first { it.id == scenarioId }
                GameState(
                    matchId = UUID.randomUUID().toString(),
                    config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 45, useDualDice = true),
                    roundNumber = 30,
                    currentPlayerIndex = 0,
                    phase = TurnPhase.PRE_ROLL,
                    tiles = tiles,
                    players = listOf(p0, p1),
                    jackpotPool = 8800,
                    scenarioId = scenarioId,
                    latestPopup = EventPopupInfo(spec.title, spec.tacticalHint, "SYSTEM"),
                    logs = listOf(
                        "♟️ 载入经典残局【${spec.title}】（第 30/45 回合）！",
                        "💡 破局锦囊：${spec.tacticalHint}"
                    )
                )
            }

            "SCENARIO_FINAL_FIVE_JACKPOT" -> {
                val tiles = blankTiles.toMutableList()
                // Player 0: Cyan (6,8,9 lv2) + Pink (11,13 lv1)
                setOwned(tiles, listOf(6, 8, 9), ownerId = 0, level = 2)
                setOwned(tiles, listOf(11, 13), ownerId = 0, level = 1)
                // AI 1: Gold (26,27 lv2) + Brown (1,3 lv2)
                setOwned(tiles, listOf(26, 27), ownerId = 1, level = 2)
                setOwned(tiles, listOf(1, 3), ownerId = 1, level = 2)
                // AI 2: Orange (16,18,19 lv1)
                setOwned(tiles, listOf(16, 18, 19), ownerId = 2, level = 1)

                val p0 = PlayerState(
                    id = 0, name = cleanName, avatar = cleanAvatar, colorSlot = 0, isAi = false,
                    cash = 5200, position = 9,
                    cards = listOf(TacticalCardType.REMOTE_DICE, TacticalCardType.RENT_SHIELD, TacticalCardType.ROADBLOCK)
                )
                val p1 = PlayerState(
                    id = 1, name = "首富擂主AI", avatar = "👑", colorSlot = 1, isAi = true,
                    aiDifficulty = AiDifficulty.HARD, cash = 8900, position = 15
                )
                val p2 = PlayerState(
                    id = 2, name = "欧陆财阀AI", avatar = "🐱", colorSlot = 2, isAi = true,
                    aiDifficulty = AiDifficulty.MEDIUM, cash = 6100, position = 21
                )
                val spec = PRESET_SCENARIOS.first { it.id == scenarioId }
                GameState(
                    matchId = UUID.randomUUID().toString(),
                    config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 40, useDualDice = true),
                    roundNumber = 36,
                    currentPlayerIndex = 0,
                    phase = TurnPhase.PRE_ROLL,
                    tiles = tiles,
                    players = listOf(p0, p1, p2),
                    jackpotPool = 10500,
                    scenarioId = scenarioId,
                    latestPopup = EventPopupInfo(spec.title, spec.tacticalHint, "SYSTEM"),
                    logs = listOf(
                        "♟️ 载入经典残局【${spec.title}】（第 36/40 回合，仅剩最后 5 轮）！",
                        "💡 破局锦囊：${spec.tacticalHint}"
                    )
                )
            }

            else -> {
                // SCENARIO_FOUR_WAY_SIEGE
                val tiles = blankTiles.toMutableList()
                // Player 0: Cyan (6,8,9 mortgaged!) + Brown (1,3 lv2)
                setOwned(tiles, listOf(6, 8, 9), ownerId = 0, level = 0, mortgaged = true)
                setOwned(tiles, listOf(1, 3), ownerId = 0, level = 2)
                // AI 1: Orange (16,18,19 lv2)
                setOwned(tiles, listOf(16, 18, 19), ownerId = 1, level = 2)
                // AI 2: Red (22,24 lv2) + Station 5, 15
                setOwned(tiles, listOf(22, 24), ownerId = 2, level = 2)
                setOwned(tiles, listOf(5, 15), ownerId = 2)
                // AI 3: Pink (11,13 lv2) + Shanghai (26 lv1)
                setOwned(tiles, listOf(11, 13), ownerId = 3, level = 2)
                setOwned(tiles, listOf(26), ownerId = 3, level = 1)

                val p0 = PlayerState(
                    id = 0, name = cleanName, avatar = cleanAvatar, colorSlot = 0, isAi = false,
                    cash = 5600, position = MonopolyBoardConfig.JAIL_TILE_INDEX, jailTurnsRemaining = 2,
                    cards = listOf(
                        TacticalCardType.JAIL_FREE,
                        TacticalCardType.WEALTH_GOD,
                        TacticalCardType.REMOTE_DICE,
                        TacticalCardType.RENT_SHIELD
                    )
                )
                val p1 = PlayerState(
                    id = 1, name = "钱夫人AI", avatar = "🚗", colorSlot = 1, isAi = true,
                    aiDifficulty = AiDifficulty.HARD, cash = 7200, position = 4
                )
                val p2 = PlayerState(
                    id = 2, name = "阿土伯AI", avatar = "🐱", colorSlot = 2, isAi = true,
                    aiDifficulty = AiDifficulty.MEDIUM, cash = 6800, position = 14
                )
                val p3 = PlayerState(
                    id = 3, name = "华尔街AI", avatar = "🚀", colorSlot = 3, isAi = true,
                    aiDifficulty = AiDifficulty.HARD, cash = 7500, position = 25
                )
                val spec = PRESET_SCENARIOS.last()
                GameState(
                    matchId = UUID.randomUUID().toString(),
                    config = MatchConfig(mode = GameMode.VS_AI, startingCash = 15000, maxRounds = 45, useDualDice = true),
                    roundNumber = 25,
                    currentPlayerIndex = 0,
                    phase = TurnPhase.PRE_ROLL,
                    tiles = tiles,
                    players = listOf(p0, p1, p2, p3),
                    jackpotPool = 6400,
                    scenarioId = "SCENARIO_FOUR_WAY_SIEGE",
                    latestPopup = EventPopupInfo(spec.title, spec.tacticalHint, "SYSTEM"),
                    logs = listOf(
                        "♟️ 载入大师残局【${spec.title}】（第 25/45 回合）！",
                        "💡 破局锦囊：${spec.tacticalHint}"
                    )
                )
            }
        }
    }

    /**
     * Generates a fresh, 100% legal mid-game or late-game endgame by fast-forwarding an AI simulation
     * up to [stage.targetRounds] and handing control of Seat 0 to the human player at `TurnPhase.PRE_ROLL`.
     */
    fun generateDynamicEndgame(
        stage: DynamicEndgameStage,
        playerCount: Int,
        aiDifficulty: AiDifficulty,
        playerNickname: String,
        playerAvatar: String,
        maxRounds: Int = 45,
        rng: Random = Random.Default
    ): GameState {
        val count = playerCount.coerceIn(2, 4)
        val aiNames = listOf("钱夫人AI", "阿土伯AI", "华尔街AI")
        val aiAvatars = listOf("🚗", "🐱", "🚀")

        // Try up to 6 seeds to guarantee at least 2 alive players including Seat 0 at target round
        for (attempt in 0..5) {
            val simRng = Random(rng.nextLong() xor (attempt * 9973L))
            val tempSlots = (0 until count).map { idx ->
                PlayerSetupSlot(
                    id = idx,
                    name = if (idx == 0) playerNickname.ifBlank { "大富豪" } else aiNames[(idx - 1) % aiNames.size],
                    avatar = if (idx == 0) playerAvatar.ifBlank { "🎩" } else aiAvatars[(idx - 1) % aiAvatars.size],
                    colorSlot = idx,
                    isAi = true, // Simulated by AI during fast-forward, flipped back to Human on handoff!
                    aiDifficulty = aiDifficulty
                )
            }
            var sim = MonopolyEngine.createNewGame(
                config = MatchConfig(
                    mode = GameMode.VS_AI,
                    startingCash = 16000,
                    maxRounds = maxOf(maxRounds, stage.targetRounds + 15),
                    useDualDice = true
                ),
                playerSlots = tempSlots,
                rng = simRng
            )

            var steps = 0
            while (sim.phase != TurnPhase.GAME_OVER &&
                !(sim.roundNumber >= stage.targetRounds && sim.currentPlayerIndex == 0 && sim.phase == TurnPhase.PRE_ROLL) &&
                steps < 900
            ) {
                val cmd = MonopolyAi.chooseNextCommand(sim)
                val next = MonopolyEngine.execute(sim, cmd, simRng)
                if (next === sim) break
                sim = next
                steps++
            }

            val humanSeatAlive = !sim.players[0].isBankrupt
            val aliveCount = sim.players.count { !it.isBankrupt }
            if (sim.phase != TurnPhase.GAME_OVER && humanSeatAlive && aliveCount >= 2 && sim.currentPlayerIndex == 0) {
                var handedOffPlayers = sim.players.mapIndexed { idx, p ->
                    if (idx == 0) {
                        val starterCards = if (stage == DynamicEndgameStage.UNDERDOG_SURVIVAL) {
                            listOf(
                                TacticalCardType.REMOTE_DICE,
                                TacticalCardType.ROADBLOCK,
                                TacticalCardType.RENT_SHIELD,
                                TacticalCardType.WEALTH_GOD
                            )
                        } else {
                            p.cards.ifEmpty { listOf(TacticalCardType.REMOTE_DICE) }
                        }
                        val adjustedCash = if (stage == DynamicEndgameStage.UNDERDOG_SURVIVAL) {
                            p.cash.coerceIn(2200, 4800)
                        } else {
                            p.cash.coerceAtLeast(3000)
                        }
                        p.copy(isAi = false, cash = adjustedCash, cards = starterCards)
                    } else {
                        val boostedCash = if (stage == DynamicEndgameStage.UNDERDOG_SURVIVAL && !p.isBankrupt) {
                            p.cash + 3500
                        } else p.cash
                        p.copy(isAi = true, aiDifficulty = aiDifficulty, cash = boostedCash)
                    }
                }

                val ownedCount = sim.tiles.count { it.ownerId != null }
                return sim.copy(
                    players = handedOffPlayers,
                    phase = TurnPhase.PRE_ROLL,
                    latestPopup = EventPopupInfo(
                        title = "🎲 随机残局：${stage.label}",
                        description = "已推演至第 ${sim.roundNumber} 回合（全图已购 $ownedCount 处地产），现在由你接管牌局！",
                        category = "SYSTEM"
                    ),
                    logs = (sim.logs + "⚡ 残局工坊生成完毕：第 ${sim.roundNumber} 回合【${stage.label}】，由 ${handedOffPlayers[0].name} 接手继续游戏！").takeLast(45)
                )
            }
        }

        // Fallback to preset Tycoon Duel if all random seeds eliminated Seat 0 early
        return buildPresetScenarioGame("SCENARIO_TYCOON_DUEL", playerNickname, playerAvatar)
    }
}
