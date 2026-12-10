package com.allthis.ios

import com.allthis.ios.data.Store
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 10-dic: si iOS arranca AllThis en segundo plano con el iPhone bloqueado, el archivo de datos existe pero no se puede leer.
 * El almacén queda vacío y sin guardar; al abrir la app ya desbloqueada debe recuperar los datos (Store.retryIfUnreadable).
 * Aquí «no se puede leer» se simula con una carpeta en lugar del archivo: existe, pero leerla lanza una excepción.
 */
class StoreDesbloqueoTest {
    private val dir = File(System.getProperty("allthis.ios.dir") ?: (System.getProperty("java.io.tmpdir") + "/allthis-ios-preview"))
    private val name = "prueba-desbloqueo-${System.nanoTime()}.json"
    private val file get() = File(dir, name)

    @AfterTest
    fun limpiar() {
        file.deleteRecursively()
    }

    private fun guardarNotaReal() {
        val real = Store(name)
        real.saveNote(null, "Nota real", "No se debe perder")
        assertEquals(1, real.data.value.notes.size)
    }

    @Test
    fun recuperaLosDatosAlDesbloquear() {
        guardarNotaReal()
        val texto = file.readText()
        // «Bloqueado»: el archivo existe pero no se puede leer.
        file.delete(); file.mkdirs()
        val s = Store(name)
        assertTrue(s.data.value.notes.isEmpty())
        assertNotNull(s.loadProblem)
        // Mientras está bloqueado no se escribe nada encima.
        s.saveNote(null, "Escrita a ciegas", "")
        assertTrue(file.isDirectory)
        // Sigue bloqueado: no recupera nada y lo dice.
        assertFalse(s.retryIfUnreadable())
        assertNotNull(s.loadProblem)
        // «Desbloqueado»: ya se puede leer.
        file.deleteRecursively(); file.writeText(texto)
        assertTrue(s.retryIfUnreadable())
        assertNull(s.loadProblem)
        assertEquals(listOf("Nota real"), s.data.value.notes.map { it.title })
        // Y vuelve a guardar con normalidad.
        s.saveNote(null, "Después", "")
        assertEquals(2, Store(name).data.value.notes.size)
    }

    @Test
    fun sinProblemaNoHaceNada() {
        guardarNotaReal()
        val s = Store(name)
        assertFalse(s.retryIfUnreadable())
        assertEquals(1, s.data.value.notes.size)
    }
}
