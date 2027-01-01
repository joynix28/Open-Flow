package com.botillon.flowscribe.ui

import android.app.Application
import androidx.annotation.StringRes
import com.botillon.flowscribe.R
import com.botillon.flowscribe.data.KeyProblem
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.system.KeepAlive
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.Permissions
import com.botillon.flowscribe.data.ApiKeyEntry
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.data.DictionaryEntry
import com.botillon.flowscribe.data.HistoryEntry
import com.botillon.flowscribe.data.PromptDefaults
import com.botillon.flowscribe.data.PromptPreset
import com.botillon.flowscribe.data.Provider
import com.botillon.flowscribe.service.FloatingBubbleService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class PermissionState(
    val microphone: Boolean = false,
    val overlay: Boolean = false,
    val accessibility: Boolean = false,
    val notifications: Boolean = false,
    val battery: Boolean = false,
    val admin: Boolean = false,
    val keyboard: Boolean = false,
) {
    val configured: Int
        get() = listOf(microphone, overlay, accessibility).count { it }

    val ready: Boolean
        get() = microphone && overlay
}

data class KeyProbe(
    val running: Boolean = false,
    val ok: Boolean = false,
    val message: String? = null,
)

data class UiMessage(val id: Long = System.nanoTime(), val text: String)

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as OpenFlowApp
    private val store = app.settingsStore
    private val keyStore = app.keyStore
    private val engine = app.engine

    val settings: StateFlow<AppSettings> = store.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val ready: StateFlow<Boolean> = store.settings
        .map { true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val prompts: StateFlow<List<PromptPreset>> = store.prompts
        .stateIn(viewModelScope, SharingStarted.Eagerly, PromptDefaults.builtIn)

    val dictionary: StateFlow<List<DictionaryEntry>> = store.dictionary
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val history: StateFlow<List<HistoryEntry>> = store.history
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val bubbleRunning: StateFlow<Boolean> = FloatingBubbleService.running

    private val _permissions = MutableStateFlow(PermissionState())
    val permissions: StateFlow<PermissionState> = _permissions.asStateFlow()

    private val _keys = MutableStateFlow<Map<Provider, List<ApiKeyEntry>>>(emptyMap())
    val keys: StateFlow<Map<Provider, List<ApiKeyEntry>>> = _keys.asStateFlow()

    private val _probes = MutableStateFlow<Map<String, KeyProbe>>(emptyMap())
    val probes: StateFlow<Map<String, KeyProbe>> = _probes.asStateFlow()

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    init {
        refreshKeys()
        refreshPermissions()
        SystemLink.refresh(application)
    }

    // ------------------------------------------------------------- permissions

    fun refreshPermissions() {
        val context = getApplication<Application>()
        _permissions.value = PermissionState(
            microphone = Permissions.hasMicrophone(context),
            overlay = Permissions.canDrawOverlays(context),
            accessibility = Permissions.isAccessibilityEnabled(context),
            notifications = Permissions.notificationsEnabled(context),
            battery = Permissions.ignoresBatteryOptimizations(context),
            admin = KeepAlive.isAdmin(context),
            keyboard = Permissions.isKeyboardEnabled(context),
        )
        SystemLink.refresh(context)
    }

    fun refreshAll() {
        refreshPermissions()
        refreshKeys()
    }

    // ------------------------------------------------------------------ bubble

    fun toggleBubble() {
        val context = getApplication<Application>()
        when {
            FloatingBubbleService.isRunning -> FloatingBubbleService.stop(context)
            !Permissions.hasMicrophone(context) -> notify(R.string.error_mic_permission)
            !Permissions.canDrawOverlays(context) -> notify(R.string.need_overlay)
            else -> { set { copy(bubbleVisible = true) }; if (!FloatingBubbleService.start(context)) notify(R.string.error_mic_busy) }
        }
    }

    fun dictate() {
        val context = getApplication<Application>()
        if (Permissions.hasMicrophone(context)) FloatingBubbleService.start(context, FloatingBubbleService.ACTION_TOGGLE_DICTATION) else notify(R.string.error_mic_permission)
    }

    // -------------------------------------------------------------------- keys

    fun refreshKeys() {
        _keys.value = Provider.entries.associateWith { keyStore.keys(it) }
    }

    fun addKey(provider: Provider, label: String, secret: String): Result<ApiKeyEntry> {
        val result = keyStore.add(provider, label, secret)
        result.onSuccess {
            refreshKeys()
            notify(R.string.key_added)
        }.onFailure {
            notify((it as? KeyProblem)?.text ?: R.string.key_short)
        }
        return result
    }

    fun deleteKey(provider: Provider, id: String) {
        keyStore.delete(provider, id)
        refreshKeys()
    }

    fun setKeyEnabled(provider: Provider, id: String, enabled: Boolean) {
        keyStore.setEnabled(provider, id, enabled)
        refreshKeys()
    }

    fun testKey(provider: Provider, entry: ApiKeyEntry) {
        if (_probes.value[entry.id]?.running == true) return
        _probes.value = _probes.value + (entry.id to KeyProbe(running = true))
        viewModelScope.launch {
            val problem = withContext(Dispatchers.IO) { engine.testKey(provider, entry.secret, settings.value) }
            val probe = KeyProbe(ok = problem == null, message = problem)
            _probes.value = _probes.value + (entry.id to probe)
            refreshKeys()
        }
    }

    fun probeFor(id: String): KeyProbe? = _probes.value[id]

    // ----------------------------------------------------------------- prompts

    fun selectPrompt(id: String) = set { copy(activePromptId = id) }

    fun createPrompt(
        name: String,
        description: String,
        instructions: String,
        appPackages: List<String> = emptyList(),
    ) {
        val prompt = PromptPreset(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            description = description.trim(),
            instructions = instructions.trim(),
            appPackages = appPackages,
        )
        launchStore { addPrompt(prompt) }
    }

    fun updatePrompt(prompt: PromptPreset) {
        launchStore { updatePrompt(prompt) }
    }

    fun duplicatePrompt(prompt: PromptPreset) {
        val copy = prompt.copy(
            id = UUID.randomUUID().toString(),
            name = "${prompt.name} 2",
            builtIn = false,
        )
        launchStore { addPrompt(copy) }
    }

    fun deletePrompt(id: String) {
        viewModelScope.launch {
            val current = settings.value.activePromptId
            if (current == id) store.update { copy(activePromptId = PromptDefaults.CLEAN_ID) }
            store.deletePrompt(id)
        }
    }

    fun resetPrompts() {
        launchStore { resetPrompts() }
    }

    // -------------------------------------------------------------- dictionary

    fun addDictionaryEntry(term: String, replacement: String, caseSensitive: Boolean) {
        val entry = DictionaryEntry(
            term = term.trim(),
            replacement = replacement.trim(),
            caseSensitive = caseSensitive,
        )
        if (entry.term.isBlank()) {
            return
        }
        launchStore { addDictionaryEntry(entry) }
    }

    fun updateDictionaryEntry(entry: DictionaryEntry) = launchStore { updateDictionaryEntry(entry) }

    fun deleteDictionaryEntry(id: String) {
        launchStore { deleteDictionaryEntry(id) }
    }

    // ---------------------------------------------------------------- settings

    /** Un seul chemin pour changer un réglage : `vm.set { copy(haptics = true) }`. */
    fun set(change: AppSettings.() -> AppSettings) = launchStore { update(change) }

    fun completeOnboarding() = set { copy(onboardingDone = true, guide = AppSettings.GUIDE) }
    /** Le guide se revoit quand on veut. */
    fun replayGuide() = set { copy(guide = 0) }

    /** Les modèles que chaque clé ouvre aujourd'hui, demandés aux services. */
    private val _models = MutableStateFlow<Map<Provider, List<String>>>(emptyMap())
    val models: StateFlow<Map<Provider, List<String>>> = _models.asStateFlow()
    fun findModels(p: Provider) {
        if (p in _models.value) return
        val key = keyStore.usableKeys(p).firstOrNull() ?: return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { com.botillon.flowscribe.ai.CloudSpeech.models(p, key.secret, settings.value.customUrl) }
            if (found.isNotEmpty()) _models.value = _models.value + (p to found)
        }
    }

    /** Ajoute une clé là où elle doit aller, puis la vérifie. @return le moteur qui l'a reçue. */
    /** Une clé, ou plusieurs d'un coup : une par ligne, chacune essayée aussitôt. */
    fun pasteKeys(p: Provider, text: String): Provider? =
        text.split(Regex("[\\s,;]+")).filter { it.length >= 8 }.ifEmpty { listOf(text) }.take(com.botillon.flowscribe.data.ApiKeyStore.MAX_KEYS).map { pasteKey(p, it) }.firstOrNull { it != null }

    fun testAll(p: Provider) = keys.value[p].orEmpty().forEach { testKey(p, it) }

    fun pasteKey(p: Provider, secret: String): Provider? {
        val home = Provider.of(secret)?.takeIf { it != p && it.takesKey } ?: p
        val entry = addKey(home, "", secret).getOrNull() ?: return null
        if (home != p) notify(getApplication<Application>().getString(R.string.key_moved, home.shortLabel))
        testKey(home, entry)
        return home
    }

    // -------------------------------------------------------------------- data

    fun exportJson(): String = store.export(settings.value, prompts.value, dictionary.value)
    fun importJson(text: String) { viewModelScope.launch { notify(if (store.import(text)) R.string.import_done else R.string.import_failed) } }

    fun clearHistory() {
        launchStore { clearHistory() }
    }

    // ------------------------------------------------------------------ helpers

    private fun launchStore(block: suspend com.botillon.flowscribe.data.SettingsStore.() -> Unit) {
        viewModelScope.launch { store.block() }
    }

    fun notify(@StringRes text: Int) = notify(getApplication<Application>().getString(text))

    fun notify(text: String) {
        _message.value = UiMessage(text = text)
    }

    fun consumeMessage(id: Long) {
        if (_message.value?.id == id) _message.value = null
    }
}
