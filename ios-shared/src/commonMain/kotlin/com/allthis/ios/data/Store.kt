package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Datos de la app en el iPhone: un JSON en la carpeta de la app que se guarda tras cada cambio. */
class Store(private val fileName: String = FILE) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data

    /** Mensaje para el usuario si el archivo no se pudo leer (se conserva una copia; no se borra nada). */
    var loadProblem: String? = null
        private set

    private fun load(): AppData {
        val text = LocalFiles.read(fileName) ?: return AppData()
        return try {
            json.decodeFromString(AppData.serializer(), text)
        } catch (e: Exception) {
            val copy = "$fileName.ilegible-${now()}"
            runCatching { LocalFiles.keepCopy(fileName, copy) }
            loadProblem = "No se pudieron leer los datos guardados. Se ha guardado una copia ($copy) y se empieza de cero."
            AppData()
        }
    }

    fun update(change: (AppData) -> AppData) {
        val next = change(_data.value)
        LocalFiles.write(fileName, json.encodeToString(AppData.serializer(), next))
        _data.value = next
    }

    // Notas
    fun saveNote(id: String?, title: String, body: String) = update { d ->
        val t = now()
        if (id == null) d.copy(notes = d.notes + Note(newId(), title.trim(), body, createdAt = t, updatedAt = t))
        else d.copy(notes = d.notes.map { if (it.id == id) it.copy(title = title.trim(), body = body, updatedAt = t) else it })
    }
    fun togglePin(id: String) = update { d -> d.copy(notes = d.notes.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }) }
    fun deleteNote(id: String) = update { d -> d.copy(notes = d.notes.filterNot { it.id == id }) }

    // Tareas
    fun addTask(title: String, due: String?) = update { d -> d.copy(tasks = d.tasks + TaskItem(newId(), title.trim(), due, createdAt = now())) }
    fun toggleTask(id: String) = update { d ->
        d.copy(tasks = d.tasks.map { if (it.id == id) it.copy(done = !it.done, doneAt = if (it.done) null else now()) else it })
    }
    fun deleteTask(id: String) = update { d -> d.copy(tasks = d.tasks.filterNot { it.id == id }) }

    // Finanzas
    fun addMovement(cents: Long, income: Boolean, category: String, note: String, date: String) = update { d ->
        d.copy(movements = d.movements + Movement(newId(), cents, income, category, note.trim(), date, now()))
    }
    fun deleteMovement(id: String) = update { d -> d.copy(movements = d.movements.filterNot { it.id == id }) }

    fun saveEvent(id: String?, title: String, date: String) = update { d ->
        require(title.isNotBlank() && Format.parseDate(date) != null)
        val old = d.events.firstOrNull { it.id == id }
        val event = CountdownEvent(old?.id ?: newId(), title.trim(), old?.start ?: Format.today().toString(), date)
        d.copy(events = d.events.filterNot { it.id == event.id } + event)
    }
    fun deleteEvent(id: String) = update { d -> d.copy(events = d.events.filterNot { it.id == id }) }
    fun addShopping(title: String, quantity: String) = update { d ->
        require(title.isNotBlank())
        d.copy(shopping = d.shopping + ShoppingItem(newId(), title.trim(), quantity.trim()))
    }
    fun toggleShopping(id: String) = update { d -> d.copy(shopping = d.shopping.map { if (it.id == id) it.copy(done = !it.done) else it }) }
    fun deleteShopping(id: String) = update { d -> d.copy(shopping = d.shopping.filterNot { it.id == id }) }

    fun setTheme(key: String) = update { it.copy(themeKey = key) }

    companion object {
        const val FILE = "allthis.json"
        @OptIn(ExperimentalTime::class)
        fun now(): Long = Clock.System.now().toEpochMilliseconds()
        private fun newId(): String = now().toString(36) + Random.nextLong(0, Long.MAX_VALUE).toString(36).take(6)
    }
}
