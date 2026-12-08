package com.allthis.ios.adb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * En el ordenador (pruebas): TLS 1.3 de Java con el certificado de [AdbCert] y la clave de [AdbKeyStore].
 * Java 17 no exporta material de claves (RFC 8446 §7.5), así que el emparejamiento real no es posible aquí:
 * [exporterForTests] deja a las pruebas fijar ese valor a ambos lados para comprobar el resto del protocolo.
 */
internal actual object AdbTls {
    @Volatile var exporterForTests: ((ByteArray, Int) -> ByteArray?)? = null
    /** Último certificado del TV visto (solo pruebas). */
    @Volatile var lastServerCert: X509Certificate? = null
    private val storePass = "allthis".toCharArray()

    private fun context(identity: AdbTlsIdentity): SSLContext {
        val kp = AdbKeyStore.keys[identity.keyId] ?: throw AdbUnavailableException("No hay clave para este equipo")
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(identity.certDer)) as X509Certificate
        val ks = KeyStore.getInstance("PKCS12").apply { load(null, null); setKeyEntry("adb", kp.private, storePass, arrayOf(cert)) }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, storePass) }
        // Como adb: se acepta cualquier certificado del TV (la autenticación es el código SPAKE2 y la clave emparejada).
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) { lastServerCert = chain?.firstOrNull() }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLSv1.3").apply { init(kmf.keyManagers, arrayOf<TrustManager>(trustAll), null) }
    }

    private fun handshake(ssl: SSLSocket, timeoutMs: Int): SSLSocket {
        ssl.useClientMode = true
        ssl.enabledProtocols = arrayOf("TLSv1.3")
        val previous = ssl.soTimeout
        ssl.soTimeout = timeoutMs
        try { ssl.startHandshake() } catch (e: SocketTimeoutException) {
            runCatching { ssl.close() }; throw AdbTimeoutException("Sin respuesta")
        } catch (e: IOException) {
            runCatching { ssl.close() }; throw AdbUnavailableException("No se pudo negociar la conexión cifrada con el TV")
        }
        ssl.soTimeout = previous
        return ssl
    }

    actual suspend fun connect(host: String, port: Int, identity: AdbTlsIdentity, timeoutMs: Int): AdbTlsSocket {
        val plain = AdbNet.connect(host, port, timeoutMs) as JvmAdbSocket
        return withContext(Dispatchers.IO) {
            val ssl = context(identity).socketFactory.createSocket(plain.s, host, port, true) as SSLSocket
            JvmTlsSocket(handshake(ssl, timeoutMs))
        }
    }

    actual suspend fun upgrade(plain: AdbSocket, identity: AdbTlsIdentity, timeoutMs: Int): AdbSocket {
        val s = (plain as? JvmAdbSocket)?.s ?: throw AdbUnavailableException("Conexión no compatible con TLS")
        return withContext(Dispatchers.IO) {
            val ssl = context(identity).socketFactory.createSocket(s, s.inetAddress.hostAddress, s.port, true) as SSLSocket
            JvmTlsSocket(handshake(ssl, timeoutMs))
        }
    }

    private class JvmTlsSocket(s: SSLSocket) : JvmAdbSocket(s), AdbTlsSocket {
        override fun exportKeyingMaterial(label: ByteArray, length: Int): ByteArray? = exporterForTests?.invoke(label, length)
    }
}
