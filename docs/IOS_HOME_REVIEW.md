# Revisión del Inicio y la navegación: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, el Inicio y la navegación de Android
(`feature-dashboard`: `DashboardScreen.kt`, `DashboardViewModel.kt`, `ThemedHome.kt`, `HomeParts.kt`, `HubScreens.kt`;
`app/navigation`: `AllThisApp.kt` con `QuickAddSheet`, `ThemedNav.kt`; `core-designsystem` para los componentes) con el iPhone
(`ios-shared/src/commonMain/kotlin/com/allthis/ios/`).

Lógica nueva en `data/HomeReview.kt` (`HomeLogic`, sin Compose); pantallas en `ui/Home.kt` (Inicio y barra inferior) y
`ui/HomeMore.kt` («¿Qué quieres añadir?», «Módulos» y «Estadísticas»); rutas nuevas en `App.kt` (`Screen.QuickAdd`,
`Screen.AllAreas`, `Screen.HomeStats`). Pruebas en `InicioRevisionTest.kt` (25: lógica con fecha fija y el Inicio pulsado).
`feature-dashboard` no tiene pruebas en `src/test`; los casos se han escrito a partir del código de Android.

**Leyenda:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ➖ no aplica o límite de iOS.

**Datos:** no cambia `AppData` (ni campos nuevos ni renombrados). Las tarjetas siguen siendo las de `HomeSections`; la de
finanzas va dentro de «Tareas, notas y finanzas del mes» (la clave `stats`, a la que ya se traducía `FINANCE` de Android).

**Privacidad:** el Inicio recibe los datos ya sin las secciones protegidas y cerradas (`NodeLock.mask`), y la bóveda nunca
está en esos datos. La tarjeta de finanzas tampoco sale si Finanzas está protegido (aunque los presupuestos no lo estén).
Ninguna tarjeta ni resumen usa registros de salud.

## Cabecera y saludo

| Android | iPhone | Estado |
|---|---|---|
| Marca de cada tema (logotipo «A» o círculo de Salvia/Clásico) | Igual (`AllThisBrand` del sistema de diseño) | ✅ |
| Campana con punto si hay algo y hoja «Necesita tu atención» | Campana con punto (`campana`); al tocarla se despliega la tarjeta «Necesita tu atención» bajo la cabecera | 🆕 |
| «Necesita tu atención»: cuentas atrás que llegan hoy o mañana, las que ya han llegado y tareas vencidas | `HomeLogic.attention`; «Ha llegado el momento» solo el mismo día (en el iPhone las pasadas quedan en «Completados»); al tocar, Cuentas atrás o Tareas | 🆕 |
| Foto de perfil o iniciales → Perfil | Foto → Ajustes; sin foto, botón de Ajustes | ✅ (sin iniciales) |
| «+» de la cabecera (temas sin «+» en la barra) → «¿Qué quieres añadir?» | El «+» de la cabecera crea una nota directamente; «¿Qué quieres añadir?» está en el «+» central de la barra | 🟡 decisión iPhone (lo usan las pruebas y es el atajo más rápido) |
| Menú «⋮» del Clásico: Personalizar inicio, Elegir tema, Ajustes, Diagnóstico | «Personalizar inicio» al final del Inicio; tema y Diagnóstico en Ajustes | 🆕 / ✅ |
| Saludo por la hora (6–12, 13–20, resto) | Mismos tramos (`HomeLogic.greeting`) | ✅ |
| «Hola, Ana» con el nombre de pila | «Buenos días, Ana»: saludo por la hora y solo el nombre de pila (antes, el nombre completo) | 🆕 |
| Lema del tema o la fecha larga | Igual | ✅ |
| Resumen del día («2 cosas pendientes hoy · «Viaje» en 5 días») | Debajo de la fecha, en todos los temas (`HomeLogic.summary`, `resumen-dia`) | 🆕 |

## Buscador

| Android | iPhone | Estado |
|---|---|---|
| Barra «Buscar en AllThis» que abre el buscador | Lupa «Buscar en todo» en la cabecera, abre el mismo buscador | ✅ (botón en vez de barra, para que quepa en el iPhone) |
| Botón a la derecha: lector QR (Azul) | «Leer código QR» en «¿Qué quieres añadir?» | 🟡 |
| Botón a la derecha: filtros (Esmeralda) | Los filtros están en el propio buscador | ✅ |
| Botón a la derecha: dictado (Salvia, Neón) | ➖ Se usa el micrófono del teclado de iOS en el buscador. El dictado propio del iPhone (`DictateButton`) guarda una grabación, y para buscar no tiene sentido guardarla |

## Tarjetas

| Android | iPhone | Estado |
|---|---|---|
| Inicio vacío: «Bienvenido a AllThis», «Crear mi primera cuenta atrás», «Ver la app con datos de ejemplo (eliminables)» | `bienvenida` en el sitio de la cápsula (o arriba si está oculta); ejemplos con `isDemo` (`Store.addDemo`); además, «¿Vienes de Android? Trae tu copia en Ajustes» | 🆕 |
| Recuperar copia de Google (reinstalar Android) | ➖ La copia de Android se importa en Ajustes; Drive del iPhone espera su ID de OAuth | ➖ |
| «Contenido protegido oculto», con un toque y huella se abre todo | `inicio-protegido` con Face ID o el código: abre las secciones protegidas durante la sesión. Va al final del Inicio | 🆕 |
| **Hoy**: vencidas + las de hoy (también hechas, tachadas), primero lo pendiente; «Vencida»/«Atrasada» u hora; «Añadir» y «Ver todo» | `HomeLogic.agenda`; las de fecha futura ya no salen (antes salía cualquier pendiente); «Vencida», la hora o «Hoy»; marcar y desmarcar; «Añadir» y «Ver todo»; «y N más» | 🆕 |
| Tareas sin fecha en «Hoy» | El iPhone las enseña (sin hacer, o hechas hoy) porque se apuntan sin fecha desde Tareas | 🟡 más que Android, a propósito |
| Recordatorios con campana separados de las tareas | Como `TodayCard` de Android: debajo de las tareas, los recordatorios de hoy (y los sin fecha) con campana y sin casilla, por hora; al tocarlos se abre Tareas. Un recordatorio vencido sigue con las tareas, marcado «Vencida» (`HomeLogic.Agenda.reminders` y `taskRows`) | 🆕 9-dic |
| Vacío: «Nada pendiente para hoy. ¡Disfruta!» (toca para añadir) | Igual | 🆕 |
| Cápsula de líquido de cada tema (`LiquidPill`) | Igual, con lo hecho hoy | ✅ (en el iPhone la cápsula cuenta las tareas; la cuenta atrás va en su tarjeta) |
| **Próximos eventos**: 4 próximas con icono, color, lo que falta, cápsula y % | Arriba, las destacadas (hasta 2) o la más próxima en grande; debajo, la lista de Android (`inicio-proximos`): las 4 siguientes con franja de color, icono, fecha, lo que falta, cápsula y %, sin repetir las de arriba (`HomeLogic.upcomingRows`) | 🆕 9-dic (la prueba `destacadaSaleEnElInicio` ahora comprueba que la otra no está en la tarjeta grande, sino en la lista) |
| Cuentas destacadas (hasta 2, `pinned`) | En «Próximos eventos» con chincheta | 🆕 |
| Vacío: «Sin acontecimientos próximos» y «Crear cuenta atrás» | Igual | 🆕 |
| Tocar el evento abre su detalle | Tanto la tarjeta grande como cada fila abren el detalle de esa cuenta atrás (`Screen.CountdownEdit(id)`, con `CountdownDetail` arriba) | 🆕 9-dic |
| **Tus finanzas**: gastado este mes (neto), frase de «Cómo vas», presupuesto más gastado con cápsula (verde, amarillo, melocotón) y «N por revisar» | `HomeLogic.finance` con `FinMath` y `Budgets.states`; por revisar = «Por revisar» + posibles duplicados; no sale sin movimientos ni presupuestos, ni con Finanzas apagado o protegido | 🆕 |
| Estadísticas de Salvia (pendientes, avisos, eventos en 7 días) | El iPhone tiene su fila de Tareas, Notas y «Este mes» | 🟡 otra fila (la usan la prueba de Xcode y la de Windows) |
| Notas | Tarjeta propia del iPhone (fijadas primero) | ✅ (no existe en Android) |
| **Accesos**: áreas, fijadas y modo sencillo, nombres cortos | Igual con `HomeTiles` y los nombres cortos de `tileLabel` («IA», «Lector QR»…); chincheta en las fijadas | 🆕 nombres cortos |
| Rejillas por tema (3+2, filas de Amatista, «Ver todos») | Rejilla de 3 en todos los temas, con todos los accesos; «Módulos» en la barra | 🟡 misma información, una sola forma |
| Caducidades, aparcamiento, sugerencias | ➖ No son tarjetas del Inicio de Android (caducidades: en el resumen diario; aparcamiento: en su pantalla) | ➖ no se inventan |

## Personalizar, modo sencillo y módulos

| Android | iPhone | Estado |
|---|---|---|
| Ordenar y ocultar tarjetas (`homeOrder`, `hiddenSections`) | Ajustes › Personalizar inicio (ya hecho; comprobado: el orden y lo oculto se respetan en el Inicio nuevo) | ✅ |
| Orden de accesos y chincheta | Ya hecho | ✅ |
| Modo sencillo («Lo básico») | Ya hecho | ✅ |
| Módulos apagados | Desaparecen del Inicio, de «Módulos», de «¿Qué quieres añadir?» y de la tarjeta de finanzas; no se borra nada | ✅ / 🆕 |

## Navegación

| Android | iPhone | Estado |
|---|---|---|
| Barra inferior de cada tema: Salvia (Inicio, Agenda, «+», Mi mente, Más); Terracota (… Notas, Perfil); Esmeralda (… Estadísticas, Perfil); Amatista, Azul y Neón (… Tareas, Perfil); Clásico (Inicio, Calendario, «+», Cuentas, Perfil) | `HomeLogic.tabs`, mismas pestañas; «+» siempre en el centro; aspecto según el tema (plana en Salvia y Clásico, cápsula en el resto, rellena en Terracota y Esmeralda) | 🆕 |
| La barra está en las pantallas de las pestañas | Solo en el Inicio: cada pestaña abre su pantalla y se vuelve con «Volver» o deslizando desde el borde (navegación por pila del iPhone) | 🟡 |
| «¿Qué quieres añadir?» (10 opciones) | `QuickAddScreen` con las 10 (cuenta atrás, tarea, nota, vaciar mi mente, gasto, compra, repostaje, escanear, QR, temporizador), sin las de módulos apagados | 🆕 |
| Pantalla «Módulos» (todas las áreas + activar o desactivar) | `AllAreasScreen` | 🆕 |
| Pantalla «Estadísticas» (tareas de la semana con barras L–D, atrasadas, cuentas atrás activas y en 30 días, próxima, gastos del mes) | `HomeStatsScreen` con `HomeLogic.week` y `countdownStats`; sin lo protegido | 🆕 |
| «Mi mente» y «Más/Perfil» | Área Mi mente y Ajustes | ✅ |
| Accesos del icono y enlaces | Ya hecho (docs/IOS_PARITY_MATRIX.md) | ✅ |

## Aspecto

Se ha dibujado el Inicio con los 7 temas aprobados (Clásico, Salvia, Terracota, Esmeralda, Amatista, Azul y Neón): todos los
colores salen de `AllThisColors` y `EventPalettes`; no se añade ningún tema ni se copia la referencia 03. La prueba
`losSieteTemasDibujanElInicio` cambia de tema y comprueba el saludo y las pestañas de cada uno.

## Pruebas de antes que se han tocado

- `IosFlowTest.notaNuevaSeGuardaYApareceEnInicio` y `notaSeGuardaSolaAlVolverSinPulsarGuardar`: el Inicio es más largo y la
  nota queda más abajo; se desplazan hasta ella antes de comprobar lo mismo.
- `iosApp/AllThisUITests/AllThisUITests.swift`: igual, desliza hasta la nota («Prueba iPhone») y vuelve arriba antes de
  seguir. No cambian los identificadores que usa (`ir-notas`, `ir-tareas`, `ir-finanzas`, «Nueva nota», «Ajustes»).

## Límites

- Barra inferior solo en el Inicio (el iPhone navega por pila; la barra en cada pantalla sería otra navegación entera).
- Búsqueda por voz con el micrófono del teclado de iOS.
- (9-dic) «Próximos eventos» ya lista las 4 siguientes; la tarjeta grande sigue siendo la de las destacadas o la más próxima.
- **Sin probar en el iPhone real.**

## Mejoras del 9-dic (segunda pasada: errores, VoiceOver y avisos)

Pruebas en `MejorasInicioTest.kt` (15); cada una falla con el código de antes. Sin campos nuevos en `AppData`.

| Qué | Antes | Ahora | Estado |
|---|---|---|---|
| Avisos de iOS al cambiar datos | Se reprogramaban al cambiar una lista fija de campos de `AppData`; faltaban la fecha de la última copia, «Recordarme hacer copia», la bóveda o el aparcamiento. Tras hacer una copia seguía programado «Toca hacer una copia» para mañana | `ReminderSync`: con cada cambio de datos se calcula el plan y se reprograma solo si cambia algún aviso (los de lugar no cuentan su hora). Escribir una nota no reprograma nada | 🆕 9-dic |
| «Este mes» del Inicio | Sumaba todo: transferencias propias, anulados y duplicados | `HomeLogic.monthBalance`, con las reglas de Finanzas (`FinMath.totals`): ingresos menos gasto neto del mes | 🆕 9-dic |
| Importes redondeados | −0,30 € salía «−0 €» | «0 €» (`Format.moneyShort`) | 🆕 9-dic |
| Campana «Necesita tu atención» | Una cuenta atrás abría la lista de cuentas atrás | Abre su detalle, como `openEvent` de Android (`attentionScreen`); las tareas vencidas siguen abriendo Tareas | 🆕 9-dic |
| Saludo | Con un salto de línea o tabulador en el nombre salía entero | Solo el nombre de pila con cualquier espacio | 🆕 9-dic |
| VoiceOver en el Inicio | «Ver todos», «Ver todo», «Ver todas» no decían qué abrían ni que eran botones; los títulos no eran encabezados; la casilla de «Hoy» no era casilla; la foto de perfil no era botón | «Ver todas las cuentas atrás / tareas / notas» con rol de botón, títulos como encabezado (rotor), rol de casilla y de botón | 🆕 9-dic |
| VoiceOver en «Estadísticas» | Barras «L: 1 de 3» | «Lunes (hoy): 1 de 3 tareas hechas», «Miércoles: sin tareas» (`HomeLogic.dayBarDescription`) | 🆕 9-dic |
| VoiceOver en Ajustes | Los interruptores de avisos y de bloqueo no tenían nombre; el tema elegido solo se decía con el icono | «Avisar de tareas y cuentas atrás», «Bloquear AllThis»; los temas son una elección única con el elegido marcado | 🆕 9-dic |
| Avisos sin permiso de iOS | Con el permiso quitado después en Ajustes del iPhone, el interruptor seguía encendido y no llegaba nada sin saber por qué | Ajustes lo dice en rojo («iOS no deja avisar a AllThis…») con «Abrir Ajustes del iPhone» (`Notifier.permission`, `UNUserNotificationCenter.getNotificationSettings`) | 🆕 9-dic |
| Volver de Ajustes del iPhone tras dar el permiso | El aviso rojo seguía y no llegaba ningún aviso: el permiso solo se miraba al encender el interruptor, y `ReminderSync` daba por programado lo que iOS había rechazado sin permiso | El permiso se consulta al abrir la app, al volver del segundo plano y al abrir Ajustes (`Store.notifyPermission`); sin permiso no se da nada por programado y, cuando iOS vuelve a dejar avisar, se programa todo otra vez (`ReminderSync.permission`) | 🆕 9-dic |
| Diagnóstico | Sin estado del permiso ni forma de reprogramar; tipos de aviso sin traducir («backup», «vault»…) | «Permiso de avisos de iOS: sí / NO / sin pedir», «Reprogramar todos los avisos» (como Android) y todos los tipos en palabras, nunca el título | 🆕 9-dic |

Límites: el permiso se consulta al abrir la app, al volver a ella y al abrir Ajustes o Diagnóstico (iOS no avisa a la app cuando cambia; con la app en segundo plano no se mira). **Sin probar en el iPhone real.**

## 🆕 Funciones nuevas (9-dic)

Pruebas en `FuncionesInicioTest.kt` (24: lógica y recorridos de pantalla con Compose). Ninguna está probada todavía en el iPhone real.

Campos nuevos en `AppData` (al final, con valor por defecto; van en la copia porque `BackupMerge.fill` y `CopiasSeguridadTest` recorren todos los campos): `trash`, `recent`, `lightOn`, `lightNotify`, `lastVaultOpenAt` y `failedUnlocks`. No hay claves nuevas en `iosApp/project.yml`. Swift: `iosApp/AllThis/Shake.swift` (contenedor que recibe el gesto de agitar) y `AllThisApp.swift` lo usa.

| Función | Qué hace | Dónde | Límites |
|---|---|---|---|
| **Deshacer al borrar y «Eliminados recientemente»** | Notas, tareas, movimientos, productos de la compra, fichas (también las de salud), citas y cuentas atrás se borran al momento, sin preguntar, y sale abajo «Nota borrada · Deshacer» unos 8 s (VoiceOver la lee). Agitar el iPhone recupera lo último borrado en esta sesión. Lo borrado queda en Ajustes › Datos › «Eliminados recientemente», con «Recuperar» y «Borrar definitivamente» (con confirmación). Nunca se vacía sola | `data/Trash.kt` (`DeletedItems`, `UndoCenter`, `ShakeBridge`), `ui/Trash.kt` (`UndoBar`, `TrashScreen`), `Store.delete*` | No entran la bóveda, los documentos con archivo ni lo que borra archivos (tienen su propio borrado). Una cita que se repite sigue preguntando «solo este día / toda la serie». Lo de secciones protegidas y cerradas no se ve hasta abrirlas con Face ID; los registros de salud salen como «Registro de salud». La foto de una cuenta atrás se borra solo al borrar definitivamente. Agitar depende de que iOS entregue el gesto a la app dentro de LiveContainer: **probarlo en el iPhone** |
| **Buscador «Ir a»** | Al escribir «gasolineras», «tema», «copia», «nómina», «QR», «aparcar» o «luz» salen arriba los sitios a los que ir (pantallas, herramientas y apartados de Ajustes), aunque haya una errata. Un apartado de Ajustes se abre ya en su sitio | `data/GoTo.kt`, `ui/Search.kt` (`goToScreen`), `SettingsAnchor` en `ui/Settings.kt` | Solo en el grupo «Todo». No salen los módulos apagados; lo protegido pide Face ID al abrirlo, como siempre |
| **Precio de la luz (PVPC)** | Tarjeta en el Inicio con el precio de ahora, las barras de las 24 horas (verde barata, amarillo media, rojo cara) y las 3 más baratas; pantalla con hoy y mañana hora a hora. Aviso opcional al empezar la hora más barata (fuera de las horas de descanso) y apartado opcional en el resumen de la mañana | `data/Electricity.kt` (REE `apidatos.ree.es`, `precios-mercados-tiempo-real`, `time_trunc=hour`, caché diaria), `ui/Electricity.kt`, Ajustes › Datos › «Precio de la luz» y Personalizar inicio | Apagada de inicio. Solo se envía la fecha. Los precios de mañana (REE los publica hacia las 20:15) solo se cargan si se abre AllThis después: iOS no deja descargarlos con la app cerrada, y el aviso usa los precios ya guardados. Es el PVPC 2.0TD peninsular sin impuestos; con tarifa libre el precio es otro |
| **Seguir donde lo dejaste** | Fila con lo último abierto (notas, tareas, cuentas atrás, citas, documentos, fichas y secciones) bajo el saludo del Inicio y en el buscador vacío; un toque lo abre. «Borrar» vacía la lista (no borra nada de lo abierto) y se oculta en Personalizar inicio | `data/Recent.kt`, `recentRefOf` en `App.kt`, `RecentRow` en `ui/Search.kt` | Como mucho 8. Nunca la bóveda, los ajustes, la salud, el aparcamiento ni los trayectos; lo borrado desaparece solo y lo protegido y cerrado no se ve |
| **Chequeo de seguridad** | Ajustes › Seguridad › «Chequeo de seguridad»: nota («7 de 9 en orden») con código del iPhone, bloqueo de AllThis y su tiempo, selector de apps, secciones delicadas sin proteger, días desde la última copia, fotos de Documentos con GPS, DNI o pasaporte caducados y avisos visibles con el iPhone bloqueado. Cada punto tiene «Arreglar», que lleva al sitio exacto (las fotos con GPS se arreglan ahí, con confirmación). Informe para compartir sin títulos ni datos personales. Informa también de cuándo se abrió la bóveda y de los desbloqueos fallidos | `data/SafetyCheck.kt`, `ui/SafetyCheck.kt`; iOS en `SecurityProbeIos.kt` (`showPreviewsSetting`, ImageIO `CGImageSourceCopyPropertiesAtIndex`) | Solo cuentan los desbloqueos fallidos dentro de AllThis (iOS no da los del iPhone). Quitar la ubicación guarda una copia nueva en el mismo formato y sin GPS (si iOS no puede, solo JPEG y HEIC pasan a JPEG; ver «Arreglos» abajo) y quita la copia anterior de AllThis; los originales de Fotos o Archivos no se tocan. AllThis no puede abrir la pantalla de código del iPhone: lo explica |

Pendiente arreglado: **«Reprogramar todos los avisos»** (Diagnóstico) decía «N avisos programados de nuevo» aunque iOS los rechazara (sin permiso), porque contaba lo planeado. Ahora `Notifier.scheduleChecked` espera la respuesta de iOS de cada aviso y cuenta lo que queda pendiente de verdad; el mensaje (`RescheduleReport`) dice «iOS no ha aceptado ninguno… no tiene permiso» o «iOS ha aceptado 2 de 3».

Pruebas de antes que se han tocado (porque borrar ya no pregunta): `IosFlowTest.borrarNotaPideConfirmacion` (ahora `borrarNotaSeDeshace`), `IosFlowTest.tareasAnadirMarcarYBorrar`, `IosFlowTest.finanzasGuardaYCalcula` y `MejorasFinanzasTest.borrarElMovimientoQueSeEditaVaciaElFormulario`.

### Arreglos tras la revisión de las funciones nuevas (9/10-dic)

Cada arreglo tiene una prueba que fallaba con el código anterior y pasa ahora (`CopiasSeguridadTest`: 4 nuevas; `FuncionesInicioTest`: 4 nuevas y 1 ampliada).

| Problema | Arreglo | Prueba |
|---|---|---|
| La copia no guardaba la foto de una cuenta atrás o de un aparcamiento que estaba en «Eliminados recientemente»; al restaurar y «Recuperar», apuntaba a una foto que no existía | `IPhoneBackup.filePaths` lleva también las fotos de la papelera (`DeletedItems.photoPaths`). Al restaurar, si la foto no llega, la entrada de la papelera se queda sin foto (`DeletedItems.withoutMissingPhoto`), igual que las cuentas atrás y los aparcamientos de las listas. «Borrar definitivamente» un aparcamiento borra ya su foto, si nada más la usa | `lasFotosDeLoBorradoVanEnLaCopiaYVuelvenAlRecuperar`, `sinLaFotoLaPapeleraNoTraeReferenciasRotas`, `borrarDefinitivamenteUnAparcamientoQuitaSuFoto` |
| `failedUnlocks` y `lastVaultOpenAt` (de este iPhone) se traían de otro iPhone, y lo reciente y la papelera contaban como «elementos nuevos» | Los dos campos están en `BackupMerge.never` y «Deshacer la última restauración» no los toca. «Seguir donde lo dejaste» se junta sin contar (y se queda en 8 como mucho). La papelera se cuenta aparte: «Además, 5 elementos borrados en «Eliminados recientemente»…» | `loDeEsteIPhoneNoSeRestauraYLaPapeleraNoCuentaComoNuevo`, `cadaCampoDeAppDataVuelveIgualConLaCopiaCifrada` (ajustada) |
| Quitar la tarjeta de la luz del Inicio apagaba también el aviso de la hora más barata y el apartado del resumen, sin decirlo; al volver a ponerla el aviso no volvía | La tarjeta (`lightOn`) y el aviso (`lightNotify`) son independientes; con cualquiera de los dos se descargan los precios (`Electricity.active`) y sale el apartado del resumen. El interruptor del aviso ya no depende de la tarjeta y los textos lo dicen | `quitarLaTarjetaDeLaLuzNoApagaElAviso`, `avisoDeLaHoraMasBarataYResumen` (ampliada) |
| El chequeo decía «Copia de seguridad reciente» en orden el mismo día en que el Inicio avisaba de que tocaba copia | Mismo criterio que `BackupReminder.due`: el día que se cumple el plazo ya no está en orden | `elDiaQueTocaCopiaElChequeoTambienLoDice` |
| Los ejemplos borrados se quedaban en la papelera como si fueran tuyos, y «Eliminar ejemplos» no los quitaba | `TrashedItem.isDemo` (campo nuevo con valor por defecto); `Demo.has`, `Demo.count` y `Demo.remove` cuentan la papelera, y la pantalla marca «Dato de ejemplo» (`borrado-ejemplo-<id>`) | `losEjemplosBorradosSeQuitanConEliminarEjemplos` |
| «Quitar la ubicación» convertía cualquier foto (PNG, TIFF, RAW) a JPEG y borraba la anterior; el aviso no lo decía | En el iPhone se copia la imagen en su mismo formato, sin recomprimir, con `CGImageDestinationCopyImageSource` y `kCGImageMetadataShouldExcludeGPS`. Si iOS no puede con ese formato, solo JPEG y HEIC pasan a JPEG; PNG, TIFF y RAW se dejan como estaban (cuentan como «no se pudo arreglar»). El nombre y el tipo del documento solo cambian si cambia el formato. El aviso de confirmación lo explica | `quitarLaUbicacionNoCambiaElFormatoNiConvierteLoQueNoSePuede` |

Límite: la copia sin GPS en el mismo formato (`CGImageDestinationCopyImageSource`) solo está compilada para el iPhone; **probarla en el iPhone** con una foto JPEG, una HEIC y una PNG que lleven ubicación. Las dos revisiones decían lo mismo sobre la foto de la cuenta atrás en la copia (una «media» y otra «menor»): es un solo arreglo.

## 🆕 Plan completo (10-dic): base común (plan 3.0, B1–B5)

Hecho en código, **sin probar en el iPhone real**. Pruebas en `PlanBaseTest.kt` (24: lógica y recorridos de Diagnóstico, Atajos
y la apertura de la app con la regla de Compose) y `RevisionPlanBaseTest.kt` (11, de la revisión: ver «Revisión de la base común»
más abajo). Sin Swift nuevo y sin claves nuevas en `iosApp/project.yml`
(`NSRemindersFullAccessUsageDescription` ya estaba). Lo nativo va detrás de una interfaz en `commonMain`, con la implementación
real en `iosMain` y un doble determinista en `desktopMain`. Se ha compilado `compileKotlinIosArm64`.

**Campos nuevos en `AppData`** (al final, con valor por defecto; entran en la copia porque `BackupMerge.fill` recorre todos los
campos; `AndroidImport` no los toca):
- `lcLaunchUrl`: el «Copy Launch URL» pegado, guardado sin open-url. Va en la copia pero **no se restaura** (`BackupMerge.never`,
  como los datos del chequeo de seguridad): describe esta instalación de LiveContainer.
- `inboxSeen`: los últimos 500 recordatorios ya tratados, como «huella del id:huella del contenido» (más «:c» si el buzón pidió
  vaciar las notas). Son SHA-256 recortados, nunca el texto. Al restaurar una copia se juntan y se recortan a 500, quitando
  antes las de la copia que las de este iPhone.
- `reminderListIds`: buzón → `calendarIdentifier`.

### Modo doble: qué detecta y qué enseña

`HostEnv.info()` (`data/HostEnv.kt`; en iOS, `PlanBaseIos.kt`) decide el modo:
- **Dentro de LiveContainer:** si existe `LC_HOME_PATH` (LiveContainer lo fija antes de abrir la app invitada) o si el anfitrión
  aparece entre los paquetes cargados (`HostApp`).
- **Instalada directamente:** si la app vive en «…/Bundle/Application/…».

Lee también:
- Versión de LiveContainer: `CFBundleShortVersionString` de su Info.plist.
- `bundle-name`: la carpeta .app de AllThis.
- `container-folder-name`: la última parte de `HOME`, solo si es un contenedor `/Data/Application/` distinto de `LC_HOME_PATH`.
- Qué claves de permiso declara la app que de verdad se ejecuta.

`InstallModes.features` lo traduce a la tarjeta de Diagnóstico **«Cómo está instalada AllThis»** (`diagnostico-instalacion`):

| Función | Dentro de LiveContainer | Instalada directamente |
|---|---|---|
| Buzón de Recordatorios | Sí, si LiveContainer declara `NSRemindersFullAccessUsageDescription`; si no, No (y no se pide) | Sí |
| Avisos | Con condiciones: a nombre de LiveContainer, solo con «Fix Local Notification»; tocar abre LiveContainer | Sí; tocar abre AllThis |
| Enlaces allthis:// | Con condiciones: hay que usar el enlace de lanzamiento | Sí |
| Acciones propias en Atajos (App Intents) | No (LiveContainer #1567); se usan los enlaces `allthis://accion/…` y los buzones | Sí (actualizado el 10-dic): «Registrar gasto en AllThis» (ExpenseIntent.swift), «Evento del coche en AllThis» (AllThisCarIntents.swift) y las 13 acciones propias del Centro de automatizaciones (AllThisActionsIntents.swift), con 10 atajos de app en `AllThisAtajos`. El Swift se comprueba en la CI; sin probar aún en el iPhone |
| AlarmKit | No con la 3.8.0 (no declara `NSAlarmKitUsageDescription`); con la nightly 3.8.7+, con condiciones | Sí (iOS 26+, actualizado el 10-dic): AllThis declara `NSAlarmKitUsageDescription` y usa AlarmKit (AppleAlarms.swift) si se activa «Alarmas de verdad» |
| Segundo plano | No | Con condiciones (actualizado el 10-dic): AllThis registra `BGAppRefreshTask` (`com.allthis.ios.refresh`); iOS decide cuándo, sin hora garantizada |

«Todavía no» sale de `InstallModes.built` (vacío en esta ronda). La zona que añada App Intents, AlarmKit o `BGTask` pone ahí
«acciones», «alarmas» o «segundo-plano» en el mismo cambio que el Swift y las claves de Info; hasta entonces la tarjeta no dice
«Sí» a nada que no exista.
| Llavero | Sí, separado por contenedor (al cambiar de contenedor o de modo no pasan las claves) | Sí |
| Widget y «Compartir» propios | No | No en esta ronda (gastan App IDs) |
| Push, iCloud, Siri propio, FinanceKit | No | No |
| Renovación | — | SideStore cada 7 días, ocupa 1 de 3 apps |

### Qué hay, dónde y límites

| Función | Qué hace | Dónde | Límites |
|---|---|---|---|
| **B1. Enlace de lanzamiento de LiveContainer** | Genera `livecontainer://livecontainer-launch?bundle-name=…&container-folder-name=…&open-url=<Base64>`. El Base64 es estándar, con «=», sin saltos y con `%2B %2F %3D`. Nunca añade `jit`. Abre AllThis aunque esté cerrada. `parseLaunchUrl` lee el «Copy Launch URL» pegado, y también los esquemas `livecontainer2…`, que se conservan. `InstallModes.shortcutLink` elige el enlace: instalada directamente, allthis://; en LiveContainer, el de lanzamiento (el pegado o el detectado); sin la carpeta de la app, el open-url de antes como plan B | `IncomingLinks.viaLiveContainerLaunch`, `parseLaunchUrl`, `Store.setLcLaunchUrl`. Diagnóstico › «Cómo está instalada AllThis» (pegar, ejemplo, Copiar) y «Atajos de Apple» › tarjeta de LiveContainer (`atajo-enlace-lanzamiento`) | `container-folder-name` solo se deduce con un contenedor interno. Con una carpeta de datos externa hay que pegar «Copy Launch URL». `viaLiveContainer` no cambia (lo usan Finanzas, Herramientas y sus pruebas) |
| **B2. Buzones de Recordatorios** | Un atajo o Siri deja un recordatorio en «AllThis · …» y AllThis lo lee con EventKit. Formatos que entiende, por orden: JSON versionado en las notas `{"v":1,"tipo":…}` (una versión más nueva se deja pendiente), una línea `allthis://…`, un título `AT\|tipo\|…` o texto suelto. Se reparte por tipo: primero al buzón de la lista, luego al primero que acepte ese tipo; el texto suelto solo lo atiende su propia lista. Lo guardado o descartado se marca como completado y **nunca se borra**; si hace falta, se vacían antes las notas. Lo que no se entiende se queda pendiente. No repite: compara el `calendarItemIdentifier` **o** el contenido normalizado más `creationDate`, porque iCloud puede cambiar el id | `data/ReminderInbox.kt` (`InboxParser`, `Inboxes`, `InboxSpec`). `AppleReminders.ensureList / pending / complete(id, clearNotes) / onChanged`, que amplía lo de la agenda sin cambiarlo. Diagnóstico › «Buzones de Recordatorios» (`diagnostico-buzones`: Preparar, Probar, Revisar ahora e historial sin contenido) | El permiso **solo** se pide al pulsar «Preparar». Al abrir o volver solo se lee si ya está concedido. Sin cuenta de Recordatorios no se puede crear la lista y se explica. Si se borra la lista se dice «Preparar otra vez». Tras restaurar una copia en otro iPhone se busca la lista por título, sin crearla. No se usa `reminder.URL` |
| **Buzón «Bandeja»** (primer usuario de B2) | «Oye Siri, añade comprar pilas a AllThis · Bandeja», o un atajo «Añadir recordatorio nuevo». Al abrir AllThis aparece en «Vaciar mi mente» | `Inboxes.bandeja`; tarjeta `atajo-buzon-bandeja` en «Atajos de Apple» | Va a la bandeja para clasificarlo después, como `allthis://capturar`, pero sin la vista previa de confirmar: el atajo es la confirmación. «Probar» comprueba antes que la lista existe y crea un recordatorio `{"v":1,"tipo":"prueba","n":<ms>}`, que no guarda nada y queda completado en Recordatorios. Los recordatorios de las listas-buzón no salen en Tareas ni en «Hoy» |
| **B3. Disparadores** | Al abrir la ventana, al volver a primer plano y con `EKEventStoreChangedNotification` (app abierta) se leen los buzones. Después se avisa a los oyentes de cada zona, uno a uno y aislados: si uno falla, deja un código en el registro y los demás siguen. Con Recordatorios cambiado se vuelven a leer también los de Tareas e Inicio. `Biometrics.onForeground/onBackground` en el doble de escritorio es ahora una **lista** de oyentes (en iOS ya lo era) | `AppTriggers.start/add/fire` en `data/ReminderInbox.kt`, que `App.kt` arranca con un `DisposableEffect` | Con AllThis cerrada no pasa nada: LiveContainer no la relanza y no hay `BGTask` |
| **B4. Llavero genérico** | `SecretStore.save/load/delete(servicio, cuenta)`, siempre «ThisDeviceOnly», con `WHEN_UNLOCKED` o `AFTER_FIRST_UNLOCK`. Si ya existe, `SecItemUpdate`. `SecretKeys.saveText/loadText` (servicios `copia` y `drive`) | `data/SecretStore.kt`, `PlanBaseIos.kt`. `VaultKeys` usa ya `SecretStore`, con el mismo servicio, cuenta y protección, así que la clave de la bóveda ya guardada sigue valiendo | Sin control de acceso con Face ID dentro del Llavero: AllThis pide Face ID antes de usarlo, como la bóveda. LiveContainer lo separa por contenedor |
| **B5. Registro técnico** | Formato «fecha · área · código · detalle», con 300 caracteres por línea, 14 días y 2.000 líneas como mucho. `scrub` quita consultas de enlaces, correos, importes y números de 4 o más cifras. Apunta los enlaces recibidos (tipo y si son válidos), la apertura y la vuelta a primer plano (modo, versión de LiveContainer e iOS), los buzones (recuentos por lista) y los fallos de los oyentes. Cierres: gancho de Kotlin `setUnhandledExceptionHook`, que deja seguir al anterior o a `terminateWithUnhandledException`. Guarda el tipo y la pila **sin el mensaje** en `ultimo-cierre.txt`. Copia en `NSLog("AllThis …")` para `ios syslog` | `data/TechLog.kt`, `TechLogDisk` (`Documents/registro-tecnico.txt` y `ultimo-cierre.txt`, con `CompleteUntilFirstUserAuthentication` y un `NSLock`). Tarjeta `diagnostico-registro` (Copiar, Compartir, Vaciar con confirmación) | No usa `NSSetUncaughtExceptionHandler`, porque LiveContainer lo anula. Los fallos de Objective-C o Swift los enseña LiveContainer en su hoja. Los demás puntos de registro (avisos, copia, Drive, AlarmKit, IA) los ponen sus zonas con `TechLog.event` |

### Cómo se enganchan las zonas siguientes (sin tocar lo mismo)

- **Gastos y coche:** crear un `InboxSpec("gastos", "AllThis · Gastos", …, setOf("gasto", "aviso"))` y añadirlo a
  `Inboxes.builtIn`, una línea. El buzón recibe `InboxMessage` (tipo, campos, `link` ya leído y `createdAt` real) y devuelve
  `Saved`, `Discarded(clearNotes = true)` (para lo sensible), `Repeated` o `Keep`. No repetir, completar y el registro los hace
  la base.
- **Copia automática y avisos:** `AppTriggers.add("copia") { store, trigger -> … }` (se quita con lo que devuelve).
- **Contraseña de la copia y tokens de Drive:** `SecretKeys.saveText(SecretKeys.BACKUP, …)` y
  `SecretKeys.saveText(SecretKeys.DRIVE, …, SecretAccess.AFTER_FIRST_UNLOCK)`.
- **Enlaces para Atajos:** `InstallModes.shortcutLink(url, HostEnv.info(), data.lcLaunchUrl)`.
- **Qué permitir en cada modo:** `HostEnv.info().mode` e `InstallModes.features(...)`.
- **Registro:** `TechLog.event("zona", "codigo", "detalle-sin-datos")`.

### Pendiente de decidir por el propietario

La explicación del permiso de Recordatorios que ya había en `project.yml` dice «No los copia a AllThis». Con el buzón, AllThis
sí copia lo que se deja en las listas «AllThis · …». **Sigue sin cambiarse**: la regla de esta ronda para `project.yml` es «solo
claves nuevas; no cambies las existentes», y un revisor no puede levantarla. Mientras tanto, la app lo dice antes del aviso de iOS:
la primera vez que se pulsa «Preparar» en un buzón sale un texto (`buzon-aviso-<buzón>`, con «Preparar» y «Cancelar») que explica
que se copian el título y las notas de lo que llegue a esa lista, que se marca como completado sin borrarlo, que el buzón no
toca las demás listas y que el texto del permiso de iOS habla de «Ver mis Recordatorios». También se ha corregido el texto propio
de la app (`RemindersText`). Dentro de LiveContainer, iOS enseña el texto de LiveContainer, así que solo afecta a la instalación
directa.

Texto propuesto para `NSRemindersFullAccessUsageDescription` si el propietario lo aprueba: «AllThis enseña tus Recordatorios en
Tareas y en «Hoy» solo si activas «Ver mis Recordatorios», marca como hecho el que tú tocas y añade una tarea cuando tú lo pides.
Si preparas un buzón, copia a AllThis lo que llegue a su lista «AllThis · …» y lo marca como completado, sin borrarlo.»

### Cómo probarlo en el iPhone

1. Ajustes › Diagnóstico › «Cómo está instalada AllThis»: debe decir «Dentro de LiveContainer 3.8.0» y «Alarmas…: No». Instalada
   directamente: «Acciones…», «Alarmas…» y «Tareas en segundo plano» deben decir «Todavía no».
2. Pega el «Copy Launch URL» (en LiveContainer, mantén pulsada AllThis › «Add to Home Screen»), pulsa «Copiar» y ponlo en un
   atajo «Abrir URLs». Con AllThis cerrada, el atajo debe abrir «¿Qué quieres añadir?».
3. «Buzones de Recordatorios» › Bandeja › «Preparar»: sale la explicación; pulsa «Preparar» otra vez, iOS pide Recordatorios y
   aparece la lista «AllThis · Bandeja». Pulsa «Probar».
4. Di «Oye Siri, añade comprar pilas a AllThis · Bandeja». Al volver a AllThis, debe estar en «Vaciar mi mente» y completado,
   sin borrar, en Recordatorios. Repite con AllThis abierta en pantalla: debe entrar sin salir.
5. «Registro técnico»: debe haber líneas de inicio y primer plano con «modo=livecontainer lc=3.8.0 ios=27.0», y de buzón, sin
   textos tuyos. Pulsa «Compartir» y mira el archivo. Ver también con `ios syslog | grep AllThis` (go-ios).
6. Con «Ver mis Recordatorios» activado, deja en «AllThis · Bandeja» un recordatorio con las notas `{"v":1,"tipo":"gasto"}`: no
   debe salir en Tareas ni en «Hoy», y en Recordatorios debe seguir pendiente.

### Revisión de la base común (10-dic)

Dos revisores. Cada arreglo tiene una prueba en `RevisionPlanBaseTest.kt` que se ha pasado contra el código anterior (fallaban
las 11) y contra el nuevo (pasan las 11). Lo que solo existe en el iPhone (EventKit, `NSFileHandle`) se ha comprobado compilando
`compileKotlinIosArm64`.

| Hallazgo | ¿Real? | Arreglo | Prueba |
|---|---|---|---|
| `shortcutLink` daba prioridad al «Copy Launch URL» guardado aunque la app estuviera instalada directamente, y el valor viajaba en la copia: tras pasar de LiveContainer a la instalación directa, los atajos abrían la copia vieja | Sí | Instalada directamente, siempre allthis:// (la tarjeta dice que el guardado no se usa). `lcLaunchUrl` va en `BackupMerge.never` (no se restaura; «Deshacer la restauración» tampoco lo toca) | `pasarALaInstalacionDirectaNoArrastraElEnlaceDeLiveContainer` y `pegarElCopyLaunchUrlDeLiveContainer` |
| «Probar» usaba el id guardado sin comprobarlo: con un id de otro iPhone o la lista borrada, iOS dejaba la prueba en la lista por defecto de la persona | Sí | `test` resuelve antes la lista (por id y, si no, por título, sin crearla); si no está, no crea nada y pide «Preparar otra vez» | `probarConUnIdDeOtroIPhoneUsaLaListaDelBuzon` |
| Un JSON de AllThis («v» o «tipo») con el tipo mal escrito o sin tipo acababa como texto suelto en «Vaciar mi mente» y se completaba | Sí | Nuevo `InboxParse.Unreadable` («sin-tipo», «tipo-no-valido»): se queda pendiente | `jsonConTipoMalEscritoOSinTipoSeQuedaPendiente` |
| Un repetido se completaba sin vaciar las notas aunque el buzón lo hubiera pedido la primera vez | Sí | La huella guarda «:c» si se pidió vaciar las notas; al repetirse se vacían | `alRepetirSeVacianLasNotasSiElBuzonLoPidio` |
| `scrub` borraba las versiones («lc=# ios=#») y la vuelta a primer plano no llevaba ni el modo (dos revisores, mismo arreglo) | Sí | `scrub` deja «lc=», «ios=» y «app=» seguidos de una versión corta (1–2 cifras y grupos de 1–3); un importe o un teléfono no cabe. «primer-plano» lleva el mismo detalle que «inicio» (calculado una vez por proceso) | `elRegistroGuardaModoYVersiones` |
| El tope de 2.000 líneas solo se aplicaba en la primera línea de cada proceso; se guardaban 15 días; lo pendiente escribía «buzon · revisado» en cada revisión; cada línea leía y reescribía el archivo (dos revisores) | Sí | Recorte al empezar, al cambiar de día y cada 200 líneas (como mucho 2.200); 14 días contando hoy; «revisado» solo si algo cambia (también el número de pendientes); en iOS se añade al final con `NSFileHandle` (`seekToEndReturningOffset`, `writeData:error:`) sin releer el archivo | `elTopeDeLineasSeCumpleDentroDeLaSesion`, `loPendienteNoEscribeUnaLineaEnCadaRevision`, `recorteYAntiguedad` |
| «Probar» y «Revisar ahora» con una revisión en marcha contestaban en el acto con el estado anterior (dos revisores) | Sí | Quien espera recibe el resultado de la vuelta encadenada. «Probar» mira su propio recordatorio (por id, solo en memoria) y lleva la hora en ms para que dos pruebas seguidas no parezcan la misma | `probarConUnaRevisionEnMarchaEsperaASuResultado` |
| Al juntar `inboxSeen` en una restauración se quitaban primero las huellas de este iPhone | Sí | Lo que falta de la copia va delante y lo de aquí detrás; el recorte quita lo de la copia | `alRestaurarSeQuedanLasHuellasDeEsteIPhone` |
| La tarjeta daba «Sí» a App Intents, AlarmKit y segundo plano instalada directamente, y no hay nada de eso en AllThis | Sí | Estado nuevo «Todavía no» con `InstallModes.built` (vacío); AlarmKit instalada directamente exige además la clave declarada | `funcionesPorModo` |
| El texto del permiso de Recordatorios de `project.yml` ya no es cierto con los buzones | Sí, pero el arreglo pedido choca con la regla de esta ronda | Ver «Pendiente de decidir»: explicación en la app antes del aviso de iOS y texto propuesto | `prepararYProbarElBuzonDesdeDiagnostico` (sin permiso hasta pulsar «Preparar» en la explicación) |
| Las listas-buzón salían en Tareas y en «Hoy», y marcarlas ahí perdía el mensaje | Sí | `Inboxes.isInboxList` (por id o por título): `ReminderFeed.visible` y la lista de listas de Ajustes las quitan | `lasListasBuzonNoSalenComoTareas` |
| La pila de un cierre perdía el nombre de la función (`scrub` tomaba «kfun:…#…» por un enlace) | Sí | `TechLog.frame`: solo el símbolo (`kfun:paquete.Clase#funcion` o `paquete.Clase.funcion` en la JVM), sin dirección ni parámetros, sin pasar por `scrub` | `elCierreGuardaLaFuncionQueFallo` |
| `pending()` traía también los completados (`predicateForRemindersInCalendars`) y la lista crece sin límite | Sí | `predicateForIncompleteRemindersWithDueDateStarting(nil, nil, [lista])`: Apple dice que con los dos nil da todos los pendientes de esas listas, también sin fecha. Se deja el filtro `!completed`. Cambia lo que decía el plan (B2), que pedía `predicateForRemindersInCalendars` | Solo iOS: compila con `compileKotlinIosArm64`; **probar en el iPhone** (paso 4) |

### Fuentes

- Formato del enlace de lanzamiento: [LiveContainer #1754](https://github.com/LiveContainer/LiveContainer/issues/1754).
- Cómo lo lee LiveContainer (`NSURLComponents.queryItems` e `initWithBase64EncodedString:options:0`):
  [LCSharedUtils.m](https://github.com/LiveContainer/LiveContainer/blob/main/LiveContainer/LCSharedUtils.m) y
  [UIKit+GuestHooks.m](https://github.com/LiveContainer/LiveContainer/blob/main/TweakLoader/UIKit%2BGuestHooks.m).
- Cómo construye LiveContainer sus enlaces (`relativeBundlePath`, `folderName`):
  [LCAppModel.swift](https://github.com/LiveContainer/LiveContainer/blob/main/LiveContainerSwiftUI/Models/LCAppModel.swift).
- `LC_HOME_PATH` y `HOME` de la app invitada:
  [LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/main/LiveContainer/LCBootstrap.m).
- Claves que declara LiveContainer (3.8.15 en main, con `NSAlarmKitUsageDescription` y `NSRemindersFullAccessUsageDescription`):
  [Info.plist de LiveContainer](https://github.com/LiveContainer/LiveContainer/blob/main/LiveContainer/Info.plist).
- App Intents imposibles en LiveContainer: [LiveContainer #1567](https://github.com/LiveContainer/LiveContainer/issues/1567).
- AlarmKit en la nightly: [LiveContainer #1528](https://github.com/LiveContainer/LiveContainer/issues/1528).
- Gancho de cierres de Kotlin/Native:
  [setUnhandledExceptionHook](https://kotlinlang.org/api/core/kotlin-stdlib/kotlin.native/set-unhandled-exception-hook.html).
- EventKit:
  [EKEventStoreChangedNotification](https://developer.apple.com/documentation/eventkit/ekeventstorechangednotification),
  [predicateForReminders(in:)](https://developer.apple.com/documentation/eventkit/ekeventstore/predicateforreminders(in:)),
  [predicateForIncompleteReminders(withDueDateStarting:ending:calendars:)](https://developer.apple.com/documentation/eventkit/ekeventstore/predicateforincompletereminders(withduedatestarting:ending:calendars:))
  («Pass nil for both startDate and endDate to get all incomplete reminders in the specified calendars») y
  [creationDate](https://developer.apple.com/documentation/eventkit/ekcalendaritem/creationdate).
- Añadir al final de un archivo:
  [NSFileHandle seekToEndReturningOffset:error:](https://developer.apple.com/documentation/foundation/filehandle/seektoend()) y
  [writeData:error:](https://developer.apple.com/documentation/foundation/filehandle/write(contentsof:)).
- Llavero y protección de archivos:
  [kSecAttrAccessibleWhenUnlockedThisDeviceOnly](https://developer.apple.com/documentation/security/ksecattraccessiblewhenunlockedthisdeviceonly) y
  [NSFileProtectionCompleteUntilFirstUserAuthentication](https://developer.apple.com/documentation/foundation/nsfileprotectioncompleteuntilfirstuserauthentication).

## 🆕 Plan completo (10-dic): inicio y ajustes (plan 3.6)

Seis piezas, cada una con su modo (A = dentro de LiveContainer; B = instalada directamente con SideStore). Lógica en
`ios-shared/src/commonMain/kotlin/com/allthis/ios/data/PlanInicio.kt`, pantallas en `ui/PlanInicio.kt` y `ui/TabBar.kt`, lo nativo en
`iosMain/InicioIos.kt` (dobles deterministas en `desktopMain/InicioDesktop.kt`). Pruebas: `desktopTest/PlanInicioTest.kt`.

### Qué hay y dónde

| Pieza | Modo | Dónde | Qué hace | Límites |
|---|---|---|---|---|
| Barra de pestañas del tema en todas las pestañas | A y B | `App.kt` (fuera de `AnimatedContent`), `ui/TabBar.kt`, `TabNav` | La barra del tema está ahora en la raíz de cada pestaña (Agenda, Mi mente, Más, Módulos, Notas, Tareas, Estadísticas, Perfil, Cuentas atrás) y no solo en el Inicio. Marca la pestaña en la que estás. «Inicio» vacía la pila; las demás dejan el Inicio debajo, sin apilarse. Cambio de pestaña con fundido (se deduce de las dos pilas). Se oculta en los detalles, con el teclado abierto, en una sección protegida cerrada y con la app bloqueada. Cada pantalla con barra deja su alto libre abajo; el aviso de problema y «Deshacer» suben por encima. | El gesto de volver desde una pestaña lleva al Inicio (como el botón atrás de Android). |
| Accesos rápidos (Centro de control, pantalla de inicio, «Tocar atrás», Siri) | A: enlace de lanzamiento de LiveContainer; B: `allthis://` | Ajustes › «Accesos rápidos» y Atajos de Apple › tarjeta `atajo-pantalla-inicio` | Seis accesos (Añadir, Hoy, Vaciar mi mente, Buscar, Tareas, Leer QR) con su enlace listo para «Abrir URLs», botón «Crear atajo» (`shortcuts://create-shortcut`), pasos por sitio y, en LiveContainer sin carpeta detectada, campo para pegar «Copy Launch URL». `allthis://nuevo` abre ahora «¿Qué quieres añadir?» (como Android) y el nuevo `allthis://hoy` vuelve al Inicio vaciando la pila. | AllThis no puede poner controles ni widgets propios (son extensiones): se usa el control «Atajo» de Apple. En iOS 26 el control podía abrir Atajos en vez de la app; la guía dice cómo arreglarlo. |
| Centro de permisos | A y B | Ajustes › Permisos › «Centro de permisos» (`Screen.Permissions`); se mantiene `abrir-ajustes-iphone` | Estado real de avisos (y si los urgentes están activos), ubicación (exacta o aproximada), cámara, micrófono, voz, Recordatorios, Calendarios, Movimiento, alarmas, Face ID, Fotos (no hace falta: selector de iOS) y red local (iOS no deja consultarlo). Solo lee: «Pedir» sale si iOS aún no ha preguntado y la app que se ejecuta declara la explicación (en LiveContainer, la de LiveContainer; si no, no se ofrece). Lo denegado lleva a Ajustes. Avisa de que quitar un permiso cierra la app (LiveContainer). Guía de LiveContainer: «Fix File Picker & Local Notification» y dejar apagado «(Legacy) Fix File Picker». | Se vuelve a mirar al volver a la app. Face ID no dice si se ha denegado hasta que se usa. |
| Pantalla privada | A y B | Ajustes › Seguridad › «Pantalla privada» (`pantalla-privada`) | Mientras se graba o se duplica la pantalla (`UITraitCollection.sceneCaptureState == .active`), una ventana propia opaca por encima de todo (nivel de alerta + 1, también encima de los diálogos) y se cierra el teclado. Se mira al activarse la app, con `UIScreenCapturedDidChangeNotification` y con `registerForTraitChanges` desde Swift. El desenfoque del selector de apps sigue aparte. | Las capturas de pantalla no se pueden bloquear en iOS: solo se detectan después. Se dice en la pantalla. |
| Widget con Scriptable | A y B | Ajustes › «Widget en la pantalla de inicio» (`Screen.Widget`) | AllThis escribe `allthis-widget.json` en la carpeta que elijas (lo mejor, la de Scriptable en iCloud Drive) con un marcador de seguridad; un script de Scriptable (botón «Copiar el script») lo enseña. Lleva cuántas tareas hay hoy (y hasta tres títulos), las próximas cuentas atrás y cuántos productos hay en la compra, con enlaces a cada sección. Se pone al día al abrir, al volver y al salir (y en segundo plano en el modo B), solo si cambia. | Nunca importes, notas, salud, ciclo, documentos, nada de una sección protegida ni datos de ejemplo; con el bloqueo de AllThis activado, sin títulos. Scriptable no se puede abrir desde AllThis: la persona instala el script una vez. |
| Tareas en segundo plano (`BGAppRefreshTask`) | Solo B | `registerBackgroundTasks()` desde el AppDelegate; Diagnóstico › «Tareas en segundo plano» | Si la app está instalada directamente y el Info.plist declara `com.allthis.ios.refresh` y el modo `fetch`, cuando iOS da un rato: buzones de Recordatorios y ganchos de otras zonas (`AppTrigger.BACKGROUND`), recálculo de avisos y widget. Se vuelve a pedir al salir de la app (no antes de 4 h). | iOS decide cuándo (puede tardar días). En LiveContainer no se registra (LiveContainer no lo hace por la app invitada). La copia automática no existe todavía en esta rama: si toca copia, solo queda el aviso «Toca hacer una copia» y el resumen dice «copia-pendiente». |

### Cambios en datos, Info y Swift

- `AppData` (al final, con valor por defecto): `privateScreen`, `widget` (`WidgetSettings`) y `bgRefresh` (`BgRefreshState`). Entran en
  la copia; `widget` y `bgRefresh` no se restauran en otro iPhone (`BackupMerge.never`: el marcador de la carpeta es de este iPhone).
- `iosApp/project.yml`: `BGTaskSchedulerPermittedIdentifiers: [com.allthis.ios.refresh]`, `UIBackgroundModes: [fetch]` y
  `-framework BackgroundTasks`. **Se comprueba en la CI.**
- Swift: `QuickActions.swift` llama a `InicioIosKt.registerBackgroundTasks()` al abrir; `Shake.swift` registra
  `UITraitSceneCaptureState` (iOS 17) y llama a `InicioIosKt.screenCaptureChanged()`. **Se comprueba en la CI.**

### Cómo probarlo en el iPhone

1. Barra: en el Inicio toca «Agenda» y «Más»: la barra sigue abajo y marca la pestaña. Abre una nota o «+»: desaparece. Toca «Inicio»
   desde cualquier pestaña: vuelves al Inicio sin pantallas debajo.
2. Accesos: Ajustes › «Accesos rápidos» › tarjeta «Accesos en el Centro de control…» › «Copiar» en «Hoy» › «Crear atajo» › pega en
   «Abrir URLs». Añade el control «Atajo» al Centro de control y pruébalo con AllThis cerrada.
3. Permisos: Ajustes › Permisos › «Centro de permisos». Comprueba que lo ya decidido no tiene «Pedir». Quita uno en Ajustes del iPhone
   (iOS cerrará la app) y vuelve: sale «Denegado».
4. Pantalla privada: actívala y empieza una grabación de pantalla desde el Centro de control: AllThis queda tapada en la grabación.
5. Widget: instala Scriptable, en AllThis activa el widget, elige la carpeta «Scriptable», copia el script, pégalo en Scriptable y añade
   su widget a la pantalla de inicio.
6. Segundo plano (solo instalada directamente): Ajustes › Diagnóstico › «Tareas en segundo plano» dice si está registrada y la última vez.

### Fuentes

- Ajustes de app de LiveContainer («Fix File Picker & Local Notification», «(Legacy) Fix File Picker»):
  [App settings](https://livecontainer.github.io/docs/guides/app-settings) y
  [Using guest apps](https://livecontainer.github.io/docs/faq/using-guest-apps).
- App Intents (y por tanto controles propios) imposibles dentro de LiveContainer: [LiveContainer #1567](https://github.com/LiveContainer/LiveContainer/issues/1567).
- Scriptable: [FileManager](https://docs.scriptable.app/filemanager/),
  [leer un JSON de iCloud Drive](https://talk.automators.fm/t/reading-json-file-from-icloud-drive/7065) y
  [ejemplo de widget que lee un archivo](https://gist.github.com/marco79cgn/ac9a8add1c7dc5a6749b751a1d2a05a4).
- Grabación de pantalla: [sceneCaptureState](https://developer.apple.com/documentation/uikit/uitraitcollection/scenecapturestate),
  [isCaptured (obsoleto)](https://developer.apple.com/documentation/uikit/uiscreen/iscaptured),
  [foro de Apple 762744](https://developer.apple.com/forums/thread/762744) y
  [foro de Apple 824922](https://developer.apple.com/forums/thread/824922).
- Atajos: [Crear un atajo](https://support.apple.com/guide/shortcuts/apda283236d7/ios),
  [Atajos en el Centro de control](https://support.apple.com/guide/shortcuts/apd06a9201d4/ios),
  [Tocar atrás](https://support.apple.com/111772) y
  [control de atajo que abre Atajos en iOS 26](https://discussions.apple.com/thread/256156511).
- [BGTaskScheduler](https://developer.apple.com/documentation/backgroundtasks/bgtaskscheduler) (registrar antes de terminar de abrir la
  app; `BGTaskSchedulerPermittedIdentifiers` y el modo `fetch` para `BGAppRefreshTask`).

### Revisión de inicio y ajustes (dos revisores, 10-dic)

Seis hallazgos; dos eran el mismo (segundo plano con el iPhone bloqueado) y otros dos, el mismo (widget con días relativos). Todos
eran reales. Pruebas nuevas: `desktopTest/PlanInicioRevisionTest.kt` (8); `PlanInicioTest.segundoPlano` cambia a la nueva firma.

| Hallazgo | ¿Real? | Arreglo | Prueba |
|---|---|---|---|
| 1 y 5 (grave). `BGAppRefreshTask` con el iPhone bloqueado: el archivo de datos (`NSFileProtectionComplete`) no se lee, el almacén empieza vacío y aun así se recalculaban los avisos (se quitaban todos los pendientes y AlarmKit cancelaba las alarmas), se leían los archivos de la acción de gastos y del coche (que sí se leen bloqueado) contra un almacén que no guarda y se vaciaban, y el proceso se quedaba con los datos vacíos. | Sí. | `BackgroundRefresh.start(dataReadable, store = { … })`: si `UIApplication.isProtectedDataAvailable` es falso no se hace nada y **no se crea** `AppStore.shared` (es `lazy`), así que al abrir AllThis después se leen los datos de verdad. `BackgroundRefresh.run` tampoco hace nada si `Store.loadProblem != null` (datos sin abrir o que no se pueden guardar): ni buzones, ni gastos, ni coche, ni avisos, ni widget. La tarea se da por terminada y la siguiente ya está pedida. | `conElIphoneBloqueadoNiSiquieraSeCreaElAlmacen`, `conLosDatosSinAbrirNoSeQuitanAvisosNiSePierdenGastos` (el gasto sigue en su archivo, sin vaciar, y no se programa nada). |
| 3 (media). Los avisos y el widget se calculaban antes de que Recordatorios contestara a los buzones. | Sí. | `AppTriggers.fire(store, trigger, onInboxes)` pasa el aviso de fin a `Inboxes.sync`; `BackgroundRefresh.run` calcula avisos y widget en ese momento. Si Recordatorios no contesta en 15 s, `runRefresh` sigue con lo que hay (una sola vez); a iOS se le avisa 3 s después o, como mucho, a los 25 s (antes, 8 s fijos). El resumen ya dice el orden real («buzones avisos widget=…», o «buzones=sin-leer» / «buzones=sin-respuesta»). | `losAvisosSeCalculanCuandoTerminanLosBuzones` (con Recordatorios retenido no se programa nada; al contestar, lo del buzón ya está guardado y se programan), `siRecordatoriosNoContestaSeSigueUnaSolaVez`. |
| 2 y 6 (media/menor). El widget enseñaba «mañana», «hoy» y «Nada pendiente» calculados al escribir el archivo, que en LiveContainer solo cambia al abrir o salir. | Sí. | Archivo `v: 2` con `dia` (día de los datos, dentro de la huella: se reescribe al cambiar de día), `hasta` (7 días), por bloque `porDia` (tareas que vencen cada día; las atrasadas cuentan como de hoy), `tareas` (títulos de hoy y mañana con su fecha) y `fechas` (próxima vez de cada cuenta atrás). El script cuenta con la fecha del momento en que Scriptable dibuja: «Hoy: 2 tareas», «Viaje · hoy»; si el archivo es de otro día pone en gris «Datos del 10/12 · abre AllThis», y pasado el margen de 7 días o con todas las cuentas atrás pasadas dice «abre AllThis» en vez de inventar. Los textos de antes siguen en el archivo para el script de la primera versión (que también avisa ahora si `generado` no es de hoy). La guía dice que el archivo solo cambia cuando AllThis lo escribe y que hay que volver a copiar el script. | `elWidgetLlevaFechasParaContarLosDias`. El script se ha probado aquí con Node y un Scriptable simulado (días 10, 11, 14 y 20-dic, apagado y archivo v1): ver abajo. |
| 4 (menor). Al apagar el widget, el último archivo (con títulos) se quedaba para siempre en iCloud Drive aunque después se protegiera una sección. | Sí. | Al apagar, «Cambiar carpeta» u «Olvidar la carpeta», AllThis escribe un archivo **neutro** (`apagado: true`, sin bloques ni títulos) en esa carpeta y el widget dice «El widget está apagado en AllThis». No se borra el archivo (AllThis no borra nada fuera de su carpeta). El interruptor lo explica (`widget-apagar-nota`); si no se puede vaciar la carpeta anterior, se dice y se pide borrarlo en Archivos. | `apagarElWidgetDejaElArchivoNeutro`, `cambiarUOlvidarLaCarpetaVaciaLaAnterior`, `pantallaApagarElWidget`. |

Comprobación del script (Node con `ListWidget`, `FileManager`, `Font` y `Color` simulados; archivo escrito el 10-dic a las 22:00 con una
atrasada, «Pagar la luz» para el 11, otra para el 13 y la cuenta atrás «Viaje» el 11):

- 10-dic: «Hoy: 1 tarea», «Cuentas atrás: mañana».
- 11-dic: «Datos del 10/12 · abre AllThis», «Hoy: 2 tareas» (Atrasada, Pagar la luz), «Viaje · hoy».
- 14-dic: «Hoy: 3 tareas», «Cuentas atrás: abre AllThis». 20-dic (más de 7 días): «Hoy: abre AllThis».

Límites que quedan:

- Lo completado o añadido después de escribir el archivo no sale hasta abrir AllThis (Scriptable solo lee el archivo).
- Con el iPhone bloqueado el rato en segundo plano no hace nada: lo normal es que iOS lo dé así de noche. No se ha cambiado la
  protección del archivo de datos (bajarla a `CompleteUntilFirstUserAuthentication` haría que se leyera cifrado solo hasta el primer
  desbloqueo: es una decisión de seguridad del propietario).
- Fuera de esta zona: el botón de un aviso con la app cerrada y el iPhone bloqueado también usa `AppStore.shared`
  (`NotificationActions.kt`); no se ha tocado aquí.

Fuentes de la revisión:

- [isProtectedDataAvailable](https://developer.apple.com/documentation/uikit/uiapplication/isprotecteddataavailable) y
  [protección de datos de Apple](https://support.apple.com/guide/security/secb010e978a/web) (clase «Complete»: solo con el iPhone
  desbloqueado).
- Foros de Apple: [guardar en segundo plano con el iPhone bloqueado falla](https://developer.apple.com/forums/thread/16236),
  [valores perdidos al abrir en segundo plano](https://developer.apple.com/forums/thread/15685) y
  [isProtectedDataAvailable tras bloquear](https://developer.apple.com/forums/thread/658117).
- Scriptable: [WidgetText](https://docs.scriptable.app/widgettext) (`textColor`, `lineLimit`) y
  [ListWidget](https://docs.scriptable.app/listwidget) (`refreshAfterDate`); color con `new Color("#8E8E93")`
  ([ejemplo](https://scriptable4dummies.vercel.app/docs/add-text-widget)).
