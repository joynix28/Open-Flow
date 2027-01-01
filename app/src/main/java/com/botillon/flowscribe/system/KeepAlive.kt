package com.botillon.flowscribe.system

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.botillon.flowscribe.OpenFlowApp
import com.botillon.flowscribe.R
import com.botillon.flowscribe.link.SystemLink
import com.botillon.flowscribe.service.FloatingBubbleService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Relance la pastille après un redémarrage ou une mise à jour, si l'utilisateur l'a demandé. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val pending = goAsync()
        OpenFlowApp.instance.appScope.launch {
            try {
                val memory = ctx.getSharedPreferences("openflow_link", Context.MODE_PRIVATE)
                // Certains systèmes coupent l'accessibilité au redémarrage : on remet seulement ce qui était actif.
                if (memory.getBoolean("accessibility", false)) SystemLink.enableAccessibility(ctx)
                SystemLink.auto(ctx)
                val s = OpenFlowApp.instance.settingsStore.settings.first()
                val updated = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED && memory.getBoolean("running", false)
                if (s.startOnBoot || updated) FloatingBubbleService.start(ctx)
            } finally { pending.finish() }
        }
    }
}

/** N'impose aucune règle au téléphone : être administrateur évite seulement que le système ferme l'application. */
class AdminReceiver : DeviceAdminReceiver()

object KeepAlive {
    private fun admin(ctx: Context) = ComponentName(ctx, AdminReceiver::class.java)
    fun isAdmin(ctx: Context) = ctx.getSystemService(DevicePolicyManager::class.java)?.isAdminActive(admin(ctx)) == true
    fun leaveAdmin(ctx: Context) { ctx.getSystemService(DevicePolicyManager::class.java)?.removeActiveAdmin(admin(ctx)) }
    fun adminIntent(ctx: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(ctx)).putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, ctx.getString(R.string.admin_why))

    /** Écran « démarrage automatique » de chaque marque : aucun n'a d'intention officielle. */
    private val AUTOSTART = listOf(
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
        "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
        "com.meizu.safe" to "com.meizu.safe.security.AutoStartActivity",
    )

    fun hasAutostart(ctx: Context) = AUTOSTART.any { (p, c) -> Intent().setClassName(p, c).resolveActivity(ctx.packageManager) != null }

    fun openAutostart(ctx: Context) {
        for ((p, c) in AUTOSTART) if (runCatching { ctx.startActivity(Intent().setClassName(p, c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openLanguage(ctx: Context) {
        val i = if (Build.VERSION.SDK_INT >= 33) Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${ctx.packageName}")) else Intent(Settings.ACTION_LOCALE_SETTINGS)
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
