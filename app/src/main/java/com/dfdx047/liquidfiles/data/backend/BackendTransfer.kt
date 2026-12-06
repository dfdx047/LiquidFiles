package com.dfdx047.liquidfiles.data.backend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Origem de um item a transferir (aba + backend + caminho). */
data class TransferSource(
    val backend: FileBackend,
    val path: String,
    val name: String,
    val isDirectory: Boolean,
)

/**
 * Motor de transferência entre backends:
 *  - mesmo "espaço de nomes" (LOCAL/ROOT/SHIZUKU entre si): comando nativo
 *    cp/mv do backend de destino (rápido, preserva atributos);
 *  - entre espaços diferentes (ex.: SAF ↔ Root): cópia recursiva por streams.
 */
object BackendTransfer {

    suspend fun transferToDir(
        sources: List<TransferSource>,
        dst: FileBackend,
        dstDir: String,
        move: Boolean,
    ): Int = withContext(Dispatchers.IO) {
        var done = 0
        val existingNames = dst.list(dstDir).map { it.name }.toMutableSet()

        for (src in sources) {
            val dstName = uniqueName(src.name, existingNames)
            existingNames.add(dstName)
            val dstPath = join(dstDir, dstName)

            val ok = if (src.backend.mode == dst.mode && dst.mode != BackendMode.SAF) {
                // Mesmo filesystem visível pelo backend de destino
                if (move) dst.move(src.path, dstPath) else dst.copy(src.path, dstPath)
            } else {
                val copied = copyRecursively(src.backend, src.path, dst, dstPath)
                if (copied && move) src.backend.delete(src.path) else copied
            }
            if (ok) done++
        }
        done
    }

    private suspend fun copyRecursively(
        srcBackend: FileBackend,
        srcPath: String,
        dstBackend: FileBackend,
        dstPath: String,
    ): Boolean {
        val entry = srcBackend.stat(srcPath) ?: return false
        return if (entry.isDirectory) {
            if (!dstBackend.mkdir(dstPath)) return false
            val children = srcBackend.list(srcPath)
            for (child in children) {
                if (!copyRecursively(srcBackend, child.path, dstBackend, join(dstPath, child.name))) {
                    return false
                }
            }
            true
        } else {
            val input = srcBackend.openInputStream(srcPath) ?: return false
            val output = dstBackend.openOutputStream(dstPath) ?: run {
                input.close()
                return false
            }
            runCatching {
                input.use { i -> output.use { o -> i.copyTo(o, 64 * 1024) } }
            }.isSuccess
        }
    }

    private fun uniqueName(name: String, existing: Set<String>): String {
        if (name !in existing) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while ("$base ($i)$ext" in existing) i++
        return "$base ($i)$ext"
    }

    private fun join(base: String, name: String): String =
        if (base.isEmpty() || base == "/") "/$name".removePrefix("//") else "$base/$name"
}