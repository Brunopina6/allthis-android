package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

// Registro técnico (10-dic, plan 3.0 B5 y hueco 24): para ver qué falla dentro de LiveContainer sin Xcode. Solo códigos: nunca
// importes, comercios, títulos, notas, nombres ni textos de la persona. Se guarda 14 días en este iPhone y no sale de él salvo que
// la persona lo copie o lo comparta desde Diagnóstico.

/**
 * Archivo del registro (iOS: `Documents/registro-tecnico.txt` y `Documents/ultimo-cierre.txt`, con protección «hasta el primer
 * desbloqueo»; escritorio: en memoria). Las escrituras van bajo un único cerrojo: se puede llamar desde cualquier hilo.
 */
expect object TechLogDisk {
    fun append(line: String)
    fun read(): String
    /** Reescribe el registro entero con lo que devuelva [change] (bajo el mismo cerrojo que [append]). */
    fun rewrite(change: (String) -> String)
    fun readCrash(): String?
    fun writeCrash(text: String)
    fun clearCrash()
}

object TechLog {
    internal const val MAX_LINE = 300
    internal const val KEEP_DAYS = 14
    internal const val MAX_LINES = 2_000
    /** Cada cuántas líneas nuevas se vuelve a recortar dentro de la misma sesión (además de al cambiar de día). */
    internal const val PRUNE_EVERY = 200
    private val codeShape = Regex("^[a-z0-9._-]{1,40}$")

    private val _version = MutableStateFlow(0)
    /** Cambia con cada línea nueva (la tarjeta de Diagnóstico lo escucha con collectAsState). */
    val version: StateFlow<Int> = _version
    /** Día del último recorte (null = aún no en esta sesión) y líneas escritas desde entonces. */
    private var prunedDay: LocalDate? = null
    private var sincePrune = 0

    /** «2026-12-10 10:31:22». */
    private fun stamp(ms: Long): String {
        val t = Time.local(ms)
        fun two(n: Int) = n.toString().padStart(2, '0')
        return "${t.date} ${two(t.hour)}:${two(t.minute)}:${two(t.second)}"
    }

    /**
     * Quita lo que podría ser personal aunque alguien lo pase por error: la consulta de los enlaces (lo de después de «?»), correos,
     * importes y números largos (teléfonos, tarjetas, IMEI). Deja letras, números cortos y unos pocos signos.
     */
    fun scrub(s: String): String =
        s.split(' ').joinToString(" ") { if (versionToken.matches(it)) it else scrubPart(it) }.replace(Regex(" {2,}"), " ").trim()

    /**
     * Versiones que el propio AllThis escribe («lc=3.8.0», «ios=27.0», «app=0.9.22»): se dejan, porque sin ellas no se sabe con
     * qué versión pasó algo. Solo con esas claves y cifras cortas (1–2 y 1–3 por grupo): un importe o un teléfono no cabe.
     */
    private val versionToken = Regex("^(lc|ios|app)=\\d{1,2}(\\.\\d{1,3}){1,3}$")

    private fun scrubPart(s: String): String {
        var t = s.replace(Regex("([A-Za-z][A-Za-z0-9+.-]*:(//)?[^\\s?#]*)[?#]\\S*"), "$1?…")
        t = t.replace(Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+"), "‹correo›")
        t = t.replace(Regex("[-+−]?\\d+([.,']\\d+)+"), "#")
        t = t.replace(Regex("\\d{4,}"), "#")
        t = t.replace("€", "").replace("$", "")
        t = t.filter { it.isLetterOrDigit() || it in " _.:=/-·#?…|!‹›()" }
        return t.replace(Regex(" {2,}"), " ").trim()
    }

    /** Línea lista para el archivo: «fecha · área · código · detalle», como mucho [MAX_LINE] caracteres. */
    internal fun line(ms: Long, area: String, code: String, detail: String): String {
        val a = area.lowercase().takeIf { codeShape.matches(it) } ?: "otro"
        val c = code.lowercase().takeIf { codeShape.matches(it) } ?: "otro"
        val d = scrub(detail).take(160)
        return listOf(stamp(ms), a, c, d).filter { it.isNotEmpty() }.joinToString(" · ").take(MAX_LINE)
    }

    /** Apunta un suceso. [area] y [code] son códigos (`[a-z0-9._-]`); [detail], códigos cortos (se limpia igual con [scrub]). */
    fun event(area: String, code: String, detail: String = "") {
        runCatching {
            val now = Store.now()
            pruneIfDue(now)
            TechLogDisk.append(line(now, area, code, detail))
            _version.value = _version.value + 1
        }
    }

    /**
     * Recorta al empezar cada sesión, al cambiar de día y cada [PRUNE_EVERY] líneas: con AllThis abierta mucho tiempo (LiveContainer
     * no la cierra) el archivo no pasa de [MAX_LINES] + [PRUNE_EVERY] líneas ni guarda más de [KEEP_DAYS] días.
     */
    private fun pruneIfDue(now: Long) {
        val today = Time.local(now).date
        if (prunedDay != today || sincePrune >= PRUNE_EVERY) {
            prunedDay = today; sincePrune = 0
            TechLogDisk.rewrite { prune(it, today) }
        }
        sincePrune++
    }

    /** Un enlace recibido: solo su tipo y si es válido. */
    fun link(r: Incoming) {
        val (kind, ok) = when (r) {
            is Incoming.Capture -> "captura" to true
            is Incoming.Expense -> "gasto" to (r.cents != null)
            is Incoming.Park -> "aparcar" to true
            is Incoming.Open -> "abrir" to true
            is Incoming.Clock -> "fichar" to true
            is Incoming.Done -> "hecho" to true
            is Incoming.Car -> "coche" to true
            is Incoming.Backup -> "copia" to true
            is Incoming.Action -> "accion-${r.code}" to true
            is Incoming.Shared -> (if (r.file != null) "compartido-archivo" else "compartido-enlace") to true
            is Incoming.Invalid -> "desconocido" to false
            else -> "otro" to true
        }
        event("enlace", kind, if (ok) "valido" else "no-valido")
    }

    /**
     * Cierre por una excepción de Kotlin sin capturar: el tipo y las primeras líneas de la pila (nombres de funciones), **nunca**
     * el mensaje de la excepción (podría llevar datos). Va a `ultimo-cierre.txt` y al registro.
     */
    fun crashNow(kind: String, t: Throwable) {
        runCatching {
            val now = Store.now()
            val type = t::class.simpleName ?: "Throwable"
            val frames = t.stackTraceToString().lines().map { it.trim() }.filter { it.startsWith("at ") }.take(12).map { frame(it) }
            val cause = t.cause?.let { it::class.simpleName }
            val text = buildString {
                appendLine("Cierre de AllThis · ${stamp(now)}")
                appendLine("Origen: ${scrub(kind)} · Tipo: $type" + (cause?.let { " · Causa: $it" } ?: ""))
                frames.forEach { appendLine(it) }
            }
            TechLogDisk.writeCrash(text)
            // La función va aparte de [line]: [scrub] la cortaría (ver [frame]).
            TechLogDisk.append((line(now, "cierre", kind.lowercase().takeIf { codeShape.matches(it) } ?: "otro", type) +
                (frames.firstOrNull()?.let { " en " + it.removePrefix("at ") } ?: "")).take(MAX_LINE))
            _version.value = _version.value + 1
        }
    }

    /**
     * Una línea de la pila, solo con el nombre de la función. Kotlin/Native escribe
     * «at 12 AllThis 0x0000000100a1b2c3 kfun:com.allthis.ios.data.Inboxes#process(…){}… + 140»: se queda
     * «at kfun:com.allthis.ios.data.Inboxes#process» (sin dirección ni parámetros). En el ordenador (JVM),
     * «at com.allthis.ios.data.Inboxes.process(ReminderInbox.kt:300)» queda «at com.allthis.ios.data.Inboxes.process». No pasa por
     * [scrub], que tomaría «kfun:…#…» por un enlace y quitaría la función. Los nombres de funciones no llevan datos de la persona.
     */
    internal fun frame(line: String): String {
        val body = line.trim().removePrefix("at ").trim()
        val k = body.indexOf("kfun:")
        val symbol = (if (k >= 0) body.substring(k) else body.substringAfterLast(' ')).substringBefore('(')
        val clean = symbol.filter { it.isLetterOrDigit() || it in "._#$<>:/-" }.take(200)
        return "at " + clean.ifEmpty { "?" }
    }

    /** Quita las líneas de hace [KEEP_DAYS] días o más (se quedan hoy y los 13 anteriores) y las que sobran de [MAX_LINES]. */
    fun prune(text: String, today: LocalDate): String {
        val limit = today.minus(KEEP_DAYS - 1, DateTimeUnit.DAY)
        val kept = text.lines().filter { it.isNotBlank() }.filter { l ->
            val day = runCatching { LocalDate.parse(l.take(10)) }.getOrNull()
            day == null || day >= limit
        }.takeLast(MAX_LINES)
        return if (kept.isEmpty()) "" else kept.joinToString("\n", postfix = "\n")
    }

    fun lines(): List<String> = TechLogDisk.read().lines().filter { it.isNotBlank() }

    fun lastCrash(): String? = TechLogDisk.readCrash()?.takeIf { it.isNotBlank() }

    /** Texto para copiar o compartir: cabecera (versión de iOS y modo) más el registro y el último cierre. */
    fun export(h: HostInfo): String = buildString {
        appendLine("Registro técnico de AllThis (sin datos personales)")
        appendLine("Instalación: ${InstallModes.headline(h)} · iOS ${h.iosVersion.ifBlank { "?" }}")
        this@TechLog.lastCrash()?.let { appendLine(); append(it.trimEnd()); appendLine(); appendLine() }
        this@TechLog.lines().forEach { appendLine(it) }
    }

    /** «Vaciar» (con confirmación en la pantalla): borra el registro y el último cierre. No toca ningún dato de la persona. */
    fun clear() {
        runCatching { TechLogDisk.rewrite { "" }; TechLogDisk.clearCrash() }
        _version.value = _version.value + 1
    }

    /** Pruebas: vuelve a limpiar lo antiguo en la próxima línea. */
    internal fun resetSession() { prunedDay = null; sincePrune = 0 }
}
