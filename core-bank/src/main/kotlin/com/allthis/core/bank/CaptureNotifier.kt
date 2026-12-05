package com.allthis.core.bank

import android.content.Context
import androidx.core.app.NotificationCompat
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.repository.IngestResult
import com.allthis.core.finance.Money
import com.allthis.core.finance.ParsedOperation
import com.allthis.core.finance.TxStatus
import com.allthis.core.finance.TxType
import com.allthis.core.notifications.AllThisNotifications

/**
 * NODE-BNK. Aviso discreto (sin vibración) cuando AllThis anota un movimiento leído de un aviso del banco o de la cartera,
 * para que el usuario sepa al momento qué se ha guardado. Si Finanzas está protegido, no muestra importes ni comercios.
 */
object CaptureNotifier {
    /** Título y texto del aviso; null si no hay que avisar (aviso repetido). */
    fun texts(op: ParsedOperation, result: IngestResult, hidden: Boolean): Pair<String, String>? {
        if (result is IngestResult.Repeated) return null
        if (hidden) return "Movimiento anotado" to "Abre AllThis para verlo"
        val amount = Money.format(op.amountCents, op.currency)
        val what = when (op.type) {
            TxType.INCOME -> "Ingreso anotado"
            TxType.REFUND -> "Devolución anotada"
            TxType.TRANSFER -> "Traspaso anotado"
            else -> "Gasto anotado"
        }
        val place = op.merchant?.let { " · $it" }.orEmpty()
        val status = if (result is IngestResult.Saved) result.status else op.status
        return when {
            result is IngestResult.PossibleDuplicate -> "¿Compra repetida?" to "$amount$place: parece la misma que otro aviso. Revísalo en Finanzas"
            status == TxStatus.REVIEW -> "$what: $amount" to "El aviso no dice el comercio: complétalo en Finanzas"
            status == TxStatus.PENDING -> "$what: $amount$place" to "Pendiente de confirmar por el banco"
            status == TxStatus.CANCELLED -> "Operación anulada: $amount$place" to "No cuenta en tus gastos"
            else -> "$what: $amount$place" to "Ya está en Finanzas y en tus gráficos"
        }
    }

    suspend fun notify(context: Context, data: AllThisData, op: ParsedOperation, result: IngestResult) {
        val id = when (result) { is IngestResult.Saved -> result.id; is IngestResult.PossibleDuplicate -> result.id; is IngestResult.Repeated -> return }
        val hidden = runCatching { data.access.isProtected(ModuleIds.FINANCES) }.getOrDefault(false)
        val (title, text) = texts(op, result, hidden) ?: return
        val prefs = runCatching { data.prefs.current() }.getOrNull()
        val shown = AllThisNotifications.show(context, AllThisNotifications.Content(
            id = 0x4100_0000 + (id % 0x00FF_FFFF).toInt(), title = title, text = text, alarm = false, vibrate = false, soundUri = null,
            contentIntent = BudgetNotifier.openModule(context, ModuleIds.FINANCES),
            hideOnLockScreen = hidden || prefs?.hideSensitiveOnLockScreen ?: true,
            category = NotificationCompat.CATEGORY_STATUS, modules = listOf(ModuleIds.FINANCES),
            publicText = "Movimiento anotado",
        ))
        data.diagnostics.log("NODE-BNK", if (shown) "INFO" else "WARN", "capture notice tx #$id shown=$shown")
    }
}
