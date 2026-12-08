package com.allthis.ios.data

// Huellas por partes (SHA-256 y SHA-512) para archivos grandes: se leen a trozos y nunca se cargan enteros en memoria.

/** Huella que se va alimentando a trozos. */
internal interface StreamDigest {
    fun update(b: ByteArray, off: Int = 0, len: Int = b.size - off)
    fun hex(): String
}

/** SHA-256 por partes sobre el SHA-256 en Kotlin puro de [Sha256]. */
internal class Sha256Stream : StreamDigest {
    private val state = Sha256.IV.copyOf()
    private val buf = ByteArray(64)
    private var used = 0
    private var total = 0L
    private val block = IntArray(16)
    private val w = IntArray(64)

    override fun update(b: ByteArray, off: Int, len: Int) {
        var i = off
        val end = off + len
        while (i < end) {
            val n = minOf(64 - used, end - i)
            b.copyInto(buf, used, i, i + n)
            used += n; i += n
            if (used == 64) {
                for (k in 0 until 16) block[k] = Sha256.int(buf, 4 * k)
                Sha256.compress(state, block, state, w)
                total += 64; used = 0
            }
        }
    }

    override fun hex(): String = FileHasher.hex(Sha256.finish(state, buf.copyOf(used), total))
}

/** SHA-512 (FIPS 180-4) en Kotlin puro, por partes. */
internal class Sha512Stream : StreamDigest {
    private val h = IV.copyOf()
    private val buf = ByteArray(128)
    private var used = 0
    private var total = 0L
    private val w = LongArray(80)

    override fun update(b: ByteArray, off: Int, len: Int) {
        var i = off
        val end = off + len
        while (i < end) {
            val n = minOf(128 - used, end - i)
            b.copyInto(buf, used, i, i + n)
            used += n; i += n
            if (used == 128) { compress(buf, 0); total += 128; used = 0 }
        }
    }

    private fun compress(m: ByteArray, o: Int) {
        for (t in 0 until 16) {
            var v = 0L
            for (k in 0 until 8) v = (v shl 8) or (m[o + 8 * t + k].toLong() and 0xff)
            w[t] = v
        }
        for (t in 16 until 80) {
            val s0 = w[t - 15].rotateRight(1) xor w[t - 15].rotateRight(8) xor (w[t - 15] ushr 7)
            val s1 = w[t - 2].rotateRight(19) xor w[t - 2].rotateRight(61) xor (w[t - 2] ushr 6)
            w[t] = w[t - 16] + s0 + w[t - 7] + s1
        }
        var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]; var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
        for (t in 0 until 80) {
            val t1 = hh + (e.rotateRight(14) xor e.rotateRight(18) xor e.rotateRight(41)) + ((e and f) xor (e.inv() and g)) + K[t] + w[t]
            val t2 = (a.rotateRight(28) xor a.rotateRight(34) xor a.rotateRight(39)) + ((a and b) xor (a and c) xor (b and c))
            hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
    }

    override fun hex(): String = FileHasher.hex(digest())

    /** Resumen de 64 bytes. Termina la huella: después ya no se puede seguir alimentando. */
    fun digest(): ByteArray {
        val bits = (total + used) * 8
        val pad = ByteArray(if (used < 112) 128 - used else 256 - used)
        pad[0] = 0x80.toByte()
        for (i in 0 until 8) pad[pad.size - 1 - i] = (bits ushr (8 * i)).toByte()
        // El tamaño en bits ocupa 128 bits; los 64 altos quedan a cero (archivos de menos de 2^61 bytes).
        val tail = buf.copyOf(used) + pad
        for (off in tail.indices step 128) compress(tail, off)
        val out = ByteArray(64)
        for (i in 0 until 8) for (k in 0 until 8) out[8 * i + k] = (h[i] ushr (56 - 8 * k)).toByte()
        return out
    }

    private companion object {
        val IV: LongArray = "6a09e667f3bcc908 bb67ae8584caa73b 3c6ef372fe94f82b a54ff53a5f1d36f1 510e527fade682d1 9b05688c2b3e6c1f 1f83d9abfb41bd6b 5be0cd19137e2179"
            .split(' ').map { it.toULong(16).toLong() }.toLongArray()
        val K: LongArray = (
            "428a2f98d728ae22 7137449123ef65cd b5c0fbcfec4d3b2f e9b5dba58189dbbc 3956c25bf348b538 59f111f1b605d019 923f82a4af194f9b ab1c5ed5da6d8118 " +
            "d807aa98a3030242 12835b0145706fbe 243185be4ee4b28c 550c7dc3d5ffb4e2 72be5d74f27b896f 80deb1fe3b1696b1 9bdc06a725c71235 c19bf174cf692694 " +
            "e49b69c19ef14ad2 efbe4786384f25e3 0fc19dc68b8cd5b5 240ca1cc77ac9c65 2de92c6f592b0275 4a7484aa6ea6e483 5cb0a9dcbd41fbd4 76f988da831153b5 " +
            "983e5152ee66dfab a831c66d2db43210 b00327c898fb213f bf597fc7beef0ee4 c6e00bf33da88fc2 d5a79147930aa725 06ca6351e003826f 142929670a0e6e70 " +
            "27b70a8546d22ffc 2e1b21385c26c926 4d2c6dfc5ac42aed 53380d139d95b3df 650a73548baf63de 766a0abb3c77b2a8 81c2c92e47edaee6 92722c851482353b " +
            "a2bfe8a14cf10364 a81a664bbc423001 c24b8b70d0f89791 c76c51a30654be30 d192e819d6ef5218 d69906245565a910 f40e35855771202a 106aa07032bbd1b8 " +
            "19a4c116b8d2d0c8 1e376c085141ab53 2748774cdf8eeb99 34b0bcb5e19b48a8 391c0cb3c5c95a63 4ed8aa4ae3418acb 5b9cca4f7763e373 682e6ff3d6b2b8a3 " +
            "748f82ee5defb2fc 78a5636f43172f60 84c87814a1f0ab72 8cc702081a6439ec 90befffa23631e28 a4506cebde82bde9 bef9a3f7b2c67915 c67178f2e372532b " +
            "ca273eceea26619c d186b8c721c0c207 eada7dd6cde0eb1e f57d4f7fee6ed178 06f067aa72176fba 0a637dc5a2c898a6 113f9804bef90dae 1b710b35131c471b " +
            "28db77f523047d84 32caab7b40c72493 3c9ebe0a15c9bebc 431d67c49c100d4c 4cc5d4becb3e42b6 597f299cfc657e2a 5fcb6fab3ad6faec 6c44198c4a475817"
            ).split(' ').map { it.toULong(16).toLong() }.toLongArray()
    }
}

/** Huellas de bytes en memoria y de archivos leídos a trozos con [AppDisk]. */
object Digests {
    internal const val CHUNK = 1 shl 20

    fun sha256(bytes: ByteArray): String = Sha256Stream().apply { update(bytes) }.hex()
    fun sha512(bytes: ByteArray): String = Sha512Stream().apply { update(bytes) }.hex()

    /**
     * SHA-256 de un archivo (ruta absoluta) a trozos de 1 MB. Null si no se puede leer o si [cancelled] lo detiene.
     * [progress] recibe los bytes leídos.
     */
    fun fileSha256(path: String, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}): String? =
        file(path, Sha256Stream(), cancelled, progress)

    fun fileSha512(path: String, cancelled: () -> Boolean = { false }): String? = file(path, Sha512Stream(), cancelled) {}

    private fun file(path: String, d: StreamDigest, cancelled: () -> Boolean, progress: (Long) -> Unit): String? {
        val size = AppDisk.size(path) ?: return null
        var off = 0L
        while (off < size) {
            if (cancelled()) return null
            val chunk = AppDisk.read(path, off, CHUNK) ?: return null
            if (chunk.isEmpty()) break
            d.update(chunk)
            off += chunk.size
            progress(off)
        }
        return d.hex()
    }
}
