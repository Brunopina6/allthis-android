package com.allthis.ios

import com.allthis.ios.data.AndroidImport
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Store
import com.allthis.ios.data.UserCategory
import com.allthis.ios.data.addUserCategory
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.incomeCategories
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Una categoría propia de gasto y otra de ingreso pueden llamarse igual (`addUserCategory`). Al restaurar una copia del
 * iPhone o importar de Android no se puede perder ninguna de las dos (9-dic). DATOS FICTICIOS.
 */
class CategoriasPropiasCopiaTest {
    @Before fun carpetaVacia() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cat-copia").toFile().path)
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun restaurarCopiaConservaLaDeIngresoConElMismoNombre() {
        val origen = Store()
        assertEquals("Propinas", origen.addUserCategory("Propinas", false))
        assertEquals("Propinas", origen.addUserCategory("Propinas", true))
        assertEquals(2, origen.data.value.userCategories.size)
        val copia = json.encodeToString(AppData.serializer(), origen.data.value)

        // En otro iPhone (otra carpeta) ya existe «propinas» de gasto, con otras mayúsculas.
        carpetaVacia()
        val destino = Store()
        destino.addUserCategory("propinas", false)
        destino.restoreIPhone(copia)
        val d = destino.data.value
        assertEquals(listOf(UserCategory("propinas", false), UserCategory("Propinas", true)), d.userCategories)
        assertTrue("Propinas" in d.incomeCategories())
        assertTrue("propinas" in d.expenseCategories())

        // Restaurar otra vez no repite nada.
        destino.restoreIPhone(copia)
        assertEquals(2, destino.data.value.userCategories.size)
    }

    @Test fun juntarNoRepiteDentroDeLaMismaCopia() {
        val s = Store()
        s.mergeIn(AppData(userCategories = listOf(UserCategory("Bonos", true), UserCategory("bonos", true), UserCategory("Bonos", false))))
        assertEquals(listOf(UserCategory("Bonos", true), UserCategory("Bonos", false)), s.data.value.userCategories)
    }

    private fun js(v: Any?): JsonElement = when (v) { is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); else -> error("$v") }

    @Test fun importarDeAndroidConservaGastoEIngresoConElMismoNombre() {
        val cats = JsonObject(mapOf(
            "name" to js("fin_categories"),
            "columns" to JsonArray(listOf("id", "key", "name", "income", "builtin", "archived").map(::js)),
            "rows" to JsonArray(listOf(
                listOf(1, "propinas", "Propinas", 0, 0, 0), listOf(2, "propinas_in", "Propinas", 1, 0, 0), listOf(3, "propinas2", "propinas", 0, 0, 0),
            ).map { r -> JsonArray(r.map(::js)) }),
        ))
        val zip = ByteArrayOutputStream().also { bos ->
            ZipOutputStream(bos).use { z ->
                z.putNextEntry(ZipEntry("data.json")); z.write(JsonObject(mapOf("tables" to JsonArray(listOf(cats)))).toString().encodeToByteArray()); z.closeEntry()
            }
        }.toByteArray()
        val d = AndroidImport.readZip(zip) { "android/$it" }.data
        assertEquals(listOf(UserCategory("Propinas", false), UserCategory("Propinas", true)), d.userCategories)

        // Sobre datos que ya tienen «Propinas» de gasto, llega la de ingreso.
        val s = Store()
        s.addUserCategory("Propinas", false)
        s.mergeIn(d)
        assertEquals(listOf(UserCategory("Propinas", false), UserCategory("Propinas", true)), s.data.value.userCategories)
        assertTrue("Propinas" in s.data.value.incomeCategories())
    }
}
