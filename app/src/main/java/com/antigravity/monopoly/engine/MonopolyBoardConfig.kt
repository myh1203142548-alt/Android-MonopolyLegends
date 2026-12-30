package com.antigravity.monopoly.engine

import com.antigravity.monopoly.model.BoardTileSpec
import com.antigravity.monopoly.model.DistrictGroup
import com.antigravity.monopoly.model.TileType

/**
 * Defines the 28-tile 8x8 outer-perimeter Richman board layout (indices 0..27 clockwise).
 * Corners: 0 (起点), 7 (进修院), 14 (中央奖池), 21 (稽查局).
 */
object MonopolyBoardConfig {

    const val BOARD_SIZE = 28
    const val GRID_SIDE = 8
    const val JAIL_TILE_INDEX = 7
    const val JACKPOT_TILE_INDEX = 14
    const val GO_TO_JAIL_TILE_INDEX = 21
    const val JAIL_BAIL_COST = 800
    const val MAX_BUILDING_LEVEL = 4
    const val MAX_CARDS_PER_PLAYER = 4

    val AVATAR_OPTIONS = listOf("🎩", "🚗", "🐱", "🚀", "👑", "🐶", "🦊", "🐼")

    val TILES: List<BoardTileSpec> = listOf(
        // Top Row (0 -> 7)
        BoardTileSpec(
            index = 0,
            name = "起点",
            subtitle = "领薪 ¥2000",
            type = TileType.START
        ),
        BoardTileSpec(
            index = 1,
            name = "台北",
            subtitle = "夜市商圈",
            type = TileType.PROPERTY,
            district = DistrictGroup.BROWN,
            purchasePrice = 800,
            upgradeCost = 500,
            rentByLevel = listOf(160, 480, 1100, 2200, 3600)
        ),
        BoardTileSpec(
            index = 2,
            name = "命运",
            subtitle = "风云变幻",
            type = TileType.DESTINY
        ),
        BoardTileSpec(
            index = 3,
            name = "香港",
            subtitle = "维港金融",
            type = TileType.PROPERTY,
            district = DistrictGroup.BROWN,
            purchasePrice = 1000,
            upgradeCost = 600,
            rentByLevel = listOf(200, 600, 1400, 2700, 4400)
        ),
        BoardTileSpec(
            index = 4,
            name = "资产税",
            subtitle = "纳税 ¥1000",
            type = TileType.TAX
        ),
        BoardTileSpec(
            index = 5,
            name = "高铁总站",
            subtitle = "交通枢纽",
            type = TileType.STATION,
            district = DistrictGroup.STATION_GROUP,
            purchasePrice = 1600,
            rentByLevel = listOf(450, 1000, 2200)
        ),
        BoardTileSpec(
            index = 6,
            name = "首尔",
            subtitle = "潮流明洞",
            type = TileType.PROPERTY,
            district = DistrictGroup.CYAN,
            purchasePrice = 1200,
            upgradeCost = 750,
            rentByLevel = listOf(240, 720, 1650, 3100, 5000)
        ),

        // Right Column (7 -> 14)
        BoardTileSpec(
            index = 7,
            name = "进修院",
            subtitle = "探访/禁闭",
            type = TileType.JAIL
        ),
        BoardTileSpec(
            index = 8,
            name = "新加坡",
            subtitle = "狮城海湾",
            type = TileType.PROPERTY,
            district = DistrictGroup.CYAN,
            purchasePrice = 1400,
            upgradeCost = 850,
            rentByLevel = listOf(280, 840, 1900, 3600, 5800)
        ),
        BoardTileSpec(
            index = 9,
            name = "东京",
            subtitle = "银座核心",
            type = TileType.PROPERTY,
            district = DistrictGroup.CYAN,
            purchasePrice = 1600,
            upgradeCost = 950,
            rentByLevel = listOf(320, 960, 2200, 4100, 6600)
        ),
        BoardTileSpec(
            index = 10,
            name = "电力集团",
            subtitle = "点数倍数租",
            type = TileType.UTILITY,
            district = DistrictGroup.UTILITY_GROUP,
            purchasePrice = 1500
        ),
        BoardTileSpec(
            index = 11,
            name = "悉尼",
            subtitle = "歌剧海岸",
            type = TileType.PROPERTY,
            district = DistrictGroup.PINK,
            purchasePrice = 1800,
            upgradeCost = 1100,
            rentByLevel = listOf(360, 1080, 2500, 4700, 7500)
        ),
        BoardTileSpec(
            index = 12,
            name = "机会",
            subtitle = "商业奇遇",
            type = TileType.CHANCE
        ),
        BoardTileSpec(
            index = 13,
            name = "迪拜",
            subtitle = "黄金棕榈",
            type = TileType.PROPERTY,
            district = DistrictGroup.PINK,
            purchasePrice = 2000,
            upgradeCost = 1200,
            rentByLevel = listOf(420, 1250, 2850, 5300, 8500)
        ),

        // Bottom Row Right-to-Left (14 -> 21)
        BoardTileSpec(
            index = 14,
            name = "中央奖池",
            subtitle = "独揽彩金",
            type = TileType.JACKPOT
        ),
        BoardTileSpec(
            index = 15,
            name = "远洋港口",
            subtitle = "交通枢纽",
            type = TileType.STATION,
            district = DistrictGroup.STATION_GROUP,
            purchasePrice = 1600,
            rentByLevel = listOf(450, 1000, 2200)
        ),
        BoardTileSpec(
            index = 16,
            name = "巴黎",
            subtitle = "香榭丽舍",
            type = TileType.PROPERTY,
            district = DistrictGroup.ORANGE,
            purchasePrice = 2200,
            upgradeCost = 1350,
            rentByLevel = listOf(460, 1380, 3150, 5900, 9400)
        ),
        BoardTileSpec(
            index = 17,
            name = "道具驿站",
            subtitle = "赠战术卡",
            type = TileType.ITEM_SHOP
        ),
        BoardTileSpec(
            index = 18,
            name = "伦敦",
            subtitle = "金融城芯",
            type = TileType.PROPERTY,
            district = DistrictGroup.ORANGE,
            purchasePrice = 2400,
            upgradeCost = 1450,
            rentByLevel = listOf(500, 1500, 3450, 6400, 10200)
        ),
        BoardTileSpec(
            index = 19,
            name = "柏林",
            subtitle = "工业引擎",
            type = TileType.PROPERTY,
            district = DistrictGroup.ORANGE,
            purchasePrice = 2600,
            upgradeCost = 1550,
            rentByLevel = listOf(550, 1650, 3800, 7000, 11200)
        ),
        BoardTileSpec(
            index = 20,
            name = "水务集团",
            subtitle = "点数倍数租",
            type = TileType.UTILITY,
            district = DistrictGroup.UTILITY_GROUP,
            purchasePrice = 1500
        ),

        // Left Column Bottom-to-Top (21 -> 27)
        BoardTileSpec(
            index = 21,
            name = "稽查局",
            subtitle = "违章禁闭",
            type = TileType.GO_TO_JAIL
        ),
        BoardTileSpec(
            index = 22,
            name = "纽约",
            subtitle = "曼哈顿岛",
            type = TileType.PROPERTY,
            district = DistrictGroup.RED,
            purchasePrice = 2800,
            upgradeCost = 1700,
            rentByLevel = listOf(600, 1800, 4150, 7700, 12400)
        ),
        BoardTileSpec(
            index = 23,
            name = "命运",
            subtitle = "风云变幻",
            type = TileType.DESTINY
        ),
        BoardTileSpec(
            index = 24,
            name = "硅谷",
            subtitle = "算力之巅",
            type = TileType.PROPERTY,
            district = DistrictGroup.RED,
            purchasePrice = 3000,
            upgradeCost = 1800,
            rentByLevel = listOf(660, 1980, 4550, 8400, 13600)
        ),
        BoardTileSpec(
            index = 25,
            name = "国际空港",
            subtitle = "交通枢纽",
            type = TileType.STATION,
            district = DistrictGroup.STATION_GROUP,
            purchasePrice = 1600,
            rentByLevel = listOf(450, 1000, 2200)
        ),
        BoardTileSpec(
            index = 26,
            name = "上海",
            subtitle = "陆家嘴芯",
            type = TileType.PROPERTY,
            district = DistrictGroup.GOLD,
            purchasePrice = 3400,
            upgradeCost = 2000,
            rentByLevel = listOf(760, 2280, 5200, 9600, 15500)
        ),
        BoardTileSpec(
            index = 27,
            name = "北京",
            subtitle = "CBD地王",
            type = TileType.PROPERTY,
            district = DistrictGroup.GOLD,
            purchasePrice = 3800,
            upgradeCost = 2200,
            rentByLevel = listOf(880, 2600, 6000, 11000, 17800)
        )
    )

    fun specAt(index: Int): BoardTileSpec = TILES[((index % BOARD_SIZE) + BOARD_SIZE) % BOARD_SIZE]

    fun tilesInDistrict(district: DistrictGroup): List<BoardTileSpec> {
        if (district == DistrictGroup.NONE) return emptyList()
        return TILES.filter { it.district == district }
    }

    /**
     * Maps tile index [0..27] to (col, row) on an 8x8 outer loop grid (0..7, 0..7).
     */
    fun tileToGridCoord(index: Int): Pair<Int, Int> {
        val idx = ((index % BOARD_SIZE) + BOARD_SIZE) % BOARD_SIZE
        return when (idx) {
            in 0..7 -> idx to 0
            in 8..14 -> 7 to (idx - 7)
            in 15..21 -> (7 - (idx - 14)) to 7
            else -> 0 to (7 - (idx - 21))
        }
    }
}
