package com.allthis.core.cyberlab

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException

enum class PortState(val label: String) { OPEN("Abierto"), CLOSED("Cerrado"), FILTERED("Sin respuesta"), ERROR("Error") }

data class PortResult(val port: Int, val state: PortState, val latencyMs: Long? = null, val banner: String? = null)

/** Una conexión TCP a un puerto. Inyectable para las pruebas. */
fun interface PortProbe {
    suspend fun probe(address: InetAddress, port: Int, timeoutMs: Int, bannerWaitMs: Int): PortResult
}

/**
 * Conexión TCP normal (el «saludo» completo de TCP, como cualquier app) con tiempo límite. Nunca envía datos:
 * como mucho lee lo que el servicio mande solo en [bannerWaitMs] (128 bytes). Después cierra.
 */
object TcpConnectProbe : PortProbe {
    override suspend fun probe(address: InetAddress, port: Int, timeoutMs: Int, bannerWaitMs: Int): PortResult = runInterruptible(Dispatchers.IO) {
        val start = System.nanoTime()
        Socket().use { s ->
            try {
                s.connect(InetSocketAddress(address, port), timeoutMs)
                val ms = (System.nanoTime() - start) / 1_000_000
                val banner = if (bannerWaitMs > 0) runCatching {
                    s.soTimeout = bannerWaitMs
                    val buf = ByteArray(128)
                    val n = s.getInputStream().read(buf)
                    if (n > 0) Banner.clean(buf.copyOf(n)) else null
                }.getOrNull() else null
                PortResult(port, PortState.OPEN, ms, banner)
            } catch (e: SocketTimeoutException) {
                PortResult(port, PortState.FILTERED)
            } catch (e: ConnectException) {
                PortResult(port, PortState.CLOSED, (System.nanoTime() - start) / 1_000_000)
            } catch (e: NoRouteToHostException) {
                PortResult(port, PortState.ERROR)
            } catch (e: java.io.IOException) {
                PortResult(port, PortState.ERROR)
            }
        }
    }
}

object Banner {
    /** Solo texto imprimible, en una línea y como mucho 80 caracteres. */
    fun clean(bytes: ByteArray): String? {
        val s = buildString { bytes.forEach { b -> val c = b.toInt() and 255; append(if (c in 32..126) c.toChar() else ' ') } }
            .replace(Regex("\\s+"), " ").trim()
        return s.take(80).ifEmpty { null }
    }
}

data class ScanConfig(
    val timeoutMs: Int = 800,
    val concurrency: Int = 32,
    val bannerWaitMs: Int = 400,
) {
    init { require(timeoutMs in 100..5_000 && concurrency in 1..MAX_CONCURRENCY && bannerWaitMs in 0..2_000) }
    companion object { const val MAX_CONCURRENCY = 32 }
}

sealed interface ScanOutcome {
    data class Done(val target: String, val results: List<PortResult>) : ScanOutcome {
        val open get() = results.filter { it.state == PortState.OPEN }
    }
    data class Rejected(val reason: String) : ScanOutcome
}

/**
 * Comprueba puertos TCP de UN equipo de la red local (IP privada). Como mucho [PortSpec.MAX_PORTS] puertos y
 * [ScanConfig.MAX_CONCURRENCY] conexiones a la vez; cancelable. Sin explotación ni pruebas de contraseñas.
 */
class PortScanner(private val config: ScanConfig = ScanConfig(), private val probe: PortProbe = TcpConnectProbe) {
    suspend fun scan(target: String, ports: List<Int>, onProgress: (Int, Int) -> Unit = { _, _ -> }): ScanOutcome =
        scanInternal(target, ports, allowLoopback = false, onProgress)

    /** [allowLoopback] solo para pruebas (ServerSocket en 127.0.0.1); la app usa siempre [scan]. */
    internal suspend fun scanInternal(target: String, ports: List<Int>, allowLoopback: Boolean, onProgress: (Int, Int) -> Unit = { _, _ -> }): ScanOutcome {
        val addr = when (val c = IpPolicy.checkTarget(target, allowLoopback)) {
            is TargetCheck.Rejected -> return ScanOutcome.Rejected(c.reason)
            is TargetCheck.Allowed -> c.address
        }
        val list = ports.distinct().sorted()
        if (list.isEmpty()) return ScanOutcome.Rejected("No hay puertos que comprobar.")
        if (list.size > PortSpec.MAX_PORTS) return ScanOutcome.Rejected("Como mucho ${PortSpec.MAX_PORTS} puertos por análisis.")
        if (list.any { it !in 1..65535 }) return ScanOutcome.Rejected("Puerto fuera de rango (1–65535).")
        val results = Bounded.map(list, config.concurrency, onProgress) { p -> probe.probe(addr, p, config.timeoutMs, config.bannerWaitMs) }
        return ScanOutcome.Done(target.trim(), results)
    }

    companion object {
        /** Hallazgos para el informe: el puerto abierto es confirmado; el servicio que hay detrás es un indicio. */
        fun findings(done: ScanOutcome.Done): List<Finding> {
            val open = done.open
            if (open.isEmpty()) return listOf(Finding("Ningún puerto abierto de los comprobados", "${done.results.size} puertos comprobados.", Severity.INFO, true))
            return open.map { r ->
                val info = PortAdvice.of(r.port)
                Finding(
                    "Puerto ${r.port} abierto · probablemente ${info.service}",
                    "El puerto acepta conexiones (confirmado). El servicio es una suposición por el número de puerto" +
                        (r.banner?.let { ". El servicio se presentó solo" } ?: "") + ".",
                    info.severity, confirmed = true, recommendation = info.advice,
                )
            }
        }
    }
}

/** Resultado de sondear un equipo durante el barrido de «Mi red». */
data class HostProbe(val ip: String, val alive: Boolean, val via: String? = null, val latencyMs: Long? = null)

fun interface HostProber {
    suspend fun probe(ip: String, timeoutMs: Int): HostProbe
}

/**
 * Sondeo suave: `InetAddress.isReachable` y, si no responde, un intento TCP a 80 y 443. Un «conexión
 * rechazada» también prueba que hay un equipo (respondió). No se envía nada más.
 */
object GentleHostProber : HostProber {
    override suspend fun probe(ip: String, timeoutMs: Int): HostProbe = runInterruptible(Dispatchers.IO) {
        val addr = IpPolicy.parseLiteral(ip) ?: return@runInterruptible HostProbe(ip, false)
        val start = System.nanoTime()
        fun ms() = (System.nanoTime() - start) / 1_000_000
        if (runCatching { addr.isReachable(timeoutMs) }.getOrDefault(false)) return@runInterruptible HostProbe(ip, true, "respuesta de red", ms())
        for (port in intArrayOf(80, 443)) {
            try {
                Socket().use { it.connect(InetSocketAddress(addr, port), timeoutMs) }
                return@runInterruptible HostProbe(ip, true, "TCP $port", ms())
            } catch (e: ConnectException) {
                // «Rechazada»: el equipo existe y contestó con un RST.
                if (e.message?.contains("refused", ignoreCase = true) == true) return@runInterruptible HostProbe(ip, true, "TCP $port rechazado", ms())
            } catch (_: java.io.IOException) {
            }
        }
        HostProbe(ip, false)
    }
}

/** Barrido de la subred propia (≤ /24), [MAX_CONCURRENCY] a la vez, cancelable. */
class LanSweeper(private val timeoutMs: Int = 500, private val concurrency: Int = MAX_CONCURRENCY, private val prober: HostProber = GentleHostProber) {
    init { require(concurrency in 1..MAX_CONCURRENCY && timeoutMs in 100..3_000) }

    suspend fun sweep(plan: SweepPlan.Ready, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<HostProbe> {
        // Defensa en profundidad: cada IP debe seguir dentro de la subred del plan y ser privada.
        val hosts = plan.hosts.filter { plan.subnet.contains(it) }.take(256)
        return Bounded.map(hosts, concurrency, onProgress) { prober.probe(it, timeoutMs) }.filter { it.alive }
    }

    companion object { const val MAX_CONCURRENCY = 16 }
}
