package com.allthis.feature.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.ai.AiCatalog
import com.allthis.core.ai.AiHub
import com.allthis.core.ai.AiModelSpec
import com.allthis.core.ai.AiSettings
import com.allthis.core.ai.AiUnavailableException
import com.allthis.core.ai.AskResult
import com.allthis.core.ai.ModelState
import com.allthis.core.ai.OrganizedItem
import com.allthis.core.common.text.CaptureType
import com.allthis.core.data.AllThisData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Propuesta editable antes de guardar. */
data class Proposal(val item: OrganizedItem, val selected: Boolean = true)

/** NODE-AI · IA local opcional. */
class AiViewModel(
    private val data: AllThisData = AllThisData.get,
    private val hub: AiHub = AiHub.get(AllThisData.get.appContext),
) : ViewModel() {
    val settings = hub.prefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val models = MutableStateFlow<Map<String, ModelState>>(emptyMap())
    val locked = data.access.locked.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val message = MutableStateFlow<String?>(null)
    /** Texto del trabajo en curso («Pensando…») o null. */
    val busy = MutableStateFlow<String?>(null)
    val error = MutableStateFlow<String?>(null)

    val proposals = MutableStateFlow<List<Proposal>>(emptyList())
    val answer = MutableStateFlow<AskResult?>(null)
    val dayLines = MutableStateFlow<List<String>?>(null)
    val daySummary = MutableStateFlow<String?>(null)

    val totalRam: Long get() = hub.totalRamBytes
    val deviceSupported: Boolean get() = hub.deviceSupported
    val recommended: AiModelSpec get() = AiCatalog.recommended(totalRam)
    fun freeBytes() = hub.models.freeBytes()

    private var work: Job? = null

    init {
        viewModelScope.launch {
            while (isActive) {
                models.value = AiCatalog.all.associate { it.id to runCatching { hub.models.refresh(it) }.getOrElse { e -> ModelState.Failed(e.message ?: "Error") } }
                // Si solo hay un modelo descargado y ninguno elegido, se usa ese.
                val s = hub.prefs.current()
                if (s.enabled && AiCatalog.byId(s.modelId)?.let { models.value[it.id] is ModelState.Ready } != true) {
                    AiCatalog.all.firstOrNull { models.value[it.id] is ModelState.Ready }?.let { hub.prefs.setModel(it.id) }
                }
                val active = models.value.values.any { it is ModelState.Downloading || it is ModelState.Verifying }
                delay(if (active) 1_000 else 3_000)
            }
        }
    }

    /** Hay modelo listo (en las pruebas, el motor falso de [AiHub.llmOverride] cuenta como listo). */
    fun ready(s: AiSettings?): Boolean = s?.enabled == true &&
        (hub.llmOverride != null || AiCatalog.byId(s.modelId)?.let { models.value[it.id] is ModelState.Ready } == true)

    fun enable() = viewModelScope.launch { hub.prefs.setConsent(true); message.value = "IA local activada. Ahora elige un modelo para descargar." }

    fun disable(deleteModels: Boolean) = viewModelScope.launch {
        hub.release()
        if (deleteModels) AiCatalog.all.forEach { hub.models.delete(it) }
        hub.prefs.setConsent(false)
        hub.prefs.setModel(null)
        clearResults()
        message.value = if (deleteModels) "IA desactivada y modelos borrados" else "IA desactivada. Los modelos siguen descargados."
    }

    fun setWifiOnly(v: Boolean) = viewModelScope.launch { hub.prefs.setWifiOnly(v) }

    fun download(spec: AiModelSpec) = viewModelScope.launch {
        runCatching { hub.models.startDownload(spec, hub.prefs.current().wifiOnly) }
            .onSuccess { message.value = "Descarga iniciada. Puedes salir de la app: sigue en segundo plano." }
            .onFailure { message.value = it.message ?: "No se pudo iniciar la descarga" }
    }

    fun cancel(spec: AiModelSpec) = viewModelScope.launch { hub.models.cancel(spec); message.value = "Descarga cancelada" }

    fun delete(spec: AiModelSpec) = viewModelScope.launch {
        hub.release()
        hub.models.delete(spec)
        if (hub.prefs.current().modelId == spec.id) hub.prefs.setModel(null)
        message.value = "Modelo borrado. Tus datos de AllThis no se han tocado."
    }

    fun use(spec: AiModelSpec) = viewModelScope.launch { hub.release(); hub.prefs.setModel(spec.id); message.value = "Usando ${spec.name}" }

    private fun run(label: String, block: suspend () -> Unit) {
        work?.cancel()
        error.value = null
        work = viewModelScope.launch {
            busy.value = label
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: AiUnavailableException) { error.value = e.message }
            catch (e: Exception) { error.value = "La IA no pudo terminar. Prueba con un texto más corto o vuelve a intentarlo." }
            finally { busy.value = null }
        }
    }

    fun stop() { hub.stop(); work?.cancel(); busy.value = null }

    fun organize(text: String) = run("Separando asuntos…") {
        proposals.value = hub.assistant.organize(text).map { Proposal(it) }
        if (proposals.value.isEmpty()) error.value = "No he encontrado asuntos en el texto."
    }

    fun toggle(index: Int) { proposals.value = proposals.value.mapIndexed { i, p -> if (i == index) p.copy(selected = !p.selected) else p } }

    fun switchType(index: Int) {
        proposals.value = proposals.value.mapIndexed { i, p ->
            if (i != index || p.item.type == CaptureType.LINK) p
            else p.copy(item = p.item.copy(type = if (p.item.type == CaptureType.TASK) CaptureType.NOTE else CaptureType.TASK))
        }
    }

    fun saveProposals() = viewModelScope.launch {
        val chosen = proposals.value.filter { it.selected }.map { it.item }
        // Una nota no lleva fecha aunque la tuviera como tarea.
        runCatching { hub.assistant.save(chosen.map { if (it.type == CaptureType.NOTE) it.copy(due = null, hasTime = false) else it }) }
            .onSuccess { n -> message.value = if (n == 1) "Guardado 1 asunto" else "Guardados $n asuntos"; proposals.value = emptyList() }
            .onFailure { message.value = "No se pudo guardar" }
    }

    fun ask(question: String) = run("Buscando en tus datos…") {
        answer.value = hub.assistant.ask(question, locked.value.ifEmpty { data.access.locked.first() })
    }

    fun loadDay() = viewModelScope.launch { dayLines.value = runCatching { hub.assistant.dayLines() }.getOrDefault(emptyList()) }

    fun summarizeDay() = run("Resumiendo tu día…") {
        val lines = dayLines.value ?: hub.assistant.dayLines().also { dayLines.value = it }
        daySummary.value = hub.assistant.summarize(lines)
    }

    private fun clearResults() { proposals.value = emptyList(); answer.value = null; daySummary.value = null; error.value = null }

    override fun onCleared() {
        hub.stop()
        // El motor se descarga solo tras un minuto sin uso.
    }
}
