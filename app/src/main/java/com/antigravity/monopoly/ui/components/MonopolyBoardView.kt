package com.antigravity.monopoly.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.model.*
import com.antigravity.monopoly.ui.theme.*

/**
 * Renders the 8x8 outer-perimeter 28-tile interactive Richman board with a live 6x6 central courtyard HUD.
 */
@Composable
fun MonopolyBoardView(
    gameState: GameState,
    isRollingDice: Boolean,
    roadblockTargetingMode: Boolean,
    onTileClicked: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Build fast grid lookup: (col, row) -> tileIndex
    val coordToIndex = androidx.compose.runtime.remember {
        (0 until MonopolyBoardConfig.BOARD_SIZE).associateBy { idx ->
            MonopolyBoardConfig.tileToGridCoord(idx)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "boardPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A1727))
            .border(1.5.dp, Color(0xFF2B4C73), RoundedCornerShape(14.dp))
            .padding(3.dp)
    ) {
        val boardSide = minOf(maxWidth, maxHeight)
        val cellSize = boardSide / 8f

        // 1. Render all 28 perimeter tiles at exact (col * cellSize, row * cellSize)
        for ((coord, tileIdx) in coordToIndex) {
            val (col, row) = coord
            val spec = MonopolyBoardConfig.specAt(tileIdx)
            val rt = gameState.tiles[tileIdx]
            val playersHere = gameState.players.filter { !it.isBankrupt && it.position == tileIdx }
            val isCurrentFocus = gameState.currentPlayer.position == tileIdx

            BoardPerimeterTile(
                spec = spec,
                runtime = rt,
                playersHere = playersHere,
                allPlayers = gameState.players,
                isCurrentFocus = isCurrentFocus,
                isRoadblockCandidate = roadblockTargetingMode &&
                    tileIdx != MonopolyBoardConfig.JAIL_TILE_INDEX &&
                    tileIdx != MonopolyBoardConfig.GO_TO_JAIL_TILE_INDEX,
                pulseAlpha = pulseAlpha,
                cellSize = cellSize,
                onClick = { onTileClicked(tileIdx) },
                modifier = Modifier.offset(x = cellSize * col, y = cellSize * row)
            )
        }

        // 2. Render 6x6 Center Courtyard (col 1..6, row 1..6)
        CenterCourtyardHud(
            gameState = gameState,
            isRollingDice = isRollingDice,
            roadblockTargetingMode = roadblockTargetingMode,
            modifier = Modifier
                .offset(x = cellSize, y = cellSize)
                .size(cellSize * 6f)
                .padding(5.dp)
        )
    }
}

@Composable
private fun BoardPerimeterTile(
    spec: BoardTileSpec,
    runtime: TileRuntimeState,
    playersHere: List<PlayerState>,
    allPlayers: List<PlayerState>,
    isCurrentFocus: Boolean,
    isRoadblockCandidate: Boolean,
    pulseAlpha: Float,
    cellSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ownerColor = runtime.ownerId?.let { oid ->
        val slot = allPlayers.firstOrNull { it.id == oid }?.colorSlot ?: 0
        PlayerSlotColors[slot % PlayerSlotColors.size]
    }

    val isCorner = spec.index % 7 == 0
    val tileBg = when {
        isCorner -> Color(0xFF1A3656)
        runtime.isMortgaged -> Color(0xFF1E2430)
        ownerColor != null -> ownerColor.copy(alpha = 0.17f)
        else -> Color(0xFF132842)
    }

    val borderColor = when {
        isRoadblockCandidate -> RichGold.copy(alpha = pulseAlpha)
        isCurrentFocus -> RichGoldLight
        ownerColor != null -> ownerColor.copy(alpha = 0.85f)
        else -> Color(0xFF274569)
    }
    val borderWidth = if (isCurrentFocus || isRoadblockCandidate) 1.8.dp else 0.9.dp

    Box(
        modifier = modifier
            .size(cellSize)
            .padding(1.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(tileBg)
            .border(borderWidth, borderColor, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top color district ribbon or owner indicator
            if (spec.district != DistrictGroup.NONE) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(Color(spec.district.colorHex))
                )
            } else {
                Spacer(modifier = Modifier.height(3.dp))
            }

            // Tile Title
            Text(
                text = spec.name,
                color = if (isCorner) RichGoldLight else RichTextPrimary,
                fontSize = if (spec.name.length >= 4) 8.5.sp else 9.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                lineHeight = 10.sp
            )

            // Price / Building stars / Corner Icon
            val bottomTag = when {
                runtime.isMortgaged -> "已抵押"
                runtime.buildingLevel > 0 -> "★".repeat(runtime.buildingLevel)
                spec.isPurchasable && runtime.ownerId == null -> "¥${spec.purchasePrice}"
                spec.isPurchasable && runtime.ownerId != null -> "已购"
                else -> when (spec.type) {
                    TileType.START -> "🚀GO"
                    TileType.JAIL -> "🏛️"
                    TileType.JACKPOT -> "🏆奖"
                    TileType.GO_TO_JAIL -> "🚓查"
                    TileType.CHANCE -> "✨机会"
                    TileType.DESTINY -> "🔮命运"
                    TileType.TAX -> "💸税"
                    TileType.ITEM_SHOP -> "🎁卡"
                    else -> ""
                }
            }
            Text(
                text = bottomTag,
                color = when {
                    runtime.buildingLevel > 0 -> RichGold
                    runtime.isMortgaged -> RichRuby
                    ownerColor != null -> ownerColor
                    else -> RichTextSecondary
                },
                fontSize = 7.5.sp,
                fontWeight = if (runtime.buildingLevel > 0) FontWeight.ExtraBold else FontWeight.Medium,
                maxLines = 1,
                lineHeight = 8.5.sp,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }

        // Owner color corner pip
        if (ownerColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(ownerColor)
            )
        }

        // Roadblock icon overlay
        if (runtime.hasRoadblock) {
            Text(
                text = "🚧",
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(1.dp)
            )
        }

        // Player tokens standing on this tile
        if (playersHere.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xCC06101C), RoundedCornerShape(8.dp))
                    .padding(horizontal = 2.dp, vertical = 1.dp),
                horizontalArrangement = Arrangement.spacedBy((-2).dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                playersHere.forEach { p ->
                    val pColor = PlayerSlotColors[p.colorSlot % PlayerSlotColors.size]
                    Box(
                        modifier = Modifier
                            .size(if (playersHere.size == 1) 17.dp else 13.dp)
                            .clip(CircleShape)
                            .background(pColor)
                            .border(0.8.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = p.avatar,
                            fontSize = if (playersHere.size == 1) 10.sp else 8.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterCourtyardHud(
    gameState: GameState,
    isRollingDice: Boolean,
    roadblockTargetingMode: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0F243E), Color(0xFF0A192D))
                )
            )
            .border(1.dp, Color(0xFF23436A), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top strip: Round + Jackpot Pool
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val roundLabel = if (gameState.config.maxRounds > 0) {
                "第 ${gameState.roundNumber}/${gameState.config.maxRounds} 回合"
            } else {
                "第 ${gameState.roundNumber} 回合"
            }
            Text(
                text = roundLabel,
                color = RichTextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF2A2109))
                    .border(0.8.dp, RichGold.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "🏆 奖池 ¥${gameState.jackpotPool}",
                    color = RichGoldLight,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Center Dice Area
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DiceFaceCanvas(
                value = if (isRollingDice) ((System.currentTimeMillis() / 90) % 6 + 1).toInt() else gameState.lastDice1,
                size = 38.dp
            )
            if (!gameState.usedSingleDie) {
                DiceFaceCanvas(
                    value = if (isRollingDice) (((System.currentTimeMillis() / 90) + 3) % 6 + 1).toInt() else gameState.lastDice2,
                    size = 38.dp
                )
            }
        }

        // Current Turn Banner
        val cp = gameState.currentPlayer
        val cpColor = PlayerSlotColors[cp.colorSlot % PlayerSlotColors.size]
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(cpColor.copy(alpha = 0.22f))
                .border(1.dp, cpColor.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(
                text = if (roadblockTargetingMode) {
                    "🚧 请在棋盘上点击放置路障的位置"
                } else {
                    "${cp.avatar} ${cp.name} 的回合" + if (cp.isAi) " (AI思考)" else ""
                },
                color = RichTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Latest Event Popup / Log card
        val popup = gameState.latestPopup
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF142D4C))
                .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = popup?.title ?: "环球大富翁",
                    color = RichGoldLight,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = popup?.description ?: gameState.logs.lastOrNull().orEmpty(),
                    color = RichTextPrimary.copy(alpha = 0.9f),
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun DiceFaceCanvas(
    value: Int,
    size: Dp = 40.dp
) {
    val clamped = value.coerceIn(1, 6)
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        // Shadow
        drawRoundRect(
            color = Color(0x55000000),
            topLeft = Offset(2f, 4f),
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.22f, h * 0.22f)
        )
        // Ivory white body
        drawRoundRect(
            color = Color(0xFFFDFBF7),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.22f, h * 0.22f)
        )

        val pipColor = if (clamped == 1 || clamped == 4) Color(0xFFD93829) else Color(0xFF1E293B)
        val r = if (clamped == 1) w * 0.14f else w * 0.095f
        val left = w * 0.27f
        val mid = w * 0.50f
        val right = w * 0.73f
        val top = h * 0.27f
        val center = h * 0.50f
        val bottom = h * 0.73f

        val positions = when (clamped) {
            1 -> listOf(Offset(mid, center))
            2 -> listOf(Offset(left, top), Offset(right, bottom))
            3 -> listOf(Offset(left, top), Offset(mid, center), Offset(right, bottom))
            4 -> listOf(Offset(left, top), Offset(right, top), Offset(left, bottom), Offset(right, bottom))
            5 -> listOf(Offset(left, top), Offset(right, top), Offset(mid, center), Offset(left, bottom), Offset(right, bottom))
            else -> listOf(
                Offset(left, top), Offset(right, top),
                Offset(left, center), Offset(right, center),
                Offset(left, bottom), Offset(right, bottom)
            )
        }
        for (pt in positions) {
            drawCircle(color = pipColor, radius = r, center = pt)
        }
    }
}
