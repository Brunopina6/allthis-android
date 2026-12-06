package com.allthis.feature.tools

import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.scan.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class TranslateViewModel(app: Application) : AndroidViewModel(app) {
    val message = MutableStateFlow<String?>(null)
    val result = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow<String?>(null)
    val downloaded = MutableStateFlow<Set<String>?>(null)
    /** Idiomas que hay que descargar para la traducción pedida. */
    val missing = MutableStateFlow<List<String>>(emptyList())
    val detected = MutableStateFlow<String?>(null)

    init { refreshDownloaded() }

    fun refreshDownloaded() = viewModelScope.launch {
        downloaded.value = runCatching { TranslateEngine.downloaded() }.getOrElse { emptySet() }
    }

    fun translate(text: String, from: String, to: String) {
        if (text.isBlank()) { message.value = "Escribe o pega un texto"; return }
        viewModelScope.launch {
            busy.value = "Traduciendo…"; missing.value = emptyList()
            try {
                val src = if (from == TranslateEngine.AUTO) TranslateEngine.detect(text) ?: run {
                    message.value = "No se reconoce el idioma: elígelo arriba"; return@launch
                } else from
                detected.value = if (from == TranslateEngine.AUTO) src else null
                result.value = TranslateEngine.translate(text, src, to)
            } catch (e: MissingModels) {
                missing.value = e.languages; result.value = null
            } catch (e: Exception) {
                message.value = "No se pudo traducir"
            } finally { busy.value = null }
        }
    }

    fun download(codes: List<String>, wifiOnly: Boolean, after: () -> Unit) = viewModelScope.launch {
        busy.value = "Descargando ${codes.joinToString { TranslateEngine.name(it) }}…"
        try {
            codes.forEach { TranslateEngine.download(it, wifiOnly) }
            missing.value = emptyList(); refreshDownloaded()
            message.value = "Listo: ya puedes traducir sin conexión"; after()
        } catch (e: Exception) {
            message.value = if (wifiOnly) "No se pudo descargar. ¿Estás con Wi-Fi?" else "No se pudo descargar"
        } finally { busy.value = null }
    }

    fun delete(code: String) = viewModelScope.launch {
        runCatching { TranslateEngine.delete(code) }.onSuccess { message.value = "${TranslateEngine.name(code)} borrado del móvil" }
            .onFailure { message.value = "No se pudo borrar" }
        refreshDownloaded()
    }

    /** Lee el texto de una foto con el OCR local (el mismo de Documentos). */
    fun fromPhoto(uri: Uri, onText: (String) -> Unit) = viewModelScope.launch {
        busy.value = "Leyendo el texto de la foto…"
        val ctx = getApplication<Application>()
        val text = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(ctx.cacheDir, "translate-photo.jpg")
                try {
                    ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    OcrEngine(ctx).recognize(f, ctx.contentResolver.getType(uri) ?: "image/jpeg")
                } finally { f.delete() }
            }.getOrNull()
        }
        busy.value = null
        if (text.isNullOrBlank()) message.value = "No se ha encontrado texto en la foto" else onText(text.trim())
    }
}

/** A2 · Traductor sin conexión (ML Kit). */
@Composable
fun TranslateScreen(onBack: () -> Unit, vm: TranslateViewModel = viewModel()) {
    val context = LocalContext.current
    val msg by vm.message.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val downloaded by vm.downloaded.collectAsStateWithLifecycle()
    val missing by vm.missing.collectAsStateWithLifecycle()
    val detected by vm.detected.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(TranslateEngine.AUTO) }
    var to by rememberSaveable { mutableStateOf("es") }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var manage by rememberSaveable { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) vm.fromPhoto(u) { text = it; vm.result.value = null } }
    LaunchedEffect(text) { if (text.isBlank()) vm.result.value = null }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Traductor", onBack, icon = AllThisIcons.Translate)
        MessagePill(vm.message, msg)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LangButton(from, detected?.takeIf { from == TranslateEngine.AUTO }, Modifier.weight(1f)) { picking = "from" }
                IconAction(AllThisIcons.Swap, "Intercambiar idiomas", AllThisColors.SageDark) {
                    val f = if (from == TranslateEngine.AUTO) (detected ?: return@IconAction) else from
                    from = to; to = f
                    result?.let { r -> text = r; vm.result.value = null }
                }
                LangButton(to, null, Modifier.weight(1f)) { picking = "to" }
            }
            AllThisTextField(text, { text = it }, "Texto", singleLine = false, minLines = 4, placeholder = "Escribe, pega o lee el texto de una foto")
            Row(verticalAlignment = Alignment.CenterVertically) {
                SubtleButton("Desde una foto", { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = AllThisIcons.Image)
                Spacer(Modifier.weight(1f))
                PrimaryButton("Traducir", { vm.translate(text, from, to) }, enabled = busy == null && text.isNotBlank())
            }
            busy?.let { b ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AllThisColors.Sage)
                    Spacer(Modifier.width(10.dp)); Text(b, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
            }
            if (missing.isNotEmpty()) {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hay que descargar ${missing.joinToString(" y ") { TranslateEngine.name(it) }}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
                        Text("Unos 30 MB por idioma, una sola vez. Después se traduce sin Internet y el texto no sale del móvil.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SubtleButton("Ahora", { vm.download(missing, wifiOnly = false) { vm.translate(text, from, to) } })
                            Spacer(Modifier.weight(1f))
                            PrimaryButton("Con Wi-Fi", { vm.download(missing, wifiOnly = true) { vm.translate(text, from, to) } }, enabled = busy == null)
                        }
                    }
                }
            }
            result?.let { r ->
                AllThisCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(TranslateEngine.name(to), style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark)
                        SelectionContainer { Text(r, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.semantics { contentDescription = "Traducción" }) }
                        Row {
                            SubtleButton("Copiar", { ToolActions.copy(context, "Traducción", r); vm.message.value = "Traducción copiada" }, icon = AllThisIcons.Copy)
                            SubtleButton("Compartir", { ToolActions.shareText(context, r, "Compartir traducción") }, icon = AllThisIcons.Share)
                        }
                    }
                }
            }
            SubtleButton("Idiomas descargados", { manage = true; vm.refreshDownloaded() }, icon = AllThisIcons.Export)
            NoteCard("Traduce en el móvil con los modelos gratuitos de Google ML Kit. Solo la descarga de cada idioma usa Internet; tus textos y fotos no se envían a ningún sitio. La traducción es automática: revisa lo importante.")
        }
    }
    picking?.let { which ->
        LanguagePicker(includeAuto = which == "from", downloaded = downloaded.orEmpty(), onDismiss = { picking = null }) { c ->
            if (which == "from") from = c else to = c
            picking = null; vm.result.value = null; vm.missing.value = emptyList()
        }
    }
    if (manage) {
        AlertDialog(
            onDismissRequest = { manage = false },
            confirmButton = { SubtleButton("Cerrar", { manage = false }) },
            title = { Text("Idiomas en el móvil") },
            text = {
                val list = downloaded.orEmpty().sortedBy { TranslateEngine.name(it) }
                Column {
                    if (list.isEmpty()) Text("Aún no hay ninguno.", color = AllThisColors.InkSoft)
                    list.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(TranslateEngine.name(c), style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            // El inglés viene con la app y no se puede quitar.
                            if (c != "en") SubtleButton("Borrar", { vm.delete(c) }, color = AllThisColors.Peach)
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun LangButton(code: String, detected: String?, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(AllThisColors.SageContainer).pressable(onClick = onClick)
            .semantics { role = Role.Button; contentDescription = "Idioma: ${TranslateEngine.name(code)}. Cambiar" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(TranslateEngine.name(code), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.SageDeep, maxLines = 1)
        Text(detected?.let { "Detectado: ${TranslateEngine.name(it)}" } ?: if (code == TranslateEngine.AUTO) "Automático" else "Toca para cambiar",
            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = 1)
    }
}

@Composable
private fun LanguagePicker(includeAuto: Boolean, downloaded: Set<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val all = (if (includeAuto) listOf(TranslateEngine.AUTO) else emptyList()) + TranslateEngine.languages
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { SubtleButton("Cerrar", onDismiss) },
        title = { Text("Elige el idioma") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.height(420.dp)) {
                items(all, key = { it }) { c ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable { onPick(c) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(TranslateEngine.name(c), style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        if (c in downloaded) Text("Descargado", style = MaterialTheme.typography.labelSmall, color = AllThisColors.SageDark)
                    }
                }
            }
        },
    )
}
