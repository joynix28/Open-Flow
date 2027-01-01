package com.botillon.flowscribe

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.spring
import kotlinx.coroutines.launch
import com.botillon.flowscribe.data.AppSettings
import com.botillon.flowscribe.ui.components.LiquidBar
import com.botillon.flowscribe.ui.theme.ambient
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.system.KeepAlive
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.screens.HomeScreen
import com.botillon.flowscribe.ui.screens.OnboardingScreen
import com.botillon.flowscribe.ui.screens.ProvidersScreen
import com.botillon.flowscribe.ui.screens.SettingsPage
import com.botillon.flowscribe.ui.screens.SettingsScreen
import com.botillon.flowscribe.ui.screens.StylesScreen
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import com.botillon.flowscribe.ui.theme.glass
import com.botillon.flowscribe.ui.theme.glassSource
import com.botillon.flowscribe.ui.theme.isDark
import com.botillon.flowscribe.ui.theme.rememberGlassState

enum class Tab(val label: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Rounded.Mic),
    PROVIDERS(R.string.tab_providers, Icons.Rounded.Hub),
    STYLES(R.string.tab_styles, Icons.Rounded.AutoAwesome),
    SETTINGS(R.string.tab_settings, Icons.Rounded.Tune),
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val asked = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshPermissions() }
    private var wanted by mutableStateOf<SettingsPage?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !vm.ready.value }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        read(intent)
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val ready by vm.ready.collectAsStateWithLifecycle()
            val dark = isDark(settings)
            LaunchedEffect(dark) { androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } }
            OpenFlowTheme(settings, dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when { !ready -> Unit; settings.guide < AppSettings.GUIDE -> OnboardingScreen(vm, ::request); else -> Shell() }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    private fun read(i: Intent?) { i?.getStringExtra("page")?.let { p -> wanted = SettingsPage.entries.firstOrNull { it.name.equals(p, true) } } }
    override fun onResume() { super.onResume(); SystemLink.visible(this); vm.refreshPermissions() }

    /** Demande une autorisation au moment où elle sert, et ouvre le bon écran quand Android n'a pas de fenêtre pour elle. */
    fun request(kind: PermKind) {
        fun open(i: Intent) = runCatching { startActivity(i) }
        when (kind) {
            PermKind.MICROPHONE -> asked.launch(Manifest.permission.RECORD_AUDIO)
            PermKind.OVERLAY -> open(Permissions.overlayIntent(this))
            PermKind.ACCESSIBILITY -> if (SystemLink.enableAccessibility(this)) vm.refreshPermissions() else open(Permissions.accessibilityIntent())
            PermKind.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) asked.launch(Manifest.permission.POST_NOTIFICATIONS) else open(Permissions.notificationSettingsIntent(this))
            PermKind.BATTERY -> open(Permissions.batteryIntent(this)).onFailure { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            PermKind.KEYBOARD -> open(Permissions.inputMethodSettingsIntent())
            PermKind.ADMIN -> if (KeepAlive.isAdmin(this)) { KeepAlive.leaveAdmin(this); vm.refreshPermissions() } else open(KeepAlive.adminIntent(this))
        }
    }

    @Composable
    private fun Shell() {
        val settings by vm.settings.collectAsStateWithLifecycle()
        val message by vm.message.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        val pager = rememberPagerState { Tab.entries.size }
        val scope = rememberCoroutineScope()
        var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
        val glass = rememberGlassState(settings.glass)
        val motion = LocalMotion.current
        fun go(t: Int) { scope.launch { if (motion.still) pager.scrollToPage(t) else pager.animateScrollToPage(t, animationSpec = spring(0.82f, 420f)) } }

        LaunchedEffect(wanted) { wanted?.let { page = it; pager.scrollToPage(Tab.SETTINGS.ordinal); wanted = null } }
        LaunchedEffect(message?.id) { message?.let { snackbar.showSnackbar(it.text); vm.consumeMessage(it.id) } }
        BackHandler(pager.currentPage != 0) { if (page != null && pager.currentPage == Tab.SETTINGS.ordinal) page = null else go(0) }

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassSource(glass).ambient { (pager.currentPage + pager.currentPageOffsetFraction) / Tab.entries.lastIndex }) {
                HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { n ->
                    when (Tab.entries[n]) {
                        Tab.HOME -> HomeScreen(vm, ::request, { go(Tab.PROVIDERS.ordinal) }, { go(Tab.STYLES.ordinal) }) { page = it; go(Tab.SETTINGS.ordinal) }
                        Tab.PROVIDERS -> ProvidersScreen(vm)
                        Tab.STYLES -> StylesScreen(vm)
                        Tab.SETTINGS -> AnimatedContent(page, transitionSpec = {
                            val way = if (targetState != null) 1 else -1
                            (slideInHorizontally(motion.spatial()) { it / 6 * way } + fadeIn(motion.effects())) togetherWith (slideOutHorizontally(motion.effects()) { -it / 6 * way } + fadeOut(motion.effects()))
                        }, label = "page") { p -> SettingsScreen(vm, p, ::request) { page = it } }
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SnackbarHost(snackbar)
                LiquidBar(pager, Tab.entries.map { it.label to it.icon }, glass) { if (pager.currentPage == it) page = null; go(it) }
            }
        }
    }
}
