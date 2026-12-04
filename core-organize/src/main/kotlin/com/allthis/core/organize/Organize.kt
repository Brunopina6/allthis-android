package com.allthis.core.organize

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

// =====================================================================================================
// NODE-ORG · Lógica pura de la fase 6 (familia, salud, hogar, pedidos y garantías). Sin Android.
// Todo son ayudas organizativas: los plazos legales se indican como orientación, no como asesoramiento.
// =====================================================================================================

/** Estado de un plazo (devolución, garantía, mantenimiento…) respecto a hoy. */
enum class DeadlineState(val label: String) {
    OK("En plazo"),
    SOON("Vence pronto"),
    LAST_DAYS("Últimos días"),
    EXPIRED("Vencido"),
}

data class Deadline(val date: LocalDate, val daysLeft: Long, val state: DeadlineState)

object Deadlines {
    /** Derecho de desistimiento en compras a distancia: 14 días naturales desde la entrega (TRLGDCU). */
    const val DEFAULT_RETURN_DAYS = 14

    /** Garantía legal de bienes nuevos comprados desde el 1-1-2022: 3 años (RDL 7/2021). */
    const val DEFAULT_WARRANTY_MONTHS = 36

    /** Fin del plazo de devolución. Sin fecha de entrega no se puede calcular (cuenta desde que lo recibes). */
    fun returnDeadline(delivered: LocalDate?, days: Int?): LocalDate? =
        if (delivered == null || days == null || days <= 0) null else delivered.plusDays(days.toLong())

    /** Fin de la garantía: desde la entrega o, si no se sabe, desde la compra. */
    fun warrantyEnd(delivered: LocalDate?, purchased: LocalDate?, months: Int?): LocalDate? {
        val start = delivered ?: purchased ?: return null
        if (months == null || months <= 0) return null
        return start.plusMonths(months.toLong())
    }

    /** [soonDays]: a partir de cuántos días antes se considera «pronto». Los últimos 3 días son «últimos días». */
    fun of(date: LocalDate?, today: LocalDate, soonDays: Int = 30): Deadline? {
        date ?: return null
        val left = ChronoUnit.DAYS.between(today, date)
        val state = when {
            left < 0 -> DeadlineState.EXPIRED
            left <= 3 -> DeadlineState.LAST_DAYS
            left <= soonDays -> DeadlineState.SOON
            else -> DeadlineState.OK
        }
        return Deadline(date, left, state)
    }

    fun describe(d: Deadline): String = when {
        d.daysLeft < -1 -> "Venció hace ${-d.daysLeft} días"
        d.daysLeft == -1L -> "Venció ayer"
        d.daysLeft == 0L -> "Vence hoy"
        d.daysLeft == 1L -> "Vence mañana"
        else -> "Quedan ${d.daysLeft} días"
    }
}

// ---------------------------------------------------------------------------------------- pedidos

enum class OrderStatus(val label: String, val open: Boolean) {
    ORDERED("Pedido", true),
    SHIPPED("Enviado", true),
    OUT_FOR_DELIVERY("En reparto", true),
    DELIVERED("Entregado", false),
    RETURN_REQUESTED("Devolución en curso", true),
    RETURNED("Devuelto", false),
    CANCELLED("Cancelado", false);

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: ORDERED }
}

// ---------------------------------------------------------------------------------------- hogar

enum class HomeCategory(val label: String) {
    APPLIANCE("Electrodoméstico"),
    FURNITURE("Mueble"),
    TV("Televisor e imagen"),
    COMPUTER("Ordenador y móvil"),
    ELECTRONICS("Electrónica"),
    TOOL("Herramienta"),
    VALUABLE("Objeto de valor"),
    OTHER("Otro");

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER }
}

/** Plantilla de mantenimiento del hogar. Los intervalos son orientativos: manda el fabricante o el instalador. */
data class MaintenanceTemplate(val key: String, val title: String, val months: Int, val note: String)

object HomeMaintenance {
    val templates = listOf(
        MaintenanceTemplate("boiler", "Revisión de la caldera de gas", 24, "En calderas de gas el RITE pide una revisión al menos cada 2 años; consulta la tuya."),
        MaintenanceTemplate("gas", "Inspección de la instalación de gas", 60, "La distribuidora la hace cada 5 años y avisa por carta."),
        MaintenanceTemplate("smoke_test", "Probar los detectores de humo", 1, "Mantén pulsado el botón de prueba hasta que suene."),
        MaintenanceTemplate("smoke_replace", "Cambiar los detectores de humo", 120, "Vida útil habitual de unos 10 años: mira la fecha del fabricante."),
        MaintenanceTemplate("ac", "Limpiar los filtros del aire acondicionado", 3, ""),
        MaintenanceTemplate("hood", "Limpiar el filtro de la campana", 3, ""),
        MaintenanceTemplate("water", "Cambiar el filtro de agua", 6, ""),
        MaintenanceTemplate("chimney", "Limpiar la chimenea", 12, ""),
    )

    fun template(key: String?) = templates.firstOrNull { it.key == key }

    /** Próxima fecha: la última vez más el intervalo; si nunca se hizo, hoy. */
    fun next(lastDone: LocalDate?, months: Int, today: LocalDate): LocalDate =
        lastDone?.plusMonths(months.coerceAtLeast(1).toLong()) ?: today

    fun intervalText(months: Int): String = when {
        months == 1 -> "Cada mes"
        months % 12 == 0 && months >= 12 -> if (months == 12) "Cada año" else "Cada ${months / 12} años"
        else -> "Cada $months meses"
    }
}

// ---------------------------------------------------------------------------------------- salud

enum class HealthRecordKind(val label: String) {
    REPORT("Informe"),
    LAB("Análisis"),
    VACCINE("Vacuna"),
    ALLERGY("Alergia"),
    CONDITION("Diagnóstico"),
    OTHER("Otro");

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER }
}

/** Horarios de toma. AllThis solo recuerda: nunca calcula ni cambia dosis. */
object DoseTimes {
    private val token = Regex("(\\d{1,2})(?:[:.h](\\d{2}))?")

    /** «8, 14:30 y 22h» → 08:00, 14:30, 22:00. Ignora lo que no sea una hora válida. */
    fun parse(text: String): List<LocalTime> =
        token.findAll(text).mapNotNull { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifBlank { "0" }.toInt()
            if (h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
        }.distinct().sorted().toList()

    fun format(times: List<LocalTime>): String = times.joinToString(", ") { "%02d:%02d".format(it.hour, it.minute) }

    fun isActive(start: LocalDate, end: LocalDate?, day: LocalDate): Boolean = !day.isBefore(start) && (end == null || !day.isAfter(end))

    /** Tomas entre [from] (incluida) y [until] (excluida), solo en los días del tratamiento. */
    fun upcoming(times: List<LocalTime>, start: LocalDate, end: LocalDate?, from: LocalDateTime, until: LocalDateTime): List<LocalDateTime> {
        if (times.isEmpty() || !until.isAfter(from)) return emptyList()
        val out = ArrayList<LocalDateTime>()
        var day = from.toLocalDate()
        while (!day.isAfter(until.toLocalDate())) {
            if (isActive(start, end, day)) for (t in times) {
                val at = day.atTime(t)
                if (!at.isBefore(from) && at.isBefore(until)) out += at
            }
            day = day.plusDays(1)
        }
        return out
    }
}

// ---------------------------------------------------------------------------------------- familia

enum class FamilyRelation(val label: String) {
    PARTNER("Pareja"),
    CHILD("Hijo/a"),
    PARENT("Madre/padre"),
    SIBLING("Hermano/a"),
    GRANDPARENT("Abuelo/a"),
    GRANDCHILD("Nieto/a"),
    RELATIVE("Otro familiar"),
    FRIEND("Amistad"),
    OTHER("Otra persona");

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER }
}

object FamilyDates {
    /** Años cumplidos a [today]. */
    fun age(birth: LocalDate, today: LocalDate): Int = ChronoUnit.YEARS.between(birth, today).toInt().coerceAtLeast(0)

    /** Próximo cumpleaños (hoy incluido). Un 29 de febrero se celebra el 28 en años no bisiestos. */
    fun nextBirthday(birth: LocalDate, today: LocalDate): LocalDate {
        fun inYear(y: Int) = if (birth.monthValue == 2 && birth.dayOfMonth == 29 && !java.time.Year.isLeap(y.toLong())) LocalDate.of(y, 2, 28) else birth.withYear(y)
        val thisYear = inYear(today.year)
        return if (thisYear.isBefore(today)) inYear(today.year + 1) else thisYear
    }

    /** Edad que cumplirá en el próximo cumpleaños. */
    fun turning(birth: LocalDate, today: LocalDate): Int = nextBirthday(birth, today).year - birth.year
}

// ---------------------------------------------------------------------------------------- CSV

/** CSV con «;» (Excel en español usa la coma como decimal). Sin datos ocultos: el usuario decide dónde guardarlo. */
object Csv {
    fun escape(s: String): String {
        val clean = s.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        // Evita que una hoja de cálculo interprete el texto como fórmula.
        val safe = if (clean.isNotEmpty() && clean[0] in "=+-@") "'$clean" else clean
        return if (safe.any { it == ';' || it == '"' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun table(header: List<String>, rows: List<List<String>>): String =
        (listOf(header) + rows).joinToString("\r\n") { r -> r.joinToString(";") { escape(it) } } + "\r\n"
}
