package com.allthis.feature.dashboard

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.allthis.core.common.modules.HomeTile
import com.allthis.core.common.time.DateText
import com.allthis.core.data.model.TaskItem
import com.allthis.core.designsystem.component.AllThisBrand
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.HomeLayout
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.time.format.TextStyle as DateStyle

internal val Es: Locale = Locale.forLanguageTag("es-ES")

/** Foto de perfil elegida por el usuario o, si no hay, sus iniciales (o el icono de perfil). */
@Composable
internal fun Avatar(path: String?, name: String, size: Dp, modifier: Modifier = Modifier) {
    val photo = path?.let(::File)?.takeIf { it.exists() }
    Box(
        modifier.size(size).shadow(4.dp, CircleShape, ambientColor = AllThisColors.Shadow, spotColor = AllThisColors.Shadow).clip(CircleShape)
            .background(AllThisColors.SageContainer).border(2.dp, AllThisColors.Surface, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            photo != null -> AsyncImage(model = photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            name.isNotBlank() -> Text(
                name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase(Es) },
                style = TextStyle(fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold), color = AllThisColors.SageDark,
            )
            else -> Icon(AllThisIcons.Profile, null, tint = AllThisColors.SageDark, modifier = Modifier.size(size * 0.55f))
        }
    }
}

/** Cabecera de los temas nuevos: marca, campana con aviso y foto de perfil. */
@Composable
internal fun ThemedHeader(theme: AppTheme, name: String, avatarPath: String?, hasAttention: Boolean, onBell: () -> Unit, onProfile: () -> Unit, onAdd: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (theme.layout == HomeLayout.SAGE) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage))), contentAlignment = Alignment.Center) {
                    Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("AllThis", style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp), color = AllThisColors.Heading,
                    modifier = Modifier.semantics { contentDescription = "AllThis" })
            }
        } else {
            AllThisBrand(AllThisColors.Sage, AllThisColors.AccentTop.copy(alpha = 0.75f), AllThisColors.Heading, Modifier.weight(1f))
        }
        onAdd?.let { add ->
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(AllThisColors.AccentTop, AllThisColors.Sage))).pressable(onClick = add)
                    .semantics { contentDescription = "Añadir"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(AllThisIcons.Add, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(4.dp))
        }
        Box(Modifier.size(48.dp).clip(CircleShape).pressable(onClick = onBell), contentAlignment = Alignment.Center) {
            Icon(if (hasAttention) AllThisIcons.BellActive else AllThisIcons.Bell, if (hasAttention) "Avisos pendientes" else "Avisos", tint = AllThisColors.Ink, modifier = Modifier.size(27.dp))
            if (hasAttention) Box(
                Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 11.dp).size(9.dp).clip(CircleShape).background(AllThisColors.Sage)
                    .border(1.5.dp, AllThisColors.Background, CircleShape),
            )
        }
        Spacer(Modifier.width(8.dp))
        Avatar(avatarPath, name, 50.dp, Modifier.clip(CircleShape).pressable(onClick = onProfile).semantics { contentDescription = "Perfil y ajustes"; role = Role.Button })
    }
}

@Composable
internal fun Greeting(theme: AppTheme, name: String, now: Long, today: LocalDate, zone: ZoneId) {
    val hello = if (name.isBlank()) when (DateText.local(now, zone).hour) { in 6..12 -> "Buenos días"; in 13..20 -> "Buenas tardes"; else -> "Buenas noches" }
        else "Hola, ${name.trim().substringBefore(' ')}"
    val sub = theme.tagline ?: "${today.dayOfWeek.getDisplayName(DateStyle.FULL, Es)}, ${today.dayOfMonth} de ${today.month.getDisplayName(DateStyle.FULL, Es)}".replaceFirstChar { it.titlecase(Es) }
    Column(Modifier.padding(start = 4.dp, top = 2.dp)) {
        Text(
            hello, style = if (theme.layout == HomeLayout.SAGE) TextStyle(fontSize = 31.sp, lineHeight = 37.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp) else TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp), color = AllThisColors.Heading,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
        )
        Text(sub, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp), color = if (AllThisColors.isDark) AllThisColors.InkSoft else AllThisColors.Ink.copy(alpha = 0.82f))
    }
}

/** Botón de dictado: abre el reconocimiento de voz del sistema y busca lo dicho. */
@Composable
internal fun rememberVoiceSearch(onText: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
    }
    return {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Di qué quieres buscar")
        try { launcher.launch(intent) } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Este móvil no tiene reconocimiento de voz", Toast.LENGTH_SHORT).show()
        }
    }
}

/** Buscador de cada tema. El botón de la derecha es real: dictado, lector QR o búsqueda con filtros. */
@Composable
internal fun ThemedSearch(theme: AppTheme, actions: DashboardActions) {
    val voice = rememberVoiceSearch(actions.searchFor)
    val shape = RoundedCornerShape(50)
    val dark = theme.isDark
    val base = Modifier.fillMaxWidth().height(58.dp)
    val styled = when (theme.layout) {
        HomeLayout.SAGE -> base.clip(shape).background(lerpC(AllThisColors.Background, AllThisColors.Ink, 0.05f))
        HomeLayout.AMETHYST, HomeLayout.NEON -> base.clip(shape).background(AllThisColors.Surface.copy(alpha = 0.85f))
            .border(1.2.dp, AllThisColors.Sage.copy(alpha = if (theme.layout == HomeLayout.NEON) 0.55f else 0.4f), shape)
        else -> base.shadow(8.dp, shape, ambientColor = AllThisColors.Shadow.copy(alpha = 0.25f), spotColor = AllThisColors.Shadow.copy(alpha = 0.3f))
            .clip(shape).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline.copy(alpha = 0.7f), shape)
    }
    Row(styled.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(58.dp).clip(shape).pressable(onClick = actions.openSearch)
                .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = "Buscar en AllThis" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AllThisIcons.Search, null, tint = AllThisColors.Ink, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(16.dp))
            Text(
                if (theme.layout == HomeLayout.SAGE) "Busca cualquier cosa" else "Buscar en AllThis", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                color = if (theme.layout == HomeLayout.TERRACOTTA) AllThisColors.SageDeep else if (dark) AllThisColors.InkSoft else AllThisColors.InkMuted,
            )
        }
        val trailing: Pair<ImageVector, Pair<String, () -> Unit>>? = when (theme.layout) {
            HomeLayout.SAGE, HomeLayout.NEON -> AllThisIcons.Mic to ("Buscar por voz" to voice)
            HomeLayout.EMERALD -> AllThisIcons.Tune to ("Buscar con filtros" to actions.openSearch)
            HomeLayout.BLUE -> AllThisIcons.Qr to ("Leer un código QR" to actions.openScan)
            else -> null
        }
        trailing?.let { (icon, d) ->
            if (theme.layout == HomeLayout.SAGE) Box(Modifier.width(1.dp).height(26.dp).background(AllThisColors.OutlineStrong))
            Box(
                Modifier.size(46.dp).clip(CircleShape).pressable(onClick = d.second).semantics { contentDescription = d.first; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = if (theme.layout == HomeLayout.EMERALD || theme.layout == HomeLayout.BLUE) AllThisColors.Ink else AllThisColors.Sage, modifier = Modifier.size(25.dp)) }
        }
    }
}


internal fun lerpC(a: Color, b: Color, f: Float) = androidx.compose.ui.graphics.lerp(a, b, f)

/** Tareas de hoy y atrasadas, primero las pendientes. */
internal fun agendaRows(tasks: List<TaskItem>, today: LocalDate, zone: ZoneId): Pair<List<TaskItem>, Set<Long>> {
    val todays = tasks.filter { t -> t.dueAt?.let { DateText.local(it, zone).toLocalDate() == today } == true }
    val overdue = tasks.filter { t -> !t.done && t.dueAt?.let { DateText.local(it, zone).toLocalDate().isBefore(today) } == true }
    val rows = (overdue + todays).distinctBy { it.id }.sortedWith(compareBy({ it.done }, { it.dueAt }))
    return rows to overdue.map { it.id }.toSet()
}

/** Hora de la fila de agenda: la hora, «Hoy» o «Atrasada». */
internal fun agendaTime(t: TaskItem, overdue: Boolean, zone: ZoneId): String {
    val due = t.dueAt
    return when {
        overdue -> "Atrasada"
        t.hasTime && due != null -> DateText.time(DateText.local(due, zone))
        else -> "Hoy"
    }
}

/** Icono orientativo según lo que dice la tarea (reunión, ir a un sitio, deporte…). */
internal fun agendaIcon(t: TaskItem): ImageVector {
    val s = t.title.lowercase(Es)
    return when {
        listOf("reuni", "videollam", "llamada", "meet", "zoom", "entrevista", "clase").any { it in s } -> AllThisIcons.Video
        listOf("llamar", "teléfono", "telefono").any { it in s } -> AllThisIcons.Phone
        listOf("gimnas", "gym", "entren", "correr", "yoga", "pádel", "padel", "natación", "deporte", "andar").any { it in s } -> AllThisIcons.Fitness
        listOf("medic", "pastilla", "médico", "medico", "dentista", "farmacia").any { it in s } -> AllThisIcons.Medication
        listOf("compra", "súper", "super", "mercado").any { it in s } -> AllThisIcons.Cart
        listOf("visita", "ir a", "recoger", "cita", "llevar", "viaje").any { it in s } -> AllThisIcons.Place
        listOf("pagar", "factura", "recibo", "banco").any { it in s } -> AllThisIcons.Wallet
        listOf("informe", "enviar", "correo", "email", "propuesta").any { it in s } -> AllThisIcons.Mail
        else -> AllThisIcons.Reminders
    }
}

/** Filas de módulos alternando tres y dos, como en las propuestas («3 + 2»). */
internal fun <T> threeTwo(items: List<T>): List<List<T>> {
    val out = mutableListOf<List<T>>()
    var i = 0
    var three = true
    while (i < items.size) {
        val n = if (three) 3 else 2
        out += items.subList(i, minOf(items.size, i + n))
        i += n; three = !three
    }
    return out
}

@Composable
internal fun SectionTitle(text: String, action: String?, onAction: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, size: Int = 20, actionColor: Color = AllThisColors.Sage) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(it, null, tint = if (AllThisColors.isDark) AllThisColors.Ink else AllThisColors.Sage, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp), color = AllThisColors.Ink, modifier = Modifier.weight(1f).semantics { heading() })
        if (action != null) Row(
            Modifier.clip(RoundedCornerShape(12.dp)).pressable(onClick = onAction).padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(action, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = actionColor)
            Spacer(Modifier.width(4.dp))
            Icon(AllThisIcons.Arrow, null, tint = actionColor, modifier = Modifier.size(18.dp))
        }
    }
}

/** Nombre corto del módulo para las baldosas. */
internal fun HomeTile.label(): String = tileLabel(this)

/**
 * Adorno de la cabecera de cada tema (cinta terracota, onda azul, resplandor en los oscuros). Se dibuja detrás de la
 * cabecera y se desplaza con ella; se desvanece antes del contenido para no quedar nunca detrás de texto.
 */
internal fun Modifier.themeDecor(layout: HomeLayout, accent: Color, top: Color, sidePad: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    val pad = sidePad.toPx()
    val w = size.width + pad * 2
    translate(left = -pad, top = -4.dp.toPx()) {
        when (layout) {
            HomeLayout.TERRACOTTA -> {
                val h = 250.dp.toPx()
                val band = Path().apply {
                    moveTo(w * 0.66f, h * 0.34f)
                    cubicTo(w * 0.76f, h * 0.18f, w * 0.89f, h * 0.22f, w, 0.02f * h)
                    lineTo(w, h)
                    cubicTo(w * 0.96f, h * 0.80f, w * 0.91f, h * 0.56f, w * 0.82f, h * 0.43f)
                    cubicTo(w * 0.76f, h * 0.36f, w * 0.71f, h * 0.34f, w * 0.66f, h * 0.34f)
                    close()
                }
                drawPath(band, Brush.verticalGradient(listOf(top.copy(alpha = 0.75f), accent.copy(alpha = 0.85f), accent.copy(alpha = 0.35f), accent.copy(alpha = 0f)), startY = 0f, endY = h))
                val fold = Path().apply {
                    moveTo(w * 0.70f, h * 0.35f)
                    cubicTo(w * 0.78f, h * 0.29f, w * 0.88f, h * 0.45f, w * 0.96f, h * 0.82f)
                }
                drawPath(fold, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0f)), startY = h * 0.3f, endY = h * 0.85f), style = Stroke(3.dp.toPx()))
            }
            HomeLayout.BLUE -> {
                val h = 230.dp.toPx()
                // Onda difuminada: un degradado radial sin bordes.
                val c = Offset(w * 0.98f, h * 0.30f)
                drawCircle(Brush.radialGradient(listOf(top.copy(alpha = 0.42f), accent.copy(alpha = 0.18f), accent.copy(alpha = 0f)), center = c, radius = w * 0.42f), radius = w * 0.42f, center = c)
            }
            HomeLayout.AMETHYST, HomeLayout.NEON -> drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.16f), Color.Transparent), center = Offset(w * 0.85f, 0f), radius = w * 0.7f),
                radius = w * 0.7f, center = Offset(w * 0.85f, 0f),
            )
            else -> Unit
        }
    }
}
