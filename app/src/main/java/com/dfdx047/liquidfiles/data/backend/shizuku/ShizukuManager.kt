package com.dfdx047.liquidfiles.data.backend.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.dfdx047.liquidfiles.BuildConfig
import com.dfdx047.liquidfiles.data.backend.ShellResult
import com.dfdx047.liquidfiles.shizuku.IShizukuFileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

enum class ShizukuStatus { NOT_INSTALLED, NOT_RUNNING, NEED_PERMISSION, CONNECTED }

data class ShizukuState(val status: ShizukuStatus, val uid: Int = -1) {
    /** uid do servidor: 2000 = ADB/shell, 0 = root. */
    val isRootPrivilege: Boolean get() = uid == 0
}

/**
 * Gerencia o ciclo de vida do Shizuku: detecção em tempo real (instalado /
 * rodando / autorizado), pedido de permissão e binding do User Service AIDL.
 */
object ShizukuManager {

    const val SHIZUKU_PACKAGE = "moe.shizuku.manager"

    private var appContext: Context? = null
    private var listenersRegistered = false

    private var connection: ServiceConnection? = null
    @Volatile private var service: IShizukuFileService? = null
    @Volatile private var bound = false
    @Volatile private var bindLatch: CountDownLatch? = null

    private const val BIND_TIMEOUT_MS = 4000L

    /** Atualizado quando o estado muda (binder received/dead, permissão). */
    var stateListener: ((ShizukuState) -> Unit)? = null

    /** Resultado do pedido de permissão (requestCode, grantResult). */
    var permissionListener: ((granted: Boolean) -> Unit)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        if (!listenersRegistered) {
            listenersRegistered = true
            runCatching {
                Shizuku.addBinderReceivedListenerSticky({ notifyState() }, android.os.Handler(android.os.Looper.getMainLooper()))
            }
            runCatching {
                Shizuku.addBinderDeadListener({
                    service = null
                    bound = false
                    notifyState()
                }, android.os.Handler(android.os.Looper.getMainLooper()))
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
        if (!isInstalled()) return ShizukuState(ShizukuStatus.NOT_INSTALLED)
        if (!isServerRunning()) return ShizukuState(ShizukuStatus.NOT_RUNNING)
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
     * Liga o User Service via Shizuku (roda com privilégio do servidor:
     * uid 2000 ADB ou uid 0 root). O callback recebe o stub pronto ou null.
     */
    fun bindFileService(onReady: ((IShizukuFileService?) -> Unit)? = null) {
        val ctx = appContext ?: run { onReady?.invoke(null); return }
        if (service != null) { onReady?.invoke(service); return }
        if (bound) { bindLatch?.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS); onReady?.invoke(service); return }
        if (!isReady()) { onReady?.invoke(null); return }

        val args = Shizuku.UserServiceArgs(
            ComponentName(ctx.packageName, LiquidFilesUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("files")
            .version(1)
            .debuggable(BuildConfig.DEBUG)

        val latch = CountDownLatch(1)
        bindLatch = latch

        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val stub = binder?.let { runCatching { IShizukuFileService.Stub.asInterface(it) }.getOrNull() }
                service = stub
                bound = true
                latch.countDown()
                onReady?.invoke(stub)
                notifyState()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
                bound = false
                latch.countDown()
                notifyState()
            }
        }
        connection = conn
        runCatching {
            Shizuku.bindUserService(args, conn)
            bound = true
        }.onFailure {
            bound = false
            latch.countDown()
            onReady?.invoke(null)
        }
    }

    /** Versão bloqueante (chamar fora da main thread): espera o bind por até ~4s. */
    fun bindFileServiceSync(timeoutMs: Long = 4000): IShizukuFileService? {
        if (service != null) return service
        bindFileService()
        bindLatch?.await(timeoutMs, TimeUnit.MILLISECONDS)
        return service
    }

    fun unbindFileService() {
        val ctx = appContext ?: return
        val conn = connection ?: return
        runCatching { Shizuku.unbindUserService(args(), conn, true) }
        service = null
        bound = false
        connection = null
    }

    private fun args(): Shizuku.UserServiceArgs {
        val ctx = appContext!!
        return Shizuku.UserServiceArgs(
            ComponentName(ctx.packageName, LiquidFilesUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("files")
            .version(1)
            .debuggable(BuildConfig.DEBUG)
    }

    /** Executa um comando shell com o privilégio do Shizuku. Retorna null se indisponível. */
    suspend fun exec(cmd: String, timeoutHintMs: Long = 25000): ShellResult? =
        withContext(Dispatchers.IO) {
            var stub = service
            if (stub == null) stub = bindFileServiceSync()
            val s = stub ?: return@withContext null
            runCatching {
                val raw = s.exec(cmd) ?: return@withContext null
                val parts = raw.split('\u0001')
                val code = parts.getOrNull(0)?.toIntOrNull() ?: -1
                val out = parts.getOrNull(1)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
                val err = parts.getOrNull(2) ?: ""
                ShellResult(code, out, err)
            }.getOrNull()
        }

    /** uid privilegiado ativo (2000 ADB / 0 root), ou -1. */
    suspend fun privilegedUid(): Int = withContext(Dispatchers.IO) {
        val stub = service ?: return@withContext serverUid()
        runCatching { stub.getPrivilegedUid() }.getOrDefault(serverUid())
    }

    /** Processo privilegiado (ShizukuRemoteProcess) para streams. */
    fun openRemoteProcess(argv: Array<String>): Process? =
        runCatching { newProcessReflected(argv) }.getOrNull()

    @Suppress("UNCHECKED_CAST")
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
}