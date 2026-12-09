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
| Aviso cuando faltan menos de 500 km (`checkKmDue` al actualizar los km) | Solo la insignia «pronto» en la ficha y en Mi garaje | 🟡 iOS no puede despertar la app al cambiar un dato; el aviso por fecha sí llega |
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

## Límites y lo que queda

- **Bluetooth del coche:** iOS no permite detectar la conexión o desconexión en segundo plano. Alternativas: automatización
  de Atajos con `allthis://aparcar` y trayectos de Movimiento (ya existentes).
- **Aviso por km del mantenimiento, enfriamiento y horas de silencio del aviso al salir de casa:** no se pueden
  aplicar sin que la app se despierte; quedan la insignia y el aviso por fecha.
- **20 geovallas como mucho** (iOS).
- **Fotos y dirección del aparcamiento, número de conectores y caché en disco de precios:** mejoras
  pendientes; lo que llega de Android se conserva.
- **Sin probar en el iPhone real:** todo lo de esta revisión (en especial el aviso del parquímetro con la app cerrada,
  «Desde casa» y el CSV detallado al compartir).
