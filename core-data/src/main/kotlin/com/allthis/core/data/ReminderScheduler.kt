package com.allthis.core.data

/**
 * Contrato con el nodo de alarmas (core-alarms). core-data no conoce AlarmManager:
 * la implementación real se inyecta desde :app al arrancar. Así se evita la dependencia circular.
 */
interface ReminderScheduler {
    suspend fun scheduleEvent(eventId: Long)
    suspend fun cancelEvent(eventId: Long, alertIds: List<Long>)
    suspend fun scheduleTask(taskId: Long)
    suspend fun cancelTask(taskId: Long)
    suspend fun rescheduleAll()
    fun canScheduleExact(): Boolean

    object NoOp : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact(): Boolean = true
    }
}

/** Reloj inyectable para pruebas deterministas. */
fun interface Clock { fun now(): Long }
val SystemClock = Clock { System.currentTimeMillis() }
