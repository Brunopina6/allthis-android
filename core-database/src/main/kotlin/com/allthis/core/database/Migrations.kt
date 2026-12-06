package com.allthis.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migraciones manuales y aditivas. Regla: nunca DROP de tablas con datos del usuario.
 * El SQL coincide con el esquema exportado en schemas/ (validado por MigrationTest).
 */
object Migrations {
    val M1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V2_SQL.forEach { db.execSQL(it) }
        }
    }

    val M2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `documents` ADD COLUMN `vault` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /**
     * v3 → v4: tablas nuevas de finanzas y trabajo (aditivo). El índice del buscador es un dato DERIVADO
     * (se reconstruye solo a partir de las tablas del usuario), así que se recrea con la columna nueva `kind`.
     */
    val M3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V4_SQL.forEach { db.execSQL(it) }
        }
    }

    /**
     * v5 (fase 5): lugares, garaje, movilidad y lista de la compra; columnas nuevas en tasks.
     * Las suscripciones y caducidades existentes se marcan con su módulo dueño para que su texto se oculte
     * si ese módulo está protegido (corrige avisos antiguos que mostraban detalles).
     */
    /** v6 (fase 6): familia, salud, hogar e inventario, pedidos y garantías. Solo crea tablas nuevas. */
    val M5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V6_SQL.forEach { db.execSQL(it) }
        }
    }

    /** v7 (ampliación A1): última vez, gestiones y rutinas; columnas de insistencia en tasks. Solo añade. */
    val M6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V7_SQL.forEach { db.execSQL(it) }
        }
    }

    val M7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V8_SQL.forEach { db.execSQL(it) }
        }
    }

    /** v9 (0.9.18): registros personales y ciclo menstrual. Solo tablas e índices nuevos; no se toca ningún dato. */
    val M8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V9_SQL.forEach { db.execSQL(it) }
        }
    }

    internal val V9_SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `life_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `parentId` INTEGER, `title` TEXT NOT NULL, `person` TEXT NOT NULL, `place` TEXT NOT NULL, `status` TEXT NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `amountCents` INTEGER, `direction` TEXT NOT NULL, `date` TEXT, `endDate` TEXT, `everyDays` INTEGER, `target` INTEGER, `progress` INTEGER, `unit` TEXT NOT NULL, `done` INTEGER NOT NULL, `doneAt` TEXT, `notify` INTEGER NOT NULL, `reminderTaskId` INTEGER, `sortOrder` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`parentId`) REFERENCES `life_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_life_records_kind` ON `life_records` (`kind`)",
        "CREATE INDEX IF NOT EXISTS `index_life_records_parentId` ON `life_records` (`parentId`)",
        "CREATE TABLE IF NOT EXISTS `life_record_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `recordId` INTEGER NOT NULL, `date` TEXT NOT NULL, `note` TEXT NOT NULL, `value` INTEGER, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`recordId`) REFERENCES `life_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_life_record_logs_recordId` ON `life_record_logs` (`recordId`)",
        "CREATE INDEX IF NOT EXISTS `index_life_record_logs_recordId_date` ON `life_record_logs` (`recordId`, `date`)",
        "CREATE TABLE IF NOT EXISTS `cycle_days` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, `flow` TEXT NOT NULL, `symptoms` TEXT NOT NULL, `mood` TEXT NOT NULL, `sex` INTEGER NOT NULL, `protection` TEXT NOT NULL, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_cycle_days_date` ON `cycle_days` (`date`)",
    )

    /** v8 (A2): solo tablas nuevas; no se toca ningún dato existente. */
    internal val V8_SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `qr_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `raw` TEXT NOT NULL, `kind` TEXT NOT NULL, `format` TEXT NOT NULL, `source` TEXT NOT NULL, `favorite` INTEGER NOT NULL, `label` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_qr_history_createdAt` ON `qr_history` (`createdAt`)",
        "CREATE INDEX IF NOT EXISTS `index_qr_history_favorite` ON `qr_history` (`favorite`)",
        "CREATE TABLE IF NOT EXISTS `tool_timers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `label` TEXT NOT NULL, `kind` TEXT NOT NULL, `durationSec` INTEGER NOT NULL, `state` TEXT NOT NULL, `endsAt` INTEGER, `remainingSec` INTEGER, `phase` TEXT NOT NULL, `round` INTEGER NOT NULL, `workMin` INTEGER NOT NULL, `breakMin` INTEGER NOT NULL, `longBreakMin` INTEGER NOT NULL, `rounds` INTEGER NOT NULL, `taskId` INTEGER, `sortOrder` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
    )

    internal val V7_SQL = listOf(
        "ALTER TABLE `tasks` ADD COLUMN `nagMinutes` INTEGER",
        "ALTER TABLE `tasks` ADD COLUMN `nagMax` INTEGER NOT NULL DEFAULT 12",
        "ALTER TABLE `tasks` ADD COLUMN `nagEscalate` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `tasks` ADD COLUMN `nagCount` INTEGER NOT NULL DEFAULT 0",
        "ALTER TABLE `tasks` ADD COLUMN `nagPaused` INTEGER NOT NULL DEFAULT 0",
        "CREATE TABLE IF NOT EXISTS `last_time_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `category` TEXT NOT NULL, `every` TEXT, `notify` INTEGER NOT NULL, `reminderTaskId` INTEGER, `lastDone` TEXT, `note` TEXT NOT NULL, `archived` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_last_time_items_archived` ON `last_time_items` (`archived`)",
        "CREATE TABLE IF NOT EXISTS `last_time_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `itemId` INTEGER NOT NULL, `date` TEXT NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`itemId`) REFERENCES `last_time_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_last_time_logs_itemId` ON `last_time_logs` (`itemId`)",
        "CREATE TABLE IF NOT EXISTS `errands` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `status` TEXT NOT NULL, `priority` TEXT NOT NULL, `organism` TEXT NOT NULL, `fileNumber` TEXT NOT NULL, `contact` TEXT NOT NULL, `startDate` TEXT, `deadline` TEXT, `nextAction` TEXT NOT NULL, `nextActionDate` TEXT, `waitingSince` TEXT, `responseDays` INTEGER, `documentIds` TEXT NOT NULL, `note` TEXT NOT NULL, `deadlineTaskId` INTEGER, `nextActionTaskId` INTEGER, `noResponseTaskId` INTEGER, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_errands_status` ON `errands` (`status`)",
        "CREATE TABLE IF NOT EXISTS `errand_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `errandId` INTEGER NOT NULL, `at` INTEGER NOT NULL, `text` TEXT NOT NULL, FOREIGN KEY(`errandId`) REFERENCES `errands`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_errand_logs_errandId` ON `errand_logs` (`errandId`)",
        "CREATE TABLE IF NOT EXISTS `routines` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `days` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `notify` INTEGER NOT NULL, `persistMinutes` INTEGER, `active` INTEGER NOT NULL, `taskId` INTEGER, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `routine_steps` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `routineId` INTEGER NOT NULL, `title` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, FOREIGN KEY(`routineId`) REFERENCES `routines`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_routine_steps_routineId` ON `routine_steps` (`routineId`)",
        "CREATE TABLE IF NOT EXISTS `routine_runs` (`routineId` INTEGER NOT NULL, `date` TEXT NOT NULL, `doneSteps` TEXT NOT NULL, `completedAt` INTEGER, PRIMARY KEY(`routineId`, `date`), FOREIGN KEY(`routineId`) REFERENCES `routines`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    )

    internal val V6_SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `family_members` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `relation` TEXT NOT NULL, `birthDate` TEXT, `birthdayEventId` INTEGER, `phone` TEXT NOT NULL, `email` TEXT NOT NULL, `note` TEXT NOT NULL, `colorKey` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `family_event_links` (`eventId` INTEGER NOT NULL, `memberId` INTEGER, `kind` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`eventId`))",
        "CREATE INDEX IF NOT EXISTS `index_family_event_links_memberId` ON `family_event_links` (`memberId`)",
        "CREATE TABLE IF NOT EXISTS `health_meds` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `dose` TEXT NOT NULL, `instructions` TEXT NOT NULL, `times` TEXT NOT NULL, `startDate` TEXT NOT NULL, `endDate` TEXT, `notify` INTEGER NOT NULL, `active` INTEGER NOT NULL, `prescribedBy` TEXT NOT NULL, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_health_meds_active` ON `health_meds` (`active`)",
        "CREATE TABLE IF NOT EXISTS `health_dose_tasks` (`medId` INTEGER NOT NULL, `dueAt` INTEGER NOT NULL, `taskId` INTEGER NOT NULL, PRIMARY KEY(`medId`, `dueAt`), FOREIGN KEY(`medId`) REFERENCES `health_meds`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_health_dose_tasks_taskId` ON `health_dose_tasks` (`taskId`)",
        "CREATE TABLE IF NOT EXISTS `health_appointments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `professional` TEXT NOT NULL, `place` TEXT NOT NULL, `at` INTEGER NOT NULL, `remindMinutesBefore` INTEGER NOT NULL, `reminderTaskId` INTEGER, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_health_appointments_at` ON `health_appointments` (`at`)",
        "CREATE TABLE IF NOT EXISTS `health_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `date` TEXT, `note` TEXT NOT NULL, `documentId` INTEGER, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_health_records_date` ON `health_records` (`date`)",
        "CREATE TABLE IF NOT EXISTS `home_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `room` TEXT NOT NULL, `brand` TEXT NOT NULL, `model` TEXT NOT NULL, `serialNumber` TEXT NOT NULL, `purchaseDate` TEXT, `priceCents` INTEGER, `store` TEXT NOT NULL, `warrantyMonths` INTEGER, `warrantyTaskId` INTEGER, `documentId` INTEGER, `orderId` INTEGER, `note` TEXT NOT NULL, `archived` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_home_items_category` ON `home_items` (`category`)",
        "CREATE INDEX IF NOT EXISTS `index_home_items_archived` ON `home_items` (`archived`)",
        "CREATE TABLE IF NOT EXISTS `home_maintenance` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `itemId` INTEGER, `title` TEXT NOT NULL, `templateKey` TEXT, `intervalMonths` INTEGER NOT NULL, `lastDone` TEXT, `nextDue` TEXT NOT NULL, `reminderTaskId` INTEGER, `provider` TEXT NOT NULL, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_home_maintenance_itemId` ON `home_maintenance` (`itemId`)",
        "CREATE INDEX IF NOT EXISTS `index_home_maintenance_nextDue` ON `home_maintenance` (`nextDue`)",
        "CREATE TABLE IF NOT EXISTS `home_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `itemId` INTEGER, `maintenanceId` INTEGER, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `date` TEXT NOT NULL, `costCents` INTEGER, `provider` TEXT NOT NULL, `transactionId` INTEGER, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_home_logs_itemId` ON `home_logs` (`itemId`)",
        "CREATE INDEX IF NOT EXISTS `index_home_logs_maintenanceId` ON `home_logs` (`maintenanceId`)",
        "CREATE INDEX IF NOT EXISTS `index_home_logs_date` ON `home_logs` (`date`)",
        "CREATE TABLE IF NOT EXISTS `orders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `product` TEXT NOT NULL, `store` TEXT NOT NULL, `amountCents` INTEGER, `orderDate` TEXT NOT NULL, `orderNumber` TEXT NOT NULL, `trackingNumber` TEXT NOT NULL, `carrier` TEXT NOT NULL, `trackingUrl` TEXT NOT NULL, `expectedDate` TEXT, `deliveredDate` TEXT, `status` TEXT NOT NULL, `returnDays` INTEGER, `warrantyMonths` INTEGER, `returnTaskId` INTEGER, `warrantyTaskId` INTEGER, `deliveryTaskId` INTEGER, `documentId` INTEGER, `transactionId` INTEGER, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_orders_status` ON `orders` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_orders_orderDate` ON `orders` (`orderDate`)",
    )

    val M4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            V5_SQL.forEach { db.execSQL(it) }
        }
    }

    internal val V5_SQL = listOf(
        "CREATE TABLE IF NOT EXISTS `places` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `radiusMeters` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_places_kind` ON `places` (`kind`)",
        "CREATE TABLE IF NOT EXISTS `vehicles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `make` TEXT NOT NULL, `model` TEXT NOT NULL, `plate` TEXT NOT NULL, `energy` TEXT NOT NULL, `fuelProduct` TEXT, `consumptionMilli` INTEGER, `electricConsumptionMilli` INTEGER, `tankMilli` INTEGER, `batteryMilli` INTEGER, `registeredOn` TEXT, `odometerKm` INTEGER, `itvDue` TEXT, `itvTaskId` INTEGER, `insurer` TEXT NOT NULL, `policyNumber` TEXT NOT NULL, `insuranceRenewal` TEXT, `insuranceCents` INTEGER, `insuranceTaskId` INTEGER, `note` TEXT NOT NULL, `archived` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `vehicle_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `date` TEXT NOT NULL, `odometerKm` INTEGER, `quantityMilli` INTEGER, `unitPriceMilli` INTEGER, `amountCents` INTEGER, `fullTank` INTEGER NOT NULL, `placeName` TEXT NOT NULL, `stationId` TEXT, `transactionId` INTEGER, `nextDate` TEXT, `nextKm` INTEGER, `reminderTaskId` INTEGER, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_vehicle_logs_vehicleId` ON `vehicle_logs` (`vehicleId`)",
        "CREATE INDEX IF NOT EXISTS `index_vehicle_logs_date` ON `vehicle_logs` (`date`)",
        "CREATE INDEX IF NOT EXISTS `index_vehicle_logs_kind` ON `vehicle_logs` (`kind`)",
        "CREATE TABLE IF NOT EXISTS `mob_favorites` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `externalId` TEXT NOT NULL, `name` TEXT NOT NULL, `address` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_mob_favorites_kind_externalId` ON `mob_favorites` (`kind`, `externalId`)",
        "CREATE TABLE IF NOT EXISTS `mob_prices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `externalId` TEXT NOT NULL, `product` TEXT NOT NULL, `priceMilli` INTEGER NOT NULL, `observedOn` TEXT NOT NULL, `source` TEXT NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_mob_prices_kind_externalId_product_observedOn_source` ON `mob_prices` (`kind`, `externalId`, `product`, `observedOn`, `source`)",
        "CREATE INDEX IF NOT EXISTS `index_mob_prices_observedOn` ON `mob_prices` (`observedOn`)",
        "CREATE TABLE IF NOT EXISTS `shopping_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `productKey` TEXT NOT NULL, `quantity` TEXT NOT NULL, `category` TEXT NOT NULL, `note` TEXT NOT NULL, `purchased` INTEGER NOT NULL, `purchasedAt` INTEGER, `archived` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_shopping_items_purchased` ON `shopping_items` (`purchased`)",
        "CREATE INDEX IF NOT EXISTS `index_shopping_items_productKey` ON `shopping_items` (`productKey`)",
        "CREATE INDEX IF NOT EXISTS `index_shopping_items_archived` ON `shopping_items` (`archived`)",
        "ALTER TABLE `tasks` ADD COLUMN `ownerModule` TEXT",
        "ALTER TABLE `tasks` ADD COLUMN `placeId` INTEGER",
        "ALTER TABLE `tasks` ADD COLUMN `placeTrigger` TEXT",
        "ALTER TABLE `tasks` ADD COLUMN `placeFiredAt` INTEGER",
        "UPDATE tasks SET ownerModule = 'finances' WHERE id IN (SELECT reminderTaskId FROM fin_subscriptions WHERE reminderTaskId IS NOT NULL)",
        "UPDATE tasks SET ownerModule = 'documents' WHERE id IN (SELECT reminderTaskId FROM documents WHERE reminderTaskId IS NOT NULL)",
    )

    internal val V4_SQL = listOf(
        "DROP TABLE IF EXISTS `search_index`",
        "CREATE VIRTUAL TABLE IF NOT EXISTS `search_index` USING FTS4(`type` TEXT NOT NULL, `refId` INTEGER NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `content` TEXT NOT NULL, `dateAt` INTEGER, `colorKey` TEXT, `kind` TEXT, notindexed=`type`, notindexed=`refId`, notindexed=`dateAt`, notindexed=`colorKey`, notindexed=`subtitle`, notindexed=`kind`)",
        "CREATE TABLE IF NOT EXISTS `fin_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, `name` TEXT NOT NULL, `parentKey` TEXT, `income` INTEGER NOT NULL, `colorKey` TEXT NOT NULL, `iconKey` TEXT NOT NULL, `builtin` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_fin_categories_key` ON `fin_categories` (`key`)",
        "CREATE TABLE IF NOT EXISTS `fin_transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `amountCents` INTEGER NOT NULL, `currency` TEXT NOT NULL, `type` TEXT NOT NULL, `status` TEXT NOT NULL, `merchant` TEXT NOT NULL, `merchantKey` TEXT NOT NULL, `categoryKey` TEXT NOT NULL, `categoryAuto` INTEGER NOT NULL, `note` TEXT NOT NULL, `occurredAt` INTEGER NOT NULL, `source` TEXT NOT NULL, `sourceApp` TEXT, `fingerprint` TEXT, `cardLast4` TEXT, `receiptId` INTEGER, `subscriptionId` INTEGER, `loanId` INTEGER, `duplicateOfId` INTEGER, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_occurredAt` ON `fin_transactions` (`occurredAt`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_categoryKey` ON `fin_transactions` (`categoryKey`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_merchantKey` ON `fin_transactions` (`merchantKey`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_status` ON `fin_transactions` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_fingerprint` ON `fin_transactions` (`fingerprint`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_receiptId` ON `fin_transactions` (`receiptId`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_transactions_subscriptionId` ON `fin_transactions` (`subscriptionId`)",
        "CREATE TABLE IF NOT EXISTS `fin_merchant_rules` (`merchantKey` TEXT NOT NULL, `categoryKey` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`merchantKey`))",
        "CREATE TABLE IF NOT EXISTS `fin_budgets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryKey` TEXT, `limitCents` INTEGER NOT NULL, `thresholds` TEXT NOT NULL, `alertPeriod` TEXT, `alertLevel` INTEGER NOT NULL, `active` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_fin_budgets_categoryKey` ON `fin_budgets` (`categoryKey`)",
        "CREATE TABLE IF NOT EXISTS `fin_receipts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `merchant` TEXT NOT NULL, `merchantKey` TEXT NOT NULL, `occurredAt` INTEGER NOT NULL, `totalCents` INTEGER NOT NULL, `currency` TEXT NOT NULL, `transactionId` INTEGER, `documentId` INTEGER, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_fin_receipts_occurredAt` ON `fin_receipts` (`occurredAt`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_receipts_transactionId` ON `fin_receipts` (`transactionId`)",
        "CREATE TABLE IF NOT EXISTS `fin_receipt_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `receiptId` INTEGER NOT NULL, `name` TEXT NOT NULL, `productKey` TEXT NOT NULL, `quantityMilli` INTEGER NOT NULL, `unit` TEXT NOT NULL, `unitPriceCents` INTEGER, `totalCents` INTEGER NOT NULL, `discountCents` INTEGER NOT NULL, FOREIGN KEY(`receiptId`) REFERENCES `fin_receipts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_fin_receipt_items_receiptId` ON `fin_receipt_items` (`receiptId`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_receipt_items_productKey` ON `fin_receipt_items` (`productKey`)",
        "CREATE TABLE IF NOT EXISTS `fin_subscriptions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `amountCents` INTEGER NOT NULL, `currency` TEXT NOT NULL, `period` TEXT NOT NULL, `nextCharge` TEXT, `trialEnds` TEXT, `status` TEXT NOT NULL, `categoryKey` TEXT NOT NULL, `merchantKey` TEXT NOT NULL, `remindDaysBefore` INTEGER, `reminderTaskId` INTEGER, `startedOn` TEXT, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_fin_subscriptions_status` ON `fin_subscriptions` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_fin_subscriptions_merchantKey` ON `fin_subscriptions` (`merchantKey`)",
        "CREATE TABLE IF NOT EXISTS `fin_subscription_prices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subscriptionId` INTEGER NOT NULL, `amountCents` INTEGER NOT NULL, `since` TEXT NOT NULL, FOREIGN KEY(`subscriptionId`) REFERENCES `fin_subscriptions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_fin_subscription_prices_subscriptionId` ON `fin_subscription_prices` (`subscriptionId`)",
        "CREATE TABLE IF NOT EXISTS `fin_loans` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `lender` TEXT NOT NULL, `principalCents` INTEGER NOT NULL, `ratePpm` INTEGER NOT NULL, `rateType` TEXT NOT NULL, `termMonths` INTEGER NOT NULL, `firstPayment` TEXT NOT NULL, `openingFeeCents` INTEGER NOT NULL, `note` TEXT NOT NULL, `active` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `fin_loan_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `loanId` INTEGER NOT NULL, `date` TEXT NOT NULL, `kind` TEXT NOT NULL, `amountCents` INTEGER NOT NULL, `newRatePpm` INTEGER, `strategy` TEXT NOT NULL, `note` TEXT NOT NULL, FOREIGN KEY(`loanId`) REFERENCES `fin_loans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_fin_loan_events_loanId` ON `fin_loan_events` (`loanId`)",
        "CREATE TABLE IF NOT EXISTS `work_jobs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `company` TEXT NOT NULL, `position` TEXT NOT NULL, `weeklyMinutes` INTEGER NOT NULL, `hourlyRateCents` INTEGER, `overtimeRateCents` INTEGER, `nightRateCents` INTEGER, `holidayRateCents` INTEGER, `extraPayMonths` TEXT NOT NULL, `active` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `work_shift_types` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `name` TEXT NOT NULL, `startMinute` INTEGER NOT NULL, `endMinute` INTEGER NOT NULL, `breakMinutes` INTEGER NOT NULL, `colorKey` TEXT NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_work_shift_types_jobId` ON `work_shift_types` (`jobId`)",
        "CREATE TABLE IF NOT EXISTS `work_days` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `date` TEXT NOT NULL, `kind` TEXT NOT NULL, `shiftTypeId` INTEGER, `startMinute` INTEGER, `endMinute` INTEGER, `breakMinutes` INTEGER NOT NULL, `note` TEXT NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_work_days_jobId_date` ON `work_days` (`jobId`, `date`)",
        "CREATE TABLE IF NOT EXISTS `work_overtime` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `date` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `kind` TEXT NOT NULL, `rateCentsOverride` INTEGER, `compensation` TEXT NOT NULL, `settled` INTEGER NOT NULL, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_work_overtime_jobId` ON `work_overtime` (`jobId`)",
        "CREATE INDEX IF NOT EXISTS `index_work_overtime_date` ON `work_overtime` (`date`)",
        "CREATE TABLE IF NOT EXISTS `work_payslips` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER, `year` INTEGER NOT NULL, `month` INTEGER NOT NULL, `kind` TEXT NOT NULL, `company` TEXT NOT NULL, `grossCents` INTEGER, `netCents` INTEGER, `baseCents` INTEGER, `complementsCents` INTEGER, `overtimeCents` INTEGER, `deductionsCents` INTEGER, `irpfCents` INTEGER, `socialSecurityCents` INTEGER, `documentId` INTEGER, `note` TEXT NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_work_payslips_jobId` ON `work_payslips` (`jobId`)",
        "CREATE INDEX IF NOT EXISTS `index_work_payslips_year_month` ON `work_payslips` (`year`, `month`)",
        "CREATE TABLE IF NOT EXISTS `work_absences` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER, `startDate` TEXT NOT NULL, `endDate` TEXT NOT NULL, `startMinute` INTEGER, `endMinute` INTEGER, `reason` TEXT NOT NULL, `customReason` TEXT NOT NULL, `notes` TEXT NOT NULL, `documentId` INTEGER, `justification` TEXT NOT NULL, `sensitive` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_work_absences_startDate` ON `work_absences` (`startDate`)",
    )

    internal val V2_SQL = listOf(
        "ALTER TABLE `notes` ADD COLUMN `folder` TEXT NOT NULL DEFAULT ''",
        "CREATE TABLE IF NOT EXISTS `stored_files` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sha256` TEXT NOT NULL, `relativePath` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `originalName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_stored_files_sha256` ON `stored_files` (`sha256`)",
        "CREATE TABLE IF NOT EXISTS `documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `category` TEXT NOT NULL, `tags` TEXT NOT NULL, `kind` TEXT NOT NULL, `fileId` INTEGER, `linkUrl` TEXT, `ocrText` TEXT NOT NULL, `ocrState` TEXT NOT NULL, `expiresAt` INTEGER, `remindDaysBefore` INTEGER, `reminderTaskId` INTEGER, `linkedEventId` INTEGER, `inInbox` INTEGER NOT NULL, `favorite` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_documents_category` ON `documents` (`category`)",
        "CREATE INDEX IF NOT EXISTS `index_documents_inInbox` ON `documents` (`inInbox`)",
        "CREATE INDEX IF NOT EXISTS `index_documents_expiresAt` ON `documents` (`expiresAt`)",
        "CREATE INDEX IF NOT EXISTS `index_documents_fileId` ON `documents` (`fileId`)",
        "CREATE TABLE IF NOT EXISTS `inbox_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, `kind` TEXT NOT NULL, `status` TEXT NOT NULL, `organizedType` TEXT, `organizedId` INTEGER, `isDemo` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_inbox_items_status` ON `inbox_items` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_inbox_items_createdAt` ON `inbox_items` (`createdAt`)",
        "CREATE VIRTUAL TABLE IF NOT EXISTS `search_index` USING FTS4(`type` TEXT NOT NULL, `refId` INTEGER NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT NOT NULL, `content` TEXT NOT NULL, `dateAt` INTEGER, `colorKey` TEXT, notindexed=`type`, notindexed=`refId`, notindexed=`dateAt`, notindexed=`colorKey`, notindexed=`subtitle`)",
        "CREATE TABLE IF NOT EXISTS `search_history` (`query` TEXT NOT NULL, `usedAt` INTEGER NOT NULL, PRIMARY KEY(`query`))",
    )
}
