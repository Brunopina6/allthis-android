package com.allthis.ios.data

/**
 * En el ordenador (pruebas): doble determinista de [NetLab]. No envía nada a la red: sin gancho puesto, el eco no responde, no hay
 * nombres y el UDP dice que no está disponible. Con un gancho, responde en el acto (sin hilos), como [NetProbe].
 */
actual object NetLab {
    /** (host, ttl) → resultado del eco. */
    var fakeEcho: ((String, Int) -> IcmpOutcome)? = null
    var fakeReverse: ((String) -> String?)? = null
    /** (ip, puerto, ¿difusión?) → null si se «envió» o el motivo. */
    var fakeUdp: ((String, Int, Boolean) -> String?)? = null
    val echoLog = java.util.Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
    val udpLog = java.util.Collections.synchronizedList(mutableListOf<Triple<String, Int, ByteArray>>())

    actual fun echo(host: String, ttl: Int, ident: Int, seq: Int, timeoutMs: Int, onResult: (IcmpOutcome) -> Unit) {
        echoLog += host to ttl
        onResult(fakeEcho?.invoke(host, ttl) ?: IcmpOutcome(IcmpKind.TIMEOUT))
    }

    actual fun reverseName(ip: String, onResult: (String?) -> Unit) = onResult(fakeReverse?.invoke(ip))

    actual fun udpSend(ip: String, port: Int, data: ByteArray, broadcast: Boolean, onResult: (String?) -> Unit) {
        udpLog += Triple(ip, port, data)
        val f = fakeUdp ?: return onResult("UDP no disponible en el ordenador.")
        onResult(f(ip, port, broadcast))
    }

    fun reset() { fakeEcho = null; fakeReverse = null; fakeUdp = null; echoLog.clear(); udpLog.clear() }
}
