package com.allthis.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream

class SecureStreamTest {
    private val pwd = "mi clave de recuperación".toCharArray()
    private fun data(n: Int) = ByteArray(n) { ((it * 131 + 7) % 256).toByte() }

    private fun enc(plain: ByteArray, password: CharArray = pwd): ByteArray {
        val bo = ByteArrayOutputStream()
        SecureStream.encrypt(bo, password, iterations = 1000).use { out ->
            // Escritura irregular para ejercitar los límites de bloque.
            var i = 0; var step = 1
            while (i < plain.size) { val k = minOf(step, plain.size - i); out.write(plain, i, k); i += k; step = (step * 3) % 70_001 + 1 }
        }
        return bo.toByteArray()
    }

    private fun dec(bytes: ByteArray, password: CharArray = pwd) = SecureStream.decrypt(bytes.inputStream(), password).use { it.readBytes() }

    private fun expect(kind: SecureStreamException.Kind, block: () -> Unit) {
        try { block(); fail("Se esperaba $kind") } catch (e: SecureStreamException) { assertEquals(kind, e.kind) }
    }

    @Test fun `ida y vuelta con tamaños vacíos, exactos y de varios bloques`() {
        for (n in listOf(0, 1, SecureStream.CHUNK - 1, SecureStream.CHUNK, SecureStream.CHUNK + 1, 3 * SecureStream.CHUNK + 123)) {
            val p = data(n)
            assertArrayEquals("n=$n", p, dec(enc(p)))
        }
    }

    @Test fun `la misma entrada cifrada dos veces produce resultados distintos`() {
        val p = data(500)
        assert(!enc(p).contentEquals(enc(p)))
    }

    @Test fun `contraseña incorrecta se detecta`() {
        val c = enc(data(1000))
        expect(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT) { dec(c, "otra cosa distinta".toCharArray()) }
    }

    @Test fun `archivo truncado se detecta aunque corte justo entre bloques`() {
        val c = enc(data(3 * SecureStream.CHUNK))
        val headerAndOneChunk = 38 + 5 + SecureStream.CHUNK + 16
        expect(SecureStreamException.Kind.TRUNCATED) { dec(c.copyOf(headerAndOneChunk)) }
        expect(SecureStreamException.Kind.TRUNCATED) { dec(c.copyOf(c.size - 3)) }
    }

    @Test fun `byte alterado o bloques reordenados se detectan`() {
        val c = enc(data(2 * SecureStream.CHUNK + 10))
        val tampered = c.copyOf().also { it[it.size - 40] = (it[it.size - 40] + 1).toByte() }
        expect(SecureStreamException.Kind.CORRUPT) { dec(tampered) }
        // Intercambiar los dos primeros bloques completos.
        val h = 38; val blk = 5 + SecureStream.CHUNK + 16
        val swapped = c.copyOf()
        System.arraycopy(c, h + blk, swapped, h, blk)
        System.arraycopy(c, h, swapped, h + blk, blk)
        expect(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT) { dec(swapped) }
        // Cabecera alterada (iteraciones) invalida todo.
        val hdr = c.copyOf().also { it[13] = (it[13] + 1).toByte() }
        try { dec(hdr); fail() } catch (e: SecureStreamException) { }
        // Basura al final.
        expect(SecureStreamException.Kind.CORRUPT) { dec(c + byteArrayOf(1, 2, 3)) }
    }

    @Test fun `archivo ajeno se rechaza y la clave directa funciona`() {
        expect(SecureStreamException.Kind.NOT_ALLTHIS) { dec("PK\u0003\u0004 no es nuestro formato, es un zip".toByteArray()) }
        val key = SecureStream.newRawKey()
        val bo = ByteArrayOutputStream()
        SecureStream.encrypt(bo, key).use { it.write(data(70_000)) }
        assertArrayEquals(data(70_000), SecureStream.decrypt(bo.toByteArray().inputStream(), key).readBytes())
        expect(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT) { SecureStream.decrypt(bo.toByteArray().inputStream(), SecureStream.newRawKey()).readBytes() }
        expect(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT) { dec(bo.toByteArray()) }
    }

    @Test fun `política de contraseña`() {
        assertNotNull(PasswordPolicy.problem("corta"))
        assertNotNull(PasswordPolicy.problem("aaaaaaaaaaaa"))
        assertNotNull(PasswordPolicy.problem("1234567890"))
        assertNotNull(PasswordPolicy.problem("buena clave 2026", "otra"))
        assertNull(PasswordPolicy.problem("buena clave 2026", "buena clave 2026"))
    }
}
