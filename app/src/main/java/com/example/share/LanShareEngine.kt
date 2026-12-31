package com.example.share

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.model.ManagedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.atomic.AtomicReference

data class LanPeer(
    val name: String,
    val ip: String,
    val port: Int,
    val lastSeenMs: Long
)

data class ShareTransferRecord(
    val fileName: String,
    val sizeBytes: Long,
    val savedPath: String,
    val incoming: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class TransferPhase {
    IDLE,
    CONNECTING,
    SENDING,
    RECEIVING,
    DONE,
    ERROR
}

data class LanShareUiState(
    val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
    val localIp: String = "",
    val listenPort: Int = LanShareEngine.TCP_PORT,
    val httpPort: Int = LanShareEngine.HTTP_PORT,
    val senderShareUrl: String = "",
    val publishedCount: Int = 0,
    val isServerRunning: Boolean = false,
    val isHotspotActive: Boolean = false,
    val hotspotSsid: String = "",
    val hotspotPassword: String = "",
    val hotspotError: String? = null,
    val peers: List<LanPeer> = emptyList(),
    val phase: TransferPhase = TransferPhase.IDLE,
    val currentFileName: String = "",
    val fileIndex: Int = 0,
    val totalFiles: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val speedMBps: Float = 0f,
    val speedMbps: Float = 0f,
    val etaSeconds: Long = 0L,
    val statusMessage: String = "Ready on Wi-Fi or Hotspot",
    val errorMessage: String? = null,
    val history: List<ShareTransferRecord> = emptyList()
)

/**
 * High-speed peer-to-peer Wi-Fi / LocalOnlyHotspot file transfer engine:
 * - Same-Wi-Fi UDP auto-discovery beacon (port 47821)
 * - Direct Android LocalOnlyHotspot creation (API 26+)
 * - Chunk-framed TCP push server (port 47822, NANTEZ_SHARE_V2 with V1 fallback)
 *   with per-file ACK, fresh size resolution, atomic .part rename & async indexing
 * - Built-in HTTP/1.1 sender QR/link pull server (port 47823) so any receiver or browser
 *   can scan the sender's QR code or enter the address to download ALL files at 50+ Mbps
 * - High-performance WifiLock + PARTIAL_WAKE_LOCK + 512 KB buffers + 1 MB TCP windows
 */
class LanShareEngine(
    private val context: Context,
    private val onFileReceived: suspend (File) -> Unit
) {
    companion object {
        const val DISCOVERY_PORT = 47821
        const val TCP_PORT = 47822
        const val HTTP_PORT = 47823
        private const val BUFFER_BYTES = 512 * 1024
        private const val SOCKET_BUFFER_BYTES = 1024 * 1024
        private const val PROTOCOL_V1 = "NANTEZ_SHARE_V1"
        private const val PROTOCOL_V2 = "NANTEZ_SHARE_V2"
        private const val PEER_STALE_MS = 8_000L
        private const val MAX_FILE_NAME_LEN = 180
        private const val SOCKET_TIMEOUT_MS = 60_000

        /** Normalizes user-entered sender addresses like "192.168.43.1", "192.168.43.1:47823", or full http URLs. */
        internal fun normalizeSenderBaseUrl(rawInput: String): String {
            var s = rawInput.trim()
            if (s.isBlank()) return ""
            if (s.startsWith("nantez://", ignoreCase = true)) {
                s = "http://" + s.substringAfter("://")
            }
            if (!s.startsWith("http://", ignoreCase = true) && !s.startsWith("https://", ignoreCase = true)) {
                s = "http://$s"
            }
            val parsed = runCatching { URL(s) }.getOrNull() ?: return ""
            val host = parsed.host?.trim().orEmpty()
            if (host.isBlank()) return ""
            val port = if (parsed.port > 0) parsed.port else HTTP_PORT
            return "http://$host:$port"
        }

        internal fun sanitizeFileName(raw: String): String {
            val stripped = raw
                .replace('\\', '/')
                .substringAfterLast('/')
                .replace("..", "_")
                .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
                .trim()
                .trimStart('.')
            return stripped.ifBlank { "received_${System.currentTimeMillis()}" }.take(MAX_FILE_NAME_LEN)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(LanShareUiState())
    val state: StateFlow<LanShareUiState> = _state.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var httpServerSocket: ServerSocket? = null
    private var httpServerJob: Job? = null
    private var discoveryListenJob: Job? = null
    private var discoveryBroadcastJob: Job? = null
    private var activeTransferJob: Job? = null
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private val peerMap = LinkedHashMap<String, LanPeer>()

    private data class PublishedFile(
        val file: ManagedFile,
        val safeName: String,
        val sizeBytes: Long,
        val mimeType: String
    )

    private val publishedRef = AtomicReference<List<PublishedFile>>(emptyList())

    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null

    fun start() {
        if (_state.value.isServerRunning) return
        val ip = resolveLocalIpv4()
        val shareUrl = buildShareUrl(ip, publishedRef.get().size)
        _state.update {
            it.copy(
                localIp = ip,
                senderShareUrl = shareUrl,
                isServerRunning = true,
                statusMessage = if (ip.isNotBlank()) "Ready on $ip" else "Connect to Wi-Fi or start Hotspot"
            )
        }
        startTcpServer()
        startHttpSenderServer()
        startUdpListener()
        startUdpBroadcaster()
    }

    fun stop() {
        activeTransferJob?.cancel()
        activeTransferJob = null
        discoveryBroadcastJob?.cancel()
        discoveryListenJob?.cancel()
        serverJob?.cancel()
        httpServerJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { httpServerSocket?.close() }
        httpServerSocket = null
        stopHotspot()
        releaseTransferLocks()
        _state.update { it.copy(isServerRunning = false) }
    }

    fun release() {
        stop()
        scope.cancel()
    }

    /** Updates the files offered by the sender's QR code / HTTP address server. */
    fun publishOutgoingFiles(files: List<ManagedFile>) {
        scope.launch {
            val resolved = files.mapNotNull { mf ->
                val len = resolveFreshFileLength(mf)
                if (len < 0L) null
                else PublishedFile(
                    file = mf,
                    safeName = sanitizeFileName(mf.name),
                    sizeBytes = len,
                    mimeType = mf.mimeType.ifBlank { "application/octet-stream" }
                )
            }
            publishedRef.set(resolved)
            val ip = resolveLocalIpv4()
            _state.update {
                it.copy(
                    localIp = ip,
                    publishedCount = resolved.size,
                    senderShareUrl = buildShareUrl(ip, resolved.size)
                )
            }
        }
    }

    fun refreshLocalIp() {
        val ip = resolveLocalIpv4()
        val count = publishedRef.get().size
        _state.update {
            it.copy(
                localIp = ip,
                senderShareUrl = buildShareUrl(ip, count),
                statusMessage = if (ip.isNotBlank()) "Ready on $ip" else "Connect both phones to the same Wi-Fi or start Hotspot"
            )
        }
    }

    fun cancelTransfer() {
        activeTransferJob?.cancel()
        activeTransferJob = null
        releaseTransferLocks()
        _state.update {
            it.copy(
                phase = TransferPhase.IDLE,
                currentFileName = "",
                speedMBps = 0f,
                speedMbps = 0f,
                etaSeconds = 0L,
                statusMessage = "Transfer cancelled"
            )
        }
    }

    private fun buildShareUrl(ip: String, fileCount: Int): String {
        return if (ip.isNotBlank() && fileCount > 0) "http://$ip:$HTTP_PORT" else ""
    }

    private fun acquireTransferLocks() {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiLock == null && wm != null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "nantez:HighSpeedShare").apply {
                    setReferenceCounted(false)
                }
            }
            wifiLock?.let { if (!it.isHeld) it.acquire() }
        }
        runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (wakeLock == null && pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nantez:ShareWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.let { if (!it.isHeld) it.acquire(30 * 60 * 1000L) }
        }
    }

    private fun releaseTransferLocks() {
        runCatching { wifiLock?.let { if (it.isHeld) it.release() } }
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
    }

    private fun tuneSocket(socket: Socket) {
        runCatching { socket.tcpNoDelay = true }
        runCatching { socket.keepAlive = true }
        runCatching { socket.trafficClass = 0x10 } // Low delay / max throughput
        runCatching { socket.sendBufferSize = SOCKET_BUFFER_BYTES }
        runCatching { socket.receiveBufferSize = SOCKET_BUFFER_BYTES }
        runCatching { socket.soTimeout = SOCKET_TIMEOUT_MS }
    }

    fun startHotspot() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            _state.update { it.copy(hotspotError = "Hotspot creation requires Android 8.0 or newer.") }
            return
        }
        if (hotspotReservation != null) return
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: run {
                _state.update { it.copy(hotspotError = "Wi-Fi service unavailable on this device.") }
                return
            }
        val requiredPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(context, requiredPerm) != PackageManager.PERMISSION_GRANTED) {
            _state.update { it.copy(hotspotError = "Grant Nearby Wi-Fi / Location permission to create a hotspot.") }
            return
        }
        _state.update { it.copy(hotspotError = null, statusMessage = "Starting Wi-Fi hotspot…") }
        try {
            wifiManager.startLocalOnlyHotspot(
                object : WifiManager.LocalOnlyHotspotCallback() {
                    override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                        hotspotReservation = reservation
                        val creds = extractHotspotCredentials(reservation)
                        scope.launch {
                            // Give Android SoftAP interface a brief moment to acquire its IPv4 address
                            var ip = resolveLocalIpv4()
                            var tries = 0
                            while (ip.isBlank() && tries < 6) {
                                delay(350L)
                                ip = resolveLocalIpv4()
                                tries++
                            }
                            val shareUrl = buildShareUrl(ip, publishedRef.get().size)
                            _state.update {
                                it.copy(
                                    isHotspotActive = true,
                                    hotspotSsid = creds.first,
                                    hotspotPassword = creds.second,
                                    hotspotError = null,
                                    localIp = ip,
                                    senderShareUrl = shareUrl,
                                    statusMessage = if (creds.first.isNotBlank()) "Hotspot ready: ${creds.first}" else "Hotspot active"
                                )
                            }
                        }
                    }

                    override fun onStopped() {
                        hotspotReservation = null
                        val ip = resolveLocalIpv4()
                        _state.update {
                            it.copy(
                                isHotspotActive = false,
                                hotspotSsid = "",
                                hotspotPassword = "",
                                localIp = ip,
                                senderShareUrl = buildShareUrl(ip, publishedRef.get().size)
                            )
                        }
                    }

                    override fun onFailed(reason: Int) {
                        hotspotReservation = null
                        val msg = when (reason) {
                            ERROR_NO_CHANNEL -> "No Wi-Fi channel available right now."
                            ERROR_GENERIC -> "Could not start hotspot. Turn off existing hotspot and try again."
                            ERROR_INCOMPATIBLE_MODE -> "Turn off VPN/tethering mode and try again."
                            ERROR_TETHERING_DISALLOWED -> "Hotspot is disabled by device policy."
                            else -> "Hotspot failed (code $reason)."
                        }
                        _state.update { it.copy(isHotspotActive = false, hotspotError = msg) }
                    }
                },
                Handler(Looper.getMainLooper())
            )
        } catch (err: SecurityException) {
            _state.update {
                it.copy(
                    isHotspotActive = false,
                    hotspotError = err.message ?: "Permission denied for starting hotspot."
                )
            }
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    isHotspotActive = false,
                    hotspotError = err.message ?: "Unable to start hotspot on this device."
                )
            }
        }
    }

    fun stopHotspot() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { hotspotReservation?.close() }
        }
        hotspotReservation = null
        val ip = resolveLocalIpv4()
        _state.update {
            it.copy(
                isHotspotActive = false,
                hotspotSsid = "",
                hotspotPassword = "",
                hotspotError = null,
                localIp = ip,
                senderShareUrl = buildShareUrl(ip, publishedRef.get().size)
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun extractHotspotCredentials(
        reservation: WifiManager.LocalOnlyHotspotReservation?
    ): Pair<String, String> {
        if (reservation == null) return "" to ""
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cfg = reservation.softApConfiguration
            cfg.ssid.orEmpty() to cfg.passphrase.orEmpty()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val cfg = reservation.wifiConfiguration
            cfg?.SSID?.removeSurrounding("\"").orEmpty() to cfg?.preSharedKey?.removeSurrounding("\"").orEmpty()
        } else {
            "" to ""
        }
    }

    // -------------------------------------------------------------------------
    // TCP Push Server (port 47822): accepts NANTEZ_SHARE_V2 (chunk-framed) & V1
    // -------------------------------------------------------------------------

    private fun startTcpServer() {
        serverJob = scope.launch {
            runCatching {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    receiveBufferSize = SOCKET_BUFFER_BYTES
                    bind(InetSocketAddress(TCP_PORT), 16)
                }
                serverSocket = ss
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    // Handle each incoming client on its own coroutine so accept() never stalls
                    launch { handleIncomingClient(client) }
                }
            }.onFailure { err ->
                if (err !is CancellationException) {
                    _state.update {
                        it.copy(
                            isServerRunning = false,
                            errorMessage = "Receiver socket error: ${err.message}"
                        )
                    }
                }
            }
        }
    }

    private suspend fun handleIncomingClient(socket: Socket) {
        acquireTransferLocks()
        socket.use { sock ->
            tuneSocket(sock)
            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), BUFFER_BYTES))
            val output = DataOutputStream(sock.getOutputStream())
            val receiveDir = getReceiveDirectory()
            val receivedBatch = ArrayList<ShareTransferRecord>()
            var activePartFile: File? = null
            try {
                val headerText = input.readUTF()
                val header = JSONObject(headerText)
                val magic = header.optString("magic")
                val isV2 = magic == PROTOCOL_V2
                if (!isV2 && magic != PROTOCOL_V1) {
                    throw IllegalStateException("Unsupported sender protocol")
                }
                val fileCount = header.optInt("count", 0).coerceIn(0, 5000)
                val totalBatchBytes = header.optLong("totalBytes", 0L).coerceAtLeast(0L)
                if (fileCount == 0) return

                var batchTransferred = 0L
                val startWall = SystemClock.elapsedRealtime()
                val buf = ByteArray(BUFFER_BYTES)

                for (i in 0 until fileCount) {
                    val rawName = input.readUTF()
                    val declaredSize = input.readLong().coerceAtLeast(0L)
                    val safeName = sanitizeFileName(rawName)
                    val target = uniqueDestinationFile(receiveDir, safeName)

                    // Anti-path-traversal verification
                    val baseCanonical = receiveDir.canonicalPath
                    if (!target.canonicalPath.startsWith(baseCanonical + File.separator)) {
                        throw SecurityException("Rejected unsafe filename: $rawName")
                    }

                    val partFile = File(receiveDir, ".${target.name}.part")
                    activePartFile = partFile

                    _state.update {
                        it.copy(
                            phase = TransferPhase.RECEIVING,
                            currentFileName = target.name,
                            fileIndex = i + 1,
                            totalFiles = fileCount,
                            bytesTransferred = batchTransferred,
                            totalBytes = totalBatchBytes,
                            errorMessage = null,
                            statusMessage = "Receiving ${i + 1}/$fileCount: ${target.name}"
                        )
                    }

                    var lastUiUpdate = 0L
                    var writtenForFile = 0L
                    var skippedBySender = false

                    FileOutputStream(partFile).use { fos ->
                        if (isV2) {
                            while (true) {
                                val chunkLen = input.readInt()
                                if (chunkLen == 0) break
                                if (chunkLen < 0) {
                                    skippedBySender = true
                                    break
                                }
                                if (chunkLen > BUFFER_BYTES * 2) {
                                    throw IllegalStateException("Invalid chunk length received")
                                }
                                var chunkRem = chunkLen
                                while (chunkRem > 0) {
                                    val toRead = minOf(buf.size, chunkRem)
                                    val n = input.read(buf, 0, toRead)
                                    if (n <= 0) throw IllegalStateException("Connection dropped while receiving ${target.name}")
                                    fos.write(buf, 0, n)
                                    chunkRem -= n
                                    writtenForFile += n
                                    batchTransferred += n
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastUiUpdate >= 120L) {
                                        lastUiUpdate = now
                                        publishTransferMetrics(batchTransferred, totalBatchBytes, startWall)
                                    }
                                }
                            }
                        } else {
                            var remaining = declaredSize
                            while (remaining > 0L) {
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val n = input.read(buf, 0, toRead)
                                if (n <= 0) throw IllegalStateException("Connection dropped while receiving ${target.name}")
                                fos.write(buf, 0, n)
                                remaining -= n
                                writtenForFile += n
                                batchTransferred += n
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastUiUpdate >= 120L) {
                                    lastUiUpdate = now
                                    publishTransferMetrics(batchTransferred, totalBatchBytes, startWall)
                                }
                            }
                        }
                        fos.flush()
                    }

                    if (skippedBySender) {
                        runCatching { partFile.delete() }
                        activePartFile = null
                        if (isV2) {
                            output.writeByte(0)
                            output.flush()
                        }
                        continue
                    }

                    val moved = partFile.renameTo(target)
                    val finalFile = if (moved) target else partFile
                    activePartFile = null

                    // Index asynchronously so the TCP window stays completely saturated at 50+ Mbps
                    scope.launch { runCatching { onFileReceived(finalFile) } }

                    receivedBatch.add(
                        ShareTransferRecord(
                            fileName = finalFile.name,
                            sizeBytes = writtenForFile,
                            savedPath = finalFile.absolutePath,
                            incoming = true
                        )
                    )

                    if (isV2) {
                        output.writeByte(1) // Per-file ACK
                        output.flush()
                    }
                }

                output.writeUTF("OK")
                output.flush()

                _state.update { prev ->
                    prev.copy(
                        phase = TransferPhase.DONE,
                        bytesTransferred = maxOf(batchTransferred, totalBatchBytes),
                        etaSeconds = 0L,
                        statusMessage = "Received ${receivedBatch.size} file(s) in NantezReceived",
                        errorMessage = null,
                        history = (receivedBatch.reversed() + prev.history).take(60)
                    )
                }
            } catch (t: Throwable) {
                activePartFile?.let { runCatching { it.delete() } }
                if (t !is CancellationException) {
                    _state.update { prev ->
                        prev.copy(
                            phase = if (receivedBatch.isNotEmpty() && prev.phase == TransferPhase.RECEIVING) {
                                TransferPhase.ERROR
                            } else TransferPhase.ERROR,
                            errorMessage = "${t.message ?: "Receive failed"} (${receivedBatch.size} saved)",
                            statusMessage = "Receive interrupted",
                            history = if (receivedBatch.isNotEmpty()) {
                                (receivedBatch.reversed() + prev.history).take(60)
                            } else prev.history
                        )
                    }
                }
            } finally {
                releaseTransferLocks()
            }
        }
    }

    // -------------------------------------------------------------------------
    // HTTP/1.1 Sender Pull Server (port 47823) — powers QR Code & Enter Address
    // -------------------------------------------------------------------------

    private fun startHttpSenderServer() {
        httpServerJob = scope.launch {
            runCatching {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    receiveBufferSize = SOCKET_BUFFER_BYTES
                    bind(InetSocketAddress(HTTP_PORT), 24)
                }
                httpServerSocket = ss
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    launch { handleHttpRequest(client) }
                }
            }
        }
    }

    private fun handleHttpRequest(socket: Socket) {
        socket.use { sock ->
            tuneSocket(sock)
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            val rawOut = sock.getOutputStream()
            val requestLine = runCatching { reader.readLine() }.getOrNull() ?: return
            // Drain HTTP request headers
            while (true) {
                val line = runCatching { reader.readLine() }.getOrNull() ?: break
                if (line.isEmpty()) break
            }
            val parts = requestLine.split(" ")
            val path = parts.getOrNull(1)?.substringBefore('?').orEmpty()
            val items = publishedRef.get()

            when {
                path == "/manifest.json" -> {
                    val arr = JSONArray()
                    items.forEachIndexed { idx, pf ->
                        arr.put(
                            JSONObject().apply {
                                put("index", idx)
                                put("name", pf.safeName)
                                put("sizeBytes", pf.sizeBytes)
                                put("mimeType", pf.mimeType)
                            }
                        )
                    }
                    val body = JSONObject().apply {
                        put("magic", PROTOCOL_V2)
                        put("sender", _state.value.deviceName)
                        put("count", items.size)
                        put("totalBytes", items.sumOf { it.sizeBytes })
                        put("files", arr)
                    }.toString().toByteArray(Charsets.UTF_8)
                    writeHttpResponse(rawOut, "200 OK", "application/json; charset=utf-8", body)
                }

                path.startsWith("/file/") -> {
                    val idxStr = path.removePrefix("/file/").substringBefore('/')
                    val idx = idxStr.toIntOrNull()
                    val pf = if (idx != null) items.getOrNull(idx) else null
                    if (pf == null) {
                        writeHttpResponse(rawOut, "404 Not Found", "text/plain", "File not found".toByteArray())
                        return
                    }
                    val freshSize = resolveFreshFileLength(pf.file)
                    val stream = openManagedFileInputStream(pf.file)
                    if (freshSize < 0L || stream == null) {
                        writeHttpResponse(rawOut, "404 Not Found", "text/plain", "File unavailable".toByteArray())
                        return
                    }
                    acquireTransferLocks()
                    try {
                        val encodedName = URLEncoder.encode(pf.safeName, "UTF-8").replace("+", "%20")
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: ${pf.mimeType}\r\n")
                            append("Content-Length: $freshSize\r\n")
                            append("Content-Disposition: attachment; filename=\"${pf.safeName.replace("\"", "_")}\"; filename*=UTF-8''$encodedName\r\n")
                            append("Connection: close\r\n\r\n")
                        }.toByteArray(Charsets.UTF_8)
                        rawOut.write(headers)
                        val buf = ByteArray(BUFFER_BYTES)
                        stream.use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                rawOut.write(buf, 0, read)
                            }
                        }
                        rawOut.flush()
                    } catch (_: Throwable) {
                        // Client disconnected early
                    } finally {
                        releaseTransferLocks()
                    }
                }

                else -> {
                    val html = buildSenderHtmlPage(items).toByteArray(Charsets.UTF_8)
                    writeHttpResponse(rawOut, "200 OK", "text/html; charset=utf-8", html)
                }
            }
        }
    }

    private fun writeHttpResponse(
        out: java.io.OutputStream,
        status: String,
        contentType: String,
        body: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        runCatching {
            out.write(header)
            out.write(body)
            out.flush()
        }
    }

    private fun buildSenderHtmlPage(items: List<PublishedFile>): String {
        val rows = if (items.isEmpty()) {
            "<p style='color:#bbb;'>No files selected on sender yet. Select files and refresh.</p>"
        } else {
            items.mapIndexed { idx, pf ->
                val esc = pf.safeName
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                val sizeMb = String.format(java.util.Locale.US, "%.2f MB", pf.sizeBytes / (1024.0 * 1024.0))
                "<div style='display:flex;justify-content:space-between;align-items:center;background:#1f1930;padding:12px 14px;border-radius:12px;margin:8px 0;'>" +
                    "<div style='overflow:hidden;text-overflow:ellipsis;white-space:nowrap;padding-right:10px;'>" +
                    "<div style='font-weight:600;color:#fff;'>$esc</div>" +
                    "<div style='font-size:12px;color:#b8acd6;'>$sizeMb</div></div>" +
                    "<a href='/file/$idx' style='background:#7b5cff;color:#fff;text-decoration:none;padding:8px 14px;border-radius:8px;font-weight:600;font-size:13px;'>Download</a>" +
                    "</div>"
            }.joinToString("")
        }
        return "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<title>NANTEZFILES Share</title></head>" +
            "<body style='background:#120d1f;color:#fff;font-family:sans-serif;padding:18px;max-width:560px;margin:auto;'>" +
            "<h2 style='color:#cbb2ff;margin:0 0 6px;'>NANTEZFILES Direct Share</h2>" +
            "<p style='color:#b8acd6;font-size:13px;margin:0 0 16px;'>${items.size} file(s) ready from ${_state.value.deviceName}</p>" +
            "$rows</body></html>"
    }

    /**
     * Connects to a sender's QR/HTTP address (e.g. "192.168.43.1:47823" or "http://192.168.43.1:47823")
     * and downloads ALL published files directly into Downloads/NantezReceived at high speed.
     */
    fun pullFilesFromSender(rawAddress: String) {
        val baseUrl = normalizeSenderBaseUrl(rawAddress)
        if (baseUrl.isBlank()) {
            _state.update { it.copy(phase = TransferPhase.ERROR, errorMessage = "Enter a valid sender IP or address (e.g. 192.168.43.1:47823)") }
            return
        }
        activeTransferJob?.cancel()
        activeTransferJob = scope.launch {
            acquireTransferLocks()
            val receivedBatch = ArrayList<ShareTransferRecord>()
            var activePartFile: File? = null
            try {
                _state.update {
                    it.copy(
                        phase = TransferPhase.CONNECTING,
                        fileIndex = 0,
                        totalFiles = 0,
                        bytesTransferred = 0L,
                        totalBytes = 0L,
                        speedMBps = 0f,
                        speedMbps = 0f,
                        etaSeconds = 0L,
                        errorMessage = null,
                        statusMessage = "Connecting to $baseUrl…"
                    )
                }

                val manifestConn = (URL("$baseUrl/manifest.json").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    useCaches = false
                    requestMethod = "GET"
                }
                val manifestText = manifestConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                manifestConn.disconnect()

                val manifest = JSONObject(manifestText)
                val filesArr = manifest.optJSONArray("files") ?: JSONArray()
                val totalCount = filesArr.length()
                if (totalCount == 0) {
                    _state.update {
                        it.copy(
                            phase = TransferPhase.ERROR,
                            errorMessage = "Sender has no files selected to share."
                        )
                    }
                    return@launch
                }
                val totalBatchBytes = manifest.optLong("totalBytes", 0L).coerceAtLeast(0L)
                val receiveDir = getReceiveDirectory()
                val baseCanonical = receiveDir.canonicalPath
                val startWall = SystemClock.elapsedRealtime()
                var batchTransferred = 0L
                val buf = ByteArray(BUFFER_BYTES)

                for (i in 0 until totalCount) {
                    if (!isActive) throw CancellationException()
                    val obj = filesArr.getJSONObject(i)
                    val idx = obj.optInt("index", i)
                    val safeName = sanitizeFileName(obj.optString("name", "file_$idx"))
                    val target = uniqueDestinationFile(receiveDir, safeName)
                    if (!target.canonicalPath.startsWith(baseCanonical + File.separator)) continue
                    val partFile = File(receiveDir, ".${target.name}.part")
                    activePartFile = partFile

                    _state.update {
                        it.copy(
                            phase = TransferPhase.RECEIVING,
                            currentFileName = target.name,
                            fileIndex = i + 1,
                            totalFiles = totalCount,
                            bytesTransferred = batchTransferred,
                            totalBytes = totalBatchBytes,
                            statusMessage = "Downloading ${i + 1}/$totalCount: ${target.name}"
                        )
                    }

                    val conn = (URL("$baseUrl/file/$idx").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 12_000
                        readTimeout = SOCKET_TIMEOUT_MS
                        useCaches = false
                        requestMethod = "GET"
                    }
                    var fileBytes = 0L
                    var lastUiUpdate = 0L
                    try {
                        conn.inputStream.use { rawIn ->
                            FileOutputStream(partFile).use { fos ->
                                while (isActive) {
                                    val n = rawIn.read(buf)
                                    if (n <= 0) break
                                    fos.write(buf, 0, n)
                                    fileBytes += n
                                    batchTransferred += n
                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastUiUpdate >= 120L) {
                                        lastUiUpdate = now
                                        publishTransferMetrics(batchTransferred, totalBatchBytes, startWall)
                                    }
                                }
                                fos.flush()
                            }
                        }
                    } finally {
                        runCatching { conn.disconnect() }
                    }

                    val moved = partFile.renameTo(target)
                    val finalFile = if (moved) target else partFile
                    activePartFile = null
                    scope.launch { runCatching { onFileReceived(finalFile) } }

                    receivedBatch.add(
                        ShareTransferRecord(
                            fileName = finalFile.name,
                            sizeBytes = fileBytes,
                            savedPath = finalFile.absolutePath,
                            incoming = true
                        )
                    )
                }

                _state.update { prev ->
                    prev.copy(
                        phase = TransferPhase.DONE,
                        bytesTransferred = maxOf(batchTransferred, totalBatchBytes),
                        etaSeconds = 0L,
                        statusMessage = "Downloaded ${receivedBatch.size} file(s) to NantezReceived",
                        errorMessage = null,
                        history = (receivedBatch.reversed() + prev.history).take(60)
                    )
                }
            } catch (t: Throwable) {
                activePartFile?.let { runCatching { it.delete() } }
                if (t is CancellationException) throw t
                _state.update { prev ->
                    prev.copy(
                        phase = TransferPhase.ERROR,
                        errorMessage = "${t.message ?: "Download failed"} (${receivedBatch.size} saved)",
                        statusMessage = "Download failed",
                        history = if (receivedBatch.isNotEmpty()) {
                            (receivedBatch.reversed() + prev.history).take(60)
                        } else prev.history
                    )
                }
            } finally {
                releaseTransferLocks()
            }
        }
    }

    // -------------------------------------------------------------------------
    // TCP Push Sender (port 47822) — NANTEZ_SHARE_V2 chunk-framed streaming
    // -------------------------------------------------------------------------

    fun sendFilesToPeer(
        hostIp: String,
        port: Int = TCP_PORT,
        files: List<ManagedFile>
    ) {
        val cleanIp = hostIp.trim().substringBefore(':').trim()
        if (cleanIp.isBlank() || files.isEmpty()) return
        activeTransferJob?.cancel()
        activeTransferJob = scope.launch {
            acquireTransferLocks()
            val sentRecords = ArrayList<ShareTransferRecord>()
            var skippedCount = 0
            try {
                val resolvedItems = files.mapNotNull { mf ->
                    val length = resolveFreshFileLength(mf)
                    if (length >= 0L) mf to length else null
                }
                if (resolvedItems.isEmpty()) {
                    _state.update { it.copy(phase = TransferPhase.ERROR, errorMessage = "Selected files could not be read.") }
                    return@launch
                }
                val totalBatchBytes = resolvedItems.sumOf { it.second }
                _state.update {
                    it.copy(
                        phase = TransferPhase.CONNECTING,
                        totalFiles = resolvedItems.size,
                        fileIndex = 0,
                        bytesTransferred = 0L,
                        totalBytes = totalBatchBytes,
                        speedMBps = 0f,
                        speedMbps = 0f,
                        etaSeconds = 0L,
                        errorMessage = null,
                        statusMessage = "Connecting to $cleanIp:$port…"
                    )
                }

                Socket().use { socket ->
                    tuneSocket(socket)
                    socket.connect(InetSocketAddress(cleanIp, port), 10_000)

                    val output = DataOutputStream(socket.getOutputStream())
                    val input = DataInputStream(socket.getInputStream())

                    val header = JSONObject().apply {
                        put("magic", PROTOCOL_V2)
                        put("sender", _state.value.deviceName)
                        put("count", resolvedItems.size)
                        put("totalBytes", totalBatchBytes)
                    }
                    output.writeUTF(header.toString())
                    output.flush()

                    val startWall = SystemClock.elapsedRealtime()
                    var batchTransferred = 0L
                    val buf = ByteArray(BUFFER_BYTES)

                    resolvedItems.forEachIndexed { idx, (mf, sizeBytes) ->
                        if (!isActive) throw CancellationException()
                        _state.update {
                            it.copy(
                                phase = TransferPhase.SENDING,
                                currentFileName = mf.name,
                                fileIndex = idx + 1,
                                bytesTransferred = batchTransferred,
                                statusMessage = "Sending ${idx + 1}/${resolvedItems.size}: ${mf.name}"
                            )
                        }
                        output.writeUTF(sanitizeFileName(mf.name))
                        output.writeLong(sizeBytes)

                        val stream = openManagedFileInputStream(mf)
                        if (stream == null) {
                            output.writeInt(-1) // Signal skip cleanly without breaking socket
                            output.flush()
                            runCatching { input.readByte() }
                            skippedCount++
                            return@forEachIndexed
                        }

                        var lastUiUpdate = 0L
                        var copied = 0L
                        stream.use { raw ->
                            while (true) {
                                if (!isActive) throw CancellationException()
                                val read = raw.read(buf)
                                if (read <= 0) break
                                output.writeInt(read)
                                output.write(buf, 0, read)
                                copied += read
                                batchTransferred += read
                                val now = SystemClock.elapsedRealtime()
                                if (now - lastUiUpdate >= 120L) {
                                    lastUiUpdate = now
                                    publishTransferMetrics(batchTransferred, totalBatchBytes, startWall)
                                }
                            }
                        }
                        output.writeInt(0) // End-of-file marker
                        output.flush()

                        // Wait for receiver per-file ACK so multi-file batches stay perfectly synchronized
                        val ack = runCatching { input.readByte().toInt() }.getOrDefault(1)
                        if (ack == 1) {
                            sentRecords.add(
                                ShareTransferRecord(
                                    fileName = mf.name,
                                    sizeBytes = copied,
                                    savedPath = mf.id,
                                    incoming = false
                                )
                            )
                        } else {
                            skippedCount++
                        }
                    }

                    output.flush()
                    runCatching { input.readUTF() }

                    val summary = if (skippedCount > 0) {
                        "Sent ${sentRecords.size} file(s), $skippedCount skipped"
                    } else {
                        "Sent all ${sentRecords.size} file(s) to $cleanIp"
                    }
                    _state.update { prev ->
                        prev.copy(
                            phase = TransferPhase.DONE,
                            bytesTransferred = maxOf(batchTransferred, totalBatchBytes),
                            etaSeconds = 0L,
                            statusMessage = summary,
                            errorMessage = null,
                            history = (sentRecords.reversed() + prev.history).take(60)
                        )
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update {
                    it.copy(
                        phase = TransferPhase.ERROR,
                        errorMessage = "${t.message ?: "Failed to send to $cleanIp:$port"} (${sentRecords.size} sent)",
                        statusMessage = "Send failed"
                    )
                }
            } finally {
                releaseTransferLocks()
            }
        }
    }

    private fun publishTransferMetrics(
        transferredBytes: Long,
        totalBatchBytes: Long,
        startWallMs: Long
    ) {
        val now = SystemClock.elapsedRealtime()
        val elapsedSec = ((now - startWallMs).coerceAtLeast(1L)) / 1000.0
        val speedBps = transferredBytes / elapsedSec
        val speedMB = (speedBps / (1024.0 * 1024.0)).toFloat()
        val speedMbps = (speedBps * 8.0 / 1_000_000.0).toFloat()
        val eta = if (speedBps > 1.0 && totalBatchBytes > transferredBytes) {
            ((totalBatchBytes - transferredBytes) / speedBps).toLong()
        } else 0L
        _state.update {
            it.copy(
                bytesTransferred = transferredBytes,
                speedMBps = speedMB,
                speedMbps = speedMbps,
                etaSeconds = eta
            )
        }
    }

    // -------------------------------------------------------------------------
    // UDP Auto-Discovery Beacon (port 47821)
    // -------------------------------------------------------------------------

    private fun startUdpListener() {
        discoveryListenJob = scope.launch {
            runCatching {
                DatagramSocket(null).use { sock ->
                    sock.reuseAddress = true
                    sock.broadcast = true
                    sock.soTimeout = 1_500
                    sock.bind(InetSocketAddress(DISCOVERY_PORT))
                    val buffer = ByteArray(1024)
                    while (isActive) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            sock.receive(packet)
                            val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            val json = JSONObject(msg)
                            val magic = json.optString("magic")
                            if (magic == PROTOCOL_V2 || magic == PROTOCOL_V1) {
                                val senderIp = packet.address.hostAddress.orEmpty()
                                val myIp = resolveLocalIpv4()
                                if (senderIp.isNotBlank() && senderIp != myIp) {
                                    val peerName = json.optString("name", "Android Device").take(40)
                                    val peerPort = json.optInt("port", TCP_PORT).coerceIn(1024, 65535)
                                    synchronized(peerMap) {
                                        peerMap[senderIp] = LanPeer(peerName, senderIp, peerPort, SystemClock.elapsedRealtime())
                                        pruneStalePeersLocked()
                                        _state.update {
                                            it.copy(
                                                peers = peerMap.values.toList(),
                                                localIp = myIp,
                                                senderShareUrl = buildShareUrl(myIp, publishedRef.get().size)
                                            )
                                        }
                                    }
                                }
                            }
                        } catch (_: SocketTimeoutException) {
                            synchronized(peerMap) {
                                if (pruneStalePeersLocked()) {
                                    _state.update { it.copy(peers = peerMap.values.toList()) }
                                }
                            }
                        } catch (_: Throwable) {
                            // Ignore malformed beacon packets
                        }
                    }
                }
            }
        }
    }

    private fun startUdpBroadcaster() {
        discoveryBroadcastJob = scope.launch {
            runCatching {
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    while (isActive) {
                        val ip = resolveLocalIpv4()
                        if (ip.isNotBlank()) {
                            if (_state.value.localIp != ip) {
                                _state.update {
                                    it.copy(
                                        localIp = ip,
                                        senderShareUrl = buildShareUrl(ip, publishedRef.get().size)
                                    )
                                }
                            }
                            val payload = JSONObject().apply {
                                put("magic", PROTOCOL_V2)
                                put("name", _state.value.deviceName)
                                put("port", TCP_PORT)
                                put("httpPort", HTTP_PORT)
                            }.toString().toByteArray(Charsets.UTF_8)
                            runCatching {
                                sock.send(DatagramPacket(payload, payload.size, InetAddress.getByName("255.255.255.255"), DISCOVERY_PORT))
                            }
                            val dot = ip.lastIndexOf('.')
                            if (dot > 0) {
                                val subnetBcast = ip.substring(0, dot + 1) + "255"
                                runCatching {
                                    sock.send(DatagramPacket(payload, payload.size, InetAddress.getByName(subnetBcast), DISCOVERY_PORT))
                                }
                            }
                        }
                        delay(1_400L)
                    }
                }
            }
        }
    }

    private fun pruneStalePeersLocked(): Boolean {
        val now = SystemClock.elapsedRealtime()
        val before = peerMap.size
        val it = peerMap.entries.iterator()
        while (it.hasNext()) {
            if (now - it.next().value.lastSeenMs > PEER_STALE_MS) it.remove()
        }
        return peerMap.size != before
    }

    private fun resolveLocalIpv4(): String {
        return runCatching {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            var fallback = ""
            for (nif in interfaces) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in Collections.list(nif.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress.orEmpty()
                        val nifName = nif.name.lowercase()
                        if (nifName.contains("wlan") || nifName.contains("ap") || nifName.contains("softap")) {
                            return ip
                        }
                        if (fallback.isEmpty()) fallback = ip
                    }
                }
            }
            fallback
        }.getOrDefault("")
    }

    private fun getReceiveDirectory(): File {
        val root = runCatching {
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()
        val candidate = if (root != null && (root.exists() || root.mkdirs())) {
            File(root, "NantezReceived")
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "NantezReceived")
        }
        return candidate.apply { mkdirs() }
    }

    private fun uniqueDestinationFile(dir: File, name: String): File {
        val candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) ".${name.substringAfterLast('.')}" else ""
        var counter = 1
        while (counter < 9999) {
            val next = File(dir, "${base}_$counter$ext")
            if (!next.exists()) return next
            counter++
        }
        return File(dir, "${base}_${System.currentTimeMillis()}$ext")
    }

    /** Always reads exact live byte length instead of trusting potentially stale cached Room metadata. */
    private fun resolveFreshFileLength(mf: ManagedFile): Long {
        if (!mf.id.startsWith("content://")) {
            val f = File(mf.id)
            if (f.exists() && f.isFile && f.canRead()) return f.length()
        }
        val uriStr = mf.mediaContentUri.takeIf { it.startsWith("content://") }
            ?: mf.uriString.takeIf { it.startsWith("content://") }
        if (uriStr != null) {
            val statSize = runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(uriStr), "r")?.use { it.length }
            }.getOrNull()
            if (statSize != null && statSize >= 0L) return statSize
        }
        return if (mf.sizeBytes >= 0L) mf.sizeBytes else -1L
    }

    private fun openManagedFileInputStream(mf: ManagedFile): InputStream? {
        if (!mf.id.startsWith("content://")) {
            val f = File(mf.id)
            if (f.exists() && f.isFile && f.canRead()) return FileInputStream(f)
        }
        val uriStr = mf.mediaContentUri.takeIf { it.startsWith("content://") }
            ?: mf.uriString.takeIf { it.startsWith("content://") }
            ?: return null
        return runCatching { context.contentResolver.openInputStream(Uri.parse(uriStr)) }.getOrNull()
    }
}
