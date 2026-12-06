package com.allthis.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.modules.HomeTiles
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.security.ModuleAccess
import com.allthis.core.finance.BudgetStatus
import com.allthis.core.finance.Budgets
import com.allthis.core.finance.FinanceStats
import com.allthis.core.finance.TxStatus
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Resumen de finanzas del mes para Inicio (solo si el módulo no está bloqueado). */
data class FinanceGlance(val monthSpentCents: Long, val sentence: String?, val budget: BudgetStatus?, val budgetName: String?, val toReview: Int)

data class DashboardState(
    val loaded: Boolean = false,
    val events: List<CountdownEvent> = emptyList(),
    val tasks: List<TaskItem> = emptyList(),
    val prefs: UserPrefs = UserPrefs(),
    /** Módulos protegidos y bloqueados ahora: su contenido no se muestra en Inicio. */
    val locked: Set<String> = emptySet(),
    val finance: FinanceGlance? = null,
) {
    val eventsLocked get() = ModuleAccess.anyLocked(locked, listOf(ModuleIds.COUNTDOWN, ModuleIds.CALENDAR))
    val tasksLocked get() = ModuleAccess.anyLocked(locked, listOf(ModuleIds.REMINDERS, ModuleIds.CALENDAR))
    val financeLocked get() = ModuleIds.FINANCES in locked
    val activeEvents get() = events.filter { it.status == EventStatus.ACTIVE }
    val isEmpty get() = loaded && locked.isEmpty() && events.isEmpty() && tasks.isEmpty() && finance == null

    /** Módulos visibles en la rejilla, en el orden elegido por el usuario. */
    val tiles: List<HomeTile> get() = if (prefs.simpleMode) HomeTiles.simple(prefs.disabledModules, prefs.simpleNodes, prefs.pinnedNodes, prefs.tileOrder)
        else HomeTiles.build(prefs.disabledModules, prefs.pinnedNodes, prefs.tileOrder)
}

class DashboardViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val glance = combine(data.finance.observeTransactions(), data.finance.observeBudgets(), data.finance.observeCategories()) { txs, budgets, cats ->
        if (txs.isEmpty() && budgets.isEmpty()) return@combine null
        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        val facts = txs.map { it.fact() }
        val names = cats.associate { it.key to it.name }
        val worst = budgets.filter { it.active }.map { Budgets.status(it.def(), facts, ym) }.maxByOrNull { it.fraction }
        FinanceGlance(
            FinanceStats.totals(facts, ym.atDay(1), today).netExpenses,
            FinanceStats.summary(facts, today) { names[it] ?: it }.firstOrNull(),
            worst, worst?.budget?.categoryKey?.let { names[it] ?: it } ?: worst?.let { "Gasto total" },
            txs.count { it.status == TxStatus.REVIEW || it.status == TxStatus.DUPLICATE },
        )
    }

    val state: StateFlow<DashboardState> = combine(data.events.observeEvents(), data.tasks.observeTasks(), data.prefs.prefs, data.access.locked, glance) { e, t, p, locked, g ->
        val s = DashboardState(true, e, t, p, locked, g)
        // Lo protegido y bloqueado no llega a la interfaz (ni a «Necesita tu atención»).
        s.copy(
            events = if (s.eventsLocked) emptyList() else e,
            tasks = if (s.tasksLocked) emptyList() else t,
            finance = if (s.financeLocked || ModuleIds.FINANCES in p.disabledModules) null else g,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    init { viewModelScope.launch { data.events.processDueCycles() } }

    /** Completar es SIEMPRE una acción manual del usuario. */
    fun toggleTask(id: Long, done: Boolean) = viewModelScope.launch { data.tasks.setDone(id, done) }
    /** Vista previa del diseño nuevo de Inicio (se activa y desactiva desde el menú; no cambia ningún dato). */
    fun setHomePreview(v: Boolean) = viewModelScope.launch { data.prefs.setHomePreview(v) }
    fun setHomePalette(key: String) = viewModelScope.launch { data.prefs.setHomePalette(key) }
    fun loadDemo() = viewModelScope.launch { data.demo.seed(); data.demo4.seed(); data.demo5.seed(); data.demo6.seed(); data.demo7.seed(); data.demoA2.seed(); data.demoRecords.seed() }
}
