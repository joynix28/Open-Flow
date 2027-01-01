package com.botillon.flowscribe

import android.app.Application
import com.botillon.flowscribe.ai.LocalSpeech
import com.botillon.flowscribe.ai.SystemSpeech
import com.botillon.flowscribe.ai.TranscriptionEngine
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.service.Widgets
import com.botillon.flowscribe.system.Updates
import com.botillon.flowscribe.data.ApiKeyStore
import com.botillon.flowscribe.data.SettingsStore
import com.botillon.flowscribe.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OpenFlowApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
    val keyStore: ApiKeyStore by lazy { ApiKeyStore(this) }
    val engine: TranscriptionEngine by lazy { TranscriptionEngine(this, keyStore, SystemSpeech(this, appScope), LocalSpeech(this, appScope)) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Notifications.ensureChannels(this)
        appScope.launch {
            runCatching { settingsStore.seedIfNeeded() }
            Updates.daily(this@OpenFlowApp)
        }
        Widgets.follow(this)
        SystemLink.listen(this)
        SystemLink.auto(this)
    }

    companion object {
        @Volatile
        lateinit var instance: OpenFlowApp
    }
}