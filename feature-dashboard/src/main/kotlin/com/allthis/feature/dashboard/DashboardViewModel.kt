package com.allthis.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.common.modules.ModuleCatalog
import com.allthis.core.common.modules.ModuleDescriptor
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.prefs.UserPrefs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardState(
    val loaded: Boolean = false,
    val events: List<CountdownEvent> = emptyList(),
    val tasks: List<TaskItem> = emptyList(),
    val prefs: UserPrefs = UserPrefs(),
) {
    val activeEvents get() = events.filter { it.status == EventStatus.ACTIVE }
    val isEmpty get() = loaded && events.isEmpty() && tasks.isEmpty()

    /** Módulos visibles en la rejilla, en el orden elegido por el usuario. */
    val tiles: List<ModuleDescriptor>
        get() {
            val visible = ModuleCatalog.all.filter { it.showOnHome && it.id !in prefs.disabledModules }
            if (prefs.tileOrder.isEmpty()) return visible
            return visible.sortedBy { prefs.tileOrder.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        }
}

class DashboardViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val state: StateFlow<DashboardState> = combine(data.events.observeEvents(), data.tasks.observeTasks(), data.prefs.prefs) { e, t, p ->
        DashboardState(true, e, t, p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    init { viewModelScope.launch { data.events.processDueCycles() } }

    /** Completar es SIEMPRE una acción manual del usuario. */
    fun toggleTask(id: Long, done: Boolean) = viewModelScope.launch { data.tasks.setDone(id, done) }
    fun loadDemo() = viewModelScope.launch { data.demo.seed() }
}
