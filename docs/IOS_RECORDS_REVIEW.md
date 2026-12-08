# Revisión de las secciones de registros: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, campo a campo y acción a acción, cada nodo que en el iPhone se hace con
«registros» (`data/RecordSpecs.kt`, pantallas `Screen.Records` y `Screen.RecordEdit`) con lo que hace Android
(`core-organize`: `Planner.kt`, `Records.kt`, `Organize.kt`, `Cycle.kt`, `Recipes.kt`, `Supplies.kt`; `feature-records`,
`feature-health`, `feature-family`, `feature-home`; `core-data/.../SearchRepository.kt`).

Las pruebas nuevas están en `ios-shared/src/desktopTest/.../RegistrosRevisionTest.kt`; la lógica nueva, en
`ios-shared/src/commonMain/.../data/RecordLogic.kt`.

**Segunda vuelta (8-dic, lo que quedaba pendiente):** listas dentro de un registro, horas y periodos, en
`data/RecordLists.kt` (lógica y avisos), `ui/RecordLists.kt` (equipaje, itinerario, citas de la mascota y pasos de la
rutina en la ficha) y pruebas en `RegistrosListasTest.kt` y `AndroidImportTest.listasYCamposPropiosDeAndroid`. Se marca
con 🆕² lo que se añadió en esta segunda vuelta.

**Tercera vuelta (8-dic, lo que aún quedaba):** inventario con categoría, compra, garantía en meses y plantillas de
mantenimiento; calendario del ciclo con relaciones y protección; gas en kWh y mes de 365/12 días; despensa «gastado» o
«tirado»; historial con fechas de las gestiones; antelaciones de aviso libres; y su importación desde Android. Lógica en
`data/RecordMore.kt`, tarjetas en `ui/RecordMore.kt`, pruebas en `RegistrosTerceraTest.kt` y
`AndroidImportTest.inventarioGestionesDespensaGasAvisosYCicloDeAndroid`. Se marca con 🆕³.

**Cuarta vuelta (8-dic, lo último que quedaba):** varios mantenimientos por objeto del inventario (con migración al
leer del mantenimiento único), previsión del ciclo con los días con sangrado de «Días», pasos de días anteriores de las
rutinas (también importados de Android) y «Presentada o esperando desde» que se rellena sola en las gestiones. Lógica en
`data/RecordMore.kt` (`InventoryMaint`), `data/RecordSpecs.kt` (`Cycle.spans`), `data/RecordLists.kt` (`RoutineSteps`)
y `data/RecordLogic.kt` (`ErrandCalc.fillSent`); tarjetas en `ui/RecordMore.kt` y `ui/RecordLists.kt`; pruebas en
`RegistrosCuartaTest.kt` y `AndroidImportTest.pasosAMediasYMantenimientosHechosDeAndroid`. Se marca con 🆕⁴.

**Leyenda de estado:** ✅ igual que Android · 🆕 añadido en esta revisión · 🆕² añadido en la segunda vuelta · 🆕³ añadido en la tercera · 🆕⁴ añadido en la cuarta · 🟡 parcial (se dice qué falta) · ⏳ pendiente · ➖ no aplica.

**Cómo se guardan los campos nuevos.** Ningún campo existente cambia de clave ni de significado. Los campos nuevos de una
sección van en `Rec.extra` (mapa de texto que ya existía) mediante `Field.EXTRA` + `FieldSpec.key`; un registro antiguo
sin esas claves se lee igual que antes (el valor vacío significa lo de siempre). En `AppData` solo hay dos campos nuevos,
con valor por defecto: `cycleReminder = false` y `cycleReminderSay = false` (la segunda y la tercera vuelta no añaden
ninguno). La tercera vuelta usa en `Rec.extra` las claves `category`, `bought`, `warrantyMonths`, `maintTpl`, `everyUnit`
(inventario), `sex`, `protection` (días del ciclo) y `end` (despensa), y guarda el historial de las gestiones en
`Rec.entries`, que ya existía (fecha y texto). La cuarta vuelta tampoco añade nada a `AppData`; usa en `Rec.extra` las
claves `maints` (mantenimientos del inventario, JSON) y `stepsLog` (pasos de días anteriores de una rutina, JSON). Las
listas (equipaje, itinerario, citas de la mascota, mantenimientos, pasos de días anteriores) se guardan como JSON dentro
de un campo extra; si no se pudiera leer, se trata como vacía sin borrar el texto guardado.

**Arreglos al leer (segunda vuelta).** Al abrir los datos (`RecordMigrations`, en `Store.load`) se pasa a su campo
solo lo que no deja duda, sin borrar nada: en el inventario, las líneas «N.º de serie: …», «Marca: …», «Modelo: …» y
«Tienda: …» de la nota (si el campo está vacío y la línea sale una sola vez; «Bosch Serie 4», que es como importaba
marca y modelo juntos, se queda en la nota); en las citas médicas, la hora del final de «Centro y hora» con el formato
que dejaba la importación («Clínica · 09:15»); en los viajes, las líneas «☑ …» / «☐ …» de la nota al equipaje.
🆕³ En las gestiones sin historial propio, las líneas de la nota con el formato exacto que dejaba la importación
(«7 dic 2026: Llamé a la notaría», con una fecha válida) pasan al historial; lo demás se queda en la nota.
🆕⁴ En el inventario, el mantenimiento único de antes (plantilla `maintTpl`, «Último mantenimiento» en `date`, «cada» en
`everyDays` con `everyUnit` y el historial de «Mantenimiento hecho») pasa a ser el primero de la lista `maints`, con los
mismos datos; los campos de antes se quedan como estaban (no se borra nada) y, desde entonces, manda la lista. Un objeto
que aún no tiene la lista (p. ej. de una copia restaurada) se lee igual, con ese mantenimiento como primero. Si se
quitan todos, se guarda la lista vacía para que el de antes no vuelva.

## Agenda

### agenda.routines · Rutinas

| | Android (`Routines`, `RoutineEntity`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Nombre, tipo, pasos | nombre, tipo (8 plantillas), pasos ordenados | ✅ título, tipo, pasos (uno por línea) | ✅ |
| Días | máscara L..D (todos, laborables, fin de semana o a medida) | ⏳ no había (todos los días) | 🆕 «Qué días» (`extra.days`): todos, L-V, fines de semana, L-X-V, M-J. Una máscara de Android sin opción equivalente se importa como «Todos los días» |
| Hora y aviso | hora + aviso, insistencia opcional | ⏳ no había | 🆕 «Hora del aviso» (`extra.time`, HH:MM): aviso a esa hora los días que toca, los 3 próximos días, si aún no está hecha. 🆕² «Si no la haces, insistir» (`extra.nag`: una vez, cada 5 min, cada 15 min, cada hora, como Android): como mucho 6 veces, solo la próxima vez que toca y nunca en las horas de descanso. Se importa de `persistMinutes` |
| Hecha hoy | marca por día con los pasos hechos | ✅ «Hecha hoy» (historial) | 🆕² pasos sueltos con casillas en la ficha («Hoy: 2 de 3 pasos», `extra.stepsDone` con el día); al marcarlos todos queda hecha hoy y al desmarcar uno deja de estarlo; deshacer «Hecha hoy» los desmarca; la insignia dice «N de M pasos». 🆕⁴ Días anteriores en la ficha («Días anteriores»: los 14 más recientes, «hecha» o «1 de 3 pasos (Dientes)»), en `extra.stepsLog` (día y pasos por su texto, como `routine_runs.doneSteps`); lo marcado un día que no se completó pasa ahí al marcar otro día. Se importan de Android los días a medias (`routine_runs` sin `completedAt`; los completos ya iban al historial); si el de hoy venía a medias, se ve marcado |
| «Hoy no toca» | `isDue` | ⏳ siempre «Pendiente hoy» | 🆕 insignia «Hoy no toca»; resumen y resumen de la mañana solo cuentan las que tocan hoy |
| Racha | — (Android no la enseña en rutinas) | ⏳ | 🆕 racha de días que tocaban y se hicieron (salta los días que no tocan) |

### agenda.errands · Gestiones

| | Android (`Errands`, `ErrandEntity`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Título, organismo/expediente, contacto, próxima acción, notas | ✅ | ✅ | ✅ |
| Estados | Por empezar, Preparando, Presentada, Esperando respuesta, En trámite, Resuelta, Cancelada | Pendiente, En trámite, Esperando respuesta, Resuelta | 🆕 se añaden «Presentada» y «Cancelada» (los cuatro de antes siguen). Importar de Android: SUBMITTED → Presentada, CANCELLED → Cancelada |
| Prioridad | Baja / Normal / Alta; ordena la lista | ⏳ | 🆕 «Prioridad» (`extra.priority`); orden: abiertas, prioridad, plazo |
| Plazo límite | aviso «pronto» a 7 días | plazo con aviso el día del plazo; ámbar a 5 días | ✅ ámbar a 7 días, como Android |
| Sin respuesta | `waitingSince` + `responseDays` → «sin respuesta» | ⏳ | 🆕 «Presentada o esperando desde» (`extra.sent`) y «Días para recibir respuesta» (`extra.respDays`): insignia «Sin respuesta desde…», aviso ese día (o hoy si ya pasó) y línea en el resumen de la mañana. Se importan de Android. 🆕⁴ «Presentada o esperando desde» se pone sola al guardar en «Presentada», «En trámite» o «Esperando respuesta» si está vacía (como `ErrandRepository.save`), y vuelve a hoy al pasar de un estado que no es de espera a uno que sí (como `setStatus`), salvo que se haya cambiado a mano en el mismo formulario; se puede editar después |
| Historial de la gestión | registro de pasos con fecha; «Creada · estado» y «Estado: A → B» automáticos | 🟡 se importa dentro de la nota | 🆕³ historial propio en la ficha (`Rec.entries`: fecha y texto), lo más reciente arriba, con apuntar (día y texto) y quitar. Como Android, al crearla se apunta «Creada · Pendiente» y cada cambio de estado «Estado: A → B». Se importa de `errand_logs` con su fecha y, en lo ya importado, se pasa de la nota lo inequívoco (ver «Arreglos al leer»). El historial se busca |
### agenda.lasttime · ¿Cuándo fue la última vez?

| | Android (`LastTime`) | iPhone antes | iPhone ahora |
|---|---|---|---|
| Actividad, última vez, cada N, nota | periodo en días/semanas/meses/años | ✅ en días | 🆕² «Repetir cada» + «En» días, semanas, meses o años (`extra.everyUnit`; el número sigue en `everyDays`, sin unidad son días como siempre). «Cada 3 meses» suma meses de calendario, como `Every.after`. De Android: meses y años se traen tal cual; días y semanas, en días (es exacto). Mantenimientos sueltos de Hogar: en meses |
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
| home.inventory | nombre, categoría, estancia, marca, modelo, n.º de serie, compra, precio, tienda, garantía en meses, mantenimientos con plantillas (meses) | objeto, estancia, precio, fin de garantía, último mantenimiento, cada N días, notas | 🆕² marca, modelo, número de serie y tienda como campos propios (`extra.brand`, `model`, `serial`, `shop`), en el subtítulo y en el buscador; se importan así de Android y lo que estaba en la nota se pasa solo si es inequívoco (ver «Arreglos al leer»). El aviso de mantenimiento atrasado llega hoy 🆕. 🆕³ «Categoría» (las 8 de Android, `extra.category`), «Fecha de compra» (`extra.bought`) y «Garantía (meses)» (`extra.warrantyMonths`): el fin de la garantía es compra + meses, como `Deadlines.warrantyEnd`; si falta alguno, vale el «Fin de garantía» escrito a mano. Aviso 30 días antes del fin (u hoy si queda menos; nada si ya acabó), con el texto genérico si Hogar está protegido; la insignia enseña la garantía si el mantenimiento está al día y la garantía acaba en 30 días. Mantenimiento con las 8 plantillas de Android (`extra.maintTpl`; sin número se usa su intervalo) y «cada» en días o meses (`extra.everyUnit`; sin unidad, días, como siempre); nunca hecho = toca hoy. Al importar: el primer mantenimiento de cada objeto en meses con su plantilla y los demás a «Última vez» (antes se perdían); antes el intervalo se pasaba a días ×30. 🆕⁴ **Varios mantenimientos por objeto**, como Android: tarjeta «Mantenimientos» en la ficha (`extra.maints`) con plantilla (las 8 de Android, con su nota), qué, «cada» en días o meses (vacío = el de la plantilla), última vez, «Avisarme cuando toque» y nota; cada uno con «Hecho hoy» (otra vez el mismo día lo deshace y vuelve la fecha anterior), editar y quitar. La plantilla y el mantenimiento salen del formulario del objeto (están en la ficha). Insignia del más urgente o «N mantenimientos pendientes»; subtítulo con el único o «N mantenimientos». Aviso del más urgente con aviso en `rec.<id>` (como antes) y de los demás en `rec.<id>.maint.<id>`, como mucho 4 por objeto y genéricos si Hogar está protegido. «Mantenimiento hecho» de la tarjeta apunta hoy el más urgente. Se buscan. Al importar de Android, todos los mantenimientos del objeto van a la lista con su plantilla, intervalo, última vez, empresa (en la nota) y días hechos (`home_logs`); antes el segundo y siguientes iban a «Última vez». Lo ya importado así no se toca (sigue en «Última vez») |
| home.whereis | qué, dónde (armario, cajón, caja, estante, otro), etiquetas | qué, dónde (texto), etiquetas | ✅ (el sitio es texto libre) |
| home.lent | qué, a quién, desde, devolver antes de, devuelto; «Vuelve pronto» a 3 días; días fuera | igual, ámbar a 3 días | ✅ + 🆕 «(hace N días)» mientras está prestado |
| home.supplies | suministro (luz, gas m³/kWh, agua), lecturas con «contador cambiado», coste con cuota fija, previsión mensual (365/12) | lecturas sueltas con tipo, precio y cuota; previsión por días (×30) y detección de contador cambiado por lectura menor | 🆕² «Contador cambiado» en cada lectura (`extra.meterChanged`, se importa de `METER_CHANGED`): la previsión usa la media de todos los tramos entre lecturas, como `Supplies.periods`, y salta el tramo que acaba en un cambio de contador; el resumen dice «contador cambiado el …» o, si una lectura baja sin la marca, pide revisarla o marcarla. 🆕³ «Gas (kWh)» junto a «Gas» (m³), como `SupplyType.GAS_KWH`/`GAS_M3`; la unidad sale en el subtítulo, el resumen y la previsión. Android no convierte m³ en kWh (depende del poder calorífico de cada factura): aquí tampoco, se avisa en el formulario. El mes de la previsión y del resumen es de 365/12 días, como Android, con el coste redondeado a céntimos con la mitad hacia arriba (`TrabajoGarajeHogarTest.suministrosConsumoYPrevision` pasa de 300 kWh/55,00 € a 304,17 kWh/55,63 € por esto). Se importa `GAS_KWH` |
| home.pantry | producto, sitio, cantidad, unidad, caducidad; «pronto» a 3 días; aviso el día antes (o hoy si se apuntó tarde); gastado o tirado | igual; ámbar a 2 días; aviso el día antes (si ya había pasado, se perdía) | 🆕 ámbar a 3 días y aviso hoy si caduca hoy («Hoy caduca: …»); 🆕³ botones «Gastado» y «Tirado» en la ficha (`extra.end`), con el día; ya acabado, «Fue tirado/gastado» y «Volver a la despensa». El interruptor de siempre sigue y, sin anotar, cuenta como gastado, como Android. Se importa del historial de Android («Tirado»/«Gastado»). Android no tiene estadística de desperdicio: aquí tampoco |
| home.recipes | recetas, menú (comida/cena), «Qué puedo cocinar» por %, lo que falta para el menú | recetas, menú (comida, cena, desayuno), «¿Qué puedo cocinar?» por ingredientes que faltan y «Compra para el menú» | ✅ (orden por faltantes en vez de %, coincidencia de nombres algo más simple: 🟡) |
| home.plants | planta, sitio, regar cada N, último riego; nunca regada → toca desde el día en que se apuntó | igual; nunca regada → «Toca regar» sin aviso | 🆕 aviso de riego atrasado o nunca regada: hoy |

## Familia

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| family.people | miembros (relación, nacimiento, teléfono, correo) y acontecimientos (aniversario, cita, cole, vacaciones) | persona o acontecimiento, tipo, fecha, nota | ✅ cuenta atrás; 🆕 **el aviso de cumpleaños/aniversario no llegaba** (se programaba en la fecha de nacimiento, en el pasado): ahora va a la próxima vez, con «(cumple N)». 29-feb → 28-feb en años no bisiestos ✅ (como `FamilyDates.nextBirthday`). Insignia «Cumple N · en X días» 🆕 |
| family.gifts | personas e ideas (idea, comprado, dado), último contacto (>30 días) | idea con persona, estado, precio, último contacto | ✅ |
| family.pets | mascota + citas (vacuna, veterinario, desparasitación) | mascota con una «próxima vacuna o cita» | 🆕² varias citas en la ficha (veterinario, vacuna, desparasitación u otro; qué, día, «avisarme» y hecha), `extra.events`. Aviso el día de cada una a la hora de los avisos, como mucho las 3 próximas por mascota; la insignia enseña la más próxima. «Próxima vacuna o cita» de siempre sigue funcionando. Se importan los `PET_EVENT` de Android (antes iban a la nota) |
| family.contacts | teléfonos importantes | nombre, teléfono, correo, grupo, notas | ✅ + 🆕 «Llamar al …» |

## Salud

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| health.main · medicación | nombre, dosis, indicaciones, **horas de las tomas** («8, 14:30 y 22h»), desde, hasta, avisar de cada toma, activo | nombre, «dosis y horario» (texto), desde, hasta, nota, «Tomada hoy» | 🆕 «Horas de las tomas» (`extra.times`) y «Avisarme de cada toma» (`extra.notify`): aviso en cada toma de los próximos 2 días (como mucho 8 por medicamento, por el límite de 64 avisos de iOS), solo entre «Desde» y «Hasta»; insignia «próxima toma HH:MM», «Empieza…», «Terminado»; tarjeta «Tomas» en la ficha. Se importan de Android. Con Salud protegida el aviso no dice el medicamento |
| health.main · citas | motivo, profesional, sitio, día y hora, aviso N minutos antes | motivo, día, centro y hora (texto), médico | 🆕² «Hora (HH:MM)» (`extra.time`) y «Aviso» (`extra.remind`): 1 día antes (lo de siempre), sin aviso, 30 min, 1 h, 2 h o 2 días antes. Con hora, el aviso es a esa hora menos la antelación; sin hora, el día que toca a la hora de los avisos. Texto «Cita de … mañana a las 10:30 (centro)» o, con Salud protegida, el genérico. Se importan la hora y la antelación de Android (0 = sin aviso). Sigue fuera del buscador y de los resúmenes. 🆕³ Antelación libre: además de los botones, «Otra antelación» («45 min», «3 horas», «4 días»…, hasta 60 días; se guarda como «45 min antes»), y la de Android se trae tal cual, con cualquier número de minutos (antes, lo que no era 0, 30, 60, 120, 1440 o 2880 quedaba en «1 día antes»). El aviso de las paradas del itinerario admite lo mismo |
| health.main · historial | informes, análisis, vacunas… | se importa a Documentos (categoría Salud) | ✅ |
| health.emergency | apartados en orden (grupo, alergias, enfermedades, medicación, contactos, médicos, otros), llamar | apartados en orden alfabético, sin «Otros datos» | 🆕 orden de Android, «Otros datos» (OTHER se importa así) y «Llamar al …» |
| health.cycle | días con flujo, síntomas, ánimo; previsión con media de 6 ciclos (2 mínimo), retraso, día del ciclo, días fértiles estimados, aviso opcional y discreto | inicio y duración de cada regla; próxima regla con la media | 🆕 previsión como `CycleMath`: 28 días hasta tener 2 ciclos, retraso, día del ciclo, duración media, días fértiles estimados y aviso de que es una estimación. 🆕 aviso opcional el día antes (apagado por defecto; si no se pide, solo dice «Recordatorio de AllThis»). 🆕² pestaña «Días» (registro `cycleday`): sangrado (sin sangrado, manchado, ligero, medio, abundante), síntomas de Android (varios a la vez, `extra.symptoms`), ánimo (`extra.mood`) y nota, con resumen de los síntomas más frecuentes de 90 días. Se importan los días de Android con síntomas, ánimo o nota. Fuera del buscador, del Asistente y de los resúmenes (`DailySummary.sensitive`). 🆕³ calendario del mes en «Días» (la lista queda tras «Ver la lista»), como el de Android: regla anotada (inicio + duración y días de «Días» con sangrado), regla prevista de los 3 próximos ciclos (desde hoy), días fértiles estimados (solo sin retraso), marca de relaciones y de anotaciones, hoy con borde y leyenda; tocar un día abre su anotación o una nueva con ese día (si se sale sin tocar nada, no se guarda). «Relaciones sexuales este día» (`extra.sex`) y «Protección» (`extra.protection`: con o sin, como `Protection`; sin relaciones no cuenta), en la ficha del día y el subtítulo; se importan de Android (también los días que solo tienen relaciones). 🆕⁴ **La previsión usa también los días con sangrado de «Días»**, como `CycleMath.periods`: los días ligeros, medios o abundantes (el manchado no) y los inicios apuntados con su duración se juntan en reglas; una regla empieza el primer día con sangrado tras 2 o más días seguidos sin él (un solo día sin anotar no la corta). La media del ciclo (6 últimos, 15–60 días) sale de esos inicios y la de la regla, de las reglas ya terminadas (la que está en curso no cuenta, como Android; antes contaba la duración apuntada de todas). La usan el resumen de «Ciclo» (que ahora recibe los días), el calendario y el aviso. Las medias se redondean como Android (`roundToInt`) |

## Viajes

| Nodo | Android | iPhone | Estado |
|---|---|---|---|
| travel.trips | viaje con fechas, presupuesto por día, equipaje (lista con casillas), itinerario por día y hora | destino, ida, vuelta, presupuesto (por día), alojamiento, «qué llevar e itinerario» en texto | ✅ 🆕² equipaje con casillas en la ficha (añadir, marcar, quitar; lo que falta arriba y barra de progreso; «equipaje 2 de 5» en el subtítulo) e itinerario por día («Día 2 · 21 dic») y hora (lo que no tiene hora, al final del día), con añadir, editar y quitar paradas; hora como «9:30», «9.30» o «9h30». Aviso opcional antes de cada parada con hora (`extra.itinRemind`, apagado por defecto como en Android, que no avisa): 15 min a 2 h antes, solo las de las próximas 2 semanas y como mucho 6 por viaje. Se importan `PACK_ITEM` e `ITINERARY` de Android. Android no tiene plantillas de equipaje: tampoco aquí |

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

Los seis puntos de la primera vuelta están hechos en la segunda, y los cinco detalles que quedaron (relaciones y
calendario del ciclo, categoría/compra/garantía/plantillas del inventario, gas en kWh y mes de 365/12, gastado o tirado,
historial de las gestiones) en la tercera, junto con las antelaciones libres. Los cuatro que quedaron tras la tercera
(varios mantenimientos por objeto, previsión del ciclo con los días, pasos de días anteriores de las rutinas y «esperando
desde» automático) están hechos en la cuarta (🆕⁴). Quedan solo detalles menores, conocidos:

1. Ciclo: la importación de Android sigue creando un inicio de regla por cada racha de días seguidos con flujo, también
   si es solo manchado (Android no lo cuenta como regla); con la previsión nueva, una racha solo de manchado importada así
   cuenta como inicio. El calendario pinta como regla un día suelto de manchado (Android solo los que caen dentro de una
   regla).
2. Inventario: los mantenimientos que una importación anterior ya había llevado a «Última vez» se quedan allí (no se
   mueven solos a la lista del objeto para no duplicar ni borrar nada).

Nada de esto se ha probado en el iPhone real: falta comprobar que llegan los avisos de las tomas, de las rutinas (y su
insistencia), de «sin respuesta», del ciclo, de las citas médicas con su antelación (también las libres), de las citas
de las mascotas, de las paradas del itinerario, del fin de garantía y de los varios mantenimientos del inventario; el
calendario del ciclo con el dedo (celdas pequeñas), la tarjeta de mantenimientos y los días anteriores de las rutinas en
pantalla táctil, y el botón «Llamar» (enlace `tel:`) dentro de LiveContainer.
