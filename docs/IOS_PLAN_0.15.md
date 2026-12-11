# Revisión del plan «Expansión inteligente» y versión corregida

Revisión hecha en solo lectura sobre `ios` (HEAD 1ab3484) y los worktrees de los frentes. No he editado nada.

Leyenda: **[C]** lo he comprobado en el código, en `git status` o en una fuente; **[S]** es supuesto o falta probarlo en el iPhone.

---

## A. Lo que falla en el plan

### A1. Promete cosas que iOS no permite o que no funcionan como dice

1. **«Pasar el iPhone» con Face ID** [C].
   - Face ID y el código del iPhone solo identifican al **dueño** del iPhone; no saben qué participante lo tiene en la mano. «Cada persona pasa Face ID» no protege nada, y el organizador puede tocar el nombre de otro antes que él.
   - **Arreglo:** un PIN propio de cada participante, que elige él mismo al darse de alta en persona. Face ID queda solo para «Romper el secreto» del organizador, que queda anotado.
2. **`iosSimulatorArm64Test` en la CI no ejecuta nada** [C].
   - `ios-shared/src` solo tiene commonMain, desktopMain, desktopTest e iosMain: no hay iosTest ni commonTest.
   - Antes hay que crear iosTest con pruebas de lo nativo (Llavero, protección de archivos, temporales).
3. **Pruebas de interfaz «Face ID simulado» y «AX5 sin texto cortado»** [S].
   - Face ID no se puede simular desde dentro de XCUITest: hace falta `xcrun simctl … notifyutil` desde el guion de la CI, con una sincronización frágil.
   - Un texto cortado no se ve en el árbol de accesibilidad, porque la etiqueta sigue completa. El control de letra grande se hace en desktopTest con `fontScale` y `TextLayoutResult.hasVisualOverflow`; en XCUITest queda solo una prueba de humo.
4. **Muestreo «por rechazo uniforme y, si no sale, enumeración» en el amigo invisible.**
   - En las últimas ediciones de un ciclo apenas quedan asignaciones válidas; en la última hay exactamente una. Sortear al azar entre las n! permutaciones (1,3·10¹² con n = 15) no la encuentra nunca, y enumerarlas todas tampoco es viable. Ver A5.
5. **Guardado agrupado y App Intents.**
   - Las acciones de Atajos se ejecutan dentro del mismo proceso y con el mismo almacén [C, AllThisActionsIntents.swift:13-18].
   - Si la app se lanzó solo para ejecutar la acción y se suspende antes de que pasen los 400 ms, el cambio se pierde.
   - Hay que hacer `flush()` al terminar `OwnActions.runFromShortcut`, las acciones de los avisos (NotificationActions.kt), las tareas en segundo plano, los enlaces `allthis://` y la recogida del buzón de gastos.
6. **«Cifrar con el cifrado de Apple».**
   - CryptoKit solo se puede usar desde Swift; Kotlin/Native no lo ve. CommonCrypto no tiene GCM público [S, conocimiento general].
   - Hace falta un puente en Swift, como LocalLlmMlx.swift, que solo se compila en la CI.
7. **El gancho de Flow en `Store.update`.** Si las reglas se ejecutan dentro del propio `update`, se llaman a sí mismas (`update` dentro de `update`). Hace falta una cola de eventos que se procese **después** de guardar el estado.
8. **Conflictos de calendario.**
   - `OwnCalendarSync` copia al calendario «AllThis» de Apple los turnos, el garaje, las garantías de pedidos y las suscripciones [C, OwnCalendar.kt:185-201].
   - Si se comparan los eventos de Apple con los de AllThis sin quitar ese calendario, cada cita choca con su propia copia.
9. **Comparar avisos planeados con pendientes en el modo A** [S]. «Fix Local Notification» de LiveContainer podría cambiar los identificadores y dar falsos «MISSING». Hasta probarlo en el iPhone, en el modo A sale «no aplica».

### A2. Cosas que ya existen y el plan las duplicaría

| El plan dice «nuevo» | Ya existe [C] |
|---|---|
| S5: que LiquidPill, Capsules y la lava se queden quietas (posee los 4 archivos) | Ya obedecen `LocalVisualPrefs.animationsEnabled`: Capsules.kt:72-74, LiquidPill.kt:68-69, Celebration.kt:26, Cards.kt:66-68, LavaCapsules.kt:81 y :141 (worktree a520ef9d). Basta con calcular `animationsEnabled` en App.kt:550. |
| S3: comparar avisos planeados con pendientes, PERMISSION, MISSING y `generation` | Ya lo hace el frente de datos seguros: `ScheduleFailures.classify` (AvisosFallos.kt:61-68 del worktree 4a7-1) y `generation` (su NotifierIos.kt:136-147 y :194). El resumen ya tiene «Posibles problemas», aunque lo saca del TechLog (SummaryMore.kt:299-318 del worktree 4a7-4). Falta **unificar**, no rehacer. |
| S1: añadir 5 prefijos a `SharedTemp` | `SharedTemp.leftovers` ya reconoce las carpetas `compartir-*` (DatosSeguros.kt:313-323 del worktree 4a7-1). Solo hay que poner una lista de los nombres antiguos para limpiar lo que ya quedó. |
| G: aviso a 30 días, garantía desde la entrega, lista de garantías | `Warranties.list` junta pedidos e inventario (ShoppingReview.kt:402-411) y se ve en ui/ShoppingReview.kt:124. La garantía desde la entrega ya está (ShoppingReview.kt:290). El aviso a 30 días del inventario ya está (RecordLogic.kt:340-343). Las garantías de pedidos ya van al calendario (OwnCalendar.kt:198). `orderToFinance` ya busca la coincidencia (ShoppingReview.kt:446-451). Lo que falta de verdad: `recToFinance` solo evita duplicar por `rec:<id>` (StoreMore.kt:186-193). |
| R: una tarjeta nueva | La campana «Necesita tu atención» (`HomeLogic.attention`, HomeReview.kt:102-121) es la base. El frente del resumen ya trae `SummaryApple`, `SummaryCar`, recibos y niveles (SummaryMore.kt:13, :122, :158). Un apartado «Radar» en el resumen **repetiría** los apartados que ya hay. |
| Flow 0.17: quitar una de las 10 frases para «Ejecutar automatización» | El tope de 10 es solo de `AppShortcutsProvider` (ExpenseIntent.swift:123 y siguientes, con 10 `AppShortcut(`). Cualquier App Intent sale igualmente como acción en Atajos. No hay que quitar nada (fuentes 1 y 2). |

### A3. Choques de archivos que el plan no ve

**Fase 0 (sacado de `git status` y `git diff 1ab3484..<commit>`)** [C]:
- La tabla del plan está incompleta:
  - **Arreglos 0.14:** el commit 090a3df toca también AppLock.kt (nuevo), ExpenseCapture.kt, GoTo.kt, Inbox.kt, Places.kt, **Settings.kt**, **SettingsMore.kt** y NotifierDesktop.kt. Además hay **13 archivos sin commit**: CarLog.kt, RecordSpecs.kt, CountdownEdit.kt, MotionTripsCard.kt, ui/RecordMore.kt, ToolsFunciones.kt, ExpenseDropIos.kt y otros.
  - **Cápsulas:** también CountdownEdit.kt, Countdowns.kt, Tasks.kt y HomeCapsule.kt (nuevo).
  - **Lava:** solo archivos nuevos (Birthdays.kt, LavaCapsules.kt, LavaLamp.kt). No choca con nadie.
  - **Datos seguros:** también LocalFiles.kt, ui/AvisosFiables.kt, **SettingsMore.kt**, LocalFilesDesktop.kt y MainViewController.kt.
  - **Previsión:** también ExpectedCharges.kt, **OwnAutomations.kt** y FinanzasNuevas.kt. No escribe CHANGELOG.
  - **Ciclo:** también **App.kt** y **SettingsMore.kt**. No escribe CHANGELOG ni PROGRESS.
  - **Nóminas:** también **GoTo.kt**, SharedIntake.kt, ui/Documents.kt, ui/Payslip.kt, ui/Receipt.kt, ui/Received.kt y DocsDesktop.kt.
- Recuento real de choques:
  - **App.kt: 5 frentes** (arreglos, cápsulas, Excel, ciclo y nóminas). El plan dice «cuatro».
  - **Models.kt: 4** (cápsulas, previsión, Excel y ciclo). El plan dice «cinco».
  - SettingsMore.kt: 3. RecordSpecs.kt: 3. FinanceMore.kt: 3.
  - GoTo.kt: 2. CountdownEdit.kt: 2. OwnAutomations.kt: 2. Reminders.kt: 2. Store.kt: 2. NotifierIos.kt: 2. Finance.kt: 2.
- 8 de los 10 worktrees no tienen commit, y 3 tienen restos `hs_err_pid*.log` y `replay_pid*.log` que no se deben subir.

**Ola 1:**
- S2 necesita marcar «migración hecha». Eso es un campo de AppData (Models.kt, archivo caliente) o tocar `DataVersion`, que está en DatosSeguros.kt:28 y el plan se lo da a S1. Hay choque.
- S3 necesita `Notifier.pendingIds()`. El `expect` está en Reminders.kt:262 y hay que tocar también NotifierDesktop.kt, que no son suyos. NotifierIos.kt:126-136 ya lee los pendientes.
- S1 copia el `share()` de NotifierIos.kt, que es de S3.
- «flush antes de copia y restauración» toca Backup.kt y AutoBackup.kt, que S2 no posee.
- Por eso hace falta un **andamiaje 1 corto**.

**Amigo invisible adelantado:** no es verdad que «no choca con ninguno».
- Necesita campos en Models.kt.
- Necesita la ruta en App.kt.
- Necesita **Backup.kt / VaultBackup.kt** para meter la clave solo en la copia cifrada.

**Paralelismo físico** [C]: en tres worktrees se agotó la memoria de la JVM (wf_66323937-4a7-3/hs_err_pid9520.log, 4a7-2/ios-shared/hs_err_pid37000.log, 4a7-4/ios-shared/hs_err_pid16792.log). Con 5 lotes ejecutando cada uno `desktopTest` y `compileKotlinIos*` en el mismo PC, se repetirá. Como mucho 2 Gradle a la vez.

### A4. Lo que falta del encargo o de la hoja de ruta

- **Encargo, cabecera:** pide todo «para la próxima IPA después de la 0.14». El plan lo reparte en 3 IPA sin decirlo. Pasa a ser la decisión 0.
- **Hoja de ruta 0.15, punto 4 (copias):** igualar el límite de 150 MB (Backup.kt:82) con la copia por trozos, y el cifrado de Apple. No aparece.
- **Hoja 0.15, punto 5 (autodiagnóstico completo):** permisos, espacio libre, AlarmKit, cierre en la sesión anterior y modelo local. El plan solo hace los avisos.
- **Hoja 0.15, puntos 7 y 8:** caducidad de la firma de SideStore e IPA de prueba rápida. No aparecen.
- **Encargo 6, extras:** foto opcional, presupuesto mínimo y máximo, temática, mensaje, plantillas, gasto opcional en Finanzas, y **Radar y calendario**. El plan lo deja todo fuera del Radar; con texto neutro, sin asignaciones, sí puede entrar.
- **Encargo 7, modo oscuro:** solo existen Amatista y Neón (AGENTS.md). Hay que decidir si se añade «seguir el modo del sistema» entre un tema claro y uno oscuro ya aprobados, que no crea ningún tema nuevo.
- **Encargo 8:** guardado «atómico» y cifrado autenticado con el Llavero; el plan lo aparca sin fecha.
- **Encargo 10:** auditoría de seguridad e instrucciones en cada entrega, y commits por funcionalidad.
- **Regla del plan «salud y ciclo fuera de los avisos»:** choca con el frente del ciclo, que trae sus propios avisos (CycleReminders.kt). Va reformulada.
- **Política de la IPA en rojo:** AGENTS.md pide compilar y pasar las pruebas antes de dar algo por hecho. Una IPA con pruebas en rojo no se publica.

### A5. ¿El algoritmo del amigo invisible garantiza cerrar el ciclo?

- **Sin exclusiones, sí.**
  - Las posibles asignaciones forman un grafo bipartito (n−1)-regular: todos con todos menos consigo mismo.
  - Por el teorema de König, un grafo bipartito r-regular se reparte en r emparejamientos perfectos. Quitar uno cualquiera deja un grafo (r−1)-regular.
  - Por tanto, cualquier sorteo válido de cada año deja el ciclo completable en n−1 ediciones [C, resultado matemático].
- **Con exclusiones, el plan no lo garantiza tal como está escrito:**
  1. Si las personas tienen distinto número de destinatarios permitidos, «regalar a todos los permitidos una vez» es **imposible**: cada año todos regalan una vez. El ciclo tiene que ser un **factor-k**: elegir el mayor k con flujo máximo (capacidad k en origen y destino). Las parejas excluidas en los dos sentidos suelen dar un grafo regular y se cubre todo.
  2. Hay que mantener una condición en cada edición: «lo que queda sin usar contiene un factor-r», con r = ediciones que faltan. Cada sorteo M solo vale si «lo que queda − M» contiene un factor-(r−1), y se comprueba con flujo. La condición se puede cumplir siempre, porque un factor-r se reparte en r emparejamientos (König).
  3. El sorteo uniforme no puede hacerse por rechazo sobre las n! permutaciones. Se hace con **conteo exacto** (permanentes por Ryser, O(n³·2ⁿ), viable hasta n ≈ 16) sobre el grafo que queda, y se rechaza la M que rompe el paso 2. Por encima de 16 participantes: búsqueda con poda (siempre encuentra uno si existe) y se avisa de que el reparto «no es perfectamente uniforme».
  4. Hall explica por qué una edición es imposible. Que el ciclo dure k < n−1 se explica con el factor máximo («Ana no puede regalar a Luis ni a Eva, así que el ciclo es de 3 años»).
  5. **Altas y bajas** rompen la condición: el ciclo se recalcula con el factor máximo de lo que queda (puede acortarse) o empieza un ciclo nuevo, y siempre se dice.
  6. Al empezar un ciclo nuevo, evitar repetir el último año exige que el grafo sin las asignaciones del último año tenga emparejamiento perfecto **y** que el resto siga completable. Con n = 2 es imposible y con exclusiones puede serlo: es una preferencia, no una garantía.
  7. Límites del secreto: cada año se reduce el anonimato. Quien recibe sabe quién le ha regalado antes, así que en la edición t su amigo invisible está entre n−t personas. En la última edición queda determinado.
- **Pruebas:** la de chi-cuadrado (D₄ = 9 y D₅ = 44 desarreglos [C]) solo vale para la primera edición sin exclusiones. Hay que añadir pruebas de uniformidad sobre el grafo que queda a mitad del ciclo.

### A6. ¿El correo cumple «sin secretos en la IPA» y «sin pago»?

- **Sin secretos: sí.**
  - El ID de cliente iOS de Google y el cliente público de Microsoft no llevan secreto [C, GoogleDrive.kt:36-46].
  - Los tokens van al Llavero, que está separado por contenedor (HostEnv.kt:124-125).
  - El repositorio es público [C, `gh repo view` → PUBLIC]. El ID de cliente quedará a la vista: no es un secreto, pero cualquiera podría usarlo bajo el nombre de tu pantalla de permisos [S, riesgo bajo].
- **Sin pago: no del todo.**
  - **Microsoft:** el plan propone el Microsoft 365 Developer Program como alternativa gratis, pero su sandbox exige una suscripción **de pago** a Visual Studio Professional o Enterprise (fuente 3). Queda la cuenta gratuita de Azure, que pide tarjeta para verificar la identidad [S, no lo he comprobado en la página de Azure].
  - **Google:** para vender hay que verificar la app con un **dominio propio** comprobado, y un dominio cuesta dinero [S; si sirve un subdominio `*.github.io` está por confirmar].
  - Sin vender, «Pruebas» obliga a reautorizar cada 7 días (fuente del plan).
- **Choca con el modo secreto:**
  - Gmail `users.messages.send` deja una copia en Enviados: el organizador ve todas las asignaciones.
  - Borrarla exige `gmail.modify`, un ámbito restringido con auditoría CASA de pago (docs/IOS_NOMINAS_CORREO_10T.md, apartado 1, opción 2). Gmail solo vale si el organizador **no participa** o con el secreto apagado.
- **MFMail como último recurso:** es envío a mano, equivalente a mailto, que el encargo excluye. Solo con tu permiso explícito.
- **Modo A:** ASWebAuthenticationSession recoge la vuelta sin registrar el esquema (GoogleDrive.kt:40-44), pero nunca se ha probado en LiveContainer [S].

---

# Plan corregido

# AllThis iPhone: plan de la expansión (encargo «Expansión inteligente», 11-dic-2026)

**Base:** escrito en solo lectura sobre la rama `ios` (HEAD 1ab3484), los worktrees de los frentes y estos documentos: `docs/IOS_ENCARGO_EXPANSION.md`, `docs/IOS_HOJA_DE_RUTA.md`, `docs/IOS_INFORME_0.13.md` y `docs/IOS_NOMINAS_CORREO_10T.md`.

**Leyenda:** **[C]** comprobado en el código, en `git` o en una fuente; **[S]** supuesto o pendiente del iPhone.

**Comprobado** [C]:
- `Screen` está en App.kt:113, `AppData` en Models.kt:98, `never` en Backup.kt:215 y `NodeLock.own` en NodeLock.kt:24.
- La CI solo pasa `OrganizerTest` (.github/workflows/ios.yml:42).
- `OwnCalendarSync` va dentro de `runCatching` en App.kt:421 y :516; `VisualPrefs` está en App.kt:550.
- ios-shared copia core-designsystem (ios-shared/build.gradle.kts:11-17).
- El repositorio es público.
- No hay iosTest ni commonTest.

## Resumen para el dueño (en llano)

- **Primero, juntar lo que ya está hecho y dejarlo con commit**, frente a frente. Hoy 8 de los 10 están sin commit.
- **Después, tres hitos.**
  - **Hito 1, seguridad y fiabilidad:**
    - temporales sin proteger;
    - guardar sin reescribirlo todo en cada cambio;
    - que la app avise sola de los avisos fallidos;
    - que GitHub pase todas las pruebas;
    - animaciones que respetan Reducir movimiento y Bajo consumo;
    - copias de hasta 3,8 GB también a mano.
  - **Hito 2, funciones que no necesitan configurar nada:** Radar, Garantías, Vida y Memory.
  - **Hito 3:** Flow, amigo invisible sin correo, avisos del Radar, revisión de accesibilidad.
- **Una sola IPA (0.15) al final, como pediste**, salvo que prefieras una por hito (decisión 0).
- **El correo del amigo invisible va después**, cuando crees los IDs. Con Gmail el secreto no se puede mantener si tú participas.
- **Para estas Navidades:** el amigo invisible «pasar el iPhone» (con un PIN por persona, no con Face ID) puede salir antes en una IPA 0.14.1, justo después de juntar los frentes. Si se espera a la 0.15 no llega.
- **Necesito 7 decisiones** (al final). Sin ellas avanzo con la recomendada, salvo en el correo y en el modo oscuro.

---

## 1. Fase 0: juntar lo que está en marcha

**Archivos que toca cada frente** [C, `git status` y `git diff 1ab3484..commit`]:

| Frente | Worktree | Estado | Archivos compartidos con otros frentes |
|---|---|---|---|
| Arreglos 0.14 | wf_223b1cfb-649-2 | 090a3df **más 13 archivos sin commit** | App.kt, Store.kt, Reminders.kt, NotifierIos.kt, NotifierDesktop.kt, GoTo.kt, OwnAutomations.kt, OwnNodes.kt, RecordSpecs.kt, ExpenseCapture.kt, Settings.kt, SettingsMore.kt, FinanceMore.kt, BankCapture.kt, Inbox.kt, Places.kt, CountdownEdit.kt, project.yml (y AppLock.kt nuevo) |
| Cápsulas 0.14 | wf_223b1cfb-649-1 | 999ee66 | App.kt, Models.kt, HomeReview.kt, Home.kt, CountdownEdit.kt, Countdowns.kt, Tasks.kt (y HomeCapsule.kt nuevo) |
| Lava 0.14 | wf_a520ef9d-4bd-1 | 924ac3c | ninguno (Birthdays.kt, LavaCapsules.kt y LavaLamp.kt son nuevos) |
| Guía del atajo | wf_257a61ad-74d-1 | sin commit | CHANGELOG.md |
| Datos seguros y avisos fallidos | wf_66323937-4a7-1 | sin commit | Store.kt, NotifierIos.kt, AvisosFiables.kt (data y ui), LocalFiles.kt, LocalFilesIos.kt, LocalFilesDesktop.kt, BackupCard.kt, SettingsMore.kt, MainViewController.kt |
| Previsión | wf_66323937-4a7-2 | sin commit | Models.kt, Forecast.kt, Finance.kt, ExpectedCharges.kt, OwnActions.kt, OwnAutomations.kt, FinanceMore.kt, FinanzasNuevas.kt, AllThisActionsIntents.swift |
| Excel, Norma 43, huchas y Bizum | wf_66323937-4a7-3 | sin commit | App.kt, Models.kt, Finance.kt, FinanceMore.kt |
| Resumen diario | wf_66323937-4a7-4 | sin commit | Reminders.kt, Summary.kt, ui/Summary.kt (y SummaryMore.kt nuevo) |
| Ciclo menstrual | wf_878071fa-3c7-3 | sin commit | App.kt, Models.kt, RecordSpecs.kt, RecordLists.kt, RecordLogic.kt, RecordMore.kt, SettingsMore.kt |
| Nóminas y 10-T | wf_676afafd-a9f-1 | sin commit | App.kt, GoTo.kt, RecordSpecs.kt, Payslips.kt, SharedIntake.kt, DocsIos.kt, DocsDesktop.kt; ui: Work, Search, Documents, Payslip, Receipt, Received |

**Antes de unir:**
- Cada frente hace su commit, uno por funcionalidad.
- Sin `hs_err_pid*.log` ni `replay_pid*.log`.
- Ciclo y previsión escriben su nota de CHANGELOG y PROGRESS.

**Orden de unión** (de menos a más choques):
1. Arreglos 0.14, con AppLock y Face ID.
2. Lava y guía, que no chocan.
3. Cápsulas (CountdownEdit.kt después de los arreglos).
4. Datos seguros: Store.kt y NotifierIos.kt después de los arreglos; SettingsMore.kt.
5. Resumen diario: Reminders.kt.
6. Ciclo: SettingsMore.kt, RecordSpecs.kt, Models.kt.
7. Nóminas: GoTo.kt, RecordSpecs.kt, App.kt.
8. Previsión: Models.kt, OwnAutomations.kt, FinanceMore.kt.
9. Excel y huchas: Models.kt, Finance.kt, FinanceMore.kt, App.kt.

Una sola persona o agente hace la unión, en serie, y pasa `desktopTest` después de cada paso.

**[S] IPA 0.14:** si la 0.14 tiene que salir antes de la expansión, se corta después del paso 3, y los pasos 4 a 9 son la base de la expansión.

**Para dar por cerrada la fase 0:**
- `:ios-shared:desktopTest` completo en verde en Windows, con la excepción conocida de MigrationTest de Android (TESTING.md).
- `compileKotlinIosArm64` y `compileKotlinIosSimulatorArm64` compilan.
- La CI de macOS en verde.
- PROGRESS.md y CHANGELOG.md al día.
- **Reconciliar los avisos fallidos:** el resumen (SummaryMore.kt:299-318, que lee el TechLog) y `ScheduleFailures` (AvisosFallos.kt) se quedan con **una** sola fuente, `ScheduleFailures.log`.

---

## 2. Reglas del plan

- **Hitos con tres pasos:**
  1. **Andamiaje:** un agente, en serie, toca los archivos compartidos.
  2. **Lotes en paralelo:** cada lote es dueño en exclusiva de sus archivos.
  3. **Cosido:** un agente, en serie, engancha rutas y escribe CHANGELOG y PROGRESS.
- **Archivos calientes:** App.kt, Models.kt, Backup.kt, Home.kt, Settings.kt, SettingsMore.kt, Reminders.kt (el `expect` de Notifier), CHANGELOG.md, PROGRESS.md y project.yml. Solo en andamiaje o cosido, salvo que la tabla diga otra cosa.
- **Contratos:** si un lote lee una función que otro lote cambia a la vez, esa firma no cambia en ese hito.
- **Compilaciones:** **como mucho 2 Gradle a la vez** en el PC; los demás lotes esperan turno. Motivo: hubo tres JVM sin memoria [C, hs_err en 4a7-2, 4a7-3 y 4a7-4].
- **Siempre:**
  - campos nuevos de `AppData` con valor por defecto (Store.kt usa `ignoreUnknownKeys`);
  - migraciones que nunca borran;
  - `isDemo` fuera de sumas y sugerencias;
  - TechLog solo con códigos;
  - Qwen nunca calcula importes ni fechas.
- **Salud y ciclo** (lista única de `Sensitive.kt`) fuera del Radar, de Memory, de Flow y de los avisos **del Radar y de Flow**. Los avisos propios del ciclo siguen con su texto neutro.
- **Un lote está terminado cuando:**
  - pasan sus pruebas nuevas y `desktopTest` completo;
  - compila para iPhone;
  - entrega su nota de cambios;
  - en cada hito: **auditoría de seguridad** de los datos nuevos (qué se guarda, dónde, si sale en avisos, en el TechLog o en las copias).
- **No se toca `core-common`** (NodeTree.kt es de Android): los cambios de estado de los nodos van en OwnNodes.kt. En `core-designsystem`, lo mínimo y comprobando que Android compila.
- **Repositorio público:** facturas, nóminas y capturas de prueba siempre **inventadas**.

---

## 3. Hito 1: «Seguro y fiable»

### Andamiaje 1 (en serie, unas 2 h)
- **Models.kt:** `dataFixesBuild: Int = 0`, para que los arreglos de datos viejos se hagan una sola vez.
- **Reminders.kt:262:** `expect fun pendingIds(onResult: (List<String>?) -> Unit)` en `Notifier`, con su versión de escritorio vacía (NotifierDesktop.kt) y la de iPhone mínima, que reutiliza NotifierIos.kt:126-136.
- **DatosSeguros.kt:** `SharedTemp.legacyNames`, lista vacía que rellena S1 desde otro archivo (ver S1).
- **NotifierIos.kt:** sacar `share()` a `iosMain/ShareSheetIos.kt`, para que S1 y S3 no compartan archivo.

### Lotes (6 en paralelo, con turno de compilación)

| Lote | Archivos de los que es dueño | Archivos nuevos |
|---|---|---|
| **S1 Temporales** | iosMain: QrIos.kt, ContactsIos.kt, DeviceIos.kt, PhotoLibraryIos.kt, DocsExtrasIos.kt, ShareSheetIos.kt; ui/DatosSeguros.kt | data/TempNames.kt, desktopTest/TemporalesTest.kt |
| **S2 Guardado agrupado** | data/Store.kt, data/DatosSeguros.kt (`DataVersion`, `DailyCopies`), ui/IptvReview.kt, data/OwnActions.kt (solo el `flush` final), data/NotificationActions.kt | data/SaveQueue.kt, desktopTest/GuardadoAgrupadoTest.kt |
| **S3 Avisos y autodiagnóstico** | data/SummaryMore.kt, data/AvisosFallos.kt, data/AvisosFiables.kt, ui/AvisosFiables.kt, data/OwnCalendar.kt (solo `OwnCalendarSync`), iosMain/NotifierIos.kt | data/SelfCheck.kt, desktopTest/AutodiagnosticoTest.kt |
| **S4 CI** | .github/workflows/ios.yml, iosApp/AllThisUITests/AllThisUITests.swift | .github/workflows/ios-tests.yml, ios-shared/src/iosTest/… |
| **S5 Movimiento y accesibilidad** | data/Haptics.kt, iosMain/HapticsIos.kt; core-designsystem: component/Inputs.kt y component/Cards.kt; ui/TabBar.kt | data/SystemSignals.kt (expect), iosMain/SystemSignalsIos.kt, desktopMain/SystemSignalsDesktop.kt, desktopTest/AccesibilidadSistemaTest.kt |
| **S6 Copias** | data/Backup.kt (excepción a la regla de calientes), data/BackupStream.kt, ui/BackupCard.kt | desktopTest/CopiaManualGrandeTest.kt |

**S1 Temporales** (encargo, punto 8)
- **Qué hace:**
  - Todo archivo para compartir se escribe con `NSDataWritingFileProtectionComplete` en `tmp/compartir-<uuid>/`, que ya reconoce `SharedTemp` (DatosSeguros.kt:313-323), y se borra al cerrar la hoja de compartir.
  - Son estos sitios [C]: QrIos.kt:109, ContactsIos.kt:71, DeviceIos.kt:361 y :392, PhotoLibraryIos.kt:256, DocsExtrasIos.kt:173 (este se borra enseguida, pero se protege igual) y el `share()` que pasa a ShareSheetIos.kt.
  - `TempNames` lista los nombres antiguos para limpiar lo que ya quedó: `contacto-foto.jpg`, `foto-sin-ubicacion.jpg`, `captura-*.jpg` y `captura-nueva-*.jpg`.
  - Diagnóstico › Tus datos enseña «Temporales: N».
- **Pruebas:**
  - en desktopTest: se reconocen los nombres antiguos y no se toca nada fuera de tmp;
  - en el iPhone: compartir un QR, una foto sin ubicación y una captura, cerrar la hoja y ver «Temporales: 0».
- **iOS:** igual en A y B. **Configuración externa:** ninguna.

**S2 Guardado agrupado** (encargo, punto 8; hoja 0.15, puntos 1 y 2)
- **Hoy:** `Store.update` serializa y escribe todo en el hilo de la pantalla en cada cambio [C, Store.kt:91-102].
- **Qué hace:**
  - El estado cambia al momento.
  - El guardado espera unos 400 ms y se hace fuera del hilo de la pantalla, sobre una foto del estado que no cambia.
  - Se mantienen el sello de versión y la copia diaria de cada guardado (Store.kt:152-153 del worktree 4a7-1).
  - **`flush()` al momento** en estos casos:
    - al pasar a segundo plano (lo engancha el cosido);
    - antes de copiar y de restaurar (lo engancha el cosido en Backup.kt y AutoBackup.kt);
    - en `retryIfUnreadable`;
    - **al final de `OwnActions.runFromShortcut`**, que usan las App Intents dentro del mismo proceso (AllThisActionsIntents.swift:13-18);
    - en las acciones de los avisos (NotificationActions.kt);
    - en la recogida del buzón de gastos;
    - en la tarea de segundo plano (el cosido, en InicioIos.kt).
  - IPTV hace un solo `update` por revisión (IptvReview.kt:107 y :111).
  - `migrate` solo se ejecuta si `dataFixesBuild` es menor que la compilación (Store.kt:93 del worktree).
  - TechLog apunta `arranque.ms.<n>`.
- **No entra:** partir AppData en varios archivos, ni sacar IPTV a un archivo aparte; eso solo si las medidas lo piden.
- **Pruebas:**
  - 100 cambios en 300 ms dan 1 escritura;
  - `flush` escribe lo pendiente y releer da el mismo estado;
  - con `savingBlocked` no escribe;
  - `DataVersion.stamp`, la copia diaria y las pruebas de DatosSegurosTest siguen en verde;
  - una revisión IPTV de 200 canales escribe una vez;
  - una acción de Atajos simulada deja el archivo escrito al volver.
- **En el iPhone:**
  - repetir el punto 7 del informe 0.13;
  - forzar el cierre justo después de un cambio: como mucho se pierden 0,4 s;
  - (B) ejecutar «Apuntar gasto» con la app cerrada y abrirla: el gasto está.
- **iOS:**
  - Con el iPhone bloqueado no se puede escribir: la cola espera al desbloqueo.
  - iOS puede matar la app suspendida sin avisar; por eso el guardado se fuerza al salir y al terminar cada acción.

**S3 Avisos y autodiagnóstico** (encargo, punto 8; hoja 0.15, punto 5)
- **Parte de lo que ya hay** [C]: `ScheduleFailures.classify` (PERMISSION, REJECTED, NONE_KEPT, MISSING, con margen) y `generation` en el frente 4a7-1. No se repite.
- **Qué añade:**
  - `SelfCheck.run()` al abrir la app y con «Revisar ahora»:
    - compara los **identificadores** planeados con `pendingIds()`;
    - mira los permisos (Avisos, Recordatorios, Calendario, Fotos, Ubicación) con `Permissions.snapshot`;
    - el espacio libre;
    - AlarmKit sin confirmar;
    - si la sesión anterior se cerró de golpe (marca de arranque sin cierre limpio);
    - si el modelo local está entero.
  - Lo que LiveContainer no permite sale como «no aplica».
  - `OwnCalendarSync` apunta sus fallos con `ScheduleFailures.record` (hoy se pierden en App.kt:421 y :516).
  - `SummaryProblems` lee `ScheduleFailures.log` y `SelfCheck`.
- **Pruebas:**
  - 10 identificadores planeados y 8 pendientes dan 2 que faltan, con su nombre;
  - un permiso retirado se dice como «permiso», no como fallo;
  - en el modo A, sin la comprobación hecha en el iPhone, sale «no aplica»;
  - el resumen no lleva el texto de los avisos.
  - En el iPhone: quitar el permiso de avisos y abrir la app; sale en el resumen y en Ajustes.
- **iOS:** iOS no avisa de un aviso que no llega; solo se puede comparar lo programado con lo pendiente. En el modo A solo se comprueba al abrir. [S] Hay que probar si «Fix Local Notification» cambia los identificadores.

**S4 CI** (encargo, punto 9; hoja 0.15, punto 8)
- **Trabajo en ubuntu**, gratis porque el repositorio es público:
  - `./gradlew -Pallthis.iosOnly=true :ios-shared:desktopTest` completo, con 45 min de límite y el informe como artefacto;
  - las pruebas inestables (`DeviceToolsTest.flujoDePantalla`) se repiten una vez.
- **En macOS:**
  - crear `iosTest` con pruebas reales de lo nativo: Llavero, protección de archivos, temporales y `pendingIds`, y entonces `iosSimulatorArm64Test`;
  - **una** prueba de humo XCUITest: la app abre y aparece la pantalla de bloqueo;
  - Face ID por `simctl notifyutil` desde el guion [S, frágil];
  - el control de letra grande va en desktopTest (S5).
- **IPA de prueba rápida** a mano (`workflow_dispatch`, enlace Debug) [S, hay que medir cuánto ahorra frente a los ~55 min del enlace Release, commit fd735c2].
- **Política:** con pruebas en rojo no se publica la IPA ni se da nada por hecho (AGENTS.md). Como mucho, un artefacto de diagnóstico marcado «NO INSTALAR».
- **Prueba de la propia CI:** un fallo provocado a propósito en una rama de prueba la pone en rojo.

**S5 Movimiento, batería y accesibilidad de los componentes** (encargo, punto 7; hoja 0.15, punto 3)
- **Qué hace:**
  - `SystemSignalsIos` lee `UIAccessibilityIsReduceMotionEnabled` y `NSProcessInfo.isLowPowerModeEnabled`, con sus avisos de cambio.
  - El cosido calcula `animationsEnabled = interruptor && !reducirMovimiento && !bajoConsumo` en App.kt:550.
  - **No hay que tocar** LiquidPill, Capsules, Celebration ni la lava: ya obedecen `LocalVisualPrefs` [C].
  - `PrimaryButton` pasa de `height(54.dp)` a `heightIn(min = 54.dp)` (Inputs.kt:120).
  - La barra inferior usa altura mínima en lugar de `height(66.dp)` y la etiqueta puede ocupar 2 líneas (TabBar.kt:65 y :91).
  - `pressable` lleva `Role.Button` (Cards.kt:63-73).
  - Hápticos WARNING en errores y borrados.
- **Ojo:** core-designsystem lo comparte Android. Hay que comprobar que la app de Android compila.
- **Pruebas:**
  - `animationsEnabled` es false con Reducir movimiento o con Bajo consumo;
  - pruebas de pantalla en escritorio con `fontScale = 2` y `hasVisualOverflow == false` en el botón y la barra.
  - En el iPhone: Reducir movimiento y Bajo consumo dejan las cápsulas quietas.
- **iOS:** API públicas y sin permisos [S, en LiveContainer]. La accesibilidad de Compose en iOS es todavía joven (https://kotlinlang.org/docs/multiplatform/compose-ios-accessibility.html).

**S6 Copias** (hoja 0.15, punto 4; informe 0.13, «Qué falta», punto 9)
- «Exportar copia cifrada» a mano usa la copia por trozos (BackupStream.kt) y deja de tener el tope de 150 MB (Backup.kt:82).
- El cifrado de Apple (CryptoKit) necesita un puente en Swift y va con la decisión 4.
- **Pruebas:** una copia manual de más de 150 MB en escritorio, que se restaura completa.

**S7 (opcional) Caducidad de la firma** (hoja 0.15, punto 7)
- En el modo B, leer la fecha de caducidad de `embedded.mobileprovision` [S]. En el modo A, «no aplica» hasta comprobar si se puede leer.
- Avisos a 48 h y 12 h con el enganche del cosido.
- Archivos: data/SignExpiry.kt e iosMain/SignExpiryIos.kt.

**Cosido 1** (en serie):
- App.kt:
  - `flush()` al pasar a segundo plano (App.kt:409-423);
  - `animationsEnabled` con SystemSignals (App.kt:550);
  - `liveRegion` y `heading()` en el aviso rojo de error de datos.
- Backup.kt y AutoBackup.kt: `flush()` antes de copiar y de restaurar. InicioIos.kt: `flush()` en la tarea de segundo plano.
- Settings.kt: el texto de «Animaciones» explica que también sigue a iOS.
- Avisos de S7, si se hizo.
- CHANGELOG.md y PROGRESS.md.

---

## 4. Hito 2: lo que no necesita configuración externa

### Andamiaje 2 (en serie)
- **Models.kt**, con valores por defecto: `radarMemory: Map<String, RadarMemo>` y `lifeScenarios: List<LifeScenario>`.
- **Modelos mínimos:** data/RadarModel.kt y data/LifeModel.kt.
- **data/Sensitive.kt:** junta `notSearchable` (Assistant.kt:130) y `DailySummary.sensitive` (Summary.kt:34); Summary.kt y Assistant.kt pasan a usarla.
- **Si el amigo invisible no salió en la 0.14.1:** sus campos, más el hueco para la clave en Backup.kt/VaultBackup.kt (ver hito 3).

### Contratos del hito 2 (firmas que no cambian)
- `InventoryMore.warrantyEnd`, `Warranties.list`, `Forecast.build`, `SummaryLevel` y `SummaryProblems`.
- `SummaryApple.read`: el Radar lo lee y nadie lo cambia.
- `DataSearch.search`: solo lo cambia Memory.

| Lote | Archivos de los que es dueño | Archivos nuevos |
|---|---|---|
| **R Radar v1** | data/HomeReview.kt, data/Summary.kt, data/SummaryMore.kt, ui/Summary.kt | data/Radar.kt, data/RadarSources.kt, data/CalendarConflicts.kt, ui/Radar.kt, pruebas |
| **G Garantías v1** | data/RecordMore.kt, RecordSpecs.kt, RecordLists.kt, RecordLogic.kt, StoreMore.kt, ShoppingReview.kt, CaptureStore.kt, OwnCalendar.kt, WeekReview.kt; ui/ShoppingReview.kt, ui/FinanceMore.kt | data/Warranty.kt, data/WarrantyReader.kt, data/WarrantyClaim.kt, ui/Warranty.kt, pruebas |
| **V Vida** | data/Forecast.kt, data/WorkReview.kt (solo `nextExtraPays`) | data/Life.kt, ui/Life.kt, ui/ScenarioChart.kt, pruebas |
| **M Memory fase 1** | data/Assistant.kt, data/LlmPrompts.kt, ui/Search.kt, ui/Assistant.kt | data/MemoryIndex.kt, MemoryIntent.kt, MemoryQueries.kt, MemoryLexicon.kt, ui/MemoryAnswer.kt, pruebas |

En este hito nadie toca Reminders.kt ni NotifierIos.kt. Los avisos de garantía viven en RecordLogic.kt:340-343, que es de G.

**R Radar v1** (encargo, punto 1)
- **Base:** `HomeLogic.attention` (HomeReview.kt:102-121) pasa a ser una fuente más del Radar.
- **Adaptadores sin repetir detectores** [C]:
  - `ExpectedCharges`, `Forecast` y `newNotices`;
  - `SpendAnomaly`, `SpendCuts` (ahorro), `SubMath` y `SubDetect`;
  - `DocExpiry`, `GarageCalc`, `Insurance`, `Warranties.list`;
  - Countdowns y Family;
  - `TaskPatterns`, tareas vencidas y `ErrandCalc`;
  - `WorkMore.payslipMismatch` y el auditor de nóminas;
  - `SummaryProblems` y `SelfCheck`.
- **Qué es nuevo:**
  - `RadarItem` con clave estable, la puntuación, y la agrupación por cosa sin duplicados (el seguro del coche sale en GarageCalc y en Insurance).
  - Lee también las 5 listas de descartes que ya existen, sin migrarlas.
  - «Ahora no» (7 días, o antes si hay un dato nuevo) y «No volver a sugerir».
  - Acciones de un toque que ya existen; nunca crea movimientos ni envía nada.
- **Conflictos de calendario** (no hay nada parecido [C]):
  - citas propias que se solapan;
  - eventos de Apple frente a los de AllThis, leídos con `SummaryApple.read` porque la lectura de Apple es asíncrona y el Radar puro necesita una foto fija;
  - **sin el calendario «AllThis»** que crea `OwnCalendarSync`;
  - una cita en día de turno.
- **En el resumen:** no hay apartado aparte. El Radar **ordena** los apartados que ya existen y quita repetidos; la pantalla bloqueada lleva texto genérico (`NodeLock.hiddenBody`).
- **Pruebas:**
  - cada adaptador da lo mismo que su detector;
  - el seguro del coche sale una sola vez;
  - «Ahora no» funciona como se ha dicho;
  - las copias antiguas sin `radarMemory` abren;
  - nada de salud;
  - con Finanzas bloqueada no hay importes;
  - el orden es estable;
  - conflictos: un solape de 1 min sí; citas seguidas no; la copia en el calendario «AllThis» no.
- **iOS:**
  - Modo A: solo con la app abierta; el resumen va programado 7 días por adelantado con texto genérico, y que llegue depende de «Fix Local Notification» [S].
  - Modo B: BGAppRefresh sin hora fija y sin leer con el iPhone bloqueado.
- **Pasa al hito 3 (Radar v2):** sus propios avisos.

**G Garantías v1** (encargo, punto 4) — **amplía**, no rehace
- **Ya existe** [C]: ver la tabla de A2.
- **Qué es nuevo:**
  - Claves nuevas en `Rec.extra`: estado nuevo o de segunda mano, entrega, garantía legal y comercial por separado, contacto del comercio. Las reparaciones van en `Rec.entries`.
  - Documentos enlazados en `extra`, **no** con `DocItem.recId`, porque eso apaga los avisos (Reminders.kt:187-192).
  - `Warranty.legalMonths`, marcado «orientativo»: 36, 24 o 12 meses según fecha y estado (https://administracion.gob.es/tu-espacio-europeo/derechos-obligaciones/ciudadanos/consumidores/compraventa/garantias).
  - En el inventario, la garantía cuenta desde la entrega, como ya hacen los pedidos.
  - `recToFinance` busca antes una coincidencia con el criterio de `Orders.matchingMovement`: si hay una sola fiable la enlaza; si hay varias o ninguna, pregunta.
  - Tique → inventario. Pedido recibido → «Pasar al inventario».
  - `WarrantyReader`, solo como propuesta revisable.
  - Garantías del inventario en el calendario y en la semana.
  - Aviso **el mismo día**; el de 30 días ya existe.
  - Reclamación en PDF, más las facturas con `shareMany`. El precio se tapa si Finanzas está protegida. **Nunca se envía.**
- **Pruebas:** como el plan original, más que el aviso de 30 días **no se duplique**.
- **iOS:** Vision, PDF y compartir funcionan igual en A y B. Los números de serie de otros aparatos no se pueden leer.

**V Vida** (encargo, punto 5)
- Sin cambios respecto al plan: `LifeSim.run` es una función pura, con 3 escenarios, horizontes de 1 a 60 meses, hipótesis a la vista, `ScenarioChart` con descripción para VoiceOver y el banner «Simulación: no cambia tus datos».
- **Pruebas:**
  - AppData idéntico antes y después;
  - `isDemo` fuera;
  - optimista ≥ realista ≥ pesimista;
  - la amortización da lo mismo que `LoanMath.simulate`;
  - sin pérdida de céntimos;
  - colores comprobados en los 7 temas de AppThemes.kt, incluidos Amatista y Neón.
- **iOS:** solo Kotlin común.

**M Memory fase 1** (encargo, punto 3)
- Sin cambios en la base: `DataSearch`, `askSources`, VoiceSearch, `visible` y `Classify`.
- **Arreglos:**
  - `isDemo` fuera de `DataSearch.items`;
  - Qwen nunca suma;
  - 3 pasadas completas por tecla (Search.kt:137-140);
  - `remember` en `askSources`.
- **Qué es nuevo:**
  - `MemoryIndex` **incremental** por colección: solo se rehace la colección cuya lista cambió de referencia. Vive solo en memoria y se construye sobre `visible`, así que respeta los bloqueos y lo borrado desaparece solo.
  - Indexa también el **texto OCR** de los documentos.
  - `MemoryIntent` y `MemoryQueries`, con la cifra, las filas que la justifican y «lo que no he contado».
  - Micrófono y sinónimos.
  - Si no entiende la pregunta, vuelve a la búsqueda normal.
- **Pruebas:** como el plan original, más que un documento se encuentra por su OCR.
- **iOS:** NLEmbedding pasa al hito 3 como experimento [S] (https://developer.apple.com/documentation/naturallanguage/nlembedding).

**Cosido 2:**
- Rutas `Screen.Radar` y `Screen.Life`; «Vida» en Finanzas.
- Tarjeta del Radar en lugar de la campana (decisión 2).
- «Simular en Vida» en `LoanExtras`.
- CHANGELOG.md y PROGRESS.md.

---

## 5. Hito 3: «Automatizar y regalar»

### Andamiaje 3
- **Models.kt:** `flows`, `flowRuns` y, si no salió en la 0.14.1, el amigo invisible:
  - grupos y participantes con id permanente, foto opcional y PIN con hash;
  - eventos con fechas, presupuesto mínimo y máximo, mensaje y temática;
  - exclusiones;
  - arcos usados y sobres cifrados.
- **Backup.kt:**
  - `flowRuns` en `never`;
  - la clave del amigo invisible **solo** en la copia cifrada y nunca en «Exportar sin cifrar».
- **Reminders.kt:** gancho de fuentes (`extraSources`) y filtro `covered`.
- **NotifierIos.kt:** `threadIdentifier`, `relevanceScore` e `interruptionLevel`.

| Lote | Archivos de los que es dueño | Archivos nuevos |
|---|---|---|
| **F Flow fase 1** | data/Store.kt (cola de eventos **después** de `update`), data/OwnActions.kt, data/ReminderInbox.kt, data/IncomingLinks.kt, data/OwnNodes.kt (sustituye «auto.rules» sin tocar NodeTree.kt:293) | data/Flow.kt, FlowEngine.kt, FlowTemplates.kt, FlowReminders.kt, ui/Flow.kt, ui/FlowEditor.kt, pruebas |
| **R2 Radar v2** | data/AvisosFiables.kt, data/Radar.kt, data/RadarSources.kt | data/RadarReminders.kt, pruebas |
| **A Amigo invisible sin correo** (si no salió en la 0.14.1) | data/CyberLab.kt (azar inyectable), data/NodeLock.kt, data/SecretStore.kt, iosMain/ContactsIos.kt, data/VaultBackup.kt | data/GiftDraw.kt, GiftCycle.kt, GiftSecret.kt, GiftExchange.kt, ui/GiftExchange.kt, ui/GiftDraw.kt, pruebas |
| **M2 Memory: significado** | ui/Search.kt, data/MemoryIndex.kt | SemanticIos (expect/actual), pruebas |

**F Flow fase 1** (encargo, punto 2)
- **Reutiliza:** `OwnActions.parse` y `apply`, `OwnUndo` (OwnActions.kt:28 y :505-536), `AppTrigger` (ReminderInbox.kt:475-477), `PlannedReminder` y los avisos por lugar.
- **Motor:**
  - los eventos se encolan dentro de `update` y se procesan **después**, en un solo `update` por lote de reglas;
  - profundidad máxima 3, nunca se dispara por un evento propio;
  - idempotencia con `ruleId+eventId`;
  - tope de 10 acciones por evento;
  - ciclos detectados al guardar.
- Editor CUANDO, SI y ENTONCES con «Probar» en seco, 5 plantillas, historial y «Deshacer».
- **Hora y lugar con código, también en el modo A** [S]: receta de Atajos («Hora del día», «Llegar/Salir») con «Abrir URL `allthis://flujo/<id>`», a través del Launch URL de LiveContainer. Abre la app, que pide confirmar. Hay que comprobar «Ejecutar inmediatamente» en iOS 27.
- **iOS (lo real):**
  - Un aviso a una hora o al llegar a un lugar llega con la app cerrada, pero no ejecuta código (https://developer.apple.com/forums/thread/777251).
  - Los eventos internos solo existen con AllThis en marcha.
  - Sin ubicación «Siempre».

**R2 Radar v2:**
- Como mucho 1 aviso urgente al día, con un hueco reservado en `ReminderQuota`.
- `covered` quita el aviso suelto equivalente: garantía, etapas del garaje, «Mañana se cargará».
- Los avisos urgentes pueden no saltar la concentración con SideStore gratis.

**A Amigo invisible, núcleo** (encargo, punto 6)
- **Algoritmo** (ver A5):
  - factor-k máximo por flujo;
  - en cada edición se mantiene «lo que queda contiene un factor-r»;
  - sorteo uniforme exacto con permanentes de Ryser hasta 16 personas, y búsqueda con poda por encima;
  - las explicaciones de imposibilidad salen de Hall (una edición) y del factor máximo (duración del ciclo);
  - altas y bajas recalculan o empiezan ciclo, y se dice;
  - evitar repetir el último año y el intercambio mutuo A↔B son preferencias.
- **Secreto:**
  - las asignaciones se guardan cifradas (`VaultCrypto` con AAD `amigo:<evento>:<edición>`, Vault.kt:55-68), con clave propia en `SecretStore`;
  - **«pasar el iPhone» con un PIN por participante**;
  - «Romper el secreto» con Face ID del organizador, anotado con fecha;
  - nada en avisos (texto neutro), en el buscador, en Memory ni en el TechLog.
- **En el Radar y el calendario solo datos del evento:** «Entrega del amigo invisible en 5 días», presupuesto. Nunca quién regala a quién.
- **Extras:** lista de deseos (Regalos de Familia), ideas, cuenta atrás, plantillas y gasto opcional en Finanzas.
- **Pruebas:**
  - miles de ciclos con n de 2 a 15 y exclusiones al azar: siempre una permutación, nadie se regala a sí mismo, se respetan las exclusiones, no se repite dentro del ciclo y dura exactamente K;
  - uniformidad en la primera edición (9 y 44 desarreglos) **y a mitad de ciclo**;
  - altas y bajas;
  - una clave equivocada da un error claro sin borrar nada.
- **iOS:** igual en A y B. El Llavero va por contenedor: al pasar de A a B, la clave se recupera de la copia cifrada. Límites del secreto explicados: el organizador puede mirar (queda anotado) y el anonimato baja cada año.

**M2:** NLEmbedding detrás de un interruptor, solo para sinónimos y orden [S], nunca para cifras.

**Cosido 3:**
- Rutas, entrada en Familia y Ajustes › Automatizaciones.
- CHANGELOG.md y PROGRESS.md.
- Después, una **ola sola de accesibilidad** pantalla por pantalla: alturas fijas, `heading()` en `ScreenTopBar` y en los títulos, descripciones en los iconos [S, el recuento de 163 alturas no está verificado].

**Cierre de la IPA 0.15** (o de cada IPA, según la decisión 0):
- `desktopTest` en Windows y en Linux.
- `iosTest` y la CI de macOS.
- Simulador antes de la IPA.
- **Ronda en el iPhone, A y B:**
  - temporales a 0;
  - cerrar a la fuerza tras escribir;
  - acción de Atajos con la app cerrada (B);
  - quitar el permiso de avisos;
  - Reducir movimiento y Bajo consumo;
  - letra AX3;
  - VoiceOver;
  - tarjeta del Radar y resumen;
  - garantía desde una factura;
  - Vida con un préstamo real;
  - 3 preguntas de Memory;
  - una regla de Flow por enlace;
  - un sorteo con «pasar el iPhone».
- Informe con resultados reales, auditoría de seguridad, límites de iOS e instrucciones.

---

## 6. Después (cuando haya configuración tuya o se apruebe el modo B)

| Lote | Qué hace | Lo que necesita de ti |
|---|---|---|
| **Correo del amigo invisible** | Microsoft Graph `sendMail` con `saveToSentItems:false` (recomendado) y/o Gmail API, **solo si el organizador no participa o sin secreto**. OAuth PKCE como en DriveSync. Cola con estados pendiente, enviado, dudoso o error; «dudoso» nunca se reintenta solo. Pruebas con transporte simulado, nunca correos reales. **MFMail solo si lo autorizas**: es envío a mano y el encargo excluye mailto. | Decisión 1 y los IDs |
| **Probar OAuth con Drive** | Primero Drive (CLIENT_ID vacío, GoogleDrive.kt:46), para probar ASWebAuthenticationSession en LiveContainer [S] | ID de cliente de Google |
| **Flow fase 2 (modo B)** | App Intent «Ejecutar automatización de AllThis» con AppEntity, **sin quitar ninguna de las 10 frases**. Categoría de aviso `allthis.flow` con el botón «Hacer» | Nada más que aprobarlo |
| **Cifrado propio** | Puente Swift a CryptoKit (AES-GCM) para el archivo principal, las copias diarias y las copias; migración no destructiva | Decisión 4 |
| **Memory fase 3** | App Intent «Preguntar a AllThis» en modo B, con el iPhone desbloqueado | Que lo apruebes |

**Fuera de este plan, salvo que lo pidas:** ubicación «Siempre» (https://developer.apple.com/forums/thread/826964, informe no oficial), MLX, Spotlight y Share Extension.

---

## 7. Configuraciones externas que tienes que hacer tú

| Para qué | Qué hacer | Notas |
|---|---|---|
| Gmail y Drive | Google Cloud, proyecto `allthis-516813`: ID de cliente OAuth de **tipo iOS** con el paquete `com.allthis.ios` (project.yml:91); ámbitos `drive.appdata` y `gmail.send`; tu cuenta como usuario de prueba | El ID no es secreto. `gmail.send` es sensible, no restringido (https://developers.google.com/workspace/gmail/api/auth/scopes). En «Pruebas» hay que reautorizar cada 7 días (https://support.google.com/cloud/answer/15549945). Para vender hay que verificar la app con dominio propio, que cuesta dinero [S] (https://support.google.com/cloud/answer/13464321). **Cada correo queda en tus Enviados.** SideStore cambia el ID del paquete al firmar [S] |
| Microsoft | Inquilino de Entra con la **cuenta gratuita de Azure** (pide tarjeta [S]). Registrar la app para cuentas personales de Microsoft, cliente público, `Mail.Send` y `offline_access`, redirección `allthis-ms://auth` | El Microsoft 365 Developer Program **no es gratis**: exige Visual Studio Professional o Enterprise (fuente 3). Hace falta inquilino (https://learn.microsoft.com/en-us/entra/identity-platform/reference-breaking-changes). `saveToSentItems`: https://learn.microsoft.com/en-us/graph/api/user-sendmail?view=graph-rest-1.0 |
| LiveContainer | 3.8.15 o posterior; «Fix Local Notification» encendido | Informe 0.13, puntos 2 y 4 |
| Documentos reales | Solo en privado, nunca en el repositorio público | |

---

## 8. Decisiones del dueño (7)

0. **Entrega.**
   - El encargo dice «la próxima IPA». Recomiendo **una sola IPA 0.15** al terminar el hito 3, con el correo aparte.
   - Alternativa: una IPA por hito, para probar antes la seguridad.
   - Para Navidad: ¿IPA **0.14.1** solo con el amigo invisible «pasar el iPhone», justo después de la fase 0?
1. **Correo.**
   - Recomiendo Microsoft Graph, que no deja copia en Enviados.
   - Gmail solo si no participas o sin secreto.
   - ¿Autorizas MFMail como último recurso, aunque sea envío a mano?
2. **Radar.**
   - En el hito 2, ningún aviso aparte: solo ordena el resumen y la tarjeta. En el hito 3, como mucho 1 aviso urgente al día.
   - ¿La tarjeta sustituye a la campana?
3. **Flow.**
   - Tus reglas se ejecutan solas con la app abierta; por enlace piden confirmar.
   - Nunca envían nada, solo preparan el borrador. Las reglas atrasadas se proponen, no se ejecutan.
4. **Protección.**
   - Mantener NSFileProtectionComplete.
   - ¿Cifrado propio con CryptoKit (puente en Swift)? Recomiendo sí, cuando el guardado agrupado lleve una versión estable. En el App Store habría que declararlo.
5. **Valores por defecto de Vida y Garantías.** Los del plan original: inflación 2,5 %, percentiles 25 y 75 del historial, neto con la proporción de tu última nómina; enlace automático con el gasto solo si hay una coincidencia única.
6. **Modo oscuro.** ¿Añado «seguir el modo del sistema» que cambie entre un tema claro y uno oscuro **ya aprobados** (Amatista o Neón)? Sin tu visto bueno no se toca.

**Decido yo, salvo que digas otra cosa:**
- Memory dentro de «Preguntar», sin Spotlight ni MLX.
- Vida dentro de Finanzas.
- Garantías amplía el inventario.
- Exclusiones de pareja en los dos sentidos.
- **Con pruebas en rojo no se publica la IPA.**

---

## 9. Riesgos y dependencias

- **La fase 0 es el cuello de botella:** App.kt en 5 frentes, Models.kt en 4 y SettingsMore.kt en 3, con 8 worktrees sin commit.
- **Memoria del PC:** más de 2 Gradle a la vez ya tumbó la JVM tres veces.
- **Guardado agrupado:** hay que hacer `flush` en todos los puntos de entrada fuera de la pantalla, o se pierden datos de las acciones de Atajos.
- **Radar** depende del resumen diario, del autodiagnóstico y del auditor de nóminas.
- **Flow** depende del guardado agrupado.
- **Amigo invisible:** pasado n ≈ 16 el sorteo ya no es exactamente uniforme; el secreto tiene límites que hay que explicar.
- **Correo:** OAuth nunca se ha probado en el iPhone. Gmail rompe el secreto si participas. Microsoft pide tarjeta.
- **Sin probar en el iPhone:** identificadores de los avisos con «Fix Local Notification», Face ID en la CI, NLEmbedding en español, Siri con SideStore, el resumen diario, y la caducidad de la firma en el modo A.
- **Estimaciones** [S, días de agente]:
  - fase 0: 1-2;
  - hito 1: 3-4;
  - hito 2: 8-10;
  - hito 3: 10-12;
  - correo y modo B: 6-8, cuando estén los IDs.

---

**Fuentes web consultadas el 11-dic-2026:**
1. Límite de 10 App Shortcuts por app, solo para `AppShortcutsProvider`: https://developer.apple.com/forums/thread/787555 · https://developer.apple.com/documentation/appintents/app-shortcuts
2. Los intents fuera del proveedor siguen saliendo como acciones en Atajos: https://developer.apple.com/design/human-interface-guidelines/app-shortcuts
3. El sandbox del Microsoft 365 Developer Program exige Visual Studio Professional o Enterprise: https://learn.microsoft.com/en-us/office/developer-program/join-with-visual-studio · https://learn.microsoft.com/office/developer-program/microsoft-365-developer-program
4. El resto de URL son las que ya citaba el plan, que no he vuelto a abrir.

**Archivos clave revisados** (rutas absolutas):
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\Store.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\ShoppingReview.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\HomeReview.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\OwnCalendar.kt
- D:\allthis-android\ios-shared\src\iosMain\kotlin\com\allthis\ios\NotifierIos.kt
- D:\allthis-android\core-designsystem\src\main\kotlin\com\allthis\core\designsystem\capsule\Capsules.kt
- D:\allthis-android\iosApp\AllThis\AllThisActionsIntents.swift
- D:\allthis-android\iosApp\AllThis\ExpenseIntent.swift
- D:\allthis-android\.claude\worktrees\wf_66323937-4a7-1\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\AvisosFallos.kt
- D:\allthis-android\.claude\worktrees\wf_66323937-4a7-4\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\SummaryMore.kt