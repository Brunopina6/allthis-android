package com.allthis.core.data

import com.allthis.core.data.model.QrSource
import com.allthis.core.data.model.ToolTimer
import com.allthis.core.data.repository.QrHistoryRepository
import com.allthis.core.data.repository.TimerRepository
import com.allthis.core.database.dao.QrHistoryDao
import com.allthis.core.organize.PomodoroPlan
import com.allthis.core.organize.TimerKind

/**
 * Datos de EJEMPLO del bloque A2 (historial de QR y temporizadores). Todo lleva isDemo y se elimina desde Ajustes.
 * Los temporizadores de ejemplo quedan parados: no suena nada.
 */
class A2Demo(
    private val qr: QrHistoryRepository,
    private val timers: TimerRepository,
    private val qrDao: QrHistoryDao,
) {
    suspend fun seed() {
        if (qr.all().none { it.isDemo }) {
            qr.record("https://example.org/menu", "URL", "QR", QrSource.SCAN, "Carta del restaurante (ejemplo)", isDemo = true)
            qr.record("WIFI:T:WPA;S:Red de ejemplo;P:clave-ficticia;;", "WIFI", "QR", QrSource.CREATED, "Wi-Fi de invitados (ejemplo)", isDemo = true)
                ?.let { qr.setFavorite(it, true) }
            qr.record("8410000000000", "PRODUCT", "EAN", QrSource.SCAN, "Código de barras (ejemplo)", isDemo = true)
        }
        if (timers.all().none { it.isDemo }) {
            timers.save(ToolTimer(label = "Pasta (ejemplo)", durationSec = 10 * 60, isDemo = true))
            timers.save(ToolTimer(label = "Estudio (ejemplo)", kind = TimerKind.POMODORO, plan = PomodoroPlan(), isDemo = true))
        }
    }

    suspend fun removeDemo() {
        qrDao.deleteDemo()
        timers.removeDemo()
    }
}
