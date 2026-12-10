package com.allthis.ios.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

// Herramientas al abrir AllThis y al volver a ella (plan 3.7, 10-dic): se cuelgan de [AppTriggers] (base común) para no tocar el
// arranque de la app. Cada uno va aislado: si falla, AppTriggers lo apunta en el registro técnico y los demás siguen.
object ToolsHooks {
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * - «descargas» (al abrir): vuelve a enganchar las descargas en segundo plano del modelo de IA y de File Finder, también las
     *   que terminaron con AllThis cerrada.
     * - «capturas» (al abrir y al volver): capturas de pantalla nuevas, si está activado, hay permiso y la sección no está cerrada con Face ID.
     * - «versiones» (al volver): versiones nuevas de los favoritos de File Finder (como al abrir: cada 6 h como mucho).
     */
    fun install(): () -> Unit {
        val stops = listOf(
            AppTriggers.add("descargas") { s, t -> if (t == AppTrigger.OPEN || t == AppTrigger.FOREGROUND) restoreDownloads(s) },
            AppTriggers.add("capturas") { s, t ->
                if (t == AppTrigger.OPEN || t == AppTrigger.FOREGROUND) ShotInbox.check(s, locked = ShotInbox.NODE in lockedNow(s.data.value))
            },
            AppTriggers.add("versiones") { s, t -> if (t == AppTrigger.FOREGROUND) work.launch { runCatching { FinderUpdates.check(s) } } },
        )
        return { stops.forEach { it() } }
    }

    private fun lockedNow(d: AppData): Set<String> = runCatching { NodeLock.locked(d, NodeLock.unlocked.value, Biometrics.kind() != null) }.getOrDefault(emptySet())

    fun restoreDownloads(store: Store) {
        if (!BgQueue.available()) return
        LocalAiModel.restore()
        DownloadQueue.restore(store)
        BgQueue.restore()
    }

    /** `allthis://versiones`: comprueba ya (sin esperar las 6 h) los favoritos de File Finder. */
    fun checkVersionsNow(store: Store) {
        work.launch { runCatching { FinderUpdates.check(store, force = true) } }
    }
}
