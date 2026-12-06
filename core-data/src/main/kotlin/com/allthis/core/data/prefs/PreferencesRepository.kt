package com.allthis.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.allThisPrefs: DataStore<Preferences> by preferencesDataStore("allthis_prefs")

/** Secciones reordenables / ocultables de la pantalla principal. */
enum class HomeSection(val label: String) {
    TODAY("Hoy"),
    UPCOMING("Próximos eventos"),
    COUNTDOWNS("Cuentas atrás destacadas"),
    FINANCE("Resumen de finanzas"),
    MODULES("Accesos a módulos"),
}

data class UserPrefs(
    val animationsEnabled: Boolean = true,
    val bubblesEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val showSeconds: Boolean = false,
    val themeMode: String = "LIGHT",
    val snoozeMinutes: Int = 10,
    val disabledModules: Set<String> = emptySet(),
    val homeOrder: List<HomeSection> = HomeSection.entries.toList(),
    val hiddenSections: Set<HomeSection> = emptySet(),
    val tileOrder: List<String> = emptyList(),
    /** Subnodos fijados en Inicio (ids de NodeTree), en el orden en que se fijaron. */
    val pinnedNodes: List<String> = emptyList(),
    /** Modo sencillo: Inicio muestra solo los apartados básicos elegidos ([simpleNodes]) en vez de todas las áreas. */
    val simpleMode: Boolean = false,
    val simpleNodes: List<String> = DEFAULT_SIMPLE_NODES,
    /** Horas de descanso: los recordatorios persistentes no insisten en esta franja (minutos del día). */
    val quietEnabled: Boolean = true,
    val quietStart: Int = 22 * 60,
    val quietEnd: Int = 8 * 60,
    /** Guardar en el historial los códigos QR leídos (A2). Los creados solo se guardan si el usuario lo pide. */
    val qrHistory: Boolean = true,
    /** Resumen diario (desactivado hasta que el usuario lo activa). */
    val summaryMorning: Boolean = false,
    val summaryMorningMinute: Int = 8 * 60,
    val summaryEvening: Boolean = false,
    val summaryEveningMinute: Int = 21 * 60,
    /** Apartados del resumen que el usuario ha quitado. */
    val summaryOff: Set<String> = emptySet(),
    val hideSensitiveOnLockScreen: Boolean = true,
    val onboardingDone: Boolean = false,
    /** Vista previa del nuevo diseño de Inicio (propuesta pendiente del visto bueno del propietario). */
    val homePreview: Boolean = false,
    /** Paleta de la vista previa (HomePalettes: sage, sand, sea, lavender). */
    val homePalette: String = "sage",
    /** Tema de toda la app (AppThemes: classic, sage, terracotta, emerald, amethyst, blue, neon). */
    val appTheme: String = "classic",
    /** Tono elegido para cada tema («tema=tono;…»). */
    val themeTints: String = "",
    /** Nombre para el saludo de Inicio («Hola, …»). Solo se guarda en el móvil. */
    val userName: String = "",
    /** Foto de perfil elegida por el usuario (copia en los archivos privados de la app). */
    val avatarPath: String? = null,
    /** Ciclo menstrual (0.9.18): aviso el día antes del próximo periodo estimado. Desactivado por defecto. */
    val cycleReminder: Boolean = false,
    /** El aviso dice de qué se trata; si no, solo «Recordatorio de AllThis». Desactivado por defecto. */
    val cycleReminderDetail: Boolean = false,
)

class PreferencesRepository(private val context: Context) {
    private object K {
        val animations = booleanPreferencesKey("animations")
        val bubbles = booleanPreferencesKey("bubbles")
        val haptics = booleanPreferencesKey("haptics")
        val seconds = booleanPreferencesKey("seconds")
        val theme = stringPreferencesKey("theme")
        val snooze = intPreferencesKey("snooze_minutes")
        val disabled = stringSetPreferencesKey("disabled_modules")
        val homeOrder = stringPreferencesKey("home_order")
        val hidden = stringSetPreferencesKey("hidden_sections")
        val tileOrder = stringPreferencesKey("tile_order")
        val pinned = stringPreferencesKey("pinned_nodes")
        val simpleMode = booleanPreferencesKey("simple_mode")
        val simpleNodes = stringPreferencesKey("simple_nodes")
        val quietEnabled = booleanPreferencesKey("quiet_enabled")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val qrHistory = booleanPreferencesKey("qr_history")
        val sumMorning = booleanPreferencesKey("summary_morning")
        val sumMorningMin = intPreferencesKey("summary_morning_minute")
        val sumEvening = booleanPreferencesKey("summary_evening")
        val sumEveningMin = intPreferencesKey("summary_evening_minute")
        val sumOff = stringSetPreferencesKey("summary_off")
        val sensitive = booleanPreferencesKey("hide_sensitive")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val homePreview = booleanPreferencesKey("home_preview")
        val homePalette = stringPreferencesKey("home_palette")
        val appTheme = stringPreferencesKey("app_theme")
        val themeTints = stringPreferencesKey("theme_tints")
        val userName = stringPreferencesKey("user_name")
        val avatar = stringPreferencesKey("avatar_path")
        val cycleReminder = booleanPreferencesKey("cycle_reminder")
        val cycleReminderDetail = booleanPreferencesKey("cycle_reminder_detail")
    }

    val prefs: Flow<UserPrefs> = context.allThisPrefs.data.map { p ->
        UserPrefs(
            animationsEnabled = p[K.animations] ?: true,
            bubblesEnabled = p[K.bubbles] ?: true,
            hapticsEnabled = p[K.haptics] ?: true,
            showSeconds = p[K.seconds] ?: false,
            themeMode = p[K.theme] ?: "LIGHT",
            snoozeMinutes = p[K.snooze] ?: 10,
            disabledModules = p[K.disabled] ?: emptySet(),
            homeOrder = parseOrder(p[K.homeOrder]),
            hiddenSections = (p[K.hidden] ?: emptySet()).mapNotNull { runCatching { HomeSection.valueOf(it) }.getOrNull() }.toSet(),
            tileOrder = p[K.tileOrder]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
            pinnedNodes = p[K.pinned]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
            simpleMode = p[K.simpleMode] ?: false,
            simpleNodes = p[K.simpleNodes]?.split(',')?.filter { it.isNotBlank() } ?: DEFAULT_SIMPLE_NODES,
            quietEnabled = p[K.quietEnabled] ?: true,
            quietStart = p[K.quietStart] ?: (22 * 60),
            quietEnd = p[K.quietEnd] ?: (8 * 60),
            qrHistory = p[K.qrHistory] ?: true,
            summaryMorning = p[K.sumMorning] ?: false,
            summaryMorningMinute = p[K.sumMorningMin] ?: (8 * 60),
            summaryEvening = p[K.sumEvening] ?: false,
            summaryEveningMinute = p[K.sumEveningMin] ?: (21 * 60),
            summaryOff = p[K.sumOff] ?: emptySet(),
            hideSensitiveOnLockScreen = p[K.sensitive] ?: true,
            onboardingDone = p[K.onboarding] ?: false,
            homePreview = p[K.homePreview] ?: false,
            homePalette = p[K.homePalette] ?: "sage",
            // Quien ya probaba el diseño nuevo (0.9.10–0.9.12) sigue en Salvia.
            appTheme = p[K.appTheme] ?: if (p[K.homePreview] == true) "sage" else "classic",
            themeTints = p[K.themeTints] ?: "",
            userName = p[K.userName] ?: "",
            avatarPath = p[K.avatar],
            cycleReminder = p[K.cycleReminder] ?: false,
            cycleReminderDetail = p[K.cycleReminderDetail] ?: false,
        )
    }

    private fun parseOrder(raw: String?): List<HomeSection> {
        val parsed = raw?.split(',')?.mapNotNull { runCatching { HomeSection.valueOf(it) }.getOrNull() } ?: emptyList()
        return parsed + HomeSection.entries.filter { it !in parsed }
    }

    suspend fun current(): UserPrefs = prefs.first()

    suspend fun setAnimations(v: Boolean) = context.allThisPrefs.edit { it[K.animations] = v }
    suspend fun setBubbles(v: Boolean) = context.allThisPrefs.edit { it[K.bubbles] = v }
    suspend fun setHaptics(v: Boolean) = context.allThisPrefs.edit { it[K.haptics] = v }
    suspend fun setShowSeconds(v: Boolean) = context.allThisPrefs.edit { it[K.seconds] = v }
    suspend fun setThemeMode(v: String) = context.allThisPrefs.edit { it[K.theme] = v }
    suspend fun setSnoozeMinutes(v: Int) = context.allThisPrefs.edit { it[K.snooze] = v.coerceIn(1, 240) }
    suspend fun setHideSensitive(v: Boolean) = context.allThisPrefs.edit { it[K.sensitive] = v }
    suspend fun setOnboardingDone() = context.allThisPrefs.edit { it[K.onboarding] = true }
    suspend fun setHomePreview(v: Boolean) = context.allThisPrefs.edit { it[K.homePreview] = v }
    suspend fun setHomePalette(key: String) = context.allThisPrefs.edit { it[K.homePalette] = key }
    suspend fun setAppTheme(key: String) = context.allThisPrefs.edit { it[K.appTheme] = key }
    suspend fun setThemeTints(encoded: String) = context.allThisPrefs.edit { it[K.themeTints] = encoded }
    suspend fun setUserName(name: String) = context.allThisPrefs.edit { it[K.userName] = name.trim().take(40) }
    suspend fun setAvatarPath(path: String?) = context.allThisPrefs.edit { if (path == null) it.remove(K.avatar) else it[K.avatar] = path }

    /** Desactivar un módulo NO borra sus datos: solo lo oculta. */
    suspend fun setModuleEnabled(id: String, enabled: Boolean) = context.allThisPrefs.edit {
        val cur = it[K.disabled] ?: emptySet()
        it[K.disabled] = if (enabled) cur - id else cur + id
    }

    suspend fun setHomeOrder(order: List<HomeSection>) = context.allThisPrefs.edit { it[K.homeOrder] = order.joinToString(",") { s -> s.name } }
    suspend fun setSectionHidden(section: HomeSection, hidden: Boolean) = context.allThisPrefs.edit {
        val cur = it[K.hidden] ?: emptySet()
        it[K.hidden] = if (hidden) cur + section.name else cur - section.name
    }
    /** Exporta las preferencias de la app (no las de seguridad) para la copia de seguridad. */
    suspend fun exportRaw(): Map<String, Any> = context.allThisPrefs.data.first().asMap().mapKeys { it.key.name }

    /** Sustituye las preferencias por las de una copia. Tipos admitidos: Boolean, Int, Long, String y Set<String>. */
    suspend fun importRaw(values: Map<String, Any>) = context.allThisPrefs.edit { p ->
        p.clear()
        for ((k, v) in values) {
            @Suppress("UNCHECKED_CAST")
            when (v) {
                is Boolean -> p[booleanPreferencesKey(k)] = v
                is Int -> p[intPreferencesKey(k)] = v
                is Long -> p[androidx.datastore.preferences.core.longPreferencesKey(k)] = v
                is String -> p[stringPreferencesKey(k)] = v
                is Set<*> -> p[stringSetPreferencesKey(k)] = v.filterIsInstance<String>().toSet()
            }
        }
    }

    suspend fun setTileOrder(order: List<String>) = context.allThisPrefs.edit { it[K.tileOrder] = order.joinToString(",") }

    suspend fun setSimpleMode(v: Boolean) = context.allThisPrefs.edit { it[K.simpleMode] = v }
    suspend fun setSimpleNodes(ids: List<String>) = context.allThisPrefs.edit { it[K.simpleNodes] = ids.joinToString(",") }
    suspend fun setQrHistory(v: Boolean) = context.allThisPrefs.edit { it[K.qrHistory] = v }
    suspend fun setCycleReminder(on: Boolean, detail: Boolean) = context.allThisPrefs.edit { it[K.cycleReminder] = on; it[K.cycleReminderDetail] = detail }

    suspend fun setQuietHours(enabled: Boolean, start: Int, end: Int) = context.allThisPrefs.edit {
        it[K.quietEnabled] = enabled; it[K.quietStart] = start.coerceIn(0, 1439); it[K.quietEnd] = end.coerceIn(0, 1439)
    }
    suspend fun setSummary(morning: Boolean, morningMinute: Int, evening: Boolean, eveningMinute: Int) = context.allThisPrefs.edit {
        it[K.sumMorning] = morning; it[K.sumMorningMin] = morningMinute.coerceIn(0, 1439)
        it[K.sumEvening] = evening; it[K.sumEveningMin] = eveningMinute.coerceIn(0, 1439)
    }
    suspend fun setSummarySection(key: String, on: Boolean) = context.allThisPrefs.edit {
        val cur = it[K.sumOff] ?: emptySet()
        it[K.sumOff] = if (on) cur - key else cur + key
    }

    /** Fija o quita un subnodo de Inicio. No toca ningún dato del módulo. */
    suspend fun setNodePinned(nodeId: String, pinned: Boolean) = context.allThisPrefs.edit {
        val cur = it[K.pinned]?.split(',')?.filter { s -> s.isNotBlank() } ?: emptyList()
        it[K.pinned] = (if (pinned) (cur - nodeId) + nodeId else cur - nodeId).joinToString(",")
    }
}

/** Básicos del modo sencillo (ids de NodeTree): calendario, recordatorios, notas, compra, lector QR y archivos. */
val DEFAULT_SIMPLE_NODES = listOf("agenda.calendar", "agenda.reminders", "mind.notes", "shopping.list", "tools.qr", "files.documents")
