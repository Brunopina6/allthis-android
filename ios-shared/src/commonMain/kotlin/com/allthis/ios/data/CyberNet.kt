package com.allthis.ios.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable

// CyberLab · Red y conexión. Uso defensivo y solo sobre la red y los equipos propios: nada de captura de tráfico,
// modo monitor, fuerza bruta ni explotación. Los puertos solo se comprueban en UN equipo de la red local (IP privada).

/** Interfaz de red del teléfono (en0 = Wi-Fi, pdp_ip0 = datos móviles…). */
data class NetInterface(val name: String, val address: String, val prefix: Int?, val v6: Boolean)

/** Resultado de abrir una conexión TCP: [ok] = aceptada en [ms]; si no, [error] dice si se rechazó o no respondió. */
data class TcpOutcome(val ok: Boolean, val ms: Long?, val error: String?)

/** Certificados que presentó el servidor (DER, el primero es el del propio servidor) y si iOS confía en ellos. */
class TlsRaw(val chain: List<ByteArray>, val trusted: Boolean, val trustError: String?)

/** Servicio anunciado por Bonjour/mDNS en la red local. */
data class BonjourService(val name: String, val type: String, val host: String? = null, val port: Int? = null)

/** Funciones de red del teléfono. Las respuestas llegan en el hilo principal. */
expect object NetProbe {
    fun interfaces(): List<NetInterface>
    /** Resuelve un nombre con el sistema (getaddrinfo); devuelve las IP o null y el motivo. */
    fun resolve(host: String, onResult: (List<String>?, String?) -> Unit)
    /** Abre y cierra una conexión TCP (sin enviar nada) con un tiempo de espera corto. */
    fun tcp(host: String, port: Int, timeoutMs: Int, onResult: (TcpOutcome) -> Unit)
    /** Petición HEAD; devuelve el código HTTP o null y el motivo. */
    fun httpHead(url: String, timeoutMs: Int, onResult: (Int?, String?) -> Unit)
    /** Saludo TLS con [host] para leer su certificado (no se descarga nada). */
    fun tls(host: String, port: Int, onResult: (TlsRaw?, String?) -> Unit)
    /** Busca servicios Bonjour de [types]; devuelve cómo pararlo. */
    fun browse(types: List<String>, onFound: (BonjourService) -> Unit, onError: (String) -> Unit): () -> Unit
}

suspend fun NetProbe.tcpAwait(host: String, port: Int, timeoutMs: Int): TcpOutcome =
    suspendCancellableCoroutine { c -> tcp(host, port, timeoutMs) { if (c.isActive) c.resumeWith(Result.success(it)) } }

suspend fun NetProbe.headAwait(url: String, timeoutMs: Int): Pair<Int?, String?> =
    suspendCancellableCoroutine { c -> httpHead(url, timeoutMs) { code, err -> if (c.isActive) c.resumeWith(Result.success(code to err)) } }

enum class AddrClass(val label: String) {
    PRIVATE("Red privada"),
    ULA_V6("IPv6 local única (fc00::/7)"),
    LOOPBACK("Este mismo teléfono (loopback)"),
    LINK_LOCAL("Enlace local (169.254/16 o fe80::/10)"),
    CGNAT("CGNAT del operador (100.64/10)"),
    UNSPECIFIED("Sin especificar (0.0.0.0/8 o ::)"),
    MULTICAST("Multidifusión"),
    RESERVED("Reservada"),
    PUBLIC("Pública (Internet)"),
    INVALID("No es una IP válida"),
}

/** Política de destinos (igual que IpPolicy de Android): solo literales, nunca nombres que puedan apuntar a Internet. */
object NetPolicy {
    fun classifyV4(v: Int): AddrClass {
        val a = (v ushr 24) and 255
        val b = (v ushr 16) and 255
        return when {
            a == 0 -> AddrClass.UNSPECIFIED
            a == 10 -> AddrClass.PRIVATE
            a == 127 -> AddrClass.LOOPBACK
            a == 169 && b == 254 -> AddrClass.LINK_LOCAL
            a == 172 && b in 16..31 -> AddrClass.PRIVATE
            a == 192 && b == 168 -> AddrClass.PRIVATE
            a == 100 && b in 64..127 -> AddrClass.CGNAT
            a in 224..239 -> AddrClass.MULTICAST
            a >= 240 -> AddrClass.RESERVED
            else -> AddrClass.PUBLIC
        }
    }

    fun classifyV6(b: ByteArray): AddrClass {
        val first = b[0].toInt() and 255
        val second = b[1].toInt() and 255
        return when {
            b.all { it.toInt() == 0 } -> AddrClass.UNSPECIFIED
            b.take(15).all { it.toInt() == 0 } && b[15].toInt() == 1 -> AddrClass.LOOPBACK
            first == 0xFE && (second and 0xC0) == 0x80 -> AddrClass.LINK_LOCAL
            first == 0xFF -> AddrClass.MULTICAST
            (first and 0xFE) == 0xFC -> AddrClass.ULA_V6
            b.take(10).all { it.toInt() == 0 } && (b[10].toInt() and 255) == 255 && (b[11].toInt() and 255) == 255 ->
                classifyV4(((b[12].toInt() and 255) shl 24) or ((b[13].toInt() and 255) shl 16) or ((b[14].toInt() and 255) shl 8) or (b[15].toInt() and 255))
            else -> AddrClass.PUBLIC
        }
    }

    fun classify(ip: String): AddrClass {
        val t = ip.trim().removePrefix("[").removeSuffix("]")
        IpLiteral.parseV4(t)?.let { return classifyV4(it) }
        IpLiteral.parseV6(t)?.let { return classifyV6(it) }
        return AddrClass.INVALID
    }

    sealed interface Target {
        data class Allowed(val ip: String, val cls: AddrClass) : Target
        data class Rejected(val cls: AddrClass, val reason: String) : Target
    }

    /**
     * Destino de la comprobación de puertos: solo una IP privada (10/8, 172.16/12, 192.168/16) o IPv6 ULA. Se rechazan
     * nombres (podrían apuntar a Internet), IP públicas, CGNAT, enlace local, multidifusión, reservadas y el propio teléfono.
     */
    fun portTarget(text: String): Target {
        val t = text.trim().removePrefix("[").removeSuffix("]")
        if (t.isEmpty() || t.length > 64) return Target.Rejected(AddrClass.INVALID, "Escribe la IP de un equipo de tu red (p. ej. 192.168.1.20).")
        return when (val cls = classify(t)) {
            AddrClass.PRIVATE, AddrClass.ULA_V6 -> Target.Allowed(t, cls)
            AddrClass.INVALID -> Target.Rejected(cls, "Escribe una IP numérica de tu red (p. ej. 192.168.1.20). No se admiten nombres.")
            AddrClass.LOOPBACK -> Target.Rejected(cls, "Es el propio teléfono: aquí solo se comprueban otros equipos de tu red.")
            AddrClass.PUBLIC -> Target.Rejected(cls, "Es una IP pública de Internet. CyberLab nunca comprueba puertos de equipos de Internet.")
            AddrClass.CGNAT -> Target.Rejected(cls, "Es una dirección del operador (CGNAT), no un equipo de tu casa.")
            else -> Target.Rejected(cls, "${cls.label}: no es un equipo de tu red local.")
        }
    }

    /** Para informes y registros: nunca la IP completa («192.168.1.x»). */
    fun mask(ip: String): String {
        val v = IpLiteral.parseV4(ip.trim()) ?: return if (':' in ip) ip.substringBefore(':') + ":…" else "…"
        return "${(v ushr 24) and 255}.${(v ushr 16) and 255}.${(v ushr 8) and 255}.x"
    }
}

/** Nombre y puerto que escribe el usuario («ejemplo.com», «https://ejemplo.com/ruta», «ejemplo.com:8443», «[fd00::1]:22»). */
data class HostPort(val host: String, val port: Int?)

object HostInput {
    private val label = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

    fun parse(text: String): HostPort? {
        var t = text.trim()
        if (t.isEmpty() || t.length > 300 || t.any { it.isWhitespace() }) return null
        t = t.substringAfter("://", t)
        t = t.substringBefore('/').substringBefore('?').substringBefore('#')
        t = t.substringAfterLast('@')
        var port: Int? = null
        val host: String
        if (t.startsWith("[")) {
            val end = t.indexOf(']')
            if (end < 0) return null
            host = t.substring(1, end)
            val rest = t.substring(end + 1)
            if (rest.isNotEmpty()) { if (!rest.startsWith(":")) return null; port = rest.drop(1).toIntOrNull() ?: return null }
            IpLiteral.parseV6(host) ?: return null
        } else if (t.count { it == ':' } >= 2) {
            IpLiteral.parseV6(t) ?: return null
            host = t
        } else {
            host = t.substringBefore(':').trimEnd('.').lowercase()
            if (':' in t) port = t.substringAfter(':').toIntOrNull() ?: return null
            if (IpLiteral.parseV4(host) == null) {
                val ascii = Idn.toAscii(host) ?: return null
                if (ascii.isEmpty() || ascii.length > 253 || ascii.split('.').any { !label.matches(it) }) return null
                // Solo números y puntos sin ser una IPv4 válida («1.2.3», «010.0.0.1»): no se acepta.
                if (ascii.all { it.isDigit() || it == '.' }) return null
                if (port != null && port !in 1..65535) return null
                return HostPort(ascii, port)
            }
        }
        if (port != null && port !in 1..65535) return null
        return HostPort(host.lowercase(), port)
    }
}

/** Qué suele haber detrás de un puerto (probable, no comprobado) y qué conviene hacer. Tabla de PortAdvice de Android. */
data class PortInfo(val port: Int, val service: String, val severity: Severity, val advice: String)

object PortAdvice {
    private val table: Map<Int, PortInfo> = listOf(
        PortInfo(21, "FTP", Severity.MEDIUM, "FTP envía usuario y contraseña sin cifrar. Usa SFTP o desactívalo si no lo usas."),
        PortInfo(22, "SSH", Severity.LOW, "Normal en servidores y NAS. Usa claves en lugar de contraseñas y no lo abras a Internet en el router."),
        PortInfo(23, "Telnet", Severity.HIGH, "Telnet abierto es un riesgo: todo viaja sin cifrar y es un objetivo habitual de malware. Desactívalo en el equipo."),
        PortInfo(25, "SMTP", Severity.LOW, "Servidor de correo. Raro en casa: comprueba que el equipo debe tenerlo."),
        PortInfo(53, "DNS", Severity.INFO, "Normal en el router. En otro equipo, comprueba que es un servidor DNS tuyo (p. ej. Pi-hole)."),
        PortInfo(80, "HTTP (web sin cifrar)", Severity.LOW, "Panel web sin cifrar: cambia la contraseña por defecto y usa HTTPS si el equipo lo permite."),
        PortInfo(110, "POP3", Severity.LOW, "Correo sin cifrar. Usa la versión cifrada (995)."),
        PortInfo(139, "NetBIOS/SMB", Severity.MEDIUM, "Compartir archivos de Windows (antiguo). Desactiva SMBv1 y comparte solo lo necesario."),
        PortInfo(143, "IMAP", Severity.LOW, "Correo sin cifrar. Usa la versión cifrada (993)."),
        PortInfo(443, "HTTPS", Severity.INFO, "Web cifrada. Mantén el equipo actualizado y con contraseña propia."),
        PortInfo(445, "SMB (carpetas compartidas)", Severity.MEDIUM, "Carpetas compartidas. Desactiva SMBv1, usa contraseña y no lo abras nunca a Internet."),
        PortInfo(548, "AFP", Severity.LOW, "Compartir archivos de Apple (antiguo). Si no lo usas, desactívalo."),
        PortInfo(554, "RTSP (vídeo)", Severity.MEDIUM, "Típico de cámaras. Cambia la contraseña por defecto y actualiza el firmware."),
        PortInfo(631, "IPP (impresora)", Severity.INFO, "Impresión en red. Normal en impresoras."),
        PortInfo(1883, "MQTT", Severity.MEDIUM, "Domótica sin cifrar. Activa usuario y contraseña o usa MQTT con TLS (8883)."),
        PortInfo(2323, "Telnet alternativo", Severity.HIGH, "Telnet en un puerto alternativo: riesgo alto. Desactívalo."),
        PortInfo(3306, "MySQL/MariaDB", Severity.MEDIUM, "Base de datos accesible desde la red. Limítala al propio equipo si no hace falta."),
        PortInfo(3389, "Escritorio remoto (RDP)", Severity.HIGH, "Escritorio remoto abierto: actívalo solo cuando lo uses, con contraseña fuerte y nunca hacia Internet."),
        PortInfo(5432, "PostgreSQL", Severity.MEDIUM, "Base de datos accesible desde la red. Limítala si no hace falta."),
        PortInfo(5000, "UPnP / panel web", Severity.LOW, "Suele ser un panel o UPnP. Si no lo reconoces, revisa el equipo."),
        PortInfo(5555, "ADB (depuración Android)", Severity.HIGH, "Depuración ADB por red abierta: cualquiera de la red podría pedir control. Desactívala cuando no la uses."),
        PortInfo(5900, "VNC", Severity.HIGH, "Control remoto VNC. Úsalo con contraseña fuerte y desactívalo cuando no lo uses."),
        PortInfo(6379, "Redis", Severity.HIGH, "Redis suele venir sin contraseña. No debería ser accesible desde otros equipos."),
        PortInfo(7547, "TR-069 (gestión del operador)", Severity.MEDIUM, "Gestión remota del router por el operador. Normal solo en el router."),
        PortInfo(8008, "Chromecast / HTTP alternativo", Severity.INFO, "Habitual en Chromecast y televisores."),
        PortInfo(8009, "Chromecast", Severity.INFO, "Habitual en Chromecast y televisores."),
        PortInfo(8080, "HTTP alternativo", Severity.LOW, "Panel web o proxy sin cifrar. Cambia la contraseña por defecto."),
        PortInfo(8443, "HTTPS alternativo", Severity.INFO, "Panel web cifrado. Mantén el equipo actualizado."),
        PortInfo(8883, "MQTT con TLS", Severity.INFO, "Domótica cifrada."),
        PortInfo(9000, "Panel web / servicios varios", Severity.LOW, "Suele ser un panel (Portainer, NAS…). Comprueba que tiene contraseña propia."),
        PortInfo(9100, "Impresión directa (JetDirect)", Severity.LOW, "Impresora. Normal, pero cualquiera de la red puede imprimir."),
        PortInfo(27017, "MongoDB", Severity.HIGH, "Base de datos que a menudo viene sin contraseña. No debería ser accesible desde la red."),
        PortInfo(62078, "Sincronización de iPhone", Severity.INFO, "Normal en un iPhone o iPad."),
    ).associateBy { it.port }

    /** Lista corta de puertos comunes (la única que se comprueba: no hay rangos). */
    val common: List<Int> = table.keys.sorted()

    fun of(port: Int): PortInfo = table[port] ?: PortInfo(port, "Desconocido", Severity.LOW, "Puerto abierto sin servicio conocido. Si no sabes qué es, revisa qué programa lo usa en ese equipo.")
}

/** Comprobación de puertos de UN equipo propio: lista corta fija, como mucho [CONCURRENCY] a la vez y espera corta. */
object PortCheck {
    internal const val CONCURRENCY = 4
    internal const val TIMEOUT_MS = 1500

    data class Result(val port: Int, val open: Boolean, val ms: Long?, val info: PortInfo)

    /** [connect] abre una conexión TCP; [onEach] recibe cada resultado. Se cancela cancelando la corrutina. */
    suspend fun run(
        target: NetPolicy.Target.Allowed,
        ports: List<Int> = PortAdvice.common,
        connect: suspend (String, Int, Int) -> TcpOutcome = { h, p, t -> NetProbe.tcpAwait(h, p, t) },
        onEach: (Result) -> Unit = {},
    ): List<Result> = coroutineScope {
        // Solo puertos de la lista corta: nunca rangos.
        val list = ports.filter { it in PortAdvice.common }.distinct()
        val gate = Semaphore(CONCURRENCY)
        list.map { p ->
            async {
                gate.withPermit {
                    val o = connect(target.ip, p, TIMEOUT_MS)
                    Result(p, o.ok, o.ms, PortAdvice.of(p)).also(onEach)
                }
            }
        }.map { it.await() }.sortedBy { it.port }
    }

    fun findings(results: List<Result>): List<Finding> = results.filter { it.open }.map {
        Finding("Puerto ${it.port} abierto · ${it.info.service}", "Servicio probable (no comprobado).", it.info.severity, confirmed = true, recommendation = it.info.advice)
    }
}

/** Latencia: mínimo, media y máximo de unas pocas muestras; [lost] = las que no respondieron. */
data class LatencyStats(val min: Long, val avg: Long, val max: Long, val lost: Int, val samples: Int)

object Latency {
    internal const val SAMPLES = 4
    fun stats(samples: List<Long?>): LatencyStats? {
        val ok = samples.filterNotNull()
        if (ok.isEmpty()) return null
        return LatencyStats(ok.min(), ok.sum() / ok.size, ok.max(), samples.size - ok.size, samples.size)
    }
}

// ───────────────────────────── Certificados X.509 (DER) ─────────────────────────────

/** Lo que interesa de un certificado: a quién se emitió, quién lo emitió, fechas y nombres alternativos. */
data class CertInfo(
    val subjectCn: String?,
    val subjectOrg: String?,
    val issuerCn: String?,
    val issuerOrg: String?,
    val notBefore: Long,
    val notAfter: Long,
    val dnsNames: List<String>,
    val ipNames: List<String>,
)

/** Lector DER mínimo (solo lo necesario para X.509). */
internal class Der(private val b: ByteArray) {
    class Tlv(val tag: Int, val start: Int, val end: Int)

    fun read(at: Int, limit: Int = b.size): Tlv {
        require(at + 2 <= limit)
        val tag = b[at].toInt() and 255
        var p = at + 1
        var len = b[p++].toInt() and 255
        if (len and 0x80 != 0) {
            val n = len and 0x7f
            require(n in 1..4 && p + n <= limit)
            len = 0
            repeat(n) { len = (len shl 8) or (b[p++].toInt() and 255) }
        }
        require(len >= 0 && p + len <= limit)
        return Tlv(tag, p, p + len)
    }

    fun children(t: Tlv): List<Tlv> {
        val out = ArrayList<Tlv>()
        var p = t.start
        while (p < t.end) { val c = read(p, t.end); out += c; p = c.end }
        return out
    }

    fun bytes(t: Tlv) = b.copyOfRange(t.start, t.end)
    fun text(t: Tlv) = b.decodeToString(t.start, t.end)
}

@OptIn(kotlin.time.ExperimentalTime::class)
object X509 {
    private const val SEQ = 0x30
    private val CN = byteArrayOf(0x55, 0x04, 0x03)
    private val O = byteArrayOf(0x55, 0x04, 0x0A)
    private val SAN = byteArrayOf(0x55, 0x1D, 0x11)

    /** Null si no es un certificado X.509 en DER. */
    fun parse(der: ByteArray): CertInfo? = runCatching {
        val d = Der(der)
        val cert = d.read(0)
        require(cert.tag == SEQ)
        val tbs = d.children(cert)[0]
        var f = d.children(tbs)
        if (f[0].tag == 0xA0) f = f.drop(1) // versión
        // serie, algoritmo, emisor, validez, sujeto, clave, [1], [2], [3] extensiones
        val issuer = names(d, f[2])
        val validity = d.children(f[3])
        val subject = names(d, f[4])
        val dns = ArrayList<String>(); val ips = ArrayList<String>()
        f.firstOrNull { it.tag == 0xA3 }?.let { ext ->
            for (e in d.children(d.children(ext)[0])) {
                val parts = d.children(e)
                if (!d.bytes(parts[0]).contentEquals(SAN)) continue
                val octets = parts.last()
                val inner = Der(d.bytes(octets))
                val seq = inner.read(0)
                for (g in inner.children(seq)) when (g.tag) {
                    0x82 -> dns += inner.text(g).lowercase()
                    0x87 -> inner.bytes(g).let { a -> if (a.size == 4) ips += a.joinToString(".") { (it.toInt() and 255).toString() } else if (a.size == 16) ips += v6(a) }
                }
            }
        }
        CertInfo(subject[CN_KEY], subject[O_KEY], issuer[CN_KEY], issuer[O_KEY], time(d, validity[0]), time(d, validity[1]), dns, ips)
    }.getOrNull()

    private const val CN_KEY = "CN"
    private const val O_KEY = "O"

    private fun names(d: Der, name: Der.Tlv): Map<String, String> {
        val out = HashMap<String, String>()
        for (set in d.children(name)) for (atv in d.children(set)) {
            val p = d.children(atv)
            val oid = d.bytes(p[0])
            val key = when { oid.contentEquals(CN) -> CN_KEY; oid.contentEquals(O) -> O_KEY; else -> null } ?: continue
            if (key !in out) out[key] = if (p[1].tag == 0x1E) bmp(d.bytes(p[1])) else d.text(p[1])
        }
        return out
    }

    private fun bmp(b: ByteArray) = buildString { for (i in 0 until b.size - 1 step 2) append((((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)).toChar()) }

    private fun v6(a: ByteArray) = (0 until 8).joinToString(":") { (((a[2 * it].toInt() and 255) shl 8) or (a[2 * it + 1].toInt() and 255)).toString(16) }

    /** UTCTime (AAMMDDhhmmssZ) o GeneralizedTime (AAAAMMDDhhmmssZ), en milisegundos UTC. */
    private fun time(d: Der, t: Der.Tlv): Long {
        val s = d.text(t).removeSuffix("Z")
        val full = when (t.tag) {
            0x17 -> { val yy = s.take(2).toInt(); (if (yy >= 50) "19" else "20") + s }
            0x18 -> s
            else -> error("fecha")
        }
        val dt = LocalDateTime(full.substring(0, 4).toInt(), full.substring(4, 6).toInt(), full.substring(6, 8).toInt(),
            full.substring(8, 10).toInt(), full.substring(10, 12).toInt(), full.substring(12, 14).toIntOrNull() ?: 0)
        return dt.toInstant(TimeZone.UTC).toEpochMilliseconds()
    }

    /** RFC 6125: el comodín solo vale como etiqueta izquierda completa y cubre una sola etiqueta. */
    fun matches(host: String, info: CertInfo): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (IpLiteral.parseV4(h) != null || IpLiteral.parseV6(h) != null) return h in info.ipNames
        val names = info.dnsNames.ifEmpty { listOfNotNull(info.subjectCn?.lowercase()) }
        return names.any { n -> nameMatch(h, n.trimEnd('.')) }
    }

    private fun nameMatch(host: String, pattern: String): Boolean {
        if (!pattern.startsWith("*.")) return host == pattern
        val rest = pattern.substring(2)
        if (rest.count { it == '.' } < 1) return false // «*.com» no vale
        val dot = host.indexOf('.')
        return dot > 0 && host.substring(dot + 1) == rest
    }
}

/** Informe del certificado TLS de un dominio. */
data class TlsReport(val host: String, val cert: CertInfo, val daysLeft: Long, val nameOk: Boolean, val trusted: Boolean, val trustError: String?, val chainSize: Int) {
    val expired get() = daysLeft < 0

    fun findings(now: Long): List<Finding> {
        val out = ArrayList<Finding>()
        out += when {
            now < cert.notBefore -> Finding("Certificado aún no válido", "Empieza a valer más adelante.", Severity.HIGH, true, "Revisa la fecha y hora del servidor y del teléfono.")
            expired -> Finding("Certificado caducado", "Caducó hace ${-daysLeft} días.", Severity.HIGH, true, "El responsable del sitio debe renovarlo. No introduzcas datos en él.")
            daysLeft <= 14 -> Finding("Caduca pronto", "Quedan $daysLeft días.", Severity.MEDIUM, true, "Si el sitio es tuyo, renueva el certificado.")
            else -> Finding("Vigente", "Quedan $daysLeft días.", Severity.INFO, true)
        }
        if (!nameOk) out += Finding("El nombre no coincide", "El certificado no es para «$host».", Severity.HIGH, true, "Puede ser un error de configuración o una suplantación.")
        out += if (trusted) Finding("De confianza para el sistema", "La cadena llega a una autoridad reconocida.", Severity.INFO, true)
        else Finding("No es de confianza para el sistema", trustError ?: "La cadena no llega a una autoridad reconocida (o es autofirmado).", Severity.HIGH, true, "No introduzcas contraseñas en ese sitio salvo que sea un equipo tuyo con certificado propio.")
        return out
    }

    companion object {
        fun of(host: String, raw: TlsRaw, now: Long): TlsReport? {
            val leaf = raw.chain.firstOrNull()?.let(X509::parse) ?: return null
            val days = floorDiv(leaf.notAfter - now, 86_400_000L)
            return TlsReport(host, leaf, days, X509.matches(host, leaf), raw.trusted, raw.trustError, raw.chain.size)
        }

        private fun floorDiv(a: Long, b: Long): Long { val q = a / b; return if (a % b != 0L && (a < 0) != (b < 0)) q - 1 else q }
    }
}

/** Fecha y hora local legibles de unos milisegundos. */
internal fun formatMillis(ms: Long): String {
    val t = Time.local(ms)
    return "${Format.date(t.date.toString())} ${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}

// ───────────────────────────── Bonjour ─────────────────────────────

object Bonjour {
    /** Tipos que se buscan (deben estar también en NSBonjourServices del Info.plist). */
    internal val TYPES: List<Pair<String, String>> = listOf(
        "_http._tcp" to "Web (paneles de equipos)",
        "_https._tcp" to "Web cifrada",
        "_airplay._tcp" to "AirPlay",
        "_raop._tcp" to "Altavoces AirPlay",
        "_googlecast._tcp" to "Chromecast",
        "_ipp._tcp" to "Impresora",
        "_ipps._tcp" to "Impresora (cifrada)",
        "_printer._tcp" to "Impresora (LPD)",
        "_pdl-datastream._tcp" to "Impresora (directa)",
        "_scanner._tcp" to "Escáner",
        "_smb._tcp" to "Carpetas compartidas (SMB)",
        "_afpovertcp._tcp" to "Carpetas compartidas (AFP)",
        "_ssh._tcp" to "SSH",
        "_sftp-ssh._tcp" to "SFTP",
        "_rfb._tcp" to "Pantalla remota (VNC)",
        "_hap._tcp" to "Accesorio HomeKit",
        "_homekit._tcp" to "HomeKit",
        "_companion-link._tcp" to "Dispositivo Apple",
        "_spotify-connect._tcp" to "Spotify Connect",
        "_daap._tcp" to "Biblioteca de música",
    )

    fun label(type: String): String = TYPES.firstOrNull { type.trimEnd('.').removeSuffix(".local").startsWith(it.first) }?.second ?: type
}

// ───────────────────────────── Historial de informes ─────────────────────────────

/** Informe guardado en el iPhone (solo en local). El texto no lleva IP completas ni datos personales innecesarios. */
@Serializable
data class CyberSaved(
    val id: String, val at: Long, val kind: String, val target: String, val severity: String, val text: String,
    /** Informe en Markdown (desde esta versión; los guardados antes lo tienen vacío y se convierte [text]). */
    val markdown: String = "",
) {
    /** Markdown para exportar: el guardado o, en informes antiguos, el texto plano dentro de un bloque. */
    fun exportMarkdown(): String = markdown.ifBlank {
        "# CyberLab · $kind\n\n```\n" + text.replace("```", "'''") + "\n```\n"
    }
}

object CyberHistory {
    /** Como Android (`CyberStore.MAX_REPORTS`): hasta 200 y nunca se borran solos los antiguos. */
    internal const val MAX = 200

    /** @return false si ya hay [MAX] informes: no se guarda y no se borra ninguno por su cuenta. */
    fun add(store: Store, kind: String, target: String, findings: List<Finding>, notes: List<String> = emptyList()): Boolean {
        if (store.data.value.cyberReports.size >= MAX) return false
        val now = Store.now()
        val max = findings.maxByOrNull { it.severity.rank }?.severity ?: Severity.INFO
        val text = CyberReport.plain(kind, target, findings, notes)
        val md = CyberReport.markdown(kind, target, findings, notes, now)
        val item = CyberSaved(now.toString(36) + kotlin.random.Random.nextInt(0, 1 shl 20).toString(36), now, kind, target, max.label, text, md)
        var saved = false
        store.update { d -> if (d.cyberReports.size >= MAX) d else { saved = true; d.copy(cyberReports = listOf(item) + d.cyberReports) } }
        return saved
    }

    /** Mensaje para la pantalla tras intentar guardar. */
    fun savedMessage(ok: Boolean): String =
        if (ok) "Informe guardado en este iPhone." else "Ya hay $MAX informes guardados. Borra alguno en «Informes» para guardar más."

    /** Comparte el informe como archivo .md. */
    fun exportMarkdown(r: CyberSaved) = BackupFiles.share(CyberReport.fileName(r.kind, r.at), r.exportMarkdown())

    fun delete(store: Store, id: String) = store.update { d -> d.copy(cyberReports = d.cyberReports.filterNot { it.id == id }) }
}

/** IP pública: se pregunta a un servicio público sin clave (ve tu IP, como cualquier web que visitas). */
object PublicIp {
    internal const val SERVICE = "https://api.ipify.org"
    fun parse(text: String?): String? = text?.trim()?.takeIf { IpLiteral.parseV4(it) != null || IpLiteral.parseV6(it) != null }
}
