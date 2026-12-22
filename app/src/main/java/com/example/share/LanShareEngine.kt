package com.example.share

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Collections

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
    val etaSeconds: Long = 0L,
    val statusMessage: String = "Ready on Wi-Fi or Hotspot",
    val errorMessage: String? = null,
    val history: List<ShareTransferRecord> = emptyList()
)

/**
 * Real LAN / LocalOnlyHotspot peer-to-peer high-speed file transfer engine:
 * - Same-Wi-Fi UDP auto-discovery beacon (port 47821)
 * - Direct Android LocalOnlyHotspot creation (API 26+)
 * - 128 KB buffered TCP streaming (port 47822) with live MB/s, progress, ETA & path sanitization
 */
class LanShareEngine(
    private val context: Context,
    private val onFileReceived: suspend (File) -> Unit
) {
    companion object {
        const val DISCOVERY_PORT = 47821
        const val TCP_PORT = 47822
        private const val BUFFER_BYTES = 128 * 1024
        private const val PROTOCOL_MAGIC = "NANTEZ_SHARE_V1"
        private const val PEER_STALE_MS = 8_000L
        private const val MAX_FILE_NAME_LEN = 180
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(LanShareUiState())
    val state: StateFlow<LanShareUiState> = _state.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var discoveryListenJob: Job? = null
    private var discoveryBroadcastJob: Job? = null
    private var activeTransferJob: Job? = null
    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private val peerMap = LinkedHashMap<String, LanPeer>()

    fun start() {
        if (_state.value.isServerRunning) return
        val ip = resolveLocalIpv4()
        _state.update {
            it.copy(
                localIp = ip,
                isServerRunning = true,
                statusMessage = if (ip.isNotBlank()) "Listening on $ip:$TCP_PORT" else "Connect to Wi-Fi or start Hotspot"
            )
        }
        startTcpServer()
        startUdpListener()
        startUdpBroadcaster()
    }

    fun stop() {
        activeTransferJob?.cancel()
        activeTransferJob = null
        discoveryBroadcastJob?.cancel()
        discoveryListenJob?.cancel()
        serverJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        stopHotspot()
        _state.update { it.copy(isServerRunning = false) }
    }

    fun release() {
        stop()
        scope.cancel()
    }

    fun refreshLocalIp() {
        val ip = resolveLocalIpv4()
        _state.update {
            it.copy(
                localIp = ip,
                statusMessage = if (ip.isNotBlank()) "Ready on $ip:$TCP_PORT" else "Connect both phones to the same Wi-Fi or start Hotspot"
            )
        }
    }

    fun cancelTransfer() {
        activeTransferJob?.cancel()
        activeTransferJob = null
        _state.update {
            it.copy(
                phase = TransferPhase.IDLE,
                currentFileName = "",
                speedMBps = 0f,
                etaSeconds = 0L,
                statusMessage = "Transfer cancelled"
            )
        }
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
                        val ip = resolveLocalIpv4()
                        _state.update {
                            it.copy(
                                isHotspotActive = true,
                                hotspotSsid = creds.first,
                                hotspotPassword = creds.second,
                                hotspotError = null,
                                localIp = ip,
                                statusMessage = if (creds.first.isNotBlank()) {
                                    "Hotspot ready: ${creds.first}"
                                } else {
                                    "Hotspot active"
                                }
                            )
                        }
                    }

                    override fun onStopped() {
                        hotspotReservation = null
                        _state.update {
                            it.copy(
                                isHotspotActive = false,
                                hotspotSsid = "",
                                hotspotPassword = "",
                                localIp = resolveLocalIpv4()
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
        _state.update {
            it.copy(
                isHotspotActive = false,
                hotspotSsid = "",
                hotspotPassword = "",
                hotspotError = null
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
            val ssid = cfg.ssid.orEmpty()
            val pwd = cfg.passphrase.orEmpty()
            ssid to pwd
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val cfg = reservation.wifiConfiguration
            val ssid = cfg?.SSID?.removeSurrounding("\"").orEmpty()
            val pwd = cfg?.preSharedKey?.removeSurrounding("\"").orEmpty()
            ssid to pwd
        } else {
            "" to ""
        }
    }

    private fun startTcpServer() {
        serverJob = scope.launch {
            runCatching {
                val ss = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(TCP_PORT))
                }
                serverSocket = ss
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    handleIncomingClient(client)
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
        socket.use { sock ->
            sock.soTimeout = 30_000
            sock.receiveBufferSize = BUFFER_BYTES
            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), BUFFER_BYTES))
            val output = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 1024))
            val receiveDir = getReceiveDirectory()
            val receivedBatch = ArrayList<ShareTransferRecord>()
            try {
                val headerText = input.readUTF()
                val header = JSONObject(headerText)
                if (header.optString("magic") != PROTOCOL_MAGIC) {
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
                    val fileSize = input.readLong().coerceAtLeast(0L)
                    val safeName = sanitizeFileName(rawName)
                    val target = uniqueDestinationFile(receiveDir, safeName)

                    // Verify canonical path stays strictly inside receiveDir (anti-path-traversal)
                    val baseCanonical = receiveDir.canonicalPath
                    val targetCanonical = target.canonicalPath
                    if (!targetCanonical.startsWith(baseCanonical + File.separator)) {
                        throw SecurityException("Rejected unsafe filename: $rawName")
                    }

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

                    var remaining = fileSize
                    var lastUiUpdate = 0L
                    FileOutputStream(target).use { fos ->
                        BufferedOutputStream(fos, BUFFER_BYTES).use { bos ->
                            while (remaining > 0L) {
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val read = input.read(buf, 0, toRead)
                                if (read <= 0) throw IllegalStateException("Connection dropped while receiving ${target.name}")
                                bos.write(buf, 0, read)
                                remaining -= read
                                batchTransferred += read

                                val now = SystemClock.elapsedRealtime()
                                if (now - lastUiUpdate >= 120L) {
                                    lastUiUpdate = now
                                    val elapsedSec = ((now - startWall).coerceAtLeast(1L)) / 1000.0
                                    val speedBps = batchTransferred / elapsedSec
                                    val speedMb = (speedBps / (1024.0 * 1024.0)).toFloat()
                                    val eta = if (speedBps > 1.0 && totalBatchBytes > batchTransferred) {
                                        ((totalBatchBytes - batchTransferred) / speedBps).toLong()
                                    } else 0L
                                    _state.update {
                                        it.copy(
                                            bytesTransferred = batchTransferred,
                                            speedMBps = speedMb,
                                            etaSeconds = eta
                                        )
                                    }
                                }
                            }
                            bos.flush()
                        }
                    }

                    onFileReceived(target)
                    receivedBatch.add(
                        ShareTransferRecord(
                            fileName = target.name,
                            sizeBytes = fileSize,
                            savedPath = target.absolutePath,
                            incoming = true
                        )
                    )
                }

                output.writeUTF("OK")
                output.flush()

                _state.update { prev ->
                    prev.copy(
                        phase = TransferPhase.DONE,
                        bytesTransferred = totalBatchBytes,
                        speedMBps = prev.speedMBps,
                        etaSeconds = 0L,
                        statusMessage = "Received ${receivedBatch.size} file(s) in NantezReceived",
                        errorMessage = null,
                        history = (receivedBatch.reversed() + prev.history).take(40)
                    )
                }
            } catch (t: Throwable) {
                if (t !is CancellationException) {
                    _state.update {
                        it.copy(
                            phase = TransferPhase.ERROR,
                            errorMessage = t.message ?: "Receive failed",
                            statusMessage = "Receive interrupted"
                        )
                    }
                }
            }
        }
    }

    fun sendFilesToPeer(
        hostIp: String,
        port: Int = TCP_PORT,
        files: List<ManagedFile>
    ) {
        val cleanIp = hostIp.trim()
        if (cleanIp.isBlank() || files.isEmpty()) return
        activeTransferJob?.cancel()
        activeTransferJob = scope.launch {
            val sentRecords = ArrayList<ShareTransferRecord>()
            try {
                val resolvedItems = files.mapNotNull { mf ->
                    val length = resolveFileLength(mf)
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
                        etaSeconds = 0L,
                        errorMessage = null,
                        statusMessage = "Connecting to $cleanIp:$port…"
                    )
                }

                Socket().use { socket ->
                    socket.sendBufferSize = BUFFER_BYTES
                    socket.connect(InetSocketAddress(cleanIp, port), 8_000)
                    socket.soTimeout = 30_000

                    val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), BUFFER_BYTES))
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 1024))

                    val header = JSONObject().apply {
                        put("magic", PROTOCOL_MAGIC)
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
                            ?: throw IllegalStateException("Cannot open ${mf.name}")
                        var lastUiUpdate = 0L
                        stream.use { raw ->
                            BufferedInputStream(raw, BUFFER_BYTES).use { bis ->
                                var copied = 0L
                                while (copied < sizeBytes) {
                                    if (!isActive) throw CancellationException()
                                    val read = bis.read(buf, 0, minOf(buf.size.toLong(), sizeBytes - copied).toInt())
                                    if (read <= 0) break
                                    output.write(buf, 0, read)
                                    copied += read
                                    batchTransferred += read

                                    val now = SystemClock.elapsedRealtime()
                                    if (now - lastUiUpdate >= 120L) {
                                        lastUiUpdate = now
                                        val elapsedSec = ((now - startWall).coerceAtLeast(1L)) / 1000.0
                                        val speedBps = batchTransferred / elapsedSec
                                        val speedMb = (speedBps / (1024.0 * 1024.0)).toFloat()
                                        val eta = if (speedBps > 1.0 && totalBatchBytes > batchTransferred) {
                                            ((totalBatchBytes - batchTransferred) / speedBps).toLong()
                                        } else 0L
                                        _state.update {
                                            it.copy(
                                                bytesTransferred = batchTransferred,
                                                speedMBps = speedMb,
                                                etaSeconds = eta
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        output.flush()
                        sentRecords.add(
                            ShareTransferRecord(
                                fileName = mf.name,
                                sizeBytes = sizeBytes,
                                savedPath = mf.id,
                                incoming = false
                            )
                        )
                    }

                    output.flush()
                    runCatching { input.readUTF() }

                    _state.update { prev ->
                        prev.copy(
                            phase = TransferPhase.DONE,
                            bytesTransferred = totalBatchBytes,
                            etaSeconds = 0L,
                            statusMessage = "Sent ${sentRecords.size} file(s) to $cleanIp",
                            errorMessage = null,
                            history = (sentRecords.reversed() + prev.history).take(40)
                        )
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.update {
                    it.copy(
                        phase = TransferPhase.ERROR,
                        errorMessage = t.message ?: "Failed to connect to $cleanIp:$port",
                        statusMessage = "Send failed"
                    )
                }
            }
        }
    }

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
                            if (json.optString("magic") == PROTOCOL_MAGIC) {
                                val senderIp = packet.address.hostAddress.orEmpty()
                                val myIp = resolveLocalIpv4()
                                if (senderIp.isNotBlank() && senderIp != myIp) {
                                    val peerName = json.optString("name", "Android Device").take(40)
                                    val peerPort = json.optInt("port", TCP_PORT).coerceIn(1024, 65535)
                                    synchronized(peerMap) {
                                        peerMap[senderIp] = LanPeer(peerName, senderIp, peerPort, SystemClock.elapsedRealtime())
                                        pruneStalePeersLocked()
                                        _state.update { it.copy(peers = peerMap.values.toList(), localIp = myIp) }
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
                                _state.update { it.copy(localIp = ip) }
                            }
                            val payload = JSONObject().apply {
                                put("magic", PROTOCOL_MAGIC)
                                put("name", _state.value.deviceName)
                                put("port", TCP_PORT)
                            }.toString().toByteArray(Charsets.UTF_8)
                            runCatching {
                                val bcastAddr = InetAddress.getByName("255.255.255.255")
                                sock.send(DatagramPacket(payload, payload.size, bcastAddr, DISCOVERY_PORT))
                            }
                            // Also send to subnet broadcast (e.g. 192.168.43.255 for hotspot)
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

    private fun sanitizeFileName(raw: String): String {
        val stripped = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("..", "_")
            .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
        return stripped.ifBlank { "received_${System.currentTimeMillis()}" }.take(MAX_FILE_NAME_LEN)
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

    private fun resolveFileLength(mf: ManagedFile): Long {
        if (mf.sizeBytes > 0L) return mf.sizeBytes
        if (!mf.id.startsWith("content://")) {
            val f = File(mf.id)
            if (f.exists()) return f.length()
        }
        return -1L
    }

    private fun openManagedFileInputStream(mf: ManagedFile): java.io.InputStream? {
        if (!mf.id.startsWith("content://")) {
            val f = File(mf.id)
            if (f.exists() && f.canRead()) return FileInputStream(f)
        }
        val uriStr = mf.mediaContentUri.takeIf { it.startsWith("content://") }
            ?: mf.uriString.takeIf { it.startsWith("content://") }
            ?: return null
        return runCatching { context.contentResolver.openInputStream(android.net.Uri.parse(uriStr)) }.getOrNull()
    }
}
