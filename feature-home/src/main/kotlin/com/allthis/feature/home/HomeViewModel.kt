package com.allthis.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.HomeItem
import com.allthis.core.data.model.HomeLog
import com.allthis.core.data.model.HomeMaintenanceItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.LocalDate

/** NODE-HOG · Hogar: inventario, mantenimiento periódico e historial de reparaciones. */
class HomeViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val home = data.home

    val items = home.observeItems().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val maintenance = home.observeMaintenance().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val logs = home.observeLogs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val message = MutableStateFlow<String?>(null)

    fun today(): LocalDate = home.today()

    private fun run(ok: String?, fail: String, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }
            .onSuccess { if (ok != null) message.value = ok }
            .onFailure { message.value = fail }
    }

    fun saveItem(i: HomeItem) = run(null, "No se pudo guardar el objeto") { home.saveItem(i) }
    fun deleteItem(id: Long) = run("Objeto eliminado", "No se pudo eliminar el objeto") { home.deleteItem(id) }

    fun saveMaintenance(m: HomeMaintenanceItem) = run(null, "No se pudo guardar el mantenimiento") { home.saveMaintenance(m) }
    fun deleteMaintenance(id: Long) = run("Mantenimiento eliminado", "No se pudo eliminar el mantenimiento") { home.deleteMaintenance(id) }
    fun markDone(id: Long, date: LocalDate, costCents: Long?, provider: String, note: String, toFinance: Boolean) =
        run("Anotado en el historial", "No se pudo anotar el mantenimiento") { home.markMaintenanceDone(id, date, costCents, provider, note, toFinance) }

    fun saveLog(l: HomeLog, toFinance: Boolean) = run(null, "No se pudo guardar el registro") { home.saveLog(l, toFinance) }
    fun deleteLog(id: Long) = run("Registro eliminado", "No se pudo eliminar el registro") { home.deleteLog(id) }

    /** Escribe el inventario en CSV UTF-8 con BOM para que Excel muestre bien los acentos. */
    fun exportCsv(out: OutputStream?) {
        if (out == null) return
        run("Inventario exportado", "No se pudo exportar el inventario") {
            val csv = home.inventoryCsv()
            withContext(Dispatchers.IO) {
                out.use {
                    it.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    it.write(csv.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
}
