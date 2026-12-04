package com.allthis.core.data

import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.Note
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.repository.EventRepository
import com.allthis.core.data.repository.NoteRepository
import com.allthis.core.data.repository.TaskRepository
import com.allthis.core.database.dao.EventDao
import com.allthis.core.database.dao.NoteDao
import com.allthis.core.database.dao.TaskDao
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Datos de DEMOSTRACIÓN, marcados con isDemo = true y eliminables desde Ajustes.
 * Solo se insertan si el usuario lo pide explícitamente; nunca se mezclan con datos reales.
 */
class DemoSeeder(
    private val events: EventRepository,
    private val tasks: TaskRepository,
    private val notes: NoteRepository,
    private val eventDao: EventDao,
    private val taskDao: TaskDao,
    private val noteDao: NoteDao,
    private val clock: Clock,
    private val inbox: com.allthis.core.data.repository.InboxRepository,
    private val inboxDao: com.allthis.core.database.dao.InboxDao,
) {
    suspend fun seed() {
        val zone = ZoneId.systemDefault()
        val now = clock.now()
        val today = LocalDate.now(zone)
        fun ms(days: Long) = now - days * 86_400_000L
        val alerts = listOf(EventAlert(offset = AlertOffset(0, OffsetUnit.MINUTES)), EventAlert(offset = AlertOffset(1, OffsetUnit.DAYS, 9 * 60)))
        events.save(CountdownEvent(title = "Viaje a la costa", description = "Ejemplo de viaje", iconKey = "flight", colorKey = "blue", category = "Viajes",
            anchor = LocalDateTime.of(today.plusDays(4), LocalTime.of(8, 30)), zone = zone, startAt = ms(46), isDemo = true), alerts)
        events.save(CountdownEvent(title = "Cumpleaños de ejemplo", iconKey = "cake", colorKey = "peach", category = "Familia",
            anchor = LocalDateTime.of(today.plusDays(8).minusYears(1), LocalTime.of(0, 0)), zone = zone,
            recurrence = Recurrence(RecurrenceType.YEARLY), startAt = 0, isDemo = true), alerts)
        events.save(CountdownEvent(title = "Cena familiar", iconKey = "family", colorKey = "sage", category = "Familia",
            anchor = LocalDateTime.of(today.plusDays(14), LocalTime.of(21, 0)), zone = zone, startAt = ms(18), isDemo = true), alerts)
        events.save(CountdownEvent(title = "Mudanza a la casa nueva", iconKey = "home", colorKey = "lavender", category = "Hogar",
            anchor = LocalDateTime.of(today.plusDays(57), LocalTime.of(10, 0)), zone = zone, startAt = ms(105), pinned = true, isDemo = true), alerts)
        events.save(CountdownEvent(title = "Renovar documentación", iconKey = "document", colorKey = "teal", category = "Trámites",
            anchor = LocalDateTime.of(today.plusDays(22), LocalTime.of(9, 0)), zone = zone, startAt = ms(78), isDemo = true), alerts)

        fun at(h: Int, m: Int) = LocalDateTime.of(today, LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
        val t1 = tasks.save(TaskItem(title = "Terminar informe", dueAt = at(9, 0), hasTime = true, isDemo = true))
        tasks.setDone(t1, true)
        tasks.save(TaskItem(title = "Reunión de equipo", dueAt = at(11, 0), hasTime = true, isDemo = true))
        tasks.save(TaskItem(title = "Hacer la compra", dueAt = at(18, 0), hasTime = true, isDemo = true))
        tasks.save(TaskItem(title = "Tomar medicación", kind = TaskKind.REMINDER, dueAt = at(13, 0), hasTime = true, isDemo = true))
        tasks.save(TaskItem(title = "Llamar a mamá", kind = TaskKind.REMINDER, dueAt = at(20, 0), hasTime = true, isDemo = true))

        notes.save(Note(title = "Ideas para el salón", body = "Lámpara de pie, estantería baja, plantas grandes.", colorKey = "yellow", tags = listOf("hogar"), folder = "Casa", isDemo = true))
        notes.save(Note(title = "Libros pendientes", body = "Apuntar recomendaciones aquí.", colorKey = "lavender", tags = listOf("lectura"), pinned = true, isDemo = true))

        inboxDao.insertAll(listOf(
            "Pedir cita para la ITV la semana que viene", "Idea: álbum de fotos del viaje", "Mirar seguro del coche mañana a las 10",
        ).mapIndexed { i, t -> com.allthis.core.database.entity.InboxItemEntity(text = t, isDemo = true, createdAt = now - i * 60_000L, updatedAt = now - i * 60_000L) })
    }

    suspend fun removeDemo() {
        eventDao.demoIds().forEach { events.delete(it) }
        taskDao.demoIds().forEach { tasks.delete(it) }
        noteDao.deleteDemo()
        inboxDao.deleteDemo()
    }
}
