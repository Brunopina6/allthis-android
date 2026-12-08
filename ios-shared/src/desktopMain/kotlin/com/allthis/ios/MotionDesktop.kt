package com.allthis.ios.data

/** En el ordenador no hay Core Motion: la disponibilidad, el permiso y las muestras se fijan en las pruebas. */
actual object MotionActivity {
    var isAvailable = true
    var access = MotionAccess.UNKNOWN
    /** Qué contesta la persona cuando se le pide permiso. */
    var grantOnRequest = true
    var samples = mutableListOf<MotionSample>()
    var requests = 0
    /** Consultas hechas (desde, hasta). */
    val queries = mutableListOf<Pair<Long, Long>>()

    fun reset() { isAvailable = true; access = MotionAccess.UNKNOWN; grantOnRequest = true; samples = mutableListOf(); requests = 0; queries.clear() }

    actual fun available(): Boolean = isAvailable

    actual fun status(): String = if (!isAvailable) MotionAccess.UNAVAILABLE else access

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        requests++
        if (!isAvailable) return onResult(false, MotionAccess.explain(MotionAccess.UNAVAILABLE))
        if (access == MotionAccess.UNKNOWN) access = if (grantOnRequest) MotionAccess.GRANTED else MotionAccess.DENIED
        onResult(access == MotionAccess.GRANTED, if (access == MotionAccess.GRANTED) null else MotionAccess.explain(access))
    }

    actual fun query(from: Long, to: Long, onResult: (List<MotionSample>?, String?) -> Unit) {
        queries += from to to
        if (status() != MotionAccess.GRANTED) return onResult(null, MotionAccess.explain(status()))
        onResult(samples.filter { it.start in from..to }, null)
    }
}
