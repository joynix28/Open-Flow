package com.botillon.flowscribe.data

import androidx.annotation.StringRes
import com.botillon.flowscribe.R
import kotlinx.serialization.Serializable
import java.util.UUID

/** Un moteur de transcription. Tous savent faire la même chose : du son vers du texte. */
enum class Provider(
    val id: String,
    val label: String,
    val shortLabel: String,
    val keyHint: String,
    /** Page où l'on crée sa clé : ouverte d'un toucher depuis l'application. */
    val docsUrl: String,
    val defaultModel: String,
    val models: List<String>,
    val requiresKey: Boolean = true,
    /** Utilisable sans payer : palier gratuit permanent, ou aucun compte. */
    val free: Boolean = false,
    val cloud: Boolean = true,
) {
    GEMINI(
        "gemini", "Google Gemini", "Gemini", "AIza…", "https://aistudio.google.com/app/apikey",
        "gemini-3.5-flash-lite",
        listOf("gemini-3.5-flash-lite", "gemini-transcribe-1", "gemini-3.8-flash", "gemini-3.5-flash", "gemini-2.5-flash-lite"),
        free = true,
    ),
    GROQ(
        "groq", "Groq Whisper", "Groq", "gsk_…", "https://console.groq.com/keys",
        "whisper-large-v3-turbo", listOf("whisper-large-v3-turbo", "whisper-large-v3"), free = true,
    ),
    MISTRAL(
        "mistral", "Mistral Voxtral", "Mistral", "…", "https://console.mistral.ai/api-keys",
        "voxtral-mini-latest", listOf("voxtral-mini-latest"),
    ),
    CLOUDFLARE(
        "cloudflare", "Cloudflare Workers AI", "Cloudflare", "accountId|token", "https://dash.cloudflare.com/profile/api-tokens",
        "@cf/openai/whisper-large-v3-turbo",
        listOf("@cf/openai/whisper-large-v3-turbo", "@cf/openai/whisper", "@cf/deepgram/nova-3", "@cf/xai/grok-stt"),
        free = true,
    ),
    DEEPGRAM(
        "deepgram", "Deepgram Nova", "Deepgram", "…", "https://console.deepgram.com/",
        "nova-3", listOf("nova-3", "nova-2"),
    ),
    ELEVENLABS(
        "elevenlabs", "ElevenLabs Scribe", "ElevenLabs", "sk_…", "https://elevenlabs.io/app/settings/api-keys",
        "scribe_v2", listOf("scribe_v2", "scribe_v1"), free = true,
    ),
    OPENAI(
        "openai", "OpenAI", "OpenAI", "sk-…", "https://platform.openai.com/api-keys",
        "gpt-4o-mini-transcribe", listOf("gpt-4o-mini-transcribe", "gpt-4o-transcribe", "whisper-1"),
    ),
    /** N'importe quel serveur compatible OpenAI : whisper.cpp, LocalAI, faster-whisper… */
    CUSTOM("custom", "OpenAI API", "Custom", "…", "", "whisper-1", emptyList(), requiresKey = false, free = true),
    /** Reconnaissance vocale fournie par le téléphone (Google, Samsung, Xiaomi…). */
    SYSTEM("system", "Android", "Android", "", "", "system", emptyList(), requiresKey = false, free = true, cloud = false),
    /** Whisper sur le téléphone, sans Internet. */
    LOCAL("local", "Whisper", "Whisper", "", "", "local", emptyList(), requiresKey = false, free = true, cloud = false),
    APERTURE(
        "aperture", "Aperture Science", "Aperture", "", "https://aperture-sciences.com",
        "parakeet", listOf("parakeet"), requiresKey = false, free = true,
    );

    /** Gemini suit la consigne lui-même ; les autres ne font qu'écrire ce qu'ils entendent. */
    val isSpeechToText: Boolean get() = this != GEMINI

    companion object {
        fun fromId(id: String?): Provider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/**
 * Voie d'écriture dans le champ actif. Les noms AUTO / SET_TEXT / PASTE sont
 * ceux déjà stockés dans les réglages des versions précédentes : ne pas les
 * renommer, sinon les préférences existantes retombent sur AUTO.
 */
enum class InsertMode(@StringRes val label: Int) {
    AUTO(R.string.insert_auto), KEYBOARD(R.string.insert_keyboard), SET_TEXT(R.string.insert_field), PASTE(R.string.insert_paste)
}

/**
 * Chemin de capture micro. Sur certains téléphones (ex. Xiaomi), le chemin
 * « voix » applique un antibruit agressif qui dégrade la dictée alors que
 * l'enregistreur système est propre : ces modes permettent de comparer.
 * Les noms STANDARD / RECORDER / RAW sont stockés tels quels dans les
 * réglages : ne pas les renommer.
 */
enum class MicMode(@StringRes val label: Int) {
    STANDARD(R.string.mic_standard), RECORDER(R.string.mic_recorder), RAW(R.string.mic_raw)
}

enum class ThemeMode(@StringRes val label: Int) { SYSTEM(R.string.theme_system), DARK(R.string.theme_dark), LIGHT(R.string.theme_light) }

/** Teinte et saturation d'où toute la palette est calculée (voir ui/theme). */
enum class Palette(@StringRes val label: Int, val hue: Float, val chroma: Float) {
    DYNAMIC(R.string.palette_dynamic, 12f, 0.9f),
    PERSIMMON(R.string.palette_persimmon, 12f, 0.95f),
    VIOLET(R.string.palette_violet, 258f, 0.8f),
    OCEAN(R.string.palette_ocean, 212f, 0.85f),
    FOREST(R.string.palette_forest, 160f, 0.7f),
    GOLD(R.string.palette_gold, 40f, 0.9f),
    GRAPHITE(R.string.palette_graphite, 250f, 0.08f),
}

enum class GlassLevel(@StringRes val label: Int, val veil: Float, val blur: Int) {
    OFF(R.string.glass_off, 1f, 0), SOFT(R.string.glass_soft, 0.62f, 14), CLEAR(R.string.glass_clear, 0.34f, 7)
}

enum class MotionLevel(@StringRes val label: Int) { EXPRESSIVE(R.string.motion_expressive), CALM(R.string.motion_calm), NONE(R.string.motion_none) }

/** Comment les fournisseurs se passent le relais. */
enum class RelayMode(@StringRes val label: Int, @StringRes val hint: Int) {
    RELAY(R.string.relay_relay, R.string.relay_relay_hint),
    HEDGE(R.string.relay_hedge, R.string.relay_hedge_hint),
    RACE(R.string.relay_race, R.string.relay_race_hint),
}

@Serializable
data class ApiKeyEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val secret: String = "",
    val enabled: Boolean = true,
    val cooldownUntil: Long = 0L,
    val failCount: Int = 0,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long = 0L,
    // Compteurs cumulés, persistés localement uniquement.
    val requests: Int = 0,
    val totalTokens: Long = 0L,
    val totalAudioSeconds: Double = 0.0,
    val totalNeurons: Double = 0.0,
    // Compteurs du jour, remis à zéro au changement de date locale (epoch day).
    val usageDay: Long = 0L,
    val requestsToday: Int = 0,
    val tokensToday: Long = 0L,
    val audioSecondsToday: Double = 0.0,
    val neuronsToday: Double = 0.0,
) {
    val isCoolingDown: Boolean get() = cooldownUntil > System.currentTimeMillis()
    val masked: String
        get() = when {
            secret.length <= 8 -> "••••••••"
            else -> secret.take(4) + "…" + secret.takeLast(4)
        }
    val hasUsage: Boolean get() = requests > 0

    /** Aucun compteur ne doit « sauter » un jour sans requête. */
    fun countersForToday(): ApiKeyEntry {
        val today = epochDay()
        return if (usageDay == today) this else copy(
            usageDay = today,
            requestsToday = 0,
            tokensToday = 0L,
            audioSecondsToday = 0.0,
            neuronsToday = 0.0,
        )
    }

    fun record(tokens: Long, audioSeconds: Double, neurons: Double): ApiKeyEntry {
        val today = epochDay()
        val sameDay = usageDay == today
        return copy(
            requests = requests + 1,
            totalTokens = totalTokens + tokens.coerceAtLeast(0L),
            totalAudioSeconds = totalAudioSeconds + audioSeconds.coerceAtLeast(0.0),
            totalNeurons = totalNeurons + neurons.coerceAtLeast(0.0),
            lastUsedAt = System.currentTimeMillis(),
            usageDay = today,
            requestsToday = (if (sameDay) requestsToday else 0) + 1,
            tokensToday = (if (sameDay) tokensToday else 0L) + tokens.coerceAtLeast(0L),
            audioSecondsToday = (if (sameDay) audioSecondsToday else 0.0) + audioSeconds.coerceAtLeast(0.0),
            neuronsToday = (if (sameDay) neuronsToday else 0.0) + neurons.coerceAtLeast(0.0),
        )
    }

    companion object {
        fun epochDay(): Long = System.currentTimeMillis() / 86_400_000L
    }
}

@Serializable
data class PromptPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val instructions: String,
    val builtIn: Boolean = false,
    /** Packages Android auxquels ce style s'applique automatiquement. */
    val appPackages: List<String> = emptyList(),
) {
    fun matchesPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return appPackages.any { it.trim().equals(pkg, ignoreCase = true) }
    }
}

enum class BubbleAccent(val base: Long, val deep: Long, val glow: Long) {
    PERSIMMON(0xFFFF8A65, 0xFFC5341A, 0xFFFF5A36),
    VIOLET(0xFF9E86FF, 0xFF4B2FBF, 0xFF7C5CFF),
    MINT(0xFF7DE2D1, 0xFF0E7C6B, 0xFF2ED3B7),
    CORAL(0xFFFFA78F, 0xFFC9402B, 0xFFFF6B57),
    AZURE(0xFF8EC5FF, 0xFF1E5FB0, 0xFF3D9BFF),
    SUNSET(0xFFFFC27A, 0xFFB3561E, 0xFFFF8A3D),
    GRAPHITE(0xFFC6C2D6, 0xFF3A3848, 0xFF8B86A3),
}

enum class BubbleIcon(@StringRes val label: Int) { MIC(R.string.icon_mic), SPARK(R.string.icon_spark), WAVE(R.string.icon_wave), DOT(R.string.icon_dot) }

enum class BubbleGesture(@StringRes val label: Int) { TAP(R.string.gesture_tap), HOLD(R.string.gesture_hold) }

enum class BubbleShape(@StringRes val label: Int) { CIRCLE(R.string.shape_circle), SQUIRCLE(R.string.shape_squircle), DROP(R.string.shape_drop) }

@Serializable
data class DictionaryEntry(
    val id: String = UUID.randomUUID().toString(),
    val term: String,
    val replacement: String = "",
    val enabled: Boolean = true,
    val caseSensitive: Boolean = false,
)

@Serializable
data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val provider: String,
    val model: String,
    val latencyMs: Long,
    val at: Long = System.currentTimeMillis(),
    val appPackage: String? = null,
    val injected: Boolean = true,
)

/** Tous les réglages, enregistrés d'un bloc. Un champ nouveau prend sa valeur par défaut. */
@Serializable
data class AppSettings(
    /** Dans l'ordre de priorité. Le premier est le principal, les suivants prennent le relais. */
    val order: List<Provider> = DEFAULT_ORDER,
    val disabled: Set<Provider> = emptySet(),
    val models: Map<Provider, String> = emptyMap(),
    val customUrl: String = "",
    val localModel: String = "",
    val relay: RelayMode = RelayMode.HEDGE,
    val hedgeDelayMs: Long = 1200L,
    val dailyKeyRequestLimit: Int = 0,
    val language: String = "auto",
    val activePromptId: String = PromptDefaults.CLEAN_ID,
    val punctuation: Boolean = true,
    val spokenCommands: Boolean = true,
    val frenchTypography: Boolean = true,
    val autoCapitalize: Boolean = true,
    val autoSpace: Boolean = true,
    val insertMode: InsertMode = InsertMode.AUTO,
    val micMode: MicMode = MicMode.RAW,
    /** Type et nom du micro préféré ; vide = le système choisit. */
    val micDevice: String = "",
    val livePreview: Boolean = false,
    val previewIntervalMs: Long = 4000L,
    val maxDurationSec: Int = 180,
    val streamingMode: Boolean = false,
    val geminiLiveEnabled: Boolean = true,
    /** Style appliqué par une IA après un moteur qui n'écrit que ce qu'il entend. */
    val formatting: Boolean = true,
    val sendAppContext: Boolean = true,
    val appAwarePrompts: Boolean = true,

    val bubbleVisible: Boolean = true,
    val bubbleSizeDp: Int = 60,
    val bubbleOpacity: Float = 1f,
    val bubbleAccent: BubbleAccent = BubbleAccent.PERSIMMON,
    val bubbleIcon: BubbleIcon = BubbleIcon.WAVE,
    val bubbleShape: BubbleShape = BubbleShape.CIRCLE,
    val bubbleGesture: BubbleGesture = BubbleGesture.TAP,
    val bubbleSnap: Boolean = true,
    /** S'efface pendant que l'on fait une capture d'écran. */
    val hideOnCapture: Boolean = true,
    /** Pastille portée par le service d'accessibilité : reste là où les fenêtres flottantes sont masquées. */
    val bubbleReinforced: Boolean = false,

    val keepAlive: Boolean = true,
    val startOnBoot: Boolean = false,
    val haptics: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val palette: Palette = Palette.PERSIMMON,
    val glass: GlassLevel = GlassLevel.SOFT,
    val motion: MotionLevel = MotionLevel.EXPRESSIVE,
    val autoCheckUpdates: Boolean = true,
    val onboardingDone: Boolean = false,
) {
    /** Les fournisseurs en service, dans l'ordre ; ceux d'une version plus récente que l'ordre enregistré suivent. */
    val active: List<Provider> get() = (order + Provider.entries.filter { it !in order }).filter { it !in disabled }
    val primary: Provider get() = active.firstOrNull() ?: Provider.APERTURE
    fun model(p: Provider): String = models[p]?.takeIf { it.isNotBlank() } ?: p.defaultModel

    companion object {
        val DEFAULT_ORDER = listOf(
            Provider.GROQ, Provider.GEMINI, Provider.MISTRAL, Provider.CLOUDFLARE, Provider.DEEPGRAM, Provider.ELEVENLABS,
            Provider.OPENAI, Provider.CUSTOM, Provider.SYSTEM, Provider.LOCAL, Provider.APERTURE,
        )
    }
}

object PromptDefaults {
    const val CLEAN_ID = "clean"

    private val clean = PromptPreset(
        id = CLEAN_ID,
        name = "Dictée fidèle",
        description = "Transcription exacte, ponctuation et majuscules, zéro reformulation.",
        instructions = """
            Transcris l'audio mot pour mot. Ne reformule pas, ne résume pas, ne corrige pas le style.
            Ajoute la ponctuation et les majuscules en te basant sur le sens ET sur l'intonation :
            une intonation montante à la fin d'une phrase est une question, même sans mot interrogatif.
            Utilise « ? » pour les questions, « ! » pour les exclamations, « , » pour les pauses courtes.
            Conserve les hésitations utiles, supprime les « euh » répétés et les faux départs évidents.
            Écris les nombres et unités de façon naturelle (ex. « 3 euros », « 15 h 30 »).
            N'ajoute aucun commentaire, aucun guillemet autour du texte, aucune balise.
        """.trimIndent(),
        builtIn = true,
    )

    private val email = PromptPreset(
        id = "email",
        name = "Email pro",
        description = "Reformule en email professionnel clair, prêt à envoyer.",
        instructions = """
            Transforme la dictée en email professionnel dans la langue parlée.
            Garde le sens, le destinataire implicite et les demandes. Structure : formule d'appel si pertinente,
            corps concis en paragraphes, formule de politesse courte.
            Corrige l'oral, les hésitations et les répétitions. Ton naturel, direct, sans flagornerie.
            Ne mets pas d'objet ni de signature. Réponds uniquement avec le texte final.
        """.trimIndent(),
        builtIn = true,
    )

    private val notes = PromptPreset(
        id = "notes",
        name = "Notes structurées",
        description = "Transforme un flux parlé en notes courtes à puces.",
        instructions = """
            Transforme la dictée en notes structurées, dans la langue parlée.
            Utilise des puces « • » et des sous-puces « – » si nécessaire. Une idée par ligne.
            Garde les chiffres, noms, dates et actions. Supprime les hésitations et les digressions.
            Pas d'introduction, pas de conclusion. Réponds uniquement avec les notes.
        """.trimIndent(),
        builtIn = true,
    )

    private val message = PromptPreset(
        id = "message",
        name = "Message court",
        description = "Message instantané naturel, compact, sans lourdeur.",
        instructions = """
            Transforme la dictée en message court et naturel, adapté à une messagerie.
            Garde le ton de la personne. Deux ou trois phrases maximum si possible.
            Corrige les hésitations, garde la ponctuation utile. Pas de formule d'appel.
            Réponds uniquement avec le message.
        """.trimIndent(),
        builtIn = true,
    )

    private val code = PromptPreset(
        id = "code",
        name = "Technique / code",
        description = "Préserve les termes techniques, identifiants et ponctuation de code.",
        instructions = """
            Transcris la dictée en conservant strictement les termes techniques, noms de variables,
            commandes, chemins et identifiants. Ne traduis pas les termes anglais.
            Rends la ponctuation de code explicitement dictée (underscore, tiret, parenthèses, guillemets).
            Ne mets pas de bloc Markdown. Réponds uniquement avec le texte final.
        """.trimIndent(),
        builtIn = true,
    )

    val builtIn: List<PromptPreset> = listOf(clean, email, notes, message, code)

    fun cleanInstructions(): String = clean.instructions
}
