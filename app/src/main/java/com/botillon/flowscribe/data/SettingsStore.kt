package com.botillon.flowscribe.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "flowscribe_settings")

class SettingsStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
        prettyPrint = false
    }

    private val prefs: Flow<Preferences> = context.dataStore.data.catch { emit(emptyPreferences()) }

    val settings: Flow<AppSettings> = prefs.map(::read)

    private fun read(p: Preferences): AppSettings =
        p[Keys.SETTINGS]?.let { raw -> runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull() } ?: legacy(p)

    /** Un seul chemin d'écriture pour tous les réglages. */
    suspend fun update(change: AppSettings.() -> AppSettings) = edit { it[Keys.SETTINGS] = json.encodeToString(read(it).change()) }

    /** Réglages de JoynixScribe 1 à 3, relus une dernière fois : rien n'est perdu à la mise à jour. */
    private fun legacy(p: Preferences): AppSettings {
        fun s(k: String) = p[stringPreferencesKey(k)]
        fun b(k: String, d: Boolean) = p[booleanPreferencesKey(k)] ?: d
        val base = AppSettings()
        val first = s("primary_provider")?.let(Provider::fromId)
        return base.copy(
            order = if (first == null) base.order else listOf(first) + base.order.filter { it != first },
            relay = when {
                !b("fallback_enabled", true) || b("hedge_enabled", false) || first == null -> base.relay
                else -> RelayMode.RELAY
            },
            models = Provider.entries.mapNotNull { m -> s("${m.id}_model")?.takeIf { it in m.models }?.let { m to it } }.toMap(),
            language = s("language") ?: base.language,
            activePromptId = s("active_prompt") ?: base.activePromptId,
            punctuation = b("punctuation", true),
            spokenCommands = b("spoken_commands", true),
            frenchTypography = b("french_typography", true),
            autoCapitalize = b("auto_capitalize", true),
            autoSpace = b("auto_space", true),
            insertMode = InsertMode.entries.firstOrNull { it.name == s("insert_mode") } ?: base.insertMode,
            micMode = MicMode.entries.firstOrNull { it.name == s("mic_mode") } ?: base.micMode,
            streamingMode = b("streaming_mode", false),
            geminiLiveEnabled = b("gemini_live_enabled", true),
            maxDurationSec = p[intPreferencesKey("max_duration")] ?: base.maxDurationSec,
            bubbleSizeDp = p[intPreferencesKey("bubble_size")] ?: base.bubbleSizeDp,
            bubbleAccent = BubbleAccent.entries.firstOrNull { it.name == s("bubble_accent") } ?: base.bubbleAccent,
            bubbleIcon = BubbleIcon.entries.firstOrNull { it.name == s("bubble_icon") } ?: base.bubbleIcon,
            bubbleGesture = BubbleGesture.entries.firstOrNull { it.name == s("bubble_gesture") } ?: base.bubbleGesture,
            haptics = b("haptics", true),
            theme = ThemeMode.entries.firstOrNull { it.name == s("theme") } ?: base.theme,
            dailyKeyRequestLimit = p[intPreferencesKey("daily_key_limit")] ?: 0,
            onboardingDone = b("onboarding_done", false),
        )
    }

    val prompts: Flow<List<PromptPreset>> = prefs.map { p ->
        val raw = p[Keys.PROMPTS]
        if (raw.isNullOrBlank()) PromptDefaults.builtIn
        else runCatching { json.decodeFromString<List<PromptPreset>>(raw) }.getOrDefault(PromptDefaults.builtIn)
            .ifEmpty { PromptDefaults.builtIn }
    }

    val dictionary: Flow<List<DictionaryEntry>> = prefs.map { p ->
        val raw = p[Keys.DICTIONARY]
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString<List<DictionaryEntry>>(raw) }.getOrDefault(emptyList())
    }

    val history: Flow<List<HistoryEntry>> = prefs.map { p ->
        val raw = p[Keys.HISTORY]
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString<List<HistoryEntry>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun seedIfNeeded() {
        context.dataStore.edit { p ->
            if (p[Keys.PROMPTS] == null) p[Keys.PROMPTS] = json.encodeToString(PromptDefaults.builtIn)
            if (p[Keys.DICTIONARY] == null) p[Keys.DICTIONARY] = "[]"
            if (p[Keys.HISTORY] == null) p[Keys.HISTORY] = "[]"
        }
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }

    suspend fun addPrompt(prompt: PromptPreset) = edit { p ->
        val list = decodePrompts(p).toMutableList()
        list.add(prompt)
        p[Keys.PROMPTS] = json.encodeToString(list)
    }

    suspend fun updatePrompt(prompt: PromptPreset) = edit { p ->
        val list = decodePrompts(p).map { if (it.id == prompt.id) prompt.copy(builtIn = it.builtIn) else it }
        p[Keys.PROMPTS] = json.encodeToString(list)
    }

    suspend fun deletePrompt(id: String) = edit { p ->
        val list = decodePrompts(p).filterNot { it.id == id && !it.builtIn }
        p[Keys.PROMPTS] = json.encodeToString(list)
    }

    suspend fun resetPrompts() = edit { p ->
        p[Keys.PROMPTS] = json.encodeToString(PromptDefaults.builtIn)
        p[Keys.SETTINGS] = json.encodeToString(read(p).copy(activePromptId = PromptDefaults.CLEAN_ID))
    }

    suspend fun addDictionaryEntry(entry: DictionaryEntry) = edit { p ->
        val list = decodeDictionary(p).toMutableList()
        list.add(entry)
        p[Keys.DICTIONARY] = json.encodeToString(list)
    }

    suspend fun updateDictionaryEntry(entry: DictionaryEntry) = edit { p ->
        val list = decodeDictionary(p).map { if (it.id == entry.id) entry else it }
        p[Keys.DICTIONARY] = json.encodeToString(list)
    }

    suspend fun deleteDictionaryEntry(id: String) = edit { p ->
        p[Keys.DICTIONARY] = json.encodeToString(decodeDictionary(p).filterNot { it.id == id })
    }

    suspend fun addHistory(entry: HistoryEntry) = edit { p ->
        val list = decodeHistory(p).toMutableList()
        list.add(0, entry)
        p[Keys.HISTORY] = json.encodeToString(list.take(120))
    }

    suspend fun clearHistory() = edit { p -> p[Keys.HISTORY] = "[]" }

    /** Réglages, styles et dictionnaire. Jamais les clés API. */
    fun export(settings: AppSettings, prompts: List<PromptPreset>, dictionary: List<DictionaryEntry>): String =
        json.encodeToString(Export(settings, prompts, dictionary))

    suspend fun import(text: String): Boolean {
        val e = runCatching { json.decodeFromString<Export>(text) }.getOrNull() ?: return false
        edit {
            it[Keys.SETTINGS] = json.encodeToString(e.settings.copy(onboardingDone = true))
            it[Keys.PROMPTS] = json.encodeToString(e.prompts)
            it[Keys.DICTIONARY] = json.encodeToString(e.dictionary)
        }
        return true
    }

    @kotlinx.serialization.Serializable
    private data class Export(val settings: AppSettings, val prompts: List<PromptPreset>, val dictionary: List<DictionaryEntry>)

    private fun decodePrompts(p: Preferences): List<PromptPreset> {
        val raw = p[Keys.PROMPTS] ?: return PromptDefaults.builtIn
        return runCatching { json.decodeFromString<List<PromptPreset>>(raw) }.getOrDefault(PromptDefaults.builtIn)
    }

    private fun decodeDictionary(p: Preferences): List<DictionaryEntry> {
        val raw = p[Keys.DICTIONARY] ?: return emptyList()
        return runCatching { json.decodeFromString<List<DictionaryEntry>>(raw) }.getOrDefault(emptyList())
    }

    private fun decodeHistory(p: Preferences): List<HistoryEntry> {
        val raw = p[Keys.HISTORY] ?: return emptyList()
        return runCatching { json.decodeFromString<List<HistoryEntry>>(raw) }.getOrDefault(emptyList())
    }

    private object Keys {
        val SETTINGS = stringPreferencesKey("settings_v4")
        val PROMPTS = stringPreferencesKey("prompts_v1")
        val DICTIONARY = stringPreferencesKey("dictionary_v1")
        val HISTORY = stringPreferencesKey("history_v1")
    }
}
