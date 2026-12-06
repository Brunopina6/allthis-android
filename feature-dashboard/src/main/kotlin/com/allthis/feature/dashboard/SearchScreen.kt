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
import androidx.compose.material3.IconButton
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import com.allthis.core.data.repository.SearchResults
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow<SearchCategory?>(null)
    /** Módulos protegidos que siguen bloqueados en esta sesión: sus resultados nunca se muestran. */
    val locked: StateFlow<Set<String>> = data.access.locked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val results: StateFlow<SearchResults> = combine(query.debounce(150), filter, data.search.indexVersion, data.access.locked) { q, f, _, l -> Triple(q, f, l) }
        .mapLatest { (q, f, l) -> data.search.search(q, f, l) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchResults.Empty)
    val suggestions: StateFlow<List<String>> = combine(query.debounce(120), data.access.locked) { q, l -> q to l }
        .mapLatest { (q, l) -> data.search.suggestions(q, locked = l) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Historial guardado solo en el teléfono; se puede borrar en cualquier momento. */
    val history = data.search.observeHistory().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun remember() = viewModelScope.launch { data.search.remember(query.value) }
    fun forget(q: String) = viewModelScope.launch { data.search.forget(q) }
    fun clearHistory() = viewModelScope.launch { data.search.clearHistory() }
}

data class SearchActions(
    val onBack: () -> Unit,
    val openEvent: (Long) -> Unit,
    val openTasks: () -> Unit,
    val openNote: (Long) -> Unit,
    val openDocument: (Long) -> Unit,
    val openInbox: () -> Unit,
    /** Finanzas: (tipo, id) con tipo transaction | subscription | loan | receipt. */
    val openFinance: (String?, Long) -> Unit = { _, _ -> },
    /** Trabajo: (tipo, id) con tipo payslip | absence. */
    val openWork: (String?, Long) -> Unit = { _, _ -> },
    /** Garaje: (tipo, id) con tipo vehicle | log. */
    val openGarage: (String?, Long) -> Unit = { _, _ -> },
    val openShopping: () -> Unit = {},
    val openPlaces: () -> Unit = {},
    /** Fase 6: abre el módulo (familia, salud, hogar, pedidos). */
    val openModule: (String) -> Unit = {},
    /** Abre el lector de códigos QR con la cámara. */
    val openScan: (() -> Unit)? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(actions: SearchActions, initialQuery: String = "", vm: SearchViewModel = viewModel { SearchViewModel() }) {
    // Texto dictado desde Inicio: se busca directamente.
    LaunchedEffect(initialQuery) { if (initialQuery.isNotBlank() && vm.query.value.isBlank()) vm.query.value = initialQuery }
    val q by vm.query.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val suggestions by vm.suggestions.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun open(hit: SearchHit) {
        vm.remember()
        when (hit.category) {
            SearchCategory.EVENTS -> actions.openEvent(hit.id)
            SearchCategory.TASKS -> actions.openTasks()
            SearchCategory.NOTES -> actions.openNote(hit.id)
            SearchCategory.DOCUMENTS -> actions.openDocument(hit.id)
            SearchCategory.INBOX -> actions.openInbox()
            SearchCategory.FINANCE -> actions.openFinance(hit.kind, hit.id)
            SearchCategory.WORK -> actions.openWork(hit.kind, hit.id)
            SearchCategory.MOBILITY -> actions.openGarage(hit.kind, hit.id)
            SearchCategory.SHOPPING -> actions.openShopping()
            SearchCategory.PLACES -> actions.openPlaces()
            SearchCategory.FAMILY -> actions.openModule(com.allthis.core.common.modules.ModuleIds.FAMILY)
            SearchCategory.HEALTH -> actions.openModule(com.allthis.core.common.modules.ModuleIds.HEALTH)
            SearchCategory.HOME -> actions.openModule(com.allthis.core.common.modules.ModuleIds.HOME)
            SearchCategory.ORDERS -> actions.openModule(com.allthis.core.common.modules.ModuleIds.ORDERS)
            SearchCategory.ERRANDS -> actions.openModule(com.allthis.core.common.modules.ModuleIds.ERRANDS)
            SearchCategory.LASTTIME -> actions.openModule(com.allthis.core.common.modules.ModuleIds.LASTTIME)
            SearchCategory.ROUTINES -> actions.openModule(com.allthis.core.common.modules.ModuleIds.ROUTINES)
            // Registros personales: [kind] es el nodo que lo abre (objetos prestados, plantas, viajes…).
            SearchCategory.RECORDS -> hit.kind?.let { actions.openModule(it) }
        }
    }
    val locked by vm.locked.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var authError by remember { mutableStateOf<String?>(null) }
    fun unlock() {
        val activity = com.allthis.core.security.DeviceAuth.findActivity(context) ?: return
        scope.launch {
            when (val r = com.allthis.core.security.DeviceAuth.unlockAll(activity, locked, "Desbloquear módulos protegidos", "Para buscar también en ellos")) {
                is com.allthis.core.security.AuthResult.Error -> authError = r.message
                else -> authError = null
            }
        }
    }
    Column(Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding().imePadding()) {
        val voice = rememberVoiceSearch { vm.query.value = it }
        ScreenTopBar("Buscar", actions.onBack, icon = AllThisIcons.Search)
        AllThisTextField(q, { vm.query.value = it }, "Buscar en AllThis", Modifier.padding(horizontal = 16.dp).focusRequester(focus), leading = AllThisIcons.Search, placeholder = "Ej.: factura lavadora, nómina julio, cumpleaños 2027…",
            trailing = {
                Row {
                    IconButton(onClick = voice) { Icon(AllThisIcons.Mic, "Buscar por voz", tint = AllThisColors.Sage) }
                    actions.openScan?.let { scan -> IconButton(onClick = scan) { Icon(AllThisIcons.Qr, "Leer un código QR", tint = AllThisColors.Sage) } }
                }
            },
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterPill("Todo", filter == null) { vm.filter.value = null }
            SearchCategory.entries.forEach { c -> FilterPill(shortLabel(c), filter == c) { vm.filter.value = if (filter == c) null else c } }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (q.isNotBlank() && suggestions.isNotEmpty()) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { s -> Pill(s, Modifier.pressable { vm.query.value = "$s " }, AllThisColors.Surface, AllThisColors.InkSoft, AllThisIcons.Search) }
                }
            }
            if (q.isBlank()) {
                if (history.isNotEmpty()) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Búsquedas recientes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.weight(1f))
                        Text("Borrar", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark, modifier = Modifier.clip(RoundedCornerShape(8.dp)).pressable { vm.clearHistory() }.padding(6.dp))
                    }
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        history.forEach { h -> Pill(h, Modifier.pressable { vm.query.value = h }, icon = AllThisIcons.History) }
                    }
                }
                item {
                    Text(
                        "Busca en cuentas atrás, tareas, notas, documentos (incluido el texto leído de fotos y PDF), tu bandeja, finanzas y trabajo. Funciona sin Internet, ignora acentos, tolera errores de escritura y entiende meses y años («nómina julio», «2027»).",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft,
                    )
                }
            } else if (results.isEmpty) {
                item { EmptyState(AllThisIcons.Search, "Sin resultados", "No hay nada que coincida con «$q».", Modifier.fillMaxWidth()) }
            }
            if (locked.isNotEmpty()) item(key = "locked") {
                // No se dice si hay coincidencias en los módulos bloqueados (eso ya revelaría información).
                AllThisCard(Modifier.fillMaxWidth().pressable { unlock() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(AllThisIcons.Lock, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Hay módulos protegidos", style = MaterialTheme.typography.titleMedium)
                            Text(authError ?: "No se buscan hasta que los desbloquees. Toca para usar tu huella o PIN.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Icon(AllThisIcons.LockOpen, null, tint = AllThisColors.SageDark)
                    }
                }
            }
            results.correctedQuery?.let { c -> item { Text("Mostrando resultados de «$c»", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.SageDark) } }
            results.groups.forEach { (cat, hits) ->
                item(key = cat.name) {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        Text("${cat.label} · ${hits.size}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.InkMuted)
                        hits.take(30).forEach { h ->
                            val pal = EventPalettes.byKey(h.colorKey)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { open(h) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                when (cat) {
                                    SearchCategory.EVENTS -> IconBadge(AllThisIcons.Countdown, pal.container, pal.accent, size = 38.dp)
                                    SearchCategory.TASKS -> IconBadge(AllThisIcons.Reminders, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 38.dp)
                                    SearchCategory.NOTES -> IconBadge(AllThisIcons.Note, pal.container, pal.accent, size = 38.dp)
                                    SearchCategory.DOCUMENTS -> IconBadge(AllThisIcons.Files, AllThisColors.TealContainer, AllThisColors.Teal, size = 38.dp)
                                    SearchCategory.INBOX -> IconBadge(AllThisIcons.Mind, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 38.dp)
                                    SearchCategory.FINANCE -> IconBadge(financeIcon(h.kind), AllThisColors.SageContainer, AllThisColors.SageDeep, size = 38.dp)
                                    SearchCategory.WORK -> IconBadge(if (h.kind == "absence") AllThisIcons.Absence else AllThisIcons.Payslip, AllThisColors.PeachContainer, AllThisColors.Peach, size = 38.dp)
                                    SearchCategory.MOBILITY -> IconBadge(if (h.kind == "vehicle") AllThisIcons.Car else AllThisIcons.Build, AllThisColors.BlueContainer, AllThisColors.Blue, size = 38.dp)
                                    SearchCategory.SHOPPING -> IconBadge(AllThisIcons.Cart, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 38.dp)
                                    SearchCategory.PLACES -> IconBadge(AllThisIcons.Place, AllThisColors.PinkContainer, AllThisColors.Pink, size = 38.dp)
                                    SearchCategory.FAMILY -> IconBadge(AllThisIcons.Family, AllThisColors.YellowContainer, AllThisColors.Yellow, size = 38.dp)
                                    SearchCategory.HEALTH -> IconBadge(if (h.kind == "med") AllThisIcons.Medication else AllThisIcons.Health, AllThisColors.PinkContainer, AllThisColors.Pink, size = 38.dp)
                                    SearchCategory.HOME -> IconBadge(if (h.kind == "item") AllThisIcons.Inventory else AllThisIcons.Build, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 38.dp)
                                    SearchCategory.ORDERS -> IconBadge(AllThisIcons.Delivery, AllThisColors.LavenderContainer, AllThisColors.Lavender, size = 38.dp)
                                    SearchCategory.ERRANDS -> IconBadge(AllThisIcons.Files, AllThisColors.PeachContainer, AllThisColors.Peach, size = 38.dp)
                                    SearchCategory.LASTTIME -> IconBadge(AllThisIcons.Reminders, AllThisColors.TealContainer, AllThisColors.Teal, size = 38.dp)
                                    SearchCategory.ROUTINES -> IconBadge(AllThisIcons.Reminders, AllThisColors.SageContainer, AllThisColors.SageDeep, size = 38.dp)
                                    SearchCategory.RECORDS -> { val st = nodeStyle(recordNode(h.kind)); IconBadge(st.icon, st.container, st.accent, size = 38.dp) }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(h.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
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

private fun shortLabel(c: SearchCategory) = when (c) {
    SearchCategory.EVENTS -> "Eventos"; SearchCategory.TASKS -> "Tareas"; SearchCategory.NOTES -> "Notas"
    SearchCategory.DOCUMENTS -> "Documentos"; SearchCategory.INBOX -> "Bandeja"
    SearchCategory.FINANCE -> "Finanzas"; SearchCategory.WORK -> "Trabajo"
    SearchCategory.MOBILITY -> "Garaje"; SearchCategory.SHOPPING -> "Compra"; SearchCategory.PLACES -> "Lugares"
    SearchCategory.FAMILY -> "Familia"; SearchCategory.HEALTH -> "Salud"; SearchCategory.HOME -> "Hogar"; SearchCategory.ORDERS -> "Pedidos"
    SearchCategory.ERRANDS -> "Gestiones"; SearchCategory.LASTTIME -> "Última vez"; SearchCategory.ROUTINES -> "Rutinas"; SearchCategory.RECORDS -> "Registros"
}

private fun financeIcon(kind: String?) = when (kind) {
    "subscription" -> AllThisIcons.Subscriptions; "loan" -> AllThisIcons.Loan; "receipt" -> AllThisIcons.Receipt; else -> AllThisIcons.Wallet
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Pill(label, Modifier.pressable(onClick = onClick), if (selected) AllThisColors.SageContainer else AllThisColors.Surface, if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft, if (selected) AllThisIcons.Check else null)
}

/** Subnodo del árbol de un nodo de registros (para usar su mismo icono y color). */
private fun recordNode(moduleId: String?) =
    com.allthis.core.common.modules.NodeTree.all.firstOrNull { it.kind == com.allthis.core.common.modules.NodeKind.SUBNODE && it.moduleId == moduleId }?.id ?: ""
