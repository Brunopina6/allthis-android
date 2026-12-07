# AllThis para iPhone

Versión de prueba 0.5, en la rama `ios`. La app de Android no cambia: no depende de nada de esta carpeta.

## Cómo está hecha

- **`ios-shared/`**: módulo Kotlin Multiplatform con Compose Multiplatform. Compila para iPhone (arm64), para el simulador y para escritorio; el escritorio solo sirve para las pruebas en Windows.
- **Sin copias del código de Android.** La tarea `syncAndroidShared` compila los mismos archivos que usa Android:
  - `core-designsystem`: temas, colores, tarjetas, campos, iconos y cápsulas.
  - El árbol de módulos de `core-common` (`NodeTree`, `ModuleCatalog`, `HomeTiles`).
  - Los estilos del Inicio (`feature-dashboard/NodeStyle.kt`).
- **Lo propio del iPhone** está en `iosMain`, con una pieza por función:
  - Avisos: UserNotifications.
  - Ubicación: CoreLocation.
  - Cámara y QR: AVFoundation y Core Image.
  - Grabadora y transcripción: AVFAudio y Speech.
  - Escáner: VisionKit.
  - PDF: PDFKit.
  - Fotos: PhotosUI.
  - Face ID: LocalAuthentication.
  - Red: NSURLSession.

  En `desktopMain` cada pieza tiene una versión simulada, para que las pruebas de Windows pulsen las pantallas de verdad.
- **Registros (`Records.kt`, `RecordSpecs.kt`):** siguen el mismo planteamiento que `LifeRecord` en Android. Cada sección describe sus campos, su etiqueta de estado, su resumen y su aviso, y una sola pantalla las muestra todas.
- **`iosApp/`**: contenedor SwiftUI mínimo y `project.yml` de XcodeGen, con los permisos y su explicación (ubicación, cámara, micrófono, voz, fotos y Face ID). El `.xcodeproj` se genera y no se guarda en el repositorio.
- **`.github/workflows/ios.yml`**: en macOS genera `AllThis-ios.ipa` **sin firmar** y prueba la app en un iPhone simulado.
  - Solo se ejecuta a mano o al subir cambios de iPhone a la rama `ios`.
  - En el plan gratuito, cada minuto de macOS cuenta como diez.
- **`-Pallthis.iosOnly=true`**: Gradle configura solo `:ios-shared`, así que el Mac de GitHub no necesita el SDK de Android.

## Qué hay en la 0.5

| Área | En iPhone |
|---|---|
| Inicio, temas, Notas, Tareas, Finanzas, cuentas atrás, agenda y compra | Hecho (0.1–0.3) |
| Avisos de tareas y cuentas atrás; copia de seguridad (exportar, e importar sin borrar nada) | Hecho (0.4) |
| **Registros**: las ~30 secciones de Android (ver la lista debajo de la tabla) | Hecho: etiqueta de estado, resumen, buscador, «hecho hoy», historial y aviso cuando toca |
| Fichaje y horas: entrada y salida, pausas, corrección a mano, horas por día y por semana, jornada y CSV | Hecho |
| Resumen diario: hoy y mañana, y aviso cada mañana si lo activas | Hecho |
| Temporizadores: varios a la vez, Pomodoro, pausar, +1 minuto y aviso con la app cerrada | Hecho |
| Calculadoras: básica y científica, porcentajes, IVA, repartir la cuenta, unidades y monedas del BCE | Hecho |
| Calculadora de trayecto, con el precio del último repostaje | Hecho |
| Gasolineras: precios oficiales del Ministerio, cerca de mí o por municipio o código postal, colores por precio, abierta o cerrada e ir con Mapas | Hecho |
| Recarga eléctrica: puntos de OpenStreetMap con potencia, conectores y precio si se conoce | Hecho, con reintentos si los servidores están saturados |
| Aparcamiento: «Aparcar aquí» guarda la ubicación y «Cómo volver» abre Mapas a pie | Hecho |
| Lugares: aviso al llegar o al salir, y al salir de casa si queda compra pendiente. iOS lo vigila aunque la app esté cerrada | Hecho |
| Leer códigos QR y de barras (cámara o foto): vista previa antes de abrir nada, contraseña Wi-Fi oculta, historial y favoritos | Hecho |
| Generar QR (web, texto, Wi-Fi, contacto, correo, teléfono, SMS y evento) y compartir la imagen | Hecho, con un generador propio comprobado con ZXing |
| Grabadora: notas de voz, escuchar, renombrar, compartir y transcribir en el propio iPhone | Hecho |
| Escanear a PDF con el escáner de iOS | Hecho |
| PDF e imágenes: unir, sacar páginas, comprimir y quitar la ubicación de una foto | Hecho, sin firma visual todavía |
| File Finder: buscar en GitHub o pegar un enlace; versiones y archivos por sistema; favoritos e historial | Hecho, sin descargas verificadas ni avisos de versión nueva |
| IPTV Analyzer: importar M3U (archivo o pegado), vista previa, credenciales ocultas, grupos, buscador y favoritos; comprobar hasta 30 canales y exportar sin credenciales | Hecho, sin leer listas desde una foto |
| Bloqueo con Face ID o el código, al abrir y al volver a la app | Hecho |
| Asistente con IA local, traductor y CyberLab | Todavía solo en Android |
| CleanDroid, avisos del banco y Device Tools | «No disponible en iPhone», con el motivo |
| Copia en Google Drive | Pendiente: hace falta un ID de cliente OAuth de tipo iOS en Google Cloud, que crea la propietaria |

Secciones de Registros:
- **Hábitos y metas:** rutinas, gestiones, «¿cuándo fue la última vez?», hábitos con racha, objetivos, bandeja de ideas y diario.
- **Dinero y trabajo:** documentos, dinero prestado, suscripciones y presupuestos, y trabajo (turnos y nóminas).
- **Coche:** vehículos, repostajes, trayectos y aparcamiento.
- **Casa:** inventario, «¿dónde está?», cosas prestadas, suministros, despensa con caducidad, recetas, menú, plantas con riego, pedidos y precios.
- **Personas:** personas, regalos, mascotas y contactos.
- **Salud y viajes:** medicinas y citas, emergencia, ciclo y viajes.

**Datos:**
- Se guardan en un JSON dentro de la carpeta de la app, con escritura atómica y protección `NSFileProtectionComplete`: iOS cifra el archivo mientras el iPhone está bloqueado.
- Las notas de voz, los escaneos y los PDF van en la carpeta `Documentos/` de la app. La copia de seguridad JSON no los incluye; se comparten uno a uno.
- Si el archivo no se puede leer, la app guarda una copia `allthis.json.ilegible-…` y avisa, y no escribe nada encima. No se borra nada.
- La ubicación solo se pide al pulsar «Cerca de mí», «Aparcar aquí» o «Añadir el sitio donde estoy». No se guarda ningún recorrido.

## Instalarla en el iPhone desde Windows

La propietaria la usa dentro de **LiveContainer**, firmado con el certificado de **SideStore** (Apple ID gratuito):

1. Descarga `AllThis-ios.ipa` de la release `v0.9.22` en GitHub, o del artefacto **AllThis-ios** en Actions › iOS.
2. En el iPhone, ábrelo con LiveContainer e instálalo. Si instalas una versión nueva encima, los datos se conservan.
3. Si LiveContainer dice «firma no válida», renueva el certificado en SideStore y vuelve a importarlo en LiveContainer.
4. Los permisos de cámara, micrófono, ubicación y avisos los concede iOS a LiveContainer. Si una función dice «sin permiso», actívalo en *Ajustes del iPhone › LiveContainer*.

También funciona con Sideloadly. No se debe usar el mismo Apple ID con Sideloadly y SideStore a la vez.

## Pruebas

- **`./gradlew :ios-shared:desktopTest` (Windows): 79 pruebas, todas pasan.** Pulsan y escriben en las pantallas con el mismo código de la app:
  - `IosFlowTest` (12): notas, guardado al volver, borrar con confirmación, tareas, finanzas, tema, espacios, gesto de volver y aviso si los datos no se leen.
  - `RecordsTest` (11):
    - Que cada sección existe en el árbol de Android.
    - Riego, racha, cumpleaños del 29 de febrero, ciclo y caducidad con aviso.
    - «Hecho hoy», crear y regar una planta, y marcar como gastado.
    - Aparcar aquí y el enlace desde Finanzas.
  - `ToolsTest` (10): calculadora, unidades, trayecto, fichaje con pausas y semanas, temporizadores con aviso, resumen diario y monedas.
  - `MobilityTest` (8): listado del Ministerio con la forma real de su respuesta, búsqueda por radio y por código postal, horarios, distancias y puntos de recarga, también sin conexión.
  - `RemindersBackupTest` (8), `OnlineTest` (6), `IosAppTest` (6), `MediaTest` (5) y `OrganizerTest` (2).
  - `QrTest` y `QrScreensTest` (6). El generador se lee con ZXing, desde la versión 1 hasta 2.000 caracteres.
  - `PlacesLockTest` y `LockBackgroundTest` (5).
- **`./gradlew :ios-shared:compileKotlinIosArm64 :ios-shared:compileKotlinIosSimulatorArm64`** compila en Windows todo lo del iPhone (`kotlin.native.enableKlibsCrossCompilation`). El enlace final y la app solo se hacen en macOS.
- **iPhone simulado** (Actions «iOS», trabajo «simulador»): recorre notas, gesto de volver, tareas, finanzas, avisos, exportar copia, tema Neón y datos tras cerrar y reabrir. Pasó con la 0.4 y con las gasolineras de la 0.5.

## Límites conocidos

- **El 7-dic GitHub dejó de arrancar los trabajos de macOS** («recent account payments have failed or your spending limit needs to be increased»).
  - Mientras no haya minutos, no se genera la IPA ni se prueba en el simulador.
  - El código de iPhone sí compila en Windows y las pruebas pasan.
  - Se puede esperar al mes siguiente o subir el límite de gasto; lo decide la propietaria.
- Cámara, micrófono, escáner, Face ID y avisos por lugar **no se pueden probar en Windows ni en el simulador**. Hay que probarlos en el iPhone real.
- La copia en Google Drive no está porque falta el ID de cliente OAuth de iOS. Mientras tanto, usa «Exportar copia» y guárdala en Archivos o en la app de Google Drive.
- Los datos no se sincronizan con Android.
