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
