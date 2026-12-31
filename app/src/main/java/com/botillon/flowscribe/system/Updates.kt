package com.botillon.flowscribe.system

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import com.botillon.flowscribe.BuildConfig
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.ai.Http
import com.botillon.flowscribe.ai.awaitResponse
import com.botillon.flowscribe.service.Notifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** Cherche les nouvelles versions sur GitHub, vérifie leur empreinte et les confie à l'installateur d'Android. */
object Updates {
    const val REPO = "joynix28/joynixscribe"

    @Serializable data class Asset(val name: String, val browser_download_url: String, val size: Long = 0, val digest: String? = null)
    @Serializable data class Release(val tag_name: String, val prerelease: Boolean = false, val draft: Boolean = false, val html_url: String = "", val assets: List<Asset> = emptyList()) {
        val version get() = tag_name.removePrefix("v")
    }

    sealed interface State {
        data object Idle : State
        data object Looking : State
        data object Latest : State
        data object Offline : State
        data class Found(val release: Release, val asset: Asset) : State
        data class Fetching(val progress: Float) : State
        data object Installing : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun look(): State {
        _state.value = State.Looking
        val next = runCatching {
            val request = Request.Builder().url("https://api.github.com/repos/$REPO/releases?per_page=20").header("Accept", "application/vnd.github+json").build()
            Http.clientWithTimeout(15_000).newCall(request).awaitResponse().use { r ->
                check(r.isSuccessful)
                val beta = "-" in BuildConfig.VERSION_NAME
                json.decodeFromString<List<Release>>(r.body!!.string())
                    .filter { !it.draft && (beta || !it.prerelease) && Versions.newer(it.version, BuildConfig.VERSION_NAME) }
                    .sortedWith { a, b -> Versions.compare(b.version, a.version) }
                    .firstNotNullOfOrNull { release -> release.assets.firstOrNull { it.name.endsWith("${BuildConfig.ASSET}.apk") }?.let { State.Found(release, it) } } ?: State.Latest
            }
        }.getOrDefault(State.Offline)
        _state.value = next
        return next
    }

    fun install(ctx: Context) {
        val found = _state.value as? State.Found ?: return
        val app = ctx.applicationContext
        OpenFlowApp.instance.appScope.launch(Dispatchers.IO) {
            _state.value = State.Fetching(0f)
            val file = File(app.cacheDir, "update.apk")
            val ok = runCatching {
                val client = Http.client.newBuilder().callTimeout(0, java.util.concurrent.TimeUnit.SECONDS).build()
                val digest = MessageDigest.getInstance("SHA-256")
                client.newCall(Request.Builder().url(found.asset.browser_download_url).build()).awaitResponse().use { r ->
                    check(r.isSuccessful)
                    val total = r.body!!.contentLength().takeIf { it > 0 } ?: found.asset.size.coerceAtLeast(1)
                    file.outputStream().use { out ->
                        r.body!!.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var got = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n); digest.update(buffer, 0, n); got += n
                                _state.value = State.Fetching((got.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                found.asset.digest?.removePrefix("sha256:")?.let { want -> check(want.equals(digest.digest().joinToString("") { "%02x".format(it) }, true)) }
                _state.value = State.Installing
                commit(app, file)
            }.isSuccess
            file.delete()
            if (!ok) _state.value = State.Failed
        }
    }

    /** Android refuse de lui-même un APK qui n'aurait pas notre signature. */
    private fun commit(ctx: Context, file: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        installer.openSession(installer.createSession(params)).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
            val intent = Intent(ctx, UpdateReceiver::class.java)
            session.commit(PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0).intentSender)
        }
    }

    fun ended(ok: Boolean) { _state.value = if (ok) State.Latest else State.Failed }

    /** Une fois par jour au plus, à l'ouverture. */
    suspend fun daily(ctx: Context) {
        val memory = ctx.getSharedPreferences("openflow_updates", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - memory.getLong("looked", 0) < 20 * 3_600_000L) return
        if (!OpenFlowApp.instance.settingsStore.settings.first().autoCheckUpdates) return
        val found = look()
        if (found != State.Offline) memory.edit().putLong("looked", System.currentTimeMillis()).apply()
        if (found is State.Found) Notifications.update(ctx, found.release.version)
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                ?.let { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            PackageInstaller.STATUS_SUCCESS -> Updates.ended(true)
            else -> Updates.ended(false)
        }
    }
}

/** 4.0.0-beta.2 vient après 4.0.0-beta.1 et avant 4.0.0. Pur, voir VersionsTest. */
object Versions {
    private fun parts(v: String): Pair<List<Int>, Int> {
        val (main, pre) = v.removePrefix("v").split('-', limit = 2).let { it[0] to it.getOrNull(1) }
        return main.split('.').map { it.toIntOrNull() ?: 0 } to (pre?.filter(Char::isDigit)?.toIntOrNull() ?: if (pre == null) Int.MAX_VALUE else 0)
    }

    fun compare(a: String, b: String): Int {
        val (x, i) = parts(a)
        val (y, j) = parts(b)
        for (n in 0 until maxOf(x.size, y.size)) (x.getOrElse(n) { 0 }).compareTo(y.getOrElse(n) { 0 }).let { if (it != 0) return it }
        return i.compareTo(j)
    }

    fun newer(a: String, than: String) = compare(a, than) > 0
}
