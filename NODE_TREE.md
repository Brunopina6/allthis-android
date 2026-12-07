# Árbol de nodos

AllThis se organiza en tres niveles: **NODO PRINCIPAL (área) → SUBNODO → FUNCIONALIDAD**.
Por ejemplo, el aparcamiento por Bluetooth no es un módulo suelto: es un subnodo de **Mi garaje**.

La fuente única es [`NodeTree.kt`](core-common/src/main/kotlin/com/allthis/core/common/modules/NodeTree.kt). Este documento la explica y debe actualizarse a la vez.

## Reglas

- **Inicio solo muestra áreas.** Un área aparece si tiene algún subnodo disponible con su módulo activado. Si todos sus subnodos abren la misma pantalla (Trabajo, Finanzas, Salud…), el acceso entra directo; si no, abre la pantalla del área.
- **Fijar.** Desde la pantalla del área, la chincheta fija un subnodo en Inicio (p. ej. Gasolineras), que abre directamente su pestaña. La preferencia es `pinned_nodes`, va en las copias, y quitar un fijado no toca ningún dato.
- **Activar y desactivar.** Se sigue haciendo por nodo de `ModuleCatalog` (Ajustes › Módulos, ahora agrupado por área). Desactivar oculta todos los subnodos de ese módulo y nunca borra datos. La protección con huella también sigue por módulo.
- **La jerarquía es funcional, no de Gradle.** Varios subnodos pueden vivir en el mismo módulo Gradle (las cuatro pestañas de `feature-mobility`), y un módulo puede alimentar a dos áreas (Documentos también abre el escáner QR, y lo leído va al historial del lector de Herramientas). Sigue vigente la regla de módulos: ningún `feature-*` depende de otro.
- **Servicios compartidos.** OCR, mapas, alarmas, ubicación, búsqueda, IA, copias y seguridad son un único servicio para todos. Un dato tiene una sola fuente: por ejemplo, el repostaje enlaza con el gasto del banco en vez de duplicarlo.
- **Nada simulado.** Los subnodos `PLANNED` salen como «Pronto» en la pantalla del área: no abren nada ni se pueden fijar. Un área sin nada disponible (Viajes, Correo) no sale en Inicio.
- **Diagnóstico.** Ajustes › Diagnóstico muestra el árbol: por cada subnodo, su código, ON/OFF/PREVISTO, versión, errores recientes y permisos que faltan. Los errores se cuentan con su código y con el de su módulo, y el registro no guarda textos del usuario.
- **Integridad.** Hay pruebas automáticas contra duplicados y errores del árbol (`NodeTreeTest`, `HomeTilesTest`), que comprueban:
  - ids y códigos únicos y ningún huérfano;
  - dos niveles exactos y dependencias sin ciclos;
  - que cada nodo del catálogo tiene su sitio y que los destinos existen;
  - que lo previsto no se abre;
  - que desactivar oculta y que se respeta el orden de Inicio guardado con ids antiguos.

## Árbol

Leyenda: ✅ disponible · ⏳ previsto («Pronto»). Entre paréntesis, el destino: módulo y pestaña.

### Agenda (AREA-AGE)
- ✅ **Calendario** NODE-CAL (`calendar`): mes, semana, día y agenda; ICS. ⏳ Google, Outlook e iCloud; calendarios de Android; conflictos y duplicados.
- ✅ **Cuentas atrás** NODE-CNT (`countdown`): cápsulas, avisos múltiples, recurrencia.
- ✅ **Recordatorios y tareas** NODE-REM (`reminders`): posponer, **insistir hasta completar** (cada 5 min, 15 min, hora o día, con límite) y **horas de descanso**.
- ✅ **Rutinas** NODE-RUT (`routines`, 0.8.0): mañana, noche, trabajo, limpieza, estudio, deporte, fin de semana o propias; pasos de cada día; aviso que puede insistir.
- ✅ **Gestiones pendientes** NODE-GES (`errands`, 0.8.0): estados con cápsula de progreso, plazo, expediente, contacto, próxima acción, aviso sin respuesta e historial.
- ✅ **¿Cuándo fue la última vez?** NODE-ULT (`lasttime`, 0.8.0): última realización, periodo, aviso cuando toca e historial.
- ⏳ **Objetivos y hábitos** NODE-OBJ.
- ✅ **Resumen diario** NODE-RES (`summary`, 0.8.0): resumen de mañana y de noche con apartados configurables, hecho en el móvil sin IA ni red. ⏳ Tiempo, correo y precio de la luz (cuando existan sus nodos).

### Mi mente (AREA-MEN)
- ✅ **Vaciar mi mente** NODE-INB (`inbox`): bandeja, dictado, compartir, convertir.
- ✅ **Notas** NODE-NOT (`notes`).
- ⏳ **Diario y recuerdos** NODE-DIA · ⏳ **Capturas inteligentes** NODE-CAP · ⏳ **Grabadora** NODE-GRA.

### Archivos (AREA-ARC)
- ✅ **Documentos** NODE-DOC (`documents`): categorías, caducidades, OCR, bóveda.
- ✅ **Escanear a PDF** NODE-ESC (`documents`, `scan`). ⏳ Unir, dividir y reordenar PDF; firma visual.

### Finanzas (AREA-FIN)
- ✅ **Gastos, ingresos y presupuestos** NODE-FIN (`finances`).
- ✅ **Gastos desde avisos del banco** NODE-BNK (`bank` → abre Finanzas).
- ⏳ **Dinero prestado y gastos compartidos** NODE-PRE.

### Trabajo (AREA-TRA)
- ✅ **Turnos, horas y nóminas** NODE-WRK (`work`). ⏳ Tarifas por tipo de hora con vigencia e informes.
- ✅ **Fichaje y horas** NODE-FIC (`timeclock`, 0.9.20): fichar entrada y salida con la hora actual, pausas, corrección a mano, horas por día y semana frente a la jornada contratada (40 h por defecto), CSV para compartir. ⏳ Proponer entrada y salida por ubicación.

### Mi garaje (AREA-GAR)
- ✅ **Vehículos** NODE-VEH (`mobility`, `GARAGE`): ITV, seguro, mantenimiento, consumo. ✅ Avisos escalonados de ITV (6 meses → mismo día) y de seguro (1 mes → mismo día), 0.9.1. ✅ Aviso de mantenimiento al acercarse a los km. ⏳ coste por km; documentación con OCR.
- ✅ **Gasolineras** NODE-GAS (`mobility`, `STATIONS`): precios oficiales y orden con colores. ⏳ Avisos de bajada; ahorro descontando el desplazamiento.
- ✅ **Recarga eléctrica** NODE-RCG (`mobility`, `CHARGERS`).
- ✅ **Calculadora de trayecto** NODE-CLC (`mobility`, `CALCULATOR`).
- ✅ **Aparcamiento por Bluetooth** NODE-APC (`mobility`, `PARKING`): coche elegido entre los dispositivos emparejados, ubicación al desconectar (con «Todo el tiempo»; si no, solo la hora y «Guardar aquí»), dirección, mapa, cómo llegar a pie, foto, nota, parquímetro con aviso e historial. ⏳ Mapa dentro de la app.
- ✅ **Trayectos** NODE-TRY (`mobility`, `DRIVES`): automáticos al conectar y desconectar el coche (distancia en línea recta, «aprox.») y manuales con cuentakilómetros o km; laboral/personal, vehículo y nota; resumen mensual con coste por km y CSV. Sin ruta GPS continua. ⏳ Distancia real por carretera.

### Hogar (AREA-HOG)
- ✅ **Inventario y mantenimiento** NODE-HOG (`home`).
- ✅ **Dónde guardé las cosas** NODE-DON (⏳ fotos y NFC) · ✅ **Objetos prestados** NODE-PRS · ✅ **Despensa y caducidades** NODE-DES · ✅ **Plantas y jardín** NODE-PLA.
- ✅ **Recetas y menú semanal** NODE-RCT (`recipes`, 0.9.20): recetas, menú de comida y cena por semana, «Qué puedo cocinar» con la despensa y «Copiar lo que falta».
- ✅ **Suministros** NODE-SUM (`supplies`, 0.9.20): luz, gas y agua con precio por unidad y cuota fija, lecturas, consumo y coste por periodo, media diaria y previsión del mes. ⏳ Precio oficial de la luz por horas; lecturas con OCR.

### Compras (AREA-COM)
- ✅ **Lista de la compra** NODE-SHP (`shopping`).
- ✅ **Pedidos, devoluciones y garantías** NODE-PED (`orders`).
- ⏳ **Precios y deseos** NODE-PRC.

### Familia (AREA-FAM)
- ✅ **Personas y acontecimientos** NODE-FAM (`family`).
- ⏳ **Regalos y relaciones** NODE-REG · ⏳ **Mascotas** NODE-MAS · ⏳ **Contactos** NODE-CON · ⏳ **Espacio familiar compartido** NODE-ESP.

### Salud (AREA-SAL)
- ✅ **Medicación, citas e historial** NODE-SAL (`health`). ⏳ Ficha de emergencia.

### Viajes (AREA-VIA), previsto
- ⏳ **Viajes** NODE-VIA: reservas, equipaje, itinerario, presupuesto.

### Correo (AREA-COR), previsto
- ⏳ **Cuentas de correo** NODE-MAI: Gmail, Outlook, iCloud e IMAP con OAuth, nunca la contraseña principal.
- ⏳ **Clasificación y nóminas** NODE-MCL.
- ⏳ **Limpieza de publicidad** NODE-MLI: primero modo simulación; solo mueve a la papelera del proveedor y nunca borra definitivamente.

### Herramientas (AREA-HER)
- ✅ **Leer códigos QR** NODE-QR (`qrtools`, `:feature-tools`, 0.9.0): vista previa antes de abrir, QR y códigos de barras, historial y favoritos, contraseñas Wi-Fi ocultas, «Ver como QR», desde una foto de la galería (0.9.2). (El lector de Documentos sigue y también guarda en este historial.)
- ✅ **Generar códigos QR** NODE-QRG (`qrgen`): web, Wi-Fi, texto, contacto, correo, teléfono, SMS y evento; compartir imagen; guardar en el historial.
- ✅ **Calculadoras y conversores** NODE-CNV (`calc`): básica y científica, porcentajes, IVA, repartir la cuenta, unidades. ⏳ Monedas con tipos oficiales.
- ✅ **Temporizadores** NODE-TMP (`timers`): varios a la vez, pomodoro, aviso con la app cerrada (depende de NODE-ALM).
- ✅ **IPTV Analyzer** NODE-IPT (`iptv`, `:feature-iptv` + `:core-iptv`, 0.9.21, depende de NODE-SCN): importar M3U/M3U8 (pegar, archivo, «Abrir con»/«Compartir» y foto con OCR), vista previa y corrección, credenciales enmascaradas y listas cifradas, diagnóstico solo de listas autorizadas, orden/filtros/buscador, favoritos, historial y exportación sin credenciales. ⏳ EPG, texto compartido directo, copias. Ver docs/herramientas/iptv.md.
- ⏳ **PDF e imágenes** NODE-PDF · ⏳ **Traductor** NODE-TRD · ⏳ **Etiquetas NFC** NODE-NFC.
- ✅ **CleanDroid** NODE-CLN (`cleandroid`, sin publicar): análisis del almacenamiento en solo lectura, archivos grandes, APK antiguas, duplicados por contenido, tamaño por app con «Acceso de uso», revisión a mano e historial; única acción, la papelera del sistema (Android 11+). ⏳ Cachés de apps (Shizuku/ADB), residuos, SystemCleaner, Media Squeeze, programación y papelera propia. Ver docs/herramientas/cleandroid.md.
- ✅ **Device Tools (TV y TV Box)** NODE-DEV (`devicetools`, `:feature-devicetools`, sin publicar): conexión ADB clásica por TCP autorizada en el TV, descubrimiento mDNS, mando y teclado, aplicaciones, enviar archivos, captura, reiniciar, optimización reversible con catálogo e historial, monitor y consola de diagnóstico de solo lectura. ⏳ Emparejamiento con código (Android 11+), asistente con IA, Ollama en el PC y complemento separado. Sin permisos de ejecución. Ver docs/herramientas/device-tools.md.
- ✅ **File Finder** NODE-FND (`finder`, sin publicar): búsqueda en GitHub con la API oficial, enlaces pegados o compartidos, filtros, orden y versiones, variantes y duplicados agrupados, favoritos, historial y búsquedas guardadas, avisos de versiones nuevas y descargas del sistema verificadas (tipo real, SHA-256, firma de APK). Depende de NODE-ALM (notificaciones) y NODE-SEC (token cifrado). ⏳ Reddit y Telegram (requieren API oficial con cuenta de desarrollador) y buscador web. Ver docs/herramientas/file-finder.md.
- ✅ **CyberLab** NODE-CYB (`cyberlab`, `:feature-cyberlab` + `:core-cyberlab`, sin publicar, depende de NODE-SCN): uso defensivo sin root sobre la red y los equipos propios: red y conexión (IP, router, DNS, VPN, señal, ping, diagnóstico por pasos), inventario de la /24 de la Wi-Fi (mDNS y barrido suave, nuevos y ya no vistos), puertos de UN equipo privado autorizado con recomendaciones, hash/tipo real/certificado TLS/contraseñas, inspección de URL y QR sin abrirlos, señales estáticas de apps y APK, informes en Markdown o texto. ⏳ Monitor de conexiones (VPN local), cortafuegos y bloqueo DNS, motor externo (Nmap, YARA…), laboratorio CTF y PDF. Ver docs/herramientas/cyberlab.md.

### Automatizaciones (AREA-AUT)
- ✅ **Lugares y avisos por ubicación** NODE-LOC (`places`).
- ⏳ **Historial de notificaciones** NODE-HNT (con permiso explícito).
- ⏳ **Reglas CUANDO · SI · ENTONCES** NODE-AUT: editor visual, historial, pausa global y simulación.

### IA local (AREA-IA)
- ✅ **Asistente local** NODE-AI (`ai`): organizar, preguntar, mi día, modelos. ⏳ Búsqueda semántica, dictado local.

### Sistema (AREA-SIS, no sale en Inicio): servicios compartidos
| Código | Servicio | Módulo |
|---|---|---|
| NODE-SRC | Buscador universal | core-data |
| NODE-ALM | Alarmas y avisos | core-alarms |
| NODE-SCN | Escáner, OCR y QR | core-scan |
| NODE-MAP | Mapas | core-maps |
| NODE-GEO | Ubicación y geovallas | core-location |
| NODE-ORG | Lógica de organización | core-organize |
| NODE-AIE | Motor de IA local | core-ai |
| NODE-BAK | Copias de seguridad | core-backup |
| NODE-NUB | Copias en Google Drive | core-cloud |
| NODE-SEC | Seguridad y bóveda | core-security |
| NODE-SET | Ajustes y diagnóstico | feature-settings |

## Añadir un subnodo
1. Añadirlo en `NodeTree.all` bajo su área:
   - con estado real;
   - sus funciones (las que existen en `functions`, las previstas en `planned`);
   - y, si ya funciona, su `moduleId` y su `target`.
2. Si necesita pantalla, abrirla en `openTarget` de `AllThisApp.kt` (módulo + argumento).
3. Si es un módulo nuevo, registrarlo también en `ModuleCatalog`.
4. Estilo en `nodeStyle()` (feature-dashboard), permisos en `NodeTree.permissionsOf`.
5. Actualizar este documento; `NodeTreeTest` falla si algo queda huérfano o duplicado.
