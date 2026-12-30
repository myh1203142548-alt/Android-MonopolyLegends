package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import com.antigravity.monopoly.data.SavedGameSlot
import com.antigravity.monopoly.lan.LanConnectionState
import com.antigravity.monopoly.lan.LanConstants
import com.antigravity.monopoly.lan.LanLobbyUiState
import com.antigravity.monopoly.model.AiDifficulty
import com.antigravity.monopoly.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanLobbyScreen(
    lanState: LanLobbyUiState,
    defaultNickname: String,
    savedGames: List<SavedGameSlot>,
    preselectedEndgame: SavedGameSlot? = null,
    onClearPreselectedEndgame: () -> Unit = {},
    onBack: () -> Unit,
    onCreateRoom: (String) -> Unit,
    onStartScan: () -> Unit,
    onConnectDirect: (String, Int) -> Unit,
    onUpdateHostConfig: (Int?, Int?, Boolean?) -> Unit,
    onAddAiSeat: (AiDifficulty) -> Unit,
    onRemoveSeat: (String) -> Unit,
    onLaunchMatch: (SavedGameSlot?) -> Unit,
    onLeaveLobby: () -> Unit
) {
    var roomNameInput by remember { mutableStateOf("${defaultNickname}的大富翁房") }
    var manualIpInput by remember { mutableStateOf("") }
    var manualPortInput by remember { mutableStateOf(LanConstants.DEFAULT_TCP_PORT.toString()) }
    var showLoadSaveDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("🌐 局域网联机大厅 (2~4人)", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (lanState.state != LanConnectionState.IDLE) onLeaveLobby()
                        onBack()
                    }) {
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
            // Local Network IP Card
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("本机局域网 / 热点地址", color = RichCyan, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    val ipText = if (lanState.localInterfaces.isEmpty()) {
                        "未检测到活跃 Wi-Fi 或热点 IPv4，请确认已连接同一路由器或开启手机个人热点"
                    } else {
                        lanState.localInterfaces.joinToString("  |  ") { "${it.interfaceName}: ${it.ipAddress}" }
                    }
                    Text(ipText, color = RichTextPrimary, fontSize = 12.5.sp)
                    Text("状态：${lanState.statusText}", color = RichTextSecondary, fontSize = 12.sp)
                    if (lanState.errorText != null) {
                        Text("⚠️ ${lanState.errorText}", color = RichRuby, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (preselectedEndgame != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1A3654)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.2.dp, RichGold, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("♟️ 已挂载待续残局：${preselectedEndgame.title}", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text("创建房间后点击【开启此残局联机续战】，即可带好友直接接管该残局！", color = RichTextSecondary, fontSize = 11.5.sp)
                        }
                        IconButton(onClick = onClearPreselectedEndgame) {
                            Icon(Icons.Default.Close, contentDescription = "取消挂载", tint = RichTextSecondary)
                        }
                    }
                }
            }

            when (lanState.state) {
                LanConnectionState.HOSTING_LOBBY, LanConnectionState.GUEST_IN_LOBBY -> {
                    // Active Room Waiting Lobby (Host or Guest)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.2.dp, RichGold, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "房间：${lanState.roomName} (${lanState.seats.size}/4)",
                                        color = RichGoldLight,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (lanState.isHost) {
                                        val hostIp = lanState.localInterfaces.firstOrNull()?.ipAddress ?: "本机IP"
                                        Text(
                                            text = "直连地址：$hostIp : ${lanState.boundTcpPort}",
                                            color = RichCyan,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                OutlinedButton(onClick = onLeaveLobby) {
                                    Text(if (lanState.isHost) "解散" else "退出", color = RichRuby)
                                }
                            }

                            // Seats list (up to 4)
                            lanState.seats.forEach { seat ->
                                val sColor = PlayerSlotColors[seat.colorSlot % PlayerSlotColors.size]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(RichCardElevated)
                                        .border(1.dp, sColor.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(sColor),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(seat.avatar, fontSize = 17.sp)
                                        }
                                        Column {
                                            Text(
                                                text = seat.name + when {
                                                    seat.isHost -> " (房主)"
                                                    seat.isAi -> " (${seat.aiDifficulty.label.substringBefore(" ·")})"
                                                    else -> " (联机玩家)"
                                                },
                                                color = RichTextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = if (seat.clientId == lanState.localClientId) "本机席位" else "已就绪",
                                                color = RichEmerald,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    if (lanState.isHost && !seat.isHost) {
                                        IconButton(onClick = { onRemoveSeat(seat.clientId) }) {
                                            Icon(Icons.Default.Close, contentDescription = "移除", tint = RichRuby)
                                        }
                                    }
                                }
                            }

                            // Host-only controls: Add AI Filler & Match Rules & Start
                            if (lanState.isHost) {
                                if (lanState.seats.size < 4) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { onAddAiSeat(AiDifficulty.MEDIUM) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("+ 标准AI补位", fontSize = 12.sp)
                                        }
                                        OutlinedButton(
                                            onClick = { onAddAiSeat(AiDifficulty.HARD) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("+ 大亨AI补位", color = RichGoldLight, fontSize = 12.sp)
                                        }
                                    }
                                }

                                HorizontalDivider(color = Color(0xFF28476E))
                                Text("开局资金与回合规则", color = RichTextSecondary, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(10000, 15000, 25000).forEach { cash ->
                                        FilterChip(
                                            selected = lanState.startingCash == cash,
                                            onClick = { onUpdateHostConfig(cash, null, null) },
                                            label = { Text("¥$cash", fontSize = 11.5.sp) }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(30, 40, 60, 0).forEach { r ->
                                        FilterChip(
                                            selected = lanState.maxRounds == r,
                                            onClick = { onUpdateHostConfig(null, r, null) },
                                            label = { Text(if (r == 0) "无限淘汰" else "${r}回合", fontSize = 11.5.sp) }
                                        )
                                    }
                                }

                                if (preselectedEndgame != null) {
                                    Button(
                                        onClick = { onLaunchMatch(preselectedEndgame) },
                                        modifier = Modifier.fillMaxWidth().height(50.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                                    ) {
                                        Text(
                                            text = "♟️ 开启挂载残局联机续战 (${preselectedEndgame.title.take(12)})",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Button(
                                    onClick = { onLaunchMatch(null) },
                                    enabled = lanState.seats.size >= 2,
                                    modifier = Modifier.fillMaxWidth().height(50.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                                ) {
                                    Text(
                                        text = if (lanState.seats.size >= 2) "🚀 开启全新联机对局 (${lanState.seats.size}人)"
                                        else "等待好友加入或添加 AI 补位…",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.sp
                                    )
                                }

                                if (savedGames.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { showLoadSaveDialog = true },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("从本机/跨机存档载入联机续玩 (${savedGames.size})")
                                    }
                                }
                            } else {
                                Text(
                                    text = "规则：起始资金 ¥${lanState.startingCash} · " +
                                        (if (lanState.maxRounds == 0) "无限淘汰" else "${lanState.maxRounds} 回合决胜") +
                                        " · 请等待房主点击开始游戏…",
                                    color = RichGoldLight,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }
                }

                else -> {
                    // Create Room Card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("🏠 创建局域网房间（我是房主）", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            OutlinedTextField(
                                value = roomNameInput,
                                onValueChange = { roomNameInput = it },
                                label = { Text("房间名称") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { onCreateRoom(roomNameInput) },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                            ) {
                                Text("创建房间并广播信号", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Auto Scan & Join Room Card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("📡 自动扫描附近房间", color = RichCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Button(
                                    onClick = onStartScan,
                                    colors = ButtonDefaults.buttonColors(containerColor = RichCyan, contentColor = Color.Black)
                                ) {
                                    Text(
                                        if (lanState.state == LanConnectionState.SCANNING) "重新扫描" else "扫描房间",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            if (lanState.discoveredRooms.isEmpty()) {
                                Text(
                                    text = if (lanState.state == LanConnectionState.SCANNING) "正在监听同一 Wi-Fi / 热点下的房间广播…"
                                    else "点击【扫描房间】自动搜索，或使用下方 IP 地址直连。",
                                    color = RichTextSecondary,
                                    fontSize = 12.5.sp
                                )
                            } else {
                                lanState.discoveredRooms.forEach { room ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(RichCardElevated)
                                            .clickable { onConnectDirect(room.hostIp, room.tcpPort) }
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                "${room.hostAvatar} ${room.roomName} (${room.currentPlayers}/${room.maxPlayers})",
                                                color = RichTextPrimary,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "房主：${room.hostName} · ${room.hostIp}:${room.tcpPort} · 起始¥${room.startingCash}",
                                                color = RichTextSecondary,
                                                fontSize = 11.5.sp
                                            )
                                        }
                                        Button(onClick = { onConnectDirect(room.hostIp, room.tcpPort) }) {
                                            Text("加入")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Direct IP Fallback Card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("🔗 输入房主 IP 直连加入", color = RichTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = manualIpInput,
                                    onValueChange = { manualIpInput = it },
                                    label = { Text("房主 IP 地址") },
                                    placeholder = { Text("192.168.43.1") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1.7f)
                                )
                                OutlinedTextField(
                                    value = manualPortInput,
                                    onValueChange = { manualPortInput = it.filter { c -> c.isDigit() } },
                                    label = { Text("端口") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.9f)
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    val port = manualPortInput.toIntOrNull() ?: LanConstants.DEFAULT_TCP_PORT
                                    onConnectDirect(manualIpInput, port)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("直接连接进入房间", color = RichCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLoadSaveDialog) {
        AlertDialog(
            onDismissRequest = { showLoadSaveDialog = false },
            containerColor = RichCardSurface,
            title = { Text("选择存档开启局域网续玩", color = RichGoldLight, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedGames.take(8).forEach { slot ->
                        OutlinedButton(
                            onClick = {
                                showLoadSaveDialog = false
                                onLaunchMatch(slot)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${slot.title} (第${slot.roundNumber}回合)", color = RichTextPrimary, fontSize = 12.5.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLoadSaveDialog = false }) { Text("取消") }
            }
        )
    }
}
