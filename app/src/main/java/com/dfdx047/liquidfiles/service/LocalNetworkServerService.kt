// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dfdx047.liquidfiles.MainActivity
import com.dfdx047.liquidfiles.R
import com.dfdx047.liquidfiles.data.network.LanScanner
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

data class FtpServerState(
    val running: Boolean = false,
    val ipAddress: String = "",
    val port: Int = 2121,
    val username: String = "liquid",
    val password: String = "",
    val anonymous: Boolean = false,
    val rootPath: String = "/storage/emulated/0",
    val activeConnections: Int = 0,
    val error: String? = null,
) {
    val url: String
        get() = if (ipAddress.isNotBlank()) "ftp://$ipAddress:$port" else ""
}

/**
 * Servidor FTP embutido (puro Kotlin sobre ServerSocket + coroutines) rodando em
 * Foreground Service para expor o armazenamento do aparelho na rede Wi-Fi local.
 */
class LocalNetworkServerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val clientCount = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServerInternal()
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val rootPath = intent?.getStringExtra(EXTRA_ROOT_PATH)
            ?.takeIf { it.isNotBlank() } ?: "/storage/emulated/0"
        val port = intent?.getIntExtra(EXTRA_PORT, 2121) ?: 2121
        val anonymous = intent?.getBooleanExtra(EXTRA_ANONYMOUS, false) ?: false
        val username = intent?.getStringExtra(EXTRA_USERNAME)
            ?.takeIf { it.isNotBlank() } ?: "liquid"
        val password = intent?.getStringExtra(EXTRA_PASSWORD)
            ?.takeIf { it.isNotBlank() } ?: _state.value.password.ifBlank { generateRandomPassword() }

        val ip = LanScanner.localWifiIpv4(applicationContext) ?: "127.0.0.1"
        val nextState = FtpServerState(
            running = true,
            ipAddress = ip,
            port = port,
            username = username,
            password = password,
            anonymous = anonymous,
            rootPath = rootPath,
            activeConnections = clientCount.get(),
            error = null,
        )
        _state.value = nextState

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(nextState),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )

        startAcceptLoop(nextState)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopServerInternal()
        scope.cancel()
        super.onDestroy()
    }

    private fun startAcceptLoop(cfg: FtpServerState) {
        stopServerInternal()
        acceptJob = scope.launch {
            try {
                val rootDir = File(cfg.rootPath)
                if (!rootDir.isDirectory) {
                    _state.value = _state.value.copy(
                        running = false,
                        error = tr(
                            "Pasta raiz inválida: ${cfg.rootPath}",
                            "Invalid root folder: ${cfg.rootPath}",
                            "Carpeta raíz inválida: ${cfg.rootPath}",
                        ),
                    )
                    stopSelfSafely()
                    return@launch
                }
                val ss = ServerSocket(cfg.port)
                serverSocket = ss
                _state.value = cfg.copy(running = true, error = null)
                updateNotification(_state.value)

                while (isActive && !ss.isClosed) {
                    val client = ss.accept()
                    launch {
                        handleClient(client, rootDir, cfg)
                    }
                }
            } catch (e: Exception) {
                if (isActive && _state.value.running) {
                    _state.value = _state.value.copy(
                        running = false,
                        error = e.message ?: "FTP server error",
                    )
                    stopSelfSafely()
                }
            }
        }
    }

    private fun stopServerInternal() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        clientCount.set(0)
        _state.value = _state.value.copy(running = false, activeConnections = 0)
    }

    private fun stopSelfSafely() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun handleClient(socket: Socket, rootDir: File, cfg: FtpServerState) {
        val count = clientCount.incrementAndGet()
        _state.value = _state.value.copy(activeConnections = count)
        updateNotification(_state.value)

        val rootCanonical = runCatching { rootDir.canonicalFile }.getOrDefault(rootDir)
        var currentDir = rootCanonical
        var pendingUser = ""
        var authenticated = cfg.anonymous
        var binaryMode = true
        var passiveSocket: ServerSocket? = null
        var renameFrom: File? = null

        fun resolveConfined(arg: String?): File? {
            val raw = arg?.trim().orEmpty()
            val candidate = when {
                raw.isEmpty() || raw == "." -> currentDir
                raw == ".." -> currentDir.parentFile ?: rootCanonical
                raw.startsWith("/") -> File(rootCanonical, raw.trimStart('/'))
                else -> File(currentDir, raw)
            }
            val canon = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
            val rootPath = rootCanonical.path
            val targetPath = canon.path
            return if (targetPath == rootPath || targetPath.startsWith("$rootPath/")) {
                canon
            } else {
                rootCanonical
            }
        }

        fun virtualPath(dir: File): String {
            val rootPath = rootCanonical.path
            val dPath = dir.path
            if (dPath == rootPath) return "/"
            val rel = dPath.removePrefix(rootPath).trimStart('/')
            return "/$rel"
        }

        fun closePassive() {
            runCatching { passiveSocket?.close() }
            passiveSocket = null
        }

        try {
            socket.soTimeout = 120_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

            fun reply(code: Int, msg: String) {
                writer.write("$code $msg\r\n")
                writer.flush()
            }

            reply(220, "LiquidFiles FTP Server ready")

            while (true) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val spaceIdx = trimmed.indexOf(' ')
                val cmd = (if (spaceIdx > 0) trimmed.substring(0, spaceIdx) else trimmed)
                    .uppercase(Locale.ROOT)
                val arg = if (spaceIdx > 0) trimmed.substring(spaceIdx + 1) else ""

                when (cmd) {
                    "USER" -> {
                        pendingUser = arg.trim()
                        if (cfg.anonymous) {
                            authenticated = true
                            reply(230, "Anonymous access granted")
                        } else {
                            authenticated = false
                            reply(331, "Password required for $pendingUser")
                        }
                    }
                    "PASS" -> {
                        if (cfg.anonymous || (pendingUser == cfg.username && arg == cfg.password)) {
                            authenticated = true
                            reply(230, "Logged in")
                        } else {
                            authenticated = false
                            reply(530, "Authentication failed")
                        }
                    }
                    "SYST" -> reply(215, "UNIX Type: L8")
                    "FEAT" -> {
                        writer.write("211-Features:\r\n UTF8\r\n SIZE\r\n MDTM\r\n PASV\r\n EPSV\r\n MLSD\r\n211 End\r\n")
                        writer.flush()
                    }
                    "OPTS" -> reply(200, "Options accepted")
                    "NOOP" -> reply(200, "OK")
                    "QUIT" -> {
                        reply(221, "Goodbye")
                        break
                    }
                    "TYPE" -> {
                        binaryMode = arg.uppercase(Locale.ROOT).startsWith("I")
                        reply(200, if (binaryMode) "Type set to Binary" else "Type set to ASCII")
                    }
                    else -> {
                        if (!authenticated) {
                            reply(530, "Please login first")
                            continue
                        }
                        when (cmd) {
                            "PWD", "XPWD" -> reply(257, "\"${virtualPath(currentDir)}\" is current directory")
                            "CWD" -> {
                                val target = resolveConfined(arg)
                                if (target != null && target.isDirectory) {
                                    currentDir = target
                                    reply(250, "Directory changed to ${virtualPath(currentDir)}")
                                } else {
                                    reply(550, "Directory not found")
                                }
                            }
                            "CDUP" -> {
                                val parent = resolveConfined("..")
                                if (parent != null && parent.isDirectory) {
                                    currentDir = parent
                                    reply(200, "Directory changed to ${virtualPath(currentDir)}")
                                } else {
                                    reply(550, "Failed to go up")
                                }
                            }
                            "PASV" -> {
                                closePassive()
                                val ss = ServerSocket(0, 1, socket.localAddress ?: InetAddress.getByName(cfg.ipAddress))
                                passiveSocket = ss
                                val hostBytes = (socket.localAddress?.address ?: InetAddress.getByName(cfg.ipAddress).address)
                                val p1 = (ss.localPort shr 8) and 0xFF
                                val p2 = ss.localPort and 0xFF
                                val ipTuple = hostBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
                                reply(227, "Entering Passive Mode ($ipTuple,$p1,$p2)")
                            }
                            "EPSV" -> {
                                closePassive()
                                val ss = ServerSocket(0)
                                passiveSocket = ss
                                reply(229, "Entering Extended Passive Mode (|||${ss.localPort}|)")
                            }
                            "LIST", "NLST", "MLSD" -> {
                                val ps = passiveSocket
                                if (ps == null) {
                                    reply(425, "Use PASV or EPSV first")
                                } else {
                                    val cleanArg = arg.trim().let { raw ->
                                        if (raw.startsWith("-")) raw.substringAfter(' ', "") else raw
                                    }
                                    val target = resolveConfined(cleanArg) ?: currentDir
                                    reply(150, "Opening data connection for directory listing")
                                    runCatching {
                                        ps.soTimeout = 15_000
                                        ps.accept().use { dataSock ->
                                            val dataOut = BufferedWriter(OutputStreamWriter(dataSock.getOutputStream(), Charsets.UTF_8))
                                            val entries = if (target.isDirectory) {
                                                target.listFiles()?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()
                                            } else {
                                                listOf(target)
                                            }
                                            for (f in entries) {
                                                val lineOut = when (cmd) {
                                                    "NLST" -> f.name
                                                    "MLSD" -> formatMlsdEntry(f)
                                                    else -> formatUnixListEntry(f)
                                                }
                                                dataOut.write("$lineOut\r\n")
                                            }
                                            dataOut.flush()
                                        }
                                        reply(226, "Transfer complete")
                                    }.onFailure {
                                        reply(426, "Data connection failed")
                                    }
                                    closePassive()
                                }
                            }
                            "SIZE" -> {
                                val target = resolveConfined(arg)
                                if (target != null && target.isFile) {
                                    reply(213, target.length().toString())
                                } else {
                                    reply(550, "File not found")
                                }
                            }
                            "MDTM" -> {
                                val target = resolveConfined(arg)
                                if (target != null && target.exists()) {
                                    val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                                        timeZone = TimeZone.getTimeZone("UTC")
                                    }
                                    reply(213, fmt.format(Date(target.lastModified())))
                                } else {
                                    reply(550, "File not found")
                                }
                            }
                            "RETR" -> {
                                val ps = passiveSocket
                                val target = resolveConfined(arg)
                                when {
                                    ps == null -> reply(425, "Use PASV or EPSV first")
                                    target == null || !target.isFile -> {
                                        closePassive()
                                        reply(550, "File not found")
                                    }
                                    else -> {
                                        reply(150, "Opening binary data connection for ${target.name}")
                                        runCatching {
                                            ps.soTimeout = 20_000
                                            ps.accept().use { dataSock ->
                                                BufferedInputStream(FileInputStream(target), 64 * 1024).use { inp ->
                                                    val out = BufferedOutputStream(dataSock.getOutputStream(), 64 * 1024)
                                                    inp.copyTo(out, 64 * 1024)
                                                    out.flush()
                                                }
                                            }
                                            reply(226, "Transfer complete")
                                        }.onFailure {
                                            reply(426, "Transfer aborted")
                                        }
                                        closePassive()
                                    }
                                }
                            }
                            "STOR" -> {
                                val ps = passiveSocket
                                val target = resolveConfined(arg)
                                if (ps == null) {
                                    reply(425, "Use PASV or EPSV first")
                                } else if (target == null || target == rootCanonical) {
                                    closePassive()
                                    reply(553, "Invalid file path")
                                } else {
                                    reply(150, "Ready to receive ${target.name}")
                                    runCatching {
                                        target.parentFile?.mkdirs()
                                        ps.soTimeout = 20_000
                                        ps.accept().use { dataSock ->
                                            BufferedOutputStream(FileOutputStream(target), 64 * 1024).use { out ->
                                                dataSock.getInputStream().copyTo(out, 64 * 1024)
                                                out.flush()
                                            }
                                        }
                                        reply(226, "Upload complete")
                                    }.onFailure {
                                        reply(426, "Upload failed")
                                    }
                                    closePassive()
                                }
                            }
                            "MKD", "XMKD" -> {
                                val target = resolveConfined(arg)
                                if (target != null && (target.exists() || target.mkdirs())) {
                                    reply(257, "\"${virtualPath(target)}\" created")
                                } else {
                                    reply(550, "Could not create directory")
                                }
                            }
                            "RMD", "XRMD", "DELE" -> {
                                val target = resolveConfined(arg)
                                val ok = target != null && target != rootCanonical && target.deleteRecursively()
                                if (ok) reply(250, "Deleted") else reply(550, "Delete failed")
                            }
                            "RNFR" -> {
                                val target = resolveConfined(arg)
                                if (target != null && target.exists()) {
                                    renameFrom = target
                                    reply(350, "Ready for RNTO")
                                } else {
                                    renameFrom = null
                                    reply(550, "Source not found")
                                }
                            }
                            "RNTO" -> {
                                val src = renameFrom
                                renameFrom = null
                                val dst = resolveConfined(arg)
                                if (src != null && dst != null && dst != rootCanonical && src.renameTo(dst)) {
                                    reply(250, "Renamed")
                                } else {
                                    reply(550, "Rename failed")
                                }
                            }
                            else -> reply(502, "Command not implemented")
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Desconexão do cliente
        } finally {
            closePassive()
            runCatching { socket.close() }
            val remaining = clientCount.decrementAndGet().coerceAtLeast(0)
            _state.value = _state.value.copy(activeConnections = remaining)
            if (_state.value.running) updateNotification(_state.value)
        }
    }

    private fun formatUnixListEntry(file: File): String {
        val perms = if (file.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
        val size = if (file.isDirectory) 0L else file.length()
        val df = SimpleDateFormat("MMM dd HH:mm", Locale.US)
        val dateStr = df.format(Date(file.lastModified()))
        return "$perms 1 owner group $size $dateStr ${file.name}"
    }

    private fun formatMlsdEntry(file: File): String {
        val type = if (file.isDirectory) "dir" else "file"
        val sizePart = if (file.isDirectory) "" else "size=${file.length()};"
        val df = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val mod = df.format(Date(file.lastModified()))
        return "type=$type;${sizePart}modify=$mod; ${file.name}"
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            tr("Servidor FTP Local", "Local FTP Server", "Servidor FTP local"),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = tr(
                "Mantém o compartilhamento FTP ativo via Wi-Fi",
                "Keeps Wi-Fi FTP sharing active",
                "Mantiene activo el servidor FTP por Wi-Fi",
            )
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun updateNotification(st: FtpServerState) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(st))
    }

    private fun buildNotification(st: FtpServerState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LocalNetworkServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = tr("Servidor FTP ativo", "FTP Server running", "Servidor FTP activo")
        val content = if (st.url.isNotEmpty()) {
            "${st.url} (${st.activeConnections} ${tr("conexões", "connections", "conexiones")})"
        } else {
            tr("Aguardando Wi-Fi", "Waiting for Wi-Fi", "Esperando Wi-Fi")
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, tr("Parar", "Stop", "Detener"), stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "liquidfiles_ftp_server"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_STOP = "com.dfdx047.liquidfiles.action.STOP_FTP_SERVER"
        private const val EXTRA_ROOT_PATH = "extra_root_path"
        private const val EXTRA_PORT = "extra_port"
        private const val EXTRA_ANONYMOUS = "extra_anonymous"
        private const val EXTRA_USERNAME = "extra_username"
        private const val EXTRA_PASSWORD = "extra_password"

        private val _state = MutableStateFlow(FtpServerState())
        val state: StateFlow<FtpServerState> = _state.asStateFlow()

        fun generateRandomPassword(): String {
            val rnd = SecureRandom()
            return (100_000 + rnd.nextInt(900_000)).toString()
        }

        fun startServer(
            context: Context,
            rootPath: String = "/storage/emulated/0",
            port: Int = 2121,
            anonymous: Boolean = false,
            username: String = "liquid",
            password: String = _state.value.password.ifBlank { generateRandomPassword() },
        ) {
            val intent = Intent(context, LocalNetworkServerService::class.java).apply {
                putExtra(EXTRA_ROOT_PATH, rootPath)
                putExtra(EXTRA_PORT, port)
                putExtra(EXTRA_ANONYMOUS, anonymous)
                putExtra(EXTRA_USERNAME, username)
                putExtra(EXTRA_PASSWORD, password)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopServer(context: Context) {
            val intent = Intent(context, LocalNetworkServerService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
