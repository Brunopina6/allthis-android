package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// =====================================================================================================
// Tercera vuelta de la revisión de registros (docs/IOS_RECORDS_REVIEW.md, 🆕³): inventario con categoría, compra y
// garantía en meses y plantillas de mantenimiento; calendario del ciclo con relaciones y protección; gas en kWh y mes
// de 365/12 días; despensa «gastado» o «tirado»; historial con fechas de las gestiones; antelaciones de aviso libres.
// Como en Android: core-organize (Organize.kt `HomeCategory`/`HomeMaintenance`, Cycle.kt, Supplies.kt),
// core-data (`PantryEnd`, `ErrandLog`) y feature-records (CycleScreen.kt). Todo va en [Rec.extra] o en [Rec.entries].
// =====================================================================================================

/**
 * Antelación de un aviso escrita como texto: «30 min antes», «3 horas antes», «4 días antes»… con cualquier número
 * (Android guarda minutos sueltos en `remindMinutesBefore`). Se acepta también «45 min», «3 h» o «2 días».
 */
object Lead {
    /** Como mucho 60 días antes. */
    internal const val MAX_MINUTES = 60 * 24 * 60
    private val re = Regex("^(\\d{1,6})\\s*(minutos|minuto|mins|min|m|horas|hora|h|días|dias|día|dia|d)\\.?(\\s+antes)?$")

    /** Minutos de antelación, o null si el texto no es una antelación válida (o es 0 o pasa de 60 días). */
    fun parse(text: String?): Int? {
        val m = re.find(text?.trim()?.lowercase().orEmpty()) ?: return null
        val n = m.groupValues[1].toIntOrNull() ?: return null
        val mult = when (m.groupValues[2].first()) { 'h' -> 60; 'd' -> 1440; else -> 1 }
        return (n.toLong() * mult).takeIf { it in 1..MAX_MINUTES }?.toInt()
    }

    /** 1440 → «1 día antes»; 180 → «3 horas antes»; 45 → «45 min antes». */
    fun text(minutes: Int): String = when {
        minutes % 1440 == 0 -> (minutes / 1440).let { if (it == 1) "1 día antes" else "$it días antes" }
        minutes % 60 == 0 -> (minutes / 60).let { if (it == 1) "1 hora antes" else "$it horas antes" }
        else -> "$minutes min antes"
    }
}

/** Plantilla de mantenimiento del hogar (como `MaintenanceTemplate` de Android). Los intervalos son orientativos. */
data class MaintTemplate(val key: String, val title: String, val months: Int, val note: String = "")

/** Inventario: categoría, fecha de compra con garantía en meses y mantenimiento con plantillas (como `HomeItem` de Android). */
object InventoryMore {
    internal const val CATEGORY = "category"
    internal const val BOUGHT = "bought"
    internal const val WARRANTY_MONTHS = "warrantyMonths"
    internal const val TEMPLATE = "maintTpl"
    internal const val EVERY_UNIT = "everyUnit"
    /** Aviso de fin de garantía: 30 días antes (como `WARRANTY_NOTICE_DAYS` de Android). */
    internal const val WARRANTY_NOTICE_DAYS = 30

    /** La primera es la de siempre (sin elegir nada): «Otro», como `HomeCategory.OTHER`. */
    val categories = listOf("Otro", "Electrodoméstico", "Mueble", "Televisor e imagen", "Ordenador y móvil", "Electrónica", "Herramienta", "Objeto de valor")
    val units = listOf("Días", "Meses")
    val templates = listOf(
        MaintTemplate("boiler", "Revisión de la caldera de gas", 24, "En calderas de gas el RITE pide una revisión al menos cada 2 años; consulta la tuya."),
        MaintTemplate("gas", "Inspección de la instalación de gas", 60, "La distribuidora la hace cada 5 años y avisa por carta."),
        MaintTemplate("smoke_test", "Probar los detectores de humo", 1, "Mantén pulsado el botón de prueba hasta que suene."),
        MaintTemplate("smoke_replace", "Cambiar los detectores de humo", 120, "Vida útil habitual de unos 10 años: mira la fecha del fabricante."),
        MaintTemplate("ac", "Limpiar los filtros del aire acondicionado", 3),
        MaintTemplate("hood", "Limpiar el filtro de la campana", 3),
        MaintTemplate("water", "Cambiar el filtro de agua", 6),
        MaintTemplate("chimney", "Limpiar la chimenea", 12),
    )
    val templateOptions = listOf("A medida") + templates.map { it.title }

    fun template(r: Rec): MaintTemplate? = templates.firstOrNull { it.title == r.x(TEMPLATE) }
    fun templateByKey(key: String?): MaintTemplate? = templates.firstOrNull { it.key == key }

    fun warrantyMonths(r: Rec): Int? = r.x(WARRANTY_MONTHS).trim().toIntOrNull()?.takeIf { it in 1..1200 }

    /** Fin de la garantía: fecha de compra + meses (como Android); si falta alguno, el «Fin de garantía» escrito a mano. */
    fun warrantyEnd(r: Rec): LocalDate? {
        val bought = Days.parse(r.x(BOUGHT).ifBlank { null })
        val months = warrantyMonths(r)
        return if (bought != null && months != null) bought.plus(months, DateTimeUnit.MONTH) else Days.parse(r.endDate)
    }

    /** Periodo del mantenimiento: (número, «Días» o «Meses»). Sin número, el de la plantilla (en meses). */
    fun every(r: Rec): Pair<Int, String>? =
        r.everyDays?.takeIf { it > 0 }?.let { it to (if (r.x(EVERY_UNIT) == "Meses") "Meses" else "Días") }
            ?: template(r)?.let { it.months to "Meses" }

    /** Próximo mantenimiento: la última vez más el periodo; si nunca se hizo y tiene periodo, hoy (como `HomeMaintenance.next`). */
    fun next(r: Rec, today: LocalDate): LocalDate? {
        val (n, unit) = every(r) ?: return null
        val last = Days.parse(r.date) ?: return today
        return if (unit == "Meses") last.plus(n, DateTimeUnit.MONTH) else last.plus(n, DateTimeUnit.DAY)
    }

    /** «cada mes», «cada 2 años», «cada 3 meses», «cada 90 días» (como `HomeMaintenance.intervalText`). */
    fun everyText(r: Rec): String? {
        val (n, unit) = every(r) ?: return null
        return if (unit == "Meses") when {
            n == 1 -> "cada mes"
            n % 12 == 0 -> if (n == 12) "cada año" else "cada ${n / 12} años"
            else -> "cada $n meses"
        } else if (n == 1) "cada día" else "cada $n días"
    }

    /**
     * Insignia del mantenimiento más urgente de la lista ([InventoryMaint]); si tocan dos o más, cuántos. Un objeto sin
     * lista usa su mantenimiento único de siempre (es el primero de la lista).
     */
    fun maintBadge(r: Rec, today: LocalDate): Badge? {
        val urgent = InventoryMaint.byUrgency(r, today)
        val (m, next) = urgent.firstOrNull() ?: return null
        val due = urgent.count { it.second <= today }
        if (due >= 2) return Badge("$due mantenimientos pendientes", if (urgent.any { it.second < today && it.first.last != null }) Tone.BAD else Tone.WARN)
        if (m.last == null) return Badge("Mantenimiento", Tone.WARN)
        val left = today.daysUntil(next)
        return when {
            left < 0 -> Badge("Mantenimiento (${-left} d de retraso)", Tone.BAD)
            left == 0 -> Badge("Mantenimiento hoy", Tone.WARN)
            left == 1 -> Badge("Mañana", Tone.INFO)
            else -> Badge("Al día · en $left días", Tone.GOOD)
        }
    }

    /** El mantenimiento manda; si está al día y la garantía acaba pronto o ya acabó, se enseña la garantía. */
    fun badge(r: Rec, today: LocalDate): Badge? {
        val m = maintBadge(r, today)
        val w = warrantyEnd(r)?.let { Days.dueBadge(it.toString(), today, "Garantía", WARRANTY_NOTICE_DAYS) }
        return when {
            m == null -> w
            (m.tone == Tone.GOOD || m.tone == Tone.INFO) && w != null && w.tone == Tone.WARN -> w
            else -> m
        }
    }

    /** Aviso del mantenimiento más urgente con aviso; los demás van en [RecordReminders] (`rec.<id>.maint.<id>`). */
    fun reminder(r: Rec, today: LocalDate): Pair<String, String>? {
        val (m, day) = InventoryMaint.reminders(r, today).firstOrNull() ?: return null
        return day.toString() to InventoryMaint.reminderText(r, m)
    }

    /** Día del aviso de fin de garantía: 30 días antes (u hoy si ya queda menos); null si ya acabó. */
    fun warrantyNoticeDay(r: Rec, today: LocalDate): LocalDate? {
        val end = warrantyEnd(r) ?: return null
        if (end < today) return null
        return maxOf(end.plus(-WARRANTY_NOTICE_DAYS, DateTimeUnit.DAY), today)
    }
}

/**
 * Un mantenimiento de un objeto del inventario (como `HomeMaintenanceItem` de Android): qué, plantilla, cada cuánto
 * (días o meses), última vez, aviso, nota y los días en que se hizo.
 */
@Serializable
data class Maint(
    val id: String,
    val title: String = "",
    /** Clave de la plantilla ([MaintTemplate.key]) o vacío. */
    val tpl: String = "",
    /** Cada cuánto; null = el intervalo de la plantilla (o sin periodo). */
    val every: Int? = null,
    /** «Meses» (como Android) o «Días». */
    val unit: String = "Meses",
    val last: String? = null,
    val notify: Boolean = true,
    val note: String = "",
    val history: List<String> = emptyList(),
)

/**
 * Inventario: varios mantenimientos por objeto, en `extra.maints` (JSON). Un objeto que aún no tiene la lista se lee con
 * su mantenimiento único de siempre (plantilla, «Último mantenimiento», «cada» y unidad) como primer elemento; al abrir
 * los datos se guarda así en la lista ([migrate]) sin borrar los campos de antes.
 */
object InventoryMaint {
    internal const val KEY = "maints"
    internal const val DEFAULT_TITLE = "Mantenimiento"
    /** Avisos como mucho por objeto (iOS guarda 64 en total). */
    internal const val MAX_REMINDERS = 4
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /** La lista guardada o, si aún no la hay, el mantenimiento único de siempre. Si la lista no se pudiera leer, vacía (sin borrar el texto). */
    fun list(r: Rec): List<Maint> = if (KEY in r.extra) ExtraJson.read(r.x(KEY), Maint.serializer()) else legacy(r)

    /** El mantenimiento único de antes (plantilla, fecha, «cada» y unidad, y el historial de «Mantenimiento hecho»), si lo hay. */
    fun legacy(r: Rec): List<Maint> {
        val tpl = InventoryMore.template(r)
        val every = r.everyDays?.takeIf { it > 0 }
        if (tpl == null && every == null && r.date == null) return emptyList()
        return listOf(Maint("m0", tpl?.title ?: DEFAULT_TITLE, tpl?.key.orEmpty(), every, if (r.x(InventoryMore.EVERY_UNIT) == "Meses") "Meses" else "Días",
            r.date, history = r.history.filter { Days.parse(it) != null }.distinct().sorted()))
    }

    /** Guarda la lista (también vacía: «[]», para que no vuelva el mantenimiento de antes). */
    fun withList(r: Rec, l: List<Maint>): Rec = r.copy(extra = r.extra + (KEY to json.encodeToString(ListSerializer(Maint.serializer()), l)))

    /** Arreglo al leer: el mantenimiento único pasa a la lista. Los campos de antes se quedan como estaban. */
    fun migrate(r: Rec): Rec {
        if (r.kind != "inventory" || KEY in r.extra) return r
        val l = legacy(r)
        return if (l.isEmpty()) r else withList(r, l)
    }

    fun template(m: Maint): MaintTemplate? = InventoryMore.templateByKey(m.tpl.ifBlank { null })
    fun title(m: Maint): String = m.title.trim().ifBlank { template(m)?.title ?: DEFAULT_TITLE }

    /** (número, «Días» o «Meses»); sin número, el de la plantilla en meses; null si no se repite. */
    fun every(m: Maint): Pair<Int, String>? =
        m.every?.takeIf { it > 0 }?.let { it to (if (m.unit == "Días") "Días" else "Meses") } ?: template(m)?.let { it.months to "Meses" }

    /** Próxima vez: la última más el periodo; nunca hecho y con periodo, hoy (como `HomeMaintenance.next`). */
    fun next(m: Maint, today: LocalDate): LocalDate? {
        val (n, unit) = every(m) ?: return null
        val last = Days.parse(m.last) ?: return today
        return if (unit == "Meses") last.plus(n, DateTimeUnit.MONTH) else last.plus(n, DateTimeUnit.DAY)
    }

    fun everyText(m: Maint): String? {
        val (n, unit) = every(m) ?: return null
        return if (unit == "Meses") when {
            n == 1 -> "cada mes"
            n % 12 == 0 -> if (n == 12) "cada año" else "cada ${n / 12} años"
            else -> "cada $n meses"
        } else if (n == 1) "cada día" else "cada $n días"
    }

    /** Los que se repiten, del más urgente al menos (primero los que nunca se hicieron). */
    fun byUrgency(r: Rec, today: LocalDate): List<Pair<Maint, LocalDate>> =
        list(r).mapNotNull { m -> next(m, today)?.let { m to it } }.sortedBy { it.second }

    fun badge(m: Maint, today: LocalDate): Badge? {
        val next = next(m, today) ?: return null
        if (m.last == null) return Badge("Sin hacer todavía", Tone.WARN)
        val left = today.daysUntil(next)
        return when {
            left < 0 -> Badge("${-left} d de retraso", Tone.BAD)
            left == 0 -> Badge("Toca hoy", Tone.WARN)
            left == 1 -> Badge("Mañana", Tone.INFO)
            else -> Badge("Al día · en $left días", Tone.GOOD)
        }
    }

    /** Texto del aviso: «Mantenimiento: Caldera (revisión de la caldera de gas)». */
    fun reminderText(r: Rec, m: Maint): String {
        val t = title(m)
        return "Mantenimiento: ${r.title}" + if (t == DEFAULT_TITLE) "" else " (${t.replaceFirstChar { it.lowercase() }})"
    }

    /** Avisos de los mantenimientos con aviso: (mantenimiento, día); lo atrasado, hoy. Como mucho [MAX_REMINDERS]. */
    fun reminders(r: Rec, today: LocalDate): List<Pair<Maint, LocalDate>> =
        byUrgency(r, today).filter { it.first.notify }.take(MAX_REMINDERS).map { (m, d) -> m to maxOf(d, today) }

    /** «Revisión de la caldera de gas cada 2 años», o «3 mantenimientos». */
    fun subtitle(r: Rec): String {
        val l = list(r)
        return when (l.size) {
            0 -> ""
            1 -> listOfNotNull(title(l[0]), everyText(l[0])).joinToString(" ")
            else -> "${l.size} mantenimientos"
        }
    }

    /** Hecho el día [day]: pasa a ser la última vez y queda en su historial (la última vez de antes, también). */
    fun markDone(m: Maint, day: String): Maint =
        m.copy(last = day, history = (m.history + listOfNotNull(m.last) + day).filter { Days.parse(it) != null }.distinct().sorted())

    /** Deshace lo apuntado el día [day]: la última vez vuelve a la anterior del historial. */
    fun undo(m: Maint, day: String): Maint {
        val h = m.history - day
        return m.copy(history = h, last = if (m.last == day) h.maxOrNull() else m.last)
    }

    /**
     * «Mantenimiento hecho» de la tarjeta: apunta hoy el más urgente (o el primero); otra vez el mismo día lo deshace
     * (todos los apuntados hoy). Devuelve null si el objeto no tiene mantenimientos (se hace lo de siempre).
     */
    fun quickToggle(r: Rec, today: LocalDate): Rec? {
        val l = list(r)
        if (l.isEmpty()) return null
        val t = today.toString()
        return if (t in r.history) withList(r, l.map { if (t in it.history) undo(it, t) else it }).copy(history = r.history - t)
        else {
            val target = byUrgency(r, today).firstOrNull()?.first ?: l.first()
            withList(r, l.map { if (it.id == target.id) markDone(it, t) else it }).copy(history = (r.history + t).distinct())
        }
    }
}

/** Suministros: tipos con su unidad (como `SupplyType` de Android) y mes de 365/12 días. */
object SupplyKinds {
    /** «Gas» es el de siempre, en m³; «Gas (kWh)», el de los contadores o facturas en kWh. Android no convierte m³ en kWh. */
    val types = listOf("Luz", "Gas", "Gas (kWh)", "Agua")
    /** Días de un mes para la previsión: 365/12 (como `Supplies.MONTH_DAYS` de Android). */
    internal const val MONTH_DAYS = 365.0 / 12

    fun unit(type: String): String = if (type == "Luz" || type == "Gas (kWh)") "kWh" else "m³"

    /** Redondeo a céntimos con la mitad hacia arriba (como `RoundingMode.HALF_UP`), sin el error de coma flotante. */
    fun cents(euros: Double): Long = kotlin.math.floor(euros * 100 + 0.5 + 1e-7).toLong()
}

/** Despensa: al acabar un producto, «Gastado» o «Tirado» (como `PantryEnd` de Android). */
object PantryEnd {
    internal const val KEY = "end"
    internal const val USED = "Gastado"
    internal const val WASTED = "Tirado"

    /** Sin anotar (lo de antes, o el interruptor «Gastado o tirado»), cuenta como gastado, igual que en Android. */
    fun of(r: Rec): String = if (r.x(KEY) == WASTED) WASTED else USED
}

/** Gestiones: historial con fecha (como `errand_logs` de Android), en [Rec.entries]. */
object ErrandHistory {
    private val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
    /** Línea que dejaba la importación de Android en la nota: «7 dic 2026: Estado: Pendiente → Presentada». */
    private val line = Regex("^(\\d{1,2}) (ene|feb|mar|abr|may|jun|jul|ago|sep|oct|nov|dic) (\\d{4}): (.+)$")

    /** Lo más reciente arriba; a igual día, lo último apuntado arriba. */
    fun list(r: Rec): List<IndexedValue<RecEntry>> = r.entries.withIndex().sortedWith(compareByDescending<IndexedValue<RecEntry>> { it.value.date }.thenByDescending { it.index })

    /**
     * Pasa al historial las líneas de la nota con el formato exacto de la importación («7 dic 2026: texto») y una
     * fecha válida. Solo si el historial está vacío; lo demás se queda en la nota. No borra nada.
     */
    fun migrate(r: Rec): Rec {
        if (r.kind != "errand" || r.entries.isNotEmpty() || r.note.isBlank()) return r
        val lines = r.note.lines()
        val found = lines.withIndex().mapNotNull { (i, l) ->
            val m = line.find(l.trim()) ?: return@mapNotNull null
            val d = runCatching { LocalDate(m.groupValues[3].toInt(), months.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt()) }.getOrNull() ?: return@mapNotNull null
            i to RecEntry(d.toString(), note = m.groupValues[4].trim())
        }
        if (found.isEmpty()) return r
        val moved = found.map { it.first }.toSet()
        return r.copy(note = lines.filterIndexed { i, _ -> i !in moved }.joinToString("\n").trim(), entries = found.map { it.second })
    }

    /** Al guardar (como `ErrandRepository.save`): «Creada · estado» la primera vez y «Estado: A → B» al cambiar de estado. */
    fun onSave(prev: Rec?, r: Rec, today: LocalDate): Rec {
        if (r.kind != "errand") return r
        val first = ErrandCalc.statuses.first()
        val text = when {
            prev == null -> "Creada · ${r.status.ifBlank { first }}"
            prev.status.ifBlank { first } != r.status.ifBlank { first } -> "Estado: ${prev.status.ifBlank { first }} → ${r.status.ifBlank { first }}"
            else -> return r
        }
        return r.copy(entries = r.entries + RecEntry(today.toString(), note = text))
    }
}

/** Calendario del ciclo: reglas anotadas, previstas, días fértiles estimados y marcas de cada día (como `CycleScreen` de Android). */
object CycleCalendar {
    data class Day(
        val date: LocalDate,
        /** Día de regla anotado (inicio + duración, o un día de «Días» con sangrado). */
        val period: Boolean,
        /** Regla prevista (solo desde hoy). */
        val predicted: Boolean,
        /** Día fértil estimado (solo sin retraso). */
        val fertile: Boolean,
        val sex: Boolean,
        /** Tiene síntomas, ánimo o nota. */
        val notes: Boolean,
        /** Registro de «Días» de ese día, si lo hay. */
        val dayId: String?,
        /** Ovulación estimada (14 días antes de cada regla prevista; solo sin retraso y nunca en un día de regla). 11-dic. */
        val ovulation: Boolean = false,
    )

    /** Ciclos previstos que se pintan (como Android: 3). */
    internal const val PREDICTED_CYCLES = 3

    fun bleeding(records: List<Rec>): Set<LocalDate> {
        val out = mutableSetOf<LocalDate>()
        records.filter { it.kind == "period" }.forEach { r ->
            val s = Days.parse(r.date) ?: return@forEach
            val n = r.number?.toInt()?.coerceIn(1, 10) ?: 1
            for (i in 0 until n) out += s.plus(i, DateTimeUnit.DAY)
        }
        // Días con sangrado de verdad (ligero, medio o abundante): siempre son regla.
        records.filter { it.kind == "cycleday" && it.status in Cycle.bleedingFlows }.forEach { r -> Days.parse(r.date)?.let { out += it } }
        // Manchado (hueco 27, 10-dic): solo se pinta dentro de una regla (entre su primer y su último día), como `CycleScreen` de Android.
        // Un manchado suelto entre reglas no es regla: antes se pintaba como tal (aunque la previsión ya no lo contaba).
        val spans = Cycle.spans(records.filter { it.kind == "period" || it.kind == "cycleday" })
        records.filter { it.kind == "cycleday" && it.status == CycleDays.SPOTTING }.forEach { r ->
            val d = Days.parse(r.date) ?: return@forEach
            if (spans.any { d >= it.start && d <= it.end }) out += d
        }
        return out
    }

    /** Las celdas del mes, de lunes a domingo; null en los huecos antes del día 1. */
    /** [forecast] (11-dic): false en el modo embarazo (sin reglas previstas, ventana fértil ni ovulación). */
    fun month(records: List<Rec>, year: Int, month: Int, today: LocalDate, typicalCycle: Int = 0, typicalPeriod: Int = 0, forecast: Boolean = true): List<Day?> {
        val first = LocalDate(year, month, 1)
        val length = first.daysUntil(first.plus(1, DateTimeUnit.MONTH))
        val bleeding = bleeding(records)
        val f = if (!forecast) null else Cycle.forecast(records.filter { it.kind == "period" || it.kind == "cycleday" }, today, typicalCycle, typicalPeriod)
        val periods = mutableListOf<ClosedRange<LocalDate>>()
        val fertile = mutableListOf<ClosedRange<LocalDate>>()
        val ovulations = mutableSetOf<LocalDate>()
        if (f != null) for (k in 0 until PREDICTED_CYCLES) {
            val s = f.nextStart.plus(k * f.cycleLength, DateTimeUnit.DAY)
            periods += s..s.plus(f.periodLength - 1, DateTimeUnit.DAY)
            val ov = s.plus(-Cycle.LUTEAL_DAYS, DateTimeUnit.DAY)
            fertile += ov.plus(-5, DateTimeUnit.DAY)..ov.plus(1, DateTimeUnit.DAY)
            ovulations += ov
        }
        val days = records.filter { it.kind == "cycleday" }.groupBy { it.date }
        val cells = MutableList<Day?>(first.dayOfWeek.ordinal) { null }
        for (i in 0 until length) {
            val d = first.plus(i, DateTimeUnit.DAY)
            val rec = days[d.toString()]?.firstOrNull()
            val bleed = d in bleeding
            val predicted = !bleed && d >= today && periods.any { d in it }
            val fert = f != null && f.lateDays == 0 && !bleed && !predicted && fertile.any { d in it }
            cells += Day(d, bleed, predicted, fert, rec?.let { CycleDays.sex(it) } == true,
                rec != null && (CycleDays.symptomsOf(rec).isNotEmpty() || rec.x(CycleDays.MOOD).let { it.isNotBlank() && it != CycleDays.moods.first() } || rec.note.isNotBlank()),
                rec?.id, ovulation = fert && d in ovulations)
        }
        return cells
    }

    /** Lo que dice el lector de pantalla de un día (dentro de la sección, que se puede proteger). */
    fun describe(d: Day): String = listOfNotNull(
        Format.longDate(d.date),
        if (d.period) "regla" else null,
        if (d.predicted) "regla prevista" else null,
        if (d.ovulation) "ovulación estimada" else if (d.fertile) "día fértil estimado" else null,
        if (d.sex) "relaciones" else null,
        if (d.notes) "con anotaciones" else null,
    ).joinToString(", ")
}

// ---------------- Cambios desde la ficha (se guardan al momento) ----------------

/** Despensa: el producto se ha gastado o se ha tirado. */
fun Store.finishPantry(id: String, end: String, today: LocalDate = Format.today()) = editRec(id) { r ->
    r.copy(done = true, doneAt = r.doneAt.takeIf { r.done } ?: today.toString(), extra = r.extra + (PantryEnd.KEY to (if (end == PantryEnd.WASTED) PantryEnd.WASTED else PantryEnd.USED)))
}

/** Despensa: vuelve a la despensa (ni gastado ni tirado). */
fun Store.reopenPantry(id: String) = editRec(id) { r -> r.copy(done = false, doneAt = null, extra = r.extra - PantryEnd.KEY) }

/** Gestiones: apunta algo en el historial con su fecha. */
fun Store.addErrandLog(id: String, date: String, text: String) = editRec(id) { r ->
    val t = text.trim()
    if (t.isEmpty() || Days.parse(date) == null) r else r.copy(entries = r.entries + RecEntry(date, note = t))
}

/** Gestiones: quita una entrada del historial (por su posición en [Rec.entries]). */
fun Store.removeErrandLog(id: String, index: Int) = editRec(id) { r -> r.copy(entries = r.entries.filterIndexed { i, _ -> i != index }) }

/** Inventario: guarda un mantenimiento (nuevo si su id no está en la lista). */
fun Store.saveInventoryMaint(id: String, m: Maint) = editRec(id) { r ->
    val l = InventoryMaint.list(r)
    val clean = m.copy(title = m.title.trim(), note = m.note.trim(), every = m.every?.takeIf { it > 0 }, unit = if (m.unit == "Días") "Días" else "Meses",
        last = Days.parse(m.last)?.toString())
    if (m.id.isNotBlank() && l.any { it.id == m.id }) InventoryMaint.withList(r, l.map { if (it.id == m.id) clean else it })
    else InventoryMaint.withList(r, l + clean.copy(id = "m" + Store.now().toString(36) + kotlin.random.Random.nextInt(0, 1 shl 20).toString(36)))
}

/** Inventario: quita un mantenimiento de la lista. */
fun Store.removeInventoryMaint(id: String, maintId: String) = editRec(id) { r -> InventoryMaint.withList(r, InventoryMaint.list(r).filterNot { it.id == maintId }) }

/** Inventario: «Hecho hoy» de un mantenimiento; otra vez el mismo día lo deshace. */
fun Store.toggleInventoryMaintToday(id: String, maintId: String, today: LocalDate = Format.today()) = editRec(id) { r ->
    val t = today.toString()
    val l = InventoryMaint.list(r).map { if (it.id != maintId) it else if (t in it.history) InventoryMaint.undo(it, t) else InventoryMaint.markDone(it, t) }
    // El historial del objeto (el ✓ de la tarjeta) dice si hoy se hizo alguno.
    InventoryMaint.withList(r, l).copy(history = if (l.any { t in it.history }) (r.history + t).distinct() else r.history - t)
}
