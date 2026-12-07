package com.allthis.feature.cleandroid

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.cleandroid.AnalysisRecord
import com.allthis.core.cleandroid.SafetyClass
import com.allthis.core.cleandroid.SizeFormat
import com.allthis.core.cleandroid.Verdict
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** CleanDroid (NODE-CLN): análisis del almacenamiento en solo lectura; la única acción es la papelera del sistema. */
@Composable
fun CleanDroidScreen(onBack: () -> Unit, vm: CleanDroidViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) { vm.refreshAccess(); onPauseOrDispose { } }
    val askMedia = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refreshAccess() }
    var pending by remember { mutableStateOf<List<Checked>>(emptyList()) }
    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.onTrashResult(pending, r.resultCode == Activity.RESULT_OK); pending = emptyList()
    }
    fun sendToTrash(items: List<Checked>) {
        val sender = vm.trashRequest(items) ?: return
        pending = items
        trash.launch(IntentSenderRequest.Builder(sender).build())
    }

    val review = state.reviewing
    if (review != null) {
        ReviewSwiper(
            items = review, files = state.all, trashSupported = state.trashSupported,
            onConfirm = { keys -> sendToTrash(vm.chosen(keys)) }, onClose = vm::endReview,
        )
        return
    }

    CleanDroidContent(
        state = state,
        actions = CleanActions(
            onBack = onBack,
            askMedia = { askMedia.launch(StorageReader.mediaPermissions()) },
            openUsageAccess = { openSettings(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
            openAppSettings = { pkg -> openSettings(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))) },
            scan = vm::scan, cancel = vm::cancel, tab = vm::setTab, threshold = vm::setThreshold,
            toggle = vm::toggle, keep = vm::keepInGroup, review = vm::startReview, clear = vm::clearSelection,
            trashSelected = { sendToTrash(vm.chosen()) }, consumeMessage = vm::consumeMessage,
        ),
    )
}

private fun openSettings(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .recoverCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Callbacks de la pantalla (así se puede dibujar con un estado ya calculado en las capturas). */
data class CleanActions(
    val onBack: () -> Unit = {},
    val askMedia: () -> Unit = {},
    val openUsageAccess: () -> Unit = {},
    val openAppSettings: (String) -> Unit = {},
    val scan: () -> Unit = {},
    val cancel: () -> Unit = {},
    val tab: (CleanTab) -> Unit = {},
    val threshold: (Int) -> Unit = {},
    val toggle: (String) -> Unit = {},
    val keep: (String, String) -> Unit = { _, _ -> },
    val review: (CleanTab) -> Unit = {},
    val clear: () -> Unit = {},
    val trashSelected: () -> Unit = {},
    val consumeMessage: () -> Unit = {},
)

@Composable
fun CleanDroidContent(state: CleanState, actions: CleanActions) {
    LaunchedEffect(state.message) { if (state.message != null) { kotlinx.coroutines.delay(5000); actions.consumeMessage() } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("CleanDroid", actions.onBack, icon = AllThisIcons.CleanDroid)
        state.message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 4.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SafetyCard(state.trashSupported) }
            item { StorageCard(state) }
            if (state.access != MediaAccess.FULL) item { PermissionCard(state.access, actions.askMedia) }
            item { ScanCard(state, actions) }
            item { ChoiceChips(CleanTab.entries, state.tab, { it.label }, actions.tab, Modifier.fillMaxWidth()) }
            when (state.tab) {
                CleanTab.SUMMARY -> summary(state)
                CleanTab.LARGE -> large(state, actions)
                CleanTab.DUPLICATES -> duplicates(state, actions)
                CleanTab.APKS -> apks(state, actions)
                CleanTab.APPS -> apps(state, actions)
                CleanTab.HISTORY -> history(state)
            }
        }
        if (state.selected.isNotEmpty()) SelectionBar(state, actions)
    }
}

@Composable
private fun SafetyCard(trashSupported: Boolean) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            androidx.compose.material3.Icon(AllThisIcons.Vault, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Solo análisis: CleanDroid no borra nada", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text(
                    if (trashSupported) "Lo que elijas tú va a la papelera del sistema: Android te pide confirmarlo y lo guarda unos 30 días por si te arrepientes. Fotos de la cámara, documentos, WhatsApp, copias y archivos cifrados están protegidos."
                    else "En Android 10 o anterior no existe la papelera del sistema, así que CleanDroid solo analiza y no ofrece ninguna acción.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}

@Composable
private fun StorageCard(state: CleanState) {
    val t = state.totals
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Almacenamiento", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Spacer(Modifier.height(8.dp))
        if (t.totalBytes == null || t.freeBytes == null) {
            Text("No disponible", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
        } else {
            val used = t.usedBytes ?: 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${SizeFormat.bytes(used)} usados", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                Text("${SizeFormat.bytes(t.freeBytes)} libres", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.SageDeep)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { SizeFormat.percent(used, t.totalBytes) / 100f },
                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(6.dp)),
                color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer, drawStopIndicator = {},
            )
            Spacer(Modifier.height(6.dp))
            Text("De ${SizeFormat.bytes(t.totalBytes)} · medido por el sistema", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
        }
    }
}

@Composable
private fun PermissionCard(access: MediaAccess, ask: () -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(if (access == MediaAccess.NONE) "Permiso necesario" else "Acceso parcial", container = AllThisColors.YellowContainer, content = AllThisColors.Ink, icon = AllThisIcons.Warning)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (access == MediaAccess.NONE) "Para medir fotos, vídeos y audio, buscar archivos grandes y duplicados, AllThis necesita permiso de lectura. No se pide «acceso a todos los archivos»: nada sale del móvil y nada se borra."
            else "Solo se analizan las fotos y vídeos que elegiste o los tipos que permitiste. Puedes ampliar el permiso cuando quieras.",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
        )
        Spacer(Modifier.height(8.dp))
        PrimaryButton(if (access == MediaAccess.NONE) "Dar permiso" else "Ampliar permiso", ask, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ScanCard(state: CleanState, actions: CleanActions) {
    AllThisCard(Modifier.fillMaxWidth()) {
        val p = state.progress
        if (p != null) {
            Text(p.step, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Spacer(Modifier.height(8.dp))
            val f = p.fraction
            if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer, drawStopIndicator = {})
            else LinearProgressIndicator(Modifier.fillMaxWidth(), color = AllThisColors.Sage, trackColor = AllThisColors.SageContainer)
            if (p.total > 0) Text("${p.done} de ${p.total}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
            else if (p.done > 0) Text("${p.done} archivos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
            SubtleButton("Cancelar", actions.cancel, icon = AllThisIcons.Close)
        } else {
            Text(
                state.scannedAt?.let { "Último análisis: ${dateTime(it)} · ${state.rows} archivos" } ?: "Aún no has analizado. El análisis es de solo lectura y se puede cancelar.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
            )
            Spacer(Modifier.height(8.dp))
            PrimaryButton(if (state.scannedAt == null) "Analizar" else "Analizar de nuevo", actions.scan, Modifier.fillMaxWidth(), icon = AllThisIcons.Search)
        }
    }
}

// ---- Pestañas ----
private fun LazyListScope.summary(state: CleanState) {
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Por categoría", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text(
                if (state.categoriesReal) "Tamaños reales que da Android (con «Acceso de uso»)."
                else "Tamaños estimados (≈): la suma de lo que Android deja ver a AllThis. Con «Acceso de uso» se ven los reales.",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
            )
            Spacer(Modifier.height(6.dp))
            if (state.categories.isEmpty()) Text(if (state.scannedAt == null) "Pulsa «Analizar» para verlo." else "No disponible", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
            state.categories.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.label, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                        if (c.count >= 0) Text("${c.count} archivos", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    }
                    Text(SizeFormat.of(c.bytes, c.real), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep)
                }
            }
        }
    }
    item { Legend() }
}

@Composable
private fun Legend() {
    AllThisCard(Modifier.fillMaxWidth()) {
        Text("Cómo se clasifica cada archivo", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Spacer(Modifier.height(6.dp))
        SafetyClass.entries.forEach { s ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                SafetyPill(s); Spacer(Modifier.width(8.dp))
                Text(s.description, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun LazyListScope.needsScan(state: CleanState, what: String): Boolean {
    if (state.scannedAt != null && state.access != MediaAccess.NONE) return false
    item { Hint(if (state.access == MediaAccess.NONE) "Da permiso de lectura y pulsa «Analizar» para ver $what." else "Pulsa «Analizar» para ver $what.") }
    return true
}

private fun LazyListScope.large(state: CleanState, actions: CleanActions) {
    item {
        Column {
            Text("Desde", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkMuted)
            Spacer(Modifier.height(6.dp))
            ChoiceChips(listOf(50, 100, 250, 500, 1000), state.largeThresholdMb, { if (it >= 1000) "1 GB" else "$it MB" }, actions.threshold)
            Text("El umbral se aplica en el próximo análisis.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 4.dp))
        }
    }
    if (needsScan(state, "los archivos grandes")) return
    val items = state.large.filter { it.file.sizeBytes >= state.largeThresholdMb * 1024L * 1024 || state.large.size <= 3 }
    if (items.isEmpty()) { item { Hint("No hay archivos de ese tamaño visibles para AllThis.") }; return }
    item { ReviewButton(state, CleanTab.LARGE, actions) }
    items(items, key = { "l" + it.file.key }) { c -> FileRow(c.file, c.verdict, c.file.key in state.selected, state.trashSupported) { actions.toggle(c.file.key) } }
}

private fun LazyListScope.duplicates(state: CleanState, actions: CleanActions) {
    if (needsScan(state, "los duplicados")) return
    item {
        Hint(
            "Se comparan por contenido (SHA-256), nunca por el nombre. Siempre se conserva una copia: la más antigua o la que elijas. " +
                (state.dupNote?.let { "($it)" } ?: ""),
        )
    }
    if (state.duplicates.isEmpty()) { item { Hint("No se han encontrado duplicados.") }; return }
    item { ReviewButton(state, CleanTab.DUPLICATES, actions) }
    items(state.duplicates, key = { "d" + it.group.hash }) { g ->
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("${g.group.members.size} copias de ${SizeFormat.bytes(g.group.sizeBytes)}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
            Text(
                if (g.reclaimable > 0) "Se podrían liberar ${SizeFormat.bytes(g.reclaimable)}" else "Ninguna copia se puede proponer (carpetas protegidas)",
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
            )
            g.plan.forEach { p ->
                val f = g.files[p.entry.id] ?: return@forEach
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = p.keep, onClick = { actions.keep(g.group.hash, p.entry.id) }, colors = RadioButtonDefaults.colors(selectedColor = AllThisColors.SageDark))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (p.keep) "Se conserva · ${f.folder}" else f.folder, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 2.dp)) { SafetyPill(p.verdict.safety) }
                    }
                    if (!p.keep && p.verdict.actionable && state.trashSupported) {
                        Checkbox(f.key in state.selected, { actions.toggle(f.key) }, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.SageDark))
                    }
                }
            }
        }
    }
}

private fun LazyListScope.apks(state: CleanState, actions: CleanActions) {
    if (needsScan(state, "las APK")) return
    item { Hint("Instaladores APK que AllThis puede ver. Se comparan con la versión instalada; las apps sin icono no son visibles para AllThis.") }
    if (state.apks.isEmpty()) { item { Hint("No hay APK visibles. Desde Android 11, las APK descargadas por otras apps solo se ven con «acceso a todos los archivos», que CleanDroid no pide.") }; return }
    item { ReviewButton(state, CleanTab.APKS, actions) }
    items(state.apks, key = { "a" + it.file.key }) { a ->
        FileRow(
            a.file, a.verdict, a.file.key in state.selected, state.trashSupported,
            extra = listOfNotNull(a.packageName, a.apkVersion?.let { "APK $it" }, a.installedVersion?.let { "instalada $it" }, a.status.label).joinToString(" · "),
        ) { actions.toggle(a.file.key) }
    }
}

private fun LazyListScope.apps(state: CleanState, actions: CleanActions) {
    if (!state.usageAccess) {
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                Pill("No disponible", container = AllThisColors.YellowContainer, content = AllThisColors.Ink, icon = AllThisIcons.Lock)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Para ver cuánto ocupa cada app (instalación, datos y caché), Android exige que actives «Acceso de uso» para AllThis en los ajustes. " +
                        "CleanDroid solo lo usa para leer esos tamaños. Sin él, este apartado no se puede calcular.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
                Spacer(Modifier.height(8.dp))
                PrimaryButton("Abrir «Acceso de uso»", actions.openUsageAccess, Modifier.fillMaxWidth(), icon = AllThisIcons.Settings)
            }
        }
        return
    }
    item { Hint("Tamaños reales que da Android. Para borrar la caché de una app, ábrela en Ajustes › Almacenamiento › Borrar caché: CleanDroid no puede hacerlo sin Shizuku o ADB.") }
    val apps = state.apps
    if (apps == null) { item { Hint("Pulsa «Analizar» para calcularlo.") }; return }
    if (apps.isEmpty()) { item { Hint("No disponible: Android no ha devuelto tamaños.") }; return }
    items(apps, key = { "p" + it.packageName }) { a ->
        AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("App ${SizeFormat.bytes(a.appBytes)} · datos ${SizeFormat.bytes(a.dataBytes)} · caché ${SizeFormat.bytes(a.cacheBytes)}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                }
                Text(SizeFormat.bytes(a.total), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.SageDeep)
            }
            SubtleButton("Abrir ajustes de la app", { actions.openAppSettings(a.packageName) }, icon = AllThisIcons.Settings)
        }
    }
}

private fun LazyListScope.history(state: CleanState) {
    if (state.history.isEmpty()) { item { Hint("Aún no hay análisis guardados. Solo se guardan cifras, nunca nombres ni rutas.") }; return }
    item { Hint("Espacio libre medido por el sistema. Lo que va a la papelera sigue ocupando hasta que Android la vacía (unos 30 días) o la vacías tú desde Galería o Archivos.") }
    items(state.history, key = { "h" + it.atMillis }) { r -> HistoryRow(r) }
}

@Composable
private fun HistoryRow(r: AnalysisRecord) {
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Text(dateTime(r.atMillis), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        Text("Libre antes: ${SizeFormat.bytes(r.freeBeforeBytes)}" + (r.freeAfterBytes?.let { " · después: ${SizeFormat.bytes(it)} (${SizeFormat.delta(r.freeBeforeBytes, it)})" } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Text(
            "${r.largeFiles} grandes · ${r.duplicateGroups} grupos de duplicados · " +
                if (r.trashedCount > 0) "${r.trashedCount} a la papelera del sistema (${SizeFormat.bytes(r.trashedBytes)})" else "nada enviado a la papelera",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted,
        )
    }
}

// ---- Piezas ----
@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun ReviewButton(state: CleanState, source: CleanTab, actions: CleanActions) {
    if (!state.trashSupported) return
    SubtleButton("Revisar uno a uno", { actions.review(source) }, icon = AllThisIcons.Check)
}

@Composable
internal fun SafetyPill(s: SafetyClass) {
    val (container, content) = when (s) {
        SafetyClass.SAFE_REGENERABLE -> AllThisColors.SageContainer to AllThisColors.SageDeep
        SafetyClass.NEEDS_REVIEW -> AllThisColors.YellowContainer to AllThisColors.Ink
        SafetyClass.PROTECTED -> AllThisColors.BlueContainer to AllThisColors.Ink
        SafetyClass.UNKNOWN -> AllThisColors.SurfaceSubtle to AllThisColors.InkSoft
    }
    Pill(s.label, container = container, content = content)
}

@Composable
private fun FileRow(f: MediaFile, v: Verdict, checked: Boolean, trashSupported: Boolean, extra: String? = null, onToggle: () -> Unit) {
    val canAct = v.actionable && trashSupported
    AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().then(if (canAct) Modifier.clickable(role = Role.Checkbox, onClick = onToggle) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(f.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${SizeFormat.bytes(f.sizeBytes)} · ${f.folder.ifEmpty { "raíz" }}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (extra != null) Text(extra, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SafetyPill(v.safety); Spacer(Modifier.width(6.dp))
                    Text(v.reason, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (canAct) Checkbox(checked, { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = AllThisColors.SageDark))
        }
    }
}

@Composable
private fun ColumnScope.SelectionBar(state: CleanState, actions: CleanActions) {
    val all = state.all
    val chosen = state.selected.mapNotNull { all[it] }.filter { it.verdict.actionable }
    Column(Modifier.fillMaxWidth().background(AllThisColors.Surface).padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${chosen.size} marcados · ${SizeFormat.bytes(chosen.sumOf { it.file.sizeBytes })}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
            SubtleButton("Quitar marcas", actions.clear)
        }
        if (state.trashSupported) PrimaryButton("Mandar a la papelera del sistema", actions.trashSelected, Modifier.fillMaxWidth(), enabled = chosen.isNotEmpty(), icon = AllThisIcons.Delete)
    }
}

private val es = Locale.forLanguageTag("es-ES")
internal fun dateTime(ms: Long): String = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", es).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

