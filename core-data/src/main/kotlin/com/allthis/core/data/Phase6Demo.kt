package com.allthis.core.data

import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.FamilyEventKind
import com.allthis.core.data.model.FamilyMember
import com.allthis.core.data.model.HealthAppointment
import com.allthis.core.data.model.HealthRecord
import com.allthis.core.data.model.HomeItem
import com.allthis.core.data.model.HomeMaintenanceItem
import com.allthis.core.data.model.Medication
import com.allthis.core.data.model.Order
import com.allthis.core.data.repository.FamilyRepository
import com.allthis.core.data.repository.HealthRepository
import com.allthis.core.data.repository.HomeRepository
import com.allthis.core.data.repository.OrderRepository
import com.allthis.core.database.dao.FamilyDao
import com.allthis.core.database.dao.HealthDao
import com.allthis.core.database.dao.HomeDao
import com.allthis.core.database.dao.OrderDao
import com.allthis.core.organize.FamilyRelation
import com.allthis.core.organize.HealthRecordKind
import com.allthis.core.organize.HomeCategory
import com.allthis.core.organize.HomeMaintenance
import com.allthis.core.organize.OrderStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Datos de EJEMPLO de la fase 6. Todo lleva isDemo y se elimina desde Ajustes.
 * La salud de ejemplo no genera avisos (sin tomas notificadas ni recordatorio de cita): nunca debe sonar algo ficticio.
 */
class Phase6Demo(
    private val family: FamilyRepository,
    private val health: HealthRepository,
    private val home: HomeRepository,
    private val orders: OrderRepository,
    private val familyDao: FamilyDao,
    private val healthDao: HealthDao,
    private val homeDao: HomeDao,
    private val orderDao: OrderDao,
) {
    suspend fun seed() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        if (familyDao.demoMemberIds().isEmpty()) {
            val kid = family.saveMember(FamilyMember(name = "Persona de ejemplo", relation = FamilyRelation.CHILD, birthDate = today.plusDays(20).minusYears(9), colorKey = "peach", isDemo = true))
            family.saveFamilyEvent(
                CountdownEvent(title = "Función del cole (ejemplo)", iconKey = FamilyEventKind.SCHOOL.iconKey, colorKey = "lavender", category = "Familia",
                    anchor = LocalDateTime.of(today.plusDays(12), LocalTime.of(17, 30)), zone = zone, startAt = 0, isDemo = true),
                listOf(EventAlert(offset = AlertOffset(1, OffsetUnit.DAYS, 20 * 60))), kid, FamilyEventKind.SCHOOL,
            )
        }
        if (healthDao.demoMedIds().isEmpty()) {
            health.saveMed(Medication(name = "Medicamento de ejemplo", dose = "1 comprimido", instructions = "Con el desayuno", times = listOf(LocalTime.of(8, 0)),
                startDate = today.minusDays(3), endDate = today.plusDays(4), notify = false, isDemo = true))
            health.saveAppointment(HealthAppointment(title = "Revisión de ejemplo", professional = "Centro de salud (ejemplo)",
                at = today.plusDays(9).atTime(10, 15).atZone(zone).toInstant().toEpochMilli(), remindMinutesBefore = 0, isDemo = true))
            health.saveRecord(HealthRecord(kind = HealthRecordKind.VACCINE, title = "Vacuna de ejemplo", date = today.minusMonths(5), isDemo = true))
        }
        if (homeDao.demoItemIds().isEmpty()) {
            val washer = home.saveItem(HomeItem(name = "Lavadora de ejemplo", category = HomeCategory.APPLIANCE, room = "Cocina", brand = "Marca Ejemplo", model = "LV-000",
                purchaseDate = today.minusMonths(30), priceCents = 39_900, store = "Tienda Ejemplo", warrantyMonths = 36, isDemo = true))
            val tpl = HomeMaintenance.template("smoke_test")!!
            home.saveMaintenance(HomeMaintenanceItem(title = tpl.title, templateKey = tpl.key, intervalMonths = tpl.months, lastDone = today.minusDays(20),
                nextDue = HomeMaintenance.next(today.minusDays(20), tpl.months, today), note = tpl.note, isDemo = true))
            home.saveMaintenance(HomeMaintenanceItem(itemId = washer, title = "Limpiar el filtro de la lavadora", intervalMonths = 3, lastDone = today.minusMonths(2),
                nextDue = HomeMaintenance.next(today.minusMonths(2), 3, today), isDemo = true))
        }
        if (orderDao.demoIds().isEmpty()) {
            orders.save(Order(product = "Auriculares de ejemplo", store = "Tienda en línea Ejemplo", amountCents = 4_999, orderDate = today.minusDays(6),
                orderNumber = "EJ-0001", status = OrderStatus.DELIVERED, deliveredDate = today.minusDays(4), isDemo = true), toFinance = false)
            orders.save(Order(product = "Funda de ejemplo", store = "Tienda en línea Ejemplo", amountCents = 1_290, orderDate = today.minusDays(1),
                carrier = "Transportista Ejemplo", status = OrderStatus.SHIPPED, expectedDate = today.plusDays(2), isDemo = true), toFinance = false)
        }
    }

    suspend fun removeDemo() {
        familyDao.demoLinkedEvents().forEach { family.deleteFamilyEvent(it) }
        familyDao.demoMemberIds().forEach { family.deleteMember(it) }
        healthDao.demoMedIds().forEach { health.deleteMed(it) }
        healthDao.demoAppointmentIds().forEach { health.deleteAppointment(it) }
        healthDao.deleteDemoRecords()
        homeDao.demoItemIds().forEach { home.deleteItem(it) }
        homeDao.demoMaintenanceIds().forEach { home.deleteMaintenance(it) }
        homeDao.deleteDemoLogs()
        orderDao.demoIds().forEach { orders.delete(it) }
    }
}
