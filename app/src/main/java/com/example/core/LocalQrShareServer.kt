package com.example.core

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

sealed class QrShareStatus {
    data object Idle : QrShareStatus()
    data class Running(
        val url: String,
        val fileName: String,
        val fileSizeBytes: Long,
        val remainingSeconds: Int,
        val downloadsCompleted: Int,
    ) : QrShareStatus()
    data class Completed(val fileName: String) : QrShareStatus()
    data object TimedOut : QrShareStatus()
    data class Error(val message: String) : QrShareStatus()
}

/**
 * Lightweight single-session local LAN HTTP server for sharing a user-picked file
 * over Wi-Fi/hotspot via QR code.
 * - Binds explicitly to the active non-loopback IPv4 Wi-Fi InetAddress (never 0.0.0.0 or 127.0.0.1).
 * - Checks ACCESS_LOCAL_NETWORK on Android 17 (targetSdk 37+) before binding.
 * - Uses a 128-bit cryptographic one-time token, streams in 32KB buffered chunks,
 *   and shuts down immediately after download completion or a 10-minute countdown.
 */
class LocalQrShareServer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow<QrShareStatus>(QrShareStatus.Idle)
    val status: StateFlow<QrShareStatus> = _status.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptJob: Job? = null

    @Volatile
    private var timerJob: Job? = null

    private val lock = Any()

    fun requiresLocalNetworkPermission(): Boolean {
        return Build.VERSION.SDK_INT >= PermissionMonitor.ANDROID_17_API_LEVEL &&
            context.applicationInfo.targetSdkVersion >= PermissionMonitor.ANDROID_17_API_LEVEL
    }

    fun hasLocalNetworkPermission(): Boolean {
        if (!requiresLocalNetworkPermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            PermissionMonitor.LOCAL_NETWORK_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun start(
        fileUri: Uri,
        stopAfterFirstDownload: Boolean = true,
    ) {
        stop()

        if (!hasLocalNetworkPermission()) {
            _status.value = QrShareStatus.Error("Local Network permission is required on Android 17 to share over Wi-Fi.")
            return
        }

        val bindAddress = findSiteLocalIpv4Address()
        val hostIp = bindAddress?.hostAddress
        if (bindAddress == null || hostIp.isNullOrBlank() || hostIp == "0.0.0.0" || hostIp.startsWith("127.")) {
            _status.value = QrShareStatus.Error("Connect to Wi-Fi first (or turn on a phone hotspot).")
            return
        }

        val (fileName, fileSize) = queryFileMeta(fileUri)
        val mimeType = context.contentResolver.getType(fileUri) ?: "application/octet-stream"
        val token = generateTokenHex()

        val socket = try {
            ServerSocket(0, 4, bindAddress)
        } catch (t: Throwable) {
            AppLog.w("QrShare", "ServerSocket bind failed on $hostIp", t)
            null
        }
        if (socket == null) {
            _status.value = QrShareStatus.Error("Could not open local Wi-Fi port on $hostIp.")
            return
        }

        val url = "http://$hostIp:${socket.localPort}/d/$token"
        val expectedPath = "/d/$token"
        var downloads = 0
        var remaining = AUTO_STOP_SECONDS

        synchronized(lock) {
            serverSocket = socket
            _status.value = QrShareStatus.Running(
                url = url,
                fileName = fileName,
                fileSizeBytes = fileSize,
                remainingSeconds = remaining,
                downloadsCompleted = 0,
            )

            timerJob = scope.launch {
                while (isActive && remaining > 0) {
                    delay(1_000L)
                    remaining--
                    val current = _status.value
                    if (current is QrShareStatus.Running) {
                        _status.value = current.copy(remainingSeconds = remaining)
                    } else {
                        return@launch
                    }
                }
                if (isActive && _status.value is QrShareStatus.Running) {
                    stopInternal()
                    _status.value = QrShareStatus.TimedOut
                }
            }

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client: Socket = runCatching { socket.accept() }.getOrNull() ?: break
                    launch {
                        val served = handleClient(client, expectedPath, fileUri, fileName, fileSize, mimeType)
                        if (served) {
                            synchronized(lock) {
                                downloads++
                                if (stopAfterFirstDownload) {
                                    stopInternal()
                                    _status.value = QrShareStatus.Completed(fileName)
                                } else {
                                    val cur = _status.value
                                    if (cur is QrShareStatus.Running) {
                                        _status.value = cur.copy(downloadsCompleted = downloads)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        stopInternal()
        _status.value = QrShareStatus.Idle
    }

    private fun stopInternal() {
        synchronized(lock) {
            timerJob?.cancel()
            timerJob = null
            acceptJob?.cancel()
            acceptJob = null
            runCatching { serverSocket?.close() }
            serverSocket = null
        }
    }

    private fun handleClient(
        client: Socket,
        expectedPath: String,
        fileUri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String,
    ): Boolean {
        return runCatching {
            client.soTimeout = 15_000
            client.use { sock ->
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val requestLine = reader.readLine() ?: return false
                val out = sock.getOutputStream()

                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    writeSimpleResponse(out, "400 Bad Request", "Invalid request")
                    return false
                }
                val method = parts[0]
                val rawPath = parts[1].substringBefore('?')

                if (method != "GET") {
                    writeSimpleResponse(out, "405 Method Not Allowed", "Only GET is supported")
                    return false
                }
                if (rawPath != expectedPath) {
                    writeSimpleResponse(out, "403 Forbidden", "Invalid or expired share token")
                    return false
                }

                val input = context.contentResolver.openInputStream(fileUri)
                    ?: run {
                        writeSimpleResponse(out, "404 Not Found", "File no longer available")
                        return false
                    }

                val safeName = fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "shared_file" }
                val headers = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mimeType\r\n")
                    if (fileSize > 0L) append("Content-Length: $fileSize\r\n")
                    append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                    append("X-Content-Type-Options: nosniff\r\n")
                    append("Cache-Control: no-store\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(headers.toByteArray(Charsets.US_ASCII))

                input.use { stream ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
                out.flush()
                true
            }
        }.onFailure { err ->
            AppLog.w("QrShareServer", "handleClient failed", err)
        }.getOrDefault(false)
    }

    private fun writeSimpleResponse(out: OutputStream, status: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 $status\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        try {
            out.write(resp.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        } catch (t: Throwable) {
            AppLog.w("QrShareServer", "writeSimpleResponse failed", t)
        }
    }

    private fun queryFileMeta(uri: Uri): Pair<String, Long> {
        var name = "shared_file"
        var size = -1L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        } catch (t: Throwable) {
            AppLog.w("QrShareServer", "queryFileMeta failed", t)
        }
        return name to size
    }

    private fun findSiteLocalIpv4Address(): InetAddress? {
        // First prefer the active Wi-Fi network from ConnectivityManager.getLinkProperties
        try {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
            val active = cm?.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            val isWifi = caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
            if (active != null && isWifi) {
                val props = cm.getLinkProperties(active)
                val wifiAddr = props?.linkAddresses
                    ?.map { it.address }
                    ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.isSiteLocalAddress }
                if (wifiAddr != null) return wifiAddr
            }
        } catch (t: Throwable) {
            AppLog.w("QrShareServer", "ConnectivityManager Wi-Fi IP lookup failed", t)
        }

        // Fallback to NetworkInterface scan (covers phone hotspot / tethered LAN)
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: InetAddress? = null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val name = nif.name.lowercase()
                        if (name.contains("wlan") || name.contains("ap") || name.contains("softap") || name.contains("swlan")) {
                            return addr
                        }
                        if (fallback == null) fallback = addr
                    }
                }
            }
            fallback
        } catch (t: Throwable) {
            AppLog.w("QrShareServer", "NetworkInterface fallback scan failed", t)
            null
        }
    }

    private fun generateTokenHex(): String {
        val bytes = ByteArray(16) // 128-bit cryptographic token
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val AUTO_STOP_SECONDS = 10 * 60 // 10 minutes
    }
}
