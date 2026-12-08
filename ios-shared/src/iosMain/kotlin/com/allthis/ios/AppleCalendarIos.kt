package com.allthis.ios.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.EventKit.EKEntityType
import platform.EventKit.EKEvent
import platform.EventKit.EKEventStore
import platform.EventKit.EKSpan
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateComponents
import platform.Foundation.NSError
import platform.Foundation.NSSelectorFromString
import platform.Foundation.dateByAddingTimeInterval
import platform.Foundation.timeIntervalSinceDate
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Calendario de Apple con EventKit. Leer necesita «Acceso total» (iOS 17: `requestFullAccessToEvents`; antes, `requestAccess`).
 * Nada se copia a AllThis: los eventos se leen cada vez que se abre el calendario.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object AppleCalendar {
    private var store = EKEventStore()
    private val entity get() = EKEntityType.EKEntityTypeEvent

    actual fun status(): String = when (EKEventStore.authorizationStatusForEntityType(entity).toLong()) {
        // En iOS 17, «Authorized» y «FullAccess» son el mismo valor.
        3L -> CalAccess.GRANTED
        2L -> CalAccess.DENIED
        1L -> CalAccess.RESTRICTED
        4L -> CalAccess.WRITE_ONLY
        else -> CalAccess.UNKNOWN
    }

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        val done: (Boolean, NSError?) -> Unit = { granted, _ ->
            dispatch_async(dispatch_get_main_queue()) {
                if (granted) store = EKEventStore()
                onResult(granted, if (granted) null else CalAccess.explain(status()))
            }
        }
        if (store.respondsToSelector(NSSelectorFromString("requestFullAccessToEventsWithCompletion:"))) {
            store.requestFullAccessToEventsWithCompletion { granted, error -> done(granted, error) }
        } else {
            @Suppress("DEPRECATION")
            store.requestAccessToEntityType(entity) { granted, error -> done(granted, error) }
        }
    }

    actual fun events(from: String, to: String, onResult: (List<AppleEvent>, String?) -> Unit) {
        if (status() != CalAccess.GRANTED) return onResult(emptyList(), CalAccess.explain(status()))
        val start = nsDate(from, null) ?: return onResult(emptyList(), "Fecha no válida.")
        val end = nsDate(to, null)?.dateByAddingTimeInterval(24.0 * 3600) ?: return onResult(emptyList(), "Fecha no válida.")
        val out = runCatching {
            val pred = store.predicateForEventsWithStartDate(start, endDate = end, calendars = null)
            store.eventsMatchingPredicate(pred).orEmpty().mapNotNull { it as? EKEvent }.mapNotNull { ev ->
                val s = ev.startDate ?: return@mapNotNull null
                val (sd, st) = parts(s)
                val e = ev.endDate?.let { parts(it) }
                AppleEvent(
                    id = ev.eventIdentifier ?: ev.calendarItemIdentifier, title = ev.title?.takeIf { it.isNotBlank() } ?: "(Sin título)", date = sd,
                    time = if (ev.allDay) null else st, endDate = e?.first?.takeIf { it != sd }, endTime = if (ev.allDay) null else e?.second,
                    allDay = ev.allDay, calendar = ev.calendar?.title.orEmpty(), place = ev.location.orEmpty().take(120),
                )
            }
        }
        out.onSuccess { onResult(it, null) }.onFailure { onResult(emptyList(), "No se pudieron leer los calendarios del iPhone.") }
    }

    actual fun add(draft: AppleDraft, onResult: (String?, String?) -> Unit) {
        val st = status()
        if (st != CalAccess.GRANTED && st != CalAccess.WRITE_ONLY) {
            if (st == CalAccess.UNKNOWN) return requestAccess { ok, why -> if (ok) add(draft, onResult) else onResult(null, why) }
            return onResult(null, CalAccess.explain(st))
        }
        val cal = store.defaultCalendarForNewEvents ?: return onResult(null, "No hay ningún calendario donde añadir eventos en este iPhone.")
        val allDay = draft.time == null
        val start = nsDate(draft.date, draft.time) ?: return onResult(null, "Fecha no válida.")
        val end = when {
            allDay -> nsDate(draft.endDate ?: draft.date, null)?.dateByAddingTimeInterval(24.0 * 3600 - 1)
            draft.endTime != null -> nsDate(draft.endDate ?: draft.date, draft.endTime)
            else -> null
        }?.takeIf { it.timeIntervalSinceDate(start) > 0 } ?: start.dateByAddingTimeInterval(3600.0)
        val ev = EKEvent.eventWithEventStore(store)
        ev.title = draft.title
        ev.startDate = start
        ev.endDate = end
        ev.allDay = allDay
        ev.calendar = cal
        if (draft.place.isNotBlank()) ev.location = draft.place
        if (draft.note.isNotBlank()) ev.notes = draft.note
        memScoped {
            val err = alloc<ObjCObjectVar<NSError?>>()
            val ok = store.saveEvent(ev, span = EKSpan.EKSpanThisEvent, error = err.ptr)
            if (ok) onResult(ev.eventIdentifier ?: ev.calendarItemIdentifier, null)
            else onResult(null, "No se pudo añadir al Calendario de Apple" + (err.value?.localizedDescription?.let { ": $it" } ?: "."))
        }
    }

    private fun nsDate(iso: String, time: String?): NSDate? {
        val d = Days.parse(iso) ?: return null
        val t = HourMin.parse(time)
        val c = NSDateComponents().apply {
            year = d.year.toLong(); month = d.month.ordinal.toLong() + 1; day = d.day.toLong()
            hour = (t?.hour ?: 0).toLong(); minute = (t?.minute ?: 0).toLong(); second = 0
        }
        return NSCalendar.currentCalendar.dateFromComponents(c)
    }

    private fun parts(date: NSDate): Pair<String, String> {
        val c = NSCalendar.currentCalendar.components(NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or NSCalendarUnitHour or NSCalendarUnitMinute, fromDate = date)
        val day = "${c.year.toString().padStart(4, '0')}-${c.month.toString().padStart(2, '0')}-${c.day.toString().padStart(2, '0')}"
        return day to "${c.hour.toString().padStart(2, '0')}:${c.minute.toString().padStart(2, '0')}"
    }
}
