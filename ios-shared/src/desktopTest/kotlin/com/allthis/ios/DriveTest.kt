package com.allthis.ios

import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.DriveSync
import com.allthis.ios.data.GoogleDrive
import com.allthis.ios.data.Http
import com.allthis.ios.data.OpenedBackup
import com.allthis.ios.data.SecureBytes
import com.allthis.ios.data.SecureStreamReader
import com.allthis.ios.data.SecureStreamWriter
import com.allthis.ios.data.Store
import com.allthis.ios.data.WebAuth
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Copias en Google Drive con un Google simulado: OAuth con PKCE, subir cifrado, rotación, listar y restaurar. */
class DriveTest {
    private val client = "123-abc.apps.googleusercontent.com"
    private var now = 1_797_724_800_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-drive").toFile().path)
        Http.handler = null; Http.log.clear(); WebAuth.answer = null
    }

    @Test fun pkceComoElRfc() {
        // Ejemplo del RFC 7636, apéndice B.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", GoogleDrive.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertEquals("com.googleusercontent.apps.123-abc", GoogleDrive.scheme(client))
        assertEquals("4/0Ab c", GoogleDrive.codeFrom("com.googleusercontent.apps.123-abc:/oauth2redirect?state=s1&code=4%2F0Ab+c&scope=x", "s1"))
        assertNull(GoogleDrive.codeFrom("x:/r?state=otro&code=1", "s1"))
        assertEquals("AllThis-iPhone-20261220-", GoogleDrive.backupName(now).take(24))
    }

    @Test fun cifradoQueAbreJavaComoAndroid() {
        val plain = ByteArray(150_000) { (it * 7).toByte() }
        val enc = SecureStreamWriter.encrypt(plain, "clave de prueba", SecureBytes::next, iterations = 1000)
        assertContentEquals(plain, SecureStreamReader.decrypt(enc, "clave de prueba"))
        assertContentEquals(plain, javaDecrypt(enc, "clave de prueba"))
    }

    @Test fun conectarSubirListarYRestaurar() {
        val store = Store()
        store.saveNote(null, "Nota para Drive", "texto")
        val uploaded = mutableMapOf<String, ByteArray>()
        val names = mutableMapOf<String, String>()
        var tokenCalls = 0
        WebAuth.answer = { url ->
            assertTrue(url.contains("code_challenge_method=S256") && url.contains("drive.appdata"))
            val state = url.substringAfter("state=").substringBefore('&')
            "com.googleusercontent.apps.123-abc:/oauth2redirect?state=$state&code=CODE1"
        }
        Http.handler = { method, url, headers, body ->
            when {
                url == GoogleDrive.TOKEN -> {
                    tokenCalls++
                    val b = body!!.decodeToString()
                    if (b.contains("grant_type=authorization_code")) { assertTrue(b.contains("code=CODE1") && b.contains("code_verifier=")); 200 to """{"access_token":"A1","refresh_token":"R1","expires_in":3600}""".toByteArray() }
                    else { assertTrue(b.contains("refresh_token=R1")); 200 to """{"access_token":"A2","expires_in":3600}""".toByteArray() }
                }
                method == "POST" && url.startsWith(GoogleDrive.UPLOAD) -> {
                    assertTrue(headers["Authorization"]!!.startsWith("Bearer A"))
                    val text = String(body!!, Charsets.ISO_8859_1)
                    val name = Regex("\"name\":\"([^\"]+)\"").find(text)!!.groupValues[1]
                    assertTrue(text.contains("appDataFolder"))
                    // Solo sube el archivo cifrado: el texto de la nota no aparece.
                    assertTrue(!text.contains("Nota para Drive") && text.contains("ALLTHIS1"))
                    val id = "f${uploaded.size}"
                    uploaded[id] = body.copyOfRange(text.indexOf("ALLTHIS1"), text.lastIndexOf("\r\n--"))
                    names[id] = name
                    200 to """{"id":"$id"}""".toByteArray()
                }
                method == "GET" && url.contains("/files?") -> 200 to ("""{"files":[""" + names.entries.joinToString(",") { (id, n) -> """{"id":"$id","name":"$n","size":"${uploaded[id]!!.size}"}""" } +
                    """,{"id":"and1","name":"AllThis-copia-20261201-090000.allthis","size":"10"},{"id":"x","name":"otra-cosa.txt"}]}""").toByteArray()
                method == "GET" && url.endsWith("?alt=media") -> uploaded[url.substringAfter("/files/").substringBefore('?')]?.let { 200 to it } ?: (404 to null)
                method == "DELETE" -> { names.remove(url.substringAfterLast('/')); 204 to null }
                else -> 500 to null
            }
        }
        val drive = DriveSync(client) { now }
        var err: String? = "sin respuesta"
        drive.connect { err = it }
        assertNull(err); assertTrue(drive.connected)

        val enc = SecureStreamWriter.encrypt(store.exportJson().encodeToByteArray(), "mi clave segura", SecureBytes::next, iterations = 1000)
        repeat(7) { i -> now += 1000L * (i + 1); drive.upload(enc) { err = it }; assertNull(err) }
        // Al pasar una hora se renueva el permiso con el refresh token.
        now += 3_600_000
        var list: List<GoogleDrive.DriveFile>? = null
        drive.list { l, e -> list = l; err = e }
        assertNull(err)
        assertEquals(2, tokenCalls)
        // Se quedan las 5 copias más recientes del iPhone y la de Android no se toca; lo que no es una copia no aparece.
        assertEquals(5, list!!.count { !it.fromAndroid })
        assertEquals(1, list!!.count { it.fromAndroid })

        var bytes: ByteArray? = null
        drive.download(list!!.first { !it.fromAndroid }) { b, e -> bytes = b; err = e }
        val opened = AndroidImport.open(assertNotNull(bytes), "mi clave segura")
        assertTrue(opened is OpenedBackup.IPhone)
        val other = Store("otro.json")
        other.importJson((opened as OpenedBackup.IPhone).json)
        assertEquals(listOf("Nota para Drive"), other.data.value.notes.map { it.title })

        drive.disconnect()
        assertTrue(!drive.connected)
        assertTrue(!DriveSync(client) { now }.connected)
    }

    @Test fun sinConfigurarLoDice() {
        var err: String? = null
        DriveSync("") { now }.connect { err = it }
        assertEquals("Falta configurar el cliente de Google para iPhone.", err)
    }

    /** Descifrado con las clases de Java, exactamente como `SecureStream.decrypt` de Android. */
    private fun javaDecrypt(bytes: ByteArray, password: String): ByteArray {
        val input = ByteArrayInputStream(bytes)
        val header = input.readNBytes(38)
        val b = ByteBuffer.wrap(header, 10, 28)
        val iterations = b.int
        val salt = ByteArray(16).also { b.get(it) }; val prefix = ByteArray(8).also { b.get(it) }
        val key = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded, "AES")
        val out = java.io.ByteArrayOutputStream()
        var counter = 0
        while (true) {
            val flag = input.read()
            val len = ByteBuffer.wrap(input.readNBytes(4)).int
            val ct = input.readNBytes(len)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ByteBuffer.allocate(12).put(prefix).putInt(counter).array()))
            c.updateAAD(ByteBuffer.allocate(43).put(header).putInt(counter).put(flag.toByte()).array())
            out.write(c.doFinal(ct)); counter++
            if (flag == 1) break
        }
        return out.toByteArray()
    }
}
