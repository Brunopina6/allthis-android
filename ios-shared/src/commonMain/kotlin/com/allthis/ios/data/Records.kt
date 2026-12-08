package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

/**
 * Registro genérico de la app de iPhone (equivale a `LifeRecord` de Android): cada sección usa los campos que necesita.
 * Fechas en AAAA-MM-DD. [history]: fechas en que se hizo la acción de la sección (regar, hábito hecho…).
 */
@Serializable
data class Rec(
    val id: String,
    val kind: String,
    val title: String,
    val person: String = "",
    val place: String = "",
    val status: String = "",
    val note: String = "",
    val tags: List<String> = emptyList(),
    val amountCents: Long? = null,
    val date: String? = null,
    val endDate: String? = null,
    val everyDays: Int? = null,
    val number: Double? = null,
    val target: Double? = null,
    val unit: String = "",
    val done: Boolean = false,
    val doneAt: String? = null,
    val history: List<String> = emptyList(),
    val createdAt: Long = 0,
    /** Posición guardada (aparcamiento). */
    val lat: Double? = null,
    val lon: Double? = null,
    /** Apuntes con fecha: pagos parciales, cambios de precio, cobros, amortizaciones anticipadas… */
    val entries: List<RecEntry> = emptyList(),
    /** Datos propios de cada sección sin campo fijo (combustible, aseguradora, vehículo del repostaje…). */
    val extra: Map<String, String> = emptyMap(),
)

/** Apunte con fecha de un registro. [cents]: importe; [number]: kilómetros, litros…; [note]: qué es. */
@Serializable
data class RecEntry(val date: String, val cents: Long? = null, val number: Double? = null, val note: String = "")

/** Campos que puede tener un registro. */
enum class Field { TITLE, PERSON, PLACE, STATUS, NOTE, TAGS, AMOUNT, DATE, END_DATE, EVERY_DAYS, NUMBER, TARGET, UNIT, EXTRA }

/** Cómo se escribe un campo [Field.EXTRA] (se guarda como texto en [Rec.extra] con la clave [FieldSpec.key]). */
enum class ExtraType { TEXT, DATE, NUMBER, CHOICE, /** Varias opciones a la vez, separadas por comas. */ MULTI, /** Antelación de un aviso: las opciones y «Otra antelación» libre ([Lead]). */ LEAD }

data class FieldSpec(
    val field: Field,
    val label: String,
    val options: List<String> = emptyList(),
    val multiline: Boolean = false,
    val required: Boolean = false,
    /** Solo en [Field.EXTRA]: clave en [Rec.extra]. */
    val key: String = "",
    val extraType: ExtraType = ExtraType.TEXT,
    /** Texto de ayuda bajo el campo. */
    val hint: String? = null,
)

/** Valor de un campo extra ("" si no lo tiene). */
fun Rec.x(key: String): String = extra[key].orEmpty()

enum class Tone { GOOD, WARN, BAD, INFO }

data class Badge(val text: String, val tone: Tone)

/** Cómo se ve y se usa un tipo de registro. */
data class KindSpec(
    val kind: String,
    /** Nombre de la pestaña si la sección tiene varios tipos («Hábitos», «Objetivos»…). */
    val tab: String,
    /** «Añadir planta», «Añadir producto»… */
    val addLabel: String,
    val fields: List<FieldSpec>,
    /** Texto del interruptor «hecho» (null = no tiene): «Devuelto», «Comprado»… */
    val doneLabel: String? = null,
    /** Acción rápida de la tarjeta (null = no tiene): «Regada hoy», «Hecho hoy»… Pone la fecha de hoy y la guarda en el historial. */
    val action: String? = null,
    val badge: (Rec, LocalDate) -> Badge? = { _, _ -> null },
    val subtitle: (Rec) -> String = { it.note.lineSequence().firstOrNull().orEmpty() },
    val sortKey: (Rec, LocalDate) -> String = { r, _ -> r.title.lowercase() },
    /** Resumen arriba de la lista (null = no hay). */
    val summary: (List<Rec>, LocalDate) -> String? = { _, _ -> null },
    /** Otros tipos de la misma sección que también recibe [summary] (p. ej. los días del ciclo en la previsión). */
    val summaryKinds: Set<String> = emptySet(),
    /** Aviso: (día, texto) o null. Recibe hoy para recolocar en hoy lo atrasado (riego, «ya toca»…). */
    val reminder: (Rec, LocalDate) -> Pair<String, String>? = { _, _ -> null },
    /** Datos extra con los que empieza un registro nuevo (p. ej. los plazos orientativos de un pedido). */
    val newExtra: (LocalDate) -> Map<String, String> = { emptyMap() },
    /** Si es false, un registro nuevo no empieza con la fecha de hoy en [Field.DATE] (en los pedidos es el fin del plazo de devolución, que se calcula). */
    val dateStartsToday: Boolean = true,
)

data class NodeSpec(val nodeId: String, val title: String, val kinds: List<KindSpec>, val intro: String)

object Days {
    fun parse(iso: String?): LocalDate? = iso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    fun until(iso: String?, today: LocalDate): Int? = parse(iso)?.let { today.daysUntil(it) }
    fun since(iso: String?, today: LocalDate): Int? = parse(iso)?.let { it.daysUntil(today) }
    fun plus(iso: String?, days: Int?): String? = if (days == null) null else parse(iso)?.plus(days, DateTimeUnit.DAY)?.toString()

    /** Próximo aniversario (cumpleaños) a partir de hoy. */
    fun nextYearly(iso: String?, today: LocalDate): LocalDate? {
        val d = parse(iso) ?: return null
        fun at(y: Int) = runCatching { LocalDate(y, d.month, d.day) }.getOrElse { LocalDate(y, d.month, 28) }
        val thisYear = at(today.year)
        return if (thisYear >= today) thisYear else at(today.year + 1)
    }

    fun inDays(n: Int): String = when {
        n < -1 -> "hace ${-n} días"
        n == -1 -> "ayer"
        n == 0 -> "hoy"
        n == 1 -> "mañana"
        else -> "en $n días"
    }

    /** Caduca / vence: rojo si pasó, ámbar si quedan ≤ [soon] días. */
    fun dueBadge(iso: String?, today: LocalDate, word: String, soon: Int = 7): Badge? {
        val n = until(iso, today) ?: return null
        return when {
            n < 0 -> Badge("$word ${inDays(n)}", Tone.BAD)
            n <= soon -> Badge("$word ${inDays(n)}", Tone.WARN)
            else -> Badge("$word ${Format.date(iso!!)}", Tone.INFO)
        }
    }

    /** Racha de días seguidos hasta hoy (o ayer) en [history]. */
    fun streak(history: List<String>, today: LocalDate): Int {
        val set = history.mapNotNull { parse(it) }.toSet()
        var day = if (today in set) today else today.plus(-1, DateTimeUnit.DAY)
        var n = 0
        while (day in set) { n++; day = day.plus(-1, DateTimeUnit.DAY) }
        return n
    }
}
