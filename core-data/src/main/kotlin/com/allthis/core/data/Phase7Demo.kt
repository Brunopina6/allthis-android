package com.allthis.core.data

import com.allthis.core.data.model.Errand
import com.allthis.core.data.model.LastTimeItem
import com.allthis.core.data.model.Routine
import com.allthis.core.data.model.RoutineStep
import com.allthis.core.data.repository.ErrandRepository
import com.allthis.core.data.repository.LastTimeRepository
import com.allthis.core.data.repository.RoutineRepository
import com.allthis.core.organize.ErrandPriority
import com.allthis.core.organize.ErrandStatus
import com.allthis.core.organize.Every
import com.allthis.core.organize.PeriodUnit
import com.allthis.core.organize.RoutineKind
import java.time.LocalDate

/**
 * Datos de EJEMPLO del bloque A1 (última vez, gestiones y rutinas). Todo lleva isDemo y se elimina desde Ajustes.
 * Nada de esto avisa: sin recordatorios, sin plazos con aviso y rutinas sin notificación ni insistencia.
 */
class Phase7Demo(
    private val lastTime: LastTimeRepository,
    private val errands: ErrandRepository,
    private val routines: RoutineRepository,
) {
    suspend fun seed() {
        val today = LocalDate.now()
        if (lastTime.items().none { it.isDemo }) {
            val id = lastTime.save(LastTimeItem(title = "Cambiar las sábanas (ejemplo)", category = "Casa", every = Every(2, PeriodUnit.WEEKS), isDemo = true))
            lastTime.log(id, today.minusDays(16))
            lastTime.log(id, today.minusDays(30))
            lastTime.save(LastTimeItem(title = "Revisar la presión de las ruedas (ejemplo)", category = "Coche", every = Every(1, PeriodUnit.MONTHS), isDemo = true))
        }
        if (errands.all().none { it.isDemo }) {
            errands.save(
                Errand(
                    title = "Renovar un documento (ejemplo)", status = ErrandStatus.WAITING, priority = ErrandPriority.NORMAL,
                    organism = "Organismo de ejemplo", startDate = today.minusDays(10), waitingSince = today.minusDays(6),
                    nextAction = "Llamar si no responden", note = "Gestión ficticia para ver cómo funciona.", isDemo = true,
                ),
            )
        }
        if (routines.all().none { it.isDemo }) {
            val k = RoutineKind.MORNING
            routines.save(
                Routine(
                    name = "Rutina de mañana (ejemplo)", kind = k, days = k.defaultDays, minute = k.defaultMinute, notify = false, isDemo = true,
                    steps = k.steps.mapIndexed { i, s -> RoutineStep(title = s, sortOrder = i) },
                ),
            )
        }
    }

    suspend fun removeDemo() {
        lastTime.removeDemo()
        errands.removeDemo()
        routines.removeDemo()
    }
}
