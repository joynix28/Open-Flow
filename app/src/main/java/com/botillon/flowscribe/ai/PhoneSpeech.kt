package com.botillon.flowscribe.ai

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.botillon.flowscribe.audio.WavEncoder
import com.botillon.flowscribe.data.Provider
import io.github.joynix28.hearing.Hearing
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.concurrent.thread

/**
 * La reconnaissance vocale déjà installée sur le téléphone, par l'interface officielle d'Android.
 * Gratuite et sans clé. Android 13 a permis de lui donner un son déjà enregistré.
 */
class SystemSpeech(private val ctx: Context) {
    val possible: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isRecognitionAvailable(ctx)

    suspend fun transcribe(r: SpeechRequest): ProviderOutcome {
        val started = System.currentTimeMillis()
        fun failed(e: String, late: Boolean = false) = ProviderOutcome.failure(Provider.SYSTEM, "system", e, 0, latencyMs = System.currentTimeMillis() - started, timedOut = late)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !possible) return failed("Android 13+")
        val (read, write) = ParcelFileDescriptor.createPipe()
        val done = CompletableDeferred<String?>()
        val parts = StringBuilder()
        val recognizer = withContext(Dispatchers.Main) {
            val local = SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
            (if (local) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)).apply {
                setRecognitionListener(object : RecognitionListener {
                    private fun take(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { if (it.isNotBlank()) parts.append(it.trim()).append(' ') } }
                    override fun onResults(b: Bundle?) { take(b); done.complete(parts.toString()) }
                    override fun onSegmentResults(b: Bundle) = take(b)
                    override fun onEndOfSegmentedSession() { done.complete(parts.toString()) }
                    override fun onError(code: Int) { done.complete(parts.toString().ifBlank { null }) }
                    override fun onReadyForSpeech(b: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(v: Float) = Unit
                    override fun onBufferReceived(b: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(b: Bundle?) = Unit
                    override fun onEvent(t: Int, b: Bundle?) = Unit
                })
                startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (r.auto) Locale.getDefault().toLanguageTag() else r.language)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, WavEncoder.SAMPLE_RATE)
                    putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                    putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                })
            }
        }
        thread(name = "speech-pipe") { runCatching { ParcelFileDescriptor.AutoCloseOutputStream(write).use { it.write(r.wav, 44, r.wav.size - 44) } } }
        try {
            val text = withTimeoutOrNull(r.timeoutMs) { done.await() }
            return if (text.isNullOrBlank()) failed("", late = !done.isCompleted)
            else ProviderOutcome.ok(Provider.SYSTEM, "system", text.trim(), System.currentTimeMillis() - started, audioSeconds = r.seconds)
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { runCatching { recognizer.destroy() } }
            runCatching { read.close() }
        }
    }
}

/** Modèles Whisper au format ggml, téléchargés seulement si l'utilisateur le demande. */
enum class LocalModel(val file: String, val megabytes: Int, val sha256: String) {
    TINY("ggml-tiny-q5_1.bin", 32, "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7"),
    BASE("ggml-base-q5_1.bin", 60, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"),
    SMALL("ggml-small-q5_1.bin", 190, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb"),
    TURBO("ggml-large-v3-turbo-q5_0.bin", 574, "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2"),
}

/** Whisper dans le téléphone : rien ne sort et rien n'est limité. */
class LocalSpeech(private val ctx: Context, private val scope: CoroutineScope) {
    data class State(val installed: Set<LocalModel> = emptySet(), val fetching: LocalModel? = null, val progress: Float = 0f, val failed: Boolean = false)

    private val dir = File(ctx.noBackupFilesDir, "models").apply { mkdirs() }
    private val _state = MutableStateFlow(State(scan()))
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null
    private val lock = Mutex()
    private var open: Pair<LocalModel, Hearing>? = null

    /** Le moteur demande un processeur 64 bits, et n'est pas dans l'APK allégé. */
    val possible: Boolean by lazy { Hearing.possible && File(ctx.applicationInfo.nativeLibraryDir).let { d -> d.list()?.any { "hearing" in it } ?: false || com.botillon.flowscribe.BuildConfig.ASSET != "android-9-11" } }

    private fun scan() = LocalModel.entries.filter { File(dir, it.file).exists() }.toSet()
    fun chosen(name: String): LocalModel? = _state.value.installed.let { set -> set.firstOrNull { it.name == name } ?: set.minByOrNull { it.megabytes } }

    fun download(m: LocalModel) {
        if (_state.value.fetching != null) return
        _state.value = _state.value.copy(fetching = m, progress = 0f, failed = false)
        job = scope.launch(Dispatchers.IO) {
            val part = File(dir, m.file + ".part")
            val ok = runCatching {
                val request = Request.Builder().url("https://huggingface.co/ggerganov/whisper.cpp/resolve/main/${m.file}").build()
                val client = Http.client.newBuilder().callTimeout(0, java.util.concurrent.TimeUnit.SECONDS).build()
                client.newCall(request).awaitResponse().use { response ->
                    check(response.isSuccessful)
                    val body = response.body!!
                    val total = body.contentLength().takeIf { it > 0 } ?: (m.megabytes * 1_000_000L)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var got = 0L
                    part.outputStream().use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (isActive) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n); digest.update(buffer, 0, n); got += n
                                _state.value = _state.value.copy(progress = (got.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                    check(isActive && digest.digest().joinToString("") { "%02x".format(it) } == m.sha256)
                    check(part.renameTo(File(dir, m.file)))
                }
            }.isSuccess
            part.delete()
            _state.value = State(scan(), failed = !ok && isActive)
        }
    }

    fun cancel() { job?.cancel(); _state.value = State(scan()) }

    fun delete(m: LocalModel) = scope.launch(Dispatchers.IO) {
        lock.withLock { if (open?.first == m) { open?.second?.close(); open = null } }
        File(dir, m.file).delete()
        _state.value = State(scan())
    }

    /** Avant [lock]. */
    private fun ear(m: LocalModel): Hearing? = open?.takeIf { it.first == m }?.second ?: run {
        open?.second?.close()
        open = null
        Hearing.open(File(dir, m.file))?.also { open = m to it }
    }

    fun warmUp(name: String) { chosen(name)?.let { m -> scope.launch(Dispatchers.IO) { lock.withLock { ear(m) } } } }

    /** Autant de fils que de cœurs rapides : les cœurs lents feraient attendre les autres. */
    private val threads: Int by lazy {
        val speeds = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { i -> runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toInt() }.getOrNull() }
        val slow = speeds.minOrNull() ?: 0
        speeds.count { it > slow }.takeIf { it >= 2 }?.coerceAtMost(6) ?: (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 6)
    }

    suspend fun transcribe(r: SpeechRequest): ProviderOutcome = withContext(Dispatchers.Default) {
        val started = System.currentTimeMillis()
        fun failed(e: String) = ProviderOutcome.failure(Provider.LOCAL, r.model, e, 0, latencyMs = System.currentTimeMillis() - started)
        val m = chosen(r.model) ?: return@withContext failed("Modèle ?")
        lock.withLock {
            val ear = ear(m) ?: return@withContext failed("Whisper")
            val samples = FloatArray((r.wav.size - 44) / 2) { i -> ((r.wav[45 + i * 2].toInt() shl 8) or (r.wav[44 + i * 2].toInt() and 0xFF)).toShort() / 32768f }
            // Deviner la langue double presque le temps : celle du téléphone est la bonne presque toujours.
            val lines = ear.listen(samples, if (r.auto) Locale.getDefault().language else r.language, threads) ?: return@withContext failed("Whisper")
            val text = lines.filter { it.nobody < 0.8 }.joinToString(" ") { it.text }.trim()
            if (text.isBlank()) failed("") else ProviderOutcome.ok(Provider.LOCAL, m.file, text, System.currentTimeMillis() - started, audioSeconds = r.seconds)
        }
    }
}
