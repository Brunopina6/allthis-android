package com.allthis.core.iptv

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Diagnóstico con un transporte falso (sin red). */
class StreamCheckerFakeTest {
    private val resolver = HostResolver { host ->
        when (host) {
            "tv.example", "b.example", "c.example", "d.example", "e.example" -> listOf(InetAddress.getByName("203.0.113.20"))
            else -> if (host.all { it.isDigit() || it == '.' }) listOf(InetAddress.getByName(host)) else throw UnknownHostException()
        }
    }

    private class Fake(val handler: suspend (HttpRequest) -> HttpResponse) : HttpTransport {
        val requests = CopyOnWriteArrayList<HttpRequest>()
        override suspend fun execute(request: HttpRequest): HttpResponse { requests += request; return handler(request) }
    }

    private fun checker(fake: HttpTransport, cfg: CheckConfig = CheckConfig(retries = 0)) = StreamChecker(cfg, resolver, fake)

    @Test fun redireccionAUnaIpPrivadaSeBloquea() = runTest {
        val fake = Fake { r -> if (r.url.startsWith("http://tv.example")) HttpResponse(302, location = "http://192.168.1.10/admin") else HttpResponse(200) }
        val r = checker(fake).check("http://tv.example/lista.m3u8")
        assertEquals(CheckStatus.BLOCKED, r.status)
        assertTrue(r.detail.contains("redirección"))
        assertEquals("nunca se llega a pedir la IP privada", 1, fake.requests.size)
    }

    @Test fun redireccionAFileOFtpSeBloquea() = runTest {
        listOf("file:///etc/passwd", "ftp://tv.example/x").forEach { loc ->
            val fake = Fake { HttpResponse(301, location = loc) }
            val r = checker(fake).check("https://tv.example/a")
            assertEquals(loc, CheckStatus.BLOCKED, r.status)
            assertEquals(1, fake.requests.size)
        }
    }

    @Test fun maximoTresRedirecciones() = runTest {
        val hops = listOf("http://b.example/", "http://c.example/", "http://d.example/", "http://e.example/")
        val fake = Fake { r ->
            val i = if (r.url.startsWith("http://tv.example")) 0 else hops.indexOf(r.url) + 1
            HttpResponse(302, location = hops[i])
        }
        val r = checker(fake).check("http://tv.example/")
        assertEquals(CheckStatus.TOO_MANY_REDIRECTS, r.status)
        assertEquals(4, fake.requests.size) // la original + 3 saltos
        // Con 2 saltos y luego un 200, se acepta y se cuentan.
        val ok = Fake { r ->
            when (r.url) {
                "http://tv.example/" -> HttpResponse(302, location = "/uno")
                "http://tv.example/uno" -> HttpResponse(307, location = "https://b.example/final.m3u8")
                else -> HttpResponse(200, contentType = "application/vnd.apple.mpegurl")
            }
        }
        val r2 = checker(ok).check("http://tv.example/")
        assertEquals(CheckStatus.VALID_FORMAT, r2.status)
        assertEquals(2, r2.redirects)
    }

    @Test fun headNoAdmitidoPasaAGetConRangoYMiraLaCabecera() = runTest {
        val fake = Fake { r ->
            if (r.method == "HEAD") HttpResponse(405) else HttpResponse(206, contentType = "text/plain", head = "#EXTM3U\n#EXT-X-VERSION:3\n".toByteArray())
        }
        val r = checker(fake).check("https://tv.example/a.m3u8")
        assertEquals(CheckStatus.VALID_FORMAT, r.status)
        assertTrue(r.detail.contains("HLS"))
        val get = fake.requests.last()
        assertEquals("GET", get.method)
        assertEquals(0..1023, get.range)
        // Un 200 sin cabecera reconocible es «accesible», nunca «se reproduce».
        val ts = Fake { r -> if (r.method == "HEAD") HttpResponse(200, contentType = "video/mp2t") else HttpResponse(206, head = ByteArray(200) { if (it == 0 || it == 188) 0x47 else 1 }) }
        val r2 = checker(ts).check("https://tv.example/c.ts")
        assertEquals(CheckStatus.ACCESSIBLE, r2.status)
        assertFalse(r2.summary.lowercase().contains("reproduc"))
        CheckStatus.entries.forEach { assertFalse(it.label.lowercase().contains("reproduc")) }
    }

    @Test fun erroresDiferenciados() = runTest {
        suspend fun status(t: Throwable) = checker(Fake { throw t }).check("https://tv.example/a").status
        assertEquals(CheckStatus.TIMEOUT, status(SocketTimeoutException("x")))
        assertEquals(CheckStatus.DNS, status(UnknownHostException("x")))
        assertEquals(CheckStatus.TLS, status(javax.net.ssl.SSLHandshakeException("x")))
        assertEquals(CheckStatus.CLEARTEXT_BLOCKED, status(java.net.UnknownServiceException("CLEARTEXT communication to tv.example not permitted")))
        assertEquals(CheckStatus.NETWORK, status(java.net.ConnectException("x")))
        val http = checker(Fake { HttpResponse(404) }).check("https://tv.example/a")
        assertEquals(CheckStatus.HTTP_ERROR, http.status); assertEquals(404, http.httpCode)
        assertEquals(CheckStatus.DNS, checker(Fake { HttpResponse(200) }).check("https://no.invalid/a").status)
        assertEquals(CheckStatus.UNSUPPORTED, checker(Fake { HttpResponse(200) }).check("rtmp://tv.example/live").status)
    }

    @Test fun reintentaConEsperaCreciente() = runTest {
        val n = AtomicInteger()
        val fake = Fake { if (n.incrementAndGet() <= 2) HttpResponse(503) else HttpResponse(200, contentType = "audio/x-mpegurl") }
        val r = StreamChecker(CheckConfig(retries = 2, backoffMs = 1_000), resolver, fake).check("https://tv.example/a")
        assertEquals(CheckStatus.VALID_FORMAT, r.status)
        assertEquals(3, fake.requests.size)
        assertTrue("espera 1 s + 2 s (tiempo virtual)", testScheduler.currentTime >= 3_000)
        // Un 404 no se reintenta.
        val f404 = Fake { HttpResponse(404) }
        StreamChecker(CheckConfig(retries = 3), resolver, f404).check("https://tv.example/a")
        assertEquals(1, f404.requests.size)
    }

    @Test fun comoMuchoCuatroALaVez() = runTest {
        val running = AtomicInteger(); val peak = AtomicInteger()
        val fake = Fake {
            val now = running.incrementAndGet(); peak.accumulateAndGet(now) { a, b -> maxOf(a, b) }
            delay(100); running.decrementAndGet(); HttpResponse(200, contentType = "application/x-mpegurl")
        }
        val items = (1..20).map { "c$it" to "https://tv.example/$it.m3u8" }
        val res = StreamChecker(CheckConfig(maxConcurrent = 16, retries = 0), resolver, fake).checkAll(items).toList()
        assertEquals(20, res.size)
        assertEquals(items.map { it.first }.toSet(), res.map { it.first }.toSet())
        assertEquals(4, peak.get())
    }

    @Test fun cancelarDetieneTodo() = runTest {
        val started = AtomicInteger()
        val fake = Fake { started.incrementAndGet(); awaitCancellation() }
        val got = mutableListOf<Pair<String, CheckResult>>()
        val job = launch { StreamChecker(CheckConfig(retries = 0), resolver, fake).checkAll((1..50).map { "c$it" to "https://tv.example/$it" }).collect { got += it } }
        delay(50)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertEquals(0, got.size)
        assertEquals("solo los 4 primeros llegaron a empezar", 4, started.get())
    }
}

/** Diagnóstico real con HttpURLConnection contra un servidor LOCAL del JDK (127.0.0.1): nunca Internet. */
class StreamCheckerLocalServerTest {
    private lateinit var server: HttpServer
    private val pool = Executors.newCachedThreadPool()
    private val hits = AtomicInteger()
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.executor = pool
        fun body(ex: com.sun.net.httpserver.HttpExchange, code: Int, text: String, type: String = "text/plain") {
            hits.incrementAndGet()
            ex.responseHeaders.add("Content-Type", type)
            if (ex.requestMethod == "HEAD") { ex.sendResponseHeaders(code, -1); ex.close(); return }
            val b = text.toByteArray()
            ex.sendResponseHeaders(code, if (b.isEmpty()) -1 else b.size.toLong())
            if (b.isNotEmpty()) ex.responseBody.use { it.write(b) } else ex.close()
        }
        server.createContext("/ok.m3u8") { body(it, 200, "#EXTM3U\n#EXTINF:-1,Uno\nhttps://tv.example/1.m3u8\n" + "x".repeat(5000)) }
        server.createContext("/missing") { body(it, 404, "no") }
        server.createContext("/redirect") { hits.incrementAndGet(); it.responseHeaders.add("Location", "/ok.m3u8"); it.sendResponseHeaders(302, -1); it.close() }
        server.createContext("/nohead") { ex -> if (ex.requestMethod == "HEAD") { hits.incrementAndGet(); ex.sendResponseHeaders(405, -1); ex.close() } else body(ex, 200, "#EXTM3U\n") }
        server.createContext("/slow") { ex -> hits.incrementAndGet(); try { Thread.sleep(5_000) } catch (_: InterruptedException) {}; runCatching { ex.sendResponseHeaders(200, -1); ex.close() } }
        server.start()
    }

    @After fun stop() { server.stop(0); pool.shutdownNow(); pool.awaitTermination(2, TimeUnit.SECONDS) }

    private fun checker(local: Boolean = true, timeout: Int = 3_000) =
        StreamChecker(CheckConfig(allowLocalNetwork = local, connectTimeoutMs = timeout, readTimeoutMs = timeout, retries = 0))

    @Test fun respuesta200ConCabeceraM3u() = runBlocking {
        val r = checker().check("$base/ok.m3u8")
        assertEquals(CheckStatus.VALID_FORMAT, r.status)
        assertEquals(200, r.httpCode)
        assertTrue(r.latencyMs != null && r.latencyMs!! >= 0)
    }

    @Test fun respuesta404() = runBlocking {
        val r = checker().check("$base/missing")
        assertEquals(CheckStatus.HTTP_ERROR, r.status)
        assertEquals(404, r.httpCode)
    }

    @Test fun redireccionLocalPermitida() = runBlocking {
        val r = checker().check("$base/redirect")
        assertEquals(CheckStatus.VALID_FORMAT, r.status)
        assertEquals(1, r.redirects)
    }

    @Test fun headNoAdmitido() = runBlocking {
        assertEquals(CheckStatus.VALID_FORMAT, checker().check("$base/nohead").status)
    }

    @Test fun tiempoAgotado() = runBlocking {
        val t0 = System.nanoTime()
        val r = checker(timeout = 300).check("$base/slow")
        assertEquals(CheckStatus.TIMEOUT, r.status)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 3_000)
    }

    @Test fun sinMarcarEquipoDeMiRedNoSeConecta() = runBlocking {
        val r = checker(local = false).check("$base/ok.m3u8")
        assertEquals(CheckStatus.BLOCKED, r.status)
        assertEquals("ninguna petición llegó al servidor", 0, hits.get())
    }

    @Test fun cancelarCortaLaConexion() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) { started.complete(Unit); checker(timeout = 10_000).check("$base/slow") }
        started.await()
        delay(300)
        val t0 = System.nanoTime()
        withTimeout(2_000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
        assertTrue("la cancelación no espera al servidor lento", (System.nanoTime() - t0) / 1_000_000 < 2_000)
    }
}
