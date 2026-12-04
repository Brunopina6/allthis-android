package com.allthis.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.ai.AiCatalog
import com.allthis.core.ai.AiModelManager
import com.allthis.core.ai.AiModelSpec
import com.allthis.core.ai.AiSettings
import com.allthis.core.ai.ModelState
import com.allthis.core.common.text.CaptureType
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.format.DateTimeFormatter

internal const val AI_DISCLAIMER = "La IA puede equivocarse: revisa siempre lo que propone. No da consejos médicos, legales ni económicos."

private enum class AiTab(val label: String, val icon: ImageVector) {
    ORGANIZE("Organizar", AllThisIcons.AI),
    ASK("Preguntar", AllThisIcons.Search),
    DAY("Mi día", AllThisIcons.Calendar),
    MODELS("Modelos", AllThisIcons.Settings),
}

/** NODE-AI · IA local, opcional y gratuita. */
@Composable
fun AiScreen(onBack: () -> Unit, vm: AiViewModel = viewModel { AiViewModel() }) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("IA local", onBack, icon = AllThisIcons.AI)
        val s = settings ?: return@Column
        when {
            !vm.deviceSupported -> EmptyState(AllThisIcons.AI, "Este móvil no es compatible",
                "El motor de IA necesita un procesador de 64 bits. AllThis funciona igual sin IA.")
            !s.enabled -> Intro(vm)
            else -> Enabled(vm, s, models)
        }
        message?.let { Text(it, Modifier.fillMaxWidth().padding(16.dp), color = AllThisColors.SageDeep, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Intro(vm: AiViewModel) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            AllThisCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(AllThisIcons.AI, AllThisColors.LavenderContainer, AllThisColors.Lavender)
                    Spacer(Modifier.width(12.dp))
                    Text("Un asistente que vive en tu móvil", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))
                listOf(
                    "Funciona dentro del móvil: lo que escribes y tus datos no salen de él.",
                    "Es opcional: AllThis funciona exactamente igual sin IA.",
                    "Necesita descargar un modelo gratuito (desde 0,6 GB) de Hugging Face. La descarga no envía ningún dato tuyo.",
                    "Separa lo que tienes en la cabeza en tareas y notas, responde preguntas sobre tus datos y resume tu día.",
                    "Siempre verás una vista previa: nada se guarda sin que lo confirmes.",
                    "Puedes desactivarla y borrar el modelo cuando quieras.",
                ).forEach { Bullet(it) }
            }
        }
        item { Text(AI_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        item { PrimaryButton("Activar la IA local", { vm.enable() }, Modifier.fillMaxWidth(), icon = AllThisIcons.AI) }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Text("•", color = AllThisColors.Sage, modifier = Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
    }
}

@Composable
private fun Enabled(vm: AiViewModel, s: AiSettings, models: Map<String, ModelState>) {
    val ready = vm.ready(s)
    var tab by rememberSaveable { mutableStateOf(if (ready) AiTab.ORGANIZE else AiTab.MODELS) }
    LaunchedEffect(ready) { if (ready && tab == AiTab.MODELS && models.values.none { it is ModelState.Downloading }) tab = AiTab.ORGANIZE }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AiTab.entries.size) { i ->
            val t = AiTab.entries[i]
            val sel = t == tab
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                    .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
                    .semantics { role = Role.Tab; selected = sel }
                    .pressable { tab = t }.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sel) { Icon(t.icon, null, tint = AllThisColors.SageDeep, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    if (tab != AiTab.MODELS && !ready) {
        EmptyState(AllThisIcons.AI, "Falta el modelo", "Descarga un modelo en la pestaña Modelos para usar la IA.") {
            PrimaryButton("Ir a Modelos", { tab = AiTab.MODELS })
        }
        return
    }
    when (tab) {
        AiTab.ORGANIZE -> OrganizeTab(vm)
        AiTab.ASK -> AskTab(vm)
        AiTab.DAY -> DayTab(vm)
        AiTab.MODELS -> ModelsTab(vm, s, models)
    }
}

@Composable
private fun BusyAndError(vm: AiViewModel) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    busy?.let {
        AllThisCard(contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), color = AllThisColors.Sage, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                    Text("La primera vez tarda más: el modelo se carga en memoria.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                SubtleButton("Detener", { vm.stop() }, color = AllThisColors.Danger)
            }
        }
    }
    error?.let {
        AllThisCard(contentPadding = PaddingValues(14.dp)) { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodyMedium) }
    }
}

private val dateFmt = DateTimeFormatter.ofPattern("d/M HH:mm")
private val dayFmt = DateTimeFormatter.ofPattern("d/M")

@Composable
private fun OrganizeTab(vm: AiViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    val proposals by vm.proposals.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            AllThisTextField(text, { text = it }, "Escribe o pega lo que tienes en la cabeza", Modifier.fillMaxWidth(), singleLine = false, minLines = 4)
        }
        item { PrimaryButton("Proponer tareas y notas", { vm.organize(text) }, Modifier.fillMaxWidth(), enabled = text.isNotBlank() && busy == null, icon = AllThisIcons.AI) }
        item { BusyAndError(vm) }
        if (proposals.isNotEmpty()) {
            item { Text("Revisa antes de guardar", style = MaterialTheme.typography.titleSmall, color = AllThisColors.InkSoft) }
            itemsIndexed(proposals) { i, p -> ProposalRow(p, { vm.toggle(i) }, { vm.switchType(i) }) }
            item {
                val n = proposals.count { it.selected }
                PrimaryButton(if (n == 1) "Guardar 1 asunto" else "Guardar $n asuntos", { vm.saveProposals() }, Modifier.fillMaxWidth(), enabled = n > 0)
            }
            item { Text("El texto original de cada asunto queda en la Bandeja como «organizado».", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft) }
        }
        item { Text(AI_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProposalRow(p: Proposal, onToggle: () -> Unit, onSwitch: () -> Unit) {
    val it = p.item
    AllThisCard(contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Checkbox(p.selected, { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.Sage))
            Column(Modifier.weight(1f).padding(top = 10.dp)) {
                Text(it.title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                if (it.source != it.title) Text("«${it.source}»", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val (label, c, t) = when (it.type) {
                        CaptureType.TASK -> Triple("Tarea", AllThisColors.SageContainer, AllThisColors.SageDeep)
                        CaptureType.NOTE -> Triple("Nota", AllThisColors.YellowContainer, AllThisColors.Yellow)
                        CaptureType.LINK -> Triple("Enlace", AllThisColors.BlueContainer, AllThisColors.Blue)
                    }
                    Pill(if (it.type == CaptureType.LINK) label else "$label · cambiar", Modifier.pressable(onClick = onSwitch), container = c, content = t)
                    it.due?.let { d -> Pill(if (it.hasTime) "${d.format(dateFmt)} · con aviso" else d.format(dayFmt), container = AllThisColors.LavenderContainer, content = AllThisColors.Lavender, icon = AllThisIcons.Calendar) }
                    if (!it.fromAi) Pill("Por reglas, sin IA")
                }
            }
        }
    }
}

@Composable
private fun AskTab(vm: AiViewModel) {
    var q by rememberSaveable { mutableStateOf("") }
    val answer by vm.answer.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { AllThisTextField(q, { q = it }, "Pregunta sobre tus datos (p. ej. ¿cuándo pasa la ITV el coche?)", Modifier.fillMaxWidth(), singleLine = false, minLines = 2) }
        item { PrimaryButton("Preguntar", { vm.ask(q) }, Modifier.fillMaxWidth(), enabled = q.isNotBlank() && busy == null, icon = AllThisIcons.Search) }
        if (locked.isNotEmpty()) item {
            Text("Los módulos protegidos que no has desbloqueado no se consultan.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        item { BusyAndError(vm) }
        answer?.let { a ->
            item {
                AllThisCard {
                    Text(a.answer, style = MaterialTheme.typography.bodyLarge)
                    if (a.sources.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Datos en los que se basa", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                        a.sources.forEach { h ->
                            Text("· ${h.title}" + if (h.subtitle.isNotBlank()) " — ${h.subtitle}" else "", style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink)
                            Text("   ${h.category.label}", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted)
                        }
                    }
                }
            }
        }
        item { Text(AI_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
    }
}

@Composable
private fun DayTab(vm: AiViewModel) {
    val lines by vm.dayLines.collectAsStateWithLifecycle()
    val summary by vm.daySummary.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadDay() }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val l = lines
        when {
            l == null -> item { CircularProgressIndicator(color = AllThisColors.Sage) }
            l.isEmpty() -> item { EmptyState(AllThisIcons.Calendar, "Día despejado", "No tienes tareas para hoy ni cuentas atrás en los próximos 7 días.") }
            else -> {
                item {
                    AllThisCard {
                        Text("Hoy", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        l.forEach { Bullet(it) }
                    }
                }
                item { PrimaryButton("Resumir con IA", { vm.summarizeDay() }, Modifier.fillMaxWidth(), enabled = busy == null, icon = AllThisIcons.AI) }
                item { BusyAndError(vm) }
                summary?.let { s -> item { AllThisCard { Text(s, style = MaterialTheme.typography.bodyLarge) } } }
            }
        }
    }
}

@Composable
private fun ModelsTab(vm: AiViewModel, s: AiSettings, models: Map<String, ModelState>) {
    var confirmDelete by remember { mutableStateOf<AiModelSpec?>(null) }
    var confirmDisable by remember { mutableStateOf(false) }
    val gb = 1024.0 * 1024 * 1024
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val ram = if (vm.totalRam > 0) "%.1f GB de RAM · ".format(java.util.Locale("es", "ES"), vm.totalRam / gb) else ""
            Text("Tu móvil: $ram${AiModelManager.gb(vm.freeBytes())} libres",
                style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        }
        AiCatalog.all.forEach { spec ->
            item(key = spec.id) {
                ModelCard(spec, models[spec.id] ?: ModelState.NotInstalled, inUse = s.modelId == spec.id, recommended = spec == vm.recommended,
                    onDownload = { vm.download(spec) }, onCancel = { vm.cancel(spec) }, onUse = { vm.use(spec) }, onDelete = { confirmDelete = spec })
            }
        }
        item {
            AllThisCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                SwitchRow("Descargar solo con Wi-Fi", s.wifiOnly, { vm.setWifiOnly(it) }, subtitle = "Recomendado: los modelos ocupan mucho. Se aplica a las descargas nuevas.")
            }
        }
        item {
            Text("Modelos de litert-community en Hugging Face, ejecutados con LiteRT-LM (Google). Se comprueba la huella SHA-256 de cada archivo. " +
                "Se guardan en la carpeta privada de la app y no entran en las copias de seguridad.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        item { SubtleButton("Desactivar la IA local", { confirmDisable = true }, color = AllThisColors.Danger) }
    }
    confirmDelete?.let { spec ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("¿Borrar ${spec.name}?") },
            text = { Text("Se libera ${AiModelManager.gb(spec.sizeBytes)}. Tus datos de AllThis no se tocan y podrás volver a descargarlo.") },
            confirmButton = { TextButton({ vm.delete(spec); confirmDelete = null }) { Text("Borrar modelo", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Cancelar") } },
        )
    }
    if (confirmDisable) {
        AlertDialog(
            onDismissRequest = { confirmDisable = false },
            title = { Text("Desactivar la IA local") },
            text = { Text("La IA deja de funcionar. ¿Quieres borrar también los modelos descargados para liberar espacio? Tus datos de AllThis no se tocan.") },
            confirmButton = { TextButton({ vm.disable(deleteModels = true); confirmDisable = false }) { Text("Desactivar y borrar modelos", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ vm.disable(deleteModels = false); confirmDisable = false }) { Text("Solo desactivar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelCard(
    spec: AiModelSpec, state: ModelState, inUse: Boolean, recommended: Boolean,
    onDownload: () -> Unit, onCancel: () -> Unit, onUse: () -> Unit, onDelete: () -> Unit,
) {
    AllThisCard {
        Text(spec.name, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(spec.summary, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(AiModelManager.gb(spec.sizeBytes))
            Pill("RAM recomendada: ${spec.recommendedRamGb} GB")
            if (recommended) Pill("Recomendado para tu móvil", container = AllThisColors.SageContainer, content = AllThisColors.SageDeep)
            if (inUse && state is ModelState.Ready) Pill("En uso", container = AllThisColors.LavenderContainer, content = AllThisColors.Lavender, icon = AllThisIcons.Check)
        }
        Text(spec.license, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(10.dp))
        when (state) {
            ModelState.NotInstalled -> PrimaryButton("Descargar", onDownload, Modifier.fillMaxWidth())
            is ModelState.Downloading -> {
                val f = if (state.total > 0) (state.done.toFloat() / state.total).coerceIn(0f, 1f) else 0f
                // Velocidad media de los últimos segundos: así se ve que avanza aunque vaya lento.
                val samples = androidx.compose.runtime.remember(spec.id) { ArrayDeque<Pair<Long, Long>>() }
                val now = System.currentTimeMillis()
                if (samples.lastOrNull()?.second != state.done) samples.addLast(now to state.done)
                while (samples.size > 2 && now - samples.first().first > 20_000) samples.removeFirst()
                val speed = samples.takeIf { it.size >= 2 }?.let { s ->
                    val dt = (s.last().first - s.first().first) / 1000.0
                    if (dt >= 2) (s.last().second - s.first().second) / dt else null
                }
                LinearProgressIndicator(progress = { f }, Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageLight)
                Text(AiModelManager.progressText(state.done, state.total, speed) + (state.waiting?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
                if (speed != null && speed < AiModelManager.SLOW_BYTES_PER_SEC && state.waiting == null) {
                    Text("El servidor del modelo va lento ahora mismo. La descarga sigue sola aunque cierres AllThis; también puedes cancelarla y probar más tarde.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 2.dp))
                }
                SubtleButton("Cancelar descarga", onCancel, color = AllThisColors.Danger)
            }
            is ModelState.Verifying -> {
                LinearProgressIndicator(progress = { if (state.total > 0) state.done.toFloat() / state.total else 0f }, Modifier.fillMaxWidth(), color = AllThisColors.Lavender, trackColor = AllThisColors.LavenderContainer)
                Text("Comprobando que el archivo es el publicado…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp))
            }
            is ModelState.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                if (!inUse) PrimaryButton("Usar este", onUse)
                Spacer(Modifier.weight(1f))
                SubtleButton("Borrar", onDelete, color = AllThisColors.Danger)
            }
            is ModelState.Failed -> {
                Text(state.message, color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall)
                PrimaryButton("Reintentar", onDownload, Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
    }
}
