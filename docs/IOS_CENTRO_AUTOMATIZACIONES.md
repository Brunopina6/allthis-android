<!-- Centro de automatizaciones del iPhone (10-dic-2026): encargo literal del propietario, decisiones del director, lo implementado y las fuentes. -->

# Encargo del propietario (10-dic-2026): Centro de automatizaciones y biblioteca inteligente de atajos iOS

Texto literal del propietario:

Implementa un nuevo nodo dentro de AllThis llamado «Centro de automatizaciones». No elimines ni modifiques innecesariamente las funcionalidades existentes.

1. Catálogo conectado a internet

Crea una biblioteca dinámica de atajos utilizando las siguientes fuentes:

* https://routinehub.co/
* https://shareshortcuts.com/
* https://shortcutsgallery.com/
* https://ioshaven.com/
* https://www.reddit.com/r/shortcuts/
* https://talk.automators.fm/c/shortcuts/14

Investiga las APIs públicas, fuentes RSS y mecanismos de acceso permitidos de cada plataforma.

Documentación de RoutineHub:
https://api.routinehub.co/community-docs

Endpoint documentado de consulta de última versión:
GET https://routinehub.co/api/v1/shortcuts/{shortcut_id}/versions/latest

No inventes endpoints ni estadísticas. Si una fuente no permite consultar su catálogo automáticamente, utiliza un catálogo local seleccionado con enlaces originales y actualizaciones verificables.

2. Clasificaciones

Incluir las siguientes secciones:

* Más descargados.
* Más votados.
* Tendencias.
* Actualizados recientemente.
* Nuevos.
* Recomendados.
* Favoritos.
* Historial de instalaciones iniciadas.
* Atajos propios de AllThis.

Permitir ordenar por descargas, votos, valoración, nombre, fecha de publicación y actualización.

Las estadísticas deben mostrar su fuente y fecha de consulta. No sumar descargas de distintas plataformas como si fueran usuarios únicos.

3. Categorías

* Inteligencia artificial.
* Batería y diagnóstico.
* Multimedia.
* Productividad.
* Finanzas.
* Seguridad.
* Fotografía y vídeo.
* Música.
* Documentos.
* Domótica.
* Automóvil.
* Viajes.
* NFC.
* Personalización.
* Salud.
* Trabajo.
* Herramientas del sistema.
* Desarrollo de atajos.

4. Catálogo inicial obligatorio

Incluir las publicaciones originales de:

* Yas Download.
* R Download.
* All Media Downloader.
* Instagram Download.
* Instagram Media Saver.
* Water Eject.
* Battery Checker.
* Battery Report.
* Battery Status.
* Pro AI.
* Alpha AI Assistant.
* Auto Message.
* Smart Send.
* Save MobileGestalt.
* Signed Installer.
* Shortcut Source Tool.
* Dictionary Action Builder.
* Shortcut Source Helper.
* Join Shortcuts.
* Compressor.
* Apple Frames.
* Quick Menu.
* Grabio.
* HiRes Twitter.
* Threads Download.

Añadir otros atajos populares automáticamente cuando las fuentes permitan obtenerlos.

Enlaces iniciales verificados:

* Battery Checker: https://routinehub.co/shortcut/7696/
* Pro AI: https://routinehub.co/shortcut/15660/
* Yas Download: https://shareshortcuts.com/shortcuts/970-yas-download.html

Incluir también automatizaciones recomendadas para ahorro de batería, aparcamiento, alarmas basadas en calendario, registro de gastos, horarios laborales, CarPlay, NFC, limpieza de capturas, fondos inteligentes y domótica.

5. Diseño y ficha individual

Mantener exactamente la identidad visual de AllThis y adaptar automáticamente todos los elementos al tema seleccionado.

Respetar los colores, degradados, tarjetas, tipografías, bordes y animaciones existentes. Compatible con todos los temas actuales y futuros.

Cada tarjeta mostrará:

* Icono.
* Nombre.
* Categoría.
* Descargas.
* Valoraciones.
* Fuente.
* Indicador de actualización.

Al pulsar una sola vez sobre un atajo, abrir su ficha individual con:

* Nombre e icono.
* Breve descripción en español.
* Qué hace y para qué sirve.
* Autor original.
* Número de descargas y votos.
* Versión.
* Fecha de última actualización.
* Compatibilidad conocida con iOS.
* Requisitos y permisos conocidos.
* Servicios externos utilizados, cuando se conozcan.
* Botón Descargar o Instalar.
* Botón Volver atrás.
* Botón Favorito.
* Enlace a la publicación original.

La ficha debe ser clara, rápida y no estar sobrecargada.

6. Instalación desde AllThis

Al pulsar Instalar:

1. Obtener el enlace original de la versión disponible.
2. Priorizar el enlace oficial de iCloud del autor.
3. Abrir la importación mediante la aplicación Atajos de Apple.
4. Si no existe un enlace directo verificable, abrir la ficha oficial.
5. Permitir al usuario completar la instalación desde el sistema.
6. Regresar posteriormente a AllThis.

Apple requiere interacción del usuario para importar atajos compartidos. No prometer instalaciones silenciosas, permisos automáticos ni acceso a APIs privadas.

Registrar las instalaciones iniciadas. Solo marcar un atajo como instalado si puede confirmarse o el usuario lo indica.

7. Sistema de actualizaciones

* Actualización automática al entrar en el módulo cuando los datos estén caducados.
* Actualización manual deslizando hacia abajo.
* Comprobación periódica en segundo plano cuando iOS lo permita.
* Caché local con funcionamiento sin conexión.
* Avisos opcionales cuando haya nuevas versiones de favoritos.
* Comparación entre versión conocida y versión publicada.
* Historial de cambios.
* Detección de duplicados entre diferentes repositorios.
* Control de límites de peticiones.
* Recuperación ante errores de internet.

No sobrescribir automáticamente los atajos modificados por el usuario.

8. Buscador inteligente

Permitir búsquedas por nombre, categoría y finalidad, incluyendo consultas naturales en español:

* Quiero mejorar la duración de mi batería.
* Quiero saber dónde aparqué.
* Quiero registrar gastos.
* Quiero comprimir un vídeo.
* Quiero utilizar ChatGPT mediante Siri.

Implementar un buscador local eficiente antes de depender de una IA externa. Si ya existe un proveedor IA en AllThis, permitir su uso opcional.

9. Seguridad

* Mostrar siempre el autor y la procedencia.
* Utilizar HTTPS.
* Validar enlaces y destinos de descarga.
* Priorizar fuentes originales y enlaces iCloud verificables.
* Avisar sobre atajos obsoletos o sin compatibilidad confirmada.
* Advertir sobre posibles transferencias de datos personales a servicios externos.
* No ejecutar automáticamente código descargado.
* No recopilar credenciales, tokens ni claves API de los usuarios.
* No incluir atajos maliciosos.
* Respetar licencias y derechos de los autores.
* No redistribuir contenido restringido ni instalar certificados desconocidos.

10. Integración nativa con AllThis

Crear una sección separada de automatizaciones propias, utilizando App Intents para funciones de AllThis:

* Registrar gastos e ingresos.
* Consultar saldo y gastos.
* Añadir recordatorios.
* Crear cuentas atrás.
* Registrar horas extraordinarias.
* Guardar aparcamiento.
* Gestionar lista de compras.
* Crear notas mediante Siri.
* Consultar próximas alarmas.
* Exportar copias de seguridad.

Utilizar el repositorio de datos existente de cada módulo. No crear bases de datos financieras duplicadas.

Conservar la arquitectura dual: instalación directa mediante SideStore y ejecución en LiveContainer. Detectar capacidades disponibles y adaptar las funciones a cada entorno.

11. Verificación y entrega

Implementa funcionalidades reales, no pantallas de demostración.

Crea pruebas de búsqueda, ordenación, caché, actualizaciones, deduplicación, navegación y validación de enlaces.

Comprueba la compilación mediante GitHub Actions y prepara el IPA.

Distingue claramente lo implementado, lo verificado automáticamente y lo pendiente de probar en el iPhone 13 Pro Max con iOS 27.

No interrumpas el desarrollo de los demás módulos ni elimines funcionalidades existentes. Integra este trabajo en la hoja de ruta actual de AllThis.

---

## Decisiones del director (10-dic) y cómo quedan en el código

1. **RoutineHub**: solo `GET https://routinehub.co/api/v1/shortcuts/{id}/versions/latest` (campos `result`, `id`, `Version`, `URL`, `Notes`, `Release`). Se consulta al entrar con la caché caducada, al deslizar hacia abajo, al abrir una ficha y, para los favoritos, en segundo plano. Caché de 24 h por ID, como mucho 1 petición por ID al día, 25 ID por vuelta y 2 s entre peticiones. Reintento exponencial (2 s, 4 s) ante 429, 5xx o sin red, respetando `Retry-After` en segundos si no pasa de 60 s; un 429 que persiste pausa RoutineHub hasta `Retry-After` (como mínimo una hora). `Version` es texto libre: se compara normalizado (`AutoText.normVersion`) y la fecha sale de `Release` (`AutoText.parseRelease`, tolerante: «November 26, 2026», «Nov 26th, 2026», ISO). Las notas (`Notes`) no se leen ni se guardan: se enseña «Nueva versión X del <fecha>» y el enlace `https://routinehub.co/shortcut/{id}/changelog`. Nunca se lee HTML. → `AutomationSync.refreshRoutineHub`, `AutomationParsers.routinehub`, `AutomationEndpoints`.
2. **Automators**: `https://talk.automators.fm/c/shortcuts/14/l/latest.json`, `/l/hot.json` y `/l/top.json?period=monthly`; como mucho cada 12 h, 3 peticiones por vuelta con 2 s entre ellas (una por lista y sin reintentos; revisión 10-dic: antes cada lista se reintentaba y podían salir 9). Ante un 429 se para la tanda y no se pide nada del foro, ni las listas ni los temas, hasta `Retry-After` (como mínimo una hora: `forumPausedUntil`); si el servidor contesta mal, no se repite antes de una hora aunque se vuelva a entrar (`forumTriedAt`, `AutomationSync.forumDue`); sin conexión no cuenta como intento. Se guardan solo id, título, autor, fechas, visitas, me gusta y respuestas, rotulados como «Estadísticas del foro». Al abrir un tema se pide `/t/{id}.json` para sacar enlaces de RoutineHub e iCloud, con el aviso «Enlaces publicados por un usuario, no verificados». Nunca `/c/*.rss`. → `AutomationSync.refreshForum`, `AutomationSync.topicLinks`.
3. **RSS de ShareShortcuts y Shortcuts Gallery**: apagados por los conmutadores internos `AutomationConfig.rssShareShortcuts` y `AutomationConfig.rssShortcutsGallery` (false). El lector (`AutomationParsers.rss`) está hecho y probado; con el conmutador apagado la ruta ni siquiera está permitida (`AutomationEndpoints.allowed`).
4. **Reddit e iOSHaven**: sin conexión. iOSHaven, además, está en la lista de bloqueo de enlaces.
5. **iCloud `api/records`**: nunca se llama (la red solo admite las rutas de `AutomationEndpoints`; hay prueba).
6. **Estadísticas**: siempre «Fuente (lo que la distingue) · periodo · dato del <fecha>» (`AutoStat.caption`, también en las tarjetas sin pie propio: `AutoStat.figuresLine`), una por fuente en la ficha. No se suman plataformas ni se mezclan periodos. «Más descargados» y «Más votados» tienen una clasificación por fuente **y periodo** (`AutoRankSource`; revisión 10-dic: antes el resumen de gluebyte mezclaba 35 totales, 22 cifras del último mes y 3 de la última semana) y cada ficha del selector dice cuál es («RoutineHub (listado por popularidad)», «RoutineHub (resumen de gluebyte) · último mes»…). El selector «Ordenar» por descargas o votos usa la cifra de la fuente principal del atajo, la enseña con su fuente y fecha y agrupa por periodo (totales, último mes, última semana, sin cifra: `AutomationRanking.periodGroups`), de modo que nunca se compara una cifra mensual con un total. Conmutador interno por fuente `AutomationConfig.showFigures` (true de momento): si se pone a false, las cifras de esa fuente dejan de enseñarse en tarjetas, clasificaciones y fichas.
7. **Riesgo**: «ninguno», normal; «aviso», el texto de `riskNote` en la ficha; los 3 excluidos obligatorios (R⤓Download → «Obsoleto»; Save MobileGestalt y Signed Installer → «Bloqueado por seguridad») salen con su motivo y el enlace a la publicación original, sin «Instalar» (`AutomationInstall.target` = null; «Ver publicación original» usa `AutomationInstall.originalPost`). Los demás excluidos (Shazam to MP3, Spotify MP3, UNQ CINEMA, Everything Sideloading, E-sign) y la `listaBloqueoExtra` no se enseñan nunca (`AutoStatus.HIDDEN`) y bloquean los enlaces equivalentes del foro (ID de RoutineHub, ID de iCloud, nombres y hosts bloqueados). Revisión 10-dic: un tema se oculta si su título lleva todas las palabras que identifican al excluido, en cualquier orden y unión («Spotify to MP3», «Shazam → MP3», «E-Sign No Revoke for iOS 27»: `AutomationSafety.significant`); las fichas de RoutineHub de los excluidos se rechazan también con ceros delante, mayúsculas u otra ruta (`/Shortcut/015144/`); y en el buscador los bloqueados y obsoletos salen siempre detrás de todos los instalables.
8. **Instalar**: si hay `icloudUrl` del autor validado, se abre (Atajos enseña la vista previa y la persona pulsa «Añadir atajo»); si no, la publicación original. Nunca `icloudUrlSecundario` ni `shortcuts://import-shortcut`. Se apunta «instalación iniciada» con la fecha y la versión conocida; «instalado» solo con «Ya lo tengo». En LiveContainer se dice que hay que volver a AllThis a mano. AllThis no toca la biblioteca de Atajos (no puede ver si ya lo tienes ni sobrescribir nada). Qué hace Atajos al importar un atajo con el mismo nombre que uno que ya tienes **no está documentado por Apple** (búsqueda del 10-dic en las guías de Atajos sin resultado; solo hay testimonios de terceros y uno de macOS: https://www.macscripter.net/t/backup-and-restore-shortcuts/77137/12), así que la ficha no afirma nada (revisión 10-dic: antes decía «lo añade como uno nuevo o te pregunta si quieres sustituirlo»): dice que no está comprobado en iOS 27 y recomienda duplicar antes un atajo modificado (Atajos › mantener pulsado › Duplicar, guía de Apple: https://support.apple.com/guide/shortcuts/duplicate-shortcuts-apd6b467942c/ios). «Ya lo tengo» solo apunta la versión si se sabe cuál publica ahora el autor (RoutineHub respondió en las últimas 24 h, o el atajo no está en RoutineHub); si no, la decide la primera respuesta de RoutineHub: si esa versión salió el día de «Ya lo tengo» o antes, es la suya; si salió después, tiene la anterior (`AutomationRanking.verifiedVersion`). Al abrir la ficha durante una actualización completa, la consulta de su versión espera a que termine en vez de descartarse. El ayudante opcional con x-callback **no se ha hecho** (sin probar en el iPhone, no se ofrece).
9. **Validación de enlaces** (`ShortcutLinks.check`): https obligatorio; iCloud solo `www.icloud.com` (normaliza `icloud.com`), ruta `/shortcuts/` + 32 hexadecimales, sin acortadores ni puntuación final; hosts de confianza `routinehub.co`, `shareshortcuts.com`, `shortcutsgallery.com`, `talk.automators.fm`, `www.reddit.com`, `www.macstories.net` y los de los autores del catálogo; cualquier otro, solo tras una confirmación que enseña el host. Se rechazan usuario:contraseña, puertos, IP, espacios, acortadores y la lista de bloqueo. Hoy ningún flujo llega a esa confirmación: las publicaciones del catálogo son de hosts revisados y de los temas del foro solo se sacan fichas de RoutineHub y enlaces iCloud (lo demás no se enseña, como pide la decisión 1); el diálogo queda como defensa. Deduplicación (`AutomationDedup.merge`) por ID de RoutineHub, ID de iCloud (del autor y secundario) y nombre normalizado + autor, quedándose con la publicación original. Revisión 10-dic: se aplica al leer el catálogo (antes solo en las pruebas); si un duplicado está excluido, todo el grupo queda oculto y sus ID siguen bloqueando; y un enlace iCloud del foro que sea el secundario de un atajo del catálogo lleva a su ficha (con su aviso y su publicación original) y nunca se abre para instalar.
10. **Buscador local en español sin IA** (`AutomationSearch`): sin tildes, singular básico, palabras vacías, sinónimos e intenciones (batería; aparqué → aparcamiento/coche/CarPlay; gastos → finanzas/Apple Pay/Wallet; comprimir vídeo → Compressor; ChatGPT/Siri → IA), pesos nombre > palabras clave > finalidad > resumen > categoría, erratas pequeñas. Las 5 consultas del encargo dan resultados sensatos, también de los atajos propios (prueba `lasCincoBusquedasDelEncargoDanResultadosSensatos`). Botón opcional «Preguntar a la IA» (apagado por defecto) que solo reordena los resultados locales con la IA local (`applyAiOrder` nunca añade ni quita).
11. **Recetas**: las 10 del catálogo (`OwnAutomations.recipes`), con los pasos de iOS 27 de la guía de Apple (https://support.apple.com/guide/shortcuts/add-automations-apdfbdbd7123/10.0/ios/27: Atajos › atajo › Editar › Automatización › disparador; «Allow Running When Locked» en Editar › Info › Privacidad, solo con algunos disparadores) y la parte de AllThis comprobada en el código: buzones «AllThis · Coche» y «AllThis · Gastos», acciones «Registrar gasto en AllThis» y «Evento del coche en AllThis», y enlaces `allthis://trayecto?evento=fin|inicio`, `allthis://aparcar`, `allthis://gasto`, `allthis://fichar?accion=entrada|salida|alternar`, `allthis://capturas?nuevas=1`, `allthis://reprogramar` y `allthis://copia`. En LiveContainer, los enlaces se copian ya preparados con `InstallModes.shortcutLink`. Revisión 10-dic: de los pasos del catálogo se quitan los que hablan de AllThis (eran notas de la investigación, «nombre sin verificar», «parámetros sin confirmar aquí») y la parte de AllThis la dan solo los pasos comprobados; el de gastos usa la misma receta que Finanzas (`ExpenseCapture.recipe`: «Diccionario» y recordatorio «AT|gasto» en «AllThis · Gastos», o la acción «Registrar gasto en AllThis» con la instalación directa).
12. **iOS 27 confirmado** (`AutomationItem.ios27Confirmed`, revisión 10-dic): solo con una afirmación positiva («actualizada para iOS 27», «iOS 27 según la ficha», «compatible con / probado en / funciona en iOS 27») y sin que la compatibilidad ni el aviso hablen de iOS 27 sin confirmar, sin probar, con fallos o desaconsejado. Con el catálogo actual: Water Eject y Battery Checker. El resto enseña «No está confirmado en iOS 27».
13. **Privacidad de las consultas** (revisión 10-dic): la pantalla ya no dice «No se envía ningún dato tuyo». Dice que se pide la versión de cada atajo por su número, primero tus favoritos y los que tienes, así que RoutineHub ve qué atajos se consultan y la dirección IP (como al visitar sus fichas), pero no tu nombre, tu cuenta ni otros datos. Lo mismo en el interruptor de avisos de favoritos.
14. **Copia de seguridad** (revisión 10-dic): `AppData.automations` es un objeto y la restauración general solo lo tomaba si aquí seguía de fábrica. Ahora se junta campo a campo (`AutomationBackup.merge`, llamado desde `BackupMerge.fill`): favoritos, «Ya lo tengo», instalaciones, versiones conocidas, avisos ya hechos e historial se unen (lo de aquí gana si chocan); las cachés se quedan con lo más reciente; lo que describe este iPhone (pausas, últimos intentos, último error) no se toca.
15. **Aviso «Sin conexión»** (revisión 10-dic): es el de la última actualización completa (`refreshAll` lo reescribe al terminar); antes un aviso viejo se quedaba aunque RoutineHub no tuviera nada pendiente y el foro respondiera bien.

## Qué hay en el iPhone (iPhone 0.13)

- Nodo «Centro de automatizaciones» (`auto.shortcuts`, área Automatizaciones). Es un nodo solo del iPhone (`OwnNodes`): el árbol de Android no se toca. Está en el área, en «Ir a» (atajos, automatizaciones, shortcuts, RoutineHub, recetas), en «Seguir donde lo dejaste», en `allthis://abrir?seccion=auto.shortcuts` y en el bloqueo por nodo. No se fija en el Inicio (las tarjetas del Inicio son las del árbol de Android).
- Datos: catálogo empaquetado (`docs/atajos/catalogo-atajos.json`, 71 atajos y 10 recetas; `AutomationCatalogJson.kt` se genera con `node docs/atajos/generar-catalogo.js`, y la prueba `elCatalogoEmpaquetadoEsElDeDocs` falla si no coinciden). Lector tolerante: lo que esté roto se salta y queda anotado.
- Guardado en `AppData.automations` (al final, con valores por defecto; va en la copia de seguridad): favoritos, instalaciones iniciadas (id, fecha, versión, vía), «Ya lo tengo», versiones conocidas, caché de RoutineHub y del foro con fechas, último error, avisos de favoritos (apagados), versiones ya avisadas, historial de cambios, última revisión de favoritos y el botón de IA; desde la revisión del 10-dic, al final de `AutomationState` y con valor por defecto, `forumTriedAt` y `forumPausedUntil` (pausas del foro). Va en la copia y se junta campo a campo al restaurar (decisión 14).
- Pantalla: cabecera, explicación de qué se consulta, aviso discreto «Sin conexión · datos del <fecha>», buscador, categorías (las 18, con glifo en colores del tema), selector de orden (descargas, votos, valoración, nombre, publicación, actualización), secciones (Más descargados, Más votados, Tendencias, Más vistos del mes en el foro, Actualizados recientemente, Nuevos, Recomendados, Favoritos, Historial de instalaciones iniciadas, Atajos propios de AllThis) y opciones (avisos de favoritos, botón de IA). Deslizar hacia abajo actualiza. Tarjeta: glifo, nombre, categoría, fuente, cifras de la fuente principal y punto de actualización. Ficha: nombre e icono, autor, estado, qué hace y para qué sirve, aviso, cifras por fuente con fecha, versión, última actualización, historial de cambios y enlace al historial de RoutineHub, compatibilidad (avisa si iOS 27 no está confirmado o si es antiguo), requisitos y permisos, servicios externos, Instalar/Descargar, «Ya lo tengo», favorito, «Ver publicación original» y Volver. Fichas propias con pasos, enlaces que se copian y «Abrir en AllThis». Temas del foro con sus enlaces validados.
- Segundo plano: gancho `AppTriggers` «atajos» (`AutomationHooks`): al abrir y al volver (los dos modos) y con el `BGAppRefreshTask` que ya existe (modo directo), revisa solo los favoritos y como mucho una vez al día. Avisos opcionales con el notificador de siempre (`LocalNotice`), una vez por versión; con el nodo protegido, el aviso no dice qué atajo.
- Red: el cliente HTTP de siempre (`Http.requestFull`, URLSession) detrás de `AutomationNet`; abrir enlaces con `Links.open` detrás de `AutomationOpener`. User-Agent «AllThis», sin datos personales, solo https.
- Sin Swift nuevo, sin claves nuevas en Info.plist y sin permisos nuevos.

## Pendiente o sin probar en el iPhone

- Abrir enlaces de iCloud desde AllThis dentro de LiveContainer (se usa `UIApplication.openURL`, como el resto de la app): sin probar en el iPhone.
- Comportamiento de Atajos de iOS 27 al importar un atajo que ya existe: sin confirmar (ver arriba). Para comprobarlo en el iPhone: instalar dos veces el mismo atajo desde su ficha y anotar si Atajos lo añade aparte o pregunta.
- El diálogo «¿Abrir un sitio desconocido?» no tiene hoy ningún flujo que lo abra (ver decisión 9): no hay nada que probar en el iPhone; lo cubre la prueba de `ShortcutLinks.check` (enlaces `Ask`).
- Ayudante x-callback: no hecho.
- App Intents nuevas del Centro: las añadirá el siguiente paso en `OwnAutomations.intents`.
- Antes de vender AllThis: pedir permiso escrito a cada plataforma para enseñar cifras (si no, poner su `showFigures` a false) y para encender los RSS.

## Fuentes consultadas

- Informe de fuentes completo: `docs/IOS_ATAJOS_FUENTES.md`.
- API de RoutineHub: https://api.routinehub.co/community-docs y `https://routinehub.co/api/v1/shortcuts/{id}/versions/latest`.
- Foro de Automators (Discourse): https://talk.automators.fm/c/shortcuts/14 (`/l/latest.json`, `/l/hot.json`, `/l/top.json?period=monthly`, `/t/{id}.json`).
- Apple, «Add automations» en iOS 27: https://support.apple.com/guide/shortcuts/add-automations-apdfbdbd7123/10.0/ios/27
- Apple, duplicar atajos: https://support.apple.com/guide/shortcuts/duplicate-shortcuts-apd6b467942c/ios
- Importar un atajo con el mismo nombre (macOS): https://www.macscripter.net/t/backup-and-restore-shortcuts/77137/12
- LiveContainer no registra las App Intents de la app invitada: LiveContainer #1567 (ya citado en la documentación de la captura de gastos).
