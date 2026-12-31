// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.backend.shizuku

import android.os.ParcelFileDescriptor
import android.os.Process
import com.dfdx047.liquidfiles.shizuku.IShizukuFileService
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * User Service do Shizuku / Sui (AIDL).
 *
 * Em Shizuku e Sui, o processo remoto do UserService já é iniciado pelo daemon
 * com `uid 2000` (ADB) ou `uid 0` (root), portanto `ProcessBuilder` e
 * `ParcelFileDescriptor.open` aqui executam diretamente com esse privilégio sem
 * depender da API privada/depreciada `Shizuku.newProcess`.
 */
class LiquidFilesUserService : IShizukuFileService.Stub() {

    override fun exec(command: String): String {
        val proc = runCatching {
            ProcessBuilder("sh", "-c", command).start()
        }.getOrNull() ?: return "-1\u0001\u0001shizuku: processo indisponível"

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

    override fun getPrivilegedUid(): Int = Process.myUid()

    override fun openReadFd(path: String): ParcelFileDescriptor? = runCatching {
        val file = File(path)
        if (!file.exists()) return null
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }.getOrNull()

    override fun openWriteFd(path: String, append: Boolean): ParcelFileDescriptor? = runCatching {
        val file = File(path)
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val flags = ParcelFileDescriptor.MODE_WRITE_ONLY or
            ParcelFileDescriptor.MODE_CREATE or
            if (append) ParcelFileDescriptor.MODE_APPEND else ParcelFileDescriptor.MODE_TRUNCATE
        ParcelFileDescriptor.open(file, flags)
    }.getOrNull()

    override fun destroy() {
        exitProcess(0)
    }

    private companion object {
        const val TIMEOUT_MS = 30_000L
    }
}
