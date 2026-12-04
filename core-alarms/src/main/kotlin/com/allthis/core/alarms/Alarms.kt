package com.allthis.core.alarms

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.allthis.core.notifications.AllThisNotifications

/** Fachada pública del nodo de alarmas. */
object Alarms {
    fun createScheduler(context: Context): AndroidReminderScheduler = AndroidReminderScheduler(context.applicationContext)

    fun start(context: Context) {
        AllThisNotifications.ensureBaseChannels(context)
        MaintenanceWorker.enqueue(context)
    }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun canUseFullScreen(context: Context): Boolean = AlarmHandler.canUseFullScreen(context)

    /** Oculta ya las notificaciones visibles de módulos que acaban de protegerse. */
    suspend fun refreshProtectedNotifications(context: Context) = AlarmHandler.refreshProtected(context.applicationContext)

    /** Aviso de un recordatorio por ubicación (respeta la protección de módulos). */
    suspend fun showPlaceReminder(context: Context, taskId: Long, placeText: String) = AlarmHandler.showTask(context.applicationContext, taskId, placeText)

    /** Intent a la pantalla del sistema para conceder alarmas exactas (Android 12+). */
    fun exactAlarmSettingsIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        else null

    fun fullScreenSettingsIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= 34)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
        else null
}
