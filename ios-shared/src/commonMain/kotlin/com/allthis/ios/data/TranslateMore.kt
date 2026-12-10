package com.allthis.ios.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Catalán y gallego en el traductor (plan 3.7, hueco 20; 10-dic). La traducción de Apple no los tiene en iOS 27
// (https://9to5mac.com/2026/07/08/ios-27-adds-nine-new-languages-and-accents-to-apple-translate/). El plan proponía ML Kit por
// SwiftPM (google-mlkit-swiftpm 9.0.4, https://github.com/d-date/google-mlkit-swiftpm), pero pide `-ObjC` y `-all_load` en toda la
// app (que también enlaza el framework estático de Kotlin y los paquetes de MLX), copiar a mano su bundle de recursos y no se puede
// compilar aquí: en esta ronda NO se añade, para no romper la CI. Queda la puerta abierta: [ExtraTranslatorBridge] es el registro
// para un traductor sin conexión que Swift pueda poner más adelante (ML Kit), y mientras tanto, si la persona lo activa, catalán y
// gallego van por Apertium (apertium.org, software libre, gratuito y sin clave): se envía SOLO el texto a traducir, por HTTPS y por
// POST (no en la dirección), y la pantalla lo dice antes de activarlo.

/** Traductor extra sin conexión que puede registrar Swift (p. ej. ML Kit). Hoy no hay ninguno registrado. */
interface ExtraTranslator {
    /** Códigos de [Languages] que sabe traducir. */
    fun languages(): List<String>
    fun translate(text: String, from: String, to: String, done: (String?, String?) -> Unit)
}

object ExtraTranslatorBridge {
    var impl: ExtraTranslator? = null
}

/** Con qué se traduce un par de idiomas. */
enum class TranslateEngine { APPLE, EXTRA, ONLINE, NONE }

object TranslateRoute {
    /** Idiomas que Apple no traduce en iOS 27. */
    val notApple = setOf("ca", "gl")

    /**
     * Motor para traducir de [from] (null = detectar) a [to]: Apple si los dos son suyos; si no, el traductor extra si lo hay; si no,
     * Apertium si la persona lo ha activado ([online]) y tiene ese par; si no, ninguno.
     */
    fun engineFor(from: String?, to: String, online: Boolean, extra: List<String> = ExtraTranslatorBridge.impl?.languages().orEmpty()): TranslateEngine {
        val needsOther = to in notApple || from in notApple
        if (!needsOther) return TranslateEngine.APPLE
        if (from != null && from in extra && to in extra) return TranslateEngine.EXTRA
        if (from == null) return TranslateEngine.NONE
        return if (online && Apertium.route(from, to) != null) TranslateEngine.ONLINE else TranslateEngine.NONE
    }

    /** Por qué no se puede traducir ese par (para la pantalla), o null si se puede. */
    fun why(from: String?, to: String, online: Boolean): String? = when (engineFor(from, to, online)) {
        TranslateEngine.APPLE, TranslateEngine.EXTRA, TranslateEngine.ONLINE -> null
        TranslateEngine.NONE -> when {
            from == null -> "Con catalán o gallego elige el idioma de origen (no se detecta solo)."
            Apertium.route(from, to) == null -> "${Languages.name(from)} → ${Languages.name(to)} no está disponible. Con catalán y gallego: español, inglés, francés, italiano y portugués."
            else -> "La traducción de Apple no tiene catalán ni gallego. Activa «Catalán y gallego en línea» para traducirlos con Apertium."
        }
    }
}

/** Apertium (https://apertium.org, APy): pares que tiene, ruta (directa o pasando por el español) y lectura de la respuesta. */
object Apertium {
    const val URL = "https://apertium.org/apy/translate"
    const val MAX_CHARS = 2_000
    private val codes = mapOf("es" to "spa", "ca" to "cat", "gl" to "glg", "en" to "eng", "fr" to "fra", "it" to "ita", "pt" to "por")

    /** Pares directos publicados por apertium.org (consultados en /apy/listPairs el 10-dic-2026). */
    val pairs: Set<Pair<String, String>> = setOf(
        "spa" to "cat", "cat" to "spa", "eng" to "cat", "cat" to "eng", "fra" to "cat", "cat" to "fra", "ita" to "cat", "cat" to "ita",
        "por" to "cat", "cat" to "por", "spa" to "glg", "glg" to "spa", "eng" to "glg", "glg" to "eng", "por" to "glg", "glg" to "por",
    )

    fun code(lang: String): String? = codes[lang]

    /** Pasos para ir de [from] a [to]: uno si hay par directo; dos pasando por el español; null si no se puede. */
    fun route(from: String, to: String): List<Pair<String, String>>? {
        val a = code(from) ?: return null
        val b = code(to) ?: return null
        if (a == b) return null
        if ((a to b) in pairs) return listOf(a to b)
        if ((a to "spa") in pairs && ("spa" to b) in pairs) return listOf(a to "spa", "spa" to b)
        return null
    }

    /** Cuerpo del POST (application/x-www-form-urlencoded). */
    fun body(text: String, pair: Pair<String, String>): String =
        "langpair=" + IncomingLinks.encodeValue("${pair.first}|${pair.second}") + "&markUnknown=no&q=" + IncomingLinks.encodeValue(text)

    private val json = Json { ignoreUnknownKeys = true }

    /** Lee `{"responseData":{"translatedText":…},"responseStatus":200}`; (traducción, null) o (null, motivo). */
    fun parse(status: Int, body: String?): Pair<String?, String?> {
        if (status == 0) return null to "Sin conexión: la traducción en línea necesita Internet."
        val obj = runCatching { json.parseToJsonElement(body.orEmpty()).jsonObject }.getOrNull()
        if (status !in 200..299 || obj == null) {
            val why = obj?.get("explanation")?.jsonPrimitive?.contentOrNull
            return null to "Apertium no ha podido traducirlo (código $status${why?.let { ": $it" } ?: ""})."
        }
        val t = runCatching { obj["responseData"]!!.jsonObject["translatedText"]!!.jsonPrimitive.contentOrNull }.getOrNull()
        return if (t.isNullOrBlank()) null to "Apertium no ha devuelto ninguna traducción." else t to null
    }

    /** Traduce [text] (paso a paso si hace falta). [onResult] en el hilo principal. No guarda nada. */
    fun translate(text: String, from: String, to: String, onResult: (String?, String?) -> Unit) {
        val steps = route(from, to) ?: return onResult(null, "Ese par de idiomas no está disponible en Apertium.")
        val t = text.trim()
        if (t.length > MAX_CHARS) return onResult(null, "Demasiado texto para traducir en línea (como mucho $MAX_CHARS caracteres).")
        TechLog.event("traductor", "en-linea", "${from}-${to}")
        fun step(i: Int, current: String) {
            if (i == steps.size) return onResult(current, null)
            Http.request("POST", URL, mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=utf-8", "Accept" to "application/json"),
                body(current, steps[i]).encodeToByteArray()) { status, bytes ->
                val (r, err) = parse(status, bytes?.decodeToString())
                if (r == null) onResult(null, err) else step(i + 1, r)
            }
        }
        step(0, t)
    }
}
