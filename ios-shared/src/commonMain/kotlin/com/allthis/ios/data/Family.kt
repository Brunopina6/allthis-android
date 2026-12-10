package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// ── Familia (10-dic, plan 3.3, hueco 18) ──
// Personas de la familia (registro «member») con su cumpleaños como cuenta atrás anual enlazada, acontecimientos familiares
// (aniversarios, santos, cole…) enlazados a una persona y la vista «Familia» con los próximos cumpleaños. Como `FamilyRepository`
// de Android, pero sin depender de importar datos: todo se apunta a mano en el iPhone. Lo de antes («Personas y acontecimientos»
// con el tipo «Cumpleaños») se conserva tal cual y se puede pasar a Familia sin borrar nada.

/** Tipos de acontecimiento familiar ([CountdownEvent.familyKind]), con los nombres de `FamilyEventKind` de Android y «Santo». */
internal object FamilyKind {
    const val BIRTHDAY = "BIRTHDAY"
    const val ANNIVERSARY = "ANNIVERSARY"
    const val SAINT = "SAINT"
    const val APPOINTMENT = "APPOINTMENT"
    const val SCHOOL = "SCHOOL"
    const val VACATION = "VACATION"
    const val OTHER = "OTHER"

    /** Los que se eligen al crear un acontecimiento (el cumpleaños sale solo de la persona). */
    val choosable = listOf(ANNIVERSARY, SAINT, APPOINTMENT, SCHOOL, VACATION, OTHER)

    fun label(k: String): String = when (k) {
        BIRTHDAY -> "Cumpleaños"
        ANNIVERSARY -> "Aniversario"
        SAINT -> "Santo"
        APPOINTMENT -> "Cita"
        SCHOOL -> "Colegio y actividades"
        VACATION -> "Vacaciones"
        else -> "Otro"
    }

    /** Icono de la cuenta atrás (claves de EventIcons). */
    fun icon(k: String): String = when (k) {
        BIRTHDAY -> "cake"
        ANNIVERSARY -> "heart"
        SAINT -> "star"
        APPOINTMENT -> "family"
        SCHOOL -> "school"
        VACATION -> "beach"
        else -> "event"
    }

    /** Se repiten cada año solos (cumpleaños, aniversarios y santos). */
    fun yearly(k: String): Boolean = k == BIRTHDAY || k == ANNIVERSARY || k == SAINT
}

/** Fecha de nacimiento: con año o solo día y mes (p. ej. un contacto sin año). */
data class Birth(val month: Int, val day: Int, val year: Int?)

/** Una fecha próxima de la vista «Familia»: un cumpleaños de una persona o un acontecimiento enlazado. */
data class FamilyDate(
    val date: LocalDate,
    val days: Int,
    val title: String,
    val kind: String,
    /** Persona (registro «member») o null. */
    val memberId: String?,
    /** Cuenta atrás enlazada (null si la persona aún no la tiene). */
    val eventId: String?,
    /** Años que cumple (cumpleaños con año) o que se celebran (aniversario con año); null si no se sabe. */
    val years: Int?,
)

object Family {
    /** Tipo de registro de una persona de la familia. */
    internal const val KIND = "member"
    /** Cumpleaños sin año, «MM-DD» (con año va en [Rec.date]). */
    internal const val BIRTH_MD = "md"
    /** Foto: copia sin ubicación en la carpeta de la app (la misma clave que la foto del aparcamiento: [ParkingPhoto]). */
    internal const val PHOTO = "photo"
    internal const val PHONE = "tel"
    /** En un registro antiguo «person»: ya pasado a Familia (id de la persona o de la cuenta atrás). Deja de avisar, no se borra. */
    internal const val MOVED = "familia"
    internal const val CATEGORY = "Familia"

    /** Parentescos, en el orden y con el texto de `FamilyRelation` de Android. */
    val relations = listOf("Pareja", "Hijo/a", "Madre/padre", "Hermano/a", "Abuelo/a", "Nieto/a", "Otro familiar", "Amistad", "Otra persona")

    private val monthsLong = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    fun members(d: AppData): List<Rec> = d.records.filter { it.kind == KIND }

    // ───────────── Fecha de nacimiento ─────────────

    fun birth(m: Rec): Birth? {
        Days.parse(m.date)?.let { return Birth(it.month.ordinal + 1, it.day, it.year) }
        val md = m.x(BIRTH_MD).split('-').mapNotNull { it.toIntOrNull() }
        if (md.size != 2) return null
        // 2000 es bisiesto: así vale también el 29 de febrero.
        return runCatching { LocalDate(2000, md[0], md[1]) }.getOrNull()?.let { Birth(md[0], md[1], null) }
    }

    /** Pone la fecha de nacimiento: [iso] completa; sin [knowYear] se guarda solo el día y el mes. Null la quita. */
    fun withBirth(m: Rec, iso: String?, knowYear: Boolean): Rec {
        val d = Days.parse(iso) ?: return m.copy(date = null, extra = m.extra - BIRTH_MD)
        return if (knowYear) m.copy(date = d.toString(), extra = m.extra - BIRTH_MD)
        else m.copy(date = null, extra = m.extra + (BIRTH_MD to "${two(d.month.ordinal + 1)}-${two(d.day)}"))
    }

    /** Próximo cumpleaños, hoy incluido. Un 29 de febrero se celebra el 28 los años que no son bisiestos (como Android). */
    fun nextBirthday(m: Rec, today: LocalDate): LocalDate? {
        val b = birth(m) ?: return null
        return Days.nextYearly("2000-${two(b.month)}-${two(b.day)}", today)
    }

    /** Años que cumple en el próximo cumpleaños (null sin año). */
    fun turning(m: Rec, today: LocalDate): Int? {
        val y = birth(m)?.year ?: return null
        return nextBirthday(m, today)?.let { it.year - y }?.takeIf { it in 1..130 }
    }

    /** Años cumplidos hoy (null sin año o si la fecha es futura). */
    fun age(m: Rec, today: LocalDate): Int? {
        val b = birth(m) ?: return null
        val y = b.year ?: return null
        // El cumpleaños de este año: un 29 de febrero, el 28 si el año no es bisiesto (como [nextBirthday]).
        val thisYear = runCatching { LocalDate(today.year, b.month, b.day) }.getOrElse { LocalDate(today.year, b.month, 28) }
        val a = today.year - y - if (today < thisYear) 1 else 0
        return a.takeIf { it in 0..130 }
    }

    /** «5 de marzo de 2018» o «5 de marzo» (sin año). */
    fun birthText(m: Rec): String? = birth(m)?.let { b -> "${b.day} de ${monthsLong[b.month - 1]}" + (b.year?.let { " de $it" } ?: "") }

    /** Línea de la persona: «Hijo/a · 7 años». */
    fun subtitle(m: Rec, today: LocalDate): String =
        listOfNotNull(m.status.ifBlank { null }, age(m, today)?.let { "$it año${if (it == 1) "" else "s"}" }).joinToString(" · ")

    /** «¡Hoy cumple 8!», «Cumple 8 mañana», «Cumple 8 en 20 días» (o «Su cumpleaños…» sin año). */
    fun birthdayLine(m: Rec, today: LocalDate): String? {
        val next = nextBirthday(m, today) ?: return null
        val n = today.daysUntil(next)
        val t = turning(m, today)
        return when {
            n == 0 -> if (t != null) "¡Hoy cumple $t!" else "¡Hoy es su cumpleaños!"
            n == 1 -> if (t != null) "Cumple $t mañana" else "Su cumpleaños es mañana"
            else -> if (t != null) "Cumple $t en $n días" else "Su cumpleaños, en $n días"
        }
    }

    // ───────────── Cumpleaños como cuenta atrás anual ─────────────

    fun birthdayTitle(name: String) = "Cumpleaños de ${name.trim()}"

    /** Avisos del cumpleaños, como Android: el día antes a las 09:00 y el mismo día. */
    internal val birthdayAlerts: List<String> = listOf("0", Alerts.withTime("1d", LocalTime(9, 0)))

    /** La cuenta atrás del cumpleaños de la persona [memberId], si la tiene. */
    fun birthdayEvent(events: List<CountdownEvent>, memberId: String): CountdownEvent? =
        events.firstOrNull { it.familyKind == FamilyKind.BIRTHDAY && it.memberId == memberId }

    // Palabras que no son parte del nombre en «Cumpleaños de Ana», «Cumple de la abuela», «Feliz cumple, Ana».
    private val notName = setOf("de", "del", "la", "el", "mi", "su", "feliz")
    private fun nameWords(s: String): List<String> = TextNorm.words(s).filterNot { it in notName || it.startsWith("cumple") }
    private fun hasRun(haystack: List<String>, needle: List<String>): Boolean =
        needle.isNotEmpty() && needle.size <= haystack.size && (0..haystack.size - needle.size).any { i -> haystack.subList(i, i + needle.size) == needle }

    /**
     * ¿Es el mismo nombre? Uno contiene al otro como palabras enteras y seguidas, sin acentos ni mayúsculas: «Ana» y «Ana García» sí;
     * «Luis» y «Luisa», o «Ana» y «Mariana», no. Se ignoran «cumpleaños», «de», «la»… («Cumpleaños de Ana» es «Ana»).
     */
    fun sameName(a: String, b: String): Boolean {
        val x = nameWords(a)
        val y = nameWords(b)
        return hasRun(x, y) || hasRun(y, x)
    }

    /** ¿[title] es el cumpleaños de [name]? Tiene que decir «cumple…» y el nombre ([sameName]): «Santa Lucía» no es el cumpleaños de Lucía. */
    fun isBirthdayOf(title: String, name: String): Boolean = TextNorm.words(title).any { it.startsWith("cumple") } && sameName(title, name)

    /**
     * Cuenta atrás de cumpleaños de la persona que ya existía sin enlazar y que se enlaza en vez de crear otra (así no avisa dos veces):
     * del mismo día y mes, con «cumple…» y su nombre en el título ([isBirthdayOf]), y anual o de una sola vez que aún no ha pasado. Si hay
     * varias, primero la que tiene justo su nombre.
     */
    fun adoptable(events: List<CountdownEvent>, m: Rec, today: LocalDate): CountdownEvent? {
        val b = birth(m) ?: return null
        if (nameWords(m.title).isEmpty()) return null
        return events.filter { e ->
            val d = Days.parse(e.date) ?: return@filter false
            e.familyKind.isBlank() && d.month.ordinal + 1 == b.month && d.day == b.day && isBirthdayOf(e.title, m.title) &&
                (e.repeat == Repeat.YEARLY || (!Repeat.isOn(e.repeat) && d >= today))
        }.sortedBy { if (nameWords(it.title) == nameWords(m.title)) 0 else 1 }.firstOrNull()
    }

    /**
     * La cuenta atrás que debe tener la persona [m] (null si no tiene fecha de nacimiento). Parte de [existing] si ya la tenía (conserva
     * sus avisos, su color, su foto y su historial; el inicio no cambia). Anual desde la fecha de nacimiento; sin año, desde el próximo
     * cumpleaños. [Store.saveCountdown] congela el historial de ciclos si cambia la fecha (hueco 22).
     */
    fun birthdayFor(m: Rec, existing: CountdownEvent?, today: LocalDate): CountdownEvent? {
        val b = birth(m) ?: return null
        val sameDay = existing?.let { Days.parse(it.date) }?.takeIf { it.month.ordinal + 1 == b.month && it.day == b.day }
        val anchor = when {
            b.year != null -> Days.parse(m.date)!!.toString()
            // Sin año: si ya tenía el mismo día y mes, no se toca (cambiar el año de la serie congelaría el historial sin motivo).
            sameDay != null -> sameDay.toString()
            // Un 29 de febrero sin año: la serie se ancla en el último 29 de febrero, así sale el 28 los años normales y el 29 en los
            // bisiestos, como [nextBirthday] (anclada en un 28, la repetición anual se quedaba en el 28 también en los bisiestos).
            b.month == 2 && b.day == 29 -> lastLeapDay(nextBirthday(m, today)!!.year).toString()
            else -> nextBirthday(m, today)!!.toString()
        }
        val base = existing ?: CountdownEvent("", "", today.toString(), anchor, icon = FamilyKind.icon(FamilyKind.BIRTHDAY), color = "peach",
            alerts = birthdayAlerts, category = CATEGORY)
        return base.copy(title = birthdayTitle(m.title), date = anchor, repeat = Repeat.YEARLY, every = 1, time = base.time,
            familyKind = FamilyKind.BIRTHDAY, memberId = m.id, category = base.category.ifBlank { CATEGORY })
    }

    /** Fechas antiguas («person» de «Personas y acontecimientos») que aún avisan solas y se pueden pasar a Familia. */
    fun legacy(d: AppData): List<Rec> = d.records.filter { it.kind == "person" && it.status in FamilyCalc.yearly && it.x(MOVED).isBlank() && Days.parse(it.date) != null }

    private fun lastLeapDay(year: Int): LocalDate {
        var y = year
        while (runCatching { LocalDate(y, 2, 29) }.isFailure) y--
        return LocalDate(y, 2, 29)
    }

    /**
     * ¿La fecha antigua «Cumpleaños» [r] es el cumpleaños de la persona [m]? Mismo día y mes, el mismo nombre ([sameName]: «Ana» y
     * «Ana García» sí) y, si las dos tienen año, el mismo año.
     */
    private fun isLegacyOf(r: Rec, m: Rec): Boolean {
        val b = birth(m) ?: return false
        val rd = Days.parse(r.date) ?: return false
        return r.kind == "person" && r.status == "Cumpleaños" && rd.month.ordinal + 1 == b.month && rd.day == b.day &&
            (b.year == null || b.year == rd.year) && sameName(r.title, m.title)
    }

    /** Fechas antiguas «Cumpleaños» de la misma persona ([isLegacyOf]): se marcan al guardarla para no avisar dos veces. */
    fun legacyDuplicates(d: AppData, m: Rec): List<Rec> = legacy(d).filter { isLegacyOf(it, m) }

    /** La persona de Familia de una fecha antigua «Cumpleaños» (primero la del nombre exacto), o null si no hay. */
    fun memberForLegacy(d: AppData, r: Rec): Rec? =
        members(d).filter { isLegacyOf(r, it) }.sortedBy { if (nameWords(it.title) == nameWords(r.title)) 0 else 1 }.firstOrNull()

    /**
     * Fechas antiguas «Cumpleaños» sin marcar de alguien que ya está en Familia (p. ej. llegaron después, al importar de Android o
     * apuntadas en la lista anterior): no avisan, porque ya avisa su cuenta atrás. No se tocan: se marcan al pasarlas a Familia o al
     * guardar la persona.
     */
    fun coveredLegacy(d: AppData): Set<String> {
        val ms = members(d).filter { birth(it) != null }
        if (ms.isEmpty()) return emptySet()
        return legacy(d).filter { r -> ms.any { isLegacyOf(r, it) } }.map { it.id }.toSet()
    }

    /** La persona que sale de una fecha antigua «Cumpleaños» (el nombre, la fecha y la nota). */
    fun memberFromLegacy(r: Rec): Rec = Rec("", KIND, r.title.trim(), date = r.date, note = r.note)

    /** El acontecimiento anual que sale de una fecha antigua «Aniversario» o «Santo». */
    fun eventFromLegacy(r: Rec, today: LocalDate): CountdownEvent {
        val kind = if (r.status == "Santo") FamilyKind.SAINT else FamilyKind.ANNIVERSARY
        return CountdownEvent("", r.title.trim(), today.toString(), r.date!!, icon = FamilyKind.icon(kind), color = "pink", repeat = Repeat.YEARLY,
            alerts = birthdayAlerts, note = r.note, category = CATEGORY, familyKind = kind)
    }

    // ───────────── Acontecimientos enlazados ─────────────

    /** Un acontecimiento familiar nuevo (aniversarios y santos se repiten cada año). */
    fun newEvent(title: String, kind: String, memberId: String?, date: String, time: String?, color: String, today: LocalDate): CountdownEvent =
        CountdownEvent("", title.trim(), today.toString(), date, time = time, icon = FamilyKind.icon(kind), color = color,
            repeat = if (FamilyKind.yearly(kind)) Repeat.YEARLY else Repeat.NONE, alerts = birthdayAlerts, category = CATEGORY,
            familyKind = kind, memberId = memberId)

    /** Cuentas atrás familiares (cumpleaños y acontecimientos enlazados). */
    fun events(d: AppData): List<CountdownEvent> = d.events.filter { it.familyKind.isNotBlank() }

    /** Años que se celebran en [day] en un acontecimiento anual con fecha de origen pasada (bodas: «10 años»). */
    fun yearsAt(e: CountdownEvent, day: LocalDate): Int? {
        if (e.familyKind != FamilyKind.ANNIVERSARY || e.repeat != Repeat.YEARLY) return null
        val origin = Days.parse(e.date) ?: return null
        return (day.year - origin.year).takeIf { it in 1..130 }
    }

    /**
     * Próximas fechas de la familia (hoy incluido) hasta [within] días: los cumpleaños de las personas (tengan o no su cuenta atrás) y los
     * acontecimientos enlazados que no hayan pasado. Un cumpleaños enlazado a una persona que sigue existiendo no sale dos veces.
     */
    fun upcoming(d: AppData, now: LocalDateTime, within: Int = 366): List<FamilyDate> {
        val today = now.date
        val members = members(d).associateBy { it.id }
        val out = mutableListOf<FamilyDate>()
        members.values.forEach { m ->
            val next = nextBirthday(m, today) ?: return@forEach
            out += FamilyDate(next, today.daysUntil(next), birthdayTitle(m.title), FamilyKind.BIRTHDAY, m.id, birthdayEvent(d.events, m.id)?.id, turning(m, today))
        }
        events(d).forEach { e ->
            if (e.familyKind == FamilyKind.BIRTHDAY && e.memberId != null && e.memberId in members) return@forEach
            if (Countdowns.isPast(e, now)) return@forEach
            val next = Countdowns.next(e, now) ?: return@forEach
            out += FamilyDate(next, today.daysUntil(next), e.title, e.familyKind, e.memberId?.takeIf { it in members }, e.id, yearsAt(e, next))
        }
        return out.filter { it.days in 0..within }.sortedWith(compareBy<FamilyDate>({ it.date }, { it.title.lowercase() }))
    }

    /** «Hoy», «Mañana», «En 5 días», «El 3 de marzo» (más de un mes). */
    fun whenText(f: FamilyDate): String = when {
        f.days == 0 -> "Hoy"
        f.days == 1 -> "Mañana"
        f.days <= 31 -> "En ${f.days} días"
        else -> "El ${f.date.day} de ${monthsLong[f.date.month.ordinal]}"
    }

    /** Lo que se dice de cada fecha próxima: «Cumple 8 · en 5 días», «Aniversario · 10 años · mañana». */
    fun dateLine(f: FamilyDate): String {
        val what = when (f.kind) {
            FamilyKind.BIRTHDAY -> f.years?.let { "Cumple $it" } ?: "Cumpleaños"
            FamilyKind.ANNIVERSARY -> listOfNotNull("Aniversario", f.years?.let { "$it año${if (it == 1) "" else "s"}" }).joinToString(" · ")
            else -> FamilyKind.label(f.kind)
        }
        return "$what · ${whenText(f).replaceFirstChar { it.lowercase() }}"
    }

    // ───────────── En las cuentas atrás y en los avisos ─────────────

    /**
     * Título del aviso de una cuenta atrás familiar en [day]: «Cumpleaños de Ana (cumple 8)», «Boda (10 años)». Null = el de siempre
     * (no es familiar o no se sabe el año).
     */
    fun alertTitle(d: AppData, e: CountdownEvent, day: LocalDate): String? = when (e.familyKind) {
        FamilyKind.BIRTHDAY -> birthdayYears(d, e, day)?.let { "${e.title} (cumple $it)" }
        FamilyKind.ANNIVERSARY -> yearsAt(e, day)?.let { "${e.title} ($it año${if (it == 1) "" else "s"})" }
        else -> null
    }

    /** Años que cumple en [day] la persona de una cuenta atrás de cumpleaños (null si no hay persona o no se sabe el año). */
    fun birthdayYears(d: AppData, e: CountdownEvent, day: LocalDate): Int? {
        if (e.familyKind != FamilyKind.BIRTHDAY) return null
        val y = memberOf(d, e)?.let { birth(it)?.year } ?: return null
        return (day.year - y).takeIf { it in 1..130 }
    }

    /** La persona enlazada a una cuenta atrás (si sigue existiendo). */
    fun memberOf(d: AppData, e: CountdownEvent): Rec? = e.memberId?.let { id -> d.records.firstOrNull { it.id == id && it.kind == KIND } }

    /** Línea de la tarjeta de la cuenta atrás: «Cumple 8 · Hijo/a», «Aniversario · 10 años · Ana». Null si no es familiar. */
    fun cardLine(d: AppData, e: CountdownEvent, now: LocalDateTime): String? {
        if (e.familyKind.isBlank()) return null
        val m = memberOf(d, e)
        val next = Countdowns.next(e, now)
        return if (e.familyKind == FamilyKind.BIRTHDAY) {
            listOfNotNull(next?.let { birthdayYears(d, e, it) }?.let { "Cumple $it" } ?: "Cumpleaños", m?.status?.ifBlank { null }).joinToString(" · ")
        } else listOfNotNull(FamilyKind.label(e.familyKind), next?.let { yearsAt(e, it) }?.let { "$it año${if (it == 1) "" else "s"}" }, m?.title).joinToString(" · ")
    }

    private val trashJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /**
     * Si [restored] es una persona recién recuperada de «Eliminados recientemente», la cuenta atrás de su cumpleaños que sigue en la
     * papelera (se borraron juntas con [deleteMember]); si no, null.
     */
    internal fun birthdayInTrash(d: AppData, restored: TrashedItem): TrashedItem? {
        if (restored.kind != TrashKind.REC) return null
        val m = runCatching { trashJson.decodeFromString(Rec.serializer(), restored.json) }.getOrNull()?.takeIf { it.kind == KIND } ?: return null
        if (birthdayEvent(d.events, m.id) != null) return null
        return trashedBirthday(d, m.id)
    }

    /** La cuenta atrás del cumpleaños de [memberId] que está en «Eliminados recientemente» (la última que se borró), o null. */
    internal fun trashedBirthday(d: AppData, memberId: String): TrashedItem? = d.trash.firstOrNull { t ->
        t.kind == TrashKind.EVENT && runCatching { trashJson.decodeFromString(CountdownEvent.serializer(), t.json) }.getOrNull()
            ?.let { it.familyKind == FamilyKind.BIRTHDAY && it.memberId == memberId } == true
    }

    private val trashOut = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Antes de recuperar [t] de la papelera: si es la cuenta atrás del cumpleaños de una persona que ya tiene otra, vuelve como cuenta
     * atrás normal y con «Avisos activos» apagado (no se pierde nada y no llegan dos avisos del mismo cumpleaños). Si no, [t] tal cual.
     */
    internal fun withoutBirthdayClash(d: AppData, t: TrashedItem): TrashedItem {
        if (t.kind != TrashKind.EVENT) return t
        val e = runCatching { trashJson.decodeFromString(CountdownEvent.serializer(), t.json) }.getOrNull() ?: return t
        val member = e.memberId ?: return t
        if (e.familyKind != FamilyKind.BIRTHDAY || birthdayEvent(d.events, member) == null) return t
        return t.copy(json = trashOut.encodeToString(CountdownEvent.serializer(), e.copy(familyKind = "", memberId = null, alertsOn = false)))
    }

    /** Fotos de las personas (van en la copia de seguridad). */
    fun photoPaths(records: List<Rec>): List<String> = records.filter { it.kind == KIND }.map { it.x(PHOTO) }.filter { it.isNotBlank() }

    // ───────────── Desde Contactos ─────────────

    /** La persona con lo que devuelve el selector de Contactos (sin pedir permiso: iOS solo entrega el contacto elegido). */
    fun fromContact(base: Rec, c: PickedContact): Rec {
        var r = base.copy(title = c.name.trim().ifBlank { base.title })
        if (c.month != null && c.day != null && runCatching { LocalDate(c.year ?: 2000, c.month, c.day) }.isSuccess) {
            r = withBirth(r, LocalDate(c.year ?: 2000, c.month, c.day).toString(), c.year != null)
        }
        if (c.phone.isNotBlank()) r = r.copy(extra = r.extra + (PHONE to c.phone.trim()))
        return r
    }

    private fun two(n: Int) = n.toString().padStart(2, '0')
}

/** Un contacto elegido en el selector de Contactos de iOS: nombre, cumpleaños (con o sin año), teléfono y foto (ruta absoluta temporal). */
data class PickedContact(
    val name: String,
    val month: Int? = null,
    val day: Int? = null,
    val year: Int? = null,
    val phone: String = "",
    val photoPath: String? = null,
)

/**
 * Selector de Contactos de iOS (`CNContactPickerViewController`). No pide permiso de Contactos: iOS enseña la agenda fuera de la app
 * y solo entrega el contacto que se elige, así que dentro de LiveContainer no puede cerrar la app por falta de una clave de permiso.
 * [onResult] llega en el hilo principal: (contacto, motivo si falló); (null, null) si se cancela.
 */
expect object ContactPicker {
    fun pick(onResult: (PickedContact?, String?) -> Unit)
}

// ───────────── Operaciones del Store ─────────────

/**
 * Guarda una persona y pone al día su cumpleaños como cuenta atrás anual: lo crea, lo cambia o, si se quita la fecha de nacimiento, lo
 * manda a «Eliminados recientemente» (se puede recuperar). Si ya había una cuenta atrás de su cumpleaños sin enlazar, se enlaza en vez de
 * crear otra; y las fechas antiguas «Cumpleaños» de la misma persona dejan de avisar (se marcan, no se borran). Devuelve el id.
 */
fun Store.saveMember(m: Rec): String {
    val id = saveRec(m.copy(kind = Family.KIND, title = m.title.trim(), note = m.note.trim()))
    syncBirthday(id)
    return id
}

/** Pone al día la cuenta atrás del cumpleaños de la persona [id] (ver [saveMember]). Devuelve el id de la cuenta atrás o null. */
fun Store.syncBirthday(id: String): String? {
    var d = data.value
    val m = d.records.firstOrNull { it.id == id && it.kind == Family.KIND } ?: return null
    var linked = Family.birthdayEvent(d.events, id)
    // Si su cuenta atrás está en «Eliminados recientemente» (se borró en Cuentas atrás o se quitó la fecha), vuelve de allí con su
    // historial en vez de crear otra: así nunca hay dos del mismo cumpleaños (al recuperar la vieja, avisarían las dos).
    if (linked == null && Family.birth(m) != null) Family.trashedBirthday(d, id)?.let { t ->
        update { dd -> DeletedItems.restore(dd, t) ?: dd }
        d = data.value
        linked = Family.birthdayEvent(d.events, id)
    }
    val today = Format.today()
    val existing = linked ?: Family.adoptable(d.events, m, today)
    val want = Family.birthdayFor(m, existing, today)
    val eventId = when {
        want == null -> { if (linked != null) moveToTrash(TrashKind.EVENT, linked.id); null }
        want == existing -> existing.id
        else -> saveCountdown(want)
    }
    val dupes = Family.legacyDuplicates(data.value, m).map { it.id }.toSet()
    if (dupes.isNotEmpty()) update { dd -> dd.copy(records = dd.records.map { r -> if (r.id in dupes) r.copy(extra = r.extra + (Family.MOVED to id)) else r }) }
    return eventId
}

/**
 * Borra la persona: va a «Eliminados recientemente» con su cuenta atrás de cumpleaños (al recuperarla vuelven las dos). Los demás
 * acontecimientos se conservan (como Android) y se enseñan sin persona; guardan a quién eran, así que al recuperarla vuelven a estar
 * enlazados.
 */
fun Store.deleteMember(id: String) {
    Family.birthdayEvent(data.value.events, id)?.let { moveToTrash(TrashKind.EVENT, it.id) }
    moveToTrash(TrashKind.REC, id)
}

/** Crea o edita un acontecimiento familiar ([kind] de [FamilyKind]); los anuales se repiten cada año. Devuelve su id. */
fun Store.saveFamilyEvent(e: CountdownEvent, kind: String, memberId: String?): String =
    saveCountdown(e.copy(familyKind = kind, memberId = memberId, icon = if (e.familyKind != kind) FamilyKind.icon(kind) else e.icon,
        repeat = if (FamilyKind.yearly(kind)) Repeat.YEARLY else if (FamilyKind.yearly(e.familyKind)) Repeat.NONE else e.repeat,
        category = e.category.ifBlank { Family.CATEGORY }))

/**
 * Pasa a Familia una fecha antigua de «Personas y acontecimientos»: un «Cumpleaños» se convierte en persona (con su cuenta atrás) y un
 * «Aniversario» o «Santo» en acontecimiento anual. La fecha antigua no se borra: se marca y deja de avisar (así no avisa dos veces).
 * Devuelve el id de lo creado (persona o cuenta atrás), o null si no se pudo.
 */
fun Store.moveToFamily(recId: String): String? {
    val r = data.value.records.firstOrNull { it.id == recId && it.kind == "person" } ?: return null
    if (Days.parse(r.date) == null || r.status !in FamilyCalc.yearly) return null
    // Si la persona ya está en Familia (mismo nombre y día), se enlaza a ella: ni otra persona ni otra cuenta atrás.
    val already = if (r.status == "Cumpleaños") Family.memberForLegacy(data.value, r) else null
    val made = when {
        already != null -> already.id.also { syncBirthday(it) }
        r.status == "Cumpleaños" -> saveMember(Family.memberFromLegacy(r))
        else -> saveCountdown(Family.eventFromLegacy(r, Format.today()))
    }
    update { d -> d.copy(records = d.records.map { if (it.id == recId) it.copy(extra = it.extra + (Family.MOVED to made)) else it }) }
    return made
}
