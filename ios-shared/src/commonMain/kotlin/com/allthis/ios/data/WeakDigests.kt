package com.allthis.ios.data

// SHA-1 (FIPS 180-4) y MD5 (RFC 1321) por partes, para la huella de CyberLab, como Android (`HashAlgo.SHA1` y `MD5`).
// Son débiles: valen para comparar con la huella que publica una web, no para seguridad. La pantalla lo avisa.

/** Bloques de 64 bytes con la longitud al final (común a SHA-1 y MD5; SHA-1 en big endian y MD5 en little endian). */
internal abstract class Block64Stream(private val bigEndian: Boolean) : StreamDigest {
    private val buf = ByteArray(64)
    private var used = 0
    private var total = 0L
    private var done = false

    protected abstract fun block(b: ByteArray)
    protected abstract fun output(): ByteArray

    override fun update(b: ByteArray, off: Int, len: Int) {
        check(!done)
        var i = off
        val end = off + len
        while (i < end) {
            val n = minOf(64 - used, end - i)
            b.copyInto(buf, used, i, i + n)
            used += n; i += n; total += n
            if (used == 64) { block(buf); used = 0 }
        }
    }

    fun digest(): ByteArray {
        if (!done) {
            val bits = total * 8
            buf[used++] = 0x80.toByte()
            if (used > 56) { buf.fill(0, used, 64); block(buf); used = 0 }
            buf.fill(0, used, 56)
            for (i in 0 until 8) buf[56 + i] = (bits ushr (if (bigEndian) 8 * (7 - i) else 8 * i)).toByte()
            block(buf)
            done = true
        }
        return output()
    }

    override fun hex(): String = FileHasher.hex(digest())
}

internal class Sha1Stream : Block64Stream(bigEndian = true) {
    private val h = intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476, 0xC3D2E1F0.toInt())
    private val w = IntArray(80)

    override fun block(b: ByteArray) {
        for (t in 0 until 16) w[t] = ((b[4 * t].toInt() and 255) shl 24) or ((b[4 * t + 1].toInt() and 255) shl 16) or ((b[4 * t + 2].toInt() and 255) shl 8) or (b[4 * t + 3].toInt() and 255)
        for (t in 16 until 80) w[t] = (w[t - 3] xor w[t - 8] xor w[t - 14] xor w[t - 16]).rotateLeft(1)
        var a = h[0]; var bb = h[1]; var c = h[2]; var d = h[3]; var e = h[4]
        for (t in 0 until 80) {
            val (f, k) = when (t / 20) {
                0 -> ((bb and c) or (bb.inv() and d)) to 0x5A827999
                1 -> (bb xor c xor d) to 0x6ED9EBA1
                2 -> ((bb and c) or (bb and d) or (c and d)) to 0x8F1BBCDC.toInt()
                else -> (bb xor c xor d) to 0xCA62C1D6.toInt()
            }
            val tmp = a.rotateLeft(5) + f + e + k + w[t]
            e = d; d = c; c = bb.rotateLeft(30); bb = a; a = tmp
        }
        h[0] += a; h[1] += bb; h[2] += c; h[3] += d; h[4] += e
    }

    override fun output(): ByteArray = ByteArray(20) { i -> (h[i / 4] ushr (8 * (3 - i % 4))).toByte() }
}

internal class Md5Stream : Block64Stream(bigEndian = false) {
    private val st = intArrayOf(0x67452301, 0xefcdab89.toInt(), 0x98badcfe.toInt(), 0x10325476)
    private val m = IntArray(16)

    override fun block(b: ByteArray) {
        for (i in 0 until 16) m[i] = (b[4 * i].toInt() and 255) or ((b[4 * i + 1].toInt() and 255) shl 8) or ((b[4 * i + 2].toInt() and 255) shl 16) or ((b[4 * i + 3].toInt() and 255) shl 24)
        var a = st[0]; var bb = st[1]; var c = st[2]; var d = st[3]
        for (i in 0 until 64) {
            var f: Int
            val g: Int
            when (i / 16) {
                0 -> { f = (bb and c) or (bb.inv() and d); g = i }
                1 -> { f = (d and bb) or (d.inv() and c); g = (5 * i + 1) % 16 }
                2 -> { f = bb xor c xor d; g = (3 * i + 5) % 16 }
                else -> { f = c xor (bb or d.inv()); g = (7 * i) % 16 }
            }
            f += a + md5K[i] + m[g]
            a = d; d = c; c = bb
            bb += f.rotateLeft(md5S[i])
        }
        st[0] += a; st[1] += bb; st[2] += c; st[3] += d
    }

    override fun output(): ByteArray = ByteArray(16) { i -> (st[i / 4] ushr (8 * (i % 4))).toByte() }

    private companion object {
        val md5S = intArrayOf(7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
            4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21)
        val md5K = IntArray(64) { i -> (kotlin.math.abs(kotlin.math.sin((i + 1).toDouble())) * 4294967296.0).toLong().toInt() }
    }
}

/** Las cuatro huellas de un archivo, calculadas en una sola lectura. */
data class FileHashes(val sha256: String, val sha512: String, val sha1: String, val md5: String)

object MultiHash {
    /** Huellas de bytes en memoria, en trozos de [chunk] con [progress] (bytes hechos). */
    fun bytes(data: ByteArray, chunk: Int = Digests.CHUNK, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}): FileHashes? {
        val ds = listOf(Sha256Stream(), Sha512Stream(), Sha1Stream(), Md5Stream())
        var off = 0
        while (off < data.size) {
            if (cancelled()) return null
            val n = minOf(chunk, data.size - off)
            ds.forEach { it.update(data, off, n) }
            off += n
            progress(off.toLong())
        }
        return FileHashes(ds[0].hex(), ds[1].hex(), ds[2].hex(), ds[3].hex())
    }

    /**
     * Huellas de un archivo (ruta absoluta) leído a trozos de 1 MB con [AppDisk]: nunca entero en memoria.
     * Null si no se puede leer o si [cancelled] lo detiene. [progress] recibe los bytes leídos.
     */
    fun file(path: String, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}): FileHashes? {
        val size = AppDisk.size(path) ?: return null
        val ds = listOf(Sha256Stream(), Sha512Stream(), Sha1Stream(), Md5Stream())
        var off = 0L
        while (off < size) {
            if (cancelled()) return null
            val c = AppDisk.read(path, off, Digests.CHUNK) ?: return null
            if (c.isEmpty()) break
            ds.forEach { it.update(c) }
            off += c.size
            progress(off)
        }
        return FileHashes(ds[0].hex(), ds[1].hex(), ds[2].hex(), ds[3].hex())
    }
}
