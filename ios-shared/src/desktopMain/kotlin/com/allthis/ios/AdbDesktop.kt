package com.allthis.ios.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.ConcurrentHashMap

/**
 * En el ordenador (pruebas): socket de Java. [redirect] permite apuntar una IP de la red local (la única que admite
 * Device Tools) al servidor ADB simulado de las pruebas en 127.0.0.1.
 */
internal actual object AdbNet {
    @Volatile var redirect: ((String, Int) -> Pair<String, Int>)? = null

    actual suspend fun connect(host: String, port: Int, timeoutMs: Int): AdbSocket = withContext(Dispatchers.IO) {
        val (h, p) = redirect?.invoke(host, port) ?: (host to port)
        val s = Socket()
        try {
            s.connect(InetSocketAddress(h, p), timeoutMs)
        } catch (e: SocketTimeoutException) {
            s.close(); throw AdbTimeoutException("Sin respuesta")
        } catch (e: IOException) {
            s.close(); throw AdbUnavailableException("No se pudo conectar. Comprueba que el TV está encendido, en tu misma Wi-Fi y con la depuración por red activada.")
        }
        s.tcpNoDelay = true
        s.soTimeout = 200
        JvmAdbSocket(s)
    }
}

internal open class JvmAdbSocket(val s: Socket) : AdbSocket {
    @Volatile private var closed = false

    override suspend fun readFully(n: Int, timeoutMs: Long): ByteArray = withContext(Dispatchers.IO) {
        val out = ByteArray(n)
        var got = 0
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        val input = s.getInputStream()
        while (got < n) {
            ensureActive()
            if (closed) throw AdbUnavailableException("Conexión cerrada")
            if (System.nanoTime() > deadline) throw AdbTimeoutException("Sin respuesta")
            val k = try { input.read(out, got, n - got) } catch (e: SocketTimeoutException) { continue } catch (e: IOException) {
                throw AdbUnavailableException("Conexión perdida")
            }
            if (k < 0) throw AdbUnavailableException("El equipo cerró la conexión")
            got += k
        }
        out
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        if (closed) throw AdbUnavailableException("Conexión cerrada")
        try { s.getOutputStream().apply { write(bytes); flush() } } catch (e: IOException) { throw AdbUnavailableException("Conexión perdida") }
        Unit
    }

    override fun close() { closed = true; runCatching { s.close() } }
}

/** En el ordenador: claves RSA-2048 de Java en memoria (en el iPhone viven en el Llavero). */
internal actual object AdbKeyStore {
    val keys = ConcurrentHashMap<String, KeyPair>()
    /** Para probar errores: con esto a true no se crea ninguna clave. */
    @Volatile var refuse = false

    actual fun publicKey(id: String, create: Boolean): RsaPublic? {
        val kp = keys[id] ?: if (create && !refuse) KeyPairGenerator.getInstance("RSA").run { initialize(2048); genKeyPair() }.also { keys[id] = it } else null
        val pub = kp?.public as? RSAPublicKey ?: return null
        return RsaPublic(pub.modulus.toByteArray(), pub.publicExponent.toInt())
    }

    actual fun sign(id: String, token: ByteArray): ByteArray? {
        val kp = keys[id] ?: return null
        // Igual que kSecKeyAlgorithmRSASignatureDigestPKCS1v15SHA1: DigestInfo de SHA-1 con el token como resumen.
        return Signature.getInstance("NONEwithRSA").run { initSign(kp.private); update(sha1DigestInfo + token); sign() }
    }

    actual fun signSha256(id: String, data: ByteArray): ByteArray? {
        val kp = keys[id] ?: return null
        return Signature.getInstance("SHA256withRSA").run { initSign(kp.private); update(data); sign() }
    }

    actual fun delete(id: String): Boolean = keys.remove(id) != null

    val sha1DigestInfo = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)
}
