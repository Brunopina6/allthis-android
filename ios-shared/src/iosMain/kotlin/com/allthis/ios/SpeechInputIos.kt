package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionDuckOthers
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSLocale
import platform.Speech.SFSpeechAudioBufferRecognitionRequest
import platform.Speech.SFSpeechRecognitionTask
import platform.Speech.SFSpeechRecognizer
import platform.Speech.SFSpeechRecognizerAuthorizationStatus
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

/**
 * Dictado del buscador (plan 3.7): micrófono (AVAudioEngine) + reconocimiento en directo (SFSpeechAudioBufferRecognitionRequest)
 * en español de España. Si el iPhone puede, sin enviar el audio fuera; las palabras de los títulos del usuario (`contextualStrings`)
 * solo se pasan en ese caso. Antes de pedir nada se comprueba que la app anfitriona declara micrófono y voz (si no, iOS la cerraría).
 *
 * Fuentes: https://developer.apple.com/documentation/speech/recognizing-speech-in-live-audio y
 * https://developer.apple.com/documentation/speech/sfspeechrecognitionrequest/contextualstrings
 */
@OptIn(ExperimentalForeignApi::class)
actual object SpeechInput {
    private var engine: AVAudioEngine? = null
    private var request: SFSpeechAudioBufferRecognitionRequest? = null
    private var task: SFSpeechRecognitionTask? = null
    private var session = 0
    private var lastText = ""
    private var onTextCb: ((String, Boolean) -> Unit)? = null
    private var onEndCb: ((String?) -> Unit)? = null

    private fun recognizer(): SFSpeechRecognizer? = SFSpeechRecognizer(locale = NSLocale(localeIdentifier = "es-ES"))
    private fun main(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)

    actual fun blocked(): String? =
        HostApp.missing(listOf("NSMicrophoneUsageDescription"), "micrófono")
            ?: HostApp.missing(listOf("NSSpeechRecognitionUsageDescription"), "reconocimiento de voz")
            ?: if (recognizer() == null) "Este iPhone no reconoce voz en español." else null

    actual fun onDevice(): Boolean = recognizer()?.supportsOnDeviceRecognition == true

    actual fun start(hints: List<String>, onText: (String, Boolean) -> Unit, onEnd: (String?) -> Unit) {
        blocked()?.let { return onEnd(it) }
        SFSpeechRecognizer.requestAuthorization { status ->
            main {
                if (status != SFSpeechRecognizerAuthorizationStatus.SFSpeechRecognizerAuthorizationStatusAuthorized) {
                    return@main onEnd("Sin permiso de reconocimiento de voz. Actívalo en Ajustes del iPhone.")
                }
                AVAudioSession.sharedInstance().requestRecordPermission { ok ->
                    main { if (!ok) onEnd("Sin permiso de micrófono. Actívalo en Ajustes del iPhone.") else begin(hints, onText, onEnd) }
                }
            }
        }
    }

    private fun begin(hints: List<String>, onText: (String, Boolean) -> Unit, onEnd: (String?) -> Unit) {
        val rec = recognizer() ?: return onEnd("Este iPhone no reconoce voz en español.")
        if (!rec.isAvailable()) return onEnd("El reconocimiento de voz no está disponible ahora (¿sin conexión?).")
        stopNow(null)
        // Lo que se esté reproduciendo en AllThis se para (no puede grabar y reproducir a la vez en el modo «grabar»).
        runCatching { Device.stopPlaying() }
        val audio = AVAudioSession.sharedInstance()
        audio.setCategory(AVAudioSessionCategoryRecord, withOptions = AVAudioSessionCategoryOptionDuckOthers, error = null)
        if (!audio.setActive(true, error = null)) return onEnd("No se puede usar el micrófono ahora (¿lo está usando otra app o AllThis va dentro de otra app en multitarea?).")
        val req = SFSpeechAudioBufferRecognitionRequest()
        req.shouldReportPartialResults = true
        if (rec.supportsOnDeviceRecognition) {
            req.requiresOnDeviceRecognition = true
            req.contextualStrings = hints.take(100)
        }
        val eng = AVAudioEngine()
        val input = eng.inputNode
        val format = input.outputFormatForBus(0uL)
        input.installTapOnBus(0uL, bufferSize = 1024u, format = format) { buffer, _ -> buffer?.let { req.appendAudioPCMBuffer(it) } }
        eng.prepare()
        if (!eng.startAndReturnError(null)) {
            input.removeTapOnBus(0uL)
            audio.setActive(false, withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, error = null)
            return onEnd("No se pudo abrir el micrófono.")
        }
        val my = ++session
        engine = eng; request = req; lastText = ""; onTextCb = onText; onEndCb = onEnd
        task = rec.recognitionTaskWithRequest(req) { result, error ->
            val text = result?.bestTranscription?.formattedString
            val final = result?.isFinal() == true
            main {
                if (my != session) return@main
                if (text != null) { lastText = text; onText(text, final) }
                if (final) stopNow(null)
                else if (error != null) stopNow(if (lastText.isBlank()) "No se ha entendido nada. Prueba otra vez." else null)
            }
        }
        // Tope de 30 s (VoiceSearch.MAX_SECONDS): se entrega lo reconocido.
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (VoiceSearch.MAX_SECONDS.toLong() * NSEC_PER_SEC.toLong())), dispatch_get_main_queue()) {
            if (my == session && engine != null) stop()
        }
    }

    actual fun stop() {
        if (engine == null) return
        val t = lastText
        val cb = onTextCb
        stopNow(null)
        if (t.isNotBlank()) cb?.invoke(t, true)
    }

    /** Para el micrófono, termina el reconocimiento y devuelve la sesión de audio a las demás apps. */
    private fun stopNow(error: String?) {
        val eng = engine ?: return
        session++
        eng.stop()
        eng.inputNode.removeTapOnBus(0uL)
        request?.endAudio()
        task?.cancel()
        engine = null; request = null; task = null
        AVAudioSession.sharedInstance().setActive(false, withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation, error = null)
        val end = onEndCb
        onTextCb = null; onEndCb = null
        end?.invoke(error)
    }
}
