package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CharClass
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CyberFileKind
import com.allthis.ios.data.CyberReport
import com.allthis.ios.data.FileHasher
import com.allthis.ios.data.Finding
import com.allthis.ios.data.Generated
import com.allthis.ios.data.HashMatch
import com.allthis.ios.data.MagicBytes
import com.allthis.ios.data.PasswordGenerator
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Severity
import com.allthis.ios.data.UrlInspector
import com.allthis.ios.data.UrlReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class CyberTab(val label: String) { PASSWORDS("Contraseñas"), URL("URL y QR"), FILE("Archivo"), NET("Red"), HISTORY("Informes") }

/** Resultado del análisis de un archivo elegido (no se conoce su nombre: iOS no lo da aquí). */
private data class FileResult(val size: Long, val kind: CyberFileKind, val sha256: String, val sha512: String = "")

/** Compara con la huella pegada: SHA-256 (64) o SHA-512 (128 caracteres). */
private fun compareAny(r: FileResult, expected: String): Pair<String, HashMatch> =
    if (FileHasher.normalize(expected).length == 128 && r.sha512.isNotEmpty()) "SHA-512" to FileHasher.compare(r.sha512, expected)
    else "SHA-256" to FileHasher.compare(r.sha256, expected)

@Composable
private fun CyberSwitch(text: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, tag: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        SubtleButton("−", { onChange((value - 1).coerceIn(range)) }, Modifier.testTag("$tag-menos"))
        Text("$value", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag(tag))
        SubtleButton("+", { onChange((value + 1).coerceIn(range)) }, Modifier.testTag("$tag-mas"))
    }
}

private fun severityColor(s: Severity): Color = when (s) {
    Severity.HIGH -> AllThisColors.Danger
    Severity.MEDIUM -> AllThisColors.Peach
    Severity.LOW -> AllThisColors.Yellow
    Severity.INFO -> AllThisColors.InkSoft
}

@Composable
private fun Field(label: String, value: String, tag: String? = null) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
    SelectionContainer {
        Text(value, color = AllThisColors.Ink, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)
    }
}

/**
 * CyberLab en el iPhone: generador de contraseñas, inspector de URL y QR sin abrirlos, y huella y tipo real de un
 * archivo. Todo se hace en el teléfono; nada se guarda ni se envía.
 */
@Composable
fun CyberLabScreen(store: com.allthis.ios.data.Store? = null, onBack: () -> Unit) {
    var tab by remember { mutableStateOf(CyberTab.PASSWORDS) }
    val reports = store?.data?.collectAsState()?.value?.cyberReports.orEmpty()
    var msg by remember { mutableStateOf<String?>(null) }

    // Contraseñas
    val generator = remember { PasswordGenerator() }
    var phrase by remember { mutableStateOf(false) }
    var length by remember { mutableStateOf(20) }
    var classes by remember { mutableStateOf(CharClass.entries.toSet()) }
    var avoidAmbiguous by remember { mutableStateOf(true) }
    var words by remember { mutableStateOf(5) }
    var capitalize by remember { mutableStateOf(false) }
    var addNumber by remember { mutableStateOf(true) }
    var generated by remember { mutableStateOf<Generated?>(null) }
    var check by remember { mutableStateOf("") }

    // URL
    var url by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<UrlReport?>(null) }

    // Archivo
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<FileResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var expected by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf("") }

    fun gotQr(text: String?, err: String?) {
        if (text != null) { url = text; report = UrlInspector.inspect(text); msg = null } else msg = err
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("CyberLab", onBack, icon = AllThisIcons.Vault)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("cyberlab-lista")) {
            item { ChoiceChips(CyberTab.entries.toList(), tab, { it.label }, { tab = it; msg = null }, Modifier.testTag("pestanas")) }
            msg?.let { m -> item { Text(m, color = AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-cyberlab")) } }
            when (tab) {
                CyberTab.PASSWORDS -> passwordItems(
                    phrase, { phrase = it; generated = null },
                    length, { length = it }, classes, { classes = it }, avoidAmbiguous, { avoidAmbiguous = it },
                    words, { words = it }, capitalize, { capitalize = it }, addNumber, { addNumber = it },
                    generated,
                    onGenerate = {
                        generated = if (phrase) generator.passphrase(words, "-", capitalize, addNumber)
                        else generator.password(length, classes, avoidAmbiguous)
                        msg = null
                    },
                    onCopy = { Clipboard.copy(it); msg = "Copiada al portapapeles" },
                    check, { check = it },
                )
                CyberTab.URL -> urlItems(
                    url, { url = it; report = null },
                    report,
                    onInspect = { if (url.isNotBlank()) { report = UrlInspector.inspect(url); msg = null } },
                    onScan = { QrDevice.scan(::gotQr) },
                    onPhoto = { QrDevice.fromPhoto(::gotQr) },
                    onShare = { r -> BackupFiles.shareText(CyberReport.plain("Inspección de URL", r.asciiHost ?: r.host ?: r.input.take(80), UrlInspector.findings(r), listOf("La URL no se abrió: solo se analizó el texto."))) },
                )
                CyberTab.FILE -> fileItems(
                    file, busy, expected, { expected = it }, fileName, { fileName = it },
                    onPick = {
                        if (!busy) BackupFiles.pickBytes { bytes ->
                            if (bytes == null) { msg = "No se eligió ningún archivo."; return@pickBytes }
                            busy = true; msg = null; file = null
                            scope.launch {
                                val r = withContext(Dispatchers.Default) { FileResult(bytes.size.toLong(), MagicBytes.detect(bytes), FileHasher.sha256Hex(bytes), com.allthis.ios.data.Digests.sha512(bytes)) }
                                file = r; busy = false
                            }
                        }
                    },
                    onCopy = { Clipboard.copy(it); msg = "Huella copiada" },
                    onShare = { r -> BackupFiles.shareText(CyberReport.plain("Archivo: huella y tipo real", "Archivo de ${MagicBytes.size(r.size)}", fileFindings(r, expected, fileName), listOf("SHA-256: ${r.sha256}", "SHA-512: ${r.sha512}"))) },
                    onSave = store?.let { st -> { r: FileResult -> com.allthis.ios.data.CyberHistory.add(st, "Archivo: huella y tipo real", "Archivo de ${MagicBytes.size(r.size)}", fileFindings(r, expected, fileName), listOf("SHA-256: ${r.sha256}", "SHA-512: ${r.sha512}")); msg = "Informe guardado en este iPhone." } },
                )
                CyberTab.NET -> item { CyberNetPanel(store) { msg = it } }
                CyberTab.HISTORY -> item { CyberHistoryPanel(store, reports) }
            }
            item {
                Text(
                    "En iPhone no se pueden escanear rangos de red ni inspeccionar apps: iOS no lo permite a las apps. En «Red» se comprueba tu conexión y UN equipo tuyo de la red local.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("nota-ios"),
                )
            }
        }
    }
}

private fun LazyListScope.passwordItems(
    phrase: Boolean, onPhrase: (Boolean) -> Unit,
    length: Int, onLength: (Int) -> Unit,
    classes: Set<CharClass>, onClasses: (Set<CharClass>) -> Unit,
    avoidAmbiguous: Boolean, onAvoid: (Boolean) -> Unit,
    words: Int, onWords: (Int) -> Unit,
    capitalize: Boolean, onCapitalize: (Boolean) -> Unit,
    addNumber: Boolean, onAddNumber: (Boolean) -> Unit,
    generated: Generated?,
    onGenerate: () -> Unit,
    onCopy: (String) -> Unit,
    check: String, onCheck: (String) -> Unit,
) {
    item { ChoiceChips(listOf(false, true), phrase, { if (it) "Frase de palabras" else "Contraseña" }, onPhrase) }
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            if (!phrase) {
                Stepper("Longitud", length, 8..128, "longitud", onLength)
                CharClass.entries.forEach { c ->
                    CyberSwitch(c.label.replaceFirstChar { it.uppercase() }, c in classes, "clase-${c.name.lowercase()}") { on ->
                        val next = if (on) classes + c else classes - c
                        if (next.isNotEmpty()) onClasses(next)
                    }
                }
                CyberSwitch("Evitar caracteres que se confunden (l, I, O, 0, 1)", avoidAmbiguous, "evitar-ambiguos", onAvoid)
            } else {
                Stepper("Palabras", words, 3..12, "palabras", onWords)
                CyberSwitch("Mayúscula inicial", capitalize, "mayuscula", onCapitalize)
                CyberSwitch("Añadir un número", addNumber, "numero", onAddNumber)
            }
        }
    }
    item { PrimaryButton("Generar", onGenerate, Modifier.fillMaxWidth().testTag("generar"), icon = AllThisIcons.Key) }
    generated?.let { g ->
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(g.value, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = AllThisColors.Ink, modifier = Modifier.testTag("contrasena"))
                }
                val s = PasswordGenerator.strength(g.entropyBits)
                Text("${g.entropyBits.roundToInt()} bits de entropía · ${s.label}", color = AllThisColors.InkSoft, modifier = Modifier.testTag("entropia"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Copiar", { onCopy(g.value) }, Modifier.testTag("copiar-contrasena"), icon = AllThisIcons.Copy)
                    SubtleButton("Otra", onGenerate, icon = AllThisIcons.Refresh)
                }
            }
        }
    }
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Comprobar una contraseña", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
            AllThisTextField(check, onCheck, "Contraseña", Modifier.fillMaxWidth().testTag("comprobar"))
            if (check.isNotEmpty()) {
                val bits = PasswordGenerator.estimate(check)
                Text("Unos ${bits.roundToInt()} bits · ${PasswordGenerator.strength(bits).label}", color = AllThisColors.Ink, modifier = Modifier.testTag("estimacion"))
            }
            Text("Estimación orientativa. No se guarda ni se envía.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
    }
}

private fun LazyListScope.urlItems(
    url: String, onUrl: (String) -> Unit,
    report: UrlReport?,
    onInspect: () -> Unit,
    onScan: () -> Unit,
    onPhoto: () -> Unit,
    onShare: (UrlReport) -> Unit,
) {
    item { AllThisTextField(url, onUrl, "URL o texto de un QR", Modifier.fillMaxWidth().testTag("url"), singleLine = false, minLines = 2) }
    item { PrimaryButton("Inspeccionar", onInspect, Modifier.fillMaxWidth().testTag("inspeccionar"), icon = AllThisIcons.Search) }
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton("Escanear un QR", onScan, Modifier.testTag("escanear-qr"), icon = AllThisIcons.Qr)
            SubtleButton("QR de una foto", onPhoto, Modifier.testTag("qr-foto"))
        }
    }
    report?.let { r ->
        item {
            AllThisCard(Modifier.fillMaxWidth().testTag("informe-url")) {
                Text("Riesgo máximo: ${r.maxSeverity.label}", style = MaterialTheme.typography.titleMedium, color = severityColor(r.maxSeverity), modifier = Modifier.testTag("riesgo-url"))
                r.unicodeHost?.let { Field("Servidor", it) } ?: r.host?.let { Field("Servidor", it) }
                r.asciiHost?.takeIf { it != r.unicodeHost }?.let { Field("Forma real", it, "forma-real") }
                r.registeredDomain?.let { Field("Dominio registrado", it, "dominio-registrado") }
                r.port?.let { Field("Puerto", "$it") }
                if (r.warnings.isEmpty()) Text("Sin avisos. Aun así, ábrela solo si confías en quien te la envió.", color = AllThisColors.Ink)
                SubtleButton("Compartir informe", { onShare(r) }, Modifier.testTag("compartir-url"), icon = AllThisIcons.Share)
            }
        }
        r.warnings.sortedByDescending { it.severity.rank }.forEachIndexed { i, w ->
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("aviso-$i")) {
                    Text("${w.severity.label} · ${w.title}", fontWeight = FontWeight.SemiBold, color = severityColor(w.severity))
                    Text(w.detail, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    item {
        Text("AllThis no abre la URL ni consulta Internet: solo analiza el texto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}

private fun fileFindings(r: FileResult, expected: String, fileName: String): List<Finding> {
    val out = ArrayList<Finding>()
    out += Finding("Tipo real: ${r.kind.label}", "Detectado por los primeros bytes del archivo, sin fiarse del nombre.", if (r.kind.risky) Severity.MEDIUM else Severity.INFO, confirmed = true)
    if (r.kind.risky) out += Finding("Es un programa o un script", "No se puede ejecutar en el iPhone, pero no lo pases a un ordenador si no confías en su origen.", Severity.MEDIUM, confirmed = true)
    if (fileName.isNotBlank() && MagicBytes.extensionMismatch(fileName.trim(), r.kind))
        out += Finding("La extensión no coincide con el contenido", "El nombre termina en «.${fileName.trim().substringAfterLast('.', "").lowercase()}» pero el contenido es: ${r.kind.label}.", Severity.HIGH, confirmed = true)
    if (expected.isNotBlank()) {
        val (algo, m) = compareAny(r, expected)
        when (m) {
            HashMatch.MATCH -> out += Finding("La huella $algo coincide", "El archivo es idéntico al publicado.", Severity.INFO, confirmed = true)
            HashMatch.MISMATCH -> out += Finding("La huella $algo NO coincide", "El archivo no es el publicado: puede estar dañado o modificado.", Severity.HIGH, confirmed = true)
            HashMatch.INVALID -> Unit
        }
    }
    return out
}

private fun LazyListScope.fileItems(
    file: FileResult?,
    busy: Boolean,
    expected: String, onExpected: (String) -> Unit,
    fileName: String, onFileName: (String) -> Unit,
    onPick: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (FileResult) -> Unit,
    onSave: ((FileResult) -> Unit)? = null,
) {
    item { PrimaryButton(if (busy) "Calculando…" else "Elegir archivo", onPick, Modifier.fillMaxWidth().testTag("elegir-archivo"), icon = AllThisIcons.Attach) }
    file?.let { r ->
        item {
            AllThisCard(Modifier.fillMaxWidth().testTag("resultado-archivo")) {
                Field("Tipo real", r.kind.label, "tipo-real")
                if (r.kind.risky) Text("Es un programa o un script: no lo abras en un ordenador si no confías en su origen.", color = AllThisColors.Danger, modifier = Modifier.testTag("aviso-ejecutable"))
                Field("Tamaño", MagicBytes.size(r.size), "tamano")
                Field("SHA-256", r.sha256, "huella")
                if (r.sha512.isNotEmpty()) Field("SHA-512", r.sha512, "huella-512")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Copiar SHA-256", { onCopy(r.sha256) }, icon = AllThisIcons.Copy)
                    if (r.sha512.isNotEmpty()) SubtleButton("Copiar SHA-512", { onCopy(r.sha512) }, Modifier.testTag("copiar-512"), icon = AllThisIcons.Copy)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Compartir informe", { onShare(r) }, Modifier.testTag("compartir-archivo"), icon = AllThisIcons.Share)
                    if (onSave != null) SubtleButton("Guardar informe", { onSave(r) }, Modifier.testTag("guardar-archivo"), icon = AllThisIcons.History)
                }
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                AllThisTextField(expected, onExpected, "Huella publicada (SHA-256 o SHA-512, opcional)", Modifier.fillMaxWidth().testTag("huella-esperada"))
                if (expected.isNotBlank()) {
                    val (algo, m) = compareAny(r, expected)
                    val (text, color) = when (m) {
                        HashMatch.MATCH -> "Coincide ($algo): el archivo es idéntico al publicado." to AllThisColors.SageDark
                        HashMatch.MISMATCH -> "No coincide ($algo): el archivo no es el publicado (dañado o modificado)." to AllThisColors.Danger
                        HashMatch.INVALID -> (FileHasher.guessAlgo(expected)?.takeIf { it != "SHA-256" && it != "SHA-512" }?.let { "Parece una huella $it; aquí se calculan SHA-256 y SHA-512." }
                            ?: "No parece una huella SHA-256 (64 caracteres) ni SHA-512 (128).") to AllThisColors.InkSoft
                    }
                    Text(text, color = color, modifier = Modifier.testTag("comparacion"))
                }
                AllThisTextField(fileName, onFileName, "Nombre del archivo (opcional)", Modifier.fillMaxWidth().testTag("nombre-archivo"))
                if (fileName.isNotBlank()) {
                    val mismatch = MagicBytes.extensionMismatch(fileName.trim(), r.kind)
                    Text(
                        if (mismatch) "La extensión no coincide con el contenido real (${r.kind.label}). Posible engaño." else "La extensión es coherente con el contenido.",
                        color = if (mismatch) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.testTag("extension"),
                    )
                }
            }
        }
    }
    item {
        Text("El archivo se lee en el teléfono y no se envía a ningún sitio. iOS no da aquí su nombre: si quieres comprobar la extensión, escríbelo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}
