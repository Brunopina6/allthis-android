package com.allthis.feature.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Security
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.modules.ModuleStatus
import com.allthis.core.common.modules.NodeEntry
import com.allthis.core.common.modules.NodeKind
import com.allthis.core.common.modules.NodeTarget
import com.allthis.core.common.modules.NodeTree
import com.allthis.core.data.AllThisData
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch


class NodeHubViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val prefs: StateFlow<UserPrefs> = data.prefs.prefs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPrefs())
    fun setPinned(id: String, pinned: Boolean) = viewModelScope.launch { data.prefs.setNodePinned(id, pinned) }
}

/**
 * Pantalla de un NODO PRINCIPAL (p. ej. «Mi garaje»): sus subnodos con lo que hacen, para entrar o fijarlos en Inicio.
 * Los previstos se muestran como «Pronto» y no se abren: no hay pantallas simuladas.
 */
@Composable
fun NodeHubScreen(areaId: String, onBack: () -> Unit, openTarget: (NodeTarget) -> Unit, vm: NodeHubViewModel = viewModel { NodeHubViewModel() }) {
    val p by vm.prefs.collectAsStateWithLifecycle()
    NodeHubContent(areaId, p, onBack, openTarget, vm::setPinned)
}

@Composable
fun NodeHubContent(areaId: String, p: UserPrefs, onBack: () -> Unit, openTarget: (NodeTarget) -> Unit, setPinned: (String, Boolean) -> Unit) {
    val area = NodeTree.byId(areaId)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar(area?.name ?: "Sección", onBack, icon = nodeStyle(areaId).icon)
        if (area == null || area.kind != NodeKind.AREA) {
            Text("Esta sección no existe.", Modifier.fillMaxWidth().then(Modifier), color = AllThisColors.InkSoft)
            return@Column
        }
        val usable = NodeTree.usableChildren(areaId, p.disabledModules)
        val all = NodeTree.children(areaId).filter { it.kind == NodeKind.SUBNODE }
        val off = all.filter { it.status != ModuleStatus.PLANNED && it !in usable }
        val planned = all.filter { it.status == ModuleStatus.PLANNED }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(usable, key = { it.id }) { n ->
                SubnodeCard(n, pinned = n.id in p.pinnedNodes, onOpen = { n.target?.let(openTarget) }, onPin = { setPinned(n.id, it) })
            }
            if (off.isNotEmpty()) item(key = "off") {
                Text(
                    "Desactivado en Ajustes › Módulos: " + off.joinToString(", ") { it.name } + ". Sus datos se conservan.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                )
            }
            if (planned.isNotEmpty()) {
                item(key = "planned-h") {
                    Text("Próximamente", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.InkSoft)
                }
                items(planned, key = { it.id }) { n -> SubnodeCard(n, pinned = false, onOpen = null, onPin = null) }
            }
        }
    }
}

@Composable
private fun SubnodeCard(n: NodeEntry, pinned: Boolean, onOpen: (() -> Unit)?, onPin: ((Boolean) -> Unit)?) {
    val s = nodeStyle(n.id)
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(s.icon, s.container, s.accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                val now = n.functions.joinToString(" · ")
                if (now.isNotBlank()) Text(now, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                if (n.planned.isNotEmpty()) {
                    Text(
                        (if (onOpen == null) "" else "Pronto: ") + n.planned.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
                    )
                }
            }
            if (onPin != null) {
                Box(Modifier.size(44.dp).clip(CircleShape).pressable { onPin(!pinned) }, contentAlignment = Alignment.Center) {
                    Icon(
                        AllThisIcons.Pin, if (pinned) "Quitar de Inicio" else "Fijar en Inicio",
                        tint = if (pinned) AllThisColors.SageDark else AllThisColors.Outline,
                    )
                }
            } else {
                Pill("Pronto")
            }
        }
    }
}
