package com.allthis.feature.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.QrSource
import com.allthis.core.data.model.ToolTimer
import com.allthis.core.scan.QrResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Ampliación A2 (Herramientas): lector y generador de QR, calculadoras y temporizadores.
 * Todo funciona sin conexión. Ningún código leído se abre ni se ejecuta sin que el usuario lo confirme.
 */
class ToolsViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val sharing = SharingStarted.WhileSubscribed(5_000)
    val history = data.qrHistory.observe().stateIn(viewModelScope, sharing, null)
    val timers = data.timers.observe().stateIn(viewModelScope, sharing, null)
    val prefs = data.prefs.prefs.stateIn(viewModelScope, sharing, null)
    val message = MutableStateFlow<String?>(null)

    fun canScheduleExact(): Boolean = data.scheduler.canScheduleExact()

    private fun act(ok: String?, fail: String, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { if (ok != null) message.value = ok }.onFailure { message.value = it.message?.takeIf { m -> m.length < 80 && it is IllegalArgumentException } ?: fail }
    }

    // ------------------------------------------------------------------ QR
    /** Lectura nueva: se guarda en el historial si el usuario no lo ha desactivado. */
    fun recordScan(r: QrResult) = act(null, "No se pudo guardar en el historial") { data.qrHistory.record(r.raw, r.kind.name, r.format, QrSource.SCAN) }
    fun saveCreated(raw: String, kind: String, label: String) = act("Guardado en tu historial de códigos", "No se pudo guardar") { data.qrHistory.record(raw, kind, "QR", QrSource.CREATED, label) }
    fun setFavorite(id: Long, fav: Boolean) = act(if (fav) "Añadido a favoritos" else "Quitado de favoritos", "No se pudo cambiar") { data.qrHistory.setFavorite(id, fav) }
    fun rename(id: Long, label: String) = act("Nombre guardado", "No se pudo renombrar") { data.qrHistory.rename(id, label) }
    fun deleteCode(id: Long) = act("Código borrado", "No se pudo borrar") { data.qrHistory.delete(id) }
    fun clearHistory() = act(null, "No se pudo vaciar") { val n = data.qrHistory.clear(); message.value = if (n == 0) "No había nada que vaciar" else "Historial vaciado (los favoritos se quedan)" }
    fun setHistoryEnabled(v: Boolean) = act(if (v) "Se guardarán los códigos que leas" else "Los códigos que leas ya no se guardarán", "No se pudo cambiar") { data.prefs.setQrHistory(v) }

    /** Enlaces y texto leídos se pueden pasar a Archivos o a la bandeja, como en el lector de Documentos. */
    fun keepInApp(r: QrResult) = act(null, "No se pudo guardar") {
        val url = r.safeUrl
        if (url != null) { data.documents.createLink(url, "", com.allthis.core.data.model.DocumentCategory.LINKS); message.value = "Enlace guardado en Archivos" }
        else { data.inbox.capture(r.raw, split = false); message.value = "Texto del código guardado en tu bandeja" }
    }

    // ------------------------------------------------------------------ monedas (tipos oficiales del BCE)
    val currency = MutableStateFlow<com.allthis.core.data.repository.CurrencyData?>(null)
    val currencyLoading = MutableStateFlow(false)
    fun loadRates(force: Boolean = false) {
        if (currencyLoading.value) return
        currencyLoading.value = true
        viewModelScope.launch { try { currency.value = data.currency.rates(force) } finally { currencyLoading.value = false } }
    }

    // ------------------------------------------------------------------ temporizadores
    fun saveTimer(t: ToolTimer, done: () -> Unit) = act(if (t.id == 0L) "Temporizador creado" else "Cambios guardados", "No se pudo guardar") { data.timers.save(t); done() }
    fun start(id: Long) = act(null, "No se pudo poner en marcha") { data.timers.start(id) }
    fun pause(id: Long) = act(null, "No se pudo pausar") { data.timers.pause(id) }
    fun reset(id: Long) = act(null, "No se pudo reiniciar") { data.timers.reset(id) }
    fun addMinute(id: Long) = act("+1 minuto", "No se pudo") { data.timers.addMinute(id) }
    fun nextPhase(id: Long) = act(null, "No se pudo seguir") { data.timers.nextPhase(id) }
    fun deleteTimer(id: Long) = act("Temporizador eliminado", "No se pudo eliminar") { data.timers.delete(id) }
}
