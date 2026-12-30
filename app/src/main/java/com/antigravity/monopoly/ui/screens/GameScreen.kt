package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.engine.MonopolyEngine
import com.antigravity.monopoly.lan.LanLobbyUiState
import com.antigravity.monopoly.model.*
import com.antigravity.monopoly.ui.components.MonopolyBoardView
import com.antigravity.monopoly.ui.theme.*
import com.antigravity.monopoly.viewmodel.QuickChatBubble

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    gameState: GameState,
    canLocalAct: Boolean,
    isRollingDice: Boolean,
    roadblockTargetingMode: Boolean,
    inspectedTileIndex: Int?,
    lanUiState: LanLobbyUiState,
    quickChatBubble: QuickChatBubble?,
    onCommand: (GameCommand) -> Unit,
    onTileClicked: (Int) -> Unit,
    onDismissTileInspector: () -> Unit,
    onToggleRoadblockTargeting: (Boolean) -> Unit,
    onSaveGame: (String) -> Unit,
    onSendQuickChat: (String) -> Unit,
    onContinueOvertime: (Int) -> Unit,
    onPlayAgain: () -> Unit,
    onExitToHome: () -> Unit
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var showAssetsSheet by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showRemoteDiceDialog by remember { mutableStateOf(false) }
    var showChatDialog by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }

    val cp = gameState.currentPlayer

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RichNavyBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. Compact Top Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showExitConfirm = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "退出", tint = RichTextPrimary)
                }
                Spacer(Modifier.width(4.dp))
                Column {
                    Text(
                        text = gameState.config.mode.label,
                        color = RichGoldLight,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (gameState.config.mode == GameMode.LAN_MULTIPLAYER) {
                        val rttTxt = lanUiState.rttMs?.let { "${it}ms" } ?: "在线"
                        Text(
                            text = "${lanUiState.roomName} · $rttTxt",
                            color = RichCyan,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (gameState.config.mode == GameMode.LAN_MULTIPLAYER) {
                    IconButton(onClick = { showChatDialog = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "快捷喊话", tint = RichCyan)
                    }
                }
                IconButton(onClick = { showAssetsSheet = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.AccountBalance, contentDescription = "资产与抵押", tint = RichGoldLight)
                }
                IconButton(onClick = { showLogsSheet = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = "战报日志", tint = RichTextPrimary)
                }
                IconButton(onClick = { showSaveDialog = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.Save, contentDescription = "保存进度", tint = RichEmerald)
                }
            }
        }

        // Optional Quick Chat Floating Banner (for LAN Multiplayer)
        if (quickChatBubble != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF153B50))
                    .border(1.dp, RichCyan, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "${quickChatBubble.senderAvatar} ${quickChatBubble.senderName}：${quickChatBubble.message}",
                    color = RichTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. 2~4 Players Live Wealth Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            gameState.players.forEach { p ->
                val isTurn = p.id == cp.id && gameState.phase != TurnPhase.GAME_OVER
                val pColor = PlayerSlotColors[p.colorSlot % PlayerSlotColors.size]
                val propCount = gameState.tiles.count { it.ownerId == p.id }
                val netWorth = MonopolyEngine.calculateNetWorth(gameState, p.id)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                p.isBankrupt -> Color(0xFF1B2028)
                                isTurn -> pColor.copy(alpha = 0.24f)
                                else -> RichCardSurface
                            }
                        )
                        .border(
                            width = if (isTurn) 1.6.dp else 0.8.dp,
                            color = if (isTurn) pColor else Color(0xFF253F60),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(p.avatar, fontSize = 13.sp)
                        Text(
                            text = p.name,
                            color = if (p.isBankrupt) RichTextSecondary else RichTextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (p.isBankrupt) {
                        Text("💥 已破产", color = RichRuby, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            text = "¥${p.cash}",
                            color = RichGoldLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                        Text(
                            text = "地$propCount · 净¥$netWorth" + if (p.jailTurnsRemaining > 0) " · 禁${p.jailTurnsRemaining}" else "",
                            color = RichTextSecondary,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 3. Interactive 8x8 Outer-Loop Monopoly Board
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentAlignment = Alignment.Center
        ) {
            MonopolyBoardView(
                gameState = gameState,
                isRollingDice = isRollingDice,
                roadblockTargetingMode = roadblockTargetingMode,
                onTileClicked = onTileClicked,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4. Tactical Item Cards Tray + Turn Action Console
        Card(
            colors = CardDefaults.cardColors(containerColor = RichCardSurface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF28476E), RoundedCornerShape(16.dp))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Tactical Cards Row for active player
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${cp.avatar} 战术卡 (${cp.cards.size}/4)：",
                        color = RichTextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (roadblockTargetingMode) {
                        TextButton(
                            onClick = { onToggleRoadblockTargeting(false) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text("取消放置路障", color = RichRuby, fontSize = 11.5.sp)
                        }
                    } else {
                        TextButton(
                            onClick = { showAssetsSheet = true },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text("名下资产/抵押管理 >", color = RichGold, fontSize = 11.5.sp)
                        }
                    }
                }

                if (cp.cards.isEmpty()) {
                    Text(
                        text = "暂无战术卡（踩中【道具驿站】或抽【机会/命运】可获赠）",
                        color = RichTextSecondary.copy(alpha = 0.7f),
                        fontSize = 11.sp
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(cp.cards) { card ->
                            val usableNow = canLocalAct && when (card) {
                                TacticalCardType.REMOTE_DICE -> gameState.phase == TurnPhase.PRE_ROLL && cp.jailTurnsRemaining == 0
                                TacticalCardType.WEALTH_GOD -> gameState.phase == TurnPhase.PRE_ROLL
                                TacticalCardType.JAIL_FREE -> gameState.phase == TurnPhase.PRE_ROLL && cp.jailTurnsRemaining > 0
                                TacticalCardType.ROADBLOCK -> gameState.phase == TurnPhase.PRE_ROLL ||
                                    gameState.phase == TurnPhase.TURN_END ||
                                    gameState.phase == TurnPhase.AWAITING_UPGRADE_OR_END
                                TacticalCardType.RENT_SHIELD -> gameState.phase == TurnPhase.AWAITING_RENT_SHIELD_DECISION
                            }

                            AssistChip(
                                onClick = {
                                    if (!usableNow) return@AssistChip
                                    when (card) {
                                        TacticalCardType.REMOTE_DICE -> showRemoteDiceDialog = true
                                        TacticalCardType.ROADBLOCK -> onToggleRoadblockTargeting(!roadblockTargetingMode)
                                        TacticalCardType.WEALTH_GOD -> onCommand(GameCommand.useWealthGod(cp.id))
                                        TacticalCardType.JAIL_FREE -> onCommand(GameCommand.useJailFree(cp.id))
                                        TacticalCardType.RENT_SHIELD -> onCommand(GameCommand.decideRentShield(cp.id, true))
                                    }
                                },
                                enabled = usableNow,
                                label = {
                                    Text("${card.emoji} ${card.title}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            )
                        }
                    }
                }

                // Primary Turn Phase Action Buttons
                ActionButtonsForPhase(
                    gameState = gameState,
                    canLocalAct = canLocalAct,
                    onCommand = onCommand,
                    onOpenAssetsSheet = { showAssetsSheet = true }
                )
            }
        }
    }

    // =========================================================================
    // DIALOGS & SHEETS
    // =========================================================================

    // 1. Tile Inspector Dialog
    if (inspectedTileIndex != null) {
        TileInspectorDialog(
            gameState = gameState,
            tileIndex = inspectedTileIndex,
            canLocalAct = canLocalAct,
            onCommand = onCommand,
            onDismiss = onDismissTileInspector
        )
    }

    // 2. Remote Dice Step Selector (1..6)
    if (showRemoteDiceDialog) {
        AlertDialog(
            onDismissRequest = { showRemoteDiceDialog = false },
            containerColor = RichCardSurface,
            title = { Text("🎯 遥控骰子：选择精准步数", color = RichGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("请选择本回合希望前进的步数（1~6 步），预览落点如下：", color = RichTextSecondary, fontSize = 13.sp)
                    for (step in 1..6) {
                        val destIdx = (cp.position + step) % MonopolyBoardConfig.BOARD_SIZE
                        val destSpec = MonopolyBoardConfig.specAt(destIdx)
                        val destRt = gameState.tiles[destIdx]
                        val ownerInfo = when (destRt.ownerId) {
                            null -> if (destSpec.isPurchasable) "无主 ¥${destSpec.purchasePrice}" else destSpec.subtitle
                            cp.id -> "自家产业"
                            else -> "对手地产"
                        }
                        OutlinedButton(
                            onClick = {
                                showRemoteDiceDialog = false
                                onCommand(GameCommand.useRemoteDice(cp.id, step))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("前进 $step 步 → 【${destSpec.name}】($ownerInfo)", color = RichTextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRemoteDiceDialog = false }) { Text("取消") }
            }
        )
    }

    // 3. Asset Management & Mortgage Bottom Sheet
    if (showAssetsSheet) {
        AssetManagementDialog(
            gameState = gameState,
            canLocalAct = canLocalAct,
            onCommand = onCommand,
            onDismiss = { showAssetsSheet = false }
        )
    }

    // 4. Action Logs Dialog
    if (showLogsSheet) {
        AlertDialog(
            onDismissRequest = { showLogsSheet = false },
            containerColor = RichCardSurface,
            title = { Text("📜 实时商业战报", color = RichGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(gameState.logs.asReversed()) { line ->
                        Text(line, color = RichTextPrimary, fontSize = 12.5.sp, lineHeight = 17.sp)
                        HorizontalDivider(color = Color(0xFF233B59))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogsSheet = false }) { Text("关闭") }
            }
        )
    }

    // 5. Manual Save Dialog
    if (showSaveDialog) {
        var customTitle by remember {
            mutableStateOf("${gameState.config.mode.label} · 第${gameState.roundNumber}回合")
        }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = RichCardSurface,
            title = { Text("💾 保存对局进度", color = RichGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("保存后可在【存档库】或【跨机保存中心】随时导出到其他手机继续游玩：", color = RichTextSecondary, fontSize = 12.5.sp)
                    OutlinedTextField(
                        value = customTitle,
                        onValueChange = { customTitle = it },
                        label = { Text("存档备注名称") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveGame(customTitle)
                        showSaveDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) {
                    Text("保存存档", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("取消") }
            }
        )
    }

    // 6. LAN Quick Chat Dialog
    if (showChatDialog) {
        var inputMsg by remember { mutableStateOf("") }
        val presets = listOf(
            "👋 快点掷骰子呀，等的花儿都谢啦！",
            "💸 承让承让，欢迎光临我的五星地王！",
            "🙏 求高抬贵手，别踩我破产！",
            "🎯 看我一发遥控骰子精准拿捏！",
            "🤝 合作愉快，这局太刺激了！"
        )
        AlertDialog(
            onDismissRequest = { showChatDialog = false },
            containerColor = RichCardSurface,
            title = { Text("💬 局域网快捷互动", color = RichCyan, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { preset ->
                        OutlinedButton(
                            onClick = {
                                onSendQuickChat(preset)
                                showChatDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(preset, color = RichTextPrimary, fontSize = 12.5.sp)
                        }
                    }
                    OutlinedTextField(
                        value = inputMsg,
                        onValueChange = { inputMsg = it },
                        label = { Text("自定义喊话") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (inputMsg.isNotBlank()) {
                            onSendQuickChat(inputMsg)
                            showChatDialog = false
                        }
                    }
                ) { Text("发送") }
            },
            dismissButton = {
                TextButton(onClick = { showChatDialog = false }) { Text("关闭") }
            }
        )
    }

    // 7. Exit Confirmation Dialog
    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            containerColor = RichCardSurface,
            title = { Text("暂存残局并返回？", color = RichGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "当前未完牌局将自动归档至【残局继续】中心（开新局也不会被覆盖），随时可单机、联机或跨机继续游戏！",
                    color = RichTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitConfirm = false
                        onExitToHome()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) { Text("保存并返回首页", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("继续游戏") }
            }
        )
    }

    // 8. Victory Podium Modal when GAME_OVER
    if (gameState.phase == TurnPhase.GAME_OVER) {
        val ranked = gameState.players.sortedWith(
            compareBy<PlayerState> { it.isBankrupt }
                .thenByDescending { MonopolyEngine.calculateNetWorth(gameState, it.id) }
        )
        AlertDialog(
            onDismissRequest = {},
            containerColor = RichCardSurface,
            title = {
                Text("🏆 大富翁财富决胜榜", color = RichGoldLight, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = gameState.winReason ?: "对局圆满结束！本场战绩已自动计入生涯档案。",
                        color = RichEmerald,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    ranked.forEachIndexed { idx, p ->
                        val worth = MonopolyEngine.calculateNetWorth(gameState, p.id)
                        val props = gameState.tiles.count { it.ownerId == p.id }
                        val medal = when (idx) {
                            0 -> "🥇"
                            1 -> "🥈"
                            2 -> "🥉"
                            else -> "4️⃣"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (idx == 0) Color(0xFF2E2408) else RichCardElevated)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("$medal ${p.avatar} ${p.name}", color = RichTextPrimary, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (p.isBankrupt) "已破产" else "净值 ¥$worth (${props}地)",
                                color = if (p.isBankrupt) RichRuby else RichGoldLight,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Overtime Endgame Continuation option when >= 2 players are still solvent!
                    val canHostControlOvertime = gameState.config.mode != GameMode.LAN_MULTIPLAYER || lanUiState.isHost
                    if (gameState.canContinueOvertimeEndgame && canHostControlOvertime) {
                        HorizontalDivider(color = Color(0xFF28476E), modifier = Modifier.padding(top = 4.dp))
                        Text(
                            text = "♟️ 意犹未尽？保留当前全部摩天楼与资金开启残局继续决战：",
                            color = RichGoldLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onContinueOvertime(20) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text("🔥 加时+20回合", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onContinueOvertime(0) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text("♾️ 破产淘汰到底", color = RichCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (gameState.config.mode != GameMode.LAN_MULTIPLAYER || lanUiState.isHost) {
                    Button(
                        onClick = onPlayAgain,
                        colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                    ) {
                        Text("再来一局", fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onExitToHome) {
                    Text("返回主菜单")
                }
            }
        )
    }
}

@Composable
private fun ActionButtonsForPhase(
    gameState: GameState,
    canLocalAct: Boolean,
    onCommand: (GameCommand) -> Unit,
    onOpenAssetsSheet: () -> Unit
) {
    val cp = gameState.currentPlayer
    if (!canLocalAct) {
        val waitingLabel = when {
            gameState.phase == TurnPhase.GAME_OVER -> "🏆 对局已结束"
            cp.isAi -> "🤖 正在等待 ${cp.name} 决策行动…"
            else -> "🌐 正在等待联机玩家 ${cp.name} 行动…"
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(RichCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Text(waitingLabel, color = RichTextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
        }
        return
    }

    when (gameState.phase) {
        TurnPhase.PRE_ROLL -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (cp.jailTurnsRemaining > 0 && cp.cash >= MonopolyBoardConfig.JAIL_BAIL_COST) {
                    OutlinedButton(
                        onClick = { onCommand(GameCommand.payJailBail(cp.id)) },
                        modifier = Modifier.weight(1f).height(46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("保释出院 (¥${MonopolyBoardConfig.JAIL_BAIL_COST})", color = RichGoldLight, fontSize = 12.5.sp)
                    }
                }
                Button(
                    onClick = { onCommand(GameCommand.rollDice(cp.id)) },
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color(0xFF1A1200))
                ) {
                    Text(
                        text = if (cp.jailTurnsRemaining > 0) "🎲 掷豹子脱困" else "🎲 掷骰子前进",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        TurnPhase.AWAITING_BUY_OR_SKIP -> {
            val spec = MonopolyBoardConfig.specAt(cp.position)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onCommand(GameCommand.buyProperty(cp.id)) },
                    modifier = Modifier.weight(1.4f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                ) {
                    Text("🏙️ 买下${spec.name} (¥${spec.purchasePrice})", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
                OutlinedButton(
                    onClick = { onCommand(GameCommand.skipBuy(cp.id)) },
                    modifier = Modifier.weight(0.8f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("放弃购买", color = RichTextPrimary)
                }
            }
        }

        TurnPhase.AWAITING_UPGRADE_OR_END -> {
            val spec = MonopolyBoardConfig.specAt(cp.position)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onCommand(GameCommand.upgradeProperty(cp.id, cp.position)) },
                    modifier = Modifier.weight(1.35f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) {
                    Text("🏗️ 加盖建筑 (¥${spec.upgradeCost})", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                }
                OutlinedButton(
                    onClick = { onCommand(GameCommand.endTurn(cp.id)) },
                    modifier = Modifier.weight(0.85f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("结束回合", color = RichTextPrimary)
                }
            }
        }

        TurnPhase.AWAITING_RENT_SHIELD_DECISION -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onCommand(GameCommand.decideRentShield(cp.id, true)) },
                    modifier = Modifier.weight(1.3f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RichCyan, contentColor = Color.Black)
                ) {
                    Text("🛡️ 使用免租护盾 (省¥${gameState.pendingRentAmount})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
                OutlinedButton(
                    onClick = { onCommand(GameCommand.decideRentShield(cp.id, false)) },
                    modifier = Modifier.weight(0.85f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("付现金 ¥${gameState.pendingRentAmount}", fontSize = 12.sp)
                }
            }
        }

        TurnPhase.DEBT_SETTLEMENT -> {
            val debt = gameState.pendingDebt?.amount ?: 0
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onOpenAssetsSheet,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("手动抵押筹款", fontSize = 12.5.sp)
                }
                Button(
                    onClick = { onCommand(GameCommand.autoSettleDebt(cp.id)) },
                    modifier = Modifier.weight(1.25f).height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RichRuby, contentColor = Color.White)
                ) {
                    Text("一键自动筹款还债 (欠¥$debt)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        }

        TurnPhase.TURN_END -> {
            Button(
                onClick = { onCommand(GameCommand.endTurn(cp.id)) },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color(0xFF1A1200))
            ) {
                Text("✅ 结束回合，交棒下一位", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        TurnPhase.GAME_OVER -> {}
    }
}

@Composable
private fun TileInspectorDialog(
    gameState: GameState,
    tileIndex: Int,
    canLocalAct: Boolean,
    onCommand: (GameCommand) -> Unit,
    onDismiss: () -> Unit
) {
    val spec = MonopolyBoardConfig.specAt(tileIndex)
    val rt = gameState.tiles[tileIndex]
    val owner = rt.ownerId?.let { oid -> gameState.players.firstOrNull { it.id == oid } }
    val cp = gameState.currentPlayer

    val canRemoteMonopolyUpgrade = canLocalAct &&
        spec.type == TileType.PROPERTY &&
        rt.ownerId == cp.id &&
        !rt.isMortgaged &&
        rt.buildingLevel < MonopolyBoardConfig.MAX_BUILDING_LEVEL &&
        cp.cash >= spec.upgradeCost &&
        !gameState.remoteUpgradeUsedThisTurn &&
        MonopolyEngine.hasActiveMonopoly(gameState, cp.id, spec.district) &&
        (gameState.phase == TurnPhase.PRE_ROLL || gameState.phase == TurnPhase.TURN_END || gameState.phase == TurnPhase.AWAITING_UPGRADE_OR_END)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RichCardSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (spec.district != DistrictGroup.NONE) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color(spec.district.colorHex))
                    )
                }
                Text("${spec.name} · ${spec.district.label}", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(spec.subtitle, color = RichTextSecondary, fontSize = 13.sp)
                if (rt.hasRoadblock) {
                    Text("🚧 当前该格架设有拦截路障！", color = RichGold, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
                if (spec.isPurchasable) {
                    HorizontalDivider(color = Color(0xFF28456A))
                    Text(
                        text = "当前归属：" + (owner?.let { "${it.avatar} ${it.name}" + if (rt.isMortgaged) "（已抵押免租）" else "" } ?: "无主空地"),
                        color = RichTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text("购地价格：¥${spec.purchasePrice}" + if (spec.upgradeCost > 0) " · 加盖费用：¥${spec.upgradeCost}/级" else "", color = RichTextSecondary, fontSize = 12.5.sp)

                    when (spec.type) {
                        TileType.PROPERTY -> {
                            val labels = listOf("空地基础租", "★ 一星住宅", "★★ 二星公寓", "★★★ 三星大厦", "★★★★ 摩天地标")
                            spec.rentByLevel.forEachIndexed { lvl, r ->
                                val active = owner != null && !rt.isMortgaged && rt.buildingLevel == lvl
                                Text(
                                    text = "${labels[lvl]}：¥$r" + if (active) "  ◀ 当前等级" else "",
                                    color = if (active) RichEmerald else RichTextSecondary,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 12.sp
                                )
                            }
                            Text("👑 集齐同色街区未抵押时全街区租金 +50%！", color = RichGold, fontSize = 11.5.sp)
                        }
                        TileType.STATION -> {
                            Text("持有 1 / 2 / 3 座交通枢纽租金：¥450 / ¥1,000 / ¥2,200", color = RichTextSecondary, fontSize = 12.sp)
                        }
                        TileType.UTILITY -> {
                            Text("持有 1 家租金 = 点数×100；集齐水电双巨头 = 点数×240", color = RichTextSecondary, fontSize = 12.sp)
                        }
                        else -> {}
                    }
                }
            }
        },
        confirmButton = {
            if (canRemoteMonopolyUpgrade) {
                Button(
                    onClick = {
                        onCommand(GameCommand.upgradeProperty(cp.id, tileIndex))
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) {
                    Text("垄断特权：远程加盖 (¥${spec.upgradeCost})", fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onDismiss) { Text("确定") }
            }
        },
        dismissButton = {
            if (canRemoteMonopolyUpgrade) {
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}

@Composable
private fun AssetManagementDialog(
    gameState: GameState,
    canLocalAct: Boolean,
    onCommand: (GameCommand) -> Unit,
    onDismiss: () -> Unit
) {
    val cp = gameState.currentPlayer
    val myTiles = gameState.tiles.filter { it.ownerId == cp.id }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RichCardSurface,
        title = {
            Text("🏦 ${cp.avatar} ${cp.name} 资产与抵押管理", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "可用现金：¥${cp.cash} · 总净资产：¥${MonopolyEngine.calculateNetWorth(gameState, cp.id)}",
                    color = RichEmerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                if (myTiles.isEmpty()) {
                    Text("当前名下暂无任何地产。", color = RichTextSecondary, fontSize = 13.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(myTiles) { rt ->
                            val spec = MonopolyBoardConfig.specAt(rt.tileIndex)
                            val mortVal = MonopolyEngine.mortgageValue(spec, rt.buildingLevel)
                            val redCost = MonopolyEngine.redeemCost(spec)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(RichCardElevated)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "【${spec.name}】" + if (rt.buildingLevel > 0) " ★×${rt.buildingLevel}" else "",
                                        color = RichTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                    Text(
                                        text = if (rt.isMortgaged) "已抵押" else "当前租 ¥${MonopolyEngine.calculateRent(gameState, rt.tileIndex, 7)}",
                                        color = if (rt.isMortgaged) RichRuby else RichGoldLight,
                                        fontSize = 12.sp
                                    )
                                }
                                if (canLocalAct) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!rt.isMortgaged) {
                                            if (rt.buildingLevel > 0) {
                                                OutlinedButton(
                                                    onClick = { onCommand(GameCommand.sellBuilding(cp.id, rt.tileIndex)) },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                    modifier = Modifier.height(30.dp)
                                                ) {
                                                    Text("拆售1层 (+¥${spec.upgradeCost / 2})", fontSize = 11.sp)
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { onCommand(GameCommand.mortgageProperty(cp.id, rt.tileIndex)) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("抵押 (+¥$mortVal)", color = RichGold, fontSize = 11.sp)
                                            }
                                        } else {
                                            Button(
                                                onClick = { onCommand(GameCommand.redeemProperty(cp.id, rt.tileIndex)) },
                                                enabled = cp.cash >= redCost && gameState.phase != TurnPhase.DEBT_SETTLEMENT,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Text("赎回 (-¥$redCost)", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
        dismissButton = {
            if (canLocalAct && gameState.phase != TurnPhase.GAME_OVER) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onCommand(GameCommand.surrender(cp.id))
                    }
                ) {
                    Text("宣布破产退赛", color = RichRuby)
                }
            }
        }
    )
}
