package com.allthis.ios

import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.AppleRemindersFeed
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InboxOutcome
import com.allthis.ios.data.InboxSpec
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.PrintStream
import java.io.PrintWriter
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Revisión de la base común (10-dic): cada prueba fallaba con el código anterior y pasa ahora. Solo usa lo que ya existía (más
 * los dobles de escritorio), para poder pasarla también contra el código de antes.
 */
class RevisionPlanBaseTest {
    private val lc380 = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", "AllThis.app", "C0FFEE-12", "27.0",
        InstallModes.keysOfInterest.toSet() - "NSAlarmKitUsageDescription")

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-revision-base").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession(); HostEnv.reset()
        AppleRemindersFeed.clear()
    }

    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset(); AppleRemindersFeed.clear() }

    private fun preparado(store: Store): String {
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.prepare(store, "bandeja") {}
        return store.data.value.reminderListIds.getValue("bandeja")
    }

    private fun inbox(store: Store) = store.data.value.records.filter { it.kind == "inbox" }

    // ── 1. Instalada directamente, el «Copy Launch URL» que viene de LiveContainer no cuenta ──

    @Test fun pasarALaInstalacionDirectaNoArrastraElEnlaceDeLiveContainer() {
        // En LiveContainer se pegó el «Copy Launch URL» y se hizo la copia.
        val lc = Store("lc.json")
        lc.update { it.copy(lcLaunchUrl = "livecontainer://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=VIEJO") }
        // Instalada con SideStore, se importa la copia.
        val direct = Store("directa.json")
        direct.restoreIPhone(lc.exportJson())
        assertEquals("", direct.data.value.lcLaunchUrl, "el enlace de LiveContainer no se restaura en otra instalación")
        // Y aunque estuviera guardado, instalada directamente se usa allthis:// tal cual.
        val h = HostInfo(InstallMode.DIRECT, iosVersion = "27.0")
        assertEquals("allthis://nuevo", InstallModes.shortcutLink("allthis://nuevo", h, lc.data.value.lcLaunchUrl))
        assertTrue(InstallModes.shortcutLinkKind(h, lc.data.value.lcLaunchUrl).startsWith("Instalada directamente"))
    }

    // ── 2. «Probar» no deja nada en una lista personal ──

    @Test fun probarConUnIdDeOtroIPhoneUsaLaListaDelBuzon() {
        val store = Store()
        val list = preparado(store)
        store.update { it.copy(reminderListIds = mapOf("bandeja" to "id-de-otro-iphone")) }
        var msg = ""
        Inboxes.test(store, "bandeja") { msg = it }
        val prueba = AppleReminders.stored.first { it.title == "Prueba de AllThis" }
        assertEquals(list, prueba.listId, "la prueba va a «AllThis · Bandeja», no a la lista por defecto")
        assertTrue(prueba.id in AppleReminders.completed)
        assertTrue(msg.startsWith("La prueba ha llegado"), msg)
        // Con la lista borrada no se crea nada y se pide «Preparar otra vez».
        AppleReminders.listsStored.removeAll { it.id == list }
        val antes = AppleReminders.stored.size
        Inboxes.test(store, "bandeja") { msg = it }
        assertEquals(antes, AppleReminders.stored.size, "ningún recordatorio de prueba en otra lista")
        assertTrue(msg.contains("Preparar"), msg)
    }

    // ── 3. Un JSON de AllThis sin un tipo que se pueda repartir se queda pendiente ──

    @Test fun jsonConTipoMalEscritoOSinTipoSeQuedaPendiente() {
        val store = Store()
        val list = preparado(store)
        val raro = AppleReminders.putInbox(list, "Atajo", """{"v":1,"tipo":"gasto rápido","importe":"12,50","comercio":"Mercadona"}""", Store.now() - 2_000)
        val sinTipo = AppleReminders.putInbox(list, "Atajo", """{"v":1,"texto":"hola"}""", Store.now() - 1_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertFalse(raro in AppleReminders.completed); assertFalse(sinTipo in AppleReminders.completed)
        assertEquals(0, inbox(store).size, "no se guarda el JSON en bruto en «Vaciar mi mente»")
        assertEquals(2, Inboxes.status.value.lists.getValue("bandeja").kept)
    }

    // ── 4. Si la primera vez no se pudo completar, al repetir se vacían igual las notas ──

    @Test fun alRepetirSeVacianLasNotasSiElBuzonLoPidio() {
        val store = Store()
        val list = preparado(store)
        Inboxes.register(InboxSpec("sensible", "AllThis · Sensible", "Sensible", setOf("sensible")) { _, _ -> InboxOutcome.Saved("ok", clearNotes = true) })
        val id = AppleReminders.putInbox(list, "Atajo", """{"v":1,"tipo":"sensible","dato":"secreto"}""", Store.now() - 1_000)
        AppleReminders.completeFails = "Conflicto de iCloud"
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertFalse(id in AppleReminders.completed)
        AppleReminders.completeFails = null
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertTrue(id in AppleReminders.completed)
        assertTrue(id in AppleReminders.clearedNotes, "las notas sensibles no se quedan en Recordatorios")
        assertEquals("", AppleReminders.notesOf[id])
    }

    // ── 5 y 12. El registro guarda el modo y las versiones ──

    @Test fun elRegistroGuardaModoYVersiones() {
        HostEnv.current = lc380
        val store = Store()
        val stop = AppTriggers.start(store)
        Biometrics.foreground!!.invoke()
        stop()
        val lines = TechLog.lines()
        assertTrue(lines.any { it.endsWith("app · inicio · modo=livecontainer lc=3.8.0 ios=27.0") }, lines.joinToString("\n"))
        assertTrue(lines.any { it.endsWith("app · primer-plano · modo=livecontainer lc=3.8.0 ios=27.0") }, lines.joinToString("\n"))
        // Los importes siguen sin quedar.
        TechLog.event("prueba", "x", "lc=12,50 ios=600.123.456 importe=27.0")
        assertFalse(TechLog.lines().last().contains("12,50") || TechLog.lines().last().contains("600") || TechLog.lines().last().contains("27.0"), TechLog.lines().last())
    }

    // ── 6 y 15. El tope se cumple también con la app abierta mucho tiempo ──

    @Test fun elTopeDeLineasSeCumpleDentroDeLaSesion() {
        repeat(2_600) { TechLog.event("buzon", "revisado", "manual") }
        assertTrue(TechLog.lines().size <= 2_200, "${TechLog.lines().size} líneas")
    }

    @Test fun loPendienteNoEscribeUnaLineaEnCadaRevision() {
        val store = Store()
        val list = preparado(store)
        AppleReminders.putInbox(list, "Atajo", """{"v":1,"tipo":"gasto","importe":"4,80"}""", Store.now() - 1_000)
        repeat(5) { Inboxes.sync(store, AppTrigger.REMINDERS_CHANGED) }
        assertEquals(1, TechLog.lines().count { it.contains("buzon · revisado") }, TechLog.lines().joinToString("\n"))
        // Si cambia lo pendiente, sí.
        AppleReminders.putInbox(list, "Atajo", """{"v":1,"tipo":"gasto","importe":"1,00"}""", Store.now())
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(2, TechLog.lines().count { it.contains("buzon · revisado") })
    }

    // ── 7 y 16. «Probar» y «Revisar ahora» con una revisión en marcha ──

    @Test fun probarConUnaRevisionEnMarchaEsperaASuResultado() {
        val store = Store()
        preparado(store)
        var msg = ""
        Inboxes.test(store, "bandeja") { msg = it }
        assertTrue(msg.startsWith("La prueba ha llegado"), msg)
        // Otra revisión (vuelta a primer plano) está esperando a EventKit cuando se pulsa «Probar» otra vez.
        AppleReminders.holdPending = true
        Inboxes.sync(store, AppTrigger.FOREGROUND)
        msg = ""
        Inboxes.test(store, "bandeja") { msg = it }
        val segunda = AppleReminders.stored.last { it.title == "Prueba de AllThis" }
        assertEquals("", msg, "no contesta con el resultado de la revisión anterior")
        AppleReminders.holdPending = false
        AppleReminders.flushPending()
        assertTrue(segunda.id in AppleReminders.completed)
        assertTrue(msg.startsWith("La prueba ha llegado"), msg)
        // «Revisar ahora» igual: espera y cuenta lo nuevo.
        AppleReminders.holdPending = true
        Inboxes.sync(store, AppTrigger.FOREGROUND)
        AppleReminders.putInbox(store.data.value.reminderListIds.getValue("bandeja"), "Comprar pilas", "", Store.now())
        var saved = -1
        Inboxes.sync(store, AppTrigger.MANUAL) { st -> saved = st.lists.values.sumOf { it.saved } }
        assertEquals(-1, saved)
        AppleReminders.flushPending()
        // La revisión en marcha ya leyó el apunte (el doble contesta al soltarse); la encadenada no ve nada nuevo, pero contesta.
        assertTrue(saved >= 0)
        assertEquals(listOf("Comprar pilas"), inbox(store).map { it.title })
    }

    // ── 8. Al juntar huellas se quedan las de este iPhone ──

    @Test fun alRestaurarSeQuedanLasHuellasDeEsteIPhone() {
        val mine = List(500) { "a$it:-" }
        val merged = BackupMerge.fill(AppData(inboxSeen = mine), AppData(inboxSeen = List(500) { "b$it:-" }))
        assertEquals(mine, merged.data.inboxSeen)
        val some = BackupMerge.fill(AppData(inboxSeen = List(300) { "a$it:-" }), AppData(inboxSeen = List(300) { "b$it:-" }))
        assertEquals(500, some.data.inboxSeen.size)
        assertEquals(List(300) { "a$it:-" }, some.data.inboxSeen.takeLast(300))
    }

    // ── 11. Las listas-buzón no salen en Tareas ni en «Hoy» ──

    @Test fun lasListasBuzonNoSalenComoTareas() {
        val store = Store()
        val list = preparado(store)
        AppleReminders.putInbox(list, "Atajo", """{"v":1,"tipo":"gasto","importe":"4,80"}""", Store.now() - 1_000)
        AppleReminders.add("l1", "Llamar al taller", null, null, "")
        store.update { it.copy(appleRemindersOn = true) }
        Inboxes.sync(store, AppTrigger.MANUAL)
        AppleRemindersFeed.refresh(store.data.value)
        assertEquals(listOf("Llamar al taller"), AppleRemindersFeed.items.value.map { it.title })
        // También tras restaurar en otro iPhone (id distinto, mismo título de lista).
        store.update { it.copy(reminderListIds = mapOf("bandeja" to "id-de-otro-iphone")) }
        AppleRemindersFeed.refresh(store.data.value)
        assertEquals(listOf("Llamar al taller"), AppleRemindersFeed.items.value.map { it.title })
    }

    // ── 13. La pila de un cierre de Kotlin/Native conserva el nombre de la función ──

    private class NativeLike : IllegalStateException("importe 12,50 en Mercadona") {
        private val trace = "kotlin.IllegalStateException: importe 12,50 en Mercadona\n" +
            "    at 0   AllThis   0x0000000100a1b2c3   kfun:kotlin.Throwable#<init>(kotlin.String?){} + 99\n" +
            "    at 12  AllThis   0x0000000100d4e5f6   kfun:com.allthis.ios.data.Inboxes#process(com.allthis.ios.data.Store;com.allthis.ios.data.InboxSpec){}com.allthis.ios.data.InboxListReport + 140\n"
        override fun printStackTrace(s: PrintWriter) { s.print(trace) }
        override fun printStackTrace(s: PrintStream) { s.print(trace) }
    }

    @Test fun elCierreGuardaLaFuncionQueFallo() {
        TechLog.crashNow("kotlin", NativeLike())
        val crash = assertNotNull(TechLog.lastCrash())
        assertTrue(crash.contains("Inboxes#process"), crash)
        assertFalse(crash.contains("0x0000000100d4e5f6"), crash)
        listOf("12,50", "Mercadona").forEach { assertFalse(crash.contains(it), crash) }
        assertTrue(TechLog.lines().last().contains("Throwable#<init>"), TechLog.lines().last())
    }
}
