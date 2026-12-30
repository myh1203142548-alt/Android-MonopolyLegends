package com.antigravity.monopoly.data

import com.antigravity.monopoly.lan.LanNetworkUtils
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.*
import java.nio.charset.StandardCharsets

/**
 * Provides two real-time network cross-device sync mechanisms on top of File & Clipboard codes:
 * 1. WebDAV / HTTP Cloud Sync (compatible with Jianguoyun WebDAV, Nextcloud, Alist, or any HTTP PUT/GET endpoint)
 * 2. Zero-Server LAN Direct Device-to-Device Sync (one-tap discovery & push across Wi-Fi / Hotspot)
 */
object WebDavCloudSync {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000

    suspend fun uploadBackup(
        endpointUrl: String,
        username: String,
        password: String,
        backupJson: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = normalizeEndpointUrl(endpointUrl)
            val bytes = backupJson.toByteArray(StandardCharsets.UTF_8)
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setFixedLengthStreamingMode(bytes.size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                applyBasicAuthIfPresent(this, username, password)
            }
            try {
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = runCatching {
                        conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.readText()?.take(160)
                    }.getOrNull().orEmpty()
                    throw IllegalStateException("云端返回 HTTP $code ${errBody.ifBlank { conn.responseMessage ?: "" }}".trim())
                }
                "云端同步上传成功 (HTTP $code，${bytes.size / 1024} KB)"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadBackup(
        endpointUrl: String,
        username: String,
        password: String
    ): Result<BackupPreviewInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = normalizeEndpointUrl(endpointUrl)
            val conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json, text/plain, */*")
                applyBasicAuthIfPresent(this, username, password)
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException(
                        if (code == 404) "云端尚未存在该存档文件 (HTTP 404)，请先在源设备上执行一次上传"
                        else if (code == 401 || code == 403) "云端认证失败 (HTTP $code)，请检查用户名与应用密码"
                        else "云端拉取失败 (HTTP $code)"
                    )
                }
                val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                BackupCodec.decodeAndValidate(body).getOrThrow()
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun normalizeEndpointUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            "请输入以 https:// 或 http:// 开头的 WebDAV 或云同步文件完整地址"
        }
        // If user pasted a directory URL ending with '/', append default backup filename automatically
        return if (trimmed.endsWith("/")) "${trimmed}monopoly_legends_backup.json" else trimmed
    }

    private fun applyBasicAuthIfPresent(conn: HttpURLConnection, username: String, password: String) {
        if (username.isNotBlank() || password.isNotBlank()) {
            val raw = "$username:$password".toByteArray(StandardCharsets.UTF_8)
            val token = BackupCodec.PureBase64.encode(raw)
            conn.setRequestProperty("Authorization", "Basic $token")
        }
    }
}

data class DiscoveredSyncPeer(
    val deviceName: String,
    val nickname: String,
    val ip: String,
    val tcpPort: Int,
    val lastSeenMs: Long
)

data class LanDirectSyncUiState(
    val isReceiving: Boolean = false,
    val isScanningPeers: Boolean = false,
    val boundPort: Int = LanDirectSyncManager.DEFAULT_SYNC_TCP_PORT,
    val localIps: List<String> = emptyList(),
    val discoveredPeers: List<DiscoveredSyncPeer> = emptyList(),
    val statusMessage: String = "可在同一 Wi-Fi / 热点下两台手机直接点对点推送存档与战绩",
    val incomingPreview: BackupPreviewInfo? = null
)

private data class SyncUdpBeacon(
    val magic: String = "DFW_LAN_SYNC_V1",
    val type: String = "READY",
    val deviceName: String = "",
    val nickname: String = "",
    val tcpPort: Int = LanDirectSyncManager.DEFAULT_SYNC_TCP_PORT
)

/**
 * Peer-to-peer LAN Direct Sync manager for zero-configuration cross-device save & history transfer.
 */
class LanDirectSyncManager(
    private val udpPort: Int = DEFAULT_SYNC_UDP_PORT
) {
    companion object {
        const val DEFAULT_SYNC_TCP_PORT = 39690
        const val DEFAULT_SYNC_UDP_PORT = 39691
    }

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(
        LanDirectSyncUiState(localIps = LanNetworkUtils.getActiveLanInterfaces().map { it.ipAddress })
    )
    val uiState: StateFlow<LanDirectSyncUiState> = _uiState.asStateFlow()

    private var receiverJob: Job? = null
    private var scannerJob: Job? = null
    @Volatile
    private var serverSocket: ServerSocket? = null

    fun refreshLocalIps() {
        _uiState.update {
            it.copy(localIps = LanNetworkUtils.getActiveLanInterfaces().map { info -> info.ipAddress })
        }
    }

    fun clearIncomingPreview() {
        _uiState.update { it.copy(incomingPreview = null) }
    }

    /**
     * Starts listening for an incoming cross-device backup push on TCP + broadcasting readiness on UDP.
     */
    fun startReceiverMode(deviceLabel: String, nickname: String) {
        stopAll()
        receiverJob = scope.launch {
            var udpSock: DatagramSocket? = null
            try {
                val srv = try {
                    ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(DEFAULT_SYNC_TCP_PORT))
                    }
                } catch (_: Exception) {
                    ServerSocket(0)
                }
                serverSocket = srv
                val actualPort = srv.localPort
                val ips = LanNetworkUtils.getActiveLanInterfaces().map { it.ipAddress }

                _uiState.update {
                    it.copy(
                        isReceiving = true,
                        boundPort = actualPort,
                        localIps = ips,
                        statusMessage = "正在等待另一台手机发送存档… (${ips.firstOrNull() ?: "本机"}:$actualPort)"
                    )
                }

                // Broadcast readiness beacon every 1.2s
                val beaconJob = launch {
                    udpSock = runCatching {
                        DatagramSocket().apply { broadcast = true }
                    }.getOrNull()
                    val payload = gson.toJson(
                        SyncUdpBeacon(
                            type = "READY",
                            deviceName = deviceLabel,
                            nickname = nickname,
                            tcpPort = actualPort
                        )
                    ).toByteArray(StandardCharsets.UTF_8)
                    while (isActive) {
                        for (target in LanNetworkUtils.getBroadcastTargets()) {
                            runCatching {
                                udpSock?.send(DatagramPacket(payload, payload.size, target, udpPort))
                            }
                        }
                        delay(1_200L)
                    }
                }

                while (isActive && !srv.isClosed) {
                    val client = srv.accept()
                    client.soTimeout = 10_000
                    client.use { sock ->
                        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                        val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8))
                        val compactLine = reader.readLine().orEmpty()
                        val validated = BackupCodec.decodeAndValidate(compactLine)
                        if (validated.isSuccess) {
                            writer.write("ACK_OK")
                            writer.newLine()
                            writer.flush()
                            _uiState.update {
                                it.copy(
                                    incomingPreview = validated.getOrNull(),
                                    statusMessage = "已收到来自 ${sock.inetAddress?.hostAddress ?: "局域网设备"} 的跨机存档，请确认恢复方式！"
                                )
                            }
                        } else {
                            writer.write("ERR:${validated.exceptionOrNull()?.message ?: "校验失败"}")
                            writer.newLine()
                            writer.flush()
                        }
                    }
                }
                beaconJob.cancel()
            } catch (e: Exception) {
                if (isActive) {
                    _uiState.update {
                        it.copy(isReceiving = false, statusMessage = "接收已停止: ${e.localizedMessage ?: ""}")
                    }
                }
            } finally {
                runCatching { udpSock?.close() }
                runCatching { serverSocket?.close() }
            }
        }
    }

    /**
     * Scans for nearby devices that have turned on Receiver Mode.
     */
    fun startScanningReceivers() {
        stopAll()
        scannerJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 700
                    bind(InetSocketAddress(udpPort))
                }
                _uiState.update {
                    it.copy(
                        isScanningPeers = true,
                        discoveredPeers = emptyList(),
                        statusMessage = "正在搜索开启了【接收跨机存档】的局域网设备…"
                    )
                }
                val buf = ByteArray(1024)
                while (isActive) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        sock.receive(pkt)
                        val str = String(pkt.data, pkt.offset, pkt.length, StandardCharsets.UTF_8)
                        val beacon = runCatching { gson.fromJson(str, SyncUdpBeacon::class.java) }.getOrNull()
                        if (beacon != null && beacon.magic == "DFW_LAN_SYNC_V1" && beacon.type == "READY") {
                            val ip = pkt.address?.hostAddress ?: continue
                            val peer = DiscoveredSyncPeer(
                                deviceName = beacon.deviceName.ifBlank { "安卓设备" },
                                nickname = beacon.nickname.ifBlank { "大富豪" },
                                ip = ip,
                                tcpPort = beacon.tcpPort,
                                lastSeenMs = System.currentTimeMillis()
                            )
                            _uiState.update { st ->
                                val others = st.discoveredPeers.filterNot { it.ip == ip && it.tcpPort == beacon.tcpPort }
                                st.copy(discoveredPeers = (others + peer).sortedByDescending { it.lastSeenMs })
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                    }
                    // Prune stale > 5s
                    val cutoff = System.currentTimeMillis() - 5_000L
                    _uiState.update { st ->
                        st.copy(discoveredPeers = st.discoveredPeers.filter { it.lastSeenMs >= cutoff })
                    }
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningPeers = false,
                        statusMessage = "自动发现受限，可直接输入接收端 IP 与端口一键推送"
                    )
                }
            } finally {
                runCatching { sock?.close() }
            }
        }
    }

    /**
     * Pushes a compact checksummed backup string directly to `targetIp:targetPort`.
     */
    suspend fun pushBackupToPeer(
        targetIp: String,
        targetPort: Int,
        compactBackupCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanIp = targetIp.trim()
            require(cleanIp.isNotEmpty()) { "请输入接收设备的 IP 地址" }
            Socket().use { socket ->
                socket.connect(InetSocketAddress(cleanIp, targetPort), 5_000)
                socket.soTimeout = 10_000
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                writer.write(compactBackupCode)
                writer.newLine()
                writer.flush()
                val reply = reader.readLine().orEmpty()
                require(reply == "ACK_OK") {
                    "对方设备校验未通过: ${reply.removePrefix("ERR:")}"
                }
                "已成功推送跨机存档至 $cleanIp:$targetPort！请在接收设备上点击确认合并。"
            }
        }
    }

    fun stopAll() {
        receiverJob?.cancel()
        scannerJob?.cancel()
        receiverJob = null
        scannerJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _uiState.update {
            it.copy(
                isReceiving = false,
                isScanningPeers = false,
                statusMessage = "局域网直传待命"
            )
        }
    }
}
