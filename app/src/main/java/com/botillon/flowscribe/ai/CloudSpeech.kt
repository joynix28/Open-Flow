package com.botillon.flowscribe.ai

import com.botillon.flowscribe.data.Provider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Ce qu'on demande à un moteur, quel qu'il soit. */
data class SpeechRequest(
    val wav: ByteArray,
    val model: String,
    val secret: String,
    val language: String,
    val vocabulary: List<String>,
    val instruction: String,
    val timeoutMs: Long,
    val baseUrl: String = "",
) {
    val auto get() = language == "auto" || language.isBlank()
    val seconds get() = (wav.size - 44).coerceAtLeast(0) / 32_000.0
}

data class Formatted(val text: String, val tokens: Long)

/**
 * Tous les services qui reçoivent un fichier audio et rendent du texte. Ils ne diffèrent que par la
 * forme de la requête et l'endroit où se trouve le texte : une seule fonction fait le reste.
 */
object CloudSpeech {
    private val json = Json { ignoreUnknownKeys = true }
    private val WAV = "audio/wav".toMediaType()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** Services qui parlent le protocole d'OpenAI. */
    fun openAiBase(p: Provider, custom: String = ""): String? = when (p) {
        Provider.GROQ -> "https://api.groq.com/openai/v1"
        Provider.MISTRAL -> "https://api.mistral.ai/v1"
        Provider.OPENAI -> "https://api.openai.com/v1"
        Provider.CUSTOM -> custom.trim().trimEnd('/').ifBlank { null }
        else -> null
    }

    fun host(p: Provider): String? = when (p) {
        Provider.GEMINI -> "generativelanguage.googleapis.com"
        Provider.CLOUDFLARE -> "api.cloudflare.com"
        Provider.DEEPGRAM -> "api.deepgram.com"
        Provider.ELEVENLABS -> "api.elevenlabs.io"
        Provider.APERTURE -> "aperture-sciences.com"
        Provider.CUSTOM -> null
        else -> openAiBase(p)?.toHttpUrl()?.host
    }

    suspend fun transcribe(p: Provider, r: SpeechRequest): ProviderOutcome {
        val started = System.currentTimeMillis()
        fun failed(error: String, code: Int = 0, retryMs: Long = 0, timedOut: Boolean = false) = ProviderOutcome.failure(
            provider = p, model = r.model, error = error, httpCode = code, retryAfterMs = retryMs,
            latencyMs = System.currentTimeMillis() - started, timedOut = timedOut,
        )
        return try {
            val request = request(p, r) ?: return failed("URL ?", 400)
            Http.clientWithTimeout(r.timeoutMs).newCall(request).awaitResponse().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return failed(message(body).ifBlank { "HTTP ${response.code}" }, response.code, (response.header("retry-after")?.toDoubleOrNull() ?: 20.0).times(1000).toLong())
                }
                val root = json.parseToJsonElement(body).jsonObject
                val text = text(p, root).trim()
                if (text.isBlank()) return failed("", 200)
                ProviderOutcome.ok(
                    provider = p, model = r.model, text = text, latencyMs = System.currentTimeMillis() - started,
                    totalTokens = (root["usage"] as? JsonObject)?.get("total_tokens")?.jsonPrimitive?.longOrNull ?: 0L,
                    audioSeconds = r.seconds,
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(friendlyNetworkError(e), timedOut = e is java.io.InterruptedIOException)
        }
    }

    private fun request(p: Provider, r: SpeechRequest): Request? {
        fun file(field: MultipartBody.Builder.() -> Unit) =
            MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file", "dictation.wav", r.wav.toRequestBody(WAV)).apply(field).build()
        return when (p) {
            Provider.DEEPGRAM -> Request.Builder()
                .url("https://api.deepgram.com/v1/listen".toHttpUrl().newBuilder()
                    .addQueryParameter("model", r.model).addQueryParameter("smart_format", "true")
                    .apply { if (r.auto) addQueryParameter("detect_language", "true") else addQueryParameter("language", r.language) }.build())
                .header("Authorization", "Token ${r.secret}").post(r.wav.toRequestBody(WAV)).build()
            Provider.ELEVENLABS -> Request.Builder().url("https://api.elevenlabs.io/v1/speech-to-text").header("xi-api-key", r.secret)
                .post(file { addFormDataPart("model_id", r.model); addFormDataPart("tag_audio_events", "false"); if (!r.auto) addFormDataPart("language_code", r.language) }).build()
            else -> {
                val base = openAiBase(p, r.baseUrl) ?: return null
                Request.Builder().url("$base/audio/transcriptions")
                    .apply { if (r.secret.isNotBlank() && r.secret != ApiNoKey) header("Authorization", "Bearer ${r.secret}") }
                    .post(file {
                        addFormDataPart("model", r.model)
                        if (!r.auto) addFormDataPart("language", r.language)
                        when {
                            // Voxtral prend une liste de mots, les autres une phrase d'amorce.
                            p == Provider.MISTRAL -> r.vocabulary.flatMap { it.split(' ') }.filter { it.isNotBlank() }.take(100).forEach { addFormDataPart("context_bias", it) }
                            else -> {
                                addFormDataPart("response_format", "json")
                                addFormDataPart("temperature", "0")
                                if (r.vocabulary.isNotEmpty()) addFormDataPart("prompt", r.vocabulary.joinToString(", ").take(800))
                            }
                        }
                    }).build()
            }
        }
    }

    private fun text(p: Provider, root: JsonObject): String = when (p) {
        Provider.DEEPGRAM -> root.at("results", "channels", 0, "alternatives", 0, "transcript")
        else -> root["text"]
    }?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

    private fun JsonElement.at(vararg path: Any): JsonElement? = path.fold(this as JsonElement?) { e, k ->
        when { e is JsonObject && k is String -> e[k]; k is Int -> (e as? kotlinx.serialization.json.JsonArray)?.getOrNull(k); else -> null }
    }

    /** Modèles de texte rapides, pour appliquer un style après la transcription. */
    private val WRITERS = mapOf(Provider.GROQ to "openai/gpt-oss-20b", Provider.MISTRAL to "mistral-small-latest", Provider.OPENAI to "gpt-4o-mini")
    fun canFormat(p: Provider) = p in WRITERS

    suspend fun format(p: Provider, secret: String, text: String, instruction: String): Formatted? = runCatching {
        val payload = buildJsonObject {
            put("model", WRITERS.getValue(p))
            put("temperature", 0.1)
            put("max_tokens", 2048)
            if (p == Provider.GROQ) put("reasoning_effort", "low")
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", instruction) }
                addJsonObject { put("role", "user"); put("content", text) }
            }
        }
        val request = Request.Builder().url("${openAiBase(p)}/chat/completions").header("Authorization", "Bearer $secret")
            .post(payload.toString().toRequestBody(JSON)).build()
        Http.clientWithTimeout(8_000).newCall(request).awaitResponse().use { response ->
            if (!response.isSuccessful) return null
            val root = json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
            val out = root.at("choices", 0, "message", "content")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (out.isBlank()) null else Formatted(out, root.at("usage", "total_tokens")?.jsonPrimitive?.longOrNull ?: 0L)
        }
    }.getOrNull()

    /** Vérifie une clé sans rien transcrire. @return le code HTTP, 0 sans réseau. */
    suspend fun check(p: Provider, secret: String, custom: String): Int {
        val (url, header) = when (p) {
            Provider.DEEPGRAM -> "https://api.deepgram.com/v1/projects" to ("Authorization" to "Token $secret")
            Provider.ELEVENLABS -> "https://api.elevenlabs.io/v1/models" to ("xi-api-key" to secret)
            else -> "${openAiBase(p, custom) ?: return 400}/models" to ("Authorization" to "Bearer $secret")
        }
        return runCatching { Http.clientWithTimeout(12_000).newCall(Request.Builder().url(url).header(header.first, header.second).build()).awaitResponse().use { it.code } }.getOrDefault(0)
    }

    private fun message(body: String): String = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        (root.at("error", "message") ?: root.at("detail", "message") ?: root["message"] ?: root["err_msg"])?.jsonPrimitive?.contentOrNull
    }.getOrNull().orEmpty().take(180)
}

/** Marque des fournisseurs sans clé. */
const val ApiNoKey = "no-key"
