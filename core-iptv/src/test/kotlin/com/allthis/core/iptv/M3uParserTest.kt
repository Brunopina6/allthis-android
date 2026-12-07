package com.allthis.core.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Listas SINTÉTICAS (dominios .example/.invalid de la RFC 2606): nunca listas reales. */
class M3uParserTest {
    private val good = """
        #EXTM3U url-tvg="https://epg.example/guia.xml.gz" x-tvg-url="https://epg2.example/g.xml"
        #EXTINF:-1 tvg-id="uno.es" tvg-name="Canal Uno" tvg-logo="https://img.example/uno.png" group-title="Generalistas",Canal Uno HD
        https://tv.example/uno/index.m3u8
        #EXTINF:0 tvg-id="dos.es" group-title="Noticias",Canal Dos
        #EXTVLCOPT:http-user-agent=Prueba
        http://tv.example:8080/dos.ts

        #EXTINF:123.5,Programa grabado
        https://vod.example/programa.mp4
    """.trimIndent() + "\n"

    @Test fun listaCorrecta() {
        val r = M3uParser.parse(good)
        assertTrue(r.hasHeader)
        assertEquals(listOf("https://epg.example/guia.xml.gz", "https://epg2.example/g.xml"), r.epgUrls)
        assertEquals(3, r.entries.size)
        assertEquals(0, r.invalidCount)
        assertFalse(r.truncated)
        val uno = r.entries[0]
        assertEquals("Canal Uno HD", uno.name)
        assertEquals("uno.es", uno.tvgId)
        assertEquals("Canal Uno", uno.tvgName)
        assertEquals("https://img.example/uno.png", uno.logo)
        assertEquals("Generalistas", uno.group)
        assertEquals(-1.0, uno.duration, 0.0)
        assertEquals(2, uno.line)
        assertEquals(0.0, r.entries[1].duration, 0.0)
        assertEquals("http://tv.example:8080/dos.ts", r.entries[1].url)
        assertEquals(123.5, r.entries[2].duration, 0.0)
        assertNull(r.entries[2].group)
    }

    @Test fun bomYCrlf() {
        val crlf = "﻿" + good.replace("\n", "\r\n")
        val r = M3uParser.parse(crlf)
        assertTrue(r.hasHeader)
        assertEquals(3, r.entries.size)
        assertEquals("https://tv.example/uno/index.m3u8", r.entries[0].url)
        // Bytes con BOM UTF-8 y con BOM UTF-16.
        val utf8 = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + good.replace("\n", "\r\n").toByteArray()
        assertEquals(3, M3uParser.parseBytes(utf8).entries.size)
        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + good.toByteArray(Charsets.UTF_16LE)
        assertEquals(3, M3uParser.parseBytes(utf16).entries.size)
        // Solo CR (Mac antiguo).
        assertEquals(3, M3uParser.parse(good.replace("\n", "\r")).entries.size)
    }

    @Test fun archivoCorruptoNoFallaEInformaDeLineasInvalidas() {
        val corrupt = """
            #EXTM3U
            basura sin sentido
            #EXTINF:-1 group-title="A",Bueno 1
            https://tv.example/1.m3u8
            #EXTINF
            #EXTINF:-1,Huérfano
            #EXTINF:-1,Bueno 2
            https://tv.example/2.m3u8
            https://tv.example/con espacios.m3u8
            /relativa/3.m3u8
            http//mal.example/4
            ${"\u0000"}
        """.trimIndent()
        val r = M3uParser.parse(corrupt)
        assertEquals(listOf("Bueno 1", "Bueno 2"), r.entries.map { it.name })
        val reasons = r.invalid.map { it.reason }
        assertTrue(reasons.toString(), "URL relativa o texto suelto" in reasons)
        assertTrue("#EXTINF mal formado" in reasons)
        assertTrue("#EXTINF sin URL" in reasons)
        assertTrue("URL con espacios" in reasons)
        assertTrue(r.invalidCount >= 5)
        assertEquals(r.invalidCount, r.invalid.size)
    }

    @Test fun archivoTruncado() {
        val cut = good.trimEnd().substringBeforeLast("\n") // se pierde la última URL
        val r = M3uParser.parse(cut)
        assertTrue(r.truncated)
        assertEquals(2, r.entries.size)
        assertTrue(r.invalid.any { it.reason.contains("truncado") })
        // Cortado por tamaño en mitad de una URL.
        val bytes = good.toByteArray()
        val small = M3uParser.parseBytes(bytes, M3uLimits(maxBytes = (bytes.size - 10).toLong()))
        assertTrue(small.truncated)
        assertEquals(LimitHit.SIZE, small.limit)
        assertEquals(2, small.entries.size)
    }

    @Test fun atributosRaros() {
        val odd = """
            #EXTM3U
            #EXTINF:-1 TVG-ID='comillas.simples' tvg-logo=https://img.example/sin-comillas.png group-title="Cine, series y más" tvg-name="",Película, con coma
            https://tv.example/a.m3u8
            #EXTINF:-1 tvg-name="L'Équipe" group-title="  | DEPORTES |  ",L'Équipe 21
            https://tv.example/b.m3u8
            #EXTINF:-1 tvg-id="x",
            https://tv.example/sin-nombre/c.ts
            #EXTINF:-1,Con grupo aparte
            #EXTGRP:Música
            https://tv.example/d.m3u8
            #EXTINF:abc,Duración rara
            https://tv.example/e.m3u8
        """.trimIndent()
        val r = M3uParser.parse(odd)
        assertEquals(5, r.entries.size)
        val a = r.entries[0]
        assertEquals("comillas.simples", a.tvgId)
        assertEquals("https://img.example/sin-comillas.png", a.logo)
        assertEquals("Cine, series y más", a.group)
        assertEquals("Película, con coma", a.name)
        assertNull("tvg-name vacío no cuenta", a.tvgName)
        assertEquals("L'Équipe 21", r.entries[1].name)
        assertEquals("DEPORTES", r.entries[1].group)
        assertEquals("tv.example · c.ts", r.entries[2].name)
        assertEquals("Música", r.entries[3].group)
        assertEquals(-1.0, r.entries[4].duration, 0.0)
    }

    @Test fun limitesDeEntradas() {
        val sb = StringBuilder("#EXTM3U\n")
        repeat(10) { sb.append("#EXTINF:-1,C$it\nhttps://tv.example/$it.m3u8\n") }
        val r = M3uParser.parse(sb.toString(), M3uLimits(maxEntries = 5))
        assertEquals(5, r.entries.size)
        assertEquals(LimitHit.ENTRIES, r.limit)
    }

    @Test fun cienMilEntradasSeLeenRapidoYSeCortan() {
        val sb = StringBuilder("#EXTM3U\n")
        repeat(100_010) { sb.append("#EXTINF:-1 group-title=\"G${it % 50}\",Canal $it\nhttps://tv.example/c/$it.ts\n") }
        val t0 = System.nanoTime()
        val r = M3uParser.parse(sb.toString())
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(100_000, r.entries.size)
        assertEquals(LimitHit.ENTRIES, r.limit)
        assertTrue("tardó $ms ms", ms < 20_000)
    }

    @Test fun duplicadosPorUrlNormalizadaSinPerderNombresNiLogos() {
        val dup = """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://img.example/a1.png" group-title="Noticias",Noticias 24
            https://TV.Example:443/news/index.m3u8
            #EXTINF:-1 tvg-logo="https://img.example/a2.png" group-title="noticias",Noticias 24 HD
            https://tv.example/news/index.m3u8#frag
            #EXTINF:-1,Noticias (copia)
            https://tv.example/news/index.m3u8
            #EXTINF:-1,Otro
            https://tv.example/news/INDEX.m3u8
        """.trimIndent()
        val p = IptvImporter.analyze(dup)
        assertEquals(2, p.entries.size)
        assertEquals(2, p.duplicatesMerged)
        val first = p.entries[0]
        assertEquals("Noticias 24", first.name)
        assertEquals(listOf("Noticias 24 HD", "Noticias (copia)"), first.altNames)
        assertEquals("https://img.example/a1.png", first.logo)
        assertEquals(listOf("https://img.example/a2.png"), first.altLogos)
        assertEquals("La ruta distingue mayúsculas", "Otro", p.entries[1].name)
        assertEquals("http://tv.example/x", IptvNormalize.urlKey("HTTP://TV.EXAMPLE:80/x"))
        assertEquals(IptvNormalize.urlKey("https://tv.example/a?b=1"), IptvNormalize.urlKey("https://tv.example/a?b=1&#x"))
    }

    @Test fun categoriasYNombresNormalizados() {
        val list = """
            #EXTM3U
            #EXTINF:-1 group-title="Deportes",A
            https://tv.example/a
            #EXTINF:-1 group-title="DEPORTES ",B
            https://tv.example/b
            #EXTINF:-1 group-title="| deportes |",C
            https://tv.example/c
            #EXTINF:-1 group-title="Infantil",   Dibujos    animados${"​"}
            https://tv.example/d
        """.trimIndent()
        val p = IptvImporter.analyze(list)
        assertEquals(listOf("Deportes", "Deportes", "Deportes", "Infantil"), p.entries.map { it.group })
        assertEquals("Dibujos animados", p.entries[3].name)
        assertEquals("deportes", IptvNormalize.key("  DEPÓRTES "))
    }
}
