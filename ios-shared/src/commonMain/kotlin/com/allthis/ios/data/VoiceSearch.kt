package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Buscar por voz (plan 3.7, hueco 25; 10-dic). Botón de micrófono en el buscador: se escucha con el reconocimiento de voz de Apple
// (`SFSpeechAudioBufferRecognitionRequest` con `AVAudioEngine`) y el texto aparece en directo en el campo. Si el iPhone puede, se
// reconoce en el propio iPhone (`requiresOnDeviceRecognition`); si no, iOS lo envía a Apple y la pantalla lo dice. Dentro del modo
// multitarea de LiveContainer el micrófono no graba (LiveContainer #1441): hay que abrir AllThis en el modo normal.

/** Escucha con el micrófono (iPhone: Speech + AVAudioEngine; ordenador: doble). Los callbacks llegan en el hilo principal. */
expect object SpeechInput {
    /** Null si se puede usar; si no, por qué (la app que aloja a AllThis no declara micrófono o voz, o no hay reconocimiento). */
    fun blocked(): String?
    /** ¿Reconoce sin enviar el audio fuera del iPhone? */
    fun onDevice(): Boolean
    /**
     * Pide los permisos (micrófono y voz) si hace falta y empieza a escuchar en español. [onText] recibe el texto acumulado y si es
     * el final; [onEnd] null al terminar bien o el motivo. [hints]: palabras que ayudan a reconocer (solo se usan en el iPhone).
     */
    fun start(hints: List<String>, onText: (String, Boolean) -> Unit, onEnd: (String?) -> Unit)
    /** Deja de escuchar (lo reconocido hasta ahora se entrega como final). */
    fun stop()
}

enum class VoicePhase { IDLE, LISTENING }

/** Estado observable del dictado del buscador (la pantalla lo recoge con collectAsState). */
data class VoiceState(val phase: VoicePhase = VoicePhase.IDLE, val text: String = "", val message: String? = null)

object VoiceSearch {
    /** Se para sola si no termina: 30 s como mucho (iOS corta el reconocimiento por servidor a 1 minuto). */
    const val MAX_SECONDS = 30
    private val lead = Regex("^(buscar|busca|búscame|buscame|encuentra|encuéntrame)\\s+", RegexOption.IGNORE_CASE)

    private val flow = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = flow.asStateFlow()

    /** Lo dictado, listo para buscar: sin «busca…» delante ni el punto final que pone el dictado. */
    fun clean(text: String): String = text.trim().replace(lead, "").trimEnd('.', '!', '?', '¿', '¡', ' ').replace(Regex("\\s+"), " ")

    /** Empieza a escuchar. [onQuery] recibe la consulta limpia (en directo y al final). Devuelve el motivo si no se puede. */
    fun start(hints: List<String>, onQuery: (String) -> Unit): String? {
        if (flow.value.phase == VoicePhase.LISTENING) return null
        runCatching { SpeechInput.blocked() }.getOrElse { "El reconocimiento de voz no está disponible." }?.let { flow.value = VoiceState(message = it); return it }
        flow.value = VoiceState(VoicePhase.LISTENING, message = if (runCatching { SpeechInput.onDevice() }.getOrDefault(false)) "Escuchando… (en el iPhone)"
            else "Escuchando… Este iPhone no reconoce sin conexión: el audio va a Apple para reconocerlo.")
        TechLog.event("voz", "escuchar")
        SpeechInput.start(hints, { t, final ->
            val q = clean(t)
            flow.value = flow.value.copy(text = q, phase = if (final) VoicePhase.IDLE else VoicePhase.LISTENING, message = if (final) null else flow.value.message)
            if (q.isNotEmpty()) onQuery(q)
        }) { err ->
            flow.value = flow.value.copy(phase = VoicePhase.IDLE, message = err)
            if (err != null) TechLog.event("voz", "fallo")
        }
        return null
    }

    fun stop() {
        if (flow.value.phase != VoicePhase.LISTENING) return
        SpeechInput.stop()
        flow.value = flow.value.copy(phase = VoicePhase.IDLE, message = null)
    }

    /** Solo para las pruebas. */
    internal fun reset() { flow.value = VoiceState() }
}
