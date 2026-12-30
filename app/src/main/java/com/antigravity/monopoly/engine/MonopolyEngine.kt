package com.antigravity.monopoly.engine

import com.antigravity.monopoly.model.*
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Pure, deterministic Richman / Monopoly state transition engine.
 * Used identically for Solo vs AI, Local Pass & Play, and Host-Authoritative LAN Multiplayer.
 */
object MonopolyEngine {

    private const val MAX_LOGS = 45

    private data class RandomCardEvent(
        val title: String,
        val description: String,
        val cashDelta: Int = 0,
        val grantCard: TacticalCardType? = null,
        val moveToTile: Int? = null,
        val sendToJail: Boolean = false,
        val perPropertyTax: Int = 0
    )

    private val CHANCE_DECK = listOf(
        RandomCardEvent("科技创投分红", "天使轮投资大获成功，获分红 ¥1,800！", cashDelta = 1800),
        RandomCardEvent("获得遥控骰子", "偶遇商业奇才，获赠一张【🎯 遥控骰子】！", grantCard = TacticalCardType.REMOTE_DICE),
        RandomCardEvent("获得免租护盾", "签署VIP互惠协议，获赠一张【🛡️ 免租护盾】！", grantCard = TacticalCardType.RENT_SHIELD),
        RandomCardEvent("直达起点领薪", "搭乘商务专机直飞起点，立即领取全额薪资！", moveToTile = 0),
        RandomCardEvent("海外退税到账", "跨境贸易退税审批通过，入账 ¥1,200。", cashDelta = 1200),
        RandomCardEvent("市政路政施工", "获批临时交通管制权，获赠一张【🚧 路障卡】！", grantCard = TacticalCardType.ROADBLOCK),
        RandomCardEvent("慈善晚宴捐款", "出席环球商业慈善晚宴，慷慨解囊 ¥800（注入中央奖池）。", cashDelta = -800),
        RandomCardEvent("品牌代言大卖", "旗下商业街成网红打卡地，收益 ¥1,500！", cashDelta = 1500)
    )

    private val DESTINY_DECK = listOf(
        RandomCardEvent("楼市修缮稽查", "名下每处地产需缴纳市政维护费 ¥250（注入奖池）。", perPropertyTax = 250),
        RandomCardEvent("财神爷降临", "鸿运当头！获赠【💰 财神赐福】战术卡一张！", grantCard = TacticalCardType.WEALTH_GOD),
        RandomCardEvent("税务合规调查", "账目抽检异常，立即移送【进修院】闭门学习！", sendToJail = true),
        RandomCardEvent("彩票头奖得主", "随手买的公益彩券中奖，喜提 ¥2,000！", cashDelta = 2000),
        RandomCardEvent("豪车违章罚单", "超跑违停被贴条，缴纳罚款 ¥700（注入中央奖池）。", cashDelta = -700),
        RandomCardEvent("金牌律师函", "聘请顶级法务顾问，获赠【📜 出狱许可】一张！", grantCard = TacticalCardType.JAIL_FREE),
        RandomCardEvent("金融风暴冲击", "短期流动性收紧，亏损 ¥1,100（注入中央奖池）。", cashDelta = -1100),
        RandomCardEvent("城市发展补贴", "响应绿色低碳商业改造，获政府补贴 ¥1,300！", cashDelta = 1300)
    )

    fun createNewGame(
        config: MatchConfig,
        playerSlots: List<PlayerSetupSlot>,
        rng: Random = Random.Default
    ): GameState {
        require(playerSlots.size in 2..4) { "大富翁对局人数需为 2~4 人" }
        val starterCards = listOf(
            TacticalCardType.REMOTE_DICE,
            TacticalCardType.ROADBLOCK,
            TacticalCardType.RENT_SHIELD,
            TacticalCardType.WEALTH_GOD
        )
        val players = playerSlots.mapIndexed { idx, slot ->
            val initialCard = starterCards[rng.nextInt(starterCards.size)]
            PlayerState(
                id = idx,
                name = slot.name.ifBlank { "玩家${idx + 1}" },
                avatar = slot.avatar.ifBlank { MonopolyBoardConfig.AVATAR_OPTIONS[idx % MonopolyBoardConfig.AVATAR_OPTIONS.size] },
                colorSlot = slot.colorSlot,
                isAi = slot.isAi,
                aiDifficulty = slot.aiDifficulty,
                networkClientId = slot.networkClientId,
                cash = config.startingCash,
                position = 0,
                cards = listOf(initialCard)
            )
        }
        val tiles = (0 until MonopolyBoardConfig.BOARD_SIZE).map { TileRuntimeState(tileIndex = it) }
        val firstPlayer = players.first()
        return GameState(
            matchId = UUID.randomUUID().toString(),
            config = config,
            roundNumber = 1,
            currentPlayerIndex = 0,
            phase = TurnPhase.PRE_ROLL,
            tiles = tiles,
            players = players,
            jackpotPool = 1000,
            logs = listOf(
                "🎉 环球大富翁开局！起始资金 ¥${config.startingCash}，每人获赠 1 张初始战术卡。",
                "👉 第 1 回合：轮到 ${firstPlayer.avatar} ${firstPlayer.name} 行动。"
            ),
            latestPopup = EventPopupInfo(
                title = "环球大富翁开局",
                description = "轮到 ${firstPlayer.name} 先手掷骰，祝各位富甲天下！",
                category = "SYSTEM"
            ),
            stateSeq = 1L,
            startedAtEpochMs = System.currentTimeMillis()
        )
    }

    /**
     * Computes a player's total net worth = cash + sum of (purchasePrice + buildingLevel * upgradeCost) for non-mortgaged tiles
     * + 50% value for mortgaged tiles.
     */
    fun calculateNetWorth(state: GameState, playerId: Int): Int {
        val player = state.players.firstOrNull { it.id == playerId } ?: return 0
        if (player.isBankrupt) return 0
        var assets = player.cash
        for (tile in state.tiles) {
            if (tile.ownerId == playerId) {
                val spec = MonopolyBoardConfig.specAt(tile.tileIndex)
                val invested = spec.purchasePrice + tile.buildingLevel * spec.upgradeCost
                assets += if (tile.isMortgaged) invested / 2 else invested
            }
        }
        return assets
    }

    /**
     * Checks whether [ownerId] owns all tiles in [district] and none of them are mortgaged.
     */
    fun hasActiveMonopoly(state: GameState, ownerId: Int, district: DistrictGroup): Boolean {
        if (district == DistrictGroup.NONE || district == DistrictGroup.STATION_GROUP || district == DistrictGroup.UTILITY_GROUP) {
            return false
        }
        val groupSpecs = MonopolyBoardConfig.tilesInDistrict(district)
        if (groupSpecs.isEmpty()) return false
        return groupSpecs.all { spec ->
            val rt = state.tiles[spec.index]
            rt.ownerId == ownerId && !rt.isMortgaged
        }
    }

    /**
     * Computes the exact rent payable when landing on [tileIndex] with dice total [diceTotal].
     */
    fun calculateRent(state: GameState, tileIndex: Int, diceTotal: Int): Int {
        val rt = state.tiles[tileIndex]
        val ownerId = rt.ownerId ?: return 0
        if (rt.isMortgaged) return 0
        val owner = state.players.firstOrNull { it.id == ownerId } ?: return 0
        if (owner.isBankrupt) return 0

        val spec = MonopolyBoardConfig.specAt(tileIndex)
        return when (spec.type) {
            TileType.PROPERTY -> {
                val lvl = rt.buildingLevel.coerceIn(0, spec.rentByLevel.lastIndex)
                val baseRent = spec.rentByLevel[lvl]
                if (hasActiveMonopoly(state, ownerId, spec.district)) {
                    (baseRent * 1.5).roundToInt()
                } else {
                    baseRent
                }
            }
            TileType.STATION -> {
                val ownedStations = state.tiles.count { t ->
                    t.ownerId == ownerId && !t.isMortgaged &&
                        MonopolyBoardConfig.specAt(t.tileIndex).type == TileType.STATION
                }.coerceIn(1, spec.rentByLevel.size)
                spec.rentByLevel[ownedStations - 1]
            }
            TileType.UTILITY -> {
                val ownedUtilities = state.tiles.count { t ->
                    t.ownerId == ownerId && !t.isMortgaged &&
                        MonopolyBoardConfig.specAt(t.tileIndex).type == TileType.UTILITY
                }
                val multiplier = if (ownedUtilities >= 2) 240 else 100
                (diceTotal.coerceAtLeast(1)) * multiplier
            }
            else -> 0
        }
    }

    fun mortgageValue(spec: BoardTileSpec, buildingLevel: Int): Int {
        return (spec.purchasePrice + buildingLevel * spec.upgradeCost) / 2
    }

    fun redeemCost(spec: BoardTileSpec): Int {
        return ((spec.purchasePrice * 0.55).roundToInt())
    }

    /**
     * Executes a single [GameCommand] and returns the updated immutable [GameState].
     * Invalid or out-of-turn commands safely return the unchanged state.
     */
    fun execute(
        state: GameState,
        cmd: GameCommand,
        rng: Random = Random.Default
    ): GameState {
        if (state.phase == TurnPhase.GAME_OVER) return state
        val actor = state.players.firstOrNull { it.id == cmd.playerId } ?: return state
        if (actor.isBankrupt) return state

        // Surrender is allowed on actor's own turn at any non-gameover phase
        if (cmd.type == GameCommand.CMD_SURRENDER && state.currentPlayer.id == cmd.playerId) {
            return handleBankruptcy(
                state = state,
                bankruptPlayerId = cmd.playerId,
                creditorPlayerId = null,
                reason = "主动宣布破产退赛"
            )
        }

        // All other commands require it to be actor's turn
        if (state.currentPlayer.id != cmd.playerId) return state

        val nextState = when (cmd.type) {
            GameCommand.CMD_ROLL_DICE -> handleRollDice(state, forcedSingleSteps = null, rng = rng)
            GameCommand.CMD_USE_REMOTE_DICE -> handleUseRemoteDice(state, cmd.steps ?: 1, rng)
            GameCommand.CMD_PLACE_ROADBLOCK -> handlePlaceRoadblock(state, cmd.targetTileIndex ?: -1)
            GameCommand.CMD_USE_WEALTH_GOD -> handleUseWealthGod(state)
            GameCommand.CMD_PAY_JAIL_BAIL -> handlePayJailBail(state)
            GameCommand.CMD_USE_JAIL_FREE -> handleUseJailFree(state)
            GameCommand.CMD_BUY_PROPERTY -> handleBuyProperty(state)
            GameCommand.CMD_SKIP_BUY -> handleSkipBuy(state)
            GameCommand.CMD_UPGRADE_PROPERTY -> handleUpgradeProperty(state, cmd.targetTileIndex ?: actor.position)
            GameCommand.CMD_SELL_BUILDING -> handleSellBuilding(state, cmd.targetTileIndex ?: -1)
            GameCommand.CMD_MORTGAGE_PROPERTY -> handleMortgageProperty(state, cmd.targetTileIndex ?: -1)
            GameCommand.CMD_REDEEM_PROPERTY -> handleRedeemProperty(state, cmd.targetTileIndex ?: -1)
            GameCommand.CMD_DECIDE_RENT_SHIELD -> handleRentShieldDecision(state, useShield = cmd.flag == true)
            GameCommand.CMD_AUTO_SETTLE_DEBT -> handleAutoSettleDebt(state)
            GameCommand.CMD_END_TURN -> handleEndTurn(state)
            else -> state
        }

        return if (nextState === state) state else checkVictoryConditions(nextState.copy(stateSeq = state.stateSeq + 1))
    }

    private fun handleUseWealthGod(state: GameState): GameState {
        if (state.phase != TurnPhase.PRE_ROLL) return state
        val p = state.currentPlayer
        if (!p.cards.contains(TacticalCardType.WEALTH_GOD)) return state
        val updatedCards = removeFirstCard(p.cards, TacticalCardType.WEALTH_GOD)
        val bonus = 1500
        return state.updatePlayer(p.id) {
            it.copy(cash = it.cash + bonus, cards = updatedCards)
        }.appendLog("💰 ${p.name} 使用【财神赐福】，立即获得创业金 ¥$bonus！")
            .copy(
                latestPopup = EventPopupInfo(
                    title = "💰 财神赐福",
                    description = "${p.name} 召唤财神，现金 +¥$bonus！",
                    category = "CARD",
                    amountDelta = bonus
                )
            )
    }

    private fun handlePlaceRoadblock(state: GameState, tileIndex: Int): GameState {
        if (state.phase != TurnPhase.PRE_ROLL && state.phase != TurnPhase.TURN_END && state.phase != TurnPhase.AWAITING_UPGRADE_OR_END) {
            return state
        }
        if (tileIndex !in 0 until MonopolyBoardConfig.BOARD_SIZE) return state
        if (tileIndex == MonopolyBoardConfig.JAIL_TILE_INDEX || tileIndex == MonopolyBoardConfig.GO_TO_JAIL_TILE_INDEX) {
            return state
        }
        val p = state.currentPlayer
        if (!p.cards.contains(TacticalCardType.ROADBLOCK)) return state
        val targetTile = state.tiles[tileIndex]
        if (targetTile.hasRoadblock) return state

        val updatedCards = removeFirstCard(p.cards, TacticalCardType.ROADBLOCK)
        val spec = MonopolyBoardConfig.specAt(tileIndex)
        return state.updatePlayer(p.id) { it.copy(cards = updatedCards) }
            .updateTile(tileIndex) { it.copy(hasRoadblock = true) }
            .appendLog("🚧 ${p.name} 在【${spec.name}】设置了拦截路障！")
            .copy(
                latestPopup = EventPopupInfo(
                    title = "🚧 路障部署成功",
                    description = "${p.name} 在【${spec.name}】架设了路障，下一位途经者将被强制留步！",
                    category = "CARD"
                )
            )
    }

    private fun handlePayJailBail(state: GameState): GameState {
        if (state.phase != TurnPhase.PRE_ROLL) return state
        val p = state.currentPlayer
        if (p.jailTurnsRemaining <= 0 || p.cash < MonopolyBoardConfig.JAIL_BAIL_COST) return state
        return state.updatePlayer(p.id) {
            it.copy(cash = it.cash - MonopolyBoardConfig.JAIL_BAIL_COST, jailTurnsRemaining = 0)
        }.copy(
            jackpotPool = state.jackpotPool + MonopolyBoardConfig.JAIL_BAIL_COST,
            latestPopup = EventPopupInfo(
                title = "保释出院",
                description = "${p.name} 缴纳 ¥${MonopolyBoardConfig.JAIL_BAIL_COST} 保释金恢复自由，现在可以掷骰前进！",
                category = "SYSTEM",
                amountDelta = -MonopolyBoardConfig.JAIL_BAIL_COST
            )
        ).appendLog("🔓 ${p.name} 支付 ¥${MonopolyBoardConfig.JAIL_BAIL_COST} 保释金离开进修院（注入中央奖池）。")
    }

    private fun handleUseJailFree(state: GameState): GameState {
        if (state.phase != TurnPhase.PRE_ROLL) return state
        val p = state.currentPlayer
        if (p.jailTurnsRemaining <= 0 || !p.cards.contains(TacticalCardType.JAIL_FREE)) return state
        val updatedCards = removeFirstCard(p.cards, TacticalCardType.JAIL_FREE)
        return state.updatePlayer(p.id) {
            it.copy(jailTurnsRemaining = 0, cards = updatedCards)
        }.copy(
            latestPopup = EventPopupInfo(
                title = "📜 出狱许可证生效",
                description = "${p.name} 出示免责许可立即恢复自由，可正常掷骰！",
                category = "CARD"
            )
        ).appendLog("📜 ${p.name} 使用【出狱许可】免费离开进修院！")
    }

    private fun handleUseRemoteDice(state: GameState, steps: Int, rng: Random): GameState {
        if (state.phase != TurnPhase.PRE_ROLL) return state
        val p = state.currentPlayer
        if (p.jailTurnsRemaining > 0) return state
        if (!p.cards.contains(TacticalCardType.REMOTE_DICE)) return state
        val clamped = steps.coerceIn(1, 6)
        val updatedCards = removeFirstCard(p.cards, TacticalCardType.REMOTE_DICE)
        val s1 = state.updatePlayer(p.id) { it.copy(cards = updatedCards) }
            .appendLog("🎯 ${p.name} 使用【遥控骰子】锁定前进 $clamped 步！")
        return handleRollDice(s1, forcedSingleSteps = clamped, rng = rng)
    }

    private fun handleRollDice(
        state: GameState,
        forcedSingleSteps: Int?,
        rng: Random
    ): GameState {
        if (state.phase != TurnPhase.PRE_ROLL) return state
        val p = state.currentPlayer

        val useSingle = forcedSingleSteps != null || !state.config.useDualDice
        val d1 = forcedSingleSteps ?: rng.nextInt(1, 7)
        val d2 = if (useSingle) 0 else rng.nextInt(1, 7)
        val totalSteps = if (useSingle) d1 else (d1 + d2)
        val isDoubles = !useSingle && d1 == d2

        var working = state.copy(
            lastDice1 = d1,
            lastDice2 = if (useSingle) d1 else d2,
            usedSingleDie = useSingle,
            lastStepPath = emptyList()
        )

        // Check Jail status
        if (p.jailTurnsRemaining > 0) {
            if (isDoubles) {
                working = working.updatePlayer(p.id) { it.copy(jailTurnsRemaining = 0) }
                    .appendLog("🎲 ${p.name} 掷出豹子 ($d1+$d2) 奇迹脱困，继续前进 $totalSteps 步！")
            } else {
                val left = p.jailTurnsRemaining - 1
                val msg = if (left == 0) {
                    "🎲 ${p.name} 掷出 ${if (useSingle) "$d1" else "$d1+$d2"} 未出豹子，本回合期满，下回合恢复自由。"
                } else {
                    "🎲 ${p.name} 掷出 ${if (useSingle) "$d1" else "$d1+$d2"} 未出豹子，仍需进修 $left 回合。"
                }
                return working.updatePlayer(p.id) { it.copy(jailTurnsRemaining = left) }
                    .appendLog(msg)
                    .copy(
                        phase = TurnPhase.TURN_END,
                        latestPopup = EventPopupInfo(
                            title = "进修闭门中",
                            description = msg,
                            category = "SYSTEM"
                        )
                    )
            }
        }

        // Step-by-step movement checking START salary & ROADBLOCK interception
        var pos = p.position
        val path = mutableListOf<Int>()
        var passedStart = false
        var interceptedByRoadblock = false

        for (step in 1..totalSteps) {
            pos = (pos + 1) % MonopolyBoardConfig.BOARD_SIZE
            path.add(pos)
            if (pos == 0) {
                passedStart = true
            }
            if (working.tiles[pos].hasRoadblock) {
                working = working.updateTile(pos) { it.copy(hasRoadblock = false) }
                interceptedByRoadblock = true
                break
            }
        }

        val diceLabel = if (forcedSingleSteps != null) {
            "遥控 $d1 点"
        } else if (useSingle) {
            "$d1 点"
        } else {
            "$d1 + $d2 = $totalSteps 点"
        }

        working = working.updatePlayer(p.id) { it.copy(position = pos) }
            .copy(lastStepPath = path)

        val destSpec = MonopolyBoardConfig.specAt(pos)
        if (interceptedByRoadblock) {
            working = working.appendLog("🎲 ${p.name} 掷出 $diceLabel，但在【${destSpec.name}】被 🚧 路障强制拦截！")
        } else {
            working = working.appendLog("🎲 ${p.name} 掷出 $diceLabel，来到【${destSpec.name}】。")
        }

        if (passedStart) {
            val extraBonus = if (pos == 0) 500 else 0
            val totalSalary = working.config.salaryAmount + extraBonus
            working = working.updatePlayer(p.id) { it.copy(cash = it.cash + totalSalary) }
                .appendLog(
                    if (extraBonus > 0) "🏦 ${p.name} 精准停靠起点，领取薪资+幸运礼金共 ¥$totalSalary！"
                    else "🏦 ${p.name} 途经起点，领取周期薪资 ¥$totalSalary！"
                )
        }

        return resolveTileLanding(working, p.id, pos, totalSteps, rng)
    }

    private fun resolveTileLanding(
        state: GameState,
        playerId: Int,
        tileIndex: Int,
        diceTotal: Int,
        rng: Random
    ): GameState {
        val spec = MonopolyBoardConfig.specAt(tileIndex)
        val rt = state.tiles[tileIndex]
        val player = state.players.first { it.id == playerId }

        return when (spec.type) {
            TileType.START -> {
                state.copy(
                    phase = TurnPhase.TURN_END,
                    latestPopup = EventPopupInfo(
                        title = "🏦 抵达起点",
                        description = "${player.name} 回到商业起点，资金充沛整装待发！",
                        category = "SYSTEM",
                        amountDelta = state.config.salaryAmount
                    )
                )
            }

            TileType.JAIL -> {
                state.copy(
                    phase = TurnPhase.TURN_END,
                    latestPopup = EventPopupInfo(
                        title = "☕ 路过进修院",
                        description = "${player.name} 只是免费参观休假，无需禁闭。",
                        category = "SYSTEM"
                    )
                )
            }

            TileType.JACKPOT -> {
                val prize = state.jackpotPool.coerceAtLeast(800)
                state.updatePlayer(playerId) { it.copy(cash = it.cash + prize) }
                    .copy(
                        jackpotPool = 800,
                        phase = TurnPhase.TURN_END,
                        latestPopup = EventPopupInfo(
                            title = "🎊 独揽中央奖池！",
                            description = "${player.name} 鸿运当头，赢走中央奖池全部彩金 ¥$prize！",
                            category = "JACKPOT",
                            amountDelta = prize
                        )
                    )
                    .appendLog("🎊 ${player.name} 踩中【中央奖池】，狂揽彩金 ¥$prize！")
            }

            TileType.GO_TO_JAIL -> {
                sendPlayerToJail(state, playerId, "触发税务稽查局，移送进修院禁闭 2 回合！")
            }

            TileType.TAX -> {
                val taxAmount = 1000
                applyMandatoryPayment(
                    state = state.copy(jackpotPool = state.jackpotPool + taxAmount),
                    payerId = playerId,
                    creditorId = null,
                    amount = taxAmount,
                    title = "🏛️ 缴纳资产税",
                    reason = "缴纳资产调节税 ¥$taxAmount（已注入中央奖池）"
                )
            }

            TileType.ITEM_SHOP -> {
                val allCards = TacticalCardType.entries
                val gifted = allCards[rng.nextInt(allCards.size)]
                grantCardToPlayer(
                    state = state,
                    playerId = playerId,
                    card = gifted,
                    sourceTitle = "🎁 道具补给站"
                ).copy(phase = TurnPhase.TURN_END)
            }

            TileType.CHANCE -> {
                val ev = CHANCE_DECK[rng.nextInt(CHANCE_DECK.size)]
                applyRandomCardEvent(state, playerId, "✨ 机会卡：${ev.title}", "CHANCE", ev, rng)
            }

            TileType.DESTINY -> {
                val ev = DESTINY_DECK[rng.nextInt(DESTINY_DECK.size)]
                applyRandomCardEvent(state, playerId, "🔮 命运卡：${ev.title}", "DESTINY", ev, rng)
            }

            TileType.PROPERTY, TileType.STATION, TileType.UTILITY -> {
                when {
                    rt.ownerId == null -> {
                        if (player.cash >= spec.purchasePrice) {
                            state.copy(
                                phase = TurnPhase.AWAITING_BUY_OR_SKIP,
                                latestPopup = EventPopupInfo(
                                    title = "🏙️ 发现无主地产：${spec.name}",
                                    description = "${spec.district.label} · 购入价 ¥${spec.purchasePrice}，是否买下？",
                                    category = "SYSTEM"
                                )
                            )
                        } else {
                            state.appendLog("💸 ${player.name} 现金不足 ¥${spec.purchasePrice}，无力购入【${spec.name}】。")
                                .copy(
                                    phase = TurnPhase.TURN_END,
                                    latestPopup = EventPopupInfo(
                                        title = "资金不足",
                                        description = "【${spec.name}】售价 ¥${spec.purchasePrice}，当前现金不足以购入。",
                                        category = "SYSTEM"
                                    )
                                )
                        }
                    }

                    rt.ownerId == playerId -> {
                        if (spec.type == TileType.PROPERTY && !rt.isMortgaged &&
                            rt.buildingLevel < MonopolyBoardConfig.MAX_BUILDING_LEVEL &&
                            player.cash >= spec.upgradeCost
                        ) {
                            val nextLv = rt.buildingLevel + 1
                            state.copy(
                                phase = TurnPhase.AWAITING_UPGRADE_OR_END,
                                latestPopup = EventPopupInfo(
                                    title = "🏗️ 视察自家产业：${spec.name}",
                                    description = "可花费 ¥${spec.upgradeCost} 加盖至 ${nextLv}星建筑（租金将升至 ¥${spec.rentByLevel[nextLv]}）！",
                                    category = "SYSTEM"
                                )
                            )
                        } else {
                            state.copy(
                                phase = TurnPhase.TURN_END,
                                latestPopup = EventPopupInfo(
                                    title = "🏠 回到自家地盘：${spec.name}",
                                    description = if (rt.isMortgaged) "该地产处于抵押状态，可在资产管理中赎回。" else "坐拥繁华地段，安心休整。",
                                    category = "SYSTEM"
                                )
                            )
                        }
                    }

                    else -> {
                        val owner = state.players.first { it.id == rt.ownerId }
                        if (rt.isMortgaged || owner.isBankrupt) {
                            state.appendLog("😮‍💨 【${spec.name}】已被抵押，${player.name} 免交过路费。")
                                .copy(
                                    phase = TurnPhase.TURN_END,
                                    latestPopup = EventPopupInfo(
                                        title = "免交过路费",
                                        description = "【${spec.name}】当前处于抵押期内，免收租金！",
                                        category = "RENT"
                                    )
                                )
                        } else {
                            val rent = calculateRent(state, tileIndex, diceTotal)
                            if (player.cards.contains(TacticalCardType.RENT_SHIELD)) {
                                state.copy(
                                    phase = TurnPhase.AWAITING_RENT_SHIELD_DECISION,
                                    pendingRentTileIndex = tileIndex,
                                    pendingRentAmount = rent,
                                    latestPopup = EventPopupInfo(
                                        title = "🛡️ 需付过路费 ¥$rent",
                                        description = "踩中 ${owner.name} 的【${spec.name}】！是否消耗一张【免租护盾】免除 ¥$rent 租金？",
                                        category = "RENT",
                                        amountDelta = -rent
                                    )
                                )
                            } else {
                                settleRentPayment(state, playerId, owner.id, spec.name, rent)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyRandomCardEvent(
        state: GameState,
        playerId: Int,
        popupTitle: String,
        category: String,
        ev: RandomCardEvent,
        rng: Random
    ): GameState {
        val player = state.players.first { it.id == playerId }
        val logged = state.appendLog("🃏 ${player.name} 抽到 $popupTitle —— ${ev.description}")

        if (ev.sendToJail) {
            return sendPlayerToJail(logged, playerId, ev.description)
        }

        if (ev.moveToTile != null) {
            val passedGo = ev.moveToTile == 0 && player.position != 0
            val bonus = if (passedGo) logged.config.salaryAmount else 0
            val moved = logged.updatePlayer(playerId) {
                it.copy(position = ev.moveToTile, cash = it.cash + bonus)
            }.copy(
                phase = TurnPhase.TURN_END,
                latestPopup = EventPopupInfo(
                    title = popupTitle,
                    description = ev.description + if (bonus > 0) "（领薪 ¥$bonus）" else "",
                    category = category,
                    amountDelta = bonus
                )
            )
            return if (ev.moveToTile == 0) moved else resolveTileLanding(moved, playerId, ev.moveToTile, state.lastDiceTotal, rng)
        }

        if (ev.grantCard != null) {
            return grantCardToPlayer(logged, playerId, ev.grantCard, popupTitle)
                .copy(phase = TurnPhase.TURN_END)
        }

        if (ev.perPropertyTax > 0) {
            val propCount = logged.tiles.count { it.ownerId == playerId }
            val fee = propCount * ev.perPropertyTax
            return if (fee == 0) {
                logged.copy(
                    phase = TurnPhase.TURN_END,
                    latestPopup = EventPopupInfo(
                        title = popupTitle,
                        description = "名下暂无地产，无需缴纳修缮费！",
                        category = category
                    )
                )
            } else {
                applyMandatoryPayment(
                    state = logged.copy(jackpotPool = logged.jackpotPool + fee),
                    payerId = playerId,
                    creditorId = null,
                    amount = fee,
                    title = popupTitle,
                    reason = "名下 $propCount 处地产共需缴纳维护费 ¥$fee"
                )
            }
        }

        return if (ev.cashDelta >= 0) {
            logged.updatePlayer(playerId) { it.copy(cash = it.cash + ev.cashDelta) }
                .copy(
                    phase = TurnPhase.TURN_END,
                    latestPopup = EventPopupInfo(
                        title = popupTitle,
                        description = ev.description,
                        category = category,
                        amountDelta = ev.cashDelta
                    )
                )
        } else {
            val loss = -ev.cashDelta
            applyMandatoryPayment(
                state = logged.copy(jackpotPool = logged.jackpotPool + loss),
                payerId = playerId,
                creditorId = null,
                amount = loss,
                title = popupTitle,
                reason = ev.description
            )
        }
    }

    private fun grantCardToPlayer(
        state: GameState,
        playerId: Int,
        card: TacticalCardType,
        sourceTitle: String
    ): GameState {
        val p = state.players.first { it.id == playerId }
        return if (p.cards.size < MonopolyBoardConfig.MAX_CARDS_PER_PLAYER) {
            state.updatePlayer(playerId) { it.copy(cards = it.cards + card) }
                .appendLog("🎁 ${p.name} 获得战术卡【${card.emoji} ${card.title}】！")
                .copy(
                    latestPopup = EventPopupInfo(
                        title = sourceTitle,
                        description = "${p.name} 获得【${card.emoji} ${card.title}】：${card.shortDesc}",
                        category = "CARD"
                    )
                )
        } else {
            // Convert overflow card to cash补贴 ¥600
            state.updatePlayer(playerId) { it.copy(cash = it.cash + 600) }
                .appendLog("🎁 ${p.name} 战术卡已满（4张），【${card.title}】自动折算为 ¥600 现金！")
                .copy(
                    latestPopup = EventPopupInfo(
                        title = sourceTitle,
                        description = "手牌已达上限 4 张，新卡【${card.title}】折算为 ¥600 补贴！",
                        category = "CARD",
                        amountDelta = 600
                    )
                )
        }
    }

    private fun sendPlayerToJail(state: GameState, playerId: Int, reason: String): GameState {
        val p = state.players.first { it.id == playerId }
        return state.updatePlayer(playerId) {
            it.copy(
                position = MonopolyBoardConfig.JAIL_TILE_INDEX,
                jailTurnsRemaining = 2
            )
        }.appendLog("🚓 ${p.name} $reason")
            .copy(
                phase = TurnPhase.TURN_END,
                latestPopup = EventPopupInfo(
                    title = "🚓 移送进修院",
                    description = "${p.name}：$reason",
                    category = "SYSTEM"
                )
            )
    }

    private fun handleRentShieldDecision(state: GameState, useShield: Boolean): GameState {
        if (state.phase != TurnPhase.AWAITING_RENT_SHIELD_DECISION) return state
        val payer = state.currentPlayer
        val tileIndex = state.pendingRentTileIndex ?: return state
        val rent = state.pendingRentAmount
        val spec = MonopolyBoardConfig.specAt(tileIndex)
        val ownerId = state.tiles[tileIndex].ownerId ?: return state
        val owner = state.players.first { it.id == ownerId }

        val cleared = state.copy(pendingRentTileIndex = null, pendingRentAmount = 0)
        return if (useShield && payer.cards.contains(TacticalCardType.RENT_SHIELD)) {
            val updatedCards = removeFirstCard(payer.cards, TacticalCardType.RENT_SHIELD)
            cleared.updatePlayer(payer.id) { it.copy(cards = updatedCards) }
                .appendLog("🛡️ ${payer.name} 激活【免租护盾】，完美抵消了 ${owner.name}【${spec.name}】的 ¥$rent 过路费！")
                .copy(
                    phase = TurnPhase.TURN_END,
                    latestPopup = EventPopupInfo(
                        title = "🛡️ 免租护盾生效！",
                        description = "${payer.name} 免除了【${spec.name}】高达 ¥$rent 的过路费！",
                        category = "CARD"
                    )
                )
        } else {
            settleRentPayment(cleared, payer.id, ownerId, spec.name, rent)
        }
    }

    private fun settleRentPayment(
        state: GameState,
        payerId: Int,
        ownerId: Int,
        tileName: String,
        rent: Int
    ): GameState {
        val owner = state.players.first { it.id == ownerId }
        return applyMandatoryPayment(
            state = state,
            payerId = payerId,
            creditorId = ownerId,
            amount = rent,
            title = "💸 支付过路费 ¥$rent",
            reason = "踩中 ${owner.name} 的【$tileName】，需付租金 ¥$rent"
        )
    }

    private fun applyMandatoryPayment(
        state: GameState,
        payerId: Int,
        creditorId: Int?,
        amount: Int,
        title: String,
        reason: String
    ): GameState {
        val payer = state.players.first { it.id == payerId }
        if (payer.cash >= amount) {
            var s = state.updatePlayer(payerId) {
                it.copy(
                    cash = it.cash - amount,
                    totalRentPaid = if (creditorId != null) it.totalRentPaid + amount else it.totalRentPaid
                )
            }
            if (creditorId != null) {
                val creditor = s.players.first { it.id == creditorId }
                s = s.updatePlayer(creditorId) {
                    it.copy(cash = it.cash + amount, totalRentCollected = it.totalRentCollected + amount)
                }.appendLog("💸 ${payer.name} 向 ${creditor.name} 支付租金 ¥$amount（$reason）。")
            } else {
                s = s.appendLog("🏛️ ${payer.name} $reason。")
            }
            return s.copy(
                phase = TurnPhase.TURN_END,
                pendingDebt = null,
                latestPopup = EventPopupInfo(
                    title = title,
                    description = "${payer.name}：$reason",
                    category = if (creditorId != null) "RENT" else "SYSTEM",
                    amountDelta = -amount
                )
            )
        } else {
            // Check if player has enough liquidatable value, otherwise still enter DEBT_SETTLEMENT so they/AI can liquidate or bankrupt cleanly
            return state.copy(
                phase = TurnPhase.DEBT_SETTLEMENT,
                pendingDebt = PendingDebt(
                    amount = amount,
                    creditorPlayerId = creditorId,
                    reason = reason
                ),
                latestPopup = EventPopupInfo(
                    title = "⚠️ 现金告急：欠款 ¥$amount",
                    description = "${payer.name} 现金仅剩 ¥${payer.cash}（需付 ¥$amount），请降级建筑、抵押地产或点击一键筹款清算！",
                    category = "RENT",
                    amountDelta = -amount
                )
            ).appendLog("⚠️ ${payer.name} 现金不足以支付 ¥$amount（当前 ¥${payer.cash}），进入资产筹款清算！")
        }
    }

    private fun handleBuyProperty(state: GameState): GameState {
        if (state.phase != TurnPhase.AWAITING_BUY_OR_SKIP) return state
        val p = state.currentPlayer
        val spec = MonopolyBoardConfig.specAt(p.position)
        val rt = state.tiles[p.position]
        if (!spec.isPurchasable || rt.ownerId != null || p.cash < spec.purchasePrice) return state

        var updated = state.updatePlayer(p.id) { it.copy(cash = it.cash - spec.purchasePrice) }
            .updateTile(p.position) { it.copy(ownerId = p.id, buildingLevel = 0, isMortgaged = false) }
            .appendLog("🏙️ ${p.name} 豪掷 ¥${spec.purchasePrice} 买下【${spec.name}】！")

        val formedMonopoly = hasActiveMonopoly(updated, p.id, spec.district)
        if (formedMonopoly) {
            updated = updated.appendLog("👑 垄断达成！${p.name} 集齐【${spec.district.label}】全部地皮，全街区租金 +50%！")
        }

        return updated.copy(
            phase = TurnPhase.TURN_END,
            latestPopup = EventPopupInfo(
                title = if (formedMonopoly) "👑 街区垄断达成！" else "🏙️ 购地成功：${spec.name}",
                description = if (formedMonopoly) {
                    "${p.name} 买下【${spec.name}】并垄断【${spec.district.label}】，该街区所有地产租金飙升 50%！"
                } else {
                    "${p.name} 成功购入【${spec.name}】（花费 ¥${spec.purchasePrice}）。"
                },
                category = "SYSTEM",
                amountDelta = -spec.purchasePrice
            )
        )
    }

    private fun handleSkipBuy(state: GameState): GameState {
        if (state.phase != TurnPhase.AWAITING_BUY_OR_SKIP) return state
        val p = state.currentPlayer
        val spec = MonopolyBoardConfig.specAt(p.position)
        return state.appendLog("⏭️ ${p.name} 放弃购买【${spec.name}】。")
            .copy(phase = TurnPhase.TURN_END)
    }

    private fun handleUpgradeProperty(state: GameState, targetTileIndex: Int): GameState {
        if (targetTileIndex !in 0 until MonopolyBoardConfig.BOARD_SIZE) return state
        val p = state.currentPlayer
        val spec = MonopolyBoardConfig.specAt(targetTileIndex)
        val rt = state.tiles[targetTileIndex]
        if (spec.type != TileType.PROPERTY || rt.ownerId != p.id || rt.isMortgaged) return state
        if (rt.buildingLevel >= MonopolyBoardConfig.MAX_BUILDING_LEVEL) return state
        if (p.cash < spec.upgradeCost) return state

        val isStandingUpgrade = state.phase == TurnPhase.AWAITING_UPGRADE_OR_END && p.position == targetTileIndex
        val isMonopolyRemoteUpgrade = (state.phase == TurnPhase.PRE_ROLL || state.phase == TurnPhase.TURN_END || state.phase == TurnPhase.AWAITING_UPGRADE_OR_END) &&
            !state.remoteUpgradeUsedThisTurn &&
            hasActiveMonopoly(state, p.id, spec.district)

        if (!isStandingUpgrade && !isMonopolyRemoteUpgrade) return state

        val newLevel = rt.buildingLevel + 1
        val levelNames = listOf("空地", "一星住宅", "二星公寓", "三星商业大厦", "四星摩天地标")
        return state.updatePlayer(p.id) { it.copy(cash = it.cash - spec.upgradeCost) }
            .updateTile(targetTileIndex) { it.copy(buildingLevel = newLevel) }
            .copy(
                phase = if (state.phase == TurnPhase.AWAITING_UPGRADE_OR_END) TurnPhase.TURN_END else state.phase,
                remoteUpgradeUsedThisTurn = if (isStandingUpgrade) state.remoteUpgradeUsedThisTurn else true,
                latestPopup = EventPopupInfo(
                    title = "🏗️ 产业升级：${spec.name}",
                    description = "${p.name} 将【${spec.name}】扩建至 ${levelNames[newLevel]}（过路费升至 ¥${spec.rentByLevel[newLevel]}）！",
                    category = "SYSTEM",
                    amountDelta = -spec.upgradeCost
                )
            )
            .appendLog("🏗️ ${p.name} 花费 ¥${spec.upgradeCost} 将【${spec.name}】升级为 ${levelNames[newLevel]}！")
    }

    private fun handleSellBuilding(state: GameState, tileIndex: Int): GameState {
        if (tileIndex !in 0 until MonopolyBoardConfig.BOARD_SIZE) return state
        if (state.phase == TurnPhase.GAME_OVER) return state
        val p = state.currentPlayer
        val rt = state.tiles[tileIndex]
        val spec = MonopolyBoardConfig.specAt(tileIndex)
        if (rt.ownerId != p.id || rt.buildingLevel <= 0) return state

        val refund = spec.upgradeCost / 2
        val updated = state.updatePlayer(p.id) { it.copy(cash = it.cash + refund) }
            .updateTile(tileIndex) { it.copy(buildingLevel = it.buildingLevel - 1) }
            .appendLog("🔨 ${p.name} 拆售【${spec.name}】一层建筑，回笼现金 ¥$refund。")
        return tryResolvePendingDebtIfCovered(updated)
    }

    private fun handleMortgageProperty(state: GameState, tileIndex: Int): GameState {
        if (tileIndex !in 0 until MonopolyBoardConfig.BOARD_SIZE) return state
        if (state.phase == TurnPhase.GAME_OVER) return state
        val p = state.currentPlayer
        val rt = state.tiles[tileIndex]
        val spec = MonopolyBoardConfig.specAt(tileIndex)
        if (rt.ownerId != p.id || rt.isMortgaged) return state

        val loan = mortgageValue(spec, rt.buildingLevel)
        val updated = state.updatePlayer(p.id) { it.copy(cash = it.cash + loan) }
            .updateTile(tileIndex) { it.copy(isMortgaged = true, buildingLevel = 0) }
            .appendLog("🏦 ${p.name} 抵押【${spec.name}】，获得应急资金 ¥$loan。")
        return tryResolvePendingDebtIfCovered(updated)
    }

    private fun handleRedeemProperty(state: GameState, tileIndex: Int): GameState {
        if (tileIndex !in 0 until MonopolyBoardConfig.BOARD_SIZE) return state
        if (state.phase != TurnPhase.PRE_ROLL && state.phase != TurnPhase.TURN_END && state.phase != TurnPhase.AWAITING_UPGRADE_OR_END) {
            return state
        }
        val p = state.currentPlayer
        val rt = state.tiles[tileIndex]
        val spec = MonopolyBoardConfig.specAt(tileIndex)
        if (rt.ownerId != p.id || !rt.isMortgaged) return state
        val cost = redeemCost(spec)
        if (p.cash < cost) return state

        return state.updatePlayer(p.id) { it.copy(cash = it.cash - cost) }
            .updateTile(tileIndex) { it.copy(isMortgaged = false) }
            .appendLog("🔓 ${p.name} 花费 ¥$cost 赎回【${spec.name}】产权！")
    }

    /**
     * Automatically sells buildings / mortgages least-critical properties until pendingDebt is covered,
     * or triggers bankruptcy if total liquidatable assets cannot cover the debt.
     */
    private fun handleAutoSettleDebt(state: GameState): GameState {
        if (state.phase != TurnPhase.DEBT_SETTLEMENT) return state
        val debt = state.pendingDebt ?: return state.copy(phase = TurnPhase.TURN_END)
        var working = state
        val pid = working.currentPlayer.id

        // If already covered, pay immediately
        working = tryResolvePendingDebtIfCovered(working)
        if (working.phase != TurnPhase.DEBT_SETTLEMENT) return working

        // 1. Mortgage non-monopoly unmortgaged properties with lowest purchase price first
        val candidateTiles = working.tiles.filter { it.ownerId == pid && !it.isMortgaged }
            .sortedWith(
                compareBy<TileRuntimeState> {
                    hasActiveMonopoly(working, pid, MonopolyBoardConfig.specAt(it.tileIndex).district)
                }.thenBy { it.buildingLevel }
                    .thenBy { MonopolyBoardConfig.specAt(it.tileIndex).purchasePrice }
            )

        for (tile in candidateTiles) {
            // First sell buildings one by one if needed
            var currentTile = working.tiles[tile.tileIndex]
            while (currentTile.buildingLevel > 0 && working.currentPlayer.cash < debt.amount) {
                working = handleSellBuilding(working, tile.tileIndex)
                if (working.phase != TurnPhase.DEBT_SETTLEMENT) return working
                currentTile = working.tiles[tile.tileIndex]
            }
            if (working.currentPlayer.cash < debt.amount && !working.tiles[tile.tileIndex].isMortgaged) {
                working = handleMortgageProperty(working, tile.tileIndex)
                if (working.phase != TurnPhase.DEBT_SETTLEMENT) return working
            }
        }

        // Still insufficient -> Bankruptcy!
        return handleBankruptcy(
            state = working,
            bankruptPlayerId = pid,
            creditorPlayerId = debt.creditorPlayerId,
            reason = debt.reason
        )
    }

    private fun tryResolvePendingDebtIfCovered(state: GameState): GameState {
        if (state.phase != TurnPhase.DEBT_SETTLEMENT) return state
        val debt = state.pendingDebt ?: return state.copy(phase = TurnPhase.TURN_END)
        val payer = state.currentPlayer
        if (payer.cash < debt.amount) return state

        return applyMandatoryPayment(
            state = state.copy(pendingDebt = null),
            payerId = payer.id,
            creditorId = debt.creditorPlayerId,
            amount = debt.amount,
            title = "✅ 债务清偿完毕",
            reason = "筹资成功并清偿 ¥${debt.amount}（${debt.reason}）"
        )
    }

    private fun handleBankruptcy(
        state: GameState,
        bankruptPlayerId: Int,
        creditorPlayerId: Int?,
        reason: String
    ): GameState {
        val loser = state.players.first { it.id == bankruptPlayerId }
        val remainingCash = loser.cash.coerceAtLeast(0)

        var updatedTiles = state.tiles.map { tile ->
            if (tile.ownerId == bankruptPlayerId) {
                if (creditorPlayerId != null) {
                    // Transfer deed to creditor (buildings reset to 0 if mortgaged, kept otherwise)
                    tile.copy(ownerId = creditorPlayerId)
                } else {
                    // Return to Bank as fresh unowned land
                    tile.copy(ownerId = null, buildingLevel = 0, isMortgaged = false)
                }
            } else {
                tile
            }
        }

        var working = state.copy(
            tiles = updatedTiles,
            pendingDebt = null,
            pendingRentTileIndex = null,
            pendingRentAmount = 0
        ).updatePlayer(bankruptPlayerId) {
            it.copy(cash = 0, isBankrupt = true, jailTurnsRemaining = 0, cards = emptyList())
        }

        if (creditorPlayerId != null) {
            val creditor = working.players.first { it.id == creditorIdOrThrow(creditorPlayerId) }
            working = working.updatePlayer(creditorPlayerId) {
                it.copy(
                    cash = it.cash + remainingCash,
                    totalRentCollected = it.totalRentCollected + remainingCash
                )
            }.appendLog("💥 ${loser.name} 资不抵债宣布破产！剩余现金 ¥$remainingCash 与名下全部地产归 ${creditor.name} 所有！")
        } else {
            working = working.copy(jackpotPool = working.jackpotPool + remainingCash)
                .appendLog("💥 ${loser.name} 破产退赛（$reason）！名下地产全部收归银行重新挂牌！")
        }

        working = working.copy(
            latestPopup = EventPopupInfo(
                title = "💥 ${loser.name} 破产出局",
                description = "${loser.name} 因「$reason」破产淘汰！",
                category = "SYSTEM"
            )
        )

        val checked = checkVictoryConditions(working)
        if (checked.phase == TurnPhase.GAME_OVER) return checked
        return advanceToNextActivePlayer(checked)
    }

    private fun creditorIdOrThrow(id: Int): Int = id

    private fun handleEndTurn(state: GameState): GameState {
        if (state.phase != TurnPhase.TURN_END && state.phase != TurnPhase.AWAITING_UPGRADE_OR_END) {
            return state
        }
        return advanceToNextActivePlayer(state)
    }

    private fun advanceToNextActivePlayer(state: GameState): GameState {
        val activePlayers = state.players.filter { !it.isBankrupt }
        if (activePlayers.size <= 1) {
            return checkVictoryConditions(state)
        }

        var nextIdx = state.currentPlayerIndex
        var wrappedRound = false
        for (i in 1..state.players.size) {
            val candidate = (state.currentPlayerIndex + i) % state.players.size
            if (candidate <= state.currentPlayerIndex) {
                wrappedRound = true
            }
            if (!state.players[candidate].isBankrupt) {
                nextIdx = candidate
                break
            }
        }

        val nextRound = if (wrappedRound) state.roundNumber + 1 else state.roundNumber

        // Check maxRounds completion
        if (state.config.maxRounds > 0 && nextRound > state.config.maxRounds) {
            val ranked = state.players.filter { !it.isBankrupt }
                .sortedByDescending { calculateNetWorth(state, it.id) }
            val champ = ranked.first()
            val champWorth = calculateNetWorth(state, champ.id)
            return state.copy(
                phase = TurnPhase.GAME_OVER,
                winnerPlayerId = champ.id,
                winReason = "达到 ${state.config.maxRounds} 回合上限，${champ.name} 以总净值 ¥$champWorth 荣登首富！",
                latestPopup = EventPopupInfo(
                    title = "🏆 首富诞生：${champ.name}",
                    description = "${state.config.maxRounds} 回合期满结算，${champ.name} 以总资产 ¥$champWorth 夺冠！",
                    category = "SYSTEM"
                )
            ).appendLog("🏆 ${state.config.maxRounds} 回合决胜！${champ.name} 以总净资产 ¥$champWorth 赢得冠军！")
        }

        val nextPlayer = state.players[nextIdx]
        return state.copy(
            roundNumber = nextRound,
            currentPlayerIndex = nextIdx,
            phase = TurnPhase.PRE_ROLL,
            remoteUpgradeUsedThisTurn = false,
            pendingRentTileIndex = null,
            pendingRentAmount = 0,
            pendingDebt = null
        ).appendLog("👉 第 $nextRound 回合：轮到 ${nextPlayer.avatar} ${nextPlayer.name} 行动。")
    }

    private fun checkVictoryConditions(state: GameState): GameState {
        if (state.phase == TurnPhase.GAME_OVER) return state

        val alive = state.players.filter { !it.isBankrupt }
        if (alive.size == 1) {
            val winner = alive.first()
            val worth = calculateNetWorth(state, winner.id)
            return state.copy(
                phase = TurnPhase.GAME_OVER,
                winnerPlayerId = winner.id,
                winReason = "其余对手全部破产，${winner.name} 垄断全局（总净值 ¥$worth）！",
                latestPopup = EventPopupInfo(
                    title = "🏆 商业霸主：${winner.name}",
                    description = "对手全部破产淘汰，${winner.name} 独霸天下夺得大富翁总冠军！",
                    category = "SYSTEM"
                )
            ).appendLog("🏆 对局结束！${winner.name} 淘汰所有对手，成为最终大富翁赢家！")
        }

        if (state.config.targetNetWorth > 0) {
            val achiever = alive.firstOrNull { calculateNetWorth(state, it.id) >= state.config.targetNetWorth }
            if (achiever != null) {
                val worth = calculateNetWorth(state, achiever.id)
                return state.copy(
                    phase = TurnPhase.GAME_OVER,
                    winnerPlayerId = achiever.id,
                    winReason = "${achiever.name} 率先突破目标总净值 ¥${state.config.targetNetWorth}（当前 ¥$worth）！",
                    latestPopup = EventPopupInfo(
                        title = "🏆 财富达标夺冠：${achiever.name}",
                        description = "${achiever.name} 总净值达到 ¥$worth，率先达成财富目标获胜！",
                        category = "SYSTEM"
                    )
                ).appendLog("🏆 ${achiever.name} 总净值突破 ¥$worth，达成目标夺冠！")
            }
        }

        return state
    }

    /**
     * Reopens a completed round-limit / net-worth-target game as an Overtime Endgame continuation
     * when at least 2 non-bankrupt players remain on the board.
     *
     * @param extraRounds positive number of extra rounds to add (e.g. 20), or `0` for endless elimination mode.
     */
    fun continueEndgameOvertime(state: GameState, extraRounds: Int = 20): GameState {
        val alive = state.players.filter { !it.isBankrupt }
        if (alive.size < 2) return state

        var nextIdx = state.currentPlayerIndex
        var wrappedRound = false
        for (i in 1..state.players.size) {
            val candidate = (state.currentPlayerIndex + i) % state.players.size
            if (candidate <= state.currentPlayerIndex) {
                wrappedRound = true
            }
            if (!state.players[candidate].isBankrupt) {
                nextIdx = candidate
                break
            }
        }

        val nextRound = if (wrappedRound) state.roundNumber + 1 else state.roundNumber
        val newMaxRounds = if (extraRounds > 0) (nextRound + extraRounds - 1) else 0
        val ruleDesc = if (newMaxRounds > 0) "延长 $extraRounds 回合（至第 $newMaxRounds 回合）" else "切换为无限回合破产淘汰决战"
        val nextPlayer = state.players[nextIdx]

        return state.copy(
            config = state.config.copy(
                maxRounds = newMaxRounds,
                targetNetWorth = 0
            ),
            roundNumber = nextRound,
            currentPlayerIndex = nextIdx,
            phase = TurnPhase.PRE_ROLL,
            remoteUpgradeUsedThisTurn = false,
            pendingRentTileIndex = null,
            pendingRentAmount = 0,
            pendingDebt = null,
            winnerPlayerId = null,
            winReason = null,
            overtimeCount = state.overtimeCount + 1,
            stateSeq = state.stateSeq + 1,
            latestPopup = EventPopupInfo(
                title = "🔥 残局继续游戏开启",
                description = "全员保留现有产业与资金，$ruleDesc！轮到 ${nextPlayer.name} 行动。",
                category = "SYSTEM"
            )
        ).appendLog("🔥 残局加时续战开启（$ruleDesc）！第 $nextRound 回合由 ${nextPlayer.avatar}${nextPlayer.name} 先手。")
    }

    /**
     * Adjusts round limit and/or AI opponent difficulty when resuming any saved or unfinished endgame.
     * @param extraRoundsMode `null` = keep original, `0` = endless elimination, `>0` = extend by N rounds beyond current round.
     */
    fun customizeResumedEndgame(
        state: GameState,
        extraRoundsMode: Int? = null,
        overrideAiDifficulty: AiDifficulty? = null
    ): GameState {
        var working = if (state.phase == TurnPhase.GAME_OVER && state.canContinueOvertimeEndgame) {
            continueEndgameOvertime(state, extraRounds = extraRoundsMode ?: 20)
        } else if (extraRoundsMode != null) {
            val updatedMax = if (extraRoundsMode <= 0) {
                0
            } else {
                maxOf(state.config.maxRounds, state.roundNumber) + extraRoundsMode
            }
            state.copy(
                config = state.config.copy(maxRounds = updatedMax, targetNetWorth = 0),
                logs = (state.logs + if (updatedMax == 0) "⚙️ 残局续玩规则已切换为：无限回合淘汰制。" else "⚙️ 残局续玩回合上限已调整至第 $updatedMax 回合。").takeLast(MAX_LOGS)
            )
        } else {
            state
        }

        if (overrideAiDifficulty != null) {
            working = working.copy(
                players = working.players.map { p ->
                    if (p.isAi) p.copy(aiDifficulty = overrideAiDifficulty) else p
                },
                logs = (working.logs + "🤖 残局 AI 难度已统一调整为：${overrideAiDifficulty.label}。").takeLast(MAX_LOGS)
            )
        }
        return working.copy(stateSeq = working.stateSeq + 1)
    }

    private fun removeFirstCard(
        cards: List<TacticalCardType>,
        target: TacticalCardType
    ): List<TacticalCardType> {
        val idx = cards.indexOf(target)
        if (idx < 0) return cards
        return cards.filterIndexed { i, _ -> i != idx }
    }

    private fun GameState.updatePlayer(
        playerId: Int,
        transform: (PlayerState) -> PlayerState
    ): GameState {
        return copy(players = players.map { if (it.id == playerId) transform(it) else it })
    }

    private fun GameState.updateTile(
        tileIndex: Int,
        transform: (TileRuntimeState) -> TileRuntimeState
    ): GameState {
        return copy(tiles = tiles.map { if (it.tileIndex == tileIndex) transform(it) else it })
    }

    private fun GameState.appendLog(entry: String): GameState {
        val updated = (logs + entry).takeLast(MAX_LOGS)
        return copy(logs = updated)
    }
}
