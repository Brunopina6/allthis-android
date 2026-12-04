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
