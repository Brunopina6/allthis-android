package com.allthis.ios.adb

import com.allthis.ios.data.toByteArray
import com.allthis.ios.data.toNSData
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSNumber
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecKeyCopyExternalRepresentation
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyCreateSignature
import platform.Security.SecKeyRef
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrIsPermanent
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeRSA
import platform.Security.kSecAttrLabel
import platform.Security.kSecClass
import platform.Security.kSecClassKey
import platform.Security.kSecKeyAlgorithmRSASignatureDigestPKCS1v15SHA1
import platform.Security.kSecKeyAlgorithmRSASignatureMessagePKCS1v15SHA256
import platform.Security.kSecPrivateKeyAttrs
import platform.Security.kSecReturnRef
import platform.posix.AF_UNSPEC
import platform.posix.EAGAIN
import platform.posix.ECONNREFUSED
import platform.posix.EINPROGRESS
import platform.posix.EINTR
import platform.posix.EWOULDBLOCK
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.IPPROTO_TCP
import platform.posix.O_NONBLOCK
import platform.posix.POLLIN
import platform.posix.POLLOUT
import platform.posix.SHUT_RDWR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.SO_NOSIGPIPE
import platform.posix.TCP_NODELAY
import platform.posix.addrinfo
import platform.posix.close
import platform.posix.connect
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.getsockopt
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.socket
import platform.posix.socklen_tVar
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Socket TCP POSIX no bloqueante (como CyberLab): cada espera es un `poll` de 250 ms para poder cancelar. */
@OptIn(ExperimentalForeignApi::class)
internal actual object AdbNet {
    actual suspend fun connect(host: String, port: Int, timeoutMs: Int): AdbSocket = withContext(Dispatchers.IO) { PosixAdbSocket(open(host, port, timeoutMs)) }

    private fun open(host: String, port: Int, timeoutMs: Int): Int = memScoped {
        val hints = alloc<addrinfo>()
        memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_STREAM
        val res = alloc<CPointerVar<addrinfo>>()
        if (getaddrinfo(host, port.toString(), hints.ptr, res.ptr) != 0) throw AdbUnavailableException("Dirección no válida")
        try {
            val ai = res.value?.pointed ?: throw AdbUnavailableException("Dirección no válida")
            val fd = socket(ai.ai_family, ai.ai_socktype, ai.ai_protocol)
            if (fd < 0) throw AdbUnavailableException("Error del sistema al abrir la conexión")
            var ok = false
            try {
                val one = alloc<IntVar>()
                one.value = 1
                setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
                setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, one.ptr, sizeOf<IntVar>().convert())
                fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) or O_NONBLOCK)
                if (connect(fd, ai.ai_addr, ai.ai_addrlen) != 0) {
                    if (errno != EINPROGRESS) throw refused(errno)
                    val pfd = alloc<pollfd>()
                    pfd.fd = fd
                    pfd.events = POLLOUT.toShort()
                    pfd.revents = 0
                    if (poll(pfd.ptr, 1u, timeoutMs) <= 0) throw AdbTimeoutException("Sin respuesta")
                    val err = alloc<IntVar>()
                    val len = alloc<socklen_tVar>()
                    len.value = sizeOf<IntVar>().convert()
                    getsockopt(fd, SOL_SOCKET, SO_ERROR, err.ptr, len.ptr)
                    if (err.value != 0) throw refused(err.value)
                }
                ok = true
                fd
            } finally { if (!ok) close(fd) }
        } finally { freeaddrinfo(res.value) }
    }

    private fun refused(code: Int) = AdbUnavailableException(
        if (code == ECONNREFUSED) "El equipo rechazó la conexión: activa la depuración por red (puerto 5555) en el TV."
        else "No se pudo conectar. Comprueba que el TV está encendido, en tu misma Wi-Fi y que AllThis tiene permiso de Red local (Ajustes › Privacidad › Red local).",
    )
}

@OptIn(ExperimentalForeignApi::class)
internal class PosixAdbSocket(val fd: Int) : AdbSocket {
    @Volatile private var closed = false

    private fun wait(events: Int): Int = memScoped {
        val pfd = alloc<pollfd>()
        pfd.fd = fd
        pfd.events = events.toShort()
        pfd.revents = 0
        poll(pfd.ptr, 1u, 250)
    }

    override suspend fun readFully(n: Int, timeoutMs: Long): ByteArray = withContext(Dispatchers.IO) {
        val out = ByteArray(n)
        var got = 0
        val deadline = TimeSource.Monotonic.markNow() + timeoutMs.milliseconds
        while (got < n) {
            ensureActive()
            if (closed) throw AdbUnavailableException("Conexión cerrada")
            if (deadline.hasPassedNow()) throw AdbTimeoutException("Sin respuesta")
            val r = wait(POLLIN)
            if (r == 0 || (r < 0 && errno == EINTR)) continue
            if (r < 0) throw AdbUnavailableException("Conexión perdida")
            val k = out.usePinned { recv(fd, it.addressOf(got), (n - got).convert(), 0) }
            if (k == 0L) throw AdbUnavailableException("El equipo cerró la conexión")
            if (k < 0) {
                val e = errno
                if (e == EAGAIN || e == EWOULDBLOCK || e == EINTR) continue
                throw AdbUnavailableException("Conexión perdida")
            }
            got += k.toInt()
        }
        out
    }

    override suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        var sent = 0
        val deadline = TimeSource.Monotonic.markNow() + 30_000.milliseconds
        while (sent < bytes.size) {
            ensureActive()
            if (closed) throw AdbUnavailableException("Conexión cerrada")
            if (deadline.hasPassedNow()) throw AdbTimeoutException("Sin respuesta")
            val r = wait(POLLOUT)
            if (r == 0 || (r < 0 && errno == EINTR)) continue
            if (r < 0) throw AdbUnavailableException("Conexión perdida")
            val k = bytes.usePinned { send(fd, it.addressOf(sent), (bytes.size - sent).convert(), 0) }
            if (k < 0) {
                val e = errno
                if (e == EAGAIN || e == EWOULDBLOCK || e == EINTR) continue
                throw AdbUnavailableException("Conexión perdida")
            }
            sent += k.toInt()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        shutdown(fd, SHUT_RDWR)
        close(fd)
    }
}

/**
 * Claves ADB en el Llavero de iOS: RSA-2048 creada con `SecKeyCreateRandomKey` (permanente, solo este iPhone y solo
 * desbloqueado). La privada nunca sale del Llavero: la firma del token la hace Security.framework.
 */
@OptIn(ExperimentalForeignApi::class)
internal actual object AdbKeyStore {
    private fun tag(id: String) = "com.allthis.ios.adb.$id"

    private fun <T> dict(pairs: List<Pair<CFStringRef?, CFTypeRef?>>, block: (CFDictionaryRef?) -> T): T {
        val d = CFDictionaryCreateMutable(null, pairs.size.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        pairs.forEach { CFDictionaryAddValue(d, it.first, it.second) }
        try { return block(d) } finally { CFRelease(d) }
    }

    private fun <T> withTag(id: String, block: (CFTypeRef?) -> T): T {
        val t = CFBridgingRetain(tag(id).encodeToByteArray().toNSData())
        try { return block(t) } finally { CFRelease(t) }
    }

    /** Clave privada (retenida: hay que soltarla con CFRelease). */
    private fun find(id: String): SecKeyRef? = withTag(id) { t ->
        dict(listOf(kSecClass to kSecClassKey, kSecAttrApplicationTag to t, kSecAttrKeyType to kSecAttrKeyTypeRSA, kSecReturnRef to kCFBooleanTrue)) { q ->
            memScoped {
                val out = alloc<CFTypeRefVar>()
                if (SecItemCopyMatching(q, out.ptr) == errSecSuccess) out.value?.reinterpret() else null
            }
        }
    }

    private fun create(id: String): SecKeyRef? = withTag(id) { t ->
        val label = CFBridgingRetain("AllThis · Device Tools")
        val bits = CFBridgingRetain(NSNumber(int = 2048))
        try {
            dict(listOf(kSecAttrIsPermanent to kCFBooleanTrue, kSecAttrApplicationTag to t, kSecAttrLabel to label,
                kSecAttrAccessible to kSecAttrAccessibleWhenUnlockedThisDeviceOnly)) { priv ->
                dict(listOf(kSecAttrKeyType to kSecAttrKeyTypeRSA, kSecAttrKeySizeInBits to bits, kSecPrivateKeyAttrs to priv)) { params ->
                    SecKeyCreateRandomKey(params, null)
                }
            }
        } finally { CFRelease(label); CFRelease(bits) }
    }

    actual fun publicKey(id: String, create: Boolean): RsaPublic? {
        val priv = find(id) ?: (if (create) create(id) else null) ?: return null
        try {
            val pub = SecKeyCopyPublicKey(priv) ?: return null
            try {
                val data = SecKeyCopyExternalRepresentation(pub, null) ?: return null
                val bytes = (CFBridgingRelease(data) as? NSData)?.toByteArray() ?: return null
                return AdbKeyFormat.parseDer(bytes)
            } finally { CFRelease(pub) }
        } finally { CFRelease(priv) }
    }

    actual fun sign(id: String, token: ByteArray): ByteArray? {
        val priv = find(id) ?: return null
        val input = CFBridgingRetain(token.toNSData())
        try {
            val sig = SecKeyCreateSignature(priv, kSecKeyAlgorithmRSASignatureDigestPKCS1v15SHA1, input?.reinterpret(), null) ?: return null
            return (CFBridgingRelease(sig) as? NSData)?.toByteArray()
        } finally { CFRelease(input); CFRelease(priv) }
    }

    actual fun signSha256(id: String, data: ByteArray): ByteArray? {
        val priv = find(id) ?: return null
        val input = CFBridgingRetain(data.toNSData())
        try {
            val sig = SecKeyCreateSignature(priv, kSecKeyAlgorithmRSASignatureMessagePKCS1v15SHA256, input?.reinterpret(), null) ?: return null
            return (CFBridgingRelease(sig) as? NSData)?.toByteArray()
        } finally { CFRelease(input); CFRelease(priv) }
    }

    actual fun delete(id: String): Boolean {
        // Con la clave se va también el certificado TLS (si lo hubo): sin clave la identidad ya no sirve.
        KeychainIdentity.deleteCertificate(id)
        return withTag(id) { t ->
            dict(listOf(kSecClass to kSecClassKey, kSecAttrApplicationTag to t)) { q -> SecItemDelete(q) == errSecSuccess }
        }
    }
}
