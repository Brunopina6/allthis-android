package com.allthis.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ---------------- Fase 6 (esquema v6): familia, salud, hogar e inventario, pedidos y garantías ----------------
// Fechas como texto ISO (2026-12-04); instantes en milisegundos; dinero en céntimos.
// Los recordatorios son tareas del nodo de recordatorios con dueño (ownerModule): se ocultan si el módulo está bloqueado.

/** Persona de la familia o del entorno cercano. Su cumpleaños es una cuenta atrás anual enlazada (birthdayEventId). */
@Entity(tableName = "family_members")
data class FamilyMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Clave de core-organize FamilyRelation. */
    val relation: String = "OTHER",
    val birthDate: String? = null,
    val birthdayEventId: Long? = null,
    val phone: String = "",
    val email: String = "",
    val note: String = "",
    val colorKey: String = "sage",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Enlace entre un acontecimiento del calendario (events) y la familia: aniversario, cita, cole, vacaciones… */
@Entity(tableName = "family_event_links", primaryKeys = ["eventId"], indices = [Index("memberId")])
data class FamilyEventLinkEntity(
    val eventId: Long,
    val memberId: Long? = null,
    /** ANNIVERSARY | APPOINTMENT | SCHOOL | VACATION | OTHER */
    val kind: String = "OTHER",
    val isDemo: Boolean = false,
    val createdAt: Long,
)

/** Medicamento o tratamiento. AllThis solo recuerda las tomas: nunca calcula ni cambia dosis. */
@Entity(tableName = "health_meds", indices = [Index("active")])
data class HealthMedEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val dose: String = "",
    val instructions: String = "",
    /** Horas de toma «08:00,20:00». */
    val times: String = "",
    val startDate: String,
    val endDate: String? = null,
    val notify: Boolean = true,
    val active: Boolean = true,
    val prescribedBy: String = "",
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Avisos de toma generados para los próximos días (se renuevan solos). */
@Entity(
    tableName = "health_dose_tasks",
    primaryKeys = ["medId", "dueAt"],
    foreignKeys = [ForeignKey(entity = HealthMedEntity::class, parentColumns = ["id"], childColumns = ["medId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId")],
)
data class HealthDoseTaskEntity(
    val medId: Long,
    val dueAt: Long,
    val taskId: Long,
)

@Entity(tableName = "health_appointments", indices = [Index("at")])
data class HealthAppointmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val professional: String = "",
    val place: String = "",
    val at: Long,
    val remindMinutesBefore: Int = 1440,
    val reminderTaskId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Historial: informes, análisis, vacunas, alergias… con documento opcional en Archivos. */
@Entity(tableName = "health_records", indices = [Index("date")])
data class HealthRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Clave de core-organize HealthRecordKind. */
    val kind: String = "OTHER",
    val title: String,
    val date: String? = null,
    val note: String = "",
    val documentId: Long? = null,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Objeto del inventario del hogar. */
@Entity(tableName = "home_items", indices = [Index("category"), Index("archived")])
data class HomeItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Clave de core-organize HomeCategory. */
    val category: String = "OTHER",
    val room: String = "",
    val brand: String = "",
    val model: String = "",
    val serialNumber: String = "",
    val purchaseDate: String? = null,
    val priceCents: Long? = null,
    val store: String = "",
    val warrantyMonths: Int? = null,
    val warrantyTaskId: Long? = null,
    /** Factura, manual o foto en Archivos. */
    val documentId: Long? = null,
    val orderId: Long? = null,
    val note: String = "",
    val archived: Boolean = false,
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Mantenimiento periódico (caldera, filtros, detectores…), opcionalmente ligado a un objeto. */
@Entity(tableName = "home_maintenance", indices = [Index("itemId"), Index("nextDue")])
data class HomeMaintenanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long? = null,
    val title: String,
    val templateKey: String? = null,
    val intervalMonths: Int = 12,
    val lastDone: String? = null,
    val nextDue: String,
    val reminderTaskId: Long? = null,
    val provider: String = "",
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Historial del hogar: reparaciones, revisiones y servicios técnicos. */
@Entity(tableName = "home_logs", indices = [Index("itemId"), Index("maintenanceId"), Index("date")])
data class HomeLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long? = null,
    val maintenanceId: Long? = null,
    /** SERVICE | REPAIR | CLEANING | OTHER */
    val kind: String = "SERVICE",
    val title: String,
    val date: String,
    val costCents: Long? = null,
    val provider: String = "",
    val transactionId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Pedido o compra con plazo de devolución y garantía. El seguimiento es manual (sin servicio gratuito compatible). */
@Entity(tableName = "orders", indices = [Index("status"), Index("orderDate")])
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val product: String,
    val store: String = "",
    val amountCents: Long? = null,
    val orderDate: String,
    val orderNumber: String = "",
    val trackingNumber: String = "",
    val carrier: String = "",
    val trackingUrl: String = "",
    val expectedDate: String? = null,
    val deliveredDate: String? = null,
    /** Clave de core-organize OrderStatus. */
    val status: String = "ORDERED",
    val returnDays: Int? = 14,
    val warrantyMonths: Int? = 36,
    val returnTaskId: Long? = null,
    val warrantyTaskId: Long? = null,
    val deliveryTaskId: Long? = null,
    val documentId: Long? = null,
    val transactionId: Long? = null,
    val note: String = "",
    val isDemo: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
