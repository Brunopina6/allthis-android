@file:OptIn(ExperimentalMaterial3Api::class)

package com.allthis.app.navigation

import android.content.Intent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.allthis.core.common.modules.ModuleIds
import com.allthis.core.common.modules.NodeTarget
import com.allthis.feature.finance.FinanceActions
import com.allthis.feature.finance.FinanceScreen
import com.allthis.feature.finance.FinanceTarget
import com.allthis.feature.work.WorkActions
import com.allthis.feature.work.WorkScreen
import com.allthis.feature.work.WorkTarget
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.feature.calendar.CalendarScreen
import com.allthis.feature.countdown.CountdownDetailScreen
import com.allthis.feature.countdown.CountdownEditorScreen
import com.allthis.feature.countdown.CountdownListScreen
import com.allthis.feature.dashboard.DashboardActions
import com.allthis.feature.dashboard.DashboardScreen
import com.allthis.feature.dashboard.SearchActions
import com.allthis.feature.dashboard.SearchScreen
import com.allthis.feature.documents.DocumentDetailScreen
import com.allthis.feature.documents.DocumentsScreen
import com.allthis.feature.inbox.InboxActions
import com.allthis.feature.inbox.InboxScreen
import com.allthis.feature.notes.NoteEditorScreen
import com.allthis.feature.notes.NotesListScreen
import com.allthis.feature.reminders.RemindersScreen
import com.allthis.feature.settings.CustomizeHomeScreen
import com.allthis.feature.settings.DiagnosticsScreen
import com.allthis.feature.settings.ModulesScreen
import com.allthis.feature.settings.PermissionsScreen
import com.allthis.feature.settings.SettingsActions
import com.allthis.feature.settings.SettingsScreen
import com.allthis.feature.settings.BackupScreen
import com.allthis.feature.settings.SecurityScreen
import com.allthis.feature.documents.VaultScreen
import com.allthis.feature.dashboard.RestoreOffer
import com.allthis.core.data.prefs.SecurityPrefs
import com.allthis.core.security.UnlockSession
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.clearAndSetSemantics

/** Rutas de navegación. Cada nodo de funcionalidad solo recibe callbacks: no conoce a los demás. */
object Routes {
    const val HOME = "home"
    const val CALENDAR = "calendar"
    const val COUNTDOWNS = "countdowns"
    const val PROFILE = "profile"
    const val EVENT = "event/{id}"
    const val EVENT_EDIT = "event/edit/{id}"
    const val TASKS = "tasks?create={create}"
    const val NOTES = "notes"
    const val NOTE = "note/{id}"
    const val SEARCH = "search?q={q}"
    fun search(q: String = "") = if (q.isBlank()) "search" else "search?q=${android.net.Uri.encode(q)}"
    const val AREAS = "areas"
    const val STATS = "stats"
    const val CUSTOMIZE = "customize"
    const val MODULES = "modules"
    const val PERMISSIONS = "permissions"
    const val DIAGNOSTICS = "diagnostics"
    const val INBOX = "inbox"
    const val DOCUMENTS = "documents?action={action}"
    const val DOCUMENT = "document/{id}"
    const val BACKUP = "backup?restore={restore}"
    const val SECURITY = "security"
    const val VAULT = "vault"
    const val FINANCE = "finance?kind={kind}&id={id}"
    const val WORK = "work?kind={kind}&id={id}"
    fun finance(kind: String? = null, id: Long = 0) = if (kind == null) "finance?id=0" else "finance?kind=$kind&id=$id"
    fun work(kind: String? = null, id: Long = 0) = if (kind == null) "work?id=0" else "work?kind=$kind&id=$id"
    const val MOBILITY = "mobility?tab={tab}&vehicle={vehicle}"
    fun mobility(tab: String? = null, vehicle: Long = 0) = if (tab == null) "mobility?vehicle=$vehicle" else "mobility?tab=$tab&vehicle=$vehicle"
    const val SHOPPING = "shopping"
    const val PLACES = "places"
    const val FAMILY = "family"
    const val HEALTH = "health"
    const val HOME_INVENTORY = "home-inventory"
    const val ORDERS = "orders"
    const val AI = "ai"
    const val LASTTIME = "lasttime"
    const val ERRANDS = "errands"
    const val ROUTINES = "routines"
    const val SUMMARY = "summary"
    // A2: herramientas
    const val QR = "qr?scan={scan}"
    fun qr(scan: Boolean = false) = "qr?scan=$scan"
    const val QRGEN = "qrgen"
    const val CALC = "calc"
    const val TIMERS = "timers"
    const val PDF = "pdftools"
    const val TRANSLATE = "translate"
    const val RECORDER = "recorder"
    const val IPTV = "iptv"
    // 0.9.18: registros personales (una ruta para todos) y ciclo menstrual
    const val RECORDS = "records/{module}"
    fun records(moduleId: String) = "records/$moduleId"
    const val CYCLE = "cycle"
    // Ampliación de Herramientas
    const val CLEANDROID = "cleandroid"
    // 0.9.21: Mi garaje › aparcamiento y trayectos (feature-mobility)
    const val PARKING = "parking"
    const val DRIVES = "drives"
    const val DEVICETOOLS = "devicetools"
    const val FINDER = "finder"
    const val CYBERLAB = "cyberlab"
    /** Pantalla de un nodo principal (área) con sus subnodos. */
    const val NODE = "node/{id}"
    fun node(id: String) = "node/$id"
    fun backup(restoreLocal: Boolean = false) = "backup?restore=$restoreLocal"
    fun documents(action: String? = null) = if (action == null) "documents" else "documents?action=$action"
    fun document(id: Long) = "document/$id"
    fun event(id: Long) = "event/$id"
    fun eventEdit(id: Long) = "event/edit/$id"
    fun tasks(create: Boolean = false) = "tasks?create=$create"
    fun note(id: Long) = "note/$id"
}

sealed interface DeepLink {
    data class Event(val id: Long) : DeepLink
    data object Tasks : DeepLink
    data class Module(val id: String) : DeepLink
    /** Botón «+» del widget: abre «Añadir». */
    data object QuickAdd : DeepLink

    companion object {
        fun from(intent: Intent?): DeepLink? {
            intent ?: return null
            val ev = intent.getLongExtra("com.allthis.OPEN_EVENT", -1)
            if (ev > 0) return Event(ev)
            if (intent.getBooleanExtra("com.allthis.OPEN_TASKS", false)) return Tasks
            if (intent.getBooleanExtra("com.allthis.QUICK_ADD", false)) return QuickAdd
            intent.getStringExtra("com.allthis.OPEN_MODULE")?.let { return Module(it) }
            return null
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

private val tabs = listOf(
    Tab(Routes.HOME, "Inicio", AllThisIcons.Home, AllThisIcons.HomeFilled),
    Tab(Routes.CALENDAR, "Calendario", AllThisIcons.Calendar),
    Tab(Routes.COUNTDOWNS, "Cuentas", AllThisIcons.Countdown),
    Tab(Routes.PROFILE, "Perfil", AllThisIcons.Profile),
)

@Composable
fun AllThisApp(versionName: String, deepLink: DeepLink?, onDeepLinkHandled: () -> Unit, security: SecurityPrefs? = SecurityPrefs()) {
    val nav = rememberNavController()
    val unlocked by UnlockSession.unlocked.collectAsStateWithLifecycle()
    // null = ajustes de seguridad aún cargando: no se muestra nada para no enseñar contenido un instante.
    val appLocked = security == null || (security.appLock && UnlockSession.APP !in unlocked)
    val protectedModules = security?.protectedModules.orEmpty()
    val restoreOffer = rememberRestoreOffer(onRestore = { hasLocal -> nav.navigate(Routes.backup(restoreLocal = hasLocal)) })

    /** Envuelve la pantalla de un módulo protegido con huella. */
    @Composable
    fun Guard(moduleId: String, content: @Composable () -> Unit) {
        if (moduleId in protectedModules && moduleId !in unlocked) ModuleLock(moduleId, onBack = { nav.popBackStack() }) else content()
    }
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val layout = com.allthis.core.designsystem.theme.ThemeState.current.layout
    val tabKey = currentTabKey(route, entry?.arguments?.getString("id"))
    var quickAdd by remember { mutableStateOf(false) }

    LaunchedEffect(deepLink) {
        when (deepLink) {
            is DeepLink.Event -> nav.navigate(Routes.event(deepLink.id)) { launchSingleTop = true }
            DeepLink.Tasks -> nav.navigate(Routes.tasks()) { launchSingleTop = true }
            DeepLink.QuickAdd -> quickAdd = true
            is DeepLink.Module -> when (deepLink.id) {
                ModuleIds.FINANCES -> nav.navigate(Routes.finance()) { launchSingleTop = true }
                ModuleIds.WORK -> nav.navigate(Routes.work()) { launchSingleTop = true }
                ModuleIds.SHOPPING -> nav.navigate(Routes.SHOPPING) { launchSingleTop = true }
                ModuleIds.MOBILITY -> nav.navigate(Routes.mobility()) { launchSingleTop = true }
                ModuleIds.HEALTH -> nav.navigate(Routes.HEALTH) { launchSingleTop = true }
                ModuleIds.HOME -> nav.navigate(Routes.HOME_INVENTORY) { launchSingleTop = true }
                ModuleIds.ORDERS -> nav.navigate(Routes.ORDERS) { launchSingleTop = true }
                ModuleIds.AI -> nav.navigate(Routes.AI) { launchSingleTop = true }
                ModuleIds.FAMILY -> nav.navigate(Routes.FAMILY) { launchSingleTop = true }
                ModuleIds.SUMMARY -> nav.navigate(Routes.SUMMARY) { launchSingleTop = true }
                ModuleIds.ROUTINES -> nav.navigate(Routes.ROUTINES) { launchSingleTop = true }
                ModuleIds.TIMERS -> nav.navigate(Routes.TIMERS) { launchSingleTop = true }
                ModuleIds.PARKING -> nav.navigate(Routes.PARKING) { launchSingleTop = true }
                // Atajos del icono y del panel de ajustes rápidos.
                ModuleIds.QR -> nav.navigate(Routes.qr(scan = true)) { launchSingleTop = true }
                ModuleIds.TRANSLATE -> nav.navigate(Routes.TRANSLATE) { launchSingleTop = true }
                ModuleIds.SEARCH -> nav.navigate(Routes.search()) { launchSingleTop = true }
                ModuleIds.CALC -> nav.navigate(Routes.CALC) { launchSingleTop = true }
                // Abrir o compartir un archivo M3U desde otra app (IptvShareActivity).
                ModuleIds.IPTV -> nav.navigate(Routes.IPTV) { launchSingleTop = true }
                // Aviso de versión nueva o enlace compartido a File Finder.
                ModuleIds.FINDER -> nav.navigate(Routes.FINDER) { launchSingleTop = true }
                else -> Unit
            }
            null -> Unit
        }
        if (deepLink != null) onDeepLinkHandled()
    }

    val back: () -> Unit = { if (!nav.popBackStack()) Unit }
    val openModule: (String) -> Unit = { id ->
        when (id) {
            ModuleIds.COUNTDOWN -> nav.navigateTab(Routes.COUNTDOWNS)
            ModuleIds.REMINDERS -> nav.navigate(Routes.tasks())
            ModuleIds.NOTES -> nav.navigate(Routes.NOTES)
            ModuleIds.CALENDAR -> nav.navigateTab(Routes.CALENDAR)
            ModuleIds.INBOX -> nav.navigate(Routes.INBOX)
            ModuleIds.DOCUMENTS -> nav.navigate(Routes.documents())
            ModuleIds.FINANCES -> nav.navigate(Routes.finance())
            ModuleIds.WORK -> nav.navigate(Routes.work())
            ModuleIds.MOBILITY -> nav.navigate(Routes.mobility())
            ModuleIds.SHOPPING -> nav.navigate(Routes.SHOPPING)
            ModuleIds.PLACES -> nav.navigate(Routes.PLACES)
            ModuleIds.FAMILY -> nav.navigate(Routes.FAMILY)
            ModuleIds.HEALTH -> nav.navigate(Routes.HEALTH)
            ModuleIds.HOME -> nav.navigate(Routes.HOME_INVENTORY)
            ModuleIds.ORDERS -> nav.navigate(Routes.ORDERS)
            ModuleIds.AI -> nav.navigate(Routes.AI)
            ModuleIds.LASTTIME -> nav.navigate(Routes.LASTTIME)
            ModuleIds.ERRANDS -> nav.navigate(Routes.ERRANDS)
            ModuleIds.ROUTINES -> nav.navigate(Routes.ROUTINES)
            ModuleIds.SUMMARY -> nav.navigate(Routes.SUMMARY)
            ModuleIds.QR -> nav.navigate(Routes.qr())
            ModuleIds.QRGEN -> nav.navigate(Routes.QRGEN)
            ModuleIds.CALC -> nav.navigate(Routes.CALC)
            ModuleIds.TIMERS -> nav.navigate(Routes.TIMERS)
            ModuleIds.PDF -> nav.navigate(Routes.PDF)
            ModuleIds.TRANSLATE -> nav.navigate(Routes.TRANSLATE)
            ModuleIds.RECORDER -> nav.navigate(Routes.RECORDER)
            ModuleIds.LENT, ModuleIds.WHEREIS, ModuleIds.PLANTS, ModuleIds.PETS, ModuleIds.GIFTS,
            ModuleIds.DEBTS, ModuleIds.TRIPS, ModuleIds.JOURNAL, ModuleIds.GOALS,
            ModuleIds.PANTRY, ModuleIds.WISHLIST, ModuleIds.EMERGENCY,
            ModuleIds.RECIPES, ModuleIds.SUPPLIES, ModuleIds.CLOCK -> nav.navigate(Routes.records(id))
            ModuleIds.CYCLE -> nav.navigate(Routes.CYCLE)
            ModuleIds.CLEANDROID -> nav.navigate(Routes.CLEANDROID)
            ModuleIds.CYBERLAB -> nav.navigate(Routes.CYBERLAB)
            ModuleIds.IPTV -> nav.navigate(Routes.IPTV)
            ModuleIds.PARKING -> nav.navigate(Routes.PARKING)
            ModuleIds.DRIVES -> nav.navigate(Routes.DRIVES)
            ModuleIds.DEVICETOOLS -> nav.navigate(Routes.DEVICETOOLS)
            ModuleIds.FINDER -> nav.navigate(Routes.FINDER)
        }
    }
    /** Abre un subnodo del árbol: el módulo y, si lo tiene, su pestaña o acción (Gasolineras, Lector QR…). */
    val openTarget: (NodeTarget) -> Unit = { t ->
        when {
            t.moduleId == ModuleIds.MOBILITY && t.arg != null -> nav.navigate(Routes.mobility(t.arg))
            t.moduleId == ModuleIds.DOCUMENTS && t.arg != null -> nav.navigate(Routes.documents(t.arg))
            else -> openModule(t.moduleId)
        }
    }

    // Márgenes seguros: los botones de Android y el recorte de pantalla nunca tapan contenido (también en horizontal).
    val homeActions = DashboardActions(
        openEvent = { nav.navigate(Routes.event(it)) },
        openCountdowns = { nav.navigateTab(Routes.COUNTDOWNS) },
        createEvent = { nav.navigate(Routes.eventEdit(0)) },
        openTasks = { nav.navigate(Routes.tasks()) },
        createTask = { nav.navigate(Routes.tasks(create = true)) },
        openModule = openModule,
        openTarget = openTarget,
        openArea = { nav.navigate(Routes.node(it)) },
        openSearch = { nav.navigate(Routes.search()) },
        openCalendar = { nav.navigateTab(Routes.CALENDAR) },
        openSettings = { nav.navigateTab(Routes.PROFILE) },
        openCustomize = { nav.navigate(Routes.CUSTOMIZE) },
        openDiagnostics = { nav.navigate(Routes.DIAGNOSTICS) },
        createNote = { nav.navigate(Routes.note(0)) },
        createExpense = { nav.navigate(Routes.finance("new", 0)) },
        searchFor = { nav.navigate(Routes.search(it)) },
        openScan = { nav.navigate(Routes.qr(scan = true)) },
        openAreas = { nav.navigateTab(Routes.AREAS) },
        quickAdd = { quickAdd = true },
    )
    Box(Modifier.fillMaxSize().background(AllThisColors.Background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        NavHost(
            nav, startDestination = Routes.HOME, modifier = Modifier.fillMaxSize().navigationBarsPadding().then(if (appLocked) Modifier.clearAndSetSemantics {} else Modifier),
            enterTransition = { fadeIn(tween(220)) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(260)) { it / 12 } },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(260)) { it / 12 } },
        ) {
            composable(Routes.HOME) {
                DashboardScreen(
                    restoreOffer = restoreOffer,
                    actions = homeActions,
                )
            }
            composable(Routes.CALENDAR) { Guard(ModuleIds.CALENDAR) { CalendarScreen(onOpenEvent = { nav.navigate(Routes.event(it)) }, onOpenTasks = { nav.navigate(Routes.tasks()) }) } }
            composable(Routes.COUNTDOWNS) {
                Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                    Guard(ModuleIds.COUNTDOWN) { CountdownListScreen(onOpen = { nav.navigate(Routes.event(it)) }, onCreate = { nav.navigate(Routes.eventEdit(0)) }, onBack = null) }
                }
            }
            composable(Routes.PROFILE) {
                SettingsScreen(
                    onBack = null,
                    actions = SettingsActions(
                        openCustomize = { nav.navigate(Routes.CUSTOMIZE) },
                        openModules = { nav.navigate(Routes.MODULES) },
                        openPermissions = { nav.navigate(Routes.PERMISSIONS) },
                        openDiagnostics = { nav.navigate(Routes.DIAGNOSTICS) },
                        openBackup = { nav.navigate(Routes.backup()) },
                        openSecurity = { nav.navigate(Routes.SECURITY) },
                        openPlaces = { nav.navigate(Routes.PLACES) },
                    ),
                    versionName = versionName,
                )
            }
            composable(Routes.EVENT, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                val id = e.arguments?.getLong("id") ?: 0L
                Guard(ModuleIds.COUNTDOWN) { CountdownDetailScreen(id, onBack = back, onEdit = { nav.navigate(Routes.eventEdit(it)) }) }
            }
            composable(Routes.EVENT_EDIT, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                val id = e.arguments?.getLong("id") ?: 0L
                Guard(ModuleIds.COUNTDOWN) {
                    CountdownEditorScreen(id, onBack = back, onSaved = { saved ->
                        nav.popBackStack()
                        if (id == 0L) nav.navigate(Routes.event(saved))
                    })
                }
            }
            composable(Routes.TASKS, listOf(navArgument("create") { type = NavType.BoolType; defaultValue = false })) { e ->
                Guard(ModuleIds.REMINDERS) { RemindersScreen(onBack = back, startCreating = e.arguments?.getBoolean("create") == true) }
            }
            composable(Routes.NOTES) { Guard(ModuleIds.NOTES) { NotesListScreen(onBack = back, onOpen = { nav.navigate(Routes.note(it)) }) } }
            composable(Routes.NOTE, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                Guard(ModuleIds.NOTES) { NoteEditorScreen(e.arguments?.getLong("id") ?: 0L, onBack = back) }
            }
            composable(Routes.SEARCH, listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { e ->
                SearchScreen(
                    SearchActions(
                        onBack = back,
                        openEvent = { nav.navigate(Routes.event(it)) },
                        openTasks = { nav.navigate(Routes.tasks()) },
                        openNote = { nav.navigate(Routes.note(it)) },
                        openDocument = { nav.navigate(Routes.document(it)) },
                        openInbox = { nav.navigate(Routes.INBOX) },
                        openFinance = { kind, id -> nav.navigate(Routes.finance(kind ?: "transaction", id)) },
                        openWork = { kind, id -> nav.navigate(Routes.work(kind ?: "payslip", id)) },
                        openGarage = { kind, id -> nav.navigate(Routes.mobility("GARAGE", if (kind == "vehicle") id else 0)) },
                        openShopping = { nav.navigate(Routes.SHOPPING) },
                        openPlaces = { nav.navigate(Routes.PLACES) },
                        openModule = openModule,
                        openScan = { nav.navigate(Routes.qr(scan = true)) },
                    ),
                    initialQuery = e.arguments?.getString("q").orEmpty(),
                )
            }
            composable(Routes.INBOX) {
                Guard(ModuleIds.INBOX) {
                    InboxScreen(
                        InboxActions(
                            onBack = back,
                            openTask = { nav.navigate(Routes.tasks()) },
                            openNote = { nav.navigate(Routes.note(it)) },
                            openDocument = { nav.navigate(Routes.document(it)) },
                        ),
                    )
                }
            }
            composable(Routes.DOCUMENTS, listOf(navArgument("action") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                Guard(ModuleIds.DOCUMENTS) {
                    DocumentsScreen(onBack = back, onOpen = { nav.navigate(Routes.document(it)) }, startAction = e.arguments?.getString("action"), onOpenVault = { nav.navigate(Routes.VAULT) })
                }
            }
            composable(Routes.DOCUMENT, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                Guard(ModuleIds.DOCUMENTS) { DocumentDetailScreen(e.arguments?.getLong("id") ?: 0L, onBack = back) }
            }
            composable(Routes.FINANCE, listOf(navArgument("kind") { type = NavType.StringType; nullable = true; defaultValue = null }, navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                Guard(ModuleIds.FINANCES) {
                    val kind = e.arguments?.getString("kind")
                    FinanceScreen(FinanceActions(onBack = back, openDocument = { nav.navigate(Routes.document(it)) }), target = kind?.let { FinanceTarget(it, e.arguments?.getLong("id") ?: 0L) })
                }
            }
            composable(Routes.WORK, listOf(navArgument("kind") { type = NavType.StringType; nullable = true; defaultValue = null }, navArgument("id") { type = NavType.LongType; defaultValue = 0L })) { e ->
                Guard(ModuleIds.WORK) {
                    val kind = e.arguments?.getString("kind")
                    WorkScreen(WorkActions(onBack = back, openDocument = { nav.navigate(Routes.document(it)) }), target = kind?.let { WorkTarget(it, e.arguments?.getLong("id") ?: 0L) })
                }
            }
            composable(Routes.MOBILITY, listOf(navArgument("tab") { type = NavType.StringType; nullable = true; defaultValue = null }, navArgument("vehicle") { type = NavType.LongType; defaultValue = 0L })) { e ->
                Guard(ModuleIds.MOBILITY) {
                    com.allthis.feature.mobility.MobilityScreen(onBack = back, openPlaces = { nav.navigate(Routes.PLACES) },
                        initialTab = e.arguments?.getString("tab"), openVehicleId = e.arguments?.getLong("vehicle")?.takeIf { it > 0 })
                }
            }
            composable(Routes.SHOPPING) { Guard(ModuleIds.SHOPPING) { com.allthis.feature.shopping.ShoppingScreen(onBack = back, openPlaces = { nav.navigate(Routes.PLACES) }) } }
            composable(Routes.PLACES) { Guard(ModuleIds.PLACES) { com.allthis.core.location.PlacesScreen(onBack = back) } }
            // Fase 6
            composable(Routes.FAMILY) { Guard(ModuleIds.FAMILY) { com.allthis.feature.family.FamilyScreen(onBack = back, openEvent = { nav.navigate(Routes.event(it)) }) } }
            composable(Routes.HEALTH) { Guard(ModuleIds.HEALTH) { com.allthis.feature.health.HealthScreen(onBack = back, openSecurity = { nav.navigate(Routes.SECURITY) }) } }
            composable(Routes.HOME_INVENTORY) { Guard(ModuleIds.HOME) { com.allthis.feature.home.HomeInventoryScreen(onBack = back) } }
            composable(Routes.ORDERS) { Guard(ModuleIds.ORDERS) { com.allthis.feature.orders.OrdersScreen(onBack = back) } }
            composable(Routes.LASTTIME) { Guard(ModuleIds.LASTTIME) { com.allthis.feature.planner.LastTimeScreen(onBack = back) } }
            composable(Routes.ERRANDS) { Guard(ModuleIds.ERRANDS) { com.allthis.feature.planner.ErrandsScreen(onBack = back) } }
            composable(Routes.ROUTINES) { Guard(ModuleIds.ROUTINES) { com.allthis.feature.planner.RoutinesScreen(onBack = back) } }
            composable(Routes.SUMMARY) { Guard(ModuleIds.SUMMARY) { com.allthis.feature.planner.SummaryScreen(onBack = back) } }
            // A2: herramientas
            composable(Routes.QR, listOf(navArgument("scan") { type = NavType.BoolType; defaultValue = false })) { e ->
                Guard(ModuleIds.QR) { com.allthis.feature.tools.QrScreen(onBack = back, autoScan = e.arguments?.getBoolean("scan") == true, onCreate = { nav.navigate(Routes.QRGEN) }) }
            }
            composable(Routes.QRGEN) { Guard(ModuleIds.QRGEN) { com.allthis.feature.tools.QrGenScreen(onBack = back) } }
            composable(Routes.CALC) { Guard(ModuleIds.CALC) { com.allthis.feature.tools.CalcScreen(onBack = back) } }
            composable(Routes.TIMERS) { Guard(ModuleIds.TIMERS) { com.allthis.feature.tools.TimersScreen(onBack = back) } }
            composable(Routes.PDF) { Guard(ModuleIds.PDF) { com.allthis.feature.tools.PdfToolsScreen(onBack = back) } }
            composable(Routes.TRANSLATE) { Guard(ModuleIds.TRANSLATE) { com.allthis.feature.tools.TranslateScreen(onBack = back) } }
            composable(Routes.RECORDER) { Guard(ModuleIds.RECORDER) { com.allthis.feature.tools.RecorderScreen(onBack = back) } }
            composable(Routes.IPTV) { Guard(ModuleIds.IPTV) { com.allthis.feature.iptv.IptvScreen(onBack = back) } }
            composable(Routes.RECORDS, arguments = listOf(navArgument("module") { type = NavType.StringType })) { e ->
                val module = e.arguments?.getString("module").orEmpty()
                // Cada registro se protege con su propio nodo (p. ej. solo el diario).
                Guard(module) { com.allthis.feature.records.RecordsScreen(module, onBack = back) }
            }
            composable(Routes.CYCLE) { Guard(ModuleIds.CYCLE) { com.allthis.feature.records.CycleScreen(onBack = back) } }
            composable(Routes.CLEANDROID) { Guard(ModuleIds.CLEANDROID) { com.allthis.feature.cleandroid.CleanDroidScreen(onBack = back) } }
            composable(Routes.PARKING) { Guard(ModuleIds.PARKING) { com.allthis.feature.mobility.ParkingScreen(onBack = back) } }
            composable(Routes.DRIVES) { Guard(ModuleIds.DRIVES) { com.allthis.feature.mobility.DrivesScreen(onBack = back) } }
            composable(Routes.DEVICETOOLS) { Guard(ModuleIds.DEVICETOOLS) { com.allthis.feature.devicetools.DeviceToolsScreen(onBack = back) } }
            composable(Routes.FINDER) { Guard(ModuleIds.FINDER) { com.allthis.feature.finder.FinderScreen(onBack = back) } }
            composable(Routes.CYBERLAB) { Guard(ModuleIds.CYBERLAB) { com.allthis.feature.cyberlab.CyberLabScreen(onBack = back) } }
            composable(Routes.NODE, listOf(navArgument("id") { type = NavType.StringType })) { e ->
                com.allthis.feature.dashboard.NodeHubScreen(e.arguments?.getString("id").orEmpty(), onBack = back, openTarget = openTarget)
            }
            composable(Routes.AI) { Guard(ModuleIds.AI) { com.allthis.feature.ai.AiScreen(onBack = back) } }
            composable(Routes.VAULT) { VaultScreen(onBack = back, onOpen = { nav.navigate(Routes.document(it)) }) }
            composable(Routes.BACKUP, listOf(navArgument("restore") { type = NavType.BoolType; defaultValue = false })) { e ->
                BackupScreen(onBack = back, restoreLocal = e.arguments?.getBoolean("restore") == true)
            }
            composable(Routes.SECURITY) { SecurityScreen(onBack = back) }
            composable(Routes.CUSTOMIZE) { CustomizeHomeScreen(onBack = back) }
            composable(Routes.AREAS) { com.allthis.feature.dashboard.AreasScreen(homeActions, onManage = { nav.navigate(Routes.MODULES) }) }
            composable(Routes.STATS) { com.allthis.feature.dashboard.StatsScreen(homeActions) }
            composable(Routes.MODULES) { ModulesScreen(onBack = back) }
            composable(Routes.PERMISSIONS) { PermissionsScreen(onBack = back) }
            composable(Routes.DIAGNOSTICS) { DiagnosticsScreen(onBack = back, versionName = versionName) }
        }
        if (layout == com.allthis.core.designsystem.theme.HomeLayout.CLASSIC) {
            if (route in tabs.map { it.route }) BottomBar(route, Modifier.align(Alignment.BottomCenter), onTab = { nav.navigateTab(it) }, onAdd = { quickAdd = true })
        } else if (tabKey in tabsFor(layout).map { it.key }) {
            ThemedBottomBar(layout, tabKey, Modifier.align(Alignment.BottomCenter), onTab = { nav.navigateTab(it) }, onAdd = { quickAdd = true })
        }
        if (appLocked) AppLockOverlay(loading = security == null)
    }
    if (quickAdd) {
        ModalBottomSheet(onDismissRequest = { quickAdd = false }, containerColor = AllThisColors.Background) {
            QuickAddSheet { target -> quickAdd = false; nav.navigate(target) }
        }
    }
}

/**
 * Cambia de pestaña conservando el estado de cada una. «Inicio» siempre vuelve a la pantalla de Inicio: sin esto,
 * al restaurar su estado reaparecía lo abierto desde ella (p. ej. Agenda → Cuentas atrás). Visto en el Redmi.
 */
private fun NavHostController.navigateTab(route: String) {
    if (route == Routes.HOME) {
        if (!popBackStack(Routes.HOME, inclusive = false)) navigate(Routes.HOME) { launchSingleTop = true }
        return
    }
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(current: String?, modifier: Modifier, onTab: (String) -> Unit, onAdd: () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).softShadow(16.dp, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(AllThisColors.Surface)) {
                HorizontalDivider(color = AllThisColors.Outline.copy(alpha = 0.5f))
                Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    tabs.take(2).forEach { TabItem(it, current == it.route, Modifier.weight(1f)) { onTab(it.route) } }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(36.dp))
                        Text("Añadir", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                    }
                    tabs.drop(2).forEach { TabItem(it, current == it.route, Modifier.weight(1f)) { onTab(it.route) } }
                }
            }
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = 0.dp).size(62.dp).softShadow(14.dp, CircleShape).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF6E9E70), AllThisColors.SageDark))).pressable(onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) { Icon(AllThisIcons.Add, "Añadir", tint = Color.White, modifier = Modifier.size(34.dp)) }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).pressable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.width(64.dp).height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (selected) AllThisColors.SageContainer else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { Icon(if (selected) tab.selectedIcon else tab.icon, null, tint = if (selected) AllThisColors.SageDark else AllThisColors.InkSoft, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.height(2.dp))
        Text(tab.label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), color = if (selected) AllThisColors.SageDeep else AllThisColors.InkSoft)
    }
}

@Composable
private fun QuickAddSheet(onSelect: (String) -> Unit) {
    data class Option(val label: String, val sub: String, val icon: ImageVector, val container: Color, val accent: Color, val route: String)
    val options = listOf(
        Option("Cuenta atrás", "Un acontecimiento con cápsula", AllThisIcons.Countdown, AllThisColors.TealContainer, AllThisColors.Teal, Routes.eventEdit(0)),
        Option("Tarea o recordatorio", "Con hora y aviso opcional", AllThisIcons.Reminders, AllThisColors.LavenderContainer, AllThisColors.Lavender, Routes.tasks(create = true)),
        Option("Nota", "Ideas, listas o cualquier cosa", AllThisIcons.Notes, AllThisColors.YellowContainer, AllThisColors.Yellow, Routes.note(0)),
        Option("Vaciar mi mente", "Escribe o dicta todo lo pendiente", AllThisIcons.Mind, AllThisColors.PinkContainer, AllThisColors.Pink, Routes.INBOX),
        Option("Gasto o ingreso", "Anótalo en tus finanzas", AllThisIcons.Wallet, AllThisColors.SageContainer, AllThisColors.SageDark, Routes.finance("new", 0)),
        Option("A la lista de la compra", "Lo que te falta en casa", AllThisIcons.Cart, AllThisColors.TealContainer, AllThisColors.Teal, Routes.SHOPPING),
        Option("Repostaje o recarga", "En tu garaje y en Finanzas", AllThisIcons.Fuel, AllThisColors.BlueContainer, AllThisColors.Blue, Routes.mobility("GARAGE")),
        Option("Escanear documento", "Contratos, tickets, facturas… a PDF", AllThisIcons.Scan, AllThisColors.BlueContainer, AllThisColors.Blue, Routes.documents("scan")),
        Option("Leer código QR", "Ver su contenido antes de abrir nada", AllThisIcons.Qr, AllThisColors.PeachContainer, AllThisColors.Peach, Routes.qr(scan = true)),
        Option("Temporizador", "Cocina, lavadora, pomodoro…", AllThisIcons.Timer, AllThisColors.TealContainer, AllThisColors.Teal, Routes.TIMERS),
    )
    Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("¿Qué quieres añadir?", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(bottom = 8.dp))
        options.forEach { o ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).pressable { onSelect(o.route) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(o.icon, o.container, o.accent, size = 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(o.label, style = MaterialTheme.typography.titleMedium)
                    Text(o.sub, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                }
                Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
            }
        }
    }
}


/** Pantalla de bloqueo de toda la app. Pide la huella automáticamente al aparecer. */
@Composable
private fun AppLockOverlay(loading: Boolean) {
    Box(Modifier.fillMaxSize().background(AllThisColors.Background).pressable(onClick = {})) {
        if (!loading) AuthPanel(
            key = UnlockSession.APP, title = "AllThis está bloqueado", message = "Usa tu huella o el bloqueo de pantalla para continuar.",
            promptTitle = "Desbloquear AllThis", onBack = null,
        )
    }
}

@Composable
private fun ModuleLock(moduleId: String, onBack: () -> Unit) {
    val name = com.allthis.core.common.modules.ModuleCatalog.byId(moduleId)?.name ?: "Este módulo"
    AuthPanel(moduleId, "$name está protegido", "Confirma que eres tú para abrirlo.", "Abrir $name", onBack)
}

@Composable
private fun AuthPanel(key: String, title: String, message: String, promptTitle: String, onBack: (() -> Unit)?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val ask: () -> Unit = {
        com.allthis.core.security.DeviceAuth.findActivity(context)?.let { a ->
            scope.launch {
                val r = com.allthis.core.security.DeviceAuth.unlock(a, key, promptTitle)
                error = (r as? com.allthis.core.security.AuthResult.Error)?.message
            }
        }
    }
    // Si el teléfono ya no tiene bloqueo de pantalla, la protección no puede funcionar: nunca se deja al
    // usuario fuera de sus datos. Se avisa y se desactiva (bloqueo de la app o protección del módulo).
    val secure = remember { com.allthis.core.security.DeviceAuth.availability(context) != com.allthis.core.security.AuthAvailability.NOT_SECURE }
    if (!secure) {
        Box(Modifier.fillMaxSize()) {
            com.allthis.core.designsystem.component.LockedPanel(
                "El teléfono no tiene bloqueo de pantalla",
                "Sin PIN, patrón o huella en Android, AllThis no puede proteger este contenido. La protección se desactivará; puedes volver a activarla en Seguridad.",
                {
                    scope.launch {
                        val sec = com.allthis.core.data.AllThisData.get.security
                        if (key == UnlockSession.APP) sec.setAppLock(false) else sec.setModuleProtected(key, false)
                        UnlockSession.unlock(key)
                    }
                },
                buttonLabel = "Continuar",
            )
            if (onBack != null) Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp)) { com.allthis.core.designsystem.component.ScreenTopBar("", onBack) }
        }
        return
    }
    LaunchedEffect(key) { ask() }
    Box(Modifier.fillMaxSize()) {
        com.allthis.core.designsystem.component.LockedPanel(title, message, ask, error = error)
        if (onBack != null) Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp)) { com.allthis.core.designsystem.component.ScreenTopBar("", onBack) }
    }
}

/**
 * Si AllThis está vacío (recién instalado o móvil nuevo), Inicio ofrece recuperar los datos: la última copia que
 * Android haya devuelto (copia de Google de Android) o, si no hay, una copia de Google Drive (NODE-NUB).
 */
@Composable
private fun rememberRestoreOffer(onRestore: (hasLocal: Boolean) -> Unit): RestoreOffer? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // null: no se ofrece; Pair(fecha de la copia local o null, —).
    var offer by remember { mutableStateOf<Pair<Long?, Unit>?>(null) }
    LaunchedEffect(Unit) {
        offer = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val data = com.allthis.core.data.AllThisData.get
                val settings = com.allthis.core.backup.BackupSettingsRepository(context).current()
                val local = com.allthis.core.backup.AutoBackup.latestLocal(context)
                if (!settings.restoreOfferDismissed && !com.allthis.core.backup.Backups.engine(data).hasUserData()) (local?.createdAt to Unit) else null
            }.getOrNull()
        }
    }
    val current = offer ?: return null
    return RestoreOffer(current.first, onRestore = { offer = null; onRestore(current.first != null) }, onDismiss = {
        offer = null
        scope.launch { com.allthis.core.backup.BackupSettingsRepository(context).setDismissed(true) }
    })
}

