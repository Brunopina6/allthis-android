# AllThis para iPhone

Versión de prueba 0.6, en la rama `ios`. La app de Android no cambia: no depende de nada de esta carpeta.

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

## Qué hay en la 0.6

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
| PDF e imágenes: unir, sacar páginas, comprimir, firmar (firma dibujada, con fecha opcional) y quitar la ubicación de una foto | Hecho. Al firmar, la página firmada se rehace (sigue siendo texto) y el resto no se toca |
| File Finder: buscar en GitHub o pegar un enlace; versiones y archivos por sistema; favoritos e historial | Hecho, sin descargas verificadas ni avisos de versión nueva |
| IPTV Analyzer: importar M3U (archivo o pegado), vista previa, credenciales ocultas, grupos, buscador y favoritos; comprobar hasta 30 canales y exportar sin credenciales | Hecho, sin leer listas desde una foto |
| Bloqueo con Face ID o el código, al abrir y al volver a la app | Hecho |
| Traductor con la traducción de Apple (iOS 18 o posterior), en el propio iPhone | Hecho (0.6). Los idiomas se descargan la primera vez que iOS lo pide |
| Asistente: organizar un texto en tareas, notas y enlaces, buscar en tus datos y resumir el día | Hecho (0.6) con reglas. Con «IA en el iPhone» (modelo local Qwen3 0,6B con MLX, descarga verificada) también con IA, sin enviar nada a la nube; ver «IA en el iPhone» más abajo |
| CyberLab: contraseñas y frases, inspector de URL y QR, huella SHA-256 y tipo real de archivos | Hecho (0.6). Desde el 10-dic, también «Mi Wi-Fi» (datos de la Wi-Fi con la IP del router; aparatos de TU red con Bonjour, toque suave y NetBIOS, guardados por red y con alias; ping, traceroute y Wake-on-LAN), «Consultas» (DNS, RDAP, cabeceras, CVE e IPv6) y «Utilidades» (subredes, decodificadores y huellas). iOS no deja leer la MAC de otros equipos, el nombre de la Wi-Fi sin un permiso de pago, capturar tráfico ni inspeccionar apps |
| **Traer los datos de Android** desde la copia cifrada `.allthis` | Hecho (0.6): Ajustes › Traer de Android, o restaurando una copia de Android desde Google Drive |
| CleanDroid → CleanThis, avisos del banco y Device Tools | CleanThis solo limpia los archivos de AllThis (límite de iOS); los avisos del banco no se pueden leer (límite de iOS, con CSV y `allthis://gasto` como alternativa); Device Tools hecho: ADB por la red en modo clásico y con la «Depuración inalámbrica» de Android 11+ |
| Copia en Google Drive (cifrada, las 5 últimas; ve también las copias de Android) | Hecha, pero inactiva hasta poner el ID de cliente OAuth de tipo iOS (`GoogleDrive.CLIENT_ID`) |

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
- La ubicación solo se pide al pulsar «Cerca de mí», «Aparcar aquí» o «Añadir el sitio donde estoy», o al abrir el enlace `allthis://aparcar` (atajo «al desconectar el coche»). No se guarda ningún recorrido.

## Atajo: guardar dónde aparcas al bajar del coche

iOS no deja a ninguna app detectar en segundo plano que se desconecta el Bluetooth del coche (Android sí). Lo hace la app **Atajos** con una automatización que abre el enlace `allthis://aparcar`:

1. Atajos › pestaña **Automatización** › **+** › **CarPlay** › **Se desconecta**. Si el coche no tiene CarPlay: **Bluetooth**, elige el del coche y **Se desconecta**.
2. Marca **Ejecutar inmediatamente** (si no, iOS pregunta cada vez).
3. Añade la acción **Abrir URLs** con `allthis://aparcar`. Opcional: una nota, `allthis://aparcar?nota=Planta%20-2`.

Qué hace AllThis al recibirlo (`IncomingLinks` → `Incoming.Park`, pantalla en `ui/Inbox.kt`):
- Pide la ubicación una vez (la primera vez iOS pide permiso).
- **Si hay ubicación**, guarda el aparcamiento y lo enseña: «Aparcamiento guardado», con la hora y las coordenadas, «Ver aparcamiento» y **«Deshacer»**. El aparcamiento anterior sin recoger pasa a «Recogido»; no se borra.
- **Si no hay ubicación** (sin permiso, sin señal…), **no guarda nada** y lo dice con el motivo y «Reintentar».
- Volver a esa pantalla no lo guarda otra vez.

Dentro de LiveContainer, `allthis://` no llega a la app: usa `livecontainer://open-url?url=` con el enlace en Base64, como se explica en *Atajos de Apple* dentro de la app, y ten AllThis abierta en LiveContainer.

## Instalarla en el iPhone desde Windows

La propietaria la usa dentro de **LiveContainer**, firmado con el certificado de **SideStore** (Apple ID gratuito):

1. La IPA se compila en GitHub (artefacto **AllThis-ios** en Actions › iOS) y se guarda en el PC, en `ipa/<versión>/`. No se publica en releases.
2. En el iPhone, ábrelo con LiveContainer e instálalo. Si instalas una versión nueva encima, los datos se conservan.
3. Si LiveContainer dice «firma no válida», renueva el certificado en SideStore y vuelve a importarlo en LiveContainer.
4. Los permisos de cámara, micrófono, ubicación y avisos los concede iOS a LiveContainer. Si una función dice «sin permiso», actívalo en *Ajustes del iPhone › LiveContainer*.

También funciona con Sideloadly. No se debe usar el mismo Apple ID con Sideloadly y SideStore a la vez.

## Pruebas

- **`./gradlew :ios-shared:desktopTest` (Windows): 110 pruebas, todas pasan.** Pulsan y escriben en las pantallas con el mismo código de la app:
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
  - `AndroidImportTest` (8): descifra una copia hecha como en Android (comprobado con Java), convierte cada tabla, no duplica al repetir, contraseña mala y copia dañada.
  - `CyberLabTest` (10): punycode, porcentajes, IP y SHA-256 comparados con Java; avisos de URL como en Android; generador sin sesgo.
  - `DriveTest` (4), `PdfSignTest` (3), `TranslateTest` (3) y `AssistantTest` (3).
- **`./gradlew :ios-shared:compileKotlinIosArm64 :ios-shared:compileKotlinIosSimulatorArm64`** compila en Windows todo lo del iPhone (`kotlin.native.enableKlibsCrossCompilation`). El enlace final y la app solo se hacen en macOS.
- **iPhone simulado** (Actions «iOS», trabajo «simulador»): recorre notas, gesto de volver, tareas, finanzas, avisos, exportar copia, tema Neón y datos tras cerrar y reabrir. Pasó con la 0.4 y con las gasolineras de la 0.5.

## Límites conocidos

- El repositorio es público desde el 7-dic, por petición de la propietaria, para que GitHub compile macOS gratis. La IPA no se sube a releases.
- Cámara, micrófono, escáner, Face ID y avisos por lugar **no se pueden probar en Windows ni en el simulador**. Hay que probarlos en el iPhone real.
- La copia en Google Drive necesita un ID de cliente OAuth de tipo iOS del proyecto de Google Cloud de AllThis (mismo proyecto que Android, para ver sus copias). Mientras no esté, la tarjeta lo dice y se puede usar «Exportar copia cifrada».
- El traductor necesita iOS 18 o posterior; la primera vez iOS pide descargar los idiomas.
- La IA local (MLX) no se ha probado aún en el iPhone real: falta ver que MLX carga dentro de LiveContainer, la velocidad y la memoria. Desde esta versión la app pide iOS 17 o posterior.
- Al firmar un PDF, la página firmada pierde enlaces y anotaciones propias (el texto se conserva); las demás páginas no cambian.
- Los datos no se sincronizan con Android.

## IA en el iPhone (Asistente)

Equivale al motor de IA de Android, con MLX Swift en lugar de LiteRT-LM (detalle en `IOS_TECH_DECISIONS.md`).

1. Abre **Asistente**. La tarjeta «IA en el iPhone» dice el modelo (Qwen3 0,6B en 4 bits), su tamaño (346,9 MB) y su licencia (Apache 2.0).
2. Pulsa **Descargar el modelo** y confirma. Mejor con Wi-Fi. Se ve el progreso en MB, el porcentaje, la velocidad y lo que queda; «Cancelar» lo para.
3. Cada archivo se comprueba con SHA-256 antes de guardarlo. Si algo falla, vuelve a pulsar «Descargar»: lo ya comprobado no se vuelve a bajar.
4. Con el modelo descargado aparecen «Organizar con la IA del iPhone», «Responder con la IA del iPhone» (en Preguntar) y «Resumir con la IA del iPhone» (en Mi día). La primera vez tarda un poco más porque carga el modelo en memoria; «Detener» corta la respuesta.
5. Lo que propone la IA solo se muestra: en Organizar se revisa y se guarda con «Guardar lo marcado»; las fechas las calcula la app. Sigue estando «Organizar solo con reglas».
6. Al salir del Asistente se libera la memoria. «Borrar modelo» quita los 346,9 MB.

El texto se procesa en el iPhone y no se envía a la nube; solo se descarga el modelo desde Hugging Face cuando tú lo pides. En el iPhone simulado y en el ordenador no hay motor: la tarjeta lo dice y el Asistente funciona con reglas, como antes.
