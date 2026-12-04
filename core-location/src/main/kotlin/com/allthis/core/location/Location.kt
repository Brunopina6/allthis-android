package com.allthis.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.allthis.core.alarms.Alarms
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.data.AllThisData
import com.allthis.core.mobility.FenceSpec
import com.allthis.core.mobility.LatLon
import com.allthis.core.mobility.LeaveHomeRule
import com.allthis.core.mobility.PlaceKind
import com.allthis.core.notifications.AllThisNotifications
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId

/** Permisos de ubicación. Se piden por pasos y solo cuando el usuario activa algo que los necesita. */
object LocationPermissions {
    val FOREGROUND = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    const val BACKGROUND = Manifest.permission.ACCESS_BACKGROUND_LOCATION

    private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
    fun hasForeground(c: Context) = granted(c, Manifest.permission.ACCESS_FINE_LOCATION) || granted(c, Manifest.permission.ACCESS_COARSE_LOCATION)
    fun hasPrecise(c: Context) = granted(c, Manifest.permission.ACCESS_FINE_LOCATION)
    /** Las geovallas solo avisan con la app cerrada si se permite «Permitir todo el tiempo» (Android 10+). */
    fun hasBackground(c: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(c, BACKGROUND)

    fun appSettings(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Ubicación actual (una sola lectura, sin seguimiento continuo). */
object CurrentLocation {
    @SuppressLint("MissingPermission")
    suspend fun get(context: Context, timeoutMs: Long = 20_000): LatLon? {
        if (!LocationPermissions.hasForeground(context)) return null
        val client = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()
        val priority = if (LocationPermissions.hasPrecise(context)) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
        val loc = runCatching { withTimeoutOrNull(timeoutMs) { client.getCurrentLocation(priority, cts.token).await() } }.getOrNull()
            ?: runCatching { client.lastLocation.await() }.getOrNull()
        if (loc == null) cts.cancel()
        return loc?.let { LatLon(it.latitude, it.longitude) }
    }
}

enum class FenceStatus(val label: String) {
    NONE("Sin avisos por ubicación"),
    ACTIVE("Avisos por ubicación activos"),
    NEEDS_PERMISSION("Falta el permiso de ubicación"),
    NEEDS_BACKGROUND("Falta «Permitir todo el tiempo»: solo avisará con la app abierta"),
    LOCATION_OFF("La ubicación del teléfono está desactivada"),
    ERROR("No se pudieron registrar los avisos"),
}

/** Registro de las geovallas en Google Play Services (NODE-LOC). Se recalculan desde cero cada vez. */
object PlaceGeofences {
    private const val REQUEST = 4242
    private val lock = Mutex()
    @Volatile var lastStatus: FenceStatus = FenceStatus.NONE; private set

    private fun pending(context: Context): PendingIntent =
        PendingIntent.getBroadcast(context, REQUEST, Intent(context, GeofenceReceiver::class.java).setAction(GeofenceReceiver.ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0))

    @SuppressLint("MissingPermission")
    suspend fun sync(context: Context): FenceStatus = lock.withLock {
        val app = context.applicationContext
        val data = AllThisData.get
        val plan: List<FenceSpec> = data.places.fencePlan(data.mobilityPrefs.current().leaveHomeAlert)
        val client = LocationServices.getGeofencingClient(app)
        runCatching { client.removeGeofences(pending(app)).await() }
        val status = when {
            plan.isEmpty() -> FenceStatus.NONE
            !LocationPermissions.hasForeground(app) -> FenceStatus.NEEDS_PERMISSION
            else -> try {
                val req = GeofencingRequest.Builder()
                    .setInitialTrigger(0) // sin aviso inmediato al registrar: solo cambios reales
                    .addGeofences(plan.map { f ->
                        Geofence.Builder().setRequestId(f.requestId)
                            .setCircularRegion(f.position.lat, f.position.lon, f.radiusMeters.toFloat())
                            .setExpirationDuration(Geofence.NEVER_EXPIRE)
                            .setTransitionTypes((if (f.enter) Geofence.GEOFENCE_TRANSITION_ENTER else 0) or (if (f.exit) Geofence.GEOFENCE_TRANSITION_EXIT else 0))
                            .setNotificationResponsiveness(60_000)
                            .build()
                    }).build()
                client.addGeofences(req, pending(app)).await()
                if (LocationPermissions.hasBackground(app)) FenceStatus.ACTIVE else FenceStatus.NEEDS_BACKGROUND
            } catch (e: com.google.android.gms.common.api.ApiException) {
                if (e.statusCode == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE) FenceStatus.LOCATION_OFF else FenceStatus.ERROR
            } catch (_: SecurityException) { FenceStatus.NEEDS_PERMISSION } catch (_: Exception) { FenceStatus.ERROR }
        }
        lastStatus = status
        data.diagnostics.log("NODE-LOC", if (status == FenceStatus.ERROR) "WARN" else "INFO", "fences=${plan.size} status=$status")
        status
    }

    /** Mantiene las geovallas al día cuando cambian los lugares, los avisos o la preferencia de «salir de casa». */
    fun watch(context: Context, scope: CoroutineScope) {
        val data = AllThisData.get
        scope.launch {
            kotlinx.coroutines.flow.combine(data.places.fencesChanged, data.mobilityPrefs.settings, data.places.observePlaceTasks()) { a, s, t -> Triple(a, s.leaveHomeAlert, t.map { it.id to it.placeTrigger }) }
                .distinctUntilChanged()
                .collect { runCatching { sync(context) } }
        }
    }
}

/** Android avisa de entradas y salidas de los lugares guardados. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val enter = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> true
            Geofence.GEOFENCE_TRANSITION_EXIT -> false
            else -> return
        }
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { it.requestId.removePrefix("place-").toLongOrNull() }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { ids.forEach { PlaceEvents.onTransition(context.applicationContext, it, enter) } } finally { pending.finish() }
        }
    }

    companion object { const val ACTION = "com.allthis.location.GEOFENCE" }
}

/** Lógica de una transición (separada del receptor para poder probarla). */
object PlaceEvents {
    const val NOTIFICATION_LEAVE_HOME = 0x3000_0001

    suspend fun onTransition(context: Context, placeId: Long, enter: Boolean) {
        val data = AllThisData.get
        val place = data.places.place(placeId) ?: return
        data.diagnostics.log("NODE-LOC", "INFO", "transition place#$placeId ${if (enter) "enter" else "exit"}")
        if (!enter && place.kind == PlaceKind.HOME) notifyLeaveHome(context)
        val verb = if (enter) "Al llegar a" else "Al salir de"
        data.places.onTransition(placeId, enter).forEach { Alarms.showPlaceReminder(context, it.id, "$verb ${place.name}") }
    }

    /**
     * «Llevas N cosas en la lista de la compra». Solo informa: tocar la notificación abre la lista y NO tiene
     * acciones que marquen, borren o archiven productos.
     */
    suspend fun notifyLeaveHome(context: Context): Boolean {
        val data = AllThisData.get
        val prefs = data.mobilityPrefs.current()
        if (!prefs.leaveHomeAlert) return false
        val pending = data.shopping.pending()
        val now = data.clock.now()
        if (!LeaveHomeRule.shouldNotify(pending.size, prefs.lastLeaveNotifiedAt, now, ZoneId.systemDefault())) return false
        val hidden = runCatching { ModuleIds.SHOPPING in data.access.protectedModules() }.getOrDefault(true)
        val names = pending.take(4).joinToString(", ") { it.name } + if (pending.size > 4) "…" else ""
        val launch = (context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .setData(Uri.parse("allthis://shopping"))
            .putExtra("com.allthis.OPEN_MODULE", ModuleIds.SHOPPING)
        val shown = AllThisNotifications.show(context, AllThisNotifications.Content(
            id = NOTIFICATION_LEAVE_HOME,
            title = if (hidden) "Aviso protegido" else "Lista de la compra: ${pending.size} ${if (pending.size == 1) "producto" else "productos"}",
            text = if (hidden) "Abre AllThis para ver el detalle" else names,
            alarm = false, vibrate = true, soundUri = null,
            contentIntent = PendingIntent.getActivity(context, NOTIFICATION_LEAVE_HOME, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            actions = emptyList(),
            hideOnLockScreen = data.prefs.current().hideSensitiveOnLockScreen,
            modules = listOf(ModuleIds.SHOPPING),
        ))
        if (shown) data.mobilityPrefs.markLeaveNotified(now)
        data.diagnostics.log("NODE-SHP", "INFO", "leave-home notification shown=$shown items=${pending.size}")
        return shown
    }
}

/** Android borra las geovallas al reiniciar o actualizar la app: se vuelven a registrar. */
class LocationSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { runCatching { PlaceGeofences.sync(context.applicationContext) } } finally { pending.finish() }
        }
    }
}
