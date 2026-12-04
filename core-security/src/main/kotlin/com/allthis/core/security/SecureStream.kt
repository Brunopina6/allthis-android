package com.allthis.core.security

import java.io.DataInputStream
import java.io.EOFException
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class SecureStreamException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { NOT_ALLTHIS, UNSUPPORTED_VERSION, WRONG_KEY_OR_CORRUPT, CORRUPT, TRUNCATED }
}

/**
 * Cifrado de flujos por bloques con AES-256-GCM (construcción tipo STREAM), sin cargar el contenido en memoria.
 *
 * Formato:
 * ```
 * MAGIC "ALLTHIS1" (8) | versión (1) | kdf (1: 0 = clave directa, 1 = PBKDF2-HMAC-SHA256) | iteraciones (4) | sal (16) | prefijo nonce (8)
 * bloques: marca (1: 0 = sigue, 1 = último) | longitud (4) | texto cifrado + etiqueta (16)
 * ```
 * Nonce de cada bloque = prefijo (8) ‖ contador (4). AAD = cabecera ‖ contador ‖ marca.
 * Así se detectan contraseñas erróneas, alteraciones, bloques reordenados y archivos truncados.
 */
object SecureStream {
    private val MAGIC = "ALLTHIS1".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    private const val KDF_RAW: Byte = 0
    private const val KDF_PBKDF2: Byte = 1
    /** OWASP (2023) recomienda ≥ 600 000 para PBKDF2-HMAC-SHA256. Las copias antiguas guardan su propio número. */
    const val DEFAULT_ITERATIONS = 600_000
    const val CHUNK = 64 * 1024
    private const val TAG_BITS = 128
    private const val HEADER = 8 + 1 + 1 + 4 + 16 + 8
    private val random = SecureRandom()

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally { spec.clearPassword() }
    }

    fun newRawKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    /** Cifra con contraseña. Cerrar el flujo devuelto escribe el último bloque (y cierra [out]). */
    fun encrypt(out: OutputStream, password: CharArray, iterations: Int = DEFAULT_ITERATIONS): OutputStream {
        val salt = ByteArray(16).also(random::nextBytes)
        return start(out, deriveKey(password, salt, iterations), KDF_PBKDF2, iterations, salt)
    }

    /** Cifra con una clave de 32 bytes (bóveda, copias de seguridad internas). */
    fun encrypt(out: OutputStream, rawKey: ByteArray): OutputStream =
        start(out, SecretKeySpec(rawKey.copyOf(), "AES"), KDF_RAW, 0, ByteArray(16))

    private fun start(out: OutputStream, key: SecretKey, kdf: Byte, iterations: Int, salt: ByteArray): OutputStream {
        val prefix = ByteArray(8).also(random::nextBytes)
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(VERSION).put(kdf).putInt(iterations).put(salt).put(prefix).array()
        out.write(header)
        return EncryptingStream(out, key, header, prefix)
    }

    /** Lee la cabecera para saber si es un archivo cifrado de AllThis y si usa contraseña. */
    fun peek(input: InputStream): Header {
        val h = ByteArray(HEADER)
        try { DataInputStream(input).readFully(h) } catch (e: EOFException) { throw SecureStreamException(SecureStreamException.Kind.NOT_ALLTHIS, "No es un archivo de AllThis") }
        return parseHeader(h)
    }

    class Header internal constructor(val raw: ByteArray, val usesPassword: Boolean, val iterations: Int, val salt: ByteArray, val prefix: ByteArray)

    private fun parseHeader(h: ByteArray): Header {
        if (!h.copyOfRange(0, 8).contentEquals(MAGIC)) throw SecureStreamException(SecureStreamException.Kind.NOT_ALLTHIS, "No es un archivo de AllThis")
        if (h[8] != VERSION) throw SecureStreamException(SecureStreamException.Kind.UNSUPPORTED_VERSION, "Formato de una versión más nueva de AllThis")
        val b = ByteBuffer.wrap(h, 10, HEADER - 10)
        val iterations = b.int
        val salt = ByteArray(16).also { b.get(it) }
        val prefix = ByteArray(8).also { b.get(it) }
        return Header(h, h[9] == KDF_PBKDF2, iterations, salt, prefix)
    }

    fun decrypt(input: InputStream, password: CharArray): InputStream {
        val header = peek(input)
        if (!header.usesPassword) throw SecureStreamException(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT, "Este archivo no usa contraseña")
        if (header.iterations !in 1..10_000_000) throw SecureStreamException(SecureStreamException.Kind.CORRUPT, "Cabecera dañada")
        return DecryptingStream(input, deriveKey(password, header.salt, header.iterations), header)
    }

    fun decrypt(input: InputStream, rawKey: ByteArray): InputStream {
        val header = peek(input)
        if (header.usesPassword) throw SecureStreamException(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT, "Este archivo requiere contraseña")
        return DecryptingStream(input, SecretKeySpec(rawKey.copyOf(), "AES"), header)
    }

    private fun nonce(prefix: ByteArray, counter: Int) = ByteBuffer.allocate(12).put(prefix).putInt(counter).array()
    private fun aad(header: ByteArray, counter: Int, last: Boolean) = ByteBuffer.allocate(header.size + 5).put(header).putInt(counter).put(if (last) 1 else 0).array()

    private class EncryptingStream(out: OutputStream, private val key: SecretKey, private val header: ByteArray, private val prefix: ByteArray) : FilterOutputStream(out) {
        private val buf = ByteArray(CHUNK)
        private var n = 0
        private var counter = 0
        private var closed = false

        override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            check(!closed) { "Flujo cerrado" }
            var o = off; var l = len
            while (l > 0) {
                if (n == CHUNK) emit(last = false)
                val k = minOf(l, CHUNK - n)
                System.arraycopy(b, o, buf, n, k)
                n += k; o += k; l -= k
            }
        }

        private fun emit(last: Boolean) {
            if (counter == Int.MAX_VALUE) throw IllegalStateException("Archivo demasiado grande")
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, counter)))
            c.updateAAD(aad(header, counter, last))
            val ct = c.doFinal(buf, 0, n)
            out.write(if (last) 1 else 0)
            out.write(ByteBuffer.allocate(4).putInt(ct.size).array())
            out.write(ct)
            counter++; n = 0
        }

        override fun flush() { out.flush() }
        override fun close() {
            if (closed) return
            closed = true
            try { emit(last = true); out.flush() } finally { buf.fill(0); out.close() }
        }
    }

    private class DecryptingStream(private val input: InputStream, private val key: SecretKey, private val header: Header) : InputStream() {
        private val din = DataInputStream(input)
        private var plain = ByteArray(0)
        private var pos = 0
        private var counter = 0
        private var done = false

        private fun next(): Boolean {
            if (done) return false
            val flag = din.read()
            if (flag < 0) throw SecureStreamException(SecureStreamException.Kind.TRUNCATED, "El archivo está incompleto")
            if (flag > 1) throw SecureStreamException(SecureStreamException.Kind.CORRUPT, "El archivo está dañado")
            val len = try { din.readInt() } catch (e: EOFException) { throw SecureStreamException(SecureStreamException.Kind.TRUNCATED, "El archivo está incompleto") }
            if (len < 16 || len > CHUNK + 16) throw SecureStreamException(SecureStreamException.Kind.CORRUPT, "El archivo está dañado")
            val ct = ByteArray(len)
            try { din.readFully(ct) } catch (e: EOFException) { throw SecureStreamException(SecureStreamException.Kind.TRUNCATED, "El archivo está incompleto") }
            val last = flag == 1
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(header.prefix, counter)))
            c.updateAAD(aad(header.raw, counter, last))
            plain = try { c.doFinal(ct) } catch (e: AEADBadTagException) {
                if (counter == 0) throw SecureStreamException(SecureStreamException.Kind.WRONG_KEY_OR_CORRUPT, "Contraseña incorrecta o archivo dañado")
                throw SecureStreamException(SecureStreamException.Kind.CORRUPT, "El archivo está dañado")
            }
            pos = 0; counter++
            if (last) {
                done = true
                if (din.read() >= 0) throw SecureStreamException(SecureStreamException.Kind.CORRUPT, "Datos inesperados al final del archivo")
            }
            return true
        }

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= plain.size) { if (!next()) return -1 }
            val k = minOf(len, plain.size - pos)
            System.arraycopy(plain, pos, b, off, k)
            pos += k
            return k
        }

        override fun close() { plain.fill(0); input.close() }
    }
}
