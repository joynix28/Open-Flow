package com.botillon.flowscribe.link

import android.annotation.SuppressLint
import android.app.Application
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import androidx.annotation.Keep
import com.botillon.flowscribe.BuildConfig
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * La part qui a les droits du système (utilisateur « shell »). Lancée par le Téléphone, par Shizuku ou par
 * notre propre liaison, c'est toujours la même. Elle n'obéit qu'à cette application.
 */
@Keep
class ShellService : IShell.Stub() {
    private fun check() {
        val who = Binder.getCallingUid()
        if (who == Process.myUid()) return
        val app = Shell.context().packageManager.getPackagesForUid(who).orEmpty()
        if (BuildConfig.APPLICATION_ID !in app) throw SecurityException("uid $who")
    }

    override fun version(): Int = BuildConfig.VERSION_CODE

    @Volatile var watching = false
        private set
    override fun watch(on: Boolean) { check(); watching = on }

    override fun run(command: String): String {
        check()
        return runCatching {
            val p = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            p.outputStream.close()
            p.inputStream.bufferedReader().use { it.readText() }.also { p.waitFor(20, TimeUnit.SECONDS) }.trim()
        }.getOrElse { it.message.orEmpty() }
    }

    @Volatile private var mic: AudioRecord? = null

    override fun openMic(source: Int, sampleRate: Int): ParcelFileDescriptor? {
        check()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        closeMic()
        val record = Shell.onMain { Shell.record(source, sampleRate) } ?: return null
        if (runCatching { record.startRecording() }.isFailure || record.recordingState != AudioRecord.RECORDSTATE_RECORDING) { record.release(); return null }
        val (read, write) = ParcelFileDescriptor.createPipe()
        mic = record
        thread(name = "mic", priority = Thread.MAX_PRIORITY) {
            val buffer = ByteArray(sampleRate / 10 * 2)
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                    while (mic === record) { val n = record.read(buffer, 0, buffer.size); if (n < 0) break; out.write(buffer, 0, n) }
                }
            }
            // L'application a raccroché, ou n'existe plus : le micro ne reste jamais ouvert derrière elle.
            if (mic === record) mic = null
            runCatching { record.stop() }
            record.release()
        }
        return read
    }

    override fun closeMic() { check(); mic = null }
    override fun destroy() { check(); closeMic(); exitProcess(0) }
}

/** Ce qu'il faut pour qu'Android reconnaisse, dans ce processus sans application, l'utilisateur « shell ». */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "MissingPermission", "NewApi")
internal object Shell {
    private const val NAME = "com.android.shell"
    private var made: Context? = null

    fun <T> onMain(block: () -> T?): T? {
        val main = Looper.getMainLooper()
        if (main.isCurrentThread) return runCatching(block).getOrNull()
        var out: T? = null
        val done = CountDownLatch(1)
        Handler(main).post { out = runCatching(block).onFailure { Log.w("OpenFlowShell", it.toString()) }.getOrNull(); done.countDown() }
        done.await(4, TimeUnit.SECONDS)
        return out
    }

    @Synchronized
    fun context(): Context = made ?: onMain {
        val type = Class.forName("android.app.ActivityThread")
        val thread = type.getMethod("currentActivityThread").invoke(null) ?: type.getMethod("systemMain").invoke(null)
        type.getMethod("getSystemContext").invoke(thread) as Context
    }!!.also { made = it }

    private class Own(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = NAME
        override fun getOpPackageName() = NAME
        override fun getAttributionSource(): AttributionSource = AttributionSource.Builder(Process.myUid()).setPackageName(NAME).build()
        override fun getApplicationContext(): Context = this
        override fun createPackageContext(name: String?, flags: Int): Context = this
    }

    fun record(source: Int, rate: Int): AudioRecord? {
        val own = Own(context())
        // Le son demande « qui parle ? » à l'application du processus : il n'y en a pas, on lui en donne une.
        runCatching {
            val type = Class.forName("android.app.ActivityThread")
            val thread = type.getMethod("currentActivityThread").invoke(null)
            val app = Application().also { ContextWrapper::class.java.getDeclaredField("mBase").apply { isAccessible = true }.set(it, own) }
            type.getDeclaredField("mInitialApplication").apply { isAccessible = true }.set(thread, app)
        }
        val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2, rate)
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
        return AudioRecord.Builder().setContext(own).setAudioSource(source).setAudioFormat(format).setBufferSizeInBytes(size).build()
            .let { if (it.state == AudioRecord.STATE_INITIALIZED) it else { it.release(); null } }
    }
}
