package com.allthis.ios.data

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Centro de automatizaciones (10-dic, encargo del propietario): catálogo curado de atajos de Apple con su procedencia, búsqueda en
// español sin IA, validación de enlaces y deduplicación. Todo es lógica pura y comprobable; la red va en AutomationSync.kt y la
// pantalla en ui/Automations.kt. Fuentes y decisiones: docs/IOS_CENTRO_AUTOMATIZACIONES.md y docs/IOS_ATAJOS_FUENTES.md.

/** Riesgo de un atajo según la curación: «ninguno», «aviso» (advertencia en la ficha) o «excluir». */
enum class AutoRisk { NONE, WARN, EXCLUDE;
    companion object {
        fun of(s: String?): AutoRisk = when (TextNorm.normalize(s.orEmpty())) { "aviso" -> WARN; "excluir" -> EXCLUDE; else -> NONE }
    }
}

/** Cómo sale en el catálogo: normal, con aviso, bloqueado por seguridad, obsoleto o nunca (excluido y no obligatorio). */
enum class AutoStatus(val label: String) { NORMAL(""), WARN("Con aviso"), BLOCKED("Bloqueado por seguridad"), OBSOLETE("Obsoleto"), HIDDEN("") }

/** Plataforma de la que sale una publicación o una cifra. */
enum class AutoSource(val label: String) {
    ROUTINEHUB("RoutineHub"), SHARESHORTCUTS("ShareShortcuts"), SHORTCUTSGALLERY("Shortcuts Gallery"), AUTOMATORS("Automators"),
    REDDIT("Reddit"), MACSTORIES("MacStories"), APPLE("Apple"), AUTHOR("Web del autor"), ALLTHIS("AllThis"), OTHER("Otra fuente");

    companion object {
        fun ofHost(host: String): AutoSource = when (host.lowercase().removePrefix("www.")) {
            "routinehub.co" -> ROUTINEHUB
            "shareshortcuts.com" -> SHARESHORTCUTS
            "shortcutsgallery.com" -> SHORTCUTSGALLERY
            "talk.automators.fm" -> AUTOMATORS
            "reddit.com" -> REDDIT
            "macstories.net" -> MACSTORIES
            "support.apple.com", "apple.com" -> APPLE
            "" -> OTHER
            else -> AUTHOR
        }

        /** Fuente de una cifra por su texto («RoutineHub (resumen de gluebyte publicado en Automators)» es de RoutineHub). */
        fun ofText(s: String): AutoSource {
            val n = TextNorm.normalize(s)
            return when {
                n.startsWith("routinehub") -> ROUTINEHUB
                n.startsWith("shareshortcuts") -> SHARESHORTCUTS
                n.startsWith("shortcuts gallery") -> SHORTCUTSGALLERY
                n.startsWith("automators") -> AUTOMATORS
                n.startsWith("reddit") -> REDDIT
                n.startsWith("macstories") -> MACSTORIES
                else -> OTHER
            }
        }
    }
}

/** Las 18 categorías del encargo (el icono de cada una lo pone la pantalla con los colores del tema). */
enum class AutoCategory(val label: String) {
    AI("Inteligencia artificial"), BATTERY("Batería y diagnóstico"), MEDIA("Multimedia"), PRODUCTIVITY("Productividad"),
    FINANCE("Finanzas"), SECURITY("Seguridad"), PHOTO("Fotografía y vídeo"), MUSIC("Música"), DOCUMENTS("Documentos"),
    HOME("Domótica"), CAR("Automóvil"), TRAVEL("Viajes"), NFC("NFC"), CUSTOM("Personalización"), HEALTH("Salud"), WORK("Trabajo"),
    SYSTEM("Herramientas del sistema"), DEV("Desarrollo de atajos");

    companion object {
        fun of(s: String?): AutoCategory? = TextNorm.normalize(s.orEmpty()).let { n -> entries.firstOrNull { TextNorm.normalize(it.label) == n } }
    }
}

/**
 * Una cifra de una fuente, tal como se vio: nunca se suman cifras de fuentes distintas ni de periodos distintos. [rating]: valoración
 * media sobre 5 si la fuente da valoraciones («valoración 3.8/5»).
 */
data class AutoStat(
    val source: String,
    val sourceKind: AutoSource,
    val downloads: Long?,
    val votes: Long?,
    val voteType: String,
    val period: String,
    val dataDate: String,
    val checked: String,
    val url: String,
    val note: String = "",
) {
    val rating: Double? get() = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*/\\s*5").find(voteType)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

    /**
     * Nombre de la fuente con lo que la distingue de otras de la misma plataforma (revisión 10-dic): «RoutineHub (listado por
     * popularidad)», «RoutineHub (resumen de gluebyte)», «RoutineHub (ficha)», «ShareShortcuts (top 10)». Antes se cortaba en « (» y
     * salían tres «RoutineHub» iguales con clasificaciones distintas.
     */
    val label: String get() {
        val base = source.substringBefore(" (").trim().ifBlank { source.trim() }
        val q = source.substringAfter(" (", "").substringBeforeLast(")").trim()
            .replace(Regex("\\s*publicad[oa] en .*$"), "")
            .replace("top10.html", "top 10")
            .replace(Regex("\\s*/\\s*ficha$"), "")
            .replace(Regex("\\s*/\\S+/"), "")
            .replace(Regex("\\s+"), " ").trim()
        return if (q.isBlank()) base else "$base ($q)"
    }

    /** Periodo normalizado: «total», «mes», «semana» u otro texto. */
    val periodKey: String get() = TextNorm.normalize(period).ifBlank { "total" }

    /** «Fuente (lo que la distingue) · periodo · dato del 10-12-2026»: siempre con la fecha y, si no es el total, con el periodo. */
    val caption: String get() = buildString {
        append(label)
        if (periodKey != "total") append(" · ").append(AutoText.period(period))
        if (dataDate.isNotBlank()) append(" · dato del ").append(AutoText.date(dataDate))
    }

    /** Cifras y pie para una tarjeta: «1,2 mil descargas · 0 votos · RoutineHub (resumen de gluebyte) · último mes · dato del…». */
    val figuresLine: String? get() = listOfNotNull(downloads?.let { "${AutoText.short(it)} descargas" },
        votes?.let { "${AutoText.short(it)} ${voteType.substringBefore(" (").ifBlank { "votos" }}" })
        .joinToString(" · ").takeIf { it.isNotBlank() }?.let { "$it · $caption" }
}

/**
 * Una clasificación de «Más descargados» o «Más votados»: una fuente ([AutoStat.label]) y un periodo. Las cifras de periodos
 * distintos (total, último mes, última semana) nunca se comparan entre sí, aunque vengan del mismo resumen.
 */
data class AutoRankSource(val label: String, val period: String) {
    /** Rótulo de la ficha del selector: la fuente y, si no es el total, el periodo. */
    val title: String get() = if (period == "total") label else "$label · ${AutoText.period(period)}"
    fun matches(s: AutoStat): Boolean = s.label == label && s.periodKey == period
}

/** Un atajo del catálogo. Las descripciones son propias, en español. */
data class AutomationItem(
    val id: String,
    val name: String,
    val category: AutoCategory,
    /** Procedencia tal como la anotó la curación («RoutineHub», «Web del autor (matthewcassinelli.com)»…). */
    val sourceText: String,
    /** Publicación original. */
    val url: String,
    val routinehubId: String?,
    /** Enlace iCloud del propio autor (validado al leer el catálogo); el único que se usa para Instalar. */
    val icloudUrl: String?,
    /** Enlace iCloud visto en fuentes secundarias: nunca se usa para instalar. */
    val icloudSecondary: String?,
    val author: String,
    val versionText: String,
    val updatedText: String,
    val publishedText: String,
    val stats: List<AutoStat>,
    val iosText: String,
    val summary: String,
    val whatFor: String,
    val permissions: String,
    val externalServices: String,
    val keywords: List<String>,
    val risk: AutoRisk,
    val riskNote: String?,
    val mandatory: Boolean,
) {
    val host: String get() = ShortcutLinks.hostOf(url).orEmpty()
    val source: AutoSource get() = AutoSource.ofHost(host)
    /** Etiqueta corta de la fuente para la tarjeta (el host si es la web del autor). */
    val sourceLabel: String get() = when (source) { AutoSource.AUTHOR, AutoSource.OTHER -> host.removePrefix("www."); else -> source.label }
    val status: AutoStatus get() = when (risk) {
        AutoRisk.NONE -> AutoStatus.NORMAL
        AutoRisk.WARN -> AutoStatus.WARN
        AutoRisk.EXCLUDE -> if (!mandatory) AutoStatus.HIDDEN else if (riskNote.orEmpty().trim().startsWith("Obsoleto", ignoreCase = true)) AutoStatus.OBSOLETE else AutoStatus.BLOCKED
    }
    /** Bloqueado u obsoleto: sale con su motivo y el enlace a la publicación, sin botón Instalar. */
    val installable: Boolean get() = status == AutoStatus.NORMAL || status == AutoStatus.WARN
    val updatedDate: LocalDate? get() = AutoText.firstIsoDate(updatedText)
    val publishedDate: LocalDate? get() = AutoText.firstIsoDate(publishedText)
    /** Versión del catálogo («7.9» de «7.9 (API RoutineHub)»); vacía si la anotación no es una versión limpia. */
    val baselineVersion: String get() = AutoText.cleanVersion(versionText)
    /** Cifra de la fuente principal: la primera anotada (la de la publicación original). */
    val primaryStat: AutoStat? get() = stats.firstOrNull { it.downloads != null || it.votes != null }
    val rating: AutoStat? get() = stats.firstOrNull { it.rating != null }
    /**
     * iOS 27 confirmado por el autor o la ficha (revisión 10-dic). Antes bastaba con que el texto dijera «iOS 27»: «Hubo pantallas en
     * blanco en iOS 27…» o «Nugget desaconseja iOS 27» contaban como confirmados. Ahora hace falta una afirmación positiva
     * («actualizada para iOS 27», «iOS 27 según la ficha», «compatible con iOS 27», «probado en iOS 27», «funciona en iOS 27») y que ni la
     * compatibilidad ni el aviso hablen de iOS 27 sin confirmar, sin probar, con fallos o desaconsejado.
     */
    val ios27Confirmed: Boolean get() {
        val positive = Regex("(?:actualizad[oa] para|compatible con|probad[oa] en|funciona en) (?:iOS )?27\\b|\\biOS 27 según", RegexOption.IGNORE_CASE)
        val negative = Regex("\\b27\\b[^.;]*(?:sin confirmar|sin probar|probable|desaconseja|pantallas en blanco|fallos?\\b|no funciona)|" +
            "(?:desaconseja|no funciona|fallos?\\b|pantallas en blanco)[^.;]*\\b(?:iOS |OS )?27\\b", RegexOption.IGNORE_CASE)
        val all = iosText + ". " + riskNote.orEmpty()
        return positive.containsMatchIn(iosText) && !negative.containsMatchIn(all)
    }
    /**
     * Autor para las tarjetas (revisión del 10-dic: las listas no enseñaban el autor): el nombre sin las notas que lo acompañan
     * («yas8p (ShareShortcuts); probablemente…» → «yas8p»). Si no se sabe, «autor sin confirmar».
     */
    val shortAuthor: String get() = author.substringBefore(" (").substringBefore(";").trim()
        .takeUnless { it.isBlank() || TextNorm.normalize(it).startsWith("sin confirmar") } ?: "autor sin confirmar"
    val needsAppleIntelligence: Boolean get() = Regex("con Apple Intelligence|Apple Intelligence para", RegexOption.IGNORE_CASE).containsMatchIn(iosText)
}

/** Receta de automatización (Atajos › Automatización) tal como viene del catálogo. */
data class AutoRecipe(
    val id: String,
    val name: String,
    val category: AutoCategory,
    val url: String,
    val triggers: List<String>,
    val steps: List<String>,
    val summary: String,
    val whatFor: String,
    val permissions: String,
    val iosText: String,
    val externalServices: String,
    val keywords: List<String>,
    val risk: AutoRisk,
    val riskNote: String?,
)

/**
 * Entrada de la lista de bloqueo extra del catálogo (`listaBloqueoExtra`): el patrón, el motivo y los hosts que bloquea
 * (`hostsBloqueados` más los que aparezcan escritos en el patrón).
 */
data class AutoBlockPattern(val pattern: String, val reason: String, val hosts: List<String> = emptyList()) {
    /**
     * Palabras que identifican un tema equivalente del foro si el patrón no es un sitio («YAS Download APK» → {yas, apk}). Solo con dos
     * palabras o más: una sola («r» de «R⤓Download») bloquearía temas que no tienen nada que ver.
     */
    val topicWords: Set<String> get() = if (hosts.isNotEmpty()) emptySet()
        else AutomationSafety.significant(pattern).takeIf { it.size >= 2 }.orEmpty()
}

/** Catálogo leído: atajos visibles y ocultos, recetas, lista de bloqueo y lo que no se pudo leer (para el registro técnico). */
class AutoCatalog(
    val consulted: String,
    val all: List<AutomationItem>,
    val recipes: List<AutoRecipe>,
    val blockPatterns: List<AutoBlockPattern>,
    val problems: List<String>,
) {
    /** Lo que se enseña: todo menos los excluidos no obligatorios (estos no salen nunca). */
    val visible: List<AutomationItem> get() = all.filter { it.status != AutoStatus.HIDDEN }
    fun byId(id: String): AutomationItem? = all.firstOrNull { it.id == id }?.takeIf { it.status != AutoStatus.HIDDEN }
    val byRoutinehub: Map<String, AutomationItem> by lazy { all.filter { it.routinehubId != null }.associateBy { it.routinehubId!! } }

    /** Hosts de las publicaciones del catálogo (webs de autor incluidas): se abren sin preguntar. */
    val catalogHosts: Set<String> by lazy { (all.map { it.host } + recipes.mapNotNull { ShortcutLinks.hostOf(it.url) }).filter { it.isNotBlank() }.toSet() }

    /** IDs de RoutineHub y de iCloud que nunca se ofrecen (excluidos), vengan de donde vengan. */
    val blockedRoutinehub: Set<String> by lazy { all.filter { it.risk == AutoRisk.EXCLUDE }.mapNotNull { it.routinehubId }.toSet() }
    val blockedIcloud: Set<String> by lazy {
        all.filter { it.risk == AutoRisk.EXCLUDE }.flatMap { listOfNotNull(it.icloudUrl, it.icloudSecondary) }.mapNotNull(ShortcutLinks::icloudId).toSet()
    }
    /**
     * Palabras que identifican a cada excluido no obligatorio («spotify» + «mp3», «esign» + «revoke»…): un tema del foro que las lleve
     * todas no se enseña, se escriba como se escriba («Spotify to MP3», «E-Sign No Revoke for iOS 27»). Ver [AutomationSafety].
     */
    val hiddenTokenSets: List<Set<String>> by lazy {
        all.filter { it.status == AutoStatus.HIDDEN }.map { AutomationSafety.significant(it.name.substringBefore(" (").substringBefore(" [")) }.filter { it.isNotEmpty() } +
            blockPatterns.map { it.topicWords }.filter { it.isNotEmpty() }
    }

    /**
     * Hosts de la lista de bloqueo extra del catálogo (revisión del 10-dic): antes [AutoCatalog.blockPatterns] se leía y no lo usaba
     * nadie, y el bloqueo estaba copiado a mano en el código. Ahora una entrada nueva de `listaBloqueoExtra` bloquea sus enlaces y sus
     * temas sin tocar el código. Ver [ShortcutLinks.check] y [AutomationSafety.hiddenTopic].
     */
    val blockedHosts: Set<String> by lazy { blockPatterns.flatMap { it.hosts }.map { it.lowercase().removePrefix("www.") }.toSet() }

    companion object {
        /** Catálogo empaquetado (se lee una vez). */
        val bundled: AutoCatalog by lazy { AutomationCatalogParser.parse(AutomationCatalogJson.text) }
    }
}

/** Lector tolerante del catálogo: si falta un campo o una entrada está rota, se salta esa entrada y se anota (nunca se cae). */
object AutomationCatalogParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(text: String): AutoCatalog {
        val problems = mutableListOf<String>()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: return AutoCatalog("", emptyList(), emptyList(), emptyList(), listOf("catálogo ilegible"))
        val read = (root["items"] as? JsonArray).orEmpty().mapIndexedNotNull { i, e ->
            runCatching { item(e as JsonObject) }.getOrElse { problems += "atajo $i: ${it.message ?: "ilegible"}"; null }
        }.distinctBy { it.id }
        // Deduplicación entre repositorios (revisión 10-dic): antes solo se llamaba desde las pruebas; ahora el catálogo que se enseña
        // ya sale unido (por ID de RoutineHub, de iCloud y nombre + autor), con la publicación original y las cifras de cada fuente aparte.
        val items = AutomationDedup.merge(read)
        if (items.size < read.size) problems += "duplicados unidos: ${read.size - items.size}"
        val recipes = (root["recetas"] as? JsonArray).orEmpty().mapIndexedNotNull { i, e ->
            runCatching { recipe(e as JsonObject) }.getOrElse { problems += "receta $i: ${it.message ?: "ilegible"}"; null }
        }
        val blocks = (root["listaBloqueoExtra"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val p = o.str("patron") ?: return@mapNotNull null
            // Hosts: los de `hostsBloqueados` y los que vayan escritos en el patrón («shortcutsforios.com «R⤓Download»»).
            val written = Regex("[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(com|net|org|co|io|app|me|info|xyz|jp|es)\\b").findAll(p.lowercase()).map { it.value }
            val hosts = (o.list("hostsBloqueados").map { it.lowercase().trim() } + written).filter { ShortcutLinks.hostOf("https://$it/") != null }.distinct()
            AutoBlockPattern(p, o.str("motivo").orEmpty(), hosts)
        }
        return AutoCatalog(root.str("consultado").orEmpty(), items, recipes, blocks, problems)
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    private fun JsonObject.bool(k: String): Boolean = (this[k] as? JsonPrimitive)?.contentOrNull == "true"
    private fun JsonObject.long(k: String): Long? = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.toDoubleOrNull()?.toLong()
    private fun JsonObject.list(k: String): List<String> = when (val v = this[k]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        is JsonPrimitive -> listOfNotNull(v.contentOrNull?.trim()?.takeIf(String::isNotEmpty))
        else -> emptyList()
    }

    private fun item(o: JsonObject): AutomationItem {
        val id = o.str("id") ?: error("sin id")
        val name = o.str("name") ?: error("sin nombre")
        val url = o.str("url")?.let(ShortcutLinks::httpsOrNull) ?: error("sin publicación https")
        val category = AutoCategory.of(o.str("category")) ?: AutoCategory.SYSTEM
        val stats = (o["stats"] as? JsonArray).orEmpty().mapNotNull { e ->
            val s = e as? JsonObject ?: return@mapNotNull null
            val src = s.str("fuente") ?: return@mapNotNull null
            AutoStat(src, AutoSource.ofText(src), s.long("descargas"), s.long("votos"), s.str("tipoVotos").orEmpty(), s.str("periodo") ?: "total",
                s.str("fechaDato").orEmpty(), s.str("consultado").orEmpty(), s.str("url")?.let(ShortcutLinks::httpsOrNull).orEmpty(), s.str("nota").orEmpty())
        }
        return AutomationItem(
            id = id, name = name, category = category, sourceText = o.str("source").orEmpty(), url = url,
            routinehubId = o.str("routinehubId")?.let(ShortcutLinks::normRoutinehubId),
            // Solo enlaces iCloud con la forma exacta (https://www.icloud.com/shortcuts/ + 32 hexadecimales).
            icloudUrl = o.str("icloudUrl")?.let(ShortcutLinks::normalizeIcloud),
            icloudSecondary = o.str("icloudUrlSecundario")?.let(ShortcutLinks::normalizeIcloud),
            author = o.str("author") ?: "sin confirmar", versionText = o.str("version") ?: "sin confirmar",
            updatedText = o.str("updated") ?: "sin confirmar", publishedText = o.str("published") ?: "sin confirmar",
            stats = stats, iosText = o.str("ios") ?: "sin confirmar", summary = o.str("summaryEs").orEmpty(), whatFor = o.str("whatForEs").orEmpty(),
            permissions = o.str("permissions") ?: "sin confirmar", externalServices = o.str("externalServices") ?: "sin confirmar",
            keywords = o.list("keywordsEs"), risk = AutoRisk.of(o.str("risk")), riskNote = o.str("riskNote"), mandatory = o.bool("obligatorio"),
        )
    }

    private fun recipe(o: JsonObject): AutoRecipe = AutoRecipe(
        id = o.str("id") ?: error("sin id"), name = o.str("name") ?: error("sin nombre"),
        category = AutoCategory.of(o.str("category")) ?: AutoCategory.PRODUCTIVITY,
        url = o.str("url")?.let(ShortcutLinks::httpsOrNull).orEmpty(), triggers = o.list("disparador"), steps = o.list("pasos"),
        summary = o.str("summaryEs").orEmpty(), whatFor = o.str("whatForEs").orEmpty(), permissions = o.str("permissions").orEmpty(),
        iosText = o.str("ios").orEmpty(), externalServices = o.str("externalServices").orEmpty(), keywords = o.list("keywordsEs"),
        risk = AutoRisk.of(o.str("risk")), riskNote = o.str("riskNote"),
    )

    private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
}

/** Textos y fechas del catálogo (fechas ISO, fechas en inglés de RoutineHub y versiones de texto libre). */
object AutoText {
    private val iso = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

    /** La primera fecha ISO del texto («2026-11-29 (API RoutineHub)»); null si no hay o si no es válida. */
    fun firstIsoDate(s: String?): LocalDate? = s?.let { iso.find(it) }?.let { m ->
        runCatching { LocalDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
    }

    private val months = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
    private val monthsEs = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    private fun monthOf(w: String): Int? {
        val n = TextNorm.normalize(w).trimEnd('.')
        if (n.length < 3) return null
        val en = months.indexOfFirst { it.startsWith(n) }
        if (en >= 0) return en + 1
        val es = monthsEs.indexOfFirst { it.startsWith(n) }
        return if (es >= 0) es + 1 else null
    }

    /**
     * Lector tolerante de las fechas de `Release` de RoutineHub: «November 26, 2026», «Nov 26 2026», «26 November 2026», «Sept. 3, 2026»
     * y también ISO. Null si no se entiende (nunca se inventa).
     */
    fun parseRelease(s: String?): LocalDate? {
        if (s.isNullOrBlank()) return null
        firstIsoDate(s)?.let { return it }
        val words = s.replace(",", " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        val year = words.firstOrNull { it.length == 4 && it.all(Char::isDigit) }?.toInt() ?: return null
        val month = words.firstNotNullOfOrNull(::monthOf) ?: return null
        val day = words.firstOrNull { w -> w.trimEnd('.').let { it.length in 1..2 && it.all(Char::isDigit) } }?.trimEnd('.')?.toInt()
            ?: words.firstNotNullOfOrNull { w -> Regex("^(\\d{1,2})(st|nd|rd|th)$").find(w.lowercase())?.groupValues?.get(1)?.toInt() } ?: return null
        return runCatching { LocalDate(year, month, day) }.getOrNull()
    }

    /** «10-12-2026» de «2026-12-10» (o el texto tal cual si no es una fecha). */
    fun date(isoText: String): String = firstIsoDate(isoText)?.let { d ->
        "${d.day.toString().padStart(2, '0')}-${(d.month.ordinal + 1).toString().padStart(2, '0')}-${d.year}"
    } ?: isoText

    fun date(d: LocalDate): String = date(d.toString())

    fun period(p: String): String = when (TextNorm.normalize(p)) { "mes" -> "último mes"; "semana" -> "última semana"; "total" -> "total"; else -> p }

    /**
     * Versión normalizada para comparar (texto libre, no semver): minúsculas, sin «v»/«versión» delante ni espacios. «R.1.0.1» y
     * «r.1.0.1» son la misma; «v5.2.0» y «5.2.0» también.
     */
    fun normVersion(v: String?): String = TextNorm.normalize(v.orEmpty()).replace(Regex("^(version|versión|ver\\.?|v)\\s*"), "").replace(" ", "")

    /** Versión limpia de la anotación del catálogo («27.0 (API RoutineHub)» → «27.0»); vacía si no lo es. */
    fun cleanVersion(text: String): String {
        val t = text.substringBefore(" (").trim()
        if (t.isEmpty() || ':' in t || t.length > 20 || TextNorm.normalize(t).startsWith("sin confirmar") || t.contains(' ')) return ""
        return t
    }

    /** Número con puntos de miles («10.180.684»). */
    fun count(n: Long): String {
        val s = kotlin.math.abs(n).toString()
        val out = StringBuilder()
        s.reversed().forEachIndexed { i, c -> if (i > 0 && i % 3 == 0) out.append('.'); out.append(c) }
        return (if (n < 0) "-" else "") + out.reverse().toString()
    }

    /** Cifra corta para la tarjeta («10,2 M», «38,7 mil», «950»). */
    fun short(n: Long): String = when {
        n >= 1_000_000 -> (n / 100_000).let { "${it / 10},${it % 10} M" }.replace(",0 M", " M")
        n >= 10_000 -> "${n / 1000} mil"
        n >= 1_000 -> (n / 100).let { "${it / 10},${it % 10} mil" }.replace(",0 mil", " mil")
        else -> n.toString()
    }
}

/**
 * Validación de enlaces (decisión 5 del director): HTTPS obligatorio; iCloud solo `www.icloud.com/shortcuts/` + 32 hexadecimales;
 * sin acortadores ni puntuación final; fichas solo de los hosts de la lista blanca y de los de autor del catálogo. Lo demás no se
 * abre o se pide confirmación enseñando el host.
 */
object ShortcutLinks {
    /** Hosts fijos de la lista blanca (más los de autor presentes en el catálogo, [AutoCatalog.catalogHosts]). */
    internal val baseHosts = setOf("routinehub.co", "shareshortcuts.com", "shortcutsgallery.com", "talk.automators.fm", "www.reddit.com", "www.macstories.net")
    internal const val ICLOUD_HOST = "www.icloud.com"
    /** Acortadores: esconden el destino real; nunca se abren. */
    internal val shorteners = setOf("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "ow.ly", "buff.ly", "cutt.ly", "rebrand.ly", "shorturl.at",
        "rb.gy", "tiny.cc", "s.id", "t.ly", "v.gd", "lnkd.in", "shorturl.com", "bl.ink", "short.io", "rotf.lol", "linktr.ee")
    /**
     * Hosts bloqueados siempre por decisión del director (iOSHaven no es fuente fiable). Los de la lista de bloqueo extra del catálogo
     * salen de ahí ([AutoCatalog.blockedHosts]); antes estaban copiados aquí a mano.
     */
    internal val blockedHosts = setOf("ioshaven.com")
    private val trailing = ".,;:!?)]}>»\"'”’…"
    private val hex32 = Regex("^[0-9a-fA-F]{32}$")
    private val hostShape = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /** Quita espacios y la puntuación final que se cuela al copiar de un texto. */
    fun trim(raw: String): String = raw.trim().trimEnd { it in trailing }

    /** Host en minúsculas de un enlace https bien formado; null si no lo es (http, usuario@, puerto, caracteres raros…). */
    fun hostOf(raw: String): String? {
        val t = trim(raw)
        if (!t.startsWith("https://", ignoreCase = true)) return null
        if (t.any { it.isWhitespace() || it.code < 0x20 || it == '\\' }) return null
        val authority = t.substring(8).substringBefore('/').substringBefore('?').substringBefore('#')
        if ('@' in authority || ':' in authority || authority.isEmpty()) return null
        val host = authority.lowercase().trimEnd('.')
        if (!hostShape.matches(host)) return null
        // Direcciones IP: nunca son la publicación de un autor.
        if (host.split('.').all { p -> p.all(Char::isDigit) }) return null
        return host
    }

    /** El enlace tal cual (recortado) si es https y bien formado; null si no. */
    fun httpsOrNull(raw: String): String? = hostOf(raw)?.let { h -> trim(raw).let { "https://" + h + it.substring(8).dropWhile { c -> c != '/' && c != '?' && c != '#' } } }

    /** ID de iCloud (32 hexadecimales en minúsculas) o null si el enlace no tiene la forma exacta. */
    fun icloudId(raw: String): String? {
        val host = hostOf(raw) ?: return null
        if (host != ICLOUD_HOST && host != "icloud.com") return null
        val path = trim(raw).substring(8).substringAfter('/', "").substringBefore('?').substringBefore('#').trimEnd('/')
        val parts = path.split('/')
        if (parts.size != 2 || parts[0] != "shortcuts" || !hex32.matches(parts[1])) return null
        return parts[1].lowercase()
    }

    /** `https://www.icloud.com/shortcuts/<id>` (normaliza «icloud.com» y quita consulta y fragmento) o null. */
    fun normalizeIcloud(raw: String): String? = icloudId(raw)?.let { "https://$ICLOUD_HOST/shortcuts/$it" }

    /** Qué hacer con un enlace. */
    sealed interface Check {
        val url: String
        /** Enlace iCloud del autor: Atajos enseña la vista previa y la persona pulsa «Añadir atajo». */
        data class Icloud(override val url: String, val id: String) : Check
        /** Publicación de un host de la lista blanca. */
        data class Trusted(override val url: String, val host: String) : Check
        /** Host fuera de la lista: solo con confirmación, enseñando el host. */
        data class Ask(override val url: String, val host: String) : Check
        /** No se abre nunca. */
        data class Rejected(override val url: String, val reason: String) : Check
    }

    fun check(raw: String, catalog: AutoCatalog = AutoCatalog.bundled): Check {
        val t = trim(raw)
        val host = hostOf(t) ?: return Check.Rejected(t, if (t.startsWith("http://", true)) "Solo se abren enlaces seguros (https)." else "No es un enlace web válido.")
        val bare = host.removePrefix("www.")
        if (host in shorteners || bare in shorteners) return Check.Rejected(t, "Es un acortador de enlaces: esconde el destino real.")
        if ((blockedHosts + catalog.blockedHosts).any { bare == it || bare.endsWith(".$it") }) return Check.Rejected(t, "Ese sitio está en la lista de bloqueo de AllThis.")
        if (host == ICLOUD_HOST || host == "icloud.com") {
            val id = icloudId(t) ?: return Check.Rejected(t, "No es un enlace de atajo de iCloud válido (https://www.icloud.com/shortcuts/ y 32 caracteres).")
            if (id in catalog.blockedIcloud) return Check.Rejected(t, "Ese atajo está bloqueado por seguridad.")
            return Check.Icloud("https://$ICLOUD_HOST/shortcuts/$id", id)
        }
        // RoutineHub (revisión 10-dic): cualquier número de la ruta que sea el de un excluido bloquea el enlace, con ceros delante
        // («/shortcut/015144/»), con otra ruta o con mayúsculas («/Shortcut/15144/»). Antes solo se miraba `/shortcut/<número>` exacto.
        if (bare == "routinehub.co") {
            val path = t.substring(8).dropWhile { it != '/' && it != '?' && it != '#' }
            val ids = Regex("\\d{1,12}").findAll(path).mapNotNull { normRoutinehubId(it.value) }.toSet()
            if (ids.any { it in catalog.blockedRoutinehub }) return Check.Rejected(t, "Ese atajo está bloqueado por seguridad.")
        }
        val allowed = baseHosts + catalog.catalogHosts
        val url = httpsOrNull(t) ?: return Check.Rejected(t, "No es un enlace web válido.")
        return if (host in allowed) Check.Trusted(url, host) else Check.Ask(url, host)
    }

    /** ID de una ficha de RoutineHub (`https://routinehub.co/shortcut/14796/`), sin ceros delante y sin distinguir mayúsculas. */
    fun routinehubIdOf(raw: String): String? {
        val host = hostOf(raw) ?: return null
        if (host.removePrefix("www.") != "routinehub.co") return null
        val path = trim(raw).substring(8).dropWhile { it != '/' && it != '?' && it != '#' }.substringBefore('?').substringBefore('#')
        return Regex("^/shortcut/(\\d{1,12})(/.*)?$", RegexOption.IGNORE_CASE).find(path)?.groupValues?.get(1)?.let(::normRoutinehubId)
    }

    /** «015144» → «15144»; null si no es un número de 1 a 7 cifras (sin contar los ceros de delante) o es 0. */
    fun normRoutinehubId(s: String): String? {
        val t = s.trim()
        if (t.isEmpty() || !t.all(Char::isDigit)) return null
        val n = t.trimStart('0')
        return n.takeIf { it.isNotEmpty() && it.length <= 7 }
    }
}

/** Deduplicación entre repositorios: por ID de RoutineHub, ID de iCloud y nombre normalizado + autor, quedándose con la original. */
object AutomationDedup {
    /** «Yas Download» → «yas download»; sin tildes, signos ni lo que va entre paréntesis. */
    fun normName(s: String): String = TextNorm.words(s.substringBefore(" (").substringBefore(" - ").substringBefore(" «")).joinToString(" ")

    /** Primer nombre del autor («yas8p (ShareShortcuts); probablemente…» → «yas8p»); sin «@» ni «u/». */
    fun normAuthor(s: String): String = TextNorm.normalize(s.substringBefore(" (").substringBefore(";").substringBefore(",").trim())
        .removePrefix("@").removePrefix("u/").trim()

    /** Cuánto se parece a la publicación original (más es mejor). */
    internal fun originality(i: AutomationItem): Int {
        var p = 0
        if (i.icloudUrl != null) p += 4
        p += when (i.source) {
            AutoSource.ROUTINEHUB, AutoSource.AUTHOR, AutoSource.MACSTORIES -> 3
            AutoSource.SHARESHORTCUTS -> 2
            AutoSource.SHORTCUTSGALLERY, AutoSource.REDDIT, AutoSource.AUTOMATORS -> 1
            else -> 0
        }
        if (i.mandatory) p += 2
        return p
    }

    /**
     * Une los duplicados: en cada grupo queda la publicación más original (y, a igualdad, la publicada antes); las cifras de las
     * demás se conservan aparte, cada una con su fuente (nunca se suman).
     */
    fun merge(items: List<AutomationItem>): List<AutomationItem> {
        val n = items.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int { var r = x; while (parent[r] != r) r = parent[r]; return r }
        fun union(a: Int, b: Int) { val ra = find(a); val rb = find(b); if (ra != rb) parent[rb] = ra }
        val seen = HashMap<String, Int>()
        items.forEachIndexed { i, it ->
            val keys = listOfNotNull(
                it.routinehubId?.let { r -> "rh:$r" },
                it.icloudUrl?.let(ShortcutLinks::icloudId)?.let { c -> "ic:$c" },
                it.icloudSecondary?.let(ShortcutLinks::icloudId)?.let { c -> "ic:$c" },
                normAuthor(it.author).takeIf { a -> a.isNotBlank() && a != "sin confirmar" }?.let { a -> "na:${normName(it.name)}|$a" },
            )
            keys.forEach { k -> seen[k]?.let { j -> union(j, i) } ?: run { seen[k] = i } }
        }
        val groups = items.indices.groupBy(::find)
        return groups.values.flatMap { idx ->
            val all = idx.map { items[it] }
            // Si un miembro está excluido, el grupo entero lo está (revisión 10-dic): una copia «limpia» de un atajo bloqueado subida a
            // otro repositorio no se enseña nunca y sus ID siguen bloqueando los enlaces que lleguen del foro.
            val excluded = all.filter { it.risk == AutoRisk.EXCLUDE }
            if (excluded.isNotEmpty()) return@flatMap excluded + (all - excluded.toSet()).map {
                it.copy(risk = AutoRisk.EXCLUDE, mandatory = false, riskNote = "Copia de un atajo bloqueado.")
            }
            val best = all.sortedWith(compareByDescending<AutomationItem> { originality(it) }
                .thenBy { it.publishedDate?.toEpochDays() ?: Long.MAX_VALUE }.thenBy { it.id }).first()
            val extra = all.filter { it !== best }.flatMap { it.stats }
                .filter { s -> best.stats.none { b -> b.source == s.source && b.period == s.period } }.distinctBy { it.source + "|" + it.period }
            listOf(if (extra.isEmpty()) best else best.copy(stats = best.stats + extra))
        }.sortedBy { m -> items.indexOfFirst { it.id == m.id } }
    }
}
