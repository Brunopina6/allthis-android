package com.allthis.feature.tools

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Nota de voz guardada en la carpeta privada de AllThis. */
data class VoiceNote(val file: File, val title: String, val durationMs: Long, val createdAt: Long, val transcript: String? = null)

/** Archivos de la grabadora (A2/«Mi mente»): solo en el almacenamiento privado de la app. */
object VoiceNotes {
    fun dir(context: Context) = File(context.filesDir, "recordings").apply { mkdirs() }

    fun list(context: Context): List<VoiceNote> = dir(context).listFiles { f -> f.extension == "m4a" && f.length() > 0 }.orEmpty()
        .map { f -> VoiceNote(f, f.nameWithoutExtension, duration(f), f.lastModified(), VoiceTranscriber.read(f)) }
        .sortedByDescending { it.createdAt }

    fun duration(f: File): Long = runCatching {
        val r = MediaMetadataRetriever()
        try { r.setDataSource(f.absolutePath); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L } finally { r.release() }
    }.getOrDefault(0L)

    fun newFile(context: Context): File {
        val base = "Nota de voz " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("d-M-yyyy HH.mm"))
        var f = File(dir(context), "$base.m4a"); var i = 2
        while (f.exists()) { f = File(dir(context), "$base ($i).m4a"); i++ }
        return f
    }

    /** Nombre válido para un archivo: sin barras ni caracteres reservados. */
    fun safeName(name: String): String? = name.trim().replace(Regex("""[\\/:*?"<>|]"""), "").take(80).takeIf { it.isNotBlank() }

    fun rename(context: Context, note: VoiceNote, name: String): Boolean {
        val clean = safeName(name) ?: return false
        val target = File(dir(context), "$clean.m4a")
        if (target.exists()) return false
        val text = VoiceTranscriber.transcriptFile(note.file)
        if (!note.file.renameTo(target)) return false
        if (text.exists()) text.renameTo(VoiceTranscriber.transcriptFile(target))
        return true
    }

    /** Borra la nota y su transcripción. */
    fun delete(note: VoiceNote) { note.file.delete(); VoiceTranscriber.transcriptFile(note.file).delete() }

    fun time(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }
}

/** Grabadora de notas de voz: grabar, escuchar, renombrar, compartir y borrar. */
@Composable
fun RecorderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val message = remember { MutableStateFlow<String?>(null) }
    val msg by message.collectAsStateWithLifecycleCompat()
    var notes by remember { mutableStateOf(VoiceNotes.list(context)) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recFile by remember { mutableStateOf<File?>(null) }
    var recStart by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf<File?>(null) }
    var renaming by remember { mutableStateOf<VoiceNote?>(null) }
    var deleting by remember { mutableStateOf<VoiceNote?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var level by remember { mutableFloatStateOf(0f) }
    var transcribing by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val attrs = remember { AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build() }
    var focus by remember { mutableStateOf<AudioFocusRequest?>(null) }
    val canTranscribe = remember { VoiceTranscriber.supported(context) }
    fun reload() { notes = VoiceNotes.list(context) }

    fun stopPlayer() {
        runCatching { player?.stop() }; player?.release(); player = null; playing = null; progress = 0f
        focus?.let { audio.abandonAudioFocusRequest(it) }; focus = null
    }
    fun play(n: VoiceNote) {
        stopPlayer()
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) message.value = "El volumen multimedia está a cero: súbelo para oír la nota"
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stopPlayer() }.build()
        audio.requestAudioFocus(req); focus = req
        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(n.file.absolutePath)
                setOnCompletionListener { stopPlayer() }
                setOnErrorListener { _, _, _ -> stopPlayer(); message.value = "No se pudo reproducir"; true }
                prepare(); start()
            }
        }.onSuccess { player = it; playing = n.file }.onFailure { stopPlayer(); message.value = "No se pudo reproducir esta nota" }
    }
    fun transcribe(n: VoiceNote) {
        if (transcribing != null) return
        stopPlayer()
        transcribing = n.file
        scope.launch {
            runCatching { VoiceTranscriber.transcribe(context, n.file) }
                .onSuccess { message.value = "Transcripción lista" }
                .onFailure { message.value = (it as? TranscribeError)?.message ?: "No se pudo transcribir" }
            transcribing = null; reload()
        }
    }
    fun start() {
        stopPlayer()
        val f = VoiceNotes.newFile(context)
        val r = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder())
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000); r.setAudioSamplingRate(44_100)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            recorder = r; recFile = f; recStart = SystemClock.elapsedRealtime(); elapsed = 0
        } catch (e: Exception) {
            r.release(); f.delete(); message.value = "No se pudo empezar a grabar (¿otra app usa el micrófono?)"
        }
    }
    fun stop() {
        val r = recorder ?: return
        val ok = runCatching { r.stop() }.isSuccess
        r.release(); recorder = null
        val f = recFile; recFile = null
        if (!ok || f == null || f.length() == 0L) { f?.delete(); message.value = "Grabación demasiado corta" } else message.value = "Nota de voz guardada"
        reload()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else message.value = "Sin permiso de micrófono no se puede grabar"
    }
    LaunchedEffect(recorder) {
        while (recorder != null) {
            elapsed = SystemClock.elapsedRealtime() - recStart
            level = (runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0) / 12_000f).coerceIn(0f, 1f)
            delay(150)
        }
        level = 0f
    }
    LaunchedEffect(player) {
        while (player != null) {
            val p = player ?: break
            progress = runCatching { p.currentPosition.toFloat() / p.duration.coerceAtLeast(1) }.getOrDefault(0f)
            delay(200)
        }
    }
    DisposableEffect(Unit) { onDispose { recorder?.let { runCatching { it.stop() }; it.release() }; player?.release(); focus?.let { audio.abandonAudioFocusRequest(it) } } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        ScreenTopBar("Grabadora", onBack, icon = AllThisIcons.Mic)
        MessagePill(message, msg)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AllThisCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val rec = recorder != null
                    Text(if (rec) VoiceNotes.time(elapsed) else "Lista para grabar", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
                    Box(
                        Modifier.size(84.dp).clip(CircleShape).background(if (rec) AllThisColors.Peach else AllThisColors.Sage)
                            .semantics { role = Role.Button; contentDescription = if (rec) "Parar y guardar" else "Empezar a grabar" }
                            .pressable {
                                if (rec) stop()
                                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                                else ask.launch(Manifest.permission.RECORD_AUDIO)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (rec) Box(Modifier.size(28.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).background(AllThisColors.Surface))
                        else Icon(AllThisIcons.Mic, null, tint = AllThisColors.Surface, modifier = Modifier.size(38.dp))
                    }
                    if (rec) {
                        // Nivel del micrófono: si no se mueve al hablar, el micrófono no está captando sonido.
                        LinearProgressIndicator(progress = { level }, modifier = Modifier.fillMaxWidth(0.7f).semantics { contentDescription = "Nivel del micrófono" }, color = AllThisColors.Peach, trackColor = AllThisColors.Outline)
                    }
                    Text(if (rec) "Toca para parar y guardar" else "Toca para empezar", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                }
            }
            if (notes.isEmpty()) {
                Text("Aún no hay notas de voz.", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkMuted)
            } else SectionTitle("Tus notas de voz (${notes.size})")
            notes.forEach { n ->
                val isPlaying = playing == n.file
                AllThisCard(Modifier.fillMaxWidth()) {
                  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconAction(if (isPlaying) AllThisIcons.Pause else AllThisIcons.Play, if (isPlaying) "Parar ${n.title}" else "Escuchar ${n.title}", AllThisColors.SageDark) {
                            if (isPlaying) stopPlayer() else play(n)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink, maxLines = 2)
                            Text(VoiceNotes.time(n.durationMs) + " · " + sizeText(n.file.length()), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = AllThisColors.InkMuted)
                        }
                        IconAction(AllThisIcons.Edit, "Renombrar ${n.title}") { renaming = n }
                        IconAction(AllThisIcons.Share, "Compartir ${n.title}") { share(context, n) }
                        IconAction(AllThisIcons.Delete, "Borrar ${n.title}", AllThisColors.Peach) { deleting = n }
                    }
                    if (isPlaying) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = AllThisColors.SageDark, trackColor = AllThisColors.Outline)
                    }
                    val t = n.transcript
                    when {
                        transcribing == n.file -> Row(verticalAlignment = Alignment.CenterVertically) {
                            LinearProgressIndicator(Modifier.weight(1f), color = AllThisColors.Blue, trackColor = AllThisColors.Outline)
                            Spacer(Modifier.width(10.dp))
                            Text("Transcribiendo…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        t != null -> Column {
                            Text(t, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconAction(AllThisIcons.Copy, "Copiar el texto de ${n.title}") {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(n.title, t)); message.value = "Texto copiado"
                                }
                                IconAction(AllThisIcons.Share, "Compartir el texto de ${n.title}") { shareText(context, n.title, t) }
                                IconAction(AllThisIcons.Text, "Volver a transcribir ${n.title}") { if (canTranscribe) transcribe(n) }
                            }
                        }
                        canTranscribe -> SubtleButton("Convertir en texto", { transcribe(n) })
                    }
                  }
                }
            }
            NoteCard("Las notas de voz se guardan solo en este móvil, en la carpeta privada de AllThis. Todavía no entran en las copias de seguridad: compártelas si quieres guardarlas en otro sitio. AllThis solo usa el micrófono mientras grabas. «Convertir en texto» usa el reconocimiento de voz sin conexión de Android: el audio no sale del móvil.")
        }
    }
    renaming?.let { n ->
        var name by remember(n) { mutableStateOf(n.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renombrar") },
            text = { AllThisTextField(name, { name = it }, "Nombre") },
            confirmButton = { PrimaryButton("Guardar", {
                if (n.file == playing) stopPlayer()
                if (VoiceNotes.rename(context, n, name)) { message.value = "Nombre cambiado"; renaming = null; reload() } else message.value = "Ese nombre no vale o ya existe"
            }) },
            dismissButton = { SubtleButton("Cancelar", { renaming = null }) },
        )
    }
    deleting?.let { n ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar «${n.title}»?") },
            text = { Text("Se borrará de este móvil y no se puede recuperar.") },
            confirmButton = { PrimaryButton("Borrar", {
                if (n.file == playing) stopPlayer()
                VoiceNotes.delete(n); deleting = null; reload(); message.value = "Nota de voz borrada"
            }) },
            dismissButton = { SubtleButton("Cancelar", { deleting = null }) },
        )
    }
}

private fun share(context: Context, n: VoiceNote) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".tools", n.file)
    val i = Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, uri)
        .also { it.clipData = ClipData.newRawUri(n.title, uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(i, "Compartir nota de voz").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun MutableStateFlow<String?>.collectAsStateWithLifecycleCompat() = collectAsStateWithLifecycle()

private fun shareText(context: Context, title: String, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(i, "Compartir texto").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
