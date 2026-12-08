package com.allthis.ios.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

// CyberLab · Diagnóstico de conexión, como `ConnectionDiagnosis` de Android (core-cyberlab/Diagnosis.kt), con lo que
// iOS permite: «hay red» → «el DNS resuelve» → «HTTPS a un dominio conocido responde», con el tiempo de cada paso.
// Solo peticiones normales (una resolución DNS y una petición HEAD): no se escanea nada. iOS no da la puerta de enlace
// a las apps, así que ese paso de Android no está.

enum class StepState(val label: String) { OK("Correcto"), FAIL("Falla"), SKIPPED("No comprobado") }

/** Un paso del diagnóstico. [ms] = lo que tardó (null si no se comprobó). */
data class DiagStep(val name: String, val state: StepState, val detail: String, val advice: String = "", val ms: Long? = null)

/** Comprobaciones del diagnóstico. Inyectables: las pruebas no usan la red. */
interface DiagChecks {
    suspend fun network(): Pair<Boolean, String>
    suspend fun dns(host: String): Pair<Boolean, String>
    suspend fun https(host: String): Pair<Boolean, String>
}

object ConnectionDiagnosis {
    /** Dominio conocido por defecto (el mismo que Android). */
    const val defaultHost = "www.wikipedia.org"

    /**
     * Dominio para el diagnóstico (se quita el esquema y la ruta) o null. Vacío = [defaultHost]. Solo nombres de
     * dominio con punto: ni IP (no es para comprobar equipos) ni puertos.
     */
    fun host(input: String): String? {
        val hp = HostInput.parse(input.trim().ifEmpty { defaultHost }) ?: return null
        if (hp.port != null || IpLiteral.parseV4(hp.host) != null || ':' in hp.host || '.' !in hp.host) return null
        return hp.host
    }

    /** Se para en el primer fallo; los pasos siguientes quedan «No comprobado». */
    suspend fun run(checks: DiagChecks, host: String, clock: () -> Long = { Store.now() }): List<DiagStep> {
        val steps = listOf<Triple<String, suspend () -> Pair<Boolean, String>, String>>(
            Triple("Hay red", { checks.network() }, "Activa la Wi-Fi o los datos móviles y desactiva el modo avión."),
            Triple("El DNS resuelve «$host»", { checks.dns(host) }, "Prueba otra red o reinicia el router. Si usas un perfil o una VPN de DNS, desactívalo un momento."),
            Triple("Conexión HTTPS con «$host»", { checks.https(host) }, "Puede ser un portal cautivo (Wi-Fi de hotel), un cortafuegos o que el servidor esté caído."),
        )
        val out = ArrayList<DiagStep>()
        var failed = false
        for ((name, check, advice) in steps) {
            if (failed) { out += DiagStep(name, StepState.SKIPPED, "No se comprueba porque falló un paso anterior."); continue }
            val t0 = clock()
            val (ok, detail) = try { check() } catch (e: CancellationException) { throw e } catch (e: Exception) { false to "Error inesperado." }
            out += DiagStep(name, if (ok) StepState.OK else StepState.FAIL, detail, if (ok) "" else advice, (clock() - t0).coerceAtLeast(0))
            if (!ok) failed = true
        }
        return out
    }

    fun findings(steps: List<DiagStep>): List<Finding> = steps.filter { it.state != StepState.SKIPPED }.map {
        Finding(it.name + ": " + it.state.label.lowercase(), it.detail + (it.ms?.let { ms -> " ($ms ms)" } ?: ""), if (it.state == StepState.OK) Severity.INFO else Severity.MEDIUM, true, it.advice)
    }

    fun totalMs(steps: List<DiagStep>): Long = steps.sumOf { it.ms ?: 0 }
}

/** Las comprobaciones reales con las funciones de red del teléfono ([NetProbe]). */
object PhoneDiagChecks : DiagChecks {
    private fun label(n: String) = when {
        n.startsWith("en0") -> "Wi-Fi"
        n.startsWith("pdp_ip") -> "datos móviles"
        n.startsWith("utun") || n.startsWith("ipsec") -> "VPN"
        else -> n
    }

    override suspend fun network(): Pair<Boolean, String> {
        // Interfaces con una IP que no sea local de enlace: la de la Wi-Fi o la de datos.
        val usable = NetProbe.interfaces().filter { i ->
            val c = NetPolicy.classify(i.address)
            c != AddrClass.LINK_LOCAL && c != AddrClass.LOOPBACK && c != AddrClass.INVALID && c != AddrClass.UNSPECIFIED
        }
        if (usable.isEmpty()) return false to "No hay ninguna red activa."
        val names = usable.map { label(it.name) }.distinct()
        return true to "Conectado por ${names.joinToString(" y ")}" + if (names.contains("VPN")) " (VPN activa)" else ""
    }

    override suspend fun dns(host: String): Pair<Boolean, String> {
        val (ips, err) = suspendCancellableCoroutine<Pair<List<String>?, String?>> { c ->
            NetProbe.resolve(host) { ips, e -> if (c.isActive) c.resumeWith(Result.success(ips to e)) }
        }
        return if (!ips.isNullOrEmpty()) true to "${ips.size} ${if (ips.size == 1) "dirección" else "direcciones"}" else false to (err ?: "Sin direcciones.")
    }

    override suspend fun https(host: String): Pair<Boolean, String> {
        val (code, err) = NetProbe.headAwait("https://$host/", 8_000)
        return if (code != null) true to "Responde (HTTP $code)" else false to (err ?: "Sin respuesta (¿portal cautivo o cortafuegos?).")
    }
}
