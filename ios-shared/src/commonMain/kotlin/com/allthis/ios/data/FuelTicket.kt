package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * Repostaje desde la foto del tique de la gasolinera y del cuentakilómetros (9-dic, funciones nuevas del garaje).
 * El texto lo lee Vision en el propio iPhone (`Ocr`, el mismo del tique a gasto y de la nómina); aquí solo se interpreta.
 * Todo se enseña en el formulario del repostaje para revisarlo antes de guardar: nada se guarda solo.
 * Lógica pura, probada en escritorio con textos de tiques de Repsol, Cepsa, BP, Ballenoil y Plenoil (FuncionesGarajeTest).
 */

/** Lo leído de un tique de gasolinera. [checked]: true si litros × precio coincide con el total, false si no, null si no se pudo comprobar. */
data class ParsedFuelTicket(
    val litres: Double? = null,
    val priceMilli: Long? = null,
    val totalCents: Long? = null,
    val product: String? = null,
    val station: String? = null,
    val nif: String? = null,
    val date: String? = null,
    val checked: Boolean? = null,
    /** Datos que no estaban en el tique y se han calculado con los otros dos («total», «precio» o «litros»). */
    val derived: Set<String> = emptySet(),
) {
    val foundAnything get() = litres != null || priceMilli != null || totalCents != null || product != null || station != null || date != null
}

object FuelTicket {
    /** En el repostaje: producto leído del tique («Gasóleo A», «Sin plomo 95»…). Texto libre, solo para enseñarlo. */
    internal const val KEY_PRODUCT = "productName"
    /** Lo más que puede subir el cuentakilómetros entre dos lecturas para aceptar la del tablero (como un trayecto). */
    internal const val MAX_ODO_STEP = 2_000.0

    private val brands = listOf("repsol", "cepsa", "moeve", "bp", "ballenoil", "plenoil", "galp", "shell", "petronor", "avia", "campsa", "carrefour",
        "alcampo", "eroski", "bonarea", "petroprix", "esclatoil", "disa", "q8", "meroil", "low cost", "gasexpress")
    private val brandNames = mapOf("bp" to "BP", "q8" to "Q8", "bonarea" to "bonÀrea", "low cost" to "Low Cost")
    private val money = Regex("(\\d{1,3}(?:\\.\\d{3})+,\\d{2}|\\d+[.,]\\d{2})(?!\\d)")
    private val dateRx = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b")
    private val nifRx = Regex("\\b([A-HJNPQRSUVW])[- ]?(\\d{7})([0-9A-J])\\b")
    /**
     * «42,15 L», «42.150 LTS», «42,15 litros». El número y la unidad, en la MISMA línea (espacios o tabuladores: «\s» también
     * salta de línea, y «TOTAL 49,47» seguido de «LITROS 30,00» daba 49,47 L).
     */
    private val qtyUnit = Regex("(\\d{1,3}[.,]\\d{1,3})[ \\t]*(?:l|lt|lts|ltr|ltrs|litros)\\b")
    /** «1,459 €/L», «1.459 EUR/L», «1,459/l», en la misma línea (como los litros). */
    private val priceUnit = Regex("(\\d[.,]\\d{2,3})[ \\t]*(?:€|eur|euros)?[ \\t]*/[ \\t]*(?:l|lt|litro)\\b")
    private val number = Regex("(\\d{1,3}[.,]\\d{1,3})(?!\\d)")

    private fun dec(s: String): Double? = s.replace(',', '.').toDoubleOrNull()

    private fun litresOk(l: Double?) = l != null && l > 0.5 && l < 200
    private fun priceOk(p: Long?) = p != null && p in 300..4_000

    fun parse(ocr: String): ParsedFuelTicket {
        val lines = ocr.take(20_000).lines().map { it.trim() }.filter { it.isNotEmpty() }.take(300)
        val norms = lines.map(TextNorm::normalize)
        val all = norms.joinToString("\n")

        // Litros: «42,15 L» o una línea «LITROS», «CANTIDAD», «VOLUMEN».
        var litres = qtyUnit.find(all)?.groupValues?.get(1)?.let(::dec)?.takeIf(::litresOk)
        if (litres == null) for ((i, n) in norms.withIndex()) {
            if (listOf("litros", "cantidad", "volumen", "ltrs", "lts").none { it in n } || n.startsWith("total") || n.startsWith("importe")) continue
            litres = (number.findAll(n).map { it.groupValues[1] }.mapNotNull(::dec).firstOrNull(::litresOk)
                ?: norms.getOrNull(i + 1)?.let { nx -> number.findAll(nx).map { it.groupValues[1] }.mapNotNull(::dec).firstOrNull(::litresOk) })
            if (litres != null) break
        }

        // Precio por litro: «1,459 €/L» o una línea «PRECIO/L», «PRECIO LITRO», «P.U.», «PRECIO UNIDAD».
        var price = priceUnit.find(all)?.groupValues?.get(1)?.let(CarMath::parsePriceMilli)?.takeIf(::priceOk)
        if (price == null) for ((i, n) in norms.withIndex()) {
            val compact = n.replace(" ", "")
            if (listOf("precio/l", "preciolitro", "preciopor", "p.u", "preciounid", "pvp", "eur/l", "€/l").none { it in compact }) continue
            price = (number.findAll(n) + (norms.getOrNull(i + 1)?.let { number.findAll(it) } ?: emptySequence()))
                .map { it.groupValues[1] }.mapNotNull(CarMath::parsePriceMilli).firstOrNull(::priceOk)
            if (price != null) break
        }

        // Total: la línea «TOTAL» (no la base ni el IVA); si no, «IMPORTE» o «A PAGAR».
        fun amountIn(n: String): Long? = money.findAll(n).lastOrNull()?.value?.let { BankCsv.amount(it) }?.takeIf { it > 0 }
        fun lineWith(keys: List<String>): Long? {
            for ((i, n) in norms.withIndex()) {
                if (keys.none { it in n } || notTotal(n)) continue
                (amountIn(n) ?: norms.getOrNull(i + 1)?.let { nx -> if (keys.none { it in nx }) amountIn(nx) else null })?.let { return it }
            }
            return null
        }
        var total = lineWith(listOf("total")) ?: lineWith(listOf("importe", "a pagar", "pagado"))

        val product = product(all)
        val station = station(lines, norms)
        val nif = lines.firstNotNullOfOrNull { l -> nifRx.find(l.uppercase())?.let { it.groupValues[1] + it.groupValues[2] + it.groupValues[3] } }
        val date = lines.firstNotNullOfOrNull { l -> dateRx.find(l)?.value?.let(BankCsv::date) }

        // Con dos de los tres datos se calcula el tercero; con los tres, se comprueba que cuadran.
        val derived = mutableSetOf<String>()
        if (total == null && litres != null && price != null) { total = RefuelPrice.amountCents(litres, price); derived += "total" }
        if (price == null && litres != null && total != null) { price = (total * 10 / litres).roundToLong().takeIf(::priceOk); if (price != null) derived += "precio" }
        if (litres == null && price != null && total != null) { litres = (total * 10.0 / price * 100).roundToLong() / 100.0; derived += "litros" }
        val checked = if (derived.isEmpty() && litres != null && price != null && total != null) matches(litres, price, total) else null
        return ParsedFuelTicket(litres, price, total, product, station, nif, date, checked, derived)
    }

    /** Líneas con un importe que no es el total pagado: base, IVA, cambio, litros… («TOTAL IVA INCLUIDO» sí lo es). */
    private fun notTotal(n: String): Boolean =
        listOf("base", "subtotal", "cambio", "entregado", "litro", "cuota", "precio").any { it in n } || n.startsWith("iva") ||
            Regex("\\btotal\\s*(de\\s*)?(iva|impuesto)\\b").containsMatchIn(n)

    /** ¿Litros × precio da el total? Con 2 céntimos de margen por el redondeo del surtidor. */
    fun matches(litres: Double, priceMilli: Long, totalCents: Long): Boolean =
        RefuelPrice.amountCents(litres, priceMilli)?.let { abs(it - totalCents) <= 2 } ?: false

    /** Producto del tique, con los nombres de la gasolinera («Gasóleo A», «Gasóleo premium», «Sin plomo 95», «Sin plomo 98», «GLP»). */
    fun product(normalized: String): String? {
        val t = normalized
        val diesel = Regex("\\b(gasoleo|gasoil|diesel|dieses)\\b").containsMatchIn(t)
        return when {
            Regex("\\b(glp|autogas)\\b").containsMatchIn(t) -> "GLP"
            Regex("\\b(sp\\s?98|sin plomo 98|gasolina 98|super 98|98 e5|98 e10|ultimate 98|efitec 98|neotech 98)\\b").containsMatchIn(t) -> "Sin plomo 98"
            diesel && Regex("\\b(ultimate|optima|e\\+|neotech|premium|excellium|evolution)").containsMatchIn(t) -> "Gasóleo premium"
            diesel -> "Gasóleo A"
            Regex("\\b(sp\\s?95|sin plomo|gasolina|95 e5|95 e10|efitec 95|g95)\\b").containsMatchIn(t) -> "Sin plomo 95"
            else -> null
        }
    }

    private fun station(lines: List<String>, norms: List<String>): String? {
        for (n in norms.take(15)) {
            val words = " " + n.replace(Regex("[^a-z0-9 ]"), " ") + " "
            brands.firstOrNull { " $it " in words }?.let { b -> return brandNames[b] ?: b.replaceFirstChar { it.uppercase() } }
        }
        // Sin marca conocida: la línea «E.S. …» o «Estación de servicio …».
        return norms.indexOfFirst { it.startsWith("e.s.") || it.startsWith("es ") || "estacion de servicio" in it }.takeIf { it >= 0 }
            ?.let { lines[it].take(60).trim() }
    }

    // ── Cuentakilómetros ──

    /** Lectura del tablero propuesta y explicación. [km] null si no se acepta ninguna. */
    data class OdoRead(val km: Double?, val message: String)

    /** Última lectura conocida del cuentakilómetros del vehículo (ficha, repostajes, trayectos, gastos y mantenimientos). */
    fun lastReading(v: Rec, records: List<Rec>, maintenance: List<Maintenance>, exceptId: String? = null): Double? {
        // Al guardar un repostaje, los km del vehículo suben a los suyos (saveRefuel): si coinciden con los del repostaje que se
        // edita, salen de él y tampoco cuentan (si no, al corregir unos km mal escritos se rechazaba la foto buena del tablero).
        val edited = exceptId?.let { id -> records.firstOrNull { it.id == id }?.target }
        val own = v.number?.takeIf { edited == null || it != edited }
        return (KmPace.readings(v, records.filter { it.id != exceptId }, maintenance).map { it.km } + listOfNotNull(own)).maxOrNull()
    }

    /**
     * Km que se leen en la foto del cuentakilómetros. Se quitan las horas, las temperaturas y los parciales con decimales; de lo
     * que queda, solo vale un número que supere la última lectura [lastKm] y suba menos de [MAX_ODO_STEP] (si hay varios, el
     * mayor: el parcial suele ser menor). Sin lectura anterior se propone el mayor, avisando de que no se ha podido comprobar.
     */
    fun odometer(ocr: String, lastKm: Double?): OdoRead {
        val t = ocr.take(5_000)
            .replace(Regex("\\b\\d{1,2}:\\d{2}\\b"), " ")
            .replace(Regex("-?\\d+\\s*°\\s*[cC]?"), " ")
            .replace(Regex("\\b\\d+[.,]\\d{1,2}\\b(?![.,]?\\d)"), " ")
        val candidates = Regex("(?<![\\d.,])(\\d{1,3}(?:[. ]\\d{3})+|\\d{2,7})(?![\\d.,]*\\d)").findAll(t)
            .mapNotNull { it.groupValues[1].replace(".", "").replace(" ", "").toLongOrNull()?.toDouble() }.filter { it > 0 }.toList()
        if (candidates.isEmpty()) return OdoRead(null, "No se ha encontrado ningún número en la foto: escribe los km a mano.")
        if (lastKm == null) {
            val best = candidates.filter { it >= 100 }.maxOrNull() ?: return OdoRead(null, "No se ha encontrado una lectura clara: escribe los km a mano.")
            return OdoRead(best, "Leído: ${GarageCalc.fmtKm(best)} km. No hay lecturas anteriores para comprobarlo: revísalo.")
        }
        val ok = candidates.filter { it > lastKm && it - lastKm < MAX_ODO_STEP }
        val best = ok.maxOrNull()
            ?: return OdoRead(null, "Ningún número de la foto está entre ${GarageCalc.fmtKm(lastKm)} y ${GarageCalc.fmtKm(lastKm + MAX_ODO_STEP)} km " +
                "(la última lectura y 2.000 km más): escribe los km a mano.")
        return OdoRead(best, "Leído: ${GarageCalc.fmtKm(best)} km (${GarageCalc.fmtKm(best - lastKm)} km desde la última lectura). Revísalo antes de guardar.")
    }
}
