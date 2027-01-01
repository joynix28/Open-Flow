package com.botillon.flowscribe.link

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.Keep
import com.botillon.flowscribe.BuildConfig
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Notre part système quand elle est lancée par une commande : par le Téléphone de joynix28 ou par notre propre
 * liaison. Elle se présente à l'application par [LinkDoor], puis reste, même sans Wi-Fi, jusqu'au redémarrage.
 * Même façon de faire que Yet Another Dialer et Protector, dont elle parle la langue.
 */
@Keep
@SuppressLint("PrivateApi", "NewApi", "BlockedPrivateApi")
object Daemon {
    const val METHOD = "here"
    const val KEY = "service"
    const val TICKET = "ticket"
    const val LIFE = "life"
    /** Sur le téléphone lui-même seulement. Celui du Dialer est 49329, celui de Protector 49331. */
    val PORT = if (BuildConfig.FAMILY) 49_335 else 49_333

    /** @param args application, billet, « stay », port, mot secret. */
    @JvmStatic
    fun main(args: Array<String>) {
        val app = args.firstOrNull().orEmpty()
        if (app != BuildConfig.APPLICATION_ID) { System.err.println("not for $app"); exitProcess(2) }
        runCatching { @Suppress("DEPRECATION") Looper.prepareMainLooper() }
        runCatching { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("") }
        val service = ShellService()
        val bell = if (args.getOrNull(2) == "stay") ServerSocket(args[3].toInt(), 4, InetAddress.getByName("127.0.0.1")) else null
        try { hand(app, service, args.getOrNull(1)) } catch (t: Throwable) {
            System.err.println("not handed over: ${t.cause ?: t}")
            Log.e("OpenFlowShell", "liaison", t)
            if (bell == null) exitProcess(3)
        }
        println("handed over as ${Process.myUid()}")
        if (bell != null) thread(isDaemon = true, name = "bell") { while (true) runCatching { bell.accept().use { answer(it, app, args[4], service) } } }
        Looper.loop()
    }

    private fun answer(s: Socket, app: String, word: String, service: ShellService) {
        s.soTimeout = 3_000
        val said = s.getInputStream().bufferedReader().readLine().orEmpty().split(' ')
        val out = s.getOutputStream()
        fun say(t: String) { out.write("$t\n".toByteArray()); out.flush() }
        if (said.size < 3 || word.length < 32 || !MessageDigest.isEqual(said[1].toByteArray(), word.toByteArray())) return say("no")
        when (said[0]) {
            "service" -> runCatching { hand(app, service, said[2]) }.fold({ say("yes ${BuildConfig.VERSION_CODE}") }, { say("no") })
            "end" -> { say("yes"); exitProcess(0) }
            else -> say("no")
        }
    }

    private fun hand(app: String, service: ShellService, ticket: String?) {
        val manager = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val type = Class.forName("android.app.IActivityManager")
        val token = Binder()
        val name = "$app.root"
        val user = Process.myUid() / 100_000
        val holder = type.getMethod("getContentProviderExternal", String::class.java, Int::class.javaPrimitiveType, IBinder::class.java, String::class.java).invoke(manager, name, user, token, "openflow") ?: error("closed")
        val provider = holder.javaClass.getField("provider").get(holder) ?: error("no provider")
        val back = Class.forName("android.content.IContentProvider")
            .getMethod("call", AttributionSource::class.java, String::class.java, String::class.java, String::class.java, Bundle::class.java)
            .invoke(provider, AttributionSource.Builder(Process.myUid()).build(), name, METHOD, null, Bundle().apply { putBinder(KEY, service.asBinder()); if (ticket != null) putString(TICKET, ticket) }) as? Bundle
        back?.getBinder(LIFE)?.let { life -> runCatching { life.linkToDeath({ thread(isDaemon = true, name = "relève") { revive(app, service) } }, 0) } }
        runCatching { type.getMethod("removeContentProviderExternalAsUser", String::class.java, IBinder::class.java, Int::class.javaPrimitiveType).invoke(manager, name, token, user) }
    }

    /**
     * L'application vient de mourir. Si la pastille était voulue, se présenter à nouveau suffit : Android rouvre
     * l'application pour répondre. Un arrêt forcé par l'utilisateur est respecté.
     */
    private fun revive(app: String, service: ShellService) {
        if (!service.watching) return
        Thread.sleep(1_500)
        val info = runCatching { Shell.context().packageManager.getApplicationInfo(app, 0) }.getOrNull() ?: exitProcess(0)
        if (info.flags and android.content.pm.ApplicationInfo.FLAG_STOPPED != 0) return
        runCatching { hand(app, service, null) }.onFailure { Log.w("OpenFlowShell", it.toString()) }
    }

    private val plain = Regex("[A-Za-z0-9._-]+")

    /** Lance une part qui survit à la commande. Rien ici ne vient de l'extérieur. */
    fun command(app: String, ticket: String, word: String): String {
        require(listOf(app, ticket, word).all(plain::matches))
        val log = "/data/local/tmp/$app.link.log"
        return "rm -f $log; export CLASSPATH=\$(pm path $app | head -n 1 | cut -d: -f2); " +
            "setsid nohup app_process /system/bin --nice-name=$app:link ${Daemon::class.java.name} $app $ticket stay $PORT $word </dev/null >$log 2>&1 & " +
            "for i in 1 2 3 4 5 6 7 8 9 10 11 12; do sleep 0.4; grep -q 'handed over' $log 2>/dev/null && break; done; tail -c 400 $log"
    }

    /** Sonne à la porte d'une part déjà là. @return null si personne n'y habite. */
    fun ring(what: String, word: String, ticket: String): String? = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", PORT), 600); s.soTimeout = 6_000
            s.getOutputStream().apply { write("$what $word $ticket\n".toByteArray()); flush() }
            s.getInputStream().bufferedReader().readLine()
        }
    }.getOrNull()
}

/** Où la part système se présente. Seul le système tient l'autorisation qui ouvre cette porte. */
class LinkDoor : ContentProvider() {
    companion object {
        private val waiting = ConcurrentHashMap<String, (IBinder) -> Unit>()
        private val life = Binder()
        fun expect(take: (IBinder) -> Unit): String = UUID.randomUUID().toString().also { waiting[it] = take }
        fun forget(ticket: String) { waiting.remove(ticket) }
    }

    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != Daemon.METHOD || Binder.getCallingUid().let { it != 0 && it != 2000 }) return null
        val b = extras?.getBinder(Daemon.KEY) ?: return Bundle()
        val ticket = extras.getString(Daemon.TICKET)
        (if (ticket == null) null else waiting.remove(ticket))?.invoke(b) ?: SystemLink.arrived(b, context)
        return Bundle().apply { putBinder(Daemon.LIFE, life) }
    }
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
}
