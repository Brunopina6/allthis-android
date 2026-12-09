package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/** Avisos de Finanzas, Garaje y Compras que se suman a [ReminderPlan] (solo con los avisos activados). */
internal object MoreReminders {
    fun plan(d: AppData, now: LocalDateTime): List<PlannedReminder> {
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        val out = mutableListOf<PlannedReminder>()
        // Presupuestos: aviso inmediato al cruzar el 50, 80 y 100 %.
        d.budgetAlerts.forEach { a ->
            out += PlannedReminder("${ReminderPlan.PREFIX}budget.${Norm.text(a.key).replace(' ', '-')}", "Presupuesto", Budgets.text(a), Time.local(a.at))
        }
        // Garaje: ITV, seguro, impuesto y mantenimientos por etapas (los de km, con la fecha prevista a tu ritmo de km: 9-dic).
        out += GarageCalc.reminders(d, d.reminderHour, now.date)
        // Multas: 3 días antes y el último día del plazo del 50 % y de alegaciones (9-dic).
        out += Fines.reminders(d, d.reminderHour)
        // Pedidos: fin de la garantía (un mes antes y el día).
        d.records.filter { it.kind == "order" && it.status != Orders.RETURNED && it.status != Orders.CANCELLED }.forEach { r ->
            val end = Days.parse(r.endDate) ?: return@forEach
            out += PlannedReminder("${ReminderPlan.PREFIX}warranty.${r.id}.30", "Garantía", "La garantía de ${r.title} acaba en un mes", LocalDateTime(end.plus(-30, DateTimeUnit.DAY), time))
            out += PlannedReminder("${ReminderPlan.PREFIX}warranty.${r.id}.0", "Garantía", "Hoy acaba la garantía de ${r.title}", LocalDateTime(end, time))
        }
        // Finanzas (9-dic): recibos que faltan, «vas camino de pasarte», el día antes de un recibo grande y el informe del mes.
        // Con Finanzas apagado en Módulos no hay avisos de Finanzas.
        if (com.allthis.core.common.modules.ModuleIds.FINANCES !in d.disabledModules) out += Forecast.reminders(d, now)
        return out
    }
}
