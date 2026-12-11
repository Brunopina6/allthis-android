# Revisión de Finanzas y Trabajo: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, lo que hace Android en Finanzas y Trabajo
(`feature-finance`, `core-finance` —`Analytics.kt`, `LoanMath.kt`, `Receipts.kt`, `Work.kt`, `Money.kt`, `Categories.kt`,
`Currency.kt`—, `core-bank` —`BankNotifications.kt`, `BankNotificationService.kt`—, `feature-work` y las tablas `fin_*` y
`work_*` de `core-data`/`core-database`) con el iPhone (`ios-shared/src/commonMain/kotlin/com/allthis/ios/`).

Lógica nueva en `data/FinanceReview.kt` (finanzas) y `data/WorkReview.kt` (trabajo); cambios en `data/Finance.kt`,
`data/Work.kt`, `data/Models.kt`, `data/RecordSpecs.kt`, `data/Receipts.kt`, `data/CaptureStore.kt`, `data/StoreMore.kt`,
`data/Store.kt` (`mergeIn`), `data/NodeLock.kt` y `data/AndroidImport.kt`; pantallas en `ui/Screens.kt` (Finanzas),
`ui/FinanceMore.kt` (estadísticas, suscripción y préstamo), `ui/Receipt.kt` (cesta) y `ui/Work.kt`. Pruebas en
`FinanzasTrabajoRevisionTest.kt` (los mismos casos y resultados que `CalculationsTest` y `OcrParsersTest` de
`core-finance`, más la copia de Android) y `FinanzasTrabajoFlowTest.kt` (pulsando en la pantalla).

**Leyenda:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ➖ no aplica o límite de iOS.

**Cómo se guardan los datos nuevos.** Importes siempre en céntimos (`Long`). Nada cambia de clave ni de significado y los
datos antiguos se leen igual (vacío = lo de siempre):
- `Movement`: `kind` («refund», «transfer»), `status` («pending», «review», «cancelled», «duplicate»), `currency`, `card`.
- `AppData`: `heldMovements` (lo que llega de Android y no cuenta), `userCategories`, `shiftTypes`.
- `Job.extraPayMonths`; `WorkShift`: `typeId`, `overtime`, `comp` («time» = descanso), `settled`, `rateCents`, `reason`,
  `proof`, `docId`, `sensitive`.
- `Rec.extra`: presupuestos `thresholds`; suscripciones `trial`, `since`, `category`, `remind`; préstamos `rateType`;
  nóminas `base`, `complements`, `overtime` (además de `gross`, `irpf`, `ss`, `deductions`, `company`, `extraPay`, `doc`,
  que ya existían). Los eventos del préstamo van en `Rec.entries` con su tipo en la nota.

## Finanzas: movimientos

| Android | iPhone | Estado |
|---|---|---|
| Gasto e ingreso con importe, categoría, nota y fecha | `FinanceScreen` | ✅ |
| Tipo **Devolución** (resta del gasto, no es ingreso) | Chip «Devolución», `Store.addRefund`, `kind = refund` | 🆕 |
| Tipo **Transferencia** entre cuentas propias (no cuenta) | Llega de Android a «No cuentan». Además, chip «Transferencia» en el formulario (Android también la deja elegir a mano en el editor, `TxType.TRANSFER`, categoría «Transferencias propias»): `Store.addTransfer` la guarda en «No cuentan», sin categoría que elegir y con la nota para «de qué cuenta a cuál»; no suma en gastos, ingresos, presupuestos ni gráficos (`ParidadNueveDicTest`) | 🆕 9-dic (antes 🟡: la revisión decía que Android solo la creaba desde los avisos del banco, pero su editor la ofrece) |
| Estados Confirmado / Pendiente / Por revisar | `status`; etiqueta en la fila y en la edición; filtro «Por revisar (N)»; guardar a mano confirma | 🆕 |
| Anulado y Posible duplicado (no cuentan) | `heldMovements`, tarjeta «No cuentan» con «Es distinto: que cuente» (`keepAsDistinct`) y «Borrar» con confirmación | 🆕 |
| Comercio, moneda y últimos 4 de la tarjeta | Se importan y se ven en la fila («Tarjeta ···1234», moneda si no es EUR) | 🆕 (no se editan a mano) |
| Editar un movimiento | Tocar la fila | ✅ |
| Categorías de serie | `Categories.expense` / `income` (nombres del iPhone) | ✅ |
| Categoría nueva («Nueva» en el selector) | «+ Nueva categoría» en el formulario, `userCategories` (no duplica sin distinguir mayúsculas; una de gasto y otra de ingreso pueden llamarse igual y, desde el 9-dic, las dos se conservan al restaurar una copia del iPhone o importar de Android: se juntan por nombre y tipo, `CategoriasPropiasCopiaTest`) | 🆕 |
| Aprender la categoría del comercio al cambiarla (`Classifier.learn`) | Al editar con comercio, `learnCategory` crea la regla | 🆕 |
| Reglas por comercio | `merchantRules` (ya existía) | ✅ |
| Filtros de la lista | «Todos / Gastos / Ingresos / Por revisar» | 🆕 |
| Totales del mes sin transferencias, anulados ni duplicados y con devoluciones restadas | `FinMath.totals` en la cabecera (balance) | 🆕 (antes se sumaba todo) |

## Finanzas: estadísticas y gráficos

| Android (`FinanceStats`) | iPhone | Estado |
|---|---|---|
| `totals` (gasto, devoluciones, neto, ingresos, ahorro) | `FinMath.totals`, `PeriodTotals` | 🆕 mismos resultados (prueba portada) |
| `byCategory` (sin devoluciones, transferencias…) | `FinMath.byCategory` y `FinStats.byCategory` corregido | 🆕 |
| `byMerchant` (8 comercios, clave de 4 palabras) | `FinMath.byMerchant`, `Merchant.statsKey`; tarjeta «Dónde más gastas» | 🆕 |
| `monthly` | `FinStats.monthly` (barras del año) y `FinMath.monthly` | ✅ (ahora con gasto neto) |
| `summary` («18 % menos en gasolineras…») | `FinMath.summary`, tarjeta «Cómo vas» | 🆕 (prueba portada) |
| `annualForecast` (media de 90 días, mínimo 30) | `FinMath.annualForecast`, marcada como ESTIMACIÓN | 🆕 |
| `daily` (gasto por día del mes) | `FinMath.daily` (mismos criterios: solo gastos que cuentan, sin restar devoluciones) y tarjeta «Gasto por día» en Estadísticas (vista por mes) con el día de más gasto. Android tiene el cálculo pero no lo dibuja | 🆕 9-dic |
| Donut por categoría y barras | `Donut`, `Bars` | ✅ |

## Finanzas: presupuestos

| Android (`Budgets`) | iPhone | Estado |
|---|---|---|
| Presupuesto por categoría con límite mensual | Registro «budget» | ✅ |
| Presupuesto global (sin categoría) | Categoría «Todo el gasto» (`Budgets.ALL`) | 🆕 |
| Umbrales propios (50, 75, 90, 100 por defecto en Android) | Campo «Avisar al (%)» (`thresholds`); sin rellenar, 50, 80 y 100 como siempre en el iPhone; los de Android llegan con la copia | 🆕 |
| Gasto con devoluciones restadas y sin transferencias, anulados ni duplicados | `Budgets.states` | 🆕 (prueba portada: 180 €, 72 %, nivel 50) |
| Aviso de cada umbral una vez al mes (`BudgetNotifier`) | `Budgets.newAlerts` + avisos locales | ✅ |
| Presupuestos inactivos | No se importan (como antes) | ➖ |

## Finanzas: suscripciones

| Android (`SubscriptionMath`) | iPhone | Estado |
|---|---|---|
| Precio, periodo (semana, mes, trimestre, año), próximo cobro | Registro «subscription» | ✅ |
| Historial de precios (`fin_subscription_prices`) | `Subs.PRICE` en `entries` | ✅ |
| Equivalente mensual | `Subs.monthly` | ✅ |
| Equivalente anual (semana × 52, no × 4,33 × 12) | `SubMath.yearly` | 🆕 (prueba portada: 155,88 €) |
| Pagado desde el alta con el precio de cada cobro | `SubMath.accumulated`, campo «Alta (desde)» | 🆕 (pruebas portadas: 56 € y 48 €) |
| Prueba gratis (`trialEnds`) | Campo «Fin de la prueba gratis»; insignia y aviso del fin de la prueba | 🆕 |
| Categoría del cobro | Campo «Categoría del cobro» (por defecto «Suscripciones»), usada al apuntar el cobro | 🆕 |
| Avisar antes (`remindDaysBefore`) | «El día del cobro / 2 días antes / Sin aviso»; aviso del próximo cobro real (antes, de la fecha guardada) | 🆕 (iOS solo admite esas tres; otro número de días llega como «2 días antes») |
| Estados En pausa y Cancelada | Cancelada = «Dada de baja» (antes no se importaban); «Poner en pausa»/«Reanudar» en la ficha (`SubMath.PAUSED` en `extra`): en pausa no suma al gasto mensual ni anual, no avisa ni deja apuntar el cobro (Android solo cuenta ACTIVE y TRIAL); la copia de Android conserva la pausa como estado, ya no como nota | 🆕 (pausa propia, 9-dic) |
| Sugerir suscripciones por cargos que se repiten (`RecurringDetector`) | `SubDetect` (ya existía) | ✅ |
| Apuntar el cobro en Finanzas | `registerSubCharge` | ✅ |

## Finanzas: préstamos e hipotecas

| Android (`LoanMath`) | iPhone | Estado |
|---|---|---|
| Cuota (sistema francés) e intereses con redondeo a la mitad par | `LoanCalc.payment`, `LoanCalc.interest` | ✅ (prueba portada: 711,32 €, primer interés 375 €) |
| Cuadro con amortizaciones que **reducen plazo** | `LoanMath.schedule` (mismo algoritmo que Android) | ✅ |
| Amortizaciones que **reducen cuota** | Tipo «Amortizar (cuota)» | 🆕 |
| Cambio de tipo (variable o mixto) desde una fecha | Tipo «Cambio de tipo» con el nuevo % | 🆕 (antes solo iba en la nota) |
| Comisiones | Tipo «Comisión»; suman al total pagado | 🆕 |
| Capital pendiente que comunica el banco (manda sobre la estimación) | Tipo «Capital del banco» | 🆕 |
| Simular una amortización (intereses y cuotas que se ahorran, cuota nueva) | Línea «Simulación» al escribir importe y día (no guarda nada) | 🆕 (pruebas portadas) |
| Progreso, cuotas pagadas N de M, fecha de fin, pendiente hasta hoy incluido | Tarjeta del cuadro | 🆕 |
| Tipo de interés Fijo / Variable / Mixto | Campo «Tipo de interés» (`rateType`) | 🆕 |
| Comisión de apertura | Se importa a la nota | ✅ comprobado el 9-dic: Android solo la guarda (`openingFeeCents` en `fin_loans`); no la usa en el cuadro, el coste total ni la pantalla. No se ha cambiado nada |
| Préstamos cerrados | Se importan como «Cancelado» (antes se perdían) | 🆕 |

## Finanzas: tiques y precios

| Android (`ReceiptParser`, `PriceComparator`) | iPhone | Estado |
|---|---|---|
| Leer el tique (OCR) y revisar comercio, fecha, total y líneas | `ui/Receipt.kt` con Vision | ✅ |
| Precio por kg/l, clave del producto | `PriceMath` | ✅ |
| Último precio por tienda con su fecha | `PriceHistory.latestByStore` | ✅ |
| Cesta más económica (solo productos con precio en todas las tiendas, mínimo 3) | `PriceHistory.cheapestBasket`, en «Precios de tus tiques» | 🆕 (prueba portada) |
| Tiques y líneas de la copia de Android (`fin_receipts`, `fin_receipt_items`) | Pasan al historial de precios enlazados a su movimiento | 🆕 (antes se perdían) |

## Finanzas: banco, divisas y exportación

| Android | iPhone | Estado |
|---|---|---|
| Leer los avisos de las apps del banco (`BankNotificationService`, `NotificationListenerService`) | — | ➖ **Límite de iOS**: ninguna app puede leer las notificaciones de otras. Alternativas ya hechas: extracto CSV del banco y `allthis://gasto?importe=…&comercio=…` para la automatización «Transacción» de Wallet en Atajos |
| Elegir qué apps de banco se leen, deduplicar avisos repetidos | — | ➖ (depende de lo anterior); los posibles duplicados que vienen de Android se revisan en «No cuentan» |
| Importar extracto CSV | `CsvImportScreen` | ✅ |
| Tipos de cambio del BCE | Herramienta de divisas (`data/Tools.kt`) | ✅ |
| Movimientos en otra moneda | Se importa y se muestra la moneda; el importe no se convierte | ✅ comprobado el 9-dic: Android solo guarda la moneda y la enseña (`Money.format(…, currency)`); no convierte ni separa los totales. Lo único más es comparar la moneda al juntar avisos del banco repetidos, que en el iPhone no existe (➖ arriba). No se ha cambiado nada |
| Gastos compartidos y dinero prestado | `SplitScreen`, registros «debt» | ✅ |

## Trabajo

| Android (`WorkMath`, `feature-work`) | iPhone | Estado |
|---|---|---|
| Varios empleos, horas a la semana, tarifas (normal, extra, nocturna, festiva) | `Job`, `JobForm` | ✅ |
| Meses de las pagas extra y «próximas pagas extra» | Campo «Meses de las pagas extra», línea en «Horas extra y ausencias» (`WorkMore.nextExtraPays`) | 🆕 (prueba portada) |
| Turnos tipo (nombre, entrada, salida, pausa, color) | Tarjeta «Turnos tipo» (`shiftTypes`); elegirlo al apuntar el día | 🆕 |
| Poner un turno a varios días | «Poner «X» de lunes a viernes de esta semana» (`applyShiftType`, cambia el día en vez de duplicar) | 🆕 |
| Calendario laboral: trabajo, libre, vacaciones, festivo, festivo trabajado, ausencia | `MonthGrid`, `WorkCalc.kinds` (festivo trabajado = trabajo con tarifa festiva) | ✅ |
| Turnos de noche que pasan de día | `WorkCalc.minutes` | ✅ |
| Horas extra con tipo (ordinaria, nocturna, festiva) | Marca «Son horas extra» y tipo de hora | 🆕 (antes solo como tarifa «Extra») |
| Compensación: se cobran o con descanso | «Se cobran / Se compensan con descanso»; las de descanso no suman al importe | 🆕 |
| Liquidadas (cobradas o descanso disfrutado) | «Ya cobradas / Descanso ya disfrutado» | 🆕 |
| Precio propio de un apunte (`rateCentsOverride`) | «Precio por hora solo de este apunte» | 🆕 |
| Resumen de horas extra: total, por tipo, importe estimado, pendiente de cobro y de descanso | `WorkMore.overtime`, tarjeta «Horas extra y ausencias» (mes y año) | 🆕 (pruebas portadas: 69 €, 33 € pendientes, 60 min de descanso) |
| Sin tarifa no se estima nada | Igual | ✅ |
| Ausencias con motivo (enfermedad, baja médica, cita médica, permisos, asuntos propios, otro) | Chips de motivo y «Otro motivo» | 🆕 |
| Justificante (no requiere, pendiente, entregado, aceptado, rechazado) y documento enlazado | Chips de justificante; aviso «N ausencias con el justificante pendiente»; el documento llega de Android (`docId`). Desde el 9-dic, en la ausencia: «Enlazar un documento» busca entre los de Documentos (título, categoría, etiquetas o archivo, sin tildes; los más recientes primero, `WorkMore.proofCandidates`), y «Ver», «Cambiar documento» y «Quitar» (quitar el enlace no borra el documento). Android adjunta un archivo nuevo con el selector; en el iPhone se guarda primero en Documentos (escáner, foto o archivo) y se enlaza | 🆕 9-dic |
| Ausencias protegidas (las de salud siempre) | `sensitive`: en la lista sale «Ausencia protegida» sin nota; verla o editarla pide Face ID o el código | 🆕 |
| Días de ausencia por motivo en un periodo | `WorkMore.absenceDays` (las protegidas, juntas) | 🆕 (prueba portada) |
| Informe del mes y estimación con tarifas | `ReportCard`, `WorkCalc.report` (ahora sin las horas que se compensan con descanso y con el precio propio) | ✅ |
| Vacaciones usadas del año | `WorkCalc.vacationUsed` | ✅ |
| Exportar CSV del mes | `WorkCalc.csv` | ✅ |
| Fichajes al calendario | `importClock` | ✅ |
| Nómina con OCR (base, horas extra, bruto, IRPF, SS, deducciones, neto, paga extra) | `ui/Payslip.kt`; ahora guarda también base y horas extra | 🆕 (antes se leían pero no se guardaban) |
| Desglose de la nómina y aviso si bruto − deducciones ≠ neto | En el informe del mes (`nomina-desglose`, `payslipMismatch`) y en la lista de nóminas | 🆕 |
| Totales de nóminas del año | «Nóminas de AAAA: neto … · bruto …» | 🆕 |
| Complementos en el OCR | `PayslipParser` los saca como Android (bruto − base − horas extra, o la línea «Complementos»/«Plus»); al revisar la nómina se ven y corrigen salario base, complementos y horas extra, y avisa en el momento si bruto − deducciones no da el neto (`MejorasFinanzasTest`) | 🆕 9-dic (antes 🟡) |
| Horas nocturnas automáticas (partir un turno por la noche) | — | 🟡 Android tampoco las parte; se elige la tarifa «Nocturna» |

## Copia de Android (`AndroidImport`)

Antes se perdían: suscripciones canceladas, préstamos cerrados, el presupuesto global, los umbrales, los cambios de tipo,
comisiones y capital del banco (iban a la nota), los tiques con líneas, las categorías propias, los duplicados y anulados
(se borraban del recuento sin guardarse), los turnos tipo, las pagas extra, la compensación y liquidación de las horas
extra, el motivo, justificante y protección de las ausencias y el desglose de las nóminas. Ahora todo llega a su sitio
(prueba `copiaDeAndroidSinPerderFinanzasNiTrabajo`), sin cambiar lo que ya se importaba (las pruebas antiguas siguen
igual) e importar dos veces no duplica nada (`mergeIn` ahora también une `heldMovements`, `shiftTypes`, `userCategories` y
`prices`).

## 🆕 9-dic: errores corregidos y pulido

Cada punto tiene su prueba en `MejorasFinanzasTest.kt` (26 pruebas, pulsando las pantallas reales). Lógica nueva en
`data/FinanceMejoras.kt` (`FinanceSpecs`, `LoanInput`, `Vacations`); no hay campos nuevos en `AppData` (los complementos de la
nómina van en `Rec.extra["complements"]`, la clave que ya traía la copia de Android).

**Errores reales**
- **Categoría nueva igual a otra:** crear «comida» apuntaba el gasto en una categoría fantasma «comida» que no sumaba con
  «Comida». Ahora `addUserCategory` devuelve la que ya existe (sin distinguir mayúsculas) y el formulario la usa; una de gasto y
  otra de ingreso sí pueden llamarse igual (antes se negaba sin avisar).
- **Borrar el movimiento que se está editando:** el formulario seguía en «Editando…» y «Guardar cambios» no guardaba nada. Ahora
  vuelve a «nuevo».
- **Borrar el apunte del calendario laboral que se está editando:** «Guardar cambios» lo volvía a crear (el dato borrado
  reaparecía). Ahora el formulario se vacía y además se pide confirmación antes de borrar.
- **Bruto de la nómina oficial en el informe:** se truncaba `bruto × 100` en coma flotante (1.024,35 € salía 1.024,34 €). Ahora
  céntimos exactos. Y si se corrige el «Bruto (€)» en la ficha, manda lo corregido (antes seguía mandando el leído por OCR, también
  en el aviso «no cuadra»).
- **Importe de las horas:** redondeo bancario como `WorkMath.amount` de Android (90 min a 1,03 €/h: 1,54 €, no 1,55 €).
- **CSV del mes de Trabajo:** el importe estimado no usaba el precio propio del apunte y ponía importe a las horas extra que se
  compensan con descanso; ahora coincide con el informe.
- **Estadísticas:** «N movimientos» contaba todos los del mes; ahora los del gráfico (gastos o ingresos que cuentan).
- **Préstamos:** «Capital del banco» admite 0 € (el banco dice que ya está pagado, como Android) y el «Pendiente hoy» de la ficha y
  del resumen usa el capital que comunicó el banco después de la última cuota (antes enseñaba el de esa cuota).
- **Vacaciones de más:** decía «quedan −3»; ahora «te has pasado 3 días», en rojo.

**Lo que tenía Android**
- Presupuestos y categoría del cobro de las suscripciones con las **categorías propias** (antes solo las de serie; un presupuesto de
  Android de una categoría propia ni se veía marcado). También en la importación del extracto CSV.
- Nómina: complementos en el lector y salario base, complementos y horas extra editables al revisar (ver la tabla de Trabajo).
- Movimientos de ejemplo marcados «Ejemplo» en la lista (Android: «Dato de ejemplo»), para no confundirlos con los de verdad.

**Pulido**
- **VoiceOver:** las flechas de mes de Finanzas, Estadísticas (también «Año anterior/siguiente») y Trabajo se leían «‹» y «›»;
  ahora «Mes anterior» y «Mes siguiente». El calendario laboral dice qué día es hoy y cuál está elegido.
- **Confirmar antes de borrar:** apuntes del calendario laboral, turnos tipo, gastos de un grupo compartido, pagos de una deuda y
  apuntes de un préstamo (amortizaciones, cambios de tipo…). Android tampoco lo pedía; un toque sin querer ya no pierde datos.
- **Suscripciones en pausa o de baja:** ya no anuncian un «Próximo cobro» que no va a llegar.

## 🆕 Funciones nuevas (9-dic)

Cinco funciones que no existían ni en Android. Lógica en `data/` (pura, con pruebas), pantallas en `ui/FinanzasNuevas.kt`,
pruebas en `FuncionesFinanzasTest.kt` (lógica y recorridos de pantalla). Ninguna crea movimientos por su cuenta ni usa los de
ejemplo (`isDemo`).

- **Previsión del mes y de 60 días** (`data/Forecast.kt`; Finanzas › «Previsión» y tarjeta del Inicio): ritmo de gasto del día a
  día de los últimos 90 días (sin préstamos, suscripciones ni recibos habituales, que se suman aparte en su fecha) → «Si sigues
  así acabarás el mes gastando X € (tu media: Y €)» y «Te quedan unos Z € al día hasta la nómina del 28». Línea de 60 días con
  cuotas de préstamos, suscripciones, recibos e ingresos habituales y pagas extra de Trabajo (marcadas «estimada»). Campo
  opcional «Saldo de hoy» (solo se guarda en el iPhone; se pone al día con lo apuntado después) → gráfico del saldo y «el día
  que vas más justa». Aviso único «Vas camino de pasarte» a mitad de mes (día 12 hasta 3 días antes de acabar).
- **Recibos y nómina que todavía no aparecen** (`data/ExpectedCharges.kt`): aprende los cargos e ingresos que se repiten (3 meses
  o más, importe ±40 %, día mediano) y la nómina (con el neto de la última nómina guardada si la hay). «Falta» solo si hay
  movimientos importados del banco posteriores al día esperado; si no, «importa el extracto para comprobarlo». Aviso único por
  recibo y mes, y «Mañana se cargará X» el día antes de los cargos de 100 € o más. «Silenciar» por recibo (`expectedDismissed`).
- **Gastos fuera de lo normal y subidas de precio** (`data/SpendAnomaly.kt`): mediana por comercio (5 compras o más) y por
  categoría y semana (5 semanas con gasto o más). Marca en la fila del movimiento, tarjeta «Para echar un vistazo» del mes y
  en la vista previa del extracto. Subidas de precio de suscripciones y recibos («Movistar te cobra 4,50 € más que antes»); en
  una suscripción, «Actualizar el precio» con un toque (guarda el precio anterior en su historial). «Descartar» no toca datos
  (`anomalyDismissed`).
- **Fichar con Atajos** (`data/ClockLinks.kt`): `allthis://fichar?accion=entrada|salida|pausa|alternar` ficha al momento con la
  hora real y enseña «Deshacer». Una entrada repetida no hace nada; una salida a menos de 2 minutos de la entrada se ignora;
  salir con una pausa abierta la cierra (`ClockEntry.pauseFrom`, nuevo). Fichaje › «Fichar al llegar y al salir» copia el
  enlace ya preparado para LiveContainer y explica la automatización «Al llegar a / Al salir de / NFC» de Atajos.
- **Informe del mes y exportar** (Finanzas › «Informe y exportar»): CSV de los movimientos del mes o del año (`FinMath.csv`,
  separador «;», protegido contra fórmulas, se vuelve a leer con el importador del extracto) e informe del mes (gasto frente
  al mes anterior, categorías, subidas, suscripciones, horas extra, coche) en PDF (`PdfRender`, UIKit) para guardar en
  Documentos › Banco o compartir. Sin salud (va en «Otras categorías»), sin bóveda, sin secciones protegidas con Face ID (salvo
  Finanzas, que es lo que se pide) y sin datos de ejemplo. Aviso opcional el día 1 «Tu noviembre en AllThis».

Campos nuevos de `AppData` (al final, con valor por defecto, entran solos en la copia): `forecastBalanceCents`,
`forecastBalanceDate`, `expectedDismissed`, `anomalyDismissed`, `financeNotices`, `monthReportNotice`; y `ClockEntry.pauseFrom`.

**Límites:** todo son estimaciones con lo apuntado o importado (AllThis no se conecta al banco). El enlace de fichar depende
de que LiveContainer pase el `allthis://` a AllThis, y las automatizaciones de Atajos solo abren apps con el iPhone
desbloqueado; no hay App Intents, widgets ni Live Activities en LiveContainer. Sin probar en el iPhone real: el PDF (UIKit),
compartirlo, el enlace de fichar desde Atajos y los avisos nuevos.

### Revisión de las funciones nuevas (9-dic)

Dos revisores encontraron estos fallos; cada arreglo tiene una prueba en `FinanzasRevisionTest.kt` que fallaba antes.

- **Cuotas de préstamo contadas dos veces:** el cargo del banco de la cuota se aprendía también como recibo habitual. Ahora
  `ExpectedCharges.loanCharge` lo reconoce (cuota del cuadro con importe ±10 % y día a 6 días o menos, o el mismo nombre; un solo recibo por préstamo, el más parecido) y
  la previsión solo cuenta la cuota del préstamo; si el banco ya la cargó esa semana, no se resta otra vez.
- **Suscripciones cobradas por el banco:** sus cargos importados ya no entran en el gasto del día a día, y el cobro del mes que
  ya llegó por el banco (en la semana antes del día) no se resta otra vez.
- **Subida de precio repetida:** solo se marca el cobro en el que sube; los siguientes con el precio nuevo ya no salen.
- **Semana rara:** hacen falta 5 semanas con gasto (no 5 compras); así no se marca una semana normal en lo que se gasta una
  semana sí y otra no.
- **Aviso del informe del día 1:** si se abre AllThis el día 1 antes de la hora de avisos, el de hoy ya no se pierde.
- **Finanzas protegida con Face ID:** los avisos de Finanzas llevan el título neutro «Finanzas» (antes el título decía el
  comercio: «Mañana se cargará Clínica X»).
- **Saldo de 0 € o en números rojos:** ahora se puede guardar (botón «En números rojos», porque el teclado numérico del iPhone no
  tiene signo menos; también vale escribir «-120»).
- **Lo apuntado el mismo día después de escribir el saldo** se resta (campo nuevo `forecastBalanceAt`, al final de `AppData`;
  los saldos de antes, sin hora, siguen como estaban).
- **`allthis://fichar` y Face ID:** con Fichaje protegido, el enlace pide Face ID antes de fichar o enseñar nada.
- **Rendimiento:** las marcas de la lista de Finanzas, los recibos que faltan y la tarjeta del Inicio se calculan con `remember`
  (antes se recalculaban con cada tecla).

## Límites y lo que queda

- **Avisos del banco:** límite de iOS (ver arriba). No se simula.
- **Complementos en el OCR del iPhone:** hecho el 9-dic (ver arriba); sin probar con nóminas reales en el iPhone. (Transferencias
  a mano y gráfico diario se hicieron el 9-dic; enlazar a mano un justificante a una ausencia, también el 9-dic.)
- **Deshacer al borrar:** Android no lo tiene en Finanzas ni en Trabajo; en el iPhone se pide confirmación en su lugar.
- **Notas cifradas de Android:** las notas protegidas de un movimiento llegan descifradas dentro de la copia (que va cifrada
  entera); en el iPhone se protegen con el bloqueo de sección de Finanzas (Face ID), que ahora también oculta «No cuentan» y
  los turnos tipo.
- **Sin probar en el iPhone real:** todo lo de esta revisión (en especial Face ID al ver una ausencia protegida y los avisos
  de suscripciones con «2 días antes»).

## 🆕 Plan completo (10-dic): captura automática de gastos con Apple Pay

Plan 3.1 de `docs/IOS_PARIDAD_TOTAL_PLAN.md` y encargo `docs/IOS_CAPTURA_GASTOS_ENCARGO.md`. Pantalla: Finanzas › «Captura automática de gastos» (y desde ahí, «Dónde puedes recortar»). Código: `data/ExpenseCapture.kt`, `data/SpendCuts.kt`, `ui/BankCapture.kt`, `iosApp/AllThis/ExpenseIntent.swift`; pruebas en `PlanGastosTest` (25) y `PlanGastosRevisionTest` (16, revisión del 10-dic, abajo).

### Qué hace

- **Lector de avisos por plantillas** (`CaptureTemplates`): Wallet (título = tarjeta o banco, subtítulo = comercio cortado en «,», «·» o «–», cuerpo = importe; «+» delante = devolución), «Transacción» (Importe en texto con símbolo, Comercio, Tarjeta) y Kutxabank u otro banco con una plantilla genérica tolerante: si duda, el gasto entra «Por revisar», nunca se inventa. Importes europeos en céntimos (`12,50 €`, `1.234,56 EUR`, `1 234,56 €`, `€4.80`, `12.50`), nunca `Double`. Se descartan códigos y OTP, saldos, límites y promociones (aunque nombren la tarjeta), ingresos (Bizum recibido, nómina, «Ingreso de…»), transferencias recibidas y traspasos entre cuentas propias, con las mismas listas de palabras que Android; también en el aviso de Cartera (mirando título y cuerpo, no el comercio). Pendientes y rechazados se reconocen. Si el importe llega sin símbolo, vale la moneda que pase el atajo aparte («moneda»).
- **Conciliación entre fuentes** (`CaptureMatch`): wallet-aviso, transacción, kutxabank, manual y CSV. Mismo importe y mismo comercio normalizado en 10 minutos = el mismo pago: se junta y se queda el dato más completo (tarjeta, comercio, categoría). Si el importe coincide pero el comercio no casa, va a «No cuentan» como posible duplicado (no suma hasta que la persona diga «Es distinto»). Dos compras iguales de verdad (dos cafés) se quedan las dos: cada fuente solo puede juntarse una vez con cada gasto. «Transacción» queda «detectado» (pendiente) hasta que lo confirma un aviso o la persona; un aviso de pago rechazado lo pasa a «No cuentan» (anulado), sin borrarlo. El extracto CSV marca como posible duplicado lo capturado con el mismo importe y ±2 días.
- **Clasificación que aprende**: diccionario local de comercios (`Classify`) y reglas por comercio; al cambiar la categoría desde el historial, se guarda la regla (`learnCategory`) y los siguientes del mismo comercio van a esa.
- **Entrada en los dos modos**: buzón de Recordatorios «AllThis · Gastos» (JSON versionado `{"v":1,"tipo":"gasto",…}` en las notas, o los formatos antiguos `AT|gasto|importe|comercio` y `allthis://gasto?…`). Con consentimiento previo, como los demás buzones; el recordatorio se marca como completado (nunca se borra) y si iCloud le cambia el id no se repite. Instalada directamente, además, la acción de Atajos **«Registrar gasto en AllThis»** (App Intent en Swift) que deja un JSON en `Application Support/BuzonGastos` sin abrir la app; AllThis lo lee al abrirse o al volver a primer plano, lo vacía y lo renombra a `.hecho` (lo ilegible, a `.error` sin vaciar). Lo que no es un pago (códigos, saldos, ingresos) ni siquiera llega al disco: la acción deja solo el código para el historial.
- **Pantalla**: estado por fuente (activa, último gasto, por dónde llegó), interruptor general y por fuente, asistente paso a paso para iOS 27 (Wallet, Transacción, Kutxabank con la ruta Buzón › Configurar notificaciones › Tarjetas › «Cargos en tarjeta», «Entrega inmediata», activar la automatización y «Ejecutar inmediatamente»), cómo añadir el atajo (archivo firmado dentro de la app si existe, enlace de iCloud guardado abierto con `shortcuts://import-shortcut?url=…`, o la receta manual que se puede copiar), detectados sin confirmar, historial con cambio de categoría, diagnóstico (último mensaje: fecha, vía, fuente, qué campos llegaron y qué se hizo; sin importe ni comercio), «Probar» (gasto de ejemplo de 0,01 € con `isDemo` que pasa por todo el camino y se quita) y aviso opcional «Gasto anotado».
- **Dónde puedes recortar**: barras del mes actual frente a la media de los 3 meses anteriores por categoría y por comercio, en qué gastas menos, y propuestas con ahorro estimado: suscripciones que se solapan (vídeo, música, nube), suscripciones caras, subidas de precio, comercios que crecen, pequeños gastos repetidos y gastos fuera de lo normal. Reutiliza `FinStats`, `Subs`, `SpendAnomaly` y `Forecast`. Los datos de ejemplo no cuentan.

### Modo doble

| | Dentro de LiveContainer | Instalada directamente (SideStore) |
|---|---|---|
| Buzón «AllThis · Gastos» | Sí (vía principal) | Sí (respaldo) |
| Acción «Registrar gasto en AllThis» | No: LiveContainer no registra las acciones de la app invitada (LiveContainer #1567); la pantalla lo dice | Sí, en segundo plano (iOS 26+: `supportedModes = .background`; antes, `openAppWhenRun = false`) |
| «Gasto anotado» | Al entrar en AllThis (con los avisos de AllThis activados) | Al pagar («Gasto recibido», lo envía la acción si la persona lo activó, hay permiso de avisos, es un pago, la captura no está en pausa y la fuente está encendida; con Finanzas protegida, sin importe ni comercio) |
| Enlace `allthis://gasto` | Abre AllThis (plan B) | Abre AllThis (plan B) |

### Lo que no es posible (y se dice en la pantalla)

- iOS no deja que una app cree automatizaciones ni atajos: cada persona las crea en su iPhone con el asistente. Una automatización que llama a otro atajo no le pasa los datos del pago, por eso la receta va dentro de la propia automatización.
- Esta versión no trae un `.shortcut` firmado (`iosApp/AllThis/Resources` no existe): firmarlo exige un Mac. Si se añade como `Registrar gasto en AllThis.shortcut`, la pantalla lo ofrece solo.
- «Transacción» solo salta en pagos en tienda y no avisa de devoluciones; el aviso de Wallet no recoge el Apple Watch; si iOS pierde un aviso, el gasto no llega (queda el extracto CSV). En iOS 27.0 la automatización «Notificación» a veces no salta ([foro de Apple 852334](https://developer.apple.com/forums/thread/852334)).
- AllThis no se conecta al banco ni usa la red para esto: todo se calcula en el iPhone.

### Se comprueba en la CI (no se compila en Windows)

- `iosApp/AllThis/ExpenseIntent.swift` (AppEnum `FuenteGasto`, `RegistrarGastoIntent`, `AllThisAtajos: AppShortcutsProvider` en el destino principal, frases con `\(.applicationName)`). No hace falta ninguna clave nueva en `project.yml` ni entitlement.
- Paso nuevo en `.github/workflows/ios.yml`: **corta la IPA** (`exit 1`) si falta `AllThis.app/Metadata.appintents` o no nombra `RegistrarGastoIntent` (revisión del 10-dic; antes solo avisaba). Xcode lo genera en «Extract App Intents Metadata»; si faltara, la acción no saldría en Atajos.
- Revisión del 10-dic: `ExpenseIntent.swift` ahora hace `import AllThisShared` y llama a dos funciones puras de Kotlin (`ExpenseCapture.shared.actionCheck(fields:)` y `ExpenseCapture.shared.actionNotice(fields:flag:)`, `Map<String, String>` → `[String: String]`, `String?` → `String?`), y tiene dos parámetros nuevos: «Moneda» (`String?`) y «Fecha del pago» (`Date?`, no se usa en las frases del App Shortcut).

### Probar en el iPhone

1. Finanzas › «Captura automática de gastos» › «Preparar» el buzón (explica qué hace y después pide el permiso de Recordatorios) › «Probar»: debe decir que el gasto de prueba se leyó y se ha quitado.
2. Crear la automatización con el asistente (empezar por el aviso de Wallet), pagar algo pequeño y volver a AllThis: el gasto sale en el historial y en Finanzas.
3. Instalada directamente: en Atajos, buscar «AllThis» › «Registrar gasto en AllThis» y ejecutarla a mano con un importe; al abrir AllThis aparece el gasto.
4. Instalada directamente, con «Aviso Gasto anotado» activado: ejecutar la acción con Cuerpo «Tu código de verificación es 123456» → no sale ningún aviso y el historial dice «Traía un código o clave». Con Cuerpo «12,34 €» y Subtítulo «Mercadona» → sale «Gasto recibido · 12,34 € · Mercadona». Pausar la captura y repetir → no sale aviso.
5. Hacer una copia `.allthis` en LiveContainer con el aviso activado, importarla en la instalación directa, abrir AllThis una vez y ejecutar la acción → avisa (la marca se repone sola al abrir).
6. Borrar la lista «AllThis · Gastos» en Recordatorios y pulsar «Probar» → dice «Pulsa “Preparar otra vez”» y no aparece ningún «AT|gasto» en tu lista «Recordatorios».

### 🆕 Revisión del 10-dic (dos revisores): qué era real y qué se ha hecho

Cada punto real tiene una prueba en `PlanGastosRevisionTest` que fallaba antes del cambio y pasa después.

1. **Saldos, promociones e ingresos entraban como gastos (grave, real).** Al portar el lector se añadió «tarjeta», «operación» y «apple pay» a las palabras de pago y el filtro de saldos dejó de actuar; faltaban «ingreso», «recibido» suelto y los traspasos; Cartera no filtraba nada. Ahora: el filtro «informativo» usa la lista de Android (`opWords`), los ingresos y traspasos son los de Android y Cartera aplica los dos filtros al título y al cuerpo (no al subtítulo, que es el comercio: «Oferta Bar» sigue siendo un pago). «Tarjeta» y «operación» solo sirven para no dejar en duda un pago. Prueba: `saldosPromocionesEIngresosNoSonGastos`. Lo de que «Por revisar» cuente en los totales **no se cambia**: en Android `TxStatus.REVIEW` también cuenta (`Money.kt`, `REVIEW("Por revisar", true)`); es un pago real al que le falta el comercio. El problema era dejar entrar lo que no es un pago, y eso está corregido.
2. **Gasto sin comercio que no se juntaba con el aviso siguiente (real).** La conciliación comparaba la nota de relleno «Pago con tarjeta (sin comercio)» como si fuera un comercio. `CaptureMatch.matchMerchant` la trata como hueco. Prueba: `gastoSinComercioSeCompletaConElSiguienteAviso` (Transacción sin comercio + Wallet «Mercadona», y Wallet sin subtítulo + Kutxabank).
3. **«Podrías ahorrar» contaba dos veces (real).** Cada propuesta lleva un `group` (el comercio o la suscripción): en el total cuenta solo la mayor de cada grupo, y la previsión del mes (PACE) no se suma porque ya incluye todo; se enseña aparte. Prueba: `elAhorroTotalNoCuentaDosVecesElMismoGasto` (antes 69,79 €; ahora 20 €).
4. y 10. **La acción avisaba «Gasto anotado» de cualquier cosa (real).** La acción pregunta ahora a Kotlin (`ExpenseCapture.actionNotice`, función pura) con la marca `avisar-gasto`, que ya no es un «1» sino `v=1`, `pausa`, `apagadas` y `oculto` (Finanzas protegida). Sin aviso con códigos, saldos, ingresos, rechazados, en pausa o con la fuente apagada; con Finanzas protegida, el texto neutro de `NodeLock.hiddenBody`. El título es «Gasto recibido» (todavía no está en Finanzas). Prueba: `laAccionSoloAvisaDeUnPagoQueSeVaAGuardar`.
5. y 9. **Archivos con códigos y avisos para siempre en el disco (real).** Antes de escribir, la acción pregunta `ExpenseCapture.actionCheck`: si no es un pago, el archivo lleva solo `{"fuente":…,"descartado":"sensible"}`, sin texto. Al tratar un archivo, AllThis lo vacía (`{"v":1,"tratado":"1"}`) y lo renombra a `.hecho`; de esos marcadores vacíos se guardan los últimos 200 (quitar uno vacío no borra ningún dato: el gasto está en Finanzas). Los `.error` se dejan como llegaron, para poder verlos. Pruebas: `laAccionNoGuardaElTextoDeLoQueNoEsUnPago`, `losArchivosTratadosSeVacianYNoSeAcumulan`.
6. y 12 (1). **La marca del aviso no volvía tras restaurar una copia (real).** `syncDrop` (al abrir y al volver a AllThis) y cada ajuste de la captura reescriben la marca. Prueba: `laMarcaDelAvisoSeRecuperaTrasRestaurarUnaCopia`.
7. **Faltaban fecha y moneda en la acción (real).** Parámetros nuevos «Moneda» y «Fecha del pago». La fecha se guarda como `fecha` (día) y `momento` (ms; se usa como hora del pago si cae en la semana anterior a la escritura). La moneda vale cuando el importe llega sin símbolo. El buzón JSON acepta lo mismo. Prueba: `laAccionPasaLaFechaYLaMoneda`.
8. **El enlace `allthis://aviso` ofrecía guardar rechazados, devoluciones como gastos y dólares como euros (real).** Un rechazado, un código, un saldo o un ingreso devuelven `Incoming.Invalid` con el motivo; una devolución llega con `refund` y el gasto rápido la guarda con `addRefund` («Guardar devolución»); otra moneda deja el importe vacío y pide escribir lo cobrado en euros. Pruebas: `enlaceDeAvisoConDevolucionRechazoOMoneda`, `laDevolucionDelEnlaceSeGuardaComoDevolucion`, `enlaceEnDolaresPideElImporteEnEuros`.
11. **«Probar» con la lista borrada ensuciaba la lista por defecto (real).** Ahora comprueba la lista con `Inboxes.resolveList` (como `Inboxes.test`) y, si no está, pide «Preparar otra vez» sin crear nada. Prueba: `probarConLaListaBorradaNoEnsuciaOtraLista`.
12. (2) y (3). **El interruptor no decía que no podía avisar (real).** Al activarlo se pide el permiso de avisos (no necesita clave de Info) y, si iOS no deja o los avisos de AllThis están apagados (Ajustes › Avisos), lo dice debajo. Prueba: `elAvisoDiceSiNoPuedeSalirYPidePermiso`.
13. **La acción se daba por disponible sin comprobarlo (real).** `InstallModes.built` incluye «acciones» solo si `Metadata.appintents` está dentro del .app (`ExpenseDrop.actionMetadata`, al ejecutarse); si no, la pantalla dice «No disponible en esta versión» y la receta usa el buzón. Además la CI corta la IPA si faltan los metadatos. Prueba: `sinMetadatosLaAccionNoSeDaPorDisponible`.
14. **Texto del permiso de Recordatorios (real, solo mitigado).** Las reglas de esta ronda prohíben cambiar las claves de Info existentes, así que `NSRemindersFullAccessUsageDescription` sigue igual. Antes de pedir el permiso, la pantalla dice ahora, además del texto común del buzón, que en esta lista sí se copian importe, comercio y tarjeta a Finanzas y que es la única. Prueba: `elBuzonDeGastosDiceQueCopiaAFinanzas`. **Pendiente del propietario:** aprobar un texto nuevo, por ejemplo: «AllThis enseña tus Recordatorios en Tareas y en «Hoy» solo si activas «Ver mis Recordatorios», marca como hecho el que tú tocas y añade una tarea cuando tú lo pides. Solo copia a AllThis lo que llega a sus propias listas («AllThis · Bandeja», «AllThis · Gastos»), y solo si las preparas.» (dentro de LiveContainer el texto que se ve es el de LiveContainer).
15. **«Revisar ahora» perdía los gastos de la acción en el mensaje (real).** Primero se leen los archivos y el mensaje de Recordatorios, que llega después, lleva los dos. Prueba: `revisarAhoraNoPierdeLosGastosDeLaAccion` (comprobado que falla con el código anterior).

### Fuentes

- App Intents, `supportedModes`: https://developer.apple.com/documentation/appintents/appintent/supportedmodes
- `openAppWhenRun` obsoleto en iOS 26: https://developer.apple.com/forums/thread/804015
- APIs de App Intents en iOS 26 y 27: https://app.unpkg.com/@capgo/capgo-skills@1.2.1/files/skills/capacitor-app-intents/references/ios-26-27-apis.md
- Metadata.appintents y su extracción: https://developer.apple.com/forums/thread/786405 y https://developer.apple.com/forums/thread/763602
- `AppShortcutsProvider` en el destino principal: https://developer.apple.com/forums/thread/843454 y https://developer.apple.com/forums/thread/759160
- LiveContainer y las acciones de la app invitada: https://github.com/LiveContainer/LiveContainer/issues/1567
- Kotlin/Native desde Swift (`object` → `.shared`, `Map` → `Dictionary`, `String`, `null` → `nil`): https://kotlinlang.org/docs/native-objc-interop.html
- Parámetros de App Intents (Date admitido; opcional = no se pide; Date no vale en las frases de un App Shortcut): https://developer.apple.com/documentation/appintents/adding-parameters-to-an-app-intent y https://developer.apple.com/forums/thread/770037
- Lector de Android de referencia (listas de palabras, «Por revisar» cuenta): `core-finance/src/main/kotlin/com/allthis/core/finance/BankNotifications.kt` y `Money.kt`

## 🆕 0.16: Previsión de fin de mes (hoja de ruta, puntos 3 y 4)

### Qué hace
- **Cifra de fin de mes** (`Forecast.monthEnd`, `Forecast.monthEndSentence`): «Previsiblemente acabarás el mes con unos X € en la
  cuenta (entre A y B, según lo que gastes en el día a día), a partir de tu saldo de hoy / de ayer / de hace N días. Es una
  estimación.» Va la primera en Finanzas › Previsión (destacada) y en la tarjeta de finanzas del Inicio (sale de
  `Forecast.sentences`, sin tocar `Home.kt`).
- **Horquilla:** cuánto varía el gasto del día a día de una semana a otra (desviación típica de las semanas completas de la
  ventana de 30-90 días, `MonthPace.weeklySpread`), escalada a los días que quedan (× √(días/7)). Por arriba, como mucho «no
  gastar nada más en el día a día»; nunca se supone un gasto negativo.
- **Antigüedad del saldo** (`Forecast.balanceAge`): «Tu saldo es de hace 5 días (del 6 dic 2026), más lo apuntado desde
  entonces». Con más de 14 días pide escribir el de hoy.
- **Sin saldo escrito:** ingresos del mes (apuntados + nómina, ingresos habituales y pagas extra previstos) menos lo que se
  acabará gastando: «este mes entrarán unos X € y saldrán unos Y €, así que previsiblemente acabarás el mes con unos Z € más/menos
  de lo que tenías al empezarlo». Sin ingresos apuntados ni previstos, o con menos de un mes de movimientos, no se dice nada.
- **Saldo de partida del extracto:** el lector CSV lee la columna «Saldo» / «Saldo disponible» / «Balance» (solo con cabecera)
  y `BankCsv.finalBalance` saca el saldo del último día, deduciendo el orden del archivo de los propios saldos o de las fechas;
  si no se puede saber, no propone nada. Al importar se guarda en `AppData.csvBalance` (el de fecha más reciente) y la Previsión
  lo **propone** («¿Quieres usarlo como saldo de partida?») con «Usar este saldo» o «No, gracias». Nunca cambia el saldo sin
  confirmar. Un extracto ya importado entero tiene «Proponer su saldo final en la Previsión». Al confirmarlo se guarda como
  saldo al acabar ese día (`forecastBalanceAt = 0`): lo de ese mismo día no se vuelve a contar aunque se importe o se apunte
  después; lo de los días siguientes, sí.
- **Tras la revisión:** al importar, el mensaje dice si la Previsión propondrá el saldo o por qué no (`Forecast.csvNote`: hay
  uno de un extracto más reciente, el escrito a mano es más reciente, se rechazó con «No, gracias» o ya se usa). «Proponer su
  saldo final en la Previsión» vuelve a proponer uno rechazado, porque la persona lo pide. Al pulsar «Usar este saldo» el campo
  «Saldo de hoy» se queda vacío: así «Guardar saldo» no puede volver a fechar hoy, por error, un saldo de otro día. La propuesta
  avisa si el extracto tiene más de 14 días.
- **Nómina adelantada:** la nómina que cae en sábado, domingo o festivo nacional (`Fines.nationalHolidays`, con el Viernes
  Santo) pasa al laborable anterior del mismo mes (`ExpectedCharge.dateIn`, `ExpectedCharges.workdayBefore`). En la línea de
  tiempo se ve «Nómina (se adelanta: el 30 cae en sábado)» y el estado del mes lo explica. Los recibos no se mueven.
- **Acción «saldo» (Siri y Atajos):** añade la frase de fin de mes cuando hay un mes de movimientos (descripciones de la acción
  y del App Intent actualizadas). Sigue sin decir cifras si Finanzas está protegida o la app está bloqueada.

### Límites (con honestidad)
- **Festivos autonómicos y locales:** no hay calendario de festivos de cada comunidad en el proyecto (solo los nacionales de
  `Fines`), así que no se tienen en cuenta. El Jueves Santo y el lunes de Pascua tampoco.
- Si la nómina cae en un día no laborable y no queda ningún laborable antes en ese mes (p. ej. el 1 de enero), se deja ese día.
- La horquilla es estadística sencilla (semanas independientes); con pocos datos puede quedarse corta. Por eso se dice siempre
  «es una estimación».
- El saldo del extracto se toma como saldo al acabar su último día: si el banco lo exportó a media mañana, lo que se apunte en
  AllThis ese mismo día después no se cuenta.
- **Sin probar en el iPhone real.** Pruebas: `PrevisionFinDeMesTest` (escritorio).
