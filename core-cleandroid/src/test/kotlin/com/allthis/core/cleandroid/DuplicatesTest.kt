package com.allthis.core.cleandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** Duplicados con archivos sintéticos en un directorio temporal: por contenido (SHA-256), nunca por nombre. */
class DuplicatesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val small = DuplicateLimits(minSizeBytes = 1)

    /** Simula el almacenamiento compartido: [rel] es la ruta relativa («Movies/a.mp4») y el archivo vive en la carpeta temporal. */
    private fun file(rel: String, bytes: ByteArray, modified: Long = 1_000): Pair<FileEntry, File> {
        val f = File(tmp.root, rel).apply { parentFile.mkdirs(); writeBytes(bytes); setLastModified(modified) }
        return FileEntry(rel, rel, f.length(), modified, null) to f
    }

    private fun scan(vararg files: Pair<FileEntry, File>, limits: DuplicateLimits = small, cancel: () -> Boolean = { false }): DuplicateScan {
        val map = files.associate { it.first.id to it.second }
        return DuplicateFinder.find(files.map { it.first }, limits, open = { e -> map[e.id]?.inputStream() }, isCancelled = cancel)
    }

    private fun bytes(n: Int, seed: Int) = ByteArray(n) { ((it * 31 + seed) % 251).toByte() }

    @Test fun agrupaPorContenidoNoPorNombre() {
        val a = file("Movies/peli.mp4", bytes(200_000, 1), 100)
        val b = file("Download/copia_con_otro_nombre.mp4", bytes(200_000, 1), 200)
        val c = file("Movies/peli (1).mp4", bytes(200_000, 2), 300) // mismo tamaño y casi mismo nombre, contenido distinto
        val d = file("Music/peli.mp4", bytes(1234, 1), 400)          // mismo nombre, otro tamaño
        val r = scan(a, b, c, d)
        assertEquals(1, r.groups.size)
        assertEquals(setOf("Movies/peli.mp4", "Download/copia_con_otro_nombre.mp4"), r.groups.single().members.map { it.id }.toSet())
        assertEquals(200_000L, r.groups.single().extraBytes)
        // Solo se calcula el hash de los que comparten tamaño (d no se lee).
        assertEquals(3, r.hashedFiles)
        assertFalse(r.truncated); assertFalse(r.cancelled)
    }

    @Test fun hashSha256Correcto() {
        val data = bytes(300_000, 7)
        val expected = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        assertEquals(expected, DuplicateFinder.sha256(data.inputStream(), data.size.toLong()))
        // Si el archivo cambió de tamaño mientras se leía, no hay hash (no se agrupa).
        assertNull(DuplicateFinder.sha256(data.inputStream(), data.size + 1L))
        assertNull(DuplicateFinder.sha256(data.inputStream(), data.size - 1L))
    }

    @Test fun cancelarDetieneElAnalisisSinResultadosAMedias() {
        val files = (1..6).map { file("Movies/v$it.mp4", bytes(100_000, 1)) }.toTypedArray()
        var reads = 0
        val r = DuplicateFinder.find(files.map { it.first }, small, open = { e -> reads++; files.first { it.first.id == e.id }.second.inputStream() },
            isCancelled = { reads >= 2 })
        assertTrue(r.cancelled)
        assertTrue(r.groups.isEmpty())
        assertTrue(reads < 6)
    }

    @Test fun limitesDeArchivosYBytes() {
        val big = (1..3).map { file("Movies/g$it.mp4", bytes(50_000, 3)) }
        val other = (1..2).map { file("Music/s$it.mp3", bytes(10_000, 4)) }
        val r = scan(*(big + other).toTypedArray(), limits = DuplicateLimits(minSizeBytes = 1, maxFiles = 2))
        // El grupo de 3 no cabe en 2 archivos: se salta y se avisa; el de 2 sí.
        assertTrue(r.truncated)
        assertEquals(listOf(10_000L), r.groups.map { it.sizeBytes })
        val r2 = scan(*(big + other).toTypedArray(), limits = DuplicateLimits(minSizeBytes = 1, maxTotalBytes = 25_000))
        assertTrue(r2.truncated)
        assertEquals(listOf(10_000L), r2.groups.map { it.sizeBytes })
        // Por debajo del tamaño mínimo no se compara nada.
        assertTrue(scan(*other.toTypedArray(), limits = DuplicateLimits(minSizeBytes = 64 * 1024)).groups.isEmpty())
    }

    @Test fun archivosIlegiblesNoSeAgrupan() {
        val a = file("Movies/a.mp4", bytes(5000, 9)); val b = file("Movies/b.mp4", bytes(5000, 9))
        val r = DuplicateFinder.find(listOf(a.first, b.first), small, open = { e -> if (e.id == b.first.id) throw SecurityException("sin permiso") else a.second.inputStream() })
        assertEquals(1, r.unreadable)
        assertTrue(r.groups.isEmpty())
        val r2 = DuplicateFinder.find(listOf(a.first, b.first), small, open = { e -> if (e.id == b.first.id) null else a.second.inputStream() })
        assertEquals(1, r2.unreadable)
    }

    @Test fun elMismoArchivoDosVecesNoEsDuplicado() {
        val a = file("Movies/a.mp4", bytes(5000, 5))
        val r = DuplicateFinder.find(listOf(a.first, a.first, a.first.copy(id = "otro-id", location = "movies/A.mp4")), small, open = { a.second.inputStream() })
        assertTrue(r.groups.isEmpty())
    }

    @Test fun siempreSeConservaUnaCopiaLaMasAntiguaOLaElegida() {
        val a = file("Movies/peli.mp4", bytes(80_000, 6), 300)
        val b = file("Download/peli.mp4", bytes(80_000, 6), 100) // la más antigua
        val c = file("Movies/Otra/peli.mp4", bytes(80_000, 6), 200)
        val group = scan(a, b, c).groups.single()
        val plan = DuplicatePlanner.plan(group)
        assertEquals("Download/peli.mp4", plan.single { it.keep }.entry.id)
        assertFalse(plan.single { it.keep }.verdict.actionable)
        assertEquals(2, plan.count { !it.keep && it.verdict.actionable })
        assertTrue(plan.filter { !it.keep }.all { it.verdict.safety == SafetyClass.SAFE_REGENERABLE })
        assertEquals(160_000L, DuplicatePlanner.reclaimable(plan))
        // El usuario elige conservar otra.
        val plan2 = DuplicatePlanner.plan(group, keepId = "Movies/Otra/peli.mp4")
        assertEquals("Movies/Otra/peli.mp4", plan2.single { it.keep }.entry.id)
        assertEquals(1, plan2.count { it.keep })
        // Un id que no existe vuelve a la más antigua: nunca se queda el grupo sin copia.
        assertEquals("Download/peli.mp4", DuplicatePlanner.plan(group, keepId = "no-existe").single { it.keep }.entry.id)
    }

    @Test fun duplicadosEnCarpetasProtegidasOSincronizadas() {
        val dcim = file("DCIM/Camera/IMG_1.jpg", bytes(70_000, 8), 100)
        val wa = file("WhatsApp/Media/WhatsApp Images/IMG-1.jpg", bytes(70_000, 8), 200)
        val sync = file("Download/OneDrive/IMG_1.jpg", bytes(70_000, 8), 300)
        val dl = file("Download/IMG_1.jpg", bytes(70_000, 8), 400)
        val plan = DuplicatePlanner.plan(scan(dcim, wa, sync, dl).groups.single())
        fun v(id: String) = plan.single { it.entry.id == id }.verdict
        assertTrue(plan.single { it.keep }.entry.id.startsWith("DCIM"))
        assertEquals(SafetyClass.PROTECTED, v("WhatsApp/Media/WhatsApp Images/IMG-1.jpg").safety)
        assertFalse(v("WhatsApp/Media/WhatsApp Images/IMG-1.jpg").actionable)
        assertEquals(SafetyClass.NEEDS_REVIEW, v("Download/OneDrive/IMG_1.jpg").safety)
        assertFalse(v("Download/OneDrive/IMG_1.jpg").preselected)
        assertEquals(SafetyClass.SAFE_REGENERABLE, v("Download/IMG_1.jpg").safety)
        // Aunque la elegida para conservar sea la de Descargas, DCIM y WhatsApp siguen sin acción.
        val plan2 = DuplicatePlanner.plan(scan(dcim, wa, sync, dl).groups.single(), keepId = "Download/IMG_1.jpg")
        assertFalse(plan2.single { it.entry.id.startsWith("DCIM") }.verdict.actionable)
        assertFalse(plan2.single { it.entry.id.startsWith("WhatsApp") }.verdict.actionable)
    }

    /** Un grupo formado solo por copias protegidas no propone nada. */
    @Test fun grupoTodoProtegidoNoProponeNada() {
        val a = file("DCIM/Camera/a.jpg", bytes(9000, 2), 1); val b = file("Pictures/a.jpg", bytes(9000, 2), 2); val c = file("Documents/a.jpg", bytes(9000, 2), 3)
        val plan = DuplicatePlanner.plan(scan(a, b, c).groups.single())
        assertTrue(plan.none { it.verdict.actionable })
        assertEquals(0L, DuplicatePlanner.reclaimable(plan))
    }

    @Test fun enlaceSimbolicoRealSeDetectaYSeRechaza() {
        val target = file("DCIM/Camera/real.jpg", bytes(1000, 1)).second
        val link = File(tmp.root, "Movies/enlace.mp4").apply { parentFile.mkdirs() }
        val created = runCatching { Files.createSymbolicLink(link.toPath(), target.toPath()) }.isSuccess
        assumeTrue("Este sistema no permite crear enlaces simbólicos (Windows sin modo desarrollador)", created)
        val isLink = Files.isSymbolicLink(link.toPath())
        assertTrue(isLink)
        val v = PolicyEngine.classify(Candidate("Movies/enlace.mp4", "video/mp4", isSymlink = isLink, context = CandidateContext.DUPLICATE_EXTRA_COPY))
        assertTrue(v.rejected); assertFalse(v.actionable)
    }

}
