package com.allthis.ios.adb

/**
 * Identidad TLS del iPhone ante un equipo: el certificado autofirmado (DER) de [AdbCert] y la clave RSA del Llavero
 * con el identificador [keyId] (la misma que firma el AUTH clásico). La privada nunca sale del Llavero.
 */
internal class AdbTlsIdentity(val keyId: String, val certDer: ByteArray) {
    companion object {
        /** Crea (si hace falta) la clave del equipo y su certificado. null si el Llavero no deja. */
        fun forDevice(keyId: String, nowSeconds: Long): AdbTlsIdentity? {
            val pub = AdbKeyStore.publicKey(keyId, create = true) ?: return null
            val cert = AdbCert.selfSigned(pub, nowSeconds) { AdbKeyStore.signSha256(keyId, it) } ?: return null
            return AdbTlsIdentity(keyId, cert)
        }
    }
}

/** Conexión TLS 1.3 ya negociada. */
internal interface AdbTlsSocket : AdbSocket {
    /** Material de claves exportado (RFC 8446 §7.5, sin contexto) o null si la plataforma no lo ofrece. */
    fun exportKeyingMaterial(label: ByteArray, length: Int): ByteArray?
}

/**
 * TLS 1.3 con certificado de cliente para la «Depuración inalámbrica» (Android 11+):
 * - En el iPhone, Network.framework (`sec_protocol_options_set_local_identity`, TLS 1.3 mínimo y
 *   `sec_protocol_metadata_create_secret` para exportar material de claves).
 * - En el ordenador (pruebas), JSSE: sirve para la conexión tras STLS, pero Java 17 no exporta material de claves, así
 *   que allí el emparejamiento no está disponible y las pruebas lo cubren con un transporte simulado.
 * En los dos casos no se comprueba el certificado del TV (adb tampoco): la autenticación es el código SPAKE2 al
 * emparejar y, después, que el TV reconozca nuestra clave.
 */
internal expect object AdbTls {
    /** TCP + TLS 1.3 directo (puerto de «Vincular con código»). */
    suspend fun connect(host: String, port: Int, identity: AdbTlsIdentity, timeoutMs: Int): AdbTlsSocket

    /** Sube a TLS 1.3 una conexión ADB ya abierta, tras el intercambio STLS. */
    suspend fun upgrade(plain: AdbSocket, identity: AdbTlsIdentity, timeoutMs: Int): AdbSocket
}

/** Paso a TLS que usa [AdbClient] cuando el equipo responde STLS. */
internal fun interface AdbTlsUpgrade {
    suspend fun upgrade(plain: AdbSocket): AdbSocket
}
