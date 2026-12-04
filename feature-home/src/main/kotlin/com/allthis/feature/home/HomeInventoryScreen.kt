package com.allthis.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.HomeItem
import com.allthis.core.data.model.HomeLog
import com.allthis.core.data.model.HomeMaintenanceItem
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors

enum class HomeTab(val label: String, val icon: ImageVector) {
    INVENTORY("Inventario", AllThisIcons.List),
    MAINTENANCE("Mantenimiento", AllThisIcons.Build),
    HISTORY("Historial", AllThisIcons.History),
}

/** Formulario abierto encima de las pestañas. `null` dentro = nuevo. */
internal sealed interface HomeEditor {
    data class Item(val item: HomeItem?) : HomeEditor
    data class Maintenance(val m: HomeMaintenanceItem?) : HomeEditor
    data class Log(val l: HomeLog?) : HomeEditor
}

/** NODE-HOG · Hogar e inventario: objetos y garantías, mantenimiento periódico e historial. */
@Composable
fun HomeInventoryScreen(onBack: () -> Unit, vm: HomeViewModel = viewModel { HomeViewModel() }) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.INVENTORY) }
    var editor by remember { mutableStateOf<HomeEditor?>(null) }
    val message by vm.message.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val today = vm.today()
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }
    BackHandler(enabled = editor != null) { editor = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        ScreenTopBar("Hogar", { if (editor != null) editor = null else onBack() }, icon = AllThisIcons.Inventory)
        val e = editor
        if (e == null) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeTab.entries.forEach { t ->
                    val sel = t == tab
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                            .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
                            .semantics { role = Role.Tab; selected = sel }
                            .pressable { tab = t }.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(t.icon, null, tint = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                    }
                }
            }
        }
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
            when (e) {
                null -> when (tab) {
                    HomeTab.INVENTORY -> InventoryTab(vm, today) { editor = HomeEditor.Item(it) }
                    HomeTab.MAINTENANCE -> MaintenanceTab(vm, today) { editor = HomeEditor.Maintenance(it) }
                    HomeTab.HISTORY -> HistoryTab(vm) { editor = HomeEditor.Log(it) }
                }
                is HomeEditor.Item -> ItemEditor(e.item, vm, today) { editor = null }
                is HomeEditor.Maintenance -> MaintenanceEditor(e.m, items.orEmpty(), vm, today) { editor = null }
                is HomeEditor.Log -> LogEditor(e.l, items.orEmpty(), vm, today) { editor = null }
            }
        }
    }
}
