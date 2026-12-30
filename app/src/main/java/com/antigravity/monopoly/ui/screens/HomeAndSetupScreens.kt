package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.monopoly.data.AppDatabasePayload
import com.antigravity.monopoly.data.SavedGameSlot
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.model.*
import com.antigravity.monopoly.ui.theme.*
import com.antigravity.monopoly.viewmodel.AppScreen

@Composable
fun HomeScreen(
    database: AppDatabasePayload,
    onQuickStartVsAi: () -> Unit,
    onResumeSlot: (SavedGameSlot) -> Unit,
    onNavigate: (AppScreen) -> Unit
) {
    val profile = database.profile
    val stats = database.statistics
    val topEndgame = database.autoSaveGame ?: database.unfinishedEndgames.firstOrNull()
    val totalUnfinishedCount = remember(database.autoSaveGame, database.unfinishedEndgames, database.manualSaves) {
        val ids = LinkedHashSet<String>()
        database.autoSaveGame?.let { ids.add("m_${it.gameState.matchId}") }
        database.unfinishedEndgames.forEach { ids.add("m_${it.gameState.matchId}") }
        database.manualSaves.forEach { ids.add("s_${it.id}") }
        ids.size
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E233E), RichNavyBg)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(RichGold, Color(0xFFD97706))))
                        .border(2.dp, RichGoldLight, CircleShape)
                        .clickable { onNavigate(AppScreen.SETTINGS_AND_RULES) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = profile.avatar, fontSize = 26.sp)
                }
                Column {
                    Text(
                        text = "环球大富翁",
                        color = RichGoldLight,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "欢迎归来，${profile.nickname} · 胜场 ${stats.totalWins}/${stats.totalPlayed}",
                        color = RichTextSecondary,
                        fontSize = 12.5.sp
                    )
                }
            }
            IconButton(
                onClick = { onNavigate(AppScreen.SETTINGS_AND_RULES) },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(RichCardElevated)
            ) {
                Icon(Icons.Default.Settings, contentDescription = "设置与规则", tint = RichGoldLight)
            }
        }

        // Resume Latest Endgame Banner if available
        if (topEndgame != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A385A)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.2.dp, RichGold.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .clickable { onResumeSlot(topEndgame) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "▶️ 残局继续（${topEndgame.modeLabel}）",
                            color = RichGoldLight,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "第 ${topEndgame.roundNumber} 回合 · ${topEndgame.playerSummaries.joinToString(" · ")}",
                            color = RichTextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 2
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(
                            onClick = { onResumeSlot(topEndgame) },
                            colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color(0xFF1A1200)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text("继续", fontWeight = FontWeight.Bold)
                        }
                        if (totalUnfinishedCount > 1) {
                            Text(
                                text = "全部残局($totalUnfinishedCount) >",
                                color = RichCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { onNavigate(AppScreen.ENDGAME_HUB) }
                            )
                        }
                    }
                }
            }
        }

        // Primary Mode Card 1: Quick Start & Custom Solo vs AI
        Card(
            colors = CardDefaults.cardColors(containerColor = RichCardSurface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF2B4C77), RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("🤖", fontSize = 26.sp)
                    Column {
                        Text("人机对战 & 同屏混战", color = RichTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("支持 2~4 人同局、三档策略 AI、战术道具卡与街区垄断", color = RichTextSecondary, fontSize = 12.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onQuickStartVsAi,
                        modifier = Modifier.weight(1.15f),
                        colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color(0xFF1A1200)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("四人快速开局", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { onNavigate(AppScreen.SOLO_SETUP) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RichGoldLight)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("自定义开局", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Primary Mode Card 2: Endgame Continuation & Challenge Hub
        HomeFeatureCard(
            emoji = "♟️",
            title = "残局继续与残局挑战",
            subtitle = "多槽位未完残局防丢续玩、终局加时决战、5 大经典残局闯关与随机残局工坊",
            accentColor = RichGold,
            badgeText = if (totalUnfinishedCount > 0) "待续${totalUnfinishedCount}局" else "闯关${database.clearedScenarioIds.size}/5",
            onClick = { onNavigate(AppScreen.ENDGAME_HUB) }
        )

        // Primary Mode Card 3: LAN Multiplayer
        HomeFeatureCard(
            emoji = "🌐",
            title = "局域网多人联机",
            subtitle = "同一 Wi-Fi 或手机热点免流量联机（2~4人 + AI补位 + 残局续战）",
            accentColor = RichCyan,
            badgeText = "零延迟直连",
            onClick = { onNavigate(AppScreen.LAN_LOBBY) }
        )

        // Primary Mode Card 3: Cross-Device Save & Sync Center
        HomeFeatureCard(
            emoji = "☁️",
            title = "游戏记录跨机保存中心",
            subtitle = "支持压缩迁移码、存档文件分享、局域网双机一键直传与 WebDAV 云同步",
            accentColor = RichEmerald,
            badgeText = "四通道跨机",
            onClick = { onNavigate(AppScreen.SYNC_CENTER) }
        )

        // Primary Mode Card 4: Saves & Match History
        HomeFeatureCard(
            emoji = "🏆",
            title = "本地存档库与生涯战绩",
            subtitle = "已存进度 ${database.manualSaves.size} 个 · 历史对局 ${database.matchHistory.size} 场 · 最高净值 ¥${stats.highestNetWorth}",
            accentColor = RichGold,
            badgeText = "单局导出",
            onClick = { onNavigate(AppScreen.SAVES_AND_HISTORY) }
        )

        // Rules & Guide quick card
        OutlinedButton(
            onClick = { onNavigate(AppScreen.SETTINGS_AND_RULES) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = RichTextPrimary)
        ) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = RichGold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("大富翁规则百科、战术道具卡图鉴与个人设置")
        }
    }
}

@Composable
private fun HomeFeatureCard(
    emoji: String,
    title: String,
    subtitle: String,
    accentColor: Color,
    badgeText: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = emoji, fontSize = 24.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = title, color = RichTextPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentColor.copy(alpha = 0.2f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(text = badgeText, color = accentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(text = subtitle, color = RichTextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = RichTextSecondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoloSetupScreen(
    defaultNickname: String,
    defaultAvatar: String,
    defaultAiDifficulty: AiDifficulty,
    onBack: () -> Unit,
    onStartMatch: (MatchConfig, List<PlayerSetupSlot>) -> Unit
) {
    var playerCount by remember { mutableIntStateOf(4) }
    var startingCash by remember { mutableIntStateOf(15000) }
    var maxRounds by remember { mutableIntStateOf(40) }
    var targetNetWorth by remember { mutableIntStateOf(0) }
    var useDualDice by remember { mutableStateOf(true) }

    val defaultNames = listOf(defaultNickname, "钱夫人", "阿土伯", "孙小美")
    val defaultAvatars = listOf(defaultAvatar, "🚗", "🐱", "🚀")

    var seatIsAi by remember { mutableStateOf(listOf(false, true, true, true)) }
    var seatDifficulty by remember {
        mutableStateOf(listOf(defaultAiDifficulty, defaultAiDifficulty, defaultAiDifficulty, AiDifficulty.HARD))
    }
    var seatNames by remember { mutableStateOf(defaultNames) }
    var seatAvatars by remember { mutableStateOf(defaultAvatars) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("自定义大富翁对局", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = RichNavyBg)
            )
        },
        containerColor = RichNavyBg
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Player Count & Dice Rules Card
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("对局规模与胜负规则", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 15.sp)

                    Text("参战人数：$playerCount 人", color = RichTextSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 3, 4).forEach { count ->
                            FilterChip(
                                selected = playerCount == count,
                                onClick = { playerCount = count },
                                label = { Text("${count}人局") }
                            )
                        }
                    }

                    Text("起始资金：¥$startingCash", color = RichTextSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10000, 15000, 25000).forEach { cash ->
                            FilterChip(
                                selected = startingCash == cash,
                                onClick = { startingCash = cash },
                                label = { Text("¥$cash") }
                            )
                        }
                    }

                    Text(
                        text = "回合上限：" + if (maxRounds == 0) "无限（破产淘汰到底）" else "$maxRounds 回合财富决胜",
                        color = RichTextSecondary,
                        fontSize = 12.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(25, 40, 60, 0).forEach { r ->
                            FilterChip(
                                selected = maxRounds == r,
                                onClick = { maxRounds = r },
                                label = { Text(if (r == 0) "无限淘汰" else "${r}回合") }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("双骰经典模式 (2~12步)", color = RichTextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("关闭则切换为单骰快节奏模式 (1~6步)", color = RichTextSecondary, fontSize = 11.5.sp)
                        }
                        Switch(checked = useDualDice, onCheckedChange = { useDualDice = it })
                    }
                }
            }

            // Player Seats Config
            Text("参战席位配置（可设人机或多人同屏混战）", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 15.sp)

            for (idx in 0 until playerCount) {
                val slotColor = PlayerSlotColors[idx % PlayerSlotColors.size]
                Card(
                    colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, slotColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(slotColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(seatAvatars[idx], fontSize = 18.sp)
                                }
                                Text(
                                    text = "席位 ${idx + 1} · ${seatNames[idx]}",
                                    color = RichTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }

                            if (idx > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(
                                        selected = !seatIsAi[idx],
                                        onClick = {
                                            seatIsAi = seatIsAi.toMutableList().also { it[idx] = false }
                                        },
                                        label = { Text("真人", fontSize = 11.5.sp) }
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    FilterChip(
                                        selected = seatIsAi[idx],
                                        onClick = {
                                            seatIsAi = seatIsAi.toMutableList().also { it[idx] = true }
                                        },
                                        label = { Text("AI电脑", fontSize = 11.5.sp) }
                                    )
                                }
                            } else {
                                Text("主控玩家", color = RichGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Avatar quick selector
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(MonopolyBoardConfig.AVATAR_OPTIONS) { emoji ->
                                val chosen = seatAvatars[idx] == emoji
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (chosen) slotColor else RichCardElevated)
                                        .clickable {
                                            seatAvatars = seatAvatars.toMutableList().also { it[idx] = emoji }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(emoji, fontSize = 15.sp)
                                }
                            }
                        }

                        if (seatIsAi[idx]) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AiDifficulty.entries.forEach { diff ->
                                    FilterChip(
                                        selected = seatDifficulty[idx] == diff,
                                        onClick = {
                                            seatDifficulty = seatDifficulty.toMutableList().also { it[idx] = diff }
                                        },
                                        label = { Text(diff.label.substringBefore(" ·"), fontSize = 11.5.sp) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val activeHumanCount = (0 until playerCount).count { !seatIsAi[it] }
                    val mode = if (activeHumanCount > 1) GameMode.LOCAL_PASS_PLAY else GameMode.VS_AI
                    val slots = (0 until playerCount).map { i ->
                        val suffix = if (seatIsAi[i] && !seatNames[i].endsWith("AI")) "AI" else ""
                        PlayerSetupSlot(
                            id = i,
                            name = seatNames[i] + suffix,
                            avatar = seatAvatars[i],
                            colorSlot = i,
                            isAi = seatIsAi[i],
                            aiDifficulty = seatDifficulty[i]
                        )
                    }
                    onStartMatch(
                        MatchConfig(
                            mode = mode,
                            startingCash = startingCash,
                            maxRounds = maxRounds,
                            targetNetWorth = targetNetWorth,
                            useDualDice = useDualDice
                        ),
                        slots
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color(0xFF1A1200))
            ) {
                Icon(Icons.Default.RocketLaunch, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("立即发牌开局", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
