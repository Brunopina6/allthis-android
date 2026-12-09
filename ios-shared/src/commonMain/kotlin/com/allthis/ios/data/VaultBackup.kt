package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * Aviso de copia de la bóveda (9-dic). La bóveda no entra en la copia general y su clave solo está en el Llavero de este iPhone:
 * si se pierde el iPhone sin una copia de la bóveda, lo de dentro no se puede recuperar. Por eso el Inicio avisa cuando hay cambios
 * sin copia («4 cambios en la bóveda desde su última copia (hace 23 días)») y, con los avisos activados, llega una notificación
 * con texto neutro (nunca títulos ni nada del contenido). Usa el mismo «Recordarme hacer copia» de Ajustes (cada 7, 14 o 30 días).
 */
object VaultBackup {
    /** Días de calendario desde la última copia de la bóveda (null si no hay ninguna). */
    fun daysSince(d: AppData, now: Long): Int? =
        if (d.vaultBackupAt <= 0) null else Time.local(d.vaultBackupAt).date.daysUntil(Time.local(now).date).coerceAtLeast(0)

    /**
     * Toca avisar: la bóveda tiene algo, el recordatorio no está en «Nunca» y, o no se ha hecho nunca una copia de la bóveda, o hay
     * cambios desde la última y ya han pasado los días elegidos.
     */
    fun due(d: AppData, now: Long): Boolean {
        if (d.vault.isEmpty() || d.backupRemindDays <= 0) return false
        if (d.vaultBackupAt <= 0) return true
        return d.vaultChangesSinceBackup > 0 && (daysSince(d, now) ?: 0) >= d.backupRemindDays
    }

    /** «4 cambios en la bóveda desde su última copia (hace 23 días).» o «La bóveda (3 elementos) aún no tiene copia.» */
    fun text(d: AppData, now: Long): String {
        val days = daysSince(d, now)
        if (days == null) return "La bóveda (${d.vault.size} elemento${if (d.vault.size == 1) "" else "s"}) aún no tiene copia."
        val n = d.vaultChangesSinceBackup
        val ago = when (days) { 0 -> "hoy"; 1 -> "ayer"; else -> "hace $days días" }
        return if (n <= 0) "Copia de la bóveda al día (la última, $ago)."
        else "$n cambio${if (n == 1) "" else "s"} en la bóveda desde su última copia ($ago)."
    }

    /** Estado para la tarjeta de la copia de la bóveda: última copia, cambios y última comprobación. */
    fun status(d: AppData, now: Long): String = buildString {
        append(text(d, now))
        if (d.vaultBackupAt > 0) append(" Última copia: ${Format.date(Format.dayOf(d.vaultBackupAt))}.")
        if (d.vaultVerifiedAt > 0) append(" Comprobada el ${Format.date(Format.dayOf(d.vaultVerifiedAt))}.")
        if (d.vaultVerifiedAt <= 0 && d.vaultBackupAt > 0) append(" Aún no has comprobado ninguna copia.")
    }

    /**
     * Notificación del día que toca (a la hora de los avisos): los días de «Recordarme hacer copia» después de la última copia de la
     * bóveda o, si nunca se ha hecho, después de guardar en ella lo primero. Si ese día ya pasó, se repite cada tantos días (no a
     * diario). Texto neutro: no dice qué hay en la bóveda ni qué cambió. Nada si los avisos están apagados, el recordatorio en
     * «Nunca», la bóveda vacía o sin cambios.
     */
    fun planned(d: AppData, now: LocalDateTime): PlannedReminder? {
        if (!d.remindersOn || d.backupRemindDays <= 0 || d.vault.isEmpty()) return null
        if (d.vaultBackupAt > 0 && d.vaultChangesSinceBackup <= 0) return null
        val time = LocalTime(d.reminderHour.coerceIn(0, 23), 0)
        val every = d.backupRemindDays
        // Sin copia nunca hecha se cuenta desde lo más antiguo de la bóveda (antes avisaba ya al día siguiente, y luego a diario).
        val from = if (d.vaultBackupAt > 0) d.vaultBackupAt else d.vault.minOf { it.at }
        var at = LocalDateTime(Time.local(from).date.plus(every, DateTimeUnit.DAY), time)
        if (at <= now) {
            // Pasado el día, el siguiente aviso es a los mismos días del anterior: el primero que aún no ha llegado.
            val late = at.date.daysUntil(now.date)
            var next = at.date.plus((late / every) * every, DateTimeUnit.DAY)
            if (LocalDateTime(next, time) <= now) next = next.plus(every, DateTimeUnit.DAY)
            at = LocalDateTime(next, time)
        }
        return PlannedReminder("${ReminderPlan.PREFIX}vault-backup", "Copia de la bóveda",
            "Hay cambios en la bóveda sin copia. Documentos › Bóveda › Copia de la bóveda.", at)
    }

    /** Texto de la última comprobación de una copia general (Ajustes › Copia de seguridad), o null si nunca se ha comprobado. */
    fun generalVerified(d: AppData): String? =
        d.backupVerifiedAt.takeIf { it > 0 }?.let { "Última copia comprobada (se abrió entera con su contraseña): ${Format.date(Format.dayOf(it))}." }
}

/** Anota que una copia general del iPhone se ha abierto bien con su contraseña (se comprobaron sus huellas), aunque no se añada nada. */
fun Store.markBackupVerified(at: Long = Store.now()) = update { it.copy(backupVerifiedAt = at) }
