package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.CaptureType
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Classify
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.HourMin
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.InboxTarget
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.Time
import com.allthis.ios.data.addQuickExpense
import com.allthis.ios.data.captureInbox
import com.allthis.ios.data.inboxSuggestion
import com.allthis.ios.data.inboxTo

/** Dictado para la bandeja: graba con la grabadora de AllThis y transcribe en el iPhone. El audio queda en la Grabadora. */
@Composable
internal fun DictateButton(store: Store, tag: String, onText: (String) -> Unit, onProblem: (String) -> Unit) {
    var path by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    SubtleButton(
        when { busy -> "Transcribiendo…"; path != null -> "Parar dictado"; else -> "Dictar" },
        {
            val p = path
            if (busy) return@SubtleButton
            if (p == null) {
                Device.requestMic { ok ->
                    if (!ok) { onProblem("Sin permiso de micrófono. Actívalo en Ajustes del iPhone."); return@requestMic }
                    val np = store.newFileName("Grabaciones", "m4a")
                    if (Device.startRecording(np)) path = np else onProblem("No se pudo empezar a grabar.")
                }
            } else {
                path = null
                val secs = Device.stopRecording()
                if (secs == null) { Device.delete(p); onProblem("La grabación salió vacía."); return@SubtleButton }
                busy = true
                Device.transcribe(p) { text, err ->
                    busy = false
                    store.addFile(StoredFile("", FileKind.VOICE, "Bandeja ${Format.date(Format.today().toString())} ${Time.hhmm(Store.now())}", p, Store.now(), seconds = secs, text = text.orEmpty()))
                    if (!text.isNullOrBlank()) onText(text.trim()) else onProblem((err ?: "No se entendió nada.") + " La grabación está en la Grabadora.")
                }
            }
        },
        Modifier.testTag(tag), color = if (path != null) AllThisColors.Danger else AllThisColors.SageDark, icon = AllThisIcons.Mic,
    )
}

/** Cabecera de la bandeja: apuntar escribiendo o dictando, y cómo mandar cosas desde Atajos. */
@Composable
fun InboxCaptureCard(store: Store, go: (Screen) -> Unit) {
    var text by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("bandeja-captura")) {
        AllThisTextField(text, { text = it.take(IncomingLinks.MAX_TEXT) }, "¿Qué tienes en la cabeza?", Modifier.fillMaxWidth().testTag("bandeja-texto"), singleLine = false, minLines = 2)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtleButton("Apuntar", {
                if (text.isNotBlank()) { store.captureInbox(text); text = ""; msg = "Apuntado en la bandeja." }
            }, Modifier.testTag("bandeja-apuntar"), icon = AllThisIcons.Add)
            DictateButton(store, "bandeja-dictar", { t -> text = (text.trim() + " " + t).trim(); msg = "Revisa el texto dictado y pulsa «Apuntar»." }) { msg = it }
            SubtleButton("Desde Atajos ›", { go(Screen.Shortcuts) }, Modifier.testTag("bandeja-atajos"), icon = AllThisIcons.Link)
        }
        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("bandeja-mensaje")) }
    }
}

/** En la ficha de un apunte: convertirlo en tarea, nota, cita o enlace (se marca como procesado, no se borra). */
@Composable
fun InboxConvertCard(r: Rec, store: Store) {
    val suggestion = remember(r.id, r.title, r.note) { inboxSuggestion(r, Format.nowLocal()) }
    var target by remember(r.id) {
        mutableStateOf(when (suggestion.type) { CaptureType.LINK -> InboxTarget.LINK; CaptureType.TASK -> InboxTarget.TASK; CaptureType.NOTE -> InboxTarget.NOTE })
    }
    var title by remember(r.id) { mutableStateOf(suggestion.title.lineSequence().first().ifBlank { r.title }) }
    var date by remember(r.id) { mutableStateOf(suggestion.due?.toString()) }
    var time by remember(r.id) { mutableStateOf(suggestion.time?.let(HourMin::text)) }
    var msg by remember(r.id) { mutableStateOf<String?>(null) }
    AllThisCard(Modifier.fillMaxWidth().testTag("bandeja-convertir")) {
        Text(if (r.done) "Ya procesado; puedes convertirlo otra vez" else "Convertir en…", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        ChoiceChips(InboxTarget.entries, target, { it.label }, { target = it }, Modifier.padding(top = 6.dp))
        AllThisTextField(title, { title = it.take(200) }, "Título", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("convertir-titulo"))
        if (target == InboxTarget.TASK || target == InboxTarget.EVENT) {
            DateField(if (target == InboxTarget.EVENT) "Día" else "Fecha (opcional)", date, { date = it }, Modifier.padding(top = 8.dp), allowClear = target == InboxTarget.TASK)
            TimeField("Hora (opcional)", time, { time = it }, Modifier.padding(top = 8.dp))
        }
        if (target == InboxTarget.LINK && suggestion.url == null) Hint("Este apunte no tiene ningún enlace (http:// o www.).")
        PrimaryButton("Convertir en ${target.label.lowercase()}", { msg = store.inboxTo(r.id, target, title, date, time) },
            Modifier.fillMaxWidth().padding(top = 8.dp).testTag("convertir"),
            enabled = title.isNotBlank() && (target != InboxTarget.EVENT || date != null) && (target != InboxTarget.LINK || suggestion.url != null))
        msg?.let { Text(it, color = AllThisColors.SageDeep, modifier = Modifier.testTag("convertir-mensaje")) }
    }
}

/** Vista previa de lo que llega por un enlace `allthis://`: nada se guarda hasta que la persona lo confirma. */
@Composable
fun IncomingScreen(item: Incoming, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    when (item) {
        is Incoming.Capture -> IncomingCapture(item, store, onBack)
        is Incoming.Expense -> QuickExpenseScreen(item, data, store, onBack)
        is Incoming.Invalid -> Column(Modifier.fillMaxSize()) {
            ScreenTopBar("Enlace de AllThis", onBack)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AllThisCard(Modifier.fillMaxWidth().testTag("enlace-no-valido")) { Text(item.reason, color = AllThisColors.Ink) }
                SubtleButton("Cómo crear el atajo ›", { go(Screen.Shortcuts) })
            }
        }
    }
}

@Composable
private fun IncomingCapture(item: Incoming.Capture, store: Store, onBack: () -> Unit) {
    var text by remember(item) { mutableStateOf(item.text) }
    var done by remember(item) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Apuntar en la bandeja", onBack, icon = AllThisIcons.Inbox)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint("Llegó desde otra app o un atajo. Revisa el texto antes de guardarlo.")
            AllThisTextField(text, { text = it.take(IncomingLinks.MAX_TEXT) }, "Texto", Modifier.fillMaxWidth().testTag("entrante-texto"), singleLine = false, minLines = 3)
            if (done == null) {
                PrimaryButton("Guardar en la bandeja", { store.captureInbox(text); done = "Guardado en «Vaciar mi mente». Desde allí lo conviertes en tarea, nota, cita o enlace." },
                    Modifier.fillMaxWidth().testTag("entrante-guardar"), enabled = text.isNotBlank())
                SubtleButton("Descartar", onBack, Modifier.testTag("entrante-descartar"))
            } else {
                AllThisCard(Modifier.fillMaxWidth().testTag("entrante-hecho")) { Text(done!!, color = AllThisColors.Ink) }
                SubtleButton("Volver", onBack)
            }
        }
    }
}

/** Gasto rápido (de `allthis://gasto` o a mano): vista previa con importe, comercio, categoría y fecha; se guarda solo al confirmar. */
@Composable
fun QuickExpenseScreen(item: Incoming.Expense?, data: AppData, store: Store, onBack: () -> Unit) {
    var amount by remember(item) { mutableStateOf(item?.cents?.let { Format.money(it).removeSuffix(" €") }.orEmpty()) }
    var merchant by remember(item) { mutableStateOf(item?.merchant.orEmpty()) }
    var note by remember(item) { mutableStateOf(item?.note.orEmpty()) }
    var date by remember(item) { mutableStateOf(item?.date ?: Format.today().toString()) }
    var category by remember(item) {
        mutableStateOf(item?.merchant?.takeIf { it.isNotBlank() }?.let { Classify.category(it, false, data.merchantRules) }?.takeIf { it in Categories.expense } ?: "Otros")
    }
    var done by remember(item) { mutableStateOf<String?>(null) }
    val cents = Format.parseMoney(amount)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Gasto rápido", onBack, icon = AllThisIcons.Wallet)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (item != null) Hint("Llegó desde un atajo. Revisa los datos: no se guarda nada hasta que pulses «Guardar gasto».")
            if (item != null && item.cents == null && item.rawAmount.isNotBlank()) Text("No se entiende el importe «${item.rawAmount}»: escríbelo.", color = AllThisColors.Danger, modifier = Modifier.testTag("gasto-importe-raro"))
            AllThisCard(Modifier.fillMaxWidth()) {
                AllThisTextField(amount, { amount = it }, "Importe (€)", Modifier.fillMaxWidth().testTag("gasto-importe"), number = true, isError = amount.isNotBlank() && cents == null)
                AllThisTextField(merchant, { merchant = it.take(IncomingLinks.MAX_MERCHANT) }, "Comercio", Modifier.fillMaxWidth().padding(top = 8.dp).testTag("gasto-comercio"))
                AllThisTextField(note, { note = it.take(IncomingLinks.MAX_NOTE) }, "Nota (opcional)", Modifier.fillMaxWidth().padding(top = 8.dp))
                DateField("Fecha", date, { if (it != null) date = it }, Modifier.padding(top = 8.dp))
                Text("Categoría", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
                ChoiceChips(Categories.expense, category, { it }, { category = it })
            }
            if (done == null) {
                PrimaryButton("Guardar gasto", {
                    store.addQuickExpense(cents!!, merchant, note, category, date)
                    done = "Guardado: ${Format.money(cents)} en $category."
                }, Modifier.fillMaxWidth().testTag("gasto-guardar"), enabled = cents != null && Format.parseDate(date) != null)
                if (item != null) SubtleButton("Descartar", onBack, Modifier.testTag("gasto-descartar"))
            } else {
                AllThisCard(Modifier.fillMaxWidth().testTag("gasto-hecho")) { Text(done!!, color = AllThisColors.Ink) }
                SubtleButton("Volver", onBack)
            }
        }
    }
}

/** Cómo mandar texto, enlaces y gastos a AllThis con Atajos de Apple. */
@Composable
fun ShortcutsScreen(onBack: () -> Unit) {
    var copied by remember { mutableStateOf<String?>(null) }
    val capture = "allthis://capturar?texto=Llamar%20al%20dentista"
    val expense = "allthis://gasto?importe=12,50&comercio=Panader%C3%ADa"
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Atajos de Apple", onBack, icon = AllThisIcons.Link)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-bandeja")) {
                Text("Apuntar en la bandeja desde cualquier sitio", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Steps(listOf(
                    "Abre la app Atajos y pulsa «+» para crear un atajo nuevo.",
                    "Añade la acción «Dictar texto» (o «Solicitar entrada» para escribir). Si quieres usarlo desde «Compartir» en Safari u otras apps, activa «Mostrar en la hoja para compartir» y usa la «Entrada del atajo».",
                    "Añade «Codificar URL» con ese texto.",
                    "Añade «URL» con: allthis://capturar?texto= y, justo detrás, la variable «Texto codificado».",
                    "Añade «Abrir URLs». Ponle un nombre como «Apuntar en AllThis»: también se puede lanzar con Siri.",
                ))
                Example(capture) { Clipboard.copy(it); copied = "Copiado: $it" }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-gasto")) {
                Text("Gasto rápido al pagar con Apple Pay", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Steps(listOf(
                    "En Atajos, pestaña «Automatización» › «+» › «Transacción» (iOS 17 o posterior). Elige tus tarjetas de Wallet y «Ejecutar inmediatamente».",
                    "Añade «Codificar URL» con el «Importe» y otra con el «Comercio» de la transacción.",
                    "Añade «URL» con: allthis://gasto?importe=[importe codificado]&comercio=[comercio codificado].",
                    "Añade «Abrir URLs». Al pagar, AllThis enseña el gasto y solo lo guarda si pulsas «Guardar gasto».",
                ))
                Hint("Ojo: solo funciona con los pagos con Apple Pay de las tarjetas que elijas. No detecta los pagos con la tarjeta física, las domiciliaciones ni las transferencias.")
                Example(expense) { Clipboard.copy(it); copied = "Copiado: $it" }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("atajo-livecontainer")) {
                Text("Si AllThis está dentro de LiveContainer", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                Hint("iOS solo conoce los enlaces de las apps instaladas de verdad, así que allthis:// no abre nada mientras AllThis vive dentro de LiveContainer. LiveContainer sí reenvía a la app que tiene abierta los enlaces livecontainer://open-url?url= seguidos del enlace de AllThis en Base64: en el atajo, añade «Codificar en Base64» con el enlace allthis:// y abre livecontainer://open-url?url=[resultado]. Ten AllThis abierta en LiveContainer al lanzar el atajo.")
                Example(IncomingLinks.viaLiveContainer(capture)) { Clipboard.copy(it); copied = "Copiado el enlace para LiveContainer." }
            }
            copied?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.SageDeep, modifier = Modifier.testTag("atajo-copiado")) }
        }
    }
}

@Composable
private fun Steps(steps: List<String>) {
    steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
}

@Composable
private fun Example(link: String, copy: (String) -> Unit) {
    Text("Ejemplo:", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
    SelectionContainer { Text(link, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink) }
    Row { SubtleButton("Copiar", { copy(link) }, icon = AllThisIcons.Copy) }
}
