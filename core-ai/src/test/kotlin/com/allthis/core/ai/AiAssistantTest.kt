package com.allthis.core.ai

import androidx.test.core.app.ApplicationProvider
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.data.ReminderScheduler
import com.allthis.core.data.model.InboxStatus
import com.allthis.core.data.model.Note
import com.allthis.core.data.model.TaskItem
import com.allthis.core.database.AllThisDatabase
import com.allthis.core.security.InsecureTestWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** Asistente con base de datos real en memoria y un modelo FALSO: comprueba qué datos recibe el modelo y qué se guarda. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiAssistantTest {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDateTime.of(2026, 12, 4, 12, 0)
    private lateinit var db: AllThisDatabase
    private lateinit var data: AllThisData
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class FakeLlm(val reply: (String) -> String) : LocalLlm {
        val prompts = mutableListOf<String>()
        override suspend fun generate(system: String, prompt: String, maxOutputTokens: Int): String { prompts += prompt; return reply(prompt) }
        override fun stop() {}
        override fun close() {}
    }

    private val noScheduler = object : ReminderScheduler {
        override suspend fun scheduleEvent(eventId: Long) {}
        override suspend fun cancelEvent(eventId: Long, alertIds: List<Long>) {}
        override suspend fun scheduleTask(taskId: Long) {}
        override suspend fun cancelTask(taskId: Long) {}
        override suspend fun rescheduleAll() {}
        override fun canScheduleExact() = true
    }

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    @Before fun setUp() {
        AllThisData.reset()
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        db = AllThisDatabase.inMemory(ctx)
        data = AllThisData.init(ctx, { noScheduler }, db) { ms(today) }
        data.keyWrapper = InsecureTestWrapper(5)
        data.searchIndexer.start(scope)
    }

    @After fun tearDown() { scope.cancel(); db.close(); AllThisData.reset() }

    private fun assistant(llm: FakeLlm) = AiAssistant(data, { llm }) { today }

    @Test fun organizeThenSaveCreatesTasksAndNotesAndKeepsTheOriginal() = runBlocking {
        val llm = FakeLlm { "TAREA | Llamar al taller | mañana llamar al taller a las 9\nNOTA | Regalo para Ana | idea regalo para Ana: un libro" }
        val a = assistant(llm)
        val items = a.organize("mañana llamar al taller a las 9; idea regalo para Ana: un libro")
        assertEquals(2, items.size)
        assertEquals(2, a.save(items))
        val tasks = data.tasks.observeRawTasks().first()
        assertEquals("Llamar al taller", tasks.single().title)
        assertEquals(ms(today.plusDays(1).withHour(9)), tasks.single().dueAt)
        assertTrue(tasks.single().notify)
        assertEquals("Regalo para Ana", data.notes.observeNotes().first().single().title)
        val inbox = data.inbox.observeItems().first()
        assertEquals(2, inbox.size)
        assertTrue(inbox.all { it.status == InboxStatus.ORGANIZED })
    }

    @Test fun askWithoutMatchingDataDoesNotCallTheModel() = runBlocking {
        val llm = FakeLlm { "inventado" }
        val r = assistant(llm).ask("¿Cuándo caduca el pasaporte?", emptySet())
        assertEquals(0, llm.prompts.size)
        assertTrue(r.sources.isEmpty())
        assertTrue(r.answer.startsWith("No he encontrado"))
    }

    @Test fun askPassesOnlyFoundDataAndRespectsLockedModules() = runBlocking {
        data.notes.save(Note(title = "Seguro del coche", body = "Renovar en marzo con la aseguradora"))
        waitIndexed("seguro")
        val llm = FakeLlm { "Renuevas el seguro en marzo." }
        val r = assistant(llm).ask("¿Cuándo renuevo el seguro del coche?", emptySet())
        assertEquals("Renuevas el seguro en marzo.", r.answer)
        assertTrue(llm.prompts.single().contains("Seguro del coche"))
        assertEquals("Seguro del coche", r.sources.first().title)

        val locked = FakeLlm { "no debería llamarse" }
        val hidden = assistant(locked).ask("¿Cuándo renuevo el seguro del coche?", setOf(ModuleIds.NOTES))
        assertTrue(hidden.sources.isEmpty())
        assertEquals(0, locked.prompts.size)
    }

    @Test fun dayListIsBuiltWithoutTheModel() = runBlocking {
        data.tasks.save(TaskItem(title = "Pagar la luz", dueAt = ms(today.withHour(18)), hasTime = true))
        data.tasks.save(TaskItem(title = "Devolver libro", dueAt = ms(today.minusDays(2).withHour(9))))
        data.tasks.save(TaskItem(title = "Algo de la semana que viene", dueAt = ms(today.plusDays(6))))
        val llm = FakeLlm { "Hoy pagas la luz." }
        val a = assistant(llm)
        val lines = a.dayLines()
        assertEquals(listOf("Pendiente desde el 2/12: Devolver libro", "A las 18:00: Pagar la luz"), lines)
        assertEquals(0, llm.prompts.size)
        assertEquals("Hoy pagas la luz.", a.summarize(lines))
        assertEquals(null, a.summarize(emptyList()))
    }

    private suspend fun waitIndexed(word: String) {
        repeat(50) { if (!data.search.search(word).isEmpty) return; delay(100) }
        error("El índice no se actualizó")
    }
}
