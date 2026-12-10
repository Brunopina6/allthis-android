package com.allthis.ios.data

import kotlinx.datetime.LocalDate

/**
 * Buscador local del Centro de automatizaciones (decisión 6 del director), sin IA: normaliza (minúsculas, sin tildes, singular
 * básico), quita las palabras vacías («quiero», «mediante»…), amplía con sinónimos e intenciones («aparqué» → aparcamiento, coche,
 * CarPlay) y puntúa por campos (nombre > palabras clave > finalidad > resumen > categoría), perdonando erratas pequeñas.
 */
object AutomationSearch {
    internal val stopWords = setOf(
        "quiero", "querria", "quisiera", "necesito", "busco", "saber", "utilizar", "usar", "mediante", "con", "para", "por", "de", "del",
        "la", "el", "los", "las", "lo", "un", "una", "unos", "unas", "mi", "mis", "tu", "tus", "su", "sus", "que", "en", "a", "al", "y", "o",
        "me", "como", "hacer", "poder", "puedo", "algo", "este", "esta", "ese", "esa", "desde", "sin", "se", "es", "ver", "tener", "donde",
        "cual", "cuando", "muy", "mas", "le", "les", "nos", "atajo", "atajos", "shortcut", "shortcuts",
    )

    /** Singular básico: «gastos» → «gasto», «canciones» → «cancion», «luces» → «luz». Las palabras cortas se quedan igual. */
    fun stem(w: String): String = when {
        w.length < 4 -> w
        w.endsWith("ones") -> w.dropLast(2)
        w.endsWith("ces") && w.length > 4 -> w.dropLast(3) + "z"
        w.endsWith("es") && w.length > 4 && w[w.length - 3] in "rlndj" -> w.dropLast(2)
        w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }

    private fun words(s: String): List<String> = TextNorm.words(s).map(::stem)
    private fun phrase(s: String): String = words(s).joinToString(" ")

    /** Sinónimos e intenciones: palabra (ya en singular y sin tildes) → frases relacionadas. */
    internal val intents: Map<String, List<String>> = buildMap {
        fun put(keys: List<String>, values: List<String>) = keys.forEach { k -> put(stem(TextNorm.normalize(k)), values) }
        put(listOf("bateria", "autonomia", "duracion", "carga", "cargador", "battery"),
            listOf("bateria", "salud de la bateria", "bajo consumo", "ahorrar bateria", "autonomia", "cargador", "ciclos de carga"))
        put(listOf("aparque", "aparcar", "aparcado", "aparcamiento", "aparco", "parking", "estacionar", "aparcada"),
            listOf("aparcamiento", "coche aparcado", "coche", "carplay", "parking", "donde aparque"))
        put(listOf("gasto", "gastar", "finanza", "dinero", "pago", "pagar", "ingreso", "saldo", "presupuesto"),
            listOf("finanzas", "gasto", "apple pay", "wallet", "transaccion", "presupuesto", "ingreso", "banco"))
        put(listOf("comprimir", "compresion", "compresor", "compressor", "reducir"),
            listOf("compressor", "comprimir", "reducir tamano", "convertir video"))
        put(listOf("video", "pelicula"), listOf("video", "mp4", "mov"))
        put(listOf("chatgpt", "gpt", "openai", "ia", "ai", "inteligencia", "siri", "asistente", "chatbot"),
            listOf("ia", "inteligencia artificial", "chatgpt", "asistente ia", "asistente", "siri"))
        put(listOf("foto", "imagen", "fotografia"), listOf("foto", "fotografia", "imagen", "captura"))
        put(listOf("musica", "cancion", "audio"), listOf("musica", "cancion", "audio"))
        put(listOf("descargar", "bajar", "descarga"), listOf("descargar", "descargador", "guardar"))
        put(listOf("trabajo", "fichar", "horario", "jornada"), listOf("trabajo", "horario laboral", "fichar", "horas extra"))
        put(listOf("casa", "domotica", "luz", "homekit"), listOf("domotica", "homekit", "casa", "escena"))
        put(listOf("alarma", "despertador", "madrugar"), listOf("alarma", "despertador", "calendario"))
        put(listOf("fondo", "wallpaper"), listOf("fondo de pantalla", "wallpaper"))
        put(listOf("agua", "altavoz", "mojado"), listOf("expulsar agua", "altavoz"))
        put(listOf("copia", "backup", "exportar"), listOf("copia de seguridad", "exportar copias"))
        put(listOf("coche", "conducir"), listOf("coche", "carplay", "aparcamiento", "automovil"))
    }

    /** Palabras útiles de la consulta (sin vacías y en singular); si todas eran vacías, las de la consulta tal cual. */
    fun tokens(query: String): List<String> {
        val all = TextNorm.words(query)
        val useful = all.filter { it !in stopWords }.map(::stem)
        return (useful.ifEmpty { all.map(::stem) }).distinct()
    }

    private class Field(val words: List<String>, val text: String, val weight: Double)

    private fun field(s: String, weight: Double) = words(s).let { w -> Field(w, " " + w.joinToString(" ") + " ", weight) }

    /** Cuánto casa un término (palabra o frase) con un campo: 1 exacto, 0,8 prefijo, 0,6 con una errata pequeña. */
    private fun termScore(term: String, f: Field): Double {
        if (' ' in term) return if (f.text.contains(" $term ")) 1.0 else 0.0
        if (term in f.words) return 1.0
        if (term.length >= 3 && f.words.any { it.startsWith(term) }) return 0.8
        if (term.length >= 4) {
            val max = if (term.length >= 7) 2 else 1
            if (f.words.any { w -> w.length >= 4 && kotlin.math.abs(w.length - term.length) <= max && DataSearch.distance(term, w, max) <= max }) return 0.6
        }
        return 0.0
    }

    /** Puntuación de unos campos (nombre, palabras clave…) para la consulta; 0 = no casa. */
    internal fun score(query: String, fields: List<Pair<String, Double>>): Double {
        val q = tokens(query)
        if (q.isEmpty()) return 0.0
        val fs = fields.map { (s, w) -> field(s, w) }
        var total = 0.0
        for (t in q) {
            val expansions = listOf(t to 1.0) + intents[t].orEmpty().map { phrase(it) to 0.6 }
            total += expansions.maxOf { (term, w) -> fs.maxOf { f -> termScore(term, f) * f.weight * w } }
        }
        // La frase entera (o una palabra clave entera dentro de la consulta): «quiero saber dónde aparqué».
        val whole = phrase(query)
        if (whole.length >= 6) {
            val kws = fields.getOrNull(1)?.first?.split('\u0001')?.map(::phrase).orEmpty()
            if (kws.any { k -> k.length >= 8 && (" $whole ".contains(" $k ") || " $k ".contains(" $whole ")) }) total += 15.0
            if (fs.first().text.contains(" $whole ")) total += 12.0
        }
        return total
    }

    internal const val MIN_SCORE = 2.0

    private fun itemFields(i: AutomationItem) = listOf(i.name to 10.0, i.keywords.joinToString("\u0001") to 6.0, i.whatFor to 4.0,
        i.summary to 3.0, i.category.label to 2.0, AutomationDedup.normAuthor(i.author) to 1.0)

    private fun ownFields(a: OwnAutomation) = listOf(a.title to 10.0, a.keywords.joinToString("\u0001") to 6.0, a.whatFor to 4.0,
        a.summary to 3.0, a.category.label to 2.0)

    /**
     * Atajos del catálogo para [query], los mejores primero (nunca los ocultos). Los bloqueados y obsoletos salen, pero detrás. Sin
     * consulta, todos en el orden recibido.
     */
    fun search(query: String, items: List<AutomationItem>, max: Int = 60): List<AutomationItem> {
        val shown = items.filter { it.status != AutoStatus.HIDDEN }
        if (query.isBlank()) return shown
        return shown.map { i -> i to score(query, itemFields(i)) * (if (i.installable) 1.0 else 0.5) }
            .filter { it.second >= MIN_SCORE }
            .sortedWith(compareByDescending<Pair<AutomationItem, Double>> { it.second }.thenBy { TextNorm.normalize(it.first.name) })
            .take(max).map { it.first }
    }

    /** Atajos propios de AllThis para [query] (acciones y recetas). */
    fun searchOwn(query: String, own: List<OwnAutomation> = OwnAutomations.all, max: Int = 6): List<OwnAutomation> {
        if (query.isBlank()) return own
        return own.map { it to score(query, ownFields(it)) }.filter { it.second >= MIN_SCORE }
            .sortedWith(compareByDescending<Pair<OwnAutomation, Double>> { it.second }.thenBy { it.first.title }).take(max).map { it.first }
    }

    // ── «Preguntar a la IA» (opcional, apagado por defecto): solo reordena los resultados locales ──

    /** Texto para el modelo local: la consulta y los resultados numerados. Nunca datos de la persona. */
    fun aiPrompt(query: String, results: List<AutomationItem>): Pair<String, String> {
        val system = "Ordena atajos de iPhone por lo bien que responden a la petición. Contesta solo con los números, separados por comas, del más útil al menos útil."
        val list = results.take(AI_MAX).mapIndexed { i, it -> "${i + 1}. ${it.name}: ${it.summary.take(140)}" }.joinToString("\n")
        return system to "Petición: ${query.take(200)}\n\nAtajos:\n$list"
    }

    internal const val AI_MAX = 8

    /**
     * Aplica el orden que propone la IA: solo números válidos y sin repetir; lo que la IA no nombra sigue detrás en su orden. Nunca
     * añade ni quita resultados.
     */
    fun applyAiOrder(results: List<AutomationItem>, answer: String): List<AutomationItem> {
        val head = results.take(AI_MAX)
        val picked = Regex("\\d+").findAll(answer).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..head.size }.distinct().map { head[it - 1] }.toList()
        return picked + head.filter { it !in picked } + results.drop(AI_MAX)
    }
}

/** Orden de la lista. */
enum class AutoSort(val label: String) {
    DOWNLOADS("Descargas"), VOTES("Votos"), RATING("Valoración"), NAME("Nombre"), PUBLISHED("Publicación"), UPDATED("Actualización")
}

/** Estado de instalación que conoce AllThis (nunca adivina: «instalado» solo si la persona lo dice). */
enum class InstallState(val label: String) {
    NONE(""), STARTED("Instalación iniciada"), OWNED("Lo tienes"), UPDATE("Actualización disponible")
}

/**
 * Clasificaciones (decisión 2 del director): «Más descargados» y «Más votados» solo dentro de cada fuente o con la cifra de la fuente
 * principal del atajo, diciendo cuál; nunca se suman plataformas ni se mezclan periodos.
 */
object AutomationRanking {
    /** Fecha de la última versión conocida: la de RoutineHub si se consultó y es más reciente; si no, la del catálogo. */
    fun effectiveUpdate(i: AutomationItem, rh: Map<String, RhLatest>): LocalDate? {
        val api = i.routinehubId?.let { rh[it] }?.takeIf { it.version.isNotBlank() }?.let { AutoText.parseRelease(it.release) }
        val cat = i.updatedDate
        return listOfNotNull(api, cat).maxOrNull()
    }

    /** Versión publicada más reciente conocida (RoutineHub si se consultó; si no, la del catálogo). */
    fun latestVersion(i: AutomationItem, rh: Map<String, RhLatest>): String =
        i.routinehubId?.let { rh[it] }?.version?.takeIf { it.isNotBlank() } ?: i.baselineVersion

    fun sort(items: List<AutomationItem>, by: AutoSort, rh: Map<String, RhLatest> = emptyMap()): List<AutomationItem> {
        val name = compareBy<AutomationItem> { TextNorm.normalize(it.name) }
        fun <T : Comparable<T>> desc(f: (AutomationItem) -> T?): Comparator<AutomationItem> =
            compareBy<AutomationItem> { f(it) == null }.thenByDescending(f).then(name)
        return when (by) {
            AutoSort.DOWNLOADS -> items.sortedWith(desc { it.primaryStat?.downloads })
            AutoSort.VOTES -> items.sortedWith(desc { it.primaryStat?.votes })
            AutoSort.RATING -> items.sortedWith(desc { it.rating?.rating })
            AutoSort.NAME -> items.sortedWith(name)
            AutoSort.PUBLISHED -> items.sortedWith(desc { it.publishedDate })
            AutoSort.UPDATED -> items.sortedWith(desc { effectiveUpdate(it, rh) })
        }
    }

    /** Fuentes con cifras de al menos [min] atajos (texto exacto de la fuente y periodo), la que más tiene primero. */
    fun sources(items: List<AutomationItem>, min: Int = 2): List<String> = items.flatMap { i -> i.stats.filter { it.downloads != null || it.votes != null }.map { it.source }.distinct() }
        .groupingBy { it }.eachCount().filter { it.value >= min }.entries.sortedByDescending { it.value }.map { it.key }

    /** Los atajos con cifra de [source], ordenados por descargas o por votos de esa fuente (con la cifra para enseñarla). */
    fun topBySource(items: List<AutomationItem>, source: String, votes: Boolean, max: Int = 10): List<Pair<AutomationItem, AutoStat>> =
        items.filter { it.installable || it.status == AutoStatus.OBSOLETE || it.status == AutoStatus.BLOCKED }
            .mapNotNull { i -> i.stats.firstOrNull { it.source == source && (if (votes) it.votes else it.downloads) != null }?.let { i to it } }
            .filter { it.first.status != AutoStatus.HIDDEN }
            .sortedWith(compareByDescending<Pair<AutomationItem, AutoStat>> { (if (votes) it.second.votes else it.second.downloads) ?: 0 }.thenBy { it.first.name })
            .take(max)

    /** Actualizados recientemente: por fecha de la última versión conocida. */
    fun recentlyUpdated(items: List<AutomationItem>, rh: Map<String, RhLatest>, max: Int = 10): List<Pair<AutomationItem, LocalDate>> =
        items.filter { it.installable }.mapNotNull { i -> effectiveUpdate(i, rh)?.let { i to it } }.sortedByDescending { it.second }.take(max)

    /** Nuevos: por fecha de publicación. */
    fun newest(items: List<AutomationItem>, max: Int = 10): List<Pair<AutomationItem, LocalDate>> =
        items.filter { it.installable }.mapNotNull { i -> i.publishedDate?.let { i to it } }.sortedByDescending { it.second }.take(max)

    /** Recomendados: sin avisos de seguridad; primero los confirmados en iOS 27 y con enlace iCloud del autor. */
    fun recommended(items: List<AutomationItem>, max: Int = 10): List<AutomationItem> =
        items.filter { it.status == AutoStatus.NORMAL }.sortedWith(
            compareByDescending<AutomationItem> { it.ios27Confirmed }.thenByDescending { it.icloudUrl != null }.thenByDescending { it.mandatory }
                .thenBy { TextNorm.normalize(it.name) }).take(max)

    /** Estado de instalación de [i] con lo que sabe AllThis. */
    fun installState(i: AutomationItem, st: AutomationState): InstallState {
        val known = st.knownVersions[i.id]
        val owned = st.owned.any { it.id == i.id }
        if (owned) {
            val latest = latestVersion(i, st.routinehub)
            return if (!known.isNullOrBlank() && latest.isNotBlank() && AutoText.normVersion(known) != AutoText.normVersion(latest)) InstallState.UPDATE else InstallState.OWNED
        }
        return if (st.installs.any { it.id == i.id }) InstallState.STARTED else InstallState.NONE
    }
}
