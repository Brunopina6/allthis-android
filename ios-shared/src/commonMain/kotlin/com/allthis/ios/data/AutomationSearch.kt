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
     * Atajos del catálogo para [query], los mejores primero (nunca los ocultos). Los bloqueados y obsoletos salen, pero siempre detrás
     * de todos los instalables (revisión 10-dic: antes solo se les dividía la puntuación y podían quedar delante). Sin consulta, todos en
     * el orden recibido.
     */
    fun search(query: String, items: List<AutomationItem>, max: Int = 60): List<AutomationItem> {
        val shown = items.filter { it.status != AutoStatus.HIDDEN }
        if (query.isBlank()) return shown
        return shown.map { i -> i to score(query, itemFields(i)) }
            .filter { it.second >= MIN_SCORE }
            .sortedWith(compareByDescending<Pair<AutomationItem, Double>> { it.first.installable }.thenByDescending { it.second }
                .thenBy { TextNorm.normalize(it.first.name) })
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

/** Un grupo de la lista ordenada por descargas o votos: cifras de un mismo periodo (o sin cifra). */
data class AutoPeriodGroup(val period: String?, val title: String, val items: List<AutomationItem>)

/**
 * Clasificaciones (decisión 2 del director): «Más descargados» y «Más votados» solo dentro de cada fuente o con la cifra de la fuente
 * principal del atajo, diciendo cuál; nunca se suman plataformas ni se mezclan periodos.
 */
object AutomationRanking {
    /** Orden de los periodos: los totales primero, después el último mes y la última semana; lo demás, al final. */
    internal fun periodRank(p: String?): Int = when (p) { "total" -> 0; "mes" -> 1; "semana" -> 2; null -> 4; else -> 3 }

    /** Cifra con la que se ordena un atajo por descargas o votos: la de su fuente principal (la primera anotada con esa cifra). */
    fun rankStat(i: AutomationItem, votes: Boolean): AutoStat? = i.stats.firstOrNull { (if (votes) it.votes else it.downloads) != null }

    private fun metric(s: AutoStat?, votes: Boolean): Long? = if (votes) s?.votes else s?.downloads

    /**
     * Grupos de la lista ordenada por descargas o votos (revisión 10-dic): primero las cifras totales, después las del último mes y las
     * de la última semana, y al final los que no tienen cifra. Dentro de cada grupo se ordena por la cifra; entre grupos nunca se compara.
     */
    fun periodGroups(items: List<AutomationItem>, by: AutoSort): List<AutoPeriodGroup> {
        val votes = when (by) { AutoSort.DOWNLOADS -> false; AutoSort.VOTES -> true; else -> return listOf(AutoPeriodGroup(null, "", items)) }
        val noun = if (votes) "votos" else "descargas"
        return sort(items, by).groupBy { rankStat(it, votes)?.periodKey }.entries.sortedBy { periodRank(it.key) }.map { (p, list) ->
            val title = when (p) {
                null -> "Sin cifra de $noun"
                "total" -> "Cifras totales de $noun"
                else -> "Cifras de $noun del ${AutoText.period(p)} (no se comparan con los totales)"
            }
            AutoPeriodGroup(p, title, list)
        }
    }

    /** Fecha de la última versión conocida: la de RoutineHub si se consultó y es más reciente; si no, la del catálogo. */
    fun effectiveUpdate(i: AutomationItem, rh: Map<String, RhLatest>): LocalDate? {
        val api = i.routinehubId?.let { rh[it] }?.takeIf { it.version.isNotBlank() }?.let { AutoText.parseRelease(it.release) }
        val cat = i.updatedDate
        return listOfNotNull(api, cat).maxOrNull()
    }

    /** Versión publicada más reciente conocida (RoutineHub si se consultó; si no, la del catálogo). */
    fun latestVersion(i: AutomationItem, rh: Map<String, RhLatest>): String =
        i.routinehubId?.let { rh[it] }?.version?.takeIf { it.isNotBlank() } ?: i.baselineVersion

    /**
     * Versión que publica ahora el autor, solo si se sabe: la de RoutineHub si respondió bien en las últimas 24 h; la del catálogo si el
     * atajo no está en RoutineHub (no hay otra forma de saberlo). Vacía si hay que esperar a la próxima consulta.
     */
    fun verifiedVersion(i: AutomationItem, rh: Map<String, RhLatest>, now: Long): String {
        val id = i.routinehubId ?: return i.baselineVersion
        val e = rh[id]?.takeIf { it.version.isNotBlank() && it.okAt > 0 && now - it.okAt < AutomationSync.DAY } ?: return ""
        return e.version
    }

    fun sort(items: List<AutomationItem>, by: AutoSort, rh: Map<String, RhLatest> = emptyMap()): List<AutomationItem> {
        val name = compareBy<AutomationItem> { TextNorm.normalize(it.name) }
        fun <T : Comparable<T>> desc(f: (AutomationItem) -> T?): Comparator<AutomationItem> =
            compareBy<AutomationItem> { f(it) == null }.thenByDescending(f).then(name)
        return when (by) {
            // Revisión 10-dic: primero por periodo (totales, último mes, última semana) y solo después por la cifra, para no comparar
            // los 1.293 del último mes de un atajo con los millones totales de otro.
            AutoSort.DOWNLOADS, AutoSort.VOTES -> {
                val votes = by == AutoSort.VOTES
                items.sortedWith(compareBy<AutomationItem> { periodRank(rankStat(it, votes)?.periodKey) }
                    .thenByDescending { metric(rankStat(it, votes), votes) ?: 0L }.then(name))
            }
            AutoSort.RATING -> items.sortedWith(desc { it.rating?.rating })
            AutoSort.NAME -> items.sortedWith(name)
            AutoSort.PUBLISHED -> items.sortedWith(desc { it.publishedDate })
            AutoSort.UPDATED -> items.sortedWith(desc { effectiveUpdate(it, rh) })
        }
    }

    /**
     * Clasificaciones con cifras de votos o descargas ([votes]) de al menos [min] atajos: una por fuente ([AutoStat.label]) y periodo
     * (revisión 10-dic: antes se agrupaba solo por el texto de la fuente y el resumen de gluebyte mezclaba totales, meses y semanas). La
     * que más atajos tiene, primero; a igualdad, los totales antes.
     */
    fun sources(items: List<AutomationItem>, votes: Boolean, min: Int = 2): List<AutoRankSource> =
        items.filter { it.status != AutoStatus.HIDDEN }
            .flatMap { i -> i.stats.filter { metric(it, votes) != null }.map { AutoRankSource(it.label, it.periodKey) }.distinct() }
            .groupingBy { it }.eachCount().filter { it.value >= min }.entries
            .sortedWith(compareByDescending<Map.Entry<AutoRankSource, Int>> { it.value }.thenBy { periodRank(it.key.period) }.thenBy { it.key.label })
            .map { it.key }

    /** Los atajos con cifra de [source] (fuente y periodo), ordenados por descargas o por votos de esa fuente (con la cifra para enseñarla). */
    fun topBySource(items: List<AutomationItem>, source: AutoRankSource, votes: Boolean, max: Int = 10): List<Pair<AutomationItem, AutoStat>> =
        items.filter { it.installable || it.status == AutoStatus.OBSOLETE || it.status == AutoStatus.BLOCKED }
            .mapNotNull { i -> i.stats.firstOrNull { source.matches(it) && metric(it, votes) != null }?.let { i to it } }
            .sortedWith(compareByDescending<Pair<AutomationItem, AutoStat>> { metric(it.second, votes) ?: 0 }.thenBy { it.first.name })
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
