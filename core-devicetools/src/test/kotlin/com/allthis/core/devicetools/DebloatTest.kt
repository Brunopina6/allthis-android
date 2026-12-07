package com.allthis.core.devicetools

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Equipo falso: guarda el estado de cada paquete y responde como `pm`. Puede fallar a propósito. */
class FakeTv(
    val enabled: MutableMap<String, Boolean>,
    private val rejects: Set<String> = emptySet(),
    private val silentNoOp: Set<String> = emptySet(),
    private val dropsOn: Set<String> = emptySet(),
) : AdbExecutor {
    val log = mutableListOf<String>()

    override suspend fun shell(command: ShellCommand): ShellResult {
        log += command.text
        val a = command.argv
        val pkg = a.last()
        if (pkg in dropsOn) throw AdbUnavailableException("socket cerrado")
        return when {
            a.take(2) == listOf("pm", "disable-user") -> change(pkg, false)
            a.take(2) == listOf("pm", "enable") -> change(pkg, true)
            a.take(4) == listOf("pm", "list", "packages", "-d") -> ShellResult(0, enabled.filter { !it.value && pkg in it.key }.keys.joinToString("\n") { "package:$it" })
            a.take(4) == listOf("pm", "list", "packages", "-e") -> ShellResult(0, enabled.filter { it.value && pkg in it.key }.keys.joinToString("\n") { "package:$it" })
            else -> ShellResult(127, "unknown")
        }
    }

    private fun change(pkg: String, to: Boolean): ShellResult {
        if (pkg !in enabled) return ShellResult(0, "Error: Unknown package: $pkg")
        if (pkg in rejects) return ShellResult(255, "Exception occurred while executing: java.lang.SecurityException")
        if (pkg !in silentNoOp) enabled[pkg] = to
        return ShellResult(0, "Package $pkg new state: ${if (to) "enabled" else "disabled-user"}")
    }
}

class DebloatTest {
    private val catalogJson = """
        {"version": 3, "updated": "2026-12-07", "entries": [
          {"package":"com.android.egg","class":"candidate","name":"Egg","effect":"e","risk":"low","source":"AOSP","date":"2026-12-07"},
          {"package":"com.android.retaildemo","class":"candidate","name":"Demo","effect":"e","risk":"low","source":"AOSP"},
          {"package":"com.android.traceur","class":"candidate","name":"Traceur","effect":"e","risk":"low","source":"AOSP"},
          {"package":"com.android.systemui","class":"candidate","name":"MAL","effect":"e","risk":"low","source":"error a propósito"},
          {"package":"com.google.android.tvlauncher","class":"candidate","name":"MAL","effect":"e","risk":"low","source":"error a propósito"},
          {"package":"com.droidlogic.tvinput","class":"candidate","name":"MAL","effect":"e","risk":"low","source":"error a propósito"},
          {"package":"com.vendor.sinfuente","class":"candidate","name":"x","effect":"e","risk":"low","source":""},
          {"package":"com.vendor.clase","class":"remove","name":"x","effect":"e","risk":"low","source":"x"},
          {"package":"com.x;reboot","class":"candidate","name":"x","effect":"e","risk":"low","source":"x"},
          {"package":"com.android.tv.settings","class":"essential","name":"Ajustes","effect":"e","risk":"high","source":"AOSP"}
        ]}
    """.trimIndent()
    private val catalog = DebloatCatalog.parse(catalogJson)
    private val classifier = DebloatClassifier(catalog)

    /** Lista de protegidos que exige el propietario: nunca pueden salir como candidatos. */
    private val mustBeProtected = listOf(
        "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx", "com.droidlogic.launcher", "com.android.launcher3",
        "com.android.systemui", "com.android.settings", "com.android.tv.settings", "com.droidlogic.tvsettings",
        "com.google.android.leanback.ime", "com.android.inputmethod.latin", "com.google.android.inputmethod.latin", "com.vendor.keyboard",
        "com.android.networkstack", "com.android.wifi.resources", "com.android.bluetooth", "com.google.android.bluetooth",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.google.android.packageinstaller",
        "com.android.packageinstaller", "com.vendor.drm", "com.google.android.widevine", "com.android.providers.media",
        "com.vendor.ota", "com.ugoos.update", "com.droidlogic.otaupgrade", "com.google.android.gms", "com.google.android.gsf",
        "com.android.vending", "com.android.shell", "android", "com.android.webview", "com.google.android.webview",
        "com.droidlogic.tvinput", "com.android.providers.tv", "com.google.android.tv.remote.service", "com.android.cellbroadcastreceiver",
    )

    @Test fun catalogoSoloAceptaEntradasBienFormadas() {
        assertEquals(3, catalog.version)
        assertFalse("com.vendor.sinfuente" in catalog.entries)
        assertFalse("com.vendor.clase" in catalog.entries)
        assertFalse(catalog.entries.keys.any { ';' in it })
        assertEquals("2026-12-07", catalog.entries["com.android.retaildemo"]!!.date)
    }

    @Test fun ningunProtegidoSaleComoCandidatoNiAunqueElCatalogoLoDiga() {
        mustBeProtected.forEach { assertEquals(it, DebloatClass.PROTECTED, classifier.classify(it).klass) }
        val plan = DebloatPlanner.plan(mustBeProtected, classifier, mustBeProtected.associateWith { true })
        assertTrue(plan.steps.isEmpty())
        assertEquals(mustBeProtected.size, plan.rejected.size)
    }

    @Test fun elCatalogoRealDeAssetsEsCoherente() {
        val file = File("../feature-devicetools/src/main/assets/devicetools/debloat_catalog.json")
        assertTrue("Falta el catálogo en ${file.absolutePath}", file.exists())
        val real = DebloatCatalog.parse(file.readText())
        assertTrue(real.version >= 1)
        assertTrue(real.entries.size in 5..40)
        real.entries.values.forEach { e ->
            assertTrue(e.pkg, e.source.isNotBlank() && e.date.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && e.effect.isNotBlank())
            if (e.klass == DebloatClass.CANDIDATE) {
                assertFalse("${e.pkg} es candidato y está protegido", ProtectedPackages.isProtected(e.pkg))
                assertEquals(DebloatClass.CANDIDATE, DebloatClassifier(real).classify(e.pkg).klass)
            }
        }
        // Las entradas «imprescindibles» de Google/AOSP también están en la lista de protegidos.
        mustBeProtected.forEach { assertTrue(it, DebloatClassifier(real).classify(it).klass == DebloatClass.PROTECTED) }
    }

    @Test fun desconocidoNuncaSeDesactiva() = runTest {
        val unknown = listOf("com.ugoos.weather", "com.vendor.mystery", "tv.oem.helper")
        unknown.forEach { assertEquals(DebloatClass.UNKNOWN, classifier.classify(it).klass) }
        val plan = DebloatPlanner.plan(unknown + "com.android.egg", classifier, (unknown + "com.android.egg").associateWith { true })
        assertEquals(listOf("com.android.egg"), plan.steps.map { it.pkg })
        assertTrue(plan.rejected.all { it.second.startsWith("Desconocido") })
        val tv = FakeTv((unknown + "com.android.egg").associateWith { true }.toMutableMap())
        DebloatRunner(tv).apply(plan)
        unknown.forEach { assertTrue(tv.enabled[it]!!) }
        assertFalse(tv.log.any { l -> unknown.any { it in l } })
    }

    @Test fun planConEfectoRiesgoComandoEstadoYReversion() {
        val plan = DebloatPlanner.plan(
            listOf("com.android.egg", "com.android.retaildemo", "com.android.traceur", "com.android.tv.settings"),
            classifier, mapOf("com.android.egg" to true, "com.android.retaildemo" to false, "com.android.tv.settings" to true),
        )
        val s = plan.steps.single()
        assertEquals("com.android.egg", s.pkg)
        assertEquals("pm disable-user --user 0 com.android.egg", s.command.text)
        assertEquals("pm enable com.android.egg", s.revert.text)
        assertEquals(Risk.LOW, s.risk)
        assertTrue(s.initiallyEnabled)
        assertEquals("AOSP", s.source)
        val why = plan.rejected.toMap()
        assertEquals("Ya está desactivado", why["com.android.retaildemo"])
        assertEquals("No está instalado en este equipo", why["com.android.traceur"])
        assertTrue(why["com.android.tv.settings"]!!.startsWith("Protegido"))
    }

    @Test fun aplicaVerificaYRestaura() = runTest {
        val tv = FakeTv(mutableMapOf("com.android.egg" to true, "com.android.retaildemo" to true, "com.android.traceur" to true))
        var t = 0L
        val runner = DebloatRunner(tv) { ++t }
        val plan = DebloatPlanner.plan(tv.enabled.keys, classifier, tv.enabled.toMap())
        val r = runner.apply(plan)
        assertNull(r.error)
        assertEquals(3, r.done)
        assertTrue(tv.enabled.values.none { it })
        // Cada cambio va seguido de su comprobación.
        assertEquals(listOf("pm disable-user --user 0 com.android.egg", "pm list packages -d com.android.egg"), tv.log.take(2))

        val history = r.entries
        val text = history.joinToString("\n") { HistoryCodec.encode(it) }
        assertEquals(history, HistoryCodec.decode(text))
        assertEquals(listOf("com.android.traceur", "com.android.retaildemo", "com.android.egg"), HistoryCodec.pendingRestore(history))

        // Restaurar uno.
        val one = runner.restore(listOf("com.android.retaildemo"))
        assertNull(one.error)
        assertTrue(tv.enabled["com.android.retaildemo"]!!)
        val h2 = history + one.entries
        assertEquals(listOf("com.android.traceur", "com.android.egg"), HistoryCodec.pendingRestore(h2))
        // Restaurar todos.
        val all = runner.restore(HistoryCodec.pendingRestore(h2))
        assertNull(all.error)
        assertTrue(tv.enabled.values.all { it })
        assertTrue(HistoryCodec.pendingRestore(h2 + all.entries).isEmpty())
    }

    @Test fun separaEnElPrimerError() = runTest {
        val pkgs = listOf("com.android.egg", "com.android.retaildemo", "com.android.traceur")
        val tv = FakeTv(pkgs.associateWith { true }.toMutableMap(), rejects = setOf("com.android.retaildemo"))
        val r = DebloatRunner(tv).apply(DebloatPlanner.plan(pkgs, classifier, tv.enabled.toMap()))
        assertNotNull(r.error)
        assertEquals(listOf(true, false), r.entries.map { it.ok })
        assertTrue("El tercero no se toca", tv.enabled["com.android.traceur"]!!)
        assertFalse(tv.log.any { "traceur" in it })
        // Solo lo que de verdad se desactivó queda para restaurar.
        assertEquals(listOf("com.android.egg"), HistoryCodec.pendingRestore(r.entries))
    }

    @Test fun siElEstadoNoCambiaSeConsideraError() = runTest {
        val tv = FakeTv(mutableMapOf("com.android.egg" to true, "com.android.traceur" to true), silentNoOp = setOf("com.android.egg"))
        val r = DebloatRunner(tv).apply(DebloatPlanner.plan(listOf("com.android.egg", "com.android.traceur"), classifier, tv.enabled.toMap()))
        assertTrue(r.error!!.contains("no cambió"))
        assertEquals(1, r.entries.size)
        assertTrue(tv.enabled["com.android.traceur"]!!)
    }

    @Test fun conexionPerdidaParaYLoDice() = runTest {
        val tv = FakeTv(mutableMapOf("com.android.egg" to true), dropsOn = setOf("com.android.egg"))
        val r = DebloatRunner(tv).apply(DebloatPlanner.plan(listOf("com.android.egg"), classifier, tv.enabled.toMap()))
        assertTrue(r.error!!.contains("Conexión perdida"))
        assertFalse(r.entries.single().ok)
    }

    @Test fun elEjecutorRechazaProtegidosAunqueLeLleguenAMano() = runTest {
        val tv = FakeTv(mutableMapOf("com.android.systemui" to true))
        val fakePlan = DebloatPlan(listOf(PlanStep("com.android.systemui", "x", "x", Risk.LOW, "x", true, AdbCommands.disableUser("com.android.systemui"), AdbCommands.enable("com.android.systemui"))), emptyList())
        val r = DebloatRunner(tv).apply(fakePlan)
        assertNotNull(r.error)
        assertTrue(tv.log.isEmpty())
        assertTrue(tv.enabled["com.android.systemui"]!!)
    }
}
