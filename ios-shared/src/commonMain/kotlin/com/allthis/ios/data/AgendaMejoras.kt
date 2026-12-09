package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

// Mejoras de la agenda (9-dic): fallos corregidos y huecos con Android en tareas, calendario, hábitos y notas de voz.
// Lógica pura, probada en el ordenador (MejorasAgendaTest).

/** Textos del calendario que tienen en cuenta el cambio de año. */
internal object CalendarText {
    /** «Viernes, 1 de enero» si es de este año; «Viernes, 1 de enero de 2027» si no (antes no se sabía de qué año era). */
    fun dayTitle(d: LocalDate, today: LocalDate): String = Format.longDate(d) + if (d.year != today.year) " de ${d.year}" else ""

    /**
     * Título de la semana: «7 dic – 13 dic 2026». Si la semana cruza el año, cada extremo lleva el suyo («28 dic 2026 – 3 ene 2027»);
     * antes salía «28 dic – 3 ene 2027», como si el 28 de diciembre fuera de 2027.
     */
    fun weekTitle(start: LocalDate, end: LocalDate): String {
        val first = Format.date(start.toString())
        return (if (start.year == end.year) first.substringBeforeLast(' ') else first) + " – " + Format.date(end.toString())
    }

    /** Lo que lee VoiceOver en cada día del mes: «Miércoles, 9 de diciembre, hoy, 2 cosas» (antes, «…, 2» sin decir qué era). */
    fun dayDescription(d: LocalDate, today: LocalDate, count: Int, selected: Boolean): String = listOfNotNull(
        dayTitle(d, today),
        "hoy".takeIf { d == today },
        "elegido".takeIf { selected },
        when (count) { 0 -> null; 1 -> "1 cosa"; else -> "$count cosas" },
    ).joinToString(", ")

    /**
     * Problema con el final de una cita, o null si está bien: no puede terminar antes de empezar. Sin día de fin, el final es el
     * mismo día. Antes se guardaba «de 10:00 hasta las 08:00» sin avisar.
     */
    fun endProblem(date: String, time: String?, endDate: String?, endTime: String?): String? {
        val start = isoDate(date) ?: return null
        val end = isoDate(endDate)
        if (end != null && end < start) return "El día de fin es anterior al de inicio."
        val t = HourMin.parse(time) ?: return null
        val et = HourMin.parse(endTime) ?: return null
        if ((end == null || end == start) && et < t) return "La hora de fin (${HourMin.text(et)}) es anterior a la de inicio (${HourMin.text(t)}). Si termina al día siguiente, elige también el día de fin."
        return null
    }
}

/** Tareas que se repiten: desmarcar por error la copia hecha devuelve la serie a esa fecha (antes quedaba la tarea duplicada). */
internal object TaskUndo {
    /**
     * Si [copy] es la copia hecha más reciente de una tarea que se repite («<id>-<fecha>», ver [Tasks.toggle]), devuelve las tareas
     * con la serie de vuelta en la fecha de la copia y sin la copia. Null si no es el caso (entonces se desmarca como siempre).
     */
    fun reopen(copy: TaskItem, tasks: List<TaskItem>): List<TaskItem>? {
        if (!copy.done) return null
        val due = copy.due ?: return null
        val series = tasks.firstOrNull { it.id != copy.id && !it.done && Repeat.isOn(it.repeat) && "${it.id}-$due" == copy.id } ?: return null
        if (series.due == null || series.due <= due) return null
        // Solo la última completada: si después se completó otra, desmarcar esta no puede mover la serie hacia atrás.
        val later = tasks.any { it.done && it.id != copy.id && it.id.startsWith("${series.id}-") && (it.due ?: "") > due }
        if (later) return null
        // La serie no se ha cambiado desde que se completó: su ancla no pasa de la copia y la copia cae en su regla. Si después se
        // cambió la fecha, la hora o la repetición (Store.saveTask pone un ancla nueva), volver a la fecha vieja perdería la que se
        // eligió y dejaría la fecha antes del ancla: entonces solo se desmarca la copia, como antes, y la serie no se toca.
        val day = isoDate(due) ?: return null
        if (!onRule(series, day)) return null
        return tasks.filterNot { it.id == copy.id }.map { if (it.id == series.id) it.copy(due = due, snoozeUntil = null) else it }
    }

    /** ¿[day] es una fecha de la serie tal como está ahora (contada desde su ancla y con su regla)? */
    internal fun onRule(series: TaskItem, day: LocalDate): Boolean {
        val anchor = isoDate(series.anchor) ?: return false
        if (day < anchor) return false
        return Repeat.nth(anchor, series.repeat, series.every, Repeat.firstOnOrAfter(anchor, series.repeat, series.every, day)) == day
    }
}

/** Lista de tareas: en «Todas» las hechas se recortan (como Android, que enseña las 50 últimas); el resto sigue en «Hechas». */
internal object TaskLists {
    const val doneInAll = 20

    fun doneShown(done: List<TaskItem>): List<TaskItem> = done.take(doneInAll)
}

/**
 * Semana de un hábito, como la tira de Android (`GoalsList`): los últimos 7 días, y tocar uno lo marca o lo desmarca.
 * Antes en el iPhone solo se podía marcar hoy; si se olvidaba un día, la racha se perdía sin remedio.
 */
internal object HabitWeek {
    const val KIND = "habit"

    fun days(today: LocalDate): List<LocalDate> = (6 downTo 0).map { today.minus(it, DateTimeUnit.DAY) }

    /** Marca o desmarca [day]. Nada en el futuro ni fuera de la última semana; la fecha del registro pasa a ser el último día hecho. */
    fun toggle(r: Rec, day: LocalDate, today: LocalDate): Rec {
        if (day > today || day < today.minus(6, DateTimeUnit.DAY)) return r
        val key = day.toString()
        val history = if (key in r.history) r.history - key else (r.history + key).distinct().sorted()
        val last = history.mapNotNull(Days::parse).maxOrNull()?.toString()
        return r.copy(history = history, date = last ?: r.date.takeIf { it != key })
    }

    fun label(d: LocalDate, today: LocalDate, done: Boolean) = "${CalendarText.dayTitle(d, today)}: ${if (done) "hecho" else "sin marcar"}"
}

fun Store.toggleHabitDay(id: String, day: LocalDate, today: LocalDate = Format.today()) = update { d ->
    d.copy(records = d.records.map { if (it.id == id && it.kind == HabitWeek.KIND) HabitWeek.toggle(it, day, today) else it })
}

/** Notas de voz: las más recientes primero (como Android) y nombre de la grabación. */
internal object VoiceNotesList {
    fun sorted(files: List<StoredFile>): List<StoredFile> = files.filter { it.kind == FileKind.VOICE }.sortedByDescending { it.at }
}
