package com.allthis.core.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

/** Anti-SSRF sin red: los nombres se resuelven con una tabla fija y las IP literales sin DNS. */
class UrlPolicyTest {
    private val table = mapOf(
        "tv.example" to listOf("203.0.113.10"),
        "localhost" to listOf("127.0.0.1"),
        "router.example" to listOf("192.168.1.1"),
        "mixto.example" to listOf("203.0.113.11", "10.0.0.5"),
    )
    private val resolver = HostResolver { host ->
        table[host.lowercase()]?.map { InetAddress.getByName(it) }
            ?: if (host.any { it == ':' } || host.all { it.isDigit() || it == '.' }) listOf(InetAddress.getByName(host))
            else throw UnknownHostException("sin red en pruebas")
    }
    private val strict = UrlPolicy(resolver, allowLocalNetwork = false)
    private val lan = UrlPolicy(resolver, allowLocalNetwork = true)

    @Test fun soloHttpYHttps() {
        listOf("file:///etc/passwd", "ftp://tv.example/a.m3u", "content://com.x/1", "javascript:alert(1)", "rtmp://tv.example/live", "data:text/plain,hola")
            .forEach { val v = strict.check(it); assertEquals(it, false, v.allowed); assertTrue(it, v.reason == BlockReason.SCHEME || v.reason == BlockReason.MALFORMED) }
        assertTrue(strict.check("https://tv.example/a.m3u8").allowed)
        assertTrue(strict.check("HTTP://TV.EXAMPLE/a.m3u8").allowed)
        assertEquals(BlockReason.MALFORMED, strict.check("http:///sin-servidor").reason)
    }

    @Test fun bloqueaRedesLocalesYLoopback() {
        listOf(
            "http://127.0.0.1/", "http://localhost:8080/", "http://10.1.2.3/", "http://172.16.0.1/", "http://172.31.255.255/",
            "http://192.168.1.1/", "http://169.254.169.254/latest/meta-data", "http://100.64.0.1/", "http://[::1]/", "http://[fd12:3456::1]/",
            "http://[fe80::1]/", "http://[::ffff:127.0.0.1]/", "http://router.example/", "http://mixto.example/",
        ).forEach { val v = strict.check(it); assertEquals(it, BlockReason.LOCAL, v.reason) }
        // 172.32/16 ya es pública.
        assertTrue(strict.check("http://172.32.0.1/").allowed)
    }

    @Test fun conEquipoDeMiRedSePermitenPeroNuncaLoReservado() {
        listOf("http://127.0.0.1:8080/", "http://192.168.1.50/lista.m3u", "http://router.example/", "http://[::1]/").forEach {
            assertTrue(it, lan.check(it).allowed)
        }
        listOf("http://0.0.0.0/", "http://224.0.0.1/", "http://255.255.255.255/", "http://[::]/", "http://[ff02::1]/").forEach {
            val v = lan.check(it)
            assertEquals(it, BlockReason.RESERVED, v.reason)
        }
    }

    @Test fun dnsQueFalla() {
        val v = strict.check("https://no-existe.invalid/a.m3u8")
        assertEquals(BlockReason.DNS, v.reason)
        assertEquals("no-existe.invalid", v.host)
        // El host del veredicto nunca lleva credenciales.
        assertEquals("tv.example", strict.check("http://pepe:clave@tv.example/").host)
    }
}
