package com.antigravity.monopoly

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.antigravity.monopoly.data.SavedGameSlot
import com.antigravity.monopoly.model.AiDifficulty
import com.antigravity.monopoly.model.GameMode
import com.antigravity.monopoly.model.PlayerSetupSlot
import com.antigravity.monopoly.ui.screens.*
import com.antigravity.monopoly.ui.theme.MonopolyLegendsTheme
import com.antigravity.monopoly.ui.theme.RichCardElevated
import com.antigravity.monopoly.ui.theme.RichGoldLight
import com.antigravity.monopoly.viewmodel.AppScreen
import com.antigravity.monopoly.viewmodel.MonopolyViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: MonopolyViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MonopolyLegendsTheme {
                MonopolyAppRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun MonopolyAppRoot(viewModel: MonopolyViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val screen by viewModel.currentScreen.collectAsStateWithLifecycle()
    val database by viewModel.database.collectAsStateWithLifecycle()
    val gameState by viewModel.gameState.collectAsStateWithLifecycle()
    val lanState by viewModel.lanUiState.collectAsStateWithLifecycle()
    val directSyncState by viewModel.directSyncUiState.collectAsStateWithLifecycle()
    val isRollingDice by viewModel.isRollingDice.collectAsStateWithLifecycle()
    val roadblockTargeting by viewModel.roadblockTargetingMode.collectAsStateWithLifecycle()
    val inspectedTile by viewModel.inspectedTileIndex.collectAsStateWithLifecycle()
    val pendingPreview by viewModel.pendingImportPreview.collectAsStateWithLifecycle()
    val isCloudBusy by viewModel.isCloudSyncBusy.collectAsStateWithLifecycle()
    val quickChatBubble by viewModel.quickChatBubble.collectAsStateWithLifecycle()
    val preselectedLanSave by viewModel.preselectedLanSaveSlot.collectAsStateWithLifecycle()
    val toastMsg by viewModel.toastMessage.collectAsStateWithLifecycle()

    LaunchedEffect(toastMsg) {
        val msg = toastMsg ?: return@LaunchedEffect
        viewModel.consumeToast()
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    // SAF Export JSON Backup Launcher
    val exportSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = viewModel.generateFullPrettyJsonBackup()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(StandardCharsets.UTF_8))
                }
                viewModel.showToast("✅ 跨机备份文件已成功导出！")
            }.onFailure {
                viewModel.showToast("❌ 导出文件失败：${it.localizedMessage}")
            }
        }
    }

    // SAF Import JSON Backup Launcher
    val importSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val content = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(StandardCharsets.UTF_8)
                }.orEmpty()
                viewModel.stageImportForValidation(content)
            }.onFailure {
                viewModel.showToast("❌ 读取备份文件失败：${it.localizedMessage}")
            }
        }
    }

    fun copyToClipboard(label: String, text: String, toast: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.showToast(toast)
    }

    fun shareBackupFile(file: File, subject: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "发送跨机大富翁存档"))
        }.onFailure {
            viewModel.showToast("无法调起系统分享：${it.localizedMessage}")
        }
    }

    BackHandler(enabled = screen != AppScreen.HOME) {
        when (screen) {
            AppScreen.GAME -> viewModel.exitCurrentMatchToHome()
            AppScreen.LAN_LOBBY -> {
                viewModel.lanManager.stopAll(silent = false)
                viewModel.navigateTo(AppScreen.HOME)
            }
            else -> viewModel.navigateTo(AppScreen.HOME)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (screen) {
            AppScreen.HOME -> {
                HomeScreen(
                    database = database,
                    onQuickStartVsAi = { viewModel.quickStartVsAi() },
                    onResumeSlot = { slot -> viewModel.loadSavedGame(slot) },
                    onNavigate = { target -> viewModel.navigateTo(target) }
                )
            }

            AppScreen.SOLO_SETUP -> {
                val defDiff = runCatching { AiDifficulty.valueOf(database.profile.defaultAiDifficulty) }
                    .getOrDefault(AiDifficulty.MEDIUM)
                SoloSetupScreen(
                    defaultNickname = database.profile.nickname,
                    defaultAvatar = database.profile.avatar,
                    defaultAiDifficulty = defDiff,
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onStartMatch = { cfg, slots -> viewModel.startLocalMatch(cfg, slots) }
                )
            }

            AppScreen.ENDGAME_HUB -> {
                EndgameHubScreen(
                    database = database,
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onResumeSlot = { slot, extraRounds, aiDiff ->
                        viewModel.loadSavedGame(slot, extraRoundsMode = extraRounds, overrideAiDifficulty = aiDiff)
                    },
                    onResumeSlotOverLan = { slot -> viewModel.navigateToLanWithEndgame(slot) },
                    onCopyEndgameCode = { slot ->
                        val code = viewModel.generateSingleSaveCompactCode(slot)
                        copyToClipboard(
                            "MonopolyEndgameCode",
                            code,
                            "✅ 已复制该局残局码，发至任意手机粘贴即可继续本局！"
                        )
                    },
                    onDeleteUnfinishedOrSave = { slot ->
                        if (slot.id == "autosave_slot" || slot.id.startsWith("endgame_")) {
                            viewModel.repository.deleteUnfinishedEndgame(slot.id)
                        } else {
                            viewModel.repository.deleteManualSave(slot.id)
                        }
                        viewModel.showToast("已移除该条残局记录")
                    },
                    onContinueHistoryOvertime = { rec, extra ->
                        viewModel.continueHistoryMatchOvertime(rec, extra)
                    },
                    onStartPresetScenario = { scenarioId ->
                        viewModel.startPresetEndgameScenario(scenarioId)
                    },
                    onGenerateDynamicEndgame = { stage, count, diff ->
                        viewModel.startDynamicRandomEndgame(stage, count, diff)
                    },
                    onPasteClipboardAndPlay = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clipText.isBlank()) {
                            viewModel.showToast("剪贴板为空，请先复制 DFWBAK1:... 残局码")
                        } else {
                            viewModel.importAndImmediatelyPlayEndgameCode(clipText)
                        }
                    },
                    onPlayRawEndgameCode = { raw ->
                        viewModel.importAndImmediatelyPlayEndgameCode(raw)
                    }
                )
            }

            AppScreen.LAN_LOBBY -> {
                val allSaves = remember(database.autoSaveGame, database.unfinishedEndgames, database.manualSaves) {
                    listOfNotNull(database.autoSaveGame) + database.unfinishedEndgames + database.manualSaves
                }
                LanLobbyScreen(
                    lanState = lanState,
                    defaultNickname = database.profile.nickname,
                    savedGames = allSaves,
                    preselectedEndgame = preselectedLanSave,
                    onClearPreselectedEndgame = { viewModel.clearPreselectedLanEndgame() },
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onCreateRoom = { name -> viewModel.hostLanRoom(name) },
                    onStartScan = { viewModel.scanLanRooms() },
                    onConnectDirect = { ip, port -> viewModel.joinLanRoom(ip, port) },
                    onUpdateHostConfig = { cash, rounds, dual ->
                        viewModel.lanManager.updateHostMatchConfig(cash, rounds, dual)
                    },
                    onAddAiSeat = { diff -> viewModel.lanManager.addAiBotToLobby(diff) },
                    onRemoveSeat = { cid -> viewModel.lanManager.removeSeatFromLobby(cid) },
                    onLaunchMatch = { slot -> viewModel.hostLaunchLanMatch(slot) },
                    onLeaveLobby = { viewModel.lanManager.stopAll(silent = false) }
                )
            }

            AppScreen.GAME -> {
                val gs = gameState
                if (gs == null) {
                    viewModel.navigateTo(AppScreen.HOME)
                } else {
                    GameScreen(
                        gameState = gs,
                        canLocalAct = viewModel.canLocalUserAct(gs),
                        isRollingDice = isRollingDice,
                        roadblockTargetingMode = roadblockTargeting,
                        inspectedTileIndex = inspectedTile,
                        lanUiState = lanState,
                        quickChatBubble = quickChatBubble,
                        onCommand = { cmd -> viewModel.dispatchPlayerCommand(cmd) },
                        onTileClicked = { idx -> viewModel.inspectTile(idx) },
                        onDismissTileInspector = { viewModel.inspectTile(null) },
                        onToggleRoadblockTargeting = { en -> viewModel.toggleRoadblockTargeting(en) },
                        onSaveGame = { title -> viewModel.saveCurrentMatchManually(title) },
                        onSendQuickChat = { msg -> viewModel.sendLanQuickChat(msg) },
                        onContinueOvertime = { extraRounds -> viewModel.continueCurrentMatchOvertime(extraRounds) },
                        onPlayAgain = {
                            if (gs.config.mode == GameMode.LAN_MULTIPLAYER && lanState.isHost) {
                                viewModel.hostLaunchLanMatch(null)
                            } else {
                                val slots = gs.players.map { p ->
                                    PlayerSetupSlot(
                                        id = p.id,
                                        name = p.name,
                                        avatar = p.avatar,
                                        colorSlot = p.colorSlot,
                                        isAi = p.isAi,
                                        aiDifficulty = p.aiDifficulty
                                    )
                                }
                                viewModel.startLocalMatch(gs.config, slots)
                            }
                        },
                        onExitToHome = {
                            viewModel.exitCurrentMatchToHome()
                        }
                    )
                }
            }

            AppScreen.SAVES_AND_HISTORY -> {
                SavesAndHistoryScreen(
                    database = database,
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onLoadSlot = { slot -> viewModel.loadSavedGame(slot) },
                    onDeleteSlot = { id ->
                        if (id.startsWith("endgame_")) viewModel.repository.deleteUnfinishedEndgame(id)
                        else viewModel.repository.deleteManualSave(id)
                    },
                    onCopySingleSlotCode = { slot: SavedGameSlot ->
                        val code = viewModel.generateSingleSaveCompactCode(slot)
                        copyToClipboard(
                            "MonopolySaveCode",
                            code,
                            "✅ 已复制单局跨机残局码，可在另一台手机【残局继续】或【跨机保存中心】直接粘贴续玩！"
                        )
                    },
                    onShareSingleSlotFile = { slot: SavedGameSlot ->
                        val f = viewModel.prepareShareableBackupFile(slot)
                        shareBackupFile(f, "环球大富翁进度残局 - ${slot.title}")
                    },
                    onContinueHistoryOvertime = { rec ->
                        viewModel.continueHistoryMatchOvertime(rec, 20)
                    },
                    onGoToSyncCenter = { viewModel.navigateTo(AppScreen.SYNC_CENTER) }
                )
            }

            AppScreen.SYNC_CENTER -> {
                CrossDeviceSyncScreen(
                    database = database,
                    directSyncState = directSyncState,
                    pendingPreview = pendingPreview,
                    isCloudSyncBusy = isCloudBusy,
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onCopyFullCompactCode = {
                        val code = viewModel.generateFullCompactBackupCode()
                        copyToClipboard(
                            "MonopolyFullBackup",
                            code,
                            "✅ 已复制全量跨机迁移码 (${code.length} 字符)，发送至新设备粘贴即可恢复！"
                        )
                    },
                    onPasteAndValidateFromClipboard = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clipText.isBlank()) {
                            viewModel.showToast("剪贴板为空，请先复制 DFWBAK1:... 跨机存档码")
                        } else {
                            viewModel.stageImportForValidation(clipText)
                        }
                    },
                    onValidateManualInput = { raw -> viewModel.stageImportForValidation(raw) },
                    onExportJsonFile = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportSafLauncher.launch("monopoly_backup_$stamp.json")
                    },
                    onImportJsonFile = {
                        importSafLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                    },
                    onShareFullBackupFile = {
                        val f = viewModel.prepareShareableBackupFile(null)
                        shareBackupFile(f, "环球大富翁全量跨机存档包")
                    },
                    onStartLanReceiver = { viewModel.startLanSyncReceiver() },
                    onStartLanScanner = { viewModel.startLanSyncScanner() },
                    onStopLanSync = { viewModel.lanDirectSyncManager.stopAll() },
                    onPushBackupOverLan = { ip, port -> viewModel.pushFullBackupOverLan(ip, port) },
                    onSaveCloudConfig = { url, user, pass -> viewModel.updateCloudConfig(url, user, pass) },
                    onCloudUpload = { viewModel.uploadBackupToCloud() },
                    onCloudDownload = { viewModel.pullBackupFromCloud() },
                    onConfirmRestore = { mode -> viewModel.confirmImportRestore(mode) },
                    onDismissPreview = { viewModel.dismissImportPreview() }
                )
            }

            AppScreen.SETTINGS_AND_RULES -> {
                SettingsAndRulesScreen(
                    profile = database.profile,
                    onBack = { viewModel.navigateTo(AppScreen.HOME) },
                    onUpdateProfile = { transform ->
                        viewModel.repository.updateProfile(transform)
                        viewModel.showToast("设置已更新")
                    }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = RichCardElevated,
                contentColor = RichGoldLight
            )
        }
    }
}
