# Revisión de Herramientas: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, las Herramientas de Android con el iPhone
(`ios-shared/src/commonMain/kotlin/com/allthis/ios/`). Las herramientas revisadas son:

- QR (leer y crear);
- PDF;
- traductor;
- calculadoras;
- temporizadores;
- CyberLab;
- IPTV;
- File Finder;
- CleanThis;
- el Asistente (IA).

Los módulos de Android que se han comparado son estos:

| Módulo de Android | Archivos |
|---|---|
| `core-scan` | `QrPayload`, `QrParse` |
| `core-organize` | `Calculators`, `Timers` |
| `core-iptv` | `UrlSecrets`, `IptvNormalize`, `ChannelQuery`, `M3uParser`, `M3uWriter`, `UrlPolicy`, `StreamChecker` |
| `core-finder` | `Versions`, `Follow`, `GitHub` |
| `core-cyberlab` | `PortAdvice` |
| `core-cleandroid` | `SizeFormat`, `History`, `Duplicates` |
| `feature-ai` / `core-ai` | — |
| `feature-tools` | — |

Device Tools ya tenía una revisión completa. Aquí solo se anotan sus diferencias.

**Dónde está el trabajo.**

La lógica nueva está en:

| Archivo | Contenido |
|---|---|
| `data/ToolsReview.kt` | IVA, reparto de la cuenta, pomodoro, tiempos y QR |
| `data/IptvReview.kt` | Credenciales, normalización, `#EXTINF`, estados y orden de canales |
| `data/FinderVersions.kt` | Versiones, arquitecturas y seguimiento |
| `data/CleanReview.kt` | Tamaños, historial de limpiezas y duplicados |

Se han cambiado estos archivos de datos: `data/Tools.kt` (calculadora, unidades y temporizadores), `data/Qr.kt`, `data/Finder.kt` (M3U, canal y lista), `data/FinderDownloads.kt`, `data/CyberNet.kt`, `data/CyberFiles.kt`, `data/Models.kt`, `data/Store.kt`, `data/Reminders.kt` y `data/AndroidImport.kt`.

Las pantallas están en:

| Archivo | Contenido |
|---|---|
| `ui/Qr.kt` | QR |
| `ui/ToolsReview.kt` | Temporizadores y calculadoras |
| `ui/IptvReview.kt` | Lista IPTV abierta |
| `ui/Online.kt` | File Finder |
| `ui/CleanThis.kt` | CleanThis |
| `ui/Assistant.kt` | Asistente |

Las pruebas están en `HerramientasRevisionTest.kt`. Usan los mismos casos que estas pruebas de Android, adaptados a los nombres del iPhone:

- `CalculatorsTest`
- `TimersTest`
- `QrCodesTest` (sin la parte de ZXing, que ya cubre `QrTest`)
- `ChannelQueryTest`
- `M3uParserTest`
- `SecretsAndOcrTest`
- `VersionsTest`
- `SizeReviewHistoryTest`

Además, la prueba importa una copia de Android con `qr_history` y `tool_timers` y comprueba que los datos antiguos se siguen leyendo.

**Leyenda:**

- ✅ igual que Android
- 🆕 añadido en esta revisión
- 🟡 parcial (se dice qué falta)
- ➖ no aplica o es un límite de iOS

**Cómo se guardan los datos nuevos.** Solo hay campos nuevos con valor por defecto. No se ha borrado ni renombrado nada, y los datos antiguos se leen igual, como comprueba `datosAntiguosSeSiguenLeyendo`.

| Dónde | Campos nuevos |
|---|---|
| `QrItem` | `label`, `format` |
| `TimerItem` | `kind` («timer» o «pomodoro»), `workMin`, `breakMin`, `longBreakMin`, `rounds`, `phase`, `round` |
| `Channel` | `tvgId`, `tvgName`, `altNames`, `altLogos`, `lastState`, `lastAt`, `latencyMs`, `history` (lista de `ChannelCheck`: fecha, estado y latencia, sin la URL; hasta 10) |
| `CyberSaved` | `markdown` (vacío en los informes de antes, que se exportan con su texto) |
| `Playlist` | `localNetwork`, `checkedAt`; 🆕 9-dic: `epg` (guías de la cabecera, vacío por defecto) y `permission` («Tengo permiso», falso por defecto) |
| `AppData` | `ecbCache`, `ecbCacheAt`, `cleanHistory` (lista de `CleanRecord`: solo cifras, sin rutas) |

**Copia de Android.**

La copia de Android (`BackupEngine`) lleva estas tablas de Herramientas: `qr_history` y `tool_timers`. Antes se perdían tres cosas:

- el nombre puesto a cada código;
- su formato (EAN-13…);
- el plan de los pomodoros, que llegaban como temporizadores simples.

Ahora se importan las tres, y las filas `isDemo` siguen sin importarse.

Estos datos no van en la copia de Android, así que no hay nada que traer:

- listas IPTV;
- favoritos y descargas de File Finder;
- historial de CleanThis;
- ajustes de IA.

## QR: leer y crear

| Android | iPhone | Estado |
|---|---|---|
| Leer con la cámara y desde una foto (QR y códigos de barras) | VisionKit y Vision | ✅ |
| Ver el contenido antes de abrir nada; contraseña Wi-Fi oculta hasta «Mostrar» | Igual | ✅ |
| Abrir solo enlaces http(s); avisar de http sin cifrar | `QrInfo.safeUrl`, `insecureHttp`. No hay un diálogo extra al abrir: la URL se enseña antes | ✅ |
| Copiar y compartir (sin compartir los que llevan contraseña) | `compartir-qr` | 🆕 |
| Guardar en la bandeja de entrada | `bandeja-qr` (`captureInbox`) | 🆕 |
| Historial con filtros Todo, Favoritos, Leídos y Creados, y buscador | `QrHistory.filter`; el buscador aparece con más de 5 códigos | 🆕 |
| Favoritos, renombrar y borrar con confirmación | Estrella, `nombre-qr`, `ConfirmDelete` | 🆕 |
| Vaciar el historial conservando los favoritos | `Store.clearQrHistory`, `vaciar-qr` | 🆕 |
| No guardar lo que se lee (ajuste) | Interruptor en la propia pantalla (`qrHistory`) | ✅ |
| Crear texto, web, Wi-Fi, contacto, correo, teléfono, SMS y evento | Igual. Las cadenas son las de `QrPayload` de Android, con escapes Wi-Fi y vCard, `mailto` codificado y fechas de iCalendar | ✅ |
| Wi-Fi: seguridad WPA, WEP o sin contraseña, y red oculta | Chips y conmutador | 🆕 |
| Contacto con empresa; evento de día completo o con hora de inicio y de fin | Campos nuevos (`qr-inicio`, `qr-fin`, `qr-todo-el-dia`) | 🆕 |
| Avisos de validación (correo no válido, fin antes del inicio, más de 1000 caracteres…) | `qr-aviso` | 🆕 |
| Ver como QR y compartir la imagen | Igual | ✅ |
| Formato leído (EAN-13…) guardado | `QrItem.format`; llega también de Android | 🆕 |

## Calculadoras

| Android | iPhone | Estado |
|---|---|---|
| Calculadora básica y científica (sin, cos, tan, ln, log, √, π, e, ^, %) en grados o radianes | Mismo analizador (`Calc.eval`). Incluye multiplicación implícita y −2^2 = −4. Da error en √ de un negativo, tan(90), ln o log ≤ 0, dos puntos y funciones desconocidas | 🆕 |
| Formato español sin ceros sobrantes, con notación «1,5×10^15» que se puede seguir usando | `Calc.format` | 🆕 |
| Copiar el resultado | `copiar-resultado` | 🆕 |
| Porcentajes: X % de Y, qué % es, descuento y subida o bajada | Se añade «Subida o bajada» (`Money.change`) | 🆕 |
| IVA desde la base o desde el total, al céntimo (21, 10, 4 y 0 %) | `Vat` en céntimos, que cuadra exacto | 🆕 |
| Repartir la cuenta con propina, al céntimo | `SplitBill`; los céntimos sobrantes se reparten de uno en uno | 🆕 |
| Unidades: longitud, peso, volumen, superficie, velocidad, temperatura, datos, tiempo y consumo | Mismas unidades y factores que `MeasureUnit`: milla náutica, taza, cucharada, KB decimal, GiB y el grupo «Tiempo» | 🆕 |
| Monedas con tipos del BCE | Igual, más una caché sin conexión con la fecha, el botón de intercambiar y todas las monedas | 🆕 |

## Temporizadores

| Android | iPhone | Estado |
|---|---|---|
| Varios a la vez, con aviso aunque la app esté cerrada | Notificación local | ✅ |
| Pausar, seguir, +1 min, reiniciar y «Otra vez» | Igual | ✅ |
| Crear sin empezar y accesos de 1 a 60 min | `crear-temporizador`, chips | 🆕 |
| Editar nombre y duración (h/m/s) | `TimerEditScreen` | 🆕 |
| Pomodoro: concentración, descanso y descanso largo tras la última ronda, con un plan editable | `Pomodoro.next` y `Store.addPomodoro`/`nextPhase`/`resetPomodoro`; aviso «… terminado» | 🆕 |
| Borrar con confirmación | «Quitar temporizador» | 🆕 |
| «Crear sin empezar» con una duración no válida | Corregido: con los minutos vacíos, a 0 o de más de 24 h el botón cerraba la app (no se puede desactivar y forzaba un valor nulo). Ahora no crea nada. Con 0 o más de 24 h se ve «Elige una duración entre 1 segundo y 24 horas.» (`MejorasHerramientasTest`). Con el campo vacío, hasta la 2.ª ronda del 9-dic el toque no enseñaba ningún aviso; ahora sale «Escribe cuántos minutos: entre 1 segundo y 24 horas.» al pulsar (`TimerMath.durationWarning`; `FuncionesHerramientasTest.crearSinEmpezarConMinutosVaciosEnsenaElAviso`, que falló con el código anterior) | 🆕 9-dic |
| Formato de tiempos (1:02:05, «1 h 30 min») | `TimerMath` | 🆕 |

## PDF

| Android | iPhone | Estado |
|---|---|---|
| Unir varios PDF | `PdfMergeList`: se añaden sin repetir (hasta 30), se suben, se bajan o se quitan, y se unen con «Unir N PDF» | 🆕 |
| Sacar páginas por rangos («1-3, 5, 8-») | `PageRanges.parse` | ✅ |
| Comprimir (Android: calidades de 150 y 100 ppp; no guarda si pesa más) | `PdfQuality`: «Buena calidad» (150 ppp, JPEG 0,75), «Más ligero» (100 ppp, 0,6) y «Mínimo» (72 ppp, 0,45), con PDFKit. Si no pesa menos que el original, se borra y no se guarda | 🆕 |
| Firma dibujada con página, posición, tamaño y fecha | `PdfSign`, `SignPdf.kt` (`PdfSignTest`) | ✅ |
| Quitar la ubicación de fotos (Android: hasta 30 a la vez, guarda en la galería) | Hasta 30 a la vez (`PhotoClean`); las copias se abren juntas en la hoja de compartir, desde donde se guardan en Fotos | 🆕 |
| Guardar donde elija la persona | Va a los archivos de AllThis y se comparte desde ahí (lo normal en iOS) | ➖ |

## Traductor

| Android | iPhone | Estado |
|---|---|---|
| Traducir sin conexión, detectar el idioma e intercambiar | Traducción de Apple (iOS 18 o posterior) | ✅ |
| Texto de una foto (OCR) y copiar o compartir | Vision | ✅ |
| Todos los idiomas de ML Kit, entre ellos catalán y gallego | 20 idiomas. Apple Translation no ofrece catalán ni gallego | ➖ |
| Marca «Descargado», descargar «Con Wi-Fi» y borrar idiomas | iOS gestiona los modelos en su propia hoja y en Ajustes › Apps › Traducir. No hay API para listarlos ni borrarlos | ➖ |

## CyberLab

| Android | iPhone | Estado |
|---|---|---|
| Puertos comunes de un equipo propio: lista corta, de 4 en 4 | 33 puertos, la misma tabla que `PortAdvice`. Faltaban 25, 110, 143, 2323, 3306, 5432, 6379, 7547, 8009, 8883, 9000 y 27017 | 🆕 |
| Hash de archivo, tipo real (bytes mágicos), TLS, contraseñas, URL y QR | Ya estaban (`CyberLabTest`, `ToolsParityTest`). El tamaño de archivo usa ahora `SizeFormat` | ✅ |
| Lista de puertos libre («22, 80, 8000-8100», hasta 1024) | No: solo la lista corta, por la norma de no hacer barridos | ➖ |
| Diagnóstico de conexión (red → DNS → HTTPS) | `ConnectionDiagnosis` con el tiempo de cada paso; se para en el primer fallo y da un consejo. Solo una consulta DNS y una petición HEAD. Sin el paso de la puerta de enlace: iOS no la da a las apps | 🆕 |
| Puertos cerrados o filtrados, aviso de fuera de la subred, lectura de banners | `PortState` (abierto, cerrado = el equipo contestó que no, sin respuesta = filtrado o apagado) con resumen «1 abierto · 20 cerrados · 2 sin respuesta» y las listas de cerrados y sin respuesta; aviso «Esta IP no está en la subred de tu Wi-Fi actual» (`Subnet`, con la IP y el prefijo de en0); banner: con el puerto abierto se leen como mucho 128 bytes que el servicio mande solo en 400 ms (nunca se le envía nada) y se limpian como `Banner.clean`; sale en la pantalla y en el informe. Sigue siendo la lista corta de 33 puertos de UN equipo con IP privada (`ParidadNueveDicTest`) | 🆕 9-dic |
| Certificado: firma débil, RSA corto, autofirmado | El lector X.509 lee ahora el algoritmo de firma (nombres de Java: «SHA1withRSA»…), la clave pública («RSA 2048 bits», «EC 256 bits», «Ed25519») y si emisor y sujeto son iguales. Avisos como `CertInspector.assess`: «Autofirmado» (medio), «Firma débil (…)» con SHA-1, MD5 o MD2 (alto) y «Clave RSA corta (N bits)» por debajo de 2048 (medio). Comprobado con certificados reales de keytool (RSA 1024 con SHA-1) y con todos los de confianza de Java, que dan la misma firma y los mismos bits que Java (`ParidadNueveDicTest`) | 🆕 9-dic |
| SHA-1 y MD5; hash por bloques con progreso | `MultiHash.file`: las cuatro huellas en una lectura, a trozos de 1 MB, con progreso y cancelable. SHA-1 y MD5 llevan un aviso de que son débiles y solo sirven para comparar | 🆕 |
| Informes: 200 guardados, Markdown y «Alcance» | Hasta 200 (si está lleno no se guarda y no se borra ninguno solo). Exportar a `.md` con el formato de Android y el alcance. El informe de URL ya se puede guardar. Los informes antiguos se exportan con su texto | 🆕 |
| ARP, barrido de la red, SSID, RSSI, puerta de enlace, DNS, ping ICMP e inspección de apps o APK | iOS no da estas API a las apps (el SSID necesita un permiso especial) | ➖ |
| Niveles de riesgo legibles | Corregido: «Medio» y «Bajo» (y el aviso de huellas débiles) salían en melocotón y amarillo pastel, que sobre la tarjeta blanca de los temas claros se quedaban en 2,7:1 y 3:1. Ahora se oscurecen (o aclaran en Amatista y Neón) lo justo para llegar a 4,5:1 en los siete temas, sin cambiar de color (`ui/ToolsColors.kt`). La estrella de favorito de QR e IPTV llega a 3:1 | 🆕 9-dic |

## IPTV

| Android | iPhone | Estado |
|---|---|---|
| Importar M3U pegado, de archivo, de URL o de una foto (OCR) | Ya estaba | ✅ |
| Lector `#EXTINF` | Toma el título tras la primera coma fuera de comillas. Lee atributos con comillas dobles, simples o sin comillas, `tvg-id`, `tvg-name`, `#EXTGRP` y la guía `url-tvg` de la cabecera | 🆕 |
| Nombres y categorías limpios y unificados («Deportes» = «DEPORTES ») | `IptvNorm` | 🆕 |
| Duplicados por URL normalizada, sin perder nombres ni logotipos | `IptvNorm.dedupe` (`altNames`, `altLogos`) | 🆕 |
| Buscador sin tildes que no busca en la URL | `IptvQuery.apply` | 🆕 |
| Filtros por categoría (con número de canales), favoritos, estado y sin comprobar | Chips | 🆕 |
| Orden por nombre, categoría, importación, estado y latencia | `IptvQuery.SORTS` | 🆕 |
| Credenciales ocultas siempre (en pantalla, `toString` y registros) | `IptvSecrets`, la detección completa de `UrlSecrets`: usuario:clave@, Xtream, token, key, api_key… | 🆕 |
| Exportar sin credenciales (también en el logotipo y la guía), con `#PLAYLIST`, `tvg-id` y `tvg-name` | `M3u.export`; se cambian las comillas que romperían la línea | 🆕 |
| Exportar con credenciales solo si se pide, con aviso | `exportar-con-credenciales`, `confirmar-credenciales` | 🆕 |
| Comprobar si responden, con latencia, de 4 en 4 y cancelable | Comprueba los 30 siguientes sin comprobar y guarda el estado y la latencia | 🆕 |
| No conectar con la red local ni con el propio teléfono salvo «Es un equipo de mi red» | `IptvState.precheck`, `red-local` | 🆕 |
| Historial de las 10 últimas comprobaciones por canal | `IptvHistory` (`Channel.history`); se ve al tocar el canal. Un canal de antes conserva su última comprobación | 🆕 |
| Corrección de enlaces del OCR («hxxp»…) | `IptvOcr.repair`, como `UrlExtractor.repair`, y además «h**p». Lo dudoso no se cambia | 🆕 |
| Comprobar la IP real resuelta por DNS antes de conectar (SSRF) | Se decide por el nombre o la IP escrita. iOS no da la IP resuelta antes de abrir la conexión con URLSession | ➖ |
| Abrir una lista desde otra app («Abrir con» o «Compartir») | Haría falta una extensión de compartir, y LiveContainer no ejecuta extensiones | ➖ |
| Listas con http | Necesitan la excepción de ATS del contenedor. No se ha cambiado `project.yml` | ➖ |
| «Tengo permiso para comprobar esta lista»: sin él no se hace ninguna petición | Interruptor en la lista abierta con la confirmación «¿Tienes permiso?» de Android (solo HEAD, 4 a la vez, nunca otros usuarios ni contraseñas, aviso de http sin cifrar). Se guarda en la lista (`Playlist.permission`) y la lista sale marcada «Comprobación autorizada». Antes el iPhone comprobaba sin preguntar. Las listas ya guardadas lo piden una vez | 🆕 9-dic |
| «Sin conexión: conéctate a una red para comprobar la lista» | Con `NetPath` (sin conexión no se intenta; antes todo quedaba como «No responde») | 🆕 9-dic |
| Progreso «Comprobando N de M (máximo 4 a la vez)» | Igual, mientras dura la pasada | 🆕 9-dic |
| Guía (EPG) guardada con la lista y exportada | `Playlist.epg`: antes la guía de la cabecera se perdía al guardar y el M3U exportado salía sin `url-tvg` | 🆕 9-dic |
| Nombre del archivo exportado | Como Android: solo letras, números, espacios, «_» y «-», 40 como mucho, «lista» si queda vacío (`IptvRules.fileName`). Corregido: una lista llamada «Deportes 1/2» no se podía exportar en el iPhone (la «/» impedía escribir el archivo y la app se cerraba). Además, todo lo que se comparte con nombre (`BackupFiles.share`, imagen del QR) pasa por `ShareNames.safe` | 🆕 9-dic |
| Aviso al exportar sin credenciales | «N canales llevan usuario, clave o token: al exportar sin credenciales salen con «USUARIO/CLAVE»…», como Android | 🆕 9-dic |
| «El archivo parece cortado al final» | `M3u.Parsed.truncated` (un `#EXTINF` sin dirección al final), en la vista previa | 🆕 9-dic |
| Vista previa | Corregido: el resumen (duplicados, guía, credenciales, sin categoría) salía dos veces | 🆕 9-dic |
| Listas antiguas con canales repetidos | Corregido: dos canales con el mismo enlace y nombre (listas guardadas antes de fusionar duplicados) cerraban la pantalla por claves repetidas. Ahora cada fila tiene una clave única (`IptvRules.keys`) | 🆕 9-dic |

## File Finder

| Android | iPhone | Estado |
|---|---|---|
| Buscar repositorios, ver publicaciones y descargas, y descargar con verificación | Ya estaba | ✅ |
| Pegar «usuario/repo» o un enlace de GitHub | `GitHub.repoFromLink` acepta ya «usuario/repo» tal cual y rechaza «..» | 🆕 |
| Versiones: «v2.10» > «v2.9», prereleases (dev < alpha < beta < rc), fechas, compilación y confianza | `AppVersion`, `VersionDetector`, `Arch`, `VersionSort` (data/FinderVersions.kt) | 🆕 |
| Última versión: la estable más reciente por fecha y, a igual fecha, por versión | `FinderFollow.newest` (antes: la primera que daba la API) | 🆕 |
| Avisar una sola vez de cada versión | Ya estaba: `finderSeen` y `finderLatest` | ✅ |
| Búsquedas recientes: hasta 50, sin repetir aunque cambien las mayúsculas, y borrar | `addFinderSearch`, `borrar-busquedas` | 🆕 |
| Buscar archivos dentro de las publicaciones, modos de coincidencia, filtros, orden, páginas y búsquedas guardadas | Chips «Proyectos / Archivos» en File Finder (por defecto, proyectos como antes). «Archivos» busca dentro de las publicaciones como `FederatedSearch` de Android: repositorios de 4 en 4 y sus 10 últimas publicaciones (un «usuario/repo» o un enlace de GitHub va directo y pagina sus publicaciones; los archivados se saltan salvo que sea el único); lo que llega se enseña ya, «Cancelar» deja lo que llegó y un repositorio que falla da «Resultados parciales». Coincidencia «Todas las palabras», «Exacta» y «Aproximada» con la misma puntuación que `QueryMatcher` (sin tildes, distancia de edición con transposición, desempate por versión final y descargas). Filtros como `FinderFilter`: tipo (varios), publicado en 7 días, 30 días o 1 año (sin fecha no entra), versión desde/hasta (desconocida no entra) y prereleases; orden por relevancia, fecha, nombre, versión o tamaño, ascendente o descendente, con lo desconocido al final. «Cargar más» y «Guardar esta búsqueda» con su modo, filtros y orden (`AppData.finderSaved`, vacío por defecto, entra en la copia del iPhone; repetir y quitar). Cada archivo: «Descargar» comprobada, «Favorito» y «Proyecto» (`FinderSearch.kt`, `ui/FinderFiles.kt`; `HuecosFinalesTest`) | 🆕 9-dic |
| Fuente «Enlaces manuales» del buscador (enlaces compartidos a la app) | No existe: sin extensión de compartir (LiveContainer no las ejecuta) no llegan enlaces a la app | ➖ |
| Variantes de arquitectura agrupadas en una tarjeta | Como `Grouping.variantKey` de Android: misma versión del mismo proyecto en varias arquitecturas va en una tarjeta («2 variantes: arm64-v8a, x86_64»), cada una con «Descargar» y «Favorito»; se respeta el orden elegido | 🆕 9-dic |
| Favoritos de archivos | Botón «Favorito» o «Quitar favorito» en cada archivo de una versión, como Android (la clave es el enlace de descarga). Sección «Archivos favoritos» en File Finder con proyecto, versión y tamaño, «Descargar» (con la misma comprobación SHA-256: se guarda la huella publicada) y «Quitar». Campo nuevo `AppData.finderFileFavs` (vacío por defecto), entra en la copia del iPhone. Los favoritos de proyecto siguen como estaban | 🆕 9-dic |
| Enlaces directos («Abrir con» desde el navegador) | Haría falta una extensión de compartir | ➖ |
| Comprobar en segundo plano cada X horas | Se comprueba al abrir la app, cada 6 h como mínimo. iOS no garantiza `BGAppRefreshTask` | ➖ |

## CleanThis

| Android | iPhone | Estado |
|---|---|---|
| Ver y limpiar el almacenamiento de todo el teléfono | iOS solo deja ver los archivos de la propia app | ➖ |
| Papelera antes de borrar, restaurar, y borrar definitivamente con confirmación | Ya estaba (papelera propia) | ✅ |
| Tamaños «1,5 MB», sin «1024 KB», y espacio medido antes y después | `SizeFormat`. `MagicBytes.size` daba «1024,0 KB» con 1048575 B | 🆕 |
| Historial de limpiezas (solo cifras, 60 como mucho) | `cleanHistory`: «Últimas limpiezas» y botón para borrar el historial | 🆕 |
| Duplicados por tamaño y SHA-256 | Ya estaba | ✅ |
| Lo que se libera con los duplicados y qué copia se conserva (la más antigua o la más reciente) | `CleanDupes` | 🆕 |
| Duplicados con mínimo de 64 KB, máximo de archivos, contador de ilegibles y progreso cancelable | Como `DuplicateFinder` y `DuplicateLimits` de Android: solo archivos de 64 KB o más, como mucho 4000 archivos y 8 GB comparados (primero los tamaños grandes; si se corta, lo dice); un archivo que cambia de tamaño o no se puede leer cuenta como ilegible. La nota dice «N archivos comparados por contenido · N no se pudieron leer · se alcanzó el límite…» y cuántos pequeños no se miran. «Comparando contenido: N de M» con barra y «Cancelar» (para entre archivos y entre bloques). El trabajo va en Dispatchers.Default y solo publica en `MutableStateFlow` (`DupeSearch`); la pantalla lo recoge con `collectAsState` (`CleanDupesScan.kt`; `HuecosFinalesTest`) | 🆕 9-dic |
| Revisión uno a uno con deshacer | «Revisar uno a uno» en Duplicados (`DupeReview`, como `ReviewSession` de Android): solo las copias que sobran (nunca la que se conserva ni la protegida), «Conservar» o «A la papelera», «Deshacer la última decisión», progreso y bytes elegidos. Nada se mueve hasta «Mover N a la papelera» y la confirmación de siempre; se puede restaurar desde la papelera. Sin deslizar con el dedo (solo botones, que Android también tiene) | 🆕 9-dic |
| Borrar el historial de limpiezas | Ahora pide confirmación (un toque sin querer lo borraba todo); deja claro que no se toca ningún archivo ni la papelera | 🆕 9-dic |

## Asistente (IA)

| Android | iPhone | Estado |
|---|---|---|
| Organizar texto en tareas, notas y enlaces con reglas o con el modelo local | Ya estaba | ✅ |
| Guardar la tarea con su hora | `Store.addTask(title, due, time)`; antes se perdía la hora | 🆕 |
| Cambiar entre tarea y nota antes de guardar | Botón «A nota» o «A tarea» (`cambiar-tipo-N`) | 🆕 |
| Preguntar a tus datos, «Mi día» y servidor propio (Ollama) | Ya estaba | ✅ |
| Modelos descargables con SHA-256 fijado | Qwen3 0,6B, con MLX | ✅ |
| Gemma 4 E2B | No cabe con holgura en un iPhone de 4 GB | ➖ |
| Descargar solo con Wi-Fi (activado por defecto; `setAllowedOverMetered(false)`) | Interruptor «Descargar solo con Wi-Fi» en la tarjeta «IA en el iPhone» (`AppData.aiWifiOnly`, activado por defecto). Con datos móviles no empieza (`NetPath` con `NWPathMonitor` del framework Network: datos móviles y compartir internet cuentan como «caros»; sin permisos especiales, vale en LiveContainer) y la descarga va por una sesión con `allowsCellularAccess` y `allowsExpensiveNetworkAccess` apagados (`Downloader.startUnmetered`): si se pierde la Wi-Fi, se para con un aviso en vez de seguir por datos. Android en cambio la deja «Esperando Wi-Fi» y sigue sola; en el iPhone se reintenta a mano y lo ya comprobado no se vuelve a bajar. En el ordenador, `NetPath` es un doble que fijan las pruebas (`ParidadNueveDicTest`) | 🆕 9-dic |
| Pruebas de Android: sin datos no se llama al modelo; módulos protegidos excluidos | `sinDatosNoSeLlamaAlModelo` y `lasSeccionesProtegidasNoLleganAlModelo`. Corregido: «Mi día» llamaba al modelo aunque no hubiera nada | 🆕 |
| Prueba de Android de palabras clave | Portada (`palabrasClaveSinPalabrasDePregunta`, la misma que `AiTextTest.keywordsSkipQuestionWords`), con `LlmPrompts.keywords` y las palabras vacías de `AiText`. «Preguntar» busca ya como `AiAssistant.findSources`: la pregunta entera (con todas sus palabras, vale 2) más cada palabra clave por separado (vale 1). Antes una palabra de pregunta como «tiene» traía resultados sin relación (`LlmPrompts.askSources`; `HuecosFinalesTest`) | 🆕 9-dic |

## Device Tools (solo diferencias)

| Android | iPhone | Estado |
|---|---|---|
| Pestaña «Monitor» (CPU, RAM, almacenamiento de /data y temperatura) | Igual que Android y además batería y tiempo encendido. Se actualiza a mano o cada 5 s solo mientras la pestaña está abierta (`DeviceMonitorTest`) | 🆕 |
| Resto (mando, apps, captura, consola, optimizar, archivos) | Ver `IOS_PARITY_MATRIX.md` | ✅ |

`docs/IOS.md` sigue diciendo que Device Tools no está disponible en iPhone. No lo he cambiado porque está fuera de mi sección.

## Mejoras del 9-dic (resumen)

Lógica nueva en `data/ToolsMejoras.kt` (`ShareNames`, `IptvRules`, `setPlaylistPermission`) y `ui/ToolsColors.kt` (`Contrast`); pruebas en `MejorasHerramientasTest` (11). Corregido en la 2.ª ronda del 9-dic: antes aquí ponía que las 11 fallaban con el código anterior, pero eso solo se comprobó en 5; las otras 6 cubren funciones que no existían o casos que cerraban la app, y no se vieron fallar una a una. `OnlineTest.importarComprobarYExportar` marca ahora el permiso antes de comprobar, como en Android. No hay campos nuevos en `AppData`: los dos de `Playlist` tienen valor por defecto, se leen igual en las listas guardadas y viajan en la copia del iPhone (la de Android no lleva listas IPTV).

## 🆕 Funciones nuevas (9-dic)

Segunda ronda del 9-dic. Lógica en `data/PwnedCheck.kt`, `data/SensitiveClip.kt` y `data/DoneLinks.kt`; pantallas en
`ui/ToolsFunciones.kt` (enlazadas desde CyberLab, QR, Documentos, Ajustes, la ficha de los registros y Atajos de Apple);
pruebas en `FuncionesHerramientasTest` (31, con respuestas grabadas del servicio y recorridos con la regla de Compose).

| Función | Qué hace en el iPhone | Estado |
|---|---|---|
| «¿Está filtrada?» en CyberLab › Contraseñas | Bajo «Comprobar una contraseña», el botón `pwned-comprobar` responde «Aparece 12.430 veces en filtraciones: no la uses.», «No aparece en filtraciones conocidas…», «Sin conexión…» o el código de error. Se consulta Have I Been Pwned por rangos (gratuito, sin cuenta): `GET api.pwnedpasswords.com/range/{5 primeros caracteres del SHA-1}` con `Add-Padding: true` y un agente genérico; los otros 35 caracteres se comparan en el iPhone sin distinguir mayúsculas y sin contar las líneas de relleno (cuenta 0). Nada se envía hasta pulsar y la pantalla explica qué se envía. Sin conexión (`NetPath`) no se intenta. **Mejora sobre Android** (allí no existe): falta anotarla en la matriz | 🆕 |
| Revisión en bloque de las contraseñas IPTV | Tarjeta «Contraseñas de tus listas IPTV» (`iptv-credenciales`) en la misma pestaña, si hay listas. Lee las credenciales de los enlaces como `IptvSecrets` (`usuario:clave@`, rutas Xtream y `username`/`password` en la consulta), marca sin red las repetidas (la misma contraseña en otro servidor o con otro usuario) y, al pulsar «Revisar si están filtradas», consulta cada contraseña distinta una sola vez (40 como mucho), una detrás de otra, con progreso. El resumen (`iptv-resumen`, `IptvLeakReview.summary`) solo da por limpias las comprobadas: las que fallan (429, 5xx), las que faltan por quedarse sin conexión y las que pasan de 40 se cuentan aparte con el motivo («Ninguna de las 40 comprobadas aparece… 5 sin comprobar: solo se consultan 40 contraseñas distintas cada vez.») y cada una sale como «Sin comprobar en esta revisión.» (`iptv-sin-comprobar-N`). Solo se enseñan el servidor y el usuario recortado («pe•••»); contraseñas, huellas y resultados viven en memoria y no se guardan | 🆕 |
| Copiar con caducidad y solo en este iPhone | `Clipboard.copySensitive`: en iOS, `UIPasteboard.setItems` con `UIPasteboardOptionExpirationDate` y `UIPasteboardOptionLocalOnly` (no pasa por el Portapapeles universal al Mac o al iPad). Se usa en la contraseña generada de CyberLab, la clave Wi-Fi de un QR (`qr-copiado`: «Clave copiada; se borrará en 1 min») y el texto leído de un documento. Ajustes › Seguridad › Portapapeles (`ajustes-portapapeles`): 30 s, 1 min (de fábrica) o 5 min. Campo nuevo `AppData.clipboardSeconds = 60` al final de la clase; entra en la copia del iPhone (`CopiasSeguridadTest` lo recorre solo) y la de Android no lo lleva. Equivale a `EXTRA_IS_SENSITIVE` de Android. Los enlaces, huellas y resultados se siguen copiando normal | 🆕 |
| «Hecho hoy» con un atajo o una pegatina NFC | Enlace nuevo `allthis://hecho?registro=<id>[&nota=…]` (también `done`). Llega a la pantalla «Hecho hoy»: «¿Apuntar «Regada hoy» en «Monstera»?» y solo se apunta al confirmar, con la misma lógica que el botón de la tarjeta (`Store.recAction`); luego «Deshacer» quita solo lo que apuntó sobre la ficha tal como está: el día del historial y, si siguen como los dejó, la fecha y el mantenimiento marcado; lo que se cambió después en la ficha (horas de las tomas, «Desde», un riego puesto a mano, mantenimientos nuevos) se queda y la pantalla lo avisa (`hecho-deshecho-mantenido`). En Medicación «Tomada hoy» ya no cambia «Desde» (era la fecha de inicio; también desde el botón de la tarjeta). Si ya estaba hecho hoy, no lo repite; si el registro no existe o no tiene «Hecho hoy», lo dice y no toca nada. Si la sección está protegida, pide Face ID antes. Vale para rutinas, «última vez», hábitos, mantenimientos del inventario, plantas y pastillas. En su ficha, la tarjeta «Atajo o pegatina NFC» (`atajo-hecho`) copia el enlace para LiveContainer (`crear-atajo-hecho`) o el `allthis://` directo; en Atajos de Apple, la tarjeta `atajo-nfc` explica el botón de la pantalla de inicio y la automatización NFC. Cubre en la práctica el nodo `tools.nfc`, que sigue planeado en Android | 🆕 |
| Atajos propios, widgets o App Intents para «Hecho hoy» | No: LiveContainer no registra las App Intents ni ejecuta extensiones. La alternativa es «Abrir URLs» en Atajos con el enlace `livecontainer://open-url`, **sin probar todavía en el iPhone real**: no se sabe si LiveContainer pasa el enlace a AllThis desde una automatización NFC o un botón de la pantalla de inicio, sobre todo con AllThis cerrada. Si no lo pasa, solo se abre LiveContainer y no se apunta nada (la tarjeta del atajo lo dice) | ➖ |

Lo que no se ha podido comprobar en el ordenador: que `UIPasteboard` borre de verdad lo copiado al pasar el tiempo y no lo pase al Mac
(depende de iOS), la petición real a api.pwnedpasswords.com y que LiveContainer reenvíe `allthis://hecho` desde una automatización NFC.

### Correcciones de la revisión (9-dic)

| Problema | Arreglo | Prueba (falló con el código anterior) |
|---|---|---|
| El resumen de la revisión IPTV decía «Ninguna aparece en filtraciones conocidas.» con todas las consultas en 429/5xx o con contraseñas sin consultar por el límite de 40 | `IptvLeakReview.summary` y `unchecked`: solo cuenta como limpias las comprobadas y dice cuántas faltan y por qué; color de aviso si falta alguna | `resumenIptvConErroresNoDiceQueEstanLimpias`, `resumenIptvCuentaLasQueNoSeConsultan` (más `pantallaIptvSinConexionMarcaLasQueFaltan`, añadida después y que no se vio fallar) |
| «Deshacer» copiaba `extra` y `date` enteros de antes: perdía las horas de las tomas, el aviso, «Desde» o un mantenimiento añadido entre «Ver» y «Deshacer» | `DoneLinks.apply` guarda el antes y el después; `undo` (`revert`) deshace solo lo que cambió el apunte, campo a campo y mantenimiento a mantenimiento, y respeta lo cambiado después (y lo avisa) | `deshacerRespetaLoQueSeCambioDespuesEnLaFicha`, `deshacerPlantaRespetaElRiegoCambiadoAMano`, `deshacerMantenimientoNoPierdeLosAnadidosDespues`, `pantallaDeshacerAvisaSiSeMantieneLoCambiado` |
| «Tomada hoy» (pegatina o tarjeta) sobrescribía «Desde» de la medicación con la fecha de hoy | `Store.recAction`: en «med» solo se toca el historial | `tomadaHoyNoCambiaLaFechaDeInicio` |
| La tabla daba por bueno «Abrir URLs» con LiveContainer | Fila corregida: queda pendiente de probar en el iPhone real; la tarjeta del atajo avisa de que, si solo se abre LiveContainer, no se ha apuntado nada | — (documentación y texto) |

## 🆕 Plan completo (10-dic)

Plan de paridad total, §3.7 (zona Herramientas). Lógica en commonMain (`data/BgDownloads.kt`, `data/PhotoClean.kt`,
`data/ShotInbox.kt`, `data/VoiceSearch.kt`, `data/IptvNetCheck.kt`, `data/TranslateMore.kt`, `data/ToolsHooks.kt` y cambios en
`LocalLlm.kt`, `FinderDownloads.kt`, `Translate.kt`, `IncomingLinks.kt`); lo nativo en iosMain (`BgDownloadsIos.kt`,
`PhotoLibraryIos.kt`, `SpeechInputIos.kt`, `IptvNetIos.kt`) con dobles deterministas en `desktopMain/PlanHerramientasDesktop.kt`;
pantallas en `ui/PhotoSweep.kt` (nueva) y cambios en `LocalAiCard.kt`, `CleanThis.kt`, `Screenshots.kt`, `Search.kt`,
`Translate.kt` e `IptvReview.kt`. Pruebas en `PlanHerramientasTest`.

| Función | Qué hace | Modo LiveContainer | Instalada directamente | Estado |
|---|---|---|---|---|
| Descargas en segundo plano (IA y File Finder) | Dos sesiones `URLSession` de fondo (`com.allthis.ios.descargas` y `.wifi`, sin datos móviles ni redes caras), `sessionSendsLaunchEvents`, 24 h de espera por descarga. Cada tarea lleva «id\|ruta relativa\|máximo» en `taskDescription`; la cola vive en Application Support/descargas.json (protección «hasta el primer desbloqueo», no va en la copia). Al terminar se mueve el archivo, se comprueba el código HTTP y el tamaño, y quien la pidió comprueba el SHA-256. Si se corta, se guardan los datos para reanudar (`<id>.resume`). Al abrir: se vuelven a escuchar las vivas, se vuelven a pedir una vez las perdidas y se entregan las que terminaron con la app cerrada. `AppDelegate` recibe `handleEventsForBackgroundURLSession` | Funciona desde LiveContainer 3.8.0 (LiveContainer #1415); en el modo multitarea hace falta «Keep App Extensions». Sin probar en el iPhone real | Sí | hecha (se comprueba en la CI y en el iPhone) |
| IA local más capaz | Catálogo con Qwen3 0,6B (ligero) y **Qwen3 1,7B 4-bit** (`mlx-community/Qwen3-1.7B-4bit`, revisión `3b1b1768…`, 7 archivos, 968 MB de pesos). Las SHA-256 de los LFS salen de la API de Hugging Face; las de los JSON pequeños se calcularon y se comprobaron con el SHA-1 de objeto git contra el `oid` de la API. Selector de modelo (`modelo-ia-<id>`), «Recomendado» según `os_proc_available_memory` y la RAM física (medida con el modelo liberado; ≥ 5 GB de RAM y ≥ 2 GB libres → 1,7B), aviso si no cabe, «Usar la IA local» (`ia-activada`; apagada, el Asistente usa reglas y no se borra nada), borrar otros modelos con confirmación, caché KV acotada a 4096 (`maxKVSize`) | Dentro de LiveContainer suele haber menos memoria: la recomendación lo dice | Sí | hecha |
| Limpiar Fotos (CleanThis) | Tarjeta `limpiar-fotos` → pantalla nueva: duplicados exactos (SHA-256 del original, solo de candidatas con el mismo tamaño y dimensiones, sin descargar de iCloud), parecidas (huella de Vision, revisión 2 fija, corte relativo a la mediana de la propia fototeca: 0,35 / 0,5 / 0,65), ráfagas (se conserva la elegida), capturas de más de 30 días y vídeos de más de 200 MB (o de más de 5 min si no se sabe el tamaño). Se marca por defecto todo menos la que se conserva (sin casilla). Borrar: confirmación de AllThis, luego la alerta de iOS (`deleteAssets`); va a «Eliminado» (30 días). Si iOS no deja, se ofrece el álbum «AllThis – revisar» | LiveContainer declara Fotos: funciona si se concede «Todas las fotos» | Sí | hecha |
| Capturas nuevas al abrir | Interruptor `capturas-auto` en Capturas: al activarlo pide Fotos y solo cuentan las capturas desde ese momento. Al abrir o volver a AllThis (si la sección no está cerrada con Face ID) mira el álbum de capturas, propone las no vistas (`capturas-leer-nuevas`), las copia sin metadatos y pasan por el mismo OCR y propuesta. Guardar o descartar las apunta como vistas (`shotsSeen`, 300 como mucho); nunca se toca Fotos. Enlace `allthis://capturas?nuevas=1` para un atajo con el activador «Captura de pantalla» de iOS 27 | Sí (al abrir) | Sí (al abrir) | hecha |
| Catalán y gallego | Idiomas nuevos en el traductor. Apple no los tiene: si se activa «Catalán y gallego en línea» (`traductor-en-linea`), van por Apertium APy (POST a apertium.org con `langpair`/`q`, sin clave; se envía solo el texto, la pantalla lo dice; 2000 caracteres como mucho; catalán↔gallego pasando por el español). **ML Kit no se añade** en esta ronda: el paquete SwiftPM pide `-ObjC -all_load` en toda la app (que ya enlaza el framework de Kotlin y MLX) y copiar a mano su bundle de recursos, sin poder compilarlo aquí. Queda `ExtraTranslatorBridge` para registrarlo más adelante | Sí (con red) | Sí (con red) | parcial (sin conexión, no) |
| Búsqueda por voz | Botón `buscar-voz` en el buscador: `SFSpeechAudioBufferRecognitionRequest` + `AVAudioEngine` en español de España, resultados mientras hablas, 30 s como mucho. En el dispositivo si se puede (entonces se le pasan las palabras de tus títulos como `contextualStrings`); si no, el aviso dice que el audio va a Apple. Antes comprueba que la app anfitriona declara micrófono y voz | En el modo multitarea de LiveContainer no graba (LiveContainer #1441); a pantalla completa, sí | Sí | hecha |
| IPTV: DNS y anti-SSRF | Antes de cada petición se resuelve el nombre (5 s) y se rechaza si alguna IP es local o reservada (también 198.18/15, redes de documentación, IPv4 dentro de IPv6 y NAT64). HEAD por una sesión efímera cuyo delegado no sigue redirecciones: cada salto se valida igual, 5 como mucho. Estados nuevos «Sin DNS» y «Demasiadas redirecciones» (filtros nuevos) | Sí | Sí | hecha |

Lo que queda y por qué:
- **DNS rebinding**: entre la resolución de AllThis y la de URLSession pasan milisegundos; iOS no deja fijar la IP de una petición de URLSession.
- **beginBackgroundTask**: no hace falta para las descargas (ya son de iOS); sí se pide para la comprobación de versiones de File Finder (revisión, más abajo).
- **Gemma** no se añade (el plan lo dejaba opcional; el 1,7B es el más capaz que cabe con holgura en 6 GB).
- ~~Los textos de Fotos, micrófono y voz hablan de los usos antiguos~~: actualizados en la revisión (más abajo). Dentro de LiveContainer cuentan los textos de LiveContainer; la tarjeta `fotos-explicacion` y el aviso del buscador explican el uso real en los dos modos.
- Swift nuevo (solo se comprueba en la CI): `MemoryProbe.swift`, el registro en `AllThisApp.init`, `handleEventsForBackgroundURLSession` en `QuickActions.swift` y `parameters.maxKVSize` en `LocalLlmMlx.swift` (`maxKVSize` es `public var` en mlx-swift-lm 3.33.0, Evaluate.swift). `project.yml`: se enlaza `Photos`.

Fuentes:
- https://developer.apple.com/documentation/foundation/downloading-files-in-the-background
- https://developer.apple.com/documentation/uikit/uiapplicationdelegate/application(_:handleeventsforbackgroundurlsession:completionhandler:)
- https://github.com/LiveContainer/LiveContainer/issues/1415 y https://github.com/LiveContainer/LiveContainer/issues/1441
- https://developer.apple.com/documentation/os/os_proc_available_memory y https://developer.apple.com/documentation/foundation/processinfo/physicalmemory
- https://huggingface.co/api/models/mlx-community/Qwen3-1.7B-4bit/tree/main
- https://github.com/ml-explore/mlx-swift-lm (etiqueta 3.33.0, `GenerateParameters.maxKVSize`)
- https://developer.apple.com/documentation/photokit/phassetchangerequest/deleteassets(_:)
- https://developer.apple.com/documentation/photokit/phassetresourcemanager/requestdata(for:options:datareceivedhandler:completionhandler:)
- https://developer.apple.com/documentation/vision/vngenerateimagefeatureprintrequest y https://developer.apple.com/documentation/vision/vnfeatureprintobservation/computedistance(_:to:)
- Foros de Apple sobre la escala de distancias de Vision: https://developer.apple.com/forums/thread/721760 y https://developer.apple.com/forums/thread/732876
- https://developer.apple.com/documentation/speech/recognizing-speech-in-live-audio y https://developer.apple.com/documentation/speech/sfspeechrecognitionrequest/contextualstrings
- https://developer.apple.com/documentation/foundation/urlsessiontaskdelegate/urlsession(_:task:willperformhttpredirection:newrequest:completionhandler:)
- https://wiki.apertium.org/wiki/Apertium-apy y https://apertium.org/apy/listPairs
- https://github.com/d-date/google-mlkit-swiftpm (ML Kit 9.0.4, por qué no se añade)
- https://support.apple.com/en-us/149045 (automatización «Captura de pantalla»)

### Revisión del plan completo (dos revisores, 10-dic)

Cada punto real tiene una prueba en `RevisionPlanHerramientasTest` que falla con el código de antes (comprobado: 7 de 8 fallaban; la de
ráfagas comprueba campos nuevos) y pasa con el arreglo.

| Hallazgo | ¿Real? | Arreglo | Prueba |
|---|---|---|---|
| «Ráfagas» leía la fototeca sin `includeAllBurstAssets` | **Sí** (y el primer revisor acierta en el detalle: por defecto iOS devuelve la representativa **y las que eligió la persona**, no solo la representativa; https://developer.apple.com/documentation/photos/phfetchoptions/includeallburstassets). Se agrupaban justo las que hay que conservar | `PhotoLibraryIos.assets` pide `includeAllBurstAssets = true`. `PhotoMeta` lleva `burstUserPick` (`PHAssetBurstSelectionType.userPick`) y `burstRepresentative` (`representsBurst`). Se conserva la primera elegida por la persona (si no, la representativa; si no, la que propuso iOS) y las demás elegidas van en `PhotoGroup.spare`: no se marcan de partida ni cuentan en lo que se liberaría; la pantalla lo dice (`foto-elegida-<id>`) | `rafagaConVariasElegidasNoMarcaNingunaElegida` (lo de PhotoKit se comprueba en la CI) |
| Una descarga terminada se entregaba dos veces (al volver a primer plano mientras se calcula la huella) | **Sí** | `BgQueue.onEvent` apunta la entrega en `delivered` si hay alguien registrado; `enqueue` lo quita si vuelve a la cola. `LocalAiModel` además ignora una segunda entrega de un archivo que ya está comprobando | `unaTerminadaSeEntregaUnaSolaVezAunqueSeVuelvaALaApp`, `fileFinderNoSeComprueba2VecesAlVolver` (antes: «No se pudo guardar.» y FAILED) |
| Varias terminadas a la vez: la primera comprobada daba la descarga por cancelada | **Sí** | `bgChecking`: mientras quede un archivo comprobándose, la fase sigue en «comprobando» (no se ofrece «Descargar» ni se puede volver a bajar sobre el mismo `.part`); CleanThis tampoco toca esas partes (`activePaths`) | `alAbrirSeEntreganVariasTerminadasYNoSeDaPorCancelada` (antes: «Descarga cancelada…» entre las dos comprobaciones) |
| Arranque en frío: lo restaurado iba antes que el modelo guardado | **Sí** | `ToolsHooks.restoreDownloads` aplica antes `configure(aiModelId, aiEnabled)`, y `configure` adopta las descargas vivas del modelo al que cambia | `arranqueEnFrioConElModeloGrandeDescargandoseEnSegundoPlano` |
| `shotsSeen` sin recortar al restaurar; `aiModelId` se restauraba | **Sí** | `shotsSeen` va con `inboxSeen` («lo de aquí al final») y se recorta a `ShotInbox.MAX_SEEN`; `aiModelId` pasa a `BackupMerge.never` (sigue en la copia, pero no se aplica: depende de la memoria de cada iPhone y sus archivos no van en ella) | `copiaRecortaCapturasVistasYNoTraeElModeloDeIa` |
| La prueba «se entregan las terminadas» no lo comprobaba | **Sí** | Renombrada a `alVolverSeReanudanLasPerdidas`; la entrega la cubre la prueba nueva de varias terminadas | — |
| Texto del permiso de Fotos engañoso | **Sí** | `NSPhotoLibraryUsageDescription` amplía el texto (análisis en el iPhone, borrar o álbum solo lo que confirmas, iOS vuelve a preguntar, nada sale del iPhone). **Nota para el propietario**: la regla de la ronda era no cambiar claves existentes; se ha ampliado el texto (no la clave) porque Apple exige que explique el uso real (precedente: 7da3b8e amplió el de ubicación). Si no lo quieres, basta con revertir esas líneas de `project.yml` | — (texto) |
| IP escrita en la URL o en `Location` sin las reglas ampliadas | **Sí** | `IptvState.precheck` usa `IptvGuard.classify` y `IptvCheck.run` pasa también la IP escrita por `afterResolve` | `ipEscritaEnLaRedireccionPasaLasMismasReglas` (antes: NAT64 a 192.168.1.1 daba OK) |
| `FinderUpdates.check` en Dispatchers.Default con `Store.update` sin cerrojo | **Sí** | `ToolsHooks` usa un despachador que ejecuta en el hilo principal (`MainPost`, sobre `MainThread.post`): la red ya es por callback y no bloquea. Además pide un rato a iOS (`beginBackgroundTask`, como pedía el plan) por si se sale a mitad | `versionesSeCompruebanEnElHiloPrincipal` |
| Textos de micrófono y voz sin la búsqueda por voz | **Sí** | Ampliados: «…o mientras dictas una búsqueda con el micrófono del buscador» y «…y lo que dictas en el buscador…; si no, el audio va a Apple para reconocerlo» | — (texto) |

Swift o `project.yml` de esta revisión: solo los tres textos de permiso (sin claves nuevas). `includeAllBurstAssets` y `representsBurst`
se comprueban con `compileKotlinIosArm64`.

Pendiente de probar en el iPhone real (plan completo):
- Una ráfaga con dos favoritas («Mantener todo»): ver que salen las 20, que se conserva la primera favorita y la otra no se marca.
- Descargar el 1,7B con «Solo con Wi-Fi», salir de AllThis y bloquear el iPhone; volver y ver que está comprobado. Lo mismo dentro de LiveContainer (con y sin «Keep App Extensions»).
- «Medir la memoria» dentro de LiveContainer e instalada directamente; cargar el 1,7B y ver que no se cierra.
- Limpiar Fotos con una fototeca real: tiempos con miles de fotos, si las parecidas tienen sentido con «Parecidas», borrar dos y recuperarlas desde «Eliminado».
- Capturas nuevas al abrir: hacer una captura, volver a AllThis y leerla; el atajo con `allthis://capturas?nuevas=1`.
- Buscar por voz a pantalla completa y en el modo multitarea de LiveContainer.
- Traducir catalán y gallego en línea y en modo avión.
- Comprobar canales IPTV que redirigen (CDN) y uno que apunte a la red local.

## Pendiente de probar en el iPhone real

- «¿Está filtrada?» con una contraseña conocida («password») y en modo avión.
- Copiar la contraseña generada y comprobar que a los 30 s / 1 min / 5 min ya no se puede pegar, y que no aparece en el Mac.
- Automatización NFC y botón de la pantalla de inicio con `allthis://hecho` dentro de LiveContainer (con AllThis abierta y cerrada).
- Exportar una lista con «/» en el nombre y con guía (`url-tvg`).
- Interruptor «Tengo permiso» y comprobar sin conexión (modo avión).

- Pomodoro con avisos.
- Exportar M3U con y sin credenciales.
- Comprobación de canales con «Es un equipo de mi red».
- Caché sin conexión de monedas.
- Historial de CleanThis con el espacio libre que da iOS.
- Comprimir PDF con las tres calidades (PDFKit) y quitar la ubicación de varias fotos a la vez.
- Diagnóstico de conexión con Wi-Fi, con datos y con VPN.
- Huellas SHA-1 y MD5 de un archivo grande, con progreso y cancelar.
- Pestaña «Monitor» de Device Tools con una TV o un móvil Android reales.


## 🆕 Plan completo (10-dic): CyberLab, lo mejor de las apps de seguridad y redes

El encargo «añade las mejores apps de hacking» se ha entendido como herramientas **defensivas y de diagnóstico** para la red y los
equipos propios, como el CyberLab de Android. Nada contra terceros: los barridos y los puertos solo van a IP privadas de la red
propia y solo tras marcar «Es mi red/equipo». No hay fuerza bruta, ni rotura de contraseñas o Wi-Fi, ni captura de tráfico, ni
exploits, ni suplantación.

### Qué ofrecen las mejores apps de iOS y qué se puede hacer sin jailbreak ni permisos de pago

| App | Qué ofrece (según su ficha o su ayuda) | ¿Se puede en AllThis? |
|---|---|---|
| Fing | Escaneo de la Wi-Fi con nombre, modelo y fabricante. Su propia ayuda dice que la app de iOS **ya no muestra la MAC** y que reconoce peor los equipos; también quitó Wake-on-LAN del móvil ([ficha](https://apps.apple.com/app/id430921107), [ayuda de Fing](https://help.fing.com/hc/en-us/articles/14557409680412)) | Sí, el inventario (Bonjour + barrido suave). La MAC, no: Apple dice que no hay forma soportada de leer la MAC de otros equipos ([foro de Apple](https://developer.apple.com/forums/thread/689735)) |
| HE.NET Network Tools | Ping, barrido de ping, traceroute, DNS (SOA, NS, A, AAAA, MX, TXT, rDNS), WHOIS, calculadora de IP, iperf, puertos, TLS, ARP/NDP ([ficha](https://apps.apple.com/app/id858241710), [web](https://networktools.he.net/)) | Ping, traceroute, DNS, RDAP y calculadora, sí. ARP/NDP no lo da iOS a las apps |
| Network Analyzer Pro | Escáner de la LAN, ping, traceroute, puertos, DNS, WHOIS, prueba de velocidad, IP externa, DNS y puerta de enlace ([ficha](https://apps.apple.com/us/app/network-analyzer-wifi-scanner-speed-test-tools/id557405467)) | Todo menos la prueba de velocidad (ver abajo). La puerta de enlace **sí** (corregido en la revisión: `NWPath.gateways`) |
| Network Analyzer: net tools (la gratuita, «Net Analyzer») | Lo mismo en básico; su ficha dice que el escáner saca nombres por NetBIOS, mDNS (Bonjour), LLMNR y DNS, y comprueba si cada aparato responde al ping ([ficha](https://apps.apple.com/bg/app/id562315041)) | NetBIOS sí (consulta de estado de unidifusión a UDP 137, añadida en la revisión). LLMNR no: es multidifusión y necesita el permiso de Apple |
| «Hacker's Toolkit» / «iNet» | No he encontrado ninguna ficha con esos nombres en la App Store. Las más parecidas son Network Toolbox (más de 50 herramientas y Shodan), NetProbe (LAN, ping, traceroute, DNS, puertos, WHOIS, Wake-on-LAN, subredes), Pingers y Recon (LAN, mapa de traceroute, TLS, WHOIS, cliente HTTP, Shodan y CVE) ([Network Toolbox](https://apps.apple.com/app/id651691453), [NetProbe](https://apps.apple.com/app/netprobe/id6760410890), [Pingers](https://apps.apple.com/fm/app/pingers/id1583513038), [Recon](https://apps.apple.com/app/id6770054830)) | Todo, salvo Shodan (necesita una clave de pago) y el mapa de saltos (geolocalizar cada IP enviaría las IP de la ruta a otro servicio) |
| «Inspect» / «Net Tools» | Tampoco hay una ficha con esos nombres exactos. Las más cercanas: Network Tools de KeepSolid (ping, traceroute, DNS, cliente TCP, rutas e interfaces) y Ping – Network Tools (ping, traceroute, DNS, puertos, WHOIS, subredes e «instantánea de red») ([KeepSolid](https://apps.apple.com/us/app/-/id1100630954), [Ping – Network Tools](https://apps.apple.com/us/app/-/id6745189969)) | Sí. De «rutas» solo se enseña la puerta de enlace de la Wi-Fi, que es lo que da Network.framework; la tabla de rutas entera no se ha intentado (no he comprobado que iOS la dé sin derechos especiales) |
| iNetTools | Ping, DNS, traceroute, puertos, WHOIS, monitor de servidores, escaneo de la LAN, IPv4 e IPv6 ([ficha](https://apps.apple.com/app/id561659975)) | Sí, salvo el monitor en segundo plano (necesitaría tareas en segundo plano) |
| Herramientas hechas solo con sockets BSD | Un desarrollador cuenta que un socket ICMP `SOCK_DGRAM` «no necesita entitlements» y sirve para ping, traceroute, MTR y Path MTU; DoH, Bonjour con NWBrowser y comprobación de IPv6 también ([dev.to](https://dev.to/dtisch/what-i-learned-building-9-network-tools-on-ios-without-entitlements-10ii)) | Es la base de la implementación |
| Termius, a-Shell | Terminales con SSH | No se han investigado en esta ronda: un cliente SSH no es diagnóstico y queda fuera del encargo |

**Qué permite iOS (comprobado en documentación):**

- **ICMP sin root.** `socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP)`. Según `icmp(4)` de XNU, solo se pueden enviar ecos, sellos de tiempo y máscaras (ICMP_ECHO, ICMP_TSTAMP, ICMP_MASKREQ), y el proceso sin privilegios recibe los «tiempo excedido» para traceroute; `IP_TTL` está entre las opciones válidas. Los paquetes llegan con la cabecera IP delante ([icmp.4 en XNU](https://github.com/apple-oss-distributions/xnu/blob/main/bsd/man/man4/icmp.4), [SimplePing de Apple](https://developer.apple.com/library/archive/samplecode/SimplePing/Introduction/Intro.html), [foro de Apple](https://developer.apple.com/forums/thread/36230)).
- **Red local.** Unidifusión TCP/UDP a la red local con `NSLocalNetworkUsageDescription`. Ya estaba en el Info.plist de AllThis, y LiveContainer también la declara. Bonjour solo para los tipos de `NSBonjourServices`, sin cambiarlos.
- **Multidifusión y difusión (SSDP/UPnP, Wake-on-LAN a toda la red).** Exigen `com.apple.developer.networking.multicast`, que no está a nuestro alcance ([FAQ de privacidad de red local](https://developer.apple.com/forums/thread/663875), [hilo de Wake-on-LAN](https://developer.apple.com/forums/thread/770023), [Apple](https://developer.apple.com/news/?id=0oi77447)). **No** se usa SSDP.
- **Puerta de enlace (router).** `NWPath.gateways` / `nw_path_enumerate_gateways` (iOS 13+, framework Network) da las puertas de
  enlace de las interfaces de la ruta, sin derechos especiales ([NWPath](https://developer.apple.com/documentation/network/nwpath),
  [foro de Apple](https://developer.apple.com/forums/thread/673604), y el mismo uso en Rust en
  [netdev](https://docs.rs/crate/netdev/0.44.0/source/src/os/ios/network.rs)). En el foro se cuenta que a veces la lista sale vacía:
  si pasa, la pantalla lo dice («iOS no la ha dado»).
- **SSID y BSSID de la Wi-Fi.** `NEHotspotNetwork.fetchCurrent` exige el entitlement `com.apple.developer.networking.wifi-info` («Access Wi-Fi Information») y además permiso de ubicación ([foro de Apple](https://developer.apple.com/forums/thread/748672)). No se añade (regla: no hay entitlements nuevos), así que no se muestra.
- **Prueba de velocidad.** Los puntos de medida de Cloudflare piden un token en cada petición ([Cloudflare](https://developers.cloudflare.com/network-quality/reference/measurement-endpoints/)). No he encontrado un servicio gratuito, sin clave y documentado para apps, así que **no se hace**. La pantalla lo explica y remite a speed.cloudflare.com en Safari.

### Qué se ha hecho

Hay tres pestañas nuevas en CyberLab: «Mi Wi-Fi», «Consultas» y «Utilidades». Las antiguas no cambian.

- Lógica:
  - `data/CyberTools.kt`: subredes, decodificadores, JWT, huellas, Wake-on-LAN y OUI.
  - `data/CyberLookups.kt`: DoH, SPF/DMARC, RDAP, cabeceras, NVD e IPv6.
  - `data/CyberLan.kt`: ICMP, ping, traceroute, inventario y envío de WoL.
- Lo nativo va detrás de `expect object NetLab`:
  - en el iPhone, `iosMain/NetLabIos.kt` (sockets BSD);
  - en el ordenador, un doble determinista: `desktopMain/NetLabDesktop.kt`.
- Pantalla: `ui/CyberTools.kt`.
- Pruebas: `PlanCyberlabTest` (24, con respuestas grabadas y tres recorridos con la regla de Compose).

| Función | Qué hace en el iPhone | Modo | Estado |
|---|---|---|---|
| Aparatos de mi Wi-Fi | Hace lo mismo que el inventario de Android:<ul><li>Escucha Bonjour 10 s, con los tipos de `NSBonjourServices`; ahora también se lee la IP del anuncio.</li><li>Toca con suavidad cada IP de la /24 privada de en0, 16 a la vez y con 400 ms de espera: primero un eco ICMP y, si no contesta, TCP a 80, 443 y 62078. «Rechazado» también cuenta como que hay equipo, y nunca se envía nada.</li><li>Añade el nombre por DNS inverso.</li></ul>Exige marcar «Es mi red o tengo permiso». Las redes mayores se limitan a la /24 del iPhone, y las IP públicas o CGNAT se rechazan. Se guarda el inventario de cada red (campos nuevos `AppData.cyberInventory`, el del último análisis, y `AppData.cyberOtherInventories`, el de las demás redes; al final y con valor por defecto; van en la copia, y `CopiasSeguridadTest` los recorre solos) con alias por aparato. Marca «nuevo» y «ya no visto» y avisa de ADB anunciado. El informe nunca lleva IP completas. El fabricante sale por OUI sin conexión **solo** si el aparato anuncia su MAC en el nombre AirPlay (`AABBCCDDEEFF@Nombre`); la MAC privada (aleatoria) se detecta | Los dos | 🆕 |
| Ping | 4 ecos ICMP (IPv4), uno por segundo, con resumen de pérdidas y mín./media/máx. Solo se acepta la respuesta con nuestro identificador y número de secuencia | Los dos | 🆕 |
| Traceroute | Un eco por salto con `IP_TTL` de 1 a 30. Se para al llegar, si es inalcanzable o tras 6 saltos mudos | Los dos | 🆕 (sin probar en el iPhone: el envío con TTL en `SOCK_DGRAM` está documentado, pero no visto) |
| Wake-on-LAN | Paquete mágico de 102 bytes al puerto 9: directo a la IP del equipo (IPv4 privada) y a la difusión de la Wi-Fi. Si iOS rechaza la difusión, se dice. Pide «Es mío o tengo permiso» | Los dos | 🟡 La difusión casi seguro la bloquea iOS, y el envío directo solo llega si el router recuerda el equipo |
| DNS completo | A, AAAA, MX, TXT, NS, CNAME, SOA y CAA (o todos), por DoH JSON a Cloudflare o Google. Se envían el nombre y el tipo. Dice si la respuesta va validada con DNSSEC (AD) ([Cloudflare](https://developers.cloudflare.com/1.1.1.1/encryption/dns-over-https/make-api-requests/dns-json/), [Google](https://developers.google.com/speed/public-dns/docs/doh/json)). Incluye «Revisar el correo»: SPF (+all, ?all, varios) y DMARC (p=none/quarantine/reject) | Los dos | 🆕 |
| WHOIS/RDAP | Dominio (se pregunta por el registrado), IP pública o AS a [rdap.org](https://rdap.org/). Muestra registrador, titular, alta, caducidad, estado y servidores. Avisa de caducidad cercana, de que falta el bloqueo de transferencia o DNSSEC y de si está en periodo de borrado. Las IP privadas no se envían. Los .es suelen dar 404 (Red.es no ofrece RDAP), y se dice | Los dos | 🆕 |
| Cabeceras de seguridad | HEAD (o GET si da 405 o 501) a una web https. Puntúa HSTS, CSP, X-Frame-Options/frame-ancestors, nosniff, Referrer-Policy y Permissions-Policy (nota de A a F), y avisa si Server o X-Powered-By delatan la versión | Los dos | 🆕 |
| CVE de un producto | API 2.0 del NVD con `keywordSearch`, sin clave ([NVD](https://nvd.nist.gov/developers/start-here)). El límite de 5 consultas cada 30 s se respeta en el iPhone antes de enviar. Con más de 20 resultados pide la última página (los 20 más recientes) y los de la lista KEV (`hasKev`), porque el NVD siempre devuelve por fecha de publicación, de los más antiguos a los más nuevos (corregido en la revisión). Ordena primero los KEV y luego por CVSS (v4 > v3.1 > v3.0 > v2), con el texto en español si existe | Los dos | 🆕 |
| IP pública e IPv6 | api.ipify.org y api6.ipify.org, más las IPv6 globales de las interfaces | Los dos | 🆕 |
| Calculadora de subredes | IPv4 (prefijo o máscara, /31 y /32 según RFC 3021) e IPv6 (forma corta RFC 5952, comprobada contra Java) | Los dos | 🆕 |
| Decodificadores | Base64 normal y URL (comprobado contra Java), hexadecimal, URL (%) y JWT sin verificar la firma: avisa de «none», sin firma, sin caducidad o caducado | Los dos | 🆕 |
| ¿Qué huella es? | Por la forma: MD5/NTLM, SHA-1, SHA-2/3, bcrypt, Argon2, scrypt, crypt de Linux, PBKDF2 de Django… No intenta romperla | Los dos | 🆕 |
| Mi Wi-Fi ahora (revisión) | IP y máscara de en0, red y difusión, IPv6 de la Wi-Fi y la IP del router por `NWPath.gateways`. No envía nada | Los dos | 🆕 (sin probar en el iPhone) |
| Prueba de velocidad, SSID, MAC/ARP, captura de tráfico, SSDP | Tarjeta «Lo que no se puede en el iPhone» con el motivo | — | ➖ |

**Modo doble.** Nada de esto depende de App Intents, AlarmKit ni segundo plano. El permiso de Red local lo pide iOS a nombre de
la app que se ejecuta: LiveContainer dentro de LC y AllThis instalada directamente; las dos declaran `NSLocalNetworkUsageDescription`.
**Corregido en la revisión:** `NSBonjourServices` NO es igual. El de LiveContainer (rama main, leído el 10-dic en
[LiveContainer/Info.plist](https://github.com/LiveContainer/LiveContainer/blob/main/LiveContainer/Info.plist)) trae todos los
tipos del inventario menos `_adb._tcp` y `_adb-tls-connect._tcp`, así que dentro de LC el aviso «Depuración ADB anunciada» no
puede salir (ver la revisión, abajo). No hay claves nuevas en el Info.plist ni entitlements nuevos, y `NSBonjourServices` no se
ha tocado.

**Tabla OUI.** Tiene 66 prefijos MA-L (Apple, Raspberry Pi, Espressif, Synology, QNAP, Sonos, TP-Link, AVM, Sagemcom, Askey,
Arcadyan, Sercomm, Zyxel, Huawei…). Se comprobaron uno a uno el 10-dic-2026 en la API de [maclookup.app](https://maclookup.app/),
que publica el registro del IEEE ([IEEE](https://standards-oui.ieee.org/)). Solo se le enviaron los prefijos, nunca datos del
propietario.

**Compilación.** No hay Swift nuevo. `NetLabIos.kt` compila con `compileKotlinIosArm64`. Construye la `sockaddr_in` byte a byte,
así que no depende del orden de bytes.

### Pendiente de probar en el iPhone real (CyberLab, 10-dic)

- Ping a 1.1.1.1 y al router, con Wi-Fi y con datos, dentro de LiveContainer y con la app instalada directamente.
- Traceroute a 1.1.1.1: ¿llegan los «tiempo excedido» por el socket `SOCK_DGRAM` con `IP_TTL`? Si no llegan, todos los saltos saldrán «*». La alternativa sería UDP con TTL y el ICMP leído por el mismo socket ICMP.
- Inventario de la Wi-Fi de casa:
  - aparece el aviso de Red local (a nombre de LiveContainer dentro de LC);
  - tiempo total (se espera de 25 a 40 s);
  - ¿se ven el router, la tele y los altavoces?
  - ¿da nombres el DNS inverso del router (Movistar, Digi…)?
- Wake-on-LAN a un PC con WoL: el envío directo con el PC dormido hace poco, y el error que da iOS en la difusión.
- DNS, RDAP, cabeceras, CVE e IPv6 reales: el formato de CAA de Cloudflare, los 404 de los .es y el 403/429 del NVD.
- «Mi Wi-Fi ahora»: ¿da iOS la IP del router con `NWPath.gateways`, dentro de LC y con la app instalada directamente?
- NetBIOS: ¿contesta un PC con Windows o un NAS a la consulta de UDP 137 y sale su nombre?
- Permiso de Red local: primer análisis tardando en aceptar el aviso (el router debe salir igual) y con el permiso denegado (debe
  salir el aviso y no guardarse nada).

### 🆕 Plan completo (10-dic): revisión de dos revisores (CyberLab)

Comprobado uno a uno. Cada arreglo tiene su prueba en `CyberlabRevisionTest` (14 pruebas); las de lógica no compilan o fallan
con el código anterior (piden API o comportamientos que no existían), y las de pantalla fallaban por el «NUEVO» y el ADB.

| # | Hallazgo | ¿Real? | Qué se ha hecho |
|---|---|---|---|
| 1 y 11 | Analizar otra red borraba sin avisar el inventario y los alias de casa | Sí | Campo nuevo `AppData.cyberOtherInventories` (al final, con valor por defecto, va en la copia). Al analizar otra subred, el inventario anterior pasa ahí; al volver a esa red, se compara con el suyo y recupera los alias. La pantalla enseña las otras redes, cada una con «Borrar» y confirmación. Límite: las redes se distinguen por la subred (iOS no da el BSSID), así que dos Wi-Fi con 192.168.1.0/24 cuentan como la misma, y la pantalla lo dice |
| 2 | Un aparato sin nombre que recibía la IP de otro heredaba su nombre y su alias | Sí | Por IP solo se empareja si ninguno de los dos tiene nombre. Si no, sale como «Aparato nuevo», con la pista «Tiene la IP que antes usaba…», y no hereda nada |
| 2 | Los «ya no vistos» se repetían siempre y no caducaban | Sí | «Ya no visto» solo sale para lo que se vio en el análisis anterior. No se borra nada solo (AGENTS.md): con más de 30 días sin verse, el botón «Quitar N aparatos no vistos…» lo hace tras confirmar |
| 3 y 9 | El NVD devuelve de más antiguo a más nuevo: se enseñaban los 20 CVE más antiguos como si fueran los peores | Sí. El NVD dice que los resultados van siempre ordenados por fecha de publicación ([anuncios de la API 2.0](https://nvd.nist.gov/general/news/api-20-announcements), [parámetros](https://nvd.nist.gov/developers/vulnerabilities)) | Con más de 20 resultados se piden la última página (`startIndex = total − 20`) y los KEV (`hasKev`, hasta 50). Se reservan 3 consultas del límite antes de empezar y se devuelven las que sobran. La cabecera dice qué se ve («los 20 más recientes y los N que se están explotando…») y, si algo falla, lo dice. La prueba para el iPhone ya no promete un CVE concreto |
| 4 | El traceroute no ponía el nombre de cada salto | Sí | `Traceroute.run(reverse = …)` busca el DNS inverso de cada salto (1,5 s como mucho) mientras sigue trazando, y la línea pasa a «3  nombre (IP)  9 ms» |
| 5 y 14 | «· NUEVO» en todos los aparatos del primer análisis | Sí | Solo si había un inventario anterior de esa red con el que comparar |
| 6 | HSTS con `max-age=0` puntuaba como «Mejorable» | Sí (RFC 6797, 6.1.1) | Ahora es «Falta · Desactivado», 0 puntos y gravedad media. Sin `max-age`, igual (el navegador la ignora) |
| 7 | El ping contaba como enviado un eco que falló antes de salir | Sí | Los ERROR no cuentan; si no salió ninguno: «No se ha enviado ningún eco: …» |
| 8 | CHANGELOG, PROGRESS, IOS_PARITY_MATRIX e IOS.md | En parte | El encargo de esta ronda prohíbe editar CHANGELOG.md, PROGRESS.md e IOS_PARITY_MATRIX.md (los junta quien integra las ramas). docs/IOS.md sí se ha corregido: ya no dice que iOS no deje analizar la red |
| 10 | Dentro de LiveContainer no se buscaba ADB y el error se tragaba | Sí | `NetLab.declaredBonjour()` lee el `NSBonjourServices` de la app que se ejecuta (el de LiveContainer dentro de LC, como `HostApp`), solo se buscan los tipos declarados y se avisa: «Sin búsqueda de ADB por Bonjour… Con AllThis instalada directamente sí se buscan». Los errores de Bonjour ya no se tragan: salen como aviso |
| 12 | Se decía que iOS no da la puerta de enlace | Sí, era falso | Tarjeta «Mi Wi-Fi ahora» con `nw_path_enumerate_gateways` y las direcciones de en0, y el router marcado en el inventario («· router») |
| 13 | Faltaban Net Analyzer, «Hacker's Toolkit/iNet» e «Inspect/Net Tools» | Sí | Filas nuevas en la tabla de apps. De ahí sale una función viable que faltaba: los nombres NetBIOS (UDP 137, unidifusión, RFC 1002) para PC con Windows y NAS; si el equipo da su MAC en la respuesta, el fabricante por OUI |
| 15 | Sin el permiso de Red local (o mientras sale el aviso) el barrido daba «0 aparatos» y guardaba un inventario incompleto | Sí | El eco marca `localDenied` cuando `sendto` da EHOSTUNREACH, EPERM o EACCES. Las direcciones bloqueadas se reintentan una vez al final (da tiempo a aceptar el aviso). Si sigue bloqueado el router o la mitad de la red, no se guarda nada y se explica cómo activar el permiso; si son pocas, se guarda con el aviso «N direcciones sin comprobar» |

**Código nuevo que solo se comprueba compilando para el iPhone.** No hay Swift nuevo. En `NetLabIos.kt`: `udpQuery` (UDP con
`poll`/`recvfrom`, solo acepta la respuesta de la IP preguntada), `gateways` (`nw_path_monitor_create_with_type(wifi)` +
`nw_path_enumerate_gateways` + `nw_endpoint_copy_address_string`, liberado con `free`) y `declaredBonjour`. Compilan con
`compileKotlinIosArm64`; falta verlos en el iPhone.

**Modo doble.** Todo funciona en los dos modos, salvo la búsqueda de ADB por Bonjour, que dentro de LiveContainer 3.8.0 no se
puede (y se dice en el análisis).
