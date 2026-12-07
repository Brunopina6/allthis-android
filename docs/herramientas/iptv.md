# IPTV Analyzer (NODE-IPT, `tools.iptv`)

Herramientas › IPTV Analyzer. Módulos: `:feature-iptv` (pantalla) y `:core-iptv` (lógica pura en JVM, con pruebas). Ningún `feature-*` depende de otro: usa `core-scan` (OCR) y `core-data`/`core-security` (claves).

**Para qué sirve:** revisar listas M3U/M3U8 propias, públicas autorizadas o de un proveedor con el que el usuario tiene acceso legítimo.
**Qué no hace (por diseño):** no reproduce ni descarga emisiones, no prueba usuarios ni contraseñas (ni de terceros ni del propio usuario), no accede a cuentas compartidas, no elude restricciones (geobloqueo, DRM, límites del proveedor) y no busca listas en Internet.

## Capacidades
| Función | Clase (docs/HERRAMIENTAS.md) | Estado |
|---|---|---|
| Pegar texto (lista o texto con enlaces) | Nativa sin root | Hecho |
| Abrir archivo M3U/M3U8 con el selector del sistema (SAF) | Nativa sin root | Hecho |
| «Abrir con» / «Compartir» un archivo M3U desde otra app (`audio/x-mpegurl`, `audio/mpegurl`, `application/vnd.apple.mpegurl`, `application/x-mpegurl`) | Nativa sin root | Hecho (solo `content://`) |
| Foto o captura con OCR local (`core-scan/OcrEngine`, sin Internet) | Nativa sin root | Hecho |
| Vista previa: resumen, líneas inválidas, texto editable con secretos ocultos, corregir o quitar entradas antes de guardar | Nativa sin root | Hecho |
| Diagnóstico de listas autorizadas | Requiere red y la marca «Tengo permiso» | Hecho |
| Orden (nombre, categoría, importación, estado, latencia), filtros (estado, categoría, favoritos, sin comprobar) y buscador | Nativa sin root | Hecho |
| Favoritos e historial local (últimos 10 resultados por canal y 20 pasadas por lista) | Nativa sin root | Hecho |
| Exportar a M3U (sin credenciales por defecto) y compartir o abrir en un reproductor | Nativa sin root | Hecho |
| Guía de programación (EPG) | — | Pronto (solo se conserva la URL `url-tvg`) |
| Recibir **texto** compartido directamente | — | Pronto: ver «Intents» |
| Copia de seguridad de las listas | — | Pronto: ver «Límites» |

## Lector M3U (`M3uParser`, `IptvImporter`)
- `#EXTM3U` con `url-tvg`, `x-tvg-url` o `tvg-url` (varias separadas por comas), `#EXTINF:<duración> atributos,Título` con `tvg-id`, `tvg-name`, `tvg-logo`, `group-title`; `#EXTGRP`; se ignoran `#EXTVLCOPT`, `#KODIPROP`, `#EXT-X-…` y comentarios.
- BOM UTF-8/UTF-16, CRLF/CR/LF, líneas en blanco, comillas dobles o simples, valores sin comillas, comas dentro de comillas y en el título, claves en mayúsculas.
- Nunca falla: las líneas que no entiende se cuentan con su número y motivo (texto enmascarado). Un `#EXTINF` sin URL al final marca la lista como truncada.
- Límites: **20 MB** (se lee solo el principio) y **100.000 entradas**; líneas de más de 32 KB se descartan.
- Texto libre/OCR: corrige solo lo inequívoco (`hxxp`, espacios en «http : //», «http//», «https:/x», `[.]`, URL partida tras `/ = & ?`). Lo dudoso se deja para corregir a mano.
- Categorías unificadas sin distinguir mayúsculas ni tildes; duplicados por URL normalizada (esquema y servidor en minúsculas, sin puerto por defecto ni fragmento), conservando los nombres y logotipos alternativos.

## Diagnóstico (`StreamChecker`, `UrlPolicy`)
- Solo si el usuario marca **«Tengo permiso para comprobar esta lista»** (con diálogo de confirmación). Como mucho 500 canales por pasada (los del filtro actual).
- `HEAD`; si no se admite (400/405/501) o no dice el formato, `GET` con `Range: bytes=0-1023` y se leen como mucho 1024 bytes. Nada se guarda salvo el estado.
- HttpURLConnection (lo que ya usa AllThis), 8 s de tiempo límite, **máximo 4 a la vez**, 1 reintento con espera creciente ante tiempo agotado, error de red, 429 o 503; cancelar corta los sockets al momento.
- Redirecciones seguidas a mano, **máximo 3**, cada destino validado otra vez.
- Resultados: «Responde con cabecera M3U/HLS», «Accesible (responde)», «Error HTTP <código>», «Tiempo agotado», «DNS», «TLS», «HTTP sin cifrar bloqueado por Android», «Bloqueada por seguridad», «Demasiadas redirecciones», «Error de red». **Nunca «se reproduce»:** un 200 solo dice que el servidor respondió.
- Sin conexión: se avisa y no se intenta nada.

## Seguridad
- **Anti-SSRF:** solo `http`/`https` (nunca `file:`, `ftp:`, `content:`…). Se bloquean loopback, redes privadas (10/8, 172.16/12, 192.168/16, fc00::/7), enlace local (169.254/16, fe80::/10, metadatos de nube), CGNAT (100.64/10) e IPv4 dentro de IPv6, salvo que el usuario marque **«Es un equipo de mi red»**. 0.0.0.0/8, multidifusión y 240/4 se bloquean siempre. Basta una IP peligrosa entre las resueltas para bloquear.
- **Secretos:** se detectan `usuario:clave@`, parámetros (`username`, `password`, `token`, `key`, `auth`, `sig`, `mac`…), rutas Xtream (`/live|movie|series|timeshift/usuario/clave/…` y `/usuario/clave/123`). En pantalla siempre «•••»; los campos editables los ocultan carácter a carácter. `toString()` de entradas, canales y listas no incluye la URL real ni atributos. El registro de diagnóstico solo guarda recuentos (`list saved entries=…`, `check run total=… ok=…`); los errores de red nunca copian el mensaje de la excepción.
- **Almacenamiento:** `filesDir/iptv/`, cada lista en un JSON **cifrado** (AES-256-GCM por bloques, `SecureStream`) con una clave de datos aleatoria envuelta por Android Keystore (`SecretStore`, «iptv-dek»). Escritura atómica. No se usa `life_records` (miles de entradas por lista, texto sin cifrar y buscador) y no se toca Room.
- **Exportar:** por defecto sin credenciales (las rutas Xtream quedan como `usuario/clave` y se avisa de que no funcionarán así); con credenciales, aviso explícito. El archivo va a `cache/iptv-share/` (se vacía en cada exportación) y se comparte con `IptvFileProvider` (`${applicationId}.iptv`) y permiso temporal.

## Manifiesto
- Permisos: `INTERNET` y `ACCESS_NETWORK_STATE` (ya los pedían `core-cloud` y `core-maps`).
- `IptvShareActivity` (exportada, sin pantalla): `SEND` y `VIEW` (`content://`) con los cuatro tipos M3U. Lee como mucho 20 MB en segundo plano y abre AllThis en IPTV Analyzer (`com.allthis.OPEN_MODULE=iptv`), donde se revisa antes de guardar; no guarda nada sola.
- **No se registra `text/plain`**: `ShareActivity` ya acepta `*/*` y AllThis saldría dos veces en el menú «Compartir» de cualquier texto. El texto se pega en «Pegar texto».
- `IptvFileProvider` no exportado, solo `cache/iptv-share/`.

## Límites conocidos
- **http sin cifrar:** con `targetSdk 36` Android bloquea el tráfico http en claro y AllThis no tiene `networkSecurityConfig`. Las URL `http://` (la mayoría de listas IPTV) salen como «HTTP sin cifrar bloqueado por Android». Permitirlo es una decisión de seguridad de toda la app que debe aprobar el propietario (p. ej. una `network-security-config` con `cleartextTrafficPermitted`).
- **DNS rebinding:** la IP se comprueba antes de conectar, pero HttpURLConnection vuelve a resolver el nombre; un DNS malicioso podría cambiar la respuesta entre ambos pasos.
- Las listas **no entran en las copias de seguridad** ni pasan a otro teléfono (la clave es del Keystore de este). Si el Keystore pierde la clave, las listas no se pueden abrir (no se borran).
- Listas grandes: se cargan enteras en memoria al abrirlas; con 100.000 entradas puede tardar. El texto solo es editable por debajo de 64.000 caracteres (si no, se corrige entrada a entrada).
- La forma corta Xtream (`/a/b/123`) puede enmascarar rutas normales (se oculta de más, nunca de menos).
- Sin probar en el móvil: SAF, «Abrir con», OCR real, compartir y abrir en un reproductor.

## Pruebas
- `core-iptv` (38, datos sintéticos, sin Internet): M3uParserTest (9), SecretsAndOcrTest (7), UrlPolicyTest (4), StreamCheckerFakeTest (8), StreamCheckerLocalServerTest (7, servidor del JDK en 127.0.0.1: 200, 404, redirección, HEAD no admitido, tiempo agotado, bloqueo sin «mi red», cancelación), ChannelQueryTest (3).
- `core-common` IptvNodeTest; `app` IptvScreenshotTest (capturas `100_iptv` y `101_iptv_lista`).
