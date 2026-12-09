# Revisión del Garaje, la Movilidad y los Lugares: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, lo que hace Android en el garaje y la movilidad
(`feature-mobility` —`GarageTab`, `CalculatorTab`, `StationsTab`, `ChargersTab`, `ParkingScreen`, `DrivesScreen`,
`CarBluetoothCard`, `MobilityViewModel`, `CarLogViewModel`—, `core-mobility` —`Calculators.kt` (`TripMath`), `Fuel.kt`,
`Charging.kt`, `Garage.kt` (`ItvRules`, `Maintenance`, `FuelEconomy`), `Places.kt`, `Geo.kt`—, `core-organize/Drives.kt`
(`Drives`, `ParkingMeter`, `KeyValues`), `Phase5Repositories` (`GarageRepository`, `MobilityRepository`) y
`core-location/PlacesScreen`) con el iPhone (`ios-shared/src/commonMain/kotlin/com/allthis/ios/`).

Lógica nueva en `data/GarageReview.kt` (`VehicleKind`, `ItvRules`, `CarMath`, `GarageMore`, `ParkingMeter`,
`DriveKm`, `GarageImportFix` y las funciones de `Store` del parquímetro, la ITV y los otros gastos); cambios en
`data/Mobility.kt`, `data/Garage.kt`, `data/Trips.kt`, `data/RecordSpecs.kt`, `data/Reminders.kt`, `data/Store.kt`
(`mergeIn`, `importAndroid`) y `data/AndroidImport.kt`. Pantallas: `ui/CarCalc.kt` (calculadora nueva), `ui/Parking.kt`
(aparcamiento), `ui/Garage.kt` (ficha, repostajes, costes), `ui/GarageCharts.kt` (trayectos), `ui/Mobility.kt`
(gasolineras y recarga) y `ui/Places.kt` (tipo de lugar). Pruebas en `GarajeRevisionTest.kt`: los mismos casos y
resultados que `MobilityTest` (core-mobility) y `DrivesParkingTest` (core-organize) de Android, la copia de Android y los
flujos de pantalla.

**Leyenda:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ➖ no aplica o límite de iOS.

**Cómo se guardan los datos nuevos.** Importes siempre en céntimos (`Long`). No se borra ni se renombra nada; un dato
que falta se lee como antes (vacío = lo de siempre, con prueba `fichaMantenimientosYOtrosGastos`):
- `AppData`: nada nuevo (ya existían `drivePriceMilli` y `mobilityFavs`, que ahora también llegan de Android).
- `Place.kind` (`HOME`, `WORK`, `SHOP`, `OTHER` o vacío), con valor por defecto.
- `Rec.extra` del vehículo: `kind` (tipo, para la ITV), `registered` (primera matriculación), `product` (carburante de
  la gasolinera), `cons` (L/100 km), `econs` (kWh/100 km), `tank` (L), `battery` (kWh). Los otros gastos y las ITV
  pasadas van en `Rec.entries` (fecha, céntimos, km y concepto).
- `Rec.extra` del repostaje: `charge = 1` si es una recarga (kWh) de un híbrido enchufable.
- `Rec.extra` del aparcamiento: `meterEnd` (fin del parquímetro en ms), `meterWarn` (minutos de aviso), `accuracy`.
- `Rec.extra` del trayecto: `odo0`/`odo1` (km del cuentakilómetros), `src`, `auto`, `motionStart`/`motionEnd` (ms).

## Vehículos: ficha

| Android | iPhone | Estado |
|---|---|---|
| Nombre, matrícula, marca y modelo, km, nota | `VehicleForm` | ✅ |
| Tipo (coche, moto, furgoneta, otro) | Chips «Tipo» (`VehicleKind`); coche por defecto sin guardar nada | 🆕 |
| Energía (gasolina, diésel, GLP, híbrido, eléctrico) | Chips «Combustible» | ✅ |
| Híbrido enchufable (PHEV) | «Híbrido enchufable» en los combustibles; de Android llega así (antes, «Híbrido») | 🆕 |
| Carburante de la gasolinera (95 E5, 98, diésel premium…) | Chips «Carburante de la gasolinera» según el combustible (`GarageMore.productsFor`) | 🆕 |
| Consumo L/100 km y kWh/100 km, depósito y batería | Campos según el combustible (los eléctricos no piden litros) | 🆕 |
| Primera matriculación | «Primera matriculación» (fecha) | 🆕 |
| Próxima ITV, vencimiento del seguro, aseguradora, póliza, importe | Igual | ✅ |
| Impuesto de circulación con fecha e importe | Igual (el iPhone ya lo tenía) | ✅ |
| Estimación de la ITV por antigüedad (`ItvRules`: 4 años y luego cada 2, anual con más de 10; furgonetas 2/1) | Texto con la fecha estimada y «Usar estimación» | 🆕 |
| «ITV pasada» (apunta la ITV y calcula la siguiente) | «ITV pasada hoy» (`Store.itvPassed`): apunta la ITV y pone la próxima si se conoce la matriculación; si no, no se inventa | 🆕 |
| Avisos de ITV, seguro e impuesto por etapas (6 meses, 1 mes, 1 semana, el día antes, el mismo día) | Tarjeta «Avisos…» de Mi garaje | ✅ |
| Archivar un vehículo (`archived`; Android los ordena al final y `refreshStages` no los avisa) | Botón «Archivar»/«Desarchivar» en la ficha (`GarageMore.KEY_ARCHIVED` en `extra`); sección «Archivados» aparte en Mi garaje, sin avisos de ITV, seguro, impuesto ni mantenimiento, fuera de la calculadora y del vehículo por defecto de los trayectos; la copia de Android los trae marcados con su historial (antes no se traían). Borrar sigue disponible | 🆕 (9-dic) |
| Garaje vacío con explicación («Tu garaje está vacío…») | Igual, encima del formulario del primer vehículo (antes solo salía el formulario) | 🆕 9-dic |

## Vehículos: mantenimiento

| Android | iPhone | Estado |
|---|---|---|
| Tipos con intervalos orientativos (aceite, filtros, frenos, neumáticos, distribución, batería…) | `GarageCalc.maintenanceTypes` + Filtro de aire, Filtro de habitáculo, Líquido de frenos, Anticongelante y Escobillas | 🆕 |
| Sin los del motor de combustión en un eléctrico | `GarageMore.maintenanceTypesFor` | 🆕 |
| Cada N meses o N km, próximo por fecha y por km | Igual, con insignia (vencido / pronto) | ✅ |
| «Hecho» con km, coste e historial | «Hecho hoy» con km y coste, a Finanzas sin duplicar | ✅ |
| Nombres internos («oil», «brake_fluid») | Se enseñan en español (`maintLabel`), también en la insignia del vehículo | 🆕 |
| Aviso cuando faltan menos de 500 km (`checkKmDue` al actualizar los km) | Insignia «pronto» y, desde el 9-dic, **fecha prevista por km**: con el ritmo de km al mes de los repostajes, trayectos y gastos con km, el mantenimiento por km pasa a ser una fecha («Al ritmo actual (1.160 km/mes) llegarás a los 60.000 km de Aceite hacia el…») que se avisa con las etapas de la ITV (`KmPace`) | 🟡 iOS no puede despertar la app al cambiar los km: el aviso es por la fecha prevista, no en el momento de pasar de los km |
| Editar un mantenimiento (`LogEditor`) | Lápiz «Editar …» en la tarjeta: nombre, última vez, km y cada cuántos meses o km (`Store.editMaintenance`). El historial de veces hechas se conserva (antes había que borrarlo y crearlo de nuevo, y se perdía); si el nombre no cambia se guarda la clave de siempre («oil» de Android sigue siéndolo) | 🆕 9-dic |
| «Qué se hizo» en un mantenimiento personalizado | Con «Otro», campo «¿Qué mantenimiento?» (p. ej. «Bujías»); antes todos se llamaban «Otro» | 🆕 9-dic |
| Nombre del mantenimiento en Finanzas y en el historial | «Aceite · Coche» (antes «oil · Coche» con los importados de Android); VoiceOver dice «Borrar Aceite» y «Editar Aceite» (antes «Borrar oil») | 🆕 9-dic (corrección) |
| Cancelar «Hecho» | «Cancelar» junto a «Guardar» (antes no se podía cerrar sin guardar) | 🆕 9-dic |

## Repostajes, consumo y gráficas

| Android | iPhone | Estado |
|---|---|---|
| Repostaje con litros, importe, km, lleno, gasolinera, a Finanzas sin duplicar | `RefuelPanel` | ✅ |
| Precio por litro o kWh (`unitPriceMilli`) e importe = cantidad × precio si no se escribe | Campo «Precio (€/L)» o «(€/kWh)»; sin importe escrito se calcula y se enseña («Importe: 62,36 € (litros × precio)»). Se guarda en `Rec.extra["priceMilli"]` (milésimas); la lista enseña «1,559 €/L» (el apuntado o importe ÷ cantidad, antes con solo dos decimales). La copia de Android lo trae (antes se perdía) y completa, sin tocar nada más, los repostajes importados antes (`RefuelImportFix`) | 🆕 9-dic |
| Números como los escribe la gente | `GarageNum`: «6.5» o «6,5» L/100 km son 6,5 (antes «6.5» se guardaba como 65 y «45.32» L como 4.532), «12.345» km son 12.345 y lo negativo no vale (antes un repostaje de −5 L estropeaba el consumo). Campos en rojo si no valen y «Añadir» desactivado | 🆕 9-dic (corrección) |
| VoiceOver en la lista de repostajes | Cada papelera dice el día («Borrar repostaje del 3 dic 2026») | 🆕 9-dic |
| Recarga (kWh) en eléctricos | Campo «kWh» y unidades en kWh | ✅ |
| Repostaje o recarga en un híbrido enchufable, con consumos separados | Chips «Repostaje (L) / Recarga (kWh)» (`charge = 1`); «Media» en L y «Recargas» en kWh (`fuelRefuels`, `chargeRefuels`) | 🆕 |
| Consumo real lleno a lleno (`FuelEconomy.compute`) | `GarageCalc.fuel`: mismos resultados (7,0 L/100 km y 11,2 céntimos/km en la prueba de Android) | ✅ |
| Gasto medio mensual de los últimos 12 meses | «Gasto medio mensual» (`monthlyAverageCents`) | 🆕 |
| Gráficas de consumo y de gasto por mes | `FuelCharts` (Canvas) | ✅ |
| Costes del año (combustible, mantenimiento, seguro, impuesto) y por km | `CostsPanel` | ✅ |
| Otros gastos (ITV, seguro, reparación, otro) en el registro del coche | «Añadir otro gasto» (reparación, ITV, peaje, lavado, multa, otro) con km y a Finanzas sin duplicar; cuentan en «Otros gastos» de los costes; se borran con confirmación (el movimiento de Finanzas se queda) | 🆕 |

## Gasolineras

| Android | iPhone | Estado |
|---|---|---|
| Precios oficiales del Ministerio (gratis, sin clave) | `Fuel.URL` / `URL_OLD` | ✅ |
| Productos: 95 E5/E10, 98 E5, diésel, diésel premium, GLP, GNC | Igual | ✅ |
| 95 premium, 98 E10, diésel renovable, gasóleo B, GNL, hidrógeno | Añadidos a `FuelProduct` | 🆕 |
| Cerca de mí, municipio, código postal, marca; radio 5–50 km | Igual | ✅ |
| Orden por precio, distancia y «Equilibrado» (precio + ir y volver a 7 L/100) | `Fuel.Sort.BALANCED` | 🆕 |
| Solo abiertas ahora (según el horario) | «Más filtros» → «Solo abiertas ahora» (si el horario no se entiende, se muestra, como Android) | 🆕 |
| Filtro por marca | «Más filtros» → «Marca» (las más frecuentes cerca) | 🆕 |
| Buscar desde casa | «Desde casa» (lugar de tipo Casa o llamado «Casa»), sin pedir la ubicación | 🆕 |
| Niveles verde/amarillo/rojo por tercios, resumen más barata/media/más cara | Igual | ✅ |
| Mapa con pines y «Cómo llegar» | MapKit | ✅ |
| Favoritas arriba y «Solo mis favoritas» | Igual. VoiceOver: la estrella es un botón y dice de qué gasolinera es («Añadir a favoritos: Repsol»; antes todas sonaban igual) | ✅ / 🆕 9-dic la accesibilidad |
| Caché en disco de los precios | Como `MobilityRepository.fuel`: la respuesta del Ministerio se guarda en `Library/Caches/mobility/minetur.json` de la app con su hora (`FuelCache`). Con menos de 30 min se usa sin descargar, también tras cerrar la app; sin conexión se enseña la última descarga con el aviso «Sin conexión: precios descargados el … Pueden haber cambiado» y «Reintentar». Solo es el listado público: no lleva datos del usuario. iOS puede vaciar Caches si falta espacio (se vuelve a descargar) | 🆕 9-dic |
| Historial de precios de las favoritas | — | ➖ Android lo guarda pero no lo enseña en ninguna pantalla |

## Recarga eléctrica

| Android | iPhone | Estado |
|---|---|---|
| Puntos de OpenStreetMap (Overpass, gratis) con reintentos | `Chargers.load` | ✅ |
| Conectores CCS, CHAdeMO, Tipo 2, Tesla, Tipo 1, Schuko | Igual | ✅ |
| Tesla (CCS), CCS Combo 1, CEE azul y rojo 16/32 A, Tipo 3C | Añadidos (antes esos puntos salían sin conectores) | 🆕 |
| Filtros: conector, potencia mínima, gratis, acceso restringido, orden por precio | `ChargeFilters` (ya revisado) | ✅ |
| Buscar desde casa | «Desde casa» | 🆕 |
| Favoritos | Igual. VoiceOver: estrella con el nombre del punto y papel de botón | ✅ / 🆕 9-dic la accesibilidad |
| Puntos privados ocultos por defecto | Se ven hasta activar «Ocultar acceso restringido» | 🟡 a propósito: no se cambia el filtro guardado de quien ya lo usa |
| Número de conectores de cada tipo | «CCS ×2 150 kW · Tipo 2 ×4 22 kW» en la lista de puntos (`Charger.counts` y `connectorText`, como `Connector.count` de Android: solo si OpenStreetMap da un número) | 🆕 9-dic |

## Calculadora de trayecto y de carga

Antes el iPhone solo tenía el coste del viaje (y buscaba el último precio con un tipo de registro que no existe).
Ahora `ui/CarCalc.kt` (`Screen.TripCalc`) tiene lo de `CalculatorTab`:

| Android | iPhone | Estado |
|---|---|---|
| Coste del viaje (km, consumo, precio), ida y vuelta, por persona, peajes | Igual (mismas etiquetas que antes: la prueba antigua sigue igual) | ✅ |
| Precargar con los datos de un vehículo | Chips «Con los datos de»: consumo (o el real), depósito, batería y precio | 🆕 |
| Precio de la gasolinera más barata cerca o del último repostaje | Del listado ya descargado; si no, del último repostaje de ese vehículo (dice de dónde sale) | 🆕 |
| Coste por cada 100 km | «Por cada 100 km» | 🆕 |
| Llenar el depósito (capacidad y nivel) | `CarMath.fillCostCents` | 🆕 |
| ¿Compensa ir a una más barata? (`detourSavingCents`) | Mismo cálculo (2,65 € en la prueba de Android) | 🆕 |
| Recarga: kWh con pérdidas, coste y tiempo (más lenta por encima del 80 % en carga rápida) | `CarMath.charge` (39,6 kWh, 19,40 €, 24 min; lenta 429 min) | 🆕 |

## Aparcamiento

| Android | iPhone | Estado |
|---|---|---|
| Guardar dónde aparcas (botón) | «Aparcar aquí» (solo cuando se pulsa; los anteriores pasan a recogidos) | ✅ |
| Guardar solo al desconectar el Bluetooth del coche | Enlace `allthis://aparcar` para una automatización de Atajos (CarPlay o Bluetooth) | ➖ iOS no deja a ninguna app detectarlo en segundo plano |
| Mapa con el coche y «Cómo volver» | `ParkingMap` + tarjeta «Tu coche está en» con «Cómo volver» a pie | ✅ |
| Hora, «hace…», nota (planta y plaza), precisión | Tarjeta del aparcamiento actual | 🆕 |
| «Ya he recogido el coche» | Botón en la tarjeta (`pickUpParking`); no se borra. 9-dic: «Deshacer» justo después, por si se pulsó sin querer (`undoPickUpParking`: vuelve con su parquímetro y su aviso; si ya se borró, no se recrea). Android no lo tiene | 🆕 / 🆕 9-dic deshacer |
| Parquímetro: 30/60/90/120/180 min u otro, aviso 5/10/15 min antes, tiempo que queda | `ParkingMeter` (los mismos cálculos y mensajes que Android), aviso del iPhone aunque la app esté cerrada | 🆕 |
| Quitar el parquímetro | «Quitar el parquímetro» (quita el aviso) | 🆕 |
| Dirección del sitio (geocodificación inversa) | Como `fillAddress` de Android: al ver el aparcamiento actual con posición y sin dirección, se busca una vez con `CLGeocoder` de Apple («Calle Mayor 3, Vitoria-Gasteiz», como `Addresses.lookup`) y se guarda en `Rec.extra["address"]`; la tarjeta la enseña en grande y el título debajo. No toca título ni nota. La de Android también se guarda ahí al importar. Sin red no se inventa nada. En el ordenador, un doble determinista | 🆕 9-dic |
| Foto del sitio («Hacer foto», «Foto de la galería», «Quitar foto») | «Añadir foto del sitio», «Cambiar foto» y «Quitar foto» en la tarjeta del coche: se elige con el selector de fotos de iOS (`Device.photoWithoutLocation`, el mismo de las cuentas atrás y el perfil; se vuelve a codificar sin ubicación ni datos de la cámara), se guarda en `photos/parking-…` (`Rec.extra["photo"]`) y entra en la copia del iPhone; al restaurar sin el archivo, el aparcamiento se trae sin foto (`ParidadNueveDicTest`) | 🆕 9-dic / 🟡 la app no tiene cámara propia (el selector de iOS no la ofrece): la foto se hace con la Cámara y se elige. Las fotos de Android siguen sin venir en su copia |

## Trayectos

| Android | iPhone | Estado |
|---|---|---|
| Trayecto a mano: salida, llegada, km, laboral o personal, vehículo, nota | `RecordSpecs` («drive») | ✅ |
| Km del cuentakilómetros (iniciales y finales, con su validación) | Campos «Km iniciales/finales» (`DriveKm.parseMeters`, `checkOdometer`, como `Drives.parseKm`); cuentan si no se escriben los km | 🆕 |
| Inicio y fin automáticos por Bluetooth | Trayectos detectados con Movimiento (Core Motion) al abrir la pantalla | ➖ límite de iOS (ya documentado) |
| Resumen del mes: laborales, personales, por vehículo, coste por km | `GarageTripsScreen` | ✅ |
| Minutos al volante | «Al volante: …» del mes (`Trips.monthMinutes`) | 🆕 |
| CSV del mes | «Exportar CSV» (el formato del iPhone no cambia) y «CSV detallado» con las columnas de Android (salida, llegada con «(+1)», duración, cálculo, km del cuentakilómetros, detección), CRLF | 🆕 |
| Precio por km | «Coste por km»; el de Android llega si aquí no hay uno | 🆕 |

## Lugares y geovallas

| Android | iPhone | Estado |
|---|---|---|
| Lugares con nombre, radio, avisos al llegar y al salir, recordatorio | `ui/Places.kt`, geovallas con `UNLocationNotificationTrigger` | ✅ |
| Tipo de lugar (casa, trabajo, tienda, otro) | Chips «Tipo»; llega de Android | 🆕 |
| Aviso al salir de casa con la lista de la compra | «Al salir, recordar la lista de la compra» | ✅ |
| No repetir el aviso de salir de casa en 3 h y no avisar de 23 a 7 (`LeaveHomeRule`) | — | ➖ el aviso lo lanza iOS sin abrir la app: no se puede aplicar esa regla |
| Geovallas solo cuando hacen falta (`FencePlanner`) | Solo los lugares activos con algún aviso | ✅ |
| Sin límite de lugares | Como mucho 20 geovallas a la vez | ➖ límite de iOS |
| Mapa, crear y mover un lugar con el mapa | MapKit (ya hecho) | ✅ |

## Copia de Android (`AndroidImport`)

Antes se perdían o llegaban mal: el tipo, el carburante, los consumos, el depósito, la batería y la matriculación del
vehículo; las ITV, seguros, reparaciones y otros gastos (solo iban a la nota); las recargas de los enchufables (se
mezclaban con los repostajes); los mantenimientos (uno por registro, con el nombre «oil» y sin intervalos); el
aparcamiento (la nota iba a «Planta y plaza» y el texto `addr=…;acc=…` a la nota; sin parquímetro); los trayectos (**los
km eran la hora de llegada**, millones de km, sin horas, cuentakilómetros ni vehículo); el precio por km; el tipo de
lugar y las gasolineras y recargas favoritas. Ahora todo llega a su sitio (prueba
`importaGarajeAparcamientoTrayectosLugaresYFavoritas`).

**Lo ya importado mal se arregla sin borrar nada** (`GarageImportFix`): al volver a importar la copia, un trayecto de
Android con más de 2.000 km por la hora de llegada o un aparcamiento con la nota cambiada de sitio se sustituyen por su
versión buena; si ya estaba recogido, sigue recogido. Lo que la persona corrigió a mano y lo creado en el iPhone no se
toca (prueba `arreglaLoQueLaImportacionAnteriorTrajoMalSinBorrarNada`). Importar dos veces no duplica nada y no pisa el
precio por km del iPhone (prueba `importarDosVecesNoDuplicaYRespetaLoDelIPhone`). Los mantenimientos importados antes con
otro id se conservan (no se borran); el nuevo se añade una vez.

## 🆕 9-dic: errores corregidos y pulido (segunda vuelta)

Lógica en `data/GarageFixes.kt` (`GarageNum`, `RefuelPrice`, `Store.editMaintenance`, `Store.undoPickUpParking`,
`RefuelImportFix`); pantallas `ui/Garage.kt`, `ui/Parking.kt` y `ui/Mobility.kt`. Pruebas en `MejorasGarajeTest.kt`, cada una
falla con el código anterior:

- **Errores:** números con punto decimal leídos como miles («6.5» → 65) y cantidades negativas aceptadas
  (`numerosDelGarajeComoLosEscribeLaGente`, `laFichaGuardaElConsumoConPuntoDecimal`, `repostajeConPrecioEnPantalla`); nombre
  interno de Android («oil») en Finanzas, en el historial y en VoiceOver (`mantenimientoDeAndroidEnEspanolEnFinanzasYVoiceOver`);
  precio por litro de la copia de Android que se perdía (`elPrecioPorLitroDeAndroidLlegaYSeCompletaSinBorrar`).
- **De Android que faltaba:** precio por litro con importe automático (`precioPorLitroCalculaElImporte`), editar un
  mantenimiento sin perder el historial (`editarUnMantenimientoConservaSuHistorial`), nombre del mantenimiento «Otro»
  (`mantenimientoOtroConSuNombre`) y el garaje vacío explicado (`garajeVacioExplicaParaQueSirve`).
- **Pulido:** «Deshacer» tras «Ya he recogido el coche» (`deshacerRecogerElCocheDevuelveElParquimetro`), «Cancelar» en «Hecho
  hoy», papeleras de repostajes con el día y estrellas de favoritos con el nombre y papel de botón para VoiceOver
  (`estrellasDeFavoritosDicenDeQuePuntoSonYQueSonBotones`).
- **Datos:** solo una clave nueva con valor ausente por defecto (`Rec.extra["priceMilli"]` del repostaje); entra sola en la
  copia del iPhone (va en el registro). Nada se borra ni cambia de nombre.
- **No hecho a propósito:** confirmar antes de «Quitar foto» del aparcamiento (Android tampoco lo pregunta y cambiaría una
  prueba de otra área); deshacer un «Hecho hoy» del mantenimiento (habría que recordar la fecha y los km anteriores, que no
  se guardan: se puede corregir con «Editar»).

## 🆕 Funciones nuevas (9-dic)

Lógica en `data/GarageKmPace.kt` (`KmPace`), `data/FuelTicket.kt` (`FuelTicket`, `ParsedFuelTicket`), `data/Fines.kt` (`Fines`,
`FineParser`, `Store.payFine`) y `data/GarageFixes.kt` (`MaintInput`); pantallas en `ui/Garage.kt` y `ui/GarageCapture.kt`
(`RefuelCapture`, `FinesPanel`, `PendingFinesCard`). Pruebas en `FuncionesGarajeTest.kt` (15, lógica y recorridos con la regla de
Compose). Lo nativo es lo que ya había: Vision (`Ocr`) para leer el texto, el escáner y el selector de fotos (`Device`) y los
avisos locales (`Notifier`); nada nuevo de iOS, sin permisos nuevos y sin red.

### Mantenimiento por km con fecha prevista

| Qué | Cómo | Estado |
|---|---|---|
| Ritmo de km al mes por vehículo | `KmPace.pace`: lecturas del cuentakilómetros del último año (repostajes con km, trayectos con km iniciales y finales, otros gastos y mantenimientos hechos con km). Primera y última lectura; hace falta que estén separadas al menos 60 días y que la última sea de los últimos 90 | 🆕 |
| Saltos del cuentakilómetros | Una lectura que supone más de 1.000 km al día (cifra de más) no cuenta. Una lectura que baja solo cuenta como cuadro cambiado si la siguiente la confirma; una sola lectura baja (cifra de menos) se ignora (`unSaltoDelCuentakilometrosNoEstropeaElRitmo`, `unaLecturaConUnaCifraDeMenosNoDisparaElRitmo`) | 🆕 |
| Fecha prevista | `KmPace.projectedDate`: última lectura + km que faltan ÷ km al día. En la tarjeta: «Al ritmo actual (1.160 km/mes) llegarás a los 60.000 km de Aceite hacia el 21 nov 2027» (`mant-prevision-…`). Si ese día ya pasó: «… ya habrás pasado los 56.000 km de Aceite (hacia el 21 oct 2026): mira el cuentakilómetros», sin avisos (como una ITV vencida) | 🆕 |
| Fecha o km, la que llegue antes | `GarageCalc.dueDates` usa la más cercana; si es la de los km, se llama «Aceite (previsto por km)» | 🆕 |
| Aviso | Con las mismas etapas que la ITV (6 meses, 1 mes, 1 semana, el día antes, el mismo día) y la misma clave del mantenimiento, por el bucle de siempre de `GarageCalc.reminders` (`ritmoConstanteDaLaFechaPrevistaYAvisa`). La tarjeta solo dice «Te aviso con las etapas de la ITV» si se va a programar; si no, dice por qué: archivado, avisos apagados en Ajustes o ninguna etapa marcada (`KmPace.reminderNote`) | 🆕 |
| Pocos datos o viejos | Sin previsión ni aviso por km: solo la insignia (`sinDatosOConDatosViejosNoHayPrevision`) | 🆕 |

### Repostaje desde la foto del tique y del cuentakilómetros

| Qué | Cómo | Estado |
|---|---|---|
| «Leer tique» en el formulario del repostaje | Cámara (escáner de iOS), Foto o Archivo (PDF o imagen), con `CaptureButtons`; el texto lo lee Vision en el iPhone. La foto **no se guarda**: se borra la copia temporal, también la que hace iOS al elegir en Archivos (y las de los demás archivos si se eligen varios) | 🆕 |
| Litros, €/L, importe, producto, gasolinera y día | `FuelTicket.parse`: «LITROS», «42,15 L», «€/L», «PRECIO/L», «TOTAL» (no la base ni el IVA), «IMPORTE»; Gasóleo A, Gasóleo premium, Sin plomo 95/98, GLP; marcas (Repsol, Cepsa/Moeve, BP, Ballenoil, Plenoil, Galp, Shell…) o la línea «E.S.»; NIF. Probado con tiques de Repsol, Cepsa, BP, Ballenoil y Plenoil (`tiquesDeGasolineras`) | 🆕 |
| Comprobación | Litros × precio = total (±2 céntimos): «coincide» o «Ojo: … no coincide con el total del tique: revísalo». Con dos de los tres datos se calcula el tercero y se dice | 🆕 |
| «Leer cuentakilómetros» | `FuelTicket.odometer`: se quitan horas, temperaturas y parciales con decimales; solo vale una lectura mayor que la última conocida y con menos de 2.000 km de diferencia (`cuentakilometrosSoloSiSuperaLaUltimaLecturaYSubeMenosDe2000`). Sin lectura anterior se propone avisando de que no se ha podido comprobar | 🆕 |
| Revisar antes de guardar y a Finanzas | Lo leído rellena el formulario; se guarda con «Añadir», por el camino de siempre (`saveRefuel`, un solo movimiento). El producto va en `Rec.extra["productName"]` y se ve en la lista (`repostajeDesdeLaFotoDelTiqueYDelCuentakilometros`) | 🆕 |
| Eléctricos y recargas | No se ofrece (los tiques de recarga no tienen un formato común) | ➖ |

### Multas de tráfico

| Qué | Cómo | Estado |
|---|---|---|
| Multa ligada al vehículo | Pestaña «Multas» de la ficha (registro `fine` de `RecordSpecs`, en el nodo de vehículos): concepto, fecha de notificación, importe, expediente, organismo, matrícula y estado (Pendiente, Pagada, Recurrida). Aviso si la matrícula no es la del vehículo | 🆕 |
| Leerla de la notificación | Foto, escaneo o PDF → Vision → `FineParser` («Fecha de notificación», «Fecha de la denuncia», «Importe», «reducción 50 %», «Expediente», «Boletín», matrícula 1234BCD o M-1234-AB, Jefatura, Ayuntamiento, Servei Català de Trànsit…). Se revisa antes de guardar; la notificación queda en Documentos, categoría «Coche», enlazada a la multa (`multaDesdeLaNotificacionHastaPagarla`) | 🆕 |
| Plazo del 50 % y de alegaciones | `Fines.deadline`: 20 días naturales desde el día siguiente a la notificación; si el último es sábado, domingo o festivo nacional (con Viernes Santo), pasa al siguiente hábil. «Quedan 12 días (hasta el 21 dic 2026) · pagas 100,00 € en vez de 200,00 €» (`plazoDelCincuentaPorCientoYDeAlegaciones`) | 🆕 / 🟡 orientativo: no conoce los festivos de cada comunidad ni de cada municipio; la pantalla pide comprobarlo en la notificación o en miDGT |
| Avisos | 3 días antes y el último día, mientras esté pendiente (`Fines.reminders`, en `MoreReminders`) | 🆕 |
| «Pagada» | Propone el 50 % dentro del plazo y el importe completo fuera; apunta el pago en la multa, lo suma a los gastos del vehículo («Multa: …») y lo pasa a Finanzas sin duplicar, con la clave de la multa (`fine:<id>`) (`pagarUnaMultaVaAFinanzasUnaVez`, `dosMultasIgualesPagadasElMismoDiaVanLasDosAFinanzas`) | 🆕 |
| En Mi garaje | Tarjeta «Multas pendientes» con el plazo y «Ver multas de …» (abre la pestaña) | 🆕 |
| Conexión con la DGT o pago en línea | — | ➖ no hay servicio gratuito y sin cuenta; no se simula |

### Fallos pendientes de la revisión anterior (arreglados, cada uno con su prueba)

- **Editar un mantenimiento con un dato ilegible borraba el dato:** «45000a» en «Km la última vez» o «12 meses» en «Cada (meses)»
  se guardaban como vacío. Ahora «Guardar cambios» (y «Añadir») se desactiva y se dice qué corregir (`MaintInput`;
  `editarMantenimientoConDatoIlegibleNoBorraNada`).
- **Reimportar la copia de Android que solo completa precios decía «nada nuevo»:** ahora cuenta los registros traídos antes que se
  completan o arreglan («No había elementos nuevos, pero 1 registro traído antes se ha completado…») (`reimportarQueSoloCompletaPreciosLoDice`).
- (Compras) **Dos compras del mismo producto el mismo día:** ver docs/IOS_SHOPPING_REVIEW.md.

### Revisión de las funciones nuevas (9-dic): fallos encontrados y arreglados

Pruebas en `RevisionFuncionesGarajeTest.kt` (9); cada una falla con el código de antes y pasa con el arreglo.

- **Tique: un importe al final de una línea se tomaba como litros** si la línea siguiente empezaba por «LITROS» («TOTAL 49,47» +
  «LITROS 30,00» daba 49,47 L y 1,000 €/L). Ahora el número y la unidad tienen que estar en la misma línea
  (`tiqueConUnImporteAlFinalDeLineaYLosLitrosEnLaSiguiente`).
- **Una lectura del cuentakilómetros con una cifra de menos disparaba el ritmo** (se tomaba como cuadro cambiado y adelantaba la
  fecha prevista y los avisos). Ahora una bajada solo cuenta como cuadro cambiado si la confirma la lectura siguiente
  (`unaLecturaConUnaCifraDeMenosNoDisparaElRitmo`).
- **Fecha prevista ya pasada: «es hoy» cada día.** `projectedDate` devolvía «hoy» y el aviso del mismo día se programaba de nuevo cada
  día durante semanas. Ahora se deja la fecha pasada, como una ITV vencida, y la tarjeta dice «ya habrás pasado…: mira el
  cuentakilómetros» (`unaFechaPrevistaYaPasadaNoAvisaCadaDia`).
- **Dos multas iguales pagadas el mismo día: un solo pago en Finanzas** (misma clave `vcost:…`). Ahora la clave es la de la multa
  (`dosMultasIgualesPagadasElMismoDiaVanLasDosAFinanzas`).
- **Editar el último repostaje: la foto del tablero se rechazaba** porque los km del vehículo ya eran los del propio repostaje.
  Ahora, si coinciden, tampoco cuentan (`alEditarElUltimoRepostajeSePuedeCorregirLaLecturaDesdeLaFoto`). Queda: los km del
  vehículo no bajan solos al corregir un repostaje (se cambian en la ficha).
- **«200 EUROS» en mayúsculas no se leía** en la notificación. Ahora sí (`importesEnterosEnMayusculasEnLaNotificacion`).
- **«Guardar cambios» de la multa deshacía un pago hecho con el formulario abierto** (volvía a «Pendiente» y pagarla otra vez
  duplicaba el gasto). Ahora se guarda sobre la multa tal como está (`Store.saveFineForm`;
  `guardarLaEdicionNoDeshaceElPagoHechoConElFormularioAbierto`).
- **La tarjeta del mantenimiento prometía un aviso que no iba a llegar** (vehículo archivado, avisos apagados o sin etapas). Ahora
  dice por qué no avisa (`laTarjetaDelMantenimientoSoloPrometeElAvisoSiSeVaAProgramar`).
- **La copia del tique elegido en Archivos se quedaba en el iPhone** (iOS entrega una copia con `asCopy`). Ahora se borra, y también
  las de los demás archivos si se eligen varios (`laCopiaDelArchivoElegidoSeBorraAlLeerElTique`). Pendiente en otra zona:
  `importAndRead` (tique a gasto, multas) guarda el archivo en Documentos pero tampoco borra la copia temporal de Archivos.

**Datos:** nada nuevo en `AppData`. Claves nuevas en `Rec.extra`: `productName` (repostaje); en la multa (`kind = "fine"`):
`vehicle`, `authority`, `plate`, `infraction`, `doc`, `paidOn`, `paidCents`. Todo va en los registros, así que entra solo en la copia
del iPhone; la copia de Android no tiene multas (no cambia `AndroidImport`).

**Sin probar en el iPhone real:** la lectura con Vision de tiques y notificaciones reales (la calidad del OCR del tablero, con
reflejos, es la parte más incierta) y los avisos de la fecha prevista y de las multas.

## Límites y lo que queda

- **Bluetooth del coche:** iOS no permite detectar la conexión o desconexión en segundo plano. Alternativas: automatización
  de Atajos con `allthis://aparcar` y trayectos de Movimiento (ya existentes).
- **Aviso por km del mantenimiento, enfriamiento y horas de silencio del aviso al salir de casa:** no se pueden
  aplicar sin que la app se despierte. Para el mantenimiento por km, desde el 9-dic hay fecha prevista con el ritmo de km
  (ver «Funciones nuevas»); el aviso en el momento exacto de pasar de los km sigue sin ser posible.
- **20 geovallas como mucho** (iOS).
- **Fotos y dirección del aparcamiento, número de conectores y caché en disco de precios:** mejoras
  pendientes; lo que llega de Android se conserva.
- **Sin probar en el iPhone real:** todo lo de esta revisión (en especial el aviso del parquímetro con la app cerrada,
  «Desde casa» y el CSV detallado al compartir).
