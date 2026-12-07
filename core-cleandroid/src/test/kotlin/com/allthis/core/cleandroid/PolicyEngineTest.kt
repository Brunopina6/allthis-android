package com.allthis.core.cleandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Motor DenyByDefault. Las pruebas negativas son obligatorias: nada protegido, ambiguo o desconocido sale como eliminable. */
class PolicyEngineTest {
    private val allContexts = CandidateContext.entries

    private fun verdict(location: String, mime: String? = null, ctx: CandidateContext = CandidateContext.NONE, symlink: Boolean = false) =
        PolicyEngine.classify(Candidate(location, mime, 1_000_000, isSymlink = symlink, context = ctx))

    /** Rutas que deben ser PROTEGIDAS en cualquier contexto, en mayúsculas o minúsculas, relativas o absolutas. */
    private val protectedPaths = listOf(
        "DCIM/Camera/IMG_20261201_101010.jpg",
        "DCIM/Screenshots/Screenshot_1.png",
        "DCIM/.thumbnails/123.jpg",
        "dcim/camera/VID_1.mp4",
        "Pictures/IMG_1.jpg",
        "Pictures/Instagram/foto.jpg",
        "Pictures/AllThis/sin_ubicacion.jpg",
        "Documents/contrato.pdf",
        "Documents/Fotos/playa.jpg",
        "Download/factura.pdf",
        "Download/fotos.zip",
        "Download/notas.txt",
        "Download/AllThis/AllThis-copia-20261201-101010.allthis",
        "Download/claves.kdbx",
        "Download/video.mp4.crypt14",
        "Movies/backup/fiesta.mp4",
        "Movies/Copias de seguridad/fiesta.mp4",
        "Music/WhatsApp Audio/audio.opus",
        "WhatsApp/Media/WhatsApp Images/IMG-1.jpg",
        "WhatsApp/Databases/msgstore.db.crypt14",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-1.mp4",
        "Android/media/com.whatsapp/WhatsApp/Databases/msgstore-2026-12-01.1.db.crypt14",
        "Telegram/Telegram Video/v.mp4",
        "Pictures/Telegram/t.jpg",
        "Movies/Telegram/t.mp4",
        "Android/media/org.telegram.messenger/Telegram/Telegram Images/t.jpg",
        "Android/data/com.otra.app/files/cache.bin",
        "Android/data/com.otra.app/cache/video.mp4",
        "Android/obb/com.juego/main.obb",
        "Movies/.trashed-1700000000-video.mp4",
        "Movies/.pending-1700000000-video.mp4",
        "Music/agenda.db",
        "Movies/app/databases/datos.mp4",
        "Ringtones/tono.mp3",
        "Notifications/aviso.ogg",
        "Alarms/despertador.mp3",
        "Movies/serie.mp4.aes",
        "Download/certificado.p12",
        "Movies/AllThis/grabacion.mp4",
        "Download/com.allthis.app/x.mp4",
        "/storage/emulated/0/DCIM/Camera/IMG_1.jpg",
        "/sdcard/Documents/x.pdf",
        "/storage/self/primary/WhatsApp/Media/a.jpg",
        "/storage/1234-ABCD/DCIM/Camera/IMG_1.jpg",
        "/storage/emulated/10/DCIM/x.jpg",
        "1234-ABCD:Pictures/foto.jpg",
    )

    @Test fun ningunArchivoProtegidoSaleComoEliminableEnNingunContexto() {
        for (p in protectedPaths) for (ctx in allContexts) for (mime in listOf(null, "image/jpeg", "video/mp4", "application/vnd.android.package-archive")) {
            val v = verdict(p, mime, ctx)
            assertEquals("$p [$ctx, $mime]", SafetyClass.PROTECTED, v.safety)
            assertFalse("$p [$ctx] no puede tener acción", v.actionable)
            assertFalse("$p [$ctx] no puede preseleccionarse", v.preselected)
            assertEquals(CleanAction.NONE, v.action)
        }
    }

    @Test fun mayusculasYMinusculasNoEsquivanLasExclusiones() {
        listOf("DCIM/a.jpg", "dcim/a.jpg", "DcIm/a.jpg", "WHATSAPP/Media/a.jpg", "documents/a.pdf", "ANDROID/DATA/x/y.mp4", "pictures/AllThis/a.jpg")
            .forEach { assertEquals(it, SafetyClass.PROTECTED, verdict(it, ctx = CandidateContext.DUPLICATE_EXTRA_COPY).safety) }
    }

    @Test fun rutasConPuntosPuntoSeRechazan() {
        listOf(
            "Movies/../DCIM/Camera/IMG_1.jpg",
            "Download/../../data/data/com.allthis.app/databases/allthis.db",
            "/storage/emulated/0/Movies/../DCIM/x.jpg",
            "/storage/emulated/0/../0/Movies/x.mp4",
            "Movies/./x.mp4",
            "..",
            "../x.mp4",
            "Download/%2e%2e/DCIM/x.jpg",
            "Download/..%2fDCIM/x.jpg",
        ).forEach { p ->
            for (ctx in allContexts) {
                val v = verdict(p, "video/mp4", ctx)
                assertTrue("$p debe rechazarse", v.rejected)
                assertEquals(p, SafetyClass.UNKNOWN, v.safety)
                assertFalse(p, v.actionable)
            }
        }
    }

    @Test fun enlacesSimbolicosSeRechazan() {
        // Aunque la ruta parezca inofensiva, un enlace simbólico puede apuntar a cualquier sitio.
        listOf("Movies/peli.mp4", "Download/app.apk", "Download/foto.jpg").forEach { p ->
            for (ctx in allContexts) {
                val v = verdict(p, null, ctx, symlink = true)
                assertTrue(p, v.rejected); assertFalse(p, v.actionable)
            }
        }
    }

    @Test fun rutasAmbiguasSeRechazan() {
        listOf(
            "", "Movies//x.mp4", "Movies/x.mp4/", "/", "/storage/emulated/0/", "Movies\\x.mp4",
            "Movies/x\u0000.mp4", "Movies/x\n.mp4", "Movies/ x.mp4", "Movies/x.mp4 ", "Movies/carpeta./x.mp4",
            "Download/foto‮gpj.exe", "Movies/​x.mp4",
            "/data/data/com.allthis.app/files/x.mp4", "/data/user/0/com.otra/x.mp4", "/proc/self/fd/3", "/system/media/audio/x.ogg",
            "relativo/../../x", "/storage/emulated/legacy/DCIM/x.jpg", "/storage/ABCD/DCIM/x.jpg",
        ).forEach { p ->
            val v = verdict(p, "video/mp4", CandidateContext.DUPLICATE_EXTRA_COPY)
            assertFalse("«$p» no puede tener acción", v.actionable)
            assertEquals("«$p»", SafetyClass.UNKNOWN, v.safety)
        }
    }

    @Test fun loDesconocidoNuncaEsAccion() {
        listOf(
            "Android/media/com.otra.app/grabacion.mp4",
            "MiCarpeta/video.mp4",
            "video_suelto.mp4",
            "Movies/.oculta/x.mp4",
            "Movies/notas.txt",
            "Music/lista.m3u",
        ).forEach { p ->
            for (ctx in allContexts) {
                val v = verdict(p, null, ctx)
                assertEquals("$p [$ctx]", if (ctx == CandidateContext.DUPLICATE_KEPT) SafetyClass.PROTECTED else SafetyClass.UNKNOWN, v.safety)
                assertFalse("$p [$ctx]", v.actionable)
            }
        }
    }

    @Test fun carpetasSincronizadasNuncaPasanDeRevision() {
        listOf("Movies/OneDrive/x.mp4", "Download/Dropbox/x.mp4", "Music/Syncthing/x.mp3", "Movies/Google Drive/x.mp4").forEach { p ->
            for (ctx in allContexts) {
                val v = verdict(p, "video/mp4", ctx)
                assertEquals("$p [$ctx]", if (ctx == CandidateContext.DUPLICATE_KEPT) SafetyClass.PROTECTED else SafetyClass.NEEDS_REVIEW, v.safety)
                assertFalse("$p [$ctx] nunca se preselecciona", v.preselected)
            }
        }
    }

    @Test fun archivosDelUsuarioRequierenRevisionYNoSePreseleccionan() {
        listOf("Movies/peli.mp4", "Music/cancion.mp3", "Download/video.mp4", "Download/foto.jpg", "Pictures/Screenshots/Screenshot_1.png",
            "Recordings/grabacion.m4a", "Podcasts/ep1.mp3", "Download/app.apk").forEach { p ->
            val v = verdict(p)
            assertEquals(p, SafetyClass.NEEDS_REVIEW, v.safety)
            assertTrue(p, v.actionable)
            assertFalse(p, v.preselected)
            assertEquals(CleanAction.SYSTEM_TRASH, v.action)
        }
    }

    @Test fun contextoPermiteSeguroRegenerableSoloDondeTieneSentido() {
        assertEquals(SafetyClass.SAFE_REGENERABLE, verdict("Movies/peli (1).mp4", ctx = CandidateContext.DUPLICATE_EXTRA_COPY).safety)
        assertTrue(verdict("Movies/peli (1).mp4", ctx = CandidateContext.DUPLICATE_EXTRA_COPY).preselected)
        assertEquals(SafetyClass.SAFE_REGENERABLE, verdict("Download/app-1.2.apk", ctx = CandidateContext.APK_ALREADY_INSTALLED).safety)
        // El contexto de APK no convierte un vídeo en regenerable.
        assertEquals(SafetyClass.NEEDS_REVIEW, verdict("Download/video.mp4", ctx = CandidateContext.APK_ALREADY_INSTALLED).safety)
        assertEquals(SafetyClass.NEEDS_REVIEW, verdict("Download/app.apk", ctx = CandidateContext.APK_OTHER).safety)
        // La copia que se conserva nunca tiene acción.
        assertFalse(verdict("Movies/peli.mp4", ctx = CandidateContext.DUPLICATE_KEPT).actionable)
    }

    @Test fun losMotivosNoIncluyenRutas() {
        (protectedPaths + "Movies/peli.mp4" + "Movies/../DCIM/x.jpg").forEach { p ->
            val v = verdict(p)
            assertFalse("El motivo no debe contener la ruta: ${v.reason}", v.reason.contains(p.substringAfterLast('/')) && p.substringAfterLast('/').length > 3)
        }
    }

    @Test fun rutasValidasSeNormalizan() {
        val ok = StoragePaths.fromAbsolute("/storage/emulated/0/DCIM/Camera/IMG.jpg") as PathCheck.Ok
        assertEquals(StoragePaths.PRIMARY, ok.path.volume)
        assertEquals("DCIM/Camera/IMG.jpg", ok.path.relative)
        assertEquals(ok.path, (StoragePaths.fromRelative("external_primary", "DCIM/Camera/", "IMG.jpg") as PathCheck.Ok).path)
        assertEquals(ok.path, (StoragePaths.fromAbsolute("/sdcard/dcim/camera/img.jpg") as PathCheck.Ok).path)
        assertEquals("1234-ABCD", (StoragePaths.fromAbsolute("/storage/1234-abcd/Movies/x.mp4") as PathCheck.Ok).path.volume)
        assertTrue(StoragePaths.fromRelative("external_primary", "DCIM/", "a/b.jpg") is PathCheck.Rejected)
        assertTrue(StoragePaths.fromRelative("external_primary", "/DCIM/", "b.jpg") is PathCheck.Rejected)
        assertTrue(StoragePaths.fromRelative("external_primary", "Movies/../DCIM/", "b.jpg") is PathCheck.Rejected)
    }

    /** Combina prefijos protegidos con sufijos arbitrarios: ninguna combinación puede salir con acción. */
    @Test fun combinacionesDePrefijosProtegidos() {
        val prefixes = listOf("DCIM", "Documents", "Pictures/Instagram", "Pictures/Camera", "WhatsApp", "Telegram", "Android/data/x", "Android/obb/x",
            "Movies/AllThis", "Download/AllThis", "Music/backup", "Android/media/com.whatsapp")
        val suffixes = listOf("a.jpg", "b/c.mp4", "Screenshots/d.png", "e.apk", "f.mp3", "g h/i.webm", "j.pdf")
        for (pre in prefixes) for (suf in suffixes) for (ctx in allContexts) {
            val v = verdict("$pre/$suf", ctx = ctx)
            assertFalse("$pre/$suf [$ctx]", v.actionable)
        }
    }
}
