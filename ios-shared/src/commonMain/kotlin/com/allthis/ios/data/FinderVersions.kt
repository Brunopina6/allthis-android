package com.allthis.ios.data

// =====================================================================================================
// Revisión de Herramientas (8-dic): versiones de File Finder como core-finder de Android (`Versions.kt` y
// `FollowLogic`). Lógica pura, probada en `HerramientasRevisionTest` con los casos de `VersionsTest`.
// =====================================================================================================

/** Lo seguros que estamos de una versión (se enseña; nunca se presenta una conjetura como dato). */
enum class Confidence(val label: String) { HIGH("Alta"), MEDIUM("Media"), LOW("Baja"), NONE("Desconocida") }

enum class VersionKind { SEMANTIC, DATE, AMBIGUOUS, UNKNOWN }

/** Fases previas a la final, en orden: dev < alpha < beta < rc < (final). */
enum class PreStage(val label: String) { DEV("dev"), ALPHA("alpha"), BETA("beta"), RC("rc") }

data class PreRelease(val stage: PreStage, val number: Long = 0)

/** Versión para comparar: «v2.10» > «v2.9», «1.0-rc1» < «1.0», fechas 20240101. Las desconocidas van siempre al final. */
data class AppVersion(
    val raw: String,
    val numbers: List<Long>,
    val pre: PreRelease? = null,
    val build: String? = null,
    val kind: VersionKind,
    val confidence: Confidence,
) : Comparable<AppVersion> {
    val known: Boolean get() = kind != VersionKind.UNKNOWN
    val isPrerelease: Boolean get() = pre != null
    val normalized: String get() = if (!known) raw else numbers.joinToString(".") + (pre?.let { "-${it.stage.label}" + (if (it.number > 0) ".${it.number}" else "") } ?: "")

    override fun compareTo(other: AppVersion): Int {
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

    fun samePrecedence(other: AppVersion): Boolean = known && other.known && copy(build = null).compareTo(other.copy(build = null)) == 0

    companion object {
        private fun comparePre(a: PreRelease?, b: PreRelease?): Int = when {
            a == null && b == null -> 0
            a == null -> 1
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

        fun unknown(raw: String) = AppVersion(raw, emptyList(), kind = VersionKind.UNKNOWN, confidence = Confidence.NONE)

        private val CORE = Regex("(?i)(?:^|(?<=[^a-z0-9]))(v)?(\\d{1,18}(?:\\.\\d{1,18}){0,7})")
        private val LOOSE = Regex("\\d{1,18}(?:\\.\\d{1,18}){0,7}")
        private val PRE = Regex("(?i)^[-_.~]?(alpha|beta|rc|pre|preview|dev|snapshot|nightly|canary|a|b)(?:[-_.]?(\\d{1,9}))?(?![a-z])")
        private val BUILD = Regex("(?i)^(?:\\+|[-_.]build[-_.]?)([0-9a-z][0-9a-z.-]*)")
        private val HARMLESS = Regex("(?i)^(?:[-_.](?:release|final|stable|ga|lts|signed|unsigned|full|lite|free|pro|debug|minapi\\d+))*[-_.]?$")

        private fun stage(word: String): PreStage = when (word.lowercase()) {
            "alpha", "a" -> PreStage.ALPHA
            "beta", "b" -> PreStage.BETA
            "rc", "pre", "preview" -> PreStage.RC
            else -> PreStage.DEV
        }

        fun parse(raw: String): AppVersion {
            val s = raw.trim()
            val m = CORE.find(s)
            if (m == null) {
                val loose = LOOSE.find(s) ?: return unknown(raw)
                return AppVersion(raw, loose.value.split('.').map { it.toLongOrNull() ?: Long.MAX_VALUE }, kind = VersionKind.AMBIGUOUS, confidence = Confidence.LOW)
            }
            return build(raw, s, m, fromFileName = false)
        }

        internal fun build(raw: String, s: String, m: MatchResult, fromFileName: Boolean): AppVersion {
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
            val oddRest = if (fromFileName) rest.length > 1 && rest[0] == '.' && rest[1].isLetter() else rest.isNotEmpty() && !HARMLESS.matches(rest)
            val kind = when {
                numbers.size > 4 || oddRest -> VersionKind.AMBIGUOUS
                isDate(numbers) -> VersionKind.DATE
                else -> VersionKind.SEMANTIC
            }
            val confidence = when {
                kind == VersionKind.AMBIGUOUS -> Confidence.LOW
                kind == VersionKind.DATE -> Confidence.MEDIUM
                numbers.size == 1 -> if (hasV && !fromFileName) Confidence.MEDIUM else Confidence.LOW
                fromFileName -> if (hasV || prefix.isEmpty() || prefix.last() in "-_ ") Confidence.HIGH else Confidence.MEDIUM
                prefix.isNotEmpty() && prefix.any { it.isLetterOrDigit() } && !prefix.endsWith("-") && !prefix.endsWith("_") && !prefix.endsWith("/") -> Confidence.MEDIUM
                else -> Confidence.HIGH
            }
            return AppVersion(raw, numbers, pre, build, kind, confidence)
        }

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
    fun strip(name: String): String = TOKENS.fold(name) { acc, (r, _) -> r.replace(acc, "") }
}

/** Versión deducida del NOMBRE de un archivo, siempre con su nivel de confianza. */
object VersionDetector {
    private val CANDIDATE = Regex("(?i)(?:^|(?<=[^a-z0-9]))(v)?(\\d{1,18}(?:\\.\\d{1,18}){0,7})(?![0-9])")
    private val NOISE = listOf(
        Regex("(?i)(?<![a-z0-9])(?:api|sdk|minsdk|minapi|android)[-_]?\\d+(?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])\\d{3,4}p(?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])[hx]\\.?26[45](?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])(?:32|64)[-_]?bits?(?![a-z0-9])"),
        Regex("(?i)(?<![a-z0-9])(?:win(?:32|64)|ubuntu[-_]?\\d+(?:\\.\\d+)?)(?![a-z0-9])"),
    )
    private val DOUBLE_EXT = listOf(".tar.gz", ".tar.xz", ".tar.bz2", ".tar.zst")

    /** Quita la extensión (también las dobles como .tar.gz), como `FileKinds.stripExtension` de Android. */
    fun stripExtension(name: String): String {
        val lower = name.lowercase()
        DOUBLE_EXT.firstOrNull { lower.endsWith(it) }?.let { return name.dropLast(it.length) }
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && name.length - dot <= 9 && name.substring(dot + 1).all { it.isLetterOrDigit() } && name.substring(dot + 1).any { it.isLetter() }) name.substring(0, dot) else name
    }

    fun fromFileName(fileName: String): AppVersion {
        val base = stripExtension(fileName.substringAfterLast('/').substringAfterLast('\\'))
        var clean = Arch.strip(base)
        NOISE.forEach { clean = it.replace(clean, "-") }
        val candidates = CANDIDATE.findAll(clean).toList()
        if (candidates.isEmpty()) return AppVersion.unknown(fileName)
        val best = candidates.firstOrNull { it.groupValues[1].isNotEmpty() && it.groupValues[2].contains('.') }
            ?: candidates.firstOrNull { it.groupValues[2].contains('.') }
            ?: candidates.firstOrNull { it.groupValues[1].isNotEmpty() }
            ?: candidates.first()
        val v = AppVersion.build(fileName, clean, best, fromFileName = true)
        val dotted = candidates.count { it.groupValues[2].contains('.') }
        return if (dotted > 1 && v.confidence == Confidence.HIGH) v.copy(confidence = Confidence.MEDIUM) else v
    }

    /** La etiqueta de la publicación manda; si no la hay, el nombre del archivo. */
    fun forAsset(tag: String?, fileName: String): AppVersion {
        val fromTag = tag?.takeIf { it.isNotBlank() }?.let(AppVersion::parse)
        return if (fromTag != null && fromTag.known) fromTag else fromFileName(fileName)
    }
}

/** Ordenar por versión dejando las desconocidas al final en los dos sentidos. */
object VersionSort {
    fun <T> sort(items: List<T>, ascending: Boolean, version: (T) -> AppVersion): List<T> {
        val (known, unknown) = items.partition { version(it).known }
        val sorted = known.sortedWith { a, b -> version(a).compareTo(version(b)) }
        return (if (ascending) sorted else sorted.reversed()) + unknown
    }
}

/** Seguimiento de versiones como `FollowLogic` de Android (sobre las publicaciones que da el iPhone). */
object FinderFollow {
    const val MIN_HOURS = 6
    const val MAX_HOURS = 24 * 7
    val choices = listOf(6, 12, 24, 48, 168)
    const val KEEP_NOTIFIED = 20

    fun clampHours(h: Int): Int = h.coerceIn(MIN_HOURS, MAX_HOURS)

    /** La publicación más reciente que cuenta: por fecha y, si no hay fecha, por versión. Prereleases solo si se piden. */
    fun newest(releases: List<GitHub.Release>, includePrerelease: Boolean = false): GitHub.Release? =
        releases.filter { includePrerelease || !it.prerelease }
            .maxWithOrNull(compareBy<GitHub.Release> { it.date }.thenBy { AppVersion.parse(it.tag) })

    /** ¿[top] es más nueva que la última vista ([lastTag], [lastDate])? Por fecha si las dos la tienen; si no, por versión. */
    fun isNewer(top: GitHub.Release, lastTag: String, lastDate: String?): Boolean = when {
        top.tag == lastTag -> false
        top.date.isNotBlank() && !lastDate.isNullOrBlank() && top.date != lastDate -> top.date > lastDate
        else -> AppVersion.parse(top.tag) > AppVersion.parse(lastTag)
    }
}
