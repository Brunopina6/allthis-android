package com.allthis.core.data.model

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.database.entity.CycleDayEntity
import com.allthis.core.database.entity.LifeRecordEntity
import com.allthis.core.database.entity.LifeRecordLogEntity
import com.allthis.core.organize.CycleFlow
import java.time.LocalDate

// =====================================================================================================
// 0.9.18 · Registros personales (un modelo para todos) y ciclo menstrual.
// =====================================================================================================

/** Qué es un registro y a qué nodo pertenece (activación, protección con huella y diagnóstico). */
enum class RecordKind(val moduleId: String, val code: String, val parent: RecordKind? = null) {
    LENT(ModuleIds.LENT, "NODE-PRS"),
    STORED(ModuleIds.WHEREIS, "NODE-DON"),
    PLANT(ModuleIds.PLANTS, "NODE-PLA"),
    PET(ModuleIds.PETS, "NODE-MAS"),
    PET_EVENT(ModuleIds.PETS, "NODE-MAS", PET),
    GIFT_PERSON(ModuleIds.GIFTS, "NODE-REG"),
    GIFT_IDEA(ModuleIds.GIFTS, "NODE-REG", GIFT_PERSON),
    DEBT(ModuleIds.DEBTS, "NODE-PRE"),
    TRIP(ModuleIds.TRIPS, "NODE-VIA"),
    PACK_ITEM(ModuleIds.TRIPS, "NODE-VIA", TRIP),
    JOURNAL(ModuleIds.JOURNAL, "NODE-DIA"),
    HABIT(ModuleIds.GOALS, "NODE-OBJ"),
    GOAL(ModuleIds.GOALS, "NODE-OBJ"),

    // 0.9.19 (misma tabla life_records, sin cambiar el esquema)
    /** Producto de la despensa: status = [PantrySpot], progress = cantidad, unit, date = caducidad, done = gastado o tirado. */
    PANTRY(ModuleIds.PANTRY, "NODE-DES"),
    /** Deseo: note = tienda o enlace, amountCents = precio actual, target = precio objetivo (céntimos), done = comprado. */
    WISH(ModuleIds.WISHLIST, "NODE-PRC"),
    /** Dato de la ficha de emergencia: status = [EmergencySection]; contacto o médico: person + teléfono en place. Nunca en el buscador. */
    EMERGENCY(ModuleIds.EMERGENCY, "NODE-EME"),
    /** Grupo de gastos compartidos: tags = participantes (incluido «Yo»). */
    SPLIT_GROUP(ModuleIds.DEBTS, "NODE-PRE"),
    /** Gasto del grupo: person = quién pagó, amountCents, tags = entre quién se reparte (vacío = todos), date. */
    SPLIT_EXPENSE(ModuleIds.DEBTS, "NODE-PRE", SPLIT_GROUP),
    /** Parada del itinerario de un viaje: date, unit = hora «HH:mm» opcional, place = lugar. */
    ITINERARY(ModuleIds.TRIPS, "NODE-VIA", TRIP),

    // 0.9.20 (misma tabla life_records, sin cambiar el esquema)
    /** Receta: progress = raciones, target = minutos, place = ingredientes (uno por línea), note = pasos, tags = etiquetas. */
    RECIPE(ModuleIds.RECIPES, "NODE-RCT"),
    /** Plato del menú semanal: date = día, status = [com.allthis.core.organize.MealSlot], title = plato, target = id de la receta (opcional). */
    MEAL(ModuleIds.RECIPES, "NODE-RCT"),
    /**
     * Suministro: status = [com.allthis.core.organize.SupplyType], person = compañía, target = precio por unidad en millonésimas
     * de euro, amountCents = cuota fija mensual (opcional), note.
     */
    SUPPLY(ModuleIds.SUPPLIES, "NODE-SUM"),
    /** Lectura del contador: date, progress = lectura en milésimas, status = [METER_CHANGED] si se cambió el contador, note. */
    SUPPLY_READING(ModuleIds.SUPPLIES, "NODE-SUM", SUPPLY),
    /** Fichaje: date = día de entrada, target = entrada y progress = salida (epoch ms; null = abierto), note. */
    CLOCK_ENTRY(ModuleIds.CLOCK, "NODE-FIC"),
    /** Pausa de un fichaje: target = inicio y progress = fin (epoch ms; null = en pausa). */
    CLOCK_PAUSE(ModuleIds.CLOCK, "NODE-FIC", CLOCK_ENTRY),
    /** Ajustes del fichaje (uno solo): target = jornada semanal en minutos. */
    CLOCK_SETTINGS(ModuleIds.CLOCK, "NODE-FIC"),

    // 0.9.21 · Mi garaje (misma tabla life_records, sin cambiar el esquema)
    /**
     * Aparcamiento: place = coordenadas «lat,lon» (vacío = sin ubicación), date = día, target = hora de aparcar (epoch ms),
     * progress = fin del parquímetro (epoch ms; null = sin parquímetro), everyDays = minutos de aviso antes del fin,
     * status = [ParkingSource], note = planta, plaza…, unit = dirección, precisión y foto ([com.allthis.core.organize.KeyValues]),
     * done = coche recogido (queda en el historial).
     */
    PARKING(ModuleIds.PARKING, "NODE-APC"),
    /**
     * Trayecto: date = día de salida, target = salida y progress = llegada (epoch ms; null = en curso), status = laboral o
     * personal, person = vehículo, note, unit = distancia, de dónde sale, puntos de inicio y fin y cuentakilómetros.
     */
    DRIVE(ModuleIds.DRIVES, "NODE-TRY"),
    /** Ajustes de los trayectos (uno solo): target = precio por km en milésimas de euro (null = sin coste). */
    DRIVE_SETTINGS(ModuleIds.DRIVES, "NODE-TRY");

    companion object {
        fun ofModule(moduleId: String): List<RecordKind> = entries.filter { it.moduleId == moduleId }
        fun parse(key: String): RecordKind? = runCatching { valueOf(key) }.getOrNull()
    }
}

/** Dónde se guarda un objeto («Dónde guardé las cosas»). */
enum class StorageSpot(val label: String) { CLOSET("Armario"), DRAWER("Cajón"), BOX("Caja"), SHELF("Estante"), OTHER("Otro sitio") }

/** Estado de una idea de regalo. */
enum class GiftStatus(val label: String) { IDEA("Idea"), BOUGHT("Comprado"), GIVEN("Dado") }

/** Cita de una mascota. */
enum class PetEventKind(val label: String) { VACCINE("Vacuna"), VET("Veterinario"), DEWORM("Desparasitación"), OTHER("Otro") }

/** Dirección de un apunte de dinero. */
enum class DebtDirection(val label: String) { OWED_TO_ME("Me deben"), I_OWE("Debo") }

/** Dónde está un producto de la despensa (0.9.19). */
enum class PantrySpot(val label: String) { FRIDGE("Nevera"), FREEZER("Congelador"), PANTRY("Despensa") }

/** Apartados de la ficha de emergencia, en el orden en que se muestran (0.9.19). */
enum class EmergencySection(val label: String) {
    BLOOD("Grupo sanguíneo"), ALLERGY("Alergias"), CONDITION("Enfermedades"), MEDICATION("Medicación"),
    CONTACT("Contactos de emergencia"), DOCTOR("Médicos"), OTHER("Otros datos");

    /** Contactos y médicos llevan nombre y teléfono, y se pueden llamar. */
    val callable get() = this == CONTACT || this == DOCTOR
}

/** Cómo terminó un producto de la despensa (queda en su historial). */
enum class PantryEnd(val label: String) { USED("Gastado"), WASTED("Tirado") }

data class LifeRecord(
    val id: Long = 0,
    val kind: RecordKind,
    val parentId: Long? = null,
    val title: String,
    val person: String = "",
    val place: String = "",
    val status: String = "",
    val note: String = "",
    val tags: List<String> = emptyList(),
    val amountCents: Long? = null,
    val direction: DebtDirection? = null,
    val date: LocalDate? = null,
    val endDate: LocalDate? = null,
    val everyDays: Int? = null,
    val target: Long? = null,
    val progress: Long? = null,
    val unit: String = "",
    val done: Boolean = false,
    val doneAt: LocalDate? = null,
    val notify: Boolean = false,
    val reminderTaskId: Long? = null,
    val sortOrder: Int = 0,
    val isDemo: Boolean = false,
    val createdAt: Long = 0,
)

data class RecordLog(val id: Long = 0, val recordId: Long, val date: LocalDate, val note: String = "", val value: Long? = null)

private fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

fun LifeRecordEntity.toModel(): LifeRecord? {
    val k = RecordKind.parse(kind) ?: return null // tipos de una versión futura se ignoran sin borrarlos
    return LifeRecord(
        id, k, parentId, title, person, place, status, note,
        tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }, amountCents,
        direction.takeIf { it.isNotBlank() }?.let { runCatching { DebtDirection.valueOf(it) }.getOrNull() },
        date.toDate(), endDate.toDate(), everyDays, target, progress, unit, done, doneAt.toDate(), notify, reminderTaskId, sortOrder, isDemo, createdAt,
    )
}

fun LifeRecord.toEntity(createdAt: Long, updatedAt: Long) = LifeRecordEntity(
    id, kind.name, parentId, title, person, place, status, note, tags.joinToString(",") { it.replace(",", " ").trim() }, amountCents,
    direction?.name ?: "", date?.toString(), endDate?.toString(), everyDays, target, progress, unit, done, doneAt?.toString(), notify,
    reminderTaskId, sortOrder, isDemo, createdAt, updatedAt,
)

fun LifeRecordLogEntity.toModel() = RecordLog(id, recordId, LocalDate.parse(date), note, value)

// ---------------- Ciclo menstrual ----------------

enum class CycleSymptom(val label: String) {
    CRAMPS("Dolor abdominal"), HEADACHE("Dolor de cabeza"), BLOATING("Hinchazón"), BREASTS("Pecho sensible"),
    ACNE("Acné"), BACKACHE("Dolor de espalda"), NAUSEA("Náuseas"), TIRED("Cansancio"), CRAVINGS("Antojos"),
}

enum class CycleMood(val label: String) { GOOD("Bien"), CALM("Tranquila"), SENSITIVE("Sensible"), IRRITABLE("Irritable"), SAD("Triste"), ANXIOUS("Ansiosa") }

enum class Protection(val label: String) { PROTECTED("Con protección"), UNPROTECTED("Sin protección") }

data class CycleDay(
    val date: LocalDate,
    val flow: CycleFlow = CycleFlow.NONE,
    val symptoms: Set<CycleSymptom> = emptySet(),
    val mood: CycleMood? = null,
    val sex: Boolean = false,
    /** Solo si hubo relaciones; null = sin indicar. */
    val protection: Protection? = null,
    val note: String = "",
    val isDemo: Boolean = false,
) {
    /** Un día sin nada anotado no se guarda (y si existía, se borra al dejarlo vacío). */
    val isEmpty get() = flow == CycleFlow.NONE && symptoms.isEmpty() && mood == null && !sex && note.isBlank()
}

fun CycleDayEntity.toModel() = CycleDay(
    LocalDate.parse(date),
    runCatching { CycleFlow.valueOf(flow) }.getOrDefault(CycleFlow.NONE),
    symptoms.split(',').mapNotNull { s -> runCatching { CycleSymptom.valueOf(s.trim()) }.getOrNull() }.toSet(),
    mood.takeIf { it.isNotBlank() }?.let { runCatching { CycleMood.valueOf(it) }.getOrNull() },
    sex,
    protection.takeIf { it.isNotBlank() }?.let { runCatching { Protection.valueOf(it) }.getOrNull() },
    note, isDemo,
)

fun CycleDay.toEntity(id: Long, createdAt: Long, updatedAt: Long) = CycleDayEntity(
    id, date.toString(), flow.name, symptoms.joinToString(",") { it.name }, mood?.name ?: "", sex,
    if (sex) protection?.name ?: "" else "", note, isDemo, createdAt, updatedAt,
)

// ---------------- 0.9.20 · Suministros y fichaje ----------------

/** Marca de [RecordKind.SUPPLY_READING] cuando se cambió el contador (la lectura empieza de cero). */
const val METER_CHANGED = "METER_CHANGED"

private fun Long.toLocalDateTime(): java.time.LocalDateTime =
    java.time.Instant.ofEpochMilli(this).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()

/** Lectura del contador para la lógica de core-organize. */
fun LifeRecord.toMeterReading(): com.allthis.core.organize.MeterReading? {
    if (kind != RecordKind.SUPPLY_READING) return null
    return com.allthis.core.organize.MeterReading(date ?: return null, progress ?: return null, status == METER_CHANGED)
}

/** Fichaje con sus pausas para la lógica de core-organize (null si le falta la entrada). */
fun LifeRecord.toClockShift(pauses: List<LifeRecord>): com.allthis.core.organize.ClockShift? {
    if (kind != RecordKind.CLOCK_ENTRY) return null
    val start = target ?: return null
    return com.allthis.core.organize.ClockShift(
        start.toLocalDateTime(), progress?.toLocalDateTime(),
        pauses.filter { it.kind == RecordKind.CLOCK_PAUSE && it.parentId == id && it.target != null }
            .map { com.allthis.core.organize.ClockPause(it.target!!.toLocalDateTime(), it.progress?.toLocalDateTime()) },
    )
}
