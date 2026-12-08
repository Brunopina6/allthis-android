package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.EmptyState
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.QrCode
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.QrItem
import com.allthis.ios.data.QrPayload
import com.allthis.ios.data.Store

/** Dibujo del QR con su margen blanco (se lee también con el tema oscuro). */
@Composable
fun QrImage(m: Array<BooleanArray>, modifier: Modifier = Modifier) {
    Box(modifier.background(Color.White).padding(14.dp).semantics { contentDescription = "Código QR" }) {
        Canvas(Modifier.size(240.dp)) {
            val cell = size.width / m.size
            for (y in m.indices) for (x in m.indices) if (m[y][x]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

@Composable
fun QrGenScreen(store: Store, onBack: () -> Unit, initial: String? = null) {
    val types = listOf("Web", "Texto", "Wi-Fi", "Contacto", "Correo", "Teléfono", "SMS", "Evento")
    var type by remember { mutableStateOf(if (initial != null) "Texto" else "Web") }
    var a by remember { mutableStateOf(initial.orEmpty()) }
    var b by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var hidden by remember { mutableStateOf(false) }
    var day by remember { mutableStateOf<String?>(Format.today().toString()) }
    var saved by remember { mutableStateOf(false) }
    val text = when (type) {
        "Web" -> if (a.isBlank()) "" else QrPayload.web(a)
        "Texto" -> a
        "Wi-Fi" -> if (a.isBlank()) "" else QrPayload.wifi(a, b, "WPA", hidden)
        "Contacto" -> if (a.isBlank()) "" else QrPayload.contact(a, b, c)
        "Correo" -> if (a.isBlank()) "" else QrPayload.email(a, b, c)
        "Teléfono" -> if (a.isBlank()) "" else QrPayload.phone(a)
        "SMS" -> if (a.isBlank()) "" else QrPayload.sms(a, b)
        else -> if (a.isBlank() || day == null) "" else QrPayload.event(a, day!!, b)
    }
    val matrix = remember(text) { if (text.isBlank()) null else QrCode.encode(text) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Generar QR", onBack, icon = nodeStyle("tools.qrgen").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChoiceChips(types, type, { it }, { type = it; a = ""; b = ""; c = ""; saved = false }) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = when (type) {
                        "Web" -> listOf("Dirección web"); "Texto" -> listOf("Texto")
                        "Wi-Fi" -> listOf("Nombre de la red", "Contraseña (vacía si es abierta)")
                        "Contacto" -> listOf("Nombre", "Teléfono", "Correo")
                        "Correo" -> listOf("Para", "Asunto", "Mensaje"); "Teléfono" -> listOf("Número")
                        "SMS" -> listOf("Número", "Mensaje"); else -> listOf("Título", "Lugar")
                    }
                    labels.forEachIndexed { i, l ->
                        val v = when (i) { 0 -> a; 1 -> b; else -> c }
                        AllThisTextField(v, { s -> saved = false; when (i) { 0 -> a = s; 1 -> b = s; else -> c = s } }, l, Modifier.fillMaxWidth().testTag("qr-campo-$i"),
                            singleLine = !(type == "Texto" || l == "Mensaje"), minLines = if (type == "Texto") 3 else 1, password = l.startsWith("Contraseña"))
                    }
                    if (type == "Wi-Fi") Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Red oculta", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        Switch(hidden, { hidden = it }, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent))
                    }
                    if (type == "Evento") DateField("Día", day, { day = it })
                }
            }
            item {
                if (matrix != null) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    QrImage(matrix, Modifier.testTag("qr"))
                    Spacer(Modifier.height(10.dp))
                    Row {
                        SubtleButton("Compartir imagen", { QrDevice.shareImage(matrix, "QR-${Format.today()}.png") }, icon = AllThisIcons.Share)
                        SubtleButton(if (saved) "Guardado" else "Guardar en el historial", { store.addQr(text, "creado"); saved = true }, Modifier.testTag("guardar-qr"))
                    }
                } else if (text.isNotBlank()) Text("Demasiado texto para un QR.", color = AllThisColors.Danger)
                else Text("Rellena los datos y el código aparece aquí.", color = AllThisColors.InkSoft)
            }
        }
    }
}

@Composable
fun QrReadScreen(data: AppData, store: Store, onBack: () -> Unit) {
    var current by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var asQr by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("Historial") }
    fun got(text: String?, err: String?) {
        if (text != null) { current = text; msg = null; asQr = false; if (data.qrHistory) store.addQr(text, "leído") } else msg = err
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Leer códigos", onBack, icon = nodeStyle("tools.qr").icon)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                PrimaryButton("Escanear con la cámara", { QrDevice.scan(::got) }, Modifier.fillMaxWidth().testTag("escanear"))
                SubtleButton("Leer desde una foto", { QrDevice.fromPhoto(::got) }, Modifier.fillMaxWidth().testTag("desde-foto"))
            }
            msg?.let { item { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("mensaje-qr")) } }
            current?.let { t ->
                item { QrPreview(t, asQr, { asQr = !asQr }) }
            }
            item { ChoiceChips(listOf("Historial", "Favoritos"), filter, { it }, { filter = it }) }
            val list = data.qr.filter { filter == "Historial" || it.favorite }
            if (list.isEmpty()) item { EmptyState(AllThisIcons.Search, if (filter == "Historial") "Sin códigos todavía" else "Sin favoritos", "Lo que leas o crees aparece aquí. Nada se abre sin que lo pidas.") }
            items(list, key = { it.id }) { q -> QrRow(q, { current = q.text; asQr = false }, { store.toggleQrFav(q.id) }, { store.deleteQr(q.id) }) }
        }
    }
}

@Composable
private fun QrPreview(t: String, asQr: Boolean, toggle: () -> Unit) {
    val p = remember(t) { QrPayload.parse(t) }
    var showSecret by remember(t) { mutableStateOf(false) }
    AllThisCard(Modifier.fillMaxWidth().testTag("vista-qr")) {
        Text(p.kind, style = MaterialTheme.typography.labelLarge, color = ThemeState.current.accent)
        Text(p.title, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        p.details.forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodySmall, color = if (k == "Aviso") AllThisColors.Danger else AllThisColors.InkSoft) }
        p.secret?.let { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Contraseña: " + if (showSecret) s else "••••••••", color = AllThisColors.Ink, modifier = Modifier.weight(1f).testTag("clave-wifi"))
                SubtleButton(if (showSecret) "Ocultar" else "Mostrar", { showSecret = !showSecret })
            }
        }
        Row {
            p.url?.let { u -> SubtleButton("Abrir", { Links.open(u) }, Modifier.testTag("abrir-qr")) }
            SubtleButton("Copiar", { Clipboard.copy(p.secret ?: t) }, Modifier.testTag("copiar-qr"))
            SubtleButton(if (asQr) "Ocultar QR" else "Ver como QR", toggle)
        }
        if (asQr) QrCode.encode(t)?.let { m -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { QrImage(m) } }
    }
}

@Composable
private fun QrRow(q: QrItem, open: () -> Unit, fav: () -> Unit, delete: () -> Unit) {
    val p = remember(q.text) { QrPayload.parse(q.text) }
    AllThisCard(Modifier.fillMaxWidth().testTag("codigo"), onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.title, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${p.kind} · ${q.origin} · ${Format.date(Format.dayOf(q.at))}", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
            IconButton(fav) { Icon(if (q.favorite) AllThisIcons.Check else AllThisIcons.Add, if (q.favorite) "Quitar de favoritos" else "Añadir a favoritos", tint = AllThisColors.SageDark) }
            IconButton(delete) { Icon(AllThisIcons.Delete, "Borrar del historial", tint = AllThisColors.InkSoft) }
        }
    }
}
