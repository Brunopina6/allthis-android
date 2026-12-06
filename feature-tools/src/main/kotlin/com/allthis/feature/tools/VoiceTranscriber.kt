package com.allthis.feature.tools

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Error de transcripción con un mensaje para el usuario. */
class TranscribeError(message: String) : Exception(message)

/**
 * Transcripción de notas de voz en el propio móvil (A2 · «Transcripción local»).
 *
 * Usa el reconocedor de voz del sistema en modo «solo en el dispositivo» (Android 13+), al que se le pasa el audio
 * del archivo ya grabado. El audio nunca sale del móvil: si el sistema no tiene reconocimiento local, no se
 * transcribe (no se recurre a un servicio en línea).
 */
object VoiceTranscriber {
    private const val RATE = 16_000

    fun supported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)

    /** Texto guardado junto a la nota (mismo nombre, extensión .txt). */
    fun transcriptFile(audio: File) = File(audio.parentFile, audio.nameWithoutExtension + ".txt")

    fun read(audio: File): String? = transcriptFile(audio).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

    suspend fun transcribe(context: Context, audio: File, language: String = "es-ES"): String {
        if (Build.VERSION.SDK_INT < 33 || !supported(context)) {
            throw TranscribeError("Este móvil no tiene reconocimiento de voz sin conexión")
        }
        val pcm = withContext(Dispatchers.IO) { decodeMono16k(audio) }
        if (pcm.isEmpty()) throw TranscribeError("La grabación está vacía")
        val text = withContext(Dispatchers.Main) { recognize(context, pcm, language) }.trim()
        if (text.isBlank()) throw TranscribeError("No se ha entendido ninguna palabra")
        withContext(Dispatchers.IO) { transcriptFile(audio).writeText(text) }
        return text
    }

    @RequiresApi(33)
    private suspend fun recognize(context: Context, pcm: ShortArray, language: String): String {
        val pipe = ParcelFileDescriptor.createPipe()
        val sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        try {
            return suspendCancellableCoroutine { cont ->
                val parts = mutableListOf<String>()
                fun finish() { if (cont.isActive) cont.resume(parts.joinToString(" ")) }
                fun fail(code: Int) {
                    if (!cont.isActive) return
                    if (parts.isNotEmpty()) { cont.resume(parts.joinToString(" ")); return }
                    if (code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE || code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED) {
                        runCatching { sr.triggerModelDownload(intent) }
                        cont.resumeWithException(TranscribeError("Falta el idioma español sin conexión: Android lo está descargando; vuelve a intentarlo en unos minutos"))
                    } else cont.resumeWithException(TranscribeError(errorText(code)))
                }
                fun add(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { parts += it } }
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                    override fun onSegmentResults(segmentResults: Bundle) { add(segmentResults) }
                    override fun onEndOfSegmentedSession() { finish() }
                    override fun onResults(results: Bundle?) { add(results); finish() }
                    override fun onError(error: Int) { fail(error) }
                })
                sr.startListening(intent)
                // El audio se escribe en la tubería desde otro hilo; al cerrarla, el reconocedor termina la sesión.
                Thread {
                    runCatching {
                        ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { out ->
                            val buf = ByteBuffer.allocate(4096 * 2).order(ByteOrder.LITTLE_ENDIAN)
                            var i = 0
                            while (i < pcm.size) {
                                buf.clear()
                                val n = minOf(4096, pcm.size - i)
                                for (k in 0 until n) buf.putShort(pcm[i + k])
                                out.write(buf.array(), 0, n * 2)
                                i += n
                            }
                        }
                    }
                }.apply { name = "allthis-transcribe"; isDaemon = true }.start()
                cont.invokeOnCancellation { runCatching { sr.cancel() } }
            }
        } finally {
            runCatching { sr.destroy() }
            runCatching { pipe[0].close() }
        }
    }

    private fun errorText(code: Int) = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No se ha entendido ninguna palabra"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta el permiso de micrófono"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "El reconocedor de voz está ocupado; inténtalo de nuevo"
        else -> "No se pudo transcribir (código $code)"
    }

    /** Decodifica el audio a PCM de 16 bits, mono y 16 kHz (lo que espera el reconocedor). */
    fun decodeMono16k(file: File): ShortArray {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return ShortArray(0)
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val raw = ShortArrayBuilder()
            try {
                codec.configure(fmt, null, null, 0); codec.start()
                val info = MediaCodec.BufferInfo()
                var inDone = false; var outDone = false
                while (!outDone) {
                    if (!inDone) {
                        val ii = codec.dequeueInputBuffer(10_000)
                        if (ii >= 0) {
                            val n = ex.readSampleData(codec.getInputBuffer(ii)!!, 0)
                            if (n < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                            else { codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0); ex.advance() }
                        }
                    }
                    val oi = codec.dequeueOutputBuffer(info, 10_000)
                    when {
                        oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        oi >= 0 -> {
                            val b = codec.getOutputBuffer(oi)!!.order(ByteOrder.LITTLE_ENDIAN)
                            b.position(info.offset); b.limit(info.offset + info.size)
                            val s = b.asShortBuffer()
                            while (s.hasRemaining()) raw.add(s.get())
                            codec.releaseOutputBuffer(oi, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                        }
                    }
                }
            } finally { runCatching { codec.stop() }; codec.release() }
            return toMono16k(raw.toArray(), rate, channels)
        } finally { ex.release() }
    }

    /** Mezcla a mono y remuestrea (interpolación lineal) a 16 kHz. */
    fun toMono16k(samples: ShortArray, rate: Int, channels: Int): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val frames = samples.size / ch
        val mono = FloatArray(frames) { f -> var sum = 0f; for (c in 0 until ch) sum += samples[f * ch + c]; sum / ch }
        if (rate == RATE || frames == 0) return ShortArray(frames) { mono[it].toInt().toShort() }
        val outLen = (frames.toLong() * RATE / rate).toInt()
        return ShortArray(outLen) { i ->
            val pos = i.toDouble() * rate / RATE
            val a = pos.toInt().coerceAtMost(frames - 1); val b = (a + 1).coerceAtMost(frames - 1)
            val t = (pos - a).toFloat()
            (mono[a] * (1 - t) + mono[b] * t).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private class ShortArrayBuilder {
        private var a = ShortArray(1 shl 16); private var n = 0
        fun add(v: Short) { if (n == a.size) a = a.copyOf(a.size * 2); a[n++] = v }
        fun toArray() = a.copyOf(n)
    }
}
