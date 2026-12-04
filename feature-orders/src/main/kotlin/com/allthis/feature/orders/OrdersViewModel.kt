package com.allthis.feature.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.Order
import com.allthis.core.organize.OrderStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** NODE-PED · Pedidos y garantías. Seguimiento manual: no consulta tiendas ni transportistas. */
class OrdersViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val orders = data.orders.observeOrders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val warranties = data.orders.observeWarranties().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val message = MutableStateFlow<String?>(null)

    fun today(): LocalDate = data.orders.today()

    fun save(o: Order, toFinance: Boolean, done: () -> Unit = {}) = viewModelScope.launch {
        runCatching { data.orders.save(o, toFinance) }
            .onSuccess { message.value = if (o.id == 0L) "Pedido guardado" else "Cambios guardados"; done() }
            .onFailure { message.value = "No se pudo guardar el pedido" }
    }

    fun markDelivered(id: Long) = viewModelScope.launch {
        runCatching { data.orders.markDelivered(id, today()) }
            .onSuccess { message.value = "Marcado como recibido. Te avisaremos antes de que acabe el plazo de devolución." }
            .onFailure { message.value = "No se pudo actualizar el pedido" }
    }

    fun setStatus(id: Long, status: OrderStatus) = viewModelScope.launch {
        runCatching { data.orders.setStatus(id, status) }.onFailure { message.value = "No se pudo cambiar el estado" }
    }

    fun delete(id: Long) = viewModelScope.launch {
        runCatching { data.orders.delete(id) }
            .onSuccess { message.value = "Pedido eliminado" }
            .onFailure { message.value = "No se pudo eliminar el pedido" }
    }
}
