package com.allthis.core.alarms

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.TaskItem
import com.allthis.core.data.model.TaskKind
import com.allthis.core.data.repository.TaskRepository
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.finance.BillingPeriod
import com.allthis.core.data.model.SubStatus
import com.allthis.core.notifications.AllThisNotifications
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Corrección 0.5.0: los avisos de suscripciones (y cualquier aviso de un módulo) se ocultan en cuanto se protege
 * el módulo, también los que ya estaban en la barra de notificaciones y los publicados por versiones anteriores.
 * Datos ficticios («Servicio Ficticio»).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProtectedNotificationsTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val now = 1_790_000_000_000L
    private val nm get() = ctx.getSystemService(NotificationManager::class.java)

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    @Before fun setUp(): Unit = runBlocking {
        AllThisData.reset()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { now }
        data.security.setModuleProtected(ModuleIds.FINANCES, false)
        shadowOf(ctx.applicationContext as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        nm.cancelAll()
    }

    @After fun tearDown(): Unit = runBlocking { data.security.setModuleProtected(ModuleIds.FINANCES, false); db.close(); AllThisData.reset() }

    private fun shown(id: Int): Notification? = shadowOf(nm).getNotification(id)
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

    private suspend fun subscriptionReminder(): TaskItem {
        val id = data.finance.saveSubscription(
            com.allthis.core.data.model.FinSubscription(
                name = "Servicio Ficticio", amountCents = 999, period = BillingPeriod.MONTHLY, status = SubStatus.ACTIVE,
                nextCharge = LocalDate.of(2026, 12, 20), remindDaysBefore = 2, categoryKey = "suscripciones",
            ),
        )
        val sub = data.finance.observeSubscriptions().first().first { it.id == id }
        return data.tasks.get(sub.reminderTaskId!!)!!
    }

    @Test fun `al proteger Finanzas se oculta la notificacion ya visible y las nuevas salen genericas`(): Unit = runBlocking {
        val task = subscriptionReminder()
        assertEquals(ModuleIds.FINANCES, task.ownerModule)
        AlarmHandler.showTask(ctx, task.id, null)
        val nid = AlarmContract.notificationIdForTask(task.id)
        assertTrue(shown(nid)!!.title().contains("Servicio Ficticio"))

        data.security.setModuleProtected(ModuleIds.FINANCES, true)
        AlarmHandler.refreshProtected(ctx)
        val masked = shown(nid)!!
        assertEquals("Aviso protegido", masked.title())
        assertFalse(masked.text().contains("9,99"))
        assertFalse(masked.extras.toString().contains("Ficticio"))

        // Un aviso nuevo con Finanzas protegido nunca revela el servicio ni el importe.
        nm.cancelAll()
        AlarmHandler.showTask(ctx, task.id, null)
        assertEquals("Recordatorio protegido", shown(nid)!!.title())
        // La tarea conserva su texto real y sigue pendiente.
        val stored = data.tasks.get(task.id)!!
        assertEquals("Renovación: Servicio Ficticio", stored.title)
        assertFalse(stored.done)
    }

    @Test fun `una notificacion antigua sin modulos guardados tambien se oculta`(): Unit = runBlocking {
        val task = subscriptionReminder()
        val nid = AlarmContract.notificationIdForTask(task.id)
        // Publicada como lo hacía la versión 0.4.0: sin la lista de módulos.
        val old = NotificationCompat.Builder(ctx, AllThisNotifications.CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Renovación: Servicio Ficticio").setContentText("9,99 € el 20/12")
            .setStyle(NotificationCompat.BigTextStyle().bigText("9,99 € el 20/12")).build()
        AllThisNotifications.ensureBaseChannels(ctx)
        nm.notify(nid, old)
        data.security.setModuleProtected(ModuleIds.FINANCES, true)
        AlarmHandler.refreshProtected(ctx)
        assertEquals("Aviso protegido", shown(nid)!!.title())
        assertFalse(shown(nid)!!.extras.toString().contains("9,99"))
    }

    @Test fun `en listas e Inicio la tarea de un modulo bloqueado se muestra oculta y guardarla no pierde el texto`(): Unit = runBlocking {
        val task = subscriptionReminder()
        data.security.setModuleProtected(ModuleIds.FINANCES, true)
        val visible = data.tasks.observeTasks().first().first { it.id == task.id }
        assertTrue(visible.masked)
        assertEquals(TaskRepository.MASKED_TITLE, visible.title)
        data.tasks.save(visible.copy(priority = 1))
        assertEquals("Renovación: Servicio Ficticio", data.tasks.get(task.id)!!.title)
        // Las tareas normales no se ocultan.
        val own = data.tasks.save(TaskItem(title = "Llamar al taller ficticio", kind = TaskKind.TASK))
        assertFalse(data.tasks.observeTasks().first().first { it.id == own }.masked)
    }

    /** El aviso de un temporizador suena como una alarma: en el Redmi, con el canal de recordatorios, no se oyó (5-dic). */
    @Test fun `el fin de un temporizador suena por el canal de alarmas hasta pulsar Hecho`(): Unit = runBlocking {
        val id = data.timers.save(com.allthis.core.data.model.ToolTimer(label = "Pasta Ficticia", durationSec = 60))
        data.timers.start(id)
        val taskId = data.timers.get(id)!!.taskId!!
        AlarmHandler.showTask(ctx, taskId, null)
        val n = shown(AlarmContract.notificationIdForTask(taskId))!!
        assertEquals(AllThisNotifications.CHANNEL_ALARMS, n.channelId)
        assertEquals(NotificationCompat.CATEGORY_ALARM, n.category)
        assertTrue("debe seguir sonando hasta atenderlo", n.flags and Notification.FLAG_INSISTENT != 0)
        assertEquals(listOf("Hecho"), n.actions.map { it.title.toString() })
        assertEquals("Ha terminado un temporizador", n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val ch = nm.getNotificationChannel(AllThisNotifications.CHANNEL_ALARMS)
        assertEquals(android.media.AudioAttributes.USAGE_ALARM, ch.audioAttributes.usage)
    }

    @Test fun `un recordatorio normal sigue por el canal de recordatorios`(): Unit = runBlocking {
        val id = data.tasks.save(TaskItem(title = "Recordatorio Ficticio", kind = TaskKind.REMINDER, dueAt = now + 60_000, hasTime = true, notify = true))
        AlarmHandler.showTask(ctx, id, null)
        val n = shown(AlarmContract.notificationIdForTask(id))!!
        assertEquals(AllThisNotifications.CHANNEL_REMINDERS, n.channelId)
        assertEquals(0, n.flags and Notification.FLAG_INSISTENT)
    }
}
