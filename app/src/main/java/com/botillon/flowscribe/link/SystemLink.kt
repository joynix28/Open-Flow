package com.botillon.flowscribe.link

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import com.botillon.flowscribe.BuildConfig
import com.botillon.flowscribe.R
import dev.lyo.callrec.aidl.IRecorderService
import com.botillon.flowscribe.service.DictationAccessibilityService
import com.botillon.flowscribe.service.FloatingBubbleService
import com.botillon.flowscribe.service.JoynixKeyboardService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import android.net.Uri
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import java.security.MessageDigest
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.data.LinkWay
import kotlinx.coroutines.flow.first

/**
 * La liaison système : des droits qu'Android garde pour le débogage, prêtés à cette application par le Téléphone de
 * joynix28, par Shizuku ou par elle-même. Facultative : la dictée marche sans. Les commandes ne visent que nous.
 */
object SystemLink {
    /** Ce qu'il manque pour chaque voie, dit à l'utilisateur tel quel. */
    enum class Way { NONE, SHIZUKU_OFF, SHIZUKU_ASK, SHIZUKU }
    /** KEY : c'est bien lui, mais sa version ne compte pas encore Open Flow parmi ses amis. Le demander ne coûte rien : on redemande. */
    enum class Phone { ABSENT, STRANGER, KEY, READY }
    /** @param by la voie qui tient la liaison en ce moment ; null = coupée. */
    data class State(val way: Way = Way.NONE, val phone: Phone = Phone.ABSENT, val by: LinkWay? = null, val busy: Boolean = false, val done: Boolean? = null, val secure: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var shell: IShell? = null
    private val lock = Mutex()

    private const val ASK = 41
    private const val SHIZUKU = "moe.shizuku.privileged.api"
    private val PHONES = listOf("io.github.joynix28.phone", "io.github.joynix28.phone.beta")
    /** Le certificat qui signe Yet Another Dialer : une copie d'une autre main n'obtient et ne donne rien. */
    private const val PHONE_CERT = "a68d18f48e146c429d11b9db55684d5a3a1e1a3c8f3f8160d1eb4030e5e9daff"
    val ownPossible: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    private fun has(ctx: Context, app: String) = runCatching { ctx.packageManager.getPackageInfo(app, 0) }.isSuccess
    private fun signedByPhone(ctx: Context, app: String) = runCatching {
        ctx.packageManager.getPackageInfo(app, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners.orEmpty()
            .any { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } == PHONE_CERT }
    }.getOrDefault(false)

    fun phoneApp(ctx: Context): String? = PHONES.firstOrNull { has(ctx, it) && signedByPhone(ctx, it) }

    fun refresh(ctx: Context) {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val way = when {
            alive && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false) -> Way.SHIZUKU
            alive -> Way.SHIZUKU_ASK
            has(ctx, SHIZUKU) -> Way.SHIZUKU_OFF
            else -> Way.NONE
        }
        val phone = phoneApp(ctx).let { app -> when { app != null -> if (phoneRefuses) Phone.KEY else Phone.READY; PHONES.any { has(ctx, it) } -> Phone.STRANGER; else -> Phone.ABSENT } }
        val here = shell?.asBinder()?.pingBinder() == true
        _state.value = _state.value.copy(way = way, phone = phone, by = _state.value.by.takeIf { here }, secure = canWriteSecure(ctx))
    }

    fun askShizuku() { runCatching { Shizuku.requestPermission(ASK) } }

    fun canWriteSecure(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    // --- La liaison elle-même

    private fun took(b: IBinder, by: LinkWay) {
        shell = IShell.Stub.asInterface(b)
        runCatching { b.linkToDeath({ if (shell?.asBinder() === b) { shell = null; _state.value = _state.value.copy(by = null) } }, 0) }
        _state.value = _state.value.copy(by = by, busy = false)
    }

    /** Une part système s'est présentée d'elle-même. */
    fun arrived(b: IBinder, ctx: Context?) {
        took(b, LinkWay.entries.firstOrNull { it.name == ctx?.let(::memory)?.getString("by", null) } ?: LinkWay.OWN)
        // Android nous avait fermés : la pastille revient.
        if (ctx != null && memory(ctx).getBoolean("running", false) && !FloatingBubbleService.isRunning) runCatching { FloatingBubbleService.start(ctx.applicationContext) }
        if (ctx != null) alive(ctx)
    }

    val connected: Boolean get() = shell?.asBinder()?.pingBinder() == true

    /** Là, ou ramenée par la première voie qui répond. */
    suspend fun open(ctx: Context, asked: Boolean = true): Boolean = lock.withLock {
        if (asked) memory(ctx).edit().remove("closed").apply()
        if (connected) return@withLock true
        shell = null
        _state.value = _state.value.copy(busy = true, by = null)
        val want = OpenFlowApp.instance.settingsStore.settings.first().linkWay
        withContext(Dispatchers.IO) {
            runCatching {
                // Celle d'avant vit peut-être encore : elle reste après la fermeture de l'application.
                fromBell(ctx) || (want != LinkWay.SHIZUKU && want != LinkWay.OWN && fromPhone(ctx)) ||
                    (want != LinkWay.PHONE && want != LinkWay.OWN && fromShizuku(ctx)) || (want != LinkWay.PHONE && want != LinkWay.SHIZUKU && fromOwn(ctx))
            }.onFailure { Log.w("OpenFlowLink", it.toString()) }
        }
        _state.value = _state.value.copy(busy = false)
        connected
    }

    private fun memory(ctx: Context) = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE)

    /**
     * Se relie sans rien demander, dès que l'application vit : au lancement, au démarrage du téléphone, après une
     * mise à jour, et quand Shizuku arrive. Pose aussi les autorisations, une fois par version. Une liaison
     * coupée à la main reste coupée.
     */
    fun auto(ctx: Context, fresh: Boolean = false) {
        val app = ctx.applicationContext
        // Un essai manqué ne se répète pas à chaque retour dans l'application.
        val now = android.os.SystemClock.elapsedRealtime()
        if (!fresh && !connected && now - failedAt < if (_state.value.phone == Phone.READY) 15_000 else 90_000) { refresh(app); return }
        OpenFlowApp.instance.appScope.launch {
            val s = OpenFlowApp.instance.settingsStore.settings.first()
            if (!s.linkAuto || memory(app).getBoolean("closed", false)) { refresh(app); return@launch }
            refresh(app)
            if (!open(app, asked = false)) { failedAt = android.os.SystemClock.elapsedRealtime(); refresh(app); return@launch }
            if (memory(app).getInt("setup", 0) != BuildConfig.VERSION_CODE && setUp(app)) memory(app).edit().putInt("setup", BuildConfig.VERSION_CODE).apply()
            alive(app)
        }
    }

    @Volatile private var failedAt = -90_000L

    /** Shizuku peut démarrer après nous : la liaison se fait à ce moment-là. */
    fun listen(ctx: Context) {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { auto(ctx, fresh = true) }
            Shizuku.addRequestPermissionResultListener { code, result -> if (code == ASK) { memory(ctx).edit().putBoolean("shizukuNo", result != PackageManager.PERMISSION_GRANTED).apply(); if (result == PackageManager.PERMISSION_GRANTED) auto(ctx, fresh = true) } }
        }
    }

    /** Une seule fois par lancement, application à l'écran : c'est la fenêtre de Shizuku lui-même. */
    @Volatile private var askedShizuku = false
    fun visible(ctx: Context) {
        refresh(ctx)
        if (!connected && !askedShizuku && _state.value.way == Way.SHIZUKU_ASK && _state.value.phone != Phone.READY && !memory(ctx).getBoolean("closed", false) && !memory(ctx).getBoolean("shizukuNo", false)) { askedShizuku = true; askShizuku() }
        auto(ctx)
    }

    /** La part système relève l'application si Android la ferme, tant que la pastille est voulue. */
    fun alive(ctx: Context) { OpenFlowApp.instance.appScope.launch { val on = memory(ctx).getBoolean("running", false) && OpenFlowApp.instance.settingsStore.settings.first().keepAlive; runCatching { shell?.watch(on) } } }

    /** Ce qui manque vraiment, et rien d'autre. */
    fun why(ctx: Context): Int = _state.value.let { s ->
        when {
            s.phone == Phone.READY && phoneAsleep -> R.string.phone_asleep
            s.way == Way.SHIZUKU_ASK -> R.string.shizuku_ask
            s.way == Way.SHIZUKU_OFF -> R.string.link_start_shizuku
            s.phone == Phone.KEY && !memory(ctx).getBoolean("paired", false) -> R.string.phone_key
            ownPossible && !memory(ctx).getBoolean("paired", false) -> R.string.link_pair_once
            !ownPossible && s.way == Way.NONE -> R.string.link_need_shizuku
            else -> R.string.link_failed
        }
    }

    private fun word(ctx: Context): String = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE).let { p ->
        p.getString("word", null) ?: java.util.UUID.randomUUID().toString().replace("-", "").plus(java.util.UUID.randomUUID().toString().take(8)).also { p.edit().putString("word", it).apply() }
    }

    private suspend fun come(by: LinkWay, ms: Long, ask: (String) -> Boolean): Boolean {
        val came = CompletableDeferred<IBinder>()
        val ticket = LinkDoor.expect { came.complete(it) }
        return try {
            if (!ask(ticket)) false else withTimeoutOrNull(ms) { came.await() }?.let { took(it, by); true } ?: false
        } finally { LinkDoor.forget(ticket) }
    }

    private suspend fun fromBell(ctx: Context): Boolean {
        val memory = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE)
        val by = LinkWay.entries.firstOrNull { it.name == memory.getString("by", null) } ?: LinkWay.OWN
        var version = 0
        val here = come(by, 2_500) { t -> version = Daemon.ring("service", word(ctx), t)?.split(' ')?.takeIf { it[0] == "yes" }?.getOrNull(1)?.toIntOrNull() ?: 0; version == BuildConfig.VERSION_CODE }
        // D'avant une mise à jour : elle laisse la place.
        if (!here && version != 0) { Daemon.ring("end", word(ctx), "end"); delay(400) }
        return here
    }

    private fun remember(ctx: Context, by: LinkWay) = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE).edit().putString("by", by.name).apply()

    /**
     * Comme Protector : le Téléphone tend son service système aux applications qu'il connaît, et ce service lance notre
     * part. Aucun accord à donner : il nous reconnaît à notre nom et à notre signature, et nous à la sienne. La part
     * reste ensuite, même sans lui.
     */
    private suspend fun fromPhone(ctx: Context): Boolean {
        for (app in PHONES.filter { has(ctx, it) && signedByPhone(ctx, it) }) {
            val answer = runCatching { ctx.contentResolver.call(Uri.parse("content://$app.link"), "link", null, null) }.getOrNull()
            // Pas de réponse du tout : il ne nous connaît pas. Une réponse vide : il nous connaît, mais n'est pas relié lui-même.
            phoneRefuses = answer == null
            val service = answer?.getBinder("service")?.let { IRecorderService.Stub.asInterface(it) }
            phoneAsleep = answer != null && service == null
            if (service == null) { Log.i("OpenFlowLink", "$app : ${if (phoneRefuses) "ne nous connaît pas" else "pas de liaison chez lui"}"); continue }
            repeat(2) {
                if (come(LinkWay.PHONE, 9_000) { t -> runCatching { service.lend(ctx.packageName, t, Daemon.PORT, word(ctx)) }.onSuccess { phoneRefuses = !it }.onFailure { phoneRefuses = true; Log.i("OpenFlowLink", "$app : $it") }.getOrDefault(false) }) { remember(ctx, LinkWay.PHONE); return true }
            }
        }
        return false
    }
    @Volatile private var phoneRefuses = false

    /** Le Téléphone est de la famille, mais n'a pas de liaison lui-même en ce moment. */
    @Volatile private var phoneAsleep = false

    private suspend fun fromShizuku(ctx: Context): Boolean {
        refresh(ctx)
        if (_state.value.way != Way.SHIZUKU) return false
        val got = CompletableDeferred<IBinder>()
        val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, ShellService::class.java.name)).daemon(false).processNameSuffix("shell").version(BuildConfig.VERSION_CODE).debuggable(BuildConfig.DEBUG)
        val link = object : ServiceConnection {
            override fun onServiceConnected(n: ComponentName, b: IBinder) { got.complete(b) }
            override fun onServiceDisconnected(n: ComponentName) = Unit
        }
        Shizuku.bindUserService(args, link)
        val lent = withTimeoutOrNull(12_000) { got.await() } ?: return false
        // Shizuku peut s'arrêter ; une part à nous, lancée par lui une seule fois, reste jusqu'au redémarrage.
        if (come(LinkWay.SHIZUKU, 9_000) { t -> runCatching { IShell.Stub.asInterface(lent).run(Daemon.command(ctx.packageName, t, word(ctx))) }.isSuccess }) {
            remember(ctx, LinkWay.SHIZUKU)
            runCatching { Shizuku.unbindUserService(args, link, true) }
        } else took(lent, LinkWay.SHIZUKU)
        return true
    }

    private suspend fun fromOwn(ctx: Context): Boolean {
        if (!ownPossible || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE).getBoolean("paired", false)) return false
        val wireless = "adb_wifi_enabled"
        val was = Settings.Global.getInt(ctx.contentResolver, wireless, 0)
        // Une fois l'autorisation donnée, l'application rallume elle-même le débogage sans fil, et le remet comme il était.
        if (was == 0 && canWriteSecure(ctx)) { runCatching { Settings.Global.putInt(ctx.contentResolver, wireless, 1) }; delay(1_200) }
        try {
            return byAdb(ctx) { adb -> come(LinkWay.OWN, 12_000) { t -> adb.shell(Daemon.command(ctx.packageName, t, word(ctx))); true } }.also { if (it) remember(ctx, LinkWay.OWN) }
        } finally { if (was == 0 && canWriteSecure(ctx) && Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1) runCatching { Settings.Global.putInt(ctx.contentResolver, wireless, 0) } }
    }

    private suspend fun <T> byAdb(ctx: Context, work: suspend (OwnAdb) -> T): T {
        val adb = OwnAdb.get(ctx)
        var linked = false
        for (n in 1..4) {
            val port = OwnAdb.port(ctx, OwnAdb.CONNECT, 8_000) ?: continue
            if (runCatching { adb.connect(OwnAdb.HOST, port) }.getOrDefault(false)) { linked = true; break }
            delay(400L * n)
        }
        check(linked) { "adb" }
        return try { work(adb) } finally { runCatching { adb.disconnect() } }
    }

    fun paired(ctx: Context) = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE).edit().putBoolean("paired", true).apply()

    /** Coupe la liaison et la part système. */
    fun close(ctx: Context) {
        val s = shell
        shell = null
        memory(ctx).edit().putBoolean("closed", true).apply()
        _state.value = _state.value.copy(by = null, done = null)
        OpenFlowApp.instance.appScope.launch(Dispatchers.IO) { runCatching { s?.destroy() }; Daemon.ring("end", word(ctx), "end") }
    }

    // --- Ce qu'elle permet

    private fun commands(pkg: String): List<String> = buildList {
        fun op(name: String) = add("cmd appops set $pkg $name allow")
        add("dumpsys deviceidle whitelist +$pkg")
        op("RUN_ANY_IN_BACKGROUND"); op("RUN_IN_BACKGROUND"); op("SYSTEM_ALERT_WINDOW")
        // Xiaomi, Redmi, Poco : démarrage automatique, fenêtres depuis l'arrière-plan et sur l'écran verrouillé. Ailleurs, sans effet.
        op("10008"); op("10020"); op("10021")
        // « Paramètre restreint » : sans cela, Android 13+ grise l'accessibilité d'un APK installé à la main.
        if (Build.VERSION.SDK_INT >= 33) { op("ACCESS_RESTRICTED_SETTINGS"); add("pm grant $pkg ${Manifest.permission.POST_NOTIFICATIONS}") }
        add("am set-standby-bucket $pkg active")
        add("am set-inactive $pkg false")
        add("cmd netpolicy add restrict-background-whitelist \$(pm list packages -U $pkg | sed -n 's/.*uid://p' | head -n 1)")
        add("pm grant $pkg ${Manifest.permission.RECORD_AUDIO}")
        add("pm grant $pkg ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        add("ime enable $pkg/${JoynixKeyboardService::class.java.name}")
    }

    /** Pose toutes les autorisations d'un coup. */
    suspend fun setUp(ctx: Context): Boolean {
        val linked = open(ctx)
        _state.value = _state.value.copy(busy = true, done = null)
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                if (linked) commands(ctx.packageName).forEach { shell!!.run(it) }
                // Android 11 : la liaison ne reste pas, mais elle peut poser les autorisations.
                else byAdb(ctx) { adb -> commands(ctx.packageName).forEach { adb.shell(it) } }
            }.isSuccess && canWriteSecure(ctx)
        }
        _state.value = _state.value.copy(busy = false, done = ok, secure = canWriteSecure(ctx))
        if (ok) enableAccessibility(ctx)
        return ok
    }

    /** Colle dans le champ actif, comme un vrai clavier : ni accessibilité ni changement de clavier. */
    suspend fun paste(): Boolean = withContext(Dispatchers.IO) { runCatching { shell!!.run("input keyevent 279") }.getOrNull()?.isBlank() == true }

    /** Appuie sur Entrée. */
    suspend fun enter(): Boolean = withContext(Dispatchers.IO) { runCatching { shell!!.run("input keyevent 66") }.getOrNull()?.isBlank() == true }

    /** Le micro du système, pour dicter pendant qu'une autre application l'occupe. */
    fun mic(source: Int, rate: Int): android.os.ParcelFileDescriptor? = runCatching { shell?.openMic(source, rate) }.getOrNull()
    fun closeMic() { runCatching { shell?.closeMic() } }

    /**
     * Passe un instant par notre clavier, écrit, puis rend le sien à l'utilisateur. La seule voie que les
     * applications bancaires et protégées ne peuvent pas refuser.
     */
    suspend fun throughKeyboard(ctx: Context, write: () -> Boolean): Boolean {
        val key = Settings.Secure.DEFAULT_INPUT_METHOD
        val me = ComponentName(ctx, JoynixKeyboardService::class.java).flattenToShortString()
        val was = Settings.Secure.getString(ctx.contentResolver, key).orEmpty()
        if (was.isBlank() || was == me || !canWriteSecure(ctx) && shell == null) return false
        suspend fun put(ime: String) = withContext(Dispatchers.IO) {
            if (shell?.let { s -> runCatching { s.run("ime enable $me; ime set $ime") }.isSuccess } != true) runCatching { Settings.Secure.putString(ctx.contentResolver, key, ime) }
        }
        put(me)
        return try {
            withTimeoutOrNull(2_500) { while (!JoynixKeyboardService.isActive) delay(40); delay(60); true } == true && write()
        } finally { delay(120); put(was) }
    }

    /** Demandé par l'utilisateur : active notre service d'accessibilité sans toucher aux autres. */
    fun enableAccessibility(ctx: Context): Boolean = canWriteSecure(ctx) && runCatching {
        val me = ComponentName(ctx, DictationAccessibilityService::class.java).flattenToString()
        val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        val now = Settings.Secure.getString(ctx.contentResolver, key).orEmpty().split(':').filter { it.isNotBlank() }
        if (me !in now) Settings.Secure.putString(ctx.contentResolver, key, (now + me).joinToString(":"))
        Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }.isSuccess

    /** Bascule entre notre clavier de dictée et celui d'avant. */
    fun switchKeyboard(ctx: Context): Boolean {
        if (!canWriteSecure(ctx)) return false
        val key = Settings.Secure.DEFAULT_INPUT_METHOD
        val memory = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE)
        val me = ComponentName(ctx, JoynixKeyboardService::class.java).flattenToShortString()
        val now = Settings.Secure.getString(ctx.contentResolver, key).orEmpty()
        val mine = ComponentName.unflattenFromString(now)?.packageName == ctx.packageName
        val target = if (mine) memory.getString("keyboard", null) ?: return false else me.also { memory.edit().putString("keyboard", now).apply() }
        return runCatching { Settings.Secure.putString(ctx.contentResolver, key, target) }.getOrDefault(false)
    }
}
