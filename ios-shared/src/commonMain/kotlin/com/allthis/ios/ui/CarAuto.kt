package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.Screen
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CarDrop
import com.allthis.ios.data.CarEvent
import com.allthis.ios.data.CarEventKind
import com.allthis.ios.data.CarLog
import com.allthis.ios.data.CarOutcome
import com.allthis.ios.data.CarResult
import com.allthis.ios.data.CarVia
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.LatLon
import com.allthis.ios.data.Location
import com.allthis.ios.data.RemindersText
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.Trips
import com.allthis.ios.data.applyCarEvent
import com.allthis.ios.data.setCarAutoParking
import com.allthis.ios.data.setCarAutoTrips
import kotlinx.coroutines.flow.MutableStateFlow

// Garaje › «Aparcar y trayectos automáticos» (10-dic, plan 3.5). La lógica está en data/CarLog.kt; aquí solo se enseña y se llama.

@Composable
private fun CarTitle(t: String, modifier: Modifier = Modifier) =
    Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = modifier.semantics { heading() })

@Composable
private fun CarSoft(t: String, modifier: Modifier = Modifier) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)

private fun carHost(): HostInfo = runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN)

/** Garaje › «Aparcar y trayectos automáticos»: estado, buzón, acción, asistente, enlaces de respaldo, historial y diagnóstico. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CarAutoScreen(store: Store, onBack: () -> Unit, go: (Screen) -> Unit) {
    val data by store.data.collectAsState()
    val status by Inboxes.status.collectAsState()
    val drop by CarLog.lastDrop.collectAsState()
    val info = remember { carHost() }
    val lc = info.mode == InstallMode.LIVECONTAINER
    // La acción solo se da por disponible si la app trae Metadata.appintents y este nombra EventoCocheIntent (se mira al ejecutarse,
    // no se da por hecho: la carpeta la genera también la acción de gastos).
    val metadata = remember { "acciones" in InstallModes.built && runCatching { CarDrop.actionMetadata() }.getOrDefault(false) }
    val action = info.mode == InstallMode.DIRECT && metadata
    var msg by remember { mutableStateOf<String?>(null) }
    var consent by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(CarLog.GUIDE_CARPLAY) }
    val prepared = CarLog.INBOX_KEY in data.reminderListIds
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Aparcar y trayectos automáticos", onBack, icon = AllThisIcons.Car)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("coche-pantalla"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // ── Estado ──
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-estado")) {
                CarTitle("Estado")
                Text(InstallModes.headline(info), color = AllThisColors.Ink, modifier = Modifier.testTag("coche-modo"))
                CarSoft(when {
                    lc -> "Dentro de LiveContainer, una automatización de Atajos deja cada evento del coche en la lista «${CarLog.LIST_NAME}» de Recordatorios y AllThis lo aplica al abrirla o al volver a ella, con la hora en que pasó."
                    action -> "Instalada directamente: la acción «${CarLog.ACTION_NAME}» guarda el evento sin abrir AllThis. El buzón de Recordatorios queda como respaldo."
                    info.mode == InstallMode.DIRECT -> "Instalada directamente, pero esta AllThis no trae los datos de la acción del coche para Atajos: usa el buzón de Recordatorios, que funciona igual."
                    else -> "No se sabe cómo está instalada AllThis: usa el buzón de Recordatorios, que funciona en los dos modos."
                }, Modifier.testTag("coche-via"))
                CarSoft("iOS no deja a ninguna app saber sola cuándo se conecta o desconecta el coche: lo sabe Atajos y se lo pasa a AllThis. Nada sale del iPhone.")
                SwitchRow("Guardar dónde aparco al terminar", data.carAuto.parking, { store.setCarAutoParking(it) }, Modifier.testTag("coche-aparcar"),
                    subtitle = "El aparcamiento anterior pasa a «Recogido» (no se borra). Dos avisos a menos de 2 minutos son el mismo aparcamiento.")
                SwitchRow("Trayectos automáticos", data.carAuto.trips, { store.setCarAutoTrips(it) }, Modifier.testTag("coche-trayectos"),
                    subtitle = "Empieza al conectar y termina al desconectar. Si vuelve a conectar en menos de 3 minutos, sigue el mismo trayecto. Los km son en línea recta entre las dos ubicaciones (corrígelos si hace falta).")
                val open = CarLog.openDrive(data.records)
                val stale = open != null && Store.now() - CarLog.openedAt(open) >= CarLog.MAX_OPEN_MS
                Text(if (open != null) "Trayecto en curso desde las ${Time.hhmm(CarLog.startOf(open))}." + (if (stale) " Lleva más de 3 h: si ya has llegado, faltó el «fin»; el próximo «inicio» lo dejará sin llegada (no se inventa)." else "") else "Ningún trayecto en curso.",
                    color = AllThisColors.Ink, modifier = Modifier.testTag("coche-en-curso"))
                val last = CarLog.last(data)
                CarSoft(if (last == null) "Todavía no ha llegado ningún evento del coche." else "Último evento: " + CarLog.describe(data, last), Modifier.testTag("coche-ultimo"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SubtleButton("Ver aparcamiento", { go(Screen.Records("garage.parking")) }, Modifier.testTag("coche-ver-aparcamiento"), icon = AllThisIcons.Parking)
                    SubtleButton("Ver trayectos", { go(Screen.GarageTrips) }, Modifier.testTag("coche-ver-trayectos"), icon = AllThisIcons.Route)
                }
            }
            // ── Buzón y acción ──
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-buzon")) {
                CarTitle("Buzón de Recordatorios «${CarLog.LIST_NAME}»")
                CarSoft(if (lc) "Es la vía que funciona dentro de LiveContainer." else "Funciona en los dos modos; instalada directamente queda como respaldo de la acción.")
                Text(Inboxes.describe(data, CarLog.INBOX_KEY), color = AllThisColors.Ink, modifier = Modifier.testTag("coche-buzon-estado"))
                val access = AppleReminders.status()
                if (prepared && access != CalAccess.GRANTED) Text(RemindersText.explain(access), color = AllThisColors.Danger, modifier = Modifier.testTag("coche-buzon-permiso"))
                AppleReminders.blocked()?.let { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("coche-buzon-bloqueado")) }
                if (consent && !prepared) Column(Modifier.testTag("coche-buzon-aviso")) {
                    Text(Inboxes.consentText(CarLog.inbox), color = AllThisColors.Ink)
                    CarSoft("En este buzón sí se copia: la hora de cada evento y, si la trae, la ubicación (para el aparcamiento y los km del trayecto). Al completarlo, AllThis vacía sus notas para que la ubicación no se quede en Recordatorios.",
                        Modifier.testTag("coche-buzon-aviso-ubicacion"))
                    FlowRow {
                        SubtleButton("Preparar", { consent = false; Inboxes.prepare(store, CarLog.INBOX_KEY) { msg = it } }, Modifier.testTag("coche-buzon-seguir"), icon = AllThisIcons.Check)
                        SubtleButton("Cancelar", { consent = false }, Modifier.testTag("coche-buzon-cancelar"))
                    }
                } else FlowRow {
                    SubtleButton(if (prepared) "Preparar otra vez" else "Preparar", { if (prepared) Inboxes.prepare(store, CarLog.INBOX_KEY) { msg = it } else consent = true },
                        Modifier.testTag("coche-buzon-preparar"), icon = AllThisIcons.Check)
                    if (prepared) SubtleButton("Probar", { msg = "Probando…"; Inboxes.test(store, CarLog.INBOX_KEY) { msg = it } }, Modifier.testTag("coche-buzon-probar"))
                    SubtleButton("Revisar ahora", {
                        val n = CarLog.syncDrop(store)
                        val fromAction = if (n > 0) " Y $n de la acción «${CarLog.ACTION_NAME}»." else ""
                        msg = "Revisando…$fromAction"
                        Inboxes.sync(store, AppTrigger.MANUAL) { st ->
                            val r = st.lists[CarLog.INBOX_KEY]
                            msg = (st.skipped ?: r?.error ?: "Revisado: ${r?.saved ?: 0} eventos aplicados, ${r?.repeated ?: 0} repetidos, ${r?.discarded ?: 0} descartados.") + fromAction
                        }
                    }, Modifier.testTag("coche-revisar"), icon = AllThisIcons.Refresh)
                }
                CarTitle("Acción «${CarLog.ACTION_NAME}»", Modifier.padding(top = 10.dp))
                Text(when {
                    lc -> "No disponible dentro de LiveContainer: LiveContainer no puede registrar acciones de la app invitada (LiveContainer #1567). Usa el buzón de Recordatorios."
                    action -> "Disponible: en Atajos, busca «AllThis» entre las acciones. Guarda el evento sin abrir AllThis (y, en otro paso, la ubicación de «Obtener ubicación actual») y entra al abrirla."
                    info.mode == InstallMode.DIRECT -> "No disponible en esta versión: a esta AllThis le faltan los datos de la acción del coche (EventoCocheIntent en Metadata.appintents) y Atajos no la enseñaría. Usa el buzón de Recordatorios."
                    else -> "No se sabe si está disponible. Usa el buzón de Recordatorios."
                }, color = if (action) AllThisColors.Ink else AllThisColors.InkSoft, modifier = Modifier.testTag("coche-accion"))
                drop?.let { CarSoft(it, Modifier.testTag("coche-accion-leidos")) }
                if (status.lastRunAt > 0) CarSoft("Última revisión del buzón: ${Time.hhmm(status.lastRunAt)}" + (status.skipped?.let { " · $it" } ?: ""))
            }
            // ── Asistente ──
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-asistente")) {
                CarTitle("Asistente para crear las automatizaciones")
                CarSoft("Hacen falta dos: una al empezar (conectar) y otra al terminar (desconectar). Lo normal es crearlas en este iPhone; si te llegan dentro de un atajo compartido, en iOS 27 llegan desactivadas y hay que activarlas.")
                ChoiceChips(listOf(CarLog.GUIDE_CARPLAY, CarLog.GUIDE_BLUETOOTH, CarLog.GUIDE_FOCUS), guide, {
                    when (it) { CarLog.GUIDE_CARPLAY -> "CarPlay"; CarLog.GUIDE_BLUETOOTH -> "Bluetooth"; else -> "Concentración «Conducción»" }
                }, { guide = it })
                Column(Modifier.testTag("coche-pasos")) {
                    CarLog.steps(guide, action).forEachIndexed { i, s ->
                        Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (guide == CarLog.GUIDE_BLUETOOTH) Text("La desconexión por Bluetooth hay que probarla: Apple solo documenta «Se conecta». Si tras aparcar no aparece en «Historial», usa CarPlay o «Conducción».",
                    color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp).testTag("coche-aviso-bluetooth"))
                CarSoft("Algunas automatizaciones solo se ejecutan con el iPhone desbloqueado; si un evento no llega, mira «Diagnóstico».", Modifier.padding(top = 6.dp))
                SubtleButton("Copiar los pasos", {
                    Clipboard.copy(CarLog.steps(guide, action).mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")); msg = "Pasos copiados."
                }, Modifier.testTag("coche-pasos-copiar"), icon = AllThisIcons.Copy)
            }
            // ── Respaldo a mano ──
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-respaldo")) {
                CarTitle("Botones «Empiezo» y «Termino» trayecto")
                CarSoft("Respaldo sin automatización: crea un atajo con «Abrir URLs» y este enlace, y ponlo en la pantalla de inicio. Abre AllThis, que pide la ubicación y aplica el evento.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(CarEventKind.START to "Copiar «Empiezo trayecto»", CarEventKind.END to "Copiar «Termino trayecto»").forEach { (k, label) ->
                        SubtleButton(label, {
                            Clipboard.copy(InstallModes.shortcutLink("allthis://trayecto?evento=${k.code}", info, data.lcLaunchUrl)); msg = "Enlace copiado."
                        }, Modifier.testTag("coche-enlace-${k.code}"), icon = AllThisIcons.Link)
                    }
                }
                CarSoft(InstallModes.shortcutLinkKind(info, data.lcLaunchUrl), Modifier.testTag("coche-enlace-tipo"))
            }
            msg?.let { Text(it, color = AllThisColors.SageDeep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("coche-mensaje")) }
            // ── Historial ──
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-historial")) {
                CarTitle("Historial")
                val log = data.carLog.sortedByDescending { it.at }.take(20)
                if (log.isEmpty()) CarSoft("Todavía no ha llegado nada.")
                log.forEach { e -> Text(CarLog.describe(data, e), color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp).testTag("coche-historial-${e.id}")) }
            }
            // ── Diagnóstico ──
            AllThisCard(Modifier.fillMaxWidth().testTag("coche-diagnostico")) {
                CarTitle("Diagnóstico")
                val last = CarLog.last(data)
                Text(when {
                    !data.carAuto.parking && !data.carAuto.trips -> "Lo automático del coche está apagado: los eventos se apuntan en el historial y no cambian nada."
                    !prepared && !action -> "Falta preparar el buzón: sin él no entra nada."
                    last == null -> "Si has conducido y no llega nada: comprueba que las dos automatizaciones están activadas, que tienen «Ejecutar inmediatamente» y que las ejecutaste una vez a mano."
                    last.evento in setOf("fin", "inicio") && !last.located -> "El último evento llegó sin ubicación: revisa «Obtener ubicación actual» en la automatización (en un garaje sin cobertura puede fallar). Ponla después del evento, como dice el asistente: si falla, Atajos se para ahí y el aparcamiento ya se ha guardado, con la hora."
                    last.code == CarOutcome.UNKNOWN -> "El último mensaje no decía qué evento era: usa evento = inicio, fin o ubicacion."
                    else -> "Todo en orden. Solo se guardan la hora, el evento y qué se hizo; la ubicación va solo al aparcamiento y al trayecto."
                }, color = AllThisColors.Ink, modifier = Modifier.testTag("coche-diagnostico-consejo"))
            }
        }
    }
}

/** Lo que ya se hizo con cada enlace `allthis://trayecto` (por si se vuelve a esta pantalla: no se aplica dos veces). */
internal object CarLinks {
    sealed interface State {
        data object Working : State
        data class Done(val result: CarResult, val locationError: String?) : State
    }
    /** Estado de cada enlace (se lee con collectAsState; la ubicación llega en el hilo principal). */
    val states = MutableStateFlow<Map<Incoming.Car, State>>(emptyMap())
    private fun put(item: Incoming.Car, s: State) { states.value = (if (states.value.size > 20) emptyMap() else states.value) + (item to s) }

    /** Aplica el evento; «inicio» y «fin» sin ubicación piden la del iPhone (si no la hay, se aplica igual, con la hora). */
    fun apply(item: Incoming.Car, store: Store) {
        if (states.value[item] != null) return
        put(item, State.Working)
        val at = item.receivedAt.takeIf { it > 0 } ?: Store.now()
        val given = item.lat?.let { la -> item.lon?.let { lo -> LatLon(la, lo).takeIf { it.valid } } }
        fun run(pos: LatLon?, err: String?) = put(item, State.Done(store.applyCarEvent(CarEvent(item.kind, at, pos, item.accuracy, CarVia.LINK)), err))
        if (given != null || item.kind == CarEventKind.PICK_UP) run(given, null)
        else Location.current { p, err -> run(p?.takeIf { it.valid }, if (p == null) err ?: "No se pudo leer la ubicación." else null) }
    }

    fun clear() { states.value = emptyMap() }
}

/** `allthis://trayecto?evento=…`: aplica el evento al momento y enseña qué ha pasado. */
@Composable
fun IncomingCarScreen(item: Incoming.Car, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val all by CarLinks.states.collectAsState()
    val state = all[item] ?: CarLinks.State.Working
    LaunchedEffect(item) { CarLinks.apply(item, store) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(item.kind.label, onBack, icon = AllThisIcons.Car)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (val s = state) {
                CarLinks.State.Working -> AllThisCard(Modifier.fillMaxWidth().testTag("coche-enlace-buscando")) { Text("Buscando dónde estás…", color = AllThisColors.Ink) }
                is CarLinks.State.Done -> {
                    val d = store.data.value
                    AllThisCard(Modifier.fillMaxWidth().testTag("coche-enlace-hecho")) {
                        Text(CarOutcome.label(s.result.code), fontWeight = FontWeight.SemiBold,
                            color = if (s.result.code == CarOutcome.OFF) AllThisColors.Danger else AllThisColors.Ink)
                        d.records.firstOrNull { it.id == s.result.driveId }?.let { r ->
                            CarSoft(if (CarLog.isOpen(r)) "Trayecto en curso desde las ${Time.hhmm(CarLog.startOf(r))}."
                                else "Trayecto de ${Time.hhmm(CarLog.startOf(r))} a ${CarLog.endOf(r)?.let(Time::hhmm) ?: "?"} · " + (Trips.kmOf(r)?.let(Trips::fmtKm) ?: "sin km"))
                        }
                        if (s.result.parkingId.isNotBlank()) CarSoft("Aparcamiento guardado" + if (s.result.located) "." else " sin ubicación: complétalo a mano si quieres.")
                        if (s.result.pickedUpId.isNotBlank()) CarSoft("El coche aparcado ha pasado a «Recogido» (no se ha borrado).")
                        s.locationError?.let { Text(it, color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("coche-enlace-sin-ubicacion")) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleButton("Ver aparcamiento", { go(Screen.Records("garage.parking")) }, Modifier.testTag("coche-enlace-ver-aparcamiento"))
                        SubtleButton("Ver trayectos", { go(Screen.GarageTrips) }, Modifier.testTag("coche-enlace-ver-trayectos"))
                        SubtleButton("Volver", onBack)
                    }
                }
            }
        }
    }
}
