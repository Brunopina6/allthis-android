package com.allthis.core.data.repository

import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.text.Fuzzy
import com.allthis.core.common.text.TextNormalizer
import com.allthis.core.data.Clock
import com.allthis.core.data.model.InboxStatus
import com.allthis.core.database.dao.SearchDao
import com.allthis.core.database.entity.SearchHistoryEntity
import com.allthis.core.database.entity.SearchIndexEntity
import kotlinx.coroutines.CoroutineScope
import com.allthis.core.finance.Money
import com.allthis.core.finance.PayslipParser
import com.allthis.core.finance.TxStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Cada categoría declara de qué módulos depende: si alguno está protegido y bloqueado, sus resultados no se muestran. */
enum class SearchCategory(val label: String, val modules: List<String>) {
    EVENTS("Cuentas atrás y eventos", listOf(ModuleIds.COUNTDOWN, ModuleIds.CALENDAR)),
    TASKS("Tareas y recordatorios", listOf(ModuleIds.REMINDERS, ModuleIds.CALENDAR)),
    NOTES("Notas", listOf(ModuleIds.NOTES)),
    DOCUMENTS("Documentos y archivos", listOf(ModuleIds.DOCUMENTS)),
    INBOX("Bandeja de entrada", listOf(ModuleIds.INBOX)),
    FINANCE("Finanzas", listOf(ModuleIds.FINANCES)),
    WORK("Trabajo y nóminas", listOf(ModuleIds.WORK)),
    MOBILITY("Garaje y movilidad", listOf(ModuleIds.MOBILITY)),
    SHOPPING("Lista de la compra", listOf(ModuleIds.SHOPPING)),
    PLACES("Lugares", listOf(ModuleIds.PLACES)),
    FAMILY("Familia", listOf(ModuleIds.FAMILY)),
    HEALTH("Salud", listOf(ModuleIds.HEALTH)),
    HOME("Hogar e inventario", listOf(ModuleIds.HOME)),
    ORDERS("Pedidos y garantías", listOf(ModuleIds.ORDERS)),
    ERRANDS("Gestiones", listOf(ModuleIds.ERRANDS)),
    LASTTIME("Última vez", listOf(ModuleIds.LASTTIME)),
    ROUTINES("Rutinas", listOf(ModuleIds.ROUTINES)),
    /**
     * 0.9.18. El ciclo menstrual y (0.9.19) la ficha de emergencia NO se indexan nunca. Si cualquiera de estos nodos está
     * bloqueado se ocultan todos. 0.9.20: recetas, suministros y fichajes con nota.
     */
    RECORDS("Registros personales", listOf(ModuleIds.LENT, ModuleIds.WHEREIS, ModuleIds.PLANTS, ModuleIds.PETS, ModuleIds.GIFTS, ModuleIds.DEBTS, ModuleIds.TRIPS, ModuleIds.JOURNAL, ModuleIds.GOALS,
        ModuleIds.PANTRY, ModuleIds.WISHLIST, ModuleIds.RECIPES, ModuleIds.SUPPLIES, ModuleIds.CLOCK)),
}

/** [kind] distingue el tipo dentro de la categoría (p. ej. FINANCE: transaction, subscription, loan, receipt). */
data class SearchHit(val category: SearchCategory, val id: Long, val title: String, val subtitle: String, val colorKey: String?, val kind: String? = null)

data class SearchResults(
    val groups: Map<SearchCategory, List<SearchHit>>,
    /** Consulta corregida cuando no hubo resultados exactos («¿Quisiste decir…?»). */
    val correctedQuery: String? = null,
    /** Módulos protegidos y bloqueados que se han dejado fuera (no se dice cuántos resultados tienen). */
    val hiddenModules: Set<String> = emptySet(),
) {
    val isEmpty get() = groups.isEmpty()
    val total get() = groups.values.sumOf { it.size }
    companion object { val Empty = SearchResults(emptyMap()) }
}

/**
 * Nodo NODE-SRC. Buscador universal 100 % local, sin IA y sin Internet.
 * Índice FTS4 propio (tabla search_index) que se reconstruye por tipo cada vez que cambian los datos.
 * Normaliza acentos, interpreta meses/años, autocompleta por prefijo y tolera errores de escritura.
 */
class SearchRepository(
    private val dao: SearchDao,
    private val clock: Clock,
) {
    private val _indexVersion = kotlinx.coroutines.flow.MutableStateFlow(0L)
    /** Cambia cada vez que se actualiza el índice: las búsquedas abiertas se recalculan solas. */
    val indexVersion: kotlinx.coroutines.flow.StateFlow<Long> = _indexVersion
    internal fun onIndexed() { _indexVersion.value = _indexVersion.value + 1 }

    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val stop = setOf("de", "del", "la", "el", "los", "las", "en", "y", "a", "un", "una", "mi", "mis")

    data class ParsedQuery(val terms: List<String>, val month: Int?, val year: Int?)

    fun parse(query: String): ParsedQuery {
        var month: Int? = null
        var year: Int? = null
        val terms = mutableListOf<String>()
        for (t in TextNormalizer.words(query)) {
            val m = months.indexOf(t).takeIf { it >= 0 } ?: months.indexOfFirst { t.length >= 4 && it.startsWith(t) }
            when {
                m >= 0 && month == null -> month = m + 1
                t.length == 4 && t.all { it.isDigit() } && t.toInt() in 1900..2200 -> year = t.toInt()
                t in stop -> Unit
                else -> terms += t
            }
        }
        return ParsedQuery(terms, month, year)
    }

    private fun dateMatches(epoch: Long?, q: ParsedQuery): Boolean {
        if (q.month == null && q.year == null) return true
        if (epoch == null) return false
        val d = Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).toLocalDate()
        return (q.month == null || d.monthValue == q.month) && (q.year == null || d.year == q.year)
    }

    /**
     * [locked]: módulos protegidos sin desbloquear. Sus datos no se usan ni para corregir errores de escritura
     * ni para autocompletar: nada de su contenido sale de su módulo sin autenticación.
     */
    suspend fun search(query: String, only: SearchCategory? = null, locked: Set<String> = emptySet()): SearchResults {
        val q = parse(query)
        if (q.terms.isEmpty() && q.month == null && q.year == null) return SearchResults.Empty
        val hiddenCats = SearchCategory.entries.filter { c -> c.modules.any { it in locked } }.map { it.name }.toSet()
        val hiddenModules = SearchCategory.entries.filter { it.name in hiddenCats }.flatMap { it.modules }.filter { it in locked }.toSet()
        fun visible(rows: List<SearchIndexEntity>) = rows.filter { it.type !in hiddenCats }
        var rows = visible(find(q))
        var corrected: String? = null
        if (rows.isEmpty() && q.terms.isNotEmpty()) {
            // Tolerancia a errores: corrige cada término con el vocabulario del propio índice.
            val vocab = visible(dao.all()).asSequence().flatMap { TextNormalizer.words(it.content).asSequence() }.filter { it.length >= 3 }.toHashSet()
            val fixed = q.terms.map { t -> if (vocab.any { it.startsWith(t) }) t else Fuzzy.correct(t, vocab) ?: t }
            if (fixed != q.terms) {
                val q2 = q.copy(terms = fixed)
                rows = visible(find(q2))
                if (rows.isNotEmpty()) corrected = (fixed + listOfNotNull(q.month?.let { months[it - 1] }, q.year?.toString())).joinToString(" ")
            }
        }
        val first = q.terms.firstOrNull()
        val groups = rows
            .filter { only == null || it.category() == only }
            .sortedWith(compareByDescending<SearchIndexEntity> { first != null && TextNormalizer.normalize(it.title).startsWith(first) }
                .thenByDescending { r -> q.terms.count { TextNormalizer.normalize(r.title).contains(it) } }
                .thenByDescending { it.dateAt ?: 0 })
            .groupBy { it.category() }
            .mapValues { (_, l) -> l.map { SearchHit(it.category(), it.refId, it.title, it.subtitle, it.colorKey, it.kind) } }
            .toSortedMap(compareBy { it.ordinal })
        return SearchResults(LinkedHashMap(groups), corrected, hiddenModules)
    }

    private suspend fun find(q: ParsedQuery): List<SearchIndexEntity> {
        val base = if (q.terms.isEmpty()) dao.all() else dao.match(q.terms.joinToString(" ") { "$it*" })
        return base.filter { dateMatches(it.dateAt, q) }
    }

    /** Autocompletado: palabras del índice que empiezan por el último término escrito. */
    suspend fun suggestions(prefix: String, limit: Int = 6, locked: Set<String> = emptySet()): List<String> {
        val hiddenCats = SearchCategory.entries.filter { c -> c.modules.any { it in locked } }.map { it.name }.toSet()
        val words = TextNormalizer.words(prefix)
        val last = words.lastOrNull()?.takeIf { it.length >= 2 } ?: return emptyList()
        val head = words.dropLast(1).joinToString(" ")
        return dao.match("$last*").asSequence()
            .filter { it.type !in hiddenCats }
            .flatMap { TextNormalizer.words(it.title).asSequence() }
            .filter { it.startsWith(last) && it != last }
            .distinct().take(limit)
            .map { if (head.isEmpty()) it else "$head $it" }.toList()
    }

    fun observeHistory(): Flow<List<String>> = dao.observeHistory().map { l -> l.map { it.query } }
    suspend fun remember(query: String) { query.trim().takeIf { it.length >= 2 }?.let { dao.saveHistory(SearchHistoryEntity(it, clock.now())) } }
    suspend fun forget(query: String) = dao.deleteHistory(query)
    suspend fun clearHistory() = dao.clearHistory()

    private fun SearchIndexEntity.category() = SearchCategory.valueOf(type)
}

/** Mantiene el índice al día: cada vez que un tipo de dato cambia, se reconstruye su parte del índice. */
class SearchIndexer(
    private val dao: SearchDao,
    private val search: SearchRepository,
    private val events: EventRepository,
    private val tasks: TaskRepository,
    private val notes: NoteRepository,
    private val documents: DocumentRepository,
    private val inbox: InboxRepository,
    private val finance: FinanceRepository? = null,
    private val work: WorkRepository? = null,
    private val garage: GarageRepository? = null,
    private val shopping: ShoppingRepository? = null,
    private val places: PlaceRepository? = null,
    private val family: FamilyRepository? = null,
    private val health: HealthRepository? = null,
    private val home: HomeRepository? = null,
    private val orders: OrderRepository? = null,
    private val errands: ErrandRepository? = null,
    private val lastTime: LastTimeRepository? = null,
    private val routines: RoutineRepository? = null,
    private val records: RecordRepository? = null,
) {
    private suspend fun replace(type: String, rows: List<SearchIndexEntity>) { dao.replaceType(type, rows); search.onIndexed() }

    private fun text(vararg parts: String?) = TextNormalizer.words(parts.filterNotNull().joinToString(" ")).joinToString(" ")

    fun start(scope: CoroutineScope) {
        scope.launch {
            events.observeEvents().collect { l ->
                replace(SearchCategory.EVENTS.name, l.map {
                    SearchIndexEntity(type = SearchCategory.EVENTS.name, refId = it.id, title = it.title, subtitle = it.category.ifBlank { it.description.take(80) },
                        content = text(it.title, it.description, it.category), dateAt = it.targetAt, colorKey = it.colorKey)
                })
            }
        }
        scope.launch {
            tasks.observeRawTasks().collect { all ->
                // Los recordatorios de otro módulo (suscripciones, caducidades) se buscan a través de su módulo.
                val l = all.filter { it.ownerModule == null }
                replace(SearchCategory.TASKS.name, l.map {
                    SearchIndexEntity(type = SearchCategory.TASKS.name, refId = it.id, title = it.title, subtitle = if (it.done) "Completada" else "Pendiente",
                        content = text(it.title, it.notes), dateAt = it.dueAt ?: it.createdAt, colorKey = null)
                })
            }
        }
        scope.launch {
            notes.observeNotes().collect { l ->
                replace(SearchCategory.NOTES.name, l.map {
                    SearchIndexEntity(type = SearchCategory.NOTES.name, refId = it.id, title = it.title.ifBlank { "Nota sin título" }, subtitle = it.body.take(80),
                        content = text(it.title, it.body, it.folder, it.tags.joinToString(" ")), dateAt = it.updatedAt, colorKey = it.colorKey)
                })
            }
        }
        scope.launch {
            documents.observeDocuments().collect { l ->
                replace(SearchCategory.DOCUMENTS.name, l.map {
                    SearchIndexEntity(type = SearchCategory.DOCUMENTS.name, refId = it.id, title = it.title,
                        subtitle = listOfNotNull(it.category.label, it.file?.originalName ?: it.linkUrl).joinToString(" · "),
                        content = text(it.title, it.description, it.category.label, it.tags.joinToString(" "), it.file?.originalName, it.linkUrl, it.ocrText),
                        dateAt = it.createdAt, colorKey = null)
                })
            }
        }
        scope.launch {
            inbox.observeItems().collect { l ->
                replace(SearchCategory.INBOX.name, l.filter { it.status != InboxStatus.ORGANIZED }.map {
                    SearchIndexEntity(type = SearchCategory.INBOX.name, refId = it.id, title = it.text.take(80),
                        subtitle = if (it.status == InboxStatus.ARCHIVED) "Archivado" else "Pendiente de organizar",
                        content = text(it.text), dateAt = it.createdAt, colorKey = null)
                })
            }
        }
        finance?.let { f -> scope.launch { indexFinance(f) } }
        work?.let { w -> scope.launch { indexWork(w) } }
        garage?.let { g -> scope.launch { indexGarage(g) } }
        shopping?.let { s ->
            scope.launch {
                s.observeList().collect { l ->
                    replace(SearchCategory.SHOPPING.name, l.map {
                        SearchIndexEntity(type = SearchCategory.SHOPPING.name, refId = it.id, title = it.name,
                            subtitle = listOfNotNull(it.quantity.ifBlank { null }, it.aisle.label, if (it.purchased) "Comprado" else "Pendiente").joinToString(" · "),
                            content = text(it.name, it.aisle.label, it.note, "compra lista"), dateAt = it.createdAt, colorKey = null, kind = "item")
                    })
                }
            }
        }
        family?.let { f -> scope.launch { indexFamily(f) } }
        health?.let { h -> scope.launch { indexHealth(h) } }
        home?.let { h -> scope.launch { indexHome(h) } }
        orders?.let { o -> scope.launch { indexOrders(o) } }
        errands?.let { e ->
            scope.launch {
                val zone = ZoneId.systemDefault()
                e.observe().collect { l ->
                    replace(SearchCategory.ERRANDS.name, l.map {
                        SearchIndexEntity(type = SearchCategory.ERRANDS.name, refId = it.id, title = it.title,
                            subtitle = listOf(it.status.label, it.organism).filter { s -> s.isNotBlank() }.joinToString(" · "),
                            content = text(it.title, it.organism, it.fileNumber, it.nextAction, "gestion tramite expediente"),
                            dateAt = ms(it.deadline ?: it.startDate, zone), colorKey = null, kind = "errand")
                    })
                }
            }
        }
        lastTime?.let { lt ->
            scope.launch {
                val zone = ZoneId.systemDefault()
                lt.observeItems().collect { l ->
                    replace(SearchCategory.LASTTIME.name, l.map {
                        SearchIndexEntity(type = SearchCategory.LASTTIME.name, refId = it.id, title = it.title,
                            subtitle = listOfNotNull(it.lastDone?.let { d -> "Última: ${d.dayOfMonth}/${d.monthValue}/${d.year}" } ?: "Nunca", it.every?.label).joinToString(" · "),
                            content = text(it.title, it.category, "ultima vez"), dateAt = ms(it.lastDone, zone), colorKey = null, kind = "lasttime")
                    })
                }
            }
        }
        routines?.let { r ->
            scope.launch {
                r.observeRoutines().collect { l ->
                    replace(SearchCategory.ROUTINES.name, l.map {
                        SearchIndexEntity(type = SearchCategory.ROUTINES.name, refId = it.id, title = it.name,
                            subtitle = listOf(it.timeText, it.kind.label).joinToString(" · "),
                            content = text(it.name, it.kind.label, it.steps.joinToString(" ") { s -> s.title }, "rutina habito"), dateAt = null, colorKey = null, kind = "routine")
                    })
                }
            }
        }
        records?.let { r ->
            scope.launch {
                val zone = ZoneId.systemDefault()
                r.observeAll().collect { l ->
                    val byId = l.associateBy { it.id }
                    // La ficha de emergencia (datos de salud) nunca entra en el buscador.
                    // 0.9.20: los fichajes solo entran si tienen nota (si no, solo habría «Fichaje» repetido).
                    replace(SearchCategory.RECORDS.name, l.filter { it.kind !in notIndexed }
                        .filter { it.kind != com.allthis.core.data.model.RecordKind.CLOCK_ENTRY || it.note.isNotBlank() }.map {
                        val parent = it.parentId?.let { p -> byId[p]?.title }
                        val isRecipe = it.kind == com.allthis.core.data.model.RecordKind.RECIPE
                        val title = if (it.kind == com.allthis.core.data.model.RecordKind.CLOCK_ENTRY) it.date?.let { d -> "Fichaje del ${d.dayOfMonth}/${d.monthValue}/${d.year}" } ?: "Fichaje" else it.title
                        SearchIndexEntity(type = SearchCategory.RECORDS.name, refId = it.id, title = title,
                            // En una receta, «place» son los ingredientes: se buscan, pero no van en el subtítulo.
                            subtitle = listOfNotNull(recordLabel(it.kind), parent, it.person.ifBlank { null }, it.place.ifBlank { null }.takeIf { _ -> !isRecipe },
                                it.tags.joinToString(", ").ifBlank { null }.takeIf { _ -> isRecipe }).joinToString(" · "),
                            content = text(title, it.person, it.place, it.note, it.tags.joinToString(" "), parent, recordLabel(it.kind)),
                            dateAt = ms(it.date, zone), colorKey = null, kind = it.kind.moduleId)
                    })
                }
            }
        }
        places?.let { p ->
            scope.launch {
                p.observePlaces().collect { l ->
                    replace(SearchCategory.PLACES.name, l.map {
                        SearchIndexEntity(type = SearchCategory.PLACES.name, refId = it.id, title = it.name, subtitle = it.kind.label,
                            content = text(it.name, it.kind.label, "lugar ubicacion"), dateAt = null, colorKey = null, kind = "place")
                    })
                }
            }
        }
    }

    private fun ms(d: java.time.LocalDate?, zone: ZoneId) = d?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()

    /** Familia: personas (los acontecimientos ya están en Cuentas atrás y eventos). */
    private suspend fun indexFamily(f: FamilyRepository) {
        val zone = ZoneId.systemDefault()
        f.observeMembers().collect { l ->
            replace(SearchCategory.FAMILY.name, l.map {
                SearchIndexEntity(type = SearchCategory.FAMILY.name, refId = it.id, title = it.name,
                    subtitle = listOfNotNull(it.relation.label, it.birthDate?.let { b -> "Nació el ${b.dayOfMonth}/${b.monthValue}/${b.year}" }).joinToString(" · "),
                    content = text(it.name, it.relation.label, it.note, "familia cumpleanos"), dateAt = ms(it.birthDate, zone), colorKey = it.colorKey, kind = "member")
            })
        }
    }

    /** Salud: medicación, citas e historial. Solo títulos: las notas no llegan al índice. Se oculta si Salud está bloqueada. */
    private suspend fun indexHealth(h: HealthRepository) {
        val zone = ZoneId.systemDefault()
        combine(h.observeMeds(), h.observeAppointments(), h.observeRecords()) { meds, apps, recs ->
            val type = SearchCategory.HEALTH.name
            meds.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.name, subtitle = listOf(it.dose, it.timesText).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    content = text(it.name, it.dose, "medicacion medicamento toma tratamiento"), dateAt = ms(it.startDate, zone), colorKey = null, kind = "med")
            } + apps.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.title, subtitle = listOf(it.professional, it.place).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    content = text(it.title, it.professional, it.place, "cita medico consulta"), dateAt = it.at, colorKey = null, kind = "appointment")
            } + recs.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.title, subtitle = listOfNotNull(it.kind.label, it.date?.toString()).joinToString(" · "),
                    content = text(it.title, it.kind.label, "historial"), dateAt = ms(it.date, zone), colorKey = null, kind = "record")
            }
        }.collect { replace(SearchCategory.HEALTH.name, it) }
    }

    /** Hogar: objetos del inventario (marca, modelo, nº de serie), mantenimientos e historial. */
    private suspend fun indexHome(h: HomeRepository) {
        val zone = ZoneId.systemDefault()
        combine(h.observeItems(), h.observeMaintenance(), h.observeLogs()) { items, maint, logs ->
            val type = SearchCategory.HOME.name
            items.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.name, subtitle = listOf(it.subtitle, it.room, it.category.label).filter { s -> s.isNotBlank() }.joinToString(" · "),
                    content = text(it.name, it.brand, it.model, it.serialNumber, it.room, it.category.label, it.store, it.note, "inventario hogar garantia"),
                    dateAt = ms(it.purchaseDate, zone), colorKey = null, kind = "item")
            } + maint.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.title, subtitle = "${it.intervalText} · próxima ${it.nextDue}",
                    content = text(it.title, it.provider, "mantenimiento revision"), dateAt = ms(it.nextDue, zone), colorKey = null, kind = "maintenance")
            } + logs.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.title, subtitle = listOfNotNull(it.kind.label, it.date.toString(), it.costCents?.let { c -> Money.format(c) }).joinToString(" · "),
                    content = text(it.title, it.kind.label, it.provider, it.note, "reparacion historial"), dateAt = ms(it.date, zone), colorKey = null, kind = "log")
            }
        }.collect { replace(SearchCategory.HOME.name, it) }
    }

    /** Pedidos: producto, tienda, nº de pedido y de seguimiento. */
    private suspend fun indexOrders(o: OrderRepository) {
        val zone = ZoneId.systemDefault()
        o.observeOrders().collect { l ->
            replace(SearchCategory.ORDERS.name, l.map {
                SearchIndexEntity(type = SearchCategory.ORDERS.name, refId = it.id, title = it.product,
                    subtitle = listOfNotNull(it.store.ifBlank { null }, it.status.label, it.amountCents?.let { c -> Money.format(c) }).joinToString(" · "),
                    content = text(it.product, it.store, it.orderNumber, it.trackingNumber, it.carrier, it.note, "pedido compra devolucion garantia"),
                    dateAt = ms(it.orderDate, zone), colorKey = null, kind = "order")
            })
        }
    }

    /** Garaje: vehículos (con matrícula) y su historial de repostajes, ITV y mantenimiento. */
    private suspend fun indexGarage(g: GarageRepository) {
        val zone = ZoneId.systemDefault()
        combine(g.observeVehicles(), g.observeLogs()) { vs, logs ->
            val type = SearchCategory.MOBILITY.name
            val names = vs.associate { it.id to it.title }
            vs.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.title, subtitle = listOfNotNull(it.plate.ifBlank { null }, it.energy.label).joinToString(" · "),
                    content = text(it.title, it.make, it.model, it.plate, it.insurer, "vehiculo coche garaje itv seguro"), dateAt = null, colorKey = null, kind = "vehicle")
            } + logs.map {
                val label = g.maintenanceLabel(it)
                SearchIndexEntity(type = type, refId = it.id, title = "$label · ${names[it.vehicleId] ?: ""}".trimEnd(' ', '·'),
                    subtitle = listOfNotNull(it.date.toString(), it.amountCents?.let { c -> Money.format(c) }, it.placeName.ifBlank { null }).joinToString(" · "),
                    content = text(label, it.kind.label, it.placeName, it.note, names[it.vehicleId]), dateAt = it.date.atStartOfDay(zone).toInstant().toEpochMilli(), colorKey = null, kind = "log")
            }
        }.collect { replace(SearchCategory.MOBILITY.name, it) }
    }

    /** Finanzas: movimientos, suscripciones, préstamos y tickets (todo bajo la categoría FINANCE, que respeta el bloqueo del módulo). */
    private suspend fun indexFinance(f: FinanceRepository) {
        combine(f.observeTransactions(), f.observeCategories(), f.observeSubscriptions(), f.observeLoans(), f.observeReceipts()) { txs, cats, subs, loans, receipts ->
            val names = cats.associate { it.key to it.name }
            val type = SearchCategory.FINANCE.name
            txs.filter { it.status != TxStatus.DUPLICATE }.map {
                val cat = names[it.categoryKey] ?: it.categoryKey
                SearchIndexEntity(type = type, refId = it.id, title = it.merchant.ifBlank { cat },
                    subtitle = listOf(Money.format(it.signedCents, it.currency, signed = true), cat, it.type.label).joinToString(" · "),
                    content = text(it.merchant, cat, it.type.label, it.note, "movimiento gasto ingreso"), dateAt = it.occurredAt, colorKey = null, kind = "transaction")
            } + subs.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.name, subtitle = "Suscripción · ${Money.format(it.amountCents, it.currency)} · ${it.period.label}",
                    content = text(it.name, "suscripcion pago recurrente", it.note), dateAt = it.createdAt, colorKey = null, kind = "subscription")
            } + loans.map {
                SearchIndexEntity(type = type, refId = it.id, title = it.name, subtitle = "${it.kind.label} · ${it.lender}".trimEnd(' ', '·'),
                    content = text(it.name, it.lender, it.kind.label, "prestamo hipoteca"), dateAt = null, colorKey = null, kind = "loan")
            } + receipts.map {
                SearchIndexEntity(type = type, refId = it.id, title = "Ticket · ${it.merchant}", subtitle = Money.format(it.totalCents),
                    content = text(it.merchant, "ticket compra"), dateAt = it.occurredAt, colorKey = null, kind = "receipt")
            }
        }.collect { replace(SearchCategory.FINANCE.name, it) }
    }

    /**
     * Trabajo: nóminas («Nómina de julio de 2027») y ausencias. De las ausencias sensibles (médicas) solo se indexa
     * un texto genérico: el motivo y las notas nunca llegan al índice.
     */
    private suspend fun indexWork(w: WorkRepository) {
        val zone = ZoneId.systemDefault()
        combine(w.observePayslips(), w.observeAbsences()) { slips, absences ->
            val type = SearchCategory.WORK.name
            slips.map {
                val month = PayslipParser.monthName(it.month)
                val title = (if (it.extra) "Paga extra de ${month.lowercase()} de ${it.year}" else "Nómina de ${month.lowercase()} de ${it.year}")
                SearchIndexEntity(type = type, refId = it.id, title = title,
                    subtitle = listOfNotNull(it.company.ifBlank { null }, it.netCents?.let { n -> "Neto " + Money.format(n) }).joinToString(" · "),
                    content = text(title, "nomina", it.company, month, it.year.toString()),
                    dateAt = java.time.LocalDate.of(it.year, it.month.coerceIn(1, 12), 1).atStartOfDay(zone).toInstant().toEpochMilli(), colorKey = null, kind = "payslip")
            } + absences.map {
                val label = if (it.sensitive) "Ausencia protegida" else it.reasonLabel
                SearchIndexEntity(type = type, refId = it.id, title = label, subtitle = "${it.start}${if (it.end != it.start) " → ${it.end}" else ""} · ${it.justification.label}",
                    content = text(label, "ausencia", if (it.sensitive) null else it.reason.label), dateAt = it.start.atStartOfDay(zone).toInstant().toEpochMilli(),
                    colorKey = null, kind = "absence")
            }
        }.collect { replace(SearchCategory.WORK.name, it) }
    }
}

private fun recordLabel(k: com.allthis.core.data.model.RecordKind) = when (k) {
    com.allthis.core.data.model.RecordKind.LENT -> "Objeto prestado"
    com.allthis.core.data.model.RecordKind.STORED -> "Dónde está guardado"
    com.allthis.core.data.model.RecordKind.PLANT -> "Planta"
    com.allthis.core.data.model.RecordKind.PET -> "Mascota"
    com.allthis.core.data.model.RecordKind.PET_EVENT -> "Vacuna o veterinario"
    com.allthis.core.data.model.RecordKind.GIFT_PERSON -> "Regalos"
    com.allthis.core.data.model.RecordKind.GIFT_IDEA -> "Idea de regalo"
    com.allthis.core.data.model.RecordKind.DEBT -> "Dinero prestado"
    com.allthis.core.data.model.RecordKind.TRIP -> "Viaje"
    com.allthis.core.data.model.RecordKind.PACK_ITEM -> "Equipaje"
    com.allthis.core.data.model.RecordKind.JOURNAL -> "Diario"
    com.allthis.core.data.model.RecordKind.HABIT -> "Hábito"
    com.allthis.core.data.model.RecordKind.GOAL -> "Objetivo"
    com.allthis.core.data.model.RecordKind.PANTRY -> "Despensa"
    com.allthis.core.data.model.RecordKind.WISH -> "Lista de deseos"
    com.allthis.core.data.model.RecordKind.EMERGENCY -> "Ficha de emergencia" // no se indexa; solo por completar
    com.allthis.core.data.model.RecordKind.SPLIT_GROUP -> "Reparto entre varios"
    com.allthis.core.data.model.RecordKind.SPLIT_EXPENSE -> "Gasto compartido"
    com.allthis.core.data.model.RecordKind.ITINERARY -> "Itinerario"
    com.allthis.core.data.model.RecordKind.RECIPE -> "Receta"
    com.allthis.core.data.model.RecordKind.MEAL -> "Menú semanal" // no se indexa
    com.allthis.core.data.model.RecordKind.SUPPLY -> "Suministro"
    com.allthis.core.data.model.RecordKind.SUPPLY_READING -> "Lectura del contador" // no se indexa
    com.allthis.core.data.model.RecordKind.CLOCK_ENTRY -> "Fichaje"
    com.allthis.core.data.model.RecordKind.CLOCK_PAUSE -> "Pausa" // no se indexa
    com.allthis.core.data.model.RecordKind.CLOCK_SETTINGS -> "Jornada" // no se indexa
    // 0.9.21: ubicaciones y desplazamientos: no se indexan (datos de dónde está la persona).
    com.allthis.core.data.model.RecordKind.PARKING -> "Aparcamiento"
    com.allthis.core.data.model.RecordKind.DRIVE -> "Trayecto"
    com.allthis.core.data.model.RecordKind.DRIVE_SETTINGS -> "Coste por km"
}

/** 0.9.20: lo que no tiene sentido buscar (platos sueltos del menú, lecturas, pausas, ajustes) ni la ficha de emergencia. */
private val notIndexed = setOf(
    com.allthis.core.data.model.RecordKind.EMERGENCY, com.allthis.core.data.model.RecordKind.MEAL,
    com.allthis.core.data.model.RecordKind.SUPPLY_READING, com.allthis.core.data.model.RecordKind.CLOCK_PAUSE,
    com.allthis.core.data.model.RecordKind.CLOCK_SETTINGS,
    // 0.9.21: dónde aparcaste y por dónde vas no entran en el buscador.
    com.allthis.core.data.model.RecordKind.PARKING, com.allthis.core.data.model.RecordKind.DRIVE, com.allthis.core.data.model.RecordKind.DRIVE_SETTINGS,
)
