package com.allthis.core.bank

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.repository.FinanceAlerts
import com.allthis.core.finance.Money
import com.allthis.core.notifications.AllThisNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Avisos de presupuesto (50/75/90/100 % o umbrales propios). Si Finanzas está protegido, el aviso no muestra importes ni categorías. */
object BudgetNotifier {
    const val EXTRA_OPEN_MODULE = "com.allthis.OPEN_MODULE"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(context: Context, data: AllThisData) {
        val app = context.applicationContext
        data.financeAlerts = FinanceAlerts { budgetId, name, percent, spent, limit ->
            scope.launch {
                val hidden = runCatching { data.access.isProtected(ModuleIds.FINANCES) }.getOrDefault(false)
                val prefs = data.prefs.current()
                val (title, text) = when {
                    hidden -> "Aviso de presupuesto" to "Abre AllThis para ver el detalle"
                    percent >= 100 -> "Has superado el presupuesto de $name" to "${Money.format(spent)} de ${Money.format(limit)} ($percent %)"
                    else -> "Llevas el $percent % del presupuesto de $name" to "${Money.format(spent)} de ${Money.format(limit)}"
                }
                val shown = AllThisNotifications.show(app, AllThisNotifications.Content(
                    id = 0x4000_0000 + budgetId.toInt(), title = title, text = text, alarm = false, vibrate = true, soundUri = null,
                    contentIntent = openModule(app, ModuleIds.FINANCES), hideOnLockScreen = hidden || prefs.hideSensitiveOnLockScreen,
                    category = NotificationCompat.CATEGORY_STATUS, modules = listOf(ModuleIds.FINANCES),
                ))
                data.diagnostics.log("NODE-FIN", if (shown) "INFO" else "WARN", "budget #$budgetId alert level shown=$shown")
            }
        }
    }

    fun openModule(context: Context, module: String): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        launch.data = Uri.parse("allthis://module/$module")
        launch.putExtra(EXTRA_OPEN_MODULE, module)
        return PendingIntent.getActivity(context, module.hashCode(), launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
