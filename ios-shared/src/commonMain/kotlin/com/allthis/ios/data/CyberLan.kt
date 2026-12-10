package com.allthis.ios.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

// =====================================================================================================
// CyberLab · Mi Wi-Fi (plan completo, 10-dic): ping y traceroute ICMP (socket SOCK_DGRAM, sin root ni permisos de pago, como
// SimplePing de Apple), inventario de los aparatos de la Wi-Fi propia (Bonjour + barrido suave de la /24 privada, como Android)
// y Wake-on-LAN. Uso defensivo: el barrido solo va a la /24 privada de la Wi-Fi actual y solo tras marcar «Es mi red».
// No se captura tráfico, no se prueban contraseñas, no se explota nada.
// =====================================================================================================

enum class IcmpKind(val label: String) {
    REPLY("Respuesta"), TTL_EXCEEDED("Salto"), UNREACHABLE("Inalcanzable"), TIMEOUT("Sin respuesta"), ERROR("Error"),
}

/** Resultado de un eco ICMP: quién contestó ([from]) y en cuánto. */
data class IcmpOutcome(val kind: IcmpKind, val from: String? = null, val ms: Long? = null, val error: String? = null)

/**
 * Red de bajo nivel del teléfono para CyberLab. En el iPhone usa sockets BSD sin permisos especiales; en el ordenador es un
 * doble determinista que fijan las pruebas. Las respuestas llegan en el hilo principal.
 */
expect object NetLab {
    /** Un eco ICMP por IPv4 a [host] (nombre o IP) con [ttl] saltos, identificador [ident] y número [seq]. */
    fun echo(host: String, ttl: Int, ident: Int, seq: Int, timeoutMs: Int, onResult: (IcmpOutcome) -> Unit)
    /** Nombre de una IP por DNS inverso (el router suele darlo en casa); null si no tiene. */
    fun reverseName(ip: String, onResult: (String?) -> Unit)
    /** Envía un datagrama UDP; [broadcast] activa SO_BROADCAST. Devuelve null si se envió o el motivo. */
    fun udpSend(ip: String, port: Int, data: ByteArray, broadcast: Boolean, onResult: (String?) -> Unit)
}

suspend fun NetLab.echoAwait(host: String, ttl: Int, ident: Int, seq: Int, timeoutMs: Int): IcmpOutcome =
    suspendCancellableCoroutine { c -> echo(host, ttl, ident, seq, timeoutMs) { if (c.isActive) c.resumeWith(Result.success(it)) } }

suspend fun NetLab.reverseAwait(ip: String): String? =
    suspendCancellableCoroutine { c -> reverseName(ip) { if (c.isActive) c.resumeWith(Result.success(it)) } }

suspend fun NetLab.udpAwait(ip: String, port: Int, data: ByteArray, broadcast: Boolean): String? =
    suspendCancellableCoroutine { c -> udpSend(ip, port, data, broadcast) { if (c.isActive) c.resumeWith(Result.success(it)) } }

// ───────────────────────────── Paquetes ICMP ─────────────────────────────

object Icmp {
    internal const val ECHO_REPLY = 0
    internal const val UNREACH = 3
    internal const val ECHO = 8
    internal const val TIME_EXCEEDED = 11

    /** Suma de comprobación de Internet (RFC 1071). */
    fun checksum(b: ByteArray): Int {
        var sum = 0L
        var i = 0
        while (i + 1 < b.size) { sum += ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255); i += 2 }
        if (i < b.size) sum += (b[i].toInt() and 255) shl 8
        while (sum ushr 16 != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    /** Petición de eco: tipo 8, código 0, identificador, número y [payload] bytes de relleno («AllThis…»). */
    fun echoRequest(ident: Int, seq: Int, payload: Int = 32): ByteArray {
        val fill = "AllThis CyberLab ".encodeToByteArray()
        val p = ByteArray(8 + payload) { i -> if (i < 8) 0 else fill[(i - 8) % fill.size] }
        p[0] = ECHO.toByte()
        p[4] = (ident ushr 8).toByte(); p[5] = ident.toByte()
        p[6] = (seq ushr 8).toByte(); p[7] = seq.toByte()
        val c = checksum(p)
        p[2] = (c ushr 8).toByte(); p[3] = c.toByte()
        return p
    }

    sealed interface Parsed {
        data class Echo(val ident: Int, val seq: Int) : Parsed
        data class Exceeded(val ident: Int, val seq: Int) : Parsed
        data class Unreachable(val code: Int, val ident: Int, val seq: Int) : Parsed
        data class Other(val type: Int) : Parsed
    }

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 255) shl 8) or (b[at + 1].toInt() and 255)

    /** Longitud de la cabecera IPv4 si [b] empieza por una (el núcleo de Darwin la incluye al leer); si no, 0. */
    private fun ipHeader(b: ByteArray, at: Int): Int {
        if (b.size - at < 20) return 0
        val v = b[at].toInt() and 255
        if (v ushr 4 != 4) return 0
        val ihl = (v and 15) * 4
        return if (ihl in 20..60 && b.size - at >= ihl + 8) ihl else 0
    }

    /** Lee una respuesta ICMP (con o sin la cabecera IP delante). En «salto» e «inalcanzable», el eco original va dentro. */
    fun parse(b: ByteArray): Parsed? {
        val off = ipHeader(b, 0)
        if (b.size - off < 8) return null
        val type = b[off].toInt() and 255
        return when (type) {
            ECHO_REPLY -> Parsed.Echo(u16(b, off + 4), u16(b, off + 6))
            TIME_EXCEEDED, UNREACH -> {
                val inner = off + 8
                val ihl = ipHeader(b, inner).takeIf { it > 0 } ?: return Parsed.Other(type)
                val ic = inner + ihl
                if (b.size - ic < 8 || (b[ic].toInt() and 255) != ECHO) return Parsed.Other(type)
                if (type == TIME_EXCEEDED) Parsed.Exceeded(u16(b, ic + 4), u16(b, ic + 6))
                else Parsed.Unreachable(b[off + 1].toInt() and 255, u16(b, ic + 4), u16(b, ic + 6))
            }
            else -> Parsed.Other(type)
        }
    }

    /** ¿Es la respuesta a NUESTRO eco ([ident], [seq])? Así se ignoran otros pings del sistema. */
    fun kindFor(p: Parsed?, ident: Int, seq: Int): IcmpKind? = when (p) {
        is Parsed.Echo -> IcmpKind.REPLY.takeIf { p.ident == ident && p.seq == seq }
        is Parsed.Exceeded -> IcmpKind.TTL_EXCEEDED.takeIf { p.ident == ident && p.seq == seq }
        is Parsed.Unreachable -> IcmpKind.UNREACHABLE.takeIf { p.ident == ident && p.seq == seq }
        else -> null
    }
}

// ───────────────────────────── Ping y traceroute ─────────────────────────────

object Ping {
    internal const val COUNT = 4
    internal const val TIMEOUT_MS = 2000
    internal const val INTERVAL_MS = 1000L

    /** IPv4 o nombre; IPv6 todavía no (el ping de AllThis es solo IPv4). */
    fun target(text: String): Pair<String?, String?> {
        val hp = HostInput.parse(text) ?: return null to "Escribe un nombre (ejemplo.com) o una IP (192.168.1.1)."
        if (':' in hp.host) return null to "Por ahora el ping y el traceroute son solo IPv4."
        return hp.host to null
    }

    suspend fun run(count: Int = COUNT, echo: suspend (Int) -> IcmpOutcome, onEach: (IcmpOutcome) -> Unit = {}): List<IcmpOutcome> {
        val out = ArrayList<IcmpOutcome>()
        for (seq in 1..count) {
            if (seq > 1) delay(INTERVAL_MS)
            val o = echo(seq)
            out += o; onEach(o)
            if (o.kind == IcmpKind.ERROR) break
        }
        return out
    }

    /** «4 enviados · 3 recibidos · 25 % perdidos · mín. 12 ms · media 15 ms · máx. 20 ms». */
    fun summary(results: List<IcmpOutcome>): String {
        val sent = results.size
        val ok = results.filter { it.kind == IcmpKind.REPLY }
        val lost = if (sent == 0) 0 else (sent - ok.size) * 100 / sent
        val base = "$sent enviados · ${ok.size} recibidos · $lost % perdidos"
        val st = Latency.stats(ok.map { it.ms })
        return if (st == null) base else "$base · mín. ${st.min} ms · media ${st.avg} ms · máx. ${st.max} ms"
    }
}

data class Hop(val ttl: Int, val kind: IcmpKind, val ip: String?, val ms: Long?, val name: String? = null)

object Traceroute {
    internal const val MAX_HOPS = 30
    internal const val TIMEOUT_MS = 2000
    /** Si tantos saltos seguidos no contestan, se para (muchos routers no responden y el resto sería esperar). */
    internal const val SILENT_STOP = 6

    suspend fun run(maxHops: Int = MAX_HOPS, probe: suspend (Int) -> IcmpOutcome, onHop: (Hop) -> Unit = {}): List<Hop> {
        val hops = ArrayList<Hop>()
        var silent = 0
        for (ttl in 1..maxHops) {
            val o = probe(ttl)
            val h = Hop(ttl, o.kind, o.from, o.ms)
            hops += h; onHop(h)
            if (o.kind == IcmpKind.REPLY || o.kind == IcmpKind.UNREACHABLE || o.kind == IcmpKind.ERROR) break
            silent = if (o.kind == IcmpKind.TIMEOUT) silent + 1 else 0
            if (silent >= SILENT_STOP) break
        }
        return hops
    }

    fun line(h: Hop): String = when (h.kind) {
        IcmpKind.TIMEOUT -> "${h.ttl}  *  (no contesta)"
        IcmpKind.ERROR -> "${h.ttl}  error"
        else -> "${h.ttl}  ${h.name?.let { "$it (${h.ip})" } ?: h.ip ?: "?"}  ${h.ms?.let { "$it ms" } ?: ""}".trimEnd() +
            if (h.kind == IcmpKind.REPLY) "  ← destino" else if (h.kind == IcmpKind.UNREACHABLE) "  (inalcanzable)" else ""
    }

    fun reached(hops: List<Hop>): Boolean = hops.lastOrNull()?.kind == IcmpKind.REPLY
}

// ───────────────────────────── Inventario de la Wi-Fi propia ─────────────────────────────

/** Un aparato visto en la Wi-Fi propia. Se guarda solo en este iPhone (y en su copia). iOS no da la MAC de otros equipos. */
@Serializable
data class LanDevice(
    val ip: String,
    val names: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    /** Fabricante por OUI, solo si el aparato anuncia su MAC (altavoces AirPlay). Vacío si no se sabe. */
    val vendor: String = "",
    val alias: String = "",
    val firstSeen: Long = 0,
    val lastSeen: Long = 0,
) {
    val displayName: String get() = alias.ifBlank { names.firstOrNull() ?: ip }
    /** Para informes: el nombre o, si no tiene, la IP enmascarada (los informes nunca llevan la IP completa). */
    val reportName: String get() = alias.ifBlank { names.firstOrNull() ?: "sin nombre (${NetPolicy.mask(ip)})" }
    val key: String get() = names.firstOrNull()?.let { "n:" + LanInventory.normName(it) } ?: "ip:$ip"
    override fun toString() = "LanDevice(${NetPolicy.mask(ip)}, names=${names.size})"
}

/** Último inventario de la Wi-Fi propia (uno solo). */
@Serializable
data class CyberInventory(val subnet: String = "", val at: Long = 0, val devices: List<LanDevice> = emptyList())

/** Plan del barrido: la /24 (o menor) de la Wi-Fi actual, sin la dirección de red, la de difusión ni la del iPhone. */
data class LanPlan(val subnet: String, val network: Int, val prefix: Int, val own: String, val hosts: List<String>, val narrowed: Boolean) {
    fun contains(ip: String): Boolean = Subnet.contains(SubnetCalc.v4(network), prefix, ip)
}

data class LanProbe(val ip: String, val alive: Boolean, val via: String? = null, val ms: Long? = null)

data class InventoryDiff(val added: List<LanDevice>, val gone: List<LanDevice>, val kept: List<LanDevice>)

object LanInventory {
    internal const val MIN_PREFIX = 24
    internal const val CONCURRENCY = 16
    internal const val TIMEOUT_MS = 400
    /** Cuánto se escucha Bonjour como mínimo (las pruebas lo bajan a 0). */
    internal var bonjourMs = 10_000L
    /** Puertos del toque suave: web, web cifrada y el de servicio de iPhone/iPad (62078). Un «rechazado» también prueba que hay equipo. */
    internal val touchPorts = listOf(80, 443, 62078)
    /** Tipos Bonjour del inventario: los de siempre y ADB (todos están en NSBonjourServices). */
    val bonjourTypes: List<String> get() = Bonjour.TYPES.map { it.first } + listOf("_adb._tcp", "_adb-tls-connect._tcp")

    fun normName(n: String) = n.trim().lowercase().removeSuffix(".").removeSuffix(".local")

    /** Igual que `SweepPlan.build` de Android: solo la Wi-Fi (en0) con IPv4 privada; redes mayores se limitan a la /24 del iPhone. */
    fun plan(ifaces: List<NetInterface>): Pair<LanPlan?, String?> {
        val w = ifaces.firstOrNull { it.name == "en0" && !it.v6 && it.prefix != null }
            ?: return null to "No estás conectado a una Wi-Fi (o iOS no da su dirección). El inventario solo se hace en tu Wi-Fi."
        val own = IpLiteral.parseV4(w.address) ?: return null to "No hay una IPv4 en la Wi-Fi actual."
        val cls = NetPolicy.classifyV4(own)
        if (cls != AddrClass.PRIVATE) return null to "La IP del iPhone no es de una red privada (${cls.label}). Solo se analiza la red de casa o de la oficina."
        val prefix = w.prefix!!
        if (prefix !in 0..32) return null to "Prefijo de red no válido."
        val eff = maxOf(prefix, MIN_PREFIX)
        val net = own and SubnetCalc.maskOf(eff)
        val count = 1L shl (32 - eff)
        val hosts = ArrayList<String>()
        for (i in 0 until count) {
            val v = net + i.toInt()
            if (eff <= 30 && (i == 0L || i == count - 1)) continue
            if (v == own) continue
            hosts += SubnetCalc.v4(v)
        }
        return LanPlan("${SubnetCalc.v4(net)}/$eff", net, eff, SubnetCalc.v4(own), hosts, narrowed = eff != prefix) to null
    }

    /** Toque suave a una IP: un eco ICMP y, si no contesta, un intento TCP a 80, 443 y 62078. Nunca se envía nada más. */
    suspend fun probe(
        ip: String,
        echo: suspend (String) -> IcmpOutcome,
        tcp: suspend (String, Int) -> TcpOutcome,
    ): LanProbe {
        val e = echo(ip)
        if (e.kind == IcmpKind.REPLY) return LanProbe(ip, true, "ping", e.ms)
        for (p in touchPorts) {
            val o = tcp(ip, p)
            if (o.ok) return LanProbe(ip, true, "TCP $p", o.ms)
            if (o.refused) return LanProbe(ip, true, "TCP $p rechazado", o.ms)
        }
        return LanProbe(ip, false)
    }

    /** Barrido de la subred del plan, [CONCURRENCY] a la vez y cancelable. Solo IP privadas dentro del plan (defensa en profundidad). */
    suspend fun sweep(plan: LanPlan, prober: suspend (String) -> LanProbe, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<LanProbe> = coroutineScope {
        val hosts = plan.hosts.filter { plan.contains(it) && NetPolicy.classify(it) == AddrClass.PRIVATE }.take(256)
        val gate = Semaphore(CONCURRENCY)
        var done = 0
        hosts.map { ip ->
            async {
                gate.withPermit { prober(ip) }.also { done++; onProgress(done, hosts.size) }
            }
        }.map { it.await() }.filter { it.alive }
    }

    /** Dirección de un servicio Bonjour a partir de su `sockaddr` (Darwin: byte 1 = familia; 2 = IPv4, 30 = IPv6). */
    fun sockaddrIp(b: ByteArray): String? {
        if (b.size < 8) return null
        return when (b[1].toInt() and 255) {
            2 -> SubnetCalc.v4(((b[4].toInt() and 255) shl 24) or ((b[5].toInt() and 255) shl 16) or ((b[6].toInt() and 255) shl 8) or (b[7].toInt() and 255))
            30 -> if (b.size >= 24) SubnetCalc.formatV6(b.copyOfRange(8, 24)) else null
            else -> null
        }
    }

    /** Nombre para enseñar de un servicio: sin la MAC de delante de los AirPlay («AABBCCDDEEFF@Salón» → «Salón»). */
    fun serviceName(s: BonjourService): String = if (Oui.macFromRaopName(s.name) != null) s.name.substringAfter('@') else s.name

    /**
     * Une el barrido, los anuncios Bonjour (solo los de IP dentro de la subred) y los nombres del DNS inverso, ordenado por IP.
     */
    fun merge(plan: LanPlan, alive: List<LanProbe>, bonjour: List<BonjourService>, rdns: Map<String, String>, now: Long): List<LanDevice> {
        val byIp = LinkedHashMap<String, Triple<MutableList<String>, MutableList<String>, MutableList<String>>>()
        fun slot(ip: String) = byIp.getOrPut(ip) { Triple(mutableListOf(), mutableListOf(), mutableListOf()) }
        alive.filter { plan.contains(it.ip) }.forEach { slot(it.ip) }
        bonjour.forEach { s ->
            val ip = s.ip ?: return@forEach
            if (!plan.contains(ip)) return@forEach
            val (names, services, vendors) = slot(ip)
            val n = serviceName(s).trim()
            if (n.isNotEmpty() && names.none { it.equals(n, true) }) names += n
            val label = if (s.type.startsWith("_adb")) "Depuración ADB" else Bonjour.label(s.type)
            if (label !in services) services += label
            Oui.macFromRaopName(s.name)?.let { mac -> Oui.vendor(mac).let { v -> if (v !in vendors) vendors += v } }
        }
        rdns.forEach { (ip, name) ->
            val slot = byIp[ip] ?: return@forEach
            val n = name.trim().removeSuffix(".")
            if (n.isNotBlank() && n != ip && slot.first.none { it.equals(n, true) }) slot.first += n
        }
        return byIp.map { (ip, v) -> LanDevice(ip, v.first.toList(), v.second.sorted(), v.third.firstOrNull().orEmpty(), "", now, now) }
            .sortedBy { (IpLiteral.parseV4(it.ip)?.toLong() ?: Long.MAX_VALUE) and 0xFFFFFFFFL }
    }

    /** Como Android: «nuevo», «ya no visto» y los que siguen (conservan alias y primera vez). Por nombre y, si no, por IP. */
    fun diff(previous: List<LanDevice>, current: List<LanDevice>): InventoryDiff {
        val left = previous.toMutableList()
        val added = ArrayList<LanDevice>(); val kept = ArrayList<LanDevice>(); val pending = ArrayList<LanDevice>()
        for (c in current) {
            val m = if (c.names.isNotEmpty()) left.firstOrNull { p -> p.names.any { pn -> c.names.any { normName(it) == normName(pn) } } } else null
            if (m != null) { left.remove(m); kept += c.copy(alias = m.alias, vendor = c.vendor.ifBlank { m.vendor }, firstSeen = m.firstSeen.takeIf { it > 0 } ?: c.firstSeen) }
            else pending += c
        }
        for (c in pending) {
            val m = left.firstOrNull { it.ip == c.ip && (it.names.isEmpty() || c.names.isEmpty()) }
            if (m != null) { left.remove(m); kept += c.copy(alias = m.alias, names = (c.names + m.names).distinct(), vendor = c.vendor.ifBlank { m.vendor }, firstSeen = m.firstSeen.takeIf { it > 0 } ?: c.firstSeen) }
            else added += c
        }
        return InventoryDiff(added, left.toList(), kept)
    }

    fun findings(d: InventoryDiff, firstRun: Boolean): List<Finding> {
        val out = ArrayList<Finding>()
        out += Finding("${d.added.size + d.kept.size} aparatos vistos", "Los que están apagados o no responden no aparecen.", Severity.INFO, true)
        if (!firstRun) {
            d.added.forEach { out += Finding("Aparato nuevo: ${it.reportName}", "No estaba en el inventario anterior." + if (it.services.isEmpty()) "" else " Servicios: ${it.services.joinToString()}.", Severity.LOW, true, "Comprueba que lo reconoces. Si no, cambia la contraseña de la Wi-Fi.") }
            d.gone.forEach { out += Finding("Ya no visto: ${it.reportName}", "Estaba en el inventario anterior y ahora no responde.", Severity.INFO, true) }
        }
        (d.added + d.kept).filter { "Depuración ADB" in it.services }.forEach {
            out += Finding("Depuración ADB anunciada en ${it.reportName}", "El aparato anuncia ADB por la red (indicio por Bonjour).", Severity.MEDIUM, false, "Desactiva la depuración por red cuando no la uses.")
        }
        return out
    }

    /** Guarda el inventario nuevo conservando alias y primera vez; los «ya no vistos» se quedan (con su última vez) para no perder alias. */
    fun save(store: Store, subnet: String, diff: InventoryDiff, now: Long) {
        val keepGone = diff.gone
        store.update { d -> d.copy(cyberInventory = CyberInventory(subnet, now, (diff.kept + diff.added + keepGone).sortedBy { (IpLiteral.parseV4(it.ip)?.toLong() ?: Long.MAX_VALUE) and 0xFFFFFFFFL })) }
    }

    fun setAlias(store: Store, device: LanDevice, alias: String) = store.update { d ->
        d.copy(cyberInventory = d.cyberInventory.copy(devices = d.cyberInventory.devices.map { if (it.key == device.key && it.ip == device.ip) it.copy(alias = alias.trim().take(40)) else it }))
    }

    /** Lo que el aparato ya no visto lleva sin aparecer, para la lista. */
    fun seenText(dev: LanDevice, inventoryAt: Long): String = if (dev.lastSeen < inventoryAt) "No visto en el último análisis (última vez: ${formatMillis(dev.lastSeen)})" else "Visto ahora"

    /** Nombres del DNS inverso de las IP vivas: como mucho [CONCURRENCY] a la vez y 1,5 s cada una. */
    suspend fun reverseNames(ips: List<String>, lookup: suspend (String) -> String?): Map<String, String> = coroutineScope {
        val gate = Semaphore(CONCURRENCY)
        ips.map { ip -> async { gate.withPermit { ip to withTimeoutOrNull(1500) { lookup(ip) } } } }.mapNotNull { a -> a.await().let { (ip, n) -> n?.let { ip to it } } }.toMap()
    }
}

// ───────────────────────────── Envío de Wake-on-LAN ─────────────────────────────

object WolSender {
    /**
     * Envía el paquete mágico a la IP del equipo (si se da, privada) y a la difusión de la Wi-Fi. Devuelve una línea por intento.
     * Sin el permiso de multidifusión de Apple, iOS suele rechazar la difusión: entonces solo sirve el envío directo a la IP.
     */
    suspend fun send(mac: ByteArray, ip: String?, ifaces: List<NetInterface>, udp: suspend (String, Int, ByteArray, Boolean) -> String?): List<String> {
        val packet = WakeOnLan.magicPacket(mac)
        val out = ArrayList<String>()
        if (!ip.isNullOrBlank()) {
            val t = NetPolicy.portTarget(ip)
            if (t is NetPolicy.Target.Allowed && ':' !in t.ip) {
                val err = udp(t.ip, WakeOnLan.PORT, packet, false)
                out += if (err == null) "Enviado directo a ${t.ip} (puerto ${WakeOnLan.PORT})." else "Directo a ${t.ip}: $err"
            } else out += "La IP del equipo debe ser IPv4 privada de tu red: no se usa."
        }
        val bc = WakeOnLan.broadcast(ifaces)
        if (bc == null) out += "Sin Wi-Fi IPv4 privada: no hay difusión a la que enviar."
        else {
            val err = udp(bc, WakeOnLan.PORT, packet, true)
            out += if (err == null) "Enviado a la difusión de tu Wi-Fi ($bc)." else "Difusión ($bc): $err iOS no deja difundir sin un permiso especial de Apple; usa la IP del equipo."
        }
        return out
    }
}
