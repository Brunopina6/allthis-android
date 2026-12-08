package com.allthis.ios.adb

import com.allthis.ios.data.Sha512Stream
import kotlin.random.Random

/**
 * Aritmética de Edwards25519 en Kotlin puro (sin dependencias), basada en TweetNaCl (dominio público): elementos del
 * cuerpo 2^255-19 en 16 palabras de 16 bits, puntos en coordenadas extendidas (X, Y, Z, T) con la suma unificada, que es
 * completa en esta curva (vale para doblar y para puntos de orden pequeño). Solo se usa para SPAKE2 del emparejamiento.
 */
internal object Ed25519 {
    private fun gf(vararg v: Long) = LongArray(16).also { v.copyInto(it) }
    private fun gf(hex: String) = LongArray(16) { hex.substring(it * 4, it * 4 + 4).toLong(16) }

    private val gf1 = gf(1)
    private val d = gf("78a313594dca75ebd8ab41410a4d0070e898777940798cc7fe732b6f6cee5203")
    private val d2 = gf("f15926b29b94ebd6b1568283149a00e0d130eef380f2198efce756dfd9dc2406")
    private val bx = gf("d51a8f252d60c956a7b29525c760692cdc5cfdd6e231c0a453fecd6e36d32169")
    private val by = gf("6658666666666666666666666666666666666666666666666666666666666666")
    private val sqrtM1 = gf("a0b04a0e1b27c4eee478ad2f18062f43d7a73dfb00992b4ddf0b4fc124802b83")

    /** Orden del subgrupo primo, l = 2^252 + 27742317777372353535851937790883648493 (little endian). */
    val order: ByteArray = ByteArray(32).also { o ->
        intArrayOf(0xed, 0xd3, 0xf5, 0x5c, 0x1a, 0x63, 0x12, 0x58, 0xd6, 0x9c, 0xf7, 0xa2, 0xde, 0xf9, 0xde, 0x14).forEachIndexed { i, v -> o[i] = v.toByte() }
        o[31] = 0x10
    }

    // ---------- Cuerpo ----------

    private fun car(o: LongArray) {
        for (i in 0 until 16) {
            o[i] += 1L shl 16
            val c = o[i] shr 16
            if (i < 15) o[i + 1] += c - 1 else o[0] += 38 * (c - 1)
            o[i] -= c shl 16
        }
    }

    private fun sel(p: LongArray, q: LongArray, b: Int) {
        val c = (b - 1).toLong().inv()
        for (i in 0 until 16) { val t = c and (p[i] xor q[i]); p[i] = p[i] xor t; q[i] = q[i] xor t }
    }

    private fun pack(n: LongArray): ByteArray {
        val t = n.copyOf(); val m = LongArray(16)
        car(t); car(t); car(t)
        repeat(2) {
            m[0] = t[0] - 0xffed
            for (i in 1 until 15) { m[i] = t[i] - 0xffff - ((m[i - 1] shr 16) and 1); m[i - 1] = m[i - 1] and 0xffff }
            m[15] = t[15] - 0x7fff - ((m[14] shr 16) and 1)
            val b = ((m[15] shr 16) and 1).toInt()
            m[14] = m[14] and 0xffff
            sel(t, m, 1 - b)
        }
        return ByteArray(32) { i -> (if (i % 2 == 0) t[i / 2] and 0xff else t[i / 2] shr 8).toByte() }
    }

    private fun neq(a: LongArray, b: LongArray) = !pack(a).contentEquals(pack(b))
    private fun par(a: LongArray) = pack(a)[0].toInt() and 1

    private fun unpack(n: ByteArray) = LongArray(16) { (n[2 * it].toLong() and 0xff) + ((n[2 * it + 1].toLong() and 0xff) shl 8) }.also { it[15] = it[15] and 0x7fff }

    private fun add(o: LongArray, a: LongArray, b: LongArray) { for (i in 0 until 16) o[i] = a[i] + b[i] }
    private fun sub(o: LongArray, a: LongArray, b: LongArray) { for (i in 0 until 16) o[i] = a[i] - b[i] }

    private fun mul(o: LongArray, a: LongArray, b: LongArray) {
        val t = LongArray(31)
        for (i in 0 until 16) for (j in 0 until 16) t[i + j] += a[i] * b[j]
        for (i in 0 until 15) t[i] += 38 * t[i + 16]
        for (i in 0 until 16) o[i] = t[i]
        car(o); car(o)
    }

    private fun sq(o: LongArray, a: LongArray) = mul(o, a, a)

    private fun inv(o: LongArray, i: LongArray) {
        val c = i.copyOf()
        for (a in 253 downTo 0) { sq(c, c); if (a != 2 && a != 4) mul(c, c, i) }
        c.copyInto(o)
    }

    private fun pow2523(o: LongArray, i: LongArray) {
        val c = i.copyOf()
        for (a in 250 downTo 0) { sq(c, c); if (a != 1) mul(c, c, i) }
        c.copyInto(o)
    }

    // ---------- Puntos ----------

    /** Punto en coordenadas extendidas: [X, Y, Z, T] con x = X/Z, y = Y/Z, x·y = T/Z. */
    class Point internal constructor(internal val c: Array<LongArray>)

    private fun identity() = Point(arrayOf(LongArray(16), gf1.copyOf(), gf1.copyOf(), LongArray(16)))

    val base: Point get() = Point(arrayOf(bx.copyOf(), by.copyOf(), gf1.copyOf(), LongArray(16).also { mul(it, bx, by) }))

    /** p ← p + q (vale con p y q iguales). */
    private fun addInPlace(p: Array<LongArray>, q: Array<LongArray>) {
        val a = LongArray(16); val b = LongArray(16); val c = LongArray(16); val dd = LongArray(16); val t = LongArray(16)
        val e = LongArray(16); val f = LongArray(16); val g = LongArray(16); val h = LongArray(16)
        sub(a, p[1], p[0]); sub(t, q[1], q[0]); mul(a, a, t)
        add(b, p[0], p[1]); add(t, q[0], q[1]); mul(b, b, t)
        mul(c, p[3], q[3]); mul(c, c, d2)
        mul(dd, p[2], q[2]); add(dd, dd, dd)
        sub(e, b, a); sub(f, dd, c); add(g, dd, c); add(h, b, a)
        mul(p[0], e, f); mul(p[1], h, g); mul(p[2], g, f); mul(p[3], e, h)
    }

    fun add(p: Point, q: Point): Point {
        val r = Array(4) { p.c[it].copyOf() }
        addInPlace(r, q.c)
        return Point(r)
    }

    fun negate(p: Point): Point = Point(arrayOf(LongArray(16).also { sub(it, LongArray(16), p.c[0]) }, p.c[1].copyOf(), p.c[2].copyOf(),
        LongArray(16).also { sub(it, LongArray(16), p.c[3]) }))

    /** [s]·P con el escalar de 32 bytes little endian entero (los 256 bits, sin reducir), en tiempo constante. */
    fun scalarMult(q0: Point, s: ByteArray): Point {
        require(s.size == 32)
        val p = identity().c
        val q = Array(4) { q0.c[it].copyOf() }
        for (i in 255 downTo 0) {
            val b = (s[i / 8].toInt() shr (i and 7)) and 1
            for (k in 0 until 4) sel(p[k], q[k], b)
            addInPlace(q, p)
            addInPlace(p, p)
            for (k in 0 until 4) sel(p[k], q[k], b)
        }
        return Point(p)
    }

    /** Codificación de 32 bytes: y canónica con el signo de x en el bit más alto. */
    fun encode(p: Point): ByteArray {
        val zi = LongArray(16); val tx = LongArray(16); val ty = LongArray(16)
        inv(zi, p.c[2]); mul(tx, p.c[0], zi); mul(ty, p.c[1], zi)
        val r = pack(ty)
        r[31] = (r[31].toInt() xor (par(tx) shl 7)).toByte()
        return r
    }

    /** Decodifica un punto (como `x25519_ge_frombytes_vartime` de BoringSSL). null si no está en la curva. */
    fun decode(bytes: ByteArray): Point? {
        if (bytes.size != 32) return null
        val x = LongArray(16); val y = unpack(bytes); val z = gf1.copyOf()
        val num = LongArray(16); val den = LongArray(16); val den2 = LongArray(16); val den4 = LongArray(16); val den6 = LongArray(16)
        val t = LongArray(16); val chk = LongArray(16)
        sq(num, y); mul(den, num, d); sub(num, num, z); add(den, z, den)
        sq(den2, den); sq(den4, den2); mul(den6, den4, den2); mul(t, den6, num); mul(t, t, den)
        pow2523(t, t); mul(t, t, num); mul(t, t, den); mul(t, t, den); mul(x, t, den)
        sq(chk, x); mul(chk, chk, den)
        if (neq(chk, num)) mul(x, x, sqrtM1)
        sq(chk, x); mul(chk, chk, den)
        if (neq(chk, num)) return null
        if (par(x) != ((bytes[31].toInt() shr 7) and 1)) sub(x, LongArray(16), x)
        val tt = LongArray(16).also { mul(it, x, y) }
        return Point(arrayOf(x, y, z, tt))
    }

    /** Coordenadas afines (x, y) little endian, para comparar con tablas publicadas. */
    fun affine(p: Point): Pair<ByteArray, ByteArray> {
        val zi = LongArray(16); val tx = LongArray(16); val ty = LongArray(16)
        inv(zi, p.c[2]); mul(tx, p.c[0], zi); mul(ty, p.c[1], zi)
        return pack(tx) to pack(ty)
    }

    // ---------- Escalares ----------

    /** Reduce 64 bytes little endian módulo l (el `modL` de TweetNaCl, igual que `x25519_sc_reduce`). */
    fun reduce(input: ByteArray): ByteArray {
        require(input.size == 64)
        val x = LongArray(64) { input[it].toLong() and 0xff }
        val l = LongArray(32) { order[it].toLong() and 0xff }
        for (i in 63 downTo 32) {
            var carry = 0L
            var j = i - 32
            while (j < i - 12) {
                x[j] += carry - 16 * x[i] * l[j - (i - 32)]
                carry = (x[j] + 128) shr 8
                x[j] -= carry shl 8
                j++
            }
            x[j] += carry
            x[i] = 0
        }
        var carry = 0L
        for (j in 0 until 32) { x[j] += carry - (x[31] shr 4) * l[j]; carry = x[j] shr 8; x[j] = x[j] and 255 }
        for (j in 0 until 32) x[j] -= carry * l[j]
        val r = ByteArray(32)
        for (i in 0 until 32) { x[i + 1] += x[i] shr 8; r[i] = (x[i] and 255).toByte() }
        return r
    }

    /** a + b de 256 bits (little endian); el resultado debe caber (se usa con valores < 8·l). */
    fun addScalars(a: ByteArray, b: ByteArray): ByteArray {
        val r = ByteArray(32)
        var carry = 0
        for (i in 0 until 32) { val v = (a[i].toInt() and 0xff) + (b[i].toInt() and 0xff) + carry; r[i] = v.toByte(); carry = v shr 8 }
        return r
    }

    /** n·8 (desplaza 3 bits a la izquierda), como `left_shift_3`. */
    fun times8(n: ByteArray): ByteArray {
        val r = ByteArray(32)
        var carry = 0
        for (i in 0 until 32) { val v = n[i].toInt() and 0xff; r[i] = ((v shl 3) or carry).toByte(); carry = v shr 5 }
        return r
    }
}

internal object Sha512 {
    fun digest(vararg parts: ByteArray): ByteArray = Sha512Stream().apply { parts.forEach { update(it) } }.digest()
}

/**
 * SPAKE2 sobre Edwards25519 tal como lo implementa BoringSSL (`crypto/curve25519/spake25519.cc`), que es lo que usa
 * adb para el emparejamiento con código:
 * - Escalar privado x: 64 bytes aleatorios reducidos módulo l y multiplicados por 8 (cofactor).
 * - Escalar de la contraseña w: SHA-512(contraseña) reducido módulo l, más l, 2l y 4l según sus 3 bits bajos (el
 *   «password scalar hack» de BoringSSL, que lo deja múltiplo de 8).
 * - Mensaje: X* = x·B + w·M (Alice) o w·N (Bob), 32 bytes.
 * - Clave: SHA-512 de los nombres, los dos mensajes, K = x·(Y* − w·N|M) y SHA-512(contraseña), cada uno con su longitud
 *   en 8 bytes little endian delante y en el orden de Alice.
 */
internal class Spake2(
    private val alice: Boolean,
    private val myName: ByteArray,
    private val theirName: ByteArray,
    password: ByteArray,
    random: (Int) -> ByteArray = { Random.Default.nextBytes(it) },
) {
    private val privateKey: ByteArray = Ed25519.times8(Ed25519.reduce(random(64).also { require(it.size == 64) }))
    private val passwordHash: ByteArray = Sha512.digest(password)
    private val passwordScalar: ByteArray = scalarHack(Ed25519.reduce(passwordHash))

    /** Nuestro mensaje (32 bytes) para el otro extremo. */
    val message: ByteArray = run {
        val p = Ed25519.scalarMult(Ed25519.base, privateKey)
        val mask = Ed25519.scalarMult(if (alice) pointM else pointN, passwordScalar)
        Ed25519.encode(Ed25519.add(p, mask))
    }

    /** Procesa el mensaje del otro extremo y devuelve 64 bytes de material de claves, o null si no es un punto válido. */
    fun process(theirMessage: ByteArray): ByteArray? {
        if (theirMessage.size != 32) return null
        val qStar = Ed25519.decode(theirMessage) ?: return null
        val peersMask = Ed25519.scalarMult(if (alice) pointN else pointM, passwordScalar)
        val q = Ed25519.add(qStar, Ed25519.negate(peersMask))
        val shared = Ed25519.encode(Ed25519.scalarMult(q, privateKey))
        val h = Sha512Stream()
        fun put(b: ByteArray) { h.update(ByteArray(8) { i -> if (i < 4) (b.size ushr (8 * i)).toByte() else 0 }); h.update(b) }
        if (alice) { put(myName); put(theirName); put(message); put(theirMessage) }
        else { put(theirName); put(myName); put(theirMessage); put(message) }
        put(shared)
        put(passwordHash)
        return h.digest()
    }

    companion object {
        /** Puntos M y N de BoringSSL (de las semillas «edwards25519 point generation seed (M)» y «(N)»). */
        val pointM: Ed25519.Point = Ed25519.decode(hex("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e"))!!
        val pointN: Ed25519.Point = Ed25519.decode(hex("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778"))!!

        /** Suma l, 2l y 4l según los bits 0, 1 y 2 (en ese orden, mirando el valor ya sumado), como BoringSSL. */
        fun scalarHack(s: ByteArray): ByteArray {
            var r = s
            var o = Ed25519.order
            for (bit in 0..2) {
                if ((r[0].toInt() shr bit) and 1 == 1) r = Ed25519.addScalars(r, o)
                o = Ed25519.addScalars(o, o)
            }
            return r
        }

        fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    }
}
