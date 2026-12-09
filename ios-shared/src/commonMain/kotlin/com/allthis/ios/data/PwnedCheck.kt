package com.allthis.ios.data

// =====================================================================================================
// «¿Se ha filtrado esta contraseña?» (9-dic, 2.ª ronda). Mejora sobre Android, que no lo tiene.
//
// Usa el servicio gratuito y sin cuenta de Have I Been Pwned por rangos («k-anonimato»): del SHA-1 de la contraseña
// (40 caracteres hexadecimales) solo se envían los 5 primeros. El servicio devuelve todas las huellas que empiezan así
// (cientos, más relleno con «Add-Padding») y la comparación con los 35 restantes se hace en el iPhone. La contraseña y su
// huella completa nunca salen del teléfono ni se guardan; solo viven en memoria mientras dura la comprobación.
// =====================================================================================================

object PwnedCheck {
    internal const val RANGE = "https://api.pwnedpasswords.com/range/"
    /** Cabeceras: relleno para que el tamaño de la respuesta no delate nada y un agente genérico (sin datos del teléfono). */
    internal val headers = mapOf("Add-Padding" to "true", "User-Agent" to "AllThis-iOS")

    /** Las dos partes del SHA-1 en mayúsculas: [prefix] (5, lo único que se envía) y [suffix] (35, se compara aquí). */
    class Split(val prefix: String, internal val suffix: String) {
        // Nunca el sufijo en textos o registros.
        override fun toString(): String = "Split(prefix=$prefix)"
    }

    sealed interface Result {
        /** Aparece [times] veces en filtraciones conocidas. */
        data class Leaked(val times: Long) : Result
        data object Clean : Result
        data object Offline : Result
        data class Failed(val code: Int) : Result
    }

    fun sha1Hex(text: String): String {
        val d = Sha1Stream()
        val b = text.encodeToByteArray()
        d.update(b, 0, b.size)
        return d.hex().uppercase()
    }

    fun split(password: String): Split = sha1Hex(password).let { Split(it.take(5), it.drop(5)) }

    /**
     * Veces que aparece [suffix] en la respuesta («SUFIJO:CUENTA» por línea). Sin distinguir mayúsculas; las líneas de relleno
     * (cuenta 0) y las mal formadas no cuentan.
     */
    fun countIn(body: String, suffix: String): Long {
        for (raw in body.lineSequence()) {
            val line = raw.trim()
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            if (!line.substring(0, colon).trim().equals(suffix, ignoreCase = true)) continue
            val n = line.substring(colon + 1).trim().toLongOrNull() ?: continue
            if (n > 0) return n
        }
        return 0
    }

    /** Lo que significa la respuesta del servicio. Código 0 = sin conexión (como [Http.request]). */
    fun interpret(code: Int, body: ByteArray?, suffix: String): Result = when {
        code == 0 -> Result.Offline
        code != 200 || body == null -> Result.Failed(code)
        else -> countIn(body.decodeToString(), suffix).let { if (it > 0) Result.Leaked(it) else Result.Clean }
    }

    /** Comprueba una contraseña: una sola petición GET con los 5 primeros caracteres de su SHA-1. */
    fun check(password: String, onResult: (Result) -> Unit) {
        if (NetPath.current() == NetLink.OFFLINE) return onResult(Result.Offline)
        val s = split(password)
        Http.request("GET", RANGE + s.prefix, headers, null) { code, body -> onResult(interpret(code, body, s.suffix)) }
    }

    /** 12430 → «12.430». */
    fun thousands(n: Long): String {
        val s = n.toString()
        val sb = StringBuilder()
        s.forEachIndexed { i, c -> if (i > 0 && (s.length - i) % 3 == 0) sb.append('.'); sb.append(c) }
        return sb.toString()
    }

    fun message(r: Result): String = when (r) {
        is Result.Leaked -> if (r.times == 1L) "Aparece 1 vez en filtraciones: no la uses." else "Aparece ${thousands(r.times)} veces en filtraciones: no la uses."
        Result.Clean -> "No aparece en filtraciones conocidas. Aun así, úsala solo en un sitio."
        Result.Offline -> "Sin conexión: conéctate a internet para comprobarla."
        is Result.Failed -> if (r.code == 429) "El servicio está recibiendo demasiadas consultas. Prueba dentro de un rato."
            else "No se pudo comprobar (el servicio respondió con el código ${r.code}). Prueba más tarde."
    }

    /** Lo que se explica en pantalla antes de pulsar. */
    const val EXPLANATION = "Al pulsar, AllThis calcula en el iPhone la huella SHA-1 de la contraseña y envía a api.pwnedpasswords.com " +
        "(Have I Been Pwned, gratuito y sin cuenta) solo sus 5 primeros caracteres de 40. La respuesta trae cientos de huellas parecidas " +
        "y se comparan aquí. La contraseña no sale del iPhone y no se guarda."
}

/** Usuario y contraseña de un enlace IPTV (en memoria; nunca se enseña la contraseña ni sale en registros). */
class IptvCred(val host: String, val user: String, internal val password: String) {
    override fun toString(): String = "IptvCred(host=$host, user=${IptvLeakReview.maskUser(user)})"
    override fun equals(other: Any?): Boolean = other is IptvCred && other.host == host && other.user == user && other.password == password
    override fun hashCode(): Int = (host.hashCode() * 31 + user.hashCode()) * 31 + password.hashCode()
}

/**
 * Revisión en bloque de las credenciales de las listas IPTV: cuáles están filtradas (con [PwnedCheck]) y cuáles repiten la misma
 * contraseña en otro servidor o con otro usuario. Lee las mismas formas que [IptvSecrets]: `usuario:clave@`, rutas Xtream
 * (`/live/usuario/clave/1.ts` y `/usuario/clave/1`) y parámetros (`username=…&password=…`).
 */
object IptvLeakReview {
    /** Como mucho, contraseñas distintas que se consultan en una pasada. */
    internal const val MAX_CHECKS = 40
    private val USER_PARAMS = setOf("username", "user", "usuario", "login")
    private val PASS_PARAMS = setOf("password", "pass", "passwd", "pwd", "clave", "contrasena")

    /** Una credencial (servidor + usuario + contraseña) con las listas donde aparece y cuántas otras usan su misma contraseña. */
    class Entry(val cred: IptvCred, val lists: List<String>, val channels: Int, val sameElsewhere: Int) {
        val repeated: Boolean get() = sameElsewhere > 0
        override fun toString(): String = "Entry($cred, lists=${lists.size}, channels=$channels)"
    }

    fun maskUser(user: String): String = if (user.length <= 3) "•••" else user.take(2) + "•••"

    fun credOf(url: String): IptvCred? {
        val sep = url.indexOf("://")
        if (sep <= 0) return null
        val authStart = sep + 3
        val authEnd = firstOf(url, authStart, '/', '?', '#')
        val at = url.lastIndexOf('@', authEnd - 1).takeIf { it >= authStart }
        val hostPort = url.substring(if (at != null) at + 1 else authStart, authEnd)
        val host = (if (hostPort.startsWith("[")) hostPort.substringBefore(']') + "]" else hostPort.substringBefore(':')).lowercase()
        if (host.isEmpty()) return null
        fun dec(s: String) = IncomingLinks.decode(s)
        if (at != null) {
            val info = url.substring(authStart, at)
            val pass = info.substringAfter(':', "")
            if (pass.isNotEmpty()) return IptvCred(host, dec(info.substringBefore(':')), dec(pass))
        }
        val pathEnd = firstOf(url, authEnd, '?', '#')
        val segs = url.substring(authEnd, pathEnd).split('/').filter { it.isNotEmpty() }
        val pair = when {
            segs.size >= 4 && segs[0].lowercase() in IptvSecrets.PATH_PREFIXES -> segs[1] to segs[2]
            segs.size == 3 && IptvSecrets.SHORT_FORM_LAST.matches(segs[2]) && segs[0].lowercase() !in IptvSecrets.PATH_PREFIXES -> segs[0] to segs[1]
            else -> null
        }
        if (pair != null) return IptvCred(host, dec(pair.first), dec(pair.second))
        if (pathEnd < url.length && url[pathEnd] == '?') {
            val q = IncomingLinks.params(url.substring(pathEnd + 1).substringBefore('#'))
            val pass = PASS_PARAMS.firstNotNullOfOrNull { q[it]?.takeIf(String::isNotEmpty) }
            if (pass != null) return IptvCred(host, USER_PARAMS.firstNotNullOfOrNull { q[it] }.orEmpty(), pass)
        }
        return null
    }

    /** Credenciales distintas de todas las listas, en el orden en que aparecen. */
    fun collect(playlists: List<Playlist>): List<Entry> {
        val lists = LinkedHashMap<IptvCred, MutableSet<String>>()
        val channels = HashMap<IptvCred, Int>()
        for (p in playlists) for (c in p.channels) {
            val cred = credOf(c.url) ?: continue
            lists.getOrPut(cred) { linkedSetOf() } += p.name
            channels[cred] = (channels[cred] ?: 0) + 1
        }
        val byPassword = lists.keys.groupingBy { it.password }.eachCount()
        return lists.map { (cred, names) -> Entry(cred, names.toList(), channels[cred] ?: 0, (byPassword[cred.password] ?: 1) - 1) }
    }

    /**
     * Consulta cada contraseña distinta una sola vez, una detrás de otra (como mucho [MAX_CHECKS]). [onProgress] recibe
     * (hechas, total); [onDone], el resultado de cada entrada por su posición. Sin conexión se para enseguida.
     */
    fun run(entries: List<Entry>, onProgress: (Int, Int) -> Unit, onDone: (Map<Int, PwnedCheck.Result>) -> Unit) {
        val passwords = entries.map { it.cred.password }.distinct().take(MAX_CHECKS)
        val found = HashMap<String, PwnedCheck.Result>()
        fun finish() = onDone(entries.indices.mapNotNull { i -> found[entries[i].cred.password]?.let { i to it } }.toMap())
        fun next(k: Int) {
            onProgress(k, passwords.size)
            if (k >= passwords.size) return finish()
            PwnedCheck.check(passwords[k]) { r ->
                found[passwords[k]] = r
                if (r == PwnedCheck.Result.Offline) finish() else next(k + 1)
            }
        }
        next(0)
    }

    private fun checked(r: PwnedCheck.Result?) = r is PwnedCheck.Result.Leaked || r == PwnedCheck.Result.Clean

    /** Credenciales que no se han podido comprobar (error del servicio, sin conexión o fuera del límite de [MAX_CHECKS]). */
    fun unchecked(entries: List<Entry>, results: Map<Int, PwnedCheck.Result>): Int = entries.indices.count { !checked(results[it]) }

    /**
     * Resumen de la revisión. Solo se dice que no aparecen en filtraciones las que se han comprobado de verdad; las que
     * fallaron (429, 5xx…), las que faltan por quedarse sin conexión y las que pasan del límite se cuentan aparte, con el motivo.
     */
    fun summary(entries: List<Entry>, results: Map<Int, PwnedCheck.Result>): String {
        val leaked = entries.indices.count { results[it] is PwnedCheck.Result.Leaked }
        val clean = entries.indices.count { results[it] == PwnedCheck.Result.Clean }
        val missing = entries.indices.filter { !checked(results[it]) }
        val leakedText = if (leaked == 1) "1 filtrada: cámbiala con tu proveedor." else "$leaked filtradas: cámbialas con tu proveedor."
        if (missing.isEmpty()) return if (leaked > 0) leakedText else "Ninguna aparece en filtraciones conocidas."
        val consulted = entries.map { it.cred.password }.distinct().take(MAX_CHECKS).toSet()
        val got = missing.mapNotNull { results[it] }
        val reasons = buildList {
            if (PwnedCheck.Result.Offline in got) add("sin conexión; conéctate a internet y vuelve a revisar")
            if (got.any { it is PwnedCheck.Result.Failed && it.code == 429 }) add("el servicio está recibiendo demasiadas consultas; prueba dentro de un rato")
            if (got.any { it is PwnedCheck.Result.Failed && it.code != 429 }) add("el servicio no respondió bien; prueba más tarde")
            if (missing.any { entries[it].cred.password !in consulted }) add("solo se consultan $MAX_CHECKS contraseñas distintas cada vez")
        }.ifEmpty { listOf("vuelve a revisar") }.joinToString("; y ")
        val n = missing.size
        return when {
            leaked > 0 -> "$leakedText $n sin comprobar: $reasons."
            clean == 0 -> "No se ha podido comprobar ninguna: $reasons."
            clean == 1 -> "La única comprobada no aparece en filtraciones conocidas. $n sin comprobar: $reasons."
            else -> "Ninguna de las $clean comprobadas aparece en filtraciones conocidas. $n sin comprobar: $reasons."
        }
    }

    private fun firstOf(s: String, from: Int, vararg chars: Char): Int {
        for (k in from until s.length) if (s[k] in chars) return k
        return s.length
    }
}
