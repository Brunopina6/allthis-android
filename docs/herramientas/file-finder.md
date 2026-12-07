# File Finder (Herramientas › File Finder, NODE-FND)

Primera entrega (sin publicar, **sin probar en el móvil**). Módulos: `:core-finder` (JVM puro, probado sin red) y `:feature-finder` (UI, trabajo periódico y recepción de enlaces). Ningún `feature-*` depende de otro.

Buscador federado de **archivos publicados por sus autores** y gestor de descargas verificadas. Solo usa APIs oficiales y lo que el usuario añade a mano. No hace scraping.

## Fuentes y cobertura
| Fuente | Estado | Cómo | Qué cubre | Límites |
|---|---|---|---|---|
| GitHub | ✅ Implementada | API REST pública oficial (`api.github.com`, cabeceras `Accept: application/vnd.github+json` y `X-GitHub-Api-Version: 2022-11-28`). `GET /search/repositories` y `GET /repos/{owner}/{repo}/releases` (paginado con la cabecera `Link`) | Archivos (assets) de las publicaciones (releases) de repositorios públicos: nombre, extensión, versión (etiqueta), prerelease, fecha de publicación (`published_at`), fecha de subida del archivo (`assets[].created_at`), tamaño, autor, proyecto, licencia del repositorio, URL original y número de descargas | Sin token: **60 peticiones/h** (recurso `core`) y **10 búsquedas/min** (recurso `search`). Se leen `X-RateLimit-Limit/Remaining/Reset/Resource` y `Retry-After`; al agotarse, AllThis **no envía más peticiones** hasta el reinicio y lo muestra. Cada búsqueda gasta 1 petición de búsqueda + 1 por repositorio leído (4 por página). Los «Source code» automáticos (zipball/tarball) no son archivos publicados y no se muestran. Los borradores no se muestran |
| Enlaces manuales | ✅ Implementada | Pegar en la pestaña «Enlaces» o compartir desde otra app con **«Enlace a File Finder»** (`ACTION_SEND`, `text/plain`) | Lo que el usuario añade, con su origen (pegado / compartido) y la fecha en que se añadió a AllThis | Solo `http`/`https`. Se rechazan enlaces con usuario/contraseña o claves de acceso en la consulta (`token`, `key`, `signature`, `X-Amz-Signature`…). El tamaño y el tipo solo se piden (HEAD) si el usuario pulsa «Comprobar tamaño». Un enlace suelto **no tiene fecha de publicación conocida** |
| Reddit | ⛔ No disponible — requiere cuenta de desarrollador/API oficial | — | — | La API de datos de Reddit exige registrar una app (OAuth) y aceptar sus condiciones. Sin credenciales oficiales no se implementa y **no se hace scraping** |
| Telegram | ⛔ No disponible — requiere cuenta de desarrollador/API oficial | — | — | Leer canales exige la API oficial (MTProto con `api_id`/`api_hash` de my.telegram.org) e iniciar sesión con una cuenta. La Bot API no sirve para buscar en canales ajenos |
| Buscador web | ⛔ No disponible | — | — | No hay una API pública gratuita y sin cuenta adecuada; no se hace scraping |

Las tres no disponibles salen así en la pestaña «Fuentes» y en `planned` del nodo (`NodeTree`), nunca como botones que no funcionan.

### Token personal de GitHub (opcional)
- Sube el límite a 5 000 peticiones/h. Basta un token *fine-grained* **sin permisos** (lectura de datos públicos).
- Se guarda cifrado con `SecretStore` (core-security, clave AES no exportable de Android Keystore) en `noBackupFilesDir/secrets` (`finder-github-token`): no entra en copias de seguridad ni en la copia de Google.
- Solo se envía a `api.github.com`. Nunca a los enlaces de descarga, a las sumas ni a otros servidores. Nunca aparece en registros, mensajes de error ni en pantalla.

## Fechas (nunca se confunden)
| Fecha | Origen | Se muestra como |
|---|---|---|
| Publicación | `published_at` de la release | «Publicado el …» (o «Fecha de publicación desconocida» si es nula) |
| Subida del archivo | `assets[].created_at` | «subido el …» en cada archivo |
| Indexación | Momento en que AllThis recibió el dato | No se muestra como fecha del archivo |
| Añadido | Enlace manual guardado | «añadido a AllThis el …» |

El filtro y el orden por fecha usan la **publicación**; si falta, el orden usa la subida y el filtro deja fuera lo que no tiene fecha conocida.

## Búsqueda, versiones y orden (core-finder)
- **Coincidencia:** «Todas las palabras» (prefijo de palabra, sin acentos ni mayúsculas), «Exacta» (frase en el nombre, el proyecto o la etiqueta) y «Aproximada» (distancia de Damerau-Levenshtein de `core-common`). Un `owner/repo` o una URL de github.com va directo a sus publicaciones.
- **Filtros:** fuente, tipo (APK, AAB, ZIP, RAR, 7Z, TAR, GZ, XZ, PDF, ISO, IMG, M3U, EXE/MSI, DEB, AppImage, DMG), fecha de publicación, versión mínima/máxima y prereleases.
- **Orden** asc/desc por relevancia, fecha, nombre, versión semántica y tamaño. Lo desconocido (sin fecha, sin tamaño, versión desconocida) va **al final en los dos sentidos**.
- **Comparador de versiones** (`Version`): numérico por partes (v2.10 > v2.9), prefijos `v`/`V`, `release-`, `app@`; prereleases `dev < alpha < beta < rc < final` (también `a1`, `b2`, `preview`, `SNAPSHOT`, `nightly`); sufijo de compilación (`+build.5`, `-build.12`) que solo desempata; fechas `20240101` y `2024.03.15`; firmware ambiguo (`V12.0.3.0.TKHMIXM`, más de 4 partes, números pegados a letras como `r21`) con **confianza baja**.
- **Detección desde el nombre** (`VersionDetector`) con nivel de confianza (alta, media, baja, desconocida): quita arquitecturas (`arm64-v8a`, `x86_64`…), API mínima, resoluciones y códecs antes de buscar la versión; si hay varias candidatas baja la confianza. Si la publicación tiene etiqueta, manda la etiqueta.
- **Agrupación:** variantes de la misma versión de un proyecto (distintas arquitecturas) en un mismo grupo; duplicados (mismo enlace, o mismo nombre y tamaño desde otra fuente) en una sola fila **conservando todos los orígenes**.
- **Paginación** («Cargar más»), **resultados parciales** (cada repositorio se muestra al llegar; si uno falla se avisa y se ven los demás), **caché** en memoria de 15 min (repetir una búsqueda no gasta límite) y **cancelación** entre peticiones.

## Seguimiento
- Favoritos, historial (desactivable y borrable, solo local) y búsquedas guardadas con sus filtros.
- «Avisarme de versiones nuevas» de un repositorio: WorkManager periódico con red (`allthis-finder-follow`), cada 6 h, 12 h, 24 h, 48 h o 7 días (**mínimo 6 h**). Android decide el momento exacto: el aviso puede llegar horas después; no se promete exactitud.
- Sin avisos duplicados: la primera comprobación solo toma referencia; se guarda la última etiqueta vista y las 20 últimas avisadas; si se borra la última publicación no se retrocede. Peticiones condicionales con `ETag` (un 304 no gasta límite).
- Notificación con `core-notifications` (visibilidad privada y versión pública). Si File Finder está protegido con huella, el aviso dice solo «Abre AllThis para ver el detalle». Al tocarla se abre File Finder.

## Descargas
- **DownloadManager del sistema**: cola, progreso, reintentos, pausa sin conexión y notificación los gestiona Android. AllThis consulta el estado mientras la pantalla está abierta y permite **cancelar** (el sistema borra solo el archivo a medias de esa descarga). La pausa/reanudación manual no existe en la API pública: la hace el sistema.
- **Destino:** Android 10+: `Descargas/AllThis` sin permisos de almacenamiento. Android 8–9: carpeta de la app (no se pide `WRITE_EXTERNAL_STORAGE`). Carpeta propia: se elige con el selector del sistema (SAF); se descarga en la carpeta de la app y, tras verificar, se copia allí.
- **Antes de empezar:** enlace válido sin credenciales, **nombre seguro** (`SafeFileName`: sin rutas `../`, sin `\`, sin caracteres de control, invisibles o bidi, sin reservados, sin punto inicial, nombres de dispositivo de Windows, máx. 120 caracteres conservando la extensión) y **espacio libre** ≥ tamaño + margen (5 % o 50 MB). Aviso de doble extensión engañosa (`factura.pdf.apk`).
- **Al terminar** (solo lectura): tipo real por **bytes mágicos** frente a la extensión (ZIP/APK, RAR, 7Z, PDF, GZIP, XZ, BZIP2, Zstandard, TAR, ISO 9660, imagen dispersa y de arranque de Android, PE, ELF, DEB, M3U; una página HTML donde se esperaba un binario es siempre «no coincide»); **SHA-256** calculado en bloques y comparado con el publicado si la publicación trae `X.sha256`, `SHA256SUMS`, `checksums.txt`… (formatos `sha256sum`, `shasum -a 256` y BSD); tamaño frente al anunciado; para **APK**: paquete, versión, código de versión y SHA-256 del certificado (`PackageManager.getPackageArchiveInfo` con `GET_SIGNING_CERTIFICATES`) comparados con la app instalada si es visible (apps con icono, `<queries>` de LAUNCHER; sin `QUERY_ALL_PACKAGES`).
- **Nunca** se descomprime, instala ni abre nada automáticamente. «Abrir con…» usa el selector del sistema; si hay avisos (tipo o SHA-256 distintos, firma distinta) pide confirmación. Los APK se abren desde la app Descargas con el instalador de Android: AllThis no pide `REQUEST_INSTALL_PACKAGES`.

## Seguridad
- **ZIP traversal y bombas de descompresión:** File Finder **no descomprime** nada, así que ninguna entrada `../` de un archivo comprimido puede escribir fuera de su carpeta ni ninguna bomba puede llenar el almacenamiento. Si en el futuro se añade extracción, deberá validar cada ruta con la misma regla que `SafeFileName`/`StoragePath`, limitar tamaño total, número de entradas y ratio de compresión, y escribir en una carpeta nueva.
- Las respuestas de la API se limitan a 4 MB y las sumas a 256 KB; el lector JSON limita el anidamiento.
- No se indexan credenciales (enlaces con usuario, contraseña o claves se rechazan), material ilícito ni archivos privados: solo lo que publican los autores en fuentes públicas oficiales.
- Registro de diagnóstico (`NODE-FND`): solo cifras (número de archivos, errores, resultado de la verificación). Nunca consultas, nombres, enlaces, repositorios ni el token.
- Datos en `filesDir/finder/finder.json` (privado de la app). No cambia el esquema de Room ni entra en el buscador universal.

## Licencias
- File Finder no copia código de terceros. El lector JSON, el comparador de versiones y la detección de tipos son propios.
- Los archivos encontrados pertenecen a sus autores y se rigen por la licencia de cada proyecto; la tarjeta muestra la licencia del repositorio cuando GitHub la da (`spdx_id`). Usar la API de GitHub está sujeto a sus [condiciones](https://docs.github.com/site-policy/github-terms/github-terms-of-service).

## Permisos e intents
- `INTERNET` y `ACCESS_NETWORK_STATE` (ya los usaba la app).
- Notificaciones (`POST_NOTIFICATIONS`, ya declarado por core-alarms) para los avisos; se pide desde «Seguimiento» solo si el usuario quiere.
- `FinderShareActivity` exportada con `ACTION_SEND` + `text/plain` y etiqueta propia; convive con «Guardar en AllThis» (`ShareActivity`, `*/*`). No muestra interfaz ni hace peticiones: valida y guarda el enlace y abre File Finder.

## Pruebas
- `core-finder` (`./gradlew :core-finder:test`): VersionsTest (comparador y detección con muchos casos), SearchTest (coincidencia, filtros, orden asc/desc con desconocidos al final, relevancia, variantes y duplicados, caché), GitHubTest (JSON sintético con campos ausentes, fechas nulas o inválidas, borradores, paginación con `Link`, límite de tasa y `Retry-After`, errores sin token en el mensaje, token solo si existe, `ETag`, búsqueda federada parcial, caché y cancelación), SafeFilesTest (nombre seguro, bytes mágicos, SHA-256 y archivos de sumas, espacio libre, enlaces sin credenciales, plan y verificación de descarga, firma de APK), FollowAndStoreTest (avisos sin duplicar, prereleases, frecuencia mínima, guardar y leer sin perder datos, archivo dañado).
- `core-common`: FileFinderNodeTest.
- `app`: FileFinderScreenshotTest → `app/screenshots/102_file_finder.png`.
- **Sin probar en el móvil** ni contra la API real desde el entorno de desarrollo.
