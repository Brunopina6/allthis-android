package com.allthis.ios.data

import kotlinx.serialization.Serializable

@Serializable
data class Note(
    val id: String,
    val title: String,
    val body: String,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
data class TaskItem(
    val id: String,
    val title: String,
    /** Fecha límite opcional, AAAA-MM-DD. */
    val due: String? = null,
    val done: Boolean = false,
    val createdAt: Long,
    val doneAt: Long? = null,
)

@Serializable
data class Movement(
    val id: String,
    /** Importe en céntimos, siempre positivo; [income] dice si entra o sale. */
    val cents: Long,
    val income: Boolean,
    val category: String,
    val note: String = "",
    /** AAAA-MM-DD. */
    val date: String,
    val createdAt: Long,
    /**
     * De dónde viene, si no se apuntó a mano: «rec:<id>» (repostaje, pedido…), «sub:<id>:<día>» (cobro de suscripción),
     * «csv:<huella>» (extracto del banco)… Un mismo origen solo crea un movimiento: así nada se duplica.
     */
    val source: String = "",
    /** Comercio tal como viene del banco (para las reglas de categoría). */
    val merchant: String = "",
)

/** Todo lo que guarda la app de iPhone. Se amplía añadiendo campos con valor por defecto (nunca se pierde lo anterior). */
@Serializable
data class AppData(
    val version: Int = 1,
    val themeKey: String = "sage",
    val notes: List<Note> = emptyList(),
    val tasks: List<TaskItem> = emptyList(),
    val movements: List<Movement> = emptyList(),
    val events: List<CountdownEvent> = emptyList(),
    val shopping: List<ShoppingItem> = emptyList(),
    /** Avisos de tareas con fecha y de cuentas atrás (apagados hasta que la persona los activa). */
    val remindersOn: Boolean = false,
    /** Hora del aviso (0–23). */
    val reminderHour: Int = 9,
    /** Registros de las demás secciones (despensa, plantas, viajes…). */
    val records: List<Rec> = emptyList(),
    /** Fichajes: entrada y salida en milisegundos. */
    val clock: List<ClockEntry> = emptyList(),
    /** Jornada semanal para el fichaje, en horas. */
    val weeklyHours: Double = 40.0,
    /** Temporizadores (avisan aunque la app esté cerrada). */
    val timers: List<TimerItem> = emptyList(),
    /** Resumen diario por aviso: apagado hasta que la persona lo activa. */
    val dailyOn: Boolean = false,
    val dailyHour: Int = 8,
    /** Listas IPTV importadas (solo en este iPhone). */
    val playlists: List<Playlist> = emptyList(),
    /** File Finder: proyectos favoritos y últimas búsquedas. */
    val finderFavs: List<String> = emptyList(),
    val finderHistory: List<String> = emptyList(),
    /** Códigos QR leídos y creados (historial y favoritos). */
    val qr: List<QrItem> = emptyList(),
    /** Notas de voz, escaneos y PDF hechos con la app. */
    val files: List<StoredFile> = emptyList(),
    /** Lugares con aviso al llegar o salir. */
    val places: List<Place> = emptyList(),
    /** Pedir Face ID o el código al abrir la app. */
    val lockOn: Boolean = false,
    // ---- Finanzas, Trabajo, Garaje, Compras y Hogar ----
    /** Reglas de categoría por comercio (importar extractos). */
    val merchantRules: List<MerchantRule> = emptyList(),
    /** Avisos de presupuesto ya dados (50/80/100 % por categoría y mes). */
    val budgetAlerts: List<BudgetAlert> = emptyList(),
    /** Gastos compartidos por grupos. */
    val splitGroups: List<SplitGroup> = emptyList(),
    /** Empleos y días del calendario laboral. */
    val jobs: List<Job> = emptyList(),
    val workShifts: List<WorkShift> = emptyList(),
    /** Mantenimientos de los vehículos (por fecha o por kilómetros). */
    val maintenance: List<Maintenance> = emptyList(),
    /** Días antes de ITV, seguro, impuesto y mantenimiento en que avisar (0 = el mismo día). */
    val garageStages: List<Int> = listOf(180, 30, 7, 0),
    /** Lista de la compra: favoritos e historial para sugerir. */
    val shopFavs: List<String> = emptyList(),
    val shopHistory: List<ShopHist> = emptyList(),
)

@kotlinx.serialization.Serializable
data class ClockEntry(val id: String, val start: Long, val end: Long? = null, val pauseMinutes: Int = 0, val note: String = "")

object Categories {
    val expense = listOf("Comida", "Casa", "Transporte", "Ocio", "Salud", "Ropa", "Regalos", "Suscripciones", "Préstamos", "Otros")
    val income = listOf("Nómina", "Ventas", "Regalos", "Otros")
}

@Serializable
data class CountdownEvent(val id: String, val title: String, val start: String, val date: String)
@Serializable
data class ShoppingItem(
    val id: String,
    val title: String,
    val quantity: String = "",
    val done: Boolean = false,
    /** Pasillo o sección del súper («Fruta y verdura», «Lácteos»…). */
    val aisle: String = "",
    val doneAt: Long? = null,
)
