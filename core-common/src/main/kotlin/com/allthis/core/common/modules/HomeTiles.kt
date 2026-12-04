package com.allthis.core.common.modules

/**
 * Acceso de Inicio: un área (nodo principal) o un subnodo que el usuario ha fijado.
 * [open] es el destino directo si el área solo tiene un sitio al que ir; si es null, se abre la pantalla del área.
 */
data class HomeTile(val node: NodeEntry, val children: List<NodeEntry>, val pinned: Boolean, val simple: Boolean = false) {
    val id get() = node.id
    val open: NodeTarget? get() = if (pinned || simple) node.target else children.mapNotNull { it.target }.distinct().singleOrNull()
}

object HomeTiles {
    /**
     * Áreas con algo usable y subnodos fijados, en el orden del usuario.
     * [order] puede contener ids antiguos de módulo (antes de los nodos principales): un área toma la posición
     * del primero de sus módulos que aparezca, así nadie pierde el orden que tenía.
     */
    fun build(disabledModules: Set<String>, pinned: Collection<String>, order: List<String>): List<HomeTile> {
        val areas = NodeTree.homeAreas.mapNotNull { a ->
            NodeTree.usableChildren(a.id, disabledModules).takeIf { it.isNotEmpty() }?.let { HomeTile(a, it, pinned = false) }
        }
        val pins = pinned.mapNotNull { NodeTree.byId(it) }
            .filter { n -> n.kind == NodeKind.SUBNODE && n.parent?.let { p -> NodeTree.usableChildren(p, disabledModules).contains(n) } == true }
            .map { HomeTile(it, emptyList(), pinned = true) }
        val tiles = areas + pins
        if (order.isEmpty()) return tiles
        fun rank(t: HomeTile): Int {
            val keys = listOf(t.id) + if (t.pinned) emptyList() else t.children.mapNotNull { it.moduleId }
            return keys.map { order.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: Int.MAX_VALUE
        }
        return tiles.sortedBy(::rank)
    }

    /**
     * Modo sencillo: solo los apartados básicos elegidos, en su orden, cada uno abre su pantalla directamente.
     * Los que estén desactivados o no existan se omiten; si no queda ninguno, se vuelve a las áreas de siempre.
     */
    fun simple(disabledModules: Set<String>, nodes: List<String>, pinned: Collection<String>, order: List<String>): List<HomeTile> {
        val tiles = nodes.distinct().mapNotNull { NodeTree.byId(it) }
            .filter { n -> n.kind == NodeKind.SUBNODE && n.target != null && n.parent?.let { p -> NodeTree.usableChildren(p, disabledModules).contains(n) } == true }
            .map { HomeTile(it, emptyList(), pinned = false, simple = true) }
        return tiles.ifEmpty { build(disabledModules, pinned, order) }
    }

    /** Subnodos que se pueden elegir para el modo sencillo (los que abren una pantalla y están activos). */
    fun simpleChoices(disabledModules: Set<String>): List<NodeEntry> =
        NodeTree.homeAreas.flatMap { a -> NodeTree.usableChildren(a.id, disabledModules) }.filter { it.target != null }.distinctBy { it.id }
}
