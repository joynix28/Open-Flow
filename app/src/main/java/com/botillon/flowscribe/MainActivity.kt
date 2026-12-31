package com.botillon.flowscribe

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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.system.KeepAlive
import com.botillon.flowscribe.ui.AppViewModel
import com.botillon.flowscribe.ui.PermKind
import com.botillon.flowscribe.ui.components.springy
import com.botillon.flowscribe.ui.screens.HomeScreen
import com.botillon.flowscribe.ui.screens.OnboardingScreen
import com.botillon.flowscribe.ui.screens.ProvidersScreen
import com.botillon.flowscribe.ui.screens.SettingsPage
import com.botillon.flowscribe.ui.screens.SettingsScreen
import com.botillon.flowscribe.ui.screens.StylesScreen
import com.botillon.flowscribe.ui.theme.GlassState
import com.botillon.flowscribe.ui.theme.LocalMotion
import com.botillon.flowscribe.ui.theme.OpenFlowTheme
import com.botillon.flowscribe.ui.theme.glass
import com.botillon.flowscribe.ui.theme.glassSource
import com.botillon.flowscribe.ui.theme.isDark
import com.botillon.flowscribe.ui.theme.lift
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
                    when { !ready -> Unit; !settings.onboardingDone -> OnboardingScreen(vm, ::request); else -> Shell() }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    private fun read(i: Intent?) { i?.getStringExtra("page")?.let { p -> wanted = SettingsPage.entries.firstOrNull { it.name.equals(p, true) } } }
    override fun onResume() { super.onResume(); vm.refreshPermissions() }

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
        var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
        var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
        val glass = rememberGlassState(settings.glass)
        val motion = LocalMotion.current

        LaunchedEffect(wanted) { wanted?.let { tab = Tab.SETTINGS; page = it; wanted = null } }
        LaunchedEffect(message?.id) { message?.let { snackbar.showSnackbar(it.text); vm.consumeMessage(it.id) } }
        BackHandler(tab != Tab.HOME) { if (page != null && tab == Tab.SETTINGS) page = null else tab = Tab.HOME }

        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                tab to page.takeIf { tab == Tab.SETTINGS },
                Modifier.fillMaxSize().glassSource(glass).background(MaterialTheme.colorScheme.background),
                transitionSpec = {
                    val forward = targetState.first.ordinal > initialState.first.ordinal || targetState.second != null
                    val way = if (forward) 1 else -1
                    (slideInHorizontally(motion.spatial()) { it / 8 * way } + fadeIn(motion.effects())) togetherWith (slideOutHorizontally(motion.effects()) { -it / 8 * way } + fadeOut(motion.effects()))
                }, label = "page",
            ) { (t, p) ->
                when (t) {
                    Tab.HOME -> HomeScreen(vm, ::request, { tab = Tab.PROVIDERS }) { tab = Tab.STYLES }
                    Tab.PROVIDERS -> ProvidersScreen(vm)
                    Tab.STYLES -> StylesScreen(vm)
                    Tab.SETTINGS -> SettingsScreen(vm, p, ::request) { page = it }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SnackbarHost(snackbar)
                NavBar(tab, glass) { if (tab == it) page = null; tab = it }
            }
        }
    }

    /** Barre flottante en verre. Le repère glisse d'un onglet à l'autre avec un ressort. */
    @Composable
    private fun NavBar(selected: Tab, glass: GlassState, onSelect: (Tab) -> Unit) {
        val scheme = MaterialTheme.colorScheme
        val at by animateFloatAsState(selected.ordinal.toFloat(), LocalMotion.current.spatial(), label = "tab")
        val mark = scheme.primary
        Row(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().lift(34.dp).glass(glass, 34.dp, scheme.surfaceContainerHigh, scheme.onSurface.copy(alpha = 0.18f), blur = glass.level.blur.dp).padding(6.dp)
                .drawBehind {
                    val w = size.width / Tab.entries.size
                    val x = (if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) Tab.entries.size - 1 - at else at) * w
                    drawRoundRect(mark, Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2))
                },
        ) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val source = remember { MutableInteractionSource() }
                val ink = if (on) scheme.onPrimary else scheme.onSurface
                Column(
                    Modifier.weight(1f).springy(source, 0.9f).clip(RoundedCornerShape(28.dp)).selectable(on, source, null, role = Role.Tab) { onSelect(t) }.padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, null, tint = ink)
                    Text(stringResource(t.label), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
                }
            }
        }
    }
}
