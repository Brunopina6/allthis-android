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

1. **RoutineHub**: solo `GET https://routinehub.co/api/v1/shortcuts/{id}/versions/latest` (campos `result`, `id`, `Version`, `URL`, `Notes`, `Release`). Se consulta al entrar con la caché caducada, al deslizar hacia abajo, al abrir una ficha y, para los favoritos, en segundo plano. Caché de 24 h por ID, como mucho 1 petición por ID al día, 25 ID por vuelta y 2 s entre peticiones. Revisión del 10-dic (huecos de los críticos): al entrar o al deslizar solo se piden los atajos que ha tocado la persona (favoritos, «Ya lo tengo», instalaciones iniciadas y la ficha abierta), **nunca el resto del catálogo** (`AutomationSync.candidates`; antes se rellenaba con todo el catálogo instalable y dos deslizamientos el mismo día lo recorrían entero, contra la estrategia de `docs/IOS_ATAJOS_FUENTES.md` §1: «nunca recorrer el catálogo entero»); si de esos hay más de 25 pendientes, cada vuelta sigue por los nunca pedidos y los que más tiempo llevan sin pedirse (`AutomationSync.dueIds`; antes se pedían cada día los mismos 25); los 2 s se cuentan desde la última petición a RoutineHub de cualquier vuelta (ficha, favoritos o actualización completa), no solo dentro de una. Reintento exponencial (2 s, 4 s) ante 429, 5xx o sin red, respetando `Retry-After` si no pasa de 60 s, en segundos o como fecha HTTP (RFC 9110 §10.2.3 y §5.6.7, https://www.rfc-editor.org/rfc/rfc9110#section-10.2.3; también las formas antiguas RFC 850 y asctime; una fecha pasada cuenta como 0 y nunca se espera menos de 2 s: `AutomationSync.retryAfterMs`); un 429 que persiste pausa RoutineHub hasta `Retry-After` (como mínimo una hora). `Version` es texto libre: se compara normalizado (`AutoText.normVersion`) y la fecha sale de `Release` (`AutoText.parseRelease`, tolerante: «November 26, 2026», «Nov 26th, 2026», ISO). Las notas (`Notes`) no se leen ni se guardan: se enseña «Nueva versión X del <fecha>» y el enlace `https://routinehub.co/shortcut/{id}/changelog`. Nunca se lee HTML. → `AutomationSync.refreshRoutineHub`, `AutomationParsers.routinehub`, `AutomationEndpoints`.
2. **Automators**: `https://talk.automators.fm/c/shortcuts/14/l/latest.json`, `/l/hot.json` y `/l/top.json?period=monthly`; como mucho cada 12 h, 3 peticiones por vuelta con 2 s entre ellas (una por lista y sin reintentos; revisión 10-dic: antes cada lista se reintentaba y podían salir 9). Ante un 429 se para la tanda y no se pide nada del foro, ni las listas ni los temas, hasta `Retry-After` (como mínimo una hora: `forumPausedUntil`); si el servidor contesta mal, no se repite antes de una hora aunque se vuelva a entrar (`forumTriedAt`, `AutomationSync.forumDue`); sin conexión no cuenta como intento. Se guardan solo id, título, autor, fechas, visitas, me gusta y respuestas, rotulados como «Estadísticas del foro». Al abrir un tema se pide `/t/{id}.json` para sacar enlaces de RoutineHub e iCloud, con el aviso «Enlaces publicados por un usuario, no verificados». Nunca `/c/*.rss`. → `AutomationSync.refreshForum`, `AutomationSync.topicLinks`.
3. **RSS de ShareShortcuts y Shortcuts Gallery**: apagados por los conmutadores internos `AutomationConfig.rssShareShortcuts` y `AutomationConfig.rssShortcutsGallery` (false). El lector (`AutomationParsers.rss`) está hecho y probado; con el conmutador apagado la ruta ni siquiera está permitida (`AutomationEndpoints.allowed`).
4. **Reddit e iOSHaven**: sin conexión. iOSHaven, además, está en la lista de bloqueo de enlaces.
5. **iCloud `api/records`**: nunca se llama (la red solo admite las rutas de `AutomationEndpoints`; hay prueba).
6. **Estadísticas**: siempre «Fuente (lo que la distingue) · periodo · dato del <fecha>» (`AutoStat.caption`, también en las tarjetas sin pie propio: `AutoStat.figuresLine`), una por fuente en la ficha. No se suman plataformas ni se mezclan periodos. «Más descargados» y «Más votados» tienen una clasificación por fuente **y periodo** (`AutoRankSource`; revisión 10-dic: antes el resumen de gluebyte mezclaba 35 totales, 22 cifras del último mes y 3 de la última semana) y cada ficha del selector dice cuál es («RoutineHub (listado por popularidad)», «RoutineHub (resumen de gluebyte) · último mes»…). El selector «Ordenar» por descargas o votos usa la cifra de la fuente principal del atajo, la enseña con su fuente y fecha y agrupa por periodo (totales, último mes, última semana, sin cifra: `AutomationRanking.periodGroups`), de modo que nunca se compara una cifra mensual con un total. Conmutador interno por fuente `AutomationConfig.showFigures` (true de momento): si se pone a false, las cifras de esa fuente dejan de enseñarse en tarjetas, clasificaciones y fichas. «Tendencias» (revisión del 10-dic) enseña siempre, también sin conexión, el resumen mensual de gluebyte más reciente del catálogo (fuente local con fecha, como dice la tabla §8 de las fuentes): solo las descargas del último mes de ese resumen y de esa fecha (hoy, el del 01-09-2026), de los atajos que se pueden instalar (`AutomationRanking.trending`). Aparte salen «Populares en el foro» (`hot`) y, si no hay, «Recientes en el foro» con su propio título (antes los recientes salían como «Tendencias»), y «Más vistos del mes en el foro» (`top`).
7. **Riesgo**: «ninguno», normal; «aviso», el texto de `riskNote` en la ficha; los 3 excluidos obligatorios (R⤓Download → «Obsoleto»; Save MobileGestalt y Signed Installer → «Bloqueado por seguridad») salen con su motivo y el enlace a la publicación original, sin «Instalar» (`AutomationInstall.target` = null; «Ver publicación original» usa `AutomationInstall.originalPost`). Los demás excluidos (Shazam to MP3, Spotify MP3, UNQ CINEMA, Everything Sideloading, E-sign) y la `listaBloqueoExtra` no se enseñan nunca (`AutoStatus.HIDDEN`) y bloquean los enlaces equivalentes del foro (ID de RoutineHub, ID de iCloud, nombres y hosts bloqueados). Revisión del 10-dic: la `listaBloqueoExtra` se lee del JSON y bloquea de verdad (antes se leía y no la usaba nadie; el bloqueo estaba copiado a mano en el código): cada entrada lleva `hostsBloqueados` (más los hosts escritos en el patrón) que rechazan sus enlaces (`AutoCatalog.blockedHosts`, `ShortcutLinks.check`), y si el patrón no es un sitio, sus palabras (dos o más) ocultan los temas equivalentes del foro («YAS Download APK» → {yas, apk}). En el código solo queda iOSHaven, por decisión del director. Los avisos (`riskNote`) que se enseñan ya no llevan notas internas de la selección («revisarla antes de recomendar», «No incluir en Recomendados. Si AllThis decide…», «comprobar si pide clave propia antes de recomendarlo», «no destacar en Recomendados», «o ocultar»): se reescribieron en el JSON para quien usa la app (prueba `losAvisosDeLaFichaNoLlevanNotasInternas`). Revisión 10-dic: un tema se oculta si su título lleva todas las palabras que identifican al excluido, en cualquier orden y unión («Spotify to MP3», «Shazam → MP3», «E-Sign No Revoke for iOS 27»: `AutomationSafety.significant`); las fichas de RoutineHub de los excluidos se rechazan también con ceros delante, mayúsculas u otra ruta (`/Shortcut/015144/`); y en el buscador los bloqueados y obsoletos salen siempre detrás de todos los instalables.
8. **Instalar**: si hay `icloudUrl` del autor validado, se abre (Atajos enseña la vista previa y la persona pulsa «Añadir atajo»); si no, la publicación original. Nunca `icloudUrlSecundario` ni `shortcuts://import-shortcut`. Se apunta «instalación iniciada» con la fecha y la versión conocida; «instalado» solo con «Ya lo tengo», que sale siempre en la ficha de los que se pueden instalar (revisión del 10-dic: antes solo después de pulsar Instalar, y quien ya tenía el atajo tenía que abrir Atajos y dejar apuntada una instalación que no hizo). En LiveContainer se dice que hay que volver a AllThis a mano. AllThis no toca la biblioteca de Atajos (no puede ver si ya lo tienes ni sobrescribir nada). Qué hace Atajos al importar un atajo con el mismo nombre que uno que ya tienes **no está documentado por Apple** (búsqueda del 10-dic en las guías de Atajos sin resultado; solo hay testimonios de terceros y uno de macOS: https://www.macscripter.net/t/backup-and-restore-shortcuts/77137/12), así que la ficha no afirma nada (revisión 10-dic: antes decía «lo añade como uno nuevo o te pregunta si quieres sustituirlo»): dice que no está comprobado en iOS 27 y recomienda duplicar antes un atajo modificado (Atajos › mantener pulsado › Duplicar, guía de Apple: https://support.apple.com/guide/shortcuts/duplicate-shortcuts-apd6b467942c/ios). «Ya lo tengo» solo apunta la versión si se sabe cuál publica ahora el autor (RoutineHub respondió en las últimas 24 h, o el atajo no está en RoutineHub); si no, la decide la primera respuesta de RoutineHub: si esa versión salió el día de «Ya lo tengo» o antes, es la suya; si salió después, tiene la anterior (`AutomationRanking.verifiedVersion`). Al abrir la ficha durante una actualización completa, la consulta de su versión espera a que termine en vez de descartarse. El ayudante opcional con x-callback **no se ha hecho** (sin probar en el iPhone, no se ofrece).
9. **Validación de enlaces** (`ShortcutLinks.check`): https obligatorio; iCloud solo `www.icloud.com` (normaliza `icloud.com`), ruta `/shortcuts/` + 32 hexadecimales, sin acortadores ni puntuación final; hosts de confianza `routinehub.co`, `shareshortcuts.com`, `shortcutsgallery.com`, `talk.automators.fm`, `www.reddit.com`, `www.macstories.net` y los de los autores del catálogo; cualquier otro, solo tras una confirmación que enseña el host. Se rechazan usuario:contraseña, puertos, IP, espacios, acortadores y la lista de bloqueo. Hoy ningún flujo llega a esa confirmación: las publicaciones del catálogo son de hosts revisados y de los temas del foro solo se sacan fichas de RoutineHub y enlaces iCloud (lo demás no se enseña, como pide la decisión 1); el diálogo queda como defensa. Deduplicación (`AutomationDedup.merge`) por ID de RoutineHub, ID de iCloud (del autor y secundario) y nombre normalizado + autor, quedándose con la publicación original. Revisión 10-dic: se aplica al leer el catálogo (antes solo en las pruebas); si un duplicado está excluido, todo el grupo queda oculto y sus ID siguen bloqueando; y un enlace iCloud del foro que sea el secundario de un atajo del catálogo lleva a su ficha (con su aviso y su publicación original) y nunca se abre para instalar.
10. **Buscador local en español sin IA** (`AutomationSearch`): sin tildes, singular básico, palabras vacías, sinónimos e intenciones (batería; aparqué → aparcamiento/coche/CarPlay; gastos → finanzas/Apple Pay/Wallet; comprimir vídeo → Compressor; ChatGPT/Siri → IA), pesos nombre > palabras clave > finalidad > resumen > categoría, erratas pequeñas. Las 5 consultas del encargo dan resultados sensatos, también de los atajos propios (prueba `lasCincoBusquedasDelEncargoDanResultadosSensatos`). Botón opcional «Preguntar a la IA» (apagado por defecto) que solo reordena los resultados locales con la IA local (`applyAiOrder` nunca añade ni quita).
11. **Recetas**: las 10 del catálogo (`OwnAutomations.recipes`), con los pasos de iOS 27 de la guía de Apple (https://support.apple.com/guide/shortcuts/add-automations-apdfbdbd7123/10.0/ios/27: Atajos › atajo › Editar › Automatización › disparador; «Allow Running When Locked» en Editar › Info › Privacidad, solo con algunos disparadores) y la parte de AllThis comprobada en el código: buzones «AllThis · Coche» y «AllThis · Gastos», acciones «Registrar gasto en AllThis» y «Evento del coche en AllThis», y enlaces `allthis://trayecto?evento=fin|inicio`, `allthis://aparcar`, `allthis://gasto`, `allthis://fichar?accion=entrada|salida|alternar`, `allthis://capturas?nuevas=1`, `allthis://reprogramar` y `allthis://copia`. En LiveContainer, los enlaces se copian ya preparados con `InstallModes.shortcutLink`. Revisión 10-dic: de los pasos del catálogo se quitan los que hablan de AllThis (eran notas de la investigación, «nombre sin verificar», «parámetros sin confirmar aquí») y la parte de AllThis la dan solo los pasos comprobados; el de gastos usa la misma receta que Finanzas (`ExpenseCapture.recipe`: «Diccionario» y recordatorio «AT|gasto» en «AllThis · Gastos», o la acción «Registrar gasto en AllThis» con la instalación directa). Revisión del 10-dic (huecos): los pasos van en el orden de la automatización (`OwnAutomations.recipeSteps`: obligatorios del catálogo, los de AllThis, los opcionales del catálogo y al final las alternativas; antes, en la de gastos, «Opcional: Mostrar notificación» salía el primero, antes del recordatorio). Las recetas nombran y enlazan las acciones propias que les sirven (`OwnAutomation.related`, botón «Acción de AllThis: …» en la ficha): horario laboral → «Apuntar horas extra en AllThis» (como alternativa a fichar, para no contar dos veces), alarma según el calendario → «Próximas alarmas de AllThis», NFC y aparcamiento → «Guardar aparcamiento en AllThis», gastos → «Registrar gasto en AllThis» y «Apuntar gasto o ingreso», CarPlay → «Evento del coche en AllThis». Receta nueva «Crear notas con Siri» (ver el apartado de las acciones).
12. **iOS 27 confirmado** (`AutomationItem.ios27Confirmed`, revisión 10-dic): solo con una afirmación positiva («actualizada para iOS 27», «iOS 27 según la ficha», «compatible con / probado en / funciona en iOS 27») y sin que la compatibilidad ni el aviso hablen de iOS 27 sin confirmar, sin probar, con fallos o desaconsejado. Con el catálogo actual: Water Eject y Battery Checker. El resto enseña «No está confirmado en iOS 27».
13. **Privacidad de las consultas** (revisión 10-dic): la pantalla ya no dice «No se envía ningún dato tuyo». Dice que se pide la versión por su número solo de tus favoritos, de los que tienes o empezaste a instalar y de la ficha que abras (nunca el catálogo entero), así que RoutineHub ve qué atajos se consultan y la dirección IP (como al visitar sus fichas), pero no tu nombre, tu cuenta ni otros datos. Lo mismo en el interruptor de avisos de favoritos.
14. **Copia de seguridad** (revisión 10-dic): `AppData.automations` es un objeto y la restauración general solo lo tomaba si aquí seguía de fábrica. Ahora se junta campo a campo (`AutomationBackup.merge`, llamado desde `BackupMerge.fill`): favoritos, «Ya lo tengo», instalaciones, versiones conocidas, avisos ya hechos e historial se unen (lo de aquí gana si chocan); las cachés se quedan con lo más reciente; lo que describe este iPhone (pausas, últimos intentos, último error) no se toca.
16. **Huecos cerrados el 10-dic (tres críticos)**, además de los ya citados en 1, 6, 7, 8, 11 y 13:
    - Categorías: salen siempre las 18 del encargo (antes solo las que tenían algún atajo del catálogo, así que «NFC» no salía nunca) y al elegir una se enseñan también sus acciones y recetas de AllThis (`AutomationSearch.ownFor`; «NFC» enseña su receta y «Domótica» la suya y las de la compra). Si el catálogo no tiene atajos de esa categoría, se dice.
    - Punto de versión nueva en la tarjeta (`AutomationRanking.newVersion`): con «Ya lo tengo», si la publicada es otra; sin él, si RoutineHub dio una versión distinta de la anterior en los últimos 30 días y sigue siendo la publicada (con «Nueva versión X» bajo el nombre). Antes solo con «Ya lo tengo».
    - Servicios externos (`AutomationRanking.services`): «sin confirmar» (32 de los 71 atajos) ya no dice «Este atajo envía datos a servicios de terceros: sin confirmar», sino «No se sabe si este atajo envía datos a servicios de terceros: no está confirmado…»; con servicios nombrados, «Puede enviar datos a servicios de terceros: …»; «Ninguno…» con detalle (Save MobileGestalt) también se enseña; solo «Ninguno» o «Ninguno conocido» no sacan el bloque.
    - Autor y procedencia en todas las tarjetas (listas, buscador y clasificaciones): «categoría · fuente · autor» (`AutomationItem.shortAuthor`; si no se sabe, «autor sin confirmar»).
    - Avisos de favoritos: al encender el interruptor se pide el permiso de avisos (`Notifier.requestPermission`, como en Captura de gastos o Descargas); si iOS lo niega, la pantalla dice dónde activarlo y que mientras tanto las versiones nuevas se ven con el punto.
    - Icono: el de la categoría (glifo con los colores del tema). AllThis no puede enseñar el icono real del atajo sin incumplir las decisiones del director: RoutineHub solo lo da en su HTML (decisión 1: no raspar HTML; sus condiciones lo prohíben) y los enlaces iCloud solo por `api/records` (decisión 5: nunca se llama). La pantalla lo dice en la explicación de arriba.
    - El catálogo no crece solo. El encargo pide «añadir otros atajos populares automáticamente cuando las fuentes permitan obtenerlos»: hoy ninguna lo permite. RoutineHub no tiene API de listados (solo `versions/latest` por ID) y sus condiciones y su `robots.txt` (`Crawl-delay: 120`) impiden leer sus listados; ShareShortcuts y Shortcuts Gallery prohíben el uso automatizado o comercial (RSS apagado hasta tener permiso escrito); Reddit cerró RSS y JSON; iOSHaven no es fuente fiable; el foro de Automators no es un catálogo y sus enlaces no están verificados (`docs/IOS_ATAJOS_FUENTES.md` §9). Por eso los atajos nuevos, las clasificaciones y las cifras son una instantánea con fecha que llega con cada versión de AllThis, y los enlaces de los temas del foro se abren sueltos (no entran en Nuevos, Más descargados ni el buscador). La pantalla lo dice (`auto_no_crece`).
17. **Aviso «Sin conexión»** (revisión 10-dic): es el de la última actualización completa (`refreshAll` lo reescribe al terminar); antes un aviso viejo se quedaba aunque RoutineHub no tuviera nada pendiente y el foro respondiera bien.

## Qué hay en el iPhone (iPhone 0.13)

- Nodo «Centro de automatizaciones» (`auto.shortcuts`, área Automatizaciones). Es un nodo solo del iPhone (`OwnNodes`): el árbol de Android no se toca. Está en el área, en «Ir a» (atajos, automatizaciones, shortcuts, RoutineHub, recetas), en «Seguir donde lo dejaste», en `allthis://abrir?seccion=auto.shortcuts` y en el bloqueo por nodo. No se fija en el Inicio (las tarjetas del Inicio son las del árbol de Android).
- Datos: catálogo empaquetado (`docs/atajos/catalogo-atajos.json`, 71 atajos y 10 recetas; `AutomationCatalogJson.kt` se genera con `node docs/atajos/generar-catalogo.js`, y la prueba `elCatalogoEmpaquetadoEsElDeDocs` falla si no coinciden). Lector tolerante: lo que esté roto se salta y queda anotado.
- Guardado en `AppData.automations` (al final, con valores por defecto; va en la copia de seguridad): favoritos, instalaciones iniciadas (id, fecha, versión, vía), «Ya lo tengo», versiones conocidas, caché de RoutineHub y del foro con fechas, último error, avisos de favoritos (apagados), versiones ya avisadas, historial de cambios, última revisión de favoritos y el botón de IA; desde la revisión del 10-dic, al final de `AutomationState` y con valor por defecto, `forumTriedAt` y `forumPausedUntil` (pausas del foro). Va en la copia y se junta campo a campo al restaurar (decisión 14).
- Pantalla: cabecera, explicación de qué se consulta, aviso discreto «Sin conexión · datos del <fecha>», buscador, categorías (las 18 siempre, con glifo en colores del tema; cada una enseña también sus acciones y recetas de AllThis), selector de orden (descargas, votos, valoración, nombre, publicación, actualización), secciones (Más descargados, Más votados, Tendencias del catálogo, Populares (o Recientes) en el foro, Más vistos del mes en el foro, Actualizados recientemente, Nuevos, Recomendados, Favoritos, Historial de instalaciones iniciadas, Atajos propios de AllThis) y opciones (avisos de favoritos, botón de IA). Deslizar hacia abajo actualiza. Tarjeta: glifo de la categoría (no hay icono real: decisión 16), nombre, categoría, fuente, autor, cifras de la fuente principal con su fecha y punto de versión nueva. Ficha: nombre e icono, autor, estado, qué hace y para qué sirve, aviso, cifras por fuente con fecha, versión, última actualización, historial de cambios y enlace al historial de RoutineHub, compatibilidad (avisa si iOS 27 no está confirmado o si es antiguo), requisitos y permisos, servicios externos, Instalar/Descargar, «Ya lo tengo», favorito, «Ver publicación original» y Volver. Fichas propias con pasos, enlaces que se copian y «Abrir en AllThis». Temas del foro con sus enlaces validados.
- Segundo plano: gancho `AppTriggers` «atajos» (`AutomationHooks`): al abrir y al volver (los dos modos) y con el `BGAppRefreshTask` que ya existe (modo directo), revisa solo los favoritos y como mucho una vez al día. Avisos opcionales con el notificador de siempre (`LocalNotice`), una vez por versión; con el nodo protegido, el aviso no dice qué atajo.
- Red: el cliente HTTP de siempre (`Http.requestFull`, URLSession) detrás de `AutomationNet`; abrir enlaces con `Links.open` detrás de `AutomationOpener`. User-Agent «AllThis», sin datos personales, solo https.
- El catálogo no añadió Swift; las acciones propias (apartado siguiente) añaden `iosApp/AllThis/AllThisActionsIntents.swift` y amplían `AllThisAtajos`. Ninguna de las dos partes añade claves en Info.plist, permisos, entitlements ni extensiones.

## App Intents propias de AllThis (apartado 10 del encargo, 10-dic)

Diez funciones del encargo, más «Guardar aparcamiento» y «Exportar copia», con una sola lógica para todas las vías. Revisión del 10-dic (huecos): «Gestionar la lista de compras» ya no es solo llenarla y leerla: se añadieron «Marcar como comprado» y «Quitar lo comprado» (13 acciones en total).

**Lógica (commonMain, `data/OwnActions.kt`)**. Una función por acción, validada, sobre el almacén de siempre de cada módulo (ninguna base nueva; importes en céntimos):

| Acción (código) | Qué hace | Datos que toca |
|---|---|---|
| `movimiento` | Gasto o ingreso con importe, categoría (de Finanzas o propia; si no existe, «Otros» y se dice), nota y fecha | `AppData.movements` |
| `saldo` | Gastos e ingresos del mes, en qué se gasta más y saldo estimado (`Forecast.balanceToday`) | solo lee `movements` (sin datos de ejemplo) |
| `recordatorio` | Recordatorio de la agenda (`reminder = true`: campana en Tareas y bloque «Recordatorios» en Inicio) con fecha y hora (solo hora: hoy o mañana; las 00:00 de Atajos = sin hora, a la hora general de los avisos) y aviso; dice si los avisos están apagados | `AppData.tasks` (`Store.saveTask`) |
| `cuenta-atras` | Cuenta atrás y cuántos días faltan («24/12» ya pasado = el del año que viene) | `AppData.events` (`Store.saveCountdown`) |
| `horas-extra` | Horas extra en el calendario laboral del empleo (cobradas o compensadas); «1,5», «1:30», «90 min» | `AppData.workShifts` (`Store.saveShift`, `overtime = true`) |
| `aparcar` | Aparcamiento con la ubicación que pasa Atajos | registros `parking` (`Store.parkAt`) |
| `compra` / `compras` | Añadir productos sin repetir («leche, pan y 2 kg de manzanas»; como mucho 30 de una vez) y decir de verdad qué se añadió, a qué se le cambió la cantidad y qué ya estaba (los de ejemplo no cuentan) / decir lo que falta | `AppData.shopping` (`Store.addShopTextDetailed`) |
| `comprado` | Marca como comprados los productos nombrados que estén por comprar («leche y pan»); los de ejemplo no se tocan; dice lo que no estaba; se deshace (vuelven a estar por comprar y salen del historial) | `AppData.shopping` (`Store.markShopBought`, `Store.toggleShop` al deshacer) |
| `quitar-comprado` | Quita de la lista lo ya comprado (los de ejemplo no); va a «Eliminados recientemente» y se deshace | `AppData.shopping` → `AppData.trash` (`Store.moveToTrash`, `Store.restoreTrashed`) |
| `nota` | Nota con título y texto | `AppData.notes` (`Store.saveNote`) |
| `alarmas` | Próximas alarmas de AllThis (cuentas atrás con «Alarma» y temporizadores, 30 días) calculadas con `ReminderPlan` y `AlarmPlan`; si sonarán como alarma o como aviso urgente. No puede leer las de la app Reloj | solo lee |
| `copia` | Abre AllThis con `allthis://copia?forzar=1[&destino=…]` (la copia de siempre, con Face ID si hay bloqueo) | la de Ajustes › Copia automática |

- Todo lo que llega se trata como texto ajeno (`IncomingLinks.clean`), con límites de tamaño, fechas (como mucho un año para movimientos y horas, diez para recordatorios y cuentas atrás; nada en el pasado para recordatorios y cuentas atrás) e importes (1 céntimo a 100.000 €).
- Lo hecho se puede deshacer desde la pantalla (`OwnActions.undo`, que devuelve lo que se dice): movimientos, recordatorios, cuentas atrás, notas, productos y el aparcamiento (es una ficha) van a «Eliminados recientemente»; el aparcamiento además vuelve a dejar sin recoger el anterior y la compra devuelve las cantidades que cambió. Las horas extra no: los turnos de Trabajo no tienen papelera en ningún sitio de AllThis, así que el apunte se quita y la pantalla dice que no se puede recuperar (revisión 10-dic; antes decía «Eliminados recientemente» y no era verdad).
- Las consultas no dicen nada si su sección está protegida con Face ID (bloqueo por nodo) ni, desde fuera de la app, si AllThis tiene el bloqueo general. Las escrituras sí se hacen, pero la respuesta no enseña nada guardado: con la sección protegida o el bloqueo general, «Añadir a la compra» no dice qué había ya ni qué cantidades cambió, «Apuntar gasto o ingreso» no dice la categoría (diría si una propia existe) y las horas extra no dicen el empleo (revisión 10-dic). La vista previa de la pantalla tampoco dice la categoría con Finanzas cerrada.
- El registro técnico solo anota la acción y si salió bien (`TechLog.event("acciones", …)`), nunca importes, textos ni lugares.

**Modo B, instalada directamente (`iosApp/AllThis/AllThisActionsIntents.swift`)**. Una App Intent por acción: «Apuntar gasto o ingreso en AllThis», «Consultar saldo y gastos en AllThis», «Añadir recordatorio en AllThis», «Crear cuenta atrás en AllThis», «Apuntar horas extra en AllThis», «Guardar aparcamiento en AllThis», «Añadir a la compra en AllThis», «Ver lista de la compra de AllThis», «Marcar como comprado en AllThis», «Quitar lo comprado de la compra en AllThis» (revisión del 10-dic, `MarcarCompradoIntent` y `QuitarCompradoIntent`, sin frase porque los 10 atajos de app ya están usados), «Crear nota en AllThis», «Próximas alarmas de AllThis» y «Exportar copia de AllThis». Todas devuelven `IntentResult & ReturnsValue<String> & ProvidesDialog` (el diálogo es el texto de Kotlin y el valor sirve para el paso siguiente del atajo; la lista de la compra va un producto por línea).

- Cómo se ejecutan: las App Intents del target principal corren dentro del proceso de la app; el sistema la lanza si no está abierta y llama a `perform()` (respuesta de un ingeniero de Apple: https://developer.apple.com/forums/thread/833681; documentación: https://developer.apple.com/documentation/appintents/app-intents). Por eso Kotlin usa el mismo almacén que la pantalla (`AppStore.shared`): si AllThis está abierta, el cambio sale en pantalla al momento y no hay dos copias de los datos que se pisen. Cada `perform()` va en el hilo principal (`@MainActor`).
- iOS 26 y posteriores: `supportedModes` = `.background` (la copia, `.foreground`, porque necesita la app delante); en iOS 17–25 manda `openAppWhenRun`. Fuente: https://developer.apple.com/documentation/appintents/appintent/supportedmodes y https://developer.apple.com/documentation/appintents/intentmodes
- iPhone bloqueado: los datos de AllThis se guardan con `NSFileProtectionComplete` y no se pueden leer bloqueado. Las acciones piden `authenticationPolicy = .requiresLocalDeviceAuthentication` («the system asks the person to unlock their device if it’s currently locked», https://developer.apple.com/documentation/appintents/intentauthenticationpolicy/requireslocaldeviceauthentication). Si aun así los datos no están disponibles (`BackupDisk.protectedDataAvailable`), Kotlin no toca el almacén (empezaría vacío) y contesta «Desbloquea el iPhone…». Si el almacén no se pudo abrir (`Store.loadProblem`), tampoco hace nada. Para automatizaciones con el iPhone bloqueado siguen las de gastos de Wallet y del coche, que escriben en su buzón de archivos.
- Tras un recordatorio o una cuenta atrás se reprograman los avisos (`ReminderTick.run`), como hace el botón de un aviso con la app cerrada.
- Atajos de app (frases): solo puede haber un `AppShortcutsProvider` en el target y como mucho 10 atajos. Se amplió `AllThisAtajos` (ExpenseIntent.swift): «Registrar gasto» (el de Wallet que ya estaba) y 9 nuevos con frases en español que llevan `\(.applicationName)`: «Apuntar un movimiento en AllThis» (y «Apuntar un \(\.$tipo) en AllThis», con el tipo como parámetro de la frase), «Consultar mi saldo en AllThis», «Añadir un recordatorio en AllThis», «Crear una cuenta atrás en AllThis», «Apuntar horas extra en AllThis», «Añadir a la lista de la compra de AllThis», «Ver la lista de la compra de AllThis», «Crear una nota en AllThis» y «Próximas alarmas de AllThis». «Guardar aparcamiento» (necesita la ubicación de un paso anterior) y «Exportar copia» quedan como acciones dentro de Atajos. La prueba `elSwiftTieneLasAccionesYComoMuchoDiezAtajosDeApp` comprueba el límite, las frases y que cada acción del Centro esté en Swift con su nombre y su código.
- Gasto o ingreso (revisión 10-dic): la frase «Apuntar un ingreso en AllThis» apuntaba un gasto, porque el parámetro `tipo` tenía `default: .gasto` y Atajos no pregunta lo que ya tiene valor. Ahora `tipo` no tiene valor por defecto y la segunda frase lleva el tipo como parámetro (`"Apuntar un \(\.$tipo) en \(.applicationName)"`): con un `AppEnum` de valores fijos, cada valor amplía la frase («Apuntar un Gasto…», «Apuntar un Ingreso…») y la frase rellena el parámetro; con «Apuntar un movimiento…» Atajos pregunta el tipo. Una frase admite un solo parámetro (WWDC22 «Implement App Shortcuts with App Intents»: https://developer.apple.com/videos/play/wwdc2022/10170/ ; «A shortcut can also contain preconfigured parameters», https://developer.apple.com/documentation/appintents/app-shortcuts ; WWDC23 «Spotlight your app with App Shortcuts»: los parámetros de las frases pueden ser App Enums y conviene una frase sin parámetro para que Atajos lo pregunte, https://developer.apple.com/videos/play/wwdc2023/10102/). Lo comprueba `AccionesPropiasRevisionTest.laFraseDelIngresoNoApuntaUnGasto`; el Swift se comprueba en la CI.
- Siri (revisión del 10-dic): antes se daba por imposible («Sin Siri en la instalación con SideStore») sin haberlo probado. Lo que sí está documentado por Apple es que Siri ejecuta cualquier atajo de la persona al decir su nombre («Run shortcuts with Siri», https://support.apple.com/guide/shortcuts/apd07c25bb38/ios; con el dispositivo bloqueado, los atajos que abren apps piden desbloquear). Por eso cada ficha dice el camino que vale en los dos modos: guardar un atajo propio con la acción (instalada directamente) o con su enlace `allthis://accion/…` (LiveContainer) y lanzarlo por su nombre. Para «Crear notas mediante Siri» hay una receta propia, «Crear notas con Siri» (`OwnAutomations.siriNote`: «Dictar texto» + «Crear nota en AllThis», o «Codificar URL» + «Abrir URL» con `allthis://accion/nota?texto=…` en LiveContainer, y «Oye Siri, nota rápida»). Que Siri entienda directamente las frases de los atajos de app con la instalación de SideStore está **sin probar en el iPhone** y no se promete.
- La CI (macos-26) exige que `Metadata.appintents` nombre las 13 App Intents nuevas, además de las de gastos y coche. El Swift **se comprueba en la CI**: aquí no hay Mac.

**Modo A, dentro de LiveContainer**. Las App Intents no se registran (LiveContainer #1567). Cada acción tiene su enlace `allthis://accion/<acción>?…` (también `allthis://accion?tipo=<acción>&…`; alias como `…/gasto`, `…/ingreso`, `…/notas`), que el Centro copia ya preparado para LiveContainer (`InstallModes.shortcutLink`, `livecontainer-launch` con `open-url` en Base64). AllThis se abre, enseña qué va a hacer y no guarda nada hasta pulsar «Hacerlo» (las consultas se enseñan sin más); con la sección protegida, pide Face ID antes. Donde encaja hay buzón de Recordatorios, y la ficha dice cuándo no hace lo mismo que la acción (`OwnAutomation.inboxNote`, revisión 10-dic): «AllThis · Gastos» solo apunta gastos (un ingreso que llegue ahí se descarta, `no-es-un-gasto`), «AllThis · Coche» guarda el aparcamiento y «AllThis · Bandeja» no crea notas ni recordatorios: lo que se deja ahí entra en «Vaciar mi mente» y desde allí se convierte en nota o tarea. En LiveContainer, volver al atajo lo hace la persona.

**Centro**. La sección «Atajos propios de AllThis» enseña las 13 acciones (`OwnAutomations.actions`) con qué hacen, cómo usarlas en cada modo, la frase del atajo si la tienen, la nota de Siri, el enlace para «Abrir URL», el botón «Probar en AllThis» (un formulario con los mismos datos que pide la acción de Atajos, vista previa, «Hacerlo» y «Deshacer») y la receta relacionada si la hay (gastos con Apple Pay, horario laboral, aparcamiento, alarma según el calendario, notas con Siri y la copia desde Atajos); y, al revés, cada receta enlaza sus acciones.

**Pruebas**: `AccionesPropiasRevisionTest` (11, revisión de dos revisores del 10-dic; cada una fallaba con el código de antes): frase del ingreso, recordatorio con fecha sin hora, tipo «Recordatorio», deshacer horas extra y aparcamiento, cantidades de la compra, más de 30 productos, datos de ejemplo, escrituras con lo protegido, fechas con basura y buzones que no hacen lo mismo. `AccionesPropiasTest` (23): cada acción contra el almacén de verdad, validación, deshacer, consultas protegidas, iPhone bloqueado y datos sin abrir, enlaces `allthis://accion/…` (también por `livecontainer-launch`), buscador del Centro, el Swift (un solo proveedor, como mucho 10 atajos, frases con el nombre de la app) y cuatro recorridos de pantalla (enlace con confirmación y deshacer, consulta, enlace no válido, «Probar en AllThis» desde la ficha).

**Sin probar en el iPhone (13 Pro Max, iOS 27)**: que las 13 acciones salgan en Atajos con la instalación directa; que «Apuntar un Ingreso en AllThis» salga en Spotlight y apunte un ingreso, y que «Apuntar un movimiento en AllThis» pregunte el tipo; que pidan desbloquear con el iPhone bloqueado; que el diálogo se lea en Atajos y que el valor llegue al paso siguiente; que «Exportar copia» abra AllThis y lance la copia; que con AllThis abierta el cambio salga al momento en pantalla; los enlaces `allthis://accion/…` desde un atajo dentro de LiveContainer; «Marcar como comprado» y «Quitar lo comprado» desde Atajos; la receta «Crear notas con Siri» en los dos modos (que Siri lance el atajo por su nombre y, en LiveContainer, que el enlace llegue a AllThis); y si Siri entiende directamente las frases de los atajos de app con la instalación de SideStore.

## Lo implementado, lo verificado automáticamente y lo pendiente

**Implementado** (en la rama `ios`): todo lo descrito en las decisiones 1 a 17 y en «App Intents propias de AllThis».

**Verificado automáticamente** (pruebas de escritorio, `./gradlew :ios-shared:desktopTest`, con red, apertura de enlaces y reloj de mentira; pasan todas el 10-dic):
- `CentroAutomatizacionesTest` (32): catálogo empaquetado igual al JSON, 18 categorías, 25 obligatorios, excluidos, las 5 búsquedas del encargo, erratas, IA que solo reordena, ordenación, clasificaciones por fuente, límites y reintentos de RoutineHub, 429 y `Retry-After`, sin conexión, rutas permitidas, versión nueva y avisos, nodo protegido, favoritos una vez al día, foro, RSS apagado, validación de enlaces, instalar, deduplicación, atajos propios, registro del nodo, `AppData` y tres recorridos de pantalla.
- `CentroAutomatizacionesRevisionTest` (16): la revisión de dos revisores del 10-dic (periodos, copia de seguridad, límites del foro, temas equivalentes, iCloud secundario, cifras con fecha, «Ya lo tengo», aviso de error, ceros en los ID, recetas sin notas internas, iOS 27 confirmado, deduplicación en la app).
- `CentroAutomatizacionesHuecosTest` (19): los huecos de los tres críticos (RoutineHub solo para lo de la persona y en rotación, `Retry-After` con fecha, 2 s entre vueltas, lista de bloqueo del JSON, orden de la receta de gastos, recetas enlazadas con las acciones, notas con Siri, tendencias con fecha, categorías con recetas, punto de versión nueva, servicios externos, avisos sin notas internas, autor en las tarjetas, lista de la compra desde Atajos y cuatro recorridos de pantalla: tendencias sin conexión y NFC, autor y «Ya lo tengo» sin instalar, permiso de avisos, receta → acción).
- `AccionesPropiasTest` (23) y `AccionesPropiasRevisionTest` (11): las acciones propias (ver su apartado), incluido que el Swift tenga cada acción con su nombre y su código, un solo `AppShortcutsProvider` y como mucho 10 atajos de app con `\(.applicationName)`.
- Compilación de Kotlin para el iPhone: `:ios-shared:compileKotlinIosArm64` y `:ios-shared:compileKotlinIosSimulatorArm64`.

**No verificado aquí**: el Swift (`AllThisActionsIntents.swift`, `AllThisAtajos` en `ExpenseIntent.swift`) y la comprobación de `Metadata.appintents` de `.github/workflows/ios.yml` **se comprueban en la CI** (macos-26, Xcode 26): aquí no hay Mac y el trabajo del iPhone va en commits locales (no se sube a GitHub sin que lo pida el propietario). La IPA con el Centro queda pendiente de que la CI compile en verde.

## Pendiente o sin probar en el iPhone

- Peticiones reales desde el iPhone (URLSession, `Http.requestFull`) a RoutineHub y al foro de Automators, en los dos modos: al entrar con la caché caducada, al deslizar hacia abajo y al abrir una ficha; que el indicador de deslizar se vea y se quite.
- Revisión de favoritos con `BGAppRefreshTask` con AllThis instalada directamente (iOS decide cuándo; sin periodicidad garantizada) y al abrir la app dentro de LiveContainer.
- Aviso de versión nueva de un favorito con `LocalNotice` (permiso concedido y denegado; dentro de LiveContainer, que llegue y que tocarlo abra LiveContainer).
- Abrir el enlace iCloud de un atajo con AllThis instalada directamente (que Atajos enseñe la vista previa) y volver a AllThis; lo mismo con la publicación original en Safari.
- «Preguntar a la IA» con el modelo local de verdad (`LocalAiModel`): que conteste con números y que solo reordene.

- Abrir enlaces de iCloud desde AllThis dentro de LiveContainer (se usa `UIApplication.openURL`, como el resto de la app): sin probar en el iPhone.
- Comportamiento de Atajos de iOS 27 al importar un atajo que ya existe: sin confirmar (ver arriba). Para comprobarlo en el iPhone: instalar dos veces el mismo atajo desde su ficha y anotar si Atajos lo añade aparte o pregunta.
- El diálogo «¿Abrir un sitio desconocido?» no tiene hoy ningún flujo que lo abra (ver decisión 9): no hay nada que probar en el iPhone; lo cubre la prueba de `ShortcutLinks.check` (enlaces `Ask`).
- Ayudante x-callback: no hecho.
- App Intents propias: hechas (apartado «App Intents propias de AllThis»); lo que queda por probar en el iPhone está en su último párrafo.
- Antes de vender AllThis: pedir permiso escrito a cada plataforma para enseñar cifras (si no, poner su `showFigures` a false) y para encender los RSS.

## Tabla final (10-dic): implementado, verificado y pendiente

Estado al cerrar el Centro en la rama `ios` (commit de documentación del 10-dic). Suite completa: 1417 pruebas de
`:ios-shared:desktopTest` en 104 clases, 0 fallos; `compileKotlinIosArm64` y `compileKotlinIosSimulatorArm64` sin
errores. «LC» = dentro de LiveContainer; «directa» = instalada directamente con SideStore.

| Implementado | Verificado automáticamente (qué prueba) | Pendiente de probar en el iPhone 13 Pro Max con iOS 27 |
|---|---|---|
| Catálogo empaquetado (71 atajos, 10 recetas, 18 categorías), deduplicado y con lector tolerante (LC y directa) | `CentroAutomatizacionesTest` (catálogo igual al JSON, 18 categorías, 25 obligatorios, deduplicación), `CentroAutomatizacionesRevisionTest.elCatalogoDeLaAppSaleDeduplicado` | Que la lista se vea en los siete temas y que las 18 categorías se lean |
| RoutineHub: solo lo que toca la persona, caché de 24 h, 25 por vuelta en rotación, 2 s entre peticiones, `Retry-After` en segundos o fecha, pausa ante 429 (LC y directa) | `CentroAutomatizacionesTest` (límites, reintentos, 429), `CentroAutomatizacionesHuecosTest` (`routineHubSoloPreguntaPorLoQueTocaLaPersona…`, `conMasDe25Pendientes…`, `retryAfterTambienConFechaHttp`, `dosSegundosEntrePeticiones…`) | Peticiones reales con URLSession en los dos modos; que sin favoritos no haya peticiones (registro técnico) |
| Foro de Automators: 3 peticiones como mucho, pausa de una hora si falla o pide esperar, temas aparte con enlaces «no verificados» | `CentroAutomatizacionesRevisionTest` (`elForoHaceComoMuchoTresPeticionesYNoRepiteEnSeguida`, `unRetryAfterDelForoParaLaTandaYSeRespeta`) | Que «Populares en el foro» se llene y que un tema enseñe sus enlaces |
| Cifras con fuente, periodo y fecha, sin mezclar fuentes ni periodos; tendencias con fecha; autor en cada tarjeta | `CentroAutomatizacionesRevisionTest` (`ordenarPorDescargasOVotosNoMezclaPeriodos`, `laCifraDeLaTarjetaLlevaFuentePeriodoYFecha`), `CentroAutomatizacionesHuecosTest` (`tendenciasDelCatalogo…`, `elAutorSaleEnLasTarjetas`) | Leer las tarjetas de «Battery Status» y «Tendencias» en modo avión |
| Ficha: versión, iOS 27 confirmado solo con afirmación positiva, servicios externos, avisos de riesgo, punto de versión nueva | `ios27SoloSeDaPorConfirmadoConUnaAfirmacionPositiva`, `losServiciosExternosDicenLaVerdad`, `losAvisosDeLaFichaNoLlevanNotasInternas`, `elPuntoDeVersionNueva…` | Abrir Battery Checker y Battery Report y leer la ficha con VoiceOver |
| Instalación: enlace iCloud del autor o publicación original; Atajos pide confirmar; «Ya lo tengo» con la versión real, también sin instalar | `CentroAutomatizacionesTest` (instalar, validación de enlaces), `yaLoTengoSinConsultarNoApuntaLaVersionDelCatalogo`, `autorYaLoTengoSinInstalarYServiciosDesconocidos` | Que Atajos enseñe la vista previa y pida confirmar en los dos modos; volver a AllThis (a mano en LC); qué hace Atajos de iOS 27 con un nombre repetido |
| Favoritos, historial y avisos opcionales de versiones nuevas (permiso al encender); revisión de favoritos al abrir (LC y directa) y con `BGAppRefreshTask` (solo directa) | `CentroAutomatizacionesTest` (favoritos una vez al día, nodo protegido), `losAvisosDeFavoritosPidenPermiso`, `restaurarUneLosFavoritosYLasInstalacionesDeLaCopia` | Aviso real de una versión nueva (permiso concedido y denegado; en LC lo abre LiveContainer); revisión en segundo plano al día siguiente con la instalación directa |
| Actualizar al entrar, al deslizar y al abrir una ficha; aviso «Sin conexión · datos del <fecha>» que se borra | `elAvisoDeSinConexionSeBorraSiLaActualizacionVaBien`, `laFichaEsperaALaActualizacionEnCursoEnVezDeDescartarse` | Deslizar con y sin conexión y ver que el indicador se quita y el aviso desaparece |
| Buscador en español (tildes, erratas, plurales), instalables primero, orden, IA local opcional que solo reordena | `lasCincoBusquedasDelEncargoDanResultadosSensatos`, `elBuscadorPerdonaTildesErratasYPlurales` | «Preguntar a la IA» con el modelo local real |
| Seguridad: solo RoutineHub e iCloud revisados, excluidos ocultos también con otro nombre, fichas de excluidos rechazadas, lista de bloqueo del JSON | `validacionDeEnlacesTambienMaliciosos`, `losTemasConNombresEquivalentesDeLosExcluidosSeOcultan`, `lasFichasDeExcluidosConCerosOMayusculasSeRechazan`, `laListaDeBloqueoDelCatalogo…` | Nada que tocar en el iPhone: es lógica pura |
| 13 acciones propias con «Probar en AllThis», «Hacerlo» y «Deshacer», y enlaces `allthis://accion` (LC y directa) | `AccionesPropiasTest` (23), `AccionesPropiasRevisionTest` (11), `laListaDeLaCompraSeGestionaDesdeAtajos`, `laRecetaEnlazaConSuAccionEnLaFicha` | Abrir un enlace `allthis://accion` desde un atajo con «Abrir URL» dentro de LC |
| App Intents de las 13 acciones y 10 frases de atajo de app en `AllThisAtajos` (solo directa) | `AccionesPropiasTest.elSwiftTieneLasAccionesYComoMuchoDiezAtajosDeApp` (solo revisa el texto del Swift); el Swift **se comprueba en la CI** | Que salgan en Atajos y Spotlight, que «Apuntar un Ingreso en AllThis» apunte un ingreso, que pidan desbloquear con el iPhone bloqueado |
| Recetas en orden y enlazadas con las acciones; receta «Crear notas con Siri» | `laRecetaDeGastosVaEnElOrden…`, `lasRecetasEnlazanConLasAccionesPropias`, `notasConSiriEnLosDosModos` | Seguir la receta de gastos con un pago de 1 € y decir «Oye Siri, nota rápida» en los dos modos |

**Antes de vender AllThis**: hay que pedir **permiso escrito** a RoutineHub (para usar su API `versions/latest` y enseñar
sus cifras), a ShareShortcuts y a Shortcuts Gallery (para leer sus RSS y enseñar sus datos). Mientras no lo haya, los RSS
siguen apagados (`AutomationConfig.rssShareShortcuts` y `AutomationConfig.rssShortcutsGallery` a false) y, si alguna
plataforma no da permiso para las cifras, su `showFigures` se pone a false.

## Fuentes consultadas

- Apple, ejecutar atajos con Siri por su nombre: https://support.apple.com/guide/shortcuts/apd07c25bb38/ios
- `Retry-After` (segundos o fecha HTTP): RFC 9110 §10.2.3, https://www.rfc-editor.org/rfc/rfc9110#section-10.2.3 ; formato de fecha HTTP (IMF-fixdate, RFC 850, asctime): §5.6.7, https://www.rfc-editor.org/rfc/rfc9110#section-5.6.7

- Informe de fuentes completo: `docs/IOS_ATAJOS_FUENTES.md`.
- API de RoutineHub: https://api.routinehub.co/community-docs y `https://routinehub.co/api/v1/shortcuts/{id}/versions/latest`.
- Foro de Automators (Discourse): https://talk.automators.fm/c/shortcuts/14 (`/l/latest.json`, `/l/hot.json`, `/l/top.json?period=monthly`, `/t/{id}.json`).
- Apple, «Add automations» en iOS 27: https://support.apple.com/guide/shortcuts/add-automations-apdfbdbd7123/10.0/ios/27
- Apple, duplicar atajos: https://support.apple.com/guide/shortcuts/duplicate-shortcuts-apd6b467942c/ios
- Importar un atajo con el mismo nombre (macOS): https://www.macscripter.net/t/backup-and-restore-shortcuts/77137/12
- LiveContainer no registra las App Intents de la app invitada: LiveContainer #1567 (ya citado en la documentación de la captura de gastos).
- App Intents: https://developer.apple.com/documentation/appintents/app-intents ; `supportedModes`: https://developer.apple.com/documentation/appintents/appintent/supportedmodes ; `IntentModes`: https://developer.apple.com/documentation/appintents/intentmodes ; `IntentAuthenticationPolicy`: https://developer.apple.com/documentation/appintents/intentauthenticationpolicy ; `IntentDialog`: https://developer.apple.com/documentation/appintents/intentdialog
- Dónde se ejecutan las App Intents del target principal (en el proceso de la app): https://developer.apple.com/forums/thread/833681
- Parámetros en las frases de los atajos de app (uno por frase, valores fijos; App Enums o App Entities): https://developer.apple.com/videos/play/wwdc2022/10170/ y https://developer.apple.com/videos/play/wwdc2023/10102/ ; atajos con parámetros ya puestos: https://developer.apple.com/documentation/appintents/app-shortcuts ; `AppShortcut` con presentación de parámetros: https://developer.apple.com/documentation/appintents/appshortcut/init(intent:phrases:shorttitle:systemimagename:parameterpresentation:)
