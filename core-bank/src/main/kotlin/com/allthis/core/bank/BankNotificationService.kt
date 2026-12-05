package com.allthis.core.bank

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.allthis.core.data.AllThisData
import com.allthis.core.data.repository.IngestResult
import com.allthis.core.finance.BankNotificationParser
import com.allthis.core.finance.BankProfiles
import com.allthis.core.finance.ParseOutcome
import com.allthis.core.finance.RawNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * NODE-BNK. Lee SOLO las notificaciones de las apps que el usuario ha elegido, y solo con su consentimiento.
 * - El texto del aviso se procesa en memoria y se descarta: nunca se guarda ni se registra en los diagnósticos.
 * - Avisos con códigos, claves o contraseñas se descartan sin procesar.
 * - Lo único que se guarda es el movimiento resultante (importe, comercio, fecha, 4 últimos dígitos si venían enmascarados).
 */
class BankNotificationService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val n = sbn.notification ?: return
        // Resúmenes de grupo: repiten avisos individuales.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val raw = RawNotification(pkg, title, text, big, sbn.postTime, sbn.key.orEmpty())
        scope.launch { handle(raw) }
    }

    internal suspend fun handle(raw: RawNotification) {
        val settings = BankNotificationSettings(applicationContext)
        val p = settings.current()
        if (!p.enabled) return
        val data = runCatching { AllThisData.get }.getOrNull() ?: return
        if (raw.packageName !in p.packages) {
            // Un banco o cartera conocidos avisan pero no están marcados: se anota solo el nombre del paquete (sin leer el aviso)
            // para poder explicar al usuario por qué no se registró su pago.
            if (BankProfiles.forPackage(raw.packageName) != BankProfiles.GENERIC) {
                data.diagnostics.log("NODE-BNK", "INFO", "known payment app not selected: ${raw.packageName}")
            }
            return
        }
        when (val r = BankNotificationParser.parse(raw)) {
            is ParseOutcome.Sensitive -> {
                settings.count(sensitive = true)
                data.diagnostics.log("NODE-BNK", "INFO", "notification discarded: sensitive content")
            }
            is ParseOutcome.Ignored -> {
                settings.count(ignored = true)
                // Solo el motivo y la app, nunca el texto: sirve para saber por qué un pago no se anotó.
                data.diagnostics.log("NODE-BNK", "INFO", "notification ignored: ${r.reason} from ${raw.packageName}")
            }
            is ParseOutcome.Operation -> {
                val res = data.finance.ingest(r.op)
                if (res !is IngestResult.Repeated) settings.count(captured = true)
                val outcome = when (res) { is IngestResult.Saved -> "saved status=${res.status}"; is IngestResult.Repeated -> "repeated"; is IngestResult.PossibleDuplicate -> "possible duplicate" }
                data.diagnostics.log("NODE-BNK", "INFO", "notification from profile=${r.op.profile}: $outcome")
                if (p.notifyCaptured) runCatching { CaptureNotifier.notify(applicationContext, data, r.op, res) }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching { AllThisData.get }.getOrNull()?.let { scope.launch { it.diagnostics.log("NODE-BNK", "INFO", "listener connected") } }
    }

    /** MIUI y otros sistemas desconectan el lector para ahorrar batería: se pide volver a conectarlo. */
    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        runCatching { AllThisData.get }.getOrNull()?.let { scope.launch { it.diagnostics.log("NODE-BNK", "WARN", "listener disconnected: rebind requested") } }
        runCatching { requestRebind(android.content.ComponentName(this, BankNotificationService::class.java)) }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
