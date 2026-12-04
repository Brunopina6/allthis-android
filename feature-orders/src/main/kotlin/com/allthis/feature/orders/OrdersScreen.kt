package com.allthis.feature.orders

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.Order
import com.allthis.core.data.model.WarrantyEntry
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.organize.DeadlineState
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.OrderStatus
import java.time.LocalDate

internal const val ORDERS_NOTE = "El seguimiento es manual: AllThis no consulta a tiendas ni transportistas. " +
    "Plazos orientativos: 14 días para devolver compras a distancia desde la entrega y 3 años de garantía legal en productos nuevos (España). " +
    "Revisa las condiciones de cada tienda."

private enum class OrdersTab(val label: String, val icon: ImageVector) {
    ORDERS("Pedidos", AllThisIcons.Delivery),
    WARRANTIES("Garantías", AllThisIcons.Warranty),
}

/** Lo que muestra la pantalla: la lista o el editor de un pedido (nuevo o existente). */
private sealed interface OrdersView {
    data object Main : OrdersView
    data class Edit(val order: Order?) : OrdersView
}

internal fun dayMonth(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}"
internal fun dateText(d: LocalDate) = "${d.dayOfMonth}/${d.monthValue}/${d.year}"

/** Colores pastel por estado del plazo. */
internal fun deadlineColors(state: DeadlineState): Pair<Color, Color> = when (state) {
    DeadlineState.OK -> AllThisColors.SageContainer to AllThisColors.SageDeep
    DeadlineState.SOON -> AllThisColors.YellowContainer to AllThisColors.Yellow
    DeadlineState.LAST_DAYS -> AllThisColors.PinkContainer to AllThisColors.Pink
    DeadlineState.EXPIRED -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

private fun statusColors(s: OrderStatus): Pair<Color, Color> = when (s) {
    OrderStatus.ORDERED -> AllThisColors.LavenderContainer to AllThisColors.Lavender
    OrderStatus.SHIPPED, OrderStatus.OUT_FOR_DELIVERY -> AllThisColors.BlueContainer to AllThisColors.Blue
    OrderStatus.DELIVERED -> AllThisColors.SageContainer to AllThisColors.SageDeep
    OrderStatus.RETURN_REQUESTED -> AllThisColors.PeachContainer to AllThisColors.Peach
    OrderStatus.RETURNED, OrderStatus.CANCELLED -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
}

/** NODE-PED · Pedidos y garantías. */
@Composable
fun OrdersScreen(onBack: () -> Unit, vm: OrdersViewModel = viewModel { OrdersViewModel() }) {
    var tab by rememberSaveable { mutableStateOf(OrdersTab.ORDERS) }
    var view by remember { mutableStateOf<OrdersView>(OrdersView.Main) }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }
    BackHandler(enabled = view is OrdersView.Edit) { view = OrdersView.Main }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        when (val v = view) {
            is OrdersView.Edit -> {
                ScreenTopBar(if (v.order == null) "Nuevo pedido" else "Editar pedido", { view = OrdersView.Main }, icon = AllThisIcons.Delivery)
                OrderEditor(v.order, vm, onDone = { view = OrdersView.Main })
            }
            OrdersView.Main -> {
                ScreenTopBar("Pedidos y garantías", onBack, icon = AllThisIcons.Delivery)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrdersTab.entries.forEach { t ->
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
                            Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal),
                                color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                        }
                    }
                }
                message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
                Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
                    when (tab) {
                        OrdersTab.ORDERS -> OrdersTabContent(vm, add = { view = OrdersView.Edit(null) }, edit = { view = OrdersView.Edit(it) })
                        OrdersTab.WARRANTIES -> WarrantiesTabContent(vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteCard() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AllThisColors.BlueContainer).padding(14.dp)) {
        Icon(AllThisIcons.Info, null, tint = AllThisColors.Blue, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(ORDERS_NOTE, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
    }
}

@Composable
private fun OrdersTabContent(vm: OrdersViewModel, add: () -> Unit, edit: (Order) -> Unit) {
    val orders by vm.orders.collectAsStateWithLifecycle()
    val today = remember { vm.today() }
    val list = orders.orEmpty()
    val open = list.filter { it.status.open }.sortedWith(compareBy(nullsLast()) { it.expectedDate })
    val closed = list.filter { !it.status.open }.sortedByDescending { it.deliveredDate ?: it.orderDate }
    var toDelete by remember { mutableStateOf<Order?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { PrimaryButton("Añadir pedido", add, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
        if (orders != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Delivery, "Sin pedidos", "Apunta tus compras en línea para seguir la entrega, el plazo de devolución y la garantía.")
        }
        if (open.isNotEmpty()) {
            item { SectionTitle("En camino · ${open.size}") }
            items(open, key = { "o-${it.id}" }) { o -> OrderCard(o, today, vm, { edit(o) }, { toDelete = o }) }
        }
        if (closed.isNotEmpty()) {
            item { SectionTitle("Recibidos y cerrados · ${closed.size}") }
            items(closed, key = { "c-${it.id}" }) { o -> OrderCard(o, today, vm, { edit(o) }, { toDelete = o }) }
        }
        item { NoteCard() }
    }

    toDelete?.let { o ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Eliminar «${o.product}»?") },
            text = { Text("Se borran el pedido y sus avisos. El gasto, si lo pasaste a Finanzas, se conserva allí.") },
            confirmButton = { TextButton({ vm.delete(o.id); toDelete = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderCard(o: Order, today: LocalDate, vm: OrdersViewModel, edit: () -> Unit, delete: () -> Unit) {
    val context = LocalContext.current
    var statusMenu by remember { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(AllThisIcons.Delivery, statusColors(o.status).first, statusColors(o.status).second, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(o.product, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                val sub = listOfNotNull(o.store.ifBlank { null }, o.orderNumber.ifBlank { null }?.let { "Nº $it" }, if (o.isDemo) "Ejemplo" else null).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
            o.amountCents?.let { Text(Money.format(it), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink) }
        }
        Spacer(Modifier.size(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val (sc, sf) = statusColors(o.status)
            Pill(o.status.label, container = sc, content = sf)
            if (o.status.open) o.expectedDate?.let { Pill("Llega el ${dayMonth(it)}", icon = AllThisIcons.CalendarToday) }
            if (o.status == OrderStatus.DELIVERED) {
                val d = Deadlines.of(o.returnDeadline, today, soonDays = 7)
                if (d != null) {
                    val (bg, fg) = deadlineColors(d.state)
                    Pill("Devolución: ${Deadlines.describe(d)}", container = bg, content = fg, icon = AllThisIcons.Undo)
                } else if (o.deliveredDate == null) Pill("Sin fecha de entrega")
            }
            if (o.carrier.isNotBlank()) Pill(o.carrier, icon = AllThisIcons.Route)
        }
        if (o.trackingNumber.isNotBlank()) Text("Seguimiento: ${o.trackingNumber}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            if (o.status.open && o.status != OrderStatus.RETURN_REQUESTED) SubtleButton("Recibido", { vm.markDelivered(o.id) }, icon = AllThisIcons.Check)
            val url = o.trackingUrl.trim()
            if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                SubtleButton("Seguimiento", {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: ActivityNotFoundException) {
                        vm.message.value = "No hay ninguna aplicación para abrir el enlace"
                    }
                }, icon = AllThisIcons.OpenExternal)
            }
            Box {
                SubtleButton("Estado", { statusMenu = true }, icon = AllThisIcons.Tune)
                DropdownMenu(statusMenu, { statusMenu = false }) {
                    OrderStatus.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.label, fontWeight = if (s == o.status) FontWeight.SemiBold else FontWeight.Normal) },
                            onClick = { statusMenu = false; if (s != o.status) vm.setStatus(o.id, s) },
                            leadingIcon = if (s == o.status) { { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDeep) } } else null,
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            IconAction(AllThisIcons.Edit, "Editar ${o.product}", edit)
            IconAction(AllThisIcons.Delete, "Eliminar ${o.product}", delete)
        }
    }
}

@Composable
private fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).semantics { role = Role.Button }.pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = AllThisColors.InkMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun WarrantiesTabContent(vm: OrdersViewModel) {
    val warranties by vm.warranties.collectAsStateWithLifecycle()
    val list = warranties.orEmpty()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (warranties != null && list.isEmpty()) item {
            EmptyState(AllThisIcons.Warranty, "Sin garantías",
                "Las garantías salen de tus pedidos (desde la entrega o la compra) y de los objetos del inventario de Hogar con fecha de compra y meses de garantía.")
        }
        items(list, key = { "${it.source.name}-${it.id}" }) { w -> WarrantyCard(w) }
        item { NoteCard() }
    }
}

@Composable
private fun WarrantyCard(w: WarrantyEntry) {
    val (bg, fg) = deadlineColors(w.deadline.state)
    AllThisCard(Modifier.fillMaxWidth().semantics { contentDescription = "Garantía de ${w.title}" }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(if (w.source == WarrantyEntry.Source.HOME) AllThisIcons.Inventory else AllThisIcons.Delivery, bg, fg, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(w.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(listOfNotNull(w.store.ifBlank { null }, w.source.label).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            }
        }
        Spacer(Modifier.size(10.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Hasta el ${dateText(w.end)}", icon = AllThisIcons.CalendarToday)
            Pill(Deadlines.describe(w.deadline), container = bg, content = fg)
        }
    }
}
