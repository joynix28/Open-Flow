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
import com.botillon.flowscribe.service.DictationAccessibilityService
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

/**
 * Pose en une fois les autorisations qu'Android éparpille dans dix écrans, par Shizuku ou par notre
 * propre liaison. Facultatif : tout marche sans. Les commandes ne visent que cette application.
 */
object SystemLink {
    enum class Way { NONE, SHIZUKU_OFF, SHIZUKU_ASK, SHIZUKU }
    data class State(val way: Way = Way.NONE, val busy: Boolean = false, val done: Boolean? = null, val secure: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private const val ASK = 41
    private const val SHIZUKU = "moe.shizuku.privileged.api"
    val ownPossible: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun refresh(ctx: Context) {
        val installed = runCatching { ctx.packageManager.getPackageInfo(SHIZUKU, 0) }.isSuccess
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val way = when {
            alive && runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false) -> Way.SHIZUKU
            alive -> Way.SHIZUKU_ASK
            installed -> Way.SHIZUKU_OFF
            else -> Way.NONE
        }
        _state.value = _state.value.copy(way = way, secure = canWriteSecure(ctx))
    }

    fun askShizuku() { runCatching { Shizuku.requestPermission(ASK) } }

    fun canWriteSecure(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun commands(pkg: String): List<String> = buildList {
        fun op(name: String) = add("cmd appops set $pkg $name allow")
        add("dumpsys deviceidle whitelist +$pkg")
        op("RUN_ANY_IN_BACKGROUND"); op("RUN_IN_BACKGROUND"); op("SYSTEM_ALERT_WINDOW")
        // « Paramètre restreint » : sans cela, Android 13+ grise l'accessibilité d'un APK installé à la main.
        if (Build.VERSION.SDK_INT >= 33) { op("ACCESS_RESTRICTED_SETTINGS"); add("pm grant $pkg ${Manifest.permission.POST_NOTIFICATIONS}") }
        add("am set-standby-bucket $pkg active")
        add("pm grant $pkg ${Manifest.permission.RECORD_AUDIO}")
        add("pm grant $pkg ${Manifest.permission.WRITE_SECURE_SETTINGS}")
        add("ime enable $pkg/${JoynixKeyboardService::class.java.name}")
    }

    /** Par Shizuku. */
    suspend fun setUpByShizuku(ctx: Context) = setUp(ctx) {
        val got = CompletableDeferred<IShell>()
        val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, ShellService::class.java.name)).daemon(false).processNameSuffix("shell").version(BuildConfig.VERSION_CODE).debuggable(BuildConfig.DEBUG)
        val link = object : ServiceConnection {
            override fun onServiceConnected(n: ComponentName, b: IBinder) { got.complete(IShell.Stub.asInterface(b)) }
            override fun onServiceDisconnected(n: ComponentName) = Unit
        }
        Shizuku.bindUserService(args, link)
        try {
            val shell = withTimeoutOrNull(12_000) { got.await() } ?: error("Shizuku")
            commands(ctx.packageName).forEach { shell.run(it) }
        } finally { runCatching { Shizuku.unbindUserService(args, link, true) } }
    }

    /** Par notre propre liaison, juste après l'appairage. */
    suspend fun setUpByOwn(ctx: Context) = setUp(ctx) {
        val adb = OwnAdb.get(ctx)
        var linked = false
        for (n in 1..4) {
            val port = OwnAdb.port(ctx, OwnAdb.CONNECT, 8_000) ?: continue
            if (runCatching { adb.connect(OwnAdb.HOST, port) }.getOrDefault(false)) { linked = true; break }
            delay(400L * n)
        }
        check(linked) { "adb" }
        try { commands(ctx.packageName).forEach { adb.shell(it) } } finally { runCatching { adb.disconnect() } }
    }

    private suspend fun setUp(ctx: Context, how: suspend () -> Unit): Boolean = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(busy = true, done = null)
        val ok = runCatching { how() }.onFailure { Log.w("OpenFlowLink", it.toString()) }.isSuccess && canWriteSecure(ctx)
        _state.value = _state.value.copy(busy = false, done = ok, secure = canWriteSecure(ctx))
        ok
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
