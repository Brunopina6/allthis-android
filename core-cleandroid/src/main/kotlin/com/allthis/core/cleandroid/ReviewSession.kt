package com.allthis.core.cleandroid

enum class ReviewDecision { KEEP, TRASH }

/** Elemento que se revisa a mano (tipo «Swiper»): su veredicto decide si se puede mandar a la papelera. */
data class ReviewItem(val id: String, val sizeBytes: Long, val verdict: Verdict)

/**
 * Revisión a mano, uno a uno. Nada sale de aquí hasta que el usuario confirma (y después Android vuelve a pedir
 * confirmación). Se puede deshacer cualquier decisión antes de confirmar. Un elemento sin acción (protegido o
 * desconocido) nunca entra en la lista para la papelera, aunque se intente.
 */
class ReviewSession(items: List<ReviewItem>) {
    val items: List<ReviewItem> = items.filter { it.verdict.actionable }.distinctBy { it.id }
    private val decisions = LinkedHashMap<String, ReviewDecision>()
    private val history = ArrayDeque<String>()

    val position: Int get() = items.indexOfFirst { it.id !in decisions }.let { if (it < 0) items.size else it }
    val current: ReviewItem? get() = items.getOrNull(position)
    val finished: Boolean get() = current == null
    val reviewed: Int get() = decisions.size
    val canUndo: Boolean get() = history.isNotEmpty()

    fun keep() = decide(ReviewDecision.KEEP)
    fun trash() = decide(ReviewDecision.TRASH)

    private fun decide(d: ReviewDecision): Boolean {
        val item = current ?: return false
        decisions[item.id] = d
        history.addLast(item.id)
        return true
    }

    /** Deshace la última decisión: ese elemento vuelve a ser el actual. */
    fun undo(): ReviewItem? {
        val id = history.removeLastOrNull() ?: return null
        decisions.remove(id)
        return items.first { it.id == id }
    }

    fun decisionOf(id: String): ReviewDecision? = decisions[id]

    /** Lo que el usuario ha decidido mandar a la papelera, en orden y solo si tiene acción. */
    val toTrash: List<ReviewItem> get() = items.filter { decisions[it.id] == ReviewDecision.TRASH && it.verdict.actionable }
    val toTrashBytes: Long get() = toTrash.sumOf { it.sizeBytes }
}

/**
 * Lote desmarcable: empieza con lo «seguro regenerable» marcado y todo se puede desmarcar. Lo que no tiene acción no se
 * puede marcar nunca.
 */
class TrashSelection(items: List<ReviewItem>) {
    private val byId = items.associateBy { it.id }
    private val selected = LinkedHashSet(items.filter { it.verdict.preselected }.map { it.id })

    fun isSelected(id: String) = id in selected
    fun canSelect(id: String) = byId[id]?.verdict?.actionable == true

    fun toggle(id: String): Boolean {
        if (!canSelect(id)) return false
        if (!selected.remove(id)) selected += id
        return true
    }

    fun clear() = selected.clear()
    val chosen: List<ReviewItem> get() = TrashGuard.allowed(selected.mapNotNull { byId[it] })
    val chosenBytes: Long get() = chosen.sumOf { it.sizeBytes }
}

/** Última barrera antes de pedir la papelera del sistema: vuelve a comprobar cada veredicto y quita lo que no tenga acción. */
object TrashGuard {
    /** Máximo por petición al sistema (el diálogo de Android debe seguir siendo legible). */
    const val MAX_PER_REQUEST = 200

    fun allowed(items: List<ReviewItem>): List<ReviewItem> =
        items.filter { it.verdict.action == CleanAction.SYSTEM_TRASH && !it.verdict.rejected && it.verdict.safety != SafetyClass.PROTECTED && it.verdict.safety != SafetyClass.UNKNOWN }
            .distinctBy { it.id }
            .take(MAX_PER_REQUEST)
}
