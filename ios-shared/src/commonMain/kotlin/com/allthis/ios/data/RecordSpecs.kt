package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** Secciones de AllThis hechas con registros (mismo contenido que en Android). */
object RecordSpecs {
    private fun t(label: String = "Nombre") = FieldSpec(Field.TITLE, label, required = true)
    private fun f(field: Field, label: String, vararg options: String, multiline: Boolean = false) = FieldSpec(field, label, options.toList(), multiline)

    private fun money(c: Long?) = c?.let { Format.money(it) }.orEmpty()
    private fun num(d: Double?) = d?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString().replace('.', ',') }.orEmpty()
    private fun join(vararg parts: String) = parts.filter { it.isNotBlank() }.joinToString(" · ")

    /** Riego, mantenimiento, «última vez»: cada N días desde la última fecha. */
    private fun everyBadge(r: Rec, today: LocalDate, okWord: String, dueWord: String): Badge? {
        val next = Days.plus(r.date, r.everyDays)
        if (r.date == null) return if (r.everyDays != null) Badge(dueWord, Tone.WARN) else null
        val since = Days.since(r.date, today) ?: return null
        val left = Days.until(next, today)
        return when {
            left == null -> Badge("Hace $since días", Tone.INFO)
            left < 0 -> Badge("$dueWord (${-left} d de retraso)", Tone.BAD)
            left == 0 -> Badge("$dueWord hoy", Tone.WARN)
            left == 1 -> Badge("Mañana", Tone.INFO)
            else -> Badge("$okWord · en $left días", Tone.GOOD)
        }
    }

    private fun everyReminder(r: Rec, text: String): Pair<String, String>? = Days.plus(r.date, r.everyDays)?.let { it to "$text: ${r.title}" }

    // ---------------- Agenda ----------------
    val routines = KindSpec(
        "routine", "Rutinas", "Añadir rutina",
        listOf(t(), f(Field.STATUS, "Tipo", "Mañana", "Noche", "Trabajo", "Limpieza", "Estudio", "Deporte", "Otra"), f(Field.NOTE, "Pasos (uno por línea)", multiline = true)),
        action = "Hecha hoy",
        badge = { r, today -> if (r.history.contains(today.toString())) Badge("Hecha hoy", Tone.GOOD) else Badge("Pendiente hoy", Tone.WARN) },
        subtitle = { r -> join(r.status, "${r.note.lines().count { it.isNotBlank() }} pasos".takeIf { r.note.isNotBlank() }.orEmpty()) },
        summary = { l, today -> "Hoy: ${l.count { it.history.contains(today.toString()) }} de ${l.size} hechas" },
    )
    val errands = KindSpec(
        "errand", "Gestiones", "Añadir gestión",
        listOf(t("Gestión"), f(Field.STATUS, "Estado", "Pendiente", "En trámite", "Esperando respuesta", "Resuelta"), f(Field.DATE, "Plazo"),
            f(Field.PERSON, "Contacto"), f(Field.PLACE, "Expediente o referencia"), f(Field.NOTE, "Próxima acción", multiline = true)),
        doneLabel = "Resuelta",
        badge = { r, today -> if (r.done) Badge("Resuelta", Tone.GOOD) else Days.dueBadge(r.date, today, "Plazo", 5) ?: Badge(r.status.ifBlank { "Pendiente" }, Tone.INFO) },
        subtitle = { r -> join(r.status, r.note.lineSequence().firstOrNull().orEmpty()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + (r.date ?: "9999") },
        reminder = { r -> if (!r.done && r.date != null) r.date to "Plazo de «${r.title}»" else null },
    )
    val lastTime = KindSpec(
        "lasttime", "Última vez", "Añadir actividad",
        listOf(t("Actividad"), f(Field.DATE, "Última vez"), f(Field.EVERY_DAYS, "Repetir cada (días, opcional)"), f(Field.NOTE, "Nota", multiline = true)),
        action = "Hecho hoy",
        badge = { r, today -> everyBadge(r, today, "Al día", "Toca") ?: Days.since(r.date, today)?.let { Badge(if (it == 0) "Hoy" else "Hace $it días", Tone.INFO) } },
        subtitle = { r -> r.date?.let { "Última: ${Format.date(it)}" + (r.everyDays?.let { d -> " · cada $d días" } ?: "") } ?: "Sin hacer todavía" },
        sortKey = { r, _ -> Days.plus(r.date, r.everyDays) ?: r.date ?: "0000" },
        reminder = { r -> everyReminder(r, "Toca") },
    )
    val habits = KindSpec(
        "habit", "Hábitos", "Añadir hábito",
        listOf(t("Hábito"), f(Field.NOTE, "Nota", multiline = true)),
        action = "Hecho hoy",
        badge = { r, today -> Days.streak(r.history, today).let { s -> if (s > 0) Badge("Racha: $s día${if (s == 1) "" else "s"}", Tone.GOOD) else Badge("Sin racha", Tone.INFO) } },
        subtitle = { r -> "Hecho ${r.history.size} veces" },
        summary = { l, today -> "Hoy: ${l.count { it.history.contains(today.toString()) }} de ${l.size} hábitos" },
    )
    val goals = KindSpec(
        "goal", "Objetivos", "Añadir objetivo",
        listOf(t("Objetivo"), f(Field.NUMBER, "Llevo"), f(Field.TARGET, "Meta"), f(Field.UNIT, "Unidad (km, €, libros…)"), f(Field.DATE, "Fecha límite"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Conseguido",
        badge = { r, _ ->
            val p = r.number ?: 0.0
            val tg = r.target
            when {
                r.done || (tg != null && tg > 0 && p >= tg) -> Badge("¡Conseguido!", Tone.GOOD)
                tg != null && tg > 0 -> Badge("${(p * 100 / tg).toInt()} %", Tone.INFO)
                else -> null
            }
        },
        subtitle = { r -> join("${num(r.number ?: 0.0)} de ${num(r.target)} ${r.unit}".takeIf { r.target != null }.orEmpty(), r.date?.let { "hasta ${Format.date(it)}" }.orEmpty()) },
    )

    // ---------------- Mi mente ----------------
    val journal = KindSpec(
        "journal", "Diario", "Escribir entrada",
        listOf(f(Field.DATE, "Día"), t("Título"), f(Field.STATUS, "Ánimo", "Muy bien", "Bien", "Normal", "Regular", "Mal"), f(Field.NOTE, "Qué pasó", multiline = true)),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.status, r.note.lineSequence().firstOrNull().orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today ->
            val ago = listOf(1, 2, 5).mapNotNull { y -> l.filter { e -> Days.parse(e.date)?.let { it.month == today.month && it.day == today.day && it.year == today.year - y } == true }.takeIf { it.isNotEmpty() }?.let { "hace $y año${if (y == 1) "" else "s"}: ${it.first().title}" } }
            if (ago.isEmpty()) "${l.size} entradas" else "Un día como hoy, " + ago.joinToString("; ")
        },
    )
    val inbox = KindSpec(
        "inbox", "Bandeja", "Apuntar algo",
        listOf(t("Lo que tienes en la cabeza"), f(Field.NOTE, "Detalles", multiline = true)),
        doneLabel = "Procesado",
        badge = { r, _ -> if (r.done) Badge("Procesado", Tone.GOOD) else null },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + invert(r.createdAt.toString().padStart(15, '0')) },
        summary = { l, _ -> "${l.count { !it.done }} sin procesar" },
    )

    // ---------------- Archivos ----------------
    val documents = KindSpec(
        "document", "Documentos", "Añadir documento",
        listOf(t("Documento"), f(Field.STATUS, "Categoría", "Identidad", "Coche", "Casa", "Salud", "Trabajo", "Banco", "Seguros", "Otros"),
            f(Field.PLACE, "Número o referencia"), f(Field.END_DATE, "Caduca"), f(Field.NOTE, "Dónde está o nota", multiline = true)),
        badge = { r, today -> Days.dueBadge(r.endDate, today, "Caduca", 30) },
        subtitle = { r -> join(r.status, r.place) },
        sortKey = { r, _ -> r.endDate ?: "9999" },
        reminder = { r -> Days.plus(r.endDate, -30)?.let { it to "«${r.title}» caduca en 30 días" } },
    )

    // ---------------- Finanzas ----------------
    val debts = KindSpec(
        "debt", "Préstamos", "Añadir préstamo",
        listOf(f(Field.PERSON, "Persona"), f(Field.STATUS, "Quién debe", "Me debe", "Le debo"), f(Field.AMOUNT, "Importe (€)"), t("Concepto"), f(Field.DATE, "Fecha"), f(Field.END_DATE, "Devolver antes de")),
        doneLabel = "Devuelto",
        badge = { r, today -> if (r.done) Badge("Devuelto", Tone.GOOD) else Days.dueBadge(r.endDate, today, "Vence", 3) ?: Badge(r.status, if (r.status == "Le debo") Tone.WARN else Tone.INFO) },
        subtitle = { r -> join(r.person, money(r.amountCents), r.status, if (Debts.paid(r) > 0 && !r.done) "queda ${Format.money(Debts.left(r))}" else "") },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + r.person.lowercase() },
        summary = { l, _ ->
            val open = l.filter { !it.done }
            val owed = open.filter { it.status != "Le debo" }.sumOf { Debts.left(it) }
            val owe = open.filter { it.status == "Le debo" }.sumOf { Debts.left(it) }
            val perPerson = open.groupBy { it.person.trim() }.map { (p, xs) -> p to xs.sumOf { Debts.left(it) * if (it.status == "Le debo") -1 else 1 } }
                .filter { it.second != 0L }.joinToString("\n") { (p, c) -> "${p.ifBlank { "Sin nombre" }}: " + if (c > 0) "te debe ${Format.money(c)}" else "le debes ${Format.money(-c)}" }
            "Te deben ${Format.money(owed)} · Debes ${Format.money(owe)}" + if (perPerson.isNotBlank()) "\n$perPerson" else ""
        },
        reminder = { r -> if (!r.done && r.endDate != null) r.endDate to "Devolución: ${r.title} (${r.person})" else null },
    )
    val subscriptions = KindSpec(
        "subscription", "Suscripciones", "Añadir suscripción",
        listOf(t("Servicio"), f(Field.AMOUNT, "Precio (€)"), f(Field.STATUS, "Cada", "Mes", "Año", "Semana", "Trimestre"), f(Field.DATE, "Próximo cobro"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Dada de baja",
        badge = { r, today -> if (r.done) Badge("De baja", Tone.INFO) else Days.dueBadge(Subs.next(r, today)?.toString() ?: r.date, today, "Cobro", 3) },
        subtitle = { r -> join(money(r.amountCents), r.status.ifBlank { "Mes" }.let { "al $it".lowercase() }) },
        summary = { l, _ ->
            val monthly = l.filter { !it.done }.sumOf { Subs.monthly(it) }
            "Unos ${Format.money(monthly)} al mes · ${Format.money(monthly * 12)} al año"
        },
        reminder = { r -> if (!r.done && r.date != null) r.date to "Cobro de ${r.title}" else null },
    )
    val budgets = KindSpec(
        "budget", "Presupuestos", "Añadir presupuesto",
        listOf(FieldSpec(Field.TITLE, "Categoría", Categories.expense, required = true), f(Field.AMOUNT, "Límite al mes (€)")),
        subtitle = { r -> "Límite ${money(r.amountCents)} al mes · aviso al 50, 80 y 100 %" },
    )
    val loans = KindSpec(
        "loan", "Préstamos e hipotecas", "Añadir préstamo o hipoteca",
        listOf(t("Nombre"), f(Field.STATUS, "Tipo", "Préstamo", "Hipoteca"), f(Field.PERSON, "Banco o entidad"), f(Field.AMOUNT, "Capital prestado (€)"),
            f(Field.NUMBER, "Interés anual TIN (%)"), f(Field.TARGET, "Plazo (meses)"), f(Field.DATE, "Primera cuota"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Cancelado",
        badge = { r, today ->
            val t = LoanCalc.of(r)
            when {
                r.done -> Badge("Cancelado", Tone.INFO)
                t == null -> Badge("Faltan datos para el cuadro", Tone.WARN)
                else -> t.next(today)?.let { n -> Badge("Cuota ${Format.money(n.payment)} · ${Days.inDays(Days.until(n.date.toString(), today) ?: 0)}", Tone.INFO) } ?: Badge("Pagado", Tone.GOOD)
            }
        },
        subtitle = { r -> join(r.person, money(r.amountCents), r.number?.let { "${num(it)} %" }.orEmpty(), r.target?.let { "${num(it)} meses" }.orEmpty()) },
        summary = { l, today ->
            val open = l.filter { !it.done }.mapNotNull { r -> LoanCalc.of(r)?.let { r to it } }
            if (open.isEmpty()) null else "Pendiente: ${Format.money(open.sumOf { (r, t) -> t.pending(today, r.amountCents ?: 0) })} · Cuotas al mes: ${Format.money(open.sumOf { it.second.payment })}"
        },
    )

    // ---------------- Trabajo ----------------
    val shifts = KindSpec(
        "shift", "Turnos", "Añadir día",
        listOf(f(Field.DATE, "Día"), f(Field.STATUS, "Turno", "Mañana", "Tarde", "Noche", "Partido", "Libre", "Vacaciones", "Baja", "Festivo"), f(Field.NUMBER, "Horas"),
            f(Field.TARGET, "Horas extra"), FieldSpec(Field.TITLE, "Nota corta"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} h" }.orEmpty(), r.target?.takeIf { it > 0 }?.let { "+${num(it)} h extra" }.orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today ->
            val m = l.filter { it.date?.startsWith(today.toString().take(7)) == true }
            "Este mes: ${num(m.sumOf { it.number ?: 0.0 })} h · ${num(m.sumOf { it.target ?: 0.0 })} h extra · ${m.count { it.status == "Vacaciones" }} días de vacaciones"
        },
    )
    val payslips = KindSpec(
        "payslip", "Nóminas", "Añadir nómina",
        listOf(t("Mes"), f(Field.AMOUNT, "Neto (€)"), f(Field.TARGET, "Bruto (€)"), f(Field.DATE, "Fecha de cobro"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(money(r.amountCents), r.target?.let { "bruto ${num(it)} €" }.orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
    )

    // ---------------- Mi garaje ----------------
    val vehicles = KindSpec(
        "vehicle", "Vehículos", "Añadir vehículo",
        listOf(t("Vehículo"), f(Field.PLACE, "Matrícula"), f(Field.NUMBER, "Kilómetros"), f(Field.DATE, "Próxima ITV"), f(Field.END_DATE, "Vence el seguro"),
            f(Field.TARGET, "Próximo mantenimiento (km)"), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today ->
            val b = listOfNotNull(Days.dueBadge(r.date, today, "ITV", 30), Days.dueBadge(r.endDate, today, "Seguro", 30))
            b.minByOrNull { it.tone.ordinal.let { o -> when (it.tone) { Tone.BAD -> 0; Tone.WARN -> 1; else -> 2 } } }
        },
        subtitle = { r -> join(r.place, r.number?.let { "${num(it)} km" }.orEmpty(), r.target?.let { "mantenimiento a ${num(it)} km" }.orEmpty()) },
        // Los avisos de ITV, seguro e impuesto van por etapas (Garaje), configurables.
    )
    val fuel = KindSpec(
        "refuel", "Repostajes", "Añadir repostaje",
        listOf(f(Field.DATE, "Día"), FieldSpec(Field.TITLE, "Vehículo"), f(Field.NUMBER, "Litros"), f(Field.AMOUNT, "Importe (€)"), f(Field.TARGET, "Kilómetros del coche"), f(Field.PLACE, "Gasolinera")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} L" }.orEmpty(), money(r.amountCents),
            if (r.number != null && r.amountCents != null && r.number > 0) "${Format.money((r.amountCents / r.number).toLong())}/L" else "") },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, _ ->
            val withKm = l.filter { it.target != null && it.number != null }.sortedBy { it.target }
            val cons = if (withKm.size >= 2) {
                val km = withKm.last().target!! - withKm.first().target!!
                val litres = withKm.drop(1).sumOf { it.number!! }
                if (km > 0) "Consumo medio: ${num((litres * 1000 / km).toLong() / 10.0)} L/100 km" else null
            } else null
            listOfNotNull("Total: ${Format.money(l.sumOf { it.amountCents ?: 0 })}", cons).joinToString(" · ")
        },
    )
    val drives = KindSpec(
        "drive", "Trayectos", "Añadir trayecto",
        listOf(f(Field.DATE, "Día"), t("De dónde a dónde"), f(Field.NUMBER, "Kilómetros"), f(Field.STATUS, "Tipo", "Personal", "Laboral"), f(Field.PERSON, "Vehículo"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} km" }.orEmpty(), r.status) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today ->
            val m = l.filter { it.date?.startsWith(today.toString().take(7)) == true }
            "Este mes: ${num(m.sumOf { it.number ?: 0.0 })} km (${num(m.filter { it.status == "Laboral" }.sumOf { it.number ?: 0.0 })} laborales)"
        },
    )
    val parking = KindSpec(
        "parking", "Aparcamiento", "Apuntar dónde aparqué",
        listOf(FieldSpec(Field.TITLE, "Dónde (calle, parking…)", required = true), f(Field.PLACE, "Planta y plaza"), f(Field.DATE, "Día"), f(Field.END_DATE, "Fin del parquímetro (día)"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Coche recogido",
        badge = { r, _ -> if (r.done) Badge("Recogido", Tone.INFO) else Badge("Aparcado aquí", Tone.GOOD) },
        subtitle = { r -> join(r.place, r.date?.let(Format::date).orEmpty()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + invert(r.createdAt.toString().padStart(15, '0')) },
    )

    // ---------------- Hogar ----------------
    val inventory = KindSpec(
        "inventory", "Inventario", "Añadir objeto",
        listOf(t("Objeto"), f(Field.PLACE, "Estancia"), f(Field.AMOUNT, "Precio (€)"), f(Field.END_DATE, "Fin de garantía"), f(Field.DATE, "Último mantenimiento"),
            f(Field.EVERY_DAYS, "Mantenimiento cada (días)"), f(Field.NOTE, "Reparaciones y notas", multiline = true)),
        action = "Mantenimiento hecho",
        badge = { r, today -> everyBadge(r, today, "Al día", "Mantenimiento").takeIf { r.everyDays != null } ?: Days.dueBadge(r.endDate, today, "Garantía", 30) },
        subtitle = { r -> join(r.place, money(r.amountCents)) },
        sortKey = { r, _ -> r.place.lowercase() + r.title.lowercase() },
        reminder = { r -> everyReminder(r, "Mantenimiento") },
    )
    val whereIs = KindSpec(
        "stored", "Dónde está", "Guardar algo",
        listOf(t("Qué"), f(Field.PLACE, "Dónde (armario, cajón, caja…)"), f(Field.TAGS, "Etiquetas (separadas por comas)"), f(Field.NOTE, "Nota", multiline = true)),
        subtitle = { r -> join(r.place, r.tags.joinToString(", ")) },
    )
    val lentItems = KindSpec(
        "lent", "Prestados", "Prestar algo",
        listOf(t("Qué"), f(Field.PERSON, "A quién"), f(Field.DATE, "Cuándo"), f(Field.END_DATE, "Devolver antes de"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Devuelto",
        badge = { r, today -> if (r.done) Badge("Devuelto", Tone.GOOD) else Days.dueBadge(r.endDate, today, "Vuelve", 3) ?: Badge("Prestado", Tone.INFO) },
        subtitle = { r -> join(r.person, r.date?.let { "desde ${Format.date(it)}" }.orEmpty()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + (r.endDate ?: "9999") },
        reminder = { r -> if (!r.done && r.endDate != null) r.endDate to "${r.person} tiene que devolver ${r.title}" else null },
    )
    val supplies = KindSpec(
        "supply", "Suministros", "Añadir lectura",
        listOf(f(Field.STATUS, "Suministro", "Luz", "Gas", "Agua"), f(Field.DATE, "Día de la lectura"), f(Field.NUMBER, "Lectura del contador"),
            FieldSpec(Field.TITLE, "Compañía"), f(Field.TARGET, "Precio por unidad (€/kWh o €/m³)"), f(Field.AMOUNT, "Cuota fija al mes (€)")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "lectura ${num(it)}" }.orEmpty(), r.title) },
        sortKey = { r, _ -> r.status + invert(r.date ?: "") },
        summary = { l, _ ->
            l.groupBy { it.status.ifBlank { "Luz" } }.mapNotNull { (type, rs) ->
                val s = rs.filter { it.number != null && it.date != null }.sortedBy { it.date }
                if (s.size < 2) return@mapNotNull null
                val a = s[s.size - 2]; val b = s.last()
                val used = b.number!! - a.number!!
                val days = Days.since(a.date, Days.parse(b.date)!!) ?: 0
                if (used < 0) return@mapNotNull "$type: la última lectura es menor (¿contador cambiado?)"
                val price = b.target ?: a.target
                val perDay = if (days > 0) used / days else 0.0
                "$type: ${num((used * 10).toLong() / 10.0)} en $days días" + (price?.let { " · ${Format.money((used * it * 100).toLong())}" } ?: "") +
                    " · ${num((perDay * 30 * 10).toLong() / 10.0)} al mes"
            }.joinToString("\n").ifBlank { null }
        },
    )
    val pantry = KindSpec(
        "pantry", "Despensa", "Añadir producto",
        listOf(t("Producto"), f(Field.STATUS, "Dónde", "Nevera", "Congelador", "Despensa"), f(Field.NUMBER, "Cantidad"), f(Field.UNIT, "Unidad (uds, kg, L…)"), f(Field.END_DATE, "Caduca")),
        doneLabel = "Gastado o tirado",
        badge = { r, today -> if (r.done) Badge("Gastado", Tone.INFO) else Days.dueBadge(r.endDate, today, "Caduca", 2) ?: Badge("Sin fecha", Tone.INFO) },
        subtitle = { r -> join(r.status, "${num(r.number)} ${r.unit}".trim()) },
        sortKey = { r, _ -> (if (r.done) "1" else "0") + (r.endDate ?: "9999") },
        reminder = { r -> if (!r.done) Days.plus(r.endDate, -1)?.let { it to "Mañana caduca: ${r.title}" } else null },
    )
    val recipes = KindSpec(
        "recipe", "Recetas", "Añadir receta",
        listOf(t("Receta"), f(Field.NUMBER, "Raciones"), f(Field.TARGET, "Minutos"), f(Field.PLACE, "Ingredientes (uno por línea)", multiline = true),
            f(Field.NOTE, "Pasos", multiline = true), f(Field.TAGS, "Etiquetas (separadas por comas)")),
        subtitle = { r -> join(r.number?.let { "${num(it)} raciones" }.orEmpty(), r.target?.let { "${num(it)} min" }.orEmpty(), r.tags.joinToString(", ")) },
    )
    val menu = KindSpec(
        "meal", "Menú semanal", "Añadir plato",
        listOf(f(Field.DATE, "Día"), f(Field.STATUS, "Comida", "Comida", "Cena", "Desayuno"), t("Plato")),
        subtitle = { r -> join(Days.parse(r.date)?.let(Format::longDate).orEmpty(), r.status) },
        sortKey = { r, _ -> (r.date ?: "9999") + r.status },
    )
    val plants = KindSpec(
        "plant", "Plantas", "Añadir planta",
        listOf(t("Planta"), f(Field.PLACE, "Dónde está"), f(Field.EVERY_DAYS, "Regar cada (días)"), f(Field.DATE, "Último riego"), f(Field.NOTE, "Cuidados", multiline = true)),
        action = "Regada hoy",
        badge = { r, today -> everyBadge(r, today, "Regada", "Toca regar") },
        subtitle = { r -> join(r.place, r.everyDays?.let { "cada $it días" }.orEmpty()) },
        sortKey = { r, _ -> Days.plus(r.date, r.everyDays) ?: "0000" },
        reminder = { r -> everyReminder(r, "Toca regar") },
    )

    // ---------------- Compras ----------------
    val orders = KindSpec(
        "order", "Pedidos", "Añadir pedido",
        listOf(t("Qué"), f(Field.PLACE, "Tienda"), f(Field.AMOUNT, "Precio (€)"), f(Field.STATUS, "Estado", "Pedido", "Recibido", "Devuelto"), f(Field.DATE, "Fin del plazo de devolución"),
            f(Field.END_DATE, "Fin de la garantía"), f(Field.NOTE, "Número de pedido y notas", multiline = true)),
        badge = { r, today ->
            when (r.status) {
                "Devuelto" -> Badge("Devuelto", Tone.INFO)
                "Pedido" -> Badge("En camino", Tone.INFO)
                else -> Days.dueBadge(r.date, today, "Devolver", 5)?.takeIf { it.tone != Tone.BAD } ?: Days.dueBadge(r.endDate, today, "Garantía", 30)
            }
        },
        subtitle = { r -> join(r.place, money(r.amountCents), r.status) },
        sortKey = { r, _ -> r.date ?: "9999" },
        reminder = { r -> if (r.status != "Devuelto") Days.plus(r.date, -2)?.let { it to "Quedan 2 días para devolver ${r.title}" } else null },
    )
    val wishes = KindSpec(
        "wish", "Deseos", "Añadir deseo",
        listOf(t("Qué"), f(Field.PLACE, "Tienda o enlace"), f(Field.AMOUNT, "Precio actual (€)"), f(Field.TARGET, "Precio objetivo (€)"), f(Field.NOTE, "Nota", multiline = true)),
        doneLabel = "Comprado",
        badge = { r, _ ->
            when {
                r.done -> Badge("Comprado", Tone.INFO)
                r.amountCents != null && r.target != null && r.amountCents <= (r.target * 100).toLong() -> Badge("¡A tu precio!", Tone.GOOD)
                r.target != null -> Badge("Esperando ${num(r.target)} €", Tone.WARN)
                else -> null
            }
        },
        subtitle = { r -> join(money(r.amountCents), r.place) },
    )

    // ---------------- Familia ----------------
    val people = KindSpec(
        "person", "Personas", "Añadir fecha",
        listOf(t("Persona o acontecimiento"), f(Field.STATUS, "Tipo", "Cumpleaños", "Aniversario", "Santo", "Cole", "Cita", "Otro"), f(Field.DATE, "Fecha"), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today ->
            val next = if (r.status in setOf("Cumpleaños", "Aniversario", "Santo")) Days.nextYearly(r.date, today) else Days.parse(r.date)
            val n = next?.let { today.daysUntil(it) }
            when {
                n == null -> null
                n < 0 -> null
                n == 0 -> Badge("¡Hoy!", Tone.GOOD)
                n <= 7 -> Badge(Days.inDays(n), Tone.WARN)
                else -> Badge(Days.inDays(n), Tone.INFO)
            }
        },
        subtitle = { r -> join(r.status, r.date?.let(Format::date).orEmpty(), age(r)) },
        sortKey = { r, today -> (if (r.status in setOf("Cumpleaños", "Aniversario", "Santo")) Days.nextYearly(r.date, today) else Days.parse(r.date))?.toString() ?: "9999" },
        reminder = { r -> r.date?.let { it to "${r.status}: ${r.title}" } },
    )
    val gifts = KindSpec(
        "gift", "Regalos", "Añadir idea",
        listOf(f(Field.PERSON, "Para quién"), t("Idea de regalo"), f(Field.STATUS, "Estado", "Idea", "Comprado", "Dado"), f(Field.AMOUNT, "Precio (€)"), f(Field.DATE, "Último contacto con la persona"), f(Field.NOTE, "Nota", multiline = true)),
        badge = { r, today ->
            when (r.status) {
                "Dado" -> Badge("Dado", Tone.GOOD)
                "Comprado" -> Badge("Comprado", Tone.INFO)
                else -> Days.since(r.date, today)?.takeIf { it > 30 }?.let { Badge("Sin contacto hace $it días", Tone.WARN) }
            }
        },
        subtitle = { r -> join(r.person, money(r.amountCents)) },
        sortKey = { r, _ -> r.person.lowercase() + r.title.lowercase() },
    )
    val pets = KindSpec(
        "pet", "Mascotas", "Añadir mascota",
        listOf(t("Nombre"), f(Field.STATUS, "Animal", "Perro", "Gato", "Pájaro", "Pez", "Conejo", "Otro"), f(Field.DATE, "Nacimiento"), f(Field.END_DATE, "Próxima vacuna o cita"),
            f(Field.PERSON, "Veterinario"), f(Field.NOTE, "Chip, alergias, comida…", multiline = true)),
        badge = { r, today -> Days.dueBadge(r.endDate, today, "Vacuna", 7) },
        subtitle = { r -> join(r.status, age(r)) },
        reminder = { r -> r.endDate?.let { it to "Vacuna o cita de ${r.title}" } },
    )
    val contacts = KindSpec(
        "contact", "Contactos", "Añadir contacto",
        listOf(t(), f(Field.PLACE, "Teléfono"), f(Field.PERSON, "Correo"), f(Field.STATUS, "Grupo", "Familia", "Amigos", "Trabajo", "Médicos", "Servicios", "Otros"), f(Field.NOTE, "Dirección y notas", multiline = true)),
        subtitle = { r -> join(r.place, r.person, r.status) },
    )

    // ---------------- Salud ----------------
    val meds = KindSpec(
        "med", "Medicación", "Añadir medicamento",
        listOf(t("Medicamento"), f(Field.PLACE, "Dosis y horario"), f(Field.DATE, "Desde"), f(Field.END_DATE, "Hasta"), f(Field.NOTE, "Nota", multiline = true)),
        action = "Tomada hoy",
        badge = { r, today -> when {
            Days.until(r.endDate, today)?.let { it < 0 } == true -> Badge("Terminado", Tone.INFO)
            r.history.contains(today.toString()) -> Badge("Tomada hoy", Tone.GOOD)
            else -> Badge("Pendiente hoy", Tone.WARN)
        } },
        subtitle = { r -> join(r.place, r.endDate?.let { "hasta ${Format.date(it)}" }.orEmpty()) },
    )
    val appointments = KindSpec(
        "appointment", "Citas", "Añadir cita",
        listOf(t("Motivo"), f(Field.DATE, "Día"), f(Field.PLACE, "Centro y hora"), f(Field.PERSON, "Médico"), f(Field.NOTE, "Notas e historial", multiline = true)),
        badge = { r, today -> Days.until(r.date, today)?.let { n -> if (n < 0) Badge("Pasada", Tone.INFO) else Badge(Days.inDays(n), if (n <= 2) Tone.WARN else Tone.INFO) } },
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.place, r.person) },
        sortKey = { r, _ -> r.date ?: "9999" },
        reminder = { r -> Days.plus(r.date, -1)?.let { it to "Mañana: cita de ${r.title}" } },
    )
    val emergency = KindSpec(
        "emergency", "Ficha", "Añadir dato",
        listOf(f(Field.STATUS, "Apartado", "Contacto de emergencia", "Grupo sanguíneo", "Alergia", "Enfermedad", "Medicación", "Médico", "Seguro médico"), t("Dato"), f(Field.PLACE, "Teléfono")),
        subtitle = { r -> join(r.status, r.place) },
        sortKey = { r, _ -> r.status + r.title },
    )
    val cycle = KindSpec(
        "period", "Ciclo", "Apuntar inicio de regla",
        listOf(f(Field.DATE, "Primer día"), f(Field.NUMBER, "Días de regla"), FieldSpec(Field.TITLE, "Síntomas o nota")),
        subtitle = { r -> join(r.date?.let(Format::date).orEmpty(), r.number?.let { "${num(it)} días" }.orEmpty()) },
        sortKey = { r, _ -> invert(r.date ?: "") },
        summary = { l, today -> Cycle.summary(l, today) },
    )

    // ---------------- Viajes ----------------
    val trips = KindSpec(
        "trip", "Viajes", "Añadir viaje",
        listOf(t("Destino"), f(Field.DATE, "Ida"), f(Field.END_DATE, "Vuelta"), f(Field.AMOUNT, "Presupuesto (€)"), f(Field.PLACE, "Alojamiento y transporte", multiline = true),
            f(Field.NOTE, "Qué llevar e itinerario (uno por línea)", multiline = true)),
        badge = { r, today ->
            val s = Days.until(r.date, today); val e = Days.until(r.endDate, today)
            when {
                s == null -> Badge("Sin fechas", Tone.INFO)
                s > 0 -> Badge("Faltan $s días", if (s <= 7) Tone.WARN else Tone.INFO)
                e == null || e >= 0 -> Badge("De viaje", Tone.GOOD)
                else -> Badge("Pasado", Tone.INFO)
            }
        },
        subtitle = { r ->
            val days = Days.since(r.date, Days.parse(r.endDate) ?: Days.parse(r.date) ?: LocalDate(2000, 1, 1))?.plus(1)
            join(listOfNotNull(r.date, r.endDate).joinToString(" – ") { Format.date(it) }, days?.takeIf { r.endDate != null }?.let { "$it días" }.orEmpty(),
                if (r.amountCents != null && days != null && days > 0 && r.endDate != null) "${Format.money(r.amountCents / days)}/día" else "")
        },
        sortKey = { r, _ -> r.date ?: "9999" },
        reminder = { r -> Days.plus(r.date, -1)?.let { it to "Mañana empieza el viaje a ${r.title}" } },
    )

    // ---------------- Correo (sin conexión: apuntes manuales) ----------------
    // (No hay correo en iPhone todavía: se indica «En Android».)

    private fun invert(s: String) = s.map { c -> if (c.isDigit()) ('9' - (c - '0')) else c }.joinToString("")
    private fun age(r: Rec): String {
        val d = Days.parse(r.date) ?: return ""
        val today = Format.today()
        var y = today.year - d.year
        if (today.month.ordinal < d.month.ordinal || (today.month == d.month && today.day < d.day)) y--
        return if (r.status in setOf("Cumpleaños", "Perro", "Gato", "Pájaro", "Pez", "Conejo", "Otro", "") && y in 0..130) "$y años" else ""
    }

    val nodes: List<NodeSpec> = listOf(
        NodeSpec("agenda.routines", "Rutinas", listOf(routines), "Rutinas con sus pasos y marca de hecha cada día."),
        NodeSpec("agenda.errands", "Gestiones pendientes", listOf(errands), "Trámites con estado, plazo, expediente, contacto y próxima acción."),
        NodeSpec("agenda.lasttime", "¿Cuándo fue la última vez?", listOf(lastTime), "Cuántos días hace de cada cosa y aviso cuando toca."),
        NodeSpec("agenda.goals", "Objetivos y hábitos", listOf(habits, goals), "Hábitos con racha diaria y objetivos con progreso."),
        NodeSpec("mind.inbox", "Vaciar mi mente", listOf(inbox), "Apunta todo lo que tengas en la cabeza y procésalo después."),
        NodeSpec("mind.journal", "Diario y recuerdos", listOf(journal), "Entradas por día y qué pasó hace 1, 2 y 5 años."),
        NodeSpec("files.documents", "Documentos", listOf(documents), "Tus documentos con categoría, referencia y aviso antes de caducar."),
        NodeSpec("finance.lent", "Dinero prestado", listOf(debts), "Quién te debe y a quién debes, con saldo por persona."),
        NodeSpec("finance.subscriptions", "Suscripciones y presupuestos", listOf(subscriptions, budgets, loans), "Lo que pagas cada mes, tus límites por categoría y tus préstamos con su cuadro de amortización."),
        NodeSpec("work.main", "Turnos, horas y nóminas", listOf(shifts, payslips), "Calendario laboral, horas extra, ausencias y nóminas."),
        NodeSpec("garage.vehicles", "Vehículos", listOf(vehicles, fuel), "Fichas con ITV, seguro y mantenimiento, y repostajes con consumo."),
        NodeSpec("garage.parking", "Aparcamiento", listOf(parking), "Apunta dónde aparcaste, la planta y la plaza."),
        NodeSpec("garage.trips", "Trayectos", listOf(drives), "Trayectos con kilómetros, laborales o personales, y resumen del mes."),
        NodeSpec("home.inventory", "Inventario y mantenimiento", listOf(inventory), "Objetos por estancia, garantías, mantenimiento y reparaciones."),
        NodeSpec("home.whereis", "Dónde guardé las cosas", listOf(whereIs), "Busca por objeto o por sitio."),
        NodeSpec("home.lent", "Objetos prestados", listOf(lentItems), "Qué prestaste, a quién y cuándo tiene que volver."),
        NodeSpec("home.supplies", "Suministros", listOf(supplies), "Lecturas del contador, consumo, coste y previsión."),
        NodeSpec("home.pantry", "Despensa y caducidades", listOf(pantry), "Nevera, congelador y despensa ordenados por caducidad."),
        NodeSpec("home.recipes", "Recetas y menú semanal", listOf(recipes, menu), "Recetas con ingredientes y pasos, y el menú de la semana."),
        NodeSpec("home.plants", "Plantas y jardín", listOf(plants), "Riego cada N días con aviso y «Regada hoy»."),
        NodeSpec("shopping.orders", "Pedidos y garantías", listOf(orders), "Plazos de devolución y garantías de lo que compras."),
        NodeSpec("shopping.prices", "Precios y deseos", listOf(wishes), "Lista de deseos con precio objetivo."),
        NodeSpec("family.people", "Personas y acontecimientos", listOf(people), "Cumpleaños, aniversarios, cole y citas con cuenta atrás."),
        NodeSpec("family.gifts", "Regalos y relaciones", listOf(gifts), "Ideas de regalo por persona y último contacto."),
        NodeSpec("family.pets", "Mascotas", listOf(pets), "Fichas, vacunas y veterinario."),
        NodeSpec("family.contacts", "Contactos", listOf(contacts), "Teléfonos y correos importantes."),
        NodeSpec("health.main", "Medicación, citas e historial", listOf(meds, appointments), "Medicación con marca diaria y citas médicas con aviso."),
        NodeSpec("health.emergency", "Ficha de emergencia", listOf(emergency), "Contactos, grupo sanguíneo, alergias y medicación."),
        NodeSpec("health.cycle", "Ciclo menstrual", listOf(cycle), "Apunta el primer día y AllThis calcula el siguiente."),
        NodeSpec("travel.trips", "Viajes", listOf(trips), "Viajes con fechas, presupuesto por día, alojamiento y qué llevar."),
    )

    val byNode: Map<String, NodeSpec> = nodes.associateBy { it.nodeId }
    val allKinds: List<KindSpec> = nodes.flatMap { it.kinds }
    fun kind(k: String): KindSpec? = allKinds.firstOrNull { it.kind == k }
}

/** Predicción del ciclo con la media de los últimos ciclos (como en Android). */
object Cycle {
    fun summary(l: List<Rec>, today: LocalDate): String? {
        val starts = l.mapNotNull { Days.parse(it.date) }.distinct().sorted()
        if (starts.isEmpty()) return null
        val gaps = starts.zipWithNext { a, b -> Days.since(a.toString(), b) ?: 0 }.filter { it in 15..60 }.takeLast(6)
        val avg = if (gaps.isEmpty()) 28 else gaps.sum() / gaps.size
        val next = Days.plus(starts.last().toString(), avg)!!
        val n = Days.until(next, today) ?: 0
        return "Ciclo medio: $avg días · Próxima regla: ${Format.date(next)} (${Days.inDays(n)})"
    }
}
