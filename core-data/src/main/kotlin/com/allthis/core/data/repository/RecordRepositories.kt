package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.Clock
import com.allthis.core.data.model.CycleDay
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PantryEnd
import com.allthis.core.data.model.PantrySpot
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.RecordLog
import com.allthis.core.data.model.toEntity
import com.allthis.core.data.model.toModel
import com.allthis.core.data.model.toClockShift
import com.allthis.core.data.model.toMeterReading
import com.allthis.core.organize.ClockShift
import com.allthis.core.organize.MealSlot
import com.allthis.core.organize.Supplies
import com.allthis.core.organize.SupplyType
import com.allthis.core.organize.WorkClock
import java.time.LocalDateTime
import com.allthis.core.data.prefs.PreferencesRepository
import com.allthis.core.database.dao.CycleDao
import com.allthis.core.database.dao.LifeRecordDao
import com.allthis.core.database.entity.LifeRecordLogEntity
import com.allthis.core.organize.CycleForecast
import com.allthis.core.organize.CycleMath
import com.allthis.core.organize.Pantry
import com.allthis.core.organize.Watering
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private fun zone() = ZoneId.systemDefault()
private fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(zone()).toLocalDate()
private fun LocalDate.at10(): Long = atTime(LocalTime.of(10, 0)).atZone(zone()).toInstant().toEpochMilli()

// =====================================================================================================
// 0.9.18 · Registros personales: un solo repositorio para objetos prestados, dónde guardé las cosas, plantas,
// mascotas, regalos, dinero prestado, viajes, diario y objetivos/hábitos. Los avisos son tareas con dueño
// (ownerModule = el nodo del registro), así que se ocultan si ese nodo está protegido. Nunca se borra nada solo.
// =====================================================================================================

class RecordRepository(
    private val dao: LifeRecordDao,
    private val tasks: TaskRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    private fun kinds(moduleId: String) = RecordKind.ofModule(moduleId).map { it.name }

    /** Registros de un nodo (incluidos sus hijos: vacunas, ideas de regalo, equipaje). */
    fun observe(moduleId: String): Flow<List<LifeRecord>> = dao.observe(kinds(moduleId)).map { l -> l.mapNotNull { it.toModel() } }

    /** Todos los registros (para el buscador). */
    fun observeAll(): Flow<List<LifeRecord>> = dao.observeAll().map { l -> l.mapNotNull { it.toModel() } }

    /** Historial de los registros de un nodo, agrupado por registro (lo más reciente primero). */
    fun observeLogs(moduleId: String): Flow<Map<Long, List<RecordLog>>> =
        dao.observeLogs(kinds(moduleId)).map { l -> l.map { it.toModel() }.groupBy { it.recordId } }

    suspend fun byModule(moduleId: String): List<LifeRecord> = dao.byKinds(kinds(moduleId)).mapNotNull { it.toModel() }
    suspend fun get(id: Long): LifeRecord? = dao.get(id)?.toModel()
    suspend fun logs(id: Long): List<RecordLog> = dao.logs(id).map { it.toModel() }

    suspend fun save(input: LifeRecord): Long {
        require(input.title.isNotBlank()) { "Escribe un nombre" }
        input.kind.parent?.let { p -> require(input.parentId != null && dao.get(input.parentId)?.kind == p.name) { "Falta el registro principal" } }
        when (input.kind) {
            RecordKind.SPLIT_GROUP -> require(input.tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().size >= 2) { "Añade al menos dos participantes" }
            RecordKind.SPLIT_EXPENSE -> {
                require(input.person.isNotBlank()) { "Elige quién pagó" }
                require((input.amountCents ?: 0) > 0) { "Escribe un importe válido" }
            }
            RecordKind.RECIPE -> {
                require(input.progress == null || input.progress > 0) { "Las raciones tienen que ser más de cero" }
                require(input.target == null || input.target >= 0) { "Escribe un tiempo válido" }
            }
            RecordKind.SUPPLY -> require((input.target ?: 0) > 0) { "Escribe el precio por unidad" }
            RecordKind.SUPPLY_READING -> {
                require(input.date != null) { "Elige la fecha de la lectura" }
                require((input.progress ?: -1) >= 0) { "Escribe la lectura" }
                // Una lectura menor que la anterior solo vale si se marca «contador cambiado».
                val unit = SupplyType.parse(dao.get(input.parentId!!)?.status).unit
                val others = dao.children(input.parentId).mapNotNull { it.toModel() }.filter { it.id != input.id }.mapNotNull { it.toMeterReading() }
                Supplies.check(others, input.toMeterReading()!!, unit)?.let { throw IllegalArgumentException(it) }
            }
            RecordKind.CLOCK_ENTRY, RecordKind.CLOCK_PAUSE -> require(input.target != null) { "Falta la hora" }
            else -> Unit
        }
        val now = clock.now()
        val prev = if (input.id != 0L) dao.get(input.id) else null
        val order = if (prev == null) (dao.byKinds(listOf(input.kind.name)).maxOfOrNull { it.sortOrder } ?: -1) + 1 else input.sortOrder
        val r = input.copy(title = input.title.trim(), person = input.person.trim(), place = input.place.trim(), note = input.note.trim(), sortOrder = order,
            reminderTaskId = prev?.reminderTaskId)
        val id = dao.upsert(r.toEntity(prev?.createdAt ?: now, now)).let { if (input.id != 0L) input.id else it }
        // Lista de deseos: cada precio nuevo queda en el historial (para ver el mínimo anotado).
        if (r.kind == RecordKind.WISH && r.amountCents != null && r.amountCents != prev?.amountCents) {
            dao.upsertLog(LifeRecordLogEntity(recordId = id, date = now.day().toString(), note = "Precio", value = r.amountCents, createdAt = now))
        }
        sync(id)
        diagnostics.log(input.kind.code, "INFO", if (prev == null) "record created ${input.kind} #$id" else "record updated ${input.kind} #$id")
        return id
    }

    /** Devuelto, comprado/dado, saldado, hecho… [done] = false lo reabre. */
    suspend fun setDone(id: Long, done: Boolean, on: LocalDate = clock.now().day()) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(done = done, doneAt = if (done) on.toString() else null, updatedAt = clock.now()))
        sync(id)
    }

    suspend fun setStatus(id: Long, status: String) {
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(status = status, updatedAt = clock.now()))
    }

    /** Borra el registro, sus hijos, su historial y sus avisos. Solo lo pide el usuario (con confirmación). */
    suspend fun delete(id: Long) {
        val e = dao.get(id) ?: return
        (dao.children(id) + e).forEach { it.reminderTaskId?.let { t -> tasks.delete(t) } }
        dao.delete(id)
        diagnostics.log(RecordKind.parse(e.kind)?.code ?: "NODE-REC", "INFO", "record deleted #$id")
    }

    // ---------------- historial
    /** Anota algo en el historial (riego, avance, contacto). Un hábito solo tiene una marca por día. */
    suspend fun addLog(recordId: Long, date: LocalDate = clock.now().day(), note: String = "", value: Long? = null): Long {
        val e = dao.get(recordId) ?: return 0
        if (e.kind == RecordKind.HABIT.name) dao.logOn(recordId, date.toString())?.let { return it.id }
        val id = dao.upsertLog(LifeRecordLogEntity(recordId = recordId, date = date.toString(), note = note.trim(), value = value, createdAt = clock.now()))
        sync(recordId)
        return id
    }

    suspend fun deleteLog(logId: Long, recordId: Long) {
        dao.deleteLog(logId)
        sync(recordId)
    }

    /** Hábito: marca o desmarca un día. Devuelve true si queda marcado. */
    suspend fun toggleDay(habitId: Long, date: LocalDate = clock.now().day()): Boolean {
        val existing = dao.logOn(habitId, date.toString())
        return if (existing != null) { dao.deleteLog(existing.id); false } else { addLog(habitId, date); true }
    }

    /** Plantas: «Regada hoy» (u otro día). */
    suspend fun water(plantId: Long, date: LocalDate = clock.now().day()) = addLog(plantId, date, "Riego")

    /** Objetivo: suma (o resta) al progreso y lo deja en el historial. */
    suspend fun addProgress(goalId: Long, delta: Long, note: String = "") {
        val e = dao.get(goalId) ?: return
        val value = ((e.progress ?: 0) + delta).coerceAtLeast(0)
        dao.upsert(e.copy(progress = value, updatedAt = clock.now()))
        addLog(goalId, note = note, value = delta)
    }

    /** Regalos y relaciones: hoy he hablado con esta persona. */
    suspend fun touchContact(personId: Long, date: LocalDate = clock.now().day()) {
        val e = dao.get(personId) ?: return
        dao.upsert(e.copy(date = date.toString(), updatedAt = clock.now()))
        addLog(personId, date, "Contacto")
    }

    /** Despensa: el producto se ha gastado o se ha tirado (queda anotado en su historial). */
    suspend fun finishPantry(id: Long, end: PantryEnd, on: LocalDate = clock.now().day()) {
        val e = dao.get(id) ?: return
        if (e.kind != RecordKind.PANTRY.name) return
        setDone(id, true, on)
        addLog(id, on, end.label)
    }

    /** Lista de deseos: precio actual escrito a mano (no se consulta ninguna web). Queda en el historial de precios. */
    suspend fun updatePrice(id: Long, cents: Long, on: LocalDate = clock.now().day()) {
        require(cents > 0) { "Escribe un precio válido" }
        val e = dao.get(id) ?: return
        dao.upsert(e.copy(amountCents = cents, updatedAt = clock.now()))
        addLog(id, on, "Precio", cents)
    }

    // ---------------- 0.9.20 · Menú semanal

    /**
     * Pone (o quita) la comida o la cena de un día: una receta ([recipeId]) o texto libre. Sin receta ni texto se
     * quita lo que hubiera. Solo hay un plato por día y momento.
     */
    suspend fun setMeal(date: LocalDate, slot: MealSlot, recipeId: Long?, text: String, isDemo: Boolean = false): Long? {
        val existing = dao.byKinds(listOf(RecordKind.MEAL.name)).mapNotNull { it.toModel() }.filter { it.date == date && it.status == slot.name }
        val recipe = recipeId?.let { dao.get(it)?.toModel() }?.takeIf { it.kind == RecordKind.RECIPE }
        val title = text.trim().ifBlank { recipe?.title.orEmpty() }
        if (title.isBlank()) {
            existing.firstOrNull()?.let { dao.delete(it.id) }
            return null
        }
        val base = existing.firstOrNull() ?: LifeRecord(kind = RecordKind.MEAL, title = title, date = date, status = slot.name, isDemo = isDemo)
        return save(base.copy(title = title, target = recipe?.id))
    }

    // ---------------- 0.9.20 · Fichaje (la hora la pone el reloj del sistema)

    private fun nowDateTime(): LocalDateTime = Instant.ofEpochMilli(clock.now()).atZone(zone()).toLocalDateTime()
    private fun LocalDateTime.millis(): Long = atZone(zone()).toInstant().toEpochMilli()

    private suspend fun clockRecords(): List<LifeRecord> = byModule(ModuleIds.CLOCK)

    /** Fichajes con sus pausas, para la lógica de core-organize. */
    suspend fun shifts(): List<Pair<LifeRecord, ClockShift>> {
        val all = clockRecords()
        return all.filter { it.kind == RecordKind.CLOCK_ENTRY }.mapNotNull { e -> e.toClockShift(all)?.let { e to it } }
    }

    private suspend fun openShift(): Pair<LifeRecord, ClockShift>? = shifts().firstOrNull { it.second.isOpen }

    /** «Fichar entrada» con la hora actual. */
    suspend fun clockIn(): Long {
        val now = nowDateTime()
        val shift = ClockShift(now, null)
        WorkClock.check(shift, shifts().map { it.second }, now)?.let { throw IllegalArgumentException(it) }
        return save(LifeRecord(kind = RecordKind.CLOCK_ENTRY, title = "Fichaje", date = now.toLocalDate(), target = now.millis()))
    }

    /** «Fichar salida» con la hora actual. Si estaba en pausa, la pausa termina a la vez. */
    suspend fun clockOut() {
        val (entry, _) = openShift() ?: throw IllegalArgumentException("No hay ningún fichaje abierto")
        val now = clock.now()
        clockRecords().filter { it.kind == RecordKind.CLOCK_PAUSE && it.parentId == entry.id && it.progress == null }
            .forEach { p -> dao.get(p.id)?.let { dao.upsert(it.copy(progress = maxOf(now, p.target ?: now), updatedAt = now)) } }
        dao.get(entry.id)?.let { dao.upsert(it.copy(progress = maxOf(now, entry.target ?: now), updatedAt = now)) }
        diagnostics.log(RecordKind.CLOCK_ENTRY.code, "INFO", "clock out #${entry.id}")
    }

    /** Empieza una pausa en el fichaje abierto. */
    suspend fun startPause(): Long {
        val (entry, shift) = openShift() ?: throw IllegalArgumentException("Ficha la entrada antes de hacer una pausa")
        require(!shift.onPause) { "Ya estás en pausa" }
        return save(LifeRecord(kind = RecordKind.CLOCK_PAUSE, parentId = entry.id, title = "Pausa", target = clock.now()))
    }

    /** Termina la pausa en curso. */
    suspend fun endPause() {
        val (entry, _) = openShift() ?: throw IllegalArgumentException("No hay ningún fichaje abierto")
        val pause = clockRecords().firstOrNull { it.kind == RecordKind.CLOCK_PAUSE && it.parentId == entry.id && it.progress == null }
            ?: throw IllegalArgumentException("No estás en pausa")
        val now = clock.now()
        dao.get(pause.id)?.let { dao.upsert(it.copy(progress = maxOf(now, pause.target ?: now), updatedAt = now)) }
    }

    /**
     * Guarda un fichaje escrito o corregido a mano ([id] = 0 para uno nuevo) con sus pausas, que sustituyen a las
     * que tuviera. Se comprueba entero antes de tocar nada (salida después de la entrada, pausas dentro, sin solapes).
     */
    suspend fun saveShift(id: Long, shift: ClockShift, note: String, isDemo: Boolean = false): Long {
        val now = nowDateTime()
        WorkClock.check(shift, shifts().filter { it.first.id != id }.map { it.second }, now)?.let { throw IllegalArgumentException(it) }
        val prev = if (id != 0L) get(id) else null
        val base = prev ?: LifeRecord(kind = RecordKind.CLOCK_ENTRY, title = "Fichaje", isDemo = isDemo)
        val entryId = save(base.copy(date = shift.day, target = shift.start.millis(), progress = shift.end?.millis(), note = note))
        dao.children(entryId).filter { it.kind == RecordKind.CLOCK_PAUSE.name }.forEach { dao.delete(it.id) }
        shift.pauses.sortedBy { it.start }.forEach { p ->
            save(LifeRecord(kind = RecordKind.CLOCK_PAUSE, parentId = entryId, title = "Pausa", target = p.start.millis(), progress = p.end?.millis(), isDemo = base.isDemo))
        }
        return entryId
    }

    /** Jornada semanal contratada en minutos (40 h si no se ha cambiado). */
    suspend fun weekMinutes(): Long =
        dao.byKinds(listOf(RecordKind.CLOCK_SETTINGS.name)).firstOrNull()?.target?.takeIf { it > 0 } ?: WorkClock.DEFAULT_WEEK_MINUTES

    suspend fun setWeekMinutes(minutes: Long) {
        require(minutes in 1..168 * 60) { "Escribe unas horas válidas" }
        val existing = dao.byKinds(listOf(RecordKind.CLOCK_SETTINGS.name)).mapNotNull { it.toModel() }.firstOrNull()
        save((existing ?: LifeRecord(kind = RecordKind.CLOCK_SETTINGS, title = "Jornada semanal")).copy(target = minutes))
    }

    /** «Hecho» en el aviso: devuelto, regada hoy, cita hecha o producto gastado. */
    suspend fun onTaskDone(taskId: Long): Boolean {
        val e = dao.byTask(taskId) ?: return false
        when (RecordKind.parse(e.kind)) {
            RecordKind.PLANT -> water(e.id)
            RecordKind.LENT, RecordKind.PET_EVENT -> setDone(e.id, true)
            RecordKind.PANTRY -> finishPantry(e.id, PantryEnd.USED)
            else -> return false
        }
        diagnostics.log(RecordKind.parse(e.kind)?.code ?: "NODE-REC", "INFO", "done from notification #${e.id}")
        return true
    }

    suspend fun removeDemo() = dao.demoRoots().forEach { delete(it) }

    /** Recalcula el aviso del registro (a las 10:00 del día que toca). */
    private suspend fun sync(id: Long) {
        val e = dao.get(id) ?: return
        val r = e.toModel() ?: return
        val today = clock.now().day()
        val (due, title, notes) = when (r.kind) {
            RecordKind.LENT -> Triple(
                r.endDate?.takeIf { r.notify && !r.done }?.at10(), "Devolución: ${r.title}",
                if (r.person.isNotBlank()) "Se lo prestaste a ${r.person}" else "Objeto prestado",
            )
            RecordKind.PLANT -> {
                val last = dao.logs(id).maxOfOrNull { it.date }?.let { LocalDate.parse(it) }
                val next = Watering.next(last, r.everyDays, r.createdAt.takeIf { it > 0 }?.day() ?: today)
                Triple(next?.takeIf { r.notify }?.let { maxOf(it, today) }?.at10(), "Toca regar: ${r.title}", r.place.ifBlank { "Plantas" })
            }
            RecordKind.PET_EVENT -> {
                val pet = r.parentId?.let { dao.get(it) }?.title.orEmpty()
                val label = runCatching { PetEventKind.valueOf(r.status).label }.getOrDefault("Cita")
                Triple(r.date?.takeIf { r.notify && !r.done }?.at10(), "$label: ${r.title}", pet.ifBlank { "Mascotas" })
            }
            RecordKind.PANTRY -> {
                val day = Pantry.reminderDay(r.date, today)?.takeIf { r.notify && !r.done }
                val spot = PantrySpot.entries.firstOrNull { it.name == r.status }?.label
                Triple(day?.at10(), if (day != null && day == r.date) "Caduca hoy: ${r.title}" else "Caduca mañana: ${r.title}", spot ?: "Despensa")
            }
            // 0.9.21: aviso del parquímetro X minutos antes (o al acabar si ya no da tiempo); nada si el coche está recogido.
            RecordKind.PARKING -> {
                val now = nowDateTime()
                val ends = r.progress?.takeIf { !r.done && !r.isDemo }?.let { Instant.ofEpochMilli(it).atZone(zone()).toLocalDateTime() }
                val warn = ends?.let { com.allthis.core.organize.ParkingMeter.warnAt(it, r.everyDays ?: 10, now) }
                val left = if (warn != null && ends != null) com.allthis.core.organize.ParkingMeter.remainingMinutes(ends, warn) else 0
                Triple(warn?.millis(), if (left > 0) "Parquímetro: quedan $left min" else "Parquímetro: se acaba el tiempo",
                    r.note.ifBlank { "Mi garaje › Aparcamiento" })
            }
            else -> Triple(null, "", "")
        }
        val task = ownedReminder(tasks, clock, r.kind.moduleId, e.reminderTaskId, due, title, notes, e.isDemo)
        if (task != e.reminderTaskId) dao.upsert(e.copy(reminderTaskId = task))
    }
}

// =====================================================================================================
// 0.9.18 · NODE-CIC · Ciclo menstrual. Datos de salud muy sensibles: solo en el móvil (y en las copias cifradas),
// nunca en el buscador ni en el widget; el aviso del próximo periodo es genérico salvo que el usuario elija lo contrario.
// =====================================================================================================

class CycleRepository(
    private val dao: CycleDao,
    private val tasks: TaskRepository,
    private val prefs: PreferencesRepository,
    private val clock: Clock,
    private val diagnostics: DiagnosticsRepository,
) {
    fun observeDays(): Flow<List<CycleDay>> = dao.observe().map { l -> l.map { it.toModel() } }
    suspend fun days(): List<CycleDay> = dao.all().map { it.toModel() }
    suspend fun day(date: LocalDate): CycleDay? = dao.on(date.toString())?.toModel()

    /** Guarda lo anotado en un día. Un día vacío se borra (es el propio usuario quien lo vacía). */
    suspend fun save(day: CycleDay) {
        val now = clock.now()
        val prev = dao.on(day.date.toString())
        if (day.isEmpty) dao.deleteOn(day.date.toString())
        else dao.upsert(day.toEntity(prev?.id ?: 0, prev?.createdAt ?: now, now))
        syncReminder()
        diagnostics.log("NODE-CIC", "INFO", "day saved") // nunca la fecha ni el contenido
    }

    suspend fun forecast(today: LocalDate = clock.now().day()): CycleForecast =
        CycleMath.forecast(dao.all().map { it.toModel() }.associate { it.date to it.flow }, today)

    suspend fun setReminder(on: Boolean, detail: Boolean) {
        prefs.setCycleReminder(on, detail)
        syncReminder()
    }

    /** Aviso el día antes del próximo periodo estimado, a las 10:00. Sin detalles salvo que se haya pedido. */
    suspend fun syncReminder() {
        val p = prefs.current()
        val existing = tasks.allRaw().filter { it.ownerModule == ModuleIds.CYCLE }
        val today = clock.now().day()
        val next = if (p.cycleReminder) forecast(today).next.firstOrNull()?.period?.start else null
        val due = next?.minusDays(1)?.takeIf { !it.isBefore(today) }?.at10()
        existing.drop(1).forEach { tasks.delete(it.id) }
        val title = if (p.cycleReminderDetail) "Tu periodo podría empezar mañana" else "Recordatorio de AllThis"
        val notes = if (p.cycleReminderDetail) "Estimación según tu historial; no es exacta." else ""
        ownedReminder(tasks, clock, ModuleIds.CYCLE, existing.firstOrNull()?.id, due, title, notes, false)
    }

    suspend fun removeDemo() { dao.deleteDemo(); syncReminder() }
}
