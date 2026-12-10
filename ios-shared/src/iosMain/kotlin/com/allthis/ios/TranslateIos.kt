package com.allthis.ios.data

import platform.NaturalLanguage.NLLanguageRecognizer
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * La traducción de Apple (framework Translation) solo existe en Swift, así que la hace `AppleTranslator.swift` (en `iosApp/`),
 * que se registra aquí al arrancar la app. La detección del idioma sí se hace desde Kotlin (NaturalLanguage).
 */
interface NativeTranslator {
    fun translateNative(text: String, from: String?, to: String, done: (String?, String?) -> Unit)
}

object TranslatorBridge {
    var impl: NativeTranslator? = null
}

actual object Translator {
    actual fun translate(text: String, from: String?, to: String, onResult: (String?, String?) -> Unit) {
        val t = TranslatorBridge.impl ?: return onResult(null, "La traducción de Apple no está disponible en este iPhone (necesita iOS 18 o posterior).")
        t.translateNative(text, from, to) { r, err -> dispatch_async(dispatch_get_main_queue()) { onResult(r, err) } }
    }

    actual fun detect(text: String): String? = Languages.normalize(NLLanguageRecognizer.dominantLanguageForString(text))
}
