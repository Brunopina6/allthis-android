# Revisión de la agenda: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, el calendario, las tareas y recordatorios, las cuentas
atrás, las notas y el diario de Android (`feature-calendar`, `feature-reminders`, `feature-countdown`, `feature-notes`,
`core-database/.../Entities.kt`, `core-alarms`, `app/.../widget/AllThisWidget.kt`, `core-backup`) con la app del iPhone
(`ios-shared`).

Las pruebas nuevas están en `ios-shared/src/desktopTest/.../AgendaRevisionTest.kt`. La lógica nueva está en
`data/Agenda.kt` (`Alerts`, `Countdowns`, `Tasks`, `AgendaCalendar`) y en `data/AgendaReview.kt` (`NotesLogic`). Las pantallas
están en `ui/Notes.kt`, `ui/CountdownEdit.kt`, `ui/Countdowns.kt`, `ui/Tasks.kt`, `ui/Calendar.kt` y `ui/Journal.kt`.

**Leyenda:** ✅ ya estaba · 🆕 añadido en esta revisión · ⚠️ límite de iOS (con su equivalente) · ➖ tampoco está en Android.
Los datos nuevos son campos con valor por defecto: los archivos antiguos se siguen leyendo, y lo comprueba la prueba
`losDatosAntiguosSeSiguenLeyendo`.

## Calendario (`agenda.calendar`)

| Función de Android | iPhone |
|---|---|
| Vistas Mes, Semana, Día y Agenda | ✅ |
| Botón «Hoy» para volver al día de hoy | 🆕 `ir-a-hoy`; sale solo cuando el día elegido no es hoy |
| Vista Día por horas: «Sin hora», franjas de 8 a 20 (más si hay algo antes o después) y línea de la hora actual | 🆕 `AgendaCalendar.byHour`; antes era una lista sin horas |
| Texto relativo del día («Hoy», «Mañana», «En 3 días», «Hace 2 días») | 🆕 `AgendaCalendar.relative`, en el Día y en la Agenda |
| Agenda de los próximos 90 días | 🆕 `AgendaCalendar.agendaDays = 90`, con cabecera relativa |
| Puntos del mes con el color de cada cuenta atrás | 🆕 hasta 3 puntos por día (antes había uno, del color del tema) |
| Exportar e importar ICS | ✅ |
| Calendarios del sistema | ✅ con EventKit, leer y añadir (Android lee el del sistema) |
| Citas propias con repetición | ✅ más que en Android: RRULE completa, EXDATE y RDATE |
| Sincronización con Google Calendar | ➖ no la hace la app de Android: usa el calendario del sistema |

## Tareas y recordatorios (`agenda.reminders`)

| Función de Android | iPhone |
|---|---|
| Título, notas, fecha, hora, prioridad, avisar, hecha | ✅ |
| Tipo «Tarea» o «Recordatorio» (`kind`); los recordatorios llevan campana en vez de casilla | 🆕 `TaskItem.reminder`, pastillas `tipo-tarea` en el editor |
| Insistir cada 5, 15 o 60 min o cada día, con límite | ✅ ya estaba (5, 10, 15, 30 o 60 min, como mucho 10 veces); 🆕 «Cada día» |
| «Dejar de insistir» (`nagPaused`): avisa a su hora, pero no repite | 🆕 interruptor `pausar-insistir` en el editor; `Tasks.nags` |
| Botón «Dejar de insistir» en el propio aviso | ⚠️ no está: la categoría del aviso tiene «Posponer 10 min», «Posponer 1 h» y «Hecho» (iOS enseña pocos botones). Se pausa en el editor |
| Insistencia que se acelera (`nagEscalate`) | ➖ no se puede elegir en ninguna pantalla de Android |
| Aviso al llegar o al salir de un lugar guardado (`placeId` + `placeTrigger`) | 🆕 tarjeta «Avisarme por ubicación» (`tarea-lugar`); en el plan va como aviso por región (`allthis.task.<id>.place`) con los botones de tarea |
| Que el aviso por lugar no se repita al entrar y salir varias veces (`placeFiredAt`) | ⚠️ iOS vigila la región sin abrir la app: el aviso se repite en cada entrada (o salida) mientras la tarea esté pendiente. Al marcarla hecha deja de avisar |
| Línea de la lista «insiste», «con aviso», «al llegar a Casa» | 🆕 `Tasks.meta` |
| Posponer 10 min / 1 h y «Hecho» desde el aviso | ✅ |
| Horas de descanso | ✅ |
| Vistas Todas, Hoy, Vencidas, Próximas, Sin fecha, Hechas | ✅ |
| Repetición de tareas | ✅ el iPhone la tiene; ➖ en Android no |
| Subtareas (`parentId`) | ➖ la columna existe en Android, pero ninguna pantalla la usa |
| Tareas creadas por otros módulos (caducidades…) | ✅ el iPhone las genera solo; no se importan |

## Cuentas atrás (`agenda.countdown`)

| Función de Android | iPhone |
|---|---|
| Cápsula, icono, color, fijar, varios avisos, repetición y ciclos | ✅ |
| Pestañas «Mis eventos», «Próximos» (30 días) y «Completados» | 🆕 «Mis eventos», «Próximos 30 días» y «Pasados» (`pestanas-cuentas`), cada una con su estado vacío |
| Categoría | 🆕 `CountdownEvent.category`, en el editor y en la tarjeta |
| Foto | 🆕 se elige con el selector de fotos y se guarda **sin ubicación** en la carpeta de la app; al borrar la cuenta atrás se borra la foto |
| «Avisos activos» (`alarmsEnabled`): apagado no borra la lista | 🆕 `alertsOn`; el plan de avisos lo respeta, y en la tarjeta pone «Avisos apagados» |
| Aviso a una hora fija del día («1 día antes a las 09:00», `timeOfDayMinutes`) | 🆕 código `1d@09:00` en `Alerts` (`timeOf`, `withTime`, `label`, `at`), con selector de hora por aviso |
| Modo «Alarma sonora» (pantalla completa, suena con el móvil en silencio) | ⚠️ aviso **urgente** de iOS (`UNNotificationInterruptionLevelTimeSensitive`): no espera al resumen programado y se enseña en las concentraciones que permitan los avisos urgentes. Suena una vez, como los demás; no suena con el interruptor de silencio. Ver «Límites» |
| Sonido y vibración por aviso (`soundUri`, `vibrate`) | ⚠️ los avisos locales usan el sonido y la vibración que el usuario elige en Ajustes de iOS para la app |
| Detalle con días, horas y minutos, porcentaje y fase («Lejos», «En camino», «Cerca», «Muy cerca», «¡Hoy!») | 🆕 `Countdowns.parts`, `percent` y `stage`; detalle en el editor (`detalle-cuenta`) |
| Historial de ciclos (`event_cycles`) | 🆕 `Countdowns.pastCycles`: las ocurrencias anteriores desde que se creó (las 10 últimas) |
| «Desactivar repetición (mantener solo esta fecha)» | 🆕 `Countdowns.keepOnlyCurrent` (`quitar-repeticion`) |
| Inicio de la cuenta atrás (`startAt`) | 🆕 editable; antes se fijaba al crearla |
| Mostrar segundos | ✅ global en Ajustes (en Android es por cuenta atrás); ya estaba |
| Cápsula con escala de 365 días | Diferencia deliberada: el iPhone llena la cápsula desde el inicio del ciclo hasta la fecha (lo comprueba una prueba antigua y así se ve en todas las cuentas atrás). Las fases y el porcentaje usan ese progreso |
| Widget de Inicio con la cuenta atrás y las tareas de hoy | ⚠️ WidgetKit necesita una extensión de widget dentro de la app firmada; LiveContainer no carga extensiones. El Inicio de la app tiene las cuentas atrás fijadas |

## Notas (`mind.notes`)

| Función de Android | iPhone |
|---|---|
| Título, texto, fijar | ✅ |
| Favoritas | 🆕 estrella en la lista y en el editor (la matriz decía «Hecho», pero no estaban) |
| Color de la nota (`colorKey`) | 🆕 barra de color en la lista y selector en el editor |
| Carpeta y etiquetas | 🆕 campos propios (`nota-carpeta`, `nota-etiquetas`); antes, al importar de Android, iban al final del texto |
| Filtros Todas / Favoritas / carpetas | 🆕 pastillas `filtros-notas` |
| Búsqueda sin tildes en título, texto, carpeta y etiquetas | 🆕 `NotesLogic.visible` con `TextNorm` (antes buscaba solo en título y texto) |
| Orden: fijadas primero y luego la más reciente | ✅ |

## Diario (`mind.journal`)

| Función de Android | iPhone |
|---|---|
| Entradas por día, ánimo, línea temporal, «hace 1, 2 y 5 años» | ✅ |
| Etiquetas | 🆕 campo «Etiquetas» del registro y «#…» en la línea temporal |

## 🆕 9-dic: fallos corregidos y huecos cerrados

Segunda pasada sobre la agenda, los hábitos y las notas de voz, comparando otra vez con el código de Android
(`RemindersScreen.kt`, `NotesScreens.kt`, `CountdownComponents.kt`, `MindRecords.kt` y `RecorderScreen.kt`). Cada punto tiene
su prueba en `ios-shared/src/desktopTest/.../MejorasAgendaTest.kt`, que falla con el código anterior. La lógica nueva está en
`data/AgendaMejoras.kt` (`CalendarText`, `TaskUndo`, `TaskLists`, `HabitWeek`, `VoiceNotesList`) y la pantalla nueva en
`ui/AgendaMejoras.kt` (`HabitWeekStrip`). No hay campos nuevos en `AppData` (la copia y la importación de Android no cambian).

| Qué pasaba | Ahora |
|---|---|
| **Notas de voz:** salir de la Grabadora mientras grababa dejaba el micrófono encendido y la grabación no aparecía en la lista (se quedaba suelta en el iPhone) | 🆕 al salir se para y se guarda, como Android; también deja de sonar la nota que se estaba escuchando, y si se borra la que suena, se para |
| Notas de voz en orden de grabación (la más antigua arriba) y sin aviso al parar | 🆕 las más recientes primero, como Android, y «Nota de voz guardada (0:04).» |
| **Tareas que se repiten:** desmarcar por error la copia hecha dejaba dos tareas pendientes (la copia y la serie ya adelantada) | 🆕 si es la última hecha, la serie vuelve a esa fecha y la copia desaparece (`TaskUndo`); una copia antigua se desmarca como antes |
| En «Todas» salían todas las tareas hechas (una por cada ciclo de las que se repiten) | 🆕 las 20 últimas y «Ver las N hechas ›»; en «Hechas» siguen todas (Android enseña las 50 últimas) |
| **Cuentas atrás:** «Desactivar repetición» y después «Guardar» volvía a poner la repetición y la fecha antigua | 🆕 el botón cambia también lo que hay en el editor |
| Un nombre largo sacaba de la cápsula lo que falta y la fecha | 🆕 una línea con «…», como Android (en «Pasados», dos) |
| **Temas oscuros (Amatista, Neón):** el texto claro sobre el líquido pastel de la cápsula llena no se leía (contraste 1,9:1) | 🆕 velo del color de la tarjeta detrás del texto (más de 3:1 en cualquier fase); en los temas claros no cambia nada |
| Elegir una foto y salir sin guardar (o cambiarla dos veces) dejaba copias sueltas en la carpeta de la app | 🆕 al salir se borran las copias de esta edición que no se guardaron; la foto guardada y la que ya tenía no se tocan |
| Al borrar una cuenta atrás no se decía qué más se borraba | 🆕 «Se borran también sus avisos (y su foto). No se puede deshacer.», como Android |
| **Calendario:** al cambiar de año no se sabía de qué año era el día («Viernes, 1 de enero») y la semana del 28-dic al 3-ene salía como «28 dic – 3 ene 2027» | 🆕 «Viernes, 1 de enero de 2027» (solo si no es este año) y «28 dic 2026 – 3 ene 2027» (`CalendarText`) |
| VoiceOver leía los días del mes como «Jueves, 10 de diciembre, 2» | 🆕 «…, hoy, elegido, 2 cosas» |
| Una cita podía guardarse «de 10:00 hasta las 08:00» o terminando un día antes de empezar | 🆕 aviso en rojo y «Guardar» desactivado hasta corregirlo (si termina al día siguiente, se elige el día de fin) |
| **Hábitos:** solo se podía marcar hoy; un día olvidado rompía la racha sin remedio | 🆕 la tira de Android con los últimos 7 días bajo cada hábito: tocar un día lo marca o lo desmarca; nada en el futuro ni de hace más de una semana. Cada día dice a VoiceOver su fecha y si está hecho |
| **Notas:** solo se podía fijar desde la lista, y VoiceOver leía una fila de «Fijar» iguales | 🆕 botón «Fijar la nota» en el editor, como Android; en la lista, «Fijar: Compra» |

Sin cambios de iOS por hacer en esta tanda: todo es Compose común y funciona igual dentro de LiveContainer.

## Importar la copia de Android (pérdidas de datos arregladas)

Nada se borra: los campos nuevos se rellenan, y lo que se importó antes se arregla al abrir la app solo cuando no hay duda.

| Antes | Ahora |
|---|---|
| Carpeta y etiquetas de las notas pegadas al final del texto («Carpeta: Casa», «#hogar #ideas»); color y favorita perdidos | Cada cosa en su campo. Las notas importadas antes (`a-notes-…`, sin carpeta ni etiquetas) se arreglan al leer los datos (`NotesLogic.fromImportedBody`) |
| Primera línea de las notas de la tarea pegada al título («Llamar al banco — antes de las 14») | Título y notas tal cual. Las tareas importadas antes no se tocan: no se puede saber con seguridad dónde acababa el título |
| Tipo, lugar y «Dejar de insistir» de las tareas perdidos | `reminder`, `placeId` (si el lugar está en la copia), `placeLeave` y `nagPaused` |
| Hora fija del aviso perdida («1 día antes a las 9» pasaba a «1 día antes») | `1d@09:00` |
| «Avisos activos» apagado: la lista de avisos se perdía | Lista conservada y `alertsOn = false` |
| Modo «Alarma sonora» perdido | `alarmAlerts` (aviso urgente) |
| Categoría y foto de la cuenta atrás perdidas | `category` y la foto (`files/photos/…` de la copia), guardada en la carpeta de la app |
| Etiquetas del diario perdidas | `Rec.tags` |

La prueba antigua `AndroidImportTest.leeLaCopiaYColocaCadaCosa` comprobaba el formato con pérdidas («#casa» en el texto y
«— antes de las 14» en el título). Se ha cambiado para que compruebe que cada cosa va a su campo, sin perder nada.

## Límites de iOS y equivalentes

- **Alarmas a pantalla completa o que suenan con el iPhone en silencio.** Una app normal no puede hacerlo con
  notificaciones locales. La alternativa es el aviso **urgente** (time-sensitive), que no espera al resumen programado y
  atraviesa las concentraciones que lo permitan. Para que iOS lo respete, la app tiene que estar firmada con la capacidad
  «Time Sensitive Notifications» (`com.apple.developer.usernotifications.time-sensitive`), y el usuario puede apagarlo en
  Ajustes. Sin esa capacidad, o con ella apagada, llega como aviso normal; nunca se pierde. No se ha cambiado la firma, y
  queda sin comprobar si LiveContainer lo respeta. Las alarmas de verdad existen desde iOS 26 con **AlarmKit**, comprobado en la documentación de
  Apple (*AlarmKit*, *Scheduling an alarm with AlarmKit*). Con AlarmKit suenan aunque el iPhone esté en silencio o en una
  concentración, pero:
  - es una API solo de Swift (no se llama desde Kotlin/Native sin un puente Swift);
  - necesita la clave `NSAlarmKitUsageDescription` en el Info.plist de la app;
  - para la presentación de cuenta atrás necesita una extensión de widget (Live Activity).

  Dentro de LiveContainer no hay ni la clave ni la extensión. Queda pendiente para cuando AllThis se instale como app
  propia.
- **Sonido y vibración por aviso.** iOS usa los ajustes de sonido de la app.
- **Avisos que suenan en bucle o vibran repetidamente.** No se hace. La insistencia de las tareas son avisos sueltos con
  límite (como mucho 10), y el aviso urgente suena una sola vez.
- **Widget de Inicio.** Necesita WidgetKit, que va en una extensión, y LiveContainer no carga extensiones.
- **Botón «Dejar de insistir» en el aviso.** Se pausa en el editor de la tarea.
- **Aviso por lugar una sola vez.** iOS repite el aviso de región en cada entrada o salida mientras esté programado.

## Pendiente de probar en el iPhone real

- Aviso urgente con una concentración activa (y si llega como urgente sin la capacidad en la firma).
- Aviso por ubicación de una tarea (con el permiso de ubicación «Siempre»).
- Elegir la foto de una cuenta atrás dentro de LiveContainer.
