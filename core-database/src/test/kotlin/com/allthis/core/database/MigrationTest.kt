package com.allthis.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifica que actualizar de v1 a v2 conserva los datos del usuario y deja el esquema idéntico al esperado. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AllThisDatabase::class.java)

    @Test fun `v1 a v2 conserva eventos, tareas y notas`() {
        helper.createDatabase("mig.db", 1).apply {
            execSQL("INSERT INTO events (id,title,description,iconKey,colorKey,category,anchorLocal,zoneId,recurrenceType,recurrenceInterval,cycleIndex,startAt,targetAt,status,pinned,alarmsEnabled,showSeconds,isDemo,createdAt,updatedAt) VALUES (1,'Boda','','event','sage','','2027-06-01T12:00','Europe/Madrid','YEARLY',1,0,0,1,'ACTIVE',0,1,0,0,0,0)")
            execSQL("INSERT INTO tasks (id,title,notes,kind,hasTime,priority,notify,done,isDemo,createdAt,updatedAt) VALUES (1,'Pan','','TASK',0,0,0,0,0,0,0)")
            execSQL("INSERT INTO notes (id,title,body,colorKey,tags,pinned,favorite,isDemo,createdAt,updatedAt) VALUES (1,'Idea','texto','sage','',0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig.db", 2, true, Migrations.M1_2)
        db.query("SELECT title FROM events").use { it.moveToFirst(); assertEquals("Boda", it.getString(0)) }
        db.query("SELECT COUNT(*) FROM tasks").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT folder, body FROM notes").use { it.moveToFirst(); assertEquals("", it.getString(0)); assertEquals("texto", it.getString(1)) }
        db.query("SELECT COUNT(*) FROM documents").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.execSQL("INSERT INTO search_index (type,refId,title,subtitle,content) VALUES ('NOTE',1,'Idea','','idea texto')")
        db.query("SELECT refId FROM search_index WHERE search_index MATCH 'tex*'").use { assertEquals(1, it.count) }
    }

    @Test fun `v2 a v3 añade la bóveda sin tocar los documentos`() {
        helper.createDatabase("mig3.db", 2).apply {
            execSQL("INSERT INTO documents (id,title,description,category,tags,kind,ocrText,ocrState,inInbox,favorite,isDemo,createdAt,updatedAt) VALUES (1,'DNI','','ID','','FILE','texto','DONE',0,1,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig3.db", 3, true, Migrations.M2_3)
        db.query("SELECT title, vault, favorite FROM documents").use {
            it.moveToFirst(); assertEquals("DNI", it.getString(0)); assertEquals(0, it.getInt(1)); assertEquals(1, it.getInt(2))
        }
    }

    @Test fun `v1 a v3 en cadena`() {
        helper.createDatabase("mig13.db", 1).apply {
            execSQL("INSERT INTO notes (id,title,body,colorKey,tags,pinned,favorite,isDemo,createdAt,updatedAt) VALUES (1,'Idea','texto','sage','',0,0,0,0,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("mig13.db", 3, true, *AllThisDatabase.MIGRATIONS)
        db.query("SELECT body FROM notes").use { it.moveToFirst(); assertEquals("texto", it.getString(0)) }
    }
}
