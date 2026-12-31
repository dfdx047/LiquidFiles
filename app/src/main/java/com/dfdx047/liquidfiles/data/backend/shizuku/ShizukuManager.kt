// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.shizuku.IShizukuFileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NEED_PERMISSION, CONNECTED }

data class ShizukuState(val status: ShizukuStatus, val uid: Int = -1) {
    /** uid do servidor: 2000 = ADB/shell, 0 = root. */
    val isRootPrivilege: Boolean get() = uid == 0
}

/**
 * Gerencia o ciclo de vida do Shizuku / Sui: detecção desacoplada de pacote fixo
 * (`pingBinder()` antes de `getPackageInfo`), pedido de permissão e binding
 * thread-safe do User Service AIDL com streams via `ParcelFileDescriptor`.
 */
object ShizukuManager {

    const val SHIZUKU_PACKAGE = "moe.shizuku.manager"

    private var appContext: Context? = null
    private var listenersRegistered = false

    private val bindLock = Any()
    private var connection: ServiceConnection? = null
    @Volatile private var service: IShizukuFileService? = null
    @Volatile private var binding = false
    @Volatile private var bindLatch: CountDownLatch? = null

    private const val BIND_TIMEOUT_MS = 4000L

    /** Atualizado quando o estado muda (binder received/dead, permissão). */
    var stateListener: ((ShizukuState) -> Unit)? = null

    /** Resultado do pedido de permissão. */
    var permissionListener: ((granted: Boolean) -> Unit)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (!listenersRegistered) {
            listenersRegistered = true
            val mainHandler = Handler(Looper.getMainLooper())
            runCatching {
                Shizuku.addBinderReceivedListenerSticky({ notifyState() }, mainHandler)
            }
            runCatching {
                Shizuku.addBinderDeadListener({
                    synchronized(bindLock) {
                        service = null
                        binding = false
                        bindLatch?.countDown()
                        bindLatch = null
                        connection = null
                    }
                    notifyState()
                }, mainHandler)
            }
            runCatching {
                Shizuku.addRequestPermissionResultListener { _, grantResult ->
                    permissionListener?.invoke(grantResult == PackageManager.PERMISSION_GRANTED)
                    notifyState()
                }
            }
        }
    }

    private fun notifyState() {
        stateListener?.invoke(currentState())
    }

    // ------------------------------------------------------------- estado

    fun isInstalled(): Boolean {
        val ctx = appContext ?: return false
        return runCatching {
            ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun isServerRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean =
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)

    fun serverUid(): Int = runCatching { Shizuku.getUid() }.getOrDefault(-1)

    fun currentState(): ShizukuState {
        // Verifica pingBinder() ANTES de checar pacote fixo para suportar Sui e forks do Shizuku.
        if (!isServerRunning()) {
            return if (isInstalled()) ShizukuState(ShizukuStatus.NOT_RUNNING)
            else ShizukuState(ShizukuStatus.NOT_INSTALLED)
        }
        if (!hasPermission()) return ShizukuState(ShizukuStatus.NEED_PERMISSION)
        return ShizukuState(ShizukuStatus.CONNECTED, serverUid())
    }

    fun isReady(): Boolean = isServerRunning() && hasPermission()

    // ------------------------------------------------------------- permissão

    fun requestPermission(requestCode: Int = 0x1F) {
        runCatching { Shizuku.requestPermission(requestCode) }
    }

    fun openShizukuApp() {
        val ctx = appContext ?: return
        runCatching {
            ctx.startActivity(
                ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    // ------------------------------------------------------------- User Service (AIDL)

    /**
     * Liga o User Service via Shizuku / Sui (roda com privilégio do servidor:
     * uid 2000 ADB ou uid 0 root). O callback recebe o stub pronto ou null.
     */
    fun bindFileService(onReady: ((IShizukuFileService?) -> Unit)? = null) {
        val ctx = appContext ?: run { onReady?.invoke(null); return }
        if (!isReady()) { onReady?.invoke(null); return }

        var latchToWait: CountDownLatch? = null
        synchronized(bindLock) {
            service?.let {
                onReady?.invoke(it)
                return
            }
            if (binding) {
                latchToWait = bindLatch
            } else {
                binding = true
                val latch = CountDownLatch(1)
                bindLatch = latch
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val stub = binder?.let {
                            runCatching { IShizukuFileService.Stub.asInterface(it) }.getOrNull()
                        }
                        synchronized(bindLock) {
                            service = stub
                            binding = false
                            latch.countDown()
                        }
                        onReady?.invoke(stub)
                        notifyState()
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        synchronized(bindLock) {
                            service = null
                            binding = false
                            latch.countDown()
                            if (bindLatch === latch) bindLatch = null
                            connection = null
                        }
                        notifyState()
                    }
                }
                connection = conn
                runCatching {
                    Shizuku.bindUserService(args(ctx), conn)
                }.onFailure {
                    synchronized(bindLock) {
                        service = null
                        binding = false
                        connection = null
                        latch.countDown()
                        if (bindLatch === latch) bindLatch = null
                    }
                    onReady?.invoke(null)
                }
                return
            }
        }

        latchToWait?.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        onReady?.invoke(service)
    }

    /** Versão bloqueante (chamar fora da main thread): espera o bind por até ~4s. */
    fun bindFileServiceSync(timeoutMs: Long = BIND_TIMEOUT_MS): IShizukuFileService? {
        service?.let { return it }
        if (!isReady()) return null
        bindFileService()
        val latch = synchronized(bindLock) { bindLatch }
        latch?.await(timeoutMs, TimeUnit.MILLISECONDS)
        return service
    }

    fun unbindFileService() {
        val ctx = appContext ?: return
        val conn = synchronized(bindLock) {
            val c = connection
            connection = null
            service = null
            binding = false
            bindLatch?.countDown()
            bindLatch = null
            c
        } ?: return
        runCatching { Shizuku.unbindUserService(args(ctx), conn, true) }
    }

    private fun args(ctx: Context): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(
            ComponentName(ctx.packageName, LiquidFilesUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("files")
            .version(2)
            .debuggable(BuildConfig.DEBUG)

    /** Executa um comando shell com o privilégio do Shizuku/Sui. Retorna null se indisponível. */
    suspend fun exec(cmd: String, timeoutHintMs: Long = 25000): ShellResult? =
        withContext(Dispatchers.IO) {
            val stub = service ?: bindFileServiceSync() ?: return@withContext null
            runCatching {
                val raw = stub.exec(cmd) ?: return@withContext null
                val parts = raw.split('\u0001')
                val code = parts.getOrNull(0)?.toIntOrNull() ?: -1
                val out = parts.getOrNull(1)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
                val err = parts.getOrNull(2) ?: ""
                ShellResult(code, out, err)
            }.getOrNull()
        }

    /** Abre stream de leitura via ParcelFileDescriptor AIDL (com fallback para processo remoto). */
    suspend fun openInputStream(path: String): InputStream? = withContext(Dispatchers.IO) {
        val stub = service ?: bindFileServiceSync()
        val pfd = stub?.let { runCatching { it.openReadFd(path) }.getOrNull() }
        if (pfd != null) {
            return@withContext ParcelFileDescriptor.AutoCloseInputStream(pfd)
        }
        val proc = openRemoteProcess(arrayOf("sh", "-c", "cat -- ${shq(path)}")) ?: return@withContext null
        val stream = proc.inputStream
        object : java.io.FilterInputStream(stream) {
            override fun close() {
                runCatching { stream.close() }
                runCatching { proc.waitFor(2, TimeUnit.SECONDS) }
                runCatching { proc.destroy() }
            }
        }
    }

    /** Abre stream de escrita via ParcelFileDescriptor AIDL (com fallback para processo remoto). */
    suspend fun openOutputStream(path: String, append: Boolean): OutputStream? = withContext(Dispatchers.IO) {
        val stub = service ?: bindFileServiceSync()
        val pfd = stub?.let { runCatching { it.openWriteFd(path, append) }.getOrNull() }
        if (pfd != null) {
            return@withContext ParcelFileDescriptor.AutoCloseOutputStream(pfd)
        }
        val redirect = if (append) ">>" else ">"
        val proc = openRemoteProcess(arrayOf("sh", "-c", "cat $redirect ${shq(path)}")) ?: return@withContext null
        val stream = proc.outputStream
        object : java.io.FilterOutputStream(stream) {
            override fun close() {
                runCatching { stream.close() }
                runCatching { proc.waitFor(5, TimeUnit.SECONDS) }
                if (proc.isAlive) runCatching { proc.destroy() }
            }
        }
    }

    /** uid privilegiado ativo (2000 ADB / 0 root), ou -1. */
    suspend fun privilegedUid(): Int = withContext(Dispatchers.IO) {
        val stub = service ?: return@withContext serverUid()
        runCatching { stub.privilegedUid }.getOrDefault(serverUid())
    }

    /** Processo privilegiado (ShizukuRemoteProcess) mantido apenas como fallback. */
    fun openRemoteProcess(argv: Array<String>): Process? =
        runCatching { newProcessReflected(argv) }.getOrNull()

    private fun newProcessReflected(argv: Array<String>): Process? {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        method.isAccessible = true
        return method.invoke(null, argv, null, null) as? Process
    }

    private fun shq(path: String): String = "'" + path.replace("'", "'\\''") + "'"
}
