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
