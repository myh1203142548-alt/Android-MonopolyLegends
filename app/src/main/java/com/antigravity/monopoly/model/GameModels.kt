package com.antigravity.monopoly.model

import java.util.UUID

enum class GameMode(val label: String) {
    VS_AI("人机对战"),
    LOCAL_PASS_PLAY("同屏混战"),
    LAN_MULTIPLAYER("局域网联机")
}

enum class AiDifficulty(val label: String, val description: String) {
    EASY("简单 · 谨慎散户", "保留高额现金线，较少主动加盖与使用战术卡"),
    MEDIUM("标准 · 稳健开发商", "评估地段回报率与风险储备，合理使用道具卡"),
    HARD("困难 · 华尔街大亨", "精准计算垄断价值、卡位阻断对手并利用遥控骰与路障收割")
}

enum class TileType(val label: String) {
    START("起点"),
    PROPERTY("城市商业区"),
    STATION("交通枢纽"),
    UTILITY("公用事业"),
    CHANCE("机会卡"),
    DESTINY("命运卡"),
    TAX("资产税务"),
    ITEM_SHOP("道具补给"),
    JAIL("进修禁闭院"),
    JACKPOT("中央奖池"),
    GO_TO_JAIL("税务稽查")
}

enum class DistrictGroup(val label: String, val colorHex: Long) {
    NONE("特殊地标", 0xFF546E7A),
    BROWN("南洋老街", 0xFF8D6E63),
    CYAN("东亚新锐", 0xFF00ACC1),
    PINK("海湾明珠", 0xFFD81B60),
    ORANGE("欧陆名城", 0xFFFB8C00),
    RED("科技硅谷", 0xFFE53935),
    GOLD("至尊地王", 0xFFF59E0B),
    STATION_GROUP("环球交通", 0xFF3949AB),
    UTILITY_GROUP("能源水务", 0xFF43A047)
}

enum class TacticalCardType(
    val title: String,
    val emoji: String,
    val shortDesc: String
) {
    REMOTE_DICE("遥控骰子", "🎯", "行动前指定本回合精准前进 1~6 步"),
    ROADBLOCK("路障卡", "🚧", "在任意非禁闭格设路障，强制拦截下一位经过者"),
    RENT_SHIELD("免租护盾", "🛡️", "踩中他人地产时可抵消一次全额过路费"),
    WEALTH_GOD("财神赐福", "💰", "行动前使用立即从银行领取 ¥1,500 补贴"),
    JAIL_FREE("出狱许可", "📜", "处于进修禁闭时免费立即脱困")
}

data class BoardTileSpec(
    val index: Int,
    val name: String,
    val subtitle: String,
    val type: TileType,
    val district: DistrictGroup = DistrictGroup.NONE,
    val purchasePrice: Int = 0,
    val upgradeCost: Int = 0,
    val rentByLevel: List<Int> = emptyList()
) {
    val isPurchasable: Boolean
        get() = type == TileType.PROPERTY || type == TileType.STATION || type == TileType.UTILITY
}

data class TileRuntimeState(
    val tileIndex: Int,
    val ownerId: Int? = null,
    val buildingLevel: Int = 0,
    val isMortgaged: Boolean = false,
    val hasRoadblock: Boolean = false
)

data class PlayerSetupSlot(
    val id: Int,
    val name: String,
    val avatar: String,
    val colorSlot: Int,
    val isAi: Boolean,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val networkClientId: String? = null
)

data class PlayerState(
    val id: Int,
    val name: String,
    val avatar: String,
    val colorSlot: Int,
    val isAi: Boolean = false,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val networkClientId: String? = null,
    val cash: Int = 15000,
    val position: Int = 0,
    val jailTurnsRemaining: Int = 0,
    val isBankrupt: Boolean = false,
    val cards: List<TacticalCardType> = emptyList(),
    val totalRentCollected: Int = 0,
    val totalRentPaid: Int = 0
)

enum class TurnPhase {
    PRE_ROLL,
    AWAITING_BUY_OR_SKIP,
    AWAITING_UPGRADE_OR_END,
    AWAITING_RENT_SHIELD_DECISION,
    DEBT_SETTLEMENT,
    TURN_END,
    GAME_OVER
}

data class PendingDebt(
    val amount: Int,
    val creditorPlayerId: Int? = null,
    val reason: String
)

data class EventPopupInfo(
    val title: String,
    val description: String,
    val category: String,
    val amountDelta: Int = 0
)

data class MatchConfig(
    val mode: GameMode = GameMode.VS_AI,
    val startingCash: Int = 15000,
    val maxRounds: Int = 40,
    val targetNetWorth: Int = 0,
    val useDualDice: Boolean = true,
    val salaryAmount: Int = 2000
)

data class GameState(
    val matchId: String = UUID.randomUUID().toString(),
    val config: MatchConfig = MatchConfig(),
    val roundNumber: Int = 1,
    val currentPlayerIndex: Int = 0,
    val phase: TurnPhase = TurnPhase.PRE_ROLL,
    val tiles: List<TileRuntimeState> = emptyList(),
    val players: List<PlayerState> = emptyList(),
    val jackpotPool: Int = 1000,
    val lastDice1: Int = 1,
    val lastDice2: Int = 1,
    val usedSingleDie: Boolean = false,
    val lastStepPath: List<Int> = emptyList(),
    val remoteUpgradeUsedThisTurn: Boolean = false,
    val pendingRentTileIndex: Int? = null,
    val pendingRentAmount: Int = 0,
    val pendingDebt: PendingDebt? = null,
    val latestPopup: EventPopupInfo? = null,
    val logs: List<String> = emptyList(),
    val winnerPlayerId: Int? = null,
    val winReason: String? = null,
    val scenarioId: String? = null,
    val overtimeCount: Int = 0,
    val stateSeq: Long = 1L,
    val startedAtEpochMs: Long = System.currentTimeMillis()
) {
    val currentPlayer: PlayerState
        get() = players[currentPlayerIndex.coerceIn(0, (players.size - 1).coerceAtLeast(0))]

    val lastDiceTotal: Int
        get() = if (usedSingleDie) lastDice1 else (lastDice1 + lastDice2)

    val canContinueOvertimeEndgame: Boolean
        get() = phase == TurnPhase.GAME_OVER && players.count { !it.isBankrupt } >= 2
}

/**
 * Unified, Gson-serializable player/AI command dispatched identically across Solo, Pass-and-Play, and LAN Multiplayer.
 */
data class GameCommand(
    val type: String,
    val playerId: Int,
    val targetTileIndex: Int? = null,
    val steps: Int? = null,
    val flag: Boolean? = null
) {
    companion object {
        const val CMD_ROLL_DICE = "ROLL_DICE"
        const val CMD_USE_REMOTE_DICE = "USE_REMOTE_DICE"
        const val CMD_PLACE_ROADBLOCK = "PLACE_ROADBLOCK"
        const val CMD_USE_WEALTH_GOD = "USE_WEALTH_GOD"
        const val CMD_PAY_JAIL_BAIL = "PAY_JAIL_BAIL"
        const val CMD_USE_JAIL_FREE = "USE_JAIL_FREE"
        const val CMD_BUY_PROPERTY = "BUY_PROPERTY"
        const val CMD_SKIP_BUY = "SKIP_BUY"
        const val CMD_UPGRADE_PROPERTY = "UPGRADE_PROPERTY"
        const val CMD_SELL_BUILDING = "SELL_BUILDING"
        const val CMD_MORTGAGE_PROPERTY = "MORTGAGE_PROPERTY"
        const val CMD_REDEEM_PROPERTY = "REDEEM_PROPERTY"
        const val CMD_DECIDE_RENT_SHIELD = "DECIDE_RENT_SHIELD"
        const val CMD_AUTO_SETTLE_DEBT = "AUTO_SETTLE_DEBT"
        const val CMD_END_TURN = "END_TURN"
        const val CMD_SURRENDER = "SURRENDER"

        fun rollDice(playerId: Int) = GameCommand(CMD_ROLL_DICE, playerId)
        fun useRemoteDice(playerId: Int, steps: Int) =
            GameCommand(CMD_USE_REMOTE_DICE, playerId, steps = steps.coerceIn(1, 6))
        fun placeRoadblock(playerId: Int, tileIndex: Int) =
            GameCommand(CMD_PLACE_ROADBLOCK, playerId, targetTileIndex = tileIndex)
        fun useWealthGod(playerId: Int) = GameCommand(CMD_USE_WEALTH_GOD, playerId)
        fun payJailBail(playerId: Int) = GameCommand(CMD_PAY_JAIL_BAIL, playerId)
        fun useJailFree(playerId: Int) = GameCommand(CMD_USE_JAIL_FREE, playerId)
        fun buyProperty(playerId: Int) = GameCommand(CMD_BUY_PROPERTY, playerId)
        fun skipBuy(playerId: Int) = GameCommand(CMD_SKIP_BUY, playerId)
        fun upgradeProperty(playerId: Int, tileIndex: Int) =
            GameCommand(CMD_UPGRADE_PROPERTY, playerId, targetTileIndex = tileIndex)
        fun sellBuilding(playerId: Int, tileIndex: Int) =
            GameCommand(CMD_SELL_BUILDING, playerId, targetTileIndex = tileIndex)
        fun mortgageProperty(playerId: Int, tileIndex: Int) =
            GameCommand(CMD_MORTGAGE_PROPERTY, playerId, targetTileIndex = tileIndex)
        fun redeemProperty(playerId: Int, tileIndex: Int) =
            GameCommand(CMD_REDEEM_PROPERTY, playerId, targetTileIndex = tileIndex)
        fun decideRentShield(playerId: Int, useShield: Boolean) =
            GameCommand(CMD_DECIDE_RENT_SHIELD, playerId, flag = useShield)
        fun autoSettleDebt(playerId: Int) = GameCommand(CMD_AUTO_SETTLE_DEBT, playerId)
        fun endTurn(playerId: Int) = GameCommand(CMD_END_TURN, playerId)
        fun surrender(playerId: Int) = GameCommand(CMD_SURRENDER, playerId)
    }
}
