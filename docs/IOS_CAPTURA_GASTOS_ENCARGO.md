# Encargo: captura automática de gastos con Apple Pay (iPhone)

Encargo del propietario del 9-dic-2026. Se hace **antes de generar la próxima IPA**. Estado: pendiente (en cola tras las
funciones nuevas y la investigación de paridad total).

## Objetivo

Registrar gastos automáticamente en iOS 27 con las API oficiales de Apple: sin jailbreak, sin servicios de pago y sin leer la
pantalla.

## Implementación obligatoria

- Integrar App Intents y App Shortcuts en Swift.
- Crear una acción «Registrar gasto en AllThis».
- Permitir que la automatización «Transacción» de Apple Wallet (en Atajos) envíe los datos a AllThis.
- Recibir el importe, el comercio, la moneda, la fecha y la tarjeta cuando estén disponibles.
- Permitir que funcione en segundo plano con los mecanismos oficiales compatibles.
- Guardar el gasto directamente en los datos existentes de Finanzas.
- No obligar a abrir AllThis en cada pago.
- Evitar gastos duplicados.
- Clasificar los comercios automáticamente y aprender de las correcciones del usuario.
- Actualizar los gráficos, los presupuestos y las estadísticas.
- Enviar una notificación opcional de «gasto registrado».

## Asistente de configuración: Finanzas › «Captura automática de gastos»

- Tutorial visual para configurar la automatización de Wallet en Atajos.
- Estado de la configuración.
- Último gasto recibido.
- Historial de importaciones.
- Diagnóstico de errores.
- Botón para probar la integración.
- Configuración de categorías.
- Activar y desactivar.

## Sistemas complementarios

- OCR local con Apple Vision.
- Importación de capturas de pantalla.
- Importación desde el menú Compartir de iOS.
- Lectura de tickets y de facturas en PDF.
- Avisos del banco recibidos por correo, solo con autorización previa.
- CSV y extractos bancarios.
- Investigar Open Banking y FinanceKit en España.

## Arquitectura

- Todo dentro del nodo Finanzas existente, sin módulos principales duplicados.
- Reutilizar la clasificación y los repositorios de Android (rama main de Brunopina6/allthis-android).

## Referencias

- https://developer.apple.com/documentation/appintents/
- https://developer.apple.com/financekit/
- https://support.apple.com/en-euro/guide/shortcuts/apd65c67538a/ios
- https://expenses.cash/faq/import-transaction-from-wallet/

## Pruebas y verificación

- Pruebas de importación, persistencia, duplicados, clasificación y ejecución en segundo plano.
- Comprobar la compatibilidad con iOS 27, el iPhone 13 Pro Max y la instalación con SideStore.
- No simular nada ni dar nada por hecho sin verificarlo. Si una API no está disponible, investigar una alternativa oficial y
  seguir trabajando.

## Riesgo conocido (a investigar)

Las App Intents de una app se registran en el sistema al instalarla. Dentro de LiveContainer, AllThis no está instalada
como app propia, así que puede que su acción no aparezca en Atajos.

Hay que comprobar dos vías:

- Instalar AllThis directamente con SideStore. Las App Intents no necesitan ningún permiso especial de la cuenta gratuita,
  pero esa cuenta solo admite 3 apps activas.
- Usar el enlace `allthis://gasto` reenviado por LiveContainer. Abre la app en cada pago, así que solo sirve como plan B.

Hay que documentar cuál funciona de verdad en el iPhone.

## Añadido del propietario (9-dic, tarde): el atajo listo para cualquier comprador

La app se venderá. Cualquier persona tiene que poder configurarlo sin saber de Atajos:

1. **Atajo ya hecho.** En Finanzas › «Captura automática de gastos», un botón «Añadir el atajo» instala con un toque el
   atajo «Registrar gasto en AllThis». Va como enlace de iCloud o como archivo `.shortcut` firmado.
   - iOS no deja que una app cree atajos por sí misma. Cómo se hace en otras apps (expenses.cash y similares): se reparte
     un atajo ya montado.
   - Investigar si la CI de macOS puede firmarlo con `shortcuts sign --mode anyone`. *(Corrección 0.14: no hace falta en
     iOS 27; ver «Firmar el atajo en la CI».)*
   - Si no puede, el propietario lo monta una vez en su iPhone siguiendo la guía y comparte el enlace de iCloud, que
     queda dentro de la app.
2. **La automatización, guiada paso a paso.** Hasta iOS 26 las automatizaciones no se podían repartir: cada persona creaba
   la suya. *(Corrección 0.14: en iOS 27 la automatización va dentro del atajo y viaja con él al compartirlo; llega apagada y
   la persona activa un interruptor. La guía a mano queda para iOS 26 o anterior, o si al importar se pierden las tarjetas.
   Ver docs/IOS_ATAJO_GASTOS_LISTO.md.)* La app enseña la guía con capturas y el estado de la configuración:
   - Atajos › Automatización › Transacción › elegir tarjetas › Ejecutar inmediatamente › atajo «Registrar gasto en
     AllThis».
   - El botón «Probar» comprueba que llega un gasto de prueba (marcado y que se puede borrar).
3. **Cómo habla el atajo con la app, según cómo esté instalada:**
   - **Instalada como app propia** (App Store o SideStore directo): acción App Intent en segundo plano, sin abrir AllThis.
   - **Dentro de LiveContainer:** buzón silencioso. El atajo apunta el gasto en una lista de Recordatorios y AllThis lo
     importa sin duplicados al abrirse.
   - **Plan B:** el enlace `allthis://gasto`.
   - La app detecta qué vía está activa y lo dice.
4. **Lo que se ve dentro de la app:**
   - Gráficos de en qué gastas más y en qué menos, por categoría y por comercio, del mes y frente a meses anteriores.
   - Evolución.
   - Una tarjeta «Dónde puedes recortar»: suscripciones poco usadas o que han subido, comercios donde el gasto crece,
     gastos fuera de lo normal, pequeños gastos repetidos que suman mucho, y la previsión de fin de mes con lo que podrías
     ahorrar.
   - Todo calculado en el iPhone y con los gastos capturados ya incluidos.

## Decisión tras contrastar ChatGPT, Gemini y las fuentes (9-dic, noche)

El propietario pasó dos encargos, uno escrito por ChatGPT y otro por Gemini. Se contrastaron con 14 agentes: 7 investigadores y 7 escépticos que abrieron las fuentes. Nada de esto se ha probado aún en el iPhone. Confianza media en todo.

### Lo que dicen las fuentes

**Activador «Notificación» de Atajos (iOS 27)**
- Se configura por app, con filtros de Título, Subtítulo o Mensaje.
- El atajo recibe título, subtítulo, cuerpo y fecha, pero no el nombre de la app.
- No requiere Apple Intelligence.
- Falla a veces sin dar error:
  - iOS 27.0.1: se disparó en 7 de 10 avisos ([foro de Apple 852334](https://developer.apple.com/forums/thread/852334)).
  - Otro desarrollador: 0 de más de 20 avisos de transferencias bancarias.
  - Abierto en Apple como FB25255777.
- El filtro de Subtítulo es inestable, así que conviene filtrar dentro del atajo con «Si…».
- No figura en la lista oficial de automatizaciones que corren sin preguntar, aunque en la práctica corre con el móvil bloqueado.

**Aviso de Wallet tras pagar con Apple Pay** ([WalletPal](https://walletpalapp.github.io/apple-shortcuts-notification-trigger.html), [Tael](https://usetael.com/reads))
- Formato: título = tarjeta (en iOS 27 solo sale el banco), subtítulo = comercio, cuerpo = importe. Un «+» delante indica devolución.
- Recoge también los pagos online con Apple Pay ([arc](https://arc.moi/docs/automatic-logging/apple-pay/)).
- No recoge los pagos con el Apple Watch.
- Depende de que el banco haga que Wallet avise de cada pago. Para Kutxabank no está documentado.

**Activador «Transacción»/«Wallet» (al acercar la tarjeta)**
- Está en la lista oficial de automatizaciones que corren solas.
- Da Importe (texto con símbolo, por ejemplo «12,34 €»), Comercio y Tarjeta.
- No hay campo de moneda aparte.
- Solo se dispara con pagos acercando el móvil, no en webs ni apps, y no recoge devoluciones.
- Puede dispararse también con pagos rechazados ([foro 765516](https://developer.apple.com/forums/thread/765516)).
- Puede agotar su tiempo si el banco tarda.
- ~~Si se llama a otro atajo desde la automatización, ese atajo no recibe nada (arc).~~ *Corrección 0.14:* es falso como regla general: «Ejecutar atajo» con Entrada = Texto o Diccionario sí pasa los datos (ActualTap, incidencia #63). La frase salió de arc y se generalizó mal. En iOS 27, además, no hace falta encadenar atajos, porque la automatización va dentro del propio atajo.

**Kutxabank**
- Su app tiene el aviso push gratuito «Cargos en tarjeta», en tiempo real y a partir del importe que elijas. Se configura en Buzón › Configurar notificaciones › Tarjetas ([Kutxabank, servicio de notificaciones](https://portal.kutxabank.es/)).
- No hay ningún ejemplo público del texto.
- Es la única vía que recogería también los pagos con el Apple Watch.

**App Intents** (lo que proponía Gemini)
- **Dentro de LiveContainer no aparecen en Atajos.** El mantenedor lo cerró como imposible: «intents cannot be dynamically registered» ([LC #1567](https://github.com/LiveContainer/LiveContainer/issues/1567)).
- Instalada directamente con SideStore y cuenta gratuita, sí deberían aparecer. SideStore, firmado así, expone las suyas. Pero gasta 1 de las 3 apps y hay que renovarla cada 7 días.
- Riesgo en la CI: comprobar que `Metadata.appintents` está dentro del .app.
- Hay un riesgo más ([foro 850369](https://developer.apple.com/forums/thread/850369)): con un atajo ya montado, «Permitir siempre» puede volver a preguntar en cada pago.

**Lanzar AllThis desde Atajos**
- Formato: `livecontainer://livecontainer-launch?bundle-name=<Carpeta.app>&container-folder-name=<opcional>&open-url=<Base64 estándar con «=» y sin saltos de línea>` ([LC #1754](https://github.com/LiveContainer/LiveContainer/issues/1754)).
- Si el Base64 no es válido, LiveContainer descarta la URL sin avisar. En la acción Base64 de Atajos hay que poner «Saltos de línea: Ninguno».
- En arranque en frío la URL llega desde mayo de 2026: LiveContainer la mete en las opciones de conexión de la escena. Hay que comprobar que `onOpenURL` la recibe.
- La alternativa es la acción «Launch App» de LiveContainer. Necesita haber instalado LiveContainer con «Keep All Extensions» o «Use Main Profile».
- Las dos vías abren la app en primer plano.

**Firmar el atajo en la CI**
- `shortcuts sign` no funciona en los runners de GitHub, porque exige una sesión de iCloud.
- HubSign es un servicio de terceros sin condiciones publicadas, así que se descarta.
- Solución: el propietario firma el atajo una vez en su iPhone (Compartir › Opciones › Archivo › Cualquiera) y saca además un enlace de iCloud.
- La app lleva dentro el archivo firmado y el enlace. Se abre con `shortcuts://import-shortcut?url=https://www.icloud.com/shortcuts/<id>`, o con la hoja de compartir si no funciona.
- En iOS 27, las automatizaciones que llegan compartidas vienen **desactivadas**. El comprador tiene que activarlas (el asistente se lo explica en 2 pasos).
- *Corrección 0.14 (10-dic):* en iOS 27 `shortcuts sign` ya no hace falta: la firma legítima y gratis es la de Apple al compartir desde el iPhone («Copiar enlace de iCloud»), y el enlace lleva dentro la automatización. La app abre **directamente** `https://www.icloud.com/shortcuts/<id>` (lo que documenta Apple) y deja `shortcuts://import-shortcut` como alternativa, porque no está documentado. El atajo compartido se llama «AllThis · Gasto con Apple Pay» y solo usa «Añadir recordatorio» con el título `AT|gasto|<Importe>|<Comercio>|<Tarjeta>`.
- *Problema de SideStore:* SideStore cambia el bundle ID de cada cuenta (`targetBundleIdentifier.teamID`). Un atajo compartido con la acción «Registrar gasto en AllThis» (App Intent) quedaría ligado al bundle ID del dueño y casi seguro no funcionaría en el iPhone de un comprador. Por eso el atajo para repartir usa solo acciones de Apple.
- La receta a mano sigue haciendo falta en iOS 26 o anterior, y si al importar se pierden las tarjetas o los permisos.
- El atajo no debe usar «Ejecutar JavaScript».

**Alarmas y avisos dentro de LiveContainer**
- AlarmKit funciona con LiveContainer 3.8.7 o posterior (nightly), pero sin botones propios ([LC #1528](https://github.com/LiveContainer/LiveContainer/issues/1528)).
- Los avisos locales llegan con LiveContainer cerrado y salen como «LiveContainer».
- Al tocar un aviso con LiveContainer cerrado se abre LiveContainer, no AllThis.

### Decisión: qué pesa más

1. **Transporte de los datos: buzón de Recordatorios.**
   - El atajo deja una línea `allthis://gasto?…` en las notas de un recordatorio de la lista «AllThis · Gastos».
   - AllThis lo recoge al abrirse o al volver a primer plano, lo marca como completado y nunca lo borra.
   - Es lo único que funciona dentro de LiveContainer sin abrir la app al pagar.
   - Coinciden ChatGPT (puente por Recordatorios) y las fuentes. Gemini (App Intents) queda como modo secundario.
2. **Tres fuentes en el mismo atajo, cada una opcional:**
   - **a)** Aviso de **Kutxabank** «Cargos en tarjeta». Es cargo confirmado e incluye el Watch.
   - **b)** Aviso de **Wallet**. Recoge también los pagos online.
   - **c)** Activador **Transacción**. Es la vía oficial y la más fiable, pero solo con pagos en tienda. Se marca como «detectado» hasta que coincida con a) o b), porque puede ser un pago rechazado.
3. **Conciliación entre las tres:**
   - Mismo importe y comercio normalizado en 10 minutos: es el mismo pago y se fusionan.
   - Mismo importe con comercio distinto o dudoso: «posible duplicado» para revisar.
   - Dos compras reales del mismo importe nunca se borran solas.
   - Una devolución («+») entra como devolución.
4. **Lector de avisos por plantillas**, como Tael:
   - Primero, los formatos conocidos de Wallet.
   - Después, el de Kutxabank, cuando el propietario capture un aviso real.
   - Si duda, deja el aviso en «Por revisar» en vez de inventar.
   - Descarta códigos, OTP y avisos que no sean de pago.
5. **Opcional, para quien no use LiveContainer:**
   - App Intents en Swift en el target principal («Registrar gasto en AllThis», en segundo plano), escribiendo en el mismo buzón o directamente en los datos.
   - Opción «Abrir AllThis al pagar» con el enlace `livecontainer-launch`.
6. **El atajo lo firma el propietario una vez.** La app trae el archivo y el enlace, y un asistente explica cómo activar la automatización. No se simula que quede instalado solo.
7. **Sin pre-release en GitHub**, aunque el encargo de Gemini lo pedía: la norma del propietario es que la IPA va solo al PC.

### Lo que tiene que probar el propietario (5 minutos, con un pago real)

1. En la app de Kutxabank: Buzón › Configurar notificaciones › Tarjetas › «Cargos en tarjeta», con el importe mínimo.
2. En Ajustes › Notificaciones, Wallet y Kutxabank en «Entrega inmediata» y fuera del resumen programado.
3. Hacer un pago pequeño con Apple Pay y hacer **captura** de los avisos que lleguen (de Wallet y de Kutxabank). Esas capturas fijan el lector.
4. Mirar si el aviso de Wallet sale y qué pone en cada línea.

### Tercera opinión (ChatGPT, 9-dic, noche) y lo que cambia

Coincide con la decisión anterior en lo esencial: Recordatorios como puente dentro de LiveContainer, App Intents solo con instalación directa, el atajo firmado una vez en el iPhone y AlarmKit sin botones propios.

Comprobado:
- El Info.plist de LiveContainer 3.8.15 (main) incluye `NSRemindersFullAccessUsageDescription`, `NSAlarmKitUsageDescription` y los dos permisos de Calendarios.
- Hay que comprobar en el iPhone que la versión instalada de LiveContainer es esa o posterior. Hoy no se pudo: el iPhone no estaba conectado al PC.

Se adopta:
- **Formato del buzón: JSON versionado en las notas**, por ejemplo `{"v":1,"tipo":"gasto","fuente":"wallet-aviso","titulo":…,"subtitulo":…,"cuerpo":…,"importe":…,"comercio":…,"fecha":…}`.
  - En Atajos se monta con la acción «Diccionario», que escapa comas, «&» y comillas sin tener que codificar la URL.
  - Se siguen aceptando las líneas `allthis://gasto?…` por compatibilidad.
- **`EKEventStoreChangedNotification`**: si AllThis está abierta, el gasto entra en cuanto el atajo crea el recordatorio, sin esperar a volver a primer plano.
- **Coche:** CarPlay conectar/desconectar; Bluetooth conectar (la desconexión hay que probarla en el iPhone). Como alternativa, el modo de concentración «Conducción».
- Usar identificadores de aviso propios de AllThis, porque con «Fix Local Notification» comparten el bundle de LiveContainer.

Se descarta por ahora:
- **`BGAppRefreshTask`:** dentro de LiveContainer la app invitada no registra sus propias tareas y LiveContainer no la relanza.
- **«AllThis Bridge»**, una segunda app con App Intents instalada con SideStore. Para los gastos no aporta: Atajos ya crea el recordatorio sin ayuda. Además gasta una de las 3 apps y obliga a renovar cada 7 días. Queda como plan B si el buzón falla en el iPhone.

### Modo doble: dentro de LiveContainer o instalada directamente (decisión del propietario, 9-dic)

El propietario puede instalar AllThis directamente con SideStore, como una app normal. La app se construye para los dos modos y en cada uno detecta cuál es (`LC_HOME_PATH`):

| | Dentro de LiveContainer | Instalada directamente con SideStore |
|---|---|---|
| Gasto al pagar | Atajo → buzón de Recordatorios → entra al abrir AllThis | **Acción propia «Registrar gasto en AllThis»** (App Intent en segundo plano, sin abrir la app); el buzón queda como respaldo |
| Alarmas de verdad | Solo con LiveContainer nightly 3.8.7+ | AlarmKit sin depender de LiveContainer |
| Tocar un aviso | Abre LiveContainer | Abre AllThis en su pantalla |
| Segundo plano | No | `BGAppRefreshTask` (sin periodicidad garantizada) |
| Widget y «Compartir con AllThis» | No | Posibles como extensiones. Cada una gasta un App ID (10 a la semana con cuenta gratuita). Se dejan para una fase posterior |
| Coste | Ninguno | Ocupa una de las 3 apps de la cuenta gratuita (SideStore es otra). SideStore la renueva cada 7 días |

Para pasar a la instalación directa:
1. Hacer una copia `.allthis` desde AllThis dentro de LiveContainer.
2. Instalar la IPA con SideStore.
3. Importar la copia.
4. No borrar la versión de LiveContainer hasta comprobar que la directa funciona.

Riesgo que hay que vigilar en la CI: que `Metadata.appintents` esté dentro del .app (paso «Extract App Intents Metadata»). Sin él, la acción no aparece en Atajos.
