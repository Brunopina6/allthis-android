package com.allthis.ios.adb

import com.allthis.ios.data.toByteArray
import com.allthis.ios.data.toNSData
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFArrayRef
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
import platform.Network.NW_CONNECTION_DEFAULT_MESSAGE_CONTEXT
import platform.Network.NW_PARAMETERS_DEFAULT_CONFIGURATION
import platform.Network.nw_connection_cancel
import platform.Network.nw_connection_copy_current_path
import platform.Network.nw_endpoint_get_port
import platform.Network.nw_path_copy_effective_local_endpoint
import platform.Network.nw_connection_copy_protocol_metadata
import platform.Network.nw_connection_create
import platform.Network.nw_connection_receive
import platform.Network.nw_connection_send
import platform.Network.nw_connection_set_queue
import platform.Network.nw_connection_set_state_changed_handler
import platform.Network.nw_connection_start
import platform.Network.nw_connection_state_cancelled
import platform.Network.nw_connection_state_failed
import platform.Network.nw_connection_state_ready
import platform.Network.nw_connection_state_waiting
import platform.Network.nw_connection_t
import platform.Network.nw_endpoint_create_host
import platform.Network.nw_parameters_create_secure_tcp
import platform.Network.nw_protocol_copy_tls_definition
import platform.Network.nw_tls_copy_sec_protocol_metadata
import platform.Network.nw_tls_copy_sec_protocol_options
import platform.Security.SecCertificateCopyData
import platform.Security.SecCertificateCreateWithData
import platform.Security.SecCertificateRef
import platform.Security.SecCertificateRefVar
import platform.Security.SecIdentityCopyCertificate
import platform.Security.SecIdentityRef
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecDuplicateItem
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrLabel
import platform.Security.kSecClass
import platform.Security.kSecClassCertificate
import platform.Security.kSecClassIdentity
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecReturnRef
import platform.Security.kSecValueRef
import platform.Security.sec_identity_create
import platform.Security.sec_protocol_metadata_create_secret
import platform.Security.sec_protocol_options_set_local_identity
import platform.Security.sec_protocol_options_set_min_tls_protocol_version
import platform.Security.sec_protocol_options_set_verify_block
import platform.Security.tls_protocol_version_TLSv13
import platform.darwin.dispatch_data_apply
import platform.darwin.dispatch_data_create
import platform.darwin.dispatch_data_t
import platform.darwin.dispatch_queue_create
import platform.posix.AF_INET
import platform.posix.EAGAIN
import platform.posix.EINTR
import platform.posix.EWOULDBLOCK
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_NONBLOCK
import platform.posix.POLLIN
import platform.posix.SHUT_RDWR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_NOSIGPIPE
import platform.posix.accept
import platform.posix.bind
import platform.posix.close
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * TLS 1.3 de la «Depuración inalámbrica» con Network.framework:
 * - Certificado de cliente: el DER de [AdbCert] se guarda en el Llavero junto a la clave RSA ya existente; el Llavero
 *   forma así una identidad (certificado + clave privada con la misma huella de clave pública), que se pasa con
 *   `sec_identity_create` y `sec_protocol_options_set_local_identity`. La privada no sale del Llavero.
 * - TLS 1.3 como mínimo (`sec_protocol_options_set_min_tls_protocol_version`) y sin comprobar el certificado del TV,
 *   como adb (`sec_protocol_options_set_verify_block` acepta): la autenticación es SPAKE2 o la clave emparejada.
 * - Material de claves (RFC 8446 §7.5) con `sec_protocol_metadata_create_secret` sobre los metadatos TLS.
 * - Network.framework no sabe pasar a TLS una conexión TCP ya abierta (STARTTLS); tras el STLS de ADB se usa un
 *   relevo local: un socket de escucha en 127.0.0.1 al que se conecta un NWConnection con TLS, y un bucle que pasa los
 *   bytes cifrados entre ese socket y el del TV. El texto en claro solo existe dentro de la app. El relevo acepta una
 *   sola conexión y solo de 127.0.0.1, cierra la escucha al aceptarla y, con el NWConnection listo, comprueba que el
 *   puerto de origen aceptado es el puerto local de ese NWConnection ([LoopbackRelayPolicy]).
 */
@OptIn(ExperimentalForeignApi::class)
internal actual object AdbTls {
    private val queue = dispatch_queue_create("com.allthis.adb.tls", null)

    actual suspend fun connect(host: String, port: Int, identity: AdbTlsIdentity, timeoutMs: Int): AdbTlsSocket {
        val sec = KeychainIdentity.secIdentity(identity) ?: throw AdbUnavailableException("No se pudo preparar el certificado en el Llavero")
        val s = NwTlsSocket(open(host, port, sec), onClose = {})
        s.start(timeoutMs)
        return s
    }

    actual suspend fun upgrade(plain: AdbSocket, identity: AdbTlsIdentity, timeoutMs: Int): AdbSocket {
        val tv = plain as? PosixAdbSocket ?: throw AdbUnavailableException("Conexión no compatible con TLS")
        val sec = KeychainIdentity.secIdentity(identity) ?: throw AdbUnavailableException("No se pudo preparar el certificado en el Llavero")
        val relay = LoopbackRelay.open()
        val s = NwTlsSocket(open("127.0.0.1", relay.port, sec), onClose = { relay.close(); tv.close() })
        try {
            relay.start(tv.fd, timeoutMs)
            s.start(timeoutMs)
            // La conexión que aceptó el relevo tiene que ser la nuestra (LoopbackRelayPolicy).
            if (!LoopbackRelayPolicy.sameConnection(relay.acceptedPort, s.localPort())) {
                throw AdbUnavailableException("La conexión cifrada local no es la esperada. Vuelve a conectar.")
            }
        } catch (e: Throwable) {
            s.close(); throw e
        }
        return s
    }

    private fun open(host: String, port: Int, identity: platform.Security.sec_identity_t): nw_connection_t {
        val params = nw_parameters_create_secure_tcp({ tlsOptions ->
            val sec = nw_tls_copy_sec_protocol_options(tlsOptions)
            sec_protocol_options_set_min_tls_protocol_version(sec, tls_protocol_version_TLSv13)
            sec_protocol_options_set_local_identity(sec, identity)
            sec_protocol_options_set_verify_block(sec, { _, _, complete -> complete?.invoke(true) }, queue)
        }, NW_PARAMETERS_DEFAULT_CONFIGURATION)
        val endpoint = nw_endpoint_create_host(host, port.toString())
        val conn = nw_connection_create(endpoint, params) ?: throw AdbUnavailableException("No se pudo abrir la conexión cifrada")
        nw_connection_set_queue(conn, queue)
        return conn
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun dispatch_data_t.toBytes(): ByteArray {
    val parts = ArrayList<ByteArray>()
    dispatch_data_apply(this) { _, _, buffer, size ->
        if (buffer != null && size > 0u) parts += buffer.reinterpret<ByteVar>().readBytes(size.toInt())
        true
    }
    val out = ByteArray(parts.sumOf { it.size })
    var o = 0
    parts.forEach { it.copyInto(out, o); o += it.size }
    return out
}

@OptIn(ExperimentalForeignApi::class)
internal fun ByteArray.toDispatchData(): dispatch_data_t = usePinned { pinned ->
    // Sin destructor (DISPATCH_DATA_DESTRUCTOR_DEFAULT): dispatch copia los bytes.
    dispatch_data_create(pinned.addressOf(0), size.convert(), null, null)
}

/** NWConnection con TLS como [AdbTlsSocket]: un bucle de lectura llena un canal y [readFully] lo consume. */
@OptIn(ExperimentalForeignApi::class)
private class NwTlsSocket(private val conn: nw_connection_t, private val onClose: () -> Unit) : AdbTlsSocket {
    private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
    private var pending: ByteArray? = null
    private var pendingPos = 0
    @Volatile private var closed = false

    suspend fun start(timeoutMs: Int) {
        val ok = withTimeoutOrNull(timeoutMs.toLong()) {
            suspendCancellableCoroutine { cont ->
                var done = false
                nw_connection_set_state_changed_handler(conn) { state, _ ->
                    when (state) {
                        nw_connection_state_ready -> if (!done) { done = true; cont.resume(true) }
                        nw_connection_state_failed, nw_connection_state_cancelled -> {
                            closed = true
                            incoming.close()
                            if (!done) { done = true; cont.resume(false) }
                        }
                        // «waiting»: sin ruta (p. ej. sin permiso de Red local); se espera al tiempo máximo.
                        nw_connection_state_waiting -> Unit
                        else -> Unit
                    }
                }
                nw_connection_start(conn)
                cont.invokeOnCancellation { nw_connection_cancel(conn) }
            }
        }
        when (ok) {
            null -> { close(); throw AdbTimeoutException("Sin respuesta") }
            false -> { close(); throw AdbUnavailableException("El TV no aceptó la conexión cifrada (TLS)") }
            true -> pump()
        }
    }

    private fun pump() {
        if (closed) return
        nw_connection_receive(conn, 1u, 65536u) { data, _, isComplete, error ->
            if (data != null) {
                val b = data.toBytes()
                if (b.isNotEmpty()) incoming.trySend(b)
            }
            if (error != null || isComplete) { closed = true; incoming.close() } else pump()
        }
    }

    override suspend fun readFully(n: Int, timeoutMs: Long): ByteArray {
        val out = ByteArray(n)
        var got = 0
        val finished = withTimeoutOrNull(timeoutMs) {
            while (got < n) {
                val chunk = pending?.takeIf { pendingPos < it.size }
                    ?: (incoming.receiveCatching().getOrNull() ?: throw AdbUnavailableException("El equipo cerró la conexión")).also { pending = it; pendingPos = 0 }
                val k = minOf(n - got, chunk.size - pendingPos)
                chunk.copyInto(out, got, pendingPos, pendingPos + k)
                got += k; pendingPos += k
            }
            true
        }
        if (finished == null) throw AdbTimeoutException("Sin respuesta")
        return out
    }

    override suspend fun write(bytes: ByteArray) {
        if (closed) throw AdbUnavailableException("Conexión cerrada")
        val content = bytes.toDispatchData()
        val ok = withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { cont ->
                nw_connection_send(conn, content, NW_CONNECTION_DEFAULT_MESSAGE_CONTEXT, true) { error ->
                    if (error == null) cont.resume(Unit) else cont.resumeWithException(AdbUnavailableException("Conexión perdida"))
                }
            }
        }
        if (ok == null) throw AdbTimeoutException("Sin respuesta")
    }

    /** Puerto local del NWConnection (camino actual), o null si iOS no lo da. */
    fun localPort(): Int? {
        val path = nw_connection_copy_current_path(conn) ?: return null
        val local = nw_path_copy_effective_local_endpoint(path) ?: return null
        return nw_endpoint_get_port(local).toInt().takeIf { it > 0 }
    }

    override fun exportKeyingMaterial(label: ByteArray, length: Int): ByteArray? {
        val meta = nw_connection_copy_protocol_metadata(conn, nw_protocol_copy_tls_definition()) ?: return null
        val sec = nw_tls_copy_sec_protocol_metadata(meta) ?: return null
        // La etiqueta de adb lleva su NUL final: se pasa la longitud completa (el puntero C ya termina en NUL).
        val text = label.decodeToString().trimEnd('\u0000')
        val secret = sec_protocol_metadata_create_secret(sec, label.size.convert(), text, length.convert()) ?: return null
        return secret.toBytes().takeIf { it.size == length }
    }

    override fun close() {
        closed = true
        incoming.close()
        nw_connection_cancel(conn)
        onClose()
    }
}

/**
 * Relevo local para pasar a TLS una conexión ya abierta: escucha en 127.0.0.1 (puerto libre), acepta la conexión del
 * NWConnection y copia bytes (ya cifrados) en los dos sentidos entre ese socket y el del TV.
 */
@OptIn(ExperimentalForeignApi::class)
private class LoopbackRelay private constructor(private val listenFd: Int, val port: Int) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var localFd = -1
    @Volatile private var closed = false

    companion object {
        fun open(): LoopbackRelay = memScoped {
            val fd = socket(AF_INET, SOCK_STREAM, 0)
            if (fd < 0) throw AdbUnavailableException("Error del sistema al preparar la conexión cifrada")
            val addr = alloc<sockaddr_in>()
            memset(addr.ptr, 0, sizeOf<sockaddr_in>().convert())
            addr.sin_family = AF_INET.convert()
            addr.sin_port = 0u
            addr.sin_addr.s_addr = 0x0100007Fu // 127.0.0.1 en orden de red
            if (bind(fd, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0 || listen(fd, 1) != 0) {
                close(fd); throw AdbUnavailableException("Error del sistema al preparar la conexión cifrada")
            }
            val len = alloc<socklen_tVar>()
            len.value = sizeOf<sockaddr_in>().convert()
            getsockname(fd, addr.ptr.reinterpret(), len.ptr)
            val p = addr.sin_port.toInt()
            val port = ((p and 0xFF) shl 8) or ((p shr 8) and 0xFF)
            fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) or O_NONBLOCK)
            LoopbackRelay(fd, port)
        }
    }

    /** Espera (en segundo plano) la conexión local y empieza a copiar. */
    fun start(tvFd: Int, timeoutMs: Int) {
        scope.launch {
            val local = acceptOne(timeoutMs) ?: return@launch close()
            localFd = local
            copyLoop(tvFd, local)
        }
    }

    /** Puerto de origen de la conexión aceptada (para compararlo con el del NWConnection). */
    @Volatile var acceptedPort: Int? = null; private set
    @Volatile private var listenClosed = false

    private fun closeListen() { if (!listenClosed) { listenClosed = true; close(listenFd) } }

    /** Acepta UNA conexión de 127.0.0.1 (las de otro origen se cierran sin leer) y cierra la escucha. */
    private fun acceptOne(timeoutMs: Int): Int? {
        var waited = 0
        while (!closed && waited < timeoutMs) {
            if (pollIn(listenFd, 250) > 0) {
                val (fd, ip, port) = memScoped {
                    val peer = alloc<sockaddr_in>()
                    val len = alloc<socklen_tVar>()
                    len.value = sizeOf<sockaddr_in>().convert()
                    val fd = accept(listenFd, peer.ptr.reinterpret(), len.ptr)
                    val a = peer.sin_addr.s_addr.toLong()
                    val ip = "${a and 0xFF}.${(a shr 8) and 0xFF}.${(a shr 16) and 0xFF}.${(a shr 24) and 0xFF}"
                    val p = peer.sin_port.toInt()
                    Triple(fd, ip, ((p and 0xFF) shl 8) or ((p shr 8) and 0xFF))
                }
                if (fd >= 0) {
                    if (!LoopbackRelayPolicy.acceptPeer(ip, acceptedPort != null)) { close(fd); continue }
                    acceptedPort = port
                    closeListen() // un solo uso: nadie más puede conectarse
                    fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) or O_NONBLOCK)
                    memScoped {
                        val one = alloc<IntVar>(); one.value = 1
                        setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, sizeOf<IntVar>().convert())
                    }
                    return fd
                }
            }
            waited += 250
        }
        return null
    }

    private fun pollIn(fd: Int, ms: Int): Int = memScoped {
        val p = alloc<pollfd>()
        p.fd = fd; p.events = POLLIN.toShort(); p.revents = 0
        poll(p.ptr, 1u, ms)
    }

    private fun copyLoop(a: Int, b: Int) {
        val buf = ByteArray(64 * 1024)
        while (scope.isActive && !closed) {
            val ready = memScoped {
                val fds = allocArray<pollfd>(2)
                fds[0].fd = a; fds[0].events = POLLIN.toShort(); fds[0].revents = 0
                fds[1].fd = b; fds[1].events = POLLIN.toShort(); fds[1].revents = 0
                val r = poll(fds, 2u, 250)
                if (r <= 0) 0 else ((if (fds[0].revents.toInt() != 0) 1 else 0) or (if (fds[1].revents.toInt() != 0) 2 else 0))
            }
            if (ready and 1 != 0 && !pass(a, b, buf)) break
            if (ready and 2 != 0 && !pass(b, a, buf)) break
        }
        close()
    }

    /** Copia lo disponible de [from] a [to]. false si se cerró o falló. */
    private fun pass(from: Int, to: Int, buf: ByteArray): Boolean {
        val k = buf.usePinned { recv(from, it.addressOf(0), buf.size.convert(), 0) }
        if (k == 0L) return false
        if (k < 0) { val e = errno; return e == EAGAIN || e == EWOULDBLOCK || e == EINTR }
        var sent = 0
        var spins = 0
        while (sent < k) {
            val w = buf.usePinned { send(to, it.addressOf(sent), (k - sent).convert(), 0) }
            if (w < 0) {
                val e = errno
                if ((e == EAGAIN || e == EWOULDBLOCK || e == EINTR) && spins++ < 120_000 && !closed) {
                    memScoped { val p = alloc<pollfd>(); p.fd = to; p.events = platform.posix.POLLOUT.toShort(); p.revents = 0; poll(p.ptr, 1u, 250) }
                    continue
                }
                return false
            }
            sent += w.toInt()
        }
        return true
    }

    fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        localFd.takeIf { it >= 0 }?.let { shutdown(it, SHUT_RDWR); close(it) }
        closeListen()
    }
}

/**
 * Identidad del Llavero: guarda el certificado (etiqueta «AllThis ADB <id>», solo este iPhone) y busca la identidad
 * que el Llavero forma con la clave privada del equipo. Se reemplaza en cada conexión (el certificado lleva fechas).
 */
@OptIn(ExperimentalForeignApi::class)
internal object KeychainIdentity {
    private fun label(id: String) = "AllThis ADB $id"

    private fun <T> dict(pairs: List<Pair<CFStringRef?, CFTypeRef?>>, block: (CFDictionaryRef?) -> T): T {
        val d = CFDictionaryCreateMutable(null, pairs.size.convert(), kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        pairs.forEach { CFDictionaryAddValue(d, it.first, it.second) }
        try { return block(d) } finally { CFRelease(d) }
    }

    fun deleteCertificate(id: String) {
        val l = CFBridgingRetain(label(id))
        try { dict(listOf(kSecClass to kSecClassCertificate, kSecAttrLabel to l)) { q -> SecItemDelete(q) } } finally { CFRelease(l) }
    }

    fun secIdentity(identity: AdbTlsIdentity): platform.Security.sec_identity_t? {
        deleteCertificate(identity.keyId)
        val der = CFBridgingRetain(identity.certDer.toNSData())
        val cert: SecCertificateRef = SecCertificateCreateWithData(null, der?.reinterpret()) ?: run { CFRelease(der); return null }
        CFRelease(der)
        val l = CFBridgingRetain(label(identity.keyId))
        try {
            val status = dict(listOf(kSecClass to kSecClassCertificate, kSecValueRef to cert, kSecAttrLabel to l,
                kSecAttrAccessible to kSecAttrAccessibleWhenUnlockedThisDeviceOnly)) { q -> SecItemAdd(q, null) }
            if (status != errSecSuccess && status != errSecDuplicateItem) return null
        } finally { CFRelease(l) }
        CFRelease(cert)
        // Busca la identidad cuyo certificado es exactamente el nuestro.
        val all: CFArrayRef = dict(listOf(kSecClass to kSecClassIdentity, kSecReturnRef to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitAll)) { q ->
            memScoped {
                val out = alloc<CFTypeRefVar>()
                if (SecItemCopyMatching(q, out.ptr) == errSecSuccess) out.value?.reinterpret() else null
            }
        } ?: return null
        try {
            for (i in 0 until CFArrayGetCount(all)) {
                val ident: SecIdentityRef = CFArrayGetValueAtIndex(all, i)?.reinterpret() ?: continue
                val certOut = memScoped {
                    val c = alloc<SecCertificateRefVar>()
                    if (SecIdentityCopyCertificate(ident, c.ptr) == errSecSuccess) c.value else null
                } ?: continue
                val data = SecCertificateCopyData(certOut)
                CFRelease(certOut)
                val bytes = (CFBridgingRelease(data) as? NSData)?.toByteArray() ?: continue
                if (bytes.contentEquals(identity.certDer)) return sec_identity_create(ident)
            }
        } finally { CFRelease(all) }
        return null
    }
}
