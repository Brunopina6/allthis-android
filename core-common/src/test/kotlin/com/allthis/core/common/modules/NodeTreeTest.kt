package com.allthis.core.common.modules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Integridad del árbol nodo → subnodo → función: sin duplicados, sin huérfanos y coherente con ModuleCatalog. */
class NodeTreeTest {
    private val all = NodeTree.all

    @Test fun idsYCodigosUnicos() {
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.code }.toSet().size)
    }

    @Test fun jerarquiaDeDosNivelesSinHuerfanos() {
        all.forEach { n ->
            if (n.kind == NodeKind.AREA) {
                assertEquals("${n.id} es área y no debe tener padre", null, n.parent)
            } else {
                val parent = NodeTree.byId(n.parent!!)
                assertNotNull("${n.id}: padre ${n.parent} no existe", parent)
                assertEquals("${n.id}: su padre debe ser un área", NodeKind.AREA, parent!!.kind)
            }
        }
        NodeTree.all.filter { it.kind == NodeKind.AREA }.forEach { a ->
            assertTrue("${a.id} no tiene subnodos", NodeTree.children(a.id).isNotEmpty())
        }
    }

    @Test fun dependenciasExistenYSinCiclos() {
        all.forEach { n -> n.dependsOn.forEach { assertNotNull("${n.id} depende de $it, que no existe", NodeTree.byId(it)) } }
        fun visit(id: String, path: Set<String>) {
            assertFalse("Ciclo de dependencias: $path → $id", id in path)
            NodeTree.byId(id)!!.dependsOn.forEach { visit(it, path + id) }
        }
        all.forEach { visit(it.id, emptySet()) }
    }

    @Test fun cadaNodoDelCatalogoTieneSuSitioEnElArbol() {
        ModuleCatalog.all.forEach { m ->
            assertTrue("${m.id} no aparece en el árbol", NodeTree.nodesOfModule(m.id).isNotEmpty())
        }
        // Lo que sale en Inicio tiene un área principal (un módulo Gradle puede alimentar a varias: el lector QR
        // vive en Documentos pero cuelga de Herramientas; la jerarquía es funcional).
        ModuleCatalog.all.filter { it.showOnHome }.forEach { m ->
            assertNotNull("${m.id} sin área principal", NodeTree.areaOfModule(m.id))
        }
        assertEquals(NodeIds.AREA_FILES, NodeTree.areaOfModule(ModuleIds.DOCUMENTS))
        assertEquals(NodeIds.AREA_TOOLS, NodeTree.byId("tools.qr")!!.parent)
    }

    @Test fun destinosApuntanANodosReales() {
        all.mapNotNull { it.target }.forEach { t -> assertNotNull("Destino ${t.moduleId} inexistente", ModuleCatalog.byId(t.moduleId)) }
        all.mapNotNull { it.moduleId }.forEach { assertNotNull("moduleId $it inexistente", ModuleCatalog.byId(it)) }
    }

    @Test fun lasPrevistasNoSeAbrenYLasImplementadasSi() {
        all.filter { it.status == ModuleStatus.PLANNED }.forEach {
            assertFalse("${it.id} está previsto y no debe abrirse", it.usable)
            assertTrue("${it.id} previsto sin funciones previstas", it.kind == NodeKind.AREA || it.planned.isNotEmpty())
        }
        all.filter { it.kind == NodeKind.SUBNODE && it.status == ModuleStatus.IMPLEMENTED }.forEach {
            assertTrue("${it.id} implementado sin destino", it.usable)
            assertTrue("${it.id} implementado sin funciones", it.functions.isNotEmpty())
        }
    }

    @Test fun permisosSoloDeNodosExistentes() {
        NodeTree.permissionKeys.forEach { assertNotNull("Permisos de $it, que no existe", NodeTree.byId(it)) }
        assertTrue(NodePermission.LOCATION in NodeTree.permissionsOf("garage.fuel"))
    }

    @Test fun aparcamientoCuelgaDeMiGaraje() {
        assertEquals(NodeIds.AREA_GARAGE, NodeTree.byId("garage.parking")!!.parent)
        assertEquals(NodeIds.AREA_GARAGE, NodeTree.areaOfModule(ModuleIds.MOBILITY))
    }

    @Test fun desactivarUnModuloOcultaSusSubnodos() {
        assertEquals(6, NodeTree.usableChildren(NodeIds.AREA_GARAGE, emptySet()).size)
        // 0.9.21: aparcamiento y trayectos son nodos propios: apagar Movilidad no los quita, y apagarlos todos vacía el área.
        assertEquals(listOf("garage.parking", "garage.trips"), NodeTree.usableChildren(NodeIds.AREA_GARAGE, setOf(ModuleIds.MOBILITY)).map { it.id })
        assertTrue(NodeTree.usableChildren(NodeIds.AREA_GARAGE, setOf(ModuleIds.MOBILITY, ModuleIds.PARKING, ModuleIds.DRIVES)).isEmpty())
        // El subnodo del banco abre Finanzas: si Finanzas está apagado, tampoco se ofrece.
        assertEquals(listOf("finance.lent"), NodeTree.usableChildren(NodeIds.AREA_FINANCE, setOf(ModuleIds.FINANCES)).map { it.id })
        assertTrue(NodeTree.usableChildren(NodeIds.AREA_MAIL, emptySet()).isEmpty())
        assertFalse(NodeTree.homeAreas.any { it.id == NodeIds.AREA_SYSTEM })
    }
}

class HomeTilesTest {
    @Test fun inicioMuestraAreasConContenidoYNadaPrevisto() {
        val ids = HomeTiles.build(emptySet(), emptyList(), emptyList()).map { it.id }
        assertTrue(NodeIds.AREA_GARAGE in ids)
        assertTrue("Viajes ya tiene contenido (0.9.18)", NodeIds.AREA_TRAVEL in ids)
        assertFalse(NodeIds.AREA_MAIL in ids)
        assertFalse(NodeIds.AREA_SYSTEM in ids)
    }

    @Test fun areaConUnSoloDestinoAbreDirectoYConVariosAbreElArea() {
        val tiles = HomeTiles.build(emptySet(), emptyList(), emptyList()).associateBy { it.id }
        // 0.9.20: Trabajo tiene también «Fichaje y horas», así que abre el área; sin el fichaje, abre Trabajo directamente.
        assertEquals(null, tiles.getValue(NodeIds.AREA_WORK).open)
        assertEquals(NodeTarget(ModuleIds.WORK), HomeTiles.build(setOf(ModuleIds.CLOCK), emptyList(), emptyList()).single { it.id == NodeIds.AREA_WORK }.open)
        // Finanzas y el banco abren la misma pantalla; desde 0.9.18 también está «Dinero prestado»: se abre el área.
        assertEquals(null, tiles.getValue(NodeIds.AREA_FINANCE).open)
        assertEquals(NodeTarget(ModuleIds.FINANCES), HomeTiles.build(setOf(ModuleIds.DEBTS), emptyList(), emptyList()).single { it.id == NodeIds.AREA_FINANCE }.open)
        assertEquals(null, tiles.getValue(NodeIds.AREA_GARAGE).open)
    }

    @Test fun subnodoFijadoApareceYAbreSuPestana() {
        val tiles = HomeTiles.build(emptySet(), listOf("garage.fuel", "garage.parking", "no.existe"), emptyList())
        // 0.9.21: el aparcamiento ya está implementado, así que también se puede fijar; lo que no existe no aparece.
        val pins = tiles.filter { it.pinned }
        assertEquals(listOf("garage.fuel", "garage.parking"), pins.map { it.id })
        assertEquals(NodeTarget(ModuleIds.MOBILITY, "STATIONS"), pins[0].open)
        assertEquals(NodeTarget(ModuleIds.PARKING), pins[1].open)
        // Si se desactiva el módulo, desaparece también el fijado (sin borrar nada).
        assertTrue(HomeTiles.build(setOf(ModuleIds.MOBILITY), listOf("garage.fuel"), emptyList()).none { it.pinned })
        assertTrue(HomeTiles.build(setOf(ModuleIds.PARKING), listOf("garage.parking"), emptyList()).none { it.pinned })
    }

    @Test fun respetaElOrdenAntiguoPorModulos() {
        val tiles = HomeTiles.build(emptySet(), emptyList(), listOf(ModuleIds.AI, ModuleIds.MOBILITY, ModuleIds.NOTES))
        assertEquals(listOf(NodeIds.AREA_AI, NodeIds.AREA_GARAGE, NodeIds.AREA_MIND), tiles.take(3).map { it.id })
    }

    @Test fun desactivarTodoUnAreaLaQuita() {
        // Con solo Trabajo apagado el área sigue (está el fichaje); apagando los dos, desaparece.
        assertTrue(NodeIds.AREA_WORK in HomeTiles.build(setOf(ModuleIds.WORK), emptyList(), emptyList()).map { it.id })
        val ids = HomeTiles.build(setOf(ModuleIds.WORK, ModuleIds.CLOCK), emptyList(), emptyList()).map { it.id }
        assertFalse(NodeIds.AREA_WORK in ids)
    }

    // ---------------- Modo sencillo (A1)
    @Test fun modoSencilloMuestraSoloLosBasicosYAbreCadaUno() {
        val basics = listOf("agenda.calendar", "agenda.reminders", "mind.notes", "shopping.list", "tools.qr", "files.documents")
        val tiles = HomeTiles.simple(emptySet(), basics, emptyList(), emptyList())
        assertEquals(basics, tiles.map { it.id })
        assertTrue(tiles.all { it.simple && !it.pinned && it.open != null })
        assertEquals(ModuleIds.CALENDAR, tiles.first().open!!.moduleId)
    }

    @Test fun modoSencilloOmiteLoDesactivadoYNuncaQuedaVacio() {
        val tiles = HomeTiles.simple(setOf(ModuleIds.NOTES), listOf("mind.notes", "agenda.reminders", "no.existe"), emptyList(), emptyList())
        assertEquals(listOf("agenda.reminders"), tiles.map { it.id })
        val none = HomeTiles.simple(setOf(ModuleIds.NOTES), listOf("mind.notes"), emptyList(), emptyList())
        assertEquals("sin básicos usables vuelve a las áreas", HomeTiles.build(setOf(ModuleIds.NOTES), emptyList(), emptyList()).map { it.id }, none.map { it.id })
        assertFalse(HomeTiles.simpleChoices(setOf(ModuleIds.NOTES)).any { it.id == "mind.notes" })
    }

    @Test fun nodosDeA1EstanImplementadosYAbrenSuPantalla() {
        listOf("agenda.routines" to ModuleIds.ROUTINES, "agenda.errands" to ModuleIds.ERRANDS, "agenda.lasttime" to ModuleIds.LASTTIME, "agenda.daily" to ModuleIds.SUMMARY)
            .forEach { (node, module) ->
                val n = NodeTree.byId(node)!!
                assertEquals(node, module, n.target?.moduleId)
                assertTrue(node, n in NodeTree.usableChildren(NodeIds.AREA_AGENDA, emptySet()))
            }
    }

    @Test fun nodosDeA2EstanEnHerramientasYAbrenSuPantalla() {
        listOf("tools.qr" to ModuleIds.QR, "tools.qrgen" to ModuleIds.QRGEN, "tools.calc" to ModuleIds.CALC, "tools.timers" to ModuleIds.TIMERS)
            .forEach { (node, module) ->
                val n = NodeTree.byId(node)!!
                assertEquals(node, NodeIds.AREA_TOOLS, n.parent)
                assertEquals(node, module, n.target?.moduleId)
                assertEquals(node, ":feature-tools", ModuleCatalog.byId(module)!!.gradleModule)
                assertTrue(node, n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, emptySet()))
            }
        // Desactivar el lector oculta solo su subnodo, no el resto de herramientas.
        val rest = NodeTree.usableChildren(NodeIds.AREA_TOOLS, setOf(ModuleIds.QR)).map { it.id }
        assertFalse("tools.qr" in rest); assertTrue("tools.timers" in rest)
    }
}

class RecordNodesTest {
    @Test fun registrosPersonalesEstanImplementadosYAbrenSuPantalla() {
        listOf(
            "home.lent" to ModuleIds.LENT, "home.whereis" to ModuleIds.WHEREIS, "home.plants" to ModuleIds.PLANTS,
            "family.pets" to ModuleIds.PETS, "family.gifts" to ModuleIds.GIFTS, "finance.lent" to ModuleIds.DEBTS,
            "travel.trips" to ModuleIds.TRIPS, "mind.journal" to ModuleIds.JOURNAL, "agenda.goals" to ModuleIds.GOALS,
            "health.cycle" to ModuleIds.CYCLE,
        ).forEach { (node, module) ->
            val n = NodeTree.byId(node)!!
            assertEquals(node, ModuleStatus.IMPLEMENTED, n.status)
            assertEquals(node, module, n.target?.moduleId)
            // Dinero prestado (repartos) y viajes (itinerario) cambiaron en 0.9.19.
            assertEquals(node, if (node == "finance.lent" || node == "travel.trips") "0.9.19" else "0.9.18", n.version)
            assertEquals(node, ":feature-records", ModuleCatalog.byId(module)!!.gradleModule)
            assertTrue(node, n in NodeTree.usableChildren(n.parent!!, emptySet()))
        }
        // Desactivar un registro oculta solo su subnodo.
        val home = NodeTree.usableChildren(NodeIds.AREA_HOME, setOf(ModuleIds.PLANTS)).map { it.id }
        assertFalse("home.plants" in home); assertTrue("home.lent" in home)
        // El ciclo menstrual cuelga de Salud y se puede proteger con huella (sale en Inicio y no está previsto).
        assertEquals(NodeIds.AREA_HEALTH, NodeTree.byId("health.cycle")!!.parent)
        assertTrue(ModuleCatalog.byId(ModuleIds.CYCLE)!!.showOnHome)
    }

    @Test fun nodosDe0919ApuntanASuModuloYYaNoEstanPrevistos() {
        listOf(
            Triple("home.pantry", ModuleIds.PANTRY, "NODE-DES"),
            Triple("shopping.prices", ModuleIds.WISHLIST, "NODE-PRC"),
            Triple("health.emergency", ModuleIds.EMERGENCY, "NODE-EME"),
        ).forEach { (node, module, code) ->
            val n = NodeTree.byId(node)!!
            assertEquals(node, ModuleStatus.IMPLEMENTED, n.status)
            assertEquals(node, module, n.moduleId)
            assertEquals(node, module, n.target?.moduleId)
            assertEquals(node, code, n.code)
            assertEquals(node, code, ModuleCatalog.byId(module)!!.diagnosticId)
            assertEquals(node, "0.9.19", n.version)
            assertEquals(node, ":feature-records", ModuleCatalog.byId(module)!!.gradleModule)
            assertTrue(node, n in NodeTree.usableChildren(n.parent!!, emptySet()))
            assertEquals(node, listOf(node), NodeTree.nodesOfModule(module).map { it.id })
        }
        assertEquals(NodeIds.AREA_HOME, NodeTree.byId("home.pantry")!!.parent)
        assertEquals(NodeIds.AREA_SHOPPING, NodeTree.byId("shopping.prices")!!.parent)
        assertEquals(NodeIds.AREA_HEALTH, NodeTree.byId("health.emergency")!!.parent)
        // Lo que queda por hacer sigue en «planned»; lo hecho ya no.
        // 0.9.20: las recetas y el menú semanal ya tienen su propio subnodo.
        assertTrue(NodeTree.byId("home.pantry")!!.planned.isEmpty())
        assertEquals(listOf("Comparar supermercados"), NodeTree.byId("shopping.prices")!!.planned)
        assertFalse("Ficha de emergencia" in NodeTree.byId("health.main")!!.planned)
        assertFalse("Repartos entre varios" in NodeTree.byId("finance.lent")!!.planned)
        assertTrue("Repartos entre varios" in NodeTree.byId("finance.lent")!!.functions)
        assertTrue("Itinerario por días" in NodeTree.byId("travel.trips")!!.functions)
        // Desactivar la ficha de emergencia oculta solo su subnodo.
        val health = NodeTree.usableChildren(NodeIds.AREA_HEALTH, setOf(ModuleIds.EMERGENCY)).map { it.id }
        assertFalse("health.emergency" in health); assertTrue("health.cycle" in health)
    }

    @Test fun nodosDe0920RecetasSuministrosYFichaje() {
        listOf(
            Triple("home.recipes", ModuleIds.RECIPES, "NODE-RCT"),
            Triple("home.supplies", ModuleIds.SUPPLIES, "NODE-SUM"),
            Triple("work.clock", ModuleIds.CLOCK, "NODE-FIC"),
        ).forEach { (node, module, code) ->
            val n = NodeTree.byId(node)!!
            assertEquals(node, ModuleStatus.IMPLEMENTED, n.status)
            assertEquals(node, module, n.moduleId)
            assertEquals(node, module, n.target?.moduleId)
            assertEquals(node, code, n.code)
            assertEquals(node, code, ModuleCatalog.byId(module)!!.diagnosticId)
            assertEquals(node, "0.9.20", n.version)
            assertEquals(node, ":feature-records", ModuleCatalog.byId(module)!!.gradleModule)
            assertTrue(node, n in NodeTree.usableChildren(n.parent!!, emptySet()))
            assertEquals(node, listOf(node), NodeTree.nodesOfModule(module).map { it.id })
        }
        assertEquals(NodeIds.AREA_HOME, NodeTree.byId("home.recipes")!!.parent)
        assertEquals(NodeIds.AREA_HOME, NodeTree.byId("home.supplies")!!.parent)
        assertEquals(NodeIds.AREA_WORK, NodeTree.byId("work.clock")!!.parent)
        assertEquals("Fichaje y horas", NodeTree.byId("work.clock")!!.name)
        // Lo que no existe sigue previsto («Pronto»); lo hecho ya no.
        assertEquals(listOf("Precio oficial de la luz por horas", "Lecturas con OCR"), NodeTree.byId("home.supplies")!!.planned)
        assertEquals(listOf("Proponer entrada y salida por ubicación"), NodeTree.byId("work.clock")!!.planned)
        assertTrue(NodeTree.byId("home.recipes")!!.planned.isEmpty())
        assertTrue("home.pantry" in NodeTree.byId("home.recipes")!!.dependsOn)
        // Desactivar las recetas oculta solo su subnodo; la despensa sigue.
        val home = NodeTree.usableChildren(NodeIds.AREA_HOME, setOf(ModuleIds.RECIPES)).map { it.id }
        assertFalse("home.recipes" in home); assertTrue("home.pantry" in home); assertTrue("home.supplies" in home)
        assertEquals(listOf("work.main"), NodeTree.usableChildren(NodeIds.AREA_WORK, setOf(ModuleIds.CLOCK)).map { it.id })
    }

    @Test fun nodosDe0921AparcamientoYTrayectosEnMiGaraje() {
        listOf(
            Triple("garage.parking", ModuleIds.PARKING, "NODE-APC"),
            Triple("garage.trips", ModuleIds.DRIVES, "NODE-TRY"),
        ).forEach { (node, module, code) ->
            val n = NodeTree.byId(node)!!
            assertEquals(node, NodeIds.AREA_GARAGE, n.parent)
            assertEquals(node, ModuleStatus.IMPLEMENTED, n.status)
            assertEquals(node, module, n.moduleId)
            assertEquals(node, module, n.target?.moduleId)
            assertEquals(node, code, n.code)
            assertEquals(node, code, ModuleCatalog.byId(module)!!.diagnosticId)
            assertEquals(node, "0.9.21", n.version)
            // Viven en el módulo Gradle del garaje (no en feature-records) y piden Bluetooth y ubicación.
            assertEquals(node, ":feature-mobility", ModuleCatalog.byId(module)!!.gradleModule)
            assertTrue(node, NodePermission.BLUETOOTH in NodeTree.permissionsOf(node))
            assertTrue(node, NodePermission.BACKGROUND_LOCATION in NodeTree.permissionsOf(node))
            assertTrue(node, n in NodeTree.usableChildren(NodeIds.AREA_GARAGE, emptySet()))
            assertEquals(node, listOf(node), NodeTree.nodesOfModule(module).map { it.id })
            assertTrue(node, "system.places" in n.dependsOn)
        }
        // «Trayectos» no se confunde con «Viajes» (otro nodo, otro módulo).
        assertEquals(ModuleIds.TRIPS, NodeTree.byId("travel.trips")!!.moduleId)
        // Lo que no existe sigue previsto: no hay ruta GPS ni mapa propio del aparcamiento.
        assertEquals(listOf("Distancia real por carretera"), NodeTree.byId("garage.trips")!!.planned)
        assertEquals(listOf("Mapa dentro de la app"), NodeTree.byId("garage.parking")!!.planned)
        assertTrue("Parquímetro con aviso" in NodeTree.byId("garage.parking")!!.functions)
        // Desactivar el aparcamiento oculta solo su subnodo.
        val garage = NodeTree.usableChildren(NodeIds.AREA_GARAGE, setOf(ModuleIds.PARKING)).map { it.id }
        assertFalse("garage.parking" in garage); assertTrue("garage.trips" in garage); assertTrue("garage.fuel" in garage)
    }
}

class CleanDroidNodeTest {
    @Test fun cleanDroidImplementadoConLoQueExisteYLoPrevistoAparte() {
        val n = NodeTree.byId("tools.cleandroid")!!
        assertEquals(ModuleStatus.IMPLEMENTED, n.status)
        assertEquals("NODE-CLN", n.code)
        assertEquals(NodeIds.AREA_TOOLS, n.parent)
        assertEquals(ModuleIds.CLEANDROID, n.moduleId)
        assertEquals(NodeTarget(ModuleIds.CLEANDROID), n.target)
        assertEquals(":feature-cleandroid", n.gradleModule)
        val m = ModuleCatalog.byId(ModuleIds.CLEANDROID)!!
        assertEquals("NODE-CLN", m.diagnosticId)
        assertEquals(":feature-cleandroid", m.gradleModule)
        assertTrue(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, emptySet()))
        assertFalse(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, setOf(ModuleIds.CLEANDROID)))
        assertEquals(listOf("tools.cleandroid"), NodeTree.nodesOfModule(ModuleIds.CLEANDROID).map { it.id })
        // Lo que no existe en esta entrega sigue previsto, sin presentarse como hecho.
        listOf("Cachés de apps (Shizuku o ADB)", "Residuos de apps desinstaladas", "SystemCleaner",
            "Media Squeeze", "Programar análisis", "Papelera propia con cuarentena").forEach {
            assertTrue("$it debe seguir previsto", it in n.planned)
            assertFalse("$it no puede estar entre las funciones", it in n.functions)
        }
        assertTrue("Revisión a mano y papelera del sistema" in n.functions)
        assertFalse(n.functions.any { "cuarentena" in it.lowercase() || "shizuku" in it.lowercase() })
        assertEquals(listOf(NodePermission.MEDIA, NodePermission.USAGE_ACCESS), NodeTree.permissionsOf("tools.cleandroid"))
        // Los demás dominios de la ampliación siguen previstos.
    }
}

class DeviceToolsNodeTest {
    @Test fun deviceToolsImplementadoConLoRealYLoPrevistoAparte() {
        val n = NodeTree.byId("tools.device")!!
        assertEquals(ModuleStatus.IMPLEMENTED, n.status)
        assertEquals("NODE-DEV", n.code)
        assertEquals(NodeIds.AREA_TOOLS, n.parent)
        assertEquals(ModuleIds.DEVICETOOLS, n.moduleId)
        assertEquals(NodeTarget(ModuleIds.DEVICETOOLS), n.target)
        assertEquals(":feature-devicetools", n.gradleModule)
        val m = ModuleCatalog.byId(ModuleIds.DEVICETOOLS)!!
        assertEquals("NODE-DEV", m.diagnosticId)
        assertEquals(":feature-devicetools", m.gradleModule)
        assertTrue(m.canDisable)
        assertTrue(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, emptySet()))
        assertFalse(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, setOf(ModuleIds.DEVICETOOLS)))
        assertEquals(listOf("tools.device"), NodeTree.nodesOfModule(ModuleIds.DEVICETOOLS).map { it.id })
        // Lo que no existe sigue previsto: el emparejamiento TLS (dadb no lo implementa), la IA y Ollama.
        listOf("Emparejamiento con código", "Asistente con IA y Ollama", "Complemento separado").forEach {
            assertTrue("$it debe seguir previsto", it in n.planned)
            assertFalse("$it no puede estar entre las funciones", it in n.functions)
        }
        assertFalse(n.functions.any { f -> listOf("ia", "ollama", "emparejamiento", "root").any { it in f.lowercase().split(' ', '(', ')') } })
        assertTrue("Optimización reversible" in n.functions)
        assertTrue(NodeTree.permissionsOf("tools.device").isEmpty())
    }
}

class CyberLabNodeTest {
    @Test fun cyberLabImplementadoConLoPrevistoAparte() {
        val n = NodeTree.byId("tools.cyberlab")!!
        assertEquals(ModuleStatus.IMPLEMENTED, n.status)
        assertEquals("NODE-CYB", n.code)
        assertEquals(NodeIds.AREA_TOOLS, n.parent)
        assertEquals(ModuleIds.CYBERLAB, n.moduleId)
        assertEquals(NodeTarget(ModuleIds.CYBERLAB), n.target)
        assertEquals(":feature-cyberlab", n.gradleModule)
        val m = ModuleCatalog.byId(ModuleIds.CYBERLAB)!!
        assertEquals("NODE-CYB", m.diagnosticId)
        assertEquals(":feature-cyberlab", m.gradleModule)
        assertTrue(ModuleCatalog.isUsable(ModuleIds.CYBERLAB))
        assertEquals(listOf("tools.cyberlab"), NodeTree.nodesOfModule(ModuleIds.CYBERLAB).map { it.id })
        assertTrue("system.scan" in n.dependsOn)
        // Lo que no existe sigue previsto y no se repite entre las funciones.
        listOf("Monitor de conexiones (VPN local)", "Cortafuegos y bloqueo DNS", "Motor profesional externo (Nmap, YARA…)", "Laboratorio CTF local", "Exportar informes a PDF")
            .forEach { assertTrue("$it debe seguir previsto", it in n.planned) }
        assertTrue(n.planned.none { p -> n.functions.any { it.startsWith(p) } })
        assertTrue(n.functions.any { it.startsWith("Puertos de un equipo autorizado") })
        assertFalse(n.functions.any { "vpn local" in it.lowercase() || "nmap" in it.lowercase() || "pdf" in it.lowercase() })
        assertEquals(listOf(NodePermission.LOCATION), NodeTree.permissionsOf("tools.cyberlab"))
        assertTrue(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, emptySet()))
        val rest = NodeTree.usableChildren(NodeIds.AREA_TOOLS, setOf(ModuleIds.CYBERLAB)).map { it.id }
        assertFalse("tools.cyberlab" in rest); assertTrue("tools.iptv" in rest)
    }
}

class IptvNodeTest {
    @Test fun iptvAnalyzerImplementadoEnHerramientas() {
        val n = NodeTree.byId("tools.iptv")!!
        assertEquals(ModuleStatus.IMPLEMENTED, n.status)
        assertEquals(NodeIds.AREA_TOOLS, n.parent)
        assertEquals("NODE-IPT", n.code)
        assertEquals(ModuleIds.IPTV, n.moduleId)
        assertEquals(NodeTarget(ModuleIds.IPTV), n.target)
        assertEquals(":feature-iptv", n.gradleModule)
        val m = ModuleCatalog.byId(ModuleIds.IPTV)!!
        assertEquals("NODE-IPT", m.diagnosticId)
        assertEquals(":feature-iptv", m.gradleModule)
        assertTrue(ModuleCatalog.isUsable(ModuleIds.IPTV))
        assertEquals(listOf("tools.iptv"), NodeTree.nodesOfModule(ModuleIds.IPTV).map { it.id })
        assertTrue("system.scan" in n.dependsOn)
        // Lo hecho está en functions; lo que falta sigue previsto («Pronto»), sin repetirse.
        assertTrue(n.functions.any { it.startsWith("Diagnóstico de listas autorizadas") })
        assertTrue(n.functions.any { it.startsWith("Exportar a M3U") })
        assertTrue("Guía de programación (EPG)" in n.planned)
        assertTrue(n.planned.none { p -> n.functions.any { it.startsWith(p) } })
        assertTrue(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, emptySet()))
        // Desactivarlo oculta solo su subnodo.
        val rest = NodeTree.usableChildren(NodeIds.AREA_TOOLS, setOf(ModuleIds.IPTV)).map { it.id }
        assertFalse("tools.iptv" in rest); assertTrue("tools.qr" in rest)
    }
}

class FileFinderNodeTest {
    @Test fun fileFinderImplementadoConFuentesSinApiOficialPrevistas() {
        val n = NodeTree.byId("tools.finder")!!
        assertEquals(ModuleStatus.IMPLEMENTED, n.status)
        assertEquals("NODE-FND", n.code)
        assertEquals(NodeIds.AREA_TOOLS, n.parent)
        assertEquals(ModuleIds.FINDER, n.moduleId)
        assertEquals(NodeTarget(ModuleIds.FINDER), n.target)
        assertEquals(":feature-finder", n.gradleModule)
        val m = ModuleCatalog.byId(ModuleIds.FINDER)!!
        assertEquals("NODE-FND", m.diagnosticId)
        assertEquals(":feature-finder", m.gradleModule)
        assertEquals(ModuleStatus.IMPLEMENTED, m.status)
        assertTrue(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, emptySet()))
        assertFalse(n in NodeTree.usableChildren(NodeIds.AREA_TOOLS, setOf(ModuleIds.FINDER)))
        assertEquals(listOf("tools.finder"), NodeTree.nodesOfModule(ModuleIds.FINDER).map { it.id })
        // Lo implementado existe de verdad; Reddit, Telegram y la web siguen previstos y no salen como funciones.
        assertTrue("Búsqueda en GitHub (API oficial)" in n.functions)
        assertTrue("Avisos de versiones nuevas" in n.functions)
        listOf("Reddit (requiere API oficial)", "Telegram (requiere API oficial)", "Buscador web").forEach {
            assertTrue("$it debe seguir previsto", it in n.planned)
            assertFalse("$it no puede estar entre las funciones", it in n.functions)
        }
        assertFalse(n.functions.any { "reddit" in it.lowercase() || "telegram" in it.lowercase() || "scraping" in it.lowercase() })
        assertEquals(listOf(NodePermission.NOTIFICATIONS), NodeTree.permissionsOf("tools.finder"))
        n.dependsOn.forEach { assertNotNull(NodeTree.byId(it)) }
    }
}
