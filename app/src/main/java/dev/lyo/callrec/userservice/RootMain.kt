package dev.lyo.callrec.userservice

import androidx.annotation.Keep
import com.botillon.flowscribe.link.Daemon

/** Le nom que Yet Another Dialer appelle quand il prête sa liaison à une application de la famille. */
@Keep
object RootMain {
    @JvmStatic fun main(args: Array<String>) = Daemon.main(args)
}
