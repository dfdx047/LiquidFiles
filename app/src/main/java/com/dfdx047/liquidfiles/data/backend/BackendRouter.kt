package com.dfdx047.liquidfiles.data.backend

import android.content.Context
import android.net.Uri
import com.dfdx047.liquidfiles.data.backend.root.RootFileBackend
import com.dfdx047.liquidfiles.data.backend.saf.SafFileBackend
import com.dfdx047.liquidfiles.data.backend.saf.SafStore
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuFileBackend
import com.dfdx047.liquidfiles.data.backend.shizuku.ShizukuManager

/**
 * Escolhe o backend adequado para um caminho/mode. A heurística [routeFor]
 * decide automaticamente entre LOCAL, ROOT e SHIZUKU conforme o caminho e a
 * disponibilidade de cada privilégio.
 */
class BackendRouter(private val context: Context) {

    /** Backend para um mode específico; null se o privilégio não estiver ativo. */
    fun backendFor(mode: BackendMode, safRootId: String? = null): FileBackend? = when (mode) {
        BackendMode.LOCAL -> LocalFileBackend()
        BackendMode.ROOT -> RootFileBackend()
        BackendMode.SHIZUKU -> if (ShizukuManager.isReady()) ShizukuFileBackend() else null
        BackendMode.SAF -> {
            val root = safRootId?.let { SafStore.find(context, it) }
            root?.let { SafFileBackend(context, Uri.parse(it.uri), it.displayName) }
        }
    }

    /**
     * Heurística automática de roteamento para um caminho:
     *  - /Android/data e /Android/obb → SHIZUKU (se disponível) senão LOCAL
     *  - raiz do sistema /data /system /vendor... → ROOT (se disponível)
     *  - demais → LOCAL
     */
    fun routeFor(path: String): BackendMode {
        val normalized = path.trimEnd('/').ifBlank { "/" }
        val androidDataPrefixes = listOf(
            "/storage/emulated/0/Android/data",
            "/storage/emulated/0/Android/obb",
        )
        if (androidDataPrefixes.any { normalized == it || normalized.startsWith("$it/") }) {
            return if (ShizukuManager.isReady()) BackendMode.SHIZUKU else BackendMode.LOCAL
        }
        val rootOnly = listOf("/", "/data", "/system", "/vendor", "/proc", "/sys", "/dev", "/sbin")
        if (rootOnly.any { normalized == it } ||
            listOf("/data/", "/system/", "/vendor/", "/proc/", "/sys/").any { normalized.startsWith(it) }
        ) {
            return BackendMode.ROOT
        }
        return BackendMode.LOCAL
    }

    /** Caminho inicial padrão para um mode. */
    fun defaultPathFor(mode: BackendMode, safRootId: String?): String = when (mode) {
        BackendMode.LOCAL -> "/storage/emulated/0"
        BackendMode.ROOT -> "/"
        BackendMode.SHIZUKU -> "/storage/emulated/0/Android/data"
        BackendMode.SAF -> "" // raiz da árvore SAF
    }
}