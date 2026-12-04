package com.allthis.core.ai

import org.junit.Assert.assertEquals
import org.junit.Test

/** Texto de progreso de la descarga del modelo (en el Redmi se quedaba en «0,0 GB de 0,6 GB» y parecía atascada). */
class AiProgressTest {
    private val mb = 1024L * 1024

    @Test fun smallSizesInMegabytes() {
        assertEquals("17 MB", AiModelManager.size(17 * mb + 300))
        assertEquals("585 MB", AiModelManager.size(613_722_264))
        assertEquals("2,4 GB", AiModelManager.size(2_588_147_712))
    }

    @Test fun progressWithSpeedAndTimeLeft() {
        assertEquals("17 MB de 585 MB · 2 %", AiModelManager.progressText(17 * mb, 613_722_264, null))
        // 40 KB/s con 568 MB por bajar: más de 3 horas.
        assertEquals("17 MB de 585 MB · 2 % · 40 KB/s · quedan unas 4 h 2 min", AiModelManager.progressText(17 * mb, 613_722_264, 40.0 * 1024))
        assertEquals("300 MB de 585 MB · 51 % · 5,0 MB/s · quedan menos de 2 min", AiModelManager.progressText(300 * mb, 613_722_264, 5.0 * mb))
        assertEquals("100 MB de 585 MB · 17 % · 1,0 MB/s · quedan unos 8 min", AiModelManager.progressText(100 * mb, 613_722_264, 1.0 * mb))
    }
}
