package com.allthis.core.cyberlab

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger

class IpPolicyTest {
    @Test fun ipv4EstrictaSinFormasRaras() {
        assertEquals("192.168.1.20", Ipv4.format(Ipv4.parse("192.168.1.20")!!))
        listOf("192.168.1", "192.168.1.256", "192.168.01.2", "0x7f.0.0.1", "1.2.3.4.5", "a.b.c.d", "", " . . . ", "3232235777", "192.168.1.-1")
            .forEach { assertNull(it, Ipv4.parse(it)) }
    }

    @Test fun clasificacion() {
        fun c(s: String) = IpPolicy.classify(IpPolicy.parseLiteral(s)!!)
        assertEquals(AddressClass.PRIVATE, c("10.0.0.1"))
        assertEquals(AddressClass.PRIVATE, c("172.16.0.1"))
        assertEquals(AddressClass.PRIVATE, c("172.31.255.254"))
        assertEquals(AddressClass.PUBLIC, c("172.32.0.1"))
        assertEquals(AddressClass.PUBLIC, c("172.15.0.1"))
        assertEquals(AddressClass.PRIVATE, c("192.168.0.1"))
        assertEquals(AddressClass.LINK_LOCAL, c("169.254.1.1"))
        assertEquals(AddressClass.LOOPBACK, c("127.0.0.1"))
        assertEquals(AddressClass.CGNAT, c("100.64.0.1"))
        assertEquals(AddressClass.UNSPECIFIED, c("0.0.0.0"))
        assertEquals(AddressClass.MULTICAST, c("224.0.0.251"))
        assertEquals(AddressClass.RESERVED, c("255.255.255.255"))
        assertEquals(AddressClass.PUBLIC, c("8.8.8.8"))
        assertEquals(AddressClass.ULA_V6, c("fd12:3456::1"))
        assertEquals(AddressClass.LINK_LOCAL, c("fe80::1"))
        assertEquals(AddressClass.LOOPBACK, c("::1"))
        assertEquals(AddressClass.PUBLIC, c("2001:4860::8888"))
    }

    @Test fun destinoDePuertosSoloPrivadas() {
        assertTrue(IpPolicy.checkTarget("192.168.1.20") is TargetCheck.Allowed)
        assertTrue(IpPolicy.checkTarget("10.1.2.3") is TargetCheck.Allowed)
        assertTrue(IpPolicy.checkTarget("[fd00::5]") is TargetCheck.Allowed)
        listOf("8.8.8.8", "1.1.1.1", "169.254.169.254", "100.64.1.1", "0.0.0.0", "224.0.0.1", "fe80::1", "2001:db8::1", "router.local", "example.org", "192.168.1.1/24", "-c 3")
            .forEach { assertTrue(it, IpPolicy.checkTarget(it) is TargetCheck.Rejected) }
        // Loopback: rechazado en la app, permitido solo con el parámetro interno (pruebas).
        assertTrue(IpPolicy.checkTarget("127.0.0.1") is TargetCheck.Rejected)
        assertTrue(IpPolicy.checkTarget("127.0.0.1", allowLoopback = true) is TargetCheck.Allowed)
        // Nunca se consulta DNS: un nombre que resuelva a privada tampoco vale.
        assertTrue(IpPolicy.checkTarget("localhost", allowLoopback = true) is TargetCheck.Rejected)
    }

    @Test fun ipv4DentroDeIpv6SeJuzgaPorLaIpv4() {
        assertEquals(AddressClass.PUBLIC, IpPolicy.classify(InetAddress.getByAddress(ByteArray(10) + byteArrayOf(-1, -1, 8, 8, 8, 8))))
    }

    @Test fun mascaraParaRegistros() {
        assertEquals("192.168.1.x", Ipv4.mask("192.168.1.37"))
        assertFalse(Ipv4.mask("fd00::1234").contains("1234"))
    }
}

class SubnetAndSweepPlanTest {
    @Test fun subred() {
        val s = Ipv4Subnet.of(Ipv4.parse("192.168.1.77")!!, 24)
        assertEquals("192.168.1.0/24", s.toString())
        assertTrue(s.contains("192.168.1.254"))
        assertFalse(s.contains("192.168.2.1"))
        assertEquals(256L, s.size)
    }

    @Test fun listaDeIpsDeUna24SinRedDifusionNiPropia() {
        val p = SweepPlan.build("192.168.1.77", 24) as SweepPlan.Ready
        assertEquals(253, p.hosts.size)
        assertEquals("192.168.1.1", p.hosts.first())
        assertEquals("192.168.1.254", p.hosts.last())
        assertFalse("192.168.1.0" in p.hosts); assertFalse("192.168.1.255" in p.hosts); assertFalse("192.168.1.77" in p.hosts)
        assertFalse(p.narrowed)
    }

    @Test fun redMasGrandeSeLimitaALa24Propia() {
        val p = SweepPlan.build("10.20.30.40", 16) as SweepPlan.Ready
        assertTrue(p.narrowed)
        assertEquals("10.20.30.0/24", p.subnet.toString())
        assertEquals(253, p.hosts.size)
        assertTrue(p.hosts.all { it.startsWith("10.20.30.") })
    }

    @Test fun redesPequenas() {
        assertEquals(listOf("192.168.1.9", "192.168.1.10", "192.168.1.11", "192.168.1.13", "192.168.1.14"), (SweepPlan.build("192.168.1.12", 29) as SweepPlan.Ready).hosts)
        assertEquals(listOf("192.168.1.13"), (SweepPlan.build("192.168.1.12", 31) as SweepPlan.Ready).hosts)
        assertTrue((SweepPlan.build("192.168.1.12", 32) as SweepPlan.Ready).hosts.isEmpty())
    }

    @Test fun soloRedesPrivadas() {
        assertTrue(SweepPlan.build("8.8.8.8", 24) is SweepPlan.Rejected)
        assertTrue(SweepPlan.build("100.70.1.2", 24) is SweepPlan.Rejected)
        assertTrue(SweepPlan.build("169.254.3.4", 16) is SweepPlan.Rejected)
        assertTrue(SweepPlan.build("no-ip", 24) is SweepPlan.Rejected)
        assertTrue(SweepPlan.build("127.0.0.1", 24) is SweepPlan.Rejected)
    }

    @Test fun elBarridoNoSaleDeLaSubred() = runTest {
        val plan = (SweepPlan.build("192.168.5.10", 24) as SweepPlan.Ready).let { it.copy(hosts = it.hosts.take(3) + "192.168.6.1" + "8.8.8.8") }
        val asked = mutableListOf<String>()
        val r = LanSweeper(prober = { ip, _ -> synchronized(asked) { asked += ip }; HostProbe(ip, ip.endsWith(".2")) }).sweep(plan)
        assertEquals(listOf("192.168.5.1", "192.168.5.2", "192.168.5.3"), asked.sorted())
        assertEquals(listOf("192.168.5.2"), r.map { it.ip })
    }
}

class BoundedTest {
    @Test fun nuncaSuperaElLimiteYConservaElOrden() = runBlocking {
        val now = AtomicInteger(); val peak = AtomicInteger()
        val r = Bounded.map((1..100).toList(), 16) { i ->
            val c = now.incrementAndGet(); peak.accumulateAndGet(c) { a, b -> maxOf(a, b) }
            delay(5); now.decrementAndGet(); i * 2
        }
        assertEquals((1..100).map { it * 2 }, r)
        assertTrue("pico ${peak.get()}", peak.get() in 2..16)
    }

    @Test fun cancelarNoEmpiezaNadaMas() = runBlocking {
        val started = AtomicInteger()
        val first = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            Bounded.map((1..1000).toList(), 4) { started.incrementAndGet(); first.complete(Unit); awaitCancellation() }
        }
        withTimeout(5_000) { first.await() }
        delay(50)
        job.cancelAndJoin()
        val n = started.get()
        delay(50)
        assertTrue("empezaron $n", n <= 4)
        assertEquals(n, started.get())
    }

    @Test fun elEscanerRespetaSuLimiteDe32() = runBlocking {
        val now = AtomicInteger(); val peak = AtomicInteger()
        val probe = PortProbe { _, p, _, _ -> val c = now.incrementAndGet(); peak.accumulateAndGet(c) { a, b -> maxOf(a, b) }; delay(3); now.decrementAndGet(); PortResult(p, PortState.CLOSED) }
        val r = PortScanner(ScanConfig(concurrency = 32), probe).scan("192.168.1.5", (1..300).toList())
        assertEquals(300, (r as ScanOutcome.Done).results.size)
        assertTrue(peak.get() <= 32)
    }
}

class PortScannerLocalTest {
    private val loopbackCfg = ScanConfig(timeoutMs = 1_000, concurrency = 8, bannerWaitMs = 300)

    @Test fun abiertosYCerradosEnLoopback() = runBlocking {
        val open1 = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val open2 = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        // Un puerto que se abre y se cierra queda libre: estará cerrado.
        val closedPort = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        // El segundo servicio saluda solo (como un SSH o un FTP): se lee su presentación sin enviar nada.
        val greeter = Thread {
            runCatching { while (true) open2.accept().use { s -> s.getOutputStream().write("SSH-2.0-Prueba_1.0\r\n".toByteArray()); s.getOutputStream().flush(); Thread.sleep(200) } }
        }.apply { isDaemon = true; start() }
        try {
            val r = PortScanner(loopbackCfg).scanInternal("127.0.0.1", listOf(open1.localPort, open2.localPort, closedPort), allowLoopback = true) as ScanOutcome.Done
            val byPort = r.results.associateBy { it.port }
            assertEquals(PortState.OPEN, byPort.getValue(open1.localPort).state)
            assertNull(byPort.getValue(open1.localPort).banner)
            assertEquals(PortState.OPEN, byPort.getValue(open2.localPort).state)
            assertEquals("SSH-2.0-Prueba_1.0", byPort.getValue(open2.localPort).banner)
            assertEquals(PortState.CLOSED, byPort.getValue(closedPort).state)
            assertEquals(2, r.open.size)
        } finally {
            open1.close(); open2.close(); greeter.interrupt()
        }
    }

    @Test fun laAppNoPuedeEscanearLoopbackNiPublicas() = runBlocking {
        assertTrue(PortScanner().scan("127.0.0.1", listOf(80)) is ScanOutcome.Rejected)
        assertTrue(PortScanner().scan("8.8.8.8", listOf(53)) is ScanOutcome.Rejected)
        assertTrue(PortScanner().scan("192.168.1.2", (1..1025).toList()) is ScanOutcome.Rejected)
        assertTrue(PortScanner().scan("192.168.1.2", emptyList()) is ScanOutcome.Rejected)
    }

    @Test fun cancelarElEscaneoLoCortaAlMomento() = runBlocking {
        val started = AtomicInteger()
        val probe = PortProbe { _, p, _, _ -> started.incrementAndGet(); delay(10_000); PortResult(p, PortState.FILTERED) }
        val job = launch { PortScanner(ScanConfig(concurrency = 8), probe).scan("192.168.1.2", (1..1024).toList()) }
        delay(100)
        withTimeout(2_000) { job.cancelAndJoin() }
        assertTrue(started.get() <= 8)
    }

    @Test fun listaDePuertos() {
        assertEquals(listOf(22, 80, 8000, 8001, 8002), (PortSpec.parse("80, 22 8000-8002") as PortSpec.Parsed.Ok).ports)
        assertEquals(1024, (PortSpec.parse("1-1024") as PortSpec.Parsed.Ok).ports.size)
        listOf("1-1025", "0", "70000", "abc", "10-5", "", "1-600, 700-1300").forEach { assertTrue(it, PortSpec.parse(it) is PortSpec.Parsed.Error) }
        assertTrue(PortAdvice.common.containsAll(listOf(21, 22, 23, 53, 80, 139, 443, 445, 554, 1883, 3389, 5555, 8008, 8080, 8443, 9000)))
    }

    @Test fun recomendacionesPorPuerto() {
        assertEquals(Severity.HIGH, PortAdvice.of(23).severity)
        assertTrue(PortAdvice.of(5555).advice.contains("Desactívala cuando no la uses"))
        val f = PortScanner.findings(ScanOutcome.Done("192.168.1.2", listOf(PortResult(23, PortState.OPEN), PortResult(443, PortState.OPEN), PortResult(80, PortState.CLOSED))))
        assertEquals(2, f.size)
        assertTrue(f.all { it.confirmed })
        assertTrue(f.first { "23" in it.title }.recommendation.contains("Desactívalo"))
    }

    @Test fun banner() {
        assertEquals("220 FTP listo", Banner.clean("220 FTP\u0000listo\r\n".toByteArray()))
        assertNull(Banner.clean(byteArrayOf(0, 1, 2)))
        assertEquals(80, Banner.clean(ByteArray(200) { 'a'.code.toByte() })!!.length)
    }
}

class InventoryTest {
    private val subnet = Ipv4Subnet.of(Ipv4.parse("192.168.1.0")!!, 24)

    @Test fun unirBarridoMdnsYRdnsSoloDeLaSubred() {
        val devs = Inventory.merge(
            subnet,
            listOf(HostProbe("192.168.1.10", true), HostProbe("192.168.1.2", true)),
            listOf(
                MdnsService("Salón TV", "_googlecast._tcp.", "192.168.1.10"),
                MdnsService("Salón TV", "_airplay._tcp", "192.168.1.10"),
                MdnsService("Impresora", "_ipp._tcp", "192.168.1.30"),
                MdnsService("Otra red", "_http._tcp", "10.0.0.5"),
            ),
            mapOf("192.168.1.2" to "router.lan"), now = 1L,
        )
        assertEquals(listOf("192.168.1.2", "192.168.1.10", "192.168.1.30"), devs.map { it.ip })
        assertEquals(listOf("AirPlay", "Chromecast / Google Cast"), devs[1].services)
        assertEquals("router.lan", devs[0].displayName)
    }

    @Test fun nuevosYDesaparecidos() {
        val prev = listOf(
            Device("192.168.1.2", listOf("router.lan"), alias = "Router", firstSeen = 100),
            Device("192.168.1.10", listOf("Salón TV"), alias = "Tele", firstSeen = 100),
            Device("192.168.1.50", firstSeen = 100),
            Device("192.168.1.60", firstSeen = 100),
        )
        val cur = listOf(
            Device("192.168.1.2", listOf("router.lan"), firstSeen = 200),
            Device("192.168.1.11", listOf("salón tv.local."), firstSeen = 200), // cambió de IP: mismo equipo
            Device("192.168.1.50", firstSeen = 200),
            Device("192.168.1.77", listOf("Móvil nuevo"), firstSeen = 200),
        )
        val d = Inventory.diff(prev, cur)
        assertEquals(listOf("192.168.1.77"), d.added.map { it.ip })
        assertEquals(listOf("192.168.1.60"), d.gone.map { it.ip })
        assertEquals(3, d.kept.size)
        assertEquals("Tele", d.kept.first { it.ip == "192.168.1.11" }.alias)
        assertEquals(100L, d.kept.first { it.ip == "192.168.1.11" }.firstSeen)
        val f = Inventory.findings(d, firstRun = false)
        assertTrue(f.any { it.title.startsWith("Dispositivo nuevo") })
        assertTrue(f.any { it.title.startsWith("Ya no visto") })
        assertFalse(Inventory.findings(d, firstRun = true).any { it.title.startsWith("Dispositivo nuevo") })
    }

    @Test fun toStringSinIpsCompletas() {
        assertFalse(Device("192.168.1.77", listOf("x")).toString().contains("192.168.1.77"))
    }
}
