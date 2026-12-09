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
   - Investigar si la CI de macOS puede firmarlo con `shortcuts sign --mode anyone`.
   - Si no puede, el propietario lo monta una vez en su iPhone siguiendo la guía y comparte el enlace de iCloud, que
     queda dentro de la app.
2. **La automatización, guiada paso a paso.** Las automatizaciones no se pueden repartir: cada persona crea la suya. La app
   enseña la guía con capturas y el estado de la configuración:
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
