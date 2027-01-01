package com.botillon.flowscribe.ai

import com.botillon.flowscribe.data.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Les services qui travaillent en trois temps : déposer le son, lancer le travail, attendre le texte.
 * Plus longs qu'une réponse directe, donc plutôt des relais.
 */
object SlowSpeech {
    val providers = setOf(Provider.SPEECHMATICS, Provider.GLADIA, Provider.ASSEMBLYAI, Provider.HUGGINGFACE, Provider.COHERE, Provider.QWEN)

    private val json = Json { ignoreUnknownKeys = true }
    private val WAV = "audio/wav".toMediaType()
    private val JSON = "application/json".toMediaType()
    private class Refused(val code: Int, text: String) : Exception(text)

    suspend fun transcribe(p: Provider, r: SpeechRequest): ProviderOutcome {
        val started = System.currentTimeMillis()
        fun failed(error: String, code: Int = 0, late: Boolean = false) = ProviderOutcome.failure(p, r.model, error, code, latencyMs = System.currentTimeMillis() - started, timedOut = late)
        return try {
            val text = withTimeout(maxOf(r.timeoutMs, 40_000L)) {
                when (p) {
                    Provider.SPEECHMATICS -> speechmatics(r)
                    Provider.GLADIA -> gladia(r)
                    Provider.ASSEMBLYAI -> assembly(r)
                    Provider.COHERE -> space(r, "coherelabs-cohere-transcribe-03-2026", "transcribe") { add(spoken(r)) }
                    Provider.QWEN -> space(r, "qwen-qwen3-asr-demo", "asr_inference") { add(r.vocabulary.joinToString(", ")); add(if (r.auto || r.language !in QWEN) "auto" else r.language); add(false) }
                    else -> space(r, "openai-whisper", "predict") { add("transcribe") }
                }
            }.trim()
            if (text.isBlank()) failed("", 200) else ProviderOutcome.ok(p, r.model, text, System.currentTimeMillis() - started, audioSeconds = r.seconds)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            failed("", late = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Refused) {
            failed(e.message.orEmpty(), e.code)
        } catch (e: Exception) {
            failed(friendlyNetworkError(e))
        }
    }

    private suspend fun send(url: String, header: Pair<String, String>?, body: RequestBody? = null): String {
        val request = Request.Builder().url(url).apply { if (header != null) header(header.first, header.second); if (body != null) post(body) }.build()
        return Http.clientWithTimeout(40_000).newCall(request).awaitResponse().use { a ->
            val text = a.body?.string().orEmpty()
            if (!a.isSuccessful) throw Refused(a.code, text.take(160))
            text
        }
    }

    private fun parse(s: String) = json.parseToJsonElement(s).jsonObject
    private fun JsonElement?.text(key: String) = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun file(field: String, r: SpeechRequest, more: MultipartBody.Builder.() -> Unit = {}) =
        MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart(field, "dictation.wav", r.wav.toRequestBody(WAV)).apply(more).build()

    /** Demande de plus en plus rarement, jusqu'à ce que [done] rende un texte. */
    private suspend fun wait(ask: suspend () -> String?): String {
        var pause = 350L
        while (true) {
            delay(pause)
            ask()?.let { return it }
            pause = (pause * 1.3).toLong().coerceAtMost(2_000L)
        }
    }

    private suspend fun speechmatics(r: SpeechRequest): String {
        val base = "https://asr.api.speechmatics.com/v2/jobs"
        val key = "Authorization" to "Bearer ${r.secret}"
        val config = buildJsonObject {
            put("type", "transcription")
            putJsonObject("transcription_config") {
                put("language", if (r.auto) "auto" else if (r.language == "zh") "cmn" else r.language)
                put("operating_point", r.model)
                if (r.vocabulary.isNotEmpty()) putJsonArray("additional_vocab") { r.vocabulary.forEach { addJsonObject { put("content", it) } } }
            }
        }
        val id = parse(send(base, key, file("data_file", r) { addFormDataPart("config", config.toString()) })).text("id")
        return wait {
            when (parse(send("$base/$id", key))["job"].text("status")) {
                "done" -> send("$base/$id/transcript?format=txt", key)
                "running" -> null
                else -> throw Refused(500, "Speechmatics")
            }
        }
    }

    private suspend fun gladia(r: SpeechRequest): String {
        val key = "x-gladia-key" to r.secret
        val sound = parse(send("https://api.gladia.io/v2/upload", key, file("audio", r))).text("audio_url")
        val order = buildJsonObject {
            put("audio_url", sound)
            putJsonObject("language_config") { putJsonArray("languages") { if (!r.auto) add(r.language) } }
        }
        val result = parse(send("https://api.gladia.io/v2/pre-recorded", key, order.toString().toRequestBody(JSON))).text("result_url")
        return wait {
            val job = parse(send(result, key))
            when (job.text("status")) {
                "done" -> ((job["result"] as? JsonObject)?.get("transcription")).text("full_transcript")
                "error" -> throw Refused(500, "Gladia")
                else -> null
            }
        }
    }

    private suspend fun assembly(r: SpeechRequest): String {
        val base = "https://api.assemblyai.com/v2"
        val key = "authorization" to r.secret
        val order = buildJsonObject {
            put("audio_url", parse(send("$base/upload", key, r.wav.toRequestBody("application/octet-stream".toMediaType()))).text("upload_url"))
            if (r.auto) put("language_detection", true) else put("language_code", r.language)
        }
        val id = parse(send("$base/transcript", key, order.toString().toRequestBody(JSON))).text("id")
        return wait {
            val job = parse(send("$base/transcript/$id", key))
            when (job.text("status")) {
                "completed" -> job.text("text")
                "error" -> throw Refused(500, job.text("error"))
                else -> null
            }
        }
    }

    private val COHERE = setOf("en", "fr", "de", "es", "pt", "it", "nl", "pl", "el", "ar", "vi", "zh", "ja", "ko")
    private val QWEN = setOf("zh", "en", "ja", "ko", "es", "fr", "de", "ar", "it", "ru", "pt")

    /** Cohere veut connaître la langue : celle choisie, sinon celle du téléphone. */
    private fun spoken(r: SpeechRequest): String = (if (r.auto) java.util.Locale.getDefault().language else r.language).takeIf { it in COHERE } ?: throw Refused(415, "Cohere")

    /** Démonstration publique chez Hugging Face, sans clé. Un jeton facultatif donne sa propre part de temps. */
    private suspend fun space(r: SpeechRequest, name: String, work: String, more: JsonArrayBuilder.() -> Unit): String {
        val base = "https://$name.hf.space/gradio_api"
        val key = if (r.secret.isBlank() || r.secret == ApiNoKey) null else "Authorization" to "Bearer ${r.secret}"
        val path = (json.parseToJsonElement(send("$base/upload", key, file("files", r))).jsonArray.first() as JsonPrimitive).content
        val order = buildJsonObject {
            putJsonArray("data") { addJsonObject { put("path", path); putJsonObject("meta") { put("_type", "gradio.FileData") } }; more() }
        }
        val id = parse(send("$base/call/$work", key, order.toString().toRequestBody(JSON))).text("event_id")
        // La réponse est un flux d'événements : « complete » porte le texte, « error » un refus (souvent : trop de monde).
        val lines = send("$base/call/$work/$id", key).lines()
        val end = lines.indexOfLast { it.startsWith("event: complete") }
        if (end < 0) throw Refused(429, "Hugging Face")
        return (json.parseToJsonElement(lines[end + 1].removePrefix("data:").trim()) as JsonArray).firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
    }
}
