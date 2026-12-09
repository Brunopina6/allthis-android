package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/**
 * Lo que se encuentra en el texto leído de un documento (9-dic): tipo, número, caducidad y la antelación del aviso que conviene.
 * Solo se **propone**: la pantalla lo enseña y no se guarda nada hasta que la persona pulsa «Rellenar» y después «Guardar».
 */
data class DocFound(
    /** «DNI», «Pasaporte», «Carné de conducir», «NIE / TIE», «Tarjeta sanitaria» o «Póliza» (null si no se reconoce). */
    val kind: String? = null,
    /** Categoría de Documentos que le corresponde. */
    val category: String? = null,
    /** Número del documento o de la póliza. */
    val number: String? = null,
    /** Caducidad AAAA-MM-DD. */
    val expires: String? = null,
    /** Días de antelación del aviso según el tipo. */
    val remindDays: Int? = null,
    /** Hay zona MRZ y sus dígitos de control cuadran. */
    val mrzChecked: Boolean = false,
    /** Parece que hay zona MRZ, pero no se ha podido leer bien: conviene una segunda lectura exacta ([Ocr.recognizeExact]). */
    val mrzSuspect: Boolean = false,
    /** Explicaciones para la persona («Letra del DNI correcta», «MRZ comprobada»…). */
    val notes: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = number == null && expires == null && kind == null
}

/** Datos de la zona MRZ (ICAO 9303) una vez comprobados. */
data class Mrz(val format: String, val docType: String, val country: String, val number: String, val birth: String?, val expires: String?, val optional: String)

object DocFields {
    /** Antelación del aviso por tipo de documento (renovar el DNI o el pasaporte necesita cita: más margen). */
    val remindByKind = mapOf(
        "DNI" to 60, "Pasaporte" to 60, "NIE / TIE" to 60, "Carné de conducir" to 60, "Tarjeta sanitaria" to 30, "Póliza" to 30,
    )
    private val categoryByKind = mapOf(
        "DNI" to "Identidad", "Pasaporte" to "Identidad", "NIE / TIE" to "Identidad", "Carné de conducir" to "Identidad",
        "Tarjeta sanitaria" to "Salud", "Póliza" to "Seguros",
    )

    // ── Dígitos de control ──

    /** Valor de un carácter en la MRZ: 0-9, A=10 … Z=35 y «<» = 0. -1 si no vale. */
    private fun value(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'A'..'Z' -> c - 'A' + 10
        '<' -> 0
        else -> -1
    }

    /** Dígito de control de la MRZ: suma con pesos 7, 3, 1 módulo 10 (ICAO 9303). -1 si hay caracteres que no valen. */
    fun checkDigit(s: String): Int {
        var sum = 0
        s.forEachIndexed { i, c -> val v = value(c); if (v < 0) return -1; sum += v * intArrayOf(7, 3, 1)[i % 3] }
        return sum % 10
    }

    private fun checks(field: String, digit: Char): Boolean = digit.isDigit() && checkDigit(field) == digit - '0'

    private const val DNI_LETTERS = "TRWAGMYFPDXBNJZSQVHLCKE"

    /** Letra del DNI para un número (módulo 23). */
    fun dniLetter(number: Int): Char = DNI_LETTERS[number % 23]

    /** ¿«12345678Z» o «X1234567L» (NIE) tienen la letra correcta? */
    fun validDni(raw: String): Boolean {
        val s = raw.uppercase().filter { it.isLetterOrDigit() }
        if (s.length != 9) return false
        val digits = when (s[0]) { 'X' -> "0" + s.substring(1, 8); 'Y' -> "1" + s.substring(1, 8); 'Z' -> "2" + s.substring(1, 8); else -> s.substring(0, 8) }
        if (!digits.all { it.isDigit() }) return false
        return s[8] == dniLetter(digits.toInt())
    }

    // ── MRZ ──

    /**
     * Líneas que parecen de la MRZ, ya limpias: mayúsculas, sin espacios, ««» como «<<» y, **solo aquí**, las K sueltas entre «<»
     * (Vision suele leer «<» como «K»).
     */
    internal fun mrzLines(text: String): List<String> = text.lines().map { l ->
        val s = l.uppercase().replace("«", "<<").replace("‹", "<").filterNot { it.isWhitespace() }
        fixK(s)
    }.filter { l -> l.length in 28..46 && l.all { it in 'A'..'Z' || it in '0'..'9' || it == '<' } && l.count { it == '<' } >= 2 }

    /** Grupos de K entre «<» (o al final de la línea, tras un «<»): eran «<». Una K dentro de un nombre («<<KAREN») no se toca. */
    private fun fixK(s: String): String {
        val out = StringBuilder(s)
        var i = 0
        while (i < out.length) {
            if (out[i] != 'K') { i++; continue }
            var j = i
            while (j < out.length && out[j] == 'K') j++
            val before = i > 0 && out[i - 1] == '<'
            val after = j == out.length || out[j] == '<'
            if (before && after) for (k in i until j) out[k] = '<'
            i = j
        }
        return out.toString()
    }

    /** En los campos de números, la O es un 0 (solo dentro de la MRZ). */
    private fun digits(s: String) = s.replace('O', '0')

    private fun date(yymmdd: String, expiry: Boolean, today: LocalDate): String? {
        val s = digits(yymmdd)
        if (s.length != 6 || !s.all { it.isDigit() }) return null
        val yy = s.substring(0, 2).toInt(); val mm = s.substring(2, 4).toInt(); val dd = s.substring(4, 6).toInt()
        val century = if (expiry) 2000 else if (yy > today.year % 100) 1900 else 2000
        return runCatching { LocalDate(century + yy, mm, dd).toString() }.getOrNull()
    }

    /** Número del documento: tal cual o con O→0, el que cuadre con su dígito de control. */
    private fun docNumber(field: String, digit: Char): String? =
        listOf(field, digits(field)).distinct().firstOrNull { checks(it, digits(digit.toString())[0]) }

    /** Lee una MRZ TD3 (pasaporte, 2 × 44) o TD1 (DNI y tarjetas, 3 × 30) y comprueba sus dígitos de control. null si no cuadra. */
    fun parseMrz(text: String, today: LocalDate): Mrz? {
        val lines = mrzLines(text)
        // TD3: dos líneas de 44 (se admite alguna «<» de menos al final, que Vision a veces corta).
        for (i in 0 until lines.size - 1) {
            val a = lines[i].padEnd(44, '<'); val b = lines[i + 1].padEnd(44, '<')
            if (a.length != 44 || b.length != 44 || a[0] != 'P') continue
            val num = docNumber(b.substring(0, 9), b[9]) ?: continue
            val birth = digits(b.substring(13, 19)); val exp = digits(b.substring(21, 27))
            if (!checks(birth, digits(b[19].toString())[0]) || !checks(exp, digits(b[27].toString())[0])) continue
            return Mrz("TD3", a.substring(0, 2).trimEnd('<'), a.substring(2, 5), num.trimEnd('<'), date(birth, false, today), date(exp, true, today),
                b.substring(28, 42).trimEnd('<'))
        }
        // TD1: tres líneas de 30.
        for (i in 0 until lines.size - 1) {
            val a = lines[i].padEnd(30, '<'); val b = lines[i + 1].padEnd(30, '<')
            if (a.length != 30 || b.length != 30 || a[0] !in setOf('I', 'A', 'C')) continue
            val num = docNumber(a.substring(5, 14), a[14]) ?: continue
            val birth = digits(b.substring(0, 6)); val exp = digits(b.substring(8, 14))
            if (!checks(birth, digits(b[6].toString())[0]) || !checks(exp, digits(b[14].toString())[0])) continue
            return Mrz("TD1", a.substring(0, 2).trimEnd('<'), a.substring(2, 5), num.trimEnd('<'), date(birth, false, today), date(exp, true, today),
                a.substring(15, 30).trimEnd('<'))
        }
        return null
    }

    // ── Texto ──

    private val monthWords = mapOf(
        "ene" to 1, "jan" to 1, "feb" to 2, "mar" to 3, "abr" to 4, "apr" to 4, "may" to 5, "jun" to 6, "jul" to 7, "ago" to 8, "aug" to 8,
        "sep" to 9, "set" to 9, "oct" to 10, "nov" to 11, "dic" to 12, "dec" to 12,
    )
    /** «01 01 2030», «01/01/2030», «1-1-30», «01.01.2030» y «1 ENE 2030» o «01 ENE/JAN 30». */
    private val numericDate = Regex("\\b(\\d{1,2})[ ./-](\\d{1,2})[ ./-](\\d{4}|\\d{2})\\b")
    private val wordDate = Regex("\\b(\\d{1,2})(?: de)?[ ./-]?([a-z]{3})[a-z]*(?:/[a-z]{3})?(?: de)?[ ./-]?(\\d{4}|\\d{2})\\b")
    /** Palabras que anuncian la caducidad (ya sin tildes y en minúsculas). «4b» es el campo de caducidad del carné europeo. */
    private val expiryWords = Regex("(fecha de caducidad|caducidad|caduca|valido hasta|validez|fecha de validez|fecha de vencimiento|vencimiento|vence|date of expiry|expiry|valid until|\\b4b\\b\\.?)")
    /** «Póliza nº 0123-456», «Número de póliza: AB12345»… El número tiene que llevar alguna cifra. */
    private val policyNumber = Regex("(?:\\bn(?:umero|º|°|o\\.?)?\\s*(?:de\\s*)?poliza|poliza\\s*(?:n(?:umero|º|°|o\\.?)?|num\\.?)?)\\s*[:.#]?\\s*((?=[a-z0-9/.-]*\\d)[a-z0-9][a-z0-9/.-]{3,24})")
    private val dniLike = Regex("\\b([xyz]?\\d{7,8})[ -]?([a-z])\\b")
    private val healthCode = Regex("(?:\\bcip\\b|codigo de identificacion|cod\\. identificacion)[^a-z0-9]{0,6}([a-z0-9]{8,20})")

    private fun toIso(d: Int, m: Int, yRaw: String): String? {
        val y = if (yRaw.length == 2) 2000 + yRaw.toInt() else yRaw.toInt()
        return runCatching { LocalDate(y, m, d).toString() }.getOrNull()
    }

    /** Primera fecha que hay en [s]. */
    internal fun firstDate(s: String): String? {
        val n = numericDate.find(s)?.let { m -> m.range.first to toIso(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3]) }
        val w = wordDate.find(s)?.let { m -> monthWords[m.groupValues[2]]?.let { mo -> m.range.first to toIso(m.groupValues[1].toInt(), mo, m.groupValues[3]) } }
        return listOfNotNull(n?.takeIf { it.second != null }, w?.takeIf { it.second != null }).minByOrNull { it.first }?.second
    }

    /** La caducidad que sigue a una palabra de caducidad (en la misma línea o en la siguiente). */
    internal fun expiryFromText(norm: String): String? {
        for (m in expiryWords.findAll(norm)) {
            val window = norm.substring(m.range.last + 1, minOf(norm.length, m.range.last + 60))
            firstDate(window)?.let { return it }
        }
        return null
    }

    /**
     * Palabras de documentos que llevan el NIF o el DNI del titular sin ser un documento de identidad (facturas, nóminas, extractos,
     * recibos…). En ellos «DNI: 12345678Z» o «NIE» son una etiqueta, no el tipo de documento.
     */
    private val otherDocWords = Regex("\\b(factura|nomina|liquido a percibir|extracto|recibo|iban|base imponible|iva|importe|total a pagar|devengos|deducciones|retenciones)\\b")

    private fun kindFromText(norm: String): String? {
        val other = otherDocWords.containsMatchIn(norm)
        return when {
            Regex("pasaporte|passport").containsMatchIn(norm) -> "Pasaporte"
            Regex("permiso de conduc|carne de conducir|carnet de conducir|driving licen[cs]e|permis de conduire").containsMatchIn(norm) -> "Carné de conducir"
            Regex("documento nacional de identidad").containsMatchIn(norm) -> "DNI"
            Regex("tarjeta de identidad de extranjero|permiso de residencia").containsMatchIn(norm) -> "NIE / TIE"
            // «DNI», «NIE» o «TIE» sueltos solo cuentan si el texto no es de una factura, una nómina, un extracto…
            !other && Regex("\\bdni\\b").containsMatchIn(norm) -> "DNI"
            !other && Regex("\\bnie\\b|\\btie\\b").containsMatchIn(norm) -> "NIE / TIE"
            Regex("tarjeta sanitaria|tarjeta individual sanitaria|sistema nacional de salud|servicio de salud").containsMatchIn(norm) -> "Tarjeta sanitaria"
            Regex("poliza|aseguradora|tomador del seguro|condiciones particulares").containsMatchIn(norm) -> "Póliza"
            else -> null
        }
    }

    /** Tipos en los que el número que se busca es un DNI o un NIE (el carné de conducir español lleva el del DNI). */
    private val idKinds = setOf("DNI", "NIE / TIE", "Carné de conducir")

    /**
     * Busca en [text] el tipo de documento, el número y la caducidad. La MRZ (si cuadra) manda sobre el resto. Sin fecha clara, la
     * caducidad se queda vacía: nunca se inventa.
     */
    fun extract(text: String, today: LocalDate): DocFound {
        if (text.isBlank()) return DocFound()
        val norm = TextNorm.normalize(text.replace('\n', '\u0001')).replace('\u0001', '\n')
        val notes = mutableListOf<String>()
        val mrz = parseMrz(text, today)
        var kind = kindFromText(norm)
        var number: String? = null
        var expires: String? = null
        if (mrz != null) {
            kind = when {
                mrz.format == "TD3" || mrz.docType.startsWith("P") -> "Pasaporte"
                // Primero el NIE: [validDni] también da por buenos los X/Y/Z (antes una TIE salía como «DNI»).
                mrz.country == "ESP" && mrz.optional.firstOrNull() in setOf('X', 'Y', 'Z') -> "NIE / TIE"
                mrz.country == "ESP" && validDni(mrz.optional.take(9)) -> "DNI"
                else -> kind ?: "DNI"
            }
            // En el DNI español el número del DNI va en el campo opcional; el de la MRZ es el del soporte.
            number = if (kind == "DNI" || kind == "NIE / TIE") mrz.optional.take(9).takeIf(::validDni) ?: mrz.number else mrz.number
            expires = mrz.expires
            notes += "Zona MRZ comprobada (dígitos de control correctos)."
        }
        if (number == null) number = when (kind) {
            "Póliza" -> policyNumber.find(norm)?.groupValues?.get(1)?.trimEnd('.', '-', '/')?.uppercase()
            "Tarjeta sanitaria" -> healthCode.find(norm)?.groupValues?.get(1)?.uppercase()
            else -> null
        }
        if (number == null) {
            // DNI o NIE, solo si el texto ya dice que es un documento de identidad o un carné: las facturas, las nóminas y los
            // extractos también llevan el NIF del titular, y eso no los convierte en un DNI (9-dic, revisión). Se prefiere la letra correcta.
            if (kind in idKinds) {
                val all = dniLike.findAll(norm).map { (it.groupValues[1] + it.groupValues[2]).uppercase() }.toList()
                number = all.firstOrNull(::validDni)?.also { notes += "Letra del DNI/NIE correcta." }
            }
        } else if ((kind == "DNI" || kind == "NIE / TIE") && validDni(number) && mrz == null) notes += "Letra del DNI/NIE correcta."
        if (expires == null) expires = expiryFromText(norm)
        // Una «caducidad» que ya pasó hace más de 20 años, o dentro de más de 30, no es una caducidad real (fecha de nacimiento…).
        if (expires != null) {
            val y = expires.take(4).toInt()
            if (y < today.year - 20 || y > today.year + 30) expires = null
        }
        // La MRZ parece estar, pero no ha cuadrado: se pedirá una segunda lectura exacta.
        val suspect = mrz == null && mrzLines(text).size >= 2
        if (suspect) notes += "Hay una zona MRZ que no se ha podido comprobar."
        return DocFound(kind, kind?.let(categoryByKind::get), number, expires, kind?.let(remindByKind::get), mrz != null, suspect, notes)
    }

    /**
     * Lo encontrado que cambiaría algo de la ficha (para no ofrecer «Rellenar» si ya está todo igual). Pares (etiqueta, valor) para
     * enseñarlos antes de rellenar.
     */
    fun differences(f: DocFound, category: String, reference: String, expires: String?, remindDays: Int): List<Pair<String, String>> = listOfNotNull(
        f.kind?.let { "Tipo" to it },
        f.category?.takeIf { it != category }?.let { "Categoría" to it },
        f.number?.takeIf { !it.equals(reference.trim(), ignoreCase = true) }?.let { "Número" to it },
        f.expires?.takeIf { it != expires }?.let { "Caduca" to Format.date(it) },
        f.remindDays?.takeIf { f.expires != null && it != remindDays }?.let { "Aviso" to "$it días antes" },
    ).let { l -> if (l.size == 1 && l[0].first == "Tipo") emptyList() else l }
}
