# Fuentes de atajos para el Centro de automatizaciones de AllThis

Consultado: 2026-12-10. Cada dato lleva la URL donde se vio. Lo que no se pudo comprobar se marca como «sin confirmar». No es asesoramiento jurídico: los apartados de condiciones son lecturas prudentes de los textos publicados.

Archivo de datos asociado: `docs/atajos/catalogo-atajos.json` (71 atajos, de ellos los 25 obligatorios, 8 marcados «excluir», y 10 recetas).

## Resumen

| Fuente | Vía automática verificada | Estadísticas | ¿Uso desde la app de pago? |
|---|---|---|---|
| RoutineHub | API `versions/latest` (JSON, sin clave) | Solo en la ficha HTML y el listado (descargas, corazones) | Solo bajo demanda del usuario, con caché; pedir permiso escrito antes de la versión de venta |
| ShareShortcuts | RSS de los 25 más recientes | Solo en HTML (descargas «únicas», me gusta) | No, hasta tener permiso escrito (los términos prohíben consultas automatizadas y uso comercial) |
| Shortcuts Gallery | RSS de atajos, RSS por categoría, sitemaps | Valoración media y votos en la ficha | No, hasta tener permiso escrito (uso solo personal y no comercial) |
| iOSHaven | Ninguna (solo HTML y sitemap) | Ninguna | No usar |
| Reddit r/shortcuts | Ninguna sin credenciales (RSS y .json cerrados) | Ninguna sin OAuth aprobado | No usar |
| Automators Talk | JSON y RSS públicos de Discourse | Vistas y me gusta del foro (no del atajo) | Sí, solo metadatos y enlace, con límites prudentes |
| iCloud (Apple) | Abrir el enlace en Atajos; `api/records` existe pero no está documentado | Ninguna | Solo abrir enlaces; `api/records` únicamente para curación por el desarrollador |

## 1. RoutineHub (https://routinehub.co/)

### Acceso verificado
- `GET https://routinehub.co/api/v1/shortcuts/{id}/versions/latest`. Probado el 2026-12-10 (7696 → 7.9, «November 26, 2026»; 15660 → R.1.0.1; 7912 → 5.7.9, «April 15, 2026»; y otras decenas de ID del catálogo). HTTP 200, `application/json`, `Access-Control-Allow-Origin: *`, `x-robots-tag: noindex, nofollow`, sin cabeceras de límite. Devuelve `result`, `id` (ID de versión), `Version` (texto libre, no siempre semver: «R.1.0.1», «v5.2.0»), `URL` (ficha de RoutineHub, no iCloud), `Notes` (texto del autor en inglés) y `Release` (fecha en inglés sin hora).
  - Respuestas anómalas vistas: 16174 → HTTP 400; 15991 → HTTP 404 (atajo probablemente retirado).
- Documentación: https://api.routinehub.co/community-docs devuelve 403 (WebFetch) y 526 (curl) el 2026-12-10. Leída en la copia de la Wayback Machine (https://web.archive.org/web/20240508165139/https://api.routinehub.co/community-docs) y en https://github.com/mvan231/RoutineHubDocs/blob/main/README.md (último commit 2025-03-07). Es documentación comunitaria, no un contrato; la v2 «no se ha publicado».
- Rutas documentadas con clave de creador (`/api/v1/{api_key}/shortcuts`, `.../versions/create`, `/publish`, `/unpublish`): no probadas y fuera del alcance de AllThis.
- Ficha HTML `https://routinehub.co/shortcut/{id}/`: con curl se leyó (7696 y 15660) y trae JSON-LD (nombre, descripción, icono, autor, `datePublished`, `dateModified`), descargas, corazones, versión, iOS de la última versión y categoría. Con WebFetch devuelve 403. El historial está en `/shortcut/{id}/changelog`.
- Listado `https://routinehub.co/shortcuts/?sort=top|newest|oldest|updated` (712 páginas el 2026-12-10) con descargas y corazones por tarjeta.
- `?sort=weekly_downloaded` y `?sort=weekly_liked` (enlazados desde https://routinehub.co/feed/) **no funcionan como tendencias**: devuelven el mismo orden que `?sort=top` (primeros: 4448, 5870, 5580, 12835, 7823, 571; comprobado por un revisor con curl el 2026-12-10). `?sort=newest` sí cambia.
- No hay RSS (https://routinehub.co/feed/ es HTML).

### Estadísticas
- La API no da descargas, votos, autor, iOS ni iCloud.
- La ficha y el listado dan descargas totales y corazones. Los resúmenes mensuales de gluebyte en Automators (último: 2026-09-01, https://talk.automators.fm/t/monthly-top-shortcuts-on-routinehub-2026-09-01/19261) dan descargas y me gusta totales y del mes; hay que distinguir el periodo (p. ej. Instagram Media Saver con −1 me gusta en el mes). No hay resúmenes de octubre a diciembre de 2026.
- Aviso sobre los datos: en la investigación del listado los ID que acompañaban a las cifras estaban desplazados (por ejemplo, 5870 se presentó como Yas Download, cuyo ID verificado es 5580). Las cifras coinciden por nombre con los resúmenes de Automators, así que en el catálogo se asociaron por nombre y se marcaron con esa nota.

### Condiciones y límites
- https://routinehub.co/robots.txt (2026-12-10): `Disallow: /api/` y `Crawl-delay: 120` para todos los agentes; prohíbe `/search`, `/*?page=*&`, `/*?sort=*&` y otras rutas; permite fichas, changelog y listados con un solo parámetro.
- Condiciones completas: https://www.iubenda.com/terms-and-conditions/74414495 (resumen en https://routinehub.co/terms/, vigente desde el 29-abr-2025, ley de California). Solo cuando se indique expresamente se permite descargar o copiar para uso personal no comercial con atribución; reproducir, copiar, vender o explotar cualquier parte del servicio requiere permiso escrito previo.
- Límite de peticiones de la API: no documentado y sin cabeceras (sin confirmar).
- Que la API esté pensada para que la consulten los atajos y apps es una **inferencia** (la documentación comunitaria la presenta para comprobar actualizaciones); no hay autorización expresa para una app de pago.

### Estrategia para AllThis
1. Catálogo local con el ID de RoutineHub, enlace a la ficha y descripción propia en español; no copiar descripciones ni iconos.
2. Antes de la versión de venta, pedir permiso por escrito a RoutineHub para usar `versions/latest` en una app comercial.
3. Mientras tanto, y también después:
   - Consultar solo por acción del usuario: al abrir la ficha, al deslizar para actualizar o para los favoritos; nunca recorrer el catálogo entero.
   - Caché de 24 h por ID; como mucho 1 petición por ID y día; como mucho 25 ID por actualización manual; una petición cada 2 s como mínimo (inferencia prudente, sin límite publicado); reintento exponencial ante 429/5xx; User-Agent genérico de AllThis.
   - Comprobación en segundo plano (BGAppRefresh) solo para favoritos, como mucho 1 vez al día, si iOS la concede; en LiveContainer, sin confirmar que funcione.
   - Comparar `Version` como texto (no semver) y apoyarse en `Release`, analizado con un lector tolerante de fechas en inglés.
   - No mostrar `Notes` tal cual: solo «Nueva versión X, fecha Y» y enlace a la ficha o al changelog.
   - Mostrar siempre «Fuente: RoutineHub · consultado el <fecha>».
4. «Más descargados» y «Más votados»: solo desde la instantánea del catálogo local, por fuente y con fecha; por defecto, «ver en la fuente» hasta tener permiso para mostrar cifras.
5. Instalar: abrir la ficha oficial en Safari. La API no da el enlace iCloud y `/download/{version_id}/?t=…` lleva un token que caduca y probablemente suma una descarga (no se pidió a propósito; sin confirmar adónde redirige).
6. No usar rutas con clave de creador ni pedir claves.

## 2. ShareShortcuts (https://shareshortcuts.com/)

Gestionado por Daniel Bahl (piraffe.com), Aarhus, según https://shareshortcuts.com/terms.php.

### Acceso verificado
- RSS 2.0: https://shareshortcuts.com/feed/ (200, `text/xml`, 25 elementos, `ttl` 60, sin paginar). Título, enlace, descripción HTML con icono, guid y pubDate; sin autor, versión, estadísticas ni iCloud. Sin filtro de calidad (incluye atajos de broma tipo «virus»).
- No existen `/api/` ni `sitemap.xml` (404). Los servicios internos (`/webservices/getChangelog.php`, `/ajax/shortcut-like.php`) no son públicos: no usarlos.
- Listados HTML: https://shareshortcuts.com/top10.html (unas 100 tarjetas; un revisor contó 96 fichas distintas), `index-top-like.php`, `index-new.php`, `index-new-updated.php`, categorías y búsqueda.
- Ficha: nombre, autor del sitio, categoría, versión e historial con fechas relativas, descargas «únicas», me gusta, `article:published_time`. Sin JSON-LD.
- Página `/download/{id}-{slug}.html`: muestra un QR y redirige por JavaScript al iCloud del autor (comprobado con 970 → `https://www.icloud.com/shortcuts/2bdb33f3228946d5b3d06505f331f0ee`). El contador de la ficha subió tras dos visitas (10.180.679 → 10.180.681 → 10.180.684): es posible que cada visita cuente como descarga (sin confirmar).

### Estadísticas
Descargas («unique downloads») y me gusta en ficha y listados. El RSS no trae ninguna. Hay muchas publicaciones homónimas de autores distintos (Yas Download 970/1342; R Download 996/3076/2222/2869/2499; Water Eject 564/779/2628): deduplicar y verificar el autor original.

### Condiciones y límites
https://shareshortcuts.com/terms.php («Version 1.0», sin fecha): licencia limitada solo personal y no comercial; prohíbe consultas automatizadas al sitio, crear un sitio competidor, copiar o mostrar partes del sitio y la explotación comercial. https://shareshortcuts.com/robots.txt solo tiene comentarios de Cloudflare (no anula los términos). Sin API, sin claves, sin límites publicados; el RSS sugiere no consultarlo más de una vez por hora.

### Estrategia para AllThis
- Solo catálogo local revisado por el desarrollador: URL de la ficha, autor, versión y enlace iCloud verificado del autor (como Yas Download).
- Cifras: guardadas con fecha y fuente para ordenar; mostrarlas solo con permiso escrito; por defecto, «ver en la fuente».
- RSS desactivado en la versión de venta hasta tener permiso escrito (contacto en terms.php). Con permiso: sección «Nuevos en ShareShortcuts», 1 consulta por hora como máximo, mostrando título, enlace e icono y filtrando a mano.
- Nunca pedir `/download/`, listados ni fichas desde la app.

## 3. Shortcuts Gallery (https://shortcutsgallery.com/)

### Acceso verificado
- RSS de atajos: https://shortcutsgallery.com/feed/?post_type=shortcuts (10 por página, `&paged=N`; lastBuildDate 07-dic-2026). Por categoría: `https://shortcutsgallery.com/shortcuts_category/{slug}/feed/`. El RSS general https://shortcutsgallery.com/feed/ sale vacío.
- Sitemaps de Yoast: https://shortcutsgallery.com/sitemap_index.xml; tres sitemaps de atajos con 2.988 URL y `lastmod`, más categorías (25) y apps de las que dependen (326).
- oEmbed: `https://shortcutsgallery.com/wp-json/oembed/1.0/embed?url=…` (solo título).
- Ficha: botón «Get Shortcut» con `<a id="shortcut_link">` hacia iCloud, «Rating: X/5. From N votes», autor con enlace externo opcional y `datePublished`.
- No existe `/wp-json/wp/v2/shortcuts` (404). El AJAX de FacetWP es interno.

### Estadísticas
Valoración media sobre 5 y número de votos abreviado («5.5K»). Sin descargas, versión ni iOS estructurados. Muchas fichas son copias subidas por terceros (por ejemplo, R Download subido por apkloo.com) y hay duplicados con sufijos `-2`, `-3`.

### Condiciones y límites
https://shortcutsgallery.com/terms-of-use/ (desde el 1-sep-2018, ley alemana): solo visualización temporal personal y no comercial; prohíbe copiar, uso comercial, mostrar en público y replicar. https://shortcutsgallery.com/robots.txt no bloquea nada. El sitio usa Wordfence.

### Estrategia para AllThis
- Solo como enlace secundario en el catálogo local (URL y título). Enlace iCloud solo si coincide con el del autor original; si no, `icloudUrlSecundario` y abrir la ficha avisando de que la subió un tercero.
- No mostrar sus valoraciones sin permiso escrito; nunca presentarlas como descargas.
- Con permiso: RSS para «Nuevos», como mucho 1 vez al día, con `If-Modified-Since`/ETag.

## 4. iOSHaven (https://ioshaven.com/)

- Acceso: solo HTML y https://ioshaven.com/sitemap.xml (todas las `lastmod` del 9 o 10-dic-2026, inútiles para detectar cambios). `/feed` y `/api/shortcuts` → 404. `/shortcut/download/{slug}` → 302 a iCloud (p. ej. instagram-download → `2a1cc2e9083a430f892039abf25164cd`).
- Estadísticas: ninguna (sin autor, descargas, votos, versión ni fecha).
- Condiciones: https://ioshaven.com/terms-of-service (4-nov-2025) no concede licencia ni habla de uso comercial; sin entidad legal identificable. https://ioshaven.com/robots.txt permite el rastreo general con `Content-Signal: search=yes,ai-train=no,use=reference` y bloquea a agentes de IA concretos (esto afecta a rastreadores de IA, no es el motivo principal para la app).
- Problemas: parece copiar fichas de RoutineHub sin atribuir (imágenes de `cdn.img.routinehub.services`, enlaces relativos rotos); incluye jailbreak y firma de apps (https://ioshaven.com/shortcut/sign-unc0ver cita TweakBox, Ignition, etc.); sus iCloud no se pueden asociar a una versión del autor (HiRes Twitter: registro creado el 2025-08-18, anterior a la 5.7.9). El historial de tienda de apps modificadas viene de https://alternativeto.net/software/ios-haven/about, que hoy devuelve 403 (no reverificado).
- Estrategia: no usarlo. Tomar esos atajos de su publicación original y añadir sus atajos de jailbreak a la lista de bloqueo.

## 5. Reddit r/shortcuts (https://www.reddit.com/r/shortcuts/)

WebFetch no puede abrir reddit.com ni la ayuda de Reddit; todo sale de fuentes secundarias.
- RSS: fin de soporte anunciado para el 13-nov-2026 (https://techcrunch.com/2026/09/30/reddit-is-killing-rss-feeds-ending-public-api-access-because-of-ai-bots/); devuelve «Not Found» desde el 17-nov según https://feeder.co/knowledge-base/rss-feed-creation/reddit-rss-shutdown/ (un revisor también obtuvo Atom «Not Found»).
- `.json` sin sesión: 403 desde el 28-may-2026 (https://dev.to/tonywangca/why-reddit-blocked-unauthenticated-json-in-2026-and-how-to-still-get-reddit-data-58b9; https://ppc.land/reddit-to-halt-public-data-api-access-in-march-2027-as-14-000-apps-register/).
- API OAuth: requiere app aprobada; no se aceptan solicitudes desde el 31-oct-2026; retirada para apps no registradas el 12-ene-2027 y cierre del acceso público en marzo de 2027 (TechCrunch, PPC Land, https://data365.co/blog/reddit-api-limits). Uso comercial con aprobación escrita expresa (Responsible Builder Policy, leída en copia de terceros: sin confirmar en la fuente oficial). Límite citado: 100 consultas/min por client ID (data365; sin confirmar en fuente oficial).
- Estadísticas: ninguna sin credenciales; la puntuación de Reddit no son votos ni descargas de un atajo.
- Estrategia: no conectar. Catálogo local con enlace permanente a la publicación, autor `u/…` y el iCloud que publique el autor, añadidos durante la curación; botón «Ver en Reddit».

## 6. Automators Talk (https://talk.automators.fm/c/shortcuts/14)

Discourse 2026.3.0-latest (https://talk.automators.fm/about.json).

### Acceso verificado (sin clave, 2026-12-10)
- https://talk.automators.fm/c/shortcuts/14.json (30 temas; `?page=N`), `/c/shortcuts/14/l/latest.json`, `/l/top.json` (50 temas; `?period=yearly|quarterly|monthly|weekly|daily`), `/l/hot.json`, `https://talk.automators.fm/t/{id}.json` (hasta 20 mensajes) y `/t/{id}/posts.json`.
- RSS: https://talk.automators.fm/latest.rss (permitido). `/c/*.rss` y `/t/*/*.rss` están prohibidos en https://talk.automators.fm/robots.txt: no usarlos.
- Sin ETag, Last-Modified ni cabeceras de límite; `Cache-Control: no-cache, no-store`.

### Estadísticas
Por tema: vistas, me gusta, respuestas, participantes, fechas y clics por enlace saliente. No son descargas ni votos de atajos. Los enlaces iCloud solo aparecen en el HTML de los mensajes.

### Condiciones y límites
https://talk.automators.fm/tos: contribuciones bajo CC BY-NC-SA 3.0 (no copiar el texto en una app de pago). Límites por defecto de Discourse: 200 peticiones/min y 50 cada 10 s por IP (https://meta.discourse.org/t/available-settings-for-global-rate-limits-and-throttling/78612); los de este foro, sin confirmar. Sin permiso comercial explícito.

### Estrategia para AllThis
- Sección opcional «Conversaciones en Automators» (no catálogo instalable): `latest.json`, `hot.json` y `top.json?period=monthly`, refresco cada 12 h como mínimo, como mucho 3 peticiones por actualización y 1 cada 2 s, reintento exponencial ante 429/5xx, funcionamiento sin conexión desde caché.
- Guardar solo id, título, autor, fechas, vistas y me gusta del foro, etiquetados como tales, con enlace «Ver en el foro».
- Pedir `/t/{id}.json` solo cuando el usuario abra el tema, para extraer enlaces `routinehub.co/shortcut/{id}` o iCloud; avisar de que los publicó un usuario y no están verificados.
- Los resúmenes mensuales de gluebyte sirven como fuente fechada de «Tendencias» del catálogo local (no en directo).

## 7. Enlaces de iCloud y app Atajos

### Formato y validación
- `https://www.icloud.com/shortcuts/<ID>`, ID de 32 hexadecimales (https://wiki.archiveteam.org/index.php/Shortcuts). La página se genera con JavaScript.
- Validación en la app: HTTPS, host exactamente `www.icloud.com` (normalizar `icloud.com`), ruta `/shortcuts/`, 32 hexadecimales, sin acortadores, quitar puntuación final. Deduplicar por ID.
- Pedir la página no sirve para saber si existe: un ID inventado devuelve HTTP 200 (curl de un revisor, 2026-12-10).

### Endpoint `api/records` (no documentado)
- `https://www.icloud.com/shortcuts/api/records/<ID>` responde sin clave (200 con 77dfe31578ac4f6fb084ebb418b34a49 y f2ec4913997b407ea33ad416a496830a; 404 con un ID inventado). Trae nombre, color y glifo del icono, fechas de creación y modificación, `recordChangeTag`, `signingStatus` y `downloadURL` de icono, plist y archivo firmado; estos `downloadURL` contienen el marcador literal `${f}` (verificado el 2026-12-10).
- No trae descripción, autor legible, versión ni descargas.
- Las condiciones de iCloud (https://www.apple.com/legal/internet-services/icloud/, apartado de conducta) prohíben acceder por medios automatizados, y el encargo prohíbe depender de APIs privadas. Por eso **la versión de venta no lo llama**. Solo el desarrollador puede usarlo puntualmente durante la curación para confirmar nombre y fecha de un enlace.

### Importación
- Al pulsar Instalar: si hay `icloudUrl` verificado del autor, abrirlo con `UIApplication.open`; Atajos muestra la vista previa y el usuario pulsa «Añadir atajo». Si no, abrir la ficha original en Safari.
- Apple: quien recibe el enlace ve una descripción y lo añade con un botón (https://support.apple.com/guide/shortcuts/share-shortcuts-apdf01f8c054/ios); los atajos descargados muestran un aviso de que Apple no los revisó (https://support.apple.com/en-ca/guide/security-pdf/secec043bdae/web). El paso exacto de AllThis → Atajos en iOS 27 está sin confirmar hasta probarlo en el iPhone 13 Pro Max.
- `shortcuts://import-shortcut` solo aparece en la guía de iOS 12 (https://support.apple.com/en-lamr/guide/shortcuts/apd77a47304b/2.0/ios/12.0); la guía actual de x-callback-url aún menciona la importación (https://support.apple.com/guide/shortcuts/use-x-callback-url-apdcd7f20a6f/ios) pero no documenta ese comando. No usarlo.
- Registrar el intento como «instalación iniciada», nunca como «instalado». Volver a AllThis lo hace el usuario (o `x-success` en el flujo auxiliar descrito abajo).
- «Permitir atajos no fiables» en iOS 15: la fuente citada (https://discussions.apple.com/thread/253452250) redirige a la portada de soporte; sin confirmar. La guía actual solo menciona «Allow Running Scripts» (https://support.apple.com/guide/shortcuts/apdfeb05586f/ios).

### Detección de «instalado»
- No hay API pública que liste los atajos del usuario; `INVoiceShortcutCenter` solo ve los de la propia app añadidos a Siri (https://developer.apple.com/documentation/intents/invoiceshortcutcenter).
- Por defecto: botón «Ya lo tengo» del usuario.
- Opción avanzada: atajo auxiliar propio de AllThis («Comprobar atajos de AllThis»), publicado por el desarrollador e instalado una vez. AllThis lo llama con `shortcuts://x-callback-url/run-shortcut?name=<auxiliar>&input=text&text=<nombres candidatos>&x-success=allthis://…`; dentro usa «Get My Shortcuts» (https://matthewcassinelli.com/actions/get-my-shortcuts/), filtra solo esos nombres y devuelve en `result` las coincidencias (nunca la lista completa). Referencia: el atajo de Cassinelli «Get a list of my shortcut names» (https://www.icloud.com/shortcuts/f2ec4913997b407ea33ad416a496830a). Compara por nombre (falla si se renombra), abre Atajos de forma visible y en LiveContainer la vuelta por `allthis://` puede no llegar (https://livecontainer.github.io/docs/development/architecture). Todo sin confirmar hasta probarlo en el iPhone con iOS 27, en instalación directa y en LiveContainer; desactivarlo automáticamente si la vuelta no llega.
- Nunca usar `run-shortcut` con el nombre de un atajo de terceros para «ver si existe»: lo ejecutaría.

### Atajos propios de AllThis
Exponer las funciones como App Intents; `shortcuts://run-shortcut?name=…` (https://support.apple.com/guide/shortcuts/run-a-shortcut-from-a-url-apd624386f42/ios) solo para atajos propios.

## 8. Estrategia global para AllThis

| Sección | Origen de los datos | Frecuencia | Límite |
|---|---|---|---|
| Catálogo base, Recomendados, categorías, buscador | JSON local curado (este catálogo), actualizado con cada versión de AllThis | Con cada versión de la app | Sin red |
| Más descargados / Más votados | Instantáneas del catálogo local, por fuente y con fecha; ordenar solo dentro de la misma fuente | Con cada versión | Sin red; mostrar cifras solo con permiso |
| Tendencias | Resumen mensual de gluebyte más reciente (fechado) y, opcionalmente, temas `hot`/`top` de Automators | Local con cada versión; Automators ≥12 h | ≤3 peticiones por actualización |
| Actualizados recientemente | API de RoutineHub para favoritos y fichas abiertas | Al entrar si la caché tiene >24 h; deslizar para actualizar | 1 petición/ID/día; ≤25 ID por actualización; ≥2 s entre peticiones |
| Nuevos | Fecha de alta en el catálogo local; RSS de ShareShortcuts/Shortcuts Gallery solo con permiso | Con cada versión (RSS: ≤1/h o ≤1/día) | — |
| Avisos de nuevas versiones de favoritos | API de RoutineHub en segundo plano si iOS lo permite | ≤1 vez al día | Solo favoritos |
| Favoritos, Historial de instalaciones iniciadas | Locales | — | — |
| Atajos propios de AllThis | App Intents | — | — |

Otras reglas:
- Deduplicación por ID de RoutineHub, ID de iCloud y nombre normalizado + autor; preferir la publicación original con historial verificable.
- No sumar nunca descargas entre plataformas ni mezclar periodos (total, mes, semana).
- No sobrescribir atajos modificados por el usuario: AllThis nunca toca la biblioteca de Atajos; solo abre enlaces.
- Funcionamiento sin conexión desde la caché; ante errores, mostrar los datos guardados con su fecha.

## 9. Lo que no se puede hacer

1. **Clasificaciones en directo de descargas, votos o tendencias**: ninguna fuente tiene API para ello; `?sort=weekly_*` de RoutineHub no funciona; raspar listados choca con las condiciones de RoutineHub, ShareShortcuts y Shortcuts Gallery y con el `Crawl-delay: 120` de RoutineHub.
2. **Obtener el enlace iCloud de RoutineHub automáticamente**: la API no lo da y `/download/` usa un token que caduca y probablemente suma descargas.
3. **Leer Reddit**: RSS y `.json` cerrados; la API exige aprobación y no admite nuevas solicitudes; recoger credenciales de usuarios está prohibido por el encargo.
4. **Usar iOSHaven**: sin estadísticas ni licencia, copia sin atribuir y contenido de jailbreak.
5. **Instalación silenciosa**: Apple exige que el usuario confirme en Atajos; `import-shortcut` no es fiable y descargar o ejecutar el plist desde AllThis está descartado.
6. **Saber con certeza si un atajo está instalado**: no hay API pública; solo la declaración del usuario o el atajo auxiliar por nombre (sin confirmar en el dispositivo).
7. **Validar enlaces iCloud desde la app de venta**: la página siempre da 200 y el endpoint que sí distingue (`api/records`) no está documentado y el acceso automatizado choca con las condiciones de iCloud.
8. **Mostrar descripciones o notas originales**: hay que redactarlas en español con palabras propias (condiciones de RoutineHub, ShareShortcuts, Shortcuts Gallery y licencia CC BY-NC-SA de Automators).
9. **Repartir una clave de API del desarrollador entre compradores o pedirles claves**: prohibido por el encargo y, en Reddit, por sus condiciones.

## 10. Pendiente o sin confirmar

- Permisos escritos de RoutineHub, ShareShortcuts y Shortcuts Gallery para uso comercial (no solicitados).
- Límites de peticiones reales de RoutineHub y del foro de Automators.
- Adónde redirige `routinehub.co/download/{id}` y si las visitas a `/download/` suman descargas en ShareShortcuts.
- Correspondencia exacta cifra-ID del listado de RoutineHub (5870 aparece en el listado y no se identificó).
- Comportamiento de la importación desde AllThis en iOS 27, de `x-success` hacia `allthis://` en LiveContainer y en instalación directa, y del atajo auxiliar con «Get My Shortcuts».
- Si «Permitir atajos no fiables» sigue existiendo en iOS 27.
- Esquema y parámetros reales de `allthis://` para gastos (no se consultó el repositorio) y nombre exacto de la lista de Recordatorios usada para importar gastos.
- Páginas que no se pudieron reverificar: https://developer.apple.com/forums/thread/726203 (pide verificación humana), https://alternativeto.net/software/ios-haven/about (403), páginas oficiales de Reddit, web de Shortcuty Sign (403), fichas de RoutineHub vía WebFetch (403), el blog de RoutineHub (403).
