package com.antigravity.monopoly.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.monopoly.data.*
import com.antigravity.monopoly.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrossDeviceSyncScreen(
    database: AppDatabasePayload,
    directSyncState: LanDirectSyncUiState,
    pendingPreview: BackupPreviewInfo?,
    isCloudSyncBusy: Boolean,
    onBack: () -> Unit,
    onCopyFullCompactCode: () -> Unit,
    onPasteAndValidateFromClipboard: () -> Unit,
    onValidateManualInput: (String) -> Unit,
    onExportJsonFile: () -> Unit,
    onImportJsonFile: () -> Unit,
    onShareFullBackupFile: () -> Unit,
    onStartLanReceiver: () -> Unit,
    onStartLanScanner: () -> Unit,
    onStopLanSync: () -> Unit,
    onPushBackupOverLan: (String, Int) -> Unit,
    onSaveCloudConfig: (String, String, String) -> Unit,
    onCloudUpload: () -> Unit,
    onCloudDownload: () -> Unit,
    onConfirmRestore: (RestoreMode) -> Unit,
    onDismissPreview: () -> Unit
) {
    val profile = database.profile
    var pastedCodeInput by remember { mutableStateOf("") }
    var targetLanIp by remember { mutableStateOf("") }
    var targetLanPort by remember { mutableStateOf(LanDirectSyncManager.DEFAULT_SYNC_TCP_PORT.toString()) }

    var cloudUrl by remember(profile.cloudEndpointUrl) { mutableStateOf(profile.cloudEndpointUrl) }
    var cloudUser by remember(profile.cloudUsername) { mutableStateOf(profile.cloudUsername) }
    var cloudPass by remember(profile.cloudAppPassword) { mutableStateOf(profile.cloudAppPassword) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("☁️ 游戏记录跨机保存中心", fontWeight = FontWeight.Bold) },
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
            // Current Local Data Summary Banner
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF13334C)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("📦 本机待同步数据概览（含 SHA-256 完整性保护）", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    val autoTxt = if (database.autoSaveGame != null) "含自动存档" else "无自动存档"
                    Text(
                        text = "角色：${profile.avatar}${profile.nickname} · 手动存档 ${database.manualSaves.size} 个 ($autoTxt) · 历史战绩 ${database.matchHistory.size} 场",
                        color = RichTextPrimary,
                        fontSize = 12.5.sp
                    )
                }
            }

            // Channel 1: Compact Migration Code (`DFWBAK1:...`)
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("🔑 方式一：压缩跨机迁移码（免文件最快迁移）", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                    Text(
                        "将全部游戏进度与生涯战绩压缩为 DFWBAK1 加密校验码，通过微信/QQ/备忘录发至新手机粘贴即可一键恢复。",
                        color = RichTextSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onCopyFullCompactCode,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("复制全量迁移码", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                        OutlinedButton(
                            onClick = onPasteAndValidateFromClipboard,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("从剪贴板导入", fontSize = 12.5.sp)
                        }
                    }
                    OutlinedTextField(
                        value = pastedCodeInput,
                        onValueChange = { pastedCodeInput = it },
                        label = { Text("或在此粘贴 DFWBAK1:... 跨机存档码 / JSON") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (pastedCodeInput.isNotBlank()) {
                        Button(
                            onClick = { onValidateManualInput(pastedCodeInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("校验并预览导入数据")
                        }
                    }
                }
            }

            // Channel 2: File SAF Export/Import & System Share
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("📁 方式二：存档文件导出 / 导入 / 系统分享", color = RichEmerald, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                    Text(
                        "导出标准 .json 跨机备份包到手机存储或网盘，也可直接调用安卓系统分享发送给其他设备。",
                        color = RichTextSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onShareFullBackupFile,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                        ) {
                            Text("系统分享", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onExportJsonFile,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Text("导出文件", fontSize = 12.5.sp, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onImportJsonFile,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Text("导入文件", fontSize = 12.5.sp, maxLines = 1)
                        }
                    }
                }
            }

            // Channel 3: LAN Direct Device-to-Device One-Tap Sync
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("⚡ 方式三：局域网双机一键直传（免服务器秒同步）", color = RichCyan, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                    Text(
                        "新旧两台安卓手机连接同一 Wi-Fi 或个人热点：新手机点【开启本机接收】，旧手机点【扫描并推送】即可秒级同步全部记录！",
                        color = RichTextSecondary,
                        fontSize = 12.sp
                    )
                    Text("状态：${directSyncState.statusMessage}", color = RichGoldLight, fontSize = 12.sp)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (directSyncState.isReceiving) onStopLanSync() else onStartLanReceiver()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (directSyncState.isReceiving) RichRuby else RichCyan,
                                contentColor = if (directSyncState.isReceiving) Color.White else Color.Black
                            )
                        ) {
                            Text(
                                if (directSyncState.isReceiving) "停止接收模式" else "📥 新机：开启接收",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (directSyncState.isScanningPeers) onStopLanSync() else onStartLanScanner()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (directSyncState.isScanningPeers) "停止搜索" else "📡 旧机：搜索接收端",
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (directSyncState.discoveredPeers.isNotEmpty()) {
                        directSyncState.discoveredPeers.forEach { peer ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(RichCardElevated)
                                    .clickable { onPushBackupOverLan(peer.ip, peer.tcpPort) }
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("📱 ${peer.deviceName} (${peer.nickname})", color = RichTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("${peer.ip}:${peer.tcpPort}", color = RichTextSecondary, fontSize = 11.5.sp)
                                }
                                Button(onClick = { onPushBackupOverLan(peer.ip, peer.tcpPort) }) {
                                    Text("一键推送")
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = targetLanIp,
                            onValueChange = { targetLanIp = it },
                            label = { Text("接收机 IP") },
                            singleLine = true,
                            modifier = Modifier.weight(1.5f)
                        )
                        OutlinedTextField(
                            value = targetLanPort,
                            onValueChange = { targetLanPort = it.filter { c -> c.isDigit() } },
                            label = { Text("端口") },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                        Button(
                            onClick = {
                                val p = targetLanPort.toIntOrNull() ?: LanDirectSyncManager.DEFAULT_SYNC_TCP_PORT
                                onPushBackupOverLan(targetLanIp, p)
                            },
                            modifier = Modifier.weight(0.95f)
                        ) {
                            Text("直传", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Channel 4: WebDAV / HTTP Cloud Cross-Network Sync
            Card(
                colors = CardDefaults.cardColors(containerColor = RichCardSurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("🌐 方式四：WebDAV / HTTP 云端跨网同步（异地跨机）", color = RichGoldLight, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                    Text(
                        "支持坚果云 WebDAV、Nextcloud、Alist 或自建 HTTP PUT/GET 地址（应用密码仅保存在本机，不会随分享外泄）。",
                        color = RichTextSecondary,
                        fontSize = 12.sp
                    )
                    if (profile.lastCloudSyncEpochMs != null) {
                        val syncTime = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                            .format(Date(profile.lastCloudSyncEpochMs))
                        Text("最近一次云端同步：$syncTime", color = RichEmerald, fontSize = 11.5.sp)
                    }
                    OutlinedTextField(
                        value = cloudUrl,
                        onValueChange = { cloudUrl = it },
                        label = { Text("WebDAV 文件或目录 URL (如 https://dav.jianguoyun.com/dav/)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = cloudUser,
                            onValueChange = { cloudUser = it },
                            label = { Text("账号 (选填)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = cloudPass,
                            onValueChange = { cloudPass = it },
                            label = { Text("应用密码 (选填)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onSaveCloudConfig(cloudUrl, cloudUser, cloudPass) },
                            modifier = Modifier.weight(0.85f)
                        ) {
                            Text("保存配置", fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                onSaveCloudConfig(cloudUrl, cloudUser, cloudPass)
                                onCloudUpload()
                            },
                            enabled = !isCloudSyncBusy,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = RichGold, contentColor = Color.Black)
                        ) {
                            Text(if (isCloudSyncBusy) "同步中…" else "☁️ 上传云端", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                onSaveCloudConfig(cloudUrl, cloudUser, cloudPass)
                                onCloudDownload()
                            },
                            enabled = !isCloudSyncBusy,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                        ) {
                            Text("☁️ 拉取恢复", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    // Checksum Verified Restore Confirmation Dialog
    if (pendingPreview != null) {
        val exportTime = remember(pendingPreview.createdAtEpochMs) {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(pendingPreview.createdAtEpochMs))
        }
        AlertDialog(
            onDismissRequest = onDismissPreview,
            containerColor = RichCardSurface,
            title = {
                Text("✅ 跨机存档 SHA-256 校验通过", color = RichEmerald, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("来源设备：${pendingPreview.deviceLabel}", color = RichTextPrimary, fontSize = 13.sp)
                    Text("角色昵称：${pendingPreview.nickname}", color = RichTextPrimary, fontSize = 13.sp)
                    Text("导出时间：$exportTime", color = RichTextSecondary, fontSize = 12.5.sp)
                    Text(
                        text = if (pendingPreview.isSingleSaveExport) {
                            "类型：单局残局/进度导出 (${pendingPreview.manualSaveCount} 个存档)"
                        } else {
                            "包含内容：手动存档 ${pendingPreview.manualSaveCount} 个" +
                                (if (pendingPreview.unfinishedEndgameCount > 0) " + 未完残局 ${pendingPreview.unfinishedEndgameCount} 局" else "") +
                                (if (pendingPreview.hasAutoSave) " + 最近残局 1 局" else "") +
                                " · 历史对局 ${pendingPreview.matchHistoryCount} 场" +
                                (if (pendingPreview.clearedScenarioCount > 0) " · 残局闯关 ${pendingPreview.clearedScenarioCount} 关" else "")
                        },
                        color = RichGoldLight,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    HorizontalDivider(color = Color(0xFF28476E), modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        "请选择恢复策略（推荐使用【智能合并】，不会丢失本机已有其他存档与历史战绩）：",
                        color = RichTextSecondary,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmRestore(RestoreMode.MERGE) },
                    colors = ButtonDefaults.buttonColors(containerColor = RichEmerald, contentColor = Color.White)
                ) {
                    Text("智能合并（推荐）", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!pendingPreview.isSingleSaveExport) {
                        OutlinedButton(onClick = { onConfirmRestore(RestoreMode.OVERWRITE) }) {
                            Text("全量覆盖", color = RichRuby)
                        }
                    }
                    TextButton(onClick = onDismissPreview) {
                        Text("取消")
                    }
                }
            }
        )
    }
}
