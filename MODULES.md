# Módulos

| Módulo | Tipo | Responsabilidad | Estado |
|---|---|---|---|
| core-common | JVM | CountdownMath, Recurrence, AlertOffset, CyclePolicy, DateText, TextNormalizer, ModuleCatalog, **NodeTree** (árbol área → subnodo → función) y HomeTiles | Implementado y probado |
| core-designsystem | Android/Compose | Tema, colores pastel, tipografía, logo, tarjetas, inputs, cápsulas horizontal/vertical, confeti | Implementado |
| core-database | Android | Room v9 (migraciones 1→…→9 manuales, no destructivas). 0.9.18: life_records, life_record_logs y cycle_days. Fase 6: family_*, health_*, home_*, orders. Fase 4: fin_* (categorías, reglas de comercio, movimientos, presupuestos, tickets y líneas, suscripciones y precios, préstamos y eventos) y work_* (empleos, tipos de turno, días, horas extra, nóminas, ausencias). Anteriores: events, event_alerts, event_cycles, tasks, notes (+folder), diagnostic_log, stored_files, documents, inbox_items, search_index (FTS4), search_history. Migración 1→2 manual. Esquemas en `schemas/` | Implementado y probado |
| core-data | Android | Modelos, repositorios (eventos, tareas, notas, documentos, bandeja, búsqueda FTS, ICS), FileStore, SearchIndexer, AlertPlanner, preferencias, DemoSeeder | Implementado y probado |
| core-security | Android | SecureStream (AES-256-GCM por bloques), SecretStore/VaultCipher (Keystore), DeviceAuth (huella/PIN), UnlockSession | Implementado y probado |
| core-backup | Android | BackupEngine (exportar/verificar/restaurar/deshacer), AutoBackup + BackupWorker, ajustes de copia | Implementado y probado |
| core-finance (NODE-FIN) | JVM | Dinero en céntimos, analizadores de avisos bancarios (Kutxabank, KutxabankPay, Google Wallet, genérico), filtro OTP, clasificador por comercio, duplicados, estadísticas y frases, presupuestos, préstamos (sistema francés, simulador, cuadro), tickets OCR, comparación de precios, nóminas OCR, horas extra | Implementado y probado |
| core-bank (NODE-BNK) | Android | NotificationListenerService con consentimiento (desactivado por defecto), elección de apps (con preselección de las conocidas), contadores; aviso «movimiento anotado» (0.9.5); avisos de presupuesto | Implementado y probado (sin dispositivo) |
| core-scan | Android | Escáner de documentos y QR (Play Services), OCR ML Kit, OcrWorker | Implementado (sin prueba en dispositivo) |
| core-cloud (NODE-NUB) | Android | Copias en Google Drive: permiso con AuthorizationClient (`drive.appdata`), Drive API v3 en la carpeta privada appDataFolder, subida reanudable, rotación, descarga para restaurar, trabajo en segundo plano tras cada copia. Depende de core-backup; core-backup no depende de él (enganche `BackupHooks`) | Implementado y probado con servidor simulado; sin cliente OAuth aún |
| core-notifications | Android | Canales y publicación de notificaciones (visibilidad privada + versión pública) | Implementado |
| core-alarms | Android | AlarmManager, receptores, AlarmActivity, MaintenanceWorker | Implementado (sin prueba en dispositivo) |
| feature-dashboard | Feature | Inicio: Hoy, Próximos eventos, evento fijado, rejilla de áreas y subnodos fijados, pantalla de área, buscador universal, atención | Implementado |
| feature-countdown | Feature | Lista, detalle y editor de cuentas atrás (avisos, recurrencia, icono, color, foto) | Implementado |
| feature-reminders | Feature | Tareas/recordatorios por secciones con editor | Implementado |
| feature-notes | Feature | Notas en rejilla, favoritas, búsqueda, editor | Implementado |
| feature-calendar | Feature | Mes, semana, día y agenda con recurrencias; exportar/importar .ics | Implementado |
| feature-inbox | Feature | «Vaciar mi mente» e importación de contenido compartido | Implementado |
| feature-documents | Feature | Archivos: escanear, importar, QR, enlaces, detalle, caducidad, OCR, bóveda | Implementado |
| feature-finance | Feature | Finanzas: resumen y gráficos, movimientos, revisión y duplicados, presupuestos con cápsulas, tickets y precios, suscripciones, préstamos e hipotecas, detección automática | Implementado |
| feature-work (NODE-WRK) | Feature | Trabajo: empleo, calendario laboral y turnos, horas extra, nóminas con OCR, ausencias con justificantes | Implementado |
| core-mobility (NODE-MOV) | JVM | Lector del JSON oficial de gasolineras, búsqueda y filtros, Overpass (recarga), calculadoras, ITV, mantenimiento, consumo, geovallas | Implementado y probado |
| core-shopping (NODE-SHP) | JVM | Texto a productos, pasillos, sugerencias por frecuencia, coste estimado | Implementado y probado |
| core-maps (NODE-MAP) | Android/Compose | Mapa de OpenStreetMap (osmdroid), marcadores, radios, atribución | Implementado (sin dispositivo) |
| core-location (NODE-LOC) | Android/Compose | Ubicación puntual, geovallas, aviso al salir de casa, recordatorios por lugar, pantalla «Lugares y domicilio» | Implementado y probado (sin dispositivo) |
| feature-mobility | Feature | Gasolineras, recarga, calculadora, Mi garaje (ITV, seguro, mantenimiento, consumo) | Implementado |
| feature-shopping | Feature | Lista de la compra inteligente | Implementado |
| core-organize (NODE-ORG) | JVM | Plazos de devolución y garantía, mantenimiento del hogar, horarios de toma, cumpleaños, CSV; 0.9.18: Records (préstamos, riego, saldos por persona, rachas, objetivos, viajes, recuerdos) y Cycle (previsión del ciclo); 0.9.20: Recipes (ingredientes normalizados, «qué puedo cocinar», lo que falta del menú), Supplies (consumo y coste de suministros con BigDecimal) y WorkClock (fichajes, pausas, medianoche, semana y CSV) | Implementado y probado |
| feature-family (NODE-FAM) | Feature | Personas, cumpleaños y acontecimientos familiares (sobre el calendario) | Implementado |
| feature-health (NODE-SAL) | Feature | Medicación (solo recordatorios), citas e historial; protegible | Implementado |
| feature-home (NODE-HOG) | Feature | Inventario, garantías, mantenimiento e historial del hogar, CSV | Implementado |
| feature-orders (NODE-PED) | Feature | Pedidos, devoluciones y garantías (seguimiento manual) | Implementado |
| core-ai (NODE-AI) | Android | Motor LiteRT-LM, catálogo y descarga de modelos, asistente (organizar, preguntar, mi día) | Implementado; motor real sin probar en dispositivo |
| feature-ai (NODE-AI) | Feature | Pantalla de IA local: consentimiento, modelos, organizar, preguntar, mi día | Implementado |
| feature-planner (NODE-RUT, NODE-GES, NODE-ULT, NODE-RES) | Feature | Agenda ampliada (A1): rutinas, gestiones pendientes, «¿cuándo fue la última vez?» y resumen diario | Implementado |
| feature-tools (NODE-QR, NODE-QRG, NODE-CNV, NODE-TMP) | Feature | Herramientas (A2): lector QR con historial, generador QR, calculadoras y conversores, temporizadores y pomodoro. Depende de core-scan (servicio), nunca de otro feature | Implementado |
| feature-records (NODE-PRS, NODE-DON, NODE-PLA, NODE-MAS, NODE-REG, NODE-PRE, NODE-VIA, NODE-DIA, NODE-OBJ, NODE-CIC, NODE-DES, NODE-PRC, NODE-EME, NODE-RCT, NODE-SUM, NODE-FIC) | Feature | Registros personales (A4/A5) sobre un modelo común (`life_records` + `life_record_logs`): objetos prestados, dónde guardé, plantas, mascotas, regalos, dinero prestado, viajes, diario, objetivos y hábitos; despensa, deseos y ficha de emergencia (0.9.19); recetas y menú semanal, suministros y fichaje y horas (0.9.20, con `RecordsFileProvider` solo para compartir el CSV de fichajes); y el ciclo menstrual (`cycle_days`). Sin dependencias de otros feature | Implementado y probado (sin dispositivo) |
| core-cleandroid (NODE-CLN) | JVM | CleanDroid: rutas validadas, motor de políticas DenyByDefault, duplicados por tamaño y SHA-256, plan que conserva una copia, tamaños, revisión con deshacer, lote desmarcable, historial | Implementado y probado |
| feature-cleandroid (NODE-CLN) | Feature | CleanDroid: análisis en solo lectura (espacio, categorías, apps con «Acceso de uso», grandes, APK, duplicados), revisión a mano e historial; única acción, la papelera del sistema. Depende de core-cleandroid, nunca de otro feature | Implementado (sin dispositivo) |
| core-iptv (NODE-IPT) | JVM | IPTV Analyzer: lector M3U/M3U8 tolerante con límites, URL de texto/OCR, duplicados, credenciales enmascaradas, anti-SSRF y diagnóstico con HttpURLConnection (HEAD/GET con Range, 4 a la vez, 3 redirecciones, cancelación) | Implementado y probado |
| feature-iptv (NODE-IPT) | Feature | Herramientas › IPTV Analyzer: importar (pegar, SAF, «Abrir con»/«Compartir» M3U, OCR), vista previa, listas cifradas en `filesDir/iptv/`, diagnóstico de listas autorizadas, favoritos, historial y exportación M3U con `IptvFileProvider`. Depende de core-iptv y core-scan, nunca de otro feature | Implementado (sin dispositivo) |
| core-devicetools (NODE-DEV) | JVM | Device Tools: comandos ADB en lista blanca con argumentos validados, IP privada, analizadores de salidas, clave ADB (formato de adbd y huella), catálogo de optimización, protegidos, plan, ejecución verificada e historial | Implementado y probado |
| feature-devicetools (NODE-DEV) | Feature | Device Tools: TV y TV Box por ADB clásico (dadb 2.0.0, Apache-2.0) con autorización en el TV; mDNS, mando, apps, archivos, captura, reinicio, optimización reversible, monitor y consola de lectura. Depende de core-devicetools, nunca de otro feature | Implementado (sin dispositivo) |
| core-finder (NODE-FND) | JVM | File Finder: comparador y detección de versiones con confianza, coincidencia (exacta, aproximada, palabras), filtros, orden, agrupación de variantes y duplicados, caché con caducidad, lector JSON propio, cliente de la API REST de GitHub tras una interfaz HTTP (límite de tasa, `Link`, `ETag`), nombres seguros, bytes mágicos, SHA-256 y archivos de sumas, seguimiento sin avisos duplicados, formato del archivo de datos | Implementado y probado (sin red real) |
| feature-finder (NODE-FND) | Feature | File Finder: búsqueda federada (GitHub + enlaces manuales), fuentes y token cifrado, guardados, seguimiento con WorkManager y notificaciones, descargas con el DownloadManager del sistema verificadas al terminar; `FinderShareActivity` (texto compartido). Depende de core-finder y core-notifications, nunca de otro feature | Implementado (sin dispositivo) |
| core-cyberlab (NODE-CYB) | JVM | CyberLab: IP privadas y subredes sin DNS, plan de barrido de la /24, limitador de concurrencia cancelable, puertos TCP de un equipo con recomendaciones, inventario (unir mDNS/rDNS, nuevos y desaparecidos), inspección de URL (IDN, @, IP literal u ofuscada…), hashes en streaming, tipo por bytes mágicos, contraseñas con SecureRandom y entropía, certificado TLS, señales de APK, diagnóstico por pasos, ping/DNS e informes Markdown/texto | Implementado y probado |
| feature-cyberlab (NODE-CYB) | Feature | Herramientas › CyberLab: red y conexión (ConnectivityManager, LinkProperties, WifiManager), inventario de la Wi-Fi con NsdManager y barrido suave, puertos de un equipo autorizado, archivos (SAF), certificado TLS, contraseñas, URL/QR, apps y APK (PackageManager con `<queries>` de LAUNCHER) e informes cifrados en `filesDir/cyberlab/` con `CyberLabFileProvider`. Depende de core-cyberlab y core-scan, nunca de otro feature | Implementado (sin dispositivo) |
| feature-settings | Feature | Ajustes, personalizar inicio, módulos, permisos, diagnóstico, copias de seguridad, seguridad | Implementado |

## Nodos principales en Inicio (0.7.1)
Inicio muestra **áreas**, no módulos: Agenda, Mi mente, Archivos, Finanzas, Trabajo, Mi garaje, Hogar, Compras, Familia, Salud, Herramientas, Automatizar e IA, más los subnodos que fijes.
Viajes y Correo están previstos y no salen hasta tener algo que funcione. El árbol completo está en [NODE_TREE.md](NODE_TREE.md).
`ModuleCatalog` sigue siendo el registro de activación, protección y diagnóstico por módulo; `NodeTree` es el registro funcional que agrupa esos módulos (y sus pestañas) en áreas y subnodos.

## Añadir un módulo
1. Crear `feature-x` con el plugin `allthis.android.feature`.
2. Registrar su `ModuleDescriptor` en `ModuleCatalog` con estado real y colgarlo como subnodo de su área en `NodeTree` (ver NODE_TREE.md).
3. Añadir la ruta y callbacks en `AllThisApp.kt`. Nunca depender de otro `feature-*`.
