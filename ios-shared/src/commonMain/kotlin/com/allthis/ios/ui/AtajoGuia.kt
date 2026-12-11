package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.FileIo
import com.allthis.ios.res.Res
import com.allthis.ios.res.guia_atajo_00
import com.allthis.ios.res.guia_atajo_01
import com.allthis.ios.res.guia_atajo_02
import com.allthis.ios.res.guia_atajo_03
import com.allthis.ios.res.guia_atajo_04
import com.allthis.ios.res.guia_atajo_05
import com.allthis.ios.res.guia_atajo_06
import com.allthis.ios.res.guia_atajo_07
import com.allthis.ios.res.guia_atajo_08
import com.allthis.ios.res.guia_atajo_09
import com.allthis.ios.res.guia_atajo_10
import com.allthis.ios.res.guia_atajo_11
import com.allthis.ios.res.guia_atajo_12
import com.allthis.ios.res.guia_atajo_13
import com.allthis.ios.res.guia_atajo_14
import com.allthis.ios.res.guia_atajo_15
import com.allthis.ios.res.guia_atajo_16
import com.allthis.ios.res.guia_atajo_17
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.painterResource

// Finanzas › Captura automática de gastos › «Guía paso a paso (con capturas)» (11-dic, petición del propietario).
// Es la guía de docs/guia-atajo-gastos (guia.html y su PDF) dentro de la app: el atajo «AllThis · Gasto con Apple Pay»
// con la automatización «Cartera» y el buzón de Recordatorios. Las capturas son del iPhone del propietario (recuadros rojos).
// Todo va dentro de la app (composeResources): no se descarga nada.

/** Un paso de la guía: [escribir] es el texto exacto que hay que teclear (se puede copiar). */
internal class GuiaPaso(
    val num: Int,
    val titulo: String,
    val lineas: List<String>,
    val capturas: List<DrawableResource>,
    val escribir: String? = null,
    val ojo: String? = null,
    val bien: String? = null,
)

/** Una parte de la guía. [formato]: cómo debe quedar el título (parte 3); [cierre]: aviso final de la parte. */
internal class GuiaParte(
    val clave: String,
    val titulo: String,
    val pasos: List<GuiaPaso>,
    val nota: String? = null,
    val formato: String? = null,
    val cierre: String? = null,
)

/** Texto de la guía (sacado de docs/guia-atajo-gastos/guia.html, con palabras sencillas). */
internal object AtajoGuia {
    /** El PDF de la guía dentro de la app (composeResources/files). */
    const val pdfRuta = "files/guia_atajo_gastos.pdf"
    const val pdfNombre = "Guia-atajo-gastos-AllThis.pdf"
    const val nombreAtajo = "AllThis · Gasto con Apple Pay"
    private const val lista = "AllThis · Gastos"

    val intro = "Cada vez que pagues acercando el iPhone (Apple Pay), el gasto aparecerá solo en AllThis › Finanzas con su importe y el comercio. " +
        "Se hace una sola vez y se tarda unos 10 minutos. Necesitas un iPhone con iOS 27."
    val antes = listOf(
        "En cada captura, el recuadro rojo marca dónde tienes que tocar. Toca una captura para verla en grande.",
        "Si arriba te sale el botón «Añadir el atajo», úsalo: añade el atajo ya hecho y puedes saltar directamente al paso 13.",
    )

    val partes: List<GuiaParte> by lazy {
        listOf(
            GuiaParte("preparar", "Paso 0 · Preparar AllThis", listOf(
                GuiaPaso(0, "Crear la lista de gastos", listOf(
                    "Abre AllThis.",
                    "Entra en Finanzas y luego en «Gastos, ingresos y presupuestos».",
                    "Arriba hay una fila de enlaces azules. Pulsa «Captura automática de gastos ›» (es esta misma pantalla).",
                    "En la tarjeta «Buzón de Recordatorios», pulsa «Preparar» y acepta el permiso de Recordatorios.",
                ), listOf(Res.drawable.guia_atajo_15),
                    bien = "Esto crea en Recordatorios una lista llamada «$lista». Ahí dejará el atajo cada pago, y AllThis lo recogerá."),
            )),
            GuiaParte("parte1", "Parte 1 · Crear el atajo y decirle «cuando pague»", listOf(
                GuiaPaso(1, "Atajo nuevo con su nombre", listOf(
                    "Abre la app Atajos (el icono de cuadrados de colores).",
                    "Pulsa «+» arriba a la derecha.",
                    "Arriba, toca el nombre y cámbialo por el que ves aquí debajo.",
                    "Abajo sale una lista. Pulsa el botón «Automatización».",
                ), listOf(Res.drawable.guia_atajo_00), escribir = nombreAtajo),
                GuiaPaso(2, "Buscar «Cartera»", listOf(
                    "En el buscador escribe Cartera.",
                    "En el apartado «Automatización» pulsa «Cartera»: la que dice «Cuando toque una tarjeta o un pase…».",
                ), listOf(Res.drawable.guia_atajo_01), ojo = "Pulsa la fila, no la «i» de la derecha."),
                GuiaPaso(3, "Añadir", listOf(
                    "Sale una ventanita que dice «Ejecuta este atajo automáticamente al usar la tarjeta indicada».",
                    "Pulsa el botón azul «+ Añadir».",
                ), listOf(Res.drawable.guia_atajo_02)),
                GuiaPaso(4, "Abrir las opciones", listOf(
                    "Arriba queda «Al usar Cualquier tarjeta»: vale para todas tus tarjetas, déjalo así.",
                    "Pulsa la flechita azul en un círculo que hay a su derecha.",
                ), listOf(Res.drawable.guia_atajo_03)),
                GuiaPaso(5, "Comprobar que está así", listOf(
                    "Categorías: Cualquier categoría.",
                    "Comercios: Cualquier comercio.",
                    "Automatización: encendido (verde).",
                    "Notificaciones: apagado (gris).",
                ), listOf(Res.drawable.guia_atajo_04),
                    bien = "Normalmente ya viene así. Si no, toca los interruptores hasta que quede igual que en la captura."),
            )),
            GuiaParte("parte2", "Parte 2 · Qué hace el atajo: apuntar el pago", listOf(
                GuiaPaso(6, "Añadir «Nuevo recordatorio»", listOf(
                    "Abajo, en «Buscar», escribe recordatorio.",
                    "Pulsa «Nuevo recordatorio» (el de la app Recordatorios).",
                ), listOf(Res.drawable.guia_atajo_05)),
                GuiaPaso(7, "Elegir la lista «$lista»", listOf(
                    "Ahora pone «Añadir Recordatorio a Recordatorios con Ningún aviso».",
                    "Pulsa la palabra azul «Recordatorios» (la de la segunda línea).",
                    "Elige la lista «$lista».",
                ), listOf(Res.drawable.guia_atajo_06, Res.drawable.guia_atajo_07),
                    ojo = "¿No sale esa lista? Te falta el paso 0 («Preparar» en AllThis). Hazlo y vuelve: el atajo se queda guardado."),
            )),
            GuiaParte("parte3", "Parte 3 · El título: importe y comercio", listOf(
                GuiaPaso(8, "Escribir el principio", listOf(
                    "Pulsa la palabra clarita «Recordatorio» (justo después de «Añadir»).",
                    "Escribe exactamente lo que ves aquí debajo (acaba en raya).",
                    "Sin cerrar el teclado, pulsa «Seleccionar variable» (encima del teclado, a la izquierda).",
                ), listOf(Res.drawable.guia_atajo_08), escribir = "AT|gasto|"),
                GuiaPaso(9, "Elegir la pastilla «Transacción»", listOf(
                    "La pantalla cambia y salen pastillas azules entre los bloques.",
                    "Pulsa la pastilla «Transacción», la que está debajo del bloque «Al usar».",
                ), listOf(Res.drawable.guia_atajo_10),
                    ojo = "No pulses las palabras azules de dentro de los bloques (como «Cualquier tarjeta»): esas abren otras opciones. Si te pasa, pulsa ✓ sin cambiar nada y vuelve a intentarlo."),
                GuiaPaso(10, "Convertirla en «Importe»", listOf(
                    "Se ha metido una pastilla en el título. Púlsala.",
                    "Si arriba pone «Tipo», elige Transacción.",
                    "En la lista de abajo elige «Importe».",
                    "Pulsa «Volver».",
                ), listOf(Res.drawable.guia_atajo_09)),
                GuiaPaso(11, "Añadir el comercio", listOf(
                    "Con el cursor al final del título, escribe otra raya: |",
                    "Pulsa otra vez «Seleccionar variable» y la pastilla «Transacción» de debajo de «Al usar» (como en el paso 9).",
                    "Pulsa la pastilla nueva que aparece en el título y elige «Comercio». Pulsa «Volver».",
                ), listOf(Res.drawable.guia_atajo_11), escribir = "|",
                    ojo = "Pulsa la pastilla nueva, no la del importe. Si sin querer el importe se convierte en comercio, pulsa esa pastilla y vuelve a elegir «Importe»."),
                GuiaPaso(12, "Comprobar el resultado", listOf(
                    "El bloque tiene que quedar así: «Añadir AT|gasto| Importe | Comercio a $lista».",
                ), listOf(Res.drawable.guia_atajo_12),
                    bien = "Arriba habrá aparecido un bloque «Recibir Apps y 18 más…». Lo pone el iPhone solo: no lo toques."),
            ), nota = "Es la parte más delicada. Al final, el título del recordatorio tiene que quedar así:",
                formato = "AT|gasto| [Importe] | [Comercio]"),
            GuiaParte("parte4", "Parte 4 · Que funcione con el iPhone bloqueado", listOf(
                GuiaPaso(13, "Abrir Privacidad", listOf(
                    "Abajo del todo, pulsa el botón ⓘ (el del centro).",
                    "Pulsa «Privacidad».",
                ), listOf(Res.drawable.guia_atajo_13)),
                GuiaPaso(14, "Dos interruptores en verde", listOf(
                    "«Permitir ejecución con el dispositivo bloqueado»: encendido.",
                    "«Recordatorios»: encendido.",
                    "Después pulsa ‹ (arriba a la izquierda), el ✓ azul y otra vez ‹ para salir.",
                ), listOf(Res.drawable.guia_atajo_14), bien = "¡Ya está el atajo! Desde ahora trabaja solo."),
            )),
            GuiaParte("parte5", "Parte 5 · Comprobar que funciona", listOf(
                GuiaPaso(15, "Prueba rápida en AllThis", listOf(
                    "En esta misma pantalla (Captura automática de gastos), baja hasta «Probar» y pulsa el botón.",
                    "Debajo te dirá que la prueba ha ido por Recordatorios y se ha guardado. Es un gasto de 0,01 € que se quita solo: no queda nada en Finanzas.",
                ), listOf(Res.drawable.guia_atajo_16)),
                GuiaPaso(16, "Prueba con un gasto inventado (opcional)", listOf(
                    "Abre Recordatorios › lista «$lista».",
                    "Crea un recordatorio con el título exacto que ves aquí debajo.",
                    "Abre AllThis › Finanzas: aparece un gasto de 1,50 € en «Prueba».",
                    "Bórralo después en Finanzas.",
                ), listOf(Res.drawable.guia_atajo_17), escribir = "AT|gasto|1,50|Prueba"),
            ), cierre = "La prueba de verdad: paga algo con Apple Pay acercando el iPhone. Si el iPhone te pregunta algo sobre el atajo o Recordatorios, pulsa «Permitir siempre». " +
                "Abre AllThis: el gasto estará en Finanzas, y en Finanzas › Estadísticas verás los gráficos (por categoría, dónde más gastas, por día y mes a mes)."),
        )
    }

    /** Explicación de la parte 3 que va debajo del formato. */
    val formatoAyuda = "Lo de los corchetes no se escribe: son «pastillas» azules que pone el iPhone con los datos de cada pago. La raya vertical | está en el teclado, en 123 › #+=."

    /** «Si algo no va»: problema y qué hacer. */
    val problemas = listOf(
        "No sale la lista «$lista»" to "Haz el paso 0 («Preparar» en AllThis) y vuelve al atajo.",
        "El importe se ha cambiado por el comercio" to "Pulsa esa pastilla, elige «Importe» y repite el paso 11 pulsando la pastilla nueva.",
        "En el historial de AllThis pone «Vacío»" to "Pasa si el atajo se ejecuta sin un pago real (por ejemplo, al pulsar ▶). Es normal: AllThis lo descarta.",
        "He pagado y no aparece" to "Abre AllThis (lee la lista al abrirse). Comprueba los pasos 5 y 14. Solo salta con pagos acercando el iPhone, no con compras por internet.",
        "La categoría no es la buena" to "Cámbiala a mano en el gasto: AllThis se acuerda de ese comercio para las próximas veces.",
        "Quiero que me avise de cada gasto" to "Activa los avisos en AllThis › Ajustes › Avisos y el interruptor «Gasto anotado» en Captura automática de gastos.",
    )

    val privacidad = "Todo se queda en tu iPhone. El atajo solo escribe el importe y el comercio en tu lista de Recordatorios, y AllThis los lee de ahí. Nada se envía a ningún servidor."

    val pasos: List<GuiaPaso> get() = partes.flatMap { it.pasos }
}

/** Tarjeta plegable con la guía del atajo de gastos (cerrada al principio). */
@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun AtajoGuiaDesplegable(modifier: Modifier = Modifier) {
    var abierta by remember { mutableStateOf(false) }
    // Partes plegadas por la persona (al abrir la guía se ven todas).
    var plegadas by remember { mutableStateOf(emptySet<String>()) }
    var problemasAbiertos by remember { mutableStateOf(true) }
    var grande by remember { mutableStateOf<Pair<DrawableResource, String>?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AllThisCard(modifier.fillMaxWidth().testTag("guia-atajo")) {
        Cabecera("Guía paso a paso (con capturas)", abierta, { abierta = !abierta }, "guia-atajo-abrir",
            subtitulo = "Los 17 pasos para crear la automatización que apunta tus pagos, con capturas de un iPhone.")
        if (abierta) Column(Modifier.padding(top = 8.dp).testTag("guia-atajo-contenido"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Caja(AtajoGuia.intro, AllThisColors.SageContainer)
            Caja(AtajoGuia.antes.joinToString("\n") { "• $it" }, AllThisColors.BlueContainer)
            PrimaryButton("Abrir la guía en PDF", {
                msg = null
                scope.launch {
                    val bytes = runCatching { Res.readBytes(AtajoGuia.pdfRuta) }.getOrNull()
                    if (bytes == null || bytes.isEmpty()) msg = "No se pudo abrir la guía en PDF."
                    else FileIo.previewBytes(bytes, AtajoGuia.pdfNombre)
                }
            }, Modifier.fillMaxWidth().testTag("guia-atajo-pdf"), icon = AllThisIcons.Pdf)
            Suave("Se abre en la vista previa del iPhone: desde ahí puedes compartirla, imprimirla o guardarla en Archivos.")
            msg?.let { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("guia-atajo-pdf-error")) }
            AtajoGuia.partes.forEach { parte ->
                val open = parte.clave !in plegadas
                Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("guia-parte-${parte.clave}")) {
                    Cabecera(parte.titulo, open, { plegadas = if (open) plegadas + parte.clave else plegadas - parte.clave }, "guia-parte-${parte.clave}-abrir")
                    if (open) Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (parte.nota != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AllThisColors.BlueContainer).padding(12.dp)) {
                            Text(parte.nota, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
                            parte.formato?.let {
                                Text(it, color = AllThisColors.Ink, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 6.dp).testTag("guia-formato"))
                            }
                            Text(AtajoGuia.formatoAyuda, color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
                        }
                        parte.pasos.forEach { p -> Paso(p) { res, desc -> grande = res to desc } }
                        parte.cierre?.let { Caja(it, AllThisColors.SageContainer, Modifier.testTag("guia-cierre-${parte.clave}")) }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("guia-problemas")) {
                Cabecera("Si algo no va", problemasAbiertos, { problemasAbiertos = !problemasAbiertos }, "guia-problemas-abrir")
                if (problemasAbiertos) Column(Modifier.padding(top = 4.dp).testTag("guia-problemas-lista")) {
                    AtajoGuia.problemas.forEach { (problema, solucion) ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(problema, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                            Text(solucion, color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Caja("Privacidad: ${AtajoGuia.privacidad}", AllThisColors.BlueContainer)
            SubtleButton("Plegar la guía", { abierta = false }, Modifier.align(Alignment.CenterHorizontally).testTag("guia-atajo-plegar"), icon = Icons.Outlined.KeyboardArrowUp)
        }
    }
    grande?.let { (res, desc) -> CapturaGrande(res, desc) { grande = null } }
}

/** Fila que pliega o despliega: título, subtítulo opcional y flecha. */
@Composable
private fun Cabecera(titulo: String, abierta: Boolean, onToggle: () -> Unit, tag: String, subtitulo: String? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = if (abierta) "Plegar" else "Desplegar", onClick = onToggle)
            .semantics { stateDescription = if (abierta) "Abierta" else "Plegada" }
            .padding(vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.semantics { heading() })
            subtitulo?.let { Suave(it, Modifier.padding(top = 2.dp)) }
        }
        Icon(if (abierta) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.SageDark, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun Suave(t: String, modifier: Modifier = Modifier) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)

/** Recuadro de color (como las cajas de la guía en PDF). */
@Composable
private fun Caja(t: String, fondo: Color, modifier: Modifier = Modifier) =
    Text(t, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(fondo).padding(12.dp))

@Composable
private fun Paso(p: GuiaPaso, onAmpliar: (DrawableResource, String) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("guia-paso-${p.num}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(AllThisColors.Sage), contentAlignment = Alignment.Center) {
                Text("${p.num}", color = AllThisColors.OnAccent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.width(10.dp))
            Text(p.titulo, color = AllThisColors.Ink, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
        }
        p.lineas.forEachIndexed { i, l ->
            Text("${i + 1}. $l", color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
        }
        p.escribir?.let { texto ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AllThisColors.SurfaceSubtle).border(1.dp, AllThisColors.Outline, RoundedCornerShape(12.dp))
                .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(texto, color = AllThisColors.Ink, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).testTag("guia-paso-${p.num}-escribir"))
                SubtleButton("Copiar", { Clipboard.copy(texto) }, Modifier.testTag("guia-paso-${p.num}-copiar"), icon = AllThisIcons.Copy)
            }
        }
        p.ojo?.let {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AllThisColors.PeachContainer).padding(12.dp).testTag("guia-ojo-${p.num}")) {
                Icon(AllThisIcons.Warning, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Ojo: $it", color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
            }
        }
        p.bien?.let { Caja(it, AllThisColors.SageContainer) }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            val ancho = if (p.capturas.size > 1) 150.dp else 220.dp
            p.capturas.forEachIndexed { i, res ->
                val desc = "Captura del paso ${p.num}" + if (p.capturas.size > 1) " (${i + 1} de ${p.capturas.size})" else ""
                val forma = RoundedCornerShape(14.dp)
                Image(painterResource(res), desc,
                    Modifier.width(ancho).aspectRatio(600f / 1233f).clip(forma).border(1.dp, AllThisColors.Outline, forma)
                        .clickable(role = Role.Image, onClickLabel = "Ver en grande") { onAmpliar(res, desc) }
                        .testTag("guia-paso-${p.num}-captura-$i"),
                    contentScale = ContentScale.Fit)
            }
        }
    }
}

/** Captura a pantalla completa (se puede ampliar con dos dedos) con botón de cerrar. */
@Composable
private fun CapturaGrande(res: DrawableResource, desc: String, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        var escala by remember { mutableFloatStateOf(1f) }
        var desplazamiento by remember { mutableStateOf(Offset.Zero) }
        val gesto = rememberTransformableState { zoom, pan, _ ->
            escala = (escala * zoom).coerceIn(1f, 4f)
            desplazamiento = if (escala == 1f) Offset.Zero else desplazamiento + pan
        }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("guia-captura-grande")) {
            Image(painterResource(res), desc,
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp).transformable(gesto)
                    .graphicsLayer { scaleX = escala; scaleY = escala; translationX = desplazamiento.x; translationY = desplazamiento.y },
                contentScale = ContentScale.Fit)
            IconButton(onClose, Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).testTag("guia-captura-cerrar")) {
                Icon(AllThisIcons.Close, "Cerrar", tint = Color.White)
            }
        }
    }
}
