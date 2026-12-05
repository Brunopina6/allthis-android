package com.allthis.feature.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.DateTimeRow
import com.allthis.core.designsystem.component.FormSection
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.TimePill
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.scan.ContactInfo
import com.allthis.core.scan.EventInfo
import com.allthis.core.scan.QrEncoder
import com.allthis.core.scan.QrKind
import com.allthis.core.scan.QrPayload
import com.allthis.core.scan.WifiInfo
import com.allthis.core.scan.WifiSecurity
import java.time.LocalDate
import java.time.LocalTime

internal enum class GenType(val label: String, val kind: QrKind) {
    WEB("Web", QrKind.URL), WIFI("Wi-Fi", QrKind.WIFI), TEXT("Texto", QrKind.TEXT), CONTACT("Contacto", QrKind.CONTACT),
    EMAIL("Correo", QrKind.EMAIL), PHONE("Teléfono", QrKind.PHONE), SMS("SMS", QrKind.SMS), EVENT("Evento", QrKind.EVENT),
}

/** NODE-QRG · Crear códigos QR en el móvil, sin conexión. El usuario decide si se guardan y con quién los comparte. */
@Composable
fun QrGenScreen(onBack: () -> Unit, vm: ToolsViewModel = viewModel { ToolsViewModel() }) {
    val context = LocalContext.current
    val message by vm.message.collectAsStateWithLifecycle()
    var type by rememberSaveable { mutableStateOf(GenType.WEB) }
    // Campos (se guardan al girar la pantalla).
    var text by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var ssid by rememberSaveable { mutableStateOf("") }
    var pass by rememberSaveable { mutableStateOf("") }
    var security by rememberSaveable { mutableStateOf(WifiSecurity.WPA) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var org by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf("") }
    var day by remember { mutableStateOf(LocalDate.now().plusDays(1)) }
    var start by remember { mutableStateOf(LocalTime.of(10, 0)) }
    var end by remember { mutableStateOf(LocalTime.of(11, 0)) }
    var allDay by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val payload: String? = when (type) {
        GenType.TEXT -> QrPayload.text(text)
        GenType.WEB -> QrPayload.url(url)
        GenType.WIFI -> QrPayload.wifi(WifiInfo(ssid.trim(), pass, security, hidden))
        GenType.CONTACT -> QrPayload.contact(ContactInfo(name, phone, email, org))
        GenType.EMAIL -> QrPayload.email(email, subject, body)
        GenType.PHONE -> QrPayload.phone(phone)
        GenType.SMS -> QrPayload.sms(phone, body)
        GenType.EVENT -> QrPayload.event(EventInfo(title, day.atTime(if (allDay) LocalTime.MIDNIGHT else start), if (allDay) null else day.atTime(end), place, allDay))
    }
    val matrix = payload?.let { QrEncoder.encode(it) }
    val hint: String? = when {
        payload == null -> when (type) {
            GenType.WEB -> if (url.isBlank()) null else "Escribe una dirección web (por ejemplo, example.org). Solo se admiten enlaces http y https."
            GenType.WIFI -> if (ssid.isBlank()) null else if (security != WifiSecurity.NONE && pass.isEmpty()) "Falta la contraseña de la red." else null
            GenType.EMAIL -> if (email.isBlank()) null else "Revisa la dirección de correo."
            GenType.PHONE, GenType.SMS -> if (phone.isBlank()) null else "Revisa el número de teléfono."
            GenType.EVENT -> if (title.isBlank()) null else "La hora de fin no puede ser anterior a la de inicio."
            else -> null
        }
        matrix == null -> "Hay demasiado texto para un código QR que se pueda leer bien (máximo ${QrEncoder.MAX_CHARS} caracteres)."
        else -> null
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Crear código QR", onBack, icon = AllThisIcons.QrCreate)
        MessagePill(vm.message, message)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ChoiceChips(GenType.entries.toList(), type, { it.label }, { type = it })
            FormSection("Contenido") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (type) {
                        GenType.TEXT -> AllThisTextField(text, { text = it }, "Texto", singleLine = false, minLines = 3)
                        GenType.WEB -> AllThisTextField(url, { url = it }, "Dirección web", leading = AllThisIcons.Link, placeholder = "example.org")
                        GenType.WIFI -> {
                            AllThisTextField(ssid, { ssid = it }, "Nombre de la red (SSID)", leading = AllThisIcons.Wifi)
                            ChoiceChips(WifiSecurity.entries.toList(), security, { it.label }, { security = it })
                            if (security != WifiSecurity.NONE) AllThisTextField(pass, { pass = it }, "Contraseña", password = true, leading = AllThisIcons.Key)
                            SwitchRow("Red oculta", hidden, { hidden = it })
                        }
                        GenType.CONTACT -> {
                            AllThisTextField(name, { name = it }, "Nombre")
                            AllThisTextField(phone, { phone = it }, "Teléfono", leading = AllThisIcons.Phone)
                            AllThisTextField(email, { email = it }, "Correo", leading = AllThisIcons.Mail)
                            AllThisTextField(org, { org = it }, "Empresa (opcional)")
                        }
                        GenType.EMAIL -> {
                            AllThisTextField(email, { email = it }, "Para", leading = AllThisIcons.Mail)
                            AllThisTextField(subject, { subject = it }, "Asunto (opcional)")
                            AllThisTextField(body, { body = it }, "Mensaje (opcional)", singleLine = false, minLines = 2)
                        }
                        GenType.PHONE -> AllThisTextField(phone, { phone = it }, "Número de teléfono", leading = AllThisIcons.Phone)
                        GenType.SMS -> {
                            AllThisTextField(phone, { phone = it }, "Número de teléfono", leading = AllThisIcons.Sms)
                            AllThisTextField(body, { body = it }, "Mensaje (opcional)", singleLine = false, minLines = 2)
                        }
                        GenType.EVENT -> {
                            AllThisTextField(title, { title = it }, "Título")
                            SwitchRow("Todo el día", allDay, { allDay = it })
                            DateTimeRow(day, if (allDay) null else start, { day = it }, if (allDay) null else { t -> start = t })
                            if (!allDay) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Termina a las", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                                TimePill(end.hour * 60 + end.minute, { m -> end = LocalTime.of(m / 60, m % 60) }, title = "Hora de fin")
                            }
                            AllThisTextField(place, { place = it }, "Lugar (opcional)", leading = AllThisIcons.Place)
                        }
                    }
                    hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger) }
                }
            }
            if (matrix != null && payload != null) {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                        QrImage(matrix, Modifier.widthIn(max = 300.dp).fillMaxWidth(), "Vista previa del código QR")
                        Text(if (type == GenType.WIFI && security != WifiSecurity.NONE) "Quien lo escanee podrá conectarse a «${ssid.trim()}» sin escribir la contraseña."
                            else "Pruébalo con la cámara de otro móvil antes de imprimirlo.",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        PrimaryButton("Compartir imagen", { if (!ToolActions.shareQrImage(context, payload, "Compartir código QR")) vm.message.value = "No se pudo crear la imagen" }, Modifier.fillMaxWidth(), icon = AllThisIcons.Share)
                        Row { SubtleButton("Guardar en mi historial", { saving = true }, icon = AllThisIcons.Star) }
                    }
                }
            }
            NoteCard("El código se crea en el móvil, sin conexión. Si contiene una contraseña, cualquiera que lo vea podrá leerla: compártelo solo con quien quieras.")
        }
    }

    if (saving && payload != null) {
        var label by remember { mutableStateOf(when (type) { GenType.WIFI -> "Wi-Fi ${ssid.trim()}"; GenType.CONTACT -> name.trim(); GenType.EVENT -> title.trim(); else -> "" }) }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("Guardar en el historial") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AllThisTextField(label, { label = it.take(60) }, "Nombre (opcional)")
                    if (type == GenType.WIFI && security != WifiSecurity.NONE)
                        Text("La contraseña se guarda en este móvil, dentro de AllThis, y se muestra oculta.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
            },
            confirmButton = { TextButton({ vm.saveCreated(payload, type.kind.name, label); saving = false }) { Text("Guardar") } },
            dismissButton = { TextButton({ saving = false }) { Text("Cancelar") } },
        )
    }
}
