package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.monopoly.data.PlayerProfileAndSettings
import com.antigravity.monopoly.engine.MonopolyBoardConfig
import com.antigravity.monopoly.model.AiDifficulty
import com.antigravity.monopoly.model.TacticalCardType
import com.antigravity.monopoly.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAndRulesScreen(
    profile: PlayerProfileAndSettings,
    onBack: () -> Unit,
    onUpdateProfile: ((PlayerProfileAndSettings) -> PlayerProfileAndSettings) -> Unit
) {
    var nicknameInput by remember(profile.nickname) { mutableStateOf(profile.nickname) }
    var portInput by remember(profile.preferredLanPort) { mutableStateOf(profile.preferredLanPort.toString()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("⚙️ 个人设置与大富翁百科", fontWeight = FontWeight.Bold) },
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
            // Profile & Avatar Card
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("👤 玩家形象与偏好设置", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 16.sp)

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(MonopolyBoardConfig.AVATAR_OPTIONS) { emoji ->
                            val selected = profile.avatar == emoji
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) RichGold else RichCardElevated)
                                    .clickable {
                                        onUpdateProfile { it.copy(avatar = emoji) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 22.sp)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = nicknameInput,
                            onValueChange = { nicknameInput = it.take(16) },
                            label = { Text("玩家昵称") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f)
                        )
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { portInput = it.filter { c -> c.isDigit() } },
                            label = { Text("联机默认端口") },
                            singleLine = true,
                            modifier = Modifier.weight(0.9f)
                        )
                    }

                    Button(
                        onClick = {
                            val parsedPort = (portInput.toIntOrNull() ?: 39688).coerceIn(1025, 65534)
                            onUpdateProfile {
                                it.copy(
                                    nickname = nicknameInput.trim().ifBlank { "大富豪" },
                                    preferredLanPort = parsedPort
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("保存角色与端口设置", fontWeight = FontWeight.Bold)
                    }

                    Text("快速开局默认 AI 难度", color = RichTextSecondary, fontSize = 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = profile.defaultAiDifficulty == diff.name,
                                onClick = { onUpdateProfile { it.copy(defaultAiDifficulty = diff.name) } },
                                label = { Text(diff.label.substringBefore(" ·"), fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("游戏合成音效", color = RichTextPrimary)
                        Switch(
                            checked = profile.soundEnabled,
                            onCheckedChange = { enabled -> onUpdateProfile { it.copy(soundEnabled = enabled) } }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("触感振动反馈", color = RichTextPrimary)
                        Switch(
                            checked = profile.hapticEnabled,
                            onCheckedChange = { enabled -> onUpdateProfile { it.copy(hapticEnabled = enabled) } }
                        )
                    }
                }
            }

            // Tactical Cards Encyclopedia
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("🃏 五大战术道具卡图鉴（上限 4 张）", color = RichCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    TacticalCardType.entries.forEach { card ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(RichCardElevated)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(card.emoji, fontSize = 22.sp)
                            Column {
                                Text(card.title, color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text(card.shortDesc, color = RichTextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            // Monopoly Rules Summary
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("📖 环球大富翁核心规则", color = RichEmerald, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    val rules = listOf(
                        "1. 起点与薪资：每次经过【起点】可领取 ¥2,000 周期薪资；若刚好精准停在起点额外奖励 ¥500。",
                        "2. 购地与加盖：停在无主地皮可原价购入；再次踩中自家商业街区可加盖 1~4 星建筑，过路费成倍飙升。",
                        "3. 同色街区垄断：集齐同一颜色街区全部地产（且未抵押）后，全街区租金 +50%，且每回合可享受一次【远程加盖】特权！",
                        "4. 交通枢纽与水电：持有 1/2/3 座车站租金分别为 ¥450 / ¥1,000 / ¥2,200；集齐电力与水务集团租金提升至骰子点数 ×240。",
                        "5. 中央奖池：所有玩家缴纳的资产税、罚单与保释金全部汇入【中央奖池】，谁踩中 14 号奖池格即独揽全部累积彩金！",
                        "6. 抵押与破产清算：资金紧张时可在资产管理中拆售建筑或抵押地皮换取 50% 现金（抵押期免租，55% 赎回）；若变卖所有资产仍无法清偿债务，则破产出局！"
                    )
                    rules.forEach { line ->
                        Text(line, color = RichTextPrimary, fontSize = 12.5.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
}
