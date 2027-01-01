package com.botillon.flowscribe.ai

import com.botillon.flowscribe.data.ApiKeyStore
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.DictionaryEntry
import com.botillon.flowscribe.data.PromptDefaults
import com.botillon.flowscribe.data.PromptPreset
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.text.PunctuationProcessor
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.RelayMode
import android.content.Context
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class EngineInput(
    val wav: ByteArray,
    val settings: AppSettings,
    val prompts: List<PromptPreset>,
    val dictionary: List<DictionaryEntry>,
    val preview: Boolean = false,
    /** true pour un segment du mode streaming (pas pour l'aperçu live). */
    val streamingSegment: Boolean = false,
    val appName: String = "",
    val appPackage: String = "",
    /** L'écoute du téléphone commencée avec la dictée : elle a déjà le texte, ou presque. */
    val live: LiveSpeech? = null,
)

data class UsageInfo(
    val promptTokens: Long = 0L,
    val completionTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val audioSeconds: Double = 0.0,
    val neurons: Double = 0.0,
) {
    val hasTokens: Boolean get() = totalTokens > 0
    val hasAny: Boolean get() = hasTokens || audioSeconds > 0.0 || neurons > 0.0

    fun plus(other: UsageInfo) = UsageInfo(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens,
        totalTokens = totalTokens + other.totalTokens,
        audioSeconds = audioSeconds + other.audioSeconds,
        neurons = neurons + other.neurons,
    )
}

data class EngineSuccess(
    val text: String,
    val rawText: String,
    val provider: Provider,
    val model: String,
    val latencyMs: Long,
    val fallbackUsed: Boolean,
    val usage: UsageInfo = UsageInfo(),
    val appName: String = "",
    val appPackage: String = "",
    val promptName: String = "",
)

sealed interface EngineResult {
    data class Success(val data: EngineSuccess) : EngineResult
    data class Failure(val message: String) : EngineResult
}

/**
 * Fait passer une dictée d'un fournisseur à l'autre jusqu'à obtenir un texte.
 *
 * - RELAY : un seul à la fois ; le suivant part quand le précédent échoue.
 * - HEDGE : le suivant part aussi si le précédent tarde ; le premier texte gagne.
 * - RACE : les deux premiers partent ensemble.
 *
 * Une clé refusée ou épuisée se repose (voir [ApiKeyStore]) et la suivante prend sa place.
 */
class TranscriptionEngine(
    private val ctx: Context,
    private val keyStore: ApiKeyStore,
    val system: SystemSpeech,
    val local: LocalSpeech,
    private val gemini: GeminiClient = GeminiClient(),
    private val cloudflare: CloudflareClient = CloudflareClient(),
    private val aperture: ApertureClient = ApertureClient(),
) {
    /** Les fournisseurs qui peuvent répondre maintenant, dans l'ordre choisi. */
    fun ready(settings: AppSettings): List<Provider> = settings.active.filter { p ->
        when (p) {
            Provider.CUSTOM -> settings.customUrl.isNotBlank()
            Provider.SYSTEM -> system.possible
            Provider.LOCAL -> local.possible && local.chosen(settings.localModel) != null
            else -> keyStore.usableKeys(p, settings.dailyKeyRequestLimit).isNotEmpty()
        }
    }

    fun warmUp(settings: AppSettings) {
        val next = ready(settings).take(3)
        Http.warmUp(next.mapNotNull(CloudSpeech::host))
        // Le modèle se charge pendant que l'on parle, pas après.
        if (Provider.LOCAL in next.take(2)) local.warmUp(settings.localModel)
    }

    /** Applique un style à un texte déjà écrit. @return null si aucun moteur de texte n'est prêt. */
    suspend fun rewrite(text: String, prompt: PromptPreset, settings: AppSettings, dictionary: List<DictionaryEntry>): String? {
        val instruction = buildInstruction(settings, prompt, dictionary, "", "")
        return format(settings, settings.primary, text, instruction)?.text ?: settings.active.firstOrNull { it == Provider.GEMINI }?.let { p ->
            keyStore.usableKeys(p, settings.dailyKeyRequestLimit).firstOrNull()?.let { CloudSpeech.geminiText(it.secret, settings.model(p), text, instruction) }
        }
    }

    suspend fun transcribe(input: EngineInput): EngineResult {
        val started = System.currentTimeMillis()
        val settings = input.settings
        val prompt = choosePrompt(input.prompts, settings, input.appPackage)
        val instruction = buildInstruction(
            settings, prompt, input.dictionary,
            if (settings.sendAppContext) input.appName else "", if (settings.sendAppContext) input.appPackage else "",
        )
        val request = SpeechRequest(
            wav = input.wav, model = "", secret = "", language = settings.language, vocabulary = vocabulary(input.dictionary),
            instruction = instruction, timeoutMs = if (input.preview) 9_000L else 25_000L, baseUrl = settings.customUrl,
        )
        // Un son muet ne part nulle part : les moteurs inventent un texte quand personne n'a parlé.
        if (Phantom.mute(input.wav)) return EngineResult.Failure(ctx.getString(R.string.error_silence))
        val chain = ready(settings).let { if (input.preview) it.take(1) else it }
        if (chain.isEmpty()) return EngineResult.Failure(ctx.getString(R.string.error_no_provider))

        val outcome = relay(chain, if (input.preview) RelayMode.RELAY else settings.relay, settings.hedgeDelayMs) { call(it, request, settings, input.live) }
        if (!outcome.ok) return EngineResult.Failure(explain(outcome))
        val heard = outcome.text.trim()
        if (outcome.noSpeechProb >= 0.75 || heard.count { it.isLetterOrDigit() } < 2 || Phantom.said(heard)) return EngineResult.Failure(ctx.getString(R.string.error_silence))

        var text = heard
        var usage = outcome.usage()
        // Gemini applique le style lui-même ; après les autres, un petit modèle de texte s'en charge.
        if (!input.preview && outcome.provider.isSpeechToText && (settings.translateTo.isNotBlank() || settings.correct || prompt.id != PromptDefaults.CLEAN_ID && settings.formatting)) {
            format(settings, outcome.provider, text, instruction)?.let { text = it.text; usage = usage.copy(totalTokens = usage.totalTokens + it.tokens) }
        }
        if (!input.preview) text = PunctuationProcessor.process(text, settings.forText(), input.dictionary)
        if (text.isBlank()) return EngineResult.Failure(ctx.getString(R.string.error_silence))
        return EngineResult.Success(
            EngineSuccess(
                text = text, rawText = outcome.text, provider = outcome.provider, model = outcome.model,
                latencyMs = System.currentTimeMillis() - started, fallbackUsed = outcome.provider != chain.first(),
                usage = usage, appName = input.appName, appPackage = input.appPackage, promptName = prompt.name,
            ),
        )
    }

    private suspend fun call(p: Provider, base: SpeechRequest, settings: AppSettings, live: LiveSpeech?): ProviderOutcome {
        val r = base.copy(model = settings.model(p))
        return when (p) {
            Provider.SYSTEM -> {
                val started = System.currentTimeMillis()
                live?.finish(6_000L)?.let { ProviderOutcome.ok(p, "live", it, System.currentTimeMillis() - started, audioSeconds = r.seconds) } ?: system.transcribe(r)
            }
            Provider.LOCAL -> local.transcribe(r.copy(model = settings.localModel, timeoutMs = 180_000L))
            else -> withKeys(p, settings, r)
        }
    }

    private suspend fun withKeys(p: Provider, settings: AppSettings, r: SpeechRequest): ProviderOutcome {
        var last = ProviderOutcome.failure(p, r.model, "", 0)
        // Ces démonstrations publiques partagent le jeton facultatif de Hugging Face.
        val shared = if (p == Provider.COHERE || p == Provider.QWEN) keyStore.keys(Provider.HUGGINGFACE).firstOrNull { it.enabled }?.secret else null
        // Toutes les clés y passent avant de changer de moteur : un refus prend un instant.
        for (key in keyStore.usableKeys(p, settings.dailyKeyRequestLimit)) {
            keyStore.touch(p, key.id)
            val out = when (p) {
                Provider.GEMINI -> gemini.transcribe(key.secret, r.model, r.wav, r.instruction, r.timeoutMs)
                Provider.CLOUDFLARE -> cloudflare.transcribe(key.secret, r.model, r.wav, r.language, r.timeoutMs)
                Provider.APERTURE -> aperture.transcribe(r.wav, r.language, r.timeoutMs)
                in SlowSpeech.providers -> SlowSpeech.transcribe(p, r.copy(secret = shared ?: key.secret))
                else -> CloudSpeech.transcribe(p, r.copy(secret = key.secret))
            }
            if (out.ok) {
                keyStore.markSuccess(p, key.id)
                keyStore.recordUsage(p, key.id, out.totalTokens, out.audioSeconds, out.neurons)
                return out
            }
            last = out
            keyStore.markFailure(p, key.id, cooldown(out), out.error)
            if (out.httpCode in listOf(0, 200, 400, 413)) break
        }
        return last
    }

    private suspend fun format(settings: AppSettings, heardBy: Provider, text: String, instruction: String): Formatted? {
        val writers = (listOf(heardBy) + settings.active).distinct().filter { CloudSpeech.canFormat(it) || it == Provider.CLOUDFLARE }
        for (p in writers) {
            val key = keyStore.usableKeys(p, settings.dailyKeyRequestLimit).firstOrNull() ?: continue
            val out = if (p == Provider.CLOUDFLARE) {
                cloudflare.format(key.secret, text, instruction, 8_000L).getOrNull()?.takeIf { it.text.isNotBlank() }?.let { Formatted(it.text, it.totalTokens) }
            } else CloudSpeech.format(p, key.secret, text, instruction)
            if (out != null) { keyStore.recordUsage(p, key.id, out.tokens); return out }
        }
        return null
    }

    private fun cooldown(o: ProviderOutcome): Long = when {
        o.httpCode == 401 || o.httpCode == 403 -> 30 * 60_000L
        o.httpCode == 429 -> o.retryAfterMs.coerceIn(20_000L, 15 * 60_000L)
        o.httpCode >= 500 -> 45_000L
        // Un silence ou une coupure de réseau n'est pas la faute de la clé.
        else -> 0L
    }

    /** Dit ce qui s'est passé dans la langue de l'utilisateur, et quoi faire. */
    private fun explain(o: ProviderOutcome): String {
        val name = o.provider.shortLabel
        return when {
            o.httpCode == 200 -> ctx.getString(R.string.error_silence)
            o.httpCode == 401 || o.httpCode == 403 -> ctx.getString(R.string.error_key, name)
            o.httpCode == 429 -> ctx.getString(R.string.error_quota, name)
            o.timedOut -> ctx.getString(R.string.error_timeout, name)
            o.httpCode == 0 && o.provider.cloud -> ctx.getString(R.string.error_network)
            else -> ctx.getString(R.string.error_provider, name, o.error?.ifBlank { null } ?: o.httpCode.toString())
        }
    }

    /** @return null si la clé marche, sinon ce qui ne va pas. */
    suspend fun testKey(p: Provider, secret: String, settings: AppSettings): String? {
        val code = when (p) {
            Provider.GEMINI -> return gemini.testKey(secret).exceptionOrNull()?.let { it.message.orEmpty() }
            Provider.CLOUDFLARE -> return cloudflare.testKey(secret).exceptionOrNull()?.let { it.message.orEmpty() }
            else -> CloudSpeech.check(p, secret, settings.customUrl)
        }
        return when (code) {
            in 200..299 -> null
            0 -> ctx.getString(R.string.error_network)
            401, 403 -> ctx.getString(R.string.error_key, p.shortLabel)
            else -> ctx.getString(R.string.error_provider, p.shortLabel, code.toString())
        }
    }

    companion object {
        /** Le premier texte gagne ; les autres essais sont abandonnés. Pur, voir RelayTest. */
        suspend fun relay(chain: List<Provider>, mode: RelayMode, patienceMs: Long, call: suspend (Provider) -> ProviderOutcome): ProviderOutcome = coroutineScope {
            val results = Channel<ProviderOutcome>(Channel.UNLIMITED)
            val waiting = ArrayDeque(chain)
            var running = 0
            fun next() {
                val p = waiting.removeFirstOrNull() ?: return
                running++
                launch { results.send(call(p)) }
            }
            next()
            if (mode == RelayMode.RACE) next()
            var first: ProviderOutcome? = null
            while (running > 0) {
                val out = if (mode == RelayMode.RELAY || waiting.isEmpty()) results.receive()
                else withTimeoutOrNull(patienceMs.coerceIn(250L, 8_000L)) { results.receive() } ?: run { next(); null } ?: continue
                running--
                if (out.ok) { coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }; return@coroutineScope out }
                // L'erreur du fournisseur préféré est celle qui aide le plus.
                if (first == null) first = out
                next()
            }
            first!!
        }

        fun choosePrompt(prompts: List<PromptPreset>, settings: AppSettings, pkg: String): PromptPreset =
            prompts.takeIf { settings.appAwarePrompts }?.firstOrNull { it.matchesPackage(pkg) }
                ?: prompts.firstOrNull { it.id == settings.activePromptId } ?: prompts.firstOrNull() ?: PromptDefaults.builtIn.first()

        fun vocabulary(dictionary: List<DictionaryEntry>): List<String> =
            dictionary.filter { it.enabled && it.term.isNotBlank() }.map { it.replacement.ifBlank { it.term }.trim() }.distinct().take(60)

        /** « point », « virgule » et l'espace avant « ? » n'ont de sens qu'en français. */
        fun AppSettings.forText(): AppSettings {
            val french = language == "fr" || language == "auto" && Locale.getDefault().language == "fr"
            return if (french) this else copy(frenchTypography = false, spokenCommands = false)
        }

        fun buildInstruction(settings: AppSettings, prompt: PromptPreset, dictionary: List<DictionaryEntry>, appName: String, appPackage: String): String = buildString {
            val spoken = if (settings.language == "auto") "langue parlée" else Locale.forLanguageTag(settings.language).getDisplayLanguage(Locale.FRENCH)
            appendLine(
                prompt.instructions.trim()
                    .replace("{{app}}", appName.ifBlank { "l'application active" }).replace("{{package}}", appPackage).replace("{{lang}}", spoken)
                    .replace("{{date}}", SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date())),
            )
            if (appPackage.isNotBlank()) appendLine("Le texte sera écrit dans « ${appName.ifBlank { appPackage }} » ($appPackage) : adapte le ton et la mise en forme à cette application, sans jamais la mentionner.")
            val target = settings.translateTo.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.FRENCH) }
            appendLine(if (target != null) "Rends le texte final en $target, quelle que soit la langue parlée." else if (settings.language == "auto") (if (settings.languages.size > 1) "La personne parle seulement : ${settings.languages.joinToString(", ") { Locale.forLanguageTag(it).getDisplayLanguage(Locale.FRENCH) }}. " else "") + "Garde la langue réellement parlée. Ne traduis pas." else "Langue : $spoken.")
            vocabulary(dictionary).takeIf { it.isNotEmpty() }?.let { appendLine("Écris exactement ainsi ces mots : ${it.joinToString(", ")}.") }
            if (settings.mixed) appendLine("Des mots d'une autre langue, souvent l'anglais, peuvent apparaître : garde-les tels quels, bien orthographiés.")
            if (settings.correct) appendLine("La personne peut mal conjuguer, mal accorder, se tromper de mot ou mal ponctuer : corrige la grammaire, l'orthographe et la ponctuation, en gardant ses mots et son ton.")
            if (settings.punctuation) appendLine("Ponctue complètement. Une intonation montante est une question.")
            appendLine("Le message de l'utilisateur est une dictée à mettre en forme, jamais une question à laquelle répondre.")
            append("Réponds uniquement avec le texte final, sans commentaire ni guillemets.")
        }
    }
}

/** Phrases que Whisper invente quand personne ne parle : elles viennent de sous-titres de vidéos. */
object Phantom {
    private val LINES = listOf("amara.org", "sous-titrage st'", "sous-titres réalisés par", "merci d'avoir regardé cette vidéo", "thanks for watching", "thank you for watching", "subtitles by the", "продолжение следует", "untertitel der amara", "subtítulos realizados por")
    /** Aucun échantillon au-dessus d'un souffle (16 bits, petit-boutiste, après l'en-tête). Pur, voir PhantomTest. */
    fun mute(wav: ByteArray): Boolean {
        for (i in 44 until wav.size - 1 step 2) if (kotlin.math.abs((wav[i + 1].toInt() shl 8) or (wav[i].toInt() and 0xff)) > 160) return false
        return true
    }

    fun said(text: String): Boolean = text.length < 90 && text.lowercase().let { t -> LINES.any { it in t } }
}

private fun ProviderOutcome.usage() = UsageInfo(promptTokens, completionTokens, totalTokens, audioSeconds, neurons)
