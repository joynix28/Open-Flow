package com.botillon.flowscribe.ai

import kotlinx.coroutines.channels.Channel
import android.content.ComponentName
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
 * Une écoute ouverte : le moteur vocal du téléphone reçoit la voix pendant qu'elle est dite, comme dans un navigateur.
 * Le texte est donc presque prêt quand la personne se tait.
 */
class LiveSpeech internal constructor(private val scope: CoroutineScope) {
    private val sound = Channel<ByteArray>(Channel.UNLIMITED)
    internal val done = CompletableDeferred<String?>()
    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial.asStateFlow()
    internal val parts = StringBuilder()
    internal var close: () -> Unit = {}
    val failed: Boolean get() = done.isCompleted && parts.isBlank()

    internal fun shown(now: String) { _partial.value = (parts.toString() + now).trim() }

    fun hear(pcm: ByteArray) { sound.trySend(pcm) }

    internal fun pour(out: ParcelFileDescriptor) = scope.launch(Dispatchers.IO) {
        runCatching { ParcelFileDescriptor.AutoCloseOutputStream(out).use { o -> for (b in sound) o.write(b) } }
    }

    /** Plus rien à dire : attend la fin du texte. */
    suspend fun finish(ms: Long): String? {
        sound.close()
        val text = withTimeoutOrNull(ms) { done.await() } ?: _partial.value
        close()
        return text?.trim()?.ifBlank { null }
    }

    fun cancel() { sound.close(); done.complete(null); close() }
}

/**
 * La reconnaissance vocale déjà installée sur le téléphone (Google sur la plupart), par l'interface officielle
 * d'Android. Gratuite et sans clé. Android 13 a permis de lui donner le son au lieu de lui prêter le micro.
 */
class SystemSpeech(private val ctx: Context, private val scope: CoroutineScope) {
    private val google = ComponentName("com.google.android.tts", "com.google.android.apps.speech.tts.googletts.service.GoogleTTSRecognitionService")
    private val services: List<ComponentName> by lazy { ctx.packageManager.queryIntentServices(Intent("android.speech.RecognitionService"), 0).map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) } }

    /** Les moteurs à essayer, le meilleur d'abord ; celui qui a déjà répondu passe devant. null = celui choisi dans les réglages du téléphone. */
    private val ways: List<String> by lazy {
        buildList {
            if (google in services) add("google")
            add("default")
            if (Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) add("device")
        }
    }
    @Volatile private var good: String? = null

    val possible: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isRecognitionAvailable(ctx)

    /** @return null si ce téléphone ne sait pas écouter un son qu'on lui donne. */
    suspend fun open(language: String, way: String = good ?: ways.first()): LiveSpeech? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !possible) return null
        val (read, write) = ParcelFileDescriptor.createPipe()
        val live = LiveSpeech(scope)
        val recognizer = withContext(Dispatchers.Main) {
            runCatching {
                when (way) {
                    "google" -> SpeechRecognizer.createSpeechRecognizer(ctx, google)
                    "device" -> SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
                    else -> SpeechRecognizer.createSpeechRecognizer(ctx)
                }.apply {
                    setRecognitionListener(object : RecognitionListener {
                        private fun words(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
                        private fun take(b: Bundle?) { words(b).let { if (it.isNotBlank()) live.parts.append(it).append(' ') }; live.shown("") }
                        private fun end() { good = way; live.done.complete(live.parts.toString()) }
                        override fun onResults(b: Bundle?) { take(b); end() }
                        override fun onSegmentResults(b: Bundle) = take(b)
                        override fun onEndOfSegmentedSession() = end()
                        override fun onPartialResults(b: Bundle?) { words(b).let { if (it.isNotBlank()) live.shown(it) } }
                        // Le dernier partiel vaut mieux que rien quand le moteur s'arrête avant d'avoir conclu.
                        override fun onError(code: Int) { live.done.complete(live.partial.value.ifBlank { null }) }
                        override fun onReadyForSpeech(b: Bundle?) = Unit
                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(v: Float) = Unit
                        override fun onBufferReceived(b: ByteArray?) = Unit
                        override fun onEndOfSpeech() = Unit
                        override fun onEvent(t: Int, b: Bundle?) = Unit
                    })
                    startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (language == "auto" || language.isBlank()) Locale.getDefault().toLanguageTag() else language)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, read)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, WavEncoder.SAMPLE_RATE)
                        putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
                        putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                    })
                }
            }.getOrNull()
        }
        if (recognizer == null) { runCatching { read.close() }; runCatching { write.close() }; return null }
        live.close = { scope.launch(Dispatchers.Main) { runCatching { recognizer.destroy() }; runCatching { read.close() } } }
        live.pour(write)
        return live
    }

    /** Un son déjà enregistré : chaque moteur du téléphone est essayé à son tour. */
    suspend fun transcribe(r: SpeechRequest): ProviderOutcome {
        val started = System.currentTimeMillis()
        if (!possible) return ProviderOutcome.failure(Provider.SYSTEM, "system", "Android 13+", 0)
        for (way in (listOfNotNull(good) + ways).distinct()) {
            val live = open(r.language, way) ?: continue
            try {
                live.hear(r.wav.copyOfRange(44, r.wav.size))
                live.finish(r.timeoutMs)?.let { return ProviderOutcome.ok(Provider.SYSTEM, "system", it, System.currentTimeMillis() - started, audioSeconds = r.seconds) }
            } finally { live.cancel() }
        }
        return ProviderOutcome.failure(Provider.SYSTEM, "system", "", 0, latencyMs = System.currentTimeMillis() - started)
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
