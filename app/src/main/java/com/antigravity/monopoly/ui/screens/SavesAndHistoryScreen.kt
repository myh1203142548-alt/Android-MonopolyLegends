package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.antigravity.monopoly.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavesAndHistoryScreen(
    database: AppDatabasePayload,
    onBack: () -> Unit,
    onLoadSlot: (SavedGameSlot) -> Unit,
    onDeleteSlot: (String) -> Unit,
    onCopySingleSlotCode: (SavedGameSlot) -> Unit,
    onShareSingleSlotFile: (SavedGameSlot) -> Unit,
    onContinueHistoryOvertime: (MatchHistoryRecord) -> Unit,
    onGoToSyncCenter: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val stats = database.statistics
    val allSaves = remember(database.autoSaveGame, database.unfinishedEndgames, database.manualSaves) {
        val combined = listOfNotNull(database.autoSaveGame) + database.unfinishedEndgames + database.manualSaves
        val seen = LinkedHashSet<String>()
        combined.filter { slot ->
            val key = if (slot.id == "autosave_slot" || slot.id.startsWith("endgame_")) {
                "m_${slot.gameState.matchId}"
            } else {
                "s_${slot.id}"
            }
            seen.add(key)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("🏆 存档库与生涯战绩", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = onGoToSyncCenter) {
                        Text("跨机同步 >", color = RichEmerald, fontWeight = FontWeight.Bold)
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
            // Career Summary Dashboard
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    StatMetricItem("总场次", "${stats.totalPlayed}")
                    StatMetricItem("夺冠", "${stats.totalWins}")
                    val winRate = if (stats.totalPlayed > 0) "${(stats.totalWins * 100) / stats.totalPlayed}%" else "--"
                    StatMetricItem("胜率", winRate)
                    StatMetricItem("最高净值", "¥${stats.highestNetWorth}")
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = RichCardSurface,
                contentColor = RichGoldLight,
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("进度存档 (${allSaves.size})", fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("历史对局 (${database.matchHistory.size})", fontWeight = FontWeight.Bold) }
                )
            }

            if (selectedTab == 0) {
                if (allSaves.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无保存的对局进度，在对局中点击右上角保存即可随时跨机续玩。", color = RichTextSecondary, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        items(allSaves, key = { it.id }) { slot ->
                            val isAuto = slot.id == "autosave_slot"
                            SaveSlotCard(
                                slot = slot,
                                isAutoSave = isAuto,
                                onLoad = { onLoadSlot(slot) },
                                onCopyCode = { onCopySingleSlotCode(slot) },
                                onShareFile = { onShareSingleSlotFile(slot) },
                                onDelete = if (isAuto) null else ({ onDeleteSlot(slot.id) })
                            )
                        }
                    }
                }
            } else {
                if (database.matchHistory.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无已完赛对局记录，完成一局人机或联机对战后自动收录。", color = RichTextSecondary, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 20.dp)
                    ) {
                        items(database.matchHistory, key = { it.id }) { rec ->
                            MatchHistoryCard(
                                rec = rec,
                                onContinueOvertime = if (rec.finalEndgameState?.canContinueOvertimeEndgame == true) {
                                    { onContinueHistoryOvertime(rec) }
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMetricItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = RichGoldLight, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        Text(label, color = RichTextSecondary, fontSize = 11.5.sp)
    }
}

@Composable
private fun SaveSlotCard(
    slot: SavedGameSlot,
    isAutoSave: Boolean,
    onLoad: () -> Unit,
    onCopyCode: () -> Unit,
    onShareFile: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val timeStr = remember(slot.savedAtEpochMs) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(slot.savedAtEpochMs))
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isAutoSave) RichGold.copy(alpha = 0.6f) else Color(0xFF264469), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(slot.title, color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${slot.modeLabel} · 第 ${slot.roundNumber} 回合 · $timeStr", color = RichTextSecondary, fontSize = 11.5.sp)
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "删除存档", tint = RichRuby)
                    }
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
                    onClick = onLoad,
                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black),
                    modifier = Modifier.weight(1.1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("继续本局", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
                OutlinedButton(
                    onClick = onCopyCode,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("复制跨机码", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onShareFile,
                    modifier = Modifier.weight(0.9f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("分享文件", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MatchHistoryCard(
    rec: MatchHistoryRecord,
    onContinueOvertime: (() -> Unit)? = null
) {
    val timeStr = remember(rec.playedAtEpochMs) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(rec.playedAtEpochMs))
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${rec.winnerAvatar} 冠军：${rec.winnerName}",
                    color = if (rec.localPlayerWon) RichEmerald else RichGoldLight,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "${rec.mode.label} · ${rec.totalRounds}回合",
                    color = RichCyan,
                    fontSize = 11.5.sp
                )
            }
            Text(rec.winReason, color = RichTextSecondary, fontSize = 12.sp)
            rec.standings.forEach { st ->
                Text(
                    text = "#${st.rank} ${st.avatar}${st.name}：" +
                        if (st.isBankrupt) "破产出局" else "总净值 ¥${st.finalNetWorth}（现金¥${st.finalCash} / ${st.propertiesOwned}处房产）",
                    color = RichTextPrimary,
                    fontSize = 11.5.sp
                )
            }
            if (onContinueOvertime != null) {
                OutlinedButton(
                    onClick = onContinueOvertime,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("🔥 残局继续游戏（在此终局基础上加时 +20 回合）", color = RichEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(timeStr, color = RichTextSecondary.copy(alpha = 0.7f), fontSize = 10.5.sp)
        }
    }
}
