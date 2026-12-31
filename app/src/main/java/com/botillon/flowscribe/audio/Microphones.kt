package com.botillon.flowscribe.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import com.botillon.flowscribe.R
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Toutes les entrées audio du téléphone : internes, casque, USB, Bluetooth, station d'accueil. */
data class Microphone(val key: String, val name: String, @StringRes val kind: Int)

object Microphones {
    private val KINDS = mapOf(
        AudioDeviceInfo.TYPE_BUILTIN_MIC to R.string.input_builtin,
        AudioDeviceInfo.TYPE_WIRED_HEADSET to R.string.input_wired,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO to R.string.input_bluetooth,
        AudioDeviceInfo.TYPE_BLE_HEADSET to R.string.input_bluetooth,
        AudioDeviceInfo.TYPE_USB_DEVICE to R.string.input_usb,
        AudioDeviceInfo.TYPE_USB_HEADSET to R.string.input_usb,
        AudioDeviceInfo.TYPE_USB_ACCESSORY to R.string.input_usb,
        AudioDeviceInfo.TYPE_LINE_ANALOG to R.string.input_line,
        AudioDeviceInfo.TYPE_DOCK to R.string.input_line,
    )
    private val BLUETOOTH = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET)

    private fun manager(ctx: Context) = ctx.getSystemService(AudioManager::class.java)
    /** L'identifiant Android change à chaque branchement : on retient le type, le nom et la place. */
    private fun key(d: AudioDeviceInfo) = "${d.type}|${d.productName}|${d.address}"
    private fun inputs(ctx: Context) = manager(ctx).getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type in KINDS }

    fun list(ctx: Context): List<Microphone> = inputs(ctx).map { d ->
        val place = d.address.takeIf { d.type == AudioDeviceInfo.TYPE_BUILTIN_MIC && it.isNotBlank() }
        Microphone(key(d), listOfNotNull(d.productName.toString(), place).joinToString(" · "), KINDS.getValue(d.type))
    }.distinctBy { it.key }

    fun find(ctx: Context, key: String): AudioDeviceInfo? = if (key.isBlank()) null else inputs(ctx).firstOrNull { key(it) == key }

    /** Se met à jour quand on branche ou débranche un micro. */
    fun watch(ctx: Context): Flow<List<Microphone>> = callbackFlow {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { trySend(list(ctx)) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { trySend(list(ctx)) }
        }
        manager(ctx).registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        trySend(list(ctx))
        awaitClose { manager(ctx).unregisterAudioDeviceCallback(callback) }
    }

    /** Le micro d'une oreillette n'existe qu'une fois sa liaison d'appel ouverte. */
    fun openBluetooth(ctx: Context, mic: AudioDeviceInfo) {
        if (mic.type !in BLUETOOTH) return
        val m = manager(ctx)
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) m.availableCommunicationDevices.firstOrNull { it.type == mic.type }?.let(m::setCommunicationDevice)
            else @Suppress("DEPRECATION") { m.startBluetoothSco(); m.isBluetoothScoOn = true }
            opened = true
        }
    }

    fun closeBluetooth(ctx: Context) {
        if (!opened) return
        opened = false
        val m = manager(ctx)
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) m.clearCommunicationDevice()
            else @Suppress("DEPRECATION") { m.isBluetoothScoOn = false; m.stopBluetoothSco() }
        }
    }

    @Volatile private var opened = false
}
