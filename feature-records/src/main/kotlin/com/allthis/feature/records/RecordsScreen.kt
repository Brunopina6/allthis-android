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
import com.allthis.core.data.model.GiftStatus
import com.allthis.core.data.model.LifeRecord
import com.allthis.core.data.model.PetEventKind
import com.allthis.core.data.model.RecordKind
import com.allthis.core.data.model.StorageSpot
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons

/** Lo que se está editando: qué formulario, el registro (null = nuevo) y su registro principal. */
internal data class Editing(val spec: EditorSpec, val record: LifeRecord?, val parentId: Long? = null)

/** Abre el formulario de un tipo de registro. */
internal typealias OpenEditor = (EditorSpec, LifeRecord?, Long?) -> Unit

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
    else -> ScreenInfo("Registros", AllThisIcons.List)
}

/**
 * Pantalla de un nodo de registros personales (0.9.18). [moduleId] es uno de ModuleIds.LENT, WHEREIS, PLANTS, PETS,
 * GIFTS, DEBTS, TRIPS, JOURNAL o GOALS. Lista + formulario en la misma pantalla (el botón Atrás vuelve a la lista).
 */
@Composable
fun RecordsScreen(moduleId: String, onBack: () -> Unit, vm: RecordsViewModel = viewModel(key = "records-$moduleId") { RecordsViewModel(moduleId) }) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    val message by vm.message.collectAsStateWithLifecycle()
    val info = infoOf(moduleId)
    BackHandler(enabled = editing != null) { editing = null }
    val open: OpenEditor = { spec, r, parent -> editing = Editing(spec, r, parent) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        val e = editing
        if (e != null) {
            ScreenTopBar(if (e.record == null) e.spec.newTitle else e.spec.editTitle, { editing = null }, icon = info.icon)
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
            }
        }
    }
}
