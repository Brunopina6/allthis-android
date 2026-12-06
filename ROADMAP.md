# Hoja de ruta

- **Fase 1 – MVP local (hecha):** cuentas atrás con cápsulas, avisos y alarmas, recurrencia, tareas, notas, calendario mes+agenda, búsqueda, ajustes, permisos, diagnóstico, datos de ejemplo eliminables.
- **Fase 2 (hecha, 0.2.0):** calendario semana/día/agenda + ICS, bandeja «Vaciar mi mente», recibir compartidos, Archivos (escáner, OCR local, QR), buscador FTS.
- **Fase 3 (hecha, 0.3.0):** copias cifradas (manuales, automáticas, carpeta, exportar, copia de Google de Android), restauración verificada con deshacer, bóveda cifrada, bloqueo con huella de app y módulos, centro de permisos ampliado. Pendiente: inicio de sesión de Google/Drive directo (necesita OAuth del propietario).
- **Fase 4 (hecha, 0.4.0):** revisión de seguridad (módulos protegidos fuera de su pantalla, metadatos de bóveda, claves, copias formato 2), finanzas personales con detección por avisos bancarios (Kutxabank, Google Wallet), clasificación, duplicados, gráficos, presupuestos, tickets OCR y precios, suscripciones, préstamos e hipotecas; trabajo: turnos, horas extra, nóminas OCR y ausencias.
- **Fase 5 (hecha, 0.5.0):** corrección de notificaciones protegidas; gasolineras con precios oficiales, mapa y filtros; puntos de recarga con potencia y precio por kWh; calculadora; Mi garaje con ITV, seguro y mantenimiento; lista de la compra inteligente; domicilio por GPS o mapa; geovallas, aviso al salir de casa y recordatorios por ubicación. Pendientes por indicación del usuario: SQLCipher y Google Drive autorizado.
- **Fase 6 bloque 1 (hecha, 0.6.0):** familia, salud, hogar e inventario, pedidos y garantías.
- **IA local/opcional (hecha, 0.7.0):** LiteRT-LM con Qwen3 0,6B o Gemma 4 E2B descargables, consentimiento explícito; organizar, preguntar sobre tus datos y resumen del día. Pendiente: probar en el móvil, dictado con Whisper local y búsqueda semántica (embeddings).
- **Arquitectura de nodos (hecha, 0.7.1):** árbol área → subnodo → función (NODE_TREE.md), Inicio por áreas con subnodos fijables, Módulos agrupados, diagnóstico por árbol. Requisito previo de todo lo siguiente.

## Ampliación integral (prompt de 2026-12-04, ver docs/PROMPT_AMPLIACION.md)
Cada punto entra como subnodo de su área (NODE_TREE.md), con pruebas y sin simular nada. El orden es orientativo: primero lo que no necesita servicios ni cuentas externas.

- **A1 · Base de uso (hecha, 0.8.0):** modo sencillo y avanzado; recordatorios persistentes y rutinas (Agenda); «¿Cuándo fue la última vez?»; gestiones pendientes; resumen diario de mañana y de noche.
- **A2 · Herramientas sin conexión (en parte hecha, 0.9.0: lector QR con historial y favoritos, generador QR, calculadoras y conversores, temporizadores y pomodoro; 0.9.2: QR desde una foto; 0.9.14: monedas con tipos del BCE y PDF e imágenes (unir, sacar páginas, comprimir, quitar ubicación); 0.9.15: traductor sin conexión; 0.9.16: grabadora de notas de voz; 0.9.17: transcripción local; 0.9.19: firma visual):** escáner QR premium (códigos de barras, historial, favoritos, desde fotos, vista previa segura); generador QR (Wi-Fi, contacto, web, evento); calculadoras y conversores; temporizadores y pomodoro; PDF (unir, dividir, comprimir, firma visual) e imágenes (quitar ubicación); grabadora con transcripción local; traductor sin conexión (si hay modelo libre y gratuito).
- **A3 · Mi garaje ampliado:** ✅ avisos escalonados de ITV y seguro y aviso de mantenimiento por km (0.9.1); pendiente: coste por km, documentación del coche con OCR; aparcamiento por Bluetooth del coche (guardar dónde aparcaste, parquímetro); trayectos laborales y personales; avisos de bajada de precio y ahorro descontando el desplazamiento.
- **A4 · Hogar y compras (en parte hecha, 0.9.18: dónde guardé las cosas con etiquetas, objetos prestados, plantas y jardín; faltan fotos y NFC en «dónde guardé», suministros, despensa y compras inteligentes):** dónde guardé las cosas (fotos, etiquetas, NFC); objetos prestados; suministros (luz, gas, agua; precio de la luz si hay fuente oficial gratuita; lecturas con OCR); despensa con caducidades, recetas y menú semanal; compras inteligentes (comparar supermercados, lista de deseos con precio objetivo); plantas y jardín.
- **A5 · Personas y dinero (en parte hecha, 0.9.18: dinero prestado, regalos y relaciones, mascotas, viajes con equipaje y presupuesto, objetivos y hábitos, diario con línea temporal y «hace 1, 2 y 5 años»; además, ciclo menstrual en Salud; faltan gastos compartidos entre varias personas, ficha de emergencia, itinerario y fotos en el diario):** dinero prestado y gastos compartidos; regalos y relaciones; mascotas; ficha de emergencia en Salud; viajes (reservas, equipaje, itinerario, presupuesto); objetivos y hábitos; diario, línea temporal y «hace 1, 2 y 5 años».
- **A6 · Trabajo:** tarifas por tipo de hora con fecha de vigencia, informes mensuales; fichaje automático por centro con radio, que propone entrada y salida y el usuario confirma.
- **A7 · Lectura del móvil con permiso explícito:** capturas inteligentes (OCR local que propone tareas o eventos); historial de notificaciones; calendarios y contactos del móvil.
- **A8 · Cuentas externas (necesita OAuth del propietario):** correo Gmail, Outlook, iCloud e IMAP:
  - OAuth o contraseña de aplicación; nunca la contraseña principal;
  - sincronización incremental cada 5 h por defecto;
  - clasificación, y nóminas y facturas automáticas a Trabajo y Finanzas;
  - limpieza de publicidad: primero modo simulación; solo mueve a la papelera del proveedor; nunca toca correo del banco, del trabajo, administrativo, médico o de seguridad, ni el ambiguo;
  - el contenido de los correos se trata como no confiable.
  
  Además: calendarios de Google, Outlook e iCloud, y Google Drive.
- **A9 · Motor visual de automatizaciones:** reglas CUANDO · SI · ENTONCES con disparadores de los nodos, condiciones y acciones seguras (nada de pagos, borrados ni mensajes sin confirmar), historial con explicación, pausa global, simulación y límites anti-bucle.
- **A10 · AllThis Quick (en parte hecha, 0.9.15: widget de escritorio «Hoy»; 0.9.16: atajos del icono y botón de ajustes rápidos; falta el espacio familiar):** widgets de escritorio (misma privacidad que las notificaciones), azulejos de ajustes rápidos, accesos directos y atajos; espacio familiar compartido entre móviles con cifrado.
- **A11 · IA local ampliada:** búsqueda semántica, dictado local, integración con capturas y correo. La sección 32 del prompt llegó cortada; falta el resto.
- **Fase 8:** SQLCipher con la migración segura descrita en SECURITY.md.
- **Publicación:** verificación de marca «AllThis», clave de firma de producción, política de privacidad, ficha de tienda.
