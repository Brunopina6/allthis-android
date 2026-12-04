package com.allthis.core.data.repository

import com.allthis.core.data.Clock
import com.allthis.core.data.model.WorkAbsence
import com.allthis.core.data.model.WorkDay
import com.allthis.core.data.model.WorkJob
import com.allthis.core.data.model.WorkOvertime
import com.allthis.core.data.model.WorkPayslip
import com.allthis.core.data.model.WorkShiftType
import com.allthis.core.data.model.toModel
import com.allthis.core.database.dao.WorkDao
import com.allthis.core.database.entity.WorkAbsenceEntity
import com.allthis.core.database.entity.WorkDayEntity
import com.allthis.core.database.entity.WorkJobEntity
import com.allthis.core.database.entity.WorkOvertimeEntity
import com.allthis.core.database.entity.WorkPayslipEntity
import com.allthis.core.database.entity.WorkShiftTypeEntity
import com.allthis.core.finance.AbsenceReason
import com.allthis.core.finance.DayKind
import com.allthis.core.finance.Justification
import com.allthis.core.security.VaultCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/**
 * Nodo NODE-WRK: empleo, calendario laboral y turnos, horas extra, nóminas y ausencias.
 * Las notas privadas y los motivos de ausencias sensibles se cifran con la clave del teléfono (como la bóveda).
 */
class WorkRepository(
    private val dao: WorkDao,
    private val documents: DocumentRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
    private val vault: () -> VaultCipher,
) {
    private fun enc(s: String) = if (s.isBlank()) "" else vault().encryptString(s)
    private fun dec(s: String) = runCatching { vault().decryptString(s) }.getOrDefault("")

    // ---------------------------------------------------------------- empleo y turnos

    fun observeJobs(): Flow<List<WorkJob>> = dao.observeJobs().map { l -> l.map { it.toModel() } }

    suspend fun saveJob(j: WorkJob): Long {
        val now = clock.now()
        val prev = if (j.id != 0L) dao.job(j.id) else null
        val id = dao.upsertJob(WorkJobEntity(j.id, j.company.trim(), j.position.trim(), j.weeklyMinutes, j.hourlyRateCents, j.overtimeRateCents, j.nightRateCents, j.holidayRateCents,
            j.extraPayMonths.joinToString(","), j.active, j.isDemo, prev?.createdAt ?: now, now))
        return if (j.id != 0L) j.id else id
    }

    fun observeShiftTypes(): Flow<List<WorkShiftType>> = dao.observeShiftTypes().map { l -> l.map { it.toModel() } }
    suspend fun saveShiftType(s: WorkShiftType): Long = dao.upsertShiftType(WorkShiftTypeEntity(s.id, s.jobId, s.name.trim(), s.startMinute, s.endMinute, s.breakMinutes, s.colorKey)).let { if (s.id != 0L) s.id else it }
    suspend fun deleteShiftType(id: Long) = dao.deleteShiftType(id)

    fun observeDays(): Flow<List<WorkDay>> = dao.observeDays().map { l -> l.map { it.toModel() } }

    suspend fun setDay(d: WorkDay) {
        val existing = dao.day(d.jobId, d.date.toString())
        dao.upsertDay(WorkDayEntity(existing?.id ?: 0, d.jobId, d.date.toString(), d.kind.name, d.shiftTypeId, d.startMinute, d.endMinute, d.breakMinutes, d.note))
    }

    /** Aplica un turno tipo a varios días a la vez (p. ej. toda la semana). */
    suspend fun applyShift(jobId: Long, days: List<LocalDate>, shift: WorkShiftType?, kind: DayKind) {
        for (day in days) setDay(WorkDay(jobId = jobId, date = day, kind = kind, shiftTypeId = shift?.id, startMinute = shift?.startMinute, endMinute = shift?.endMinute, breakMinutes = shift?.breakMinutes ?: 0))
    }

    suspend fun clearDay(jobId: Long, date: LocalDate) = dao.deleteDay(jobId, date.toString())

    // ---------------------------------------------------------------- horas extra

    fun observeOvertime(): Flow<List<WorkOvertime>> = dao.observeOvertime().map { l -> l.map { it.toModel() } }

    suspend fun saveOvertime(o: WorkOvertime): Long =
        dao.upsertOvertime(WorkOvertimeEntity(o.id, o.jobId, o.date.toString(), o.minutes, o.kind.name, o.rateCentsOverride, o.compensation.name, o.settled, o.note, o.isDemo, clock.now()))
            .let { if (o.id != 0L) o.id else it }

    suspend fun deleteOvertime(id: Long) = dao.deleteOvertime(id)

    // ---------------------------------------------------------------- nóminas

    private fun WorkPayslipEntity.model() = WorkPayslip(id, jobId, year, month, kind == "EXTRA", company, grossCents, netCents, baseCents, complementsCents, overtimeCents,
        deductionsCents, irpfCents, socialSecurityCents, documentId, dec(note), isDemo)

    fun observePayslips(): Flow<List<WorkPayslip>> = dao.observePayslips().map { l -> l.map { it.model() } }
    suspend fun payslip(id: Long): WorkPayslip? = dao.payslip(id)?.model()

    suspend fun savePayslip(p: WorkPayslip): Long {
        val now = clock.now()
        val prev = if (p.id != 0L) dao.payslip(p.id) else null
        val id = dao.upsertPayslip(WorkPayslipEntity(p.id, p.jobId, p.year, p.month.coerceIn(1, 12), if (p.extra) "EXTRA" else "REGULAR", p.company.trim(), p.grossCents, p.netCents,
            p.baseCents, p.complementsCents, p.overtimeCents, p.deductionsCents, p.irpfCents, p.socialSecurityCents, p.documentId, enc(p.note), p.isDemo, prev?.createdAt ?: now, now))
        diagnostics.log("NODE-WRK", "INFO", if (prev == null) "payslip created #$id" else "payslip updated #$id")
        return if (p.id != 0L) p.id else id
    }

    /** Borra la nómina. El documento (PDF/foto) se conserva en Archivos salvo que el usuario lo borre allí. */
    suspend fun deletePayslip(id: Long) = dao.deletePayslip(id)

    // ---------------------------------------------------------------- ausencias

    private fun WorkAbsenceEntity.model(): WorkAbsence {
        val r = AbsenceReason.of(reason)
        return WorkAbsence(id, jobId, LocalDate.parse(startDate), LocalDate.parse(endDate), startMinute, endMinute, r, dec(customReason), dec(notes), documentId,
            Justification.of(justification), sensitive, isDemo)
    }

    fun observeAbsences(): Flow<List<WorkAbsence>> = dao.observeAbsences().map { l -> l.map { it.model() } }
    suspend fun absence(id: Long): WorkAbsence? = dao.absence(id)?.model()

    /**
     * Guarda una ausencia. Las notas siempre van cifradas; el motivo personalizado también si es sensible.
     * Si la ausencia es sensible y tiene justificante, el documento se mueve a la bóveda.
     */
    suspend fun saveAbsence(a: WorkAbsence): Long {
        val now = clock.now()
        val prev = if (a.id != 0L) dao.absence(a.id) else null
        val (start, end) = if (a.end.isBefore(a.start)) a.end to a.start else a.start to a.end
        val sensitive = a.sensitive || a.reason.sensitive
        val id = dao.upsertAbsence(WorkAbsenceEntity(a.id, a.jobId, start.toString(), end.toString(), a.startMinute, a.endMinute, a.reason.name,
            if (sensitive) enc(a.customReason) else a.customReason.trim(), enc(a.notes), a.documentId, a.justification.name, sensitive, a.isDemo, prev?.createdAt ?: now, now))
        if (sensitive && a.documentId != null && !documents.isVault(a.documentId)) runCatching { documents.moveToVault(a.documentId) }
        diagnostics.log("NODE-WRK", "INFO", if (prev == null) "absence created #$id" else "absence updated #$id")
        return if (a.id != 0L) a.id else id
    }

    suspend fun deleteAbsence(id: Long) = dao.deleteAbsence(id)
}
