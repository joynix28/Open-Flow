package com.botillon.flowscribe.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder

/** Un message vocal ou une vidéo d'une autre application, rendu au format que les moteurs attendent. */
object SoundFile {
    private const val RATE = WavEncoder.SAMPLE_RATE
    /** Une minute à la fois : tous les moteurs l'acceptent. */
    private const val PIECE = RATE * 2 * 55
    private const val MOST = RATE * 2 * 60 * 30

    fun pieces(ctx: Context, uri: Uri): List<ByteArray> {
        val pcm = runCatching { decode(ctx, uri) }.getOrNull() ?: return emptyList()
        return pcm.indices.step(PIECE).map { NativeAudio.wav(pcm.copyOfRange(it, minOf(it + PIECE, pcm.size))) }.filter { it.size > 44 + RATE / 2 }
    }

    private fun decode(ctx: Context, uri: Uri): ByteArray {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(ctx, uri, null)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                return pump(extractor, codec, format)
            } finally { runCatching { codec.stop() }; codec.release() }
        } finally { extractor.release() }
    }

    private fun pump(extractor: MediaExtractor, codec: MediaCodec, first: MediaFormat): ByteArray {
        val out = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var rate = first.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = first.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var float = false
        var fed = false
        // Rééchantillonnage : moyenne des échantillons d'entrée qui tombent dans chaque échantillon de sortie.
        var clock = 0.0; var sum = 0.0; var n = 0; var last = 0
        fun push(v: Int) {
            sum += v; n++; clock += RATE.toDouble() / rate
            while (clock >= 1) { val s = if (n > 0) (sum / n).toInt() else last; last = s; out.write(s and 0xFF); out.write(s shr 8 and 0xFF); sum = 0.0; n = 0; clock -= 1 }
        }
        while (out.size() < MOST) {
            if (!fed) codec.dequeueInputBuffer(10_000).takeIf { it >= 0 }?.let { i ->
                val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                if (size < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                else { codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0); extractor.advance() }
            }
            val o = codec.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = codec.outputFormat
                rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE); channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (o >= 0) {
                val b = codec.getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size); }.slice().order(ByteOrder.nativeOrder())
                val each = if (float) 4 else 2
                while (b.remaining() >= each * channels) {
                    var v = 0.0
                    repeat(channels) { v += if (float) b.getFloat() * 32767.0 else b.getShort().toDouble() }
                    push((v / channels).toInt().coerceIn(-32768, 32767))
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        return out.toByteArray()
    }
}
