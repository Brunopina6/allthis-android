package com.allthis.feature.work

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.DocumentCategory
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.model.WorkAbsence
import com.allthis.core.data.model.WorkDay
import com.allthis.core.data.model.WorkJob
import com.allthis.core.data.model.WorkOvertime
import com.allthis.core.data.model.WorkPayslip
import com.allthis.core.data.model.WorkShiftType
import com.allthis.core.finance.DayKind
import com.allthis.core.finance.PayslipParser
import com.allthis.core.scan.OcrEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class WorkState(
    val loaded: Boolean = false,
    val jobs: List<WorkJob> = emptyList(),
    val shifts: List<WorkShiftType> = emptyList(),
    val days: List<WorkDay> = emptyList(),
    val overtime: List<WorkOvertime> = emptyList(),
    val payslips: List<WorkPayslip> = emptyList(),
    val absences: List<WorkAbsence> = emptyList(),
) {
    val job: WorkJob? get() = jobs.firstOrNull { it.active } ?: jobs.firstOrNull()
    fun shift(id: Long?) = shifts.firstOrNull { it.id == id }
    fun day(date: LocalDate) = days.firstOrNull { it.date == date && it.jobId == job?.id }
}

/** Nómina leída por OCR, pendiente de que el usuario la revise. */
data class PayslipDraft(val slip: WorkPayslip, val ocrEmpty: Boolean)

class WorkViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val draft = MutableStateFlow<PayslipDraft?>(null)

    private val a = combine(data.work.observeJobs(), data.work.observeShiftTypes(), data.work.observeDays()) { j, s, d -> Triple(j, s, d) }
    private val b = combine(data.work.observeOvertime(), data.work.observePayslips(), data.work.observeAbsences()) { o, p, ab -> Triple(o, p, ab) }
    val state: StateFlow<WorkState> = combine(a, b) { (j, s, d), (o, p, ab) -> WorkState(true, j, s, d, o, p, ab) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkState())

    private fun launch(ok: String? = null, block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }.onSuccess { if (ok != null) message.value = ok }.onFailure { message.value = it.message ?: "No se pudo guardar" }
    }

    fun saveJob(j: WorkJob) = launch("Empleo guardado") { data.work.saveJob(j) }
    fun saveShift(s: WorkShiftType) = launch("Turno guardado") { data.work.saveShiftType(s) }
    fun deleteShift(id: Long) = launch { data.work.deleteShiftType(id) }
    fun setDay(d: WorkDay) = launch { data.work.setDay(d) }
    fun applyShift(jobId: Long, days: List<LocalDate>, shift: WorkShiftType?, kind: DayKind) = launch("Calendario actualizado") { data.work.applyShift(jobId, days, shift, kind) }
    fun clearDay(jobId: Long, date: LocalDate) = launch { data.work.clearDay(jobId, date) }

    fun saveOvertime(o: WorkOvertime) = launch("Horas extra guardadas") { data.work.saveOvertime(o) }
    fun deleteOvertime(id: Long) = launch("Eliminado") { data.work.deleteOvertime(id) }

    fun savePayslip(p: WorkPayslip, toVault: Boolean) = launch("Nómina guardada") {
        data.work.savePayslip(p)
        p.documentId?.let { d ->
            data.documents.get(d)?.let { doc -> data.documents.save(doc.copy(title = "Nómina ${PayslipParser.monthName(p.month).lowercase()} ${p.year}" + if (p.company.isNotBlank()) " · ${p.company}" else "", category = DocumentCategory.PAYROLL)) }
            if (toVault && !data.documents.isVault(d)) data.documents.moveToVault(d)
        }
        draft.value = null
    }
    fun deletePayslip(id: Long) = launch("Nómina eliminada (el documento se conserva en Archivos)") { data.work.deletePayslip(id) }

    /** Importa el PDF o la foto de la nómina, la lee en el teléfono y propone los importes para revisar. */
    fun importPayslip(ocr: OcrEngine, uri: Uri, jobId: Long?) = viewModelScope.launch {
        busy.value = true
        try {
            val stored = data.files.import(uri).file
            val docId = data.documents.createFromFile(stored, "Nómina", DocumentCategory.PAYROLL)
            val text = runCatching { ocr.recognize(data.files.fileOf(stored), stored.mimeType) }.getOrDefault("")
            if (text.isNotBlank()) data.documents.setOcr(docId, text, OcrState.DONE)
            val p = PayslipParser.parse(text)
            val today = LocalDate.now()
            draft.value = PayslipDraft(
                WorkPayslip(jobId = jobId, year = p.year ?: today.year, month = p.month ?: today.monthValue, extra = p.isExtra, company = p.company.orEmpty(),
                    grossCents = p.grossCents, netCents = p.netCents, baseCents = p.baseCents, complementsCents = p.complementsCents, overtimeCents = p.overtimeCents,
                    deductionsCents = p.deductionsCents, irpfCents = p.irpfCents, socialSecurityCents = p.socialSecurityCents, documentId = docId),
                text.isBlank() || !p.foundAnything,
            )
        } catch (e: Exception) { message.value = e.message ?: "No se pudo leer la nómina" } finally { busy.value = false }
    }
    fun newPayslip(jobId: Long?, company: String) { val t = LocalDate.now(); draft.value = PayslipDraft(WorkPayslip(jobId = jobId, year = t.year, month = t.monthValue, company = company), true) }
    fun editPayslip(p: WorkPayslip) { draft.value = PayslipDraft(p, false) }
    fun cancelDraft() { draft.value = null }

    fun saveAbsence(a: WorkAbsence) = launch("Ausencia guardada") { data.work.saveAbsence(a) }
    fun deleteAbsence(id: Long) = launch("Ausencia eliminada") { data.work.deleteAbsence(id) }
    /** Justificante: se guarda en Archivos (y en la bóveda si la ausencia es sensible, al guardar la ausencia). */
    suspend fun importProof(uri: Uri): Long? = runCatching {
        val stored = data.files.import(uri).file
        data.documents.createFromFile(stored, "Justificante de ausencia", DocumentCategory.WORK)
    }.onFailure { message.value = it.message ?: "No se pudo adjuntar" }.getOrNull()
}
