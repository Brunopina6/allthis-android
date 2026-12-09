# Plan para que el iPhone haga lo mismo que AllThis en Android

Plan de solo lectura: no se ha tocado ningún archivo del repo. Para la versión de iPhone se ha leído la rama `ios`. Lo que se afirma sobre iOS, Atajos y LiveContainer (LC) va con su fuente. Nada de esto se ha probado todavía en el iPhone 13 Pro Max.

---

## 1. Resumen

**Lo que sí se puede conseguir**

- **Que el gasto aparezca solo al pagar.** Cada pago con Apple Pay pone en marcha una automatización de Atajos («Transacción», que en iOS 26 pasó a llamarse «Wallet»). Esa automatización deja el gasto en una lista de Recordatorios y enseña al momento «Gasto anotado: 4,80 € · Mercadona». Cuando abres AllThis, lo recoge, lo clasifica, quita duplicados y comprueba el presupuesto, sin pedirte confirmación. Es lo mismo que hacen WalletPal o Tripsy, pero sin App Intents, porque LC no los registra ([guía de Apple](https://support.apple.com/es-es/guide/shortcuts/apd65c67538a/ios), [WalletPal](https://walletpalapp.github.io/apple-pay-expense-tracker-shortcuts.html), [LC #1567](https://github.com/LiveContainer/LiveContainer/issues/1567)).
- **Avisos del banco (iOS 27).** El activador «Notificación» de Atajos lee el aviso de la app del banco ([Apple](https://support.apple.com/en-us/149045), [MacStories](https://www.macstories.net/stories/ios-and-ipados-27-review/13/)). Funcionará como **extra sin garantías**: en iOS 27.0.1 se ha informado de que salta 7 de cada 10 veces, y 0 de 20 con un banco ([foro de Apple](https://developer.apple.com/forums/thread/852334)).
- **Aparcamiento y trayectos «solos»** con el mismo sistema: CarPlay o Bluetooth → Atajos → lista de Recordatorios «AllThis · Coche» → AllThis lo recoge al abrirse.
- **Alarmas de verdad**, que suenan en silencio y a pantalla completa, con AlarmKit. Requiere LC nightly del 22-ago-2026 o posterior ([LC #1528](https://github.com/LiveContainer/LiveContainer/issues/1528), [commit 1a87ea9](https://github.com/LiveContainer/LiveContainer/commit/1a87ea9)).
- **Que no se pierdan tomas ni rutinas** aunque no abras la app: se usan avisos que se repiten.
- **Copia automática** al abrir la app, guardada en una carpeta que eliges una vez, sin el tope de 150 MB. **Google Drive** en cuanto exista el ID de cliente de iOS.
- **Recibir desde otras apps** (enlaces y archivos) con la hoja de compartir de LC. **Accesos rápidos** en el Centro de control, la pantalla de inicio, «Tocar atrás» y Siri, mediante atajos de Apple. **Limpieza de Fotos**, IA más capaz (Qwen3 1,7B), catalán y gallego en el traductor, y barra de navegación en todas las pestañas.

**Lo que no se puede**

- Leer los avisos de cualquier app como hace NotificationListenerService.
- Que AllThis haga algo con la app cerrada. Solo iOS (avisos locales y alarmas) o Atajos pueden actuar en ese momento. LC no vuelve a lanzar la app invitada si está cerrada ([LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/LCBootstrap.m)).
- Widgets propios, App Intents, Siri propio, push, iCloud, NFC y FinanceKit.

Casi todo lo «automático» se hace con el mismo patrón: **Atajos de Apple escribe en un buzón** (Recordatorios) **y AllThis lo importa al abrirse**. El aviso inmediato lo da el propio atajo.

**Urgente antes de dejar el Android:** hay que sacar las notas de voz (punto 3.4) y hacer una **última copia `.allthis` completa**, y guardarla. Los arreglos de importación (familia, ciclos de cuentas atrás, manchado) solo se aplican si vuelves a importar esa copia en el iPhone.

---

## 2. Tabla por hueco

Valores de «LC»: sí, probable, dudoso, no. Esfuerzo: P (pequeño), M (medio), G (grande).

| # | Función en Android | Solución en el iPhone (con las correcciones de los escépticos) | LC | Configuración única del usuario | Esfuerzo |
|---|---|---|---|---|---|
| 1 | Gastos desde los avisos del banco y la cartera (BankNotificationService y BankNotificationParser), deduplicados y con aviso «Gasto anotado» | **Vía principal:** la automatización Wallet/Transacción de Atajos añade un recordatorio en la lista «AllThis · Gastos» con el enlace `allthis://gasto?…` **en Notas**, nunca en URL. AllThis lo lee con EventKit al abrirse y al volver a primer plano. Usa el parser y el deduplicador portados de Android (ventanas de 30 y 10 min, más una ventana de horas para un aviso del banco que llega tarde), lo guarda sin confirmar, marca el recordatorio como completado (sin borrarlo) y llama a `checkBudgets`. **Vía extra:** el activador «Notificación» de iOS 27 con la app del banco, marcado como experimental. **Modo inmediato opcional:** `livecontainer-launch` | probable | Activar «Fix Local Notification» en LC. Dar permiso a Recordatorios desde AllThis. Crear la automatización Wallet («Ejecutar inmediatamente»). Desactivar «Resumir notificaciones» para Cartera. Opcional: automatización «Notificación» para cada banco | M |
| 2 | Aparcar al desconectar el Bluetooth del coche (CarBluetoothReceiver) | Automatización CarPlay «Se desconecta» (documentado por Apple) o Bluetooth (sin documentar en iOS 27) → recordatorio `allthis://trayecto?evento=fin` en «AllThis · Coche» y, **en un segundo recordatorio**, la ubicación. AllThis guarda el aparcamiento con la hora real (`creationDate`) y la dirección con CLGeocoder. Se descarta el archivo en Documents (ver §4) | probable | Crear las automatizaciones (en iOS 27 son acciones al principio de un atajo). Ejecutarlas una vez a mano para aceptar los permisos. Activar «Permitir ejecución con bloqueo» | M |
| 3 | Trayectos automáticos (CarEvents.onConnected/onDisconnected) | El mismo buzón «AllThis · Coche». Un `CarLog` portado de Android: reanudar si pasan menos de 3 min, km en línea recta con `Geo.distanceMeters`, sin duplicar el aparcamiento en 2 min | probable | Igual que el 2: automatización al conectar y al desconectar | M |
| 4 | Copia automática diaria/semanal y carpeta adicional con N versiones (AutoBackup) | Copia oportunista al abrir la app o volver a ella si toca. Copia interna `Documents/Copias/ultima.allthis` y copia en una **carpeta elegida una vez** con marcador de seguridad. Copia y restauración por bloques (sin el tope de 150 MB). Rota solo los archivos con el patrón exacto de nombre y los manda a la papelera con `trashItemAtURL`, nunca con `removeItem`. Contraseña en el Llavero con Face ID para activarla | probable | En los ajustes de AllThis en LC, dejar **apagado** «(Legacy) Fix File Picker». Elegir la carpeta. Guardar la contraseña. Abrir AllThis siempre en el mismo LC (LC1). Opcional: atajo «Hora del día» | M-G |
| 5 | Google Drive con OAuth, versiones conservadas 1–30 y subida automática (CloudBackup) | Activar lo que ya hay (ASWebAuthenticationSession y API REST). Subida **reanudable**, número de copias a conservar elegible, tokens en el Llavero, «Volver a conectar». Subida automática al abrir, con `beginBackgroundTask` | probable | **La propietaria:** crear el cliente OAuth de tipo iOS (`com.allthis.ios`) en `allthis-516813` y publicar la app «En producción». **El usuario:** «Conectar con Google» | M |
| 6 | MaintenanceWorker y alarmas sin tope | Avisos **repetitivos** (`repeats = true`) para tomas **sin fecha de fin** y rutinas. Cupo real `64 − avisos ajenos − 1`. Aviso de seguridad «Abre AllThis…». Recalcular al volver a primer plano y al cambiar la hora | probable | Activar «Fix Local Notification», que **no** viene activado por defecto. Opcional: atajo «Hora del día» que abra `allthis://reprogramar` | M |
| 7 | Alarma sonora a pantalla completa (AlarmActivity) | AlarmKit desde un puente Swift: solo alarmas de **fecha fija**, sin cuenta atrás ni intents, con «Parar» del sistema. El aviso normal queda en silencio solo para las alarmas confirmadas | probable | LC nightly del 22-ago-2026 o posterior. Aceptar el permiso de alarmas, que aparece a nombre de LiveContainer | M |
| 8 | Recibir lo compartido (ShareActivity, FinderShare, IptvShare) | Extensión de compartir de LC: **enlaces** desde Safari o Chrome y **archivos desde la app Archivos** llegan por `onOpenURL` y `onContinueUserActivity`. El texto llega con un atajo que usa `allthis://capturar?texto=`. Fotos y Mail: «Guardar en Archivos» y compartir desde allí, o el botón «Elegir archivo» | probable (enlaces) / dudoso (archivos de otras apps) | Instalar LC con «Keep App Extensions», que gasta App IDs. Dejar LC en la pestaña «Apps» | M-G |
| 9 | Widget de escritorio (Glance) | Widget de **Scriptable** que lee un `widget.json` (sin datos sensibles) por un marcador de **carpeta**. Tocarlo abre `livecontainer-launch`. Plan B: widgets de Calendario y Recordatorios de Apple alimentados por EventKit | dudoso | Instalar Scriptable, crear el marcador de la carpeta, pegar el script, añadir el widget | M |
| 10 | Botón de ajustes rápidos y accesos del icono | AllThis genera sus enlaces `livecontainer-launch` (detecta LC con `LC_HOME_PATH`). Esos enlaces se ponen en un atajo de Apple que va al **control «Atajo» del Centro de control**, la pantalla de inicio, «Tocar atrás» o Siri. `allthis://nuevo` lleva a «¿Qué quieres añadir?», como en Android | probable | Crear un atajo «Abrir URL» por cada acceso y ponerlo donde se quiera | P-M |
| 11 | Capturas (en Android solo está planificado) | Capa 1: al abrir la app, PhotoKit busca capturas nuevas (permiso completo de Fotos). Capa 2 opcional: el activador «Captura de pantalla» de iOS 27 abre `allthis://capturas?nuevas=1` | probable | Dar a LC acceso completo a Fotos. Opcional: la automatización | M |
| 12 | CleanDroid: duplicados y archivos grandes de fotos y vídeos | Nueva sección «Fotos y vídeos» en CleanThis con PhotoKit y Vision: duplicados exactos con SHA-256, parecidas, ráfagas, capturas antiguas y vídeos grandes. Se borra con `deleteAssets`, con confirmación de iOS y 30 días en «Eliminado» | probable | Dar a LC acceso completo a Fotos | M |
| 13 | DownloadManager y FinderFollowWorker | `NSURLSession` en segundo plano para File Finder y el modelo de IA. Comprobar versiones al volver a primer plano y al salir, más `allthis://versiones` | probable | No cerrar LC a la fuerza mientras descarga | M |
| 14 | Geovallas sin tope, «no repetir en 3 h», silencio de 23 a 7 | Mantener `UNLocationNotificationTrigger`. Agrupar por lugar solo si hay más de 20. Título «Lista de la compra: N productos». Regla de 3 h con `leaveFiredAt`. Silencio con una concentración propia | probable | Ubicación «Mientras se usa» y «Exacta» para LC. Opcional: concentración de 23 a 7 | M |
| 15 | Aviso de mantenimiento por km | `checkKmDue` al guardar km, con **margen de 500 km** como Android (la insignia de 1.000 km sigue aparte). Aviso único a +1 min | sí | Nada (Fix Local Notification) | P |
| 16 | Varios modelos de IA local y recomendado por RAM | Añadir **Qwen3 1,7B 4 bits** (979,6 MB, misma familia que el ligero), selector, recomendación con `os_proc_available_memory`, desactivar y borrar. Gemma 4 E2B oculto salvo que la medida dé 3,4 GB o más | probable | Nada. Gemma solo si LC tiene «increased-memory-limit» | M |
| 17 | Barra inferior del tema en todas las pestañas | Barra en `App.kt`, visible cuando arriba hay una raíz de pestaña. Fundido al cambiar de pestaña. Oculta en detalles, con el teclado abierto y con secciones protegidas | sí | Nada | P |
| 18 | Familia: personas y acontecimientos enlazados | Registro «member» y `CountdownEvent.familyKind/memberId`. Cumpleaños automático. Importar `family_event_links`. **Reparación** de lo ya importado (hoy los cumpleaños avisan dos veces) | sí (selector de contactos: probable) | Volver a importar la copia de Android | M |
| 19 | Centro de permisos | Pantalla con el estado real de cada permiso, sin volver a pedirlo, y guía de LC (Fix Local Notifications y Fix File Picker) | sí | Nada | M |
| 20 | Traductor con catalán y gallego (ML Kit) | ML Kit Translate con el paquete SwiftPM `d-date/google-mlkit-swiftpm` 9.0.4, solo para ca y gl. Descarga en primer plano | probable | Descargar los idiomas con Wi-Fi | M |
| 21 | Ocultar en recientes y bloquear capturas (secureWindow) | Tapa opaca en una **UIWindow propia** mientras `sceneCaptureState == .active`. Desenfoque en el selector de apps (ya existe). Las capturas **no** se pueden bloquear | probable | Activar «Pantalla privada» | P |
| 22 | Historial de ciclos (event_cycles) | `CountdownEvent.cycles` y `cyclesFrom` (marca de agua para no inventar ciclos). Importar `event_cycles` y unir por fecha al reimportar | sí | Volver a importar la copia | P |
| 23 | «Dejar de insistir» en el aviso | Categoría `allthis.task.nag` con un cuarto botón y una tarjeta en la app basada en los datos | probable | Nada | P |
| 24 | Registro técnico | `registro-tecnico.txt` en Documents con códigos de nodo y sin datos personales. Gancho de Kotlin para los cierres. Copiar, compartir y vaciar | sí | Nada | M |
| 25 | Buscar por voz | Botón de micrófono con `SFSpeechAudioBufferRecognitionRequest` y `AVAudioEngine`, con texto en directo | probable (no en el modo multitarea de LC) | Aceptar los permisos de micrófono y voz. Abrir AllThis en el modo normal de LC | P |
| 26 | IPTV: comprobación por DNS | Estado `DNS`, resolución con `getaddrinfo` y validación anti-SSRF en cada redirección (delegado de URLSession) | sí | Nada | P |
| 27 | Ciclo: el manchado no cuenta como regla | Corregir `AndroidImport.cycle()`, el calendario y la reparación sin ids duplicados | sí | Volver a importar la copia | P |
| 28 | Notas de voz de Android | En Android, «Exportar todas (ZIP)» en la Grabadora. En el iPhone, «Importar audio» (m4a, mp3, wav, txt, zip) | sí | **Con el Android todavía en la mano:** exportar el ZIP | P-M |

---

## 3. Qué hay que programar, por orden de prioridad

### Reglas para quien programe

- Las de AGENTS.md:
  - Ningún `feature-*` depende de otro.
  - Usar `isDemo` y no mezclar datos de demostración con los del usuario.
  - Migraciones no destructivas (campos nuevos con valor por defecto).
  - No borrar datos del usuario automáticamente.
  - Logs sin datos sensibles.
  - Compilar y pasar TESTING.md antes de dar algo por hecho, y actualizar PROGRESS.md, CHANGELOG.md y `docs/IOS_PARITY_MATRIX.md`.
- Commits solo en local. GitHub solo compila y la IPA va al PC (memoria «No subir a GitHub»).
- En `docs/IOS_PARITY_MATRIX.md`, marcar cada función como «Hecho en código, sin probar en el iPhone» hasta que pase la prueba de la §5.

### Orden general

1. **Base común**, que lo demás necesita, más el registro técnico para poder depurar dentro de LC.
2. **Finanzas: gastos automáticos al pagar.**
3. **Agenda: avisos fiables** (Fix Local Notification, repetitivos, dejar de insistir, alarmas AlarmKit).
4. **Arreglos rápidos de datos de Android**, antes de la última reimportación: ciclo y manchado, historial de ciclos, familia, km.
5. **Garaje:** aparcar y trayectos.
6. **Documentos y copias:** notas de voz (urgente por el Android), recibir lo compartido, copia automática, Drive.
7. **Inicio y ajustes:** barra, accesos rápidos, centro de permisos, pantalla privada, widget.
8. **Herramientas:** descargas en segundo plano, IA 1,7B, limpieza de Fotos, capturas, traductor, voz, IPTV.

---

### 3.0 Base común (prioridad 1)

**B1. Enlaces de lanzamiento de LC**
- `IncomingLinks.kt`: añadir `viaLiveContainerLaunch(url, bundleName, containerFolder?)`. Devuelve `livecontainer://livecontainer-launch?bundle-name=…&container-folder-name=…&open-url=<Base64 estándar sin saltos, con %2B %2F %3D>`. Nunca añadir `jit=true`. Añadir también `parseLaunchUrl(pegada)`. `viaLiveContainer` (open-url) solo queda como plan B, porque entrega el enlace a la app invitada que esté abierta, sea cual sea ([LC #1754](https://github.com/LiveContainer/LiveContainer/issues/1754), [UIKit+GuestHooks.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/UIKit%2BGuestHooks.m)).
- Nuevo `expect object HostApp` (`iosMain/HostAppIos.kt`):
  - Detección de LC: `getenv("LC_HOME_PATH") != null`.
  - `bundleName`: `NSBundle.mainBundle.bundlePath.lastPathComponent`.
  - `containerFolder`: `getenv("HOME").lastPathComponent`, **solo** si HOME contiene `/Data/Application/`. Con una carpeta de datos externa no vale; entonces se pide pegar «Copy Launch URL» ([LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/LCBootstrap.m)).
- `AppData.lcLaunchUrl: String = ""` para la URL pegada.
- Pruebas: ida y vuelta por Base64 con tildes, `&` y `+`. Hay que actualizar `CapturaTest.enlaceParaLiveContainer`, `CapturaFlowTest` (línea ~213, `atajo-livecontainer`) y `AccesosRapidosTest`.

**B2. Buzón de Recordatorios (EventKit)**
- `expect object AppleReminders`, con `iosMain/AppleRemindersIos.kt` basado en `AppleCalendarIos.kt`:
  - `status()`, `requestAccess()` (con `requestFullAccessToRemindersWithCompletion` o `requestAccessToEntityType` como respaldo).
  - `ensureList(nombre)`: busca por el `calendarIdentifier` guardado en AppData y, si no, por título. Si no existe, la crea con `EKCalendar.calendarForEntityType(EKEntityTypeReminder, store)` en `defaultCalendarForNewReminders().source`. Si eso es `null`, lo explica en vez de fallar.
  - `pending(listId)` con **`predicateForRemindersInCalendars` y filtro `!completed`**.
  - `complete(id, vaciarNotas)` con `saveReminder:commit:`. Nunca borra.
  - Lee `notes`, `title`, `creationDate` y `calendarItemIdentifier`. **No usa `reminder.URL`**: según un escéptico, la URL que pone Atajos no suele estar disponible en EventKit.
- En desktopMain, un sustituto con lista en memoria.
- `iosApp/project.yml`: añadir **siempre** `NSRemindersFullAccessUsageDescription`, porque LC sustituye el mainBundle por el de la app invitada ([arquitectura de LC](https://livecontainer.github.io/docs/development/architecture)). Dentro de LC vale la clave de LC ([Info.plist de LC](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/Info.plist)).
- El permiso **solo** se pide al pulsar «Preparar». Al volver a primer plano solo se lee si ya está concedido.
- Deduplicar por `calendarItemIdentifier` **y** por contenido normalizado más `creationDate` (el id puede cambiar con la sincronización). Guardar en `AppData.inboxSeen` (los últimos 500).

**B3. Disparador al volver a primer plano**
- Reutilizar el observador de `UIApplicationDidBecomeActiveNotification` de `NotifierIos.kt` (~línea 280) y `Biometrics.onForeground` (`App.kt` ~306). Desde ahí se llama a `Inboxes.sync()` (gastos y coche), `AutoBackupRunner.maybeRun` y el recálculo de avisos.
- Pasar `Biometrics.onForeground` de escritorio a una **lista de oyentes**, para que las pruebas no se pisen.

**B4. `SecretStore` (Llavero)**
- Generalizar `VaultKeys` (`DocsIos.kt:204-232`) con servicio y cuenta como parámetros, y `save/load/update/delete`. Se usa para la contraseña de la copia y los tokens de Drive.
- LC aísla el Llavero por contenedor ([SecItem.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/Tweaks/SecItem.m)).

**B5. Registro técnico** (hueco 24). Se hace primero porque es la herramienta para ver qué falla dentro de LC.
- `data/TechLog.kt` y `expect object TechLogDisk` con `Documents/registro-tecnico.txt`, protección `NSFileProtectionCompleteUntilFirstUserAuthentication`, 300 caracteres por línea y 14 días de antigüedad como en Android. Un único lock para escribir desde varios hilos.
- Gancho de cierres que compile: `previousHook` como variable de nivel superior y `setUnhandledExceptionHook { runCatching { TechLog.crashNow("kotlin", t) }; previousHook?.invoke(t) ?: terminateWithUnhandledException(t) }`, con `@OptIn(ExperimentalNativeApi::class)` ([Kotlin](https://kotlinlang.org/api/core/kotlin-stdlib/kotlin.native/set-unhandled-exception-hook.html)).
- El último cierre va en `ultimo-cierre.txt`, **no** en Prefs ni en AppData.
- **No** usar `NSSetUncaughtExceptionHandler`: LC lo anula (`hook_do_nothing`) y guarda él las excepciones de Objective-C, que enseña en su hoja de error ([LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/LCBootstrap.m)).
- Copia al registro del sistema con `NSLog("AllThis …")` para verlo con `ios syslog` de go-ios.
- Puntos de registro (solo códigos): enlaces recibidos (tipo, válido o no, sin importe ni comercio), avisos programados o error, guardado de datos, copia, Drive, buzones, AlarmKit e IA.
- Interfaz: tarjeta `diagnostico-registro` en `ui/SettingsMore.kt` (`DiagnosticsScreen`) con Copiar (`Clipboard.copy`), Compartir (`Device.share`) y Vaciar (con confirmación).
- Pruebas `RegistroTecnicoTest`: recorte, antigüedad, `crashNow` sin el mensaje de la excepción, y un `allthis://gasto?importe=12,50&comercio=Mercadona` que no deja «12,50» ni «Mercadona» en el registro.

---

### 3.1 Finanzas: gastos automáticos al pagar (prioridad 2)

**Flujo**

1. **Wallet o Transacción** (`Ejecutar inmediatamente`):
   - «Texto» con `allthis://gasto?importe=[Importe]&comercio=[Comercio]&tarjeta=[Tarjeta]&origen=wallet&auto=1`, cada valor pasado por «Codificar URL». Si el importe llega a 0, sacarlo con «Obtener valor del diccionario» ([Automators](https://talk.automators.fm/t/apple-wallet-to-csv/17674)).
   - «Añadir recordatorio nuevo» (o «Crear recordatorio», según la versión) en la lista «AllThis · Gastos», con título `AT|gasto|4.80|Mercadona` y el enlace en **Notas**.
   - Opcional: «Mostrar notificación».
2. **Notificación** (iOS 27, experimental): para cada app de banco, `allthis://aviso?app=Kutxabank&titulo=…&texto=…`.
   - Si el filtro «contiene código/clave» hace que el activador no salte (en la beta 1, con filtro no saltaba; [derekseaman.com](https://www.derekseaman.com/2026/06/home-assistant-notifications-that-run-apple-shortcuts-yes-really.html)), se quita y el filtro lo hace AllThis.
   - Como red de seguridad, también se puede crear una automatización «Notificación» con la **app Cartera** como origen.

**Código**

- Nuevo `ios-shared/src/commonMain/kotlin/com/allthis/ios/data/BankAlerts.kt`, portado de `core-finance/.../BankNotifications.kt`:
  - `RawNotice`, `ParseOutcome` (también `Sensitive`), la regex de contenido sensible, `findAmount` y `extractMerchant`.
  - `Deduplicator` con las **dos ventanas de Android** (30 min para la misma app y 10 min entre apps distintas) y una ventana extra de unas 6 h para Wallet más un aviso tardío.
  - `MessageDigest` → `Sha256.digest` (`AndroidCrypto.kt`); `TextNormalizer` → `Norm.text`.
  - `BankProfiles` por **nombre de app** (Kutxabank, Revolut, BBVA, CaixaBank, Santander, ING, Openbank, Cartera/Wallet y genérico).
- `IncomingLinks.kt`:
  - `Incoming.Expense` gana `origin`, `card` y `auto`.
  - Nuevo host `aviso` → `Incoming.BankAlert(app, title, text)`.
  - La fecha se toma de `creationDate` del recordatorio, no de un parámetro ISO: `IncomingLinks.decode` convierte `+` en espacio.
- Nuevo `data/ExpenseInbox.kt` (`Store.ingestAuto`):
  - `source = "recordatorio:<id>"`, que es idempotente por diseño.
  - `Classify.category(…, d.merchantRules)` (`Finance.kt:491`).
  - Un `PossibleDuplicate` se guarda con `status = "duplicate"` o `"review"` (va a «No cuentan»).
  - Si es `Sensitive`, se vacían las notas y se completa el recordatorio.
  - Después, `checkBudgets` (`StoreMore.kt:36`) con los umbrales de **`Budgets.levels`**, no un 50/75/90/100 inventado.
  - Aviso local opcional «Gasto anotado».
- `Finance.kt` (`CsvImport.preview`, ~línea 431): el cruce con el CSV debe contar los `source` `recordatorio:`, `wallet:`, `aviso:` y `atajo:` con ±2 días, para no duplicar.
- Nueva pantalla `ui/BankCapture.kt` (Finanzas › «Captura automática de gastos»), que sustituye la tarjeta `atajo-gasto` de `ui/Inbox.kt`:
  - Consentimiento e interruptor, estado del permiso y de la lista, último recibido e historial (Guardado, Repetido, Duplicado, Sensible descartado).
  - «Probar», que crea un recordatorio con `isDemo` y lo deshace.
  - «Probar un aviso» pegando el texto.
  - Recetas copiables y el aviso de que los avisos del banco pueden perderse.
- Enlaces nuevos o ampliados: `allthis://gasto?…&tarjeta=&origen=&auto=1` y `allthis://aviso?app=&titulo=&texto=`. Por `livecontainer-launch` solo se usan en el modo inmediato. Desde Recordatorios, AllThis los procesa directamente con `IncomingLinks.parse`.
- Pruebas: nuevo `CapturaAutoTest` (desktopTest), con lo que había en `MoneyAndNotificationsTest` y `NotificationTesterTest` de Android:
  - «4,80 €» y «€4.80».
  - Un código o clave se descarta.
  - Wallet más aviso del mismo pago dan `PossibleDuplicate`.
  - Reimportar el mismo recordatorio da `Repeated`.
  - El cruce con el CSV funciona.
  - Pasar el 90 % genera el aviso de presupuesto.
  - El sustituto de `AppleReminders` deja el recordatorio completado y sin borrar.

**Alternativas si falla la prueba de la §5**
- Si EventKit no funciona en LC: modo inmediato con `livecontainer-launch`, que **abre la app en cada pago y no funciona con el iPhone bloqueado**.
- O una bandeja en un archivo de iCloud Drive/Shortcuts más un atajo «Pasar gastos a AllThis» que lee el archivo y lo envía en Base64 dentro de la URL. Hay que subir `MAX_URL` o trocear.
- **Modo A**, fuera de LC: instalar AllThis directamente con SideStore y crear un App Intent «Anotar movimiento» con `openAppWhenRun = false`. SideStore lo hace así con su propia app ([RefreshAllAppsIntent.swift](https://github.com/SideStore/SideStore/blob/develop/AltStore/Intents/App%20Intents/RefreshAllAppsIntent.swift)). Requisitos:
  - Comprobar `isProtectedDataAvailable` en Swift **antes** de tocar `AppStore.shared`. Si no, `Store.load()` arranca vacío con `savingBlocked` (`Store.kt:40-47`, `LocalFilesIos.kt:37`).
  - Gasta uno de los 3 huecos de la cuenta gratuita y hay que renovar cada 7 días.
  - Es la vía que pide `docs/IOS_CAPTURA_GASTOS_ENCARGO.md`. Hay que documentarla aunque no sea la principal.

---

### 3.2 Agenda: avisos fiables (prioridad 3)

**a) «Fix Local Notification» como requisito comprobado.** Con el código de LC, el cambio de bundle id solo se aplica si la app tiene esa opción activada o si se abre el SideStore integrado ([Notification.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/Notification.m)). En Diagnóstico y en el Centro de permisos:
- Programar un aviso de prueba a +10 s y comprobarlo con `getPendingNotificationRequests`.
- Si falla, mostrar «Activa Fix Local Notification en LiveContainer».
- `Notifier.requestPermission` debe devolver también el `NSError` (hoy se descarta en `NotifierIos.kt`).

**b) Avisos repetitivos y cupo de 64** (`data/Reminders.kt`, `RecordLogic.kt`, `NotifierIos.kt`, `App.kt`):
- `PlannedReminder.repeat: RepeatRule(hour, minute, weekday?)` dentro de `ReminderSync.signature`.
- **Tomas:** repetitivas solo si **no hay `endDate`**. Si la hay, avisos sueltos hasta esa fecha, para no avisar de un tratamiento ya terminado.
- **Rutinas:** reglas semanales según `RoutineDays.options`. Si la rutina ya está hecha hoy, se mantiene el bucle de 3 días.
- **Horas de descanso:** aplicar `Quiet.shift` **también a la regla** (hora y día de la semana).
- **Cupo:** `Notifier.otherPending { … }` cuenta los avisos que no empiezan por `allthis.` y devuelve el resultado en el hilo principal. Si falla, se usa un cupo prudente de 48. Orden: repetitivos, luego lugares (como mucho 20), luego sueltos.
- **Aviso de seguridad:** id fijo `allthis.watchdog`.
- **Recalcular** con `planTick` al volver a primer plano, con `UIApplicationSignificantTimeChangeNotification` y con `NSSystemTimeZoneDidChangeNotification`. `NotificationActions.handle` debe pasar por la misma función con cupo.
- Nuevo enlace `allthis://reprogramar`, para la automatización opcional «Hora del día» con `livecontainer-launch`. Ojo: con el iPhone bloqueado puede no abrir la app ([discusión de Apple](https://discussions.apple.com/thread/255525435)).
- **Pulsar un aviso con AllThis cerrada abre la interfaz de LC**, no AllThis. No hay que contar con eso para recalcular.
- Fuentes: los repetitivos cuentan como un solo aviso ([foro de Apple](https://developer.apple.com/forums/thread/106829), [UNCalendarNotificationTrigger](https://developer.apple.com/documentation/usernotifications/uncalendarnotificationtrigger)). iOS conserva los últimos añadidos, así que hay que recortar antes de enviar ([foro de Apple](https://developer.apple.com/forums/thread/860039)).

**c) «Dejar de insistir» en el aviso**
- `NotificationActions.kt`: `taskNagCategory = "allthis.task.nag"`, `stopNag`, `nagButtons()` (4 botones, el máximo de Apple; [guía clásica de Apple](https://developer.apple.com/library/archive/documentation/NetworkingInternet/Conceptual/RemoteNotificationsPG/SupportingNotificationsinYourApp.html)), y el caso en `apply()`: `nagPaused = true`.
- `Reminders.kt` (líneas ~97-104): `cat = if (Tasks.nags(t)) taskNagCategory else taskCategory`. El aviso por lugar no cambia.
- `NotifierIos.kt`:
  - Registrar las dos categorías.
  - Tras `stopNag`, `removeDeliveredNotificationsWithIdentifiers` con `allthis.task.<id>` y de `.n1` a `.n10`.
  - **Volver a registrar las categorías al pasar a primer plano** (quitando la caché `actionsMinutes`), porque en LC comparten bundle id con otras apps.
- Tarjeta en la app «"Llamar" sigue insistiendo · Dejar de insistir», basada en los **datos** (`!done && Tasks.nags(t) && reminderAt` ya pasado), no en los avisos ya entregados. Cubre el arranque en frío, en el que la pulsación se pierde (LC solo arranca la app invitada si está «selected»; [LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/LCBootstrap.m)).
- Pruebas: `ResumenAvisosTest` (línea 204, la tarea `abc` pasa a la categoría nag) y la nueva `dejarDeInsistirDesdeElAviso`.

**d) Alarmas con AlarmKit**
- `iosMain/AlarmsIos.kt`: `interface NativeAlarms { available(); requestPermission(done); sync(alarms, done: (List<String>) -> Unit) }` y `AlarmsBridge`, como `TranslatorBridge`. Callbacks en el hilo principal.
- `iosApp/AllThis/AppleAlarms.swift`:
  - Todo dentro de `#if canImport(AlarmKit)` y con `@available(iOS 26.0, *)` (también en el struct de metadatos).
  - `AlarmManager.AlarmConfiguration.alarm(schedule: .fixed(fecha), attributes:, stopIntent: nil, secondaryIntent: nil, sound: .default)`.
  - `AlarmPresentation.Alert(title:secondaryButton: nil, secondaryButtonBehavior: nil)`, que trae el «Parar» del sistema. El inicializador con `stopButton` está obsoleto ([Apple](https://developer.apple.com/documentation/alarmkit/alarmpresentation/alert-swift.struct)).
  - **Ni cuenta atrás ni `.custom`**: exigen widget o intents, que no funcionan en LC ([LC #1567](https://github.com/LiveContainer/LiveContainer/issues/1567), [Apple](https://developer.apple.com/documentation/alarmkit/scheduling-an-alarm-with-alarmkit)). Los temporizadores también van como alarma `.fixed` a la hora de fin.
  - Registro propio de UUID en UserDefaults: `AlarmManager.alarms` incluye las alarmas de otras apps de LC.
- `NotifierIos.schedule`:
  - Llamar a `sync` **siempre**, con la lista vacía si el ajuste está apagado, para cancelar.
  - Fecha con `toInstant(TimeZone.currentSystemDefault()).epochSeconds`.
  - Silenciar el aviso normal **solo** de los ids confirmados.
  - Ventana de 30 días y unas 12-30 alarmas como máximo ([foro de Apple](https://developer.apple.com/forums/thread/825427)).
  - El ajuste debe formar parte de la firma del plan, para que cambiarlo reprograme.
  - Hay que decidir si las alarmas respetan las horas de descanso y si el parquímetro también suena como alarma.
- `project.yml`: `-weak_framework AlarmKit` y `NSAlarmKitUsageDescription`.
- `AllThisApp.init`: `AlarmsBridge.shared.impl = AppleAlarms()`.
- Textos: `CountdownEdit.kt:181/185` y `Agenda.kt:201`.
- Aviso: en iOS 27 hay fallos de AlarmKit que afectan a todas las apps (alarmas que suenan tarde, sin interfaz con «No molestar»; [foro 846063](https://developer.apple.com/forums/thread/846063), [foro 844479](https://developer.apple.com/forums/thread/844479)). El aviso «urgente» actual llega como aviso normal en LC, porque LC no tiene el entitlement time-sensitive ([entitlements.xml](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/entitlements.xml)).

**e) Historial de ciclos de cuentas atrás** (hueco 22)
- `Models.kt`: `CycleLog(date, closedAt, reason)`, `CountdownEvent.cycles` y `cyclesFrom`.
- `AndroidImport.kt` (~líneas 161-187): leer `event_cycles` ordenando por `targetAt`, no por `cycleIndex`.
- `Countdowns.history` solo añade ciclos calculados posteriores al último guardado **y** a `cyclesFrom`. `freeze()` antes de cambiar la regla y en `keepOnlyCurrent`.
- `CycleImportFix.repair`: une por fecha y da preferencia a STOPPED o COMPLETED de Android. Se encadena en `Store.mergeIn`.
- Mensaje «Añadidos N ciclos» aunque `added == 0`.
- Prueba: pasar de anual a mensual no inventa ciclos.

**f) Lugares** (hueco 14)
- **Primero** probar que el `UNLocationNotificationTrigger` actual salta con AllThis cerrada dentro de LC.
- Después:
  - Agrupar solo cuando haya más de 20 regiones. Con una sola tarea se conservan «Hecho» y «Posponer».
  - Título de Android (`PlaceEvents.notifyLeaveHome`).
  - `AppData.lastFix` para ordenar por cercanía.
  - Regla de 3 h con `leaveFiredAt`, guardado en `willPresent`, en `didReceive` o al notar que el aviso desapareció de los pendientes. **No** confiar solo en `getDeliveredNotifications`, que pierde los avisos que se tocan o se borran ([Apple](https://developer.apple.com/documentation/usernotifications/unusernotificationcenter/getdeliverednotifications(completionhandler:))).
  - Silencio: concentración propia que silencie LiveContainer, avisando de que también calla los temporizadores.
  - «Vigilando X de 20». El cupo es prudente: Apple no da la cifra ([UNLocationNotificationTrigger](https://developer.apple.com/documentation/usernotifications/unlocationnotificationtrigger)).

---

### 3.3 Datos de Android y Salud y familia (prioridad 4)

- **Ciclo y manchado** (hueco 27):
  - `AndroidImport.cycle()` (líneas 889-915): solo `LIGHT/MEDIUM/HEAVY`, con hueco de hasta `Cycle.MAX_GAP` y `import kotlinx.datetime.daysUntil`. Importar también los días `SPOTTING` como «cycleday» «Manchado».
  - `CycleImportFix`: nunca deja ids duplicados. `ui/Records.kt:135` usa `key = { it.id }` y una clave repetida cierra la app. Si ya existe `a-cycle_day-X`, se convierte la regla falsa en «cycleday» con su id `a-cycle_days-X`.
  - `CycleCalendar.bleeding` (`RecordMore.kt:370-379`) solo pinta el manchado dentro de un periodo, como `CycleScreen.kt:202` de Android. Hay que actualizar `RegistrosTerceraTest.kt:143`.
- **Familia** (hueco 18):
  - Registro «member» en `RecordSpecs.kt` y `CountdownEvent.familyKind/memberId`.
  - `object Family` (`syncBirthday` y `deleteMember`).
  - `AndroidImport.family()` deja de crear el «person» con status «Cumpleaños» (hoy da **dos avisos por cumpleaños**).
  - `FamilyImportFix.repair` y `repairEvents` en `mergeIn` (reimportar no arregla nada sin esto).
  - `Screen.CountdownEdit(id, memberId?, familyKind?)`.
  - «Desde Contactos» con `CNContactPickerViewController`, que no pide permiso ([Apple](https://developer.apple.com/documentation/contactsui/cncontactpickerviewcontroller)). Requiere `-framework Contacts -framework ContactsUI` en `OTHER_LDFLAGS`, porque el framework de Kotlin es estático. Cumpleaños sin año.
- **Km** (hueco 15):
  - `GarageCalc.KM_MARGIN = 500.0`, como `Phase5Repositories.kt:345`, separado de la insignia de 1.000.
  - `Maintenance.kmAlertFor/kmAlertAt`.
  - `Store.checkKmDue` en `saveRefuel`, `maintenanceDone`, `editMaintenance` y un nuevo `Store.saveVehicle`.
  - Línea `aviso-km` en pantalla.
  - Prueba `AvisoKmTest` con 500.
- **Después de estos tres arreglos:** volver a importar la última copia de Android.

---

### 3.4 Documentos, bandeja y copias (prioridad 5-6)

**Notas de voz (urgente, antes de dejar el Android)**
- **Android**, en `feature-tools/RecorderScreen.kt`: botón «Exportar todas (ZIP)» que mete los `.m4a` y los `.txt` de `filesDir/recordings` en `cacheDir` y los comparte con FileProvider. Avisar de que el ZIP va sin cifrar.
  - **No** meterlas en la copia `.allthis`: `isSafeEntry` (`BackupEngine.kt:588`) rechazaría la copia entera, y con ella las automáticas y la de antes de restaurar.
- **iPhone**, en `ui/Media.kt`: botón «Importar audio» con selector de varios archivos (audio, txt y zip).
  - Validar con `AVAudioPlayer` y por extensión, porque LC fuerza los tipos a «cualquier archivo» ([DocumentPicker.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/DocumentPicker.m)).
  - Copiar con `NSFileManager.copyItemAtPath`. ZIP de 300-500 MB como máximo.
  - Fecha a partir del nombre de Android «Nota de voz d-M-yyyy HH.mm».
  - «Transcribir las que faltan».
  - `data/VoiceImport.kt` con pruebas `VoiceImportTest`.

**Recibir lo compartido** (hueco 8)
- `AllThisApp.swift`:
  - `.onOpenURL`: `file://` → `SharedIntake.copy` (NSFileCoordinator; **no** fiarse de que `startAccessingSecurityScopedResource` devuelva true, porque LC lo fuerza). `http(s)` → `handleWeb`.
  - Añadir `.onContinueUserActivity(NSUserActivityTypeBrowsingWeb)`. Si no llega por culpa de `QuickActionSceneDelegate`, usar `scene(_:continue:)`.
  - Con la app abierta, LC entrega los https como actividad web ([UIKit+GuestHooks.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/UIKit%2BGuestHooks.m)).
- `IncomingLinks.kt`: `Incoming.Shared` y `SharedLink`.
- `ui/Inbox.kt`, pantalla «Recibido»:
  - PDF o imagen → Documentos con `inInbox`.
  - `.m3u` → IPTV (sacar `load(text)` de `ui/Online.kt` a `data/`).
  - `.allthis` → restaurar.
  - `.ics` → `importIcs`.
  - `.csv` → Finanzas.
  - GitHub → File Finder.
  - Enlace → `store.saveLinkDoc(url, inInbox = true)`, no `inboxToDocLink`.
  - Completar el `when` de `IncomingScreen`.
- Texto: el atajo usa el `allthis://capturar?texto=` que ya existe, por `livecontainer-launch`.
- Prometer solo **enlaces desde Safari o Chrome y archivos desde la app Archivos**. Solo acepta `public.url` ([ShareModels.swift](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/ShareExtension/ShareModels.swift)). No acepta fotos de Fotos ([LC #1762](https://github.com/LiveContainer/LiveContainer/issues/1762)), y hay un fallo abierto en arranque en frío ([LC #1792](https://github.com/LiveContainer/LiveContainer/issues/1792)).
- `CFBundleDocumentTypes` no sirve dentro de LC.

**Copia automática y carpeta** (huecos 4 y copias grandes)
- `data/AutoBackup.kt`:
  - `AutoBackupPolicy` (`due`, `skipReason`, `toRotate` solo con `^AllThis-iPhone-\d{8}-\d{6}\.allthis$`, ignorando `.icloud`).
  - `AutoBackupRunner.maybeRun` con un Mutex, `Dispatchers.Default` y `beginBackgroundTask`. Comprueba `isProtectedDataAvailable` y, si se pierde a mitad, aborta y borra el `.partial`.
- `iosMain/BackupFolderIos.kt`:
  - `UIDocumentPickerViewController(forOpeningContentTypes=[UTTypeFolder], asCopy=false)`.
  - Rechazar si no es carpeta o si cae en `tmp` o `*-Inbox`, y entonces mostrar «Desactiva (Legacy) Fix File Picker».
  - Escritura de prueba.
  - Marcador sin `withSecurityScope`. Si está caducado, regenerarlo. Resolverlo fuera del hilo principal y con tiempo límite.
  - `NSFileCoordinator` escribiendo `.partial` y después renombrar.
  - `trashItemAtURL`; si falla, se conserva el archivo y se avisa.
  - Fuentes: [Apple](https://developer.apple.com/documentation/uikit/providing-access-to-directories), [DocumentPicker.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/DocumentPicker.m).
- Por bloques, en `Backup.kt` y `AndroidCrypto.kt`:
  - `SecureStreamWriter` por bloques de 64 KB, con los mismos bytes que `encrypt(ByteArray)`.
  - `ZipStreamWriter` y SHA-256 incremental.
  - **Zip a `Long`**. Si no, el límite real es de 2 GB.
  - `AppDisk.append`. `pickBytes` devuelve una ruta. Restauración por bloques.
- Datos:
  - `backupFolderBookmark`, `backupFolderName` y `backupKeep` **se excluyen de `dataJson` y `exportJson`**, no solo de `BackupMerge.never`.
  - Ampliar `CopiasSeguridadTest`.
- Enlace `allthis://copia?destino=carpeta|drive&forzar=1`:
  - Pasa por `guarded()` (Face ID si hay bloqueo).
  - No rota copias si la anterior es de hace menos de un día.
- `BGContinuedProcessingTask` queda solo como experimento ([LC #1710](https://github.com/LiveContainer/LiveContainer/issues/1710)). No usar BGAppRefresh ni BGProcessing.

**Google Drive** (hueco 5)
- `GoogleDrive.kt`:
  - `CLIENT_ID` del cliente de tipo iOS.
  - `toDelete(files, keep)`, de 1 a 30, ordenado por fecha y solo con nombres `AllThis-iPhone-*`.
  - `aboutUrl`.
- `DriveSync.kt`:
  - **Subida reanudable** (multipart solo se recomienda hasta 5 MB; [Google](https://developers.google.com/workspace/drive/api/guides/manage-uploads)).
  - `Http.request` devuelve también las cabeceras.
  - `checkPending` con `Content-Range: bytes */total`.
  - Tokens en `SecretStore`, migrando `google-drive.json` sin perder nada.
- El estado de la conexión (correo, último error, «volver a conectar») va en un **archivo local**, no en AppData. En AppData solo van `driveKeep`, `driveAutoDays` y `driveWifiOnly`.
- `DriveIos.kt`:
  - Ancla de la ventana de la escena activa.
  - `prefersEphemeralWebBrowserSession = false`.
  - `canStart`.
- `NSURLSession` en segundo plano como mejora. Cerrar LC a la fuerza cancela la subida ([foro de Apple](https://developer.apple.com/forums/thread/14855)); se retoma al abrir.
- Fuentes: ASWebAuthenticationSession, que recomienda el mantenedor de LC ([LC #242](https://github.com/LiveContainer/LiveContainer/issues/242)); cliente iOS sin secreto ([Google](https://developers.google.com/identity/protocols/oauth2/native-app)); en modo «Pruebas» el token caduca a los 7 días ([Google](https://developers.google.com/identity/protocols/oauth2)).

---

### 3.5 Garaje: aparcar y trayectos (prioridad 5)

- Lista «AllThis · Coche» (B2).
- Atajo, con evento y ubicación separados para no perder el evento si falla el GPS:
  1. «Añadir recordatorio nuevo» con `allthis://trayecto?evento=fin`.
  2. «Obtener ubicación actual».
  3. Segundo recordatorio con `allthis://trayecto?evento=ubicacion&lat=…&lon=…`.
  4. AllThis une el par si están a menos de 2 min.
- En iOS 27 las automatizaciones son acciones al principio del atajo y llegan **desactivadas** si se comparten ([MacStories](https://www.macstories.net/stories/ios-and-ipados-27-review/13/)). Se puede preparar un único atajo «AllThis · Coche» y compartirlo por iCloud.
- `IncomingLinks.kt`: host `trayecto` (también `coche` y `car`), con `evento=inicio|fin|ubicacion`. Admitir coma decimal. Validar rangos y descartar `0,0`. `Incoming.Park` con `lat/lon/at` y el host `recoger`.
- Nuevo `data/CarLog.kt` (`Store.applyCarEvent`):
  - Reanudar si pasan menos de 3 min (`Drives.RESUME_MINUTES`).
  - `number = Geo.distanceMeters(...)/1000` y `src=line`, `auto=1`.
  - `motionStart`, para que `MotionTrips` no proponga el mismo tramo.
  - Todo con la **hora del evento**, nunca `Store.now()`.
  - `parkAt`: si ya hay un aparcamiento posterior, el importado entra como recogido. El antiduplicado de 2 min compara con cualquier aparcamiento. `doneAt` con `Format.dayOf(at)`. `createdAt = at`.
  - `pickUpParkingAt` cancela el aviso del parquímetro.
- Interfaz en `ui/Garage.kt` y `ui/Parking.kt`: «Trayectos automáticos con Atajos» con «Preparar», estado, último evento y «Importar ahora».
- Pruebas `CarLogTest`: coma y punto decimal, inicio y fin con km, reanudar con menos de 3 min, fin sin ubicación, eventos repetidos o desordenados, y que no recoge un coche aparcado después.
- Fuentes: activador CarPlay con desconexión ([Apple](https://support.apple.com/guide/shortcuts/apd8ebfc4e8e/ios)). Automatizaciones que se ejecutan solas ([Apple](https://support.apple.com/guide/shortcuts/apdfbdbd7123/ios)). Quejas de que solo funcionan con el iPhone desbloqueado ([Apple Community](https://discussions.apple.com/thread/256170075)).
- Respaldo: botón «Empiezo/Termino trayecto» en la pantalla de inicio con `livecontainer-launch`.

---

### 3.6 Inicio y ajustes (prioridad 7)

- **Barra de navegación** (hueco 17):
  - Mover `BottomBar` de `ui/Home.kt:243/557-631` a `ui/TabBar.kt` (`ThemedTabBar`, `selected = key == current`, `barTab`, `tabStack`).
  - En `App.kt`, poner la barra fuera de `AnimatedContent`.
  - El margen inferior se calcula **por pantalla** (`st`).
  - Fundido deducido de `initialState` y `targetState`, sin flag.
  - Inicio vacía la pila como en Android (`popBackStack`).
  - Ocultar con `WindowInsets.ime.getBottom(...) > 0`, con un nodo bloqueado o con el bloqueo general.
  - Subir la tarjeta «aviso» (`App.kt:515`).
  - Revisar `InicioRevisionTest.pestanasDeSalvia`.
- **Accesos rápidos** (hueco 10):
  - Tarjeta `atajo-pantalla-inicio` en `ui/Inbox.kt` con los enlaces de B1 y «Crear atajo» (`Links.open("shortcuts://create-shortcut")`; [Apple](https://support.apple.com/guide/shortcuts/apda283236d7/ios)).
  - `allthis://nuevo` → `OPEN_QUICK_ADD` → `Screen.QuickAdd`. Ajustar `AccesosRapidosTest` (líneas 43 y 77-78).
  - Nuevo `allthis://hoy` → `OPEN_HOME`.
  - Opción de pegar «Copy Launch URL».
  - Pasos para el control del Centro de control ([Apple](https://support.apple.com/guide/shortcuts/apd06a9201d4/ios)), «Tocar atrás» ([Apple](https://support.apple.com/111772)) y Siri.
- **Centro de permisos** (hueco 19):
  - `data/Permissions.kt`, `iosMain/PermissionsIos.kt` y `Screen.Permissions`, que sustituye la tarjeta de `Settings.kt:196-207`.
  - Estados sin preguntar: `getNotificationSettings` (incluido `timeSensitiveSetting`), `authorizationStatus` y `accuracyAuthorization`, EventKit, `AVCaptureDevice`, `recordPermission`, `SFSpeechRecognizer`, `MotionActivity` y `LAContext`.
  - Funciones nuevas `Location.requestWhenInUse` y `requestCamera`.
  - Aviso: quitar un permiso en Ajustes **cierra LC**; hay que volver a abrir AllThis.
- **Pantalla privada** (hueco 21):
  - `PrivacyCoverLogic.mode(enabled, inactive, captured)`.
  - Tapa opaca en una **UIWindow** de nivel `UIWindowLevelAlert + 1`, para que tape también los diálogos de Compose. `endEditing(true)`.
  - En Swift, `registerForTraitChanges([UITraitSceneCaptureState.self])` y leer el estado de la escena al activarse ([Apple](https://developer.apple.com/documentation/uikit/uitraitcollection/scenecapturestate)). `isCaptured` está obsoleto en iOS 27.
  - Texto honesto: «iOS no deja bloquear las capturas» ([foro de Apple](https://developer.apple.com/forums/thread/824922)).
- **Widget** (hueco 9):
  - `data/WidgetFeed.kt`, con las secciones bloqueadas ocultas siempre (`data.lockedNodes`), sin títulos si `lockOn`, sin salud ni ciclo y sin `isDemo`.
  - Enlace `allthis://abrir?seccion=agenda.countdown` (en **singular**).
  - Archivo `Documents/Widget/allthis-widget.json` con `CompleteUntilFirstUserAuthentication`.
  - Script de Scriptable con `bookmarkedPath` de la **carpeta**, `addProgress`, y «Añadir» solo en los tamaños mediano y grande ([Scriptable](https://docs.scriptable.app/listwidget)).
  - Es dudoso porque la documentación de Scriptable dice que los marcadores creados en sus ajustes solo sirven dentro de la app ([Scriptable FileManager](https://docs.scriptable.app/filemanager/)). Probar antes de programar. Plan B: widgets de Calendario y Recordatorios de Apple.

---

### 3.7 Herramientas (prioridad 8)

- **Descargas en segundo plano** (hueco 13):
  - `DownloaderIos.kt` con dos `NSURLSession` en segundo plano (`com.allthis.ios.descargas` y `.wifi`).
  - `taskDescription` con ruta **relativa**. `.part` en `Application Support`.
  - Cola en `Application Support/descargas.json` (no en AppData).
  - Encolar todo a la vez.
  - `LocalLlm.restore()` sin borrar `.part`, con ids estables.
  - En segundo plano la sesión **espera** a tener Wi-Fi en vez de fallar: poner `timeoutIntervalForResource` de 24 h.
  - `resumeData`.
  - `handleEventsForBackgroundURLSession` en `QuickActions.swift`.
  - Versiones: comprobar al volver a primer plano, con `beginBackgroundTask` al salir, y `allthis://versiones`.
  - Fuentes: [Apple](https://developer.apple.com/documentation/foundation/downloading-files-in-the-background), [LC #1415](https://github.com/LiveContainer/LiveContainer/issues/1415).
- **IA** (hueco 16):
  - `LlmCatalog.qwen3_17` (`mlx-community/Qwen3-1.7B-4bit`, revisión `3b1b1768…`, `model.safetensors` 968.080.210 B, SHA `0e86d967…995f`; [Hugging Face](https://huggingface.co/mlx-community/Qwen3-1.7B-4bit)).
  - `LocalLlmBridge.memory: MemoryProbe?` aparte (no se cambia `LocalLlmEngine`). 0 cuenta como «desconocido».
  - Umbral de RAM física de unos 5,0e9.
  - `specId` en `LlmStatus`. `partDir/<spec.id>`.
  - `release()` antes de medir. `maxKVSize`.
  - `AppData.aiModelId` y `aiEnabled`.
  - Gemma solo si la medida es de 3,4 GB o más. Antes de proponer «Get More Ram», avisar de que hay que hacer copia, porque reinstalar LC puede cambiar el contenedor ([LC discussion 388](https://github.com/LiveContainer/LiveContainer/discussions/388)).
- **Limpieza de Fotos** (hueco 12):
  - `data/PhotoClean.kt`, `PhotoLibraryIos.kt` y `-framework Photos`.
  - `fileSize` **solo** tras `respondsToSelector`. La `NSException` no se puede capturar desde Kotlin y cerraría la app.
  - `dataSize` es solo Swift en iOS 27 ([Apple](https://developer.apple.com/tutorials/data/documentation/photos/phassetresource/datasize-5lxva.md)).
  - SHA solo de los candidatos, `networkAccessAllowed = false`.
  - Generalizar `DupeReview`.
  - Calibrar el umbral de Vision.
  - Si `deleteAssets` falla en LC, crear un álbum «AllThis – revisar» como alternativa.
- **Capturas** (hueco 11):
  - Campos en AppData (no Prefs): `shotsAutoCheck`, `shotsSince` y `shotsSeen` (localIdentifier).
  - Consulta en orden ascendente. `NSNumber` para el subtipo.
  - `Screen.Screenshots` sigue siendo un `data object`, con un StateFlow `ShotInbox`.
  - Tarjeta oculta si `mind.screenshots` está bloqueado.
  - `allthis://capturas?nuevas=1`.
  - Activador de iOS 27 ([Apple](https://support.apple.com/en-us/149045), [Classmethod](https://dev.classmethod.jp/en/articles/ios27-confidential-info-auto-hide-shortcut/)).
- **Traductor** (hueco 20):
  - `MlKitTranslator.swift` con `google-mlkit-swiftpm` 9.0.4 ([GitHub](https://github.com/d-date/google-mlkit-swiftpm)).
  - `-ObjC` y `-all_load`, o `-force_load` solo con ML Kit.
  - `MLKitTranslate_resource.bundle` descargado en CI con SHA.
  - `allowsBackgroundDownloading: false`. Desactivado en el simulador.
  - `Languages.engineFor`. ca y gl en `Languages.all`.
  - Apple no tiene ca ni gl en iOS 27 ([9to5Mac](https://9to5mac.com/2026/07/08/ios-27-adds-nine-new-languages-and-accents-to-apple-translate/)).
- **Buscar por voz** (hueco 25):
  - `Device.listen` y `stopListening` en `DeviceIos.kt`, con buses `0uL`.
  - `DataSearch.vocabulary()`: `suggestions(data, "")` devuelve una lista vacía.
  - `stopPlaying()` antes de empezar.
  - Restaurar la sesión de audio.
  - `trailing` en `AllThisTextField` con `testTag("buscar-voz")`.
  - `Incoming.Open(target, query)` para `allthis://buscar?q=`.
  - En el modo multitarea de LC no graba ([LC #1441](https://github.com/LiveContainer/LiveContainer/issues/1441)).
- **IPTV y DNS** (hueco 26):
  - `IptvState.DNS` y `TOO_MANY_REDIRECTS`.
  - `afterResolve`, con 198.18/15, 192.0.0/24 y `::a.b.c.d` como locales.
  - `IptvNet` con sesión propia (`delegateQueue = null`, `finishTasksAndInvalidate`, `@ObjCSignatureOverride`).
  - DNS con tiempo límite de 5 s.
  - Arreglar `OnlineTest` y `MejorasHerramientasTest` con `fakeResolve`.
  - Fuente: [Apple](https://developer.apple.com/documentation/foundation/urlsessiontaskdelegate/urlsession(_:task:willperformhttpredirection:newrequest:completionhandler:)).

---

## 4. Lo que no es posible

| Qué | Motivo | Fuente |
|---|---|---|
| Leer los avisos de cualquier app como NotificationListenerService | iOS no lo permite. Solo hay automatizaciones de Atajos para cada app | [Apple](https://support.apple.com/en-us/149045) |
| FinanceKit u open banking gratis | FinanceKit es un permiso gestionado, solo para organizaciones en EE. UU. y Reino Unido. PSD2 exige un agregador de pago | [Apple FinanceKit](https://developer.apple.com/financekit) |
| Que `allthis://` llegue directamente desde Safari o Atajos | LC no registra los esquemas de URL de las apps invitadas | [LC #1642](https://github.com/LiveContainer/LiveContainer/issues/1642), [LC #242](https://github.com/LiveContainer/LiveContainer/issues/242) |
| App Intents, Siri y acciones de Atajos propias dentro de LC | Los intents no se pueden registrar de forma dinámica. Siri no está disponible con cuenta gratuita | [LC #1567](https://github.com/LiveContainer/LiveContainer/issues/1567), [LC #1492](https://github.com/LiveContainer/LiveContainer/issues/1492) |
| Widgets propios, controles del Centro de control, Live Activities y extensión de compartir propia | Son extensiones. LC no las registra y cada una gasta un App ID | [README de LC](https://github.com/LiveContainer/LiveContainer#readme), [FAQ de LC](https://livecontainer.github.io/docs/faq) |
| Que AllThis se ejecute con la app cerrada (BGAppRefresh, geovallas propias, despertar en frío) | Al relanzarse en frío, LC solo ejecuta la app invitada si está «selected» | [LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/LCBootstrap.m) |
| Notificaciones push | APNs exige cuenta de pago y LC no puede registrarlas | [README de LC](https://github.com/LiveContainer/LiveContainer#readme) |
| iCloud y CloudKit | No están disponibles con cuenta gratuita | [Apple](https://developer.apple.com/help/account/reference/supported-capabilities-ios), [LC #1712](https://github.com/LiveContainer/LiveContainer/issues/1712) |
| NFC | No hay entitlement con cuenta gratuita | [Apple](https://developer.apple.com/help/account/reference/supported-capabilities-ios) |
| Alertas críticas, y avisos time-sensitive dentro de LC | Las críticas las concede Apple a mano. LC no tiene el entitlement time-sensitive | [entitlements.xml](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/entitlements.xml) |
| Bloquear capturas de pantalla con una API pública | Solo se pueden detectar. El truco del campo seguro no está documentado y puede dejar de funcionar | [foro de Apple](https://developer.apple.com/forums/thread/824922) |
| Botones propios en la alarma (Posponer, Hecho) y cuenta atrás en la Isla Dinámica | Necesitan intents o una extensión de widget | [LC #1567](https://github.com/LiveContainer/LiveContainer/issues/1567), [Apple AlarmKit](https://developer.apple.com/documentation/alarmkit/scheduling-an-alarm-with-alarmkit) |
| Apple Intelligence (Foundation Models) | Exige iPhone 15 Pro o posterior | [Apple](https://support.apple.com/en-gb/guide/iphone/aside/iph275f4d617/26/ios/26) |
| Catalán y gallego con la traducción de Apple | iOS 27 no los incluye (por eso se usa ML Kit) | [9to5Mac](https://9to5mac.com/2026/07/08/ios-27-adds-nine-new-languages-and-accents-to-apple-translate/) |
| Leer los km del coche o el «coche aparcado» de Mapas | No hay API pública | [Apple](https://support.apple.com/en-ie/101587) |
| Leer el almacenamiento de otras apps (CleanThis) | Lo impide el sandbox de iOS | [PhotoKit](https://developer.apple.com/documentation/photokit) |
| Sacar las notas de voz si el Android ya no está | Están en `filesDir/recordings`, que es privado; sin root no se puede acceder | Código: `RecorderScreen.kt:83` |
| Bandeja en un archivo dentro de la carpeta de LC escrita por Atajos (idea descartada) | «Añadir a archivo de texto» documenta solo iCloud Drive y Dropbox. Además, `AppDisk.writeText` usa `NSFileProtectionComplete`, que no se puede escribir con el iPhone bloqueado | [Cassinelli](https://matthewcassinelli.com/actions/append-to-text-file/), [Apple](https://support.apple.com/guide/security/data-protection-classes-secb010e978a/web) |
| Recibir fotos de la app Fotos o varios elementos por la extensión de LC | Solo acepta una URL o un archivo | [LC #1762](https://github.com/LiveContainer/LiveContainer/issues/1762) |
| HealthKit | Dudoso: SideStore no firmaba esos entitlements | [LC #812](https://github.com/LiveContainer/LiveContainer/issues/812) |

---

## 5. Qué hay que comprobar en el iPhone real

Requisitos previos: iPhone 13 Pro Max con iOS 27, **LC nightly** (del 22-ago-2026 o posterior; la versión estable 3.8.0 está obsoleta: [releases](https://github.com/LiveContainer/LiveContainer/releases/tag/nightly)), AllThis en el **modo normal** de LC (no multitarea), «Fix Local Notification» activado y el registro técnico ya instalado. Anotar cada resultado en `docs/IOS_PARITY_MATRIX.md`.

**Prueba de humo, unas horas, antes de programar lo grande**

1. **Enlace de lanzamiento:** el enlace que calcula AllThis es idéntico al de «Copy Launch URL». Abrir `livecontainer-launch…&open-url=` con AllThis cerrada, con AllThis abierta y con otra app invitada abierta. Comprobar que llega a `onOpenURL` aunque exista `QuickActionSceneDelegate`. Comprobar si «Abrir URL» pide confirmación la primera vez.
2. **EventKit en LC:** aparece el diálogo de Recordatorios a nombre de LC. Se crea la lista. Un atajo manual añade un recordatorio con notas y AllThis lo lee (notas, id, `creationDate`), lo completa y le vacía las notas.
3. **Wallet:** con cada tarjeta española (Kutxabank, Revolut) y el iPhone **bloqueado**, ¿salta la automatización? ¿Qué comercio e importe llegan? ¿Hay tiempos de espera agotados o importes 0? ¿«Añadir recordatorio nuevo» pide confirmación?
4. **Notificación (iOS 27):** con la app real de cada banco, ¿aparece «Ejecutar inmediatamente»? Contar cuántas veces salta en 10 avisos, con filtro y sin filtro.
5. **Avisos:** con «Fix Local Notification» apagado y encendido, ¿llega el aviso de prueba a +10 s? ¿Qué dan `requestAuthorization` y `timeSensitiveSetting`? ¿Funcionan los botones «Posponer» y «Hecho» con AllThis viva y en frío?
6. **AlarmKit:** aparece el permiso. Una alarma a 2 min suena a pantalla completa con el modo silencio, el iPhone bloqueado y LC cerrado a la fuerza. Repetir con «No molestar», con la pantalla desbloqueada y con otra app. Comprobar que se cancela al borrar la cuenta atrás y qué pasa tras la renovación de 7 días de SideStore.

**Por función**

7. **Coche:** existe «Desconecta» en Bluetooth o CarPlay en iOS 27 y se ejecuta bloqueado. «Obtener ubicación actual» devuelve coordenadas bloqueado y sin GPS (garaje). ¿Sale la latitud con coma decimal?
8. **Repetitivos:** dejar AllThis cerrada 4 días con un medicamento sin fecha de fin y una rutina de lunes a viernes, y comprobar que llegan. ¿Ve `getPending` los avisos de otras apps de LC? Lugares: ¿llega el aviso de salir de casa (radio de 150 m, alejarse 500 m) con AllThis cerrada?
9. **Carpeta de copias:**
   - Elegir con «(Legacy) Fix File Picker» apagado una carpeta de iCloud Drive y otra de «En mi iPhone».
   - Escribir, cerrar LC, reabrir y volver a escribir. Repetir tras la renovación de SideStore y desde LC2.
   - Ver si funciona `trashItemAtURL`.
   - Comprobar que los selectores que ya existen (PDF e importación) funcionan sin esa opción.
   - Copia y restauración de 300 MB o más.
10. **Drive:** «Conectar con Google» vuelve con el código dentro de LC. Se ven las copias de Android en `appDataFolder`. Subir más de 20 MB saliendo de la app y otra vez cerrando LC a la fuerza. Revocar el permiso y ver «Volver a conectar». El Llavero sobrevive a la renovación de SideStore.
11. **Compartir:** PDF desde Archivos («En mi iPhone» e iCloud Drive), en frío y con la app abierta. PDF desde Mail o WhatsApp (se espera que llegue vacío). Enlace de Safari en frío y con la app abierta. Contar cuántos App IDs consume «Keep App Extensions».
12. **Notas de voz:** importar `.m4a` y `.zip` con y sin Fix File Picker. `.opus` y `.ogg` de WhatsApp deben rechazarse con aviso. Transcribir una nota de más de 1 min.
13. **IA:** MLX carga su metallib dentro de LC (también con el 0,6B). `os_proc_available_memory` con y sin «increased-memory-limit». Memoria máxima, tokens por segundo y calidad en español del 1,7B. Cambiar de modelo varias veces sin que se cierre.
14. **Fotos:** permiso completo a nombre de LC. Contar capturas con PhotoKit. `deleteAssets` muestra la alerta de iOS y la foto va a «Eliminado». ¿Existe la clave `fileSize` en iOS 27? Activador «Captura de pantalla» de iOS 27.
15. **Widget de Scriptable:** abre en iOS 27. Archivos muestra la carpeta de AllThis en LC. El marcador de **carpeta** se resuelve dentro del widget, sigue funcionando tras reescribir el archivo y con el iPhone bloqueado. Tocar el widget abre la sección correcta.
16. **Accesos:** el control «Atajo» del Centro de control y de la pantalla bloqueada, y «Tocar atrás», abren AllThis en frío. Ojo con el fallo de iOS 26 en que el control abre la app Atajos ([Apple Community](https://discussions.apple.com/thread/256156511)).
17. **Descargas:** 347 MB con el iPhone bloqueado. Cambiar a otra app de LC (LC hace SIGKILL) y volver. Cerrar a la fuerza. «Solo Wi-Fi» sin Wi-Fi debe quedarse esperando.
18. **Pantalla privada:** grabar desde el Centro de control con un diálogo y el teclado abiertos. Duplicar por AirPlay. Grabación iniciada antes de abrir AllThis. Isla Dinámica expandida. El desenfoque del selector de apps, que tampoco se ha probado nunca.
19. **Voz:** micrófono y Speech en el modo normal (en directo y en el dispositivo). Comprobar que en el modo multitarea falla y se avisa.
20. **Traductor:** descargar ca y es, y traducir en modo avión. Cerrar LC y comprobar que los modelos siguen. Medir cuánto crece la IPA.
21. **Diagnóstico:** forzar un `error()` de Kotlin y ver `ultimo-cierre.txt`. Comprobar que una `NSException` sale en la hoja de error de LC. Ver con `ios syslog` (go-ios) las líneas que empiezan por «AllThis».
22. **Contactos:** `CNContactPickerViewController` se abre y devuelve el contacto dentro de LC. Llega **un solo** aviso de cumpleaños.
