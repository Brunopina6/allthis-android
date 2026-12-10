package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

// «Importar audio» en la Grabadora (10-dic, plan 3.4 «Notas de voz», hueco 28). Las notas de voz de Android están en su carpeta
// privada y no van en la copia .allthis: Android las saca con «Exportar todas (ZIP)» (m4a + txt con la transcripción) y aquí se
// importan. También sirve para cualquier audio suelto (m4a, mp3, wav…) y su .txt. Dentro de LiveContainer el selector deja elegir
// cualquier archivo (LiveContainer, TweakLoader/DocumentPicker.m), así que se comprueba cada uno por su extensión y abriéndolo con
// el reproductor de iOS (AVAudioPlayer): lo que no se puede reproducir no se guarda.

/** ¿Se puede reproducir este audio? Su duración en segundos, o null si no (iPhone: AVAudioPlayer; escritorio: doble). */
expect object AudioProbe {
    fun duration(absPath: String): Double?
}

object VoiceImport {
    val audioExt = setOf("m4a", "mp3", "wav", "aac", "caf", "aif", "aiff")
    /** Formatos de WhatsApp y otros que iOS no reproduce con AVAudioPlayer: se rechazan diciéndolo. */
    val refusedExt = setOf("opus", "ogg", "oga", "webm", "amr", "3gp", "wma", "flac")
    internal const val MAX_ZIP = 500L * 1024 * 1024
    internal const val MAX_TEXT = 200_000
    internal const val DIR = "Grabaciones"

    enum class Kind { AUDIO, TEXT, ZIP, REFUSED, OTHER }

    fun kind(name: String): Kind = when (val e = name.substringAfterLast('.', "").lowercase()) {
        in audioExt -> Kind.AUDIO
        "txt" -> Kind.TEXT
        "zip" -> Kind.ZIP
        in refusedExt -> Kind.REFUSED
        else -> Kind.OTHER
    }

    /** Nombre sin carpeta ni extensión: «Grabaciones/Nota de voz 5-12-2026 18.30.m4a» → «Nota de voz 5-12-2026 18.30». */
    fun baseName(name: String): String = name.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')

    private val androidName = Regex("^Nota de voz (\\d{1,2})-(\\d{1,2})-(\\d{4}) (\\d{1,2})\\.(\\d{2})(?: \\(\\d+\\))?$")

    /**
     * Fecha del nombre que pone Android («Nota de voz d-M-yyyy HH.mm», con « (2)» si se repite), en la hora del iPhone. Null si el
     * nombre no es ese o la fecha no existe (nunca se inventa).
     */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun dateFromName(name: String, zone: TimeZone = TimeZone.currentSystemDefault()): Long? {
        val m = androidName.find(baseName(name).trim()) ?: return null
        val (d, mo, y, h, mi) = m.destructured
        return runCatching {
            LocalDateTime(LocalDate(y.toInt(), mo.toInt(), d.toInt()), LocalTime(h.toInt(), mi.toInt())).toInstant(zone).toEpochMilliseconds()
        }.getOrNull()
    }

    /** Un audio que entrará: de un archivo suelto ([path]) o de una entrada del ZIP ([zip] + [entry]). */
    private class Candidate(val name: String, val path: String? = null, val zip: ZipFileReader? = null, val entry: ZipFileReader.Entry? = null)

    /** Lo preparado fuera del hilo principal: los archivos ya copiados y comprobados, para anotar con [apply]. */
    class Plan(val files: List<StoredFile>, val duplicates: Int, val refused: List<String>, val lonelyTexts: Int) {
        val transcripts get() = files.count { it.text.isNotBlank() }
    }

    /**
     * Prepara la importación de [paths] (rutas absolutas que dio el selector): abre los ZIP, empareja cada audio con su .txt por el
     * nombre, salta lo que ya estaba (mismo nombre y misma fecha) y copia cada audio a `Grabaciones/`. Fuera del hilo principal.
     */
    fun prepare(paths: List<String>, existing: List<StoredFile>, now: Long, zone: TimeZone = TimeZone.currentSystemDefault()): Plan {
        val docs = AppDisk.documents()
        val audios = ArrayList<Candidate>()
        val texts = HashMap<String, String>()
        val refused = ArrayList<String>()
        fun refuse(name: String, why: String) { refused += "«${baseName(name)}.${name.substringAfterLast('.', "")}»: $why" }
        for (p in paths) {
            val name = p.substringAfterLast('/')
            when (kind(name)) {
                Kind.AUDIO -> audios += Candidate(name, path = p)
                Kind.TEXT -> AppDisk.readText(p)?.let { texts[baseName(name)] = it.take(MAX_TEXT).trim() }
                Kind.REFUSED -> refuse(name, "iOS no reproduce este formato (pasa con los audios de WhatsApp). Conviértelo a m4a o mp3.")
                Kind.OTHER -> refuse(name, "no es un audio ni un texto.")
                Kind.ZIP -> {
                    val size = AppDisk.size(p) ?: 0L
                    if (size > MAX_ZIP) { refuse(name, "el ZIP pasa de ${MAX_ZIP / (1024 * 1024)} MB. Expórtalo en varias partes."); continue }
                    val z = ZipFileReader(size) { off, len -> AppDisk.read(p, off, len) }
                    val entries = runCatching { z.entries() }.getOrElse { refuse(name, "el ZIP está dañado."); continue }
                    for (e in entries) {
                        val en = e.name.substringAfterLast('/')
                        if (e.name.endsWith("/") || en.startsWith(".") || e.name.startsWith("__MACOSX")) continue
                        when (kind(en)) {
                            Kind.AUDIO -> audios += Candidate(en, zip = z, entry = e)
                            Kind.TEXT -> if (e.size <= MAX_TEXT * 4L) runCatching { z.readSmall(e).decodeToString() }.getOrNull()?.let { texts[baseName(en)] = it.take(MAX_TEXT).trim() }
                            Kind.REFUSED -> refuse(en, "iOS no reproduce este formato (pasa con los audios de WhatsApp). Conviértelo a m4a o mp3.")
                            else -> Unit
                        }
                    }
                }
            }
        }
        val out = ArrayList<StoredFile>()
        var dup = 0
        val used = HashSet<String>()
        audios.forEachIndexed { i, c ->
            val title = baseName(c.name).take(120)
            val at = dateFromName(c.name, zone) ?: now
            if (existing.any { it.kind == FileKind.VOICE && it.name == title && it.at == at } || !used.add("$title|$at")) { dup++; return@forEachIndexed }
            val ext = c.name.substringAfterLast('.').lowercase()
            val rel = "$DIR/importada-$now-$i.$ext"
            val abs = "$docs/$rel"
            val copied = when {
                c.path != null -> BackupDisk.copy(c.path, abs)
                c.zip != null && c.entry != null -> {
                    val partial = "$abs.partial"
                    BackupDisk.startFile(partial) && run {
                        val sink = FileSink(partial)
                        val ok = runCatching { c.zip.copy(c.entry, sink) && sink.flush() }.getOrDefault(false) && AppDisk.move(partial, abs)
                        if (!ok) runCatching { AppDisk.delete(partial) }
                        ok
                    }
                }
                else -> false
            }
            if (!copied) { refuse(c.name, "no se pudo copiar (¿falta espacio?)."); return@forEachIndexed }
            val secs = runCatching { AudioProbe.duration(abs) }.getOrNull()
            if (secs == null) {
                // Lo que iOS no puede reproducir no se guarda: se quita la copia que acabamos de hacer (el original sigue donde estaba).
                runCatching { AppDisk.delete(abs) }
                refuse(c.name, "el iPhone no puede reproducirlo (archivo dañado o formato no compatible).")
                return@forEachIndexed
            }
            out += StoredFile("", FileKind.VOICE, title, rel, at, seconds = secs, text = texts[baseName(c.name)].orEmpty())
        }
        val matched = out.map { it.name }.toSet() + audios.map { baseName(it.name) }
        return Plan(out, dup, refused, texts.keys.count { it !in matched })
    }

    /** En el hilo principal: anota las notas de voz preparadas. */
    fun apply(store: Store, plan: Plan) { plan.files.forEach { store.addFile(it) } }

    fun message(plan: Plan): String = buildString {
        val n = plan.files.size
        append(if (n == 0) "No se ha importado ninguna nota de voz." else "Importada${if (n == 1) "" else "s"} $n nota${if (n == 1) "" else "s"} de voz")
        if (n > 0) append(if (plan.transcripts > 0) " (${plan.transcripts} con su transcripción)." else ".")
        if (plan.duplicates > 0) append(" ${plan.duplicates} ya estaba${if (plan.duplicates == 1) "" else "n"}.")
        if (plan.lonelyTexts > 0) append(" ${plan.lonelyTexts} texto${if (plan.lonelyTexts == 1) "" else "s"} sin su audio no se ha${if (plan.lonelyTexts == 1) "" else "n"} usado.")
        if (plan.refused.isNotEmpty()) append("\nNo se importó:\n" + plan.refused.take(10).joinToString("\n") { "• $it" } +
            if (plan.refused.size > 10) "\n… y ${plan.refused.size - 10} más." else "")
    }

    /** Notas de voz sin transcribir (para «Transcribir las que faltan»), las más antiguas primero. */
    fun untranscribed(files: List<StoredFile>): List<StoredFile> = files.filter { it.kind == FileKind.VOICE && it.text.isBlank() }.sortedBy { it.at }
}
