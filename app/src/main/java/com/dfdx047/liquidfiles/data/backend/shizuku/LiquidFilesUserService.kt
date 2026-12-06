package com.dfdx047.liquidfiles.data.backend.shizuku

import com.dfdx047.liquidfiles.shizuku.IShizukuFileService
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * User Service do Shizuku (AIDL).
 *
 * Nota importante sobre privilégio: o UserService é resolvido pelo
 * ShizukuProvider e sua instância vive no processo do app — portanto
 * ProcessBuilder/Runtime.exec aqui rodariam com o uid do APP (sem acesso a
 * /Android/data). O caminho privilegiado é o `Shizuku.newProcess` (reflexivo,
 * mesmo padrão do ShizukuShell do ThermalMonitor): o ShizukuRemoteProcess
 * executa NO servidor Shizuku com uid 2000 (ADB) ou uid 0 (root).
 * O ProcessBuilder fica apenas como fallback caso o processo já seja
 * privilegiado (ex.: evolução futura do próprio Shizuku).
 */
class LiquidFilesUserService : IShizukuFileService.Stub() {

    override fun exec(command: String): String {
        // 1) Processo privilegiado do servidor Shizuku (uid 2000/0)
        // 2) Fallback: processo local (só útil se este processo já for privilegiado)
        val proc = newProcess(arrayOf("sh", "-c", command))
            ?: localProcess(command)
            ?: return "-1\u0001\u0001shizuku: processo indisponível"
        return try {
            val outBuilder = StringBuilder()
            val errBuilder = StringBuilder()
            val tOut = Thread {
                try {
                    proc.inputStream.bufferedReader().forEachLine {
                        synchronized(outBuilder) { outBuilder.append(it).append('\n') }
                    }
                } catch (_: Exception) {
                }
            }
            val tErr = Thread {
                try {
                    proc.errorStream.bufferedReader().forEachLine {
                        synchronized(errBuilder) { errBuilder.append(it).append('\n') }
                    }
                } catch (_: Exception) {
                }
            }
            tOut.isDaemon = true
            tErr.isDaemon = true
            tOut.start()
            tErr.start()

            val finished = proc.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroy()
                return "124\u0001\u0001timeout"
            }
            tOut.join(800)
            tErr.join(800)

            val out = synchronized(outBuilder) { outBuilder.toString() }
            val err = synchronized(errBuilder) { errBuilder.toString() }
            val code = runCatching { proc.exitValue() }.getOrDefault(-1)
            "$code\u0001$out\u0001$err"
        } catch (e: Exception) {
            "1\u0001\u0001${e.message ?: "erro desconhecido"}"
        } finally {
            runCatching { proc.destroy() }
        }
    }

    override fun getPrivilegedUid(): Int = runCatching { Shizuku.getUid() }.getOrDefault(-1)

    private fun newProcess(argv: Array<String>): Process? = runCatching {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        method.isAccessible = true
        method.invoke(null, argv, null, null) as? Process
    }.getOrNull()

    private fun localProcess(command: String): Process? = runCatching {
        ProcessBuilder("sh", "-c", command).start()
    }.getOrNull()

    private companion object {
        const val TIMEOUT_MS = 30_000L
    }
}