package com.allthis.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.mobility.LatLon
import com.allthis.core.notifications.AllThisNotifications
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.resume

// =====================================================================================================
// 0.9.21 · Mi garaje › Bluetooth del coche (NODE-APC y NODE-TRY).
//
// Qué funciona de verdad con la app cerrada (Android 12–16):
// - ACTION_ACL_CONNECTED / ACL_DISCONNECTED están en la lista de excepciones de las emisiones implícitas, así que un
//   receptor del manifiesto los recibe aunque AllThis no esté abierta (en Android 12+ solo con BLUETOOTH_CONNECT).
// - Leer la ubicación en ese momento es leerla EN SEGUNDO PLANO: sin «Permitir todo el tiempo» Android no la da. Un
//   servicio en primer plano de tipo «location» tampoco sirve: arrancado desde segundo plano no obtiene la ubicación
//   «mientras se usa» (Android 14+). Por eso: con «todo el tiempo» se pide una ubicación (máx. ~8 s, o la última si
//   tiene menos de 2 min); sin él se guarda la hora y la notificación invita a «Guardar aquí».
// - No se graba la ruta: un trayecto solo tiene punto de inicio y de fin (distancia aproximada en línea recta).
// Los registros de diagnóstico no llevan coordenadas, direcciones ni nombres o direcciones MAC de dispositivos.
// =====================================================================================================

/** Un dispositivo Bluetooth emparejado (solo se muestra al usuario; nunca va a los registros). */
data class CarDevice(val address: String, val name: String)

/** Estado de la detección automática, para explicarlo en pantalla sin fingir nada. */
enum class CarDetection(val label: String) {
    NO_BLUETOOTH("Este móvil no tiene Bluetooth"),
    NEEDS_BLUETOOTH_PERMISSION("Falta el permiso «Dispositivos cercanos»: sin él Android no avisa de la conexión del coche"),
    NOT_CONFIGURED("Elige el Bluetooth del coche para detectar cuándo aparcas"),
    NO_LOCATION("Detecta el coche, pero sin permiso de ubicación solo guardará la hora"),
    FOREGROUND_ONLY("Detecta el coche, pero con AllThis cerrada Android no da la ubicación: guardará la hora y te avisará para «Guardar aquí»"),
    READY("Activo: al desconectar el coche se guarda dónde aparcaste"),
}

object CarBluetooth {
    private const val PREFS = "allthis_car_bluetooth"
    private const val K_DEVICES = "devices"
    private const val K_PARKING = "auto_parking"
    private const val K_TRIPS = "auto_trips"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Android 12+ pide «Dispositivos cercanos» (BLUETOOTH_CONNECT) para ver los emparejados y recibir las conexiones. */
    val needsRuntimePermission get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    const val CONNECT_PERMISSION = Manifest.permission.BLUETOOTH_CONNECT

    fun hasPermission(c: Context) = !needsRuntimePermission ||
        ContextCompat.checkSelfPermission(c, CONNECT_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun hasAdapter(c: Context) = c.getSystemService(BluetoothManager::class.java)?.adapter != null

    /** Dispositivos emparejados (vacío si no hay permiso o el Bluetooth está apagado). */
    @SuppressLint("MissingPermission")
    fun bondedDevices(c: Context): List<CarDevice> {
        if (!hasPermission(c)) return emptyList()
        val adapter = c.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return runCatching { adapter.bondedDevices.orEmpty().map { CarDevice(it.address, it.name ?: it.address) } }.getOrDefault(emptyList())
            .sortedBy { it.name.lowercase() }
    }

    /** Los dispositivos elegidos como «coche» (se guardan solo en este móvil, no en las copias). */
    fun selected(c: Context): List<CarDevice> = prefs(c).getStringSet(K_DEVICES, emptySet()).orEmpty().mapNotNull { line ->
        val i = line.indexOf('|')
        if (i <= 0) null else CarDevice(line.substring(0, i), line.substring(i + 1))
    }.sortedBy { it.name.lowercase() }

    fun isCar(c: Context, address: String?) = address != null && selected(c).any { it.address.equals(address, ignoreCase = true) }

    fun setSelected(c: Context, devices: List<CarDevice>) {
        prefs(c).edit().putStringSet(K_DEVICES, devices.map { it.address + "|" + it.name.replace("|", " ") }.toSet()).apply()
        syncReceiver(c)
        AllThisData.get.diagnostics.let { d -> CoroutineScope(Dispatchers.IO).launch { d.log("NODE-APC", "INFO", "car devices=${devices.size}") } }
    }

    fun autoParking(c: Context) = prefs(c).getBoolean(K_PARKING, true)
    fun autoTrips(c: Context) = prefs(c).getBoolean(K_TRIPS, true)
    fun setAutoParking(c: Context, on: Boolean) { prefs(c).edit().putBoolean(K_PARKING, on).apply(); syncReceiver(c) }
    fun setAutoTrips(c: Context, on: Boolean) { prefs(c).edit().putBoolean(K_TRIPS, on).apply(); syncReceiver(c) }

    /** El receptor solo está activo si hay coche elegido y algo que detectar: sin eso, Android ni despierta la app. */
    fun syncReceiver(c: Context) {
        val on = selected(c).isNotEmpty() && (autoParking(c) || autoTrips(c))
        c.packageManager.setComponentEnabledSetting(
            ComponentName(c, CarBluetoothReceiver::class.java),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    fun detection(c: Context): CarDetection = when {
        !hasAdapter(c) -> CarDetection.NO_BLUETOOTH
        !hasPermission(c) -> CarDetection.NEEDS_BLUETOOTH_PERMISSION
        selected(c).isEmpty() -> CarDetection.NOT_CONFIGURED
        !LocationPermissions.hasForeground(c) -> CarDetection.NO_LOCATION
        !LocationPermissions.hasBackground(c) -> CarDetection.FOREGROUND_ONLY
        else -> CarDetection.READY
    }
}

/** Una lectura de ubicación con su precisión. */
data class LocationFix(val position: LatLon, val accuracyMeters: Int?)

/** Ubicación puntual para el aparcamiento (nunca seguimiento continuo). */
object CarLocation {
    /**
     * Una ubicación reciente: la actual (hasta [timeoutMs]) o, si no llega, la última conocida con menos de [maxAgeMs].
     * Devuelve null sin permiso o si Android no la da (p. ej. en segundo plano sin «Permitir todo el tiempo»).
     */
    @SuppressLint("MissingPermission")
    suspend fun fix(context: Context, timeoutMs: Long = 8_000, maxAgeMs: Long = 120_000): LocationFix? {
        if (!LocationPermissions.hasForeground(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()
        val request = CurrentLocationRequest.Builder()
            .setPriority(if (LocationPermissions.hasPrecise(context)) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setMaxUpdateAgeMillis(30_000).setDurationMillis(timeoutMs).build()
        val current = try { withTimeoutOrNull(timeoutMs + 500) { client.getCurrentLocation(request, cts.token).await() } } catch (_: Exception) { null }
        if (current == null) cts.cancel()
        val loc = current ?: try {
            client.lastLocation.await()?.takeIf { System.currentTimeMillis() - it.time in 0..maxAgeMs }
        } catch (_: Exception) { null }
        return loc?.let { LocationFix(LatLon(it.latitude, it.longitude), if (it.hasAccuracy()) it.accuracy.toInt() else null) }?.takeIf { it.position.valid }
    }
}

/** Dirección aproximada con el Geocoder de Android (gratuito; necesita red). Vacío si no hay o tarda. */
object Addresses {
    @Suppress("DEPRECATION")
    suspend fun lookup(context: Context, p: LatLon, timeoutMs: Long = 3_000): String = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext ""
        val geocoder = Geocoder(context, java.util.Locale.forLanguageTag("es-ES"))
        val address = withTimeoutOrNull(timeoutMs) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(p.lat, p.lon, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<android.location.Address>) { if (cont.isActive) cont.resume(addresses.firstOrNull()) }
                            override fun onError(errorMessage: String?) { if (cont.isActive) cont.resume(null) }
                        })
                    }
                } else geocoder.getFromLocation(p.lat, p.lon, 1)?.firstOrNull()
            }.getOrNull()
        } ?: return@withContext ""
        val street = listOfNotNull(address.thoroughfare, address.subThoroughfare).joinToString(" ")
        listOf(street, address.locality.orEmpty()).filter { it.isNotBlank() }.joinToString(", ")
            .ifBlank { address.getAddressLine(0).orEmpty() }
    }
}

/** Intents para el mapa (sin servicios de pago): ver el punto y cómo llegar a pie. */
object CarMaps {
    fun view(p: LatLon, label: String = "Mi coche"): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(label)})")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Navegación a pie (Google Maps u otra app que entienda el enlace universal de rutas). */
    fun walkTo(p: LatLon): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${p.lat},${p.lon}&travelmode=walking")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Android avisa de que un dispositivo Bluetooth se conecta o se desconecta. Solo actúa si es uno de los elegidos como
 * «coche» (el receptor está desactivado mientras no haya ninguno). Exportado porque quien emite es el servicio de
 * Bluetooth del sistema; cualquier otra emisión se ignora si el dispositivo no está emparejado y elegido.
 */
class CarBluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        val app = context.applicationContext
        if (!CarBluetooth.isCar(app, device?.address)) return
        val at = System.currentTimeMillis()
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { runCatching { if (connected) CarEvents.onConnected(app, at) else CarEvents.onDisconnected(app, at) } } finally { pending.finish() }
        }
    }
}

/** Lógica de cada evento del coche (separada del receptor). */
object CarEvents {
    const val NOTIFICATION_PARKED = 0x3000_0002

    private suspend fun enabled(data: AllThisData, module: String) = module !in data.prefs.current().disabledModules

    suspend fun onConnected(context: Context, at: Long) {
        val data = AllThisData.get
        val trips = CarBluetooth.autoTrips(context) && enabled(data, ModuleIds.DRIVES)
        val parking = enabled(data, ModuleIds.PARKING)
        if (!trips && !parking) return
        // Al arrancar solo hace falta el punto de salida si se registran trayectos.
        val fix = if (trips) CarLocation.fix(context, timeoutMs = 6_000) else null
        val e = data.carLog.onCarConnected(at, fix?.position, trips)
        if (e.pickedUpId != null) AllThisNotifications.cancel(context, NOTIFICATION_PARKED)
        data.diagnostics.log("NODE-TRY", "INFO", "car connected trip=${e.driveId != null} resumed=${e.resumed} located=${fix != null}")
    }

    suspend fun onDisconnected(context: Context, at: Long) {
        val data = AllThisData.get
        val trips = CarBluetooth.autoTrips(context) && enabled(data, ModuleIds.DRIVES)
        val parking = CarBluetooth.autoParking(context) && enabled(data, ModuleIds.PARKING)
        if (!trips && !parking) return
        val fix = CarLocation.fix(context)
        val e = data.carLog.onCarDisconnected(at, fix?.position, fix?.accuracyMeters, parking, trips)
        var address = ""
        val parkingId = e.parkingId
        if (parkingId != null && fix != null) {
            address = runCatching { Addresses.lookup(context, fix.position, 2_500) }.getOrDefault("")
            data.carLog.setAddress(parkingId, address)
        }
        data.diagnostics.log("NODE-APC", "INFO", "car disconnected parking=${e.parkingId != null} trip=${e.driveId != null} located=${fix != null}")
        if (e.parkingId != null) notifyParked(context, at, fix?.position, address)
    }

    /** Notificación discreta (sin sonido ni vibración): «Aparcado en …» con «Ver en el mapa», o cómo completarlo. */
    suspend fun notifyParked(context: Context, at: Long, position: LatLon?, address: String): Boolean {
        val data = AllThisData.get
        val hidden = runCatching { ModuleIds.PARKING in data.access.protectedModules() }.getOrDefault(true)
        val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }
        val open = (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setData(Uri.parse("allthis://parking"))
            .putExtra("com.allthis.OPEN_MODULE", ModuleIds.PARKING)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val title: String
        val text: String
        val actions = mutableListOf<AllThisNotifications.Action>()
        when {
            hidden -> { title = "Aviso protegido"; text = "Abre AllThis para ver el detalle" }
            position != null -> {
                title = if (address.isNotBlank()) "Aparcado en $address" else "Aparcado a las $time"
                text = "Ver en el mapa"
                actions += AllThisNotifications.Action("Ver en el mapa", PendingIntent.getActivity(context, NOTIFICATION_PARKED + 1, CarMaps.view(position), flags))
            }
            else -> {
                title = "Aparcado a las $time, sin ubicación"
                text = "Android no dio la ubicación con AllThis cerrada. Si sigues junto al coche, ábrelo y toca «Guardar aquí»."
            }
        }
        return AllThisNotifications.show(context, AllThisNotifications.Content(
            id = NOTIFICATION_PARKED, title = title, text = text, alarm = false, vibrate = false, soundUri = null,
            contentIntent = PendingIntent.getActivity(context, NOTIFICATION_PARKED, open, flags),
            actions = if (hidden) emptyList() else actions,
            hideOnLockScreen = runCatching { data.prefs.current().hideSensitiveOnLockScreen }.getOrDefault(true),
            category = androidx.core.app.NotificationCompat.CATEGORY_STATUS,
            modules = listOf(ModuleIds.PARKING),
            publicText = "Aparcamiento guardado",
            quiet = true,
        ))
    }
}
