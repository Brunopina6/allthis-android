# Revisión de Compras y Pedidos: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, lo que hace Android en la lista de la compra, los pedidos
y garantías y el historial de precios (`feature-shopping`, `core-shopping` —`Shopping.kt`—, `feature-orders`
—`OrdersScreen.kt`, `OrderEditor.kt`, `OrdersViewModel.kt`—, y de `core-data`/`core-organize`/`core-location`:
`ShoppingRepository`, `OrderRepository`, `Deadlines`, `OrderStatus`, `PlaceEvents.notifyLeaveHome`, `LeaveHomeRule`, las
tablas `shopping_items` y `orders`) con el iPhone (`ios-shared/src/commonMain/kotlin/com/allthis/ios/`).

Lógica nueva en `data/ShoppingReview.kt`; cambios en `data/HomeShop.kt` (historial con días, pasillo válido),
`data/Models.kt` (`ShoppingItem.note`), `data/Records.kt` (`KindSpec.newExtra`, `dateStartsToday`), `data/RecordSpecs.kt`
(pedidos), `data/Store.kt` (`saveRec` y `mergeIn`), `data/MoreReminders.kt`, `data/Prefs.kt` (pasillo del ejemplo) y
`data/AndroidImport.kt`; pantallas en `ui/HomeShop.kt` (lista), `ui/ShoppingReview.kt` (tarjetas de la lista, cabecera y
ficha de pedidos), `ui/Records.kt` (valores iniciales) y `ui/FinanceMore.kt` (gasto a Finanzas). Pruebas en
`ComprasPedidosRevisionTest.kt` (los mismos casos y resultados que `ShoppingTest` de core-shopping, los plazos de
`OrganizeTest` y los pedidos de `Phase6DataTest`, más la copia de Android) y `ComprasPedidosFlowTest.kt` (pulsando en la pantalla).

**Leyenda:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ➖ no aplica o límite de iOS.

**Cómo se guardan los datos nuevos.** Importes siempre en céntimos (`Long`). Nada cambia de clave ni de significado y los
datos antiguos se leen igual (vacío = lo de siempre; prueba `quizaNecesitesConElHistorialYLosTiques` y
`pedidosDeAntesSeSiguenLeyendoYAvisando`):
- `ShopHist.dates` (días de compra) y `ShoppingItem.note`, con valor por defecto.
- Pedidos (registro «order» de siempre): `place` = tienda, `amountCents`, `status`, `date` = fin del plazo de devolución,
  `endDate` = fin de la garantía, `note`; en `Rec.extra`: `bought` (fecha del pedido, ya existía), `orderNo`, `carrier`,
  `tracking`, `trackingUrl`, `expected`, `delivered`, `returnDays`, `warrantyMonths`, `movement` (ya existía) y `doc`.
  El estado «Entregado» de Android se sigue llamando «Recibido», como siempre en el iPhone.

## Lista de la compra

| Android | iPhone | Estado |
|---|---|---|
| Añadir escribiendo, varios a la vez («leche x2, pan y 2 kg de manzanas»), con la cantidad dentro del texto (`ShoppingText.parse/parseMany`) | `ShopText`, `Store.addShopText` desde el campo «Producto» | 🆕 (prueba portada) |
| No duplicar lo que ya está pendiente; si llega con otra cantidad, se actualiza | `addShopText` compara por la clave del producto (sin plurales ni tamaños, `ShopText.key`) | 🆕 (antes se repetía) |
| Cantidad aparte | Campo «Cantidad (opcional)» (manda si se añade un solo producto) | ✅ |
| Secciones del súper adivinadas por palabras (`Aisle.guess`) | `Shop.aisle`, mismos resultados que la prueba de Android; carne y pescado juntos y «Bebé y mascotas» | ✅ |
| Agrupar por sección con el número de productos | Encabezado «Pasillo · N» | ✅ (el número, 🆕) |
| Cambiar la sección o la cantidad (`ShoppingRepository.update`; sin pantalla en Android) | Tocar el producto: «Cantidad» con «Guardar» y los pasillos | 🆕 la cantidad; ✅ el pasillo (el iPhone además recuerda el pasillo elegido) |
| Pasillo que no es de la lista (p. ej. «Lácteos» del ejemplo) | `Shop.aisleOf` lo agrupa en el probable; el ejemplo usa «Lácteos y huevos» | 🆕 (antes el producto no se veía) |
| Nota del producto | Se importa y se ve bajo el nombre | 🆕 (en Android no se edita; en el iPhone tampoco) |
| Marcar y desmarcar como comprado (siempre a mano) | `RoundCheck`. 9-dic: desmarcar deshace esa compra en el historial (`Shop.forget`); antes se quedaba y «Quizá necesites» y «Sueles comprar» contaban una compra que no hubo. En Android el historial son los productos comprados, así que desmarcar también la quita | ✅ / 🆕 9-dic (corrección) |
| Comprado tachado y aparte | «Comprados (N)» | ✅ |
| «Retirar los comprados» (quedan en el historial) | «Quitar comprados» con confirmación; quedan en el historial | ✅ |
| Quitar un producto | Papelera con confirmación | ✅ |
| Favoritos | Estrella (`shopFavs`) y «Sueles comprar» | ✅ (Android no tiene favoritos; es del iPhone) |
| «Quizá necesites»: comprado ≥ 3 veces con frecuencia estable (mediana ≤ 60 días), ya toca y no está en la lista; solo se sugiere | `ShopSuggest`, tarjeta «Quizá necesites» con «+ Leche · cada 7 d»; usa los días del historial y las líneas de tus tiques | 🆕 (prueba portada; antes solo «lo más comprado») |
| Historial de compras con fechas | `ShopHist.dates` (24 últimos días) al marcar comprado | 🆕 |
| Coste estimado con tus últimos precios y tienda más barata (`ShoppingEstimate`) | `ShopEstimate`, tarjeta «Coste estimado» (≈ total, productos sin precio, «Más barato en…») | 🆕 (prueba portada: 1,55 € y 1,59 €) |
| «Marcar desde mi último tique» (propone; marca lo que se confirma) | `ShopReceipt` y diálogo con casillas | 🆕 |
| Compartir la lista | Botón «Compartir la lista» (hoja de iOS: Mensajes, WhatsApp, Notas…), solo lo pendiente y por pasillos | 🆕 (Android no lo tiene) |
| Aviso al salir de casa con lo pendiente (`notifyLeaveHome`) | Lugar con «Al salir, recordar la lista de la compra» (`Places.body`) | ✅ |
| No repetir el aviso en 3 h ni avisar de 23 a 7 (`LeaveHomeRule`) | — | ➖ **Límite de iOS**: el aviso lo lanza iOS con la app cerrada (`UNLocationNotificationTrigger`); no se puede aplicar esa regla (igual que en docs/IOS_GARAGE_REVIEW.md) |
| Aviso protegido si la sección está bloqueada | `NodeLock` («shopping.list») | ✅ |
| «N cosas en la lista» en el resumen de la mañana | `Summary` | ✅ |
| Buscador | `DataSearch` (compra) | ✅ |
| Orden manual (`sortOrder`) | — | ➖ Android tampoco lo deja cambiar en pantalla |
| Datos de ejemplo con «Ejemplo» | `isDemo`, «Ejemplo» bajo el nombre | 🆕 la etiqueta |
| Los ejemplos no se mezclan con tus datos | 9-dic: marcar como comprado un producto de ejemplo (a mano o desde el tique) ya no lo apunta en tu historial; antes «Leche» y «Tomates» de ejemplo quedaban como compras tuyas aunque se eliminaran los ejemplos | 🆕 9-dic (corrección) |
| Copia de Android: lista, nota y comprados | Lista (sin lo retirado) con nota; lo comprado (también lo retirado, que antes se perdía) pasa al historial con sus días; importar dos veces no repite ni días ni productos (`ShopHistMerge`) | 🆕 |

## Pedidos y devoluciones

| Android (`Order`, `OrderStatus`, `OrderRepository`) | iPhone | Estado |
|---|---|---|
| Producto, tienda, importe, nº de pedido | Campos «Qué», «Tienda», «Precio (€)», «Nº de pedido» | ✅ / 🆕 el nº (antes, en la nota) |
| Estados Pedido, Enviado, En reparto, Entregado, Devolución en curso, Devuelto, Cancelado | Los siete (`Orders.statuses`; «Entregado» = «Recibido») | 🆕 (antes solo Pedido, Recibido y Devuelto) |
| Transportista, nº de seguimiento y enlace (se abre en el navegador; no se consulta) | Campos y «Abrir el seguimiento» en la ficha (solo http/https) | 🆕 |
| Fecha del pedido, entrega prevista y fecha de entrega | Campos de fecha; «llega el 12/12» en la tarjeta | 🆕 |
| Días para devolver (14 por defecto) y meses de garantía (36) | Campos con esos valores en un pedido nuevo | 🆕 |
| Plazo de devolución solo con la entrega registrada y desde la entrega | `Orders.onSave` lo calcula; sin días, se respeta la fecha escrita a mano (pedidos de antes) | 🆕 (prueba portada: entrega hace 2 días → quedan 12) |
| Garantía desde la entrega o, si no se sabe, desde la compra; sin garantía si devuelto o cancelado | `Orders.onSave`, `Orders.warranty` | 🆕 (prueba portada: 3 años) |
| Al pasar a Entregado sin fecha de entrega se pone hoy | Igual al guardar | 🆕 |
| Botón «Recibido» | «Recibido hoy» en la ficha (`markOrderDelivered`) | 🆕 |
| Menú «Estado» | Chips de estado en la ficha | ✅ |
| Secciones «En camino · N» y «Recibidos y cerrados · N», abiertos por entrega prevista y cerrados del más reciente | Resumen «En camino: N · Recibidos y cerrados: M» y el mismo orden (`Orders.sortKey`) | 🆕 |
| Etiquetas: estado con color, «Llega el…», «Devolución: quedan N días» con colores (7 días «pronto», 3 «últimos días»), «Sin fecha de entrega» | `Orders.badge` con los mismos textos y tonos (`OrderDeadline`) | 🆕 (prueba portada de `Deadlines`) |
| Aviso 3 días antes del fin del plazo de devolución (hoy si queda menos) | `Orders.reminder` | 🆕 (antes 2 días antes, también de lo no recibido) |
| Aviso 30 días antes del fin de la garantía | Un mes antes y el día (`MoreReminders`); ya no para cancelados | ✅ |
| Devuelto o cancelado: sin avisos | `done` y sin avisos | 🆕 |
| Apuntar el gasto en Finanzas; si ya estaba (aviso del banco) se enlaza sin duplicar; nunca un cancelado | «Pasar a Finanzas» busca antes un gasto igual ±2 días de un comercio compatible (`Orders.matchingMovement`, como `findMatchingTransaction`) y lo enlaza sin tocarlo | 🆕 (antes podía duplicar el del extracto) / 🟡 en Android se apunta al guardar con un interruptor; en el iPhone, con el botón de la ficha |
| Borrar el pedido conserva el gasto | Igual | ✅ |
| Factura enlazada (`documentId`) | Se importa (`doc`) y se ve en la ficha | 🆕 / 🟡 enlazar una nueva se hace desde Documentos |
| Nota «El seguimiento es manual…» | Bajo la lista | 🆕 |
| Seguimiento automático con tiendas o transportistas | — | ➖ Android tampoco (no hay un servicio gratuito compatible) |
| Datos de ejemplo de pedidos | No hay ejemplos de pedidos en el iPhone; los de Android no se importan | ➖ |

## Garantías

| Android (pestaña «Garantías») | iPhone | Estado |
|---|---|---|
| Garantías de pedidos y del inventario de Hogar, vigentes o vencidas hace menos de 90 días, las más próximas primero | Tarjeta «Garantías» encima de los pedidos (`Warranties.list`) | 🆕 (prueba portada: Horno antes que Tele) |
| Estado del plazo con color y «hasta el…» | Mismo texto (`OrderDeadline.describe`) | 🆕 |
| Un objeto del hogar que viene de un pedido no se repite | — | ➖ en el iPhone el inventario no se enlaza a pedidos, así que no hay repetidos que quitar |

## Historial de precios y deseos

| Android | iPhone | Estado |
|---|---|---|
| Precios de tus tiques, último por tienda, cesta más económica | «Precios de tus tiques» (revisado en docs/IOS_FINANCE_REVIEW.md) | ✅ |
| Precios para la lista (estimación y tienda más barata) | Tarjeta «Coste estimado» | 🆕 |
| Precios para «Quizá necesites» | Las líneas de tus tiques cuentan como compras | 🆕 |
| Lista de deseos con precio objetivo | «Precios y deseos» (registro «wish»), propio del iPhone | ✅ |
| Consultar precios en tiendas en línea | — | ➖ Android tampoco (sin APIs con clave ni de pago) |

## 🆕 9-dic: Recetas, despensa y menú frente a Android

Compara `core-organize/Recipes.kt` (`Ingredients`, `Recipes`) y `feature-records/RecipesRecords.kt` con `Cook` (`data/HomeShop.kt`)
y las tarjetas «¿Qué puedo cocinar?» y «Compra para el menú» (`ui/HomeShop.kt`). Pruebas en `MejorasGarajeTest.kt` (los mismos
casos y resultados que `RecipesSuppliesClockTest` de Android).

| Android | iPhone | Estado |
|---|---|---|
| Ingrediente y producto comparados por sus palabras, sin cantidades, unidades, tildes ni plurales («100g de nueces» = «Nuez», «Sal al gusto» = «Sal») | `Cook.words`, igual que `Ingredients.words` | 🆕 9-dic (prueba portada: `ingredientesComoAndroid`) |
| Coinciden si todas las palabras de uno están en el otro; «pan rallado» no vale con «Pan de molde» | `Cook.same`. Antes bastaba la primera palabra, así que el pan de molde contaba como pan rallado y la receta parecía completa | 🆕 9-dic (corrección) |
| «Qué puedo cocinar» por porcentaje, a igualdad menos faltantes y por nombre; «Tienes N de M» | Igual (`Cook.Match.percent`), con «Tortilla · 75 %» y «Tienes 3 de 4 · Falta: …» (antes solo por número de faltantes, sin porcentaje) | 🆕 9-dic (prueba portada: `queCocinarOrdenaPorPorcentajeComoAndroid`) |
| Lo que falta para el menú sin repetir («2 tomates» y «1 tomate» son uno) | `Cook.missingForMenu` igual; lo pendiente en la lista tampoco se repite aunque esté en plural («Cebollas») | 🆕 9-dic (corrección; prueba portada: `loQueFaltaDelMenuSinRepetir`) |
| «Copiar lo que falta» (al portapapeles, para pegarlo en la lista) | «A la compra» y «Copiar N a la lista de la compra» lo añaden directamente. 9-dic: cada línea se lee como lo escrito en la lista («200 g de harina» → Harina · 200 g) y se compara por producto, así «2 huevos» no se añade si ya está «Huevos» (antes se añadía la línea tal cual y se repetía); si no hace falta nada, lo dice («Ya estaba todo en la lista de la compra») | 🆕 9-dic (corrección; `ingredientesALaCompraConCantidadYSinRepetir`, `queCocinarEnPantallaConPorcentajeYMensaje`) |
| Menú por semanas (lunes a domingo) con flechas y comida/cena por día | Registro «Menú semanal» (día, comida/cena/desayuno, plato) y la compra de los próximos 7 días | 🟡 sin vista de semana con flechas; la compra mira hoy y los 6 días siguientes |

## 🆕 Funciones nuevas (9-dic)

En esta ronda no hay funciones nuevas de Compras (las del encargo eran del garaje: ver docs/IOS_GARAGE_REVIEW.md). Se arregla el
fallo pendiente de la revisión anterior, con su prueba en `FuncionesGarajeTest.kt`:

| Fallo | Antes | Ahora | Prueba |
|---|---|---|---|
| Dos compras del mismo producto el mismo día y deshacer una | `Shop.remember` apuntaba el día una sola vez y `Shop.forget` lo quitaba entero: con «Leche» comprada dos veces el mismo día, desmarcar la segunda dejaba `count = 1`, `dates = []` y `last = 0`, y «Quizá necesites» perdía la compra real | `remember` apunta el día una vez por compra y `forget` quita solo una; `last` pasa al inicio de ese día. Desmarcar también la primera la quita del todo. Al juntar historiales (`ShopHistMerge`, `Shop.mergeDates`) cada día queda tantas veces como en el que más (importar dos veces no duplica). «Quizá necesites» cuenta los días sin repetir, así que no cambia | `dosComprasElMismoDiaYDeshacerUnaConservaLaOtra` |

Sin datos nuevos: `ShopHist.dates` ya existía (ahora puede repetir un día).

## Límites

- **Aviso al salir de casa:** lo dispara iOS con la app cerrada; no puede aplicar el «no repetir en 3 h» ni el silencio de 23 a 7.
- **Gasto del pedido:** se apunta con el botón de la ficha, no al guardar (en el iPhone el formulario es el común de los registros).
- Todo está probado en Windows; **sin probar en el iPhone real** (en especial la hoja de compartir y abrir el enlace de seguimiento).
