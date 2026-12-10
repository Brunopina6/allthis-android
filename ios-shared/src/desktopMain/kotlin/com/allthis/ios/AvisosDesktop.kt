package com.allthis.ios.data

// Doble determinista de AlarmKit (10-dic) para las pruebas de escritorio: se fija a mano si hay AlarmKit, el permiso y qué
// alarmas «acepta» el sistema. No suena nada.

actual object SystemAlarms {
    var isAvailable = true
    var auth = AlarmAuth.NOT_DETERMINED
    /** Lo que contesta el sistema al pedir permiso (null = concedido). */
    var answer: String? = null
    var asked = 0
    /** Alarmas puestas ahora mismo (lo último sincronizado y aceptado). */
    var current: List<AlarmSpec> = emptyList()
    var syncs = 0
    /** Claves que el sistema «rechaza» al programar. */
    var refuse: Set<String> = emptySet()

    actual fun available(): Boolean = isAvailable
    actual fun authorization(): AlarmAuth = if (!isAvailable) AlarmAuth.UNAVAILABLE else auth
    actual fun requestPermission(onResult: (String?) -> Unit) {
        asked++
        val missing = HostEnv.info().let { h -> if (h.mode == InstallMode.LIVECONTAINER && InstallModes.ALARMS_KEY !in h.declared) "LiveContainer no declara el permiso de alarmas: no se pide." else null }
        if (missing != null) return onResult(missing)
        if (answer == null) auth = AlarmAuth.AUTHORIZED else auth = AlarmAuth.DENIED
        onResult(answer)
    }
    /**
     * Con [hold], la respuesta no llega hasta [release] (como AlarmKit, que contesta más tarde y desde otro hilo): sirve para ver si
     * se lanzan dos sincronizaciones a la vez. [inFlight]: las que están en curso; [maxInFlight]: el máximo visto.
     */
    var hold = false
    private val waiting = ArrayDeque<() -> Unit>()
    var inFlight = 0
    var maxInFlight = 0
    actual fun sync(alarms: List<AlarmSpec>, onResult: (List<String>) -> Unit) {
        syncs++
        inFlight++
        maxInFlight = maxOf(maxInFlight, inFlight)
        val reply = {
            current = if (auth != AlarmAuth.AUTHORIZED) emptyList() else alarms.filter { it.key !in refuse }
            inFlight--
            onResult(current.map { it.key })
        }
        if (hold) waiting.addLast(reply) else reply()
    }
    /** Contesta la sincronización más antigua que esperaba. */
    fun release(): Boolean = waiting.removeFirstOrNull()?.let { it(); true } ?: false
    val waitingCount: Int get() = waiting.size
    fun reset() {
        isAvailable = true; auth = AlarmAuth.NOT_DETERMINED; answer = null; asked = 0; current = emptyList(); syncs = 0; refuse = emptySet()
        hold = false; waiting.clear(); inFlight = 0; maxInFlight = 0
    }
}
