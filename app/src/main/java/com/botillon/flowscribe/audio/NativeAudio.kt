package com.botillon.flowscribe.audio

/** Noyau Rust partagé avec les versions ordinateur (dossier core/). Kotlin prend le relais s'il manque. */
object NativeAudio {
    private val loaded = runCatching { System.loadLibrary("openflow_core") }.isSuccess

    @JvmStatic private external fun prepare(pcm: ByteArray, rate: Int): ByteArray?

    /** Silence coupé, volume égalisé, en-tête WAV. */
    fun wav(pcm: ByteArray): ByteArray =
        (if (loaded) runCatching { prepare(pcm, WavEncoder.SAMPLE_RATE) }.getOrNull() else null)
            ?: WavEncoder.encode(WavEncoder.trimSilence(pcm))
}
