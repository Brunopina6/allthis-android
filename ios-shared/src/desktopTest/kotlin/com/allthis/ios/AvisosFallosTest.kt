package com.allthis.ios

import com.allthis.ios.data.ScheduleFailure
import com.allthis.ios.data.ScheduleFailureKind
import com.allthis.ios.data.ScheduleFailures
import com.allthis.ios.data.ScheduleLog
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Errores silenciosos de avisos (hoja de ruta 0.14, punto 4, 11-dic): se apuntan cuándo y de qué tipo, sin datos de ningún aviso. */
class AvisosFallosTest {
    private lateinit var dir: File
    private val hour = 60 * 60 * 1000L
    private val t0 = 1_797_724_800_000L

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-avisos-fallos").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        ScheduleFailures.reset()
    }

    @After fun despues() = ScheduleFailures.reset()

    @Test fun clasifica() {
        assertNull(ScheduleFailures.classify(0, 0, null, 0), "sin avisos que programar no hay fallo")
        assertNull(ScheduleFailures.classify(10, 0, null, 10))
        assertNull(ScheduleFailures.classify(10, 0, null, 9), "uno que vence justo mientras se programa no cuenta")
        assertEquals(ScheduleFailureKind.MISSING to 3, ScheduleFailures.classify(10, 0, null, 7))
        assertEquals(ScheduleFailureKind.NONE_KEPT to 10, ScheduleFailures.classify(10, 0, null, 0))
        assertEquals(ScheduleFailureKind.PERMISSION to 10, ScheduleFailures.classify(10, 10, "UNErrorDomain 1", 0))
        assertEquals(ScheduleFailureKind.REJECTED to 2, ScheduleFailures.classify(10, 2, "UNErrorDomain 1401", 8))
        assertNull(ScheduleFailures.classify(10, 0, null, null), "si iOS no contesta, no se inventa un fallo")
    }

    @Test fun juntaLosIgualesYGuardaPocos() {
        var log = ScheduleLog()
        log = ScheduleFailures.add(log, ScheduleFailure(t0, "NONE_KEPT", 5))
        log = ScheduleFailures.add(log, ScheduleFailure(t0 + hour, "NONE_KEPT", 6))
        assertEquals(1, log.failures.size)
        assertEquals(2, log.failures[0].times)
        assertEquals(t0 + hour, log.failures[0].at)
        assertEquals(6, log.failures[0].count)
        // Otro tipo, o el mismo mucho después: línea nueva, la más reciente primero.
        log = ScheduleFailures.add(log, ScheduleFailure(t0 + 2 * hour, "REJECTED", 1, "UNErrorDomain 1401"))
        log = ScheduleFailures.add(log, ScheduleFailure(t0 + 20 * hour, "REJECTED", 1, "UNErrorDomain 1401"))
        assertEquals(listOf(t0 + 20 * hour, t0 + 2 * hour, t0 + hour), log.failures.map { it.at })
        repeat(20) { i -> log = ScheduleFailures.add(log, ScheduleFailure(t0 + (30 + 10 * i) * hour, "MISSING", 2)) }
        assertEquals(ScheduleFailures.keep, log.failures.size)
    }

    @Test fun apuntaYSeGuardaEnElIPhone() {
        ScheduleFailures.afterSchedule(planned = 4, errors = 4, firstError = "UNErrorDomain 1", pending = 0, now = t0)
        val f = ScheduleFailures.log.value.failures.single()
        assertEquals("PERMISSION", f.kind)
        assertEquals("UNErrorDomain 1", f.code)
        assertTrue(File(dir, "avisos-fallos.json").exists())
        // Sigue ahí al volver a abrir la app.
        ScheduleFailures.reset()
        assertEquals(listOf("PERMISSION"), ScheduleFailures.log.value.failures.map { it.kind })
        // Después va bien: se dice que ya se resolvió.
        ScheduleFailures.afterSchedule(planned = 4, errors = 0, firstError = null, pending = 4, now = t0 + hour)
        assertEquals(t0 + hour, ScheduleFailures.log.value.lastOkAt)
        assertTrue(ScheduleFailures.headline(ScheduleFailures.log.value)!!.startsWith("El último fallo ya se ha resuelto"))
        assertNull(ScheduleFailures.advice(ScheduleFailures.log.value, liveContainer = false))
        // Ocultar solo vacía la lista.
        ScheduleFailures.clear()
        assertTrue(ScheduleFailures.log.value.failures.isEmpty())
        assertEquals(t0 + hour, ScheduleFailures.log.value.lastOkAt)
    }

    @Test fun conElIPhoneBloqueadoNoSePisaLoAnterior() {
        File(dir, "avisos-fallos.json").writeText("{\"failures\":[{\"at\":$t0,\"kind\":\"REJECTED\",\"count\":1}],\"lastOkAt\":0}")
        // «Bloqueado»: el archivo existe pero no se puede leer (una carpeta en su lugar).
        val real = File(dir, "avisos-fallos.json")
        val saved = real.readText()
        real.delete(); real.mkdirs()
        ScheduleFailures.record(ScheduleFailureKind.NONE_KEPT, 3, now = t0 + hour)
        assertTrue(real.isDirectory, "no se escribe encima mientras no se pueda leer")
        // «Desbloqueado»: se junta lo apuntado con lo que había.
        real.delete(); real.writeText(saved)
        ScheduleFailures.markOk(t0 + 2 * hour)
        assertEquals(listOf("NONE_KEPT", "REJECTED"), ScheduleFailures.log.value.failures.map { it.kind })
    }

    @Test fun textosSinDatos() {
        val log = ScheduleLog(listOf(ScheduleFailure(t0, "MISSING", 3, times = 2), ScheduleFailure(t0 - hour, "PERMISSION", 5)))
        val head = assertNotNull(ScheduleFailures.headline(log))
        assertTrue(head.contains("algo falló"))
        val line = ScheduleFailures.line(log.failures[0])
        assertTrue(line.contains("menos avisos de los previstos (faltaron 3)") && line.contains("Pasó 2 veces seguidas"), line)
        assertTrue(ScheduleFailures.line(log.failures[1]).contains("no tiene permiso para avisar (5 avisos)"))
        assertTrue(ScheduleFailures.advice(log, liveContainer = true)!!.contains("LiveContainer"))
        assertTrue(ScheduleFailures.advice(log.copy(failures = log.failures.drop(1)), liveContainer = true)!!.contains("Fix Local Notification"))
        assertTrue(ScheduleFailures.okLine(ScheduleLog()).startsWith("No se ha apuntado ningún fallo"))
        assertFalse(ScheduleFailures.okLine(ScheduleLog(lastOkAt = t0)).endsWith("avisos."))
        assertTrue(ScheduleFailures.label("ALARMS").contains("alarmas"))
    }
}
