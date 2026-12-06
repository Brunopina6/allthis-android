package com.allthis.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.allthis.core.common.modules.ModuleIds

/**
 * A10 · AllThis Quick: atajos al mantener pulsado el icono y el botón «Añadir a AllThis» del panel de ajustes
 * rápidos. Solo abren AllThis en la pantalla indicada (el bloqueo de la app y de los módulos sigue aplicándose).
 */
object QuickAccess {
    private fun open(context: Context, extra: (Intent) -> Unit): Intent =
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).also(extra)

    fun quickAddIntent(context: Context) = open(context) { it.putExtra("com.allthis.QUICK_ADD", true) }

    /** Atajos dinámicos: funcionan igual en la app real y en la de pruebas (otro applicationId). */
    fun installShortcuts(context: Context) = runCatching {
        fun sc(id: String, label: String, long: String, icon: Int, extra: (Intent) -> Unit) =
            ShortcutInfoCompat.Builder(context, id).setShortLabel(label).setLongLabel(long)
                .setIcon(IconCompat.createWithResource(context, icon)).setIntent(open(context, extra)).build()
        val list = listOf(
            sc("add", "Añadir", "Añadir algo nuevo", R.drawable.ic_shortcut_add) { it.putExtra("com.allthis.QUICK_ADD", true) },
            sc("search", "Buscar", "Buscar en AllThis", R.drawable.ic_shortcut_search) { it.putExtra("com.allthis.OPEN_MODULE", ModuleIds.SEARCH) },
            sc("qr", "Leer QR", "Leer un código QR", R.drawable.ic_shortcut_qr) { it.putExtra("com.allthis.OPEN_MODULE", ModuleIds.QR) },
            sc("translate", "Traducir", "Abrir el traductor", R.drawable.ic_shortcut_translate) { it.putExtra("com.allthis.OPEN_MODULE", ModuleIds.TRANSLATE) },
        )
        ShortcutManagerCompat.setDynamicShortcuts(context, list.take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(1)))
    }
}

/** Botón del panel de ajustes rápidos: abre «Añadir» de AllThis. */
class QuickAddTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = android.service.quicksettings.Tile.STATE_INACTIVE; updateTile() }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        val intent = QuickAccess.quickAddIntent(this)
        val go = {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            } else startActivityAndCollapse(intent)
        }
        // Con el móvil bloqueado, primero se desbloquea (nunca se abre AllThis encima de la pantalla de bloqueo).
        if (isLocked) unlockAndRun { go() } else go()
    }
}
