// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.root

import com.dfdx047.liquidfiles.data.backend.ShellResult
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

enum class RootStatus { UNKNOWN, AVAILABLE, ACTIVE, UNAVAILABLE }

/**
 * Shell `su` persistente (Magisk / KernelSU / APatch).
 *
 * Protocolo: cada comando é seguido de `echo __LF_DONE_<id>:<exitcode>`;
 * uma thread leitora despacha as linhas para a fila do comando corrente e
 * completa o latch quando vê o marcador. Fallback: processo `su -c` avulso
 * quando o shell persistente cai (usado também para streams).
 */
object RootShell {

    private const val MARKER = "__LF_DONE_"
    private const val STDERR_CAP = 8192

    private class PendingExec {
        val lines = LinkedBlockingQueue<String>()
        val latch = CountDownLatch(1)
        @Volatile var code: Int = -1
    }

    private val lock = Any()
    private var process: Process? = null
    private var writer: java.io.BufferedWriter? = null
    private var readerThread: Thread? = null

    @Volatile private var currentId: String? = null
    @Volatile private var mountMasterSupported: Boolean? = null
    @Volatile private var rootActiveCache: Boolean = false
    private val pending = ConcurrentHashMap<String, PendingExec>()
    private val stderrTail = StringBuilder()

    /** Retorna true se o shell root já foi confirmado ativo nesta sessão. */
    fun isRootActive(): Boolean = rootActiveCache || (process?.isAlive == true)

    private fun supportsMountMaster(): Boolean {
        mountMasterSupported?.let { return it }
        val ok = runCatching {
            val p = ProcessBuilder("su", "--mount-master", "-c", "echo __LF_MM_OK")
                .redirectErrorStream(true)
                .start()
            val finished = p.waitFor(3, TimeUnit.SECONDS)
            if (!finished) {
                p.destroy()
                false
            } else {
                val out = p.inputStream.bufferedReader().readText()
                p.exitValue() == 0 && out.contains("__LF_MM_OK")
            }
        }.getOrDefault(false)
        mountMasterSupported = ok
        return ok
    }

    private fun suCommand(vararg args: String): List<String> =
        if (supportsMountMaster()) listOf("su", "--mount-master") + args
        else listOf("su") + args

    // ------------------------------------------------------------- ciclo de vida

    /** Tenta (re)estabelecer o shell persistente. Retorna true se o processo está vivo. */
    fun ensureShell(): Boolean = synchronized(lock) {
        val p = process
        if (p != null && p.isAlive) return true
        return try {
            val np = ProcessBuilder(suCommand())
                .redirectErrorStream(false)
                .start()
            startReader(np)
            val w = np.outputStream.bufferedWriter()
            val probeId = "probe_${System.nanoTime().toString(36)}"
            val pe = PendingExec()
            pending[probeId] = pe
            currentId = probeId
            w.write("id -u\necho $MARKER$probeId:$?\n")
            w.flush()
            val ok = pe.latch.await(4, TimeUnit.SECONDS) &&
                pe.code == 0 &&
                pe.lines.any { it.trim() == "0" }
            currentId = null
            pending.remove(probeId)
            if (!ok) {
                runCatching { w.close() }
                runCatching { np.destroy() }
                false
            } else {
                process = np
                writer = w
                rootActiveCache = true
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun startReader(p: Process) {
        val t = Thread {
            try {
                val reader = p.inputStream.bufferedReader()
                while (p.isAlive) {
                    val l = reader.readLine() ?: break
                    if (l.startsWith(MARKER)) {
                        val rest = l.removePrefix(MARKER)
                        val idx = rest.indexOf(':')
                        if (idx > 0) {
                            val id = rest.take(idx)
                            val code = rest.substring(idx + 1).trim().toIntOrNull() ?: -1
                            pending[id]?.let { pe ->
                                pe.code = code
                                pe.latch.countDown()
                            }
                        }
                    } else {
                        currentId?.let { id -> pending[id]?.lines?.put(l) }
                    }
                }
            } catch (_: Exception) {
            }
            // Shell morreu: falha todos os pendentes
            pending.values.forEach { it.latch.countDown() }
            pending.clear()
        }
        t.isDaemon = true
        t.start()
        readerThread = t

        // Drena stderr em background (limitado a um tail)
        val errThread = Thread {
            try {
                val errReader = p.errorStream.bufferedReader()
                while (true) {
                    val l = errReader.readLine() ?: break
                    synchronized(stderrTail) {
                        stderrTail.append(l).append('\n')
                        if (stderrTail.length > STDERR_CAP) {
                            stderrTail.delete(0, stderrTail.length - STDERR_CAP / 2)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        errThread.isDaemon = true
        errThread.start()
    }

    fun closeShell() = synchronized(lock) {
        runCatching { writer?.close() }
        runCatching { process?.destroy() }
        process = null
        writer = null
        currentId = null
        pending.clear()
    }

    // ------------------------------------------------------------- execução

    /**
     * Executa [cmd] no shell persistente root. Retorna null se o shell não
     * pôde ser estabelecido ou se estourou o [timeoutMs].
     */
    fun exec(cmd: String, timeoutMs: Long = 20000): ShellResult? {
        synchronized(lock) {
            if (!ensureShell()) return execDetached(cmd, timeoutMs)
            val p = process ?: return execDetached(cmd, timeoutMs)
            val w = writer ?: return execDetached(cmd, timeoutMs)
            val id = System.nanoTime().toString(36)
            val pe = PendingExec()
            pending[id] = pe
            currentId = id
            synchronized(stderrTail) { stderrTail.setLength(0) }
            return try {
                w.write(cmd)
                if (!cmd.endsWith("\n")) w.write("\n")
                w.write("echo $MARKER")
                w.write(id)
                w.write(":$?\n")
                w.flush()
                val done = pe.latch.await(timeoutMs, TimeUnit.MILLISECONDS)
                currentId = null
                pending.remove(id)
                if (!done || (pe.code == -1 && !p.isAlive)) {
                    closeShell()
                    execDetached(cmd, timeoutMs)
                } else {
                    val err = synchronized(stderrTail) { stderrTail.toString() }
                    ShellResult(code = pe.code, out = pe.lines.toList(), err = err)
                }
            } catch (_: Exception) {
                currentId = null
                pending.remove(id)
                closeShell()
                execDetached(cmd, timeoutMs)
            }
        }
    }

    /** Processo `su -c` avulso — robusto, usado como fallback e para streams. */
    fun execDetached(cmd: String, timeoutMs: Long = 20000): ShellResult? = try {
        val p = ProcessBuilder(suCommand("-c", cmd)).start()
        val outLines = java.util.Collections.synchronizedList(mutableListOf<String>())
        val errBuilder = StringBuilder()
        val tOut = Thread {
            try {
                p.inputStream.bufferedReader().forEachLine { outLines.add(it) }
            } catch (_: Exception) {
            }
        }
        val tErr = Thread {
            try {
                p.errorStream.bufferedReader().forEachLine { errBuilder.append(it).append('\n') }
            } catch (_: Exception) {
            }
        }
        tOut.isDaemon = true
        tErr.isDaemon = true
        tOut.start()
        tErr.start()
        val finished = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            p.destroy()
            null
        } else {
            // Processo terminou: as threads só precisam drenar o resto do pipe.
            // 500ms era curto sob carga e devolvia listagens truncadas.
            tOut.join(5000)
            tErr.join(1000)
            val code = p.exitValue()
            if (code == 0 && cmd == "id -u" && outLines.joinToString("").trim() == "0") {
                rootActiveCache = true
            }
            ShellResult(code = code, out = synchronized(outLines) { outLines.toList() }, err = errBuilder.toString())
        }
    } catch (_: Exception) {
        null
    }

    // ------------------------------------------------------------- streams

    /**
     * Stream de leitura via `su --mount-master -c "cat -- <path>"` (uid root).
     * O processo é destruído quando o stream é fechado.
     */
    fun openReadProcessStream(path: String): InputStream? = try {
        val p = ProcessBuilder(suCommand("-c", "cat -- ${shq(path)}")).start()
        ProcessCloseInputStream(p, p.inputStream)
    } catch (_: Exception) {
        null
    }

    /**
     * Stream de escrita via `su --mount-master -c "cat > <path>"`. Fechar o
     * stream encerra o `cat` e faz o flush no destino.
     */
    fun openWriteProcessStream(path: String, append: Boolean): OutputStream? = try {
        val redirect = if (append) ">>" else ">"
        val p = ProcessBuilder(suCommand("-c", "cat $redirect ${shq(path)}")).start()
        ProcessCloseOutputStream(p, p.outputStream)
    } catch (_: Exception) {
        null
    }

    // ------------------------------------------------------------- status

    /**
     * Sonda NÃO invasiva: só verifica se existe binário su (sem disparar o
     * diálogo do Magisk/KernelSU). Retorna AVAILABLE ou UNAVAILABLE.
     */
    fun probeAvailability(): RootStatus =
        if (suBinaryExists()) RootStatus.AVAILABLE else RootStatus.UNAVAILABLE

    private fun suBinaryExists(): Boolean = try {
        val p = ProcessBuilder(
            "sh", "-c",
            "command -v su || ls /system/bin/su /system/xbin/su /debug_ramdisk/su 2>/dev/null"
        ).start()
        val finished = p.waitFor(3, TimeUnit.SECONDS)
        finished && p.exitValue() == 0 && p.inputStream.bufferedReader().readText().isNotBlank()
    } catch (_: Exception) {
        false
    }

    /**
     * Verifica a situação do root:
     *  - ACTIVE: `su -c id -u` devolve 0
     *  - AVAILABLE: binário su existe mas o acesso ainda não foi concedido
     *  - UNAVAILABLE: sem binário su
     */
    fun checkStatus(timeoutMs: Long = 6000): RootStatus {
        val res = execDetached("id -u", timeoutMs)
            ?: return if (suBinaryExists()) RootStatus.AVAILABLE else RootStatus.UNAVAILABLE
        val out = res.outText.trim()
        if (res.isSuccess && out == "0") {
            rootActiveCache = true
            return RootStatus.ACTIVE
        }
        return if (suBinaryExists()) RootStatus.AVAILABLE else RootStatus.UNAVAILABLE
    }

    /** Dispara o pedido de root (Magisk/KernelSU mostra o diálogo na primeira vez). */
    fun requestAccess(timeoutMs: Long = 30000): RootStatus {
        closeShell()
        mountMasterSupported = null
        val res = execDetached("id -u", timeoutMs)
        return if (res != null && res.isSuccess && res.outText.trim() == "0") {
            rootActiveCache = true
            ensureShell()
            RootStatus.ACTIVE
        } else {
            rootActiveCache = false
            checkStatus(timeoutMs)
        }
    }

    private fun shq(path: String): String =
        "'" + path.replace("'", "'\\''") + "'"

    private class ProcessCloseInputStream(
        private val process: Process,
        private val stream: InputStream,
    ) : FilterInputStream(stream) {
        override fun close() {
            runCatching { stream.close() }
            runCatching { process.waitFor(2, TimeUnit.SECONDS) }
            runCatching { process.destroy() }
        }
    }

    private class ProcessCloseOutputStream(
        private val process: Process,
        private val stream: OutputStream,
    ) : FilterOutputStream(stream) {
        override fun close() {
            runCatching { stream.close() }
            runCatching { process.waitFor(5, TimeUnit.SECONDS) }
            if (process.isAlive) runCatching { process.destroy() }
        }
    }
}
