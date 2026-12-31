package com.botillon.flowscribe.link

import androidx.annotation.Keep
import kotlin.system.exitProcess

/** Tourne dans le processus de Shizuku. Seule cette application reçoit son interface. */
@Keep
class ShellService : IShell.Stub() {
    override fun run(command: String): String = runCatching {
        val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().use { it.readText() }.also { p.waitFor() }.trim()
    }.getOrElse { it.message.orEmpty() }

    override fun destroy() = exitProcess(0)
}
