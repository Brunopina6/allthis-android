package com.allthis.ios.data

/** Tipos de vibración ligera (en el iPhone, `UIImpactFeedbackGenerator` y `UINotificationFeedbackGenerator`). */
enum class HapticKind { LIGHT, SUCCESS, WARNING }

/** Respuesta háptica del iPhone. En el ordenador se apunta lo que vibraría (para las pruebas). */
expect object Haptics {
    fun play(kind: HapticKind)
}

/** Vibra solo si la persona tiene encendida «Respuesta háptica» (Ajustes › Apariencia y movimiento). */
internal object Feedback {
    fun play(d: AppData, kind: HapticKind) {
        if (!d.hapticsOn) return
        runCatching { Haptics.play(kind) }
    }
}
