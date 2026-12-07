# Arquitectura

Arquitectura modular por nodos (Gradle multi-módulo), una sola Activity con Jetpack Compose y Navigation Compose.

```
app ──► feature-* ──► core-data ──► core-database
 │          │            │  └─► core-common (JVM puro)
 │          └──► core-designsystem
 ├──► core-alarms ──► core-notifications, core-data
 ├──► core-scan ──► core-data   (feature-documents también usa core-scan)
 └──► core-location ──► core-maps, core-alarms, core-data   (feature-mobility usa core-maps y core-location)
```

## Registros personales y ciclo menstrual (0.9.18)
- **Modelo común:** `life_records` (un registro con `kind`, `parentId` opcional con borrado en cascada, persona, lugar, estado, importe en céntimos, fechas, periodicidad, objetivo/progreso, `notify`, `reminderTaskId` e `isDemo`) y `life_record_logs` (historial por fecha: riegos, marcas de hábito, progreso). `RecordKind` (core-data) dice a qué módulo pertenece cada tipo y qué tipo padre necesita (cita → mascota, idea → persona, equipaje → viaje).
- **Lógica pura** en core-organize: `Records.kt` (préstamos, riego, saldos por persona, rachas, objetivos, viajes, «tal día como hoy», contacto) y `Cycle.kt` (`CycleMath`: periodos, duración media de los últimos 6 ciclos plausibles, 28 por defecto con menos de 2, fase lútea 14, ventana fértil −5..+1, retrasos).
- **Avisos:** son tareas con dueño (`ownedReminder`, `ownerModule` = id del módulo), así que respetan la protección de módulos. «Hecho» en el aviso vuelve a `RecordRepository.onTaskDone` (riega la planta, marca devuelto el préstamo o hecha la cita).
- **Ciclo:** `cycle_days` (un día por fecha, índice único). `CycleRepository` borra el día que se queda vacío y su único aviso usa un título genérico salvo que el usuario elija el detalle. Las tareas del ciclo se excluyen del widget y del resumen diario y el ciclo no se indexa en el buscador.
- **UI:** `feature-records` con `RecordsScreen(moduleId)` (una lista por módulo sobre un editor genérico) y `CycleScreen`; rutas `records/{module}` y `cycle`, cada una con `Guard(módulo)`.
- **Copias:** las tres tablas entran en `BackupEngine` (los padres se exportan antes que los hijos).
- **0.9.20 (mismo esquema v9):** recetas y menú (`RECIPE`, `MEAL`), suministros (`SUPPLY`, `SUPPLY_READING`) y fichaje (`CLOCK_ENTRY`, `CLOCK_PAUSE`, `CLOCK_SETTINGS`) son nuevos `RecordKind`. Lógica pura en core-organize (`Recipes.kt`, `Supplies.kt`, `WorkClock.kt`). Las recetas leen la despensa en el propio feature-records (nunca otro feature). El CSV de fichajes se comparte con `RecordsFileProvider` (autoridad `…records`, solo la caché `records-share/`).

## Device Tools (sin publicar)
- `core-devicetools` (JVM puro): `AdbCommands`/`DiagCommand` son la única fuente de `ShellCommand` (constructor `internal`, argumentos validados y entrecomillados); `LanAddress` (solo IPv4 privadas); `Parsers`; `AdbKeys` (RSA 2048, formato de adbd y huella); `Debloat` (catálogo, protegidos, plan, `DebloatRunner` que verifica y para en el primer error, historial). La interfaz `AdbExecutor` aísla la red: las pruebas usan un TV falso.
- `feature-devicetools`: `AdbSession` (dadb 2.0.0, Dispatchers.IO, tiempo límite y cancelación cerrando el socket), `DeviceKeys` (SecretStore con su propio alias de Keystore), `DeviceStore` (`filesDir/devicetools`), `LanDiscovery` (NsdManager) y la pantalla. Ruta `devicetools` con `Guard`. No usa repositorios de Finanzas ni la Bóveda. Detalle en docs/herramientas/device-tools.md.

## Árbol de nodos (0.7.1)
- Jerarquía funcional **nodo principal (área) → subnodo → funcionalidad** en `core-common` (`NodeTree`, JVM, probado). Es independiente de los módulos Gradle: un módulo puede tener varios subnodos (las pestañas de Movilidad) y un subnodo puede abrir una acción concreta de un módulo (el lector QR de Documentos).
- `ModuleCatalog` sigue gobernando la activación, la protección y los códigos de diagnóstico, y no se ha cambiado ningún id: las preferencias y las copias existentes siguen valiendo.
- Inicio: `HomeTiles` calcula las áreas visibles y los subnodos fijados (`pinned_nodes`), y conserva el orden guardado con ids antiguos. La ruta `node/{id}` abre la pantalla del área (`NodeHubScreen`, en feature-dashboard); `openTarget` en `app` traduce un subnodo a su ruta y su pestaña.
- Diagnóstico por árbol con estado, versión, errores recientes y permisos que faltan (`NodeTree.permissionsOf`). Detalle en NODE_TREE.md.

## Ampliación A1 (0.8.0)
- `core-organize/Planner.kt` (JVM puro): periodos («cada 3 meses»), estado de «la última vez», estados y plazos de gestiones, horas de descanso, insistencia (`Nag`, siempre con límite) y días de las rutinas.
- Base de datos v7 (migración 6→7 no destructiva): tablas `last_time_items`, `last_time_logs`, `errands`, `errand_logs`, `routines`, `routine_steps`, `routine_runs` y columnas de insistencia en `tasks` (`nagMinutes`, `nagMax`, `nagEscalate`, `nagCount`, `nagPaused`).
- Repositorios en core-data (`Phase7Repositories.kt`): los avisos son tareas normales con `ownerModule` = lasttime / errands / routines (se ocultan si el módulo está protegido). «Hecho» en el aviso lo registra su nodo (`TaskRepository.onDone`). `DailySummaryBuilder` arma el resumen solo con datos locales y sin módulos ocultos.
- core-alarms: la insistencia usa su propia alarma (`FIRE_NAG`) que respeta las horas de descanso y se detiene al llegar al límite; «Dejar de insistir» en la notificación; el resumen tiene su alarma diaria (`FIRE_SUMMARY`).
- `feature-planner` solo depende de core-data y core-designsystem; la app conecta las rutas `lasttime`, `errands`, `routines` y `summary` con `Guard`.
- Modo sencillo: `HomeTiles.simple` muestra solo los subnodos básicos elegidos; no borra ni desactiva nada.

## Ampliación A2 (0.9.0)
- Lógica pura en core-organize: `Calculators.kt` (calculadora con analizador propio, porcentajes, IVA en céntimos, reparto exacto y unidades) y `Timers.kt` (fases del pomodoro y tiempo restante).
- core-scan: `QrCodes.kt` construye los textos estándar (WIFI:, vCard, VEVENT, mailto:, tel:, SMSTO:), los interpreta y los codifica con ZXing core. Nunca ejecuta nada.
- Base de datos v8 (migración 7→8, solo tablas nuevas): `qr_history` y `tool_timers`.
- core-data (`A2Repositories.kt`):
  - `QrHistoryRepository`: sin duplicados y respeta el ajuste «Guardar los códigos que leo»;
  - `TimerRepository`: el aviso de fin es una tarea con `ownerModule = timers`. Pausar, reiniciar o borrar elimina esa tarea, y «Hecho» en el aviso termina el temporizador (`TaskRepository.onDone`). Estas tareas no salen en el resumen diario.
- core-alarms: el aviso de un temporizador abre la pantalla Temporizadores y no ofrece «Posponer».
- `feature-tools` depende de core-data, core-designsystem y core-scan. Tiene su propio FileProvider (`ToolsFileProvider`, autoridad `…tools`) solo para compartir la imagen del QR desde la caché.

## Fase 6 (bloque 1)
- `core-organize` (JVM puro, NODE-ORG): plazos, mantenimiento, tomas, cumpleaños y CSV; `core-data` lo expone (`api`).
- Repositorios en core-data (`Phase6Repositories.kt`): `FamilyRepository` (los cumpleaños y acontecimientos son eventos normales enlazados por `family_event_links`), `HealthRepository` (avisos de toma de las próximas 48 h en `health_dose_tasks`; los renuevan el arranque, `MaintenanceWorker` y los cambios de hora), `HomeRepository` y `OrderRepository` (recordatorios con `ownerModule` = home / orders, gastos a Finanzas enlazando el existente); `Phase6Demo`.
- `feature-family`, `feature-health`, `feature-home` y `feature-orders` solo dependen de core-data y core-designsystem; la app conecta las rutas (`family`, `health`, `home-inventory`, `orders`) con `Guard` y el deep link `OPEN_MODULE`.

## Fase 5
- `core-mobility` y `core-shopping` (JVM puro): lógica de gasolineras, recarga, calculadoras, garaje, geovallas y compra; `core-data` los expone (`api`).
- Repositorios en core-data: `PlaceRepository`, `MobilityRepository` (red aislada tras la interfaz `DataFetcher`; las pruebas usan ficheros ficticios), `GarageRepository` (recordatorios con `ownerModule = mobility`, gastos a Finanzas enlazando el existente), `ShoppingRepository`; `MobilityPrefs` (DataStore `allthis_mobility`); `Phase5Demo`.
- `core-maps` (NODE-MAP): composable `OsmMap` (osmdroid). `core-location` (NODE-LOC): `PlaceGeofences` (registro y `watch` desde la app), `GeofenceReceiver` → `PlaceEvents`, `LocationSystemReceiver` (reinicio), `PlacesScreen`.
- `feature-mobility` usa core-maps y core-location; `feature-shopping` solo core-data. Ningún feature depende de otro: la app conecta rutas (`mobility`, `shopping`, `places`) y el deep link `OPEN_MODULE`.
- Notificaciones: `AllThisNotifications.Content.modules` se guarda en los extras; `ProtectedNotifications.mask` reescribe las visibles al proteger un módulo. `TaskRepository.observeTasks()` enmascara las tareas de módulos bloqueados.

## Fase 4
- `core-finance` (JVM puro): toda la lógica de dinero, avisos bancarios, clasificación, duplicados, préstamos, tickets, nóminas y horas extra; probada sin Android. `core-data` lo expone (`api`).
- `FinanceRepository` y `WorkRepository` en core-data; `Phase4Demo` crea/elimina ejemplos `isDemo`.
- `core-bank` (NODE-BNK): `BankNotificationService` → `FinanceRepository.ingestNotification`. Las alertas de presupuesto salen por la interfaz `FinanceAlerts` (core-data) que `BudgetNotifier` (core-bank) implementa al arrancar.
- `ModuleAccess` (core-data): una sola regla para Inicio, buscador y notificaciones sobre módulos protegidos.
- `feature-finance` y `feature-work` no dependen entre sí ni de otros features: para abrir un documento usan el callback `openDocument` que pone la app.

## Fase 3
- `core-data` depende de `core-security` (bóveda en DocumentRepository/FileStore). `core-backup` depende de `core-data`.
- `AllThisData.keyWrapper` (Android Keystore por defecto; las pruebas lo sustituyen) → `secrets` → `vault`.
- `SecurityPrefsRepository` (DataStore `allthis_security`) nunca se exporta.
- Bloqueo: `UnlockSession` (memoria) + `AppLockController` (ProcessLifecycleOwner) + `Guard(moduleId)` en `AllThisApp.kt` y `VaultGate` en feature-documents.
- La oferta de restauración de Inicio la calcula la app y la pasa a feature-dashboard (`RestoreOffer`): los features siguen sin depender entre sí.

## Fase 2
- **Archivos:** `FileStore` copia en bloques de 64 KB calculando SHA-256; contenido duplicado se reutiliza. `DocumentRepository` borra el archivo físico sólo si ningún documento lo referencia.
- **OCR:** `DocumentRepository` llama a la interfaz `OcrScheduler`; `core-scan` la implementa con `OcrWorker` (WorkManager, cola única `allthis-ocr`).
- **Búsqueda:** tabla FTS4 `search_index`. `SearchIndexer` observa los Flows de cada repositorio y reemplaza el índice por tipo; `SearchRepository.indexVersion` notifica a la UI. Consulta por prefijo sin acentos; si no hay resultados, corrige erratas (Damerau-Levenshtein) contra el vocabulario indexado.
- **Compartir:** `ShareActivity` (fuera de la tarea principal) → `ImportScreen` → documentos/bandeja.
- **ICS:** `core-common/ics/Ics.kt` (JVM puro) + `IcsService` en core-data.

## Reglas
- Los `feature-*` **no dependen entre sí**: se comunican sólo por callbacks de navegación definidos en `app/navigation/AllThisApp.kt`.
- `core-common` es Kotlin/JVM puro (matemática de tiempo, recurrencia, política de ciclos, catálogo de módulos) y se prueba sin Android.
- `core-data` define la interfaz `ReminderScheduler`; `core-alarms` la implementa (`AndroidReminderScheduler`). Así no hay dependencia circular.
- DI manual: `AllThisData.init(context, schedulerProvider)` en `AllThisApplication`. Expone repositorios (eventos, tareas, notas, documentos, bandeja, búsqueda, ICS, diagnóstico, preferencias).
- Plugins de convención en `build-logic/convention`: `allthis.android.library`, `allthis.android.compose`, `allthis.android.feature`.

## Flujo de datos
Room (Flow) → Repositorio → ViewModel (`StateFlow`) → Compose. El progreso de las cápsulas se calcula en tiempo de dibujo con `rememberNow()` a partir de epoch millis persistidos: `(ahora − inicio) / (objetivo − inicio)`, acotado a 0–1. Nunca se muestra 100 % antes del objetivo.

## Recurrencia y ciclos
- Cada ocurrencia = ancla `LocalDateTime` + índice de ciclo (no se encadenan, evita deriva). Día inexistente → último día del mes; 29-feb vuelve a 29-feb en bisiestos; DST con `java.time`.
- `CyclePolicy`: detener la alarma tras el objetivo avanza el ciclo (recurrente) o completa (único). Si nadie actúa, ocurre igual tras 24 h de gracia. Posponer nunca avanza. Cada ciclo queda registrado en `event_cycles`.

## Alarmas
- PendingIntent con identidad estable por URI (`allthis://alert/{id}`, `snooze`, `task`, `rollover`).
- `firedCycle` por aviso evita disparos duplicados.
- Modo ALARMA → `setAlarmClock`; aviso exacto → `setExactAndAllowWhileIdle`; sin permiso exacto → `setAndAllowWhileIdle`.
- Alarma de rollover en objetivo + gracia.
- Reprogramación en BOOT, TIME_SET, TIMEZONE_CHANGED, MY_PACKAGE_REPLACED y cambio de permiso de alarma exacta; `MaintenanceWorker` cada 12 h como red de seguridad.
- Notificación de alarma: FLAG_INSISTENT + pantalla completa (`AlarmActivity`). Canales creados bajo demanda por combinación sonido/vibración.
