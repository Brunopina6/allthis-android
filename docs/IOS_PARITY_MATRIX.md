# Paridad Android → iPhone

Actualizada el 8-dic-2026 en la rama `ios`.

Las pruebas son de `:ios-shared:desktopTest`: 482 en verde en esta rama (con los ajustes de Android, 8-dic). Pulsan las pantallas reales con dobles de lo nativo.

«Compila iOS» quiere decir que compila con `compileKotlinIosArm64` y `compileKotlinIosSimulatorArm64`, y en GitHub Actions con la IPA y el simulador. **Nada de esta tabla se ha probado todavía en el iPhone real** salvo lo que ya estaba en la 0.5.

**Estados:**
- **Hecho:** las funciones de Android están y tienen pruebas.
- **Parcial:** falta algo y se dice qué.
- **Límite iOS:** iOS no lo permite; se ofrece una alternativa.
- **Planeado:** tampoco está en Android (nodo planeado).

## Agenda

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| agenda.calendar | Mes, semana, día y agenda; importar y exportar ICS; calendarios del sistema | Hecho, salvo la sincronización (8-dic: botón «Hoy», vista Día por horas con «Sin hora» y la hora actual, agenda de 90 días con «Mañana», «En 3 días»…, y puntos del mes con el color de cada cuenta atrás); las repeticiones van más allá de Android (RRULE completa, EXDATE y RDATE) | `ui/Calendar.kt`, `data/Ics.kt`, `data/RRule.kt` (RRULE: FREQ, INTERVAL, COUNT, UNTIL, BYDAY con posición, BYMONTHDAY, BYMONTH, BYSETPOS, WKST; expansión por rango con límite), `data/AppleCalendar.kt` (EventKit: leer y añadir, con permiso); `AgendaTest`, `AgendaFlowTest`, `RRuleTest`, `CapturaTest`, `CapturaFlowTest` | Probar el permiso de calendario dentro de LiveContainer y la pantalla de repetición en el iPhone real. BYWEEKNO y BYYEARDAY no se calculan (solo se ve el primer día; la regla se conserva al exportar); BYHOUR/BYMINUTE dan una ocurrencia al día. Las series se calculan en hora local: una serie de otra zona horaria (TZID) se pasa a la hora local de su primer día. «Añadir al Calendario de Apple» sigue añadiendo solo el primer día |
| agenda.countdown | Cápsulas, varios avisos, recurrencia y ciclos; pestañas Mis eventos/Próximos/Completados; categoría, foto, avisos activos, aviso a hora fija y «Alarma sonora»; detalle con días/horas/min, fase e historial de ciclos | Hecho, con un límite de iOS (revisado función a función el 8-dic): pestañas, categoría, foto sin ubicación, «Avisos activos», hora fija por aviso, detalle con fase y porcentaje, historial de ciclos y «Desactivar repetición». La «Alarma sonora» llega como aviso urgente de iOS (no suena en silencio ni a pantalla completa) | `ui/Countdowns.kt`, `ui/CountdownEdit.kt`, `data/Agenda.kt` (`Alerts`, `Countdowns`); 29-feb, día 31, cambio de hora; `AgendaRevisionTest`; detalle en docs/IOS_AGENDA_REVIEW.md | Probar en el iPhone real el aviso urgente con una concentración activa. Alarmas de verdad: AlarmKit (iOS 26+, solo Swift) cuando haya app propia fuera de LiveContainer |
| agenda.reminders | Tareas, posponer, insistir, horas de descanso; tarea o recordatorio, aviso por ubicación, «Dejar de insistir» | Hecho. Los avisos son notificaciones normales, no alarmas (8-dic: recordatorios con campana, aviso al llegar o salir de un lugar guardado y pausa de la insistencia en el editor) | `ui/Tasks.kt`, `ReminderPlan`; botones «Posponer 10 min», «Posponer 1 h» y «Hecho» en el aviso (`NotificationActions`, categoría en `NotifierIos.kt`); `ResumenAvisosTest`, `AgendaRevisionTest` | Probar los botones del aviso en el iPhone real, también con la app cerrada. El botón «Dejar de insistir» del propio aviso no está (se pausa en el editor) |
| agenda.routines, errands, lasttime, goals | Pasos, días y hora de las rutinas, estados, prioridad, plazos y «sin respuesta», rachas, «última vez» con «toca pronto» | Hecho, con registros (revisado campo a campo el 8-dic): rutinas con días, hora y aviso, «Hoy no toca» y racha; gestiones con prioridad, «Presentada»/«Cancelada» y aviso de «sin respuesta»; «última vez» con los cuatro estados de Android, «Hace 3 semanas», media y aviso de lo atrasado hoy; mejor racha y objetivos acotados | `RecordSpecs`, `data/RecordLogic.kt`; `RecordsTest`, `RegistrosRevisionTest`; detalle en docs/IOS_RECORDS_REVIEW.md | — (8-dic, segunda vuelta: pasos sueltos con casillas, insistencia del aviso de la rutina y periodos en días, semanas, meses o años; `RegistrosListasTest`. Tercera vuelta: historial de las gestiones con fecha, con «Creada» y los cambios de estado automáticos, importado de Android; `RegistrosTerceraTest`. Cuarta vuelta: días anteriores de las rutinas con sus pasos (también los días a medias importados de Android) y «Presentada o esperando desde» que se rellena sola al pasar a esperar; `RegistrosCuartaTest`) |
| agenda.daily | Resumen de mañana y noche, apartados | Hecho: resumen de la mañana y de la noche a la hora elegida, apartados que se activan y desactivan (también documentos que caducan) y «Mi día» en el Asistente. Nunca incluye datos de salud | `data/Summary.kt` (`DailySummary`, `DocExpiry`), `ui/Summary.kt`, `Daily`, `DaySummary`; `ResumenAvisosTest` | Probar en el iPhone real que llegan los dos avisos |

## Mi mente

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| mind.notes | Notas, fijadas y favoritas; color, carpeta, etiquetas, filtros y búsqueda sin tildes | Hecho (8-dic: las favoritas no estaban; ahora sí, con color, carpeta, etiquetas, filtros Todas/Favoritas/carpetas y búsqueda sin tildes; las notas traídas antes de Android recuperan su carpeta y etiquetas) | `ui/Notes.kt`, `data/AgendaReview.kt` (`NotesLogic`); `IosFlowTest`, `AgendaRevisionTest` | — |
| mind.inbox | Bandeja, dictado, recibir lo compartido, convertir | Hecho | `ui/Inbox.kt`, `data/IncomingLinks.kt` (`allthis://capturar?texto=`); `CapturaTest`, `CapturaFlowTest` | Sin probar en el iPhone: que LiveContainer reenvíe el enlace `allthis://` |
| mind.journal | Entradas por día, línea temporal, «hace 1, 2 y 5 años», etiquetas | Hecho (8-dic: etiquetas en el editor y en la línea temporal, importadas de Android) | `ui/Journal.kt`; `AgendaFlowTest`, `AgendaRevisionTest` | — |
| mind.recorder | Notas de voz, renombrar, compartir, transcripción | Hecho (0.5) | `MediaTest` | — |
| mind.screenshots | OCR de capturas, convertir en tarea, nota, enlace, gasto o documento | Hecho (Límite iOS: sin vigilar el carrete) | `ui/Screenshots.kt`, `data/Screenshots.kt`: una o varias capturas de Fotos (sin ubicación), OCR con Vision, propuesta con reglas locales y guardado solo al confirmar; la imagen va a Documentos si se elige; `CapturasBloqueoTest` | iOS no deja detectar capturas nuevas en segundo plano: se eligen a mano (la pantalla lo dice). Sin probar en el iPhone: selector de varias fotos y OCR reales |

## Archivos

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| files.documents | Importar, categorías, caducidades, OCR, bóveda cifrada | Hecho | `ui/Documents.kt`, `data/Vault.kt` (AES-256-GCM, clave en el Llavero); `DocsVaultTest`, `GarajeViajesTest` (sacar de la bóveda a Documentos, con confirmación y comprobando la huella antes de borrar) | Probar el Llavero dentro de LiveContainer |
| files.scanner | Escáner de documentos | Hecho con VisionKit | `MediaTest` | — |
| Búsqueda universal | Sin tildes, meses, fechas, aproximada, OCR | Hecho, excluye la bóveda | `ui/Search.kt`; `DocsVaultTest` | — |

## Finanzas y Trabajo

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| finance.main | Movimientos, presupuestos, tickets, suscripciones, préstamos, estadísticas | Hecho. Revisado función a función el 8-dic (docs/IOS_FINANCE_REVIEW.md): devoluciones, estados (pendiente, por revisar), duplicados, anulados y transferencias aparte («No cuentan»), categorías propias y aprender la regla del comercio; totales, categorías, comercios, resumen «X % más/menos» y previsión anual como `FinanceStats`; presupuesto global y umbrales propios; suscripciones con coste anual, pagado desde el alta, prueba gratis, categoría y aviso 2 días antes; préstamos con amortizaciones (plazo o cuota), cambios de tipo, comisiones, capital del banco y simulación como `LoanMath`; cesta más económica; la copia de Android ya no pierde nada de esto | `data/Finance.kt`, `data/FinanceReview.kt`, `data/Receipts.kt` (tique por OCR de Vision), `data/SubDetect.kt` (sugerir suscripciones), `ui/Receipt.kt`, `ui/SubSuggestions.kt`; `FinanzasTest`, `FinanzasFlowTest`, `FinanzasTrabajoRevisionTest`, `FinanzasTrabajoFlowTest`, `CapturaTest`, `CapturaFlowTest` | Probar el OCR con tiques reales en el iPhone. Quedan: transferencias a mano, estado «En pausa», gráfico diario |
| finance.bank | Gastos desde los avisos del banco | **Límite iOS**: no se pueden leer avisos de otras apps | Alternativas: CSV del banco (hecho) y entrada rápida | Hecho: `allthis://gasto?importe=…&comercio=…` (se confirma antes de guardar) para la automatización «Transacción» de Wallet en Atajos. Sin probar en el iPhone |
| finance.lent | Me deben y debo, repartos con el mínimo de pagos | Hecho | `ui/FinanceMore.kt` (`SplitScreen`) | — |
| work.main | Calendario laboral, extras, nóminas con OCR, ausencias | Hecho. Revisado el 8-dic (docs/IOS_FINANCE_REVIEW.md): turnos tipo (y ponerlos de lunes a viernes), horas extra con tipo, cobro o descanso, liquidadas y precio propio (resumen del mes y del año como `WorkMath.overtime`), ausencias con motivo, justificante y protegidas con Face ID, días de ausencia por motivo, pagas extra y próximas, desglose de la nómina con aviso si no cuadra y totales del año | `data/Work.kt`, `data/WorkReview.kt`, `data/Payslips.kt`, `ui/Work.kt`, `ui/Payslip.kt` (nómina con OCR); `TrabajoGarajeHogarTest`, `FinanzasTrabajoRevisionTest`, `FinanzasTrabajoFlowTest`, `CapturaTest`, `CapturaFlowTest` | Horas nocturnas automáticas (tampoco en Android); complementos en el OCR del iPhone; enlazar a mano un justificante |
| work.clock | Fichaje, pausas, correcciones, semana, CSV | Hecho (0.5) | `ToolsTest` | — |

## Garaje y movilidad

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| garage.vehicles | Ficha, ITV, seguro, avisos por etapas, mantenimiento, consumo | Hecho | `data/Garage.kt`, `ui/Garage.kt`, `ui/GarageCharts.kt` (gráficas de L/100 km y gasto mensual con Canvas); `GarajeViajesTest` | — |
| garage.fuel, garage.charge, garage.calculator | Precios oficiales, OSM, trayecto, mapa de gasolineras | Hecho (0.5). Hecho: mapa propio con MapKit en gasolineras («Lista / Mapa»: pines con precio y color por tercios, tarjeta del pin con «Cómo llegar» que abre Mapas). Hecho: mapa en recarga eléctrica («Lista / Mapa»: pines con la potencia máxima, morado si es rápido, tarjeta con operador, conectores, precio y «Cómo llegar»); buscar gasolineras y recargas alrededor de un punto elegido manteniendo pulsado el mapa (con el círculo del radio de búsqueda) en vez de «cerca de mí». Hecho: filtros de la recarga como en Android (conector según los datos, potencia mínima, solo gratis, ocultar acceso restringido), guardados entre sesiones y aplicados igual a la lista y al mapa; favoritos de recarga y de gasolineras (estrella en cada fila, sección «Favoritos»/«Favoritas» arriba con distancia y, en gasolineras, el precio del producto; quitar filtros no los toca) | `data/MapPins.kt`, `data/ChargeFilters.kt` (`ChargerFilter`, `ChargeFilters`, `MobilityFav`, `MobilityFavs`), `ui/Maps.kt`, `ui/Mobility.kt`, `MapIos.kt` (MKMapView en `UIKitView`, `UILongPressGestureRecognizer`); `MobilityTest`, `MapasTest`, `MapaElegirTest`, `RecargaFiltrosTest` | Probar el mapa, la pulsación larga, los filtros y las estrellas en el iPhone real; Hecho el 8-dic: «Solo mis favoritas» en gasolineras (se recuerda) y, en la recarga, radio guardado (2–25 km), orden por precio por kWh y precio «0,490 €/kWh» como en Android (`RecargaFiltrosTest`) |
| garage.parking | Guardar al desconectar el Bluetooth del coche | **Límite iOS**: ninguna app puede detectar en segundo plano que se desconecta el Bluetooth del coche | «Aparcar aquí» y «Cómo volver» (hecho). Hecho: mapa propio (MapKit) con el aparcamiento sin recoger y tarjeta con «Cómo volver»; `MapasTest`. Hecho: enlace `allthis://aparcar` para la automatización de Atajos «al desconectar CarPlay o Bluetooth» (guarda solo si hay ubicación, enseña la confirmación con «Deshacer»); `GarajeViajesTest` | Probar la automatización en el iPhone real (y dentro de LiveContainer) |
| garage.trips | Inicio y fin por Bluetooth, trayectos a mano, resumen, CSV | Parcial: trayectos a mano con salida y llegada; trayectos detectados con Movimiento (Core Motion, últimos 7 días) al abrir la pantalla, con «Guardar» y «No era yo»; resumen del mes (laborales y personales, coste por km, por vehículo) y CSV hechos | `data/Trips.kt`, `data/MotionTrips.kt`, `ui/GarageCharts.kt`, `ui/MotionTripsCard.kt`; `GarajeViajesTest`, `MotionTripsTest` | **Límite iOS**: no hay inicio y fin automáticos por Bluetooth ni en segundo plano; alternativa con Movimiento (sin distancia: los km se ponen a mano). Sin probar en el iPhone real |

## Hogar, compras, familia, salud y viajes

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| shopping.list | Lista inteligente, aviso al salir de casa | Hecho | `ui/HomeShop.kt`; `FinanzasFlowTest`; aviso por lugar (0.5) | — |
| shopping.orders, shopping.prices | Devoluciones, garantías, gasto a Finanzas, deseos y precios | Hecho | `TrabajoGarajeHogarTest` | — |
| home.* (inventario, dónde está, prestados, suministros, despensa, recetas, plantas) | Ver nodo | Hecho, con registros más la lógica propia (qué cocinar, previsión). Revisado el 8-dic: despensa «pronto» a 3 días y aviso hoy si caduca hoy; riego y mantenimiento atrasados o nunca hechos avisan hoy; prestados con «hace N días» | `RecordsTest`, `TrabajoGarajeHogarTest`, `RegistrosRevisionTest` | Hecho el 8-dic (segunda vuelta): marca, modelo, serie y tienda como campos; «contador cambiado» explícito en la previsión. Hecho el 8-dic (tercera vuelta): inventario con categoría, compra y garantía en meses (aviso 30 días antes) y plantillas de mantenimiento en meses; gas en kWh y mes de 365/12 días; despensa «gastado» o «tirado» (`RegistrosTerceraTest`). Hecho el 8-dic (cuarta vuelta): varios mantenimientos por objeto con plantilla, «cada» en días o meses, última vez, aviso e «Hecho hoy», migrando al leer el mantenimiento único sin borrar nada, e importados todos de Android con sus días hechos (`RegistrosCuartaTest`). Queda: NFC (planeado en Android) |
| family.people, gifts, pets, contacts | Cumpleaños, regalos, vacunas con aviso | Hecho, con registros. Revisado el 8-dic: el aviso de cumpleaños y aniversarios no llegaba (iba a la fecha de nacimiento) y ahora va a la próxima vez con «(cumple N)», 29-feb → 28-feb; «Llamar» en contactos | `RecordsTest`, `RegistrosRevisionTest` | Hecho el 8-dic: mascotas con varias citas y aviso. Queda revisar pantalla a pantalla con el Redmi |
| health.main, emergency, cycle | Tomas, citas, ficha, ciclo | Hecho, con registros. Revisado el 8-dic: horas de las tomas con aviso en cada toma (2 días, máx. 8 por medicamento) y «próxima toma»; ficha en el orden de Android con «Otros datos» y «Llamar»; ciclo con 28 días hasta 2 ciclos, retraso, día del ciclo, días fértiles estimados y aviso opcional y discreto. **Ficha, ciclo, medicación y citas fuera del buscador, del Asistente y de «Mi día» (comprobado con prueba)** | `RecordSpecs`, `data/RecordLogic.kt`; `RegistrosRevisionTest` | Hecho el 8-dic: citas con hora y aviso con antelación (genérico con Salud protegida); ciclo por días con sangrado, síntomas y ánimo (fuera del buscador). Hecho el 8-dic (tercera vuelta): calendario del mes en el ciclo con regla anotada y prevista, días fértiles estimados y relaciones y protección por día (fuera del buscador y de los resúmenes); antelación libre de los avisos de las citas («45 min», «3 días»…) (`RegistrosTerceraTest`). Hecho el 8-dic (cuarta vuelta): la previsión del ciclo usa también los días con sangrado de «Días», como `CycleMath.periods` (`RegistrosCuartaTest`). Queda: la importación cuenta como regla una racha solo de manchado |
| travel.trips | Equipaje, itinerario, presupuesto | Hecho, con registros: fechas, presupuesto por día y aviso; equipaje con casillas e itinerario por día y hora (8-dic), con aviso opcional antes de cada parada | `RecordsTest`, `RegistrosListasTest`, `AndroidImportTest` | — |
| family.shared | Sincronización entre móviles | Planeado | — | — |

## Herramientas

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| tools.qr, tools.qrgen | Leer, generar, historial | Hecho (0.5) | `QrTest`, `QrScreensTest` | — |
| tools.pdf | Unir, sacar, comprimir, firma visual, quitar ubicación | Hecho | `MediaTest`, `PdfSignTest` | — |
| tools.translate | Sin conexión, detecta el idioma, texto de una foto | Hecho con la traducción de Apple (iOS 18 o posterior) | `TranslateTest` | — |
| tools.calc, tools.timers | Calculadoras, unidades, monedas; varios temporizadores | Hecho (0.5) | `ToolsTest` | — |
| tools.cyberlab | Red, inventario, puertos autorizados, hash, TLS, contraseñas, URL y QR | Hecho dentro de lo que permite iOS | `CyberLabTest`, `ToolsParityTest`; puertos de un solo equipo con IP privada | Sin captura de tráfico ni barridos (iOS y norma) |
| tools.iptv | M3U, foto con OCR, diagnóstico, credenciales ocultas | Hecho | `OnlineTest`, `DocsVaultTest` | — |
| tools.device | ADB, mando, apps, captura, consola, optimización reversible | Hecho: modo clásico (puerto 5555) y «Depuración inalámbrica» de Android 11+ (emparejamiento con código SPAKE2 y conexión TLS 1.3 tras STLS) | `adb/*` (`Spake2.kt`, `AdbPairing.kt`, `AdbTls.kt`), `AdbTlsIos.kt` (Network.framework y relevo local para STARTTLS), `DeviceToolsTest` y `AdbPairingTest` contra servidores simulados; SPAKE2 con vectores de una referencia validada con BoringSSL e interoperabilidad comprobada con `adb pair` real (IOS_TECH_DECISIONS.md) | Probar con la Ugoos (clásico) y con un TV Android 11+ (emparejar y conectar): identidad del Llavero, exportador de `sec_protocol_metadata_create_secret` y relevo local sin probar en el iPhone |
| tools.finder | GitHub, versiones, descargas verificadas, avisos de versión | Hecho | `FinderDownloads`; `ToolsParityTest` | Las descargas no siguen con la app cerrada |
| tools.cleandroid → CleanThis | Limpieza | **Límite iOS**: solo los archivos de AllThis | `CleanThis`; papelera propia, nada protegido se puede seleccionar | — |
| tools.nfc | Etiquetas NFC | Planeado. Core NFC necesita un permiso que la firma gratuita y LiveContainer probablemente no dan | — | Alternativa: QR |

## Automatizaciones, correo, IA y sistema

| Nodo | Funciones de Android | iPhone | Cómo / prueba | Siguiente |
|---|---|---|---|---|
| auto.places | Domicilio, aviso al salir con compra, recordatorios por lugar | Hecho (0.5). Hecho: mapa propio (MapKit) con los lugares y el círculo de su radio; tarjeta con «Cómo llegar». Hecho: crear un lugar manteniendo pulsado el mapa (en la lista o con «Elegir el sitio en el mapa») y moverlo desde el mapa del editor, viendo el círculo del radio | `PlacesLockTest`, `MapasTest`, `MapaElegirTest` | Probar el mapa y la pulsación larga en el iPhone real |
| auto.notifications, auto.rules | Historial de avisos, reglas | Planeado (también en Android) | — | — |
| mail.* | Gmail, Outlook, iCloud, clasificar, limpiar | Planeado (también en Android) | — | Necesita el cliente OAuth de iOS (Google) |
| ai.assistant | Organizar, preguntar, resumen del día, modelos descargables | Hecho, sin probar en el iPhone real: motor local con MLX Swift (mlx-swift-lm 3.33.0) y Qwen3 0,6B 4 bits de mlx-community (346,9 MB, Apache 2.0), además de reglas, búsqueda, «Mi día» y servidor propio opcional (Ollama) | `LocalLlm.kt` (descarga con SHA-256 fijado por archivo, progreso en MB, % y velocidad, reintento por archivo, borrar), `LlmPrompts.kt` (prompts, recorte, lectura estricta como `AiText` de Android), puente `LocalLlmBridge` rellenado por `LocalLlmMlx.swift`; `LocalAiTest` con motor falso. La salida solo se muestra y se guarda tras confirmar; se libera al salir o con aviso de memoria | Probar en el 13 Pro Max (LiveContainer): carga de MLX y su metallib, velocidad y memoria. Android ofrece también Gemma 4 E2B: en iPhone solo el ligero |
| Copia y Google Drive | Copia cifrada, Drive | Copia local, traer de Android y Drive hecho pero inactivo | `AndroidImportTest`, `DriveTest` | ID de cliente OAuth de iOS (lo crea la propietaria) |
| Bloqueo | Face ID, bloqueo de app, proteger módulos | Hecho (0.5) más la bóveda y el bloqueo por nodo | `PlacesLockTest`, `DocsVaultTest`, `CapturasBloqueoTest`. Ajustes › Seguridad › Proteger secciones (`lockedNodes`): piden Face ID al abrirse; hasta entonces no salen en el buscador, el Inicio, el asistente ni el resumen, y sus avisos no enseñan el texto; se vuelven a bloquear al pasar a segundo plano | Sin probar en el iPhone real (Face ID por sección) |
| Accesos rápidos y widget | Accesos del icono (Añadir, Buscar, Leer QR, Traducir) y widget de escritorio (próxima cuenta atrás y lo de hoy) | Accesos: hecho el 8-dic, en el icono al mantenerlo pulsado (`UIApplicationShortcutItems` dinámicos, `QuickActions.swift`) y como enlaces `allthis://nuevo`, `buscar`, `qr`, `traducir` y `abrir?seccion=<id>` para un atajo en la pantalla de inicio. **Límite (LiveContainer)**: el widget necesita una extensión WidgetKit y LiveContainer no ejecuta extensiones de las apps que lleva dentro (y su icono es el de LiveContainer, así que tampoco salen los accesos del icono; los enlaces sí, con `livecontainer://open-url`) | `data/IncomingLinks.kt` (`Incoming.Open`), `IosAvailability.screenFor`, `ui/Inbox.kt` (Atajos › «Accesos rápidos»); `AccesosRapidosTest` | Probar el icono con una instalación normal; widget WidgetKit solo si algún día se instala fuera de LiveContainer |

## Ajustes (revisión campo a campo, 8-dic)

Fuentes de Android: `feature-settings` (pantallas y `SettingsViewModel`), `core-data/prefs/PreferencesRepository.kt` (`UserPrefs`), `SecurityPrefsRepository.kt`, `core-backup/AutoBackup.kt`, `core-cloud/CloudBackup.kt`, `core-ai/AiPrefs.kt`, `core-bank/BankNotificationSettings.kt` y `MobilityPrefs.kt`. En el iPhone: `ui/Settings.kt`, `ui/SettingsMore.kt`, `data/Prefs.kt` y los campos nuevos de `AppData` (todos con valor por defecto). Pruebas: `AjustesTest` (18) y `AndroidImportTest.traeLosAjustesDeAndroidSinPisarLosDelIPhone`. **Nada de esto se ha probado en el iPhone real.**

Android no tiene ajustes de formato de fecha o moneda, inicio de semana, sección de inicio, tamaño de texto, confirmaciones ni idioma de la IA: no se han inventado en el iPhone. El tamaño de texto lo pone iOS (Ajustes › Pantalla y brillo › Tamaño del texto).

| Ajuste de Android | iPhone | Cómo / motivo |
|---|---|---|
| Nombre para el saludo (`userName`) | Hecho | Ajustes › Tu perfil; «Buenos días, Ana» en el Inicio (`AppData.userName`) |
| Foto de perfil (`avatarPath`) | Hecho | Se elige en Fotos y se guarda sin ubicación en `profile/`; en el Inicio sustituye al botón de Ajustes. Al cambiarla o quitarla se borra la copia anterior (la de Fotos no se toca) |
| Tema (`appTheme`) | Hecho (ya estaba) | Los 7 temas aprobados; no se añade ninguno |
| Tono de cada tema (`themeTints`) | Hecho | Mismos tonos y formato que Android (`ThemeTints`) |
| Animaciones, burbujas, háptica (`animations`, `bubbles`, `haptics`) | Hecho | Se pasan a `VisualPrefs` del sistema de diseño; sin animaciones, el cambio de pantalla tampoco se desliza |
| Mostrar segundos en las cuentas atrás (`showSeconds`) | Hecho | La cápsula enseña «3 d 04:05:06» y se refresca cada segundo |
| Duración de «Posponer» (`snoozeMinutes`) | Hecho | 5, 10, 15, 30 o 60 min en la tarea y en el botón del aviso (la categoría de iOS se vuelve a registrar al cambiarla) |
| Ocultar contenido en pantalla bloqueada (`hideSensitiveOnLockScreen`) | Lo hace iOS | iOS lo decide para todas las apps en Ajustes › Notificaciones › Mostrar previsualizaciones («Si está desbloqueado» de fábrica); Ajustes lo explica. Las secciones protegidas nunca enseñan el texto |
| Horas de descanso (`quiet*`) | Hecho (ya estaba) | — |
| Resumen diario mañana/noche (`summary*`) | Hecho (ya estaba) | En su pantalla (Mi día) |
| Aviso del ciclo (`cycleReminder*`) | Hecho (ya estaba) | En Salud › Ciclo |
| Personalizar inicio: tarjetas ordenables y ocultables (`homeOrder`, `hiddenSections`) | Hecho | Tarjetas del Inicio del iPhone (cápsula, próximos eventos, resumen, hoy, notas, mis espacios); las de Android se traducen al importar |
| Orden de los accesos y chincheta (`tileOrder`, `pinnedNodes`) | Hecho | Chincheta en cada apartado de un área (los que ya están en el iPhone); orden con flechas |
| Modo sencillo (`simpleMode`, `simpleNodes`) | Hecho | Mismos básicos por defecto que Android |
| Módulos (`disabledModules`) | Hecho | Mismo catálogo; apagar uno lo oculta del Inicio y de su área, sin borrar nada. El buscador sigue encontrando sus datos |
| Historial de QR leídos (`qrHistory`) | Hecho | — |
| Datos de ejemplo (`isDemo`) | Hecho | «Añadir ejemplos» y «Eliminar ejemplos» (notas, tareas, cuentas atrás, movimientos y compra marcados con `isDemo`); eliminar solo quita esos |
| Diagnóstico | Hecho (parcial) | Recuentos y próximos avisos por tipo y hora, sin textos. No hay registro técnico como el de Android |
| Centro de permisos | Parcial | iOS no deja consultar todos los permisos sin pedirlos; se explica cuándo se pide cada uno y hay un botón a Ajustes del iPhone (con LiveContainer, abre los de LiveContainer) |
| Lugares y domicilio | Hecho (ya estaba) | Acceso desde Ajustes |
| Bloqueo con huella (`appLock`) | Hecho (ya estaba) | Face ID o código |
| Volver a bloquear tras (`lockAfterSeconds`) | Hecho | Al salir, 1, 5 o 15 min; alargarlo pide Face ID. La bóveda y las secciones protegidas se cierran siempre al salir |
| Proteger módulos con huella (`protectedModules`) | Hecho (ya estaba) | Por sección (`lockedNodes`) |
| Ocultar en recientes y bloquear capturas (`secureWindow`) | Parcial / **Límite iOS** | «Ocultar en el selector de apps» tapa la app con un desenfoque al dejar de estar activa. iOS no deja impedir capturas ni grabaciones de pantalla |
| Copia automática (diaria/semanal, solo Wi-Fi, carpeta, copias que se conservan) | **Límite iOS** | iOS no deja escribir a diario en una carpeta elegida con la app cerrada. Alternativa: «Exportar copia» a Archivos o iCloud Drive y la copia de Google Drive |
| Contraseña de recuperación (copias cifradas) | Parcial | «Exportar copia» del iPhone es un JSON sin cifrar (guárdalo en un sitio seguro); la de Drive y la bóveda van cifradas con contraseña |
| Google Drive: copias que se conservan | Pendiente | Drive está inactivo hasta tener el ID de cliente OAuth de iOS |
| IA: consentimiento, modelo, descargar solo con Wi-Fi | Parcial | Se confirma antes de descargar y se avisa del tamaño; para no gastar datos, iOS tiene Ajustes › AllThis (o LiveContainer) › Datos móviles |
| Detección de gastos por avisos del banco | **Límite iOS** | Ninguna app puede leer las notificaciones de otras (ver Finanzas) |
| Gasolineras: carburante y radio (`MobilityPrefs`) | Hecho (8-dic) | La recarga guarda radio y filtros; las gasolineras recuerdan el carburante y el radio (`AppData.fuelProduct`, `fuelRadiusKm`; `RecargaFiltrosTest.gasolinerasRecuerdanCarburanteYRadio`) |
| Primer arranque (`onboardingDone`), `themeMode`, `homePreview`, `homePalette` | No aplica | Restos de versiones anteriores de Android, sustituidos por los temas |

**Copia de Android:** si la copia `.allthis` trae `prefs.json`, se aplican nombre, tema y tono, apariencia, posponer, tarjetas, módulos, chinchetas, orden, modo sencillo, historial de QR y horas de descanso, solo si en el iPhone siguen como vienen de fábrica. No se activan solos los que necesitan permiso de avisos (resumen, ciclo) ni los de seguridad (Android tampoco los guarda en la copia).
