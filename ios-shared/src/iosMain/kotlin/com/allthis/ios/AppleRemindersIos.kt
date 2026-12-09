package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.EventKit.EKCalendar
import platform.EventKit.EKEntityType
import platform.EventKit.EKEventStore
import platform.EventKit.EKReminder
import platform.Foundation.NSDateComponentUndefined
import platform.Foundation.NSDateComponents
import platform.Foundation.NSError
import platform.Foundation.NSSelectorFromString
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Recordatorios de Apple con EventKit (iOS 17+: `requestFullAccessToReminders`). Nada se copia a AllThis: se leen cada vez.
 * Lo que se dicta a Siri («recuérdame…») acaba en Recordatorios, así que también sale aquí.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object AppleReminders {
    private var store = EKEventStore()
    private val entity get() = EKEntityType.EKEntityTypeReminder
    /** Desde iOS 17 el permiso que se pide es el de acceso total, y iOS mira solo su clave. */
    private val fullAccess get() = store.respondsToSelector(NSSelectorFromString("requestFullAccessToRemindersWithCompletion:"))
    private val keys get() = if (fullAccess) listOf("NSRemindersFullAccessUsageDescription") else listOf("NSRemindersUsageDescription")

    actual fun status(): String = when (EKEventStore.authorizationStatusForEntityType(entity).toLong()) {
        3L -> CalAccess.GRANTED
        2L -> CalAccess.DENIED
        1L -> CalAccess.RESTRICTED
        4L -> CalAccess.WRITE_ONLY
        else -> CalAccess.UNKNOWN
    }

    /** Dentro de LiveContainer cuenta el Info.plist de LiveContainer: si no declara el permiso, no se pide (ver [HostApp]). */
    actual fun blocked(): String? = if (status() != CalAccess.UNKNOWN) null else HostApp.missing(keys, "Recordatorios")

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        blocked()?.let { return onResult(false, it) }
        val done: (Boolean, NSError?) -> Unit = { granted, _ ->
            dispatch_async(dispatch_get_main_queue()) {
                if (granted) store = EKEventStore()
                onResult(granted, if (granted) null else RemindersText.explain(status()))
            }
        }
        if (fullAccess) {
            store.requestFullAccessToRemindersWithCompletion { granted, error -> done(granted, error) }
        } else {
            @Suppress("DEPRECATION")
            store.requestAccessToEntityType(entity) { granted, error -> done(granted, error) }
        }
    }

    private fun calendars(): List<EKCalendar> = store.calendarsForEntityType(entity).mapNotNull { it as? EKCalendar }

    actual fun lists(): List<ReminderListInfo> {
        if (status() != CalAccess.GRANTED) return emptyList()
        return calendars().map { ReminderListInfo(it.calendarIdentifier, it.title) }
    }

    actual fun incomplete(listIds: List<String>, onResult: (List<AppleReminder>, String?) -> Unit) {
        if (status() != CalAccess.GRANTED) return onResult(emptyList(), RemindersText.explain(status()))
        val all = calendars()
        val chosen = if (listIds.isEmpty()) all else all.filter { it.calendarIdentifier in listIds }
        if (chosen.isEmpty()) return onResult(emptyList(), null)
        // Sin fecha de inicio ni de fin: todos los pendientes, también los que no tienen fecha.
        val pred = store.predicateForIncompleteRemindersWithDueDateStarting(null, ending = null, calendars = chosen)
        store.fetchRemindersMatchingPredicate(pred) { list ->
            val out = list.orEmpty().mapNotNull { it as? EKReminder }.take(300).map { r ->
                val c = r.dueDateComponents
                val hasDay = c != null && c.year != NSDateComponentUndefined && c.month != NSDateComponentUndefined && c.day != NSDateComponentUndefined
                val due = if (hasDay) "${c!!.year.toString().padStart(4, '0')}-${c.month.toString().padStart(2, '0')}-${c.day.toString().padStart(2, '0')}" else null
                val time = if (hasDay && c!!.hour != NSDateComponentUndefined) "${c.hour.toString().padStart(2, '0')}:${(if (c.minute == NSDateComponentUndefined) 0L else c.minute).toString().padStart(2, '0')}" else null
                AppleReminder(r.calendarItemIdentifier, r.title?.takeIf { it.isNotBlank() } ?: "(Sin título)", due, time, r.calendar?.title.orEmpty(), r.calendar?.calendarIdentifier.orEmpty())
            }
            dispatch_async(dispatch_get_main_queue()) { onResult(out, null) }
        }
    }

    actual fun complete(id: String): String? {
        if (status() != CalAccess.GRANTED) return RemindersText.explain(status())
        val r = store.calendarItemWithIdentifier(id) as? EKReminder ?: return "Ese recordatorio ya no está en Recordatorios."
        r.completed = true
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveReminder(r, commit = true, error = err.ptr)) null
            else "No se pudo marcar en Recordatorios" + (err.value?.localizedDescription?.let { ": $it" } ?: ".")
        }
    }

    actual fun add(listId: String?, title: String, due: String?, time: String?, notes: String): Pair<String?, String?> {
        val st = status()
        if (st != CalAccess.GRANTED && st != CalAccess.WRITE_ONLY) return null to RemindersText.explain(st)
        val cal = listId?.let { id -> calendars().firstOrNull { it.calendarIdentifier == id } } ?: store.defaultCalendarForNewReminders()
            ?: return null to "No hay ninguna lista de Recordatorios en este iPhone."
        val r = EKReminder.reminderWithEventStore(store)
        r.title = title
        r.calendar = cal
        if (notes.isNotBlank()) r.notes = notes
        Days.parse(due)?.let { d ->
            val t = HourMin.parse(time)
            r.dueDateComponents = NSDateComponents().apply {
                year = d.year.toLong(); month = d.month.ordinal.toLong() + 1; day = d.day.toLong()
                if (t != null) { hour = t.hour.toLong(); minute = t.minute.toLong() }
            }
        }
        return memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            if (store.saveReminder(r, commit = true, error = err.ptr)) r.calendarItemIdentifier to null
            else null to ("No se pudo añadir a Recordatorios" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }
}
