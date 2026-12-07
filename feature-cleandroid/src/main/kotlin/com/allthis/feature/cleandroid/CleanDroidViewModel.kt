package com.allthis.feature.cleandroid

import android.app.Application
import android.content.IntentSender
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.allthis.core.cleandroid.AnalysisRecord
import com.allthis.core.cleandroid.CandidateContext
import com.allthis.core.cleandroid.DuplicateFinder
import com.allthis.core.cleandroid.DuplicateGroup
import com.allthis.core.cleandroid.DuplicateLimits
import com.allthis.core.cleandroid.DuplicatePlanItem
import com.allthis.core.cleandroid.DuplicatePlanner
import com.allthis.core.cleandroid.HistoryCodec
import com.allthis.core.cleandroid.ReviewItem
import com.allthis.core.cleandroid.TrashGuard
import com.allthis.core.cleandroid.Verdict
import com.allthis.core.data.AllThisData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.coroutines.coroutineContext

/** Un archivo con su veredicto (lo que se enseña y lo único que puede acabar en la papelera del sistema). */
data class Checked(val file: MediaFile, val verdict: Verdict)

data class DupGroupUi(val group: DuplicateGroup, val keepId: String, val plan: List<DuplicatePlanItem>, val files: Map<String, MediaFile>) {
    val reclaimable: Long get() = DuplicatePlanner.reclaimable(plan)
}

data class ScanProgress(val step: String, val done: Int = 0, val total: Int = 0) {
    val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
}

enum class CleanTab(val label: String) { SUMMARY("Resumen"), LARGE("Grandes"), DUPLICATES("Duplicados"), APKS("APK"), APPS("Apps"), HISTORY("Historial") }

data class CleanState(
    val totals: StorageTotals = StorageTotals(null, null),
    val access: MediaAccess = MediaAccess.NONE,
    val usageAccess: Boolean = false,
    val trashSupported: Boolean = StorageReader.trashSupported,
    val tab: CleanTab = CleanTab.SUMMARY,
    val progress: ScanProgress? = null,
    val scannedAt: Long? = null,
    val categories: List<CategorySize> = emptyList(),
    val categoriesReal: Boolean = false,
    val rows: Int = 0,
    val largeThresholdMb: Int = 100,
    val large: List<Checked> = emptyList(),
    val duplicates: List<DupGroupUi> = emptyList(),
    val dupNote: String? = null,
    val apks: List<ApkInfo> = emptyList(),
    val apps: List<AppSize>? = null,
    val history: List<AnalysisRecord> = emptyList(),
    val selected: Set<String> = emptySet(),
    val message: String? = null,
    val reviewing: List<ReviewItem>? = null,
) {
    val scanning: Boolean get() = progress != null
    /** Todo lo que tiene veredicto, por clave (para la papelera y la revisión). */
    val all: Map<String, Checked> get() = buildMap {
        large.forEach { put(it.file.key, it) }
        apks.forEach { put(it.file.key, Checked(it.file, it.verdict)) }
        duplicates.forEach { g -> g.plan.forEach { p -> g.files[p.entry.id]?.let { put(it.key, Checked(it, p.verdict)) } } }
    }
}

/**
 * CleanDroid: todo el análisis es de SOLO LECTURA, en Dispatchers.IO, cancelable y con memoria limitada.
 * Nada se analiza al abrir la pantalla salvo el espacio total y libre (una llamada al sistema).
 */
class CleanDroidViewModel(app: Application) : AndroidViewModel(app) {
    private val context get() = getApplication<Application>()
    private val _state = MutableStateFlow(CleanState())
    val state: StateFlow<CleanState> = _state.asStateFlow()
    private var job: Job? = null
    private val historyFile get() = File(context.filesDir, "cleandroid/historial.txt")

    init {
        refreshAccess()
        viewModelScope.launch(Dispatchers.IO) {
            val history = runCatching { HistoryCodec.decodeAll(historyFile.takeIf { it.exists() }?.readText().orEmpty()) }.getOrDefault(emptyList())
            _state.update { it.copy(totals = StorageReader.totals(context), history = history) }
        }
    }

    fun refreshAccess() = _state.update { it.copy(access = StorageReader.mediaAccess(context), usageAccess = StorageReader.hasUsageAccess(context)) }
    fun setTab(t: CleanTab) = _state.update { it.copy(tab = t) }
    fun setThreshold(mb: Int) = _state.update { it.copy(largeThresholdMb = mb) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun cancel() {
        job?.cancel(); job = null
        _state.update { it.copy(progress = null, message = "Análisis cancelado") }
    }

    fun scan() {
        if (job?.isActive == true) return
        job = viewModelScope.launch(Dispatchers.IO) {
            val s0 = _state.value
            val totals = StorageReader.totals(context)
            _state.update { it.copy(totals = totals, progress = ScanProgress("Midiendo el almacenamiento"), selected = emptySet()) }
            val me = coroutineContext[Job]
            val cancelled: () -> Boolean = { me?.isActive != true }
            var inv: MediaInventory? = null
            if (s0.access != MediaAccess.NONE) {
                _state.update { it.copy(progress = ScanProgress("Leyendo la lista de archivos")) }
                inv = StorageReader.inventory(context, s0.largeThresholdMb * 1024L * 1024, cancelled) { n -> _state.update { it.copy(progress = ScanProgress("Leyendo la lista de archivos", n, 0)) } }
            }
            if (!coroutineContext.isActive) return@launch
            val real = StorageReader.realCategories(context)
            val large = inv?.large.orEmpty().map { Checked(it, StorageReader.classify(it)) }

            // Duplicados: tamaño → SHA-256 en streaming, con límites.
            var dupGroups = emptyList<DupGroupUi>()
            var dupNote: String? = null
            if (inv != null) {
                val files = inv.forDuplicates.associateBy { it.key }
                val scan = DuplicateFinder.find(
                    inv.forDuplicates.map(StorageReader::entry), DuplicateLimits(minSizeBytes = StorageReader.DUP_MIN_BYTES),
                    open = { e -> files[e.id]?.let { StorageReader.open(context, it) } },
                    isCancelled = cancelled,
                    onProgress = { d, t -> if (d % 5 == 0 || d == t) _state.update { it.copy(progress = ScanProgress("Comparando contenido", d, t)) } },
                )
                if (scan.cancelled) return@launch
                dupGroups = scan.groups.map { g -> planGroup(g, null, files) }
                dupNote = buildList {
                    add("${scan.hashedFiles} archivos comparados por contenido")
                    if (scan.unreadable > 0) add("${scan.unreadable} no se pudieron leer")
                    if (scan.truncated || inv.truncated) add("se alcanzó el límite: puede haber más duplicados sin comparar")
                }.joinToString(" · ")
            }
            _state.update { it.copy(progress = ScanProgress("Revisando APK")) }
            val apks = inv?.apks.orEmpty().mapNotNull { if (cancelled()) null else StorageReader.apkInfo(context, it) }
            _state.update { it.copy(progress = ScanProgress("Tamaño de las apps")) }
            val apps = StorageReader.appSizes(context, cancelled)
            if (!coroutineContext.isActive) return@launch

            val now = System.currentTimeMillis()
            val record = AnalysisRecord(now, totals.totalBytes ?: 0, totals.freeBytes ?: 0, null, 0, 0, large.size, dupGroups.size)
            val history = saveHistory(listOf(record) + _state.value.history)
            val preselected = (large.map { it.file.key to it.verdict } + apks.map { it.file.key to it.verdict } +
                dupGroups.flatMap { g -> g.plan.map { it.entry.id to it.verdict } }).filter { it.second.preselected }.map { it.first }.toSet()
            log("Análisis: ${inv?.rows ?: 0} archivos, ${large.size} grandes, ${dupGroups.size} grupos de duplicados, ${apks.size} APK")
            _state.update {
                it.copy(
                    progress = null, scannedAt = now, rows = inv?.rows ?: 0,
                    categories = real ?: inv?.categories.orEmpty(), categoriesReal = real != null,
                    large = large, duplicates = dupGroups, dupNote = dupNote, apks = apks, apps = apps, history = history,
                    selected = preselected,
                    message = if (inv == null) "Sin permiso de fotos y archivos solo se puede medir el espacio total" else null,
                )
            }
        }
    }

    private fun planGroup(g: DuplicateGroup, keepId: String?, files: Map<String, MediaFile>): DupGroupUi {
        // El enlace simbólico se comprueba aquí (lectura): si alguna copia lo es, no se propone.
        val plan = DuplicatePlanner.plan(g, keepId).map { p ->
            val f = files[p.entry.id]
            if (f != null && StorageReader.isSymlink(f)) p.copy(verdict = StorageReader.classify(f, CandidateContext.DUPLICATE_EXTRA_COPY)) else p
        }
        return DupGroupUi(g, plan.single { it.keep }.entry.id, plan, g.members.mapNotNull { m -> files[m.id]?.let { m.id to it } }.toMap())
    }

    /** El usuario elige qué copia conservar: esa nunca se puede marcar. */
    fun keepInGroup(groupHash: String, keepId: String) = _state.update { s ->
        val groups = s.duplicates.map { if (it.group.hash == groupHash) planGroup(it.group, keepId, it.files) else it }
        s.copy(duplicates = groups, selected = s.selected - keepId)
    }

    fun toggle(key: String) = _state.update { s ->
        val c = s.all[key] ?: return@update s
        if (!c.verdict.actionable) s else s.copy(selected = if (key in s.selected) s.selected - key else s.selected + key)
    }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    // ---- Revisión a mano (tipo Swiper) ----
    fun startReview(source: CleanTab) = _state.update { s ->
        val items = when (source) {
            CleanTab.DUPLICATES -> s.duplicates.flatMap { g -> g.plan.filter { !it.keep }.map { ReviewItem(it.entry.id, it.entry.sizeBytes, it.verdict) } }
            CleanTab.APKS -> s.apks.map { ReviewItem(it.file.key, it.file.sizeBytes, it.verdict) }
            else -> s.large.map { ReviewItem(it.file.key, it.file.sizeBytes, it.verdict) }
        }.filter { it.verdict.actionable }
        if (items.isEmpty()) s.copy(message = "No hay nada que revisar aquí") else s.copy(reviewing = items)
    }

    fun endReview() = _state.update { it.copy(reviewing = null) }

    // ---- Papelera del sistema ----
    /** Lo marcado que de verdad se puede mandar (la barrera final vuelve a comprobar cada veredicto). */
    fun chosen(keys: Collection<String> = _state.value.selected): List<Checked> {
        val all = _state.value.all
        val allowed = TrashGuard.allowed(keys.mapNotNull { all[it] }.map { ReviewItem(it.file.key, it.file.sizeBytes, it.verdict) }).map { it.id }.toSet()
        return keys.filter { it in allowed }.mapNotNull { all[it] }
    }

    /** Petición de Android 11+: el SISTEMA enseña la confirmación; nada se mueve si el usuario no acepta. */
    fun trashRequest(items: List<Checked>): IntentSender? {
        if (!StorageReader.trashSupported || items.isEmpty()) return null
        return runCatching { MediaStore.createTrashRequest(context.contentResolver, items.map { it.file.uri }, true).intentSender }
            .onFailure { _state.update { s -> s.copy(message = "Android no ha aceptado la petición de papelera") } }
            .getOrNull()
    }

    fun onTrashResult(items: List<Checked>, ok: Boolean) {
        if (!ok) { _state.update { it.copy(message = "No se ha movido nada a la papelera") }; return }
        viewModelScope.launch(Dispatchers.IO) {
            val keys = items.map { it.file.key }.toSet()
            val bytes = items.sumOf { it.file.sizeBytes }
            val after = StorageReader.totals(context)
            val history = saveHistory(HistoryCodec.withTrash(_state.value.history, items.size, bytes, after.freeBytes ?: 0))
            log("Papelera del sistema: ${items.size} elementos")
            _state.update { s ->
                s.copy(
                    totals = after, history = history, selected = s.selected - keys, reviewing = null,
                    large = s.large.filter { it.file.key !in keys },
                    apks = s.apks.filter { it.file.key !in keys },
                    duplicates = s.duplicates.mapNotNull { g ->
                        val left = g.group.members.filter { it.id !in keys }
                        if (left.size < 2) null else planGroup(g.group.copy(members = left), g.keepId.takeIf { it !in keys }, g.files)
                    },
                    message = "${items.size} en la papelera del sistema. Android los guarda unos 30 días y libera el espacio al vaciarla.",
                )
            }
        }
    }

    private fun saveHistory(records: List<AnalysisRecord>): List<AnalysisRecord> {
        runCatching { historyFile.parentFile?.mkdirs(); historyFile.writeText(HistoryCodec.encodeAll(records)) }
        return HistoryCodec.decodeAll(HistoryCodec.encodeAll(records))
    }

    /** Solo cifras: nunca rutas ni nombres de archivo. */
    private fun log(message: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { AllThisData.get.diagnostics.log("NODE-CLN", "INFO", message) } }
    }

    override fun onCleared() { job?.cancel() }
}

