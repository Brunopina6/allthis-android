package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/**
 * Avisos del ciclo (11-dic): 2 días antes, el día antes (el de siempre, con su mismo identificador), el día previsto, el inicio de la
 * ventana fértil estimada y la pastilla diaria. Todos van apagados hasta que la persona los activa. Sin «Decir de qué es el aviso»,
 * o con la sección protegida con Face ID, solo dicen «Recordatorio de AllThis» (ni siquiera el nombre de la sección).
 * Con retraso o en modo embarazo no hay avisos de la regla. Son estimaciones: nunca un método anticonceptivo.
 */
internal object CycleReminders {
    internal const val neutral = "Recordatorio de AllThis"
    internal const val pillText = "Hora de la pastilla"
    /** Días con avisos sueltos de la pastilla cuando la de hoy ya está tomada (como la ventana de las rutinas). */
    internal const val pillLooseDays = 2

    /** [dry] recibe el último aviso suelto de la pastilla (para el aviso de seguridad, como las rutinas). */
    fun plan(d: AppData, now: LocalDateTime, body: (String, String) -> String, dry: (LocalDateTime) -> Unit = {}): List<Pair<String, PlannedReminder>> {
        val out = mutableListOf<Pair<String, PlannedReminder>>()
        val p = ReminderPlan.PREFIX
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        // Revisión del 11-dic: con la sección protegida, el texto neutro (el de [body] decía «Tienes un aviso en «Ciclo menstrual»…»).
        val locked = "health.cycle" in d.lockedNodes
        fun text(t: String) = if (!d.cycleReminderSay || locked) neutral else body("health.cycle", t)
        val pregnant = CyclePregnancy.active(d.cyclePregnancyLmp, now.date)
        if (!pregnant && (d.cycleReminder || d.cycleRemind2 || d.cycleRemindDay || d.cycleRemindFertile)) {
            val f = Cycle.forecast(CycleInsights.records(d.records), now.date, d.cycleTypical, d.cyclePeriodTypical)
            if (f != null && f.lateDays == 0) {
                fun add(id: String, day: LocalDate, t: String) {
                    val at = LocalDateTime(day, time)
                    if (at > now) out += "cycle" to PlannedReminder(id, "AllThis", text(t), at)
                }
                if (d.cycleRemind2) add("${p}cycle.d2.${f.nextStart}", f.nextStart.plus(-2, DateTimeUnit.DAY), "Tu periodo podría empezar en 2 días")
                if (d.cycleReminder) add("${p}cycle.${f.nextStart}", f.nextStart.plus(-1, DateTimeUnit.DAY), "Tu periodo podría empezar mañana")
                if (d.cycleRemindDay) add("${p}cycle.day.${f.nextStart}", f.nextStart, "Hoy podría empezar tu periodo")
                if (d.cycleRemindFertile) {
                    // Si la ventana de este ciclo ya empezó, la del siguiente ciclo estimado.
                    val fs = if (LocalDateTime(f.fertileStart, time) > now) f.fertileStart else f.fertileStart.plus(f.cycleLength, DateTimeUnit.DAY)
                    add("${p}cycle.fertile.$fs", fs, "Empieza tu ventana fértil estimada")
                }
            }
        }
        if (d.cyclePill) {
            val t = HourMin.parse(d.cyclePillTime) ?: LocalTime(21, 0)
            val today = now.date.toString()
            val taken = d.records.any { it.kind == "cycleday" && it.date == today && CycleDiary.pill(it) }
            fun at(day: LocalDate) = if (d.quietOn) Quiet.shift(LocalDateTime(day, t), d.quietFrom, d.quietTo) else LocalDateTime(day, t)
            // Repetido cada día por iOS (sigue llegando aunque no se abra AllThis) salvo que la de hoy ya esté tomada y su hora aún no
            // haya llegado: el repetido sonaría también hoy. Si ya pasó, el repetido vale (como las rutinas, revisión del 11-dic).
            if (!taken || at(now.date) <= now) {
                val rule = RepeatRule(t.hour, t.minute).outsideQuiet(d)
                out += "cycle.pill" to PlannedReminder("${p}cycle.pill.cada.${rule.key}", "AllThis", text(pillText), rule.next(now), repeat = rule)
            } else {
                var last: LocalDateTime? = null
                for (i in 1..pillLooseDays) {
                    val day = now.date.plus(i, DateTimeUnit.DAY)
                    val a = at(day)
                    out += "cycle.pill" to PlannedReminder("${p}cycle.pill.$day", "AllThis", text(pillText), a)
                    last = a
                }
                // Si no se abre AllThis en esos días, el aviso de seguridad llega tras el último (la pastilla sigue).
                last?.let(dry)
            }
        }
        return out
    }
}
