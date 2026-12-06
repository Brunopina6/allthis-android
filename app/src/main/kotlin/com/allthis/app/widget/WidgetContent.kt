package com.allthis.app.widget

import com.allthis.core.common.time.CountdownMath
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Lo que enseña el widget, ya decidido (sin Android), para poder probarlo. */
data class WidgetModel(
    /** Próxima cuenta atrás: título, número grande, unidad y progreso 0–1. Null si no hay ninguna activa. */
    val countdown: Countdown?,
    /** Hasta 3 cosas de hoy (o vencidas), en orden de hora. */
    val today: List<String>,
    /** Total pendiente para hoy (incluidas las vencidas). */
    val pendingToday: Int,
    /** true si los títulos se han ocultado porque AllThis está protegida con bloqueo. */
    val hidden: Boolean,
) {
    data class Countdown(val eventId: Long, val title: String, val big: String, val unit: String, val progress: Float)

    val todayLine: String get() = when (pendingToday) {
        0 -> "Nada pendiente para hoy"
        1 -> "1 cosa para hoy"
        else -> "$pendingToday cosas para hoy"
    }
}

object WidgetContent {
    /**
     * Misma privacidad que las notificaciones: las tareas de módulos protegidos ya llegan con el texto oculto
     * desde TaskRepository; y si la app entera tiene bloqueo, el widget no enseña ningún título.
     */
    fun build(events: List<CountdownEvent>, tasks: List<TaskItem>, now: Long, zone: ZoneId, appLock: Boolean): WidgetModel {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val next = events.filter { it.status == EventStatus.ACTIVE && it.targetAt >= now && !it.isDemo }.minByOrNull { it.targetAt }
        val countdown = next?.let { e ->
            val days = ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(e.targetAt).atZone(zone).toLocalDate())
            val r = CountdownMath.remaining(e.targetAt, now)
            val (big, unit) = when {
                days >= 1 -> "$days" to if (days == 1L) "día" else "días"
                r.hours >= 1 -> "${r.hours}" to "h"
                else -> "${r.minutes}" to "min"
            }
            WidgetModel.Countdown(e.id, if (appLock) "Cuenta atrás" else e.title, big, unit, e.progress(now))
        }
        val due = tasks.filter { t -> !t.done && !t.isDemo && t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() <= today } == true }
            .sortedBy { it.dueAt }
        return WidgetModel(
            countdown = countdown,
            today = if (appLock) emptyList() else due.take(3).map { it.title },
            pendingToday = due.size,
            hidden = appLock,
        )
    }
}
