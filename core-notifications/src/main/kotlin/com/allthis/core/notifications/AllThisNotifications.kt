package com.allthis.core.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Nodo NODE-NTF: canales y construcción de notificaciones. No conoce la lógica de negocio. */
object AllThisNotifications {
    const val CHANNEL_EVENTS = "events"
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_ALARMS = "alarms"
    const val GROUP_ALERTS = "allthis_alerts"
    private const val SAGE = 0xFF5E8F62.toInt()

    data class Action(val title: String, val intent: PendingIntent)

    data class Content(
        val id: Int,
        val title: String,
        val text: String,
        val alarm: Boolean,
        val vibrate: Boolean,
        val soundUri: String?,
        val contentIntent: PendingIntent,
        val fullScreenIntent: PendingIntent? = null,
        val actions: List<Action> = emptyList(),
        val hideOnLockScreen: Boolean = true,
        val category: String = NotificationCompat.CATEGORY_REMINDER,
    )

    fun ensureBaseChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_EVENTS, "Avisos de acontecimientos", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Avisos anticipados y del momento exacto de tus cuentas atrás"
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_REMINDERS, "Recordatorios y tareas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Recordatorios con hora de tus tareas"
            enableVibration(true)
        })
        nm.createNotificationChannel(alarmChannel(CHANNEL_ALARMS, "Alarmas sonoras", null, true))
    }

    private fun alarmChannel(id: String, name: String, sound: Uri?, vibrate: Boolean): NotificationChannel =
        NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alarmas sonoras de acontecimientos"
            setSound(
                sound ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(vibrate)
            setBypassDnd(false)
        }

    /**
     * En Android O+ el sonido/vibración pertenecen al canal: para respetar el sonido y la
     * vibración elegidos en cada aviso se crea (bajo demanda) un canal por combinación.
     */
    private fun channelFor(context: Context, c: Content): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return if (c.alarm) CHANNEL_ALARMS else CHANNEL_EVENTS
        if (c.soundUri == null && c.vibrate) return if (c.alarm) CHANNEL_ALARMS else if (c.category == NotificationCompat.CATEGORY_REMINDER) CHANNEL_REMINDERS else CHANNEL_EVENTS
        val nm = context.getSystemService(NotificationManager::class.java)
        val key = "${if (c.alarm) "alarm" else "notif"}_${if (c.vibrate) "v" else "nv"}_${(c.soundUri ?: "default").hashCode().toUInt().toString(16)}"
        if (nm.getNotificationChannel(key) == null) {
            val name = (if (c.alarm) "Alarma" else "Aviso") + (if (c.soundUri != null) " · sonido personalizado" else "") + (if (!c.vibrate) " · sin vibración" else "")
            val ch = if (c.alarm) alarmChannel(key, name, c.soundUri?.let(Uri::parse), c.vibrate)
            else NotificationChannel(key, name, NotificationManager.IMPORTANCE_HIGH).apply {
                c.soundUri?.let { setSound(Uri.parse(it), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()) }
                enableVibration(c.vibrate)
            }
            nm.createNotificationChannel(ch)
        }
        return key
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Devuelve false si Android no permite publicar (permiso denegado). */
    fun show(context: Context, c: Content): Boolean {
        ensureBaseChannels(context)
        if (!canPost(context)) return false
        val channel = channelFor(context, c)
        val publicVersion = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_allthis)
            .setColor(SAGE)
            .setContentTitle("AllThis")
            .setContentText(if (c.alarm) "Alarma de un acontecimiento" else "Tienes un aviso")
            .build()
        val b = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_allthis)
            .setColor(SAGE)
            .setContentTitle(c.title)
            .setContentText(c.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(c.text))
            .setContentIntent(c.contentIntent)
            .setAutoCancel(!c.alarm)
            .setOngoing(c.alarm)
            .setCategory(if (c.alarm) NotificationCompat.CATEGORY_ALARM else c.category)
            .setPriority(if (c.alarm) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setVisibility(if (c.hideOnLockScreen) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_PUBLIC)
            .setPublicVersion(publicVersion)
        if (!c.vibrate) b.setVibrate(longArrayOf(0))
        c.fullScreenIntent?.let { b.setFullScreenIntent(it, true) }
        c.actions.forEach { b.addAction(0, it.title, it.intent) }
        val n = b.build()
        if (c.alarm) n.flags = n.flags or Notification.FLAG_INSISTENT
        return try {
            NotificationManagerCompat.from(context).notify(c.id, n); true
        } catch (_: SecurityException) { false }
    }

    fun cancel(context: Context, id: Int) = NotificationManagerCompat.from(context).cancel(id)
}
