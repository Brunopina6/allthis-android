package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

// Resumen diario, 0.16 puntos 5 y 6 (11-dic): recibos, Calendario del iPhone, ITV y seguros, orden por importancia y «Posibles
// problemas». Todo son reglas en el propio iPhone, sin IA ni red. La lógica es pura (se prueba en el ordenador); lo único que lee
// del iPhone está en [SummaryApple.read] y [SummaryHealth.read]. Nada de esto crea, paga ni mueve dinero: solo informa.

/** Importancia de un apartado: lo urgente sale antes en la pantalla y en el aviso (a igual importancia, el orden de siempre). */
enum class SummaryLevel { Info, Normal, Soon, Urgent }

/**
 * Lo que el resumen necesita además de los datos de AllThis.
 * - [apple]: eventos del Calendario del iPhone ya leídos (solo con «Ver aquí los eventos del iPhone» y el permiso dado).
 * - [money]: recibos y previsión ya calculados (si es null, se calculan con los datos que se pasan).
 * - [financeHidden]: Finanzas está protegida con Face ID ([NodeLock]) y el texto va a la pantalla bloqueada: los recibos y los
 *   avisos de saldo salen sin importes ni comercios.
 * - [health]: estado de las copias y de los avisos para «Posibles problemas».
 */
data class SummaryExtras(
    val apple: List<AppleEvent> = emptyList(),
    val money: SummaryMoney? = null,
    val financeHidden: Boolean = false,
    val health: SummaryHealth = SummaryHealth(),
) {
    companion object {
        /**
         * Para los avisos del resumen ([ReminderPlan]): [d] son los datos completos, [masked] los datos sin lo protegido y [hidden]
         * los nodos protegidos. Solo se lee lo que hace falta según los apartados encendidos.
         */
        fun forReminders(d: AppData, masked: AppData, hidden: Set<String>, base: LocalDate): SummaryExtras {
            val off = d.summaryOff.toSet()
            val financeHidden = SummaryNodes.finance in hidden
            val wantsMoney = SummarySection.Charges.name !in off || SummarySection.Problems.name !in off
            // Con Finanzas protegida se cuenta con los datos completos, pero solo se enseñan fechas y cuántos (sin importes ni nombres).
            val money = if (!wantsMoney) null else SummaryMoney.of(if (financeHidden) d else masked, base)
            val apple = if (SummarySection.IPhoneCalendar.name in off || SummaryNodes.calendar in hidden) emptyList()
            else SummaryApple.read(masked, base.plus(-SummaryApple.lookBack, DateTimeUnit.DAY), base.plus(8, DateTimeUnit.DAY))
            val health = if (SummarySection.Problems.name in off) SummaryHealth() else SummaryHealth.read()
            return SummaryExtras(apple, money, financeHidden, health)
        }
    }
}

/** Nodos que mira el resumen (los mismos identificadores que [NodeLock]). */
internal object SummaryNodes {
    const val finance = "finance.main"
    const val calendar = "agenda.calendar"
}

// ───────────────────────────── Recibos ─────────────────────────────

/**
 * Recibos, cuotas y suscripciones previstos y la curva de saldo de la previsión ([Forecast]), calculados una vez para [base] y
 * reutilizados en los días siguientes (los avisos se preparan 7 días por adelantado). [src]: los datos con los que se calculó.
 */
class SummaryMoney(val src: AppData, val base: LocalDate, val forecast: ForecastResult?, val charges: List<ExpectedCharge>) {
    /** Pagos previstos (cifras negativas de la previsión) desde [from], por fecha. */
    fun bills(from: LocalDate): List<FlowItem> = forecast?.items.orEmpty().filter { it.cents < 0 && it.date >= from }.sortedBy { it.date }

    /** Saldo previsto al acabar [day], o null sin saldo escrito en la previsión. */
    fun balanceOn(day: LocalDate): Long? = forecast?.curve?.firstOrNull { it.first == day }?.second

    companion object {
        fun of(d: AppData, base: LocalDate): SummaryMoney = SummaryMoney(
            d, base,
            runCatching { Forecast.build(d, base) }.getOrNull(),
            runCatching { ExpectedCharges.active(d, base) }.getOrDefault(emptyList()),
        )
    }
}

object SummaryCharges {
    /** «El próximo» solo si cae en la semana que viene (así no hay aviso diario solo por un recibo lejano). */
    internal const val nextWindow = 7
    internal const val maxPerDay = 3

    /**
     * Apartado «Recibos»: los de hoy (solo por la mañana), los de mañana, el próximo de la semana y los de este mes que aún no
     * aparecen en el extracto. Con [hidden], sin importes ni comercios.
     */
    fun lines(m: SummaryMoney, kind: SummaryKind, day: LocalDate, hidden: Boolean): Pair<List<String>, SummaryLevel> {
        val tomorrow = day.plus(1, DateTimeUnit.DAY)
        val bills = m.bills(day)
        val today = if (kind == SummaryKind.MORNING) bills.filter { it.date == day } else emptyList()
        val tom = bills.filter { it.date == tomorrow }
        val next = bills.firstOrNull { it.date > tomorrow && day.daysUntil(it.date) <= nextWindow }
        val missing = if (kind != SummaryKind.MORNING) emptyList() else m.charges.filter { !it.income }
            .map { ExpectedCharges.status(m.src, it, day) }.filter { it.state == ChargeState.MISSING }
        val out = mutableListOf<String>()
        if (hidden) {
            if (today.isNotEmpty()) out += "Hoy hay ${count(today.size)} previsto${plural(today.size)}"
            if (tom.isNotEmpty()) out += "Mañana hay ${count(tom.size)} previsto${plural(tom.size)}"
            if (next != null) out += "Próximo recibo previsto: el ${Format.date(next.date.toString())}"
            if (missing.isNotEmpty()) out += "Falta${if (missing.size == 1) "" else "n"} ${count(missing.size)} de este mes por aparecer"
            if (out.isNotEmpty()) out += "Finanzas está protegida: los detalles, al abrirla en AllThis"
        } else {
            today.take(maxPerDay).forEach { out += "Hoy se carga «${it.label}» (unos ${Format.moneyShort(-it.cents)})" }
            if (today.size > maxPerDay) out += "Hoy: y ${today.size - maxPerDay} recibo${plural(today.size - maxPerDay)} más"
            tom.take(maxPerDay).forEach { out += "Mañana se carga «${it.label}» (unos ${Format.moneyShort(-it.cents)})" }
            if (tom.size > maxPerDay) out += "Mañana: y ${tom.size - maxPerDay} recibo${plural(tom.size - maxPerDay)} más"
            if (next != null) out += "Próximo: «${next.label}» el ${Format.date(next.date.toString())} (unos ${Format.moneyShort(-next.cents)})"
            missing.take(maxPerDay).forEach { out += it.text.removeSuffix(".") }
        }
        val level = when {
            today.isNotEmpty() -> SummaryLevel.Urgent
            tom.isNotEmpty() || missing.isNotEmpty() -> SummaryLevel.Soon
            else -> SummaryLevel.Normal
        }
        return out to level
    }

    private fun count(n: Int) = if (n == 1) "1 recibo" else "$n recibos"
    private fun plural(n: Int) = if (n == 1) "" else "s"
}

// ───────────────────────────── Calendario del iPhone ─────────────────────────────

object SummaryApple {
    /** Días hacia atrás que se leen para ver los eventos de varios días que empezaron antes y siguen. */
    internal const val lookBack = 14
    internal const val maxLines = 6

    /**
     * Eventos del Calendario del iPhone entre [from] y [to], sin los que ya son de AllThis ([AppleMerge.visible]). Solo si la persona
     * activó «Ver aquí los eventos del iPhone» y el permiso ya está dado: el resumen nunca pide permiso. EventKit contesta en el
     * momento (en el iPhone y en el ordenador el resultado llega antes de volver); si no se puede leer, lista vacía.
     */
    fun read(d: AppData, from: LocalDate, to: LocalDate): List<AppleEvent> {
        if (!d.appleCalendarOn) return emptyList()
        return runCatching {
            if (AppleCalendar.status() != CalAccess.GRANTED) return emptyList()
            var got = emptyList<AppleEvent>()
            AppleCalendar.events(from.toString(), to.toString()) { l, _ -> got = l }
            AppleMerge.visible(got, d)
        }.getOrDefault(emptyList())
    }

    /** Eventos de [day]: primero los de todo el día, luego por hora; después, los de varios días que siguen. */
    fun lines(apple: List<AppleEvent>, day: LocalDate): Pair<List<String>, SummaryLevel> {
        val iso = day.toString()
        val starts = apple.filter { it.date == iso }.distinctBy { it.id + "|" + it.time }
            .sortedWith(compareBy({ !(it.allDay || it.time == null) }, { it.time ?: "" }, { it.title }))
            .map { e -> (if (e.allDay || e.time == null) "Todo el día" else e.time) + " · " + e.title }
        // Uno con hora que acaba justo a las 00:00 de [day] (una cena hasta medianoche) ya terminó: no «sigue».
        val going = apple.filter { e -> e.date < iso && (e.endDate ?: "") >= iso && !(e.endDate == iso && !e.allDay && e.endTime == "00:00") }
            .distinctBy { it.id }
            .map { e -> "Sigue: ${e.title} (hasta el ${Format.date(e.endDate!!)})" }
        val all = starts + going
        val shown = all.take(maxLines) + if (all.size > maxLines) listOf("Y ${all.size - maxLines} más en el calendario") else emptyList()
        return shown to if (starts.isNotEmpty()) SummaryLevel.Soon else SummaryLevel.Normal
    }
}

// ───────────────────────────── ITV y seguros ─────────────────────────────

object SummaryCar {
    /** La ITV y los vencimientos de seguros salen 30 días antes. */
    internal const val window = 30
    /** El plazo orientativo para decir que no renuevas sale 15 días antes. */
    internal const val noticeWindow = 15
    /** Una ITV pasada de fecha sigue saliendo 60 días; un seguro vencido, 30. */
    internal const val itvLate = 60
    internal const val insuranceLate = 30
    /** Urgente si falta una semana o menos. */
    internal const val urgentDays = 7
    internal const val maxLines = 6

    /** ITV y seguro de los vehículos de Garaje (sin los archivados) y fichas de Seguros, del más cercano al más lejano. */
    fun lines(d: AppData, day: LocalDate): Pair<List<String>, SummaryLevel> {
        val items = mutableListOf<Pair<Int, String>>()
        for (v in GarageMore.active(d.records).filter { !it.done }) {
            Days.until(v.date, day)?.takeIf { it in -itvLate..window }?.let { n ->
                items += n to "ITV de ${v.title}: " + when {
                    n < 0 -> "venció ${Days.inDays(n)}"
                    n == 0 -> "es hoy"
                    else -> "${Days.inDays(n)} (${Format.date(v.date!!)})"
                }
            }
            Days.until(v.endDate, day)?.takeIf { it in -insuranceLate..window }?.let { n ->
                items += n to "Seguro de ${v.title}: " + if (n < 0) "venció ${Days.inDays(n)}" else "vence ${Days.inDays(n)}"
            }
        }
        for (r in Insurance.active(d.records)) {
            val toExp = Days.until(r.endDate, day) ?: continue
            val notice = Insurance.noticeDay(r.endDate) ?: continue
            val toNotice = day.daysUntil(notice)
            when {
                toExp < 0 -> if (toExp >= -insuranceLate) items += toExp to "Seguro «${r.title}»: venció ${Days.inDays(toExp)}"
                toNotice == 0 -> items += 0 to "Seguro «${r.title}»: hoy es el último día (orientativo) para decir que no lo renuevas"
                toNotice in 1..noticeWindow -> items += toNotice to "Seguro «${r.title}»: si no quieres renovarlo, avisa antes del ${Format.date(notice.toString())} (orientativo)"
                toExp <= window && toNotice < 0 -> items += toExp to "Seguro «${r.title}»: vence ${Days.inDays(toExp)}"
            }
        }
        val sorted = items.sortedBy { it.first }
        val shown = sorted.take(maxLines).map { it.second } + if (sorted.size > maxLines) listOf("Y ${sorted.size - maxLines} más en Garaje y Seguros") else emptyList()
        val level = if (sorted.any { it.first <= urgentDays }) SummaryLevel.Urgent else SummaryLevel.Normal
        return shown to level
    }
}

// ───────────────────────────── Posibles problemas ─────────────────────────────

/**
 * Estado de las copias y de los avisos para «Posibles problemas». [autoBackup] es null si no se pudo leer (iPhone bloqueado): entonces
 * no se dice nada de la copia automática, para no inventar un problema. [techLog]: líneas del registro técnico (solo códigos).
 * [cutFixed]: avisos por lugar o que se repiten que no caben en el cupo de iOS ([TickStatus.cutFixed]).
 */
data class SummaryHealth(
    val autoBackup: AutoBackupState? = AutoBackupState(),
    val techLog: List<String> = emptyList(),
    val cutFixed: Int = 0,
) {
    companion object {
        fun read(): SummaryHealth {
            val readable = runCatching { BackupDisk.protectedDataAvailable() }.getOrDefault(false)
            return SummaryHealth(
                autoBackup = if (!readable) null else runCatching { AutoBackupRunner.state() }.getOrNull(),
                techLog = if (!readable) emptyList() else runCatching { TechLog.lines() }.getOrDefault(emptyList()),
                cutFixed = runCatching { ReminderTick.status.value.cutFixed }.getOrDefault(0),
            )
        }
    }
}

/** Un posible problema y lo importante que es. */
data class SummaryProblem(val text: String, val level: SummaryLevel)

object SummaryProblems {
    /** Días que se miran hacia delante para los recibos sin saldo. */
    internal const val shortfallDays = 14
    /** Hasta 3 días: urgente. */
    internal const val urgentDays = 3
    internal const val maxShortfalls = 2
    /** Sin copia automática, una copia de más de 30 días se considera antigua. */
    internal const val oldBackupDays = 30
    /** Días del registro técnico que se miran para los avisos que fallaron. */
    internal const val logDays = 7
    /** Resultados de la copia automática que no son un fallo (o que se arreglan solos al abrir AllThis). */
    private val notFailures = setOf("", "ok", "apagada", "no-toca", "en-marcha", "reintento", "sin-datos", "bloqueado")

    fun list(d: AppData, day: LocalDate, money: SummaryMoney?, hidden: Boolean, health: SummaryHealth): List<SummaryProblem> {
        val out = mutableListOf<SummaryProblem>()
        if (money != null) out += shortfalls(money, day, hidden)
        out += backups(d, day, health)
        out += reminders(day, health)
        return out.sortedByDescending { it.level }
    }

    /**
     * Recibos previstos en los próximos [shortfallDays] días con los que la previsión deja la cuenta en negativo. Solo con saldo
     * escrito en la previsión (sin él no se puede saber). Es una estimación, y así se dice.
     */
    internal fun shortfalls(m: SummaryMoney, day: LocalDate, hidden: Boolean): List<SummaryProblem> {
        if (m.forecast?.balanceToday == null) return emptyList()
        val until = day.plus(shortfallDays, DateTimeUnit.DAY)
        val short = m.bills(day).filter { it.date <= until }.mapNotNull { b -> m.balanceOn(b.date)?.takeIf { it < 0 }?.let { b to it } }
            .distinctBy { it.first.date to it.first.label }
        val out = short.take(maxShortfalls).map { (b, bal) ->
            val level = if (day.daysUntil(b.date) <= urgentDays) SummaryLevel.Urgent else SummaryLevel.Soon
            val text = if (hidden) "Puede que no haya saldo suficiente para un recibo previsto el ${Format.date(b.date.toString())} (detalles en Finanzas)"
            else "Puede que no haya saldo suficiente para «${b.label}» el ${Format.date(b.date.toString())}: la previsión deja la cuenta en ${Format.moneyShort(bal)} (estimación)"
            SummaryProblem(text, level)
        }
        val rest = short.size - out.size
        return if (rest > 0) out + SummaryProblem("Y $rest recibo${if (rest == 1) "" else "s"} más sin saldo previsto en las próximas dos semanas", SummaryLevel.Soon) else out
    }

    /**
     * Copias: la última es antigua (más de [oldBackupDays] días, o más de lo elegido en la copia automática y 2 días de margen), no
     * hay ninguna, o la última copia automática falló. Si la persona eligió no recordar las copias y no tiene copia automática, no se dice.
     */
    internal fun backups(d: AppData, day: LocalDate, h: SummaryHealth): List<SummaryProblem> {
        val auto = h.autoBackup
        val autoOn = d.autoBackup.days > 0
        if (!autoOn && d.backupRemindDays <= 0) return emptyList()
        if (!BackupReminder.hasData(d)) return emptyList()
        // Con copia automática y sin poder leer su estado, no se sabe cuándo fue la última: mejor no decir nada.
        if (autoOn && auto == null) return emptyList()
        val out = mutableListOf<SummaryProblem>()
        val last = maxOf(d.backupLastAt, auto?.lastAt ?: 0L)
        val limit = if (autoOn) d.autoBackup.days + 2 else oldBackupDays
        if (last <= 0) out += SummaryProblem("Aún no hay ninguna copia de seguridad de AllThis. Hazla en Ajustes › Copia de seguridad", SummaryLevel.Normal)
        else {
            val n = Time.local(last).date.daysUntil(day)
            if (n > limit) out += SummaryProblem("La última copia de seguridad es de hace $n días (${Format.date(Format.dayOf(last))}). Haz una nueva en Ajustes › Copia de seguridad", SummaryLevel.Normal)
        }
        if (auto != null && auto.lastTryAt > auto.lastAt && auto.lastCode !in notFailures) {
            out += SummaryProblem("La última copia automática no se pudo hacer: ${AutoBackupPolicy.message(auto.lastCode)}", SummaryLevel.Soon)
        }
        return out
    }

    /**
     * Avisos: fallos apuntados en el registro técnico en los últimos [logDays] días (error al pedir el permiso, o el aviso de prueba
     * que iOS no dejó pendiente) y avisos por lugar o que se repiten que no caben en el cupo de iOS.
     */
    internal fun reminders(day: LocalDate, h: SummaryHealth): List<SummaryProblem> {
        val from = day.plus(-(logDays - 1), DateTimeUnit.DAY).toString()
        val to = day.toString()
        val fails = h.techLog.count { l ->
            val p = l.split(" · ")
            val date = l.take(10)
            p.size >= 3 && date >= from && date <= to && p[1] == "avisos" &&
                (p[2] == "permiso-error" || (p[2] == "prueba" && p.getOrNull(3).orEmpty().startsWith("no-pendiente")))
        }
        val out = mutableListOf<SummaryProblem>()
        if (fails > 0) out += SummaryProblem(
            "Algún aviso no se pudo programar (${if (fails == 1) "1 vez" else "$fails veces"} esta semana). Míralo en Ajustes › Diagnóstico", SummaryLevel.Soon)
        if (h.cutFixed > 0) out += SummaryProblem(
            "${h.cutFixed} aviso${if (h.cutFixed == 1) "" else "s"} por lugar o que se repite${if (h.cutFixed == 1) "" else "n"} no cabe${if (h.cutFixed == 1) "" else "n"} en el iPhone. Míralo en Ajustes › Diagnóstico",
            SummaryLevel.Soon)
        return out
    }
}
