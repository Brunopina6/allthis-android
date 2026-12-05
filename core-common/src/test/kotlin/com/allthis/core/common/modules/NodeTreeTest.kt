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
        assertEquals(4, NodeTree.usableChildren(NodeIds.AREA_GARAGE, emptySet()).size)
        assertTrue(NodeTree.usableChildren(NodeIds.AREA_GARAGE, setOf(ModuleIds.MOBILITY)).isEmpty())
        // El subnodo del banco abre Finanzas: si Finanzas está apagado, tampoco se ofrece.
        assertTrue(NodeTree.usableChildren(NodeIds.AREA_FINANCE, setOf(ModuleIds.FINANCES)).isEmpty())
        assertTrue(NodeTree.usableChildren(NodeIds.AREA_TRAVEL, emptySet()).isEmpty())
        assertFalse(NodeTree.homeAreas.any { it.id == NodeIds.AREA_SYSTEM })
    }
}

class HomeTilesTest {
    @Test fun inicioMuestraAreasConContenidoYNadaPrevisto() {
        val ids = HomeTiles.build(emptySet(), emptyList(), emptyList()).map { it.id }
        assertTrue(NodeIds.AREA_GARAGE in ids)
        assertFalse(NodeIds.AREA_TRAVEL in ids)
        assertFalse(NodeIds.AREA_MAIL in ids)
        assertFalse(NodeIds.AREA_SYSTEM in ids)
    }

    @Test fun areaConUnSoloDestinoAbreDirectoYConVariosAbreElArea() {
        val tiles = HomeTiles.build(emptySet(), emptyList(), emptyList()).associateBy { it.id }
        assertEquals(NodeTarget(ModuleIds.WORK), tiles.getValue(NodeIds.AREA_WORK).open)
        // Finanzas y el banco abren la misma pantalla: se entra directo.
        assertEquals(NodeTarget(ModuleIds.FINANCES), tiles.getValue(NodeIds.AREA_FINANCE).open)
        assertEquals(null, tiles.getValue(NodeIds.AREA_GARAGE).open)
    }

    @Test fun subnodoFijadoApareceYAbreSuPestana() {
        val tiles = HomeTiles.build(emptySet(), listOf("garage.fuel", "garage.parking", "no.existe"), emptyList())
        val pin = tiles.single { it.pinned }
        assertEquals("garage.fuel", pin.id)
        assertEquals(NodeTarget(ModuleIds.MOBILITY, "STATIONS"), pin.open)
        // Si se desactiva el módulo, desaparece también el fijado (sin borrar nada).
        assertTrue(HomeTiles.build(setOf(ModuleIds.MOBILITY), listOf("garage.fuel"), emptyList()).none { it.pinned })
    }

    @Test fun respetaElOrdenAntiguoPorModulos() {
        val tiles = HomeTiles.build(emptySet(), emptyList(), listOf(ModuleIds.AI, ModuleIds.MOBILITY, ModuleIds.NOTES))
        assertEquals(listOf(NodeIds.AREA_AI, NodeIds.AREA_GARAGE, NodeIds.AREA_MIND), tiles.take(3).map { it.id })
    }

    @Test fun desactivarTodoUnAreaLaQuita() {
        val ids = HomeTiles.build(setOf(ModuleIds.WORK), emptyList(), emptyList()).map { it.id }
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
