package com.allthis.ios.adb

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Clave pública RSA: módulo (big endian, sin signo) y exponente. */
internal class RsaPublic(val modulus: ByteArray, val exponent: Int)

/**
 * Claves ADB de AllThis: una RSA-2048 por equipo, creada y guardada en el Llavero de iOS (la privada no sale nunca de
 * él: se firma con Security.framework). En el ordenador (pruebas) se usa una clave de Java en memoria.
 */
internal expect object AdbKeyStore {
    /** Clave pública del equipo [id]; si no existe y [create], se genera. null = no hay o no se pudo crear. */
    fun publicKey(id: String, create: Boolean): RsaPublic?
    /** Firma PKCS#1 v1.5 del token de 20 bytes de adbd tratado como resumen SHA-1 (lo que comprueba `RSA_verify`). */
    fun sign(id: String, token: ByteArray): ByteArray?
    /** Firma RSA PKCS#1 v1.5 con SHA-256 de [data] (para el certificado TLS autofirmado). */
    fun signSha256(id: String, data: ByteArray): ByteArray?
    /** Revoca: borra la clave del Llavero. Después de esto ese TV ya no reconoce al iPhone. */
    fun delete(id: String): Boolean
}

/** Firma del intercambio AUTH para un equipo concreto. */
internal interface AdbSigner {
    fun publicKeyLine(): String
    fun sign(token: ByteArray): ByteArray?
}

internal class KeychainSigner(private val id: String) : AdbSigner {
    override fun publicKeyLine(): String = AdbKeyFormat.publicKeyLine(AdbKeyStore.publicKey(id, create = true) ?: throw AdbUnavailableException("No se pudo crear la clave en el Llavero"))
    override fun sign(token: ByteArray): ByteArray? {
        // Primera vez con este equipo: se crea la clave antes de firmar.
        if (AdbKeyStore.publicKey(id, create = true) == null) return null
        return AdbKeyStore.sign(id, token)
    }
}

/**
 * Formato de clave pública de adbd: estructura `RSAPublicKey` de mincrypt (524 bytes, little endian) en Base64 seguida
 * de « allthis@iphone». Es lo que el TV guarda en /data/misc/adb/adb_keys y cuya huella MD5 enseña en su diálogo.
 */
internal object AdbKeyFormat {
    private const val words = 64 // 2048 bits / 32
    const val comment = "allthis@iphone"

    /** len, n0inv, n[64], rr[64], e. Sin BigInteger: aritmética propia de 32 bits por palabra. */
    fun struct(pub: RsaPublic): ByteArray {
        val n = toWords(pub.modulus)
        require(n[0] and 1L == 1L) { "El módulo RSA debe ser impar" }
        // n0inv = -(n^-1) mod 2^32 por Newton (cada paso duplica los bits correctos).
        val n0 = n[0]
        var x = n0
        repeat(5) { x = (x * (2 - n0 * x)) and MASK }
        val n0inv = ((-x) and MASK).toInt()
        // rr = (2^2048)^2 mod n = 2^4096 mod n, duplicando y restando.
        val r = LongArray(words + 1)
        r[0] = 1
        repeat(words * 32 * 2) {
            var carry = 0L
            for (i in 0..words) { val v = (r[i] shl 1) or carry; r[i] = v and MASK; carry = v ushr 32 }
            if (geq(r, n)) sub(r, n)
        }
        val out = ByteArray(4 + 4 + words * 4 * 2 + 4)
        var o = 0
        fun put(v: Int) { for (k in 0..3) out[o++] = (v ushr (8 * k)).toByte() }
        put(words)
        put(n0inv)
        for (i in 0 until words) put(n[i].toInt())
        for (i in 0 until words) put(r[i].toInt())
        put(pub.exponent)
        return out
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun publicKeyLine(pub: RsaPublic): String = Base64.encode(struct(pub)) + " " + comment

    /** Huella que enseña Android en «¿Permitir la depuración?»: MD5 de la estructura, hexadecimal con «:». */
    fun fingerprint(pub: RsaPublic): String = Md5.digest(struct(pub)).joinToString(":") { b -> (b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') }

    private const val MASK = 0xFFFFFFFFL

    private fun toWords(be: ByteArray): LongArray {
        val bytes = be.dropWhile { it.toInt() == 0 }
        require(bytes.size <= words * 4) { "Clave demasiado grande" }
        val w = LongArray(words + 1)
        for ((i, b) in bytes.reversed().withIndex()) w[i / 4] = w[i / 4] or ((b.toLong() and 0xFF) shl (8 * (i % 4)))
        return w
    }

    private fun geq(a: LongArray, b: LongArray): Boolean {
        for (i in a.indices.reversed()) { if (a[i] != b[i]) return a[i] > b[i] }
        return true
    }

    private fun sub(a: LongArray, b: LongArray) {
        var borrow = 0L
        for (i in a.indices) {
            var v = a[i] - b[i] - borrow
            borrow = if (v < 0) { v += 1L shl 32; 1 } else 0
            a[i] = v
        }
    }

    /**
     * Clave pública DER: acepta PKCS#1 (`RSAPublicKey`, lo que da `SecKeyCopyExternalRepresentation`) y
     * SubjectPublicKeyInfo (X.509, lo que da Java).
     */
    fun parseDer(der: ByteArray): RsaPublic? = runCatching {
        var p = 0
        fun len(): Int {
            val first = der[p++].toInt() and 0xFF
            if (first < 0x80) return first
            var l = 0
            repeat(first and 0x7F) { l = (l shl 8) or (der[p++].toInt() and 0xFF) }
            return l
        }
        fun expect(tag: Int) { check((der[p++].toInt() and 0xFF) == tag) }
        fun integer(): ByteArray { expect(0x02); val l = len(); return der.copyOfRange(p, p + l).also { p += l } }
        expect(0x30); len()
        if ((der[p].toInt() and 0xFF) == 0x30) {
            // SubjectPublicKeyInfo: AlgorithmIdentifier y BIT STRING con el RSAPublicKey dentro.
            p++; val l = len(); p += l
            expect(0x03); len(); p++ // bits sobrantes
            expect(0x30); len()
        }
        val n = integer().dropWhile { it.toInt() == 0 }.toByteArray()
        val e = integer().fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }
        RsaPublic(n, e.toInt())
    }.getOrNull()
}

/** MD5 (RFC 1321), solo para la huella que muestra el TV. */
internal object Md5 {
    private val s = intArrayOf(7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21)
    private val k = IntArray(64) { i -> (kotlin.math.abs(kotlin.math.sin((i + 1).toDouble())) * 4294967296.0).toLong().toInt() }

    fun digest(input: ByteArray): ByteArray {
        val bitLen = input.size.toLong() * 8
        val padLen = ((56 - (input.size + 1) % 64) + 64) % 64
        val msg = input + byteArrayOf(0x80.toByte()) + ByteArray(padLen) + ByteArray(8) { i -> (bitLen ushr (8 * i)).toByte() }
        var a0 = 0x67452301; var b0 = 0xefcdab89.toInt(); var c0 = 0x98badcfe.toInt(); var d0 = 0x10325476
        val m = IntArray(16)
        for (chunk in msg.indices step 64) {
            for (i in 0 until 16) m[i] = (0..3).fold(0) { acc, j -> acc or ((msg[chunk + i * 4 + j].toInt() and 0xFF) shl (8 * j)) }
            var a = a0; var b = b0; var c = c0; var d = d0
            for (i in 0 until 64) {
                var f: Int; val g: Int
                when (i / 16) {
                    0 -> { f = (b and c) or (b.inv() and d); g = i }
                    1 -> { f = (d and b) or (d.inv() and c); g = (5 * i + 1) % 16 }
                    2 -> { f = b xor c xor d; g = (3 * i + 5) % 16 }
                    else -> { f = c xor (b or d.inv()); g = (7 * i) % 16 }
                }
                f += a + k[i] + m[g]
                a = d; d = c; c = b
                b += f.rotateLeft(s[i])
            }
            a0 += a; b0 += b; c0 += c; d0 += d
        }
        return intArrayOf(a0, b0, c0, d0).flatMap { v -> (0..3).map { (v ushr (8 * it)).toByte() } }.toByteArray()
    }
}
