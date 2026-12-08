package com.allthis.ios.adb

import com.allthis.ios.data.Aes
import com.allthis.ios.data.Gcm
import com.allthis.ios.data.Sha256
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

// Emparejamiento con código de la «Depuración inalámbrica» de Android 11+ (adb pair), escrito desde cero a partir del
// código abierto de adb (packages/modules/adb: pairing_auth, pairing_connection, tls, crypto/x509_generator).

/** HMAC-SHA256 y HKDF-SHA256 (RFC 2104 y RFC 5869). */
internal object Hkdf {
    fun hmac(key: ByteArray, msg: ByteArray): ByteArray {
        val k = (if (key.size > 64) Sha256.digest(key) else key).copyOf(64)
        val ipad = ByteArray(64) { (k[it].toInt() xor 0x36).toByte() }
        val opad = ByteArray(64) { (k[it].toInt() xor 0x5c).toByte() }
        return Sha256.digest(opad + Sha256.digest(ipad + msg))
    }

    fun sha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val out = ArrayList<Byte>(length)
        var t = ByteArray(0)
        var i = 1
        while (out.size < length) {
            t = hmac(prk, t + info + byteArrayOf(i.toByte()))
            out.addAll(t.toList())
            i++
        }
        return out.take(length).toByteArray()
    }
}

/**
 * Contexto de autenticación del emparejamiento (`pairing_auth.cpp` + `aes_128_gcm.cpp`): SPAKE2 con los nombres
 * «adb pair client»/«adb pair server» (con su NUL final, porque adb usa `sizeof`), y AES-128-GCM con la clave
 * HKDF-SHA256(material SPAKE2, sin sal, «adb pairing_auth aes-128-gcm key»), nonce = contador de 64 bits little endian
 * (uno para cifrar y otro para descifrar) y sin datos asociados.
 */
internal class PairingAuth(client: Boolean, password: ByteArray, random: (Int) -> ByteArray = { kotlin.random.Random.Default.nextBytes(it) }) {
    private val spake = Spake2(
        alice = client,
        myName = if (client) clientName else serverName,
        theirName = if (client) serverName else clientName,
        password = password,
        random = random,
    )
    private var aes: Aes? = null
    private var encSeq = 0L
    private var decSeq = 0L

    val message: ByteArray get() = spake.message

    /** @return false si el mensaje del otro extremo no es válido. */
    fun initCipher(theirMessage: ByteArray): Boolean {
        val material = spake.process(theirMessage) ?: return false
        aes = Aes(Hkdf.sha256(material, ByteArray(0), hkdfInfo, 16))
        return true
    }

    private fun nonce(seq: Long) = ByteArray(12).also { for (i in 0 until 8) it[i] = (seq ushr (8 * i)).toByte() }

    fun encrypt(plain: ByteArray): ByteArray = Gcm.encrypt(aes ?: error("sin clave"), nonce(encSeq), ByteArray(0), plain).also { encSeq++ }

    /** null si no se puede descifrar (otro código u otra conexión). */
    fun decrypt(ct: ByteArray): ByteArray? {
        if (ct.size < 16) return null
        return Gcm.decrypt(aes ?: return null, nonce(decSeq), ByteArray(0), ct)?.also { decSeq++ }
    }

    companion object {
        val clientName = "adb pair client".encodeToByteArray() + 0.toByte()
        val serverName = "adb pair server".encodeToByteArray() + 0.toByte()
        val hkdfInfo = "adb pairing_auth aes-128-gcm key".encodeToByteArray()
    }
}

/** Paquetes del emparejamiento: cabecera de 6 bytes (versión 1, tipo, longitud big endian) y datos. */
internal object PairingPacket {
    const val version = 1
    const val typeSpake2 = 0
    const val typePeerInfo = 1
    const val headerSize = 6
    /** kMaxPeerInfoSize * 2. */
    const val maxPayload = 16384

    fun encode(type: Int, payload: ByteArray): ByteArray {
        val out = ByteArray(headerSize + payload.size)
        out[0] = version.toByte(); out[1] = type.toByte()
        for (i in 0 until 4) out[2 + i] = (payload.size ushr (24 - 8 * i)).toByte()
        payload.copyInto(out, headerSize)
        return out
    }

    /** @return (tipo, longitud) o un motivo de error. */
    fun decodeHeader(h: ByteArray): Pair<Int, Int> {
        require(h.size == headerSize)
        if (h[0].toInt() != version) throw AdbUnavailableException("Versión de emparejamiento no compatible")
        val type = h[1].toInt()
        if (type != typeSpake2 && type != typePeerInfo) throw AdbUnavailableException("Respuesta de emparejamiento no válida")
        val len = (0 until 4).fold(0) { acc, i -> (acc shl 8) or (h[2 + i].toInt() and 0xFF) }
        if (len <= 0 || len > maxPayload) throw AdbUnavailableException("Respuesta de emparejamiento no válida")
        return type to len
    }
}

/** PeerInfo de adb: 8192 bytes, tipo (0 = clave RSA de adb, 1 = GUID del equipo) y datos terminados en NUL. */
internal object PeerInfo {
    const val size = 8192
    const val typeRsaPublicKey = 0
    const val typeDeviceGuid = 1

    fun encode(type: Int, data: ByteArray): ByteArray {
        require(data.size <= size - 2) { "Datos demasiado largos" }
        return ByteArray(size).also { it[0] = type.toByte(); data.copyInto(it, 1) }
    }

    fun decode(b: ByteArray): Pair<Int, String>? {
        if (b.size != size) return null
        val end = (1 until size).firstOrNull { b[it].toInt() == 0 } ?: size
        return (b[0].toInt() and 0xFF) to b.copyOfRange(1, end).decodeToString()
    }
}

/**
 * Cliente del emparejamiento sobre una conexión TLS 1.3 ya abierta (`pairing_connection.cpp`, rol cliente):
 * 1. Contraseña = código de 6 dígitos (ASCII) + 64 bytes exportados de TLS con la etiqueta «adb-label\0» (RFC 8446 §7.5;
 *    adb pasa `sizeof`, NUL incluido) y sin contexto. Así nadie en medio puede reutilizar el código.
 * 2. Intercambio de mensajes SPAKE2 (tipo 0).
 * 3. Intercambio de PeerInfo cifrado (tipo 1): enviamos nuestra clave pública ADB, recibimos el GUID del equipo.
 * Si el código no coincide, ninguno de los dos puede descifrar y el equipo corta.
 */
internal object AdbPairing {
    val exportLabel: ByteArray = "adb-label".encodeToByteArray() + 0.toByte()
    const val exportLength = 64
    const val stepTimeoutMs = 15_000L

    /** Código de emparejamiento: exactamente 6 cifras (lo que muestra Android en «Vincular con código»). */
    fun validCode(code: String): Boolean = code.length == 6 && code.all { it in '0'..'9' }

    class Result(val deviceGuid: String)

    suspend fun pair(socket: AdbSocket, exported: ByteArray, code: String, publicKeyLine: String, random: (Int) -> ByteArray = { kotlin.random.Random.Default.nextBytes(it) }): Result {
        require(validCode(code)) { "El código son 6 cifras" }
        require(exported.size == exportLength)
        val auth = PairingAuth(client = true, password = code.encodeToByteArray() + exported, random = random)
        suspend fun read(expected: Int): ByteArray {
            val (type, len) = PairingPacket.decodeHeader(socket.readFully(PairingPacket.headerSize, stepTimeoutMs))
            if (type != expected) throw AdbUnavailableException("Respuesta de emparejamiento no válida")
            return socket.readFully(len, stepTimeoutMs)
        }
        try {
            socket.write(PairingPacket.encode(PairingPacket.typeSpake2, auth.message))
            val theirs = read(PairingPacket.typeSpake2)
            if (!auth.initCipher(theirs)) throw AdbUnavailableException(wrongCode)
            val mine = PeerInfo.encode(PeerInfo.typeRsaPublicKey, publicKeyLine.encodeToByteArray())
            socket.write(PairingPacket.encode(PairingPacket.typePeerInfo, auth.encrypt(mine)))
            val info = auth.decrypt(read(PairingPacket.typePeerInfo)) ?: throw AdbUnavailableException(wrongCode)
            val (type, guid) = PeerInfo.decode(info) ?: throw AdbUnavailableException("Respuesta de emparejamiento no válida")
            if (type != PeerInfo.typeDeviceGuid) throw AdbUnavailableException("Respuesta de emparejamiento no válida")
            return Result(guid.filter { it.isLetterOrDigit() || it in "-_." }.take(80))
        } catch (e: AdbUnavailableException) {
            // Un corte durante el intercambio casi siempre es el equipo rechazando el código.
            if (e.message == wrongCode || e.message?.startsWith("Respuesta") == true) throw e
            throw AdbUnavailableException(wrongCode)
        }
    }

    const val wrongCode = "El TV no aceptó el emparejamiento. Comprueba el código de 6 cifras (caduca al cerrar el diálogo del TV) y vuelve a intentarlo."
}

/**
 * Certificado X.509 v3 autofirmado (DER) con la clave RSA del equipo, como `GenerateX509Certificate` de adb:
 * C=US, O=Android, CN=Adb; número de serie 1; 10 años; CA:TRUE y keyUsage (firmas, certificados y CRL), firmado con
 * SHA-256 y RSA PKCS#1 v1.5. adbd no mira el nombre: solo compara la clave pública con las que tiene autorizadas.
 */
internal object AdbCert {
    private fun len(n: Int): ByteArray = when {
        n < 0x80 -> byteArrayOf(n.toByte())
        n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
        n < 0x10000 -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
        else -> byteArrayOf(0x83.toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
    }

    fun tlv(tag: Int, content: ByteArray) = byteArrayOf(tag.toByte()) + len(content.size) + content
    fun seq(vararg parts: ByteArray) = tlv(0x30, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun derSet(vararg parts: ByteArray) = tlv(0x31, parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun integer(unsignedBe: ByteArray): ByteArray {
        val v = unsignedBe.dropWhile { it.toInt() == 0 }.toByteArray().let { if (it.isEmpty()) byteArrayOf(0) else it }
        return tlv(0x02, if (v[0].toInt() < 0) byteArrayOf(0) + v else v)
    }
    private fun oid(vararg arcs: Long): ByteArray {
        val out = ArrayList<Byte>()
        out += (arcs[0] * 40 + arcs[1]).toByte()
        for (a in arcs.drop(2)) {
            val chunk = ArrayList<Byte>()
            var v = a
            chunk += (v and 0x7F).toByte()
            v = v shr 7
            while (v > 0) { chunk += ((v and 0x7F) or 0x80).toByte(); v = v shr 7 }
            out += chunk.reversed()
        }
        return tlv(0x06, out.toByteArray())
    }
    private val nullDer = byteArrayOf(0x05, 0x00)
    private val sha256WithRsa = seq(oid(1, 2, 840, 113549, 1, 1, 11), nullDer)

    /** RSAPublicKey (PKCS#1) en DER. */
    fun rsaPublicKey(pub: RsaPublic): ByteArray = seq(integer(pub.modulus), integer(byteArrayOf((pub.exponent ushr 24).toByte(), (pub.exponent ushr 16).toByte(), (pub.exponent ushr 8).toByte(), pub.exponent.toByte())))

    fun subjectPublicKeyInfo(pub: RsaPublic): ByteArray =
        seq(seq(oid(1, 2, 840, 113549, 1, 1, 1), nullDer), tlv(0x03, byteArrayOf(0) + rsaPublicKey(pub)))

    private fun name(): ByteArray = seq(
        derSet(seq(oid(2, 5, 4, 6), tlv(0x13, "US".encodeToByteArray()))),
        derSet(seq(oid(2, 5, 4, 10), tlv(0x0C, "Android".encodeToByteArray()))),
        derSet(seq(oid(2, 5, 4, 3), tlv(0x0C, "Adb".encodeToByteArray()))),
    )

    @OptIn(ExperimentalTime::class)
    /** UTCTime hasta 2049 y GeneralizedTime desde 2050 (RFC 5280 §4.1.2.5). */
    fun time(epochSeconds: Long): ByteArray {
        val t = Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(TimeZone.UTC)
        fun two(v: Int) = v.toString().padStart(2, '0')
        val rest = two(t.monthNumber) + two(t.dayOfMonth) + two(t.hour) + two(t.minute) + two(t.second) + "Z"
        return if (t.year < 2050) tlv(0x17, (two(t.year % 100) + rest).encodeToByteArray())
        else tlv(0x18, (t.year.toString().padStart(4, '0') + rest).encodeToByteArray())
    }

    fun tbs(pub: RsaPublic, nowSeconds: Long): ByteArray {
        val extensions = seq(
            seq(oid(2, 5, 29, 19), byteArrayOf(0x01, 0x01, 0xFF.toByte()), tlv(0x04, seq(byteArrayOf(0x01, 0x01, 0xFF.toByte())))),
            seq(oid(2, 5, 29, 15), byteArrayOf(0x01, 0x01, 0xFF.toByte()), tlv(0x04, byteArrayOf(0x03, 0x02, 0x01, 0x86.toByte()))),
        )
        return seq(
            tlv(0xA0, integer(byteArrayOf(2))),
            integer(byteArrayOf(1)),
            sha256WithRsa,
            name(),
            // Un día antes por si el reloj del TV va atrasado.
            seq(time(nowSeconds - 86_400), time(nowSeconds + 10L * 365 * 86_400)),
            name(),
            subjectPublicKeyInfo(pub),
            tlv(0xA3, extensions),
        )
    }

    /** Certificado completo; [signSha256] firma con la clave privada (RSA PKCS#1 v1.5 + SHA-256). null si no se pudo firmar. */
    fun selfSigned(pub: RsaPublic, nowSeconds: Long, signSha256: (ByteArray) -> ByteArray?): ByteArray? {
        val tbs = tbs(pub, nowSeconds)
        val sig = signSha256(tbs) ?: return null
        return seq(tbs, sha256WithRsa, tlv(0x03, byteArrayOf(0) + sig))
    }
}
