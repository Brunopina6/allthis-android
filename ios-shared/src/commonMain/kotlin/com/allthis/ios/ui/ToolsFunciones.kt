package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DoneLinks
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IptvLeakReview
import com.allthis.ios.data.PwnedCheck
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.SensitiveClip
import com.allthis.ios.data.Store
import com.allthis.ios.data.setClipboardSeconds
import kotlinx.coroutines.flow.MutableStateFlow

// =====================================================================================================
// Herramientas, funciones nuevas (9-dic, 2.ª ronda): «¿Está filtrada?» en CyberLab, revisión de las contraseñas de las listas
// IPTV, ajuste del portapapeles para lo sensible y «Hecho hoy» desde un atajo o una pegatina NFC. La lógica está en
// data/PwnedCheck.kt, data/SensitiveClip.kt y data/DoneLinks.kt; las pruebas, en FuncionesHerramientasTest.
// =====================================================================================================

private fun resultColor(r: PwnedCheck.Result) = when (r) {
    is PwnedCheck.Result.Leaked -> AllThisColors.Danger
    PwnedCheck.Result.Clean -> AllThisColors.SageDeep
    else -> AllThisColors.Ink
}

/** «¿Está filtrada?» bajo «Comprobar una contraseña». La respuesta llega por un flujo (en el iPhone, en el hilo principal). */
@Composable
internal fun PwnedCheckPanel(password: String) {
    val result = remember(password) { MutableStateFlow<PwnedCheck.Result?>(null) }
    val busy = remember(password) { MutableStateFlow(false) }
    val r by result.collectAsState()
    val checking by busy.collectAsState()
    Row {
        SubtleButton(if (checking) "Comprobando…" else "¿Está filtrada?", {
            if (!checking) {
                busy.value = true
                PwnedCheck.check(password) { res -> result.value = res; busy.value = false }
            }
        }, Modifier.testTag("pwned-comprobar"), icon = AllThisIcons.Search)
    }
    r?.let { Text(PwnedCheck.message(it), color = resultColor(it), fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("pwned-resultado")) }
    Hint(PwnedCheck.EXPLANATION, Modifier.testTag("pwned-explicacion"))
}

/** Revisión en bloque de las contraseñas de las listas IPTV: repetidas (sin red) y filtradas (al pulsar). */
@Composable
internal fun IptvLeakCard(store: Store) {
    val data by store.data.collectAsState()
    if (data.playlists.isEmpty()) return
    val entries = remember(data.playlists) { IptvLeakReview.collect(data.playlists) }
    // Resultados y progreso solo en memoria (nunca se guardan huellas ni contraseñas).
    val results = remember(entries) { MutableStateFlow<Map<Int, PwnedCheck.Result>?>(null) }
    val progress = remember(entries) { MutableStateFlow<Pair<Int, Int>?>(null) }
    val res by results.collectAsState()
    val prog by progress.collectAsState()
    AllThisCard(Modifier.fillMaxWidth().testTag("iptv-credenciales")) {
        Text("Contraseñas de tus listas IPTV", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        if (entries.isEmpty()) {
            Hint("Los enlaces de tus listas no llevan usuario ni contraseña.", Modifier.testTag("iptv-sin-credenciales"))
            return@AllThisCard
        }
        val repeated = entries.count { it.repeated }
        Hint("${entries.size} ${if (entries.size == 1) "credencial" else "credenciales"} en tus listas" +
            (if (repeated > 0) " · $repeated con la contraseña repetida en otro servidor o con otro usuario" else "") + ".")
        val running = prog != null && res == null
        PrimaryButton(if (running) "Comprobando ${prog!!.first} de ${prog!!.second}…" else "Revisar si están filtradas", {
            if (!running) {
                results.value = null
                IptvLeakReview.run(entries, { done, total -> progress.value = done to total }) { r -> results.value = r }
            }
        }, Modifier.fillMaxWidth().testTag("iptv-revisar"), enabled = !running, icon = AllThisIcons.Search)
        Hint("Por cada contraseña distinta se envían a api.pwnedpasswords.com solo los 5 primeros caracteres de su huella SHA-1 " +
            "(como mucho ${IptvLeakReview.MAX_CHECKS}). Ni las contraseñas ni los servidores salen del iPhone, y nada se guarda.")
        res?.let { r ->
            // Solo se da por limpia la que se ha comprobado: los errores, la falta de conexión y el límite se cuentan aparte.
            val leaked = r.values.any { it is PwnedCheck.Result.Leaked }
            val unchecked = IptvLeakReview.unchecked(entries, r) > 0
            Text(IptvLeakReview.summary(entries, r), color = when {
                leaked -> AllThisColors.Danger
                unchecked -> warningTextColor()
                else -> AllThisColors.Ink
            }, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("iptv-resumen"))
        }
        entries.forEachIndexed { i, e ->
            Column(Modifier.padding(top = 8.dp).testTag("iptv-credencial-$i")) {
                Text("${e.cred.host} · usuario ${IptvLeakReview.maskUser(e.cred.user)}", color = AllThisColors.Ink)
                Hint(e.lists.joinToString(", ") + " · ${e.channels} ${if (e.channels == 1) "canal" else "canales"}")
                if (e.repeated) Text("Repetida: la misma contraseña en ${e.sameElsewhere} ${if (e.sameElsewhere == 1) "credencial más" else "credenciales más"}",
                    style = MaterialTheme.typography.bodySmall, color = warningTextColor(), modifier = Modifier.testTag("iptv-repetida-$i"))
                res?.get(i)?.let { r -> Text(PwnedCheck.message(r), style = MaterialTheme.typography.bodySmall, color = resultColor(r), modifier = Modifier.testTag("iptv-filtrada-$i")) }
                    ?: res?.let { Hint("Sin comprobar en esta revisión.", Modifier.testTag("iptv-sin-comprobar-$i")) }
            }
        }
    }
}

/** Ajustes › Seguridad › Portapapeles: cuánto dura lo sensible que se copia. */
@Composable
internal fun ClipboardSettingsCard(data: AppData, store: Store) {
    AllThisCard(Modifier.fillMaxWidth().testTag("ajustes-portapapeles")) {
        Text("Portapapeles", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Hint("Al copiar una contraseña de CyberLab, la clave Wi-Fi de un código QR o el texto leído de un documento, AllThis lo borra " +
            "del portapapeles pasado este tiempo y no lo pasa por el Portapapeles universal al Mac ni al iPad.")
        ChoiceChips(SensitiveClip.choices, SensitiveClip.normalize(data.clipboardSeconds), SensitiveClip::label, { store.setClipboardSeconds(it) },
            Modifier.padding(top = 6.dp).testTag("portapapeles-segundos"))
    }
}

/** En la ficha de un registro con «Hecho hoy»: copiar el enlace para un atajo o una pegatina NFC. */
@Composable
internal fun DoneShortcutCard(rec: Rec, onHowTo: () -> Unit) {
    val action = RecordSpecs.kind(rec.kind)?.action ?: return
    var copied by remember(rec.id) { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("atajo-hecho")) {
        Text("Atajo o pegatina NFC", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Hint("Un botón en la pantalla de inicio o una pegatina NFC (en la maceta, el pastillero, la caldera…) que apunta «$action» con un toque. " +
            "AllThis te pide confirmarlo y puedes deshacerlo; si ya estaba hecho hoy, no lo repite.")
        SubtleButton("Crear atajo para esto", {
            Clipboard.copy(DoneLinks.liveContainerLink(rec.id))
            copied = "Enlace copiado (para AllThis dentro de LiveContainer). Pégalo en la acción «Abrir URLs» de Atajos."
        }, Modifier.testTag("crear-atajo-hecho"), icon = AllThisIcons.Link)
        SubtleButton("Copiar el enlace allthis://", {
            Clipboard.copy(DoneLinks.link(rec.id))
            copied = "Copiado: ${DoneLinks.link(rec.id)} (sirve si AllThis está instalada como app normal)."
        }, Modifier.testTag("copiar-enlace-hecho"), icon = AllThisIcons.Copy)
        copied?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("atajo-hecho-copiado")) }
        Hint("Con LiveContainer, AllThis tiene que estar abierta en LiveContainer cuando uses el atajo. Si al usarlo solo se abre " +
            "LiveContainer y no aparece la pregunta de AllThis, no se ha apuntado nada.", Modifier.testTag("atajo-hecho-livecontainer"))
        SubtleButton("Cómo crear el atajo y la pegatina ›", onHowTo, Modifier.testTag("como-atajo-hecho"))
    }
}

/** Atajos de Apple › «Hecho hoy» con un botón o una pegatina NFC (los pasos). */
@Composable
internal fun NfcStickerCard(onCopied: (String) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth().testTag("atajo-nfc")) {
        Text("«Hecho hoy» con un botón o una pegatina NFC", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Hint("Para regar, tomar una pastilla, una rutina o el mantenimiento de la caldera. Primero copia el enlace en la ficha del registro (botón «Crear atajo para esto»).")
        listOf(
            "Botón en la pantalla de inicio: en Atajos pulsa «+», añade «Abrir URLs» y pega el enlace. Después, «Compartir» › «Añadir a pantalla de inicio».",
            "Pegatina NFC (cualquier etiqueta NTAG; no hace falta grabarla): en Atajos, crea un atajo › Automatización › «NFC» (en iOS 26 o anterior: pestaña «Automatización» › «+» › «NFC») › «Escanear» y acerca la pegatina. Ponle nombre (por ejemplo, «Maceta del salón»).",
            "Elige «Ejecutar inmediatamente» y añade al atajo «Abrir URLs» con el enlace copiado (en iOS 26 o anterior, antes pulsa «Nueva automatización en blanco»). Una pegatina por atajo: cada una abre su enlace.",
            "Al acercar el iPhone a la pegatina se abre AllThis y te pregunta: «¿Apuntar «Regada hoy» en «Monstera»?». Si ya estaba hecho hoy, no lo repite; y tienes «Deshacer».",
        ).forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
        Hint("Las automatizaciones NFC necesitan un iPhone XS o posterior. Con AllThis dentro de LiveContainer, usa el enlace «para LiveContainer» y ten AllThis abierta en LiveContainer. Si la sección está protegida, pedirá Face ID antes.")
        val example = DoneLinks.link("ID-DEL-REGISTRO")
        SelectionContainer { Text(example, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink) }
        Row { SubtleButton("Copiar ejemplo", { Clipboard.copy(example); onCopied("Copiado: $example (cambia ID-DEL-REGISTRO por el de la ficha).") }, icon = AllThisIcons.Copy) }
    }
}

/** Lo que ya se hizo con cada enlace `allthis://hecho` (por si se vuelve a esta pantalla: no se apunta dos veces). */
internal object DoneLinkStates {
    sealed interface State {
        data class Applied(val done: DoneLinks.Applied) : State {
            val before: Rec get() = done.before
        }
        /** [kept]: algo que tocó el apunte se cambió después en la ficha y se ha mantenido. */
        data class Undone(val kept: Boolean = false) : State
        data object Discarded : State
    }
    val states = MutableStateFlow<Map<Incoming.Done, State>>(emptyMap())
    fun put(item: Incoming.Done, s: State) { states.value = (if (states.value.size > 20) emptyMap() else states.value) + (item to s) }
}

/** `allthis://hecho?registro=…`: confirmación, apunte con «Deshacer», o el motivo si no se puede. */
@Composable
internal fun IncomingDoneScreen(item: Incoming.Done, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val data by store.data.collectAsState()
    val all by DoneLinkStates.states.collectAsState()
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Hecho hoy", onBack, icon = AllThisIcons.Check)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fun open(node: String?) { if (node != null) go(Screen.Records(node)) }
            when (val st = all[item]) {
                is DoneLinkStates.State.Applied -> {
                    val action = RecordSpecs.kind(st.before.kind)?.action ?: "Hecho hoy"
                    AllThisCard(Modifier.fillMaxWidth().testTag("hecho-apuntado")) {
                        Text("Apuntado: «$action»", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                        Text(st.before.title.ifBlank { "Sin nombre" }, color = AllThisColors.InkSoft)
                    }
                    PrimaryButton("Ver", { open(DoneLinks.nodeOf(data, item.recordId)) }, Modifier.fillMaxWidth().testTag("hecho-ver"))
                    SubtleButton("Deshacer", { DoneLinkStates.put(item, DoneLinkStates.State.Undone(DoneLinks.undo(store, st.done))) },
                        Modifier.testTag("hecho-deshacer"), icon = AllThisIcons.Undo)
                }
                is DoneLinkStates.State.Undone -> {
                    AllThisCard(Modifier.fillMaxWidth().testTag("hecho-deshecho")) {
                        Text("Deshecho: no queda nada apuntado hoy por este enlace.", color = AllThisColors.Ink)
                        if (st.kept) Hint("La fecha o los datos que cambiaste después en la ficha se han mantenido.",
                            Modifier.testTag("hecho-deshecho-mantenido"))
                    }
                    SubtleButton("Volver", onBack)
                }
                DoneLinkStates.State.Discarded -> {
                    AllThisCard(Modifier.fillMaxWidth().testTag("hecho-descartado")) { Text("No se ha apuntado nada.", color = AllThisColors.Ink) }
                    SubtleButton("Volver", onBack)
                }
                null -> when (val c = DoneLinks.check(data, item.recordId)) {
                    is DoneLinks.Check.Missing -> {
                        AllThisCard(Modifier.fillMaxWidth().testTag("hecho-no-valido")) { Text(c.reason, color = AllThisColors.Ink) }
                        SubtleButton("Cómo crear el atajo ›", { go(Screen.Shortcuts) })
                    }
                    is DoneLinks.Check.AlreadyToday -> {
                        AllThisCard(Modifier.fillMaxWidth().testTag("hecho-ya-estaba")) {
                            Text("Ya estaba apuntado hoy", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                            Text("«${c.rec.title.ifBlank { "Sin nombre" }}» ya tiene «${c.action}» de hoy: no se repite.", color = AllThisColors.InkSoft)
                        }
                        PrimaryButton("Ver", { open(c.nodeId) }, Modifier.fillMaxWidth().testTag("hecho-ver"))
                        SubtleButton("Volver", onBack)
                    }
                    is DoneLinks.Check.Ready -> {
                        AllThisCard(Modifier.fillMaxWidth().testTag("hecho-confirmacion")) {
                            Text("¿Apuntar «${c.action}» en «${c.rec.title.ifBlank { "Sin nombre" }}»?", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                            if (item.note.isNotBlank()) Text("Nota del atajo: ${item.note}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                            Hint("Llegó desde un atajo o una pegatina NFC. No se apunta nada hasta que lo confirmes.")
                        }
                        PrimaryButton(c.action, {
                            val done = DoneLinks.apply(store, item.recordId)
                            if (done != null) DoneLinkStates.put(item, DoneLinkStates.State.Applied(done))
                        }, Modifier.fillMaxWidth().testTag("hecho-confirmar"), icon = AllThisIcons.Check)
                        SubtleButton("Descartar", { DoneLinkStates.put(item, DoneLinkStates.State.Discarded) }, Modifier.testTag("hecho-descartar"))
                    }
                }
            }
        }
    }
}
