# Revisión de las secciones de registros: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, campo a campo y acción a acción, cada nodo que en el iPhone se hace con
«registros» (`data/RecordSpecs.kt`, pantallas `Screen.Records` y `Screen.RecordEdit`) con lo que hace Android
(`core-organize`: `Planner.kt`, `Records.kt`, `Organize.kt`, `Cycle.kt`, `Recipes.kt`, `Supplies.kt`; `feature-records`,
`feature-health`, `feature-family`, `feature-home`; `core-data/.../SearchRepository.kt`).

Las pruebas nuevas están en `ios-shared/src/desktopTest/.../RegistrosRevisionTest.kt`; la lógica nueva, en
`ios-shared/src/commonMain/.../data/RecordLogic.kt`.

**Leyenda de estado:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ⏳ pendiente · ➖ no aplica.

**Cómo se guardan los campos nuevos.** Ningún campo existente cambia de clave ni de significado. Los campos nuevos de una
sección van en `Rec.extra` (mapa de texto que ya existía) mediante `Field.EXTRA` + `FieldSpec.key`; un registro antiguo
sin esas claves se lee igual que antes (el valor vacío significa lo de siempre). En `AppData` solo hay dos campos nuevos,
con valor por defecto: `cycleReminder = false` y `cycleReminderSay = false`.

## Agenda

### agenda.routines · Rutinas

| | Android (`Routines`, `RoutineEntity`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Nombre, tipo, pasos | nombre, tipo (8 plantillas), pasos ordenados | ✅ título, tipo, pasos (uno por línea) | ✅ |
| Días | máscara L..D (todos, laborables, fin de semana o a medida) | ⏳ no había (todos los días) | 🆕 «Qué días» (`extra.days`): todos, L-V, fines de semana, L-X-V, M-J. Una máscara de Android sin opción equivalente se importa como «Todos los días» |
| Hora y aviso | hora + aviso, insistencia opcional | ⏳ no había | 🆕 «Hora del aviso» (`extra.time`, HH:MM): aviso a esa hora los días que toca, los 3 próximos días, si aún no está hecha. Sin insistencia (🟡) |
| Hecha hoy | marca por día con los pasos hechos | ✅ «Hecha hoy» (historial) | ✅ (sin marcar pasos sueltos: 🟡) |
| «Hoy no toca» | `isDue` | ⏳ siempre «Pendiente hoy» | 🆕 insignia «Hoy no toca»; resumen y resumen de la mañana solo cuentan las que tocan hoy |
| Racha | — (Android no la enseña en rutinas) | ⏳ | 🆕 racha de días que tocaban y se hicieron (salta los días que no tocan) |

### agenda.errands · Gestiones

| | Android (`Errands`, `ErrandEntity`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Título, organismo/expediente, contacto, próxima acción, notas | ✅ | ✅ | ✅ |
| Estados | Por empezar, Preparando, Presentada, Esperando respuesta, En trámite, Resuelta, Cancelada | Pendiente, En trámite, Esperando respuesta, Resuelta | 🆕 se añaden «Presentada» y «Cancelada» (los cuatro de antes siguen). Importar de Android: SUBMITTED → Presentada, CANCELLED → Cancelada |
| Prioridad | Baja / Normal / Alta; ordena la lista | ⏳ | 🆕 «Prioridad» (`extra.priority`); orden: abiertas, prioridad, plazo |
| Plazo límite | aviso «pronto» a 7 días | plazo con aviso el día del plazo; ámbar a 5 días | ✅ ámbar a 7 días, como Android |
| Sin respuesta | `waitingSince` + `responseDays` → «sin respuesta» | ⏳ | 🆕 «Presentada o esperando desde» (`extra.sent`) y «Días para recibir respuesta» (`extra.respDays`): insignia «Sin respuesta desde…», aviso ese día (o hoy si ya pasó) y línea en el resumen de la mañana. Se importan de Android |
| Historial de la gestión | registro de pasos con fecha | 🟡 se importa dentro de la nota | 🟡 igual |

### agenda.lasttime · ¿Cuándo fue la última vez?

| | Android (`LastTime`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Actividad, última vez, cada N, nota | periodo en días/semanas/meses/años | ✅ en días | ✅ (solo días: 🟡 «cada 3 meses» se escribe como 90 días) |
| «Hace…» | «Hace 3 semanas», «Hace 1 año y 2 meses» | «Hace N días» | 🆕 mismo texto que Android |
| Estados | Nunca registrado, Al día, Toca pronto (último 15 %, 1–14 días), Ya toca | Al día / Toca / retraso | 🆕 los cuatro de Android |
| Media entre veces | `averageDays` | ⏳ | 🆕 «media: cada N días» con el historial |
| Aviso | cuando toca | aviso el día que tocaba; si ya había pasado se perdía | 🆕 lo atrasado se avisa hoy |

### agenda.goals · Hábitos y objetivos

| | Android (`Streaks`, `Goals`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Hábito: racha actual | ✅ | ✅ | ✅ |
| Mejor racha y días de la semana | `best`, `doneInLast(7)` | ⏳ | 🆕 en el subtítulo |
| Objetivo: progreso acotado a 100 % | ✅ | % sin acotar | 🆕 acotado; insignia con días que quedan y «Pasó la fecha» si venció |

## Hogar

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| home.inventory | nombre, categoría, estancia, marca, modelo, n.º de serie, compra, precio, tienda, garantía en meses, mantenimientos con plantillas (meses) | objeto, estancia, precio, fin de garantía, último mantenimiento, cada N días, notas | 🟡 marca/modelo/serie/tienda se importan dentro de la nota (se pueden buscar); sin plantillas de mantenimiento. El aviso de mantenimiento atrasado ahora llega hoy 🆕 |
| home.whereis | qué, dónde (armario, cajón, caja, estante, otro), etiquetas | qué, dónde (texto), etiquetas | ✅ (el sitio es texto libre) |
| home.lent | qué, a quién, desde, devolver antes de, devuelto; «Vuelve pronto» a 3 días; días fuera | igual, ámbar a 3 días | ✅ + 🆕 «(hace N días)» mientras está prestado |
| home.supplies | suministro (luz, gas m³/kWh, agua), lecturas con «contador cambiado», coste con cuota fija, previsión mensual (365/12) | lecturas sueltas con tipo, precio y cuota; previsión por días (×30) y detección de contador cambiado por lectura menor | 🟡 sin marca explícita de «contador cambiado» ni gas en kWh; el mes se calcula con 30 días |
| home.pantry | producto, sitio, cantidad, unidad, caducidad; «pronto» a 3 días; aviso el día antes (o hoy si se apuntó tarde); gastado o tirado | igual; ámbar a 2 días; aviso el día antes (si ya había pasado, se perdía) | 🆕 ámbar a 3 días y aviso hoy si caduca hoy («Hoy caduca: …»); 🟡 no distingue gastado de tirado |
| home.recipes | recetas, menú (comida/cena), «Qué puedo cocinar» por %, lo que falta para el menú | recetas, menú (comida, cena, desayuno), «¿Qué puedo cocinar?» por ingredientes que faltan y «Compra para el menú» | ✅ (orden por faltantes en vez de %, coincidencia de nombres algo más simple: 🟡) |
| home.plants | planta, sitio, regar cada N, último riego; nunca regada → toca desde el día en que se apuntó | igual; nunca regada → «Toca regar» sin aviso | 🆕 aviso de riego atrasado o nunca regada: hoy |

## Familia

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| family.people | miembros (relación, nacimiento, teléfono, correo) y acontecimientos (aniversario, cita, cole, vacaciones) | persona o acontecimiento, tipo, fecha, nota | ✅ cuenta atrás; 🆕 **el aviso de cumpleaños/aniversario no llegaba** (se programaba en la fecha de nacimiento, en el pasado): ahora va a la próxima vez, con «(cumple N)». 29-feb → 28-feb en años no bisiestos ✅ (como `FamilyDates.nextBirthday`). Insignia «Cumple N · en X días» 🆕 |
| family.gifts | personas e ideas (idea, comprado, dado), último contacto (>30 días) | idea con persona, estado, precio, último contacto | ✅ |
| family.pets | mascota + citas (vacuna, veterinario, desparasitación) | mascota con una «próxima vacuna o cita» | 🟡 una sola cita por mascota |
| family.contacts | teléfonos importantes | nombre, teléfono, correo, grupo, notas | ✅ + 🆕 «Llamar al …» |

## Salud

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| health.main · medicación | nombre, dosis, indicaciones, **horas de las tomas** («8, 14:30 y 22h»), desde, hasta, avisar de cada toma, activo | nombre, «dosis y horario» (texto), desde, hasta, nota, «Tomada hoy» | 🆕 «Horas de las tomas» (`extra.times`) y «Avisarme de cada toma» (`extra.notify`): aviso en cada toma de los próximos 2 días (como mucho 8 por medicamento, por el límite de 64 avisos de iOS), solo entre «Desde» y «Hasta»; insignia «próxima toma HH:MM», «Empieza…», «Terminado»; tarjeta «Tomas» en la ficha. Se importan de Android. Con Salud protegida el aviso no dice el medicamento |
| health.main · citas | motivo, profesional, sitio, día y hora, aviso N minutos antes | motivo, día, centro y hora (texto), médico | 🟡 aviso fijo el día antes a la hora de los avisos |
| health.main · historial | informes, análisis, vacunas… | se importa a Documentos (categoría Salud) | ✅ |
| health.emergency | apartados en orden (grupo, alergias, enfermedades, medicación, contactos, médicos, otros), llamar | apartados en orden alfabético, sin «Otros datos» | 🆕 orden de Android, «Otros datos» (OTHER se importa así) y «Llamar al …» |
| health.cycle | días con flujo, síntomas, ánimo; previsión con media de 6 ciclos (2 mínimo), retraso, día del ciclo, días fértiles estimados, aviso opcional y discreto | inicio y duración de cada regla; próxima regla con la media | 🆕 previsión como `CycleMath`: 28 días hasta tener 2 ciclos, retraso, día del ciclo, duración media, días fértiles estimados y aviso de que es una estimación. 🆕 aviso opcional el día antes (apagado por defecto; si no se pide, solo dice «Recordatorio de AllThis»). 🟡 sin síntomas ni ánimo por día |

## Viajes

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| travel.trips | viaje con fechas, presupuesto por día, equipaje (lista con casillas), itinerario por día y hora | destino, ida, vuelta, presupuesto (por día), alojamiento, «qué llevar e itinerario» en texto | 🟡 equipaje e itinerario son texto, sin casillas ni orden por hora |

## Privacidad

| Comprobación | Android | iPhone antes | iPhone ahora |
|---|---|---|---|
| Ficha de emergencia en el buscador | no se indexa | **salía** | 🆕 fuera |
| Ciclo en el buscador | tabla aparte, no se indexa | **salía** | 🆕 fuera |
| Medicación y citas en el buscador | solo títulos (y fuera si Salud está bloqueada) | **salían** con notas | 🆕 fuera del todo (decisión del encargo: los datos de salud no salen en el buscador) |
| Aparcamiento y trayectos en el buscador | no se indexan (ubicación) | salían | 🆕 fuera |
| Resumen de la mañana/noche (`DailySummary`) | sin salud | sin salud ✅ | ✅ |
| «Mi día» del Asistente (`Daily`, `DaySummary`), que se puede compartir o enviar al servidor propio | — | **incluía «Mañana: cita de …»** | 🆕 sin salud |
| Asistente («Preguntar», también con IA o servidor propio) | — | leía todos los registros vía `DataSearch` | 🆕 mismo filtro que el buscador |

Prueba: `RegistrosRevisionTest.saludCicloFichaYAparcamientoFueraDelBuscadorYDelResumen`.

## Queda sin hacer (por orden de uso)

1. Marcar pasos sueltos de una rutina e insistencia del aviso.
2. Citas médicas con hora propia y aviso N minutos antes.
3. Ciclo por días (flujo, síntomas, ánimo) como en Android.
4. Equipaje con casillas e itinerario por día y hora.
5. Mascotas con varias citas; inventario con marca, modelo y serie como campos; suministros con «contador cambiado» explícito.
6. «Última vez» con periodos en semanas, meses o años.

Nada de esto se ha probado en el iPhone real: falta comprobar que llegan los avisos de las tomas, de las rutinas, de
«sin respuesta» y del ciclo, y el botón «Llamar» (enlace `tel:`) dentro de LiveContainer.
