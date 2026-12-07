package com.allthis.core.cyberlab

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

enum class StepState(val label: String) { OK("Correcto"), FAIL("Falla"), SKIPPED("No comprobado") }

data class DiagStep(val name: String, val state: StepState, val detail: String, val advice: String = "")

/** Pasos del diagnóstico. Cada comprobación es inyectable (las pruebas no usan la red). */
interface DiagChecks {
    /** ¿Hay una red activa con Internet según Android? Detalle legible. */
    suspend fun network(): Pair<Boolean, String>
    suspend fun gateway(): Pair<Boolean, String>
    suspend fun dns(host: String): Pair<Boolean, String>
    suspend fun https(host: String): Pair<Boolean, String>
}

object ConnectionDiagnosis {
    /** «hay red» → «hay puerta de enlace» → «DNS resuelve» → «HTTPS a un host elegido». Se para en el primer fallo. */
    suspend fun run(checks: DiagChecks, host: String): List<DiagStep> {
        val steps = listOf<Triple<String, suspend () -> Pair<Boolean, String>, String>>(
            Triple("Hay red", { checks.network() }, "Activa la Wi-Fi o los datos móviles y desactiva el modo avión."),
            Triple("Responde la puerta de enlace (router)", { checks.gateway() }, "Acércate al router o reinícialo. Si usas datos móviles, este paso puede no aplicar."),
            Triple("El DNS resuelve «$host»", { checks.dns(host) }, "Prueba otro DNS (p. ej. el «DNS privado» de Android) o reinicia el router."),
            Triple("Conexión HTTPS con «$host»", { checks.https(host) }, "Puede ser un portal cautivo (Wi-Fi de hotel), un cortafuegos o que el servidor esté caído."),
        )
        val out = ArrayList<DiagStep>()
        var failed = false
        for ((name, check, advice) in steps) {
            if (failed) { out += DiagStep(name, StepState.SKIPPED, "No se comprueba porque falló un paso anterior."); continue }
            val (ok, detail) = runCatching { check() }.getOrElse { false to "Error inesperado." }
            out += DiagStep(name, if (ok) StepState.OK else StepState.FAIL, detail, if (ok) "" else advice)
            if (!ok) failed = true
        }
        return out
    }

    fun findings(steps: List<DiagStep>): List<Finding> = steps.filter { it.state != StepState.SKIPPED }.map {
        Finding(it.name + ": " + it.state.label.lowercase(), it.detail, if (it.state == StepState.OK) Severity.INFO else Severity.MEDIUM, true, it.advice)
    }
}

data class DnsResult(val host: String, val v4: List<String>, val v6: List<String>, val millis: Long, val error: String?)

fun interface Resolver { fun resolve(host: String): List<InetAddress> }

object Dns {
    /** Resolución con el DNS del sistema (A y AAAA), midiendo el tiempo. */
    suspend fun lookup(host: String, resolver: Resolver = Resolver { InetAddress.getAllByName(it).toList() }): DnsResult = runInterruptible(Dispatchers.IO) {
        val h = CertInspector.normalizeHost(host) ?: return@runInterruptible DnsResult(host, emptyList(), emptyList(), 0, "Nombre no válido.")
        val start = System.nanoTime()
        try {
            val all = resolver.resolve(h)
            val ms = (System.nanoTime() - start) / 1_000_000
            DnsResult(h, all.filterIsInstance<Inet4Address>().map { it.hostAddress }, all.filterIsInstance<Inet6Address>().map { it.hostAddress.substringBefore('%') }, ms, null)
        } catch (e: java.net.UnknownHostException) {
            DnsResult(h, emptyList(), emptyList(), (System.nanoTime() - start) / 1_000_000, "No se encontró el nombre.")
        }
    }
}

data class PingResult(val host: String, val sent: Int, val received: Int, val times: List<Double>, val method: String, val error: String? = null) {
    val avg: Double? get() = times.takeIf { it.isNotEmpty() }?.average()
    val min: Double? get() = times.minOrNull()
    val max: Double? get() = times.maxOrNull()
    val lossPercent: Int get() = if (sent == 0) 0 else ((sent - received) * 100) / sent
}

object Ping {
    const val MAX_COUNT = 10
    private val TIME = Regex("time[=<]\\s*([0-9]+(?:\\.[0-9]+)?)\\s*ms")

    /** Tiempos de cada respuesta en la salida de /system/bin/ping («time=12.3 ms»). */
    fun parseTimes(output: String): List<Double> = TIME.findAll(output).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()

    /** Destino válido para ping: IP literal o nombre de servidor (nunca opciones de la línea de órdenes). */
    fun validHost(host: String): String? {
        val t = host.trim()
        if (t.startsWith("-")) return null
        IpPolicy.parseLiteral(t)?.let { return it.hostAddress.substringBefore('%') }
        return CertInspector.normalizeHost(t)
    }

    /**
     * Ping del sistema si existe (`/system/bin/ping -c N -W 2`), con argumentos separados (sin shell). Si no está o
     * no se puede usar, se mide una conexión TCP a [tcpPort] (por defecto 443; 53 para el router).
     */
    suspend fun run(host: String, count: Int, tcpPort: Int = 443, pingBinary: String = "/system/bin/ping"): PingResult {
        val h = validHost(host) ?: return PingResult(host, 0, 0, emptyList(), "—", "Destino no válido.")
        val n = count.coerceIn(1, MAX_COUNT)
        if (java.io.File(pingBinary).canExecute()) {
            val r = runCatching { systemPing(pingBinary, h, n) }.getOrNull()
            if (r != null && (r.received > 0 || r.error == null)) return r
        }
        return tcpPing(h, n, tcpPort)
    }

    private suspend fun systemPing(bin: String, host: String, n: Int): PingResult = runInterruptible(Dispatchers.IO) {
        val p = ProcessBuilder(bin, "-c", n.toString(), "-W", "2", "-i", "0.5", host).redirectErrorStream(true).start()
        try {
            if (!p.waitFor((n * 2.5 + 3).toLong(), TimeUnit.SECONDS)) { p.destroyForcibly(); return@runInterruptible PingResult(host, n, 0, emptyList(), "ping (ICMP)", "Tiempo agotado.") }
            val out = p.inputStream.bufferedReader().readText().take(16_000)
            val times = parseTimes(out)
            PingResult(host, n, times.size, times, "ping (ICMP)", if (times.isEmpty()) "Sin respuesta" else null)
        } finally {
            p.destroy()
        }
    }

    suspend fun tcpPing(host: String, n: Int, port: Int, timeoutMs: Int = 2_000): PingResult = runInterruptible(Dispatchers.IO) {
        val addr = runCatching { InetAddress.getByName(host) }.getOrElse { return@runInterruptible PingResult(host, n, 0, emptyList(), "TCP $port", "No se encontró el servidor.") }
        val times = ArrayList<Double>()
        repeat(n) {
            val start = System.nanoTime()
            try {
                Socket().use { it.connect(InetSocketAddress(addr, port), timeoutMs) }
                times += (System.nanoTime() - start) / 1_000_000.0
            } catch (e: java.net.ConnectException) {
                // Rechazada = el equipo respondió (RST): vale como tiempo de ida y vuelta.
                if (e.message?.contains("refused", true) == true) times += (System.nanoTime() - start) / 1_000_000.0
            } catch (_: java.io.IOException) {
            }
            Thread.sleep(200)
        }
        PingResult(host, n, times.size, times, "TCP $port", if (times.isEmpty()) "Sin respuesta" else null)
    }
}
