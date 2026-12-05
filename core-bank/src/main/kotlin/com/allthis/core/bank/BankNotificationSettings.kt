package com.allthis.core.bank

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.allthis.core.finance.BankProfiles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.bankStore by preferencesDataStore("allthis_banknotif")

/**
 * Ajustes de la detección de gastos por notificaciones.
 * Solo contiene la decisión del usuario y contadores; NUNCA el texto de ninguna notificación.
 */
data class BankDetectionPrefs(
    /** Consentimiento explícito del usuario (con fecha). Sin él no se lee nada aunque Android conceda el acceso. */
    val enabled: Boolean = false,
    val consentAt: Long? = null,
    /** Apps elegidas una a una. Las notificaciones de cualquier otra app se ignoran sin leerse. */
    val packages: Set<String> = emptySet(),
    val captured: Int = 0,
    val ignored: Int = 0,
    val discardedSensitive: Int = 0,
    val lastCaptureAt: Long? = null,
    /** Aviso discreto de AllThis («Gasto anotado: 4,80 € · Mercadona») cada vez que se anota un movimiento. */
    val notifyCaptured: Boolean = true,
    /** El usuario cerró la sugerencia de activarlo en Finanzas. */
    val tipDismissed: Boolean = false,
)

data class InstalledApp(
    val packageName: String,
    val label: String,
    val knownProfile: String?,
    /** Por su nombre parece un banco, tarjeta o cartera (sugerencia, no se marca sola). */
    val suggested: Boolean = knownProfile != null,
)

class BankNotificationSettings(private val context: Context) {
    private object K {
        val enabled = booleanPreferencesKey("enabled")
        val consent = longPreferencesKey("consent_at")
        val packages = stringSetPreferencesKey("packages")
        val captured = intPreferencesKey("captured")
        val ignored = intPreferencesKey("ignored")
        val sensitive = intPreferencesKey("sensitive")
        val last = longPreferencesKey("last_capture")
        val notify = booleanPreferencesKey("notify_captured")
        val tip = booleanPreferencesKey("tip_dismissed")
    }

    val prefs: Flow<BankDetectionPrefs> = context.bankStore.data.map { p ->
        BankDetectionPrefs(p[K.enabled] ?: false, p[K.consent], p[K.packages] ?: emptySet(), p[K.captured] ?: 0, p[K.ignored] ?: 0, p[K.sensitive] ?: 0, p[K.last], p[K.notify] ?: true, p[K.tip] ?: false)
    }

    suspend fun current() = prefs.first()

    /** Da o retira el consentimiento. Al retirarlo se desactiva el servicio y Android deja de enviarle avisos. */
    suspend fun setEnabled(v: Boolean, now: Long = System.currentTimeMillis()) {
        context.bankStore.edit { if (v) { it[K.enabled] = true; it[K.consent] = now } else { it[K.enabled] = false; it.remove(K.consent) } }
        setServiceComponent(v)
    }

    suspend fun setPackage(pkg: String, selected: Boolean) = context.bankStore.edit {
        val cur = it[K.packages] ?: emptySet()
        it[K.packages] = if (selected) cur + pkg else cur - pkg
    }

    suspend fun setNotifyCaptured(v: Boolean) = context.bankStore.edit { it[K.notify] = v }

    suspend fun dismissTip() = context.bankStore.edit { it[K.tip] = true }

    /**
     * Marca las apps instaladas con perfil conocido (Google Wallet, Kutxabank…) si el usuario aún no ha elegido ninguna.
     * Devuelve los nombres marcados para decírselo; se pueden desmarcar en la lista.
     */
    suspend fun preselectKnownApps(installed: List<InstalledApp> = installedApps()): List<String> {
        val known = installed.filter { it.knownProfile != null }
        var added = emptyList<String>()
        context.bankStore.edit {
            if ((it[K.packages] ?: emptySet()).isEmpty() && known.isNotEmpty()) {
                it[K.packages] = known.map(InstalledApp::packageName).toSet()
                added = known.map(InstalledApp::label)
            }
        }
        return added
    }

    internal suspend fun count(captured: Boolean = false, ignored: Boolean = false, sensitive: Boolean = false, now: Long = System.currentTimeMillis()) = context.bankStore.edit {
        if (captured) { it[K.captured] = (it[K.captured] ?: 0) + 1; it[K.last] = now }
        if (ignored) it[K.ignored] = (it[K.ignored] ?: 0) + 1
        if (sensitive) it[K.sensitive] = (it[K.sensitive] ?: 0) + 1
    }

    /** ¿Ha concedido el usuario el «acceso a notificaciones» en los ajustes de Android? */
    fun systemAccessGranted(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /**
     * Si la detección está activada y Android concede el acceso, pide al sistema que vuelva a conectar el lector.
     * Tras actualizar la app (o si Xiaomi/MIUI lo cortó) Android no siempre lo reconecta solo: se llama al abrir AllThis.
     */
    suspend fun ensureConnected(): Boolean {
        if (!current().enabled || !systemAccessGranted()) return false
        return runCatching { android.service.notification.NotificationListenerService.requestRebind(component()) }.isSuccess
    }

    /** Pantalla del sistema donde el usuario concede o retira el acceso. */
    fun systemSettingsIntent(): Intent {
        val i = if (android.os.Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component().flattenToString())
        } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun fallbackSettingsIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Apps con icono en el escritorio: primero las de perfil conocido (Kutxabank, Google Wallet, Revolut), luego las que parecen bancos o carteras. */
    fun installedApps(): List<InstalledApp> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != context.packageName }
            .map { (pkg, label) -> InstalledApp(pkg, label, BankProfiles.forPackage(pkg).takeIf { p -> p != BankProfiles.GENERIC }?.name, BankProfiles.looksLikePaymentApp(pkg, label)) }
            .sortedWith(compareBy<InstalledApp> { it.knownProfile == null }.thenBy { !it.suggested }.thenBy { it.label.lowercase() })
    }

    private fun component() = ComponentName(context, BankNotificationService::class.java)

    private fun setServiceComponent(on: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            component(),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
