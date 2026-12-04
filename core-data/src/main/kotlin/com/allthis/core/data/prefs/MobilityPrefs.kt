package com.allthis.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.mobilityPrefs: DataStore<Preferences> by preferencesDataStore("allthis_mobility")

data class MobilitySettings(
    /** Aviso de la lista de la compra al salir de casa (requiere ubicación en segundo plano). */
    val leaveHomeAlert: Boolean = false,
    val lastLeaveNotifiedAt: Long? = null,
    val fuelProduct: String = "G95E5",
    val radiusKm: Int = 10,
    val chargerMinKw: Int = 0,
)

/** Preferencias de movilidad y ubicación (se incluyen en la copia: no contienen datos sensibles). */
class MobilityPrefs(private val context: Context) {
    private val leave = booleanPreferencesKey("leave_home_alert")
    private val lastLeave = longPreferencesKey("last_leave_notified")
    private val product = stringPreferencesKey("fuel_product")
    private val radius = intPreferencesKey("radius_km")
    private val minKw = intPreferencesKey("charger_min_kw")

    val settings: Flow<MobilitySettings> = context.mobilityPrefs.data.map {
        MobilitySettings(it[leave] ?: false, it[lastLeave], it[product] ?: "G95E5", it[radius] ?: 10, it[minKw] ?: 0)
    }

    suspend fun current() = settings.first()
    suspend fun setLeaveHomeAlert(on: Boolean) = context.mobilityPrefs.edit { it[leave] = on }
    suspend fun markLeaveNotified(at: Long) = context.mobilityPrefs.edit { it[lastLeave] = at }
    suspend fun setFuelProduct(p: String) = context.mobilityPrefs.edit { it[product] = p }
    suspend fun setRadiusKm(km: Int) = context.mobilityPrefs.edit { it[radius] = km.coerceIn(1, 50) }
    suspend fun setChargerMinKw(kw: Int) = context.mobilityPrefs.edit { it[minKw] = kw.coerceIn(0, 350) }
}
