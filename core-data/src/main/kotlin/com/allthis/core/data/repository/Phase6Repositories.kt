package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.Clock
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.FamilyEvent
import com.allthis.core.data.model.FamilyEventKind
import com.allthis.core.data.model.FamilyMember
import com.allthis.core.data.model.FinTransaction
import com.allthis.core.data.model.HealthAppointment
import com.allthis.core.data.model.HealthRecord
import com.allthis.core.data.model.HomeItem
import com.allthis.core.data.model.HomeLog
import com.allthis.core.data.model.HomeLogKind
import com.allthis.core.data.model.HomeMaintenanceItem
import com.allthis.core.data.model.Medication
import com.allthis.core.data.model.Order
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.model.WarrantyEntry
import com.allthis.core.data.model.kindModel
import com.allthis.core.data.model.localDay
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.FamilyDao
import com.allthis.core.database.dao.HealthDao
import com.allthis.core.database.dao.HomeDao
import com.allthis.core.database.dao.OrderDao
import com.allthis.core.database.entity.FamilyEventLinkEntity
import com.allthis.core.database.entity.HealthDoseTaskEntity
import com.allthis.core.finance.Money
import com.allthis.core.finance.TxSource
import com.allthis.core.finance.TxType
import com.allthis.core.organize.Csv
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.DoseTimes
import com.allthis.core.organize.HomeMaintenance
import com.allthis.core.organize.OrderStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Recordatorio con dueño: una tarea del nodo de recordatorios que se oculta si el módulo está protegido y bloqueado.
 * Devuelve el id de la tarea, o null si ya no hace falta (y borra la anterior).
 */
private suspend fun syncOwnedReminder(
    tasks: TaskRepository, clock: Clock, owner: String, existing: Long?, dueAt: Long?, title: String, notes: String, demo: Boolean, notify: Boolean = true,
): Long? {
    if (dueAt == null) { existing?.let { tasks.delete(it) }; return null }
    val prev = existing?.let { tasks.get(it) }
    return tasks.save((prev ?: TaskItem(title = "", kind = TaskKind.REMINDER)).copy(
        title = title, notes = notes, dueAt = dueAt, hasTime = true, notify = notify && dueAt > clock.now(), done = false,
        ownerModule = owner, isDemo = demo, masked = false,
    ))
}

private fun fmt(d: LocalDate?) = d?.let { "${it.dayOfMonth}/${it.monthValue}/${it.year}" } ?: ""

// =====================================================================================================
// NODE-FAM · Familia: personas, cumpleaños y acontecimientos familiares (sobre el calendario y las cuentas atrás)
// =====================================================================================================

class FamilyRepository(
    private val dao: FamilyDao,
    private val events: EventRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun observeMembers(): Flow<List<FamilyMember>> = dao.observeMembers().map { l -> l.map { it.toModel() } }
    suspend fun member(id: Long): FamilyMember? = dao.member(id)?.toModel()
    suspend fun allMembers(): List<FamilyMember> = dao.allMembers().map { it.toModel() }

    /** Acontecimientos familiares: eventos del calendario enlazados a la familia. Si se borró el evento, el enlace se ignora. */
    fun observeFamilyEvents(): Flow<List<FamilyEvent>> = combine(events.observeEvents(), dao.observeLinks()) { evs, links ->
        val byId = evs.associateBy { it.id }
        links.mapNotNull { l -> byId[l.eventId]?.let { FamilyEvent(it, l.memberId, l.kindModel()) } }.sortedBy { it.event.targetAt }
    }

    /** Guarda la persona. Con fecha de nacimiento crea (o actualiza) su cumpleaños como cuenta atrás anual. */
    suspend fun saveMember(m: FamilyMember): Long {
        val now = clock.now()
        val prev = if (m.id != 0L) dao.member(m.id) else null
        val id = dao.upsertMember(m.toEntity(prev?.createdAt ?: now, now)).let { if (m.id != 0L) m.id else it }
        val oldEvent = prev?.birthdayEventId ?: m.birthdayEventId
        val eventId = syncBirthday(oldEvent, m.copy(id = id))
        if (eventId != m.birthdayEventId) dao.upsertMember(m.copy(id = id, birthdayEventId = eventId).toEntity(prev?.createdAt ?: now, now))
        diagnostics.log("NODE-FAM", "INFO", if (prev == null) "member created #$id" else "member updated #$id")
        return id
    }

    private suspend fun syncBirthday(existing: Long?, m: FamilyMember): Long? {
        val birth = m.birthDate
        val current = existing?.let { events.get(it) }
        if (birth == null) {
            if (current != null) { events.delete(current.id); dao.deleteLink(current.id) }
            return null
        }
        val title = "Cumpleaños de ${m.name.trim()}"
        val anchor = LocalDateTime.of(birth, LocalTime.of(9, 0))
        val event = (current ?: CountdownEvent(title = title, iconKey = "cake", colorKey = "peach", category = "Familia", anchor = anchor, zone = zone, startAt = 0))
            .copy(title = title, anchor = anchor, recurrence = Recurrence(RecurrenceType.YEARLY), isDemo = m.isDemo)
        val alerts = current?.let { events.getAlerts(it.id) }?.takeIf { it.isNotEmpty() } ?: listOf(
            EventAlert(offset = AlertOffset(1, OffsetUnit.DAYS, 9 * 60)),
            EventAlert(offset = AlertOffset(0, OffsetUnit.MINUTES)),
        )
        val id = events.save(event, alerts)
        dao.upsertLink(FamilyEventLinkEntity(id, m.id, FamilyEventKind.BIRTHDAY.name, m.isDemo, clock.now()))
        return id
    }

    /** Borra la persona y su cumpleaños. Los demás acontecimientos se conservan, sin persona asignada. */
    suspend fun deleteMember(id: Long) {
        val m = dao.member(id) ?: return
        m.birthdayEventId?.let { events.delete(it); dao.deleteLink(it) }
        dao.unlinkMember(id)
        dao.deleteMember(id)
        diagnostics.log("NODE-FAM", "INFO", "member deleted #$id")
    }

    /** Crea o actualiza un acontecimiento familiar (también aparece en el calendario y en Inicio). */
    suspend fun saveFamilyEvent(event: CountdownEvent, alerts: List<EventAlert>, memberId: Long?, kind: FamilyEventKind): Long {
        val id = events.save(event.copy(category = event.category.ifBlank { "Familia" }), alerts)
        val prev = dao.link(id)
        dao.upsertLink(FamilyEventLinkEntity(id, memberId, kind.name, event.isDemo, prev?.createdAt ?: clock.now()))
        return id
    }

    suspend fun familyEvent(eventId: Long): FamilyEvent? {
        val link = dao.link(eventId) ?: return null
        val e = events.get(eventId) ?: return null
        return FamilyEvent(e, link.memberId, link.kindModel())
    }

    suspend fun deleteFamilyEvent(eventId: Long) {
        // Si era un cumpleaños, la persona deja de tenerlo enlazado.
        dao.allMembers().firstOrNull { it.birthdayEventId == eventId }?.let { dao.upsertMember(it.copy(birthdayEventId = null, updatedAt = clock.now())) }
        events.delete(eventId)
        dao.deleteLink(eventId)
    }

    fun today(): LocalDate = localDay(clock.now(), zone)
}

// =====================================================================================================
// NODE-SAL · Salud personal: medicación (solo recordatorios), citas e historial. Privado: puede protegerse.
// =====================================================================================================

class HealthRepository(
    private val dao: HealthDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun observeMeds(): Flow<List<Medication>> = dao.observeMeds().map { l -> l.map { it.toModel() } }
    fun observeAppointments(): Flow<List<HealthAppointment>> = dao.observeAppointments().map { l -> l.map { it.toModel() } }
    fun observeRecords(): Flow<List<HealthRecord>> = dao.observeRecords().map { l -> l.map { it.toModel() } }
    suspend fun med(id: Long): Medication? = dao.med(id)?.toModel()
    suspend fun appointment(id: Long): HealthAppointment? = dao.appointment(id)?.toModel()
    suspend fun record(id: Long): HealthRecord? = dao.record(id)?.toModel()

    suspend fun saveMed(m: Medication): Long {
        val now = clock.now()
        val prev = if (m.id != 0L) dao.med(m.id) else null
        val id = dao.upsertMed(m.toEntity(prev?.createdAt ?: now, now)).let { if (m.id != 0L) m.id else it }
        refreshDoses(id)
        diagnostics.log("NODE-SAL", "INFO", if (prev == null) "med created #$id" else "med updated #$id")
        return id
    }

    suspend fun deleteMed(id: Long) {
        dao.doseTasks(id).forEach { tasks.delete(it.taskId) }
        dao.deleteMed(id) // borra también los enlaces de tomas (en cascada)
        diagnostics.log("NODE-SAL", "INFO", "med deleted #$id")
    }

    /**
     * Mantiene los avisos de toma de las próximas [WINDOW_HOURS] horas (la tarea periódica de 12 h los renueva).
     * Los avisos futuros que ya no tocan se quitan; los pasados se retiran a las 24 h.
     */
    suspend fun refreshDoses(medId: Long) {
        val med = dao.med(medId)?.toModel() ?: return
        val now = clock.now()
        val from = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val wanted = if (med.active && med.notify) DoseTimes.upcoming(med.times, med.startDate, med.endDate, from, from.plusHours(WINDOW_HOURS))
            .map { it.atZone(zone).toInstant().toEpochMilli() }.toSet() else emptySet()
        val existing = dao.doseTasks(medId)
        for (d in existing) {
            val stale = if (d.dueAt >= now) d.dueAt !in wanted else d.dueAt < now - DAY_MS
            if (stale) { tasks.delete(d.taskId); dao.deleteDoseTask(d.medId, d.dueAt) }
        }
        val have = existing.map { it.dueAt }.toSet()
        for (due in wanted - have) {
            val notes = listOf(med.dose, med.instructions).filter { it.isNotBlank() }.joinToString(" · ")
            val taskId = tasks.save(TaskItem(title = "Toma: ${med.name}", notes = notes, kind = TaskKind.REMINDER, dueAt = due, hasTime = true,
                notify = true, ownerModule = ModuleIds.HEALTH, isDemo = med.isDemo))
            dao.upsertDoseTask(HealthDoseTaskEntity(medId, due, taskId))
        }
    }

    suspend fun refreshAllDoses() {
        dao.allMeds().forEach { refreshDoses(it.id) }
    }

    suspend fun saveAppointment(a: HealthAppointment): Long {
        val now = clock.now()
        val prev = if (a.id != 0L) dao.appointment(a.id) else null
        val due = if (a.remindMinutesBefore > 0) a.at - a.remindMinutesBefore * 60_000L else null
        val notes = listOf(a.professional, a.place).filter { it.isNotBlank() }.joinToString(" · ")
        val task = syncOwnedReminder(tasks, clock, ModuleIds.HEALTH, prev?.reminderTaskId, due, "Cita: ${a.title.trim()}", notes, a.isDemo)
        val id = dao.upsertAppointment(a.copy(reminderTaskId = task).toEntity(prev?.createdAt ?: now, now)).let { if (a.id != 0L) a.id else it }
        diagnostics.log("NODE-SAL", "INFO", if (prev == null) "appointment created #$id" else "appointment updated #$id")
        return id
    }

    suspend fun deleteAppointment(id: Long) {
        dao.appointment(id)?.reminderTaskId?.let { tasks.delete(it) }
        dao.deleteAppointment(id)
    }

    suspend fun saveRecord(r: HealthRecord): Long {
        val now = clock.now()
        val prev = if (r.id != 0L) dao.record(r.id) else null
        return dao.upsertRecord(r.toEntity(prev?.createdAt ?: now, now)).let { if (r.id != 0L) r.id else it }
    }

    suspend fun deleteRecord(id: Long) = dao.deleteRecord(id)

    fun today(): LocalDate = localDay(clock.now(), zone)

    companion object {
        const val WINDOW_HOURS = 48L
        private const val DAY_MS = 86_400_000L
    }
}

// =====================================================================================================
// NODE-HOG · Hogar e inventario: objetos, garantías, mantenimiento periódico e historial
// =====================================================================================================

class HomeRepository(
    private val dao: HomeDao,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun observeItems(): Flow<List<HomeItem>> = dao.observeItems().map { l -> l.map { it.toModel() } }
    fun observeMaintenance(): Flow<List<HomeMaintenanceItem>> = dao.observeMaintenance().map { l -> l.map { it.toModel() } }
    fun observeLogs(): Flow<List<HomeLog>> = dao.observeLogs().map { l -> l.map { it.toModel() } }
    suspend fun item(id: Long): HomeItem? = dao.item(id)?.toModel()
    suspend fun maintenance(id: Long): HomeMaintenanceItem? = dao.maintenance(id)?.toModel()
    suspend fun log(id: Long): HomeLog? = dao.log(id)?.toModel()
    suspend fun allItems(): List<HomeItem> = dao.allItems().map { it.toModel() }

    fun today(): LocalDate = localDay(clock.now(), zone)
    private fun at10(d: LocalDate) = d.atTime(LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli()

    /** Guarda el objeto. Si tiene garantía vigente, avisa 30 días antes de que termine. */
    suspend fun saveItem(i: HomeItem): Long {
        val now = clock.now()
        val prev = if (i.id != 0L) dao.item(i.id) else null
        val end = i.warrantyEnd?.takeIf { !it.isBefore(today()) && !i.archived }
        val task = syncOwnedReminder(tasks, clock, ModuleIds.HOME, prev?.warrantyTaskId, end?.let { at10(maxOf(it.minusDays(WARRANTY_NOTICE_DAYS), today())) },
            "Fin de la garantía: ${i.name.trim()}", "La garantía termina el ${fmt(end)}. Si falla algo, reclama antes.", i.isDemo)
        val id = dao.upsertItem(i.copy(warrantyTaskId = task).toEntity(prev?.createdAt ?: now, now)).let { if (i.id != 0L) i.id else it }
        diagnostics.log("NODE-HOG", "INFO", if (prev == null) "item created #$id" else "item updated #$id")
        return id
    }

    /** Borra el objeto y sus mantenimientos. El historial se conserva sin objeto; los gastos siguen en Finanzas. */
    suspend fun deleteItem(id: Long) {
        val i = dao.item(id) ?: return
        i.warrantyTaskId?.let { tasks.delete(it) }
        dao.maintenanceOf(id).forEach { deleteMaintenance(it.id) }
        dao.unlinkLogs(id)
        dao.deleteItem(id)
        diagnostics.log("NODE-HOG", "INFO", "item deleted #$id")
    }

    suspend fun saveMaintenance(m: HomeMaintenanceItem): Long {
        val now = clock.now()
        val prev = if (m.id != 0L) dao.maintenance(m.id) else null
        val task = syncOwnedReminder(tasks, clock, ModuleIds.HOME, prev?.reminderTaskId, at10(m.nextDue), m.title.trim(),
            listOfNotNull(m.intervalText, m.provider.ifBlank { null }).joinToString(" · "), m.isDemo)
        val id = dao.upsertMaintenance(m.copy(reminderTaskId = task).toEntity(prev?.createdAt ?: now, now)).let { if (m.id != 0L) m.id else it }
        diagnostics.log("NODE-HOG", "INFO", if (prev == null) "maintenance created #$id" else "maintenance updated #$id")
        return id
    }

    suspend fun deleteMaintenance(id: Long) {
        dao.maintenance(id)?.reminderTaskId?.let { tasks.delete(it) }
        dao.deleteMaintenance(id)
    }

    /** Apunta que se hizo: queda en el historial y la próxima fecha avanza un intervalo desde [date]. */
    suspend fun markMaintenanceDone(id: Long, date: LocalDate, costCents: Long?, provider: String, note: String, toFinance: Boolean): Long? {
        val m = dao.maintenance(id)?.toModel() ?: return null
        val logId = saveLog(HomeLog(itemId = m.itemId, maintenanceId = m.id, kind = HomeLogKind.SERVICE, title = m.title, date = date,
            costCents = costCents, provider = provider.ifBlank { m.provider }, note = note, isDemo = m.isDemo), toFinance)
        saveMaintenance(m.copy(lastDone = date, nextDue = HomeMaintenance.next(date, m.intervalMonths, today()), provider = provider.ifBlank { m.provider }))
        return logId
    }

    /** Guarda una reparación o revisión. Con coste y [toFinance], se registra en Finanzas (o se enlaza si ya estaba). */
    suspend fun saveLog(l: HomeLog, toFinance: Boolean): Long {
        val now = clock.now()
        val prev = if (l.id != 0L) dao.log(l.id) else null
        var txId = l.transactionId ?: prev?.transactionId
        if (toFinance && txId == null && (l.costCents ?: 0) > 0) {
            val occurred = l.date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            val item = l.itemId?.let { dao.item(it) }
            val merchant = l.provider.ifBlank { "${l.kind.label} · ${l.title}" }
            txId = finance.findMatchingTransaction(l.costCents!!, occurred, merchant)?.id
                ?: finance.save(FinTransaction(amountCents = l.costCents, type = TxType.EXPENSE, merchant = merchant, categoryKey = "hogar",
                    note = listOfNotNull(l.title, item?.name).distinct().joinToString(" · "), occurredAt = occurred, source = TxSource.HOME, isDemo = l.isDemo))
        }
        return dao.upsertLog(l.copy(transactionId = txId).toEntity(prev?.createdAt ?: now, now)).let { if (l.id != 0L) l.id else it }
    }

    suspend fun deleteLog(id: Long) = dao.deleteLog(id)

    /** Inventario en CSV («;»), para el seguro o una mudanza. El usuario elige dónde guardarlo. */
    suspend fun inventoryCsv(): String {
        val rows = dao.allItems().map { it.toModel() }.filter { !it.archived }.sortedWith(compareBy({ it.room.lowercase() }, { it.name.lowercase() })).map { i ->
            listOf(i.name, i.category.label, i.room, i.brand, i.model, i.serialNumber, i.purchaseDate?.toString() ?: "",
                i.priceCents?.let { Money.format(it) } ?: "", i.store, i.warrantyEnd?.toString() ?: "", i.note)
        }
        return Csv.table(listOf("Objeto", "Categoría", "Estancia", "Marca", "Modelo", "Nº de serie", "Fecha de compra", "Precio", "Tienda", "Fin de garantía", "Nota"), rows)
    }

    companion object { const val WARRANTY_NOTICE_DAYS = 30L }
}

// =====================================================================================================
// NODE-PED · Pedidos, devoluciones y garantías. El seguimiento es manual: no hay un servicio gratuito compatible.
// =====================================================================================================

class OrderRepository(
    private val dao: OrderDao,
    private val homeDao: HomeDao,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun observeOrders(): Flow<List<Order>> = dao.observeOrders().map { l -> l.map { it.toModel() } }
    suspend fun get(id: Long): Order? = dao.get(id)?.toModel()
    suspend fun all(): List<Order> = dao.all().map { it.toModel() }

    fun today(): LocalDate = localDay(clock.now(), zone)
    private fun at10(d: LocalDate) = d.atTime(LocalTime.of(10, 0)).atZone(zone).toInstant().toEpochMilli()

    /**
     * Guarda el pedido. Con la entrega registrada, avisa [RETURN_NOTICE_DAYS] días antes de que acabe el plazo de devolución;
     * y [WARRANTY_NOTICE_DAYS] días antes del fin de la garantía. Con importe y [toFinance], el gasto pasa a Finanzas
     * (si ya estaba, p. ej. detectado por el aviso del banco, se enlaza en vez de duplicarlo).
     */
    suspend fun save(o: Order, toFinance: Boolean): Long {
        val now = clock.now()
        val today = today()
        val prev = if (o.id != 0L) dao.get(o.id) else null
        val ret = o.returnDeadline?.takeIf { !it.isBefore(today) }
        val retTask = syncOwnedReminder(tasks, clock, ModuleIds.ORDERS, prev?.returnTaskId, ret?.let { at10(maxOf(it.minusDays(RETURN_NOTICE_DAYS), today)) },
            "Último plazo para devolver: ${o.product.trim()}", listOfNotNull("Hasta el ${fmt(ret)}", o.store.ifBlank { null }, o.orderNumber.ifBlank { null }?.let { "Pedido $it" }).joinToString(" · "), o.isDemo)
        val war = o.warrantyEnd?.takeIf { !it.isBefore(today) }
        val warTask = syncOwnedReminder(tasks, clock, ModuleIds.ORDERS, prev?.warrantyTaskId, war?.let { at10(maxOf(it.minusDays(WARRANTY_NOTICE_DAYS), today)) },
            "Fin de la garantía: ${o.product.trim()}", "La garantía termina el ${fmt(war)}.", o.isDemo)
        var txId = o.transactionId ?: prev?.transactionId
        if (toFinance && txId == null && (o.amountCents ?: 0) > 0 && o.status != OrderStatus.CANCELLED) {
            val occurred = o.orderDate.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            val merchant = o.store.ifBlank { o.product }
            txId = finance.findMatchingTransaction(o.amountCents!!, occurred, merchant)?.id
                ?: finance.save(FinTransaction(amountCents = o.amountCents, type = TxType.EXPENSE, merchant = merchant, note = o.product.trim(),
                    occurredAt = occurred, source = TxSource.ORDER, isDemo = o.isDemo), userCategory = false)
        }
        val id = dao.upsert(o.copy(returnTaskId = retTask, warrantyTaskId = warTask, transactionId = txId).toEntity(prev?.createdAt ?: now, now))
            .let { if (o.id != 0L) o.id else it }
        diagnostics.log("NODE-PED", "INFO", if (prev == null) "order created #$id" else "order updated #$id status=${o.status}")
        return id
    }

    suspend fun markDelivered(id: Long, date: LocalDate) {
        val o = get(id) ?: return
        save(o.copy(status = OrderStatus.DELIVERED, deliveredDate = date), toFinance = false)
    }

    suspend fun setStatus(id: Long, status: OrderStatus) {
        val o = get(id) ?: return
        save(o.copy(status = status, deliveredDate = if (status == OrderStatus.DELIVERED) o.deliveredDate ?: today() else o.deliveredDate), toFinance = false)
    }

    /** Borra el pedido y sus avisos. El gasto, si se pasó a Finanzas, se conserva allí. */
    suspend fun delete(id: Long) {
        val o = dao.get(id) ?: return
        listOfNotNull(o.returnTaskId, o.warrantyTaskId, o.deliveryTaskId).forEach { tasks.delete(it) }
        dao.delete(id)
        diagnostics.log("NODE-PED", "INFO", "order deleted #$id")
    }

    /** Garantías de pedidos y del inventario del hogar (vigentes o vencidas hace menos de 90 días), las más próximas primero. */
    fun observeWarranties(): Flow<List<WarrantyEntry>> = combine(observeOrders(), homeDao.observeItems()) { orders, items ->
        val today = today()
        val fromOrders = orders.mapNotNull { o -> o.warrantyEnd?.let { WarrantyEntry(WarrantyEntry.Source.ORDER, o.id, o.product, o.store, it, Deadlines.of(it, today)!!) } }
        // Un objeto del hogar que viene de un pedido no se repite.
        val fromHome = items.map { it.toModel() }.filter { it.orderId == null }
            .mapNotNull { i -> i.warrantyEnd?.let { WarrantyEntry(WarrantyEntry.Source.HOME, i.id, i.name, i.store, it, Deadlines.of(it, today)!!) } }
        (fromOrders + fromHome).filter { it.deadline.daysLeft >= -90 }.sortedBy { it.end }
    }

    companion object {
        const val RETURN_NOTICE_DAYS = 3L
        const val WARRANTY_NOTICE_DAYS = 30L
    }
}
