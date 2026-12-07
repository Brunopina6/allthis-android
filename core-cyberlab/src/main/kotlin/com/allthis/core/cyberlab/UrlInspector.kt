package com.allthis.core.cyberlab

import java.net.IDN

data class UrlWarning(val title: String, val detail: String, val severity: Severity)

data class UrlReport(
    val input: String,
    val scheme: String?,
    /** Servidor tal cual aparece (Unicode si venía en Unicode). */
    val host: String?,
    /** Forma ASCII/punycode («xn--…»), la que usa de verdad el navegador. */
    val asciiHost: String?,
    /** Forma Unicode legible del servidor. */
    val unicodeHost: String?,
    /** Dominio registrado aproximado (las dos últimas etiquetas; tres con «co.uk», «com.es»…). */
    val registeredDomain: String?,
    val port: Int?,
    val path: String,
    val length: Int,
    val warnings: List<UrlWarning>,
) {
    val maxSeverity: Severity get() = warnings.maxByOrNull { it.severity.rank }?.severity ?: Severity.INFO
}

/**
 * Inspección estática de una URL o texto (pegado o de un QR). NUNCA abre la URL ni consulta DNS: solo analiza el texto.
 */
object UrlInspector {
    const val MAX_INPUT = 8_192

    private val shorteners = setOf(
        "bit.ly", "t.co", "tinyurl.com", "goo.gl", "ow.ly", "is.gd", "buff.ly", "rebrand.ly", "cutt.ly", "shorturl.at", "lnkd.in",
        "t.ly", "rb.gy", "s.id", "tiny.cc", "v.gd", "bl.ink", "short.io", "qrco.de", "urlz.fr", "shorturl.com", "trib.al", "dlvr.it",
        "linktr.ee", "x.gd", "u.to", "amzn.to", "youtu.be", "wa.me", "forms.gle", "maps.app.goo.gl", "l.facebook.com", "lm.facebook.com",
        "l.instagram.com", "out.reddit.com", "href.li", "click.redditmail.com",
    )
    private val redirectParams = setOf("url", "u", "redirect", "redirect_uri", "redirect_url", "redir", "next", "target", "dest", "destination", "continue", "return", "returnurl", "goto", "link", "out", "to")
    private val normalPorts = mapOf("http" to 80, "https" to 443)
    private val twoLevelSuffixes = setOf("co.uk", "org.uk", "ac.uk", "gov.uk", "com.es", "org.es", "nom.es", "gob.es", "edu.es", "com.br", "com.ar", "com.mx", "co.jp", "com.au", "co.nz", "co.za", "com.tr", "com.cn")
    private val dangerousSchemes = setOf("javascript", "data", "vbscript", "file", "blob", "intent", "content")

    fun inspect(raw: String): UrlReport {
        val text = raw.trim().take(MAX_INPUT)
        val w = ArrayList<UrlWarning>()
        if (raw.length > MAX_INPUT) w += UrlWarning("Texto recortado", "Se analizan solo los primeros $MAX_INPUT caracteres.", Severity.INFO)
        if (text.any { it.isWhitespace() }) w += UrlWarning("Contiene espacios o saltos de línea", "Una URL real no lleva espacios: puede ser un texto con varias cosas o un intento de engaño.", Severity.LOW)
        if (text.any { it in INVISIBLE }) w += UrlWarning("Caracteres invisibles", "Hay caracteres de control o de dirección del texto (RTL) que pueden ocultar la URL real.", Severity.HIGH)

        val schemeMatch = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):").find(text)
        val scheme = schemeMatch?.groupValues?.get(1)?.lowercase()
        when {
            scheme == null -> w += UrlWarning("Sin esquema", "No empieza por https:// ni http://; se analiza como si fuera https.", Severity.INFO)
            scheme in dangerousSchemes -> w += UrlWarning("Esquema peligroso: $scheme:", "Este tipo de enlace puede ejecutar código o abrir archivos del dispositivo. No lo abras.", Severity.HIGH)
            scheme == "http" -> w += UrlWarning("Sin cifrar (http)", "Lo que envíes se puede leer o modificar por el camino. Prefiere https.", Severity.MEDIUM)
            scheme !in setOf("https", "http") -> w += UrlWarning("Esquema poco habitual: $scheme:", "No es una página web normal; abrirá otra app o hará otra acción.", Severity.LOW)
        }
        if (text.length > 200) w += UrlWarning("URL muy larga (${text.length} caracteres)", "Las URL muy largas a veces esconden el destino real o datos de seguimiento.", Severity.LOW)

        val forParse = if (scheme == null) "https://$text" else text
        val authority = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/?#]*)").find(forParse)?.groupValues?.get(1)
        if (authority == null) {
            return UrlReport(text, scheme, null, null, null, null, null, "", text.length, w)
        }
        var hostPort = authority
        if ('@' in authority) {
            val user = authority.substringBeforeLast('@')
            hostPort = authority.substringAfterLast('@')
            w += UrlWarning("Contiene «@» antes del servidor", "Todo lo que va antes de «@» (${user.take(40)}) se ignora: el destino real es «${hostPort.take(60)}». Truco clásico de suplantación.", Severity.HIGH)
        }
        val (hostRaw, portText) = splitHostPort(hostPort)
        val port = portText?.toIntOrNull()
        if (portText != null && (port == null || port !in 1..65535)) w += UrlWarning("Puerto no válido", "«$portText» no es un puerto.", Severity.MEDIUM)
        val host = hostRaw.trimEnd('.').lowercase()
        val path = forParse.substring(forParse.indexOf(authority) + authority.length)
        if (host.isEmpty()) return UrlReport(text, scheme, null, null, null, null, port, path, text.length, w + UrlWarning("Sin servidor", "No hay dominio en la URL.", Severity.MEDIUM))

        // IP literal (también en formas raras: decimal, hexadecimal, octal).
        val literal = IpPolicy.parseLiteral(host)
        val oddNumeric = literal == null && looksNumericHost(host)
        if (literal != null) {
            val cls = IpPolicy.classify(literal)
            w += UrlWarning("Dirección IP en lugar de dominio", "Apunta a ${cls.label.lowercase()} ($host). Las webs legítimas casi siempre usan un nombre.", if (cls == AddressClass.PUBLIC) Severity.MEDIUM else Severity.LOW)
        } else if (oddNumeric) {
            w += UrlWarning("IP escrita de forma ofuscada", "«$host» es una IP disfrazada (decimal, hexadecimal u octal). Señal típica de engaño.", Severity.HIGH)
        }

        if (port != null && port != normalPorts[scheme ?: "https"]) w += UrlWarning("Puerto poco habitual: $port", "Las webs normales no indican puerto. Puede ser un panel o un servidor improvisado.", Severity.LOW)

        var ascii: String? = null
        var unicode: String? = null
        if (literal == null && !oddNumeric) {
            ascii = runCatching { IDN.toASCII(host, IDN.ALLOW_UNASSIGNED) }.getOrNull()?.lowercase()
            unicode = ascii?.let { runCatching { IDN.toUnicode(it, IDN.ALLOW_UNASSIGNED) }.getOrNull() }
            if (ascii == null) w += UrlWarning("Dominio no válido", "El nombre del servidor no es un dominio válido.", Severity.MEDIUM)
            val labels = (unicode ?: host).split('.')
            val hasPuny = ascii?.split('.')?.any { it.startsWith("xn--") } == true
            if (hasPuny) {
                val mixed = labels.filter { mixedScripts(it) }
                w += if (mixed.isNotEmpty())
                    UrlWarning("Posible homógrafo (letras de varios alfabetos)", "«${mixed.first()}» mezcla alfabetos (p. ej. latino y cirílico): puede imitar a otro dominio. Forma real: $ascii", Severity.HIGH)
                else UrlWarning("Dominio internacional (IDN)", "Se muestra como «$unicode» pero su forma real es «$ascii». Compruébalo con cuidado.", if (labels.any { lookalikeOnly(it) }) Severity.HIGH else Severity.LOW)
            }
            if (labels.size >= 5) w += UrlWarning("Muchos subdominios (${labels.size} niveles)", "Los engaños suelen poner una marca conocida al principio: lo que cuenta es el final del dominio.", Severity.LOW)
            if (host.count { it == '-' } >= 4) w += UrlWarning("Muchos guiones en el dominio", "Patrón habitual en dominios de suplantación.", Severity.LOW)
            if (host in shorteners || shorteners.any { host.endsWith(".$it") && it.count { c -> c == '.' } >= 2 })
                w += UrlWarning("Acortador o redirector conocido ($host)", "No se ve el destino final. AllThis no lo abre para averiguarlo.", Severity.MEDIUM)
        }
        val query = path.substringAfter('?', "").substringBefore('#')
        val redirectTarget = query.split('&').mapNotNull { kv ->
            val k = kv.substringBefore('=').lowercase()
            val v = runCatching { java.net.URLDecoder.decode(kv.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
            v.takeIf { k in redirectParams && Regex("^(https?:)?//", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        }.firstOrNull()
        if (redirectTarget != null) w += UrlWarning("Redirige a otra web", "Lleva otra dirección dentro (${redirectTarget.take(80)}). El destino real puede ser ese.", Severity.MEDIUM)
        if (Regex("(?i)\\.(apk|exe|scr|bat|cmd|msi|js|vbs|jar|ps1)(\\?|#|$)").containsMatchIn(path))
            w += UrlWarning("Descarga de un ejecutable", "El enlace parece descargar un programa o una app.", Severity.HIGH)
        if (Regex("(?i)(%2e%2e|\\.\\./)").containsMatchIn(path)) w += UrlWarning("Ruta con «..»", "Intenta salir de la carpeta: patrón de ataque a servidores.", Severity.MEDIUM)

        return UrlReport(text, scheme, host, ascii, unicode, registered(unicode ?: host, literal != null || oddNumeric), port, path, text.length, w)
    }

    private fun splitHostPort(hp: String): Pair<String, String?> {
        if (hp.startsWith("[")) {
            val end = hp.indexOf(']')
            if (end < 0) return hp to null
            val port = hp.substring(end + 1).removePrefix(":").ifEmpty { null }
            return hp.substring(0, end + 1) to port
        }
        val i = hp.lastIndexOf(':')
        return if (i >= 0) hp.substring(0, i) to hp.substring(i + 1) else hp to null
    }

    /** 3232235777, 0xC0A80101, 0300.0250.1.1, 192.168.257… (formas que los navegadores aceptan como IP). */
    private fun looksNumericHost(h: String): Boolean {
        val parts = h.split('.')
        if (parts.size > 4 || parts.isEmpty()) return false
        return parts.all { p -> p.isNotEmpty() && (p.all(Char::isDigit) || Regex("(?i)^0x[0-9a-f]+$").matches(p)) }
    }

    private fun registered(host: String, isIp: Boolean): String? {
        if (isIp) return null
        val l = host.split('.').filter { it.isNotEmpty() }
        if (l.size <= 2) return l.joinToString(".")
        val last2 = l.takeLast(2).joinToString(".")
        return if (last2 in twoLevelSuffixes) l.takeLast(3).joinToString(".") else last2
    }

    private fun script(c: Char): String? = when {
        c in 'a'..'z' || c in 'A'..'Z' -> "latin"
        c.isDigit() || c == '-' -> null
        else -> when (Character.UnicodeScript.of(c.code)) {
            Character.UnicodeScript.LATIN -> "latin"
            Character.UnicodeScript.CYRILLIC -> "cyrillic"
            Character.UnicodeScript.GREEK -> "greek"
            Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> null
            else -> Character.UnicodeScript.of(c.code).name.lowercase()
        }
    }

    internal fun mixedScripts(label: String): Boolean = label.mapNotNull(::script).toSet().size > 1

    /** Etiqueta escrita solo con letras cirílicas/griegas que se parecen a las latinas («аррӏе»). */
    private fun lookalikeOnly(label: String): Boolean {
        val letters = label.filter { it.isLetter() }
        return letters.isNotEmpty() && letters.all { it in LOOKALIKES }
    }

    private const val LOOKALIKES = "аеорсухіјѕԁԛԝӏіАВЕКМНОРСТХΑΒΕΖΗΙΚΜΝΟΡΤΥΧοοѵ"
    private val INVISIBLE = setOf('​', '‌', '‍', '‎', '‏', '‪', '‫', '‬', '‭', '‮', '⁦', '⁧', '⁨', '⁩', '﻿')

    /** Lo usa el informe: advertencias como hallazgos (todo son indicios). */
    fun findings(r: UrlReport): List<Finding> = r.warnings.map { Finding(it.title, it.detail, it.severity, confirmed = false) }
}
