package com.allthis.feature.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.data.model.ToolTimer
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.rememberNow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.organize.PomodoroPhase
import com.allthis.core.organize.PomodoroPlan
import com.allthis.core.organize.TimerKind
import com.allthis.core.organize.TimerMath
import com.allthis.core.organize.TimerState

/** NODE-TMP · Temporizadores y pomodoro. Al terminar avisa el nodo de alarmas, también con la app cerrada. */
@Composable
fun TimersScreen(onBack: () -> Unit, vm: ToolsViewModel = viewModel { ToolsViewModel() }) {
    val context = LocalContext.current
    val message by vm.message.collectAsStateWithLifecycle()
    val timers by vm.timers.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ToolTimer?>(null) }
    var toDelete by remember { mutableStateOf<ToolTimer?>(null) }
    val askNotifications = rememberNotificationAsk()
    val now by rememberNow(1_000L)
    BackHandler(enabled = editing != null) { editing = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        if (editing != null) {
            ScreenTopBar(if (editing!!.id == 0L) "Nuevo temporizador" else "Editar temporizador", { editing = null }, icon = AllThisIcons.Timer)
            TimerEditor(editing!!, onSave = { t -> vm.saveTimer(t) { editing = null } })
            return@Column
        }
        ScreenTopBar("Temporizadores", onBack, icon = AllThisIcons.Timer)
        MessagePill(vm.message, message)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { PrimaryButton("Nuevo temporizador", { editing = ToolTimer(label = "") }, Modifier.fillMaxWidth(), icon = AllThisIcons.Add) }
            if (!hasNotificationPermission(context)) item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Sin permiso de notificaciones no podremos avisarte cuando termine.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                        SubtleButton("Permitir avisos", askNotifications, icon = AllThisIcons.Bell)
                    }
                }
            }
            if (!vm.canScheduleExact()) item {
                NoteCard("Sin el permiso de alarmas exactas, Android puede retrasar el aviso unos minutos. Para temporizadores cortos, deja la app abierta o concede el permiso en los ajustes del sistema.",
                    AllThisColors.YellowContainer, AllThisColors.Yellow, AllThisIcons.Warning)
            }
            if (timers != null && timers!!.isEmpty()) item {
                EmptyState(AllThisIcons.Timer, "Ningún temporizador", "Crea los que uses a menudo (la pasta, la lavadora, un pomodoro para estudiar) y ponlos en marcha con un toque. Puedes tener varios a la vez.")
            }
            items(timers.orEmpty(), key = { it.id }) { t ->
                TimerCard(t, now, vm,
                    start = { askNotifications(); vm.start(t.id) },
                    edit = { editing = t }, delete = { toDelete = t })
            }
            item { NoteCard("Cuando termina, suena el aviso aunque la app esté cerrada. «Hecho» en el aviso lo da por terminado.") }
        }
    }

    toDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Eliminar «${t.label}»?") },
            text = { Text(if (t.state == TimerState.RUNNING) "Está en marcha: se cancela también su aviso." else "Se borra el temporizador.") },
            confirmButton = { TextButton({ vm.deleteTimer(t.id); toDelete = null }) { Text("Eliminar", color = AllThisColors.Danger) } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerCard(t: ToolTimer, now: Long, vm: ToolsViewModel, start: () -> Unit, edit: () -> Unit, delete: () -> Unit) {
    val over = t.isOver(now)
    val left = t.remainingAt(now)
    val total = t.phaseSeconds.coerceAtLeast(1)
    val progress = if (over) 1f else 1f - left.toFloat() / total
    val pomodoro = t.kind == TimerKind.POMODORO
    val (bg, fg) = when {
        over -> AllThisColors.PinkContainer to AllThisColors.Pink
        pomodoro && t.phase != PomodoroPhase.WORK -> AllThisColors.TealContainer to AllThisColors.Teal
        pomodoro -> AllThisColors.PeachContainer to AllThisColors.Peach
        else -> AllThisColors.SageContainer to AllThisColors.SageDeep
    }
    AllThisCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 9.dp.toPx()
                        val sz = Size(size.width - w, size.height - w)
                        drawArc(bg, 0f, 360f, false, Offset(w / 2, w / 2), sz, style = Stroke(w))
                        drawArc(fg, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), sz, style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Text(if (over) "0:00" else TimerMath.format(left), fontSize = if (left >= 3600) 15.sp else 20.sp, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink,
                        modifier = Modifier.semantics { contentDescription = if (over) "Terminado" else "Quedan ${TimerMath.label(left)}" })
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                    val status = when {
                        over -> "¡Terminado!"
                        t.state == TimerState.RUNNING -> "En marcha"
                        t.state == TimerState.PAUSED -> "En pausa"
                        else -> if (pomodoro) "Listo" else TimerMath.label(t.durationSec)
                    }
                    Pill(status, container = bg, content = fg, icon = if (over) AllThisIcons.BellActive else AllThisIcons.Timer)
                    if (pomodoro) Text("${t.phase.label} · ronda ${t.round} de ${t.plan.rounds}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                when {
                    over && pomodoro -> {
                        val next = com.allthis.core.organize.Pomodoro.next(t.phase, t.round, t.plan).first
                        SubtleButton(if (next == PomodoroPhase.WORK) "Volver a concentrarme" else "Empezar ${next.label.lowercase()}", { vm.nextPhase(t.id) }, icon = AllThisIcons.Play)
                        SubtleButton("Terminar", { vm.reset(t.id) }, icon = AllThisIcons.Check, color = AllThisColors.InkSoft)
                    }
                    over -> {
                        SubtleButton("Otra vez", { vm.reset(t.id); start() }, icon = AllThisIcons.Repeat)
                        SubtleButton("Hecho", { vm.reset(t.id) }, icon = AllThisIcons.Check, color = AllThisColors.InkSoft)
                    }
                    t.state == TimerState.RUNNING -> {
                        SubtleButton("Pausar", { vm.pause(t.id) }, icon = AllThisIcons.Pause)
                        SubtleButton("+1 min", { vm.addMinute(t.id) }, icon = AllThisIcons.Add)
                        SubtleButton("Reiniciar", { vm.reset(t.id) }, icon = AllThisIcons.Refresh, color = AllThisColors.InkSoft)
                    }
                    else -> {
                        SubtleButton(if (t.state == TimerState.PAUSED) "Seguir" else "Empezar", start, icon = AllThisIcons.Play)
                        if (t.state == TimerState.PAUSED || (pomodoro && (t.round > 1 || t.phase != PomodoroPhase.WORK)))
                            SubtleButton("Reiniciar", { vm.reset(t.id) }, icon = AllThisIcons.Refresh, color = AllThisColors.InkSoft)
                        SubtleButton("Editar", edit, icon = AllThisIcons.Edit, color = AllThisColors.InkSoft)
                        SubtleButton("Eliminar", delete, icon = AllThisIcons.Delete, color = AllThisColors.InkSoft)
                    }
                }
            }
        }
    }
}

private val PRESETS = listOf(1, 3, 5, 10, 15, 20, 30, 45, 60)

@Composable
private fun TimerEditor(initial: ToolTimer, onSave: (ToolTimer) -> Unit) {
    var label by rememberSaveable { mutableStateOf(initial.label) }
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var h by rememberSaveable { mutableStateOf((initial.durationSec / 3600).toString()) }
    var m by rememberSaveable { mutableStateOf(((initial.durationSec % 3600) / 60).toString()) }
    var s by rememberSaveable { mutableStateOf((initial.durationSec % 60).toString()) }
    var work by rememberSaveable { mutableStateOf(initial.plan.workMin.toString()) }
    var brk by rememberSaveable { mutableStateOf(initial.plan.breakMin.toString()) }
    var long by rememberSaveable { mutableStateOf(initial.plan.longBreakMin.toString()) }
    var rounds by rememberSaveable { mutableStateOf(initial.plan.rounds.toString()) }

    fun n(x: String) = x.trim().toIntOrNull() ?: 0
    val secs = n(h) * 3600 + n(m) * 60 + n(s)
    val plan = runCatching { PomodoroPlan(n(work), n(brk), n(long), n(rounds)) }.getOrNull()
    val error = when {
        kind == TimerKind.TIMER && (secs <= 0 || secs > TimerMath.MAX_SECONDS) -> "Elige una duración entre 1 segundo y 24 horas."
        kind == TimerKind.POMODORO && plan == null -> "Revisa los minutos: concentración 1–180, descanso 1–60, descanso largo 1–120 y entre 1 y 12 rondas."
        else -> null
    }
    val name = label.trim().ifEmpty { if (kind == TimerKind.POMODORO) "Pomodoro" else "Temporizador de ${TimerMath.label(secs.coerceAtLeast(0))}" }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ChoiceChips(TimerKind.entries.toList(), kind, { if (it == TimerKind.POMODORO) "Pomodoro" else "Temporizador" }, { kind = it })
        AllThisTextField(label, { label = it.take(40) }, "Nombre", placeholder = if (kind == TimerKind.POMODORO) "Estudio, trabajo…" else "Pasta, lavadora…")
        if (kind == TimerKind.TIMER) {
            FormSection("Duración") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceChips(PRESETS, if (n(h) == 0 && n(s) == 0) n(m) else -1, { "$it min" }, { h = "0"; m = it.toString(); s = "0" })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AllThisTextField(h, { h = it.filter(Char::isDigit).take(2) }, "Horas", Modifier.weight(1f), number = true)
                        AllThisTextField(m, { m = it.filter(Char::isDigit).take(3) }, "Minutos", Modifier.weight(1f), number = true)
                        AllThisTextField(s, { s = it.filter(Char::isDigit).take(3) }, "Segundos", Modifier.weight(1f), number = true)
                    }
                }
            }
        } else {
            FormSection("Pomodoro") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AllThisTextField(work, { work = it.filter(Char::isDigit).take(3) }, "Concentración (min)", Modifier.weight(1f), number = true)
                        AllThisTextField(brk, { brk = it.filter(Char::isDigit).take(2) }, "Descanso (min)", Modifier.weight(1f), number = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AllThisTextField(long, { long = it.filter(Char::isDigit).take(3) }, "Descanso largo (min)", Modifier.weight(1f), number = true)
                        AllThisTextField(rounds, { rounds = it.filter(Char::isDigit).take(2) }, "Rondas", Modifier.weight(1f), number = true)
                    }
                    Text("Tras cada ronda de concentración, un descanso; al acabar la serie, un descanso largo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
        PrimaryButton("Guardar", {
            onSave(initial.copy(label = name, kind = kind, durationSec = if (kind == TimerKind.TIMER) secs else initial.durationSec, plan = plan ?: initial.plan))
        }, Modifier.fillMaxWidth(), enabled = error == null, icon = AllThisIcons.Check)
    }
}
