package com.allthis.core.devicetools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Constructor de comandos: solo lista blanca, argumentos validados y sin inyección de shell. */
class CommandBuilderTest {
    private val injections = listOf(
        "com.x;reboot", "com.x && rm -rf /", "com.x|sh", "com.x`id`", "com.x\$(id)", "com.x\nreboot", "com.x reboot",
        "com.x'", "com.x\"", "../../etc", "-f", "--user", "com..x", ".com.x", "com.x.", "1com.x", "com.1x", "comx",
        "com.x>/sdcard/a", "com.x\u0000", "com.ｘ", "",
    )

    @Test fun losNombresDePaqueteSeValidanConRegexEstricta() {
        listOf("com.android.egg", "cm.aptoidetv.pt", "com.google.android.tvlauncher", "a.b", "com.x_y.Z9").forEach { assertTrue(it, PackageName.isValid(it)) }
        injections.forEach { assertFalse("«$it» no puede pasar", PackageName.isValid(it)) }
    }

    @Test fun ningunComandoDePaqueteAceptaInyeccion() {
        val builders: List<(String) -> ShellCommand> = listOf(
            AdbCommands::disableUser, AdbCommands::enable, AdbCommands::forceStop, AdbCommands::uninstallUserApp,
            AdbCommands::dumpsysPackage, AdbCommands::disabledFilter, AdbCommands::enabledFilter, { AdbCommands.launch(it, true) },
        )
        for (b in builders) for (bad in injections) {
            try { b(bad); fail("Aceptó «$bad»") } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun comandosExactos() {
        assertEquals("pm disable-user --user 0 com.android.egg", AdbCommands.disableUser("com.android.egg").text)
        assertEquals("pm enable com.android.egg", AdbCommands.enable("com.android.egg").text)
        assertEquals("am force-stop com.x.y", AdbCommands.forceStop("com.x.y").text)
        assertEquals("input keyevent 23", AdbCommands.keyEvent(TvKey.OK).text)
        assertEquals("input keyevent 164", AdbCommands.keyEvent(TvKey.MUTE).text)
        assertEquals("pm list packages -3 --show-versioncode", AdbCommands.listPackages(PackageScope.USER).text)
        assertEquals("pm list packages -s", AdbCommands.listPackages(PackageScope.SYSTEM, withVersions = false).text)
        assertEquals("monkey -p com.x.y -c android.intent.category.LEANBACK_LAUNCHER 1", AdbCommands.launch("com.x.y", true).text)
        assertEquals("pm list packages -d com.x.y", AdbCommands.disabledFilter("com.x.y").text)
    }

    @Test fun elTextoDelTecladoVaSiempreEntreComillasYSinPoderEncadenar() {
        assertEquals("input text hola%smundo", AdbCommands.inputText("hola mundo").text)
        val nasty = listOf("a;reboot", "x && reboot", "\$(reboot)", "`reboot`", "a|sh", "it's", "a\"b", "a>b", "*", "~/x", "a\\b")
        for (t in nasty) {
            val c = AdbCommands.inputText(t)
            assertEquals(listOf("input", "text"), c.argv.take(2))
            assertEquals(3, c.argv.size)
            // Interpretación POSIX del texto entrecomillado: debe dar exactamente un argumento igual al original.
            assertEquals(listOf("input", "text", t.replace(" ", "%s")), posixSplit(c.text))
        }
    }

    @Test fun textoNoAdmitido() {
        listOf("", "ñandú", "a\nreboot", "emoji 😀", "100%", "x".repeat(201), "tab\t").forEach {
            assertNotNull(it, TextInput.problem(it))
            try { AdbCommands.inputText(it); fail("Aceptó «$it»") } catch (_: IllegalArgumentException) { }
        }
        assertNull(TextInput.problem("Netflix 4K!"))
    }

    @Test fun laConsolaSoloTieneOrdenesDeLectura() {
        val forbidden = listOf("rm", "reboot", "pm uninstall", "disable", "enable", "install", "setprop", "settings put", "su", "sh", "chmod", "dd", "mount", "svc", "am ")
        DiagCommand.entries.forEach { d ->
            val t = d.command.text
            forbidden.forEach { f -> assertFalse("${d.name} contiene «$f»", t.split(' ').first() == f.trim() || t.contains(" $f ") || t.startsWith("$f ")) }
            assertTrue(d.name, d.argv.first() in setOf("getprop", "uptime", "df", "pm", "dumpsys"))
            if (d.argv.first() == "pm") assertEquals(listOf("pm", "list", "packages"), d.argv.take(3))
        }
    }

    @Test fun rutaDeDescargaSegura() {
        assertEquals("/sdcard/Download/peli.mkv", RemotePath.downloadTarget("peli.mkv"))
        assertEquals("/sdcard/Download/a_rm_-rf_x.txt", RemotePath.downloadTarget("a;rm -rf x.txt"))
        assertEquals("/sdcard/Download/txt", RemotePath.downloadTarget("a;rm -rf /.txt"))
        assertEquals("/sdcard/Download/passwd", RemotePath.downloadTarget("../../etc/passwd"))
        assertEquals("/sdcard/Download/archivo", RemotePath.downloadTarget(".."))
        assertEquals("/sdcard/Download/Pel_cula.mp4", RemotePath.downloadTarget("Película.mp4"))
        assertFalse(RemotePath.downloadTarget("\$(reboot)`id`'\";|&.txt").substringAfter("Download/").any { it in "\$`'\";|& /()" })
    }

    @Test fun soloSeDesinstalanAppsDeUsuario() {
        val user = setOf("com.netflix.ninja", "org.xbmc.kodi")
        assertTrue(UserAppGuard.canUninstall("org.xbmc.kodi", user))
        assertFalse(UserAppGuard.canUninstall("com.android.egg", user))
        assertFalse(UserAppGuard.canUninstall("org.xbmc.kodi;reboot", user + "org.xbmc.kodi;reboot"))
    }

    /** Separador de palabras POSIX mínimo (comillas simples, dobles y barra) para comprobar el entrecomillado. */
    private fun posixSplit(s: String): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var i = 0; var inWord = false
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\'' -> { inWord = true; val end = s.indexOf('\'', i + 1); cur.append(s, i + 1, end); i = end }
                c == '\\' -> { inWord = true; cur.append(s[i + 1]); i++ }
                c == ' ' -> { if (inWord) { out += cur.toString(); cur.clear(); inWord = false } }
                c in ";|&`\$<>()\"\n" -> fail("Metacarácter sin comillas en «$s»")
                else -> { inWord = true; cur.append(c) }
            }
            i++
        }
        if (inWord) out += cur.toString()
        return out
    }
}

class LanAddressTest {
    private fun ok(s: String) = (LanAddress.parse(s) as? LanAddress.Result.Ok)?.endpoint

    @Test fun ipPrivadasAceptadas() {
        assertEquals("192.168.1.50:5555", ok("192.168.1.50").toString())
        assertEquals("10.0.0.7:5555", ok(" 10.0.0.7:5555 ").toString())
        assertEquals("172.16.4.2:5037", ok("172.16.4.2:5037").toString())
        assertEquals("172.31.255.1:5555", ok("172.31.255.1").toString())
    }

    @Test fun publicasYRarasRechazadas() {
        listOf(
            "8.8.8.8", "172.32.0.1", "172.15.0.1", "192.169.1.1", "127.0.0.1", "0.0.0.0", "169.254.1.1", "224.0.0.251",
            "255.255.255.255", "192.168.1.255", "11.0.0.1", "100.64.0.1", "192.168.1", "192.168.1.1.1", "192.168.01.1",
            "192.168.1.256", "192.168.1.5:0", "192.168.1.5:65536", "192.168.1.5:", "192.168.1.5:05555", "tv.local",
            "localhost", "::1", "fe80::1", "192.168.1.5:5555:1", "http://192.168.1.5", "192.168.1.5 ;reboot", "",
        ).forEach { assertTrue("«$it» debería rechazarse", LanAddress.parse(it) is LanAddress.Result.Error) }
    }

    @Test fun losRegistrosNuncaLlevanLaIpCompleta() {
        assertEquals("192.168.x.x", ok("192.168.1.50")!!.masked)
        assertEquals("equipo", LanAddress.mask("tv"))
        assertFalse(ok("10.1.2.3")!!.masked.contains("2.3"))
    }

    @Test fun descubiertoPasaElMismoFiltro() {
        assertNotNull(LanAddress.fromDiscovered("192.168.1.9", 5555))
        assertNull(LanAddress.fromDiscovered("8.8.8.8", 5555))
        assertNull(LanAddress.fromDiscovered("fe80::1%wlan0", 5555))
    }
}
