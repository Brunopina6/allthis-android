package com.allthis.feature.countdown

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventStatus
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors

private val tabs = listOf("Mis eventos", "Próximos", "Completados")

@Composable
fun CountdownListScreen(
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onBack: (() -> Unit)?,
    vm: CountdownListViewModel = viewModel { CountdownListViewModel() },
) {
    val events by vm.events.collectAsStateWithLifecycle()
    val now by rememberNow(60_000)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    CountdownListContent(events, now, tab, { tab = it }, onOpen, onCreate, onBack)
}

@Composable
fun CountdownListContent(
    events: List<CountdownEvent>?,
    now: Long,
    tab: Int,
    onTab: (Int) -> Unit,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onBack: (() -> Unit)?,
) {
    val filtered = when (tab) {
        0 -> events.orEmpty().filter { it.status == EventStatus.ACTIVE }
        1 -> events.orEmpty().filter { it.status == EventStatus.ACTIVE && it.targetAt - now in 0..(30L * 86_400_000) }.sortedBy { it.targetAt }
        else -> events.orEmpty().filter { it.status == EventStatus.COMPLETED }.sortedByDescending { it.completedAt }
    }
    LazyColumn(
        Modifier.fillMaxSize().background(AllThisColors.Background).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTopBar("Cuenta atrás", onBack, icon = AllThisIcons.Countdown) {
                Box(
                    Modifier.padding(end = 8.dp).size(46.dp).softShadow(8.dp, CircleShape).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(AllThisColors.Sage, AllThisColors.SageDark)))
                        .pressable(onClick = onCreate),
                    contentAlignment = Alignment.Center,
                ) { Icon(AllThisIcons.Add, "Nueva cuenta atrás", tint = AllThisColors.OnAccent) }
            }
        }
        item { TabRow(tab, onTab) }
        if (events != null && filtered.isEmpty()) {
            item {
                EmptyState(
                    AllThisIcons.Countdown,
                    when (tab) { 0 -> "Aún no tienes cuentas atrás"; 1 -> "Nada en los próximos 30 días"; else -> "Sin acontecimientos completados" },
                    if (tab == 0) "Crea tu primer acontecimiento y mira cómo se llena su cápsula conforme se acerca." else "Aquí aparecerán cuando corresponda.",
                    Modifier.fillMaxWidth(),
                    action = if (tab == 0) ({ PrimaryButton("Crear cuenta atrás", onCreate, icon = AllThisIcons.Add, modifier = Modifier.padding(top = 8.dp)) }) else null,
                )
            }
        }
        items(filtered, key = { it.id }) { e ->
            EventListCard(e, now, onClick = { onOpen(e.id) }, modifier = Modifier.padding(horizontal = 16.dp).animateContentSize())
        }
        item { CapsuleLegend(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
    }
}

@Composable
private fun TabRow(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(999.dp)).background(AllThisColors.Surface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(999.dp))
                    .background(if (sel) AllThisColors.SageContainer else Color.Transparent)
                    .pressable { onSelect(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium), color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
            }
        }
    }
}
