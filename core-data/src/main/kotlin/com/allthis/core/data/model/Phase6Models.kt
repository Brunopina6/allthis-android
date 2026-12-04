package com.allthis.core.data.model

import com.allthis.core.database.entity.FamilyEventLinkEntity
import com.allthis.core.database.entity.FamilyMemberEntity
import com.allthis.core.database.entity.HealthAppointmentEntity
import com.allthis.core.database.entity.HealthMedEntity
import com.allthis.core.database.entity.HealthRecordEntity
import com.allthis.core.database.entity.HomeItemEntity
import com.allthis.core.database.entity.HomeLogEntity
import com.allthis.core.database.entity.HomeMaintenanceEntity
import com.allthis.core.database.entity.OrderEntity
import com.allthis.core.organize.Deadline
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.DoseTimes
import com.allthis.core.organize.FamilyDates
import com.allthis.core.organize.FamilyRelation
import com.allthis.core.organize.HealthRecordKind
import com.allthis.core.organize.HomeCategory
import com.allthis.core.organize.HomeMaintenance
import com.allthis.core.organize.OrderStatus
import java.time.LocalDate
import java.time.LocalTime

// =====================================================================================================
// Fase 6: familia, salud, hogar e inventario, pedidos y garantías.
// =====================================================================================================

private fun day(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

// ---------------------------------------------------------------------------------------- familia

data class FamilyMember(
    val id: Long = 0,
    val name: String,
    val relation: FamilyRelation = FamilyRelation.OTHER,
    val birthDate: LocalDate? = null,
    val birthdayEventId: Long? = null,
    val phone: String = "",
    val email: String = "",
    val note: String = "",
    val colorKey: String = "sage",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    fun age(today: LocalDate): Int? = birthDate?.let { FamilyDates.age(it, today) }
    fun nextBirthday(today: LocalDate): LocalDate? = birthDate?.let { FamilyDates.nextBirthday(it, today) }
}

enum class FamilyEventKind(val label: String, val iconKey: String) {
    BIRTHDAY("Cumpleaños", "cake"),
    ANNIVERSARY("Aniversario", "heart"),
    APPOINTMENT("Cita", "family"),
    SCHOOL("Colegio y actividades", "school"),
    VACATION("Vacaciones", "beach"),
    OTHER("Otro", "event");

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER }
}

/** Acontecimiento familiar: un evento normal del calendario y de las cuentas atrás, marcado como familiar. */
data class FamilyEvent(val event: CountdownEvent, val memberId: Long?, val kind: FamilyEventKind)

fun FamilyMemberEntity.toModel() = FamilyMember(id, name, FamilyRelation.of(relation), day(birthDate), birthdayEventId, phone, email, note, colorKey, isDemo, createdAt, updatedAt)
fun FamilyMember.toEntity(created: Long, now: Long) = FamilyMemberEntity(id, name.trim(), relation.name, birthDate?.toString(), birthdayEventId, phone.trim(), email.trim(), note, colorKey, isDemo, created, now)
fun FamilyEventLinkEntity.kindModel() = FamilyEventKind.of(kind)

// ---------------------------------------------------------------------------------------- salud

data class Medication(
    val id: Long = 0,
    val name: String,
    val dose: String = "",
    val instructions: String = "",
    val times: List<LocalTime> = emptyList(),
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val notify: Boolean = true,
    val active: Boolean = true,
    val prescribedBy: String = "",
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val timesText: String get() = DoseTimes.format(times)
    fun isCurrent(today: LocalDate) = active && DoseTimes.isActive(startDate, endDate, today)
}

data class HealthAppointment(
    val id: Long = 0,
    val title: String,
    val professional: String = "",
    val place: String = "",
    val at: Long,
    /** Antelación del aviso en minutos; 0 = sin aviso. */
    val remindMinutesBefore: Int = 1440,
    val reminderTaskId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

data class HealthRecord(
    val id: Long = 0,
    val kind: HealthRecordKind = HealthRecordKind.OTHER,
    val title: String,
    val date: LocalDate? = null,
    val note: String = "",
    val documentId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

fun HealthMedEntity.toModel() = Medication(id, name, dose, instructions, DoseTimes.parse(times), day(startDate) ?: LocalDate.now(), day(endDate), notify, active, prescribedBy, note, isDemo, createdAt, updatedAt)
fun Medication.toEntity(created: Long, now: Long) = HealthMedEntity(id, name.trim(), dose.trim(), instructions, DoseTimes.format(times), startDate.toString(), endDate?.toString(), notify, active, prescribedBy.trim(), note, isDemo, created, now)
fun HealthAppointmentEntity.toModel() = HealthAppointment(id, title, professional, place, at, remindMinutesBefore, reminderTaskId, note, isDemo, createdAt, updatedAt)
fun HealthAppointment.toEntity(created: Long, now: Long) = HealthAppointmentEntity(id, title.trim(), professional.trim(), place.trim(), at, remindMinutesBefore, reminderTaskId, note, isDemo, created, now)
fun HealthRecordEntity.toModel() = HealthRecord(id, HealthRecordKind.of(kind), title, day(date), note, documentId, isDemo, createdAt, updatedAt)
fun HealthRecord.toEntity(created: Long, now: Long) = HealthRecordEntity(id, kind.name, title.trim(), date?.toString(), note, documentId, isDemo, created, now)

// ---------------------------------------------------------------------------------------- hogar

data class HomeItem(
    val id: Long = 0,
    val name: String,
    val category: HomeCategory = HomeCategory.OTHER,
    val room: String = "",
    val brand: String = "",
    val model: String = "",
    val serialNumber: String = "",
    val purchaseDate: LocalDate? = null,
    val priceCents: Long? = null,
    val store: String = "",
    val warrantyMonths: Int? = null,
    val warrantyTaskId: Long? = null,
    val documentId: Long? = null,
    val orderId: Long? = null,
    val note: String = "",
    val archived: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val warrantyEnd: LocalDate? get() = Deadlines.warrantyEnd(null, purchaseDate, warrantyMonths)
    val subtitle: String get() = listOf(brand, model).filter { it.isNotBlank() }.joinToString(" ")
}

data class HomeMaintenanceItem(
    val id: Long = 0,
    val itemId: Long? = null,
    val title: String,
    val templateKey: String? = null,
    val intervalMonths: Int = 12,
    val lastDone: LocalDate? = null,
    val nextDue: LocalDate,
    val reminderTaskId: Long? = null,
    val provider: String = "",
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val intervalText: String get() = HomeMaintenance.intervalText(intervalMonths)
}

enum class HomeLogKind(val label: String) {
    SERVICE("Revisión"), REPAIR("Reparación"), CLEANING("Limpieza"), OTHER("Otro");

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: OTHER }
}

data class HomeLog(
    val id: Long = 0,
    val itemId: Long? = null,
    val maintenanceId: Long? = null,
    val kind: HomeLogKind = HomeLogKind.SERVICE,
    val title: String,
    val date: LocalDate,
    val costCents: Long? = null,
    val provider: String = "",
    val transactionId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

fun HomeItemEntity.toModel() = HomeItem(id, name, HomeCategory.of(category), room, brand, model, serialNumber, day(purchaseDate), priceCents, store, warrantyMonths, warrantyTaskId, documentId, orderId, note, archived, isDemo, createdAt, updatedAt)
fun HomeItem.toEntity(created: Long, now: Long) = HomeItemEntity(id, name.trim(), category.name, room.trim(), brand.trim(), model.trim(), serialNumber.trim(), purchaseDate?.toString(), priceCents, store.trim(), warrantyMonths, warrantyTaskId, documentId, orderId, note, archived, isDemo, created, now)
fun HomeMaintenanceEntity.toModel() = HomeMaintenanceItem(id, itemId, title, templateKey, intervalMonths, day(lastDone), day(nextDue) ?: LocalDate.now(), reminderTaskId, provider, note, isDemo, createdAt, updatedAt)
fun HomeMaintenanceItem.toEntity(created: Long, now: Long) = HomeMaintenanceEntity(id, itemId, title.trim(), templateKey, intervalMonths, lastDone?.toString(), nextDue.toString(), reminderTaskId, provider.trim(), note, isDemo, created, now)
fun HomeLogEntity.toModel() = HomeLog(id, itemId, maintenanceId, HomeLogKind.of(kind), title, day(date) ?: LocalDate.now(), costCents, provider, transactionId, note, isDemo, createdAt, updatedAt)
fun HomeLog.toEntity(created: Long, now: Long) = HomeLogEntity(id, itemId, maintenanceId, kind.name, title.trim(), date.toString(), costCents, provider.trim(), transactionId, note, isDemo, created, now)

// ---------------------------------------------------------------------------------------- pedidos

data class Order(
    val id: Long = 0,
    val product: String,
    val store: String = "",
    val amountCents: Long? = null,
    val orderDate: LocalDate,
    val orderNumber: String = "",
    val trackingNumber: String = "",
    val carrier: String = "",
    val trackingUrl: String = "",
    val expectedDate: LocalDate? = null,
    val deliveredDate: LocalDate? = null,
    val status: OrderStatus = OrderStatus.ORDERED,
    val returnDays: Int? = Deadlines.DEFAULT_RETURN_DAYS,
    val warrantyMonths: Int? = Deadlines.DEFAULT_WARRANTY_MONTHS,
    val returnTaskId: Long? = null,
    val warrantyTaskId: Long? = null,
    val documentId: Long? = null,
    val transactionId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    /** Solo con la entrega registrada y si no se ha devuelto ni cancelado. */
    val returnDeadline: LocalDate? get() = if (status == OrderStatus.DELIVERED) Deadlines.returnDeadline(deliveredDate, returnDays) else null
    val warrantyEnd: LocalDate? get() = if (status in setOf(OrderStatus.RETURNED, OrderStatus.CANCELLED)) null else Deadlines.warrantyEnd(deliveredDate, orderDate, warrantyMonths)
}

fun OrderEntity.toModel() = Order(id, product, store, amountCents, day(orderDate) ?: LocalDate.now(), orderNumber, trackingNumber, carrier, trackingUrl, day(expectedDate), day(deliveredDate),
    OrderStatus.of(status), returnDays, warrantyMonths, returnTaskId, warrantyTaskId, documentId, transactionId, note, isDemo, createdAt, updatedAt)
fun Order.toEntity(created: Long, now: Long) = OrderEntity(id, product.trim(), store.trim(), amountCents, orderDate.toString(), orderNumber.trim(), trackingNumber.trim(), carrier.trim(), trackingUrl.trim(),
    expectedDate?.toString(), deliveredDate?.toString(), status.name, returnDays, warrantyMonths, returnTaskId, warrantyTaskId, null, documentId, transactionId, note, isDemo, created, now)

/** Una garantía vigente o reciente, venga de un pedido o del inventario del hogar. */
data class WarrantyEntry(val source: Source, val id: Long, val title: String, val store: String, val end: LocalDate, val deadline: Deadline) {
    enum class Source(val label: String) { ORDER("Pedido"), HOME("Hogar") }
}
