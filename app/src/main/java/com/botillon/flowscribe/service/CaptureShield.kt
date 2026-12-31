package com.botillon.flowscribe.service

import android.annotation.SuppressLint
import android.os.Build
import android.util.Log
import android.view.SurfaceControl
import android.view.View
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Demande à Android de laisser la pastille hors des images : captures et enregistrements d'écran montrent ce qu'il y a
 * dessous. La fenêtre reste visible pour l'utilisateur, rien ne clignote. Android 12 et plus récent.
 */
@SuppressLint("NewApi", "PrivateApi", "BlockedPrivateApi")
object CaptureShield {
    val possible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    private var known: Pair<Any, Boolean>? = null
    private val opened by lazy { runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/view/") }.getOrDefault(false) }

    fun apply(view: View, hidden: Boolean) {
        if (!possible || !opened) return
        runCatching {
            val root = View::class.java.getMethod("getViewRootImpl").invoke(view) ?: return
            val surface = root.javaClass.getMethod("getSurfaceControl").invoke(root) as? SurfaceControl ?: return
            if (!surface.isValid) return
            // La même surface change d'identité quand Android la recrée.
            val id: Any = surface.toString() + System.identityHashCode(root)
            if (known == id to hidden) return
            SurfaceControl.Transaction().use { t ->
                SurfaceControl.Transaction::class.java.getMethod("setSkipScreenshot", SurfaceControl::class.java, Boolean::class.javaPrimitiveType).invoke(t, surface, hidden)
                t.apply()
            }
            known = id to hidden
        }.onFailure { Log.w("OpenFlow", "capture : ${it.cause ?: it}") }
    }
}
