package com.allthis.ios

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppTriggers
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.FeatureState
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.InboxFormat
import com.allthis.ios.data.InboxItem
import com.allthis.ios.data.InboxOutcome
import com.allthis.ios.data.InboxParse
import com.allthis.ios.data.InboxParser
import com.allthis.ios.data.InboxSpec
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.SecretAccess
import com.allthis.ios.data.SecretKeys
import com.allthis.ios.data.SecretStore
import com.allthis.ios.data.Store
import com.allthis.ios.data.TechLog
import com.allthis.ios.data.TechLogDisk
import com.allthis.ios.data.setLcLaunchUrl
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Base común del plan de paridad (10-dic, sección 3.0 B1–B5): enlaces de lanzamiento de LiveContainer, modo de instalación,
 * buzones de Recordatorios, disparadores al volver a primer plano, Llavero genérico y registro técnico.
 */
class PlanBaseTest {
    @get:Rule val rule = createComposeRule()
    private val lc380 = HostInfo(InstallMode.LIVECONTAINER, "LiveContainer", "3.8.0", "AllThis.app", "C0FFEE-12", "27.0",
        InstallModes.keysOfInterest.toSet() - InstallModes.ALARMS_KEY)

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-plan-base").toFile().path)
        AppleReminders.reset(); Inboxes.reset(); AppTriggers.reset(); TechLogDisk.reset(); TechLog.resetSession()
        HostEnv.reset(); SecretStore.reset(); Clipboard.text = null; BackupFiles.lastShared = null
        Biometrics.available = "Face ID"; Biometrics.succeed = true
    }

    @After fun despues() { Inboxes.reset(); AppTriggers.reset(); HostEnv.reset(); AppleReminders.reset() }

    private fun textOf(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun bajarHasta(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))

    /** Lo que hace LiveContainer con open-url: NSURLComponents (solo %XX, «+» se queda) y Base64 estándar con relleno. */
    private fun comoLiveContainer(link: String): String {
        val v = link.substringAfter("open-url=")
        val unescaped = java.net.URLDecoder.decode(v.replace("+", "%2B"), "UTF-8")
        return String(java.util.Base64.getDecoder().decode(unescaped), Charsets.UTF_8)
    }

    // ───────────── B1. Enlaces de lanzamiento de LiveContainer ─────────────

    @Test fun enlaceDeLanzamientoIdaYVueltaConTildesYSignos() {
        listOf(
            "allthis://capturar?texto=Cami%C3%B3n%20%26%20m%C3%A1s%2B1",
            "allthis://capturar?texto=Camión & más+1 ¿qué?",
            "allthis://gasto?importe=4,80&comercio=Caf%C3%A9+Ñandú",
            "allthis://nuevo",
        ).forEach { url ->
            val link = IncomingLinks.viaLiveContainerLaunch(url, "AllThis.app", "C0FFEE-12")
            assertTrue(link.startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=C0FFEE-12&open-url="), link)
            assertFalse(link.contains("jit"), link)
            val b64 = link.substringAfter("open-url=")
            assertFalse(b64.any { it == '+' || it == '/' || it == '=' || it == '\n' }, b64)
            assertEquals(url, comoLiveContainer(link))
            val back = assertNotNull(IncomingLinks.parseLaunchUrl(link))
            assertEquals(url, back.openUrl)
            assertEquals("AllThis.app", back.bundleName)
            assertEquals("C0FFEE-12", back.containerFolder)
            assertEquals("livecontainer", back.scheme)
        }
        // Sin carpeta de datos no se pone el parámetro.
        assertFalse(IncomingLinks.viaLiveContainerLaunch("allthis://qr", "AllThis.app").contains("container-folder-name"))
        // Un nombre con espacios va escapado.
        assertTrue(IncomingLinks.viaLiveContainerLaunch("allthis://qr", "All This.app").contains("bundle-name=All%20This.app"))
    }

    @Test fun pegarElCopyLaunchUrlDeLiveContainer() {
        val p = assertNotNull(IncomingLinks.parseLaunchUrl("  livecontainer2://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=ABC  "))
        assertEquals("livecontainer2", p.scheme); assertEquals("ABC", p.containerFolder); assertNull(p.openUrl)
        assertNull(IncomingLinks.parseLaunchUrl("https://livecontainer-launch?bundle-name=x.app"))
        assertNull(IncomingLinks.parseLaunchUrl("livecontainer://open-url?url=YWJj"))
        assertNull(IncomingLinks.parseLaunchUrl("livecontainer://livecontainer-launch?container-folder-name=ABC"))
        assertNull(IncomingLinks.parseLaunchUrl("livecontainer://livecontainer-launch?bundle-name=../../etc"))
        val store = Store()
        assertNotNull(store.setLcLaunchUrl("hola"))
        assertEquals("", store.data.value.lcLaunchUrl)
        // Se guarda sin open-url y se usa con el esquema y la carpeta pegados.
        assertNull(store.setLcLaunchUrl(IncomingLinks.viaLiveContainerLaunch("allthis://qr", "AllThis.app", "F1", "livecontainer2")))
        assertEquals("livecontainer2://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=F1", store.data.value.lcLaunchUrl)
        val link = InstallModes.shortcutLink("allthis://buscar", lc380, store.data.value.lcLaunchUrl)
        assertTrue(link.startsWith("livecontainer2://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=F1&open-url="), link)
        assertEquals("allthis://buscar", comoLiveContainer(link))
        // Instalada directamente, el pegado no cuenta (revisión 10-dic): allthis:// tal cual.
        assertEquals("allthis://buscar", InstallModes.shortcutLink("allthis://buscar", HostInfo(InstallMode.DIRECT), store.data.value.lcLaunchUrl))
        assertNull(store.setLcLaunchUrl(""))
        assertEquals("", store.data.value.lcLaunchUrl)
    }

    @Test fun enlaceParaAtajosSegunComoEstaInstalada() {
        assertEquals("allthis://nuevo", InstallModes.shortcutLink("allthis://nuevo", HostInfo(InstallMode.DIRECT), ""))
        assertTrue(InstallModes.shortcutLink("allthis://nuevo", lc380, "").startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=C0FFEE-12"))
        // Sin la carpeta de la app, el plan B (open-url), y se dice que necesita AllThis abierta.
        val noBundle = lc380.copy(bundleName = null)
        assertTrue(InstallModes.shortcutLink("allthis://nuevo", noBundle, "").startsWith("livecontainer://open-url?url="))
        assertTrue(InstallModes.shortcutLinkKind(noBundle, "").contains("abierta"))
    }

    // ───────────── Modo doble: qué funciona en cada uno ─────────────

    @Test fun funcionesPorModo() {
        fun state(h: HostInfo, key: String) = InstallModes.features(h).first { it.key == key }.state
        // LiveContainer 3.8.0: sin AlarmKit (no declara la clave), sin App Intents ni segundo plano; Recordatorios sí.
        assertEquals(FeatureState.NO, state(lc380, "alarmas"))
        assertEquals(FeatureState.NO, state(lc380, "acciones"))
        assertEquals(FeatureState.NO, state(lc380, "segundo-plano"))
        assertEquals(FeatureState.YES, state(lc380, "recordatorios"))
        assertEquals(FeatureState.PARTIAL, state(lc380, "avisos"))
        // Nightly con la clave de alarmas: con condiciones (sin botones propios). Desde el 10-dic AllThis trae AlarmKit (zona Agenda);
        // sin él en InstallModes.built sería «Todavía no».
        val nightly = lc380.copy(declared = lc380.declared + InstallModes.ALARMS_KEY)
        assertEquals(FeatureState.PARTIAL, state(nightly, "alarmas"))
        assertEquals(FeatureState.NOT_YET, InstallModes.features(nightly, emptySet()).first { it.key == "alarmas" }.state)
        assertEquals(FeatureState.PARTIAL, InstallModes.features(nightly, setOf("alarmas")).first { it.key == "alarmas" }.state)
        // Un LiveContainer sin la clave de Recordatorios: el buzón no se puede usar.
        assertEquals(FeatureState.NO, state(lc380.copy(declared = emptySet()), "recordatorios"))
        // Instalada directamente con iOS 27: el modo permite App Intents, AlarmKit y segundo plano, pero esta AllThis aún no los
        // trae (revisión 10-dic): «Todavía no», nunca «Sí».
        val direct = HostInfo(InstallMode.DIRECT, iosVersion = "27.0", declared = InstallModes.keysOfInterest.toSet())
        assertEquals(FeatureState.YES, state(direct, "alarmas"))
        assertEquals(FeatureState.NOT_YET, InstallModes.features(direct, emptySet()).first { it.key == "alarmas" }.state)
        // 10-dic (Finanzas, plan 3.1): ya trae la acción «Registrar gasto en AllThis» (InstallModes.built = acciones).
        assertEquals(FeatureState.YES, state(direct, "acciones"))
        assertEquals(FeatureState.NOT_YET, state(direct, "segundo-plano"))
        // Cuando una zona los añada (y lo ponga en InstallModes.built): sí, y AlarmKit solo con su clave declarada.
        fun built(h: HostInfo, key: String) = InstallModes.features(h, setOf("acciones", "alarmas", "segundo-plano")).first { it.key == key }.state
        assertEquals(FeatureState.YES, built(direct, "alarmas"))
        assertEquals(FeatureState.NO, built(direct.copy(declared = emptySet()), "alarmas"))
        assertEquals(FeatureState.YES, built(direct, "acciones"))
        assertEquals(FeatureState.PARTIAL, built(direct, "segundo-plano"))
        assertEquals(FeatureState.NO, built(lc380, "acciones"))
        assertEquals(FeatureState.NO, state(direct, "extensiones"))
        assertEquals(FeatureState.NO, state(direct, "de-pago"))
        assertEquals(FeatureState.NO, state(direct.copy(iosVersion = "25.1"), "alarmas"))
        assertEquals("Dentro de LiveContainer 3.8.0", InstallModes.headline(lc380))
    }

    // ───────────── B2. Buzón de Recordatorios ─────────────

    private fun item(title: String, notes: String = "", at: Long = 1_797_000_000_000L, id: String = "x") = InboxItem(id, title, notes, at, "l")

    @Test fun lecturaDeLosMensajes() {
        val json = assertIs<InboxParse.Ok>(InboxParser.parse(item("Gasto", """{"v":1,"tipo":"captura","texto":"Llamar a Ana, \"urgente\" & ya"}""")))
        assertEquals(InboxFormat.JSON, json.msg.format)
        assertEquals("captura", json.msg.tipo)
        assertEquals("Llamar a Ana, \"urgente\" & ya", json.msg.fields["texto"])
        // Una versión más nueva se deja para cuando AllThis se actualice.
        assertEquals(InboxParse.Unsupported(2), InboxParser.parse(item("x", """{"v":2,"tipo":"gasto"}""")))
        val link = assertIs<InboxParse.Ok>(InboxParser.parse(item("AT|gasto", "Pago\nallthis://gasto?importe=4,80&comercio=Caf%C3%A9")))
        assertEquals(InboxFormat.LINK, link.msg.format)
        assertEquals("gasto", link.msg.tipo)
        assertEquals("Café", link.msg.fields["comercio"])
        assertEquals(480L, (link.msg.link as Incoming.Expense).cents)
        val title = assertIs<InboxParse.Ok>(InboxParser.parse(item("AT|gasto|4.80|Mercadona")))
        assertEquals(InboxFormat.TITLE, title.msg.format)
        assertEquals("4.80", title.msg.fields["p1"]); assertEquals("Mercadona", title.msg.fields["p2"])
        val text = assertIs<InboxParse.Ok>(InboxParser.parse(item("Comprar pilas")))
        assertEquals(InboxParser.TEXT, text.msg.tipo)
        assertEquals(InboxParse.Empty, InboxParser.parse(item("  ", " ")))
    }

    private fun preparado(store: Store, key: String = "bandeja"): String {
        AppleReminders.access = CalAccess.GRANTED
        var msg = ""
        Inboxes.prepare(store, key) { msg = it }
        assertTrue(msg.startsWith("Lista «"), msg)
        return store.data.value.reminderListIds.getValue(key)
    }

    private fun inbox(store: Store) = store.data.value.records.filter { it.kind == "inbox" }

    @Test fun laBandejaGuardaYCompletaSinBorrar() {
        val store = Store()
        val list = preparado(store)
        assertEquals("AllThis · Bandeja", AppleReminders.lists().first { it.id == list }.title)
        val now = Store.now()
        val a = AppleReminders.putInbox(list, "Comprar pilas", "", now - 60_000)
        val b = AppleReminders.putInbox(list, "Atajo", """{"v":1,"tipo":"captura","texto":"Llamar al dentista"}""", now - 50_000)
        val c = AppleReminders.putInbox(list, "Atajo", "allthis://capturar?texto=Revisar%20ruedas", now - 40_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(listOf("Comprar pilas", "Llamar al dentista", "Revisar ruedas"), inbox(store).map { it.title })
        // Completados, no borrados.
        assertTrue(AppleReminders.completed.containsAll(listOf(a, b, c)))
        assertTrue(AppleReminders.stored.map { it.id }.containsAll(listOf(a, b, c)))
        assertEquals(3, store.data.value.inboxSeen.size)
        // Las huellas no llevan el texto.
        assertFalse(store.data.value.inboxSeen.joinToString().contains("pilas"))
        assertEquals(3, Inboxes.status.value.lists.getValue("bandeja").saved)
        // Leer otra vez no duplica.
        Inboxes.sync(store, AppTrigger.FOREGROUND)
        assertEquals(3, inbox(store).size)
    }

    @Test fun noSeRepiteNiAunqueICloudCambieElId() {
        val store = Store()
        val list = preparado(store)
        val id = AppleReminders.putInbox(list, "Comprar pilas", "", Store.now() - 1_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(1, inbox(store).size)
        // La sincronización le pone otro id y vuelve a salir sin completar (o no se pudo completar): no se guarda otra vez.
        AppleReminders.completed.remove(id)
        val nuevo = AppleReminders.changeId(id)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(1, inbox(store).size)
        assertTrue(nuevo in AppleReminders.completed)
        assertEquals(1, Inboxes.status.value.lists.getValue("bandeja").repeated)
        // Dos apuntes iguales a horas distintas sí son dos.
        AppleReminders.putInbox(list, "Comprar pilas", "", Store.now() + 5_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(2, inbox(store).size)
    }

    @Test fun sinPermisoNoSePideNada() {
        val store = Store()
        store.update { it.copy(reminderListIds = mapOf("bandeja" to "l1")) }
        AppleReminders.access = CalAccess.UNKNOWN
        AppTriggers.fire(store, AppTrigger.FOREGROUND)
        assertEquals(0, AppleReminders.requests)
        assertNotNull(Inboxes.status.value.skipped)
        // Sin ningún buzón preparado, tampoco.
        val otro = Store("otro.json")
        AppleReminders.access = CalAccess.GRANTED
        Inboxes.sync(otro, AppTrigger.OPEN)
        assertEquals(Inboxes.NOT_READY, Inboxes.status.value.skipped)
        // Dentro de LiveContainer sin la clave: «Preparar» no pide el permiso y lo explica.
        AppleReminders.access = CalAccess.UNKNOWN
        AppleReminders.blockedReason = "LiveContainer no declara el permiso de Recordatorios."
        var msg = ""
        Inboxes.prepare(otro, "bandeja") { msg = it }
        assertEquals("LiveContainer no declara el permiso de Recordatorios.", msg)
        assertEquals(0, AppleReminders.requests)
    }

    @Test fun loQueNoSeEntiendeSeQuedaPendiente() {
        val store = Store()
        val list = preparado(store)
        val gasto = AppleReminders.putInbox(list, "AT|gasto", """{"v":1,"tipo":"gasto","importe":"4,80"}""", Store.now() - 2_000)
        val nuevo = AppleReminders.putInbox(list, "x", """{"v":9,"tipo":"captura","texto":"hola"}""", Store.now() - 1_000)
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertFalse(gasto in AppleReminders.completed); assertFalse(nuevo in AppleReminders.completed)
        assertEquals(0, inbox(store).size)
        assertEquals(2, Inboxes.status.value.lists.getValue("bandeja").kept)
        assertTrue(store.data.value.inboxSeen.isEmpty())
    }

    @Test fun unBuzonNuevoSeEnganchaSinTocarLaBase() {
        val store = Store()
        val list = preparado(store)
        val recibidos = mutableListOf<InboxMessageSummary>()
        Inboxes.register(InboxSpec("coche", "AllThis · Coche", "Coche", setOf("aparcar")) { _, m ->
            recibidos += InboxMessageSummary(m.tipo, m.createdAt); InboxOutcome.Saved("aparcado", clearNotes = true)
        })
        val t = Store.now() - 3_000
        val id = AppleReminders.putInbox(list, "Coche", "allthis://aparcar?nota=Planta%20-2", t)
        Inboxes.sync(store, AppTrigger.MANUAL)
        // Llega a la bandeja pero es del coche: lo atiende el buzón del coche, con la hora real de creación.
        assertEquals(listOf(InboxMessageSummary("aparcar", t)), recibidos)
        assertTrue(id in AppleReminders.clearedNotes)
        assertEquals(0, inbox(store).size)
        // El texto suelto de la lista del coche no va a la bandeja.
        val coche = preparado(store, "coche")
        val suelto = AppleReminders.putInbox(coche, "Algo", "", Store.now())
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertFalse(suelto in AppleReminders.completed)
        assertEquals(0, inbox(store).size)
    }

    data class InboxMessageSummary(val tipo: String, val at: Long)

    @Test fun soloLosUltimos500() {
        val store = Store()
        val list = preparado(store)
        val base = Store.now() - 1_000_000
        repeat(510) { AppleReminders.putInbox(list, "Apunte $it", "", base + it * 1_000L) }
        Inboxes.sync(store, AppTrigger.MANUAL)
        assertEquals(510, inbox(store).size)
        assertEquals(Inboxes.MAX_SEEN, store.data.value.inboxSeen.size)
        // Al restaurar una copia se juntan y se recortan.
        val merged = BackupMerge.fill(AppData(inboxSeen = List(400) { "a$it:-" }), AppData(inboxSeen = List(400) { "b$it:-" }))
        assertEquals(Inboxes.MAX_SEEN, merged.data.inboxSeen.size)
    }

    @Test fun laPruebaDelBuzonNoGuardaNada() {
        val store = Store()
        preparado(store)
        var msg = ""
        Inboxes.test(store, "bandeja") { msg = it }
        assertTrue(msg.startsWith("La prueba ha llegado"), msg)
        assertEquals(0, inbox(store).size)
        assertTrue(AppleReminders.stored.any { it.title == "Prueba de AllThis" && it.id in AppleReminders.completed })
    }

    @Test fun laListaBorradaSeExplicaYSeBuscaPorTitulo() {
        val store = Store()
        val list = preparado(store)
        // En otro iPhone (copia restaurada) el id no existe, pero la lista con ese título sí: se usa sin crear nada.
        store.update { it.copy(reminderListIds = mapOf("bandeja" to "id-de-otro-iphone")) }
        AppleReminders.putInbox(list, "Comprar pilas", "", Store.now())
        Inboxes.sync(store, AppTrigger.OPEN)
        assertEquals(list, store.data.value.reminderListIds["bandeja"])
        assertEquals(1, inbox(store).size)
        // Si la lista ya no está, se dice qué hacer.
        AppleReminders.listsStored.removeAll { it.id == list }
        Inboxes.sync(store, AppTrigger.OPEN)
        assertTrue(Inboxes.status.value.lists.getValue("bandeja").error!!.contains("Preparar"))
    }

    // ───────────── B3. Disparadores ─────────────

    @Test fun primerPlanoYCambiosDeRecordatoriosLeenLosBuzones() {
        val store = Store()
        val list = preparado(store)
        val calls = mutableListOf<AppTrigger>()
        AppTriggers.add("prueba") { _, t -> calls += t }
        AppTriggers.add("malo") { _, _ -> error("fallo") }
        val antes = Biometrics.foregroundListeners
        val stop = AppTriggers.start(store)
        assertEquals(1, AppleReminders.listening)
        assertEquals(antes + 1, Biometrics.foregroundListeners)
        // Con la app abierta, el atajo crea el recordatorio y EventKit avisa: entra sin esperar.
        AppleReminders.putInbox(list, "Comprar pilas", "", Store.now())
        AppleReminders.fireChanged()
        assertEquals(1, inbox(store).size)
        AppleReminders.putInbox(list, "Llamar al taller", "", Store.now() + 1_000)
        Biometrics.foreground!!.invoke()
        assertEquals(2, inbox(store).size)
        assertEquals(listOf(AppTrigger.OPEN, AppTrigger.REMINDERS_CHANGED, AppTrigger.FOREGROUND), calls)
        // El que falla no para a los demás y deja un código en el registro.
        assertTrue(TechLog.lines().any { it.endsWith("app · fallo · malo") })
        stop()
        assertEquals(0, AppleReminders.listening)
        assertEquals(antes, Biometrics.foregroundListeners)
    }

    @Test fun variosOyentesDePrimerPlanoNoSePisan() {
        var a = 0; var b = 0
        val stopA = Biometrics.onForeground { a++ }
        val stopB = Biometrics.onForeground { b++ }
        Biometrics.foreground!!.invoke()
        assertEquals(1, a); assertEquals(1, b)
        stopA()
        Biometrics.foreground!!.invoke()
        assertEquals(1, a); assertEquals(2, b)
        stopB()
    }

    // ───────────── B4. Llavero ─────────────

    @Test fun llaveroGenerico() {
        assertNull(SecretKeys.saveText(SecretKeys.BACKUP, "copia", "una clave larga"))
        assertEquals("una clave larga", SecretKeys.loadText(SecretKeys.BACKUP, "copia"))
        assertEquals(SecretAccess.WHEN_UNLOCKED, SecretStore.accessOf(SecretKeys.BACKUP, "copia"))
        // Sin sobrescribir, no se cambia.
        assertNotNull(SecretStore.save(SecretKeys.BACKUP, "copia", "otra".encodeToByteArray(), SecretAccess.WHEN_UNLOCKED, overwrite = false))
        assertEquals("una clave larga", SecretKeys.loadText(SecretKeys.BACKUP, "copia"))
        // Servicios y cuentas separados.
        assertNull(SecretKeys.loadText(SecretKeys.DRIVE, "copia"))
        assertNull(SecretKeys.saveText(SecretKeys.DRIVE, "token", "abc", SecretAccess.AFTER_FIRST_UNLOCK))
        assertEquals(SecretAccess.AFTER_FIRST_UNLOCK, SecretStore.accessOf(SecretKeys.DRIVE, "token"))
        assertNull(SecretStore.delete(SecretKeys.DRIVE, "token"))
        assertNull(SecretKeys.loadText(SecretKeys.DRIVE, "token"))
    }

    // ───────────── B5. Registro técnico ─────────────

    @Test fun elEnlaceDeUnGastoNoDejaImporteNiComercio() {
        IncomingLinks.handle("allthis://gasto?importe=12,50&comercio=Mercadona")
        IncomingLinks.consume()
        TechLog.event("prueba", "detalle", "allthis://gasto?importe=12,50&comercio=Mercadona 12,50 € ana@correo.es 600123456 4111111111111111")
        val all = TechLogDisk.read()
        assertTrue(all.contains("enlace · gasto · valido"), all)
        listOf("12,50", "Mercadona", "ana@", "600123456", "4111").forEach { assertFalse(all.contains(it), "«$it» en: $all") }
    }

    @Test fun recorteYAntiguedad() {
        TechLog.event("app", "largo", "x".repeat(1_000))
        assertTrue(TechLog.lines().all { it.length <= TechLog.MAX_LINE })
        // Códigos raros se cambian por «otro».
        TechLog.event("Área Rara", "código con espacios")
        assertTrue(TechLog.lines().last().contains("otro · otro"))
        val hoy = LocalDate(2026, 12, 10)
        // 14 días: hoy y los 13 anteriores (el 26-nov ya es el día 15 y sale; revisión 10-dic).
        val text = "2026-11-20 10:00:00 · app · viejo\n2026-11-26 10:00:00 · app · quince\n2026-11-27 10:00:00 · app · justo\n2026-12-10 09:00:00 · app · hoy\n"
        assertEquals("2026-11-27 10:00:00 · app · justo\n2026-12-10 09:00:00 · app · hoy\n", TechLog.prune(text, hoy))
    }

    @Test fun cierreSinElMensajeDeLaExcepcion() {
        TechLog.crashNow("kotlin", IllegalStateException("importe 12,50 en Mercadona de Ana"))
        val crash = assertNotNull(TechLog.lastCrash())
        assertTrue(crash.contains("IllegalStateException"), crash)
        listOf("12,50", "Mercadona", "Ana").forEach { assertFalse(crash.contains(it), crash) }
        assertTrue(TechLog.lines().last().contains("cierre · kotlin · IllegalStateException"))
        TechLog.clear()
        assertNull(TechLog.lastCrash())
        assertTrue(TechLog.lines().isEmpty())
    }

    @Test fun lasCopiasLlevanLosCamposNuevos() {
        val store = Store("a.json")
        store.update { it.copy(lcLaunchUrl = "livecontainer://livecontainer-launch?bundle-name=AllThis.app", inboxSeen = listOf("aa:bb"), reminderListIds = mapOf("bandeja" to "l9")) }
        val fresh = Store("b.json")
        // El «Copy Launch URL» va en la copia, pero es de esta instalación: no se restaura en otra (revisión 10-dic).
        assertTrue(store.exportJson().contains("livecontainer-launch?bundle-name=AllThis.app"))
        fresh.importJson(store.exportJson())
        assertEquals("", fresh.data.value.lcLaunchUrl)
        assertEquals(listOf("aa:bb"), fresh.data.value.inboxSeen)
        assertEquals(mapOf("bandeja" to "l9"), fresh.data.value.reminderListIds)
    }

    // ───────────── Pantallas ─────────────

    @Test fun diagnosticoDentroDeLiveContainer() {
        HostEnv.current = lc380
        val store = Store()
        IncomingLinks.handle("allthis://gasto?importe=12,50&comercio=Mercadona"); IncomingLinks.consume()
        rule.setContent { AllThisIosApp(store, Screen.Diagnostics) }
        rule.waitForIdle()
        bajarHasta("diagnostico-instalacion")
        assertEquals("Dentro de LiveContainer 3.8.0", textOf("instalacion-modo"))
        bajarHasta("instalacion-funcion-alarmas")
        rule.onNodeWithText("Alarmas de verdad (AlarmKit): No").assertExists()
        bajarHasta("instalacion-enlace")
        assertTrue(textOf("instalacion-enlace").startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=C0FFEE-12&open-url="))
        // Pegar el «Copy Launch URL» de otro contenedor.
        bajarHasta("instalacion-pegar")
        rule.onNodeWithTag("instalacion-pegar").performTextReplacement("livecontainer://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=OTRO")
        bajarHasta("instalacion-guardar"); rule.onNodeWithTag("instalacion-guardar").performClick()
        rule.waitForIdle()
        assertEquals("livecontainer://livecontainer-launch?bundle-name=AllThis.app&container-folder-name=OTRO", store.data.value.lcLaunchUrl)
        bajarHasta("instalacion-copiar"); rule.onNodeWithTag("instalacion-copiar").performClick()
        assertTrue(Clipboard.text!!.contains("container-folder-name=OTRO&open-url="))
        assertEquals("allthis://nuevo", comoLiveContainer(Clipboard.text!!))
        // Registro técnico: el enlace del gasto, sin importe ni comercio; copiar, compartir y vaciar con confirmación.
        bajarHasta("diagnostico-registro")
        bajarHasta("registro-copiar"); rule.onNodeWithTag("registro-copiar").performClick()
        val copied = Clipboard.text!!
        assertTrue(copied.contains("enlace · gasto · valido") && copied.contains("Dentro de LiveContainer 3.8.0"), copied)
        assertFalse(copied.contains("Mercadona") || copied.contains("12,50"))
        rule.onNodeWithTag("registro-compartir").performClick()
        assertEquals("registro-tecnico.txt", BackupFiles.lastShared!!.first)
        bajarHasta("registro-vaciar"); rule.onNodeWithTag("registro-vaciar").performClick()
        bajarHasta("registro-vaciar-no"); rule.onNodeWithTag("registro-vaciar-no").performClick()
        rule.waitForIdle()
        assertTrue(TechLog.lines().isNotEmpty())
        bajarHasta("registro-vaciar"); rule.onNodeWithTag("registro-vaciar").performClick()
        bajarHasta("registro-vaciar-si"); rule.onNodeWithTag("registro-vaciar-si").performClick()
        rule.waitForIdle()
        assertTrue(TechLog.lines().isEmpty())
    }

    @Test fun prepararYProbarElBuzonDesdeDiagnostico() {
        val store = Store()
        AppleReminders.access = CalAccess.UNKNOWN
        rule.setContent { AllThisIosApp(store, Screen.Diagnostics) }
        rule.waitForIdle()
        // Al abrir no se pide el permiso.
        assertEquals(0, AppleReminders.requests)
        bajarHasta("buzon-preparar-bandeja")
        assertTrue(textOf("buzon-estado-bandeja").startsWith("Sin preparar"))
        rule.onNodeWithTag("buzon-preparar-bandeja").performClick()
        rule.waitForIdle()
        // Primero se explica qué hace el buzón (el texto del permiso de iOS no lo dice); después, el permiso.
        assertEquals(0, AppleReminders.requests)
        bajarHasta("buzon-aviso-seguir-bandeja"); rule.onNodeWithTag("buzon-aviso-seguir-bandeja").performClick()
        rule.waitForIdle()
        assertEquals(1, AppleReminders.requests)
        assertTrue("bandeja" in store.data.value.reminderListIds)
        bajarHasta("buzones-mensaje")
        assertTrue(textOf("buzones-mensaje").startsWith("Lista «AllThis · Bandeja» preparada"))
        bajarHasta("buzon-probar-bandeja"); rule.onNodeWithTag("buzon-probar-bandeja").performClick()
        rule.waitForIdle()
        bajarHasta("buzones-mensaje")
        assertTrue(textOf("buzones-mensaje").startsWith("La prueba ha llegado"))
        // Un apunte que llega con la app abierta entra al cambiar Recordatorios.
        AppleReminders.putInbox(store.data.value.reminderListIds.getValue("bandeja"), "Comprar pilas", "", Store.now())
        rule.runOnIdle { AppleReminders.fireChanged() }
        rule.waitForIdle()
        assertEquals(listOf("Comprar pilas"), inbox(store).map { it.title })
    }

    @Test fun alAbrirLaAppEntraLoPendiente() {
        val store = Store()
        val list = preparado(store)
        AppleReminders.putInbox(list, "Apunte de Siri", "", Store.now() - 10_000)
        rule.setContent { AllThisIosApp(store) }
        rule.waitForIdle()
        assertEquals(listOf("Apunte de Siri"), inbox(store).map { it.title })
    }

    @Test fun atajosEnseñaElBuzonYElEnlaceDeLanzamiento() {
        HostEnv.current = lc380
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Shortcuts) }
        rule.waitForIdle()
        rule.onNodeWithTag("atajo-buzon-bandeja").performScrollTo().assertExists()
        rule.onNodeWithTag("atajo-enlace-lanzamiento").performScrollTo().assertExists()
        rule.onNodeWithTag("atajo-enlace-lanzamiento-copiar").performScrollTo().performClick()
        assertTrue(Clipboard.text!!.startsWith("livecontainer://livecontainer-launch?bundle-name=AllThis.app"))
        assertEquals("allthis://capturar?texto=Llamar%20al%20dentista", comoLiveContainer(Clipboard.text!!))
        // Las tarjetas de antes siguen (las usan otras pruebas).
        rule.onNodeWithTag("atajo-livecontainer").performScrollTo().assertExists()
        assertTrue(rule.onAllNodesWithText("Preparar").fetchSemanticsNodes().isNotEmpty())
    }
}
