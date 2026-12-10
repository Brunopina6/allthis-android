package com.allthis.ios.data

import com.allthis.core.common.modules.ModuleStatus
import com.allthis.core.common.modules.NodeEntry
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.common.modules.NodeKind
import com.allthis.core.common.modules.NodeTarget
import com.allthis.core.common.modules.NodeTree

/**
 * Nodos que solo existen en el iPhone. El árbol de módulos ([NodeTree]) es el de Android y no se toca desde aquí (Android es de solo
 * lectura): estos nodos se suman a él en las pantallas de área, el buscador («Ir a»), «Seguir donde lo dejaste» y el bloqueo por nodo.
 */
object OwnNodes {
    /** Centro de automatizaciones (10-dic): catálogo de atajos, recetas y atajos propios de AllThis. */
    internal const val SHORTCUTS = "auto.shortcuts"

    val all: List<NodeEntry> = listOf(
        NodeEntry(
            SHORTCUTS, "NODE-ATJ", "Centro de automatizaciones", NodeKind.SUBNODE, NodeIds.AREA_AUTOMATIONS, ModuleStatus.IMPLEMENTED,
            functions = listOf("Catálogo de atajos con autor y procedencia", "Buscador en español", "Recetas y atajos propios de AllThis"),
            target = NodeTarget("automations"), version = "iPhone 0.13",
        ),
    )

    /** El nodo, sea del árbol de Android o de los del iPhone. */
    fun byId(id: String): NodeEntry? = NodeTree.byId(id) ?: all.firstOrNull { it.id == id }

    /** Hijos de un área: los del árbol y, detrás, los del iPhone. */
    fun children(parentId: String): List<NodeEntry> = NodeTree.children(parentId) + all.filter { it.parent == parentId }

    /** Todos los nodos (árbol de Android + los del iPhone). */
    val everything: List<NodeEntry> get() = NodeTree.all + all

    /**
     * Lo que hace un apartado en el iPhone cuando no es lo del árbol de Android (0.14): «Gastos desde avisos del banco» no lee
     * notificaciones como en Android, sino que recibe los pagos de Apple Pay por una automatización de Atajos.
     */
    private val iosFunctions: Map<String, List<String>> = mapOf(
        "finance.bank" to listOf("Pagos con Apple Pay mediante Atajos", "Avisos del banco con Atajos (experimental)", "Sin duplicados"),
    )

    /** Funciones que se enseñan de un apartado: las del iPhone si son distintas; si no, las del árbol. */
    fun functionsOf(n: NodeEntry): List<String> = iosFunctions[n.id] ?: n.functions
}
