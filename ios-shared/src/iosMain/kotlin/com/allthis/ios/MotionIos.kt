package com.allthis.ios.data

import platform.CoreMotion.CMMotionActivity
import platform.CoreMotion.CMMotionActivityManager
import platform.Foundation.NSDate
import platform.Foundation.NSOperationQueue
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970

/**
 * Movimiento con CMMotionActivityManager. iOS guarda unos 7 días de actividad y la devuelve con
 * `queryActivityStartingFromDate:toDate:toQueue:withHandler:` aunque AllThis estuviera cerrada. No hay API para pedir el
 * permiso: lo pide la primera consulta. Nada se registra en los logs (ni horas ni actividades).
 */
actual object MotionActivity {
    /** Se guarda mientras dura una consulta (si se libera antes, iOS no llama al handler). */
    private var manager: CMMotionActivityManager? = null

    actual fun available(): Boolean = CMMotionActivityManager.isActivityAvailable()

    actual fun status(): String {
        if (!available()) return MotionAccess.UNAVAILABLE
        // CMAuthorizationStatus: 0 sin decidir, 1 restringido, 2 denegado, 3 concedido.
        return when (CMMotionActivityManager.authorizationStatus().toLong()) {
            3L -> MotionAccess.GRANTED
            2L -> MotionAccess.DENIED
            1L -> MotionAccess.RESTRICTED
            else -> MotionAccess.UNKNOWN
        }
    }

    actual fun requestAccess(onResult: (Boolean, String?) -> Unit) {
        if (!available()) return onResult(false, MotionAccess.explain(MotionAccess.UNAVAILABLE))
        if (status() == MotionAccess.GRANTED) return onResult(true, null)
        // Una consulta corta hace que iOS enseñe el aviso de permiso; al responder, se mira el estado.
        val now = Store.now()
        query(now - 60_000, now) { _, _ ->
            val s = status()
            onResult(s == MotionAccess.GRANTED, if (s == MotionAccess.GRANTED) null else MotionAccess.explain(s))
        }
    }

    actual fun query(from: Long, to: Long, onResult: (List<MotionSample>?, String?) -> Unit) {
        if (!available()) return onResult(null, MotionAccess.explain(MotionAccess.UNAVAILABLE))
        val s = status()
        if (s == MotionAccess.DENIED || s == MotionAccess.RESTRICTED) return onResult(null, MotionAccess.explain(s))
        val m = CMMotionActivityManager()
        manager = m
        m.queryActivityStartingFromDate(date(from), toDate = date(to), toQueue = NSOperationQueue.mainQueue) { list, error ->
            manager = null
            if (error != null) {
                val now = status()
                onResult(null, if (now != MotionAccess.GRANTED) MotionAccess.explain(now) else "No se pudo leer la actividad de Movimiento.")
                return@queryActivityStartingFromDate
            }
            val out = list.orEmpty().mapNotNull { it as? CMMotionActivity }.map { a ->
                MotionSample(
                    start = (a.startDate.timeIntervalSince1970 * 1000).toLong(),
                    automotive = a.automotive, stationary = a.stationary, walking = a.walking || a.running,
                    confidence = a.confidence.toInt().coerceIn(0, 2),
                )
            }
            onResult(out, null)
        }
    }

    private fun date(ms: Long): NSDate = NSDate.dateWithTimeIntervalSince1970(ms / 1000.0)
}
