package com.allthis.ios.data

import kotlinx.datetime.LocalDate

// Ciclo menstrual (11-dic): cambios desde la pantalla nueva. Todo pasa por saveRec, update o deleteRec (a la papelera): nunca se
// borra nada del todo, y los registros antiguos se leen igual que antes.

/** Apunta un inicio de regla el [day] (con su duración [days] solo si ya se sabe). Devuelve su id, o null si ya había uno ese día. */
fun Store.startPeriod(day: LocalDate, days: Int? = null): String? = CycleActions.start(data.value.records, day, days)?.let { saveRec(it) }

/** Cierra la regla en curso con su duración. Devuelve el id del registro guardado, o null si no había ninguna en curso. */
fun Store.finishPeriod(today: LocalDate): String? = CycleActions.finish(data.value.records, today, data.value.cyclePeriodTypical)?.let { saveRec(it) }

/** El «cycleday» de [date], si lo hay. */
fun Store.cycleDayOf(date: String): Rec? = data.value.records.firstOrNull { it.kind == "cycleday" && it.date == date }

/** Guarda lo anotado el [date]. Null si no había nada que guardar (y no existía el día). */
fun Store.saveCycleDay(date: String, e: CycleDiary.Entry): String? = CycleDiary.apply(cycleDayOf(date), date, e)?.let { saveRec(it) }

/** Marca o desmarca la pastilla de hoy (en el día de hoy, sin tocar lo demás que tenga anotado). */
fun Store.togglePillToday(today: LocalDate) {
    val day = today.toString()
    val e = CycleDiary.entryOf(cycleDayOf(day))
    saveCycleDay(day, e.copy(pill = !e.pill))
}

/** Duración típica del ciclo y de la regla (del asistente o de Ajustes); lo que no es razonable queda «sin indicar» (0). */
fun Store.setCycleTypical(cycle: Int, period: Int) = update {
    it.copy(cycleTypical = cycle.takeIf { c -> c in 15..60 } ?: 0, cyclePeriodTypical = period.takeIf { p -> p in 1..10 } ?: 0)
}

fun Store.skipCycleSetup() = update { it.copy(cycleSetupSkipped = true) }

/** Avisos del ciclo; [say]: los avisos dicen de qué son. */
fun Store.setCycleReminders(before2: Boolean, dayBefore: Boolean, onDay: Boolean, fertile: Boolean, say: Boolean) = update {
    it.copy(cycleRemind2 = before2, cycleReminder = dayBefore, cycleRemindDay = onDay, cycleRemindFertile = fertile, cycleReminderSay = say)
}

/** Pastilla diaria y su hora (HH:MM; si no vale, las 21:00). */
fun Store.setCyclePill(on: Boolean, time: String) = update {
    it.copy(cyclePill = on, cyclePillTime = HourMin.parse(time)?.let(HourMin::text) ?: "21:00")
}

/** Modo embarazo con la fecha de la última regla; "" lo apaga (no borra nada). */
fun Store.setPregnancy(lmp: String) = update { it.copy(cyclePregnancyLmp = Days.parse(lmp)?.toString().orEmpty()) }

fun Store.hideCycleLockTip() = update { it.copy(cycleLockTipHidden = true) }

/**
 * «Deshacer» tras el botón grande: [before] es la copia anterior del registro (se vuelve a guardar) o null si se acababa de crear
 * (va a la papelera, de donde se puede recuperar).
 */
fun Store.undoCycleChange(id: String, before: Rec?) {
    if (before != null) saveRec(before) else deleteRec(id)
}
