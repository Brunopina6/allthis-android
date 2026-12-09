package com.allthis.ios.data

import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeTints
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

// Ajustes que venían de Android (PreferencesRepository y SecurityPrefsRepository): lógica pura, probada en el ordenador.

/** Tarjetas del Inicio del iPhone que se pueden ordenar y ocultar (como «Personalizar inicio» de Android). */
object HomeSections {
    const val HERO = "hero"
    const val EVENTS = "events"
    const val STATS = "stats"
    const val TODAY = "today"
    const val NOTES = "notes"
    const val SPACES = "spaces"

    /** Clave y nombre, en el orden de siempre. */
    val all: List<Pair<String, String>> = listOf(
        HERO to "Cápsula de hoy",
        EVENTS to "Próximos eventos y cuentas atrás",
        STATS to "Tareas, notas y finanzas del mes",
        TODAY to "Hoy",
        NOTES to "Notas",
        SPACES to "Mis espacios (accesos)",
    )

    fun label(key: String): String = all.firstOrNull { it.first == key }?.second ?: key

    /**
     * «Seguir donde lo dejaste» (9-dic): va siempre debajo del saludo y se oculta como las demás ([AppData.homeHidden]). No entra en
     * [all] para no cambiar el orden guardado de las de siempre (ni el que viene de Android).
     */
    const val RECENT = "recent"

    /** Orden guardado más las que falten (en su sitio de siempre detrás de la anterior); se ignoran las claves desconocidas. */
    fun ordered(saved: List<String>): List<String> {
        val keys = all.map { it.first }
        val out = saved.filter { it in keys }.distinct().toMutableList()
        keys.forEachIndexed { i, k ->
            if (k in out) return@forEachIndexed
            val before = keys.take(i).lastOrNull { it in out }
            out.add(if (before == null) 0 else out.indexOf(before) + 1, k)
        }
        return out
    }

    /** Tarjetas visibles, en orden. */
    fun visible(d: AppData): List<String> = ordered(d.homeOrder).filter { it !in d.homeHidden }

    /** Sube o baja una tarjeta ([delta] −1 o +1). */
    fun move(saved: List<String>, key: String, delta: Int): List<String> {
        val order = ordered(saved).toMutableList()
        val i = order.indexOf(key)
        val j = (i + delta).coerceIn(0, order.lastIndex)
        if (i < 0 || i == j) return order
        order.removeAt(i); order.add(j, key)
        return order
    }

    /** Tarjetas de Android ([HomeSection] de core-data) → las del iPhone. «Hoy» de Android es la cápsula y la lista de hoy. */
    internal val fromAndroid: Map<String, List<String>> = mapOf(
        "TODAY" to listOf(HERO, TODAY),
        "UPCOMING" to listOf(EVENTS),
        "COUNTDOWNS" to listOf(EVENTS),
        "FINANCE" to listOf(STATS),
        "MODULES" to listOf(SPACES),
    )
}

/** Valores por defecto y operaciones de los ajustes. */
object Prefs {
    /** Básicos del modo sencillo (los mismos que Android: DEFAULT_SIMPLE_NODES de core-data). */
    val defaultSimpleNodes: List<String> = listOf("agenda.calendar", "agenda.reminders", "mind.notes", "shopping.list", "tools.qr", "files.documents")

    /** Duraciones de «Posponer» que ofrece Android. */
    val snoozeChoices = listOf(5, 10, 15, 30, 60)

    /** «Volver a bloquear tras» de Android: al salir, 1, 5 o 15 min. */
    val lockAfterChoices = listOf(0, 60, 300, 900)

    fun minutesText(m: Int): String = "${m.coerceIn(1, 240)} min"

    fun lockAfterText(s: Int): String = if (s <= 0) "Al salir" else "${s / 60} min"

    /** ¿Hay que pedir Face ID al volver? [awayMs]: tiempo en segundo plano. Con 0 se bloquea ya al salir. */
    fun relockOnReturn(d: AppData, awayMs: Long): Boolean = d.lockOn && d.lockAfterSeconds > 0 && awayMs >= d.lockAfterSeconds * 1000L

    /** ¿Se bloquea en cuanto la app pasa a segundo plano? */
    fun lockOnLeave(d: AppData): Boolean = d.lockOn && d.lockAfterSeconds <= 0

    /** Guarda el tono de un tema; cada tema recuerda el suyo («orig» = el original). */
    fun withTint(stored: String, themeKey: String, tintKey: String): String {
        val map = ThemeTints.parse(stored).toMutableMap()
        if (tintKey == "orig") map.remove(themeKey) else map[themeKey] = tintKey
        return ThemeTints.encode(map)
    }

    /** Fija o quita un apartado del Inicio (se añade al final). No toca ningún dato del apartado. */
    fun pinned(current: List<String>, nodeId: String, on: Boolean): List<String> = if (on) (current - nodeId) + nodeId else current - nodeId

    /** Mueve un acceso del Inicio en la lista que se ve ([ids], ya ordenada) y devuelve el nuevo orden que se guarda. */
    fun movedTile(ids: List<String>, id: String, delta: Int): List<String> {
        val order = ids.toMutableList()
        val i = order.indexOf(id)
        val j = (i + delta).coerceIn(0, order.lastIndex)
        if (i < 0 || i == j) return order
        order.removeAt(i); order.add(j, id)
        return order
    }
}

// ── Cambios en el [Store] ──
/** Se guarda tal cual se escribe (hasta 40 letras); el saludo quita los espacios de los lados. */
fun Store.setUserName(name: String) = update { it.copy(userName = name.take(40)) }
fun Store.setThemeTint(themeKey: String, tintKey: String) = update { it.copy(themeTints = Prefs.withTint(it.themeTints, themeKey, tintKey)) }
fun Store.setAnimations(on: Boolean) = update { it.copy(animationsOn = on) }
fun Store.setBubbles(on: Boolean) = update { it.copy(bubblesOn = on) }
fun Store.setHaptics(on: Boolean) = update { it.copy(hapticsOn = on) }
fun Store.setShowSeconds(on: Boolean) = update { it.copy(showSeconds = on) }
fun Store.setSnoozeMinutes(m: Int) = update { it.copy(snoozeMinutes = m.coerceIn(1, 240)) }
fun Store.setHomeHidden(key: String, hidden: Boolean) = update { d -> d.copy(homeHidden = if (hidden) (d.homeHidden + key).distinct() else d.homeHidden - key) }
fun Store.moveHomeSection(key: String, delta: Int) = update { d -> d.copy(homeOrder = HomeSections.move(d.homeOrder, key, delta)) }
/** Apagar un módulo no borra sus datos: solo lo oculta del Inicio y de su área. */
fun Store.setModuleOn(id: String, on: Boolean) = update { d -> d.copy(disabledModules = if (on) d.disabledModules - id else (d.disabledModules + id).distinct()) }
fun Store.setPinnedNode(id: String, on: Boolean) = update { d -> d.copy(pinnedNodes = Prefs.pinned(d.pinnedNodes, id, on)) }
fun Store.moveTile(visibleIds: List<String>, id: String, delta: Int) = update { d -> d.copy(tileOrder = Prefs.movedTile(visibleIds, id, delta)) }
fun Store.setSimpleMode(on: Boolean) = update { it.copy(simpleMode = on) }
fun Store.setSimpleNode(id: String, on: Boolean) = update { d -> d.copy(simpleNodes = if (on) (d.simpleNodes - id) + id else d.simpleNodes - id) }
fun Store.setQrHistory(on: Boolean) = update { it.copy(qrHistory = on) }
fun Store.setLockAfter(seconds: Int) = update { it.copy(lockAfterSeconds = seconds.coerceIn(0, 3600)) }
fun Store.setHideInSwitcher(on: Boolean) = update { it.copy(hideInSwitcher = on) }
fun Store.setAvatar(path: String) = update { it.copy(avatarPath = path) }

/**
 * Datos de ejemplo (como «Añadir ejemplos» de Android): van marcados con `isDemo` y con ids «demo-…», así que
 * «Eliminar ejemplos» quita solo esos y nunca toca lo tuyo. Añadirlos dos veces no los duplica.
 */
object Demo {
    /** También cuentan los ejemplos que se borraron y siguen en «Eliminados recientemente» (9-dic). */
    fun has(d: AppData): Boolean =
        d.notes.any { it.isDemo } || d.tasks.any { it.isDemo } || d.events.any { it.isDemo } || d.movements.any { it.isDemo } || d.shopping.any { it.isDemo } ||
            d.trash.any { it.isDemo }

    fun count(d: AppData): Int =
        d.notes.count { it.isDemo } + d.tasks.count { it.isDemo } + d.events.count { it.isDemo } + d.movements.count { it.isDemo } + d.shopping.count { it.isDemo } +
            d.trash.count { it.isDemo }

    fun seed(d: AppData, today: LocalDate, nowMs: Long): AppData {
        fun day(n: Int) = today.plus(n, DateTimeUnit.DAY).toString()
        fun ago(n: Int) = today.minus(n, DateTimeUnit.DAY).toString()
        val events = listOf(
            CountdownEvent("demo-ev-1", "Viaje a la costa", ago(46), day(4), "08:30", "flight", "blue", note = "Ejemplo de viaje", isDemo = true),
            CountdownEvent("demo-ev-2", "Cumpleaños de ejemplo", today.minus(1, DateTimeUnit.YEAR).plus(8, DateTimeUnit.DAY).toString(),
                today.minus(1, DateTimeUnit.YEAR).plus(8, DateTimeUnit.DAY).toString(), null, "cake", "peach", repeat = Repeat.YEARLY, isDemo = true),
            CountdownEvent("demo-ev-3", "Cena familiar", ago(18), day(14), "21:00", "family", "sage", isDemo = true),
            CountdownEvent("demo-ev-4", "Mudanza a la casa nueva", ago(105), day(57), "10:00", "home", "lavender", pinned = true, isDemo = true),
            CountdownEvent("demo-ev-5", "Renovar documentación", ago(78), day(22), "09:00", "document", "teal", isDemo = true),
        )
        val t = today.toString()
        val tasks = listOf(
            TaskItem("demo-task-1", "Terminar informe", t, done = true, createdAt = nowMs, doneAt = nowMs, time = "09:00", isDemo = true),
            TaskItem("demo-task-2", "Reunión de equipo", t, createdAt = nowMs, time = "11:00", isDemo = true),
            TaskItem("demo-task-3", "Hacer la compra", t, createdAt = nowMs, time = "18:00", isDemo = true),
            TaskItem("demo-task-4", "Tomar medicación", t, createdAt = nowMs, time = "13:00", isDemo = true),
            TaskItem("demo-task-5", "Llamar a mamá", t, createdAt = nowMs, time = "20:00", isDemo = true),
        )
        val notes = listOf(
            Note("demo-note-1", "Ideas para el salón", "Lámpara de pie, estantería baja, plantas grandes.", createdAt = nowMs, updatedAt = nowMs, isDemo = true),
            Note("demo-note-2", "Libros pendientes", "Apuntar recomendaciones aquí.", pinned = true, createdAt = nowMs, updatedAt = nowMs, isDemo = true),
        )
        val movements = listOf(
            Movement("demo-mov-1", 2340, false, "Comida", "Compra de ejemplo", t, nowMs, isDemo = true),
            Movement("demo-mov-2", 4500, false, "Transporte", "Gasolina de ejemplo", ago(2), nowMs, isDemo = true),
        )
        val shopping = listOf(
            ShoppingItem("demo-shop-1", "Leche", "2", aisle = "Lácteos y huevos", isDemo = true),
            ShoppingItem("demo-shop-2", "Tomates", "1 kg", aisle = "Fruta y verdura", isDemo = true),
        )
        fun <T> add(mine: List<T>, extra: List<T>, id: (T) -> String): List<T> = mine + extra.filter { e -> mine.none { id(it) == id(e) } }
        return d.copy(
            events = add(d.events, events) { it.id }, tasks = add(d.tasks, tasks) { it.id }, notes = add(d.notes, notes) { it.id },
            movements = add(d.movements, movements) { it.id }, shopping = add(d.shopping, shopping) { it.id },
        )
    }

    /**
     * Quita solo lo marcado como ejemplo (también las copias hechas de tareas de ejemplo que se repetían y, desde el 9-dic, los
     * ejemplos borrados que seguían en «Eliminados recientemente»: no son del usuario).
     */
    fun remove(d: AppData): AppData = d.copy(
        notes = d.notes.filterNot { it.isDemo }, tasks = d.tasks.filterNot { it.isDemo }, events = d.events.filterNot { it.isDemo },
        movements = d.movements.filterNot { it.isDemo }, shopping = d.shopping.filterNot { it.isDemo }, trash = d.trash.filterNot { it.isDemo },
    )
}

fun Store.addDemo() = update { Demo.seed(it, Format.today(), Store.now()) }
fun Store.removeDemo() = update { Demo.remove(it) }

/**
 * Ajustes de una copia de Android (`prefs.json` de la copia `.allthis`). Solo se aplican los que en el iPhone siguen
 * como vienen de fábrica: lo que ya cambiaste aquí no se toca. No se traen los ajustes ligados al teléfono (bloqueo,
 * ventana segura: Android tampoco los guarda en la copia) ni los que necesitan permiso de avisos del iPhone
 * (resumen diario, aviso del ciclo): esos se activan aquí a mano.
 */
object AndroidPrefs {
    /** Devuelve los datos con los ajustes aplicados y cuántos se aplicaron. */
    fun apply(d: AppData, prefs: JsonObject): Pair<AppData, Int> {
        val base = AppData()
        var n = 0
        var out = d
        fun str(k: String): String? = (prefs[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        fun bool(k: String): Boolean? = (prefs[k] as? JsonPrimitive)?.booleanOrNull
        fun int(k: String): Int? = (prefs[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.longOrNull?.toInt() }
        fun set(k: String): List<String>? = ((prefs[k] as? JsonObject)?.get("set") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        fun csv(k: String): List<String>? = str(k)?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }
        fun <T> take(value: T?, current: T, default: T, change: (AppData, T) -> AppData) {
            if (value == null || current != default || value == current) return
            out = change(out, value); n++
        }
        take(str("user_name")?.trim()?.take(40)?.takeIf { it.isNotBlank() }, d.userName, base.userName) { a, v -> a.copy(userName = v) }
        take(str("app_theme")?.takeIf { k -> AppThemes.all.any { it.key == k } }, d.themeKey, base.themeKey) { a, v -> a.copy(themeKey = v) }
        take(str("theme_tints")?.takeIf { it.isNotBlank() }, d.themeTints, base.themeTints) { a, v -> a.copy(themeTints = v) }
        take(bool("animations"), d.animationsOn, base.animationsOn) { a, v -> a.copy(animationsOn = v) }
        take(bool("bubbles"), d.bubblesOn, base.bubblesOn) { a, v -> a.copy(bubblesOn = v) }
        take(bool("haptics"), d.hapticsOn, base.hapticsOn) { a, v -> a.copy(hapticsOn = v) }
        take(bool("seconds"), d.showSeconds, base.showSeconds) { a, v -> a.copy(showSeconds = v) }
        take(int("snooze_minutes")?.coerceIn(1, 240), d.snoozeMinutes, base.snoozeMinutes) { a, v -> a.copy(snoozeMinutes = v) }
        take(csv("home_order")?.flatMap { HomeSections.fromAndroid[it].orEmpty() }?.distinct()?.takeIf { it.isNotEmpty() }?.let(HomeSections::ordered),
            d.homeOrder, base.homeOrder) { a, v -> a.copy(homeOrder = v) }
        take(set("hidden_sections")?.toSet()?.let { hidden ->
            // En el iPhone una tarjeta se oculta si se ocultaron todas las de Android de las que sale.
            HomeSections.all.map { it.first }.filter { key ->
                val from = HomeSections.fromAndroid.filterValues { key in it }.keys
                from.isNotEmpty() && from.all { it in hidden }
            }
        }?.takeIf { it.isNotEmpty() }, d.homeHidden, base.homeHidden) { a, v -> a.copy(homeHidden = v) }
        take(set("disabled_modules")?.sorted()?.takeIf { it.isNotEmpty() }, d.disabledModules, base.disabledModules) { a, v -> a.copy(disabledModules = v) }
        take(csv("pinned_nodes")?.takeIf { it.isNotEmpty() }, d.pinnedNodes, base.pinnedNodes) { a, v -> a.copy(pinnedNodes = v) }
        take(csv("tile_order")?.takeIf { it.isNotEmpty() }, d.tileOrder, base.tileOrder) { a, v -> a.copy(tileOrder = v) }
        take(bool("simple_mode"), d.simpleMode, base.simpleMode) { a, v -> a.copy(simpleMode = v) }
        take(csv("simple_nodes"), d.simpleNodes, base.simpleNodes) { a, v -> a.copy(simpleNodes = v) }
        take(bool("qr_history"), d.qrHistory, base.qrHistory) { a, v -> a.copy(qrHistory = v) }
        // Horas de descanso: van juntas (en Android están encendidas por defecto de 22:00 a 8:00).
        val quietOn = bool("quiet_enabled")
        if (quietOn != null && d.quietOn == base.quietOn && d.quietFrom == base.quietFrom && d.quietTo == base.quietTo) {
            val from = int("quiet_start")?.coerceIn(0, 1439) ?: base.quietFrom
            val to = int("quiet_end")?.coerceIn(0, 1439) ?: base.quietTo
            if (quietOn != d.quietOn || from != d.quietFrom || to != d.quietTo) {
                out = out.copy(quietOn = quietOn, quietFrom = from, quietTo = to); n++
            }
        }
        return out to n
    }

    /** Lee el `prefs.json` de una copia; null si no está o no se entiende. */
    fun parse(text: String): JsonObject? = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
}
