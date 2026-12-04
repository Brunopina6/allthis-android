# AllThis — Prompt maestro de ampliación y automatización integral (2026-12-04)

Resumen fiel del documento del propietario. **Amplía** el prompt maestro original (no lo sustituye). Lo que ya funciona no se rehace.
El texto recibido terminaba a mitad de la sección 32 (IA local): lo que falte se completará cuando el propietario lo reenvíe.

## 1–2. Objetivo y principios
Segunda memoria y asistente automatizado: módulos que se comunican y aprovechan la información de los demás.
Sin publicidad, sin suscripciones ni APIs de pago obligatorias, local y offline primero, privacidad desde el diseño, rápida, poco consumo,
gama baja/media, nodos independientes, todo en el buscador y en las copias, datos sensibles protegidos, módulos activables y reordenables,
nada simulado, nada destructivo sin recuperación. Kotlin, Compose, Room; sin dependencias pesadas innecesarias. Repo privado; no tocar otros proyectos.

## 3. Identidad visual
Blanco cálido, salvia, pasteles por módulo, tarjetas redondeadas, sombras suaves, cápsulas 3D de cristal con líquido (horizontales en Inicio,
verticales/ampliadas en detalle) para cuentas atrás, objetivos, presupuestos, caducidades, mantenimientos y porcentajes. Tema claro principal.

## 4. Modo sencillo y avanzado
Sencillo: solo los básicos elegidos (calendario, recordatorios, notas, compra, escáner QR, archivos, próximos acontecimientos).
Avanzado: todo. Ambos personalizables; fijar favoritos en Inicio, reordenar, ocultar, tamaños; restaurable desde copias. Menú sin saturar.

## 5. Escáner QR premium
QR y barras (EAN, UPC, Code 128, Data Matrix, Aztec, PDF417), enfoque y zoom automáticos, linterna, códigos pequeños/lejanos, desde fotos y capturas,
escaneo consecutivo, vibración/sonido configurables, historial, favoritos, búsqueda, copiar/compartir, offline, mosaico de ajustes rápidos.
CameraX + ML Kit empaquetado (o ZXing). Reconocer enlaces, texto, contactos, Wi-Fi, correo, teléfono, ubicación, eventos, productos.
Vista previa antes de actuar; nada automático (enlaces, apps, pagos, Wi-Fi); no afirmar que un enlace es seguro. Medir tiempos reales en el Redmi.

## 6. Generador QR
Wi-Fi, contacto, web, texto, correo, teléfono, ubicación, evento, producto, referencias internas. Guardar imagen, compartir, imprimir, colores legibles.
Advertencia si contiene datos confidenciales.

## 7. Herramientas
PDF (escanear, bordes, perspectiva, contraste, crear desde fotos, unir, dividir, extraer, reordenar, rotar, comprimir, anotar, formularios,
firma visual a dedo — no es firma electrónica cualificada —, siempre conservar el original). Imágenes (recortar, redimensionar, comprimir, rotar,
convertir, quitar ubicación, compartir, OCR). Traductor (texto, fotos, cámara, detección, paquetes offline, historial opcional).
Grabadora (notas de voz, transcripción local, búsqueda, carpetas, vínculos; nunca grabación oculta). Calculadoras y conversores
(científica, %, descuentos, IVA, reparto, unidades, monedas con conexión, combustible, laborales y financieros). Temporizadores
(cronómetro, múltiples, nombres, historial, alarmas, Pomodoro). Tarjetas de visita, portapapeles voluntario, Wi-Fi protegidas,
productos por código de barras, NFC.

## 8. Mi garaje
Todos los vehículos de la familia: nombre, marca, modelo, versión, foto, matrícula, matriculación, combustible, km, consumo, depósito, batería,
precio, financiación, Bluetooth asociado. Documentación (permiso, ficha técnica, seguro, ITV, facturas, garantías, financiación, impuesto) con OCR y confirmación.
ITV con cápsula y avisos múltiples (6, 3, 2, 1 meses, 15, 7, 2, 1 días, el día, personalizados; sonido, vibración, hora, repetición); al pasarla,
reiniciar cápsula y avisos. Seguro (compañía, póliza, precio, vencimiento, documentos, renovación, historial de precios).
Mantenimiento por fecha, km o ambos. Gastos (combustible, recarga, seguro, ITV, impuestos, reparaciones, aparcamiento, peajes, financiación),
mensual/anual/coste por km. Integrado con Finanzas, Gasolineras, Correo, Documentos y Calendario. No inventar fechas.

## 9. Aparcamiento automático por Bluetooth (subnodo de Mi garaje)
Elegir el Bluetooth del coche → conexión = posible trayecto → (si autorizado) ubicación de bajo consumo → desconexión → descartar cortes momentáneos →
velocidad/movimiento/última ubicación fiable → guardar aparcamiento → notificación → navegar al coche. Android Auto si es viable.
No confundir con auriculares; varios vehículos. Pantalla Mi coche: mapa, dirección, hora, tiempo aparcado, distancia, precisión, navegar, foto,
plaza, planta, zona, notas; subterráneos con limitaciones explícitas. Parquímetro (inicio, duración, precio, avisos).
Trayectos opcionales (km, duración, origen/destino, laboral/personal, consumo y coste, estadísticas). Sin rutas si solo se autorizó el aparcamiento.
Ubicación privada; revisar segundo plano, permisos y batería de Xiaomi.

## 10. Gasolineras y recarga
Mantener y ampliar: favoritas, historial, avisos de bajada, horarios, coste de llenar, ahorro descontando el desplazamiento, recarga
(potencia, conector, rápida, €/kWh, disponibilidad solo si la fuente la da). Nada inventado. Nexo solo si es accesible y reutilizable con permiso.

## 11–12. Correo inteligente (subnodos) y limpieza
Varias cuentas: Gmail (OAuth/API de Google), Outlook/Hotmail/Live (Microsoft Graph/OAuth), iCloud (IMAP + contraseña de app), IMAP seguro.
Nunca contraseñas principales; tokens en Keystore; nada en GitHub; desconectar y revocar; permisos mínimos; documentar los pasos de OAuth.
Sincronización por cuenta (15 min … diaria, manual; 5 h por defecto; sin prometer exactitud), incremental, sin duplicados, fecha de la última.
Clasificar nóminas, facturas, recibos, reuniones, citas, invitaciones, contratos, administración, pedidos, envíos, devoluciones, reembolsos,
reservas, billetes, seguros, renovaciones, suscripciones, importantes, publicidad, spam (reglas locales + IA local opcional).
Contenido de correos y adjuntos = no confiable: nunca ejecutar instrucciones que contengan.
Nóminas automáticas (detectar, adjunto, duplicados, OCR/PDF, Trabajo por empresa/año/mes, bruto/neto, revisión, aviso sin importes si está protegido).
Facturas (a Finanzas sin duplicar con el banco; factura ≠ pago). Reuniones/citas (proponer eventos; automático solo con reglas autorizadas).
Pedidos y devoluciones (seguimiento, transportista, plazos, reembolsos; no asumir entregas).
Limpieza real en el proveedor: solo mover a la papelera (nunca borrado permanente), listas blanca/negra, reglas por dominio/asunto/categoría,
estadísticas, sugerencias, historial, recuperación, revisión de dudosos; empezar en modo simulación; nunca mover bancarios, laborales,
administrativos, médicos, de seguridad, facturas ni compras; pausa inmediata.

## 13. Calendarios y contactos externos
Google, Outlook, iCloud (mecanismos autorizados), calendarios de Android: importar, sincronización opcional (bidireccional opcional),
recurrentes, invitaciones, sin duplicados, conflictos, selección, personal/familiar/laboral. Nunca modificar o borrar externos sin permiso.
Contactos de Google/Microsoft/Apple si es viable, sin subir la agenda.

## 14. Capturas inteligentes
Detectar nuevas (con permiso), OCR local, clasificar, etiquetas, fechas, favoritos, búsqueda de texto, enlaces/teléfonos/direcciones/fechas,
convertir en tareas/notas/eventos, duplicados, sugerir revisión. Nunca borrar fotos. Selector de fotos y Compartir.

## 15. Historial de notificaciones
Opcional y desactivado: recuperar descartadas, buscar, filtrar, guardar, convertir en tarea, conservación configurable, excluir apps sensibles.
Sin OTP, contraseñas ni datos bancarios innecesarios. Reutilizar la infraestructura sin interferir con la detección de gastos.

## 16. Fichaje laboral automático (Trabajo)
Centros con radio, horarios verano/invierno, turnos, descansos, festivos, vacaciones, ausencias, extras. Geovallas → proponer fichajes,
corregir y confirmar (estar cerca no es trabajar). Tarifas: ordinaria, extra laborable/sábado/domingo, festiva, nocturna, con fecha de vigencia.
Integración con nóminas, calendario laboral, estadísticas y objetivos; informes mensuales.

## 17. Gestiones pendientes
Nombre, estado, prioridad, inicio, límite, organismo, expediente, contacto, documentos, correos, historial, próxima acción, recordatorios,
cápsula de progreso, aviso si no hay respuesta en plazo.

## 18. Espacio familiar
Calendario, compra, tareas asignadas, gastos comunes, citas, actividades, cumpleaños, tareas domésticas, cole, documentos compartidos expresamente,
permisos por miembro, espacio privado. Nada compartido automáticamente. Sincronización segura sin pagos obligatorios; no presentarla como funcional sin probarla.

## 19. Hogar
Dónde guardé las cosas (habitación, armario, cajón, caja, foto, etiquetas). Objetos prestados (a quién, fecha, devolución, avisos).
Inventario (serie, precio, factura, garantía, manuales, mantenimiento). Etiquetas NFC con identificadores internos.

## 20. Despensa y recetas
Despensa, nevera, congelador, cantidades, caducidades y avisos, habituales, códigos de barras, reposición. Recetas desde Internet o fotos,
ingredientes, categorías, menú semanal, raciones, faltantes a la compra, aprovechar lo que hay. Nada inventado.

## 21. Compras inteligentes
Historial de precios de tickets, comparación entre supermercados, €/kg-l-unidad, deseos con precio objetivo, ofertas de fuentes permitidas,
garantías, devoluciones, pedidos, facturas, reembolsos; fecha y procedencia de cada precio. Aviso al salir de casa como estaba especificado
(nada se marca comprado sin acción explícita; sin repeticiones; se rearma al volver).

## 22. Suministros y vivienda
Electricidad (precio, horas baratas, PVPC), gas, agua, lecturas y OCR de contadores, facturas, historial, comparativas, consumos anómalos,
contratos, renovaciones, caldera, seguros, gastos. Distinguir datos reales y estimaciones.

## 23. Dinero prestado y gastos compartidos (Finanzas)
Prestado, recibido, deudas, pagos parciales, fechas, avisos, historial, repartos y saldos entre participantes.

## 24. Salud, mascotas y jardín
Salud: citas, documentos, medicación, revisiones, historial, contactos y ficha de emergencia, alergias (sin diagnósticos). Mascotas: ficha,
fotos, vacunas, veterinario, medicación, alimentación, documentos, gastos, revisiones. Plantas: ficha, riego, abonado, poda, calendario, historial.

## 25. ¿Cuándo fue la última vez?
Actividades recurrentes por última realización (días/semanas/meses/años/personalizado) con historial.

## 26. Rutinas y recordatorios persistentes
Rutinas (mañana, noche, trabajo, limpieza, estudio, deporte, fines de semana, personalizadas). Persistentes hasta completar (5, 15 min, hora, día,
personalizado, más frecuentes al acercarse, posponer, pausar, horas de descanso, límite). Cerrar ≠ posponer ≠ completar; sin bucles.

## 27. Relaciones, viajes y objetivos
Cumpleaños, aniversarios, regalos, deseos, recordatorio de contactar, último contacto. Viajes: reservas, billetes, hoteles, presupuesto,
documentación, equipaje, itinerario, listas, cápsulas, avisos. Objetivos: ahorro, aprendizaje, proyectos, hábitos, deporte, con cápsulas e historial.

## 28. Mi memoria y recuerdos
Notas, ideas, fotos, documentos, grabaciones, capturas, enlaces, acontecimientos, diario, línea temporal. «Hace 1/2/5 años», «en esta fecha»,
exclusiones, nada privado en Inicio si está protegido.

## 29. Resumen diario
Mañana (tiempo, eventos, horario, tareas, compra, documentos, correos, ITV/seguros, gasolineras, gastos, luz, mantenimiento, plantas, citas, cumpleaños)
y noche (completadas, gastos, horas, trayectos, documentos, correos, mañana). Configurable, sin datos protegidos, con reglas locales.

## 30. AllThis Quick
Widgets, accesos directos, mosaicos: escanear QR/PDF, gasto, nota, recordatorio, voz, compra, coche, aparcamiento, fichar, eventos, favorita.
Protección respetada; nada sensible en la pantalla de bloqueo.

## 31. Motor visual de automatizaciones
CUANDO (hora, fecha, cuenta atrás, llegar/salir, Bluetooth, correo, nómina, factura, documento, notificación, presupuesto, tarea, caducidad,
precio, evento, NFC…) SI (día, horario, vehículo, ubicación, categoría, importe, remitente, estado, presupuesto, conexión, permisos…)
ENTONCES (recordatorio, documento, clasificar, evento, notificación, aparcamiento, fichaje, cápsula, producto, tarea, papelera autorizada, estadísticas).
Ejemplos: compra al salir de casa, aparcamiento al desconectar, nómina a Trabajo, fichajes, ITV a 2 meses, presupuesto 80 %, publicidad a la papelera,
caducidades, siguiente mantenimiento. Seguridad: historial, explicación, activar/desactivar, pausa global, sin bucles ni duplicados, límites,
reintentos, simulación previa, reversibles, confirmación de lo sensible, sin permisos automáticos.

## 32. IA local (texto recibido incompleto)
Opcional; clasificar documentos, interpretar texto, búsqueda semántica… (el resto del apartado no llegó).

## REQUISITO CRÍTICO — Arquitectura jerárquica de nodos
NODO PRINCIPAL → SUBNODO → FUNCIONALIDAD. Nada de decenas de módulos sueltos en el menú (p. ej. el aparcamiento es un subnodo de Mi garaje).
1. Antes de crear un nodo, buscar su nodo principal. 2. Sin duplicados. 3. Subnodos técnicamente independientes. 4. Probables, diagnosticables
y reparables por separado. 5. Registro central con ids, jerarquía, versiones, dependencias y estado. 6. Activar/desactivar subnodos.
7–8. Servicios compartidos únicos (OCR, GPS, Bluetooth, NFC, alarmas, notificaciones, cifrado, almacenamiento, búsqueda, sincronización, copias).
9. Interfaces y eventos internos sin ciclos. 10. Una sola fuente por dato. 11. Fijar cualquier subnodo en Inicio. 12. Centro de diagnóstico
(funciona, errores, permisos). 13. NODE_TREE.md. 14. MODULES.md y ARCHITECTURE.md al día. 15. Auditar y reorganizar antes de seguir, sin perder datos.
16. Jerarquía funcional ≠ módulos Gradle. 17. Pruebas de integración contra duplicados e interferencias. 18. Copias anteriores compatibles y migraciones seguras.
Este requisito prevalece sobre cualquier instrucción anterior que pida módulos principales separados.
