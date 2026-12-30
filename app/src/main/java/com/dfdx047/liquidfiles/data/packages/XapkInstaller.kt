// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.packages

import com.dfdx047.liquidfiles.data.io.ProgressThrottle
import com.dfdx047.liquidfiles.data.io.TransferIo
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import com.dfdx047.liquidfiles.data.backend.adb.PrivilegedShellRouter
import com.dfdx047.liquidfiles.data.backend.saf.SafFileBackend
import com.dfdx047.liquidfiles.data.backend.shq
import com.dfdx047.liquidfiles.data.settings.SettingsRepository
import com.dfdx047.liquidfiles.ui.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.IOException

/**
 * Resultado da submissão de instalação de um pacote `.apk`, `.xapk`, `.apks` ou `.apkm`.
 */
sealed class InstallOutcome {
    /** O app ainda não possui permissão para solicitar instalações desconhecidas. */
    data class PermissionRequired(val settingsIntent: Intent) : InstallOutcome()

    /** Nenhuma ABI do pacote é compatível com o dispositivo atual. */
    data class AbiConflict(
        val unsupportedAbis: List<String>,
        val supportedAbis: List<String>,
    ) : InstallOutcome()

    /** Sessão enviada ao sistema operacional (aguardando confirmação/conclusão via [XapkInstaller.statusEvents]). */
    data class SessionCommitted(
        val sessionId: Int,
        val installedSplits: List<String>,
        val obbCopiedCount: Int,
        val obbWarning: String? = null,
    ) : InstallOutcome()

    /** Falha antes ou durante o envio da sessão ao [PackageInstaller]. */
    data class Failed(
        val message: String,
        val cause: Throwable? = null,
    ) : InstallOutcome()
}

/**
 * Evento assíncrono emitido pelo [PackageInstallReceiver] com o retorno do [PackageInstaller].
 */
data class InstallStatusEvent(
    val sessionId: Int,
    val status: Int,
    val packageName: String?,
    val message: String?,
    val confirmIntent: Intent? = null,
) {
    val isSuccess: Boolean
        get() = status == PackageInstaller.STATUS_SUCCESS

    val isPendingUserAction: Boolean
        get() = status == PackageInstaller.STATUS_PENDING_USER_ACTION
}

/**
 * Receiver explícito que recebe o status da sessão do [PackageInstaller] e dispara
 * a UI de confirmação do sistema quando o status é [PackageInstaller.STATUS_PENDING_USER_ACTION].
 */
class PackageInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val packageName = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        val confirmIntent = if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            extractConfirmIntent(intent)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            null
        }

        XapkInstaller.emitStatus(
            InstallStatusEvent(
                sessionId = sessionId,
                status = status,
                packageName = packageName,
                message = message,
                confirmIntent = confirmIntent,
            )
        )
    }

    private fun extractConfirmIntent(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
    }
}

/**
 * Instalador unificado de `.apk`, `.xapk`, `.apks` e `.apkm` via [PackageInstaller.Session].
 */
object XapkInstaller {

    const val ACTION_INSTALL_STATUS = "com.dfdx047.liquidfiles.action.PACKAGE_INSTALL_STATUS"
    /** Streaming direto para a PackageInstaller.Session com buffer de 1 MB. */
    private const val COPY_BUFFER_SIZE = TransferIo.BUFFER_SIZE

    private val _statusEvents = MutableSharedFlow<InstallStatusEvent>(extraBufferCapacity = 16)
    val statusEvents: SharedFlow<InstallStatusEvent> = _statusEvents.asSharedFlow()

    internal fun emitStatus(event: InstallStatusEvent) {
        _statusEvents.tryEmit(event)
    }

    /** Verifica se o usuário concedeu permissão de instalar apps desconhecidos. */
    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /** Constrói o [Intent] de Configurações para solicitar `REQUEST_INSTALL_PACKAGES`. */
    fun buildInstallPermissionIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Instala um `.apk` ou múltiplos splits de `.xapk`/`.apks`/`.apkm` em [Dispatchers.IO].
     *
     * - Verifica `canRequestPackageInstalls`.
     * - Copia eventuais arquivos `.obb` para `/storage/emulated/0/Android/obb/<packageName>/`
     *   (emitindo aviso amigável sem abortar caso o sistema restrinja escrita em `Android/obb`).
     * - Cria sessão `MODE_FULL_INSTALL`, grava os APKs compatíveis e comita disparando a
     *   confirmação do sistema via [PackageInstallReceiver].
     */
    /**
     * Limita as atualizações de progresso (80 ms ou 1%, sempre na troca de
     * split e no fim) — antes cada bloco disparava recomposição da UI.
     */
    private fun throttled(
        cb: ((String, Long, Long) -> Unit)?,
    ): ((String, Long, Long) -> Unit)? {
        cb ?: return null
        val throttle = ProgressThrottle()
        var lastEntry: String? = null
        return { entry, written, total ->
            val changed = entry != lastEntry
            lastEntry = entry
            if (throttle.shouldEmit(written, total, force = changed)) cb(entry, written, total)
        }
    }

    suspend fun install(
        context: Context,
        archivePath: String,
        inspected: InspectedPackage? = null,
        selectedSplitFileNames: Set<String>? = null,
        onProgress: ((currentEntry: String, bytesWritten: Long, totalBytes: Long) -> Unit)? = null,
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val onProgress = throttled(onProgress)
        if (!canRequestPackageInstalls(context)) {
            return@withContext InstallOutcome.PermissionRequired(
                buildInstallPermissionIntent(context)
            )
        }

        val sourceFile = File(archivePath).absoluteFile
        if (!sourceFile.isFile) {
            return@withContext InstallOutcome.Failed(
                tr("Arquivo não encontrado: $archivePath", "File not found: $archivePath", "Archivo no encontrado: $archivePath"),
            )
        }

        val pkg = try {
            inspected ?: PackageInspector.inspect(context, sourceFile.absolutePath)
        } catch (e: Exception) {
            return@withContext InstallOutcome.Failed(
                message = e.message ?: tr(
                    "Falha ao inspecionar o pacote antes da instalação.",
                    "Failed to inspect package before installation.",
                    "Error al inspeccionar el paquete antes de instalar.",
                ),
                cause = e,
            )
        }

        if (pkg.hasAbiConflict && selectedSplitFileNames == null) {
            return@withContext InstallOutcome.AbiConflict(
                unsupportedAbis = pkg.unsupportedAbis,
                supportedAbis = Build.SUPPORTED_ABIS.toList(),
            )
        }

        val splitsToInstall = selectSplitsToInstall(pkg, selectedSplitFileNames)
        if (splitsToInstall.isEmpty()) {
            return@withContext InstallOutcome.Failed(
                tr(
                    "Nenhum APK compatível foi selecionado para instalação.",
                    "No compatible APK was selected for installation.",
                    "No se seleccionó ningún APK compatible para instalar.",
                ),
            )
        }

        // Copia OBBs antes de comitar a sessão (com fallback Shizuku/ADB/Root/SAF em Android 11+).
        val (obbCopiedCount, obbWarning) = if (pkg.kind != PackageKind.APK && pkg.obbs.isNotEmpty()) {
            copyObbsBestEffort(context, sourceFile, pkg)
        } else {
            0 to null
        }

        val packageInstaller = context.packageManager.packageInstaller
        val totalBytes = splitsToInstall.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            if (pkg.packageName.isNotBlank()) {
                setAppPackageName(pkg.packageName)
            }
            if (totalBytes > 0L) {
                setSize(totalBytes)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }

        var sessionId = -1
        var session: PackageInstaller.Session? = null
        try {
            sessionId = packageInstaller.createSession(params)
            session = packageInstaller.openSession(sessionId)

            if (pkg.kind == PackageKind.APK) {
                writeSingleApkToSession(
                    session = session,
                    apkFile = sourceFile,
                    onProgress = onProgress,
                )
            } else {
                writeContainerSplitsToSession(
                    session = session,
                    archiveFile = sourceFile,
                    splits = splitsToInstall,
                    totalBytes = totalBytes,
                    onProgress = onProgress,
                )
            }

            val callbackIntent = Intent(context, PackageInstallReceiver::class.java).apply {
                action = ACTION_INSTALL_STATUS
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                callbackIntent,
                pendingFlags,
            )

            session.commit(pendingIntent.intentSender)
            session.close()
            session = null

            InstallOutcome.SessionCommitted(
                sessionId = sessionId,
                installedSplits = splitsToInstall.map { it.fileName },
                obbCopiedCount = obbCopiedCount,
                obbWarning = obbWarning,
            )
        } catch (e: Exception) {
            runCatching { session?.abandon() }
            if (sessionId >= 0) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            InstallOutcome.Failed(
                message = e.message ?: tr(
                    "Falha ao preparar a instalação do pacote.",
                    "Failed to prepare package installation.",
                    "Error al preparar la instalación del paquete.",
                ),
                cause = e,
            )
        } finally {
            runCatching { session?.close() }
        }
    }

    // ------------------------------------------------------------------
    // Seleção de splits compatíveis
    // ------------------------------------------------------------------

    private fun selectSplitsToInstall(
        pkg: InspectedPackage,
        selectedSplitFileNames: Set<String>?,
    ): List<SplitInfo> {
        if (selectedSplitFileNames != null) {
            return pkg.splits.filter {
                it.fileName in selectedSplitFileNames || it.entryPath in selectedSplitFileNames
            }
        }

        val supportedOrder = Build.SUPPORTED_ABIS
        val chosen = mutableListOf<SplitInfo>()

        // 1. Base
        chosen += pkg.splits.filter { it.category == SplitCategory.BASE }

        // 2. Todos os splits compatíveis da ABI prioritária (inclui Dynamic Feature Modules).
        val compatibleAbis = pkg.splits.filter {
            it.category == SplitCategory.ABI && it.isCompatible
        }
        if (compatibleAbis.isNotEmpty()) {
            val bestAbiValue = compatibleAbis.minByOrNull { split ->
                val idx = supportedOrder.indexOf(split.value)
                if (idx >= 0) idx else Int.MAX_VALUE
            }?.value
            if (bestAbiValue != null) {
                chosen += compatibleAbis.filter { it.value == bestAbiValue }
            }
        }

        // 3. DPI compatível (nodpi/anydpi + todos os splits da densidade específica prioritária)
        val compatibleDpis = pkg.splits.filter {
            it.category == SplitCategory.DPI && it.isCompatible
        }
        val universalDpis = compatibleDpis.filter { it.value == "nodpi" || it.value == "anydpi" }
        val bestSpecificDpiValue = compatibleDpis.firstOrNull {
            it.value != "nodpi" && it.value != "anydpi"
        }?.value
        chosen += universalDpis
        if (bestSpecificDpiValue != null) {
            chosen += compatibleDpis.filter { it.value == bestSpecificDpiValue }
        }

        // 4. Idiomas compatíveis
        chosen += pkg.splits.filter { it.category == SplitCategory.LANG && it.isCompatible }

        // 5. Outros (feature modules / asset packs compatíveis)
        chosen += pkg.splits.filter { it.category == SplitCategory.OTHER && it.isCompatible }

        return chosen.distinctBy { it.entryPath }
    }

    // ------------------------------------------------------------------
    // Escrita na sessão do PackageInstaller
    // ------------------------------------------------------------------

    private fun writeSingleApkToSession(
        session: PackageInstaller.Session,
        apkFile: File,
        onProgress: ((currentEntry: String, bytesWritten: Long, totalBytes: Long) -> Unit)?,
    ) {
        val size = apkFile.length().coerceAtLeast(0L)
        val writeSize = if (size > 0L) size else -1L
        onProgress?.invoke(apkFile.name, 0L, size)
        var written = 0L
        session.openWrite(sanitizeSplitSessionName(apkFile.name, 0), 0L, writeSize).use { out ->
            apkFile.inputStream().use { input ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    written += read
                    onProgress?.invoke(apkFile.name, written, size)
                }
            }
            session.fsync(out)
        }
    }

    private fun writeContainerSplitsToSession(
        session: PackageInstaller.Session,
        archiveFile: File,
        splits: List<SplitInfo>,
        totalBytes: Long,
        onProgress: ((currentEntry: String, bytesWritten: Long, totalBytes: Long) -> Unit)?,
    ) {
        var writtenTotal = 0L
        val usedSessionNames = mutableSetOf<String>()

        ZipFile(archiveFile).use { zip ->
            splits.forEachIndexed { index, split ->
                val header = zip.fileHeaders.firstOrNull { header ->
                    !header.isDirectory && header.fileName.replace('\\', '/') == split.entryPath
                } ?: throw IOException(
                    tr(
                        "Split não encontrado no pacote: ${split.entryPath}",
                        "Split not found in package: ${split.entryPath}",
                        "Split no encontrado en el paquete: ${split.entryPath}",
                    ),
                )

                var sessionName = sanitizeSplitSessionName(split.fileName, index)
                while (!usedSessionNames.add(sessionName)) {
                    sessionName = "${index}_$sessionName"
                }

                val entrySize = header.uncompressedSize.takeIf { it > 0L } ?: -1L
                onProgress?.invoke(split.fileName, writtenTotal, totalBytes)

                session.openWrite(sessionName, 0L, entrySize).use { out ->
                    zip.getInputStream(header).use { input ->
                        val buffer = ByteArray(COPY_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            writtenTotal += read
                            onProgress?.invoke(split.fileName, writtenTotal, totalBytes)
                        }
                    }
                    session.fsync(out)
                }
            }
        }
    }

    private fun sanitizeSplitSessionName(rawName: String, index: Int): String {
        val cleaned = rawName.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return if (cleaned.isBlank()) "split_$index.apk" else cleaned
    }

    // ------------------------------------------------------------------
    // Cópia best-effort de arquivos .obb
    // ------------------------------------------------------------------

    private suspend fun copyObbsBestEffort(
        context: Context,
        archiveFile: File,
        pkg: InspectedPackage,
    ): Pair<Int, String?> {
        val packageName = pkg.packageName.trim()
        if (packageName.isBlank()) {
            return 0 to tr(
                "Arquivos OBB não puderam ser copiados porque o nome do pacote não foi identificado.",
                "OBB files could not be copied because the package name could not be identified.",
                "No se pudieron copiar los archivos OBB porque no se identificó el nombre del paquete.",
            )
        }

        val externalRoot = Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")
        val canonicalRoot = externalRoot.canonicalFile
        var copiedCount = 0
        var lastRestricted = false
        val safBackend = findObbSafBackend(context)

        return try {
            ZipFile(archiveFile).use { zip ->
                for (obb in pkg.obbs) {
                    val header = zip.fileHeaders.firstOrNull { header ->
                        !header.isDirectory && header.fileName.replace('\\', '/') == obb.entryPath
                    } ?: continue

                    val relPath = normalizeObbRelativePath(obb, packageName) ?: continue
                    val destFile = safeResolveRelative(canonicalRoot, relPath)

                    val directOk = runCatching {
                        val parent = destFile.parentFile
                        if (parent != null && !parent.isDirectory && !parent.mkdirs()) return@runCatching false
                        zip.getInputStream(header).use { input ->
                            destFile.outputStream().use { output ->
                                input.copyTo(output, COPY_BUFFER_SIZE)
                            }
                        }
                        true
                    }.getOrDefault(false)

                    val privOk = if (!directOk) {
                        val provider = PrivilegedShellRouter.bestAvailable()
                        if (provider != null) {
                            runCatching {
                                val parentPath = destFile.parentFile?.absolutePath
                                    ?: "$canonicalRoot/Android/obb/$packageName"
                                provider.exec("mkdir -p -- ${shq(parentPath)}")
                                val out = provider.openOutputStream(destFile.absolutePath, append = false)
                                    ?: return@runCatching false
                                zip.getInputStream(header).use { input ->
                                    out.use { output -> input.copyTo(output, COPY_BUFFER_SIZE) }
                                }
                                true
                            }.getOrDefault(false)
                        } else {
                            false
                        }
                    } else {
                        false
                    }

                    val safOk = if (!directOk && !privOk && safBackend != null) {
                        val (backend, basePrefix) = safBackend
                        runCatching {
                            val safRel = relPath.removePrefix(basePrefix).trimStart('/')
                            val safParent = safRel.substringBeforeLast('/', "")
                            if (safParent.isNotEmpty()) backend.mkdir(safParent)
                            val out = backend.openOutputStream(safRel, append = false) ?: return@runCatching false
                            zip.getInputStream(header).use { input ->
                                out.use { output -> input.copyTo(output, COPY_BUFFER_SIZE) }
                            }
                            true
                        }.getOrDefault(false)
                    } else {
                        false
                    }

                    if (directOk || privOk || safOk) {
                        copiedCount++
                    } else {
                        lastRestricted = true
                    }
                }
            }
            if (lastRestricted && copiedCount < pkg.obbs.size) {
                copiedCount to friendlyObbRestrictionMessage(packageName)
            } else {
                copiedCount to null
            }
        } catch (_: SecurityException) {
            copiedCount to friendlyObbRestrictionMessage(packageName)
        } catch (_: IOException) {
            copiedCount to friendlyObbRestrictionMessage(packageName)
        } catch (e: Exception) {
            copiedCount to (
                tr(
                    "Aviso ao copiar dados OBB para Android/obb/$packageName: ",
                    "Warning copying OBB data to Android/obb/$packageName: ",
                    "Aviso al copiar datos OBB a Android/obb/$packageName: ",
                ) + (e.message ?: tr("acesso restrito pelo sistema.", "access restricted by system.", "acceso restringido por el sistema."))
                )
        } finally {
            runCatching { safBackend?.first?.close() }
        }
    }

    private fun normalizeObbRelativePath(obb: ObbInfo, packageName: String): String? {
        val raw = obb.targetRelativePath.replace('\\', '/').trimStart('/')
        val candidate = if (raw.isNotBlank()) raw else "Android/obb/$packageName/${obb.entryPath.substringAfterLast('/')}"
        val parts = candidate.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    private fun safeResolveRelative(rootDir: File, relativePath: String): File {
        val canonicalRoot = rootDir.canonicalFile
        val target = File(canonicalRoot, relativePath).canonicalFile
        val prefix = canonicalRoot.path + File.separator
        if (!target.path.startsWith(prefix)) {
            throw IOException(
                tr(
                    "Caminho de OBB inválido (Zip Slip): $relativePath",
                    "Invalid OBB path (Zip Slip): $relativePath",
                    "Ruta OBB inválida (Zip Slip): $relativePath",
                ),
            )
        }
        return target
    }

    private fun findObbSafBackend(context: Context): Pair<SafFileBackend, String>? {
        val folders = SettingsRepository.settings.value.safFolders
        for (folder in folders) {
            val decoded = Uri.decode(folder.uri)
            val tail = decoded.substringAfterLast(':')
            val prefix = when {
                tail.equals("Android/obb", ignoreCase = true) || tail.endsWith("/Android/obb", ignoreCase = true) ->
                    "Android/obb/"
                tail.equals("Android", ignoreCase = true) || tail.endsWith("/Android", ignoreCase = true) ->
                    "Android/"
                else -> continue
            }
            val uri = runCatching { Uri.parse(folder.uri) }.getOrNull() ?: continue
            val doc = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
            if (doc != null && doc.canWrite()) {
                return SafFileBackend(context, uri, folder.label) to prefix
            }
        }
        return null
    }

    private fun friendlyObbRestrictionMessage(packageName: String): String = tr(
        "O Android restringiu a escrita direta em Android/obb/$packageName. O aplicativo será instalado normalmente; ative Shizuku, ADB Direto, Root ou conecte Android/obb via SAF para copiar os arquivos .obb.",
        "Android restricted direct writing to Android/obb/$packageName. The app will install normally; enable Shizuku, Direct ADB, Root, or connect Android/obb via SAF to copy the .obb files.",
        "Android restringió la escritura directa en Android/obb/$packageName. La app se instalará con normalidad; activa Shizuku, ADB Directo, Root o conecta Android/obb vía SAF para copiar los archivos .obb.",
    )

    // ------------------------------------------------------------------
    // Desinstalação e limpeza de cache silenciosas (Root / Shizuku / ADB)
    // ------------------------------------------------------------------

    private val VALID_PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

    suspend fun uninstallSilent(packageName: String): Boolean = withContext(Dispatchers.IO) {
        val pkg = packageName.trim()
        if (!VALID_PACKAGE_NAME.matches(pkg)) return@withContext false
        val provider = PrivilegedShellRouter.bestAvailable() ?: return@withContext false
        provider.exec("pm uninstall --user 0 ${shq(pkg)}", 25_000)?.isSuccess == true
    }

    suspend fun clearCacheSilent(packageName: String): Boolean = withContext(Dispatchers.IO) {
        val pkg = packageName.trim()
        if (!VALID_PACKAGE_NAME.matches(pkg)) return@withContext false
        val provider = PrivilegedShellRouter.bestAvailable() ?: return@withContext false
        val q = shq(pkg)
        provider.exec("rm -rf /data/user/0/$q/cache/* /data/user/0/$q/code_cache/*", 20_000)?.isSuccess == true
    }
}
