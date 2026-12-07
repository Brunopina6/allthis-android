package com.allthis.core.devicetools

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Analizadores con salidas SINTÉTICAS (no se ha conectado ningún equipo real). */
class ParsersTest {
    @Test fun pmListPackages() {
        val out = """
            package:com.netflix.ninja versionCode:1513
            package:org.xbmc.kodi versionCode:2100700
            WARNING: linker: something odd
            package:/data/app/~~x==/com.spotify.tv.android-1/base.apk=com.spotify.tv.android
            package:com.x;reboot versionCode:1
            package:org.xbmc.kodi versionCode:2100700
            package:com.android.egg
        """.trimIndent()
        val p = Parsers.packages(out)
        assertEquals(listOf("com.netflix.ninja", "org.xbmc.kodi", "com.spotify.tv.android", "com.android.egg"), p.map { it.name })
        assertEquals(1513L, p[0].versionCode)
        assertNull(p[3].versionCode)
        assertTrue(Parsers.containsPackage("package:com.android.egg\npackage:com.android.eggs", "com.android.egg"))
        assertFalse(Parsers.containsPackage("package:com.android.eggs", "com.android.egg"))
    }

    @Test fun getprop() {
        val out = """
            [ro.build.version.release]: [14]
            [ro.build.version.sdk]: [34]
            [ro.product.manufacturer]: [Ugoos]
            [ro.product.model]: [SK1]
            [ro.product.device]: [sk1]
            [persist.sys.timezone]: [Europe/Madrid]
            basura sin formato
            [vacía]: []
        """.trimIndent()
        val info = DeviceInfo.fromProps(Parsers.getprop(out))
        assertEquals("Ugoos", info.manufacturer)
        assertEquals("SK1", info.model)
        assertEquals("14", info.androidVersion)
        assertEquals(34, info.sdk)
        assertEquals("Ugoos SK1", info.title)
        assertEquals("Equipo Android", DeviceInfo.fromProps(emptyMap()).title)
    }

    @Test fun dumpsysPackage() {
        val out = """
            Packages:
              Package [org.xbmc.kodi] (abc):
                versionCode=2100700 minSdk=21 targetSdk=33
                versionName=21.0
                User 0: ceDataInode=1 installed=true hidden=false suspended=false distractionFlags=0 stopped=false notLaunched=false enabled=3 instant=false
        """.trimIndent()
        val d = Parsers.packageDetails(out)
        assertEquals("21.0", d.versionName)
        assertEquals(2100700L, d.versionCode)
        assertEquals(3, d.enabledState)
        assertEquals(PackageDetails(null, null, null), Parsers.packageDetails("Unable to find package: x"))
    }

    @Test fun diskstats() {
        val out = """
            Latency: 3ms [512B Data Write]
            Data-Free: 20000K / 50000K total = 40% free
            Package Names: ["org.xbmc.kodi","com.netflix.ninja","bad;name"]
            App Sizes: [100,200,300]
            App Data Sizes: [10,20,30]
            Cache Sizes: [1,2,3]
        """.trimIndent()
        val s = Parsers.diskStats(out)
        assertEquals(setOf("org.xbmc.kodi", "com.netflix.ninja"), s.keys)
        assertEquals(111L, s["org.xbmc.kodi"]!!.total)
        assertEquals(222L, s["com.netflix.ninja"]!!.total)
        assertTrue(Parsers.diskStats("Data-Free: 1K").isEmpty())
    }

    @Test fun memoriaCpuDiscoYTemperatura() {
        val mem = Parsers.memInfo("MemTotal:        3906000 kB\nMemFree:          100000 kB\nMemAvailable:    1953000 kB\n")!!
        assertEquals(3906000L, mem.totalKb); assertEquals(0.5f, mem.usedFraction, 0.001f)
        assertNull(Parsers.memInfo("permission denied"))

        val a = Parsers.cpuSample("cpu  100 0 100 700 100 0 0 0 0 0\ncpu0 1 2 3 4")!!
        val b = Parsers.cpuSample("cpu  200 0 200 1300 100 0 0 0 0 0\n")!!
        assertEquals(800L, a.idle); assertEquals(1000L, a.total)
        assertEquals(25, Parsers.cpuUsage(a, b))
        assertNull(Parsers.cpuUsage(b, a))

        val df = Parsers.df("Filesystem     1K-blocks    Used Available Use% Mounted on\n/dev/block/dm-5  25000000 5000000  20000000  20% /data\n")!!
        assertEquals(DiskUsage(25000000, 5000000, 20000000), df)
        assertEquals(DiskUsage(100, 40, 60), Parsers.df("Filesystem 1K-blocks Used Available Use% Mounted on\n/dev/block/very/long/name\n 100 40 60 40% /data"))
        assertNull(Parsers.df("df: /data: Permission denied"))

        val thermal = """
            Current temperatures from HAL:
            	Temperature{mValue=38.5, mType=3, mName=battery, mStatus=0}
            	Temperature{mValue=52.0, mType=0, mName=CPU, mStatus=0}
        """.trimIndent()
        assertEquals(52.0f, Parsers.temperature(thermal, null)!!, 0.01f)
        assertEquals(41.5f, Parsers.temperature("nada", "41500")!!, 0.01f)
        assertNull(Parsers.temperature("Temperature{mValue=-273.0, mType=0, mName=CPU, mStatus=0}", "0"))
        assertNull(Parsers.temperature(null, null))
    }

    @Test fun capturaNegraYPng() {
        assertTrue(ScreenCheck.looksBlack(IntArray(1000) { 0xFF000000.toInt() }))
        assertTrue(ScreenCheck.looksBlack(IntArray(1000) { if (it == 0) -1 else 0xFF050505.toInt() }))
        assertFalse(ScreenCheck.looksBlack(IntArray(1000) { if (it % 10 == 0) -1 else 0xFF000000.toInt() }))
        assertTrue(ScreenCheck.isPng(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0)))
        assertFalse(ScreenCheck.isPng("error: no screen".toByteArray()))
    }
}

class AdbKeysAndDevicesTest {
    @Test fun clavePublicaEnFormatoDeAdbd() {
        val pkcs8 = AdbKeys.generatePkcs8()
        val pub = AdbKeys.publicKey(pkcs8)
        val struct = AdbKeys.adbStruct(pub)
        assertEquals(524, struct.size)
        val b = ByteBuffer.wrap(struct).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, b.getInt(0))
        val n0inv = b.getInt(4)
        val n0 = b.getInt(8)
        assertEquals(-1, n0inv * n0) // n0inv = −1/n[0] mod 2^32
        assertEquals(65537, b.getInt(520))
        // El módulo reconstruido de los 64 words coincide.
        val words = (0 until 64).map { b.getInt(8 + it * 4).toLong() and 0xFFFFFFFFL }
        val n = words.reversed().fold(BigInteger.ZERO) { acc, w -> acc.shiftLeft(32).add(BigInteger.valueOf(w)) }
        assertEquals(pub.modulus, n)

        val line = AdbKeys.adbPublicKeyLine(pub)
        assertArrayEquals(struct, Base64.getDecoder().decode(line.substringBefore(' ')))
        assertTrue(line.endsWith(" AllThis@movil"))
        val bytes = AdbKeys.adbPublicKeyBytes(pub)
        assertEquals(0.toByte(), bytes.last())
        val fp = AdbKeys.fingerprint(pub)
        assertTrue(fp, Regex("^([0-9A-F]{2}:){15}[0-9A-F]{2}$").matches(fp))
        // Derivar la pública de la privada guardada es estable.
        assertEquals(fp, AdbKeys.fingerprint(AdbKeys.publicKey(pkcs8)))
        assertFalse(fp == AdbKeys.fingerprint(AdbKeys.publicKey(AdbKeys.generatePkcs8())))
    }

    @Test fun listaDeEquiposIdaYVuelta() {
        val list = listOf(
            SavedDevice("a1b2c3d4", "Salón\tTV\n", "192.168.1.50", 5555, "Ugoos", "SK1", "14", 1_700_000_000_000, true),
            SavedDevice("ffff0000", "Cuarto", "10.0.0.9", 5555),
        )
        val back = DeviceCodec.decode(DeviceCodec.encode(list))
        assertEquals(2, back.size)
        assertEquals("Salón TV", back[0].alias)
        assertEquals(list[1], back[1])
        assertEquals("Ugoos SK1 · Android 14", back[0].subtitle)
        // Líneas dañadas o con IP pública se ignoran sin perder las demás.
        val tampered = DeviceCodec.encode(list) + "zz\tx\t8.8.8.8\t5555\t\t\t\t\t0\nbad line\n"
        assertEquals(2, DeviceCodec.decode(tampered).size)
        assertEquals(0, DeviceCodec.decode(DeviceCodec.encode(listOf(list[0].copy(host = "8.8.8.8")))).size)
    }
}

class MiniJsonTest {
    @Test fun leeYRechaza() {
        val v = MiniJson.parse("""{"a":[1,2.5,"xé\n",true,null,{}],"b":{"c":"d"}}""") as Map<*, *>
        assertEquals(listOf(1L, 2.5, "xé\n", true, null, emptyMap<String, Any>()), v["a"])
        listOf("{", "[1,]", "{\"a\" 1}", "\"abc", "{} x", "nul", "[" .repeat(40) + "]".repeat(40)).forEach {
            try { MiniJson.parse(it); throw AssertionError("Aceptó $it") } catch (_: MiniJson.ParseException) { }
        }
        assertNotNull(MiniJson.parse("[]"))
    }
}
