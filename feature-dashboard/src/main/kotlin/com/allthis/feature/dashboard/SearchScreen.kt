package com.allthis.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.AllThisData
import com.allthis.core.data.repository.SearchCategory
import com.allthis.core.data.repository.SearchHit
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.EventPalettes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(data: AllThisData = AllThisData.get) : ViewModel() {
    val query = MutableStateFlow("")
    val results = query.debounce(120).flatMapLatest { data.search.search(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    /** Historial de la sesión (no se persiste para no guardar búsquedas personales sin necesidad). */
    val history = mutableStateListOf<String>()
}

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenEvent: (Long) -> Unit,
    onOpenTasks: () -> Unit,
    onOpenNote: (Long) -> Unit,
    vm: SearchViewModel = viewModel { SearchViewModel() },
) {
    val q by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun open(hit: SearchHit) {
        if (q.isNotBlank() && q !in vm.history) vm.history.add(0, q)
        when (hit.category) {
            SearchCategory.EVENTS -> onOpenEvent(hit.id)
            SearchCategory.TASKS -> onOpenTasks()
            SearchCategory.NOTES -> onOpenNote(hit.id)
        }
    }
    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding()) {
        ScreenTopBar("Buscar", onBack, icon = AllThisIcons.Search)
        AllThisTextField(q, { vm.query.value = it }, "Buscar en AllThis", Modifier.padding(horizontal = 16.dp).focusRequester(focus), leading = AllThisIcons.Search, placeholder = "Ej.: cumpleaños febrero, viaje 2027…")
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (q.isBlank()) {
                if (vm.history.isNotEmpty()) item {
                    Text("Búsquedas recientes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        vm.history.take(5).forEach { h -> Pill(h, Modifier.pressable { vm.query.value = h }) }
                    }
                }
                item {
                    Text(
                        "Busca en cuentas atrás, tareas, recordatorios y notas. Funciona sin Internet, ignora acentos y entiende meses y años («cumpleaños marzo», «2027»).",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
                    )
                }
            } else if (results.isEmpty()) {
                item { EmptyState(AllThisIcons.Search, "Sin resultados", "No hay nada que coincida con «$q».", Modifier.fillMaxWidth()) }
            }
            results.forEach { (cat, hits) ->
                item(key = cat.name) {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text("${cat.label} · ${hits.size}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.InkMuted)
                        hits.take(30).forEach { h ->
                            val pal = EventPalettes.byKey(h.colorKey)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { open(h) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconBadge(
                                    when (cat) { SearchCategory.EVENTS -> AllThisIcons.Countdown; SearchCategory.TASKS -> AllThisIcons.Reminders; SearchCategory.NOTES -> AllThisIcons.Note },
                                    pal.container, pal.accent, size = 38.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(h.title, style = MaterialTheme.typography.titleMedium)
                                    if (h.subtitle.isNotBlank()) Text(h.subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
                                }
                                Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}
