package com.allthis.core.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream

/** Cliente de Drive contra un servidor simulado en memoria: sin red ni cuenta real. */
@RunWith(RobolectricTestRunner::class)
class DriveApiTest {
    private val sent = mutableListOf<HttpReq>()
    private val bodies = mutableListOf<ByteArray>()

    private fun api(handler: (HttpReq) -> HttpRes) = DriveApi({ req ->
        sent += req
        req.writeBody?.let { w -> bodies += ByteArrayOutputStream().also(w).toByteArray() }
        handler(req)
    }) { "tok" }

    private fun file(id: String, name: String, createdAt: Long, size: Long = 10) =
        """{"id":"$id","name":"$name","size":"$size","modifiedTime":"2026-12-05T10:00:00Z","appProperties":{"createdAt":"$createdAt","appVersion":"0.9.3"}}"""

    @Test fun `lista solo copias de AllThis, de la mas nueva a la mas vieja, siguiendo paginas`() {
        val a = api { r ->
            if ("pageToken" !in r.url) HttpRes(200, null, """{"nextPageToken":"p2","files":[${file("1", "AllThis-copia-20261201-100000.allthis", 100)},${file("x", "otra-cosa.txt", 999)}]}""")
            else HttpRes(200, null, """{"files":[${file("2", "AllThis-copia-20261205-100000.allthis", 500)}]}""")
        }
        val l = a.list()
        assertEquals(listOf("2", "1"), l.map { it.id })
        assertEquals("0.9.3", l[0].appVersion)
        assertTrue(sent.all { it.url.contains("spaces=appDataFolder") && it.headers["Authorization"] == "Bearer tok" })
    }

    @Test fun `subida reanudable a la carpeta privada con el contenido completo`() {
        val content = ByteArray(1000) { it.toByte() }
        val a = api { r ->
            when (r.method) {
                "POST" -> HttpRes(200, "https://upload.example/session1", "")
                "PUT" -> HttpRes(200, null, file("n1", "AllThis-copia-20261205-120000.allthis", 42, 1000))
                else -> HttpRes(500, null, "")
            }
        }
        val up = a.upload("AllThis-copia-20261205-120000.allthis", 42, "0.9.3", content.size.toLong()) { content.inputStream() }
        assertEquals("n1", up.id)
        assertEquals(42, up.createdAt)
        val meta = String(bodies[0])
        assertTrue(meta.contains("appDataFolder") && meta.contains("\"createdAt\":\"42\""))
        assertEquals("1000", sent[0].headers["X-Upload-Content-Length"])
        assertEquals("https://upload.example/session1", sent[1].url)
        assertTrue(bodies[1].contentEquals(content))
    }

    @Test fun `errores de Google con mensajes claros`() {
        fun err(code: Int, reason: String) = api { HttpRes(code, null, """{"error":{"errors":[{"reason":"$reason"}]}}""") }
        try { err(401, "authError").list(); fail() } catch (e: DriveException) { assertTrue(e.authExpired) }
        try { err(403, "storageQuotaExceeded").list(); fail() } catch (e: DriveException) { assertTrue(e.message!!.contains("lleno")); assertFalse(e.authExpired) }
        try { err(403, "insufficientPermissions").list(); fail() } catch (e: DriveException) { assertTrue(e.authExpired) }
        try { err(503, "backendError").list(); fail() } catch (e: DriveException) { assertTrue(e.message!!.contains("reintentará")) }
    }

    @Test fun `rotacion conserva las mas recientes y nunca toca otros archivos`() {
        val files = (1..7).map { CloudFile("$it", "AllThis-copia-2026120$it-100000.allthis", 1, it.toLong(), "") } +
            CloudFile("z", "notas.txt", 1, 0, "")
        assertEquals(listOf("2", "1"), DriveApi.toDelete(files, 5).map { it.id })
        assertTrue(DriveApi.toDelete(files, 0).none { it.id == "7" || it.id == "z" })
    }

    @Test fun `descarga escribe el contenido y borrar usa el id`() {
        val a = api { r -> if (r.method == "GET") { r.sink!!.write(byteArrayOf(1, 2, 3)); HttpRes(200, null, "") } else HttpRes(204, null, "") }
        val out = ByteArrayOutputStream()
        a.download("abc", out)
        assertTrue(out.toByteArray().contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(sent[0].url.endsWith("/files/abc?alt=media"))
        a.delete("abc")
        assertEquals("DELETE", sent[1].method)
    }
}
