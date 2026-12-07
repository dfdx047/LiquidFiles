package com.dfdx047.liquidfiles.data.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import com.dfdx047.liquidfiles.data.backend.root.RootShell
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile as Zip4jFile
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/** Como tentar instalar. */
enum class InstallMode {
    /** Silencioso se Root/Shizuku estiver ativo; senão PackageInstaller nativo. */
    AUTO,

    /** Somente via Root/Shizuku (`pm install-create/write/commit`). */
    SILENT,

    /** Somente via PackageInstaller nativo (abre a UI do sistema). */
    NATIVE,
}

data class InstallOutcome(
    val success: Boolean,
    val message: String,
    val packageName: String? = null,
    /** true quando falta a permissão "Instalar apps desconhecidos" (modo NATIVE). */
    val needsUnknownAppsPermission: Boolean = false,
)

private data class Privileged(
    val exec: suspend (String) -> com.dfdx047.liquidfiles.data.backend.ShellResult?,
    val writeFile: (String) -> OutputStream?,
)

/**
 * Instalador completo: `.apk` individual, splits `.apks`, `.xapk` e `.apkm`
 * (extração dos APKs internos + instalação em sessão única + cópia de OBB),
 * com instalação silenciosa via Root/Shizuku (`pm install-create` /
 * `install-write` / `install-commit`) e fallback automático para o
 * [PackageInstaller] nativo.
 */
object PackageInstallManager {

    private val idSeq = AtomicInteger(1)
    private const val BUF = 1 shl 16
    private val VALID_PACKAGE_NAME = Regex("^[a-zA-Z0-9._]+$")

    private fun isValidPackageName(pkg: String): Boolean =
        pkg.isNotBlank() && !pkg.contains("..") && VALID_PACKAGE_NAME.matches(pkg)

    // ------------------------------------------------------------ API pública

    /**
     * Instala um arquivo da lista (`.apk`, `.apks`, `.xapk`, `.apkm`).
     * [onBytes]/[onItem] alimentam o progresso da tarefa.
     */
    suspend fun installFile(
        context: Context,
        file: File,
        mode: InstallMode,
        onBytes: (Long, Long, String) -> Unit = { _, _, _ -> },
        onItem: (String) -> Unit = {},
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val ext = file.name.substringAfterLast('.', "").lowercase()
        when (ext) {
            "apk" -> installApk(context, file, mode, onBytes, onItem)
            "apks", "xapk", "apkm" -> installBundle(context, file, mode, onBytes, onItem)
            else -> InstallOutcome(false, "Formato não suportado: .${ext}")
        }
    }

    /** Lote: instala em sequência (chamado dentro de uma única tarefa da fila). */
    suspend fun installBatch(
        context: Context,
        files: List<File>,
        mode: InstallMode,
        onBytes: (Long, Long, String) -> Unit = { _, _, _ -> },
        onItem: (String) -> Unit = {},
    ): List<Pair<File, InstallOutcome>> = withContext(Dispatchers.IO) {
        files.map { f ->
            onItem(f.name)
            f to installFile(context, f, mode, onBytes, onItem)
        }
    }

    /** Desinstala silenciosamente via Root/Shizuku; null se nenhum privilégio ativo. */
    suspend fun uninstallSilent(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPackageName(packageName)) return@withContext false
        val priv = privilegedShell() ?: return@withContext false
        val res = priv.exec("pm uninstall ${shellQuote(packageName)}") ?: return@withContext false
        res.isSuccess && res.outText.contains("Success", ignoreCase = true)
    }

    /** Limpa o cache de um app via Root/Shizuku (rm nas pastas cache). */
    suspend fun clearCacheSilent(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPackageName(packageName)) return@withContext false
        val priv = privilegedShell() ?: return@withContext false
        val cacheA = "/data/user/0/$packageName/cache"
        val cacheB = "/data/user_de/0/$packageName/cache"
        val cmd = "rm -rf ${shellQuote(cacheA)}/* ${shellQuote(cacheB)}/* 2>/dev/null; echo CACHE_DONE"
        val res = priv.exec(cmd) ?: return@withContext false
        res.outText.contains("CACHE_DONE")
    }

    /** Intent de configuração para a permissão "Instalar apps desconhecidos". */
    fun unknownAppsSettingsIntent(context: Context): Intent =
        Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )

    fun canRequestPackageInstalls(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true

    // ------------------------------------------------------------ APK único

    private suspend fun installApk(
        context: Context,
        apk: File,
        mode: InstallMode,
        onBytes: (Long, Long, String) -> Unit,
        onItem: (String) -> Unit,
    ): InstallOutcome {
        onItem(apk.name)
        if (!apk.canRead()) return InstallOutcome(false, "Arquivo ilegível: ${apk.name}")

        when (mode) {
            InstallMode.SILENT -> {
                val priv = privilegedShell()
                    ?: return InstallOutcome(false, "Root/Shizuku não ativo para instalação silenciosa")
                return runSilent(context, priv, listOf(apk), apk.length(), onBytes)
            }
            InstallMode.NATIVE -> return nativeInstall(context, listOf(apk), onBytes)
            InstallMode.AUTO -> {
                val priv = privilegedShell()
                if (priv != null) {
                    val r = runSilent(context, priv, listOf(apk), apk.length(), onBytes)
                    if (r.success) return r
                }
                return nativeInstall(context, listOf(apk), onBytes)
            }
        }
    }

    // ------------------------------------------------------------ pacotes split

    private suspend fun installBundle(
        context: Context,
        bundle: File,
        mode: InstallMode,
        onBytes: (Long, Long, String) -> Unit,
        onItem: (String) -> Unit,
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "inst_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            onItem("Extraindo ${bundle.name}…")
            val zf = Zip4jFile(bundle)
            zf.extractAll(tmp.absolutePath)

            val apks = tmp.walkTopDown().filter { it.isFile && it.extension.equals("apk", true) }
                .sortedWith(compareByDescending<File> { it.name.equals("base.apk", true) }.thenBy { it.name })
                .toList()
            if (apks.isEmpty()) return@withContext InstallOutcome(false, "Nenhum APK encontrado dentro de ${bundle.name}")

            val manifest = tmp.walkTopDown().firstOrNull { it.name.equals("manifest.json", true) }
            val packageName = manifest?.let { runCatching { JSONObject(it.readText()).optString("package_name") }.getOrNull() }
                ?.ifBlank { null }

            // OBB embutido (XAPK com pasta Android/obb)
            copyEmbeddedObb(context, tmp, packageName, onItem)

            val total = apks.sumOf { it.length() }
            when (mode) {
                InstallMode.SILENT -> {
                    val priv = privilegedShell()
                        ?: return@withContext InstallOutcome(false, "Root/Shizuku não ativo para instalação silenciosa")
                    runSilent(context, priv, apks, total, onBytes).copy(packageName = packageName)
                }
                InstallMode.NATIVE -> nativeInstall(context, apks, onBytes).copy(packageName = packageName)
                InstallMode.AUTO -> {
                    val priv = privilegedShell()
                    if (priv != null) {
                        val r = runSilent(context, priv, apks, total, onBytes)
                        if (r.success) return@withContext r.copy(packageName = packageName)
                    }
                    nativeInstall(context, apks, onBytes).copy(packageName = packageName)
                }
            }
        } catch (t: Throwable) {
            InstallOutcome(false, "Falha no pacote ${bundle.name}: ${t.message?.take(150) ?: t.javaClass.simpleName}")
        } finally {
            runCatching { tmp.deleteRecursively() }
        }
    }

    /** Copia a pasta Android/obb do bundle extraído para /storage/emulated/0/Android/obb/<pkg>/. */
    private fun copyEmbeddedObb(context: Context, tmp: File, packageName: String?, onItem: (String) -> Unit) {
        if (packageName == null) return
        val obbRoot = File(tmp, "Android/obb")
        if (!obbRoot.isDirectory) return
        val destBase = File("/storage/emulated/0/Android/obb/$packageName")
        val priv = privilegedShell()
        obbRoot.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.absolutePath.removePrefix(obbRoot.absolutePath).trimStart('/')
            val dest = File(destBase, rel)
            onItem("Copiando OBB ${f.name}…")
            val ok = runCatching {
                dest.parentFile?.mkdirs()
                f.inputStream().use { i -> dest.outputStream().use { o -> i.copyTo(o, BUF) } }
                true
            }.getOrDefault(false) || (priv != null && runCatching {
                dest.parentFile?.mkdirs()
                priv.writeFile(dest.absolutePath)?.use { o -> f.inputStream().use { it.copyTo(o, BUF) } }
                true
            }.getOrDefault(false))
            if (!ok) onItem("Aviso: não foi possível copiar a OBB ${f.name}")
        }
    }

    // ------------------------------------------------------------ instalação silenciosa (Root/Shizuku)

    private fun privilegedShell(): Privileged? {
        // Root ativo: o binário `su` existe e responde com uid 0
        if (RootShell.probeAvailability() != com.dfdx047.liquidfiles.data.backend.root.RootStatus.UNAVAILABLE &&
            runCatching { RootShell.execDetached("id -u", 4000) }
                .getOrNull()?.let { it.isSuccess && it.outText.trim() == "0" } == true
        ) {
            return Privileged(
                exec = { cmd -> RootShell.execDetached(cmd, 60_000) },
                writeFile = { path -> RootShell.openWriteProcessStream(path, append = false) },
            )
        }
        // Shizuku pronto
        if (ShizukuManager.isReady()) {
            return Privileged(
                exec = { cmd -> ShizukuManager.exec(cmd, 60_000) },
                writeFile = { path ->
                    ShizukuManager.openRemoteProcess(arrayOf("/system/bin/sh", "-c", "cat > ${shellQuote(path)}"))
                        ?.outputStream
                },
            )
        }
        return null
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /**
     * Instala via `pm install-create` / `pm install-write` / `pm install-commit`.
     * Os APKs são copiados para /data/local/tmp (legível pelo shell privilegiado).
     */
    private suspend fun runSilent(
        context: Context,
        priv: Privileged,
        apks: List<File>,
        totalSize: Long,
        onBytes: (Long, Long, String) -> Unit,
    ): InstallOutcome {
        val stamp = System.currentTimeMillis()
        val remoteDir = "/data/local/tmp/lf_inst_$stamp"
        val mkdir = priv.exec("mkdir -p $remoteDir && echo MKDIR_OK")
            ?: return InstallOutcome(false, "Shell privilegiado indisponível")
        if (!mkdir.outText.contains("MKDIR_OK")) return InstallOutcome(false, "Falha ao criar pasta temporária")

        try {
            // 1) Copia os APKs para o diretório temporário com progresso
            var copied = 0L
            for (apk in apks) {
                val remote = "$remoteDir/${apk.name}"
                val out = priv.writeFile(remote) ?: return InstallOutcome(false, "Falha ao gravar ${apk.name}")
                out.use { o ->
                    FileInputStream(apk).use { i ->
                        val buf = ByteArray(BUF)
                        while (true) {
                            val n = i.read(buf)
                            if (n <= 0) break
                            o.write(buf, 0, n)
                            copied += n
                            onBytes(copied, totalSize, apk.name)
                        }
                    }
                }
            }

            // 2) install-create
            val installerPkg = context.packageName
            val create = priv.exec("pm install-create -r -S $totalSize -i $installerPkg --user 0")
                ?: return InstallOutcome(false, "pm install-create falhou (shell?)")
            val sessionId = Regex("""(\d+)""").find(create.outText)?.value
            if (sessionId == null) {
                return InstallOutcome(false, "Não foi possível criar a sessão: ${create.outText.ifBlank { create.err }.take(150)}")
            }

            // 3) install-write de cada split
            apks.forEachIndexed { index, apk ->
                val splitName = apk.name.substringBeforeLast('.', "split$index")
                val write = priv.exec("pm install-write $sessionId ${shellQuote(splitName)} $remoteDir/${shellQuote(apk.name)}")
                if (write == null || !write.isSuccess) {
                    priv.exec("pm install-abort $sessionId")
                    return InstallOutcome(false, "install-write falhou em ${apk.name}: ${write?.err?.take(150) ?: "sem resposta"}")
                }
            }

            // 4) install-commit
            val commit = priv.exec("pm install-commit $sessionId")
                ?: return InstallOutcome(false, "pm install-commit sem resposta")
            val text = commit.outText + "\n" + commit.err
            return if (commit.isSuccess && text.contains("Success", ignoreCase = true)) {
                InstallOutcome(true, "Instalado (silencioso via Root/Shizuku)")
            } else {
                // falha conhecida: tenta extrair mensagem
                val msg = Regex("""Failure \[([^\]]+)]""").find(text)?.groupValues?.get(1)
                InstallOutcome(false, msg ?: text.trim().take(200).ifBlank { "install-commit falhou" })
            }
        } finally {
            runCatching { priv.exec("rm -rf $remoteDir") }
        }
    }

    // ------------------------------------------------------------ instalação nativa (PackageInstaller)

    private suspend fun nativeInstall(
        context: Context,
        apks: List<File>,
        onBytes: (Long, Long, String) -> Unit,
    ): InstallOutcome {
        if (!canRequestPackageInstalls(context)) {
            return InstallOutcome(
                success = false,
                message = "Permita a instalação de apps desconhecidos para este app",
                needsUnknownAppsPermission = true,
            )
        }
        return withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { cont ->
                val id = idSeq.getAndIncrement()
                val action = "${context.packageName}.INSTALL_RESULT_$id"
                // Caminho estável entre versões: PackageManager.getPackageInstaller()
                val installer = context.packageManager.packageInstaller

                var session: PackageInstaller.Session? = null
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        val status = intent?.getIntExtra(
                            PackageInstaller.EXTRA_STATUS,
                            PackageInstaller.STATUS_FAILURE,
                        ) ?: PackageInstaller.STATUS_FAILURE
                        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                            val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent?.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent?.getParcelableExtra(Intent.EXTRA_INTENT)
                            }
                            if (confirm != null) {
                                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                val started = runCatching { context.startActivity(confirm) }.isSuccess
                                if (started) return
                            }
                        }
                        runCatching { context.unregisterReceiver(this) }
                        val msg = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        if (cont.isActive) {
                            cont.resume(
                                if (status == PackageInstaller.STATUS_SUCCESS) {
                                    InstallOutcome(true, "Instalado (PackageInstaller)", intent?.getStringExtra("pkg"))
                                } else {
                                    InstallOutcome(false, msg ?: "Instalação falhou (status $status)")
                                }
                            )
                        }
                    }
                }

                val filter = IntentFilter(action)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    context.registerReceiver(receiver, filter)
                }

                try {
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                    params.setAppPackageName(null)
                    val sessionId = installer.createSession(params)
                    val s = installer.openSession(sessionId)
                    session = s
                    val total = apks.sumOf { it.length() }
                    var written = 0L
                    for (apk in apks) {
                        val writeSize = apk.length().takeIf { it > 0L } ?: -1L
                        val os = s.openWrite(apk.name, 0L, writeSize)
                        try {
                            FileInputStream(apk).use { i ->
                                val buf = ByteArray(BUF)
                                while (true) {
                                    val n = i.read(buf)
                                    if (n <= 0) break
                                    os.write(buf, 0, n)
                                    written += n
                                    onBytes(written, total, apk.name)
                                }
                            }
                            os.flush()
                            s.fsync(os)
                        } finally {
                            runCatching { os.close() }
                        }
                    }
                    val piFlags = PendingIntentCompat.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) android.app.PendingIntent.FLAG_MUTABLE else 0
                    val pi = PendingIntentCompat.getBroadcast(
                        context, id,
                        Intent(action).setPackage(context.packageName).putExtra("pkg", null as String?),
                        piFlags,
                    )
                    s.commit(pi.intentSender)
                    runCatching { s.close() }
                } catch (t: Throwable) {
                    runCatching { session?.abandon() }
                    runCatching { context.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(InstallOutcome(false, t.message?.take(200) ?: t.javaClass.simpleName))
                }

                cont.invokeOnCancellation {
                    runCatching { session?.abandon() }
                    runCatching { context.unregisterReceiver(receiver) }
                }
            }
        }
    }
}

/** Evita import direto de PendingIntent (mesma API, clareza). */
private object PendingIntentCompat {
    const val FLAG_UPDATE_CURRENT = android.app.PendingIntent.FLAG_UPDATE_CURRENT
    const val FLAG_IMMUTABLE = android.app.PendingIntent.FLAG_IMMUTABLE
    fun getBroadcast(
        context: Context,
        requestCode: Int,
        intent: Intent,
        flags: Int,
    ) = android.app.PendingIntent.getBroadcast(context, requestCode, intent, flags)
}