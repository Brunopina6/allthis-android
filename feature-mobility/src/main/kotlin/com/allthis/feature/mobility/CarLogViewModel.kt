package com.allthis.feature.mobility

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.DriveEntry
import com.allthis.core.data.model.Parking
import com.allthis.core.data.model.ParkingSource
import com.allthis.core.location.Addresses
import com.allthis.core.location.CarLocation
import com.allthis.core.organize.DrivePurpose
import com.allthis.core.organize.Drives
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** FileProvider propio del garaje: solo comparte el CSV de trayectos y recibe la foto de la cámara, ambos en la caché. */
class MobilityFileProvider : FileProvider()

internal const val PARKING_PHOTOS = "parking-photos"

/** 0.9.21 · NODE-APC y NODE-TRY: estado y acciones del aparcamiento y los trayectos. */
class CarLogViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    private val car = data.carLog
    val parkings = car.observeParkings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val drives = car.observeDrives().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val price = car.observePrice().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val vehicles = data.garage.observeVehicles().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val message = MutableStateFlow<String?>(null)
    val locating = MutableStateFlow(false)
    private val addressTried = mutableSetOf<Long>()

    fun now(): Long = data.clock.now()
    fun nowDateTime(): LocalDateTime = Instant.ofEpochMilli(now()).atZone(ZoneId.systemDefault()).toLocalDateTime()

    private fun act(ok: String? = null, block: suspend () -> Unit) = viewModelScope.launch {
        try { block(); ok?.let { message.value = it } } catch (e: IllegalArgumentException) { message.value = e.message ?: "No se pudo guardar" }
    }

    // ------------------------------------------------------------------ aparcamiento
    /** «Guardar aquí ahora»: una lectura de ubicación con la app abierta (no hace falta «todo el tiempo»). */
    fun parkHere(context: Context) {
        if (locating.value) return
        locating.value = true
        viewModelScope.launch {
            try {
                val fix = CarLocation.fix(context.applicationContext, timeoutMs = 15_000, maxAgeMs = 60_000)
                if (fix == null) {
                    message.value = "No se pudo leer la ubicación. Comprueba que la ubicación del móvil está activada e inténtalo otra vez."
                    return@launch
                }
                val id = car.park(now(), fix.position, fix.accuracyMeters, ParkingSource.MANUAL)
                message.value = "Aparcamiento guardado"
                val address = Addresses.lookup(context.applicationContext, fix.position)
                car.setAddress(id, address)
            } finally { locating.value = false }
        }
    }

    /** Si un aparcamiento tiene ubicación pero no dirección (se guardó sin red), se intenta una vez. */
    fun fillAddress(context: Context, p: Parking) {
        val pos = p.position ?: return
        if (p.address.isNotBlank() || p.isDemo || !addressTried.add(p.id)) return
        viewModelScope.launch { car.setAddress(p.id, Addresses.lookup(context.applicationContext, pos)) }
    }

    fun saveNote(p: Parking, note: String) = act("Nota guardada") { car.update(p.copy(note = note.trim())) }
    fun setMeter(p: Parking, minutes: Int, warn: Int) = act("Te avisaremos $warn min antes") { car.setMeter(p.id, minutes, warn) }
    fun clearMeter(p: Parking) = act("Parquímetro quitado") { car.setMeter(p.id, null) }
    fun pickUp(p: Parking) = act("Pasado al historial") { car.pickUp(p.id) }

    fun deleteParking(context: Context, p: Parking) = act("Aparcamiento borrado") {
        p.photo?.let { deletePhoto(context, it) }
        car.delete(p.id)
    }

    /** Copia la foto (cámara o galería) reducida a la carpeta privada y la enlaza al aparcamiento. */
    fun setPhoto(context: Context, p: Parking, uri: Uri) = viewModelScope.launch {
        val rel = withContext(Dispatchers.IO) { copyDownscaled(context.applicationContext, uri, p.id) }
        if (rel == null) { message.value = "No se pudo guardar la foto"; return@launch }
        p.photo?.let { deletePhoto(context, it) }
        car.update(p.copy(photo = rel))
        message.value = "Foto guardada"
    }

    fun removePhoto(context: Context, p: Parking) = act("Foto quitada") {
        p.photo?.let { deletePhoto(context, it) }
        car.update(p.copy(photo = null))
    }

    private fun deletePhoto(context: Context, rel: String) {
        if (!rel.startsWith("$PARKING_PHOTOS/") || rel.contains("..")) return
        runCatching { File(context.filesDir, rel).delete() }
    }

    private fun copyDownscaled(context: Context, uri: Uri, id: Long): String? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val dir = File(context.filesDir, PARKING_PHOTOS).apply { mkdirs() }
        val name = "parking_${id}_${System.currentTimeMillis()}.jpg"
        FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()
        "$PARKING_PHOTOS/$name"
    }.getOrNull()

    // ------------------------------------------------------------------ trayectos
    fun saveDrive(entry: DriveEntry, onDone: () -> Unit) = viewModelScope.launch {
        try { car.saveDrive(entry); message.value = "Trayecto guardado"; onDone() }
        catch (e: IllegalArgumentException) { message.value = e.message ?: "No se pudo guardar" }
    }

    fun togglePurpose(e: DriveEntry) = act {
        car.setPurpose(e.id, if (e.drive.purpose == DrivePurpose.WORK) DrivePurpose.PERSONAL else DrivePurpose.WORK)
    }

    /** Termina a mano un trayecto que sigue abierto (p. ej. si el Bluetooth no avisó al desconectar). */
    fun finishNow(e: DriveEntry) = act("Trayecto terminado") {
        val end = nowDateTime().let { if (it.isBefore(e.drive.start)) e.drive.start else it }
        car.saveDrive(e.copy(drive = e.drive.copy(end = end)))
    }

    fun deleteDrive(id: Long, onDone: () -> Unit = {}) = act("Trayecto borrado") { car.deleteDrive(id); onDone() }

    fun setPrice(text: String, onDone: () -> Unit) {
        if (text.isBlank()) { act("Sin coste por km") { car.setPrice(null); onDone() }; return }
        val milli = Drives.parsePrice(text)
        if (milli == null) { message.value = "Escribe el precio por km, por ejemplo 0,26"; return }
        act("Precio guardado") { car.setPrice(milli); onDone() }
    }
}

/** Escribe el CSV en la caché (se sobrescribe cada vez) y abre «Compartir». */
internal fun shareCsv(context: Context, csv: String, fileName: String): Boolean = runCatching {
    val dir = File(context.cacheDir, "mobility-share").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    val f = File(dir, fileName)
    // BOM para que las hojas de cálculo lean bien las tildes.
    f.writeText("﻿" + csv, Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, context.packageName + ".mobility", f)
    val i = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, "Trayectos")
        .also { it.clipData = ClipData.newRawUri("Trayectos", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(i, "Compartir trayectos").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** Archivo temporal de la caché donde la cámara deja la foto (después se copia reducida). */
internal fun cameraTarget(context: Context): Uri {
    val dir = File(context.cacheDir, "mobility-camera").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    return FileProvider.getUriForFile(context, context.packageName + ".mobility", File(dir, "parking.jpg"))
}
