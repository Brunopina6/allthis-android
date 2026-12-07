package com.allthis.core.finder

/** Lo seguros que estamos de una versión (se enseña al usuario; nunca se presenta una conjetura como dato). */
enum class Confidence(val label: String) { HIGH("Alta"), MEDIUM("Media"), LOW("Baja"), NONE("Desconocida") }

enum class VersionKind { SEMANTIC, DATE, AMBIGUOUS, UNKNOWN }

/** Fases previas a la final, en orden: dev < alpha < beta < rc < (final). */
enum class PreStage(val label: String) { DEV("dev"), ALPHA("alpha"), BETA("beta"), RC("rc") }

data class PreRelease(val stage: PreStage, val number: Long = 0)

/**
 * Versión normalizada para comparar: «v2.10» > «v2.9», «1.0-rc1» < «1.0», fechas tipo 20240101.
 * El sufijo de compilación (+build, -build.12) no cambia la precedencia: solo desempata.
 * Las versiones desconocidas ([VersionKind.UNKNOWN]) se ordenan siempre al final (ver [VersionSort]).
 */
data class Version(
    val raw: String,
    val numbers: List<Long>,
    val pre: PreRelease? = null,
    val build: String? = null,
    val kind: VersionKind,
    val confidence: Confidence,
) : Comparable<Version> {
    val known: Boolean get() = kind != VersionKind.UNKNOWN
    val isPrerelease: Boolean get() = pre != null

    /** Texto normalizado (sin «v»): «2.10.0-beta.2». */
    val normalized: String get() = if (!known) raw else numbers.joinToString(".") + (pre?.let { "-${it.stage.label}" + (if (it.number > 0) ".${it.number}" else "") } ?: "")

    override fun compareTo(other: Version): Int {
        if (!known || !other.known) {
            if (known != other.known) return if (known) 1 else -1
            return raw.compareTo(other.raw, ignoreCase = true)
        }
        val n = maxOf(numbers.size, other.numbers.size)
        for (i in 0 until n) {
            val c = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        val p = comparePre(pre, other.pre)
        if (p != 0) return p
        return compareBuild(build, other.build)
    }

    /** Igual precedencia (ignora el sufijo de compilación, como SemVer). */
    fun samePrecedence(other: Version): Boolean = known && other.known && copy(build = null).compareTo(other.copy(build = null)) == 0

    companion object {
        private fun comparePre(a: PreRelease?, b: PreRelease?): Int = when {
            a == null && b == null -> 0
            a == null -> 1 // la final va después de cualquier prerelease
            b == null -> -1
            a.stage != b.stage -> a.stage.compareTo(b.stage)
            else -> a.number.compareTo(b.number)
        }

        private fun compareBuild(a: String?, b: String?): Int {
            if (a == b) return 0
            if (a == null) return -1
            if (b == null) return 1
            val na = a.filter(Char::isDigit).take(18).toLongOrNull()
            val nb = b.filter(Char::isDigit).take(18).toLongOrNull()
            if (na != null && nb != null && na != nb) return na.compareTo(nb)
            return a.compareTo(b, ignoreCase = true)
        }

        fun unknown(raw: String) = Version(raw, emptyList(), kind = VersionKind.UNKNOWN, confidence = Confidence.NONE)

        private val CORE = Regex("(?i)(?:^|(?<=[^a-z0-9]))(v)?(\\d{1,18}(?:\\.\\d{1,18}){0,7})")
        private val LOOSE = Regex("\\d{1,18}(?:\\.\\d{1,18}){0,7}")
        private val PRE =Regex("(?i)^[-_.~]?(alpha|beta|rc|pre|preview|dev|snapshot|nightly|canary|a|b)(?:[-_.]?(\\d{1,9}))?(?![a-z])")
        private val BUILD = Regex("(?i)^(?:\\+|[-_.]build[-_.]?)([0-9a-z][0-9a-z.-]*)")
        /** Restos que no hacen dudar de la versión («-release», «-final», «-stable»…). */
        private val HARMLESS = Regex("(?i)^(?:[-_.](?:release|final|stable|ga|lts|signed|unsigned|full|lite|free|pro|debug|minapi\\d+))*[-_.]?$")

        private fun stage(word: String): PreStage = when (word.lowercase()) {
            "alpha", "a" -> PreStage.ALPHA
            "beta", "b" -> PreStage.BETA
            "rc", "pre", "preview" -> PreStage.RC
            else -> PreStage.DEV // dev, snapshot, nightly, canary
        }

        /**
         * Lee una etiqueta de versión («v2.10.1», «release-1.0», «1.0.0-beta.2+build.7», «20240101»).
         * Si no hay números devuelve una versión desconocida (que se ordena al final).
         */
        fun parse(raw: String): Version {
            val s = raw.trim()
            val m = CORE.find(s)
            if (m == null) {
                // Números pegados a letras («r21», «build123»): se pueden comparar, pero con confianza baja.
                val loose = LOOSE.find(s) ?: return unknown(raw)
                return Version(raw, loose.value.split('.').map { it.toLongOrNull() ?: Long.MAX_VALUE }, kind = VersionKind.AMBIGUOUS, confidence = Confidence.LOW)
            }
            return build(raw, s, m, fromFileName = false)
        }

        internal fun build(raw: String, s: String, m: MatchResult, fromFileName: Boolean): Version {
            val hasV = m.groupValues[1].isNotEmpty()
            val numbers = m.groupValues[2].split('.').map { it.toLongOrNull() ?: Long.MAX_VALUE }
            var rest = s.substring(m.range.last + 1)
            var build: String? = null
            BUILD.find(rest)?.let { build = it.groupValues[1]; rest = rest.substring(it.range.last + 1) }
            var pre: PreRelease? = null
            PRE.find(rest)?.let { pm ->
                pre = PreRelease(stage(pm.groupValues[1]), pm.groupValues[2].toLongOrNull() ?: 0)
                rest = rest.substring(pm.range.last + 1)
                BUILD.find(rest)?.let { build = it.groupValues[1]; rest = rest.substring(it.range.last + 1) }
            }
            val prefix = s.substring(0, m.range.first)
            // Texto pegado a la versión que no es un sufijo conocido («V12.0.3.0.TKHMIXM», «1.2-xyz»): firmware o esquema propio.
            val oddRest = if (fromFileName) rest.length > 1 && rest[0] == '.' && rest[1].isLetter()
            else rest.isNotEmpty() && !HARMLESS.matches(rest)
            val isDate = isDate(numbers)
            val kind = when {
                numbers.size > 4 || oddRest -> VersionKind.AMBIGUOUS
                isDate -> VersionKind.DATE
                else -> VersionKind.SEMANTIC
            }
            val confidence = when {
                kind == VersionKind.AMBIGUOUS -> Confidence.LOW
                kind == VersionKind.DATE -> Confidence.MEDIUM
                numbers.size == 1 -> if (hasV && !fromFileName) Confidence.MEDIUM else Confidence.LOW
                fromFileName -> if (hasV || prefix.isEmpty() || prefix.last() in "-_ ") Confidence.HIGH else Confidence.MEDIUM
                // Etiqueta con texto delante que no es un separador ni «v» («myapp@1.2»): se entiende, pero con menos seguridad.
                prefix.isNotEmpty() && prefix.any { it.isLetterOrDigit() } && !prefix.endsWith("-") && !prefix.endsWith("_") && !prefix.endsWith("/") -> Confidence.MEDIUM
                else -> Confidence.HIGH
            }
            return Version(raw, numbers, pre, build, kind, confidence)
        }

        /** 20240101 o 2024.01.15 (año 1990–2099, mes y día válidos). */
        private fun isDate(n: List<Long>): Boolean {
            fun ok(y: Long, mo: Long, d: Long) = y in 1990..2099 && mo in 1..12 && d in 1..31
            if (n.size == 1) { val v = n[0]; return v in 19900101..20991231 && ok(v / 10000, v / 100 % 100, v % 100) }
            if (n.size == 3) return ok(n[0], n[1], n[2]) && n[0] >= 1990
            return false
        }
    }
}

/** Arquitecturas que se reconocen en el nombre de un archivo (para agrupar variantes, nunca para decidir nada). */
object Arch {
    private val TOKENS: List<Pair<Regex, String>> = listOf(
        "arm64-v8a|arm64_v8a|aarch64|arm64|armv8" to "arm64-v8a",
        "armeabi-v7a|armeabi_v7a|armv7l?|armhf|arm32" to "armeabi-v7a",
        "armeabi" to "armeabi",
        "x86_64|x86-64|amd64|x64" to "x86_64",
        "x86|i386|i686" to "x86",
        "universal|noarch|all-abi" to "universal",
    ).map { (p, n) -> Regex("(?i)(?<![a-z0-9])(?:$p)(?![a-z0-9])") to n }

    fun of(name: String): String? = TOKENS.firstOrNull { it.first.containsMatchIn(name) }?.second

    /** El nombre sin arquitectura (para reconocer variantes del mismo archivo). */
    fun strip(name: String): String = TOKENS.fold(name) { acc, (r, _) -> r.replace(acc, "") }
}

/** Versión deducida del NOMBRE de un archivo: siempre con su nivel de confianza. */
object VersionDetector {
    private val CANDIDATE = Regex("(?i)(?:^|(?<=[^a-z0-9]))(v)?(\\d{1,18}(?:\\.\\d{1,18}){0,7})(?![0-9])")
    /** Números que no son versiones: API mínima, resoluciones, códecs, bits. */
    private val NOISE = listOf(
        Regex("(?i)(?<![a-z0-9])(?:api|sdk|minsdk|minapi|android)[-_]?\\d+(?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])\\d{3,4}p(?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])[hx]\\.?26[45](?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])(?:32|64)[-_]?bits?(?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])(?:win(?:32|64)|ubuntu[-_]?\\d+(?:\\.\\d+)?)(?![a-z0-9])"),
    )

    fun fromFileName(fileName: String): Version {
        val base = FileKinds.stripExtension(fileName.substringAfterLast('/').substringAfterLast('\\'))
        var clean = Arch.strip(base)
        NOISE.forEach { clean = it.replace(clean, "-") }
        val candidates = CANDIDATE.findAll(clean).toList()
        if (candidates.isEmpty()) return Version.unknown(fileName)
        // Mejor candidata: con «v» o con varias partes; si no, la primera.
        val best = candidates.firstOrNull { it.groupValues[1].isNotEmpty() && it.groupValues[2].contains('.') }
            ?: candidates.firstOrNull { it.groupValues[2].contains('.') }
            ?: candidates.firstOrNull { it.groupValues[1].isNotEmpty() }
            ?: candidates.first()
        val v = Version.build(fileName, clean, best, fromFileName = true)
        // Varias versiones posibles en el nombre: se baja la confianza.
        val dotted = candidates.count { it.groupValues[2].contains('.') }
        return if (dotted > 1 && v.confidence == Confidence.HIGH) v.copy(confidence = Confidence.MEDIUM) else v
    }

    /** Versión de un archivo publicado: la etiqueta de su publicación si la hay; si no, la del nombre. */
    fun forAsset(tag: String?, fileName: String): Version {
        val fromTag = tag?.takeIf { it.isNotBlank() }?.let(Version::parse)
        return if (fromTag != null && fromTag.known) fromTag else fromFileName(fileName)
    }
}

/** Ordenar por versión dejando las desconocidas al final en los dos sentidos. */
object VersionSort {
    fun <T> sort(items: List<T>, ascending: Boolean, version: (T) -> Version): List<T> {
        val (known, unknown) = items.partition { version(it).known }
        val sorted = known.sortedWith { a, b -> version(a).compareTo(version(b)) }
        return (if (ascending) sorted else sorted.reversed()) + unknown
    }
}
