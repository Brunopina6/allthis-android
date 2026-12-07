package com.allthis.core.devicetools

import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

/**
 * Clave RSA de ADB propia de AllThis. Se genera en el móvil (una por equipo, para poder «olvidar» uno sin tocar los
 * demás) y solo se guarda la privada en PKCS#8, cifrada por feature-devicetools con Android Keystore.
 * La pública se deriva de la privada y se codifica en el formato de adbd (estructura `RSAPublicKey` de 524 bytes en
 * Base64), que es lo que el TV muestra como huella en su diálogo «¿Permitir depuración?».
 */
object AdbKeys {
    const val BITS = 2048
    private const val WORDS = BITS / 32

    /** Genera un par nuevo y devuelve la privada en PKCS#8 (lo único que se guarda). */
    fun generatePkcs8(): ByteArray = KeyPairGenerator.getInstance("RSA").run {
        initialize(BITS)
        genKeyPair().private.encoded
    }

    fun privateKey(pkcs8: ByteArray): RSAPrivateCrtKey =
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8)) as RSAPrivateCrtKey

    fun publicKey(pkcs8: ByteArray): RSAPublicKey {
        val priv = privateKey(pkcs8)
        return KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(priv.modulus, priv.publicExponent)) as RSAPublicKey
    }

    /** Estructura binaria de adbd: len, n0inv, n[] y rr[] en little endian y el exponente. */
    fun adbStruct(pub: RSAPublicKey): ByteArray {
        val r32 = BigInteger.ONE.shiftLeft(32)
        var n = pub.modulus
        require(n.bitLength() <= BITS) { "Clave demasiado grande" }
        val r = BigInteger.ONE.shiftLeft(WORDS * 32)
        var rr = r.modPow(BigInteger.valueOf(2), n)
        val n0inv = n.mod(r32).modInverse(r32)
        val buf = ByteBuffer.allocate(4 + 4 + WORDS * 4 * 2 + 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(WORDS)
        buf.putInt(n0inv.negate().toInt())
        val nWords = IntArray(WORDS); val rrWords = IntArray(WORDS)
        for (i in 0 until WORDS) {
            var d = rr.divideAndRemainder(r32); rr = d[0]; rrWords[i] = d[1].toInt()
            d = n.divideAndRemainder(r32); n = d[0]; nWords[i] = d[1].toInt()
        }
        nWords.forEach { buf.putInt(it) }
        rrWords.forEach { buf.putInt(it) }
        buf.putInt(pub.publicExponent.toInt())
        return buf.array()
    }

    /** Línea de clave pública tal como la envía `adb` («base64 comentario»), sin el 0 final. */
    fun adbPublicKeyLine(pub: RSAPublicKey, comment: String = "AllThis@movil"): String =
        Base64.getEncoder().encodeToString(adbStruct(pub)) + " " + comment.filter { it.isLetterOrDigit() || it in "@._-" }

    /** Bytes que espera la biblioteca ADB: la línea y un 0 final (como el archivo adbkey.pub leído por dadb). */
    fun adbPublicKeyBytes(pub: RSAPublicKey, comment: String = "AllThis@movil"): ByteArray =
        adbPublicKeyLine(pub, comment).toByteArray(Charsets.UTF_8) + 0

    /**
     * Huella que enseña Android en el diálogo de autorización: MD5 de la estructura, en hexadecimal mayúsculas con «:».
     * Comparándola el usuario sabe que el diálogo del TV es el de AllThis.
     */
    fun fingerprint(pub: RSAPublicKey): String =
        MessageDigest.getInstance("MD5").digest(adbStruct(pub)).joinToString(":") { "%02X".format(it) }
}
