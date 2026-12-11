package com.allthis.ios

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.DailyCopies
import com.allthis.ios.data.DailyCopy
import com.allthis.ios.data.DailyIndex
import com.allthis.ios.data.DataHeader
import com.allthis.ios.data.DataRescue
import com.allthis.ios.data.DataVersion
import com.allthis.ios.data.DiskEntry
import com.allthis.ios.data.FileProtection
import com.allthis.ios.data.Note
import com.allthis.ios.data.PlainExport
import com.allthis.ios.data.RescueKind
import com.allthis.ios.data.RescueSource
import com.allthis.ios.data.SharedTemp
import com.allthis.ios.data.Store
import com.allthis.ios.data.VaultItem
import com.allthis.ios.data.dailyCopiesPaused
import com.allthis.ios.data.previewRescue
import com.allthis.ios.data.recoverFrom
import com.allthis.ios.data.rescueSources
import com.allthis.ios.data.resumeDailyCopies
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Datos a salvo (hoja de ruta 0.14, puntos 5 y 6, 11-dic): versión de los datos antes de abrirlos, copias diarias del último archivo
 * bueno, «Recuperar datos», protección de archivos y «Exportar sin cifrar» (no cuenta como copia).
 */
class DatosSegurosTest {
    @get:Rule val rule = createComposeRule()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private lateinit var dir: File
    private val name = "datos-seguros.json"
    private val file get() = File(dir, name)
    private val today get() = com.allthis.ios.data.Format.today().toString()

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-datos-seguros").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        FileProtection.reset()
        BackupFiles.lastShared = null
    }

    private fun dataText(vararg titles: String, extra: (AppData) -> AppData = { it }): String =
        json.encodeToString(AppData.serializer(), extra(AppData(notes = titles.mapIndexed { i, t -> Note("n$i", t, "", createdAt = 1, updatedAt = 1) })))

    // ── Versión de los datos ──

    @Test fun cabeceraYSello() {
        val plain = dataText("Uno")
        assertEquals(DataHeader(1, 0), DataVersion.header(plain))
        val stamped = DataVersion.stamp(plain, 14)
        assertTrue(stamped.startsWith("{\"savedByBuild\":14,\"version\":1"))
        assertEquals(DataHeader(1, 14), DataVersion.header(stamped))
        // La versión 0.13 (que no conoce el sello) lo sigue leyendo igual.
        assertEquals(listOf("Uno"), json.decodeFromString(AppData.serializer(), stamped).notes.map { it.title })
        // Sin compilación conocida no se toca.
        assertEquals(plain, DataVersion.stamp(plain, 0))
        assertEquals(DataHeader(3, 0), DataVersion.header("{\"version\":3,\"notes\":[]}"))
        // Una palabra «version» en mitad de los datos no cuenta.
        assertEquals(DataHeader(1, 0), DataVersion.header("{\"themeKey\":\"sage\",\"version\":9}"))
    }

    @Test fun cuandoSonMasNuevos() {
        assertTrue(DataVersion.newer(DataHeader(1, 15), 14))
        assertFalse(DataVersion.newer(DataHeader(1, 14), 14))
        assertFalse(DataVersion.newer(DataHeader(1, 13), 14))
        assertFalse(DataVersion.newer(DataHeader(1, 15), 0), "si no se sabe la compilación de la app, solo cuenta el formato")
        assertTrue(DataVersion.newer(DataHeader(DataVersion.current + 1, 0), 14))
        val msg = DataVersion.newerMessage(DataHeader(1, 15), 14)
        assertTrue(msg.contains("más nueva") && msg.contains("la 15; esta es la 14") && msg.contains("No se ha borrado nada"))
    }

    @Test fun guardaConLaCompilacion() {
        Store(name, appBuild = 14).saveNote(null, "Hola", "")
        assertTrue(file.readText().startsWith("{\"savedByBuild\":14,"))
        assertEquals(listOf("Hola"), Store(name, appBuild = 14).data.value.notes.map { it.title })
        // Una versión más nueva lo abre con normalidad.
        val newer = Store(name, appBuild = 15)
        assertNull(newer.loadProblem)
        assertFalse(newer.isNewerData)
    }

    @Test fun datosDeUnaVersionMasNuevaNoSeSobrescriben() {
        val original = DataVersion.stamp(dataText("De la 0.15"), 15)
        file.writeText(original)
        val s = Store(name, appBuild = 14)
        assertTrue(s.isNewerData)
        assertTrue(s.loadProblem!!.contains("más nueva"))
        // Se enseñan, pero no se guarda nada encima ni se aparta como ilegible.
        assertEquals(listOf("De la 0.15"), s.data.value.notes.map { it.title })
        s.saveNote(null, "Escrita en la 0.14", "")
        assertEquals(original, file.readText())
        assertTrue(dir.listFiles()!!.none { it.name.contains(".ilegible-") })
        // Ni copia diaria (sigue siendo de otra versión).
        assertTrue(dir.listFiles()!!.none { it.name.contains(".diaria-") })
        // Recuperar está parado hasta decidir.
        assertTrue(s.recoverFrom(RescueSource("x", RescueKind.DAILY, 0)).startsWith("Primero decide"))
    }

    @Test fun datosMasNuevosQueNoSePuedenLeerTampocoSeTocan() {
        // Un campo cambiado de tipo en la versión nueva: esta no lo entiende, pero no lo aparta ni empieza de cero encima.
        val original = "{\"savedByBuild\":20,\"version\":1,\"notes\":\"otro formato\",\"tasks\":[]}"
        file.writeText(original)
        val s = Store(name, appBuild = 14)
        assertTrue(s.isNewerData)
        s.saveNote(null, "Nada", "")
        assertEquals(original, file.readText())
        assertTrue(dir.listFiles()!!.none { it.name.contains(".ilegible-") })
    }

    @Test fun usarLosDatosConEstaVersionGuardaCopiaAparte() {
        val original = DataVersion.stamp(dataText("De la 0.15"), 15)
        file.writeText(original)
        val s = Store(name, appBuild = 14)
        val msg = s.keepNewerAndContinue()
        assertTrue(msg.startsWith("Hecho"), msg)
        assertFalse(s.isNewerData)
        assertNull(s.loadProblem)
        val copy = dir.listFiles()!!.single { it.name.startsWith("$name.version-nueva-") }
        assertEquals(original, copy.readText())
        // Ahora guarda con la compilación de esta app y la nota sigue.
        assertTrue(file.readText().startsWith("{\"savedByBuild\":14,"))
        s.saveNote(null, "Ya en la 0.14", "")
        assertEquals(listOf("De la 0.15", "Ya en la 0.14"), Store(name, appBuild = 14).data.value.notes.map { it.title })
        // La copia aparte sale en «Recuperar datos».
        assertTrue(s.rescueSources().any { it.kind == RescueKind.NEWER })
    }

    // ── Copias diarias ──

    @Test fun huecoDeLaCopiaDiaria() {
        assertEquals(1, DailyCopies.slotFor(DailyIndex(), "2026-12-11"))
        val one = DailyIndex(listOf(DailyCopy(1, "2026-12-10", 1)))
        assertEquals(2, DailyCopies.slotFor(one, "2026-12-11"))
        assertNull(DailyCopies.slotFor(one, "2026-12-10"), "ya hay una de hoy")
        val full = DailyIndex(listOf(DailyCopy(1, "2026-12-09", 1), DailyCopy(2, "2026-12-07", 1), DailyCopy(3, "2026-12-08", 1)))
        assertEquals(2, DailyCopies.slotFor(full, "2026-12-11"), "la más vieja se reemplaza")
        assertNull(DailyCopies.slotFor(full.copy(paused = true), "2026-12-11"), "en pausa no se hacen")
        val next = DailyCopies.withCopy(full, DailyCopy(2, "2026-12-11", 5))
        assertEquals(listOf("2026-12-11", "2026-12-09", "2026-12-08"), next.copies.map { it.day })
        assertEquals(3, next.copies.size)
    }

    @Test fun copiaDiariaDelArchivoBueno() {
        val text = dataText("Buena")
        file.writeText(text)
        Store(name)
        val copy = File(dir, DailyCopies.copyName(name, 1))
        assertEquals(text, copy.readText())
        val index = assertNotNull(DailyCopies.readIndex(name))
        assertEquals(listOf(today), index.copies.map { it.day })
        // El mismo día no se hace otra (ni al guardar).
        Store(name).saveNote(null, "Otra", "")
        assertEquals(text, copy.readText())
        assertFalse(File(dir, DailyCopies.copyName(name, 2)).exists())
    }

    @Test fun conDatosIlegiblesLasCopiasBuenasNoSeReemplazan() {
        // Copias buenas de días anteriores.
        val good = dataText("Buena")
        File(dir, DailyCopies.copyName(name, 1)).writeText(good)
        File(dir, DailyCopies.indexName(name)).writeText(json.encodeToString(DailyIndex.serializer(), DailyIndex(listOf(DailyCopy(1, "2026-01-01", 1)))))
        file.writeText("{roto")
        val s = Store(name)
        assertTrue(s.loadProblem!!.contains("Recuperar datos"))
        assertTrue(s.dailyCopiesPaused())
        s.saveNote(null, "En la app vacía", "")
        // La app vacía no se copia encima de nada.
        assertEquals(good, File(dir, DailyCopies.copyName(name, 1)).readText())
        assertFalse(File(dir, DailyCopies.copyName(name, 2)).exists())
        // «No hace falta recuperar nada»: vuelven (al abrir la próxima vez).
        s.resumeDailyCopies()
        assertFalse(s.dailyCopiesPaused())
        Store(name)
        assertTrue(File(dir, DailyCopies.copyName(name, 2)).exists())
        assertEquals(good, File(dir, DailyCopies.copyName(name, 1)).readText())
    }

    // ── Recuperar datos ──

    @Test fun copiasDesdeLasQueRecuperar() {
        val names = listOf("$name.ilegible-200", "$name.diaria-1", "$name.diaria-9", "$name.version-nueva-300", "$name.antes-de-restaurar", "otro.json.diaria-2", "$name.diarias")
        val index = DailyIndex(listOf(DailyCopy(1, "2026-12-10", 100)))
        val s = DataRescue.sources(name, names, index)
        assertEquals(listOf(RescueKind.NEWER, RescueKind.UNREADABLE, RescueKind.DAILY), s.map { it.kind })
        assertEquals("2026-12-10", s.last().day)
        assertTrue(DataRescue.label(s[1]).startsWith("Datos que no se pudieron leer"))
        assertTrue(DataRescue.label(RescueSource("x", RescueKind.DAILY, 0, "2026-12-10")).startsWith("Copia diaria del 10"))
    }

    @Test fun leeLoQueSePuede() {
        assertTrue(DataRescue.salvage(dataText("A", "B"))!!.whole)
        assertNull(DataRescue.salvage("{roto"))
        assertNull(DataRescue.salvage("[1,2]"))
        val broken = "{\"version\":1,\"reminderHour\":\"no es un número\",\"notes\":[{\"id\":\"a\",\"title\":\"Sana\",\"body\":\"\",\"createdAt\":1,\"updatedAt\":1},\"basura\"]," +
            "\"tasks\":[{\"id\":\"t\",\"title\":\"Tarea\",\"createdAt\":1},{\"id\":\"sin-fecha-de-alta\",\"title\":\"Rota\"}],\"futuro\":{\"x\":1}}"
        val s = assertNotNull(DataRescue.salvage(broken))
        assertFalse(s.whole)
        assertEquals(listOf("Sana"), s.data.notes.map { it.title })
        assertEquals(listOf("Tarea"), s.data.tasks.map { it.title })
        assertEquals(9, s.data.reminderHour, "el apartado estropeado vuelve al valor de siempre")
        assertEquals(3, s.dropped)
    }

    @Test fun recuperarAnadeSinBorrarYSePuedeDeshacer() {
        val broken = "{\"version\":1,\"notes\":[{\"id\":\"a\",\"title\":\"Recuperada\",\"body\":\"\",\"createdAt\":1,\"updatedAt\":1},\"basura\"],\"reminderHour\":\"x\"}"
        file.writeText(broken)
        val s = Store(name)
        assertTrue(s.data.value.notes.isEmpty())
        s.saveNote(null, "Escrita después", "")
        val src = s.rescueSources().single { it.kind == RescueKind.UNREADABLE }
        val msg = s.recoverFrom(src)
        assertTrue(msg.startsWith("Recuperado de «Datos que no se pudieron leer"), msg)
        assertTrue(msg.contains("2 elementos estaban estropeados"), msg)
        assertEquals(setOf("Escrita después", "Recuperada"), s.data.value.notes.map { it.title }.toSet())
        // La copia sigue ahí, las copias diarias vuelven y se puede deshacer.
        assertTrue(File(dir, src.name).exists())
        assertFalse(s.dailyCopiesPaused())
        assertTrue(s.canUndoRestore())
        s.undoRestore()
        assertEquals(listOf("Escrita después"), s.data.value.notes.map { it.title })
    }

    @Test fun recuperarLaBovedaSoloSiEsLaMisma() {
        val copy = AppData(notes = listOf(Note("a", "Nota", "", createdAt = 1, updatedAt = 1)), vault = listOf(VaultItem("v1", "meta")), vaultCheck = "comprobacion")
        assertEquals(listOf("v1"), DataRescue.vaultMerge(AppData(), copy)!!.vault.map { it.id })
        assertEquals("comprobacion", DataRescue.vaultMerge(AppData(), copy)!!.vaultCheck)
        assertNull(DataRescue.vaultMerge(AppData(vaultCheck = "otra"), copy), "otra bóveda: no se mezcla")
        val same = AppData(vault = listOf(VaultItem("v0", "m")), vaultCheck = "comprobacion")
        assertEquals(listOf("v0", "v1"), DataRescue.vaultMerge(same, copy)!!.vault.map { it.id })
        assertNull(DataRescue.vaultMerge(same.copy(vault = same.vault + VaultItem("v1", "meta")), copy), "nada nuevo")
    }

    @Test fun recuperarUsaLoQueYaSeLeyoYNoSinPoderGuardar() {
        File(dir, DataRescue.unreadableName(name, 7)).writeText(dataText("Vista"))
        val s = Store(name)
        val src = s.rescueSources().single()
        val seen = s.previewRescue(src)!!
        assertTrue(seen.whole)
        // Lo que se enseñó es lo que se recupera, aunque la copia ya no se pueda abrir.
        File(dir, src.name).delete()
        assertTrue(s.recoverFrom(src, seen).startsWith("Recuperado"))
        assertEquals(listOf("Vista"), s.data.value.notes.map { it.title })
        // Datos de una versión más nueva (no se guarda nada): recuperar no cambia nada.
        val newer = "otro-$name"
        File(dir, newer).writeText(DataVersion.stamp(dataText("Nueva"), 99))
        File(dir, DataRescue.unreadableName(newer, 8)).writeText(dataText("Vieja"))
        val blocked = Store(newer, appBuild = 14)
        assertFalse(blocked.canSave)
        val msg = blocked.recoverFrom(blocked.rescueSources().first { it.kind == RescueKind.UNREADABLE })
        assertTrue(msg.endsWith("No se ha cambiado nada."), msg)
        assertEquals(listOf("Nueva"), blocked.data.value.notes.map { it.title })
    }

    @Test fun copiaSinDatosNoCambiaNada() {
        File(dir, DataRescue.unreadableName(name, 5)).writeText("{\"version\":1,\"themeKey\":\"terracotta\"}")
        val s = Store(name)
        val src = s.rescueSources().single()
        assertTrue(s.recoverFrom(src).contains("no tiene datos"))
        assertEquals("sage", s.data.value.themeKey)
    }

    // ── Protección de archivos y temporales ──

    @Test fun resumenDeLaProteccion() {
        assertNull(FileProtection.summary(emptyMap()).first)
        assertEquals(true, FileProtection.summary(mapOf(Store.FILE to true, "$name.diaria-1" to true)).first)
        val bad = FileProtection.summary(mapOf(Store.FILE to false, "allthis.json.diaria-2" to true))
        assertEquals(false, bad.first)
        assertTrue(bad.second.contains("el archivo de tus datos"))
        FileProtection.note(Store.FILE, false)
        assertEquals(mapOf(Store.FILE to false), FileProtection.state.value)
    }

    @Test fun temporalesQueSeQuitan() {
        val t = "/tmp/app"
        fun e(p: String) = DiskEntry(p, 1, 0)
        val all = listOf(
            e("$t/compartir-ABC/AllThis-iPhone-2026-12-11.json"), e("$t/boveda-XYZ/pasaporte.pdf"), e("$t/AllThis-iPhone-2026-12-01.json"),
            e("$t/contacto-foto.jpg"), e("$t/otra/compartir-1/a.json"), e("/otra/compartir-2/b.json"), e("$t/compartir-suelto.json"),
        )
        assertEquals(listOf(all[0].path, all[1].path, all[2].path), SharedTemp.leftovers(t, all))
        // En el disco: se quitan los de AllThis y sus carpetas; lo demás se queda.
        val tmp = File(AppDisk.temp()).apply { mkdirs() }
        File(tmp, "compartir-1").mkdirs(); File(tmp, "compartir-1/datos.json").writeText("x")
        File(tmp, "AllThis-iPhone-2026-12-01.json").writeText("x")
        File(tmp, "foto.jpg").writeText("x")
        assertEquals(2, SharedTemp.sweep())
        assertFalse(File(tmp, "compartir-1").exists())
        assertFalse(File(tmp, "AllThis-iPhone-2026-12-01.json").exists())
        assertTrue(File(tmp, "foto.jpg").exists())
    }

    @Test fun exportarSinCifrarNoCuentaComoCopia() {
        assertTrue(PlainExport.message.contains("No cuenta como copia de seguridad completa"))
        val store = Store(name).apply { saveNote(null, "Para exportar", "") }
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        fun scrollTo(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
        scrollTo("exportar-json"); rule.onNodeWithTag("exportar-json").performClick()
        scrollTo("exportar-json-si"); rule.onNodeWithTag("exportar-json-si").performClick()
        rule.waitUntil(5_000) { BackupFiles.lastShared != null }
        assertTrue(BackupFiles.lastShared!!.first.startsWith("AllThis-iPhone-"))
        assertTrue(BackupFiles.lastShared!!.second.contains("Para exportar"))
        rule.waitForIdle()
        assertEquals(0, store.data.value.backupLastAt)
    }
}
