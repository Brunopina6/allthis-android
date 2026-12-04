package com.allthis.feature.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.allthis.core.data.model.Order
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.finance.Money
import com.allthis.core.organize.Deadlines
import com.allthis.core.organize.OrderStatus
import java.time.LocalDate

/** Importe en euros escrito a mano → céntimos (solo positivos). */
private fun cents(s: String): Long? = Money.parse(s)?.takeIf { it > 0 }
private fun centsText(c: Long?): String = c?.let { "%d,%02d".format(it / 100, it % 100) } ?: ""
private fun intOrNull(s: String): Int? = s.filter { it.isDigit() }.take(4).toIntOrNull()

@Composable
private fun OptionalDate(label: String, value: LocalDate?, today: LocalDate, onChange: (LocalDate?) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
        Spacer(Modifier.size(4.dp))
        if (value == null) SubtleButton("Añadir fecha", { onChange(today) }, icon = AllThisIcons.CalendarToday)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { DateTimeRow(value, null, { onChange(it) }, null) }
            SubtleButton("Quitar", { onChange(null) }, color = AllThisColors.InkSoft)
        }
    }
}

/** Alta o edición de un pedido. Todo lo introduce el usuario; no se consulta ningún servicio externo. */
@Composable
internal fun OrderEditor(initial: Order?, vm: OrdersViewModel, onDone: () -> Unit) {
    val today = remember { vm.today() }
    var o by remember { mutableStateOf(initial ?: Order(product = "", orderDate = today)) }
    var amount by rememberSaveable { mutableStateOf(centsText(initial?.amountCents)) }
    var returnDays by rememberSaveable { mutableStateOf((initial?.returnDays ?: if (initial == null) Deadlines.DEFAULT_RETURN_DAYS else null)?.toString() ?: "") }
    var warrantyMonths by rememberSaveable { mutableStateOf((initial?.warrantyMonths ?: if (initial == null) Deadlines.DEFAULT_WARRANTY_MONTHS else null)?.toString() ?: "") }
    var toFinance by rememberSaveable { mutableStateOf(initial == null) }
    val linked = o.transactionId != null
    val amountCents = cents(amount)
    val amountError = amount.isNotBlank() && amountCents == null

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            FormSection("Producto") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(o.product, { o = o.copy(product = it) }, "Producto", placeholder = "Qué has pedido", isError = o.product.isBlank(),
                        supporting = if (o.product.isBlank()) "Obligatorio" else null)
                    AllThisTextField(o.store, { o = o.copy(store = it) }, "Tienda")
                    AllThisTextField(amount, { amount = it }, "Importe (€)", number = true, placeholder = "0,00", isError = amountError,
                        supporting = if (amountError) "Escribe un importe válido, p. ej. 24,99" else null)
                    AllThisTextField(o.orderNumber, { o = o.copy(orderNumber = it) }, "Nº de pedido")
                }
            }
        }
        item {
            FormSection("Estado") {
                ChoiceChips(OrderStatus.entries, o.status, { it.label }, { s ->
                    o = o.copy(status = s, deliveredDate = if (s == OrderStatus.DELIVERED) o.deliveredDate ?: today else o.deliveredDate)
                })
            }
        }
        item {
            FormSection("Envío") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(o.carrier, { o = o.copy(carrier = it) }, "Transportista")
                    AllThisTextField(o.trackingNumber, { o = o.copy(trackingNumber = it) }, "Nº de seguimiento")
                    AllThisTextField(o.trackingUrl, { o = o.copy(trackingUrl = it) }, "Enlace de seguimiento", placeholder = "https://…",
                        supporting = "Opcional. Se abre en el navegador; AllThis no lo consulta.")
                }
            }
        }
        item {
            FormSection("Fechas") {
                Column {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text("Fecha del pedido", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted)
                        Spacer(Modifier.size(4.dp))
                        DateTimeRow(o.orderDate, null, { o = o.copy(orderDate = it) }, null)
                    }
                    OptionalDate("Entrega prevista", o.expectedDate, today) { o = o.copy(expectedDate = it) }
                    OptionalDate("Fecha de entrega", o.deliveredDate, today) { o = o.copy(deliveredDate = it) }
                    Text("Te avisaremos 3 días antes de que acabe el plazo de devolución", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item {
            FormSection("Plazos") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) { AllThisTextField(returnDays, { returnDays = it.filter { c -> c.isDigit() }.take(4) }, "Días para devolver", number = true) }
                        Column(Modifier.weight(1f)) { AllThisTextField(warrantyMonths, { warrantyMonths = it.filter { c -> c.isDigit() }.take(4) }, "Meses de garantía", number = true) }
                    }
                    Text("Orientativo: 14 días desde la entrega y 36 meses de garantía legal en productos nuevos. Revisa las condiciones de la tienda.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                SwitchRow("Apuntar el gasto en Finanzas", if (linked) true else toFinance && amountCents != null, { toFinance = it }, enabled = !linked && amountCents != null,
                    subtitle = when {
                        linked -> "Ya está en Finanzas"
                        amountCents == null -> "Escribe el importe para poder anotarlo"
                        else -> "Si ya estaba, p. ej. por el aviso del banco, se enlaza sin duplicarlo"
                    })
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Cancelar", onDone)
                PrimaryButton("Guardar", {
                    val order = o.copy(
                        product = o.product.trim(), amountCents = amountCents,
                        returnDays = intOrNull(returnDays), warrantyMonths = intOrNull(warrantyMonths),
                    )
                    vm.save(order, toFinance = toFinance && !linked && amountCents != null, done = onDone)
                }, Modifier.weight(1f), enabled = o.product.isNotBlank() && !amountError)
            }
        }
    }
}
