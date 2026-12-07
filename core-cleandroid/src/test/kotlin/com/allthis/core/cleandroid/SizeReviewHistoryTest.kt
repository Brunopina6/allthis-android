package com.allthis.core.cleandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeFormatTest {
    @Test fun formatosDeTamano() {
        assertEquals("0 B", SizeFormat.bytes(0))
        assertEquals("1023 B", SizeFormat.bytes(1023))
        assertEquals("1,0 KB", SizeFormat.bytes(1024))
        assertEquals("1,5 KB", SizeFormat.bytes(1536))
        assertEquals("10 KB", SizeFormat.bytes(10 * 1024))
        assertEquals("512 KB", SizeFormat.bytes(512 * 1024))
        assertEquals("1,0 MB", SizeFormat.bytes(1024L * 1024 - 1)) // no «1024 KB»
        assertEquals("1,5 MB", SizeFormat.bytes(1_572_864))
        assertEquals("250 MB", SizeFormat.bytes(250L * 1024 * 1024))
        assertEquals("1,00 GB", SizeFormat.bytes(1L shl 30))
        assertEquals("119,24 GB", SizeFormat.bytes(128_035_676_160))
        assertEquals("2,00 TB", SizeFormat.bytes(2L shl 40))
        assertEquals("—", SizeFormat.bytes(-1))
    }

    @Test fun realFrenteAEstimado() {
        assertEquals("1,5 MB", SizeFormat.of(1_572_864, real = true))
        assertEquals("≈ 1,5 MB", SizeFormat.of(1_572_864, real = false))
        assertEquals("No disponible", SizeFormat.of(null, real = true))
        assertEquals("—", SizeFormat.estimated(-5))
    }

    @Test fun porcentajesYDiferencias() {
        assertEquals(0, SizeFormat.percent(10, 0))
        assertEquals(0, SizeFormat.percent(-1, 100))
        assertEquals(50, SizeFormat.percent(50, 100))
        assertEquals(100, SizeFormat.percent(500, 100))
        assertEquals(33, SizeFormat.percent(1, 3))
        assertEquals("sin cambios", SizeFormat.delta(100, 100))
        assertEquals("+1,0 KB", SizeFormat.delta(0, 1024))
        assertEquals("−1,0 KB", SizeFormat.delta(1024, 0))
    }
}

class ReviewAndHistoryTest {
    private fun item(id: String, location: String, ctx: CandidateContext = CandidateContext.NONE) =
        ReviewItem(id, 1000, PolicyEngine.classify(Candidate(location, null, 1000, context = ctx)))

    @Test fun revisionUnoAUnoConDeshacer() {
        val s = ReviewSession(listOf(item("1", "Movies/a.mp4"), item("2", "DCIM/Camera/b.jpg"), item("3", "Download/c.jpg"), item("4", "Movies/../DCIM/d.jpg")))
        // Lo protegido y lo rechazado no entra en la revisión.
        assertEquals(listOf("1", "3"), s.items.map { it.id })
        assertEquals("1", s.current!!.id)
        assertTrue(s.trash())
        assertEquals("3", s.current!!.id)
        assertTrue(s.keep())
        assertTrue(s.finished)
        assertFalse(s.trash()) // ya no queda nada
        assertEquals(listOf("1"), s.toTrash.map { it.id })
        // Deshacer «conservar» y luego «papelera»: todo vuelve a estar sin decidir.
        assertEquals("3", s.undo()!!.id)
        assertEquals("1", s.undo()!!.id)
        assertNull(s.undo())
        assertTrue(s.toTrash.isEmpty())
        assertEquals("1", s.current!!.id)
        s.keep(); s.trash()
        assertEquals(listOf("3"), s.toTrash.map { it.id })
        assertEquals(1000L, s.toTrashBytes)
    }

    @Test fun loteDesmarcableSoloConLoQueTieneAccion() {
        val items = listOf(
            item("dup", "Movies/a (1).mp4", CandidateContext.DUPLICATE_EXTRA_COPY), // seguro regenerable → marcado
            item("rev", "Movies/b.mp4"),                                               // revisión → sin marcar
            item("dcim", "DCIM/Camera/c.jpg", CandidateContext.DUPLICATE_EXTRA_COPY),  // protegido → nunca
            item("unk", "Otra/d.mp4"),                                                 // desconocido → nunca
            item("sym", "Movies/e.mp4").copy(verdict = PolicyEngine.classify(Candidate("Movies/e.mp4", isSymlink = true))),
        )
        val sel = TrashSelection(items)
        assertEquals(listOf("dup"), sel.chosen.map { it.id })
        assertTrue(sel.toggle("dup")); assertTrue(sel.chosen.isEmpty()) // desmarcable
        assertTrue(sel.toggle("rev")); assertEquals(listOf("rev"), sel.chosen.map { it.id })
        assertFalse(sel.toggle("dcim")); assertFalse(sel.toggle("unk")); assertFalse(sel.toggle("sym")); assertFalse(sel.toggle("no-existe"))
        assertFalse(sel.isSelected("dcim"))
        // La barrera final quita cualquier cosa sin acción aunque llegue por otro camino.
        assertEquals(listOf("dup", "rev"), TrashGuard.allowed(items).map { it.id })
        assertEquals(TrashGuard.MAX_PER_REQUEST, TrashGuard.allowed((1..500).map { item("m$it", "Movies/m$it.mp4") }).size)
    }

    @Test fun historialSinRutasYTolerante() {
        val r = AnalysisRecord(1_765_000_000_000, 128_000_000_000, 20_000_000_000, null, 0, 0, 12, 3)
        val line = HistoryCodec.encode(r)
        assertFalse(line.contains("/"))
        assertEquals(r, HistoryCodec.decode(line))
        val text = listOf(line, "basura", "2;1;2;3;;0;0;0;0", HistoryCodec.encode(r.copy(atMillis = r.atMillis + 1000, freeAfterBytes = 21_000_000_000)), "1;-5;1;1;;0;0;0;0").joinToString("\n")
        val all = HistoryCodec.decodeAll(text)
        assertEquals(2, all.size)
        assertEquals(r.atMillis + 1000, all.first().atMillis) // el más reciente primero
        val updated = HistoryCodec.withTrash(all, 4, 4096, 21_500_000_000)
        assertEquals(4, updated.first().trashedCount)
        assertEquals(21_500_000_000, updated.first().freeAfterBytes)
        assertEquals(0, updated.last().trashedCount)
        assertTrue(HistoryCodec.withTrash(emptyList(), 1, 1, 1).isEmpty())
        // Se guarda un máximo de entradas.
        val many = (1..100).map { r.copy(atMillis = r.atMillis + it) }
        assertEquals(HistoryCodec.MAX_ENTRIES, HistoryCodec.decodeAll(HistoryCodec.encodeAll(many)).size)
    }

    @Test fun versionesDeApk() {
        assertEquals(ApkStatus.UNREADABLE, Apks.status(null, 3, 3))
        assertEquals(ApkStatus.UNREADABLE, Apks.status("com.x", null, 3))
        assertEquals(ApkStatus.NOT_INSTALLED, Apks.status("com.x", 3, null))
        assertEquals(ApkStatus.SAME_AS_INSTALLED, Apks.status("com.x", 3, 3))
        assertEquals(ApkStatus.OLDER_THAN_INSTALLED, Apks.status("com.x", 2, 3))
        assertEquals(ApkStatus.NEWER_THAN_INSTALLED, Apks.status("com.x", 4, 3))
        assertEquals(CandidateContext.APK_ALREADY_INSTALLED, Apks.context(ApkStatus.OLDER_THAN_INSTALLED))
        assertEquals(CandidateContext.APK_OTHER, Apks.context(ApkStatus.UNREADABLE))
        // Un APK ilegible o sin instalar nunca se preselecciona.
        assertFalse(PolicyEngine.classify(Candidate("Download/x.apk", context = Apks.context(ApkStatus.UNREADABLE))).preselected)
        assertTrue(PolicyEngine.classify(Candidate("Download/x.apk", context = Apks.context(ApkStatus.SAME_AS_INSTALLED))).preselected)
    }
}
