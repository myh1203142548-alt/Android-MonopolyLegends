package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.monopoly.data.AppDatabasePayload
import com.antigravity.monopoly.data.MatchHistoryRecord
import com.antigravity.monopoly.data.SavedGameSlot
import com.antigravity.monopoly.engine.*
import com.antigravity.monopoly.model.AiDifficulty
import com.antigravity.monopoly.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dedicated hub for "残局继续游戏" covering:
 * Tab 0: 未完残局续玩 (All auto-saved, auto-archived multi-match unfinished games, manual saves, & overtime-eligible match snapshots)
 * Tab 1: 经典残局挑战 (5 curated Richman endgame scenarios with cleared progress tracking)
 * Tab 2: 残局工坊 & 残局码 (One-tap dynamic endgame generator + clipboard DFWBAK1 code instant play)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndgameHubScreen(
    database: AppDatabasePayload,
    onBack: () -> Unit,
    onResumeSlot: (SavedGameSlot, Int?, AiDifficulty?) -> Unit,
    onResumeSlotOverLan: (SavedGameSlot) -> Unit,
    onCopyEndgameCode: (SavedGameSlot) -> Unit,
    onDeleteUnfinishedOrSave: (SavedGameSlot) -> Unit,
    onContinueHistoryOvertime: (MatchHistoryRecord, Int) -> Unit,
    onStartPresetScenario: (String) -> Unit,
    onGenerateDynamicEndgame: (DynamicEndgameStage, Int, AiDifficulty) -> Unit,
    onPasteClipboardAndPlay: () -> Unit,
    onPlayRawEndgameCode: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var customizingSlot by remember { mutableStateOf<SavedGameSlot?>(null) }

    // Deduplicate unfinished games by matchId preferring newest savedAtEpochMs
    val resumableSlots = remember(database.autoSaveGame, database.unfinishedEndgames, database.manualSaves) {
        val combined = listOfNotNull(database.autoSaveGame) + database.unfinishedEndgames + database.manualSaves
        val byKey = LinkedHashMap<String, SavedGameSlot>()
        for (slot in combined.sortedByDescending { it.savedAtEpochMs }) {
            val key = if (slot.id == "autosave_slot" || slot.id.startsWith("endgame_")) {
                "match_${slot.gameState.matchId}"
            } else {
                "manual_${slot.id}"
            }
            if (!byKey.containsKey(key)) {
                byKey[key] = slot
            }
        }
        byKey.values.toList()
    }

    val overtimeHistoryRecords = remember(database.matchHistory) {
        database.matchHistory.filter { it.finalEndgameState?.canContinueOvertimeEndgame == true }
    }

    val clearedSet = remember(database.clearedScenarioIds) { database.clearedScenarioIds.toSet() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("♟️ 残局继续与残局挑战", fontWeight = FontWeight.Bold) },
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
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = RichCardSurface,
                contentColor = RichGoldLight,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            "未完残局 (${resumableSlots.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            maxLines = 1
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            "经典闯关 (${clearedSet.size}/${EndgameScenarios.PRESET_SCENARIOS.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            maxLines = 1
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = {
                        Text(
                            "残局工坊",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            maxLines = 1
                        )
                    }
                )
            }

            when (selectedTab) {
                0 -> {
                    UnfinishedEndgamesTab(
                        resumableSlots = resumableSlots,
                        overtimeHistoryRecords = overtimeHistoryRecords,
                        onQuickResume = { slot -> onResumeSlot(slot, null, null) },
                        onOpenCustomize = { slot -> customizingSlot = slot },
                        onResumeOverLan = onResumeSlotOverLan,
                        onCopyCode = onCopyEndgameCode,
                        onDelete = onDeleteUnfinishedOrSave,
                        onContinueHistoryOvertime = onContinueHistoryOvertime,
                        onJumpToScenarios = { selectedTab = 1 },
                        onJumpToWorkshop = { selectedTab = 2 }
                    )
                }

                1 -> {
                    PresetScenariosTab(
                        clearedScenarioIds = clearedSet,
                        onStartScenario = onStartPresetScenario
                    )
                }

                2 -> {
                    EndgameWorkshopTab(
                        onGenerateDynamic = onGenerateDynamicEndgame,
                        onPasteClipboardAndPlay = onPasteClipboardAndPlay,
                        onPlayRawCode = onPlayRawEndgameCode
                    )
                }
            }
        }
    }

    // Custom Resume Options Dialog (Extend Rounds / Switch to Endless / Change AI Difficulty)
    val targetSlot = customizingSlot
    if (targetSlot != null) {
        var extraMode by remember { mutableStateOf<Int?>(null) } // null = keep, 20 = +20 rounds, 0 = endless
        var aiDiffOverride by remember { mutableStateOf<AiDifficulty?>(null) }

        AlertDialog(
            onDismissRequest = { customizingSlot = null },
            containerColor = RichCardSurface,
            title = { Text("⚙️ 残局调参继续游戏", color = RichGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(targetSlot.title, color = RichTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)

                    Text("回合与胜负规则调整：", color = RichTextSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = extraMode == null,
                            onClick = { extraMode = null },
                            label = { Text("保持原设", fontSize = 11.5.sp) }
                        )
                        FilterChip(
                            selected = extraMode == 20,
                            onClick = { extraMode = 20 },
                            label = { Text("+20回合", fontSize = 11.5.sp) }
                        )
                        FilterChip(
                            selected = extraMode == 0,
                            onClick = { extraMode = 0 },
                            label = { Text("无限淘汰", fontSize = 11.5.sp) }
                        )
                    }

                    Text("AI 对手难度重设：", color = RichTextSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = aiDiffOverride == null,
                            onClick = { aiDiffOverride = null },
                            label = { Text("原难度", fontSize = 11.5.sp) }
                        )
                        AiDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = aiDiffOverride == diff,
                                onClick = { aiDiffOverride = diff },
                                label = { Text(diff.label.substringBefore(" ·"), fontSize = 11.5.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        customizingSlot = null
                        onResumeSlot(targetSlot, extraMode, aiDiffOverride)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) {
                    Text("应用并继续残局", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { customizingSlot = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun UnfinishedEndgamesTab(
    resumableSlots: List<SavedGameSlot>,
    overtimeHistoryRecords: List<MatchHistoryRecord>,
    onQuickResume: (SavedGameSlot) -> Unit,
    onOpenCustomize: (SavedGameSlot) -> Unit,
    onResumeOverLan: (SavedGameSlot) -> Unit,
    onCopyCode: (SavedGameSlot) -> Unit,
    onDelete: (SavedGameSlot) -> Unit,
    onContinueHistoryOvertime: (MatchHistoryRecord, Int) -> Unit,
    onJumpToScenarios: () -> Unit,
    onJumpToWorkshop: () -> Unit
) {
    if (resumableSlots.isEmpty() && overtimeHistoryRecords.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("♟️", fontSize = 42.sp)
            Text("当前暂无未完残局", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(
                "任何中途退出、开新局切换或局域网断线的对局都会自动保存在此处；您也可以直接体验经典残局闯关或一键生成高潮残局！",
                color = RichTextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onJumpToScenarios,
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) {
                    Text("去闯关经典残局", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onJumpToWorkshop) {
                    Text("随机生成残局")
                }
            }
        }
        return
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        items(resumableSlots, key = { it.id }) { slot ->
            val gs = slot.gameState
            val ownedProperties = gs.tiles.count { it.ownerId != null }
            val totalPurchasable = MonopolyBoardConfig.TILES.count { it.isPurchasable }
            val isTopRecent = slot.id == "autosave_slot"
            val timeStr = remember(slot.savedAtEpochMs) {
                SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(slot.savedAtEpochMs))
            }
            val roundText = if (gs.config.maxRounds > 0) {
                "第 ${gs.roundNumber}/${gs.config.maxRounds} 回合"
            } else {
                "第 ${gs.roundNumber} 回合 (无限淘汰)"
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isTopRecent) 1.4.dp else 1.dp,
                        color = if (isTopRecent) RichGold else Color(0xFF28476E),
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isTopRecent) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(RichGold.copy(alpha = 0.22f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text("最近残局", color = RichGoldLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Text(slot.title, color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                            }
                            Text(
                                text = "$roundText · 已开发 $ownedProperties/$totalPurchasable 地 · 奖池 ¥${gs.jackpotPool} · $timeStr",
                                color = RichTextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                        IconButton(onClick = { onDelete(slot) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "移除残局", tint = RichRuby)
                        }
                    }

                    Text(
                        text = slot.playerSummaries.joinToString("  |  "),
                        color = RichTextPrimary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onQuickResume(slot) },
                            colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black),
                            modifier = Modifier.weight(1.3f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("继续残局", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onOpenCustomize(slot) },
                            modifier = Modifier.weight(0.95f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text("调参续玩", fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onResumeOverLan(slot) },
                            modifier = Modifier.weight(0.95f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text("联机续战", color = RichCyan, fontSize = 12.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onCopyCode(slot) },
                            modifier = Modifier.weight(0.8f),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text("残局码", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        if (overtimeHistoryRecords.isNotEmpty()) {
            item {
                Text(
                    text = "🔥 已完赛回合制终局（可开启加时继续决战）",
                    color = RichEmerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(overtimeHistoryRecords, key = { "ot_${it.id}" }) { rec ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${rec.winnerAvatar} 第 ${rec.totalRounds} 回合满期局（阶段首富：${rec.winnerName}）",
                            color = RichGoldLight,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(rec.winReason, color = RichTextSecondary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { onContinueHistoryOvertime(rec, 20) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                            ) {
                                Text("🔥 加时 +20 回合继续", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                            OutlinedButton(
                                onClick = { onContinueHistoryOvertime(rec, 0) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("♾️ 转无限淘汰续战", fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetScenariosTab(
    clearedScenarioIds: Set<String>,
    onStartScenario: (String) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        items(EndgameScenarios.PRESET_SCENARIOS, key = { it.id }) { spec ->
            val isCleared = spec.id in clearedScenarioIds
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (isCleared) RichEmerald.copy(alpha = 0.7f) else RichGold.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(spec.title, color = RichGoldLight, fontWeight = FontWeight.ExtraBold, fontSize = 15.5.sp)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isCleared) RichEmerald.copy(alpha = 0.22f) else RichCardElevated)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isCleared) "✅ 已破局" else spec.tag,
                                color = if (isCleared) RichEmerald else RichCyan,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Text(
                        text = "${spec.subtitle} · 难度 " + "★".repeat(spec.difficultyStars) + "☆".repeat(5 - spec.difficultyStars),
                        color = RichGold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    Text(
                        text = "🎯 胜利目标：${spec.objectiveText}",
                        color = RichTextPrimary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(RichCardElevated)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "💡 锦囊：${spec.tacticalHint}",
                            color = RichTextSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }

                    Button(
                        onClick = { onStartScenario(spec.id) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                    ) {
                        Text(if (isCleared) "再次挑战该残局" else "⚔️ 接管残局开始挑战", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun EndgameWorkshopTab(
    onGenerateDynamic: (DynamicEndgameStage, Int, AiDifficulty) -> Unit,
    onPasteClipboardAndPlay: () -> Unit,
    onPlayRawCode: (String) -> Unit
) {
    var selectedStage by remember { mutableStateOf(DynamicEndgameStage.LATE_SKYSCRAPER) }
    var playerCount by remember { mutableIntStateOf(4) }
    var aiDifficulty by remember { mutableStateOf(AiDifficulty.HARD) }
    var rawCodeInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Dynamic Endgame Generator Card
        Card(
            colors = CardDefaults.cardColors(containerColor = RichCardSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("⚡ 随机高潮残局生成器", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "跳过前期漫长跑圈买空地阶段，由引擎真实推演生成各具垄断街区与高额奖池的中后期残局，直接接管开玩！",
                    color = RichTextSecondary,
                    fontSize = 12.sp
                )

                Text("选择残局阶段：", color = RichTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                DynamicEndgameStage.entries.forEach { st ->
                    val chosen = selectedStage == st
                    OutlinedButton(
                        onClick = { selectedStage = st },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (chosen) RichGold.copy(alpha = 0.16f) else Color.Transparent
                        )
                    ) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                            Text(
                                text = (if (chosen) "● " else "○ ") + st.label,
                                color = if (chosen) RichGoldLight else RichTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(st.description, color = RichTextSecondary, fontSize = 11.5.sp)
                        }
                    }
                }

                Text("参战总人数：$playerCount 人", color = RichTextSecondary, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 4).forEach { cnt ->
                        FilterChip(
                            selected = playerCount == cnt,
                            onClick = { playerCount = cnt },
                            label = { Text("${cnt}人残局") }
                        )
                    }
                }

                Text("AI 对手实力：", color = RichTextSecondary, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiDifficulty.entries.forEach { diff ->
                        FilterChip(
                            selected = aiDifficulty == diff,
                            onClick = { aiDifficulty = diff },
                            label = { Text(diff.label.substringBefore(" ·"), fontSize = 12.sp) }
                        )
                    }
                }

                Button(
                    onClick = { onGenerateDynamic(selectedStage, playerCount, aiDifficulty) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                ) {
                    Text("🎲 立即生成残局并进入棋盘", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
        }

        // 2. Paste Endgame Code Instant Play Card
        Card(
            colors = CardDefaults.cardColors(containerColor = RichCardSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("📋 粘贴跨机残局码直接继续游戏", color = RichCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "收到好友或其他手机复制的 DFWBAK1:... 残局码？无需繁琐中转，一键校验并直接加载上桌继续对战！",
                    color = RichTextSecondary,
                    fontSize = 12.sp
                )

                Button(
                    onClick = onPasteClipboardAndPlay,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RichCyan, contentColor = Color.Black)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("从剪贴板读取残局码并立即开玩", fontWeight = FontWeight.Bold)
                }

                OutlinedTextField(
                    value = rawCodeInput,
                    onValueChange = { rawCodeInput = it },
                    label = { Text("或手动粘贴 DFWBAK1:... 残局码") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (rawCodeInput.isNotBlank()) {
                    Button(
                        onClick = { onPlayRawCode(rawCodeInput) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                    ) {
                        Text("校验残局码并继续游戏", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
