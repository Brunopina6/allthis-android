package com.allthis.core.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Credenciales FICTICIAS: «pepe» / «S3creta!» nunca pueden aparecer en pantalla, toString ni registros. */
class SecretsAndOcrTest {
    private val pass = "S3creta!"

    @Test fun detectaYEnmascaraCredenciales() {
        assertEquals("http://•••@tv.example:8080/live.m3u8", UrlSecrets.mask("http://pepe:$pass@tv.example:8080/live.m3u8"))
        assertEquals(
            "http://tv.example:8080/get.php?username=•••&password=•••&type=m3u_plus&output=ts",
            UrlSecrets.mask("http://tv.example:8080/get.php?username=pepe&password=$pass&type=m3u_plus&output=ts"),
        )
        assertEquals("http://tv.example/live/•••/•••/1234.ts", UrlSecrets.mask("http://tv.example/live/pepe/$pass/1234.ts"))
        assertEquals("http://tv.example/movie/•••/•••/55.mkv", UrlSecrets.mask("http://tv.example/movie/pepe/$pass/55.mkv"))
        assertEquals("http://tv.example:8000/•••/•••/1234", UrlSecrets.mask("http://tv.example:8000/pepe/$pass/1234"))
        assertEquals("https://cdn.example/a.m3u8?token=•••&lang=es", UrlSecrets.mask("https://cdn.example/a.m3u8?token=abc123&lang=es"))
        assertEquals("https://cdn.example/a.m3u8?API_KEY=•••", UrlSecrets.mask("https://cdn.example/a.m3u8?API_KEY=zzz"))
        // Sin secretos: no cambia.
        val plain = "https://tv.example/canales/noticias/index.m3u8?lang=es"
        assertEquals(plain, UrlSecrets.mask(plain))
        assertFalse(UrlSecrets.hasSecrets(plain))
        assertTrue(UrlSecrets.hasSecrets("http://pepe:$pass@tv.example/"))
    }

    @Test fun ningunaContrasenaSaleEnToStringNiEnTextos() {
        val url = "http://pepe:$pass@tv.example/live/pepe/$pass/1.ts?password=$pass"
        val entry = IptvEntry("Canal", url, attributes = mapOf("x-url" to url), logo = "https://img.example/l.png?token=$pass")
        val channel = IptvChannel("c1", entry)
        val playlist = IptvPlaylist("p1", "Mi lista", 0, ImportSource.PASTE, listOf(channel), epgUrls = listOf("http://tv.example/xmltv.php?username=pepe&password=$pass"))
        listOf(entry.toString(), channel.toString(), playlist.toString(), entry.maskedUrl).forEach {
            assertFalse(it, it.contains(pass)); assertFalse(it, it.contains("pepe"))
        }
        // Líneas inválidas: se guardan ya enmascaradas.
        val bad = M3uParser.parse("#EXTM3U\nhttp://pepe:$pass@tv.example/con espacio.ts\n")
        assertFalse(bad.invalid.single().preview.contains(pass))
        assertFalse(bad.invalid.toString().contains(pass))
        // Resultados de error: nunca el mensaje de la excepción (puede llevar la URL).
        val err = StreamChecker.errorText(java.net.ConnectException("connect to http://pepe:$pass@tv.example failed"))
        assertFalse(err.contains(pass))
    }

    @Test fun textoLibreYCampoEditableEnmascarados() {
        val text = "Tus datos de acceso:\nUsuario: pepe\nContraseña: $pass\nLista: http://tv.example/get.php?username=pepe&password=$pass&type=m3u"
        val masked = UrlSecrets.maskText(text)
        assertFalse(masked, masked.contains(pass))
        assertFalse(masked, masked.contains("pepe"))
        val visual = UrlSecrets.visualMask(text)
        assertEquals("misma longitud para poder editar", text.length, visual.length)
        assertFalse(visual.contains(pass))
        assertTrue(visual.contains("http://tv.example/get.php?username=••••&password=••••••••&type=m3u"))
    }

    @Test fun quitarCredencialesParaExportar() {
        assertEquals("http://tv.example:8080/live.m3u8", UrlSecrets.strip("http://pepe:$pass@tv.example:8080/live.m3u8"))
        assertEquals("http://tv.example/get.php?type=m3u_plus", UrlSecrets.strip("http://tv.example/get.php?username=pepe&password=$pass&type=m3u_plus"))
        assertEquals("http://tv.example/live/usuario/clave/1234.ts", UrlSecrets.strip("http://tv.example/live/pepe/$pass/1234.ts"))
        assertEquals("https://cdn.example/a.m3u8", UrlSecrets.strip("https://cdn.example/a.m3u8?token=abc"))

        val ch = listOf(IptvChannel("1", IptvEntry("Uno", "http://pepe:$pass@tv.example/1.m3u8", group = "Gen\"eral", tvgId = "uno")))
        val epg = listOf("http://tv.example/xmltv.php?username=pepe&password=$pass")
        val safe = M3uWriter.write("Mi lista", ch, epg)
        assertFalse("por defecto SIN credenciales", safe.contains(pass) || safe.contains("pepe"))
        assertTrue(safe.startsWith("#EXTM3U url-tvg=\"http://tv.example/xmltv.php\""))
        assertTrue(safe.contains("#EXTINF:-1 tvg-id=\"uno\" group-title=\"Gen'eral\",Uno\nhttp://tv.example/1.m3u8\n"))
        val full = M3uWriter.write("Mi lista", ch, epg, includeCredentials = true)
        assertTrue(full.contains("http://pepe:$pass@tv.example/1.m3u8"))
        // Lo exportado se vuelve a leer igual.
        assertEquals(1, M3uParser.parse(full).entries.size)
    }

    @Test fun extraccionDeTextoOcrImperfecto() {
        val ocr = """
            Captura del correo del proveedor
            Lista: hxxp://tv.example/lista.m3u .
            Copia: h t t p s : / / cdn.example/b/index.m3u8,
            Otra: http//tv2.example/c.m3u8 y https:/tv3.example/d.m3u8
            Partida: http://tv4.example/carpeta/
            larga/e.m3u8
            Defang: http://tv5[.]example/f.ts
            (http://tv6.example/g.m3u8)
        """.trimIndent()
        val r = UrlExtractor.extract(ocr)
        assertTrue(r.corrected)
        assertEquals(
            listOf(
                "http://tv.example/lista.m3u", "https://cdn.example/b/index.m3u8", "http://tv2.example/c.m3u8",
                "https://tv3.example/d.m3u8", "http://tv4.example/carpeta/larga/e.m3u8", "http://tv5.example/f.ts", "http://tv6.example/g.m3u8",
            ),
            r.urls,
        )
    }

    @Test fun loDudosoNoSeInventa() {
        // Un espacio en mitad del servidor es ambiguo: no se une, el usuario lo corrige a mano.
        val r = UrlExtractor.extract("Mira http://tv .example/a.m3u8 y httpx://raro.example")
        assertFalse(r.urls.any { it.contains("tv.example/a.m3u8") })
        assertFalse(r.urls.any { it.contains("raro") })
        // Un texto correcto no se toca.
        val ok = "Lista https://tv.example/a.m3u8"
        assertFalse(UrlExtractor.extract(ok).corrected)
    }

    @Test fun importarTextoOcrComoLista() {
        val text = "Tu lista: hxxp://tv.example/get.php?username=pepe&password=$pass&type=m3u\nOtra: http://tv.example/get.php?username=pepe&password=$pass&type=m3u"
        val p = IptvImporter.analyze(text, fromOcr = true)
        assertFalse(p.wasM3u)
        assertTrue(p.corrected)
        assertEquals(1, p.entries.size)
        assertEquals(1, p.duplicatesMerged)
        assertEquals(1, p.withSecrets)
        assertFalse(p.entries.single().name.contains(pass))
        // Una captura de una M3U también se lee como M3U (y se corrigen sus URL).
        val m3u = IptvImporter.analyze("#EXTM3U\n#EXTINF:-1,Uno\nhxxps://tv.example/1.m3u8\n", fromOcr = true)
        assertTrue(m3u.wasM3u)
        assertEquals("https://tv.example/1.m3u8", m3u.entries.single().url)
    }
}
