package com.allthis.feature.records

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.model.EmergencySection
import com.allthis.core.data.model.GiftStatus
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PantrySpot
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.StorageSpot
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.organize.SupplyType

/** Lo que se está editando: qué formulario, el registro (null = nuevo) y su registro principal. */
internal data class Editing(val spec: EditorSpec, val record: LifeRecord?, val parentId: Long? = null)

/** Abre el formulario de un tipo de registro. */
internal typealias OpenEditor = (EditorSpec, LifeRecord?, Long?) -> Unit

/** Formulario propio de una pantalla (0.9.20): título y contenido, que recibe cómo cerrarse. */
internal class CustomEditor(val title: String, val content: @Composable (close: () -> Unit) -> Unit)

/** Abre un formulario propio. */
internal typealias OpenCustom = (String, @Composable (close: () -> Unit) -> Unit) -> Unit

internal object Specs {
    val lent = EditorSpec(
        RecordKind.LENT, "Nuevo préstamo", "Editar préstamo", "Qué has prestado", "Taladro, libro, tupper…",
        personLabel = "A quién", personPlaceholder = "Nombre",
        dateLabel = "Cuándo lo prestaste", dateRequired = true, endDateLabel = "Fecha de devolución",
        notifyLabel = "Avisarme el día de la devolución", notifySubtitle = "A las 10:00, si has puesto la fecha",
    )
    val stored = EditorSpec(
        RecordKind.STORED, "Guardar un objeto", "Editar objeto", "Objeto", "Pasaportes, cargador viejo…",
        placeLabel = "Sitio", placePlaceholder = "Dormitorio, trastero, garaje…",
        statusLabel = "Dentro de", statusOptions = StorageSpot.entries.map { it.name to it.label }, tags = true,
        noteLabel = "Detalle", notePlaceholder = "Segundo cajón, caja azul de arriba…",
    )
    val plant = EditorSpec(
        RecordKind.PLANT, "Nueva planta", "Editar planta", "Planta", "Potus, albahaca…",
        placeLabel = "Dónde está", placePlaceholder = "Salón, balcón…", everyDays = true,
        notifyLabel = "Avisarme cuando toque regar", notifySubtitle = "A las 10:00 del día que toca",
        noteLabel = "Cuidados", notePlaceholder = "Abonar en primavera, poca agua en invierno…",
    )
    val pet = EditorSpec(
        RecordKind.PET, "Nueva mascota", "Editar mascota", "Nombre", "Luna", noteLabel = "Datos", notePlaceholder = "Especie, raza, chip, alergias…",
    )
    val petEvent = EditorSpec(
        RecordKind.PET_EVENT, "Vacuna o cita", "Editar vacuna o cita", "Qué es", "Vacuna de la rabia, revisión…",
        statusLabel = "Tipo", statusOptions = PetEventKind.entries.map { it.name to it.label },
        dateLabel = "Fecha", dateRequired = true, notifyLabel = "Avisarme ese día", notifySubtitle = "A las 10:00",
        noteLabel = "Nota", notePlaceholder = "Clínica, lote de la vacuna…",
    )
    val giftPerson = EditorSpec(
        RecordKind.GIFT_PERSON, "Nueva persona", "Editar persona", "Persona", "Nombre",
        dateLabel = "Último contacto", endDateLabel = "Próxima ocasión", noteLabel = "Ocasión y gustos", notePlaceholder = "Cumpleaños, le gusta la fotografía…",
    )
    val giftIdea = EditorSpec(
        RecordKind.GIFT_IDEA, "Nueva idea de regalo", "Editar idea", "Idea", "Libro, entradas…",
        statusLabel = "Estado", statusOptions = GiftStatus.entries.map { it.name to it.label }, amountLabel = "Precio aproximado (€)",
        noteLabel = "Dónde comprarlo",
    )
    val debt = EditorSpec(
        RecordKind.DEBT, "Nuevo apunte", "Editar apunte", "Concepto", "Cena, entradas, taxi…",
        personLabel = "Persona", personPlaceholder = "Nombre", amountLabel = "Importe (€)", amountRequired = true, direction = true,
        dateLabel = "Fecha", dateRequired = true,
    )
    val trip = EditorSpec(
        RecordKind.TRIP, "Nuevo viaje", "Editar viaje", "Destino", "Lisboa", dateLabel = "Ida", endDateLabel = "Vuelta",
        amountLabel = "Presupuesto (€)", noteLabel = "Reservas y notas", notePlaceholder = "Hotel, localizadores, horarios…", noteLines = 4,
    )
    val packItem = EditorSpec(RecordKind.PACK_ITEM, "Añadir al equipaje", "Editar", "Qué llevar", "Cargador")
    val journal = EditorSpec(
        RecordKind.JOURNAL, "Nueva entrada", "Editar entrada", "Título", "Un buen día", tags = true,
        dateLabel = "Día", dateRequired = true, noteLabel = "Qué pasó", notePlaceholder = "Escribe lo que quieras recordar", noteLines = 6,
    )
    val habit = EditorSpec(RecordKind.HABIT, "Nuevo hábito", "Editar hábito", "Hábito", "Leer 20 minutos", noteLabel = "Por qué", notePlaceholder = "Opcional")
    val goal = EditorSpec(
        RecordKind.GOAL, "Nuevo objetivo", "Editar objetivo", "Objetivo", "Ahorrar para la bici", goal = true,
        endDateLabel = "Fecha límite", noteLabel = "Plan", notePlaceholder = "Opcional",
    )

    // ---------------- 0.9.19
    val pantry = EditorSpec(
        RecordKind.PANTRY, "Nuevo producto", "Editar producto", "Producto", "Leche, yogures, guisantes…",
        statusLabel = "Dónde está", statusOptions = PantrySpot.entries.map { it.name to it.label }, quantity = true,
        dateLabel = "Caduca el", notifyLabel = "Avisarme el día antes de que caduque", notifySubtitle = "A las 10:00, si has puesto la fecha",
        noteLabel = "Nota", notePlaceholder = "Abierto, para la cena del sábado…",
    )
    val wish = EditorSpec(
        RecordKind.WISH, "Nuevo deseo", "Editar deseo", "Qué quieres", "Auriculares, cafetera…",
        amountLabel = "Precio actual (€)", targetMoneyLabel = "Precio objetivo (€)", amountSection = "Precio",
        noteLabel = "Tienda o enlace", notePlaceholder = "Dónde lo has visto", noteLines = 1,
    )

    /** Ficha de emergencia: un formulario por apartado (el apartado no se cambia después). */
    fun emergency(section: EmergencySection) = when (section) {
        EmergencySection.BLOOD -> EditorSpec(RecordKind.EMERGENCY, "Grupo sanguíneo", "Editar grupo sanguíneo", "Grupo sanguíneo", "A+, 0−…", fixedStatus = section.name, noteLabel = "Nota")
        EmergencySection.ALLERGY -> EditorSpec(RecordKind.EMERGENCY, "Nueva alergia", "Editar alergia", "Alergia", "Penicilina, frutos secos…",
            fixedStatus = section.name, noteLabel = "Reacción", notePlaceholder = "Qué pasa y qué hay que hacer")
        EmergencySection.CONDITION -> EditorSpec(RecordKind.EMERGENCY, "Nueva enfermedad", "Editar enfermedad", "Enfermedad o condición", "Asma, diabetes…",
            fixedStatus = section.name, noteLabel = "Detalle", notePlaceholder = "Opcional")
        EmergencySection.MEDICATION -> EditorSpec(RecordKind.EMERGENCY, "Nueva medicación", "Editar medicación", "Medicamento", "Nombre y dosis",
            fixedStatus = section.name, noteLabel = "Cuándo se toma", notePlaceholder = "Opcional")
        EmergencySection.CONTACT -> EditorSpec(RecordKind.EMERGENCY, "Nuevo contacto", "Editar contacto", "Quién es", "Madre, pareja, vecina…",
            personLabel = "Nombre", personPlaceholder = "Nombre", placeLabel = "Teléfono", placePlaceholder = "600 000 000", fixedStatus = section.name, noteLabel = "Nota")
        EmergencySection.DOCTOR -> EditorSpec(RecordKind.EMERGENCY, "Nuevo médico", "Editar médico", "Especialidad o centro", "Médico de cabecera, centro de salud…",
            personLabel = "Nombre", personPlaceholder = "Opcional", placeLabel = "Teléfono", placePlaceholder = "Teléfono", fixedStatus = section.name, noteLabel = "Nota")
        EmergencySection.OTHER -> EditorSpec(RecordKind.EMERGENCY, "Otro dato", "Editar dato", "Dato", "Donante de órganos, marcapasos…", fixedStatus = section.name, noteLabel = "Detalle")
    }

    val splitGroup = EditorSpec(
        RecordKind.SPLIT_GROUP, "Nuevo reparto", "Editar reparto", "Nombre", "Casa rural, piso compartido…", tags = true,
        tagsLabel = "Participantes", tagsPlaceholder = "Yo, Ana, Luis", tagsSupporting = "Separados por comas. Incluye «Yo» si participas",
        dateLabel = "Fecha", noteLabel = "Nota", notePlaceholder = "Opcional",
    )

    /** Gasto de un reparto: quién pagó y entre quién se reparte se eligen de los participantes del grupo. */
    fun splitExpense(participants: List<String>) = EditorSpec(
        RecordKind.SPLIT_EXPENSE, "Nuevo gasto", "Editar gasto", "Concepto", "Cena, gasolina, entradas…",
        personLabel = "Quién pagó", personOptions = participants, amountLabel = "Importe (€)", amountRequired = true,
        tagOptions = participants, tagsLabel = "Entre quién se reparte", tagsSupporting = "Sin marcar a nadie, se reparte entre todos",
        dateLabel = "Fecha", dateRequired = true, noteLabel = "Nota", noteLines = 1,
    )

    val itinerary = EditorSpec(
        RecordKind.ITINERARY, "Añadir al itinerario", "Editar parada", "Qué", "Vuelo, museo, cena…", time = true,
        placeLabel = "Lugar", placePlaceholder = "Dirección o sitio", dateLabel = "Día", dateRequired = true,
        noteLabel = "Nota", notePlaceholder = "Reserva, entradas…", noteLines = 1,
    )

    // ---------------- 0.9.20
    val recipe = EditorSpec(
        RecordKind.RECIPE, "Nueva receta", "Editar receta", "Nombre", "Lentejas, tortilla de patatas…", recipe = true, tags = true,
        tagsPlaceholder = "cena, rápido, vegetariano", noteLabel = "Pasos", notePlaceholder = "1. Pela las patatas…", noteLines = 6,
    )
    val supply = EditorSpec(
        RecordKind.SUPPLY, "Nuevo suministro", "Editar suministro", "Nombre", "Luz de casa, agua del piso…",
        personLabel = "Compañía", personPlaceholder = "Opcional",
        statusLabel = "Tipo", statusOptions = SupplyType.entries.map { it.name to it.label }, unitPrice = true,
        amountLabel = "Cuota fija mensual (€, opcional)", amountSection = "Precio",
        noteLabel = "Nota", notePlaceholder = "Número de contrato, potencia contratada…", noteLines = 1,
    )
}

internal data class ScreenInfo(val title: String, val icon: ImageVector)

internal fun infoOf(moduleId: String) = when (moduleId) {
    ModuleIds.LENT -> ScreenInfo("Objetos prestados", AllThisIcons.Undo)
    ModuleIds.WHEREIS -> ScreenInfo("Dónde guardé las cosas", AllThisIcons.Box)
    ModuleIds.PLANTS -> ScreenInfo("Plantas y jardín", AllThisIcons.Plant)
    ModuleIds.PETS -> ScreenInfo("Mascotas", AllThisIcons.Pet)
    ModuleIds.GIFTS -> ScreenInfo("Regalos y relaciones", AllThisIcons.Gift)
    ModuleIds.DEBTS -> ScreenInfo("Dinero prestado", AllThisIcons.Handshake)
    ModuleIds.TRIPS -> ScreenInfo("Viajes", AllThisIcons.Flight)
    ModuleIds.JOURNAL -> ScreenInfo("Diario y recuerdos", AllThisIcons.Journal)
    ModuleIds.GOALS -> ScreenInfo("Objetivos y hábitos", AllThisIcons.Flag)
    ModuleIds.PANTRY -> ScreenInfo("Despensa y caducidades", AllThisIcons.Cart)
    ModuleIds.WISHLIST -> ScreenInfo("Lista de deseos", AllThisIcons.Trend)
    ModuleIds.EMERGENCY -> ScreenInfo("Ficha de emergencia", AllThisIcons.Heart)
    ModuleIds.RECIPES -> ScreenInfo("Recetas y menú semanal", AllThisIcons.Recipe)
    ModuleIds.SUPPLIES -> ScreenInfo("Suministros", AllThisIcons.Bolt)
    ModuleIds.CLOCK -> ScreenInfo("Fichaje y horas", AllThisIcons.PunchClock)
    else -> ScreenInfo("Registros", AllThisIcons.List)
}

/**
 * Pantalla de un nodo de registros personales (0.9.18). [moduleId] es uno de ModuleIds.LENT, WHEREIS, PLANTS, PETS,
 * GIFTS, DEBTS, TRIPS, JOURNAL o GOALS, desde 0.9.19 PANTRY, WISHLIST o EMERGENCY y desde 0.9.20 RECIPES, SUPPLIES o CLOCK. Lista + formulario en la misma
 * pantalla (el botón Atrás vuelve a la lista). Un registro con id 0 es una plantilla para uno nuevo (p. ej. la parada
 * del itinerario que empieza en el día de ida).
 */
@Composable
fun RecordsScreen(moduleId: String, onBack: () -> Unit, vm: RecordsViewModel = viewModel(key = "records-$moduleId") { RecordsViewModel(moduleId) }) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    val message by vm.message.collectAsStateWithLifecycle()
    val info = infoOf(moduleId)
    // 0.9.20: formularios propios (p. ej. corregir un fichaje con sus pausas) con la misma barra y el mismo «Atrás».
    var custom by remember { mutableStateOf<CustomEditor?>(null) }
    BackHandler(enabled = editing != null || custom != null) { editing = null; custom = null }
    val open: OpenEditor = { spec, r, parent -> editing = Editing(spec, r, parent) }
    val openCustom: OpenCustom = { title, content -> custom = CustomEditor(title, content) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        val e = editing
        val c = custom
        if (c != null) {
            ScreenTopBar(c.title, { custom = null }, icon = info.icon)
            c.content { custom = null }
        } else if (e != null) {
            ScreenTopBar(if (e.record == null || e.record.id == 0L) e.spec.newTitle else e.spec.editTitle, { editing = null }, icon = info.icon)
            RecordEditor(e.spec, e.record, e.parentId, vm.today(), onCancel = { editing = null }, onSave = { vm.save(it) { editing = null } })
        } else {
            ScreenTopBar(info.title, onBack, icon = info.icon)
            MessagePill(vm.message, message)
            when (moduleId) {
                ModuleIds.LENT -> LentList(vm, open)
                ModuleIds.WHEREIS -> WhereIsList(vm, open)
                ModuleIds.PLANTS -> PlantsList(vm, open)
                ModuleIds.PETS -> PetsList(vm, open)
                ModuleIds.GIFTS -> GiftsList(vm, open)
                ModuleIds.DEBTS -> DebtsList(vm, open)
                ModuleIds.TRIPS -> TripsList(vm, open)
                ModuleIds.JOURNAL -> JournalList(vm, open)
                ModuleIds.GOALS -> GoalsList(vm, open)
                ModuleIds.PANTRY -> PantryList(vm, open)
                ModuleIds.WISHLIST -> WishList(vm, open)
                ModuleIds.EMERGENCY -> EmergencyCard(vm, open)
                ModuleIds.RECIPES -> RecipesList(vm, open)
                ModuleIds.SUPPLIES -> SuppliesList(vm, open)
                ModuleIds.CLOCK -> ClockList(vm, openCustom)
            }
        }
    }
}
