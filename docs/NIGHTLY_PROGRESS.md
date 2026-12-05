# Progreso de la sesión nocturna (2026-12-05)

Sesión autónoma que sigue el prompt nocturno (orden de la sección 21). El móvil está desconectado, así que **nada de esta sesión se ha probado en el dispositivo real**.

Leyenda: Implementado · Compilado · Probado automáticamente · Probado visualmente (captura revisada) · Probado en dispositivo real · Pendiente de verificación.

## Punto de partida
- 01:16. Rama `main` sin cambios locales salvo `docs/TRASPASO_CODEX.md`. Último commit: `f22901d`, sobre la versión 0.8.0-a1 (`dac7b78`).
- La CI de Linux está en verde con `dac7b78`.
- No hay otra sesión subiendo a `main`. Aun así, antes de cada push se hace `git pull --rebase`.

## Bloques
(Se actualiza al terminar cada bloque.)

### Bloque 0: auditoría de las pruebas en Windows (01:16–01:22)
- **MigrationTest.** Causa comprobada leyendo el bytecode de la librería: `SupportSQLiteDriver.open` (androidx sqlite-framework-android 2.6.1) compara `substringAfterLast('/')` con el nombre de la base de datos. Robolectric en Windows da rutas con `\`, de ahí el error «configured to open a database named 'mig5.db' but 'C:\…\mig5.db' was requested».
  - Es un problema de la librería en Windows: Android y Linux usan `/`.
  - La prueba **no se desactiva**. La referencia es la CI de Linux.
- **BackupEngineTest.** Error real de portabilidad, **corregido**:
  - `BackupEngine.relativeToFiles` suponía `/` como separador. Con rutas de Windows, la foto se descartaba de la copia.
  - Ahora normaliza con `File.separatorChar`, que en Android es `/`, así que en Android se comporta igual.
- **Pruebas:**
  - Probado automáticamente: la batería completa en Windows. Solo fallan los 10 casos de MigrationTest (esperado); BackupEngineTest pasa entero.
  - Probado en dispositivo real: no.
- Documentado en KNOWN_ISSUES.md y TESTING.md.

### Bloque A2: herramientas sin conexión (01:22–01:55), versión 0.9.0-a2 (versionCode 11)
- **Implementado y compilado:**
  - módulo `feature-tools` con lector QR, historial y favoritos, generador QR (8 tipos), calculadoras y conversores, y temporizadores y pomodoro;
  - base de datos v8 (`qr_history`, `tool_timers`);
  - ZXing core 3.5.3 para generar los QR.
- **Errores encontrados y corregidos durante el bloque:**
  - las conversiones salían con demasiados decimales: ahora se muestran con 6 cifras significativas;
  - los números muy grandes salían en notación «1E+15», que la calculadora leía como el número e: ahora se escriben «1,5×10^15» y se pueden seguir usando;
  - el aviso de un temporizador ofrecía «Posponer», que lo dejaba descuadrado: ahora no se ofrece y el aviso abre Temporizadores.
- **Decisiones:**
  - el aviso de fin es una tarea con dueño, para reutilizar la alarma ya probada;
  - las contraseñas Wi-Fi se muestran ocultas y se copian como dato sensible;
  - el historial no se recorta solo (no se borran datos automáticamente);
  - el FileProvider es propio del módulo, para no depender de `feature-documents`.
- **Pruebas:**
  - Probado automáticamente en Windows: QrCodesTest 10/10, CalculatorsTest 8/8, TimersTest 2/2, A2DataTest 11/11, NodeTreeTest 9/9 y el resto de la batería en verde. Fallan solo los 12 casos de MigrationTest, el fallo conocido del entorno; incluyen los nuevos v7→v8 y v1→v8.
  - Comprobado por script que el SQL de la migración 7→8 es idéntico al esquema 8 exportado por Room.
  - Probado visualmente: capturas 70–75 revisadas (diseño blanco cálido, salvia y pastel). La contraseña del ejemplo no aparece en el historial.
  - Probado en dispositivo real: **no** (móvil desconectado).
- **APK de prueba:** `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` (`com.allthis.app.debug`, 0.9.0-a2-debug).
- **Pendiente de A2:** QR desde fotos de la galería, monedas, PDF e imágenes, grabadora y traductor.

- **CI de A2 (run 47457365085): en rojo.** Fallaron las dos pruebas nuevas de MigrationTest (v7→v8 y v1→v8) con SQLiteException. Causa: sus INSERT habían perdido las comillas simples al escribirlos desde un script. **No era un fallo de la migración.** Corregido en un commit aparte; antes de subirlo se ensayó en SQLite (Node 24): esquema 7 → datos → V8_SQL → datos nuevos.

### Bloque A3 (primera parte): avisos escalonados de ITV y seguro (02:00–02:30), versión 0.9.1-a3 (versionCode 12)
- **Implementado y compilado:**
  - `Expiry` en `core-organize`, con las etapas de aviso: 6, 3, 2 y 1 mes, 15 y 7 días, 2 días, el día antes y el mismo día, a las 10:00;
  - plan de la ITV con todas las etapas; plan del seguro desde 1 mes antes;
  - `GarageRepository`: un solo recordatorio con dueño por vehículo y vencimiento, que avanza de etapa. «Hecho» pasa a la siguiente etapa. Si se cambia la fecha, se recalcula. Si ya no quedan etapas, queda en la fecha de vencimiento sin sonar;
  - `MaintenanceWorker` (cada 12 h) adelanta las etapas pasadas sin atender.
- **Sin cambios en la base de datos.**
- **Decisión:** no crear 9 tareas sueltas por vehículo, que llenarían Recordatorios; un solo recordatorio que se mueve.
- **Error durante el bloque:** una lambda llamaba a una función suspend y no compilaba. Corregido con una función privada.
- **Pruebas:**
  - Probado automáticamente en Windows: ExpiryTest 4/4, A3DataTest 6/6 y Phase5DataTest 8/8. El resto de la batería en verde, salvo los 12 casos de MigrationTest del fallo conocido de Windows.
  - Probado en dispositivo real: **no** (móvil desconectado).
- **Añadido después (02:30–02:45):** mantenimiento por km. Al anotar kilómetros, el aviso de un mantenimiento se adelanta si faltan menos de 500 km para el siguiente. Pasa una sola vez y solo cuenta el último de cada tipo. Probado automáticamente: A3DataTest 8/8, Phase5DataTest 8/8.
- **Pendiente de A3:** aparcamiento por Bluetooth, coste por km, documentación con OCR y trayectos.

- **CI de Linux en verde** con `96f721e` (run 47458747995): pasa toda la batería, incluidas las migraciones v7→v8 y v1→v8.
- **Pre-release:** no se publica. A2 y A3 están a medias y el prompt solo permite pre-releases de bloques completos. La CI la publicaría firmada con la clave de pruebas si existiera `docs/releases/v<versión>.md`.
- **CI de `b6f0684` (incluye el mantenimiento por km):** la primera ejecución se quedó colgada en «Pruebas» casi 2 horas, superando el límite de 60 min, sin registros. Era un fallo del ejecutor de GitHub: en local las pruebas de `:app` pasan en menos de 2 min. Se canceló y se relanzó la misma ejecución (47461219968): **en verde**.
- **APK de prueba local:** `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` (`com.allthis.app.debug`, 0.9.1-a3-debug, versionCode 12). SHA-256 `5d7dae79a6b84b1f205052f4526ca21a78b1dc2c24e137216b4324fafd802444`. Es una APK de depuración para pruebas, no una actualización de producción.

### Prueba en el Redmi (5-dic, 10:53–10:58), a petición del propietario
- Instalada la APK de prueba 0.9.1-a3 con `adb install -r` sobre `com.allthis.app.debug`, que estaba en 0.7.1-nodos (versionCode 9). **No se desinstaló nada.** La app real `com.allthis.app` sigue en 0.6.0-fase6, sin tocar.
- **Migración en dispositivo real:** la base de datos pasó de v6 a v8 (dos migraciones seguidas): `user_version` 8, las 7 tareas conservadas e `integrity_check` correcto. Solo se leyeron versión y recuentos; la copia local se borró.
- Arranque sin errores de la app en el registro (solo avisos del sistema MIUI).
- **Probado visualmente en el móvil:**
  - Inicio con las tareas de prueba;
  - Herramientas con sus cuatro subnodos;
  - calculadora: 12×(3+4) = 84;
  - Temporizadores vacío, con el aviso de que falta el permiso de alarmas exactas;
  - generador de QR: formulario Wi-Fi y QR de example.org generado al momento, sin guardar.
- Observación: en la calculadora, «=» y «Copiar» quedan bajo la barra de navegación hasta desplazar. Se puede llegar desplazando, así que no es un error; queda como mejora de diseño.
- No se crearon datos, ni se hicieron capturas fuera de AllThis, ni se tocaron ajustes. El volcado de pantalla temporal del móvil se borró.
- **Pendiente en el móvil:** escanear con la cámara, compartir la imagen, sonido de un temporizador con la app cerrada (requiere crear uno; pedirlo al propietario), avisos de ITV (requieren un vehículo) y «Hecho» en «Prueba de aviso 3».

### Segunda prueba en el Redmi (5-dic, 11:00–11:20), con datos de prueba autorizados por el propietario
- **Datos creados (app de prueba):** temporizador «Prueba» (1 min) y vehículo «Coche de prueba» (gasolina, ITV 1-6-2027, seguro 3-1-2027).
- **Permiso concedido a petición del propietario:** alarmas exactas solo para `com.allthis.app.debug` (`appops set … SCHEDULE_EXACT_ALARM allow`). La app real no se ha tocado.
- **Primer intento del temporizador:** la alarma saltó a las 11:04:49, unos 40 s tarde porque no había permiso de alarmas exactas. MIUI no dejó arrancar la app («proc frequent died»), porque se había matado a mano con `am kill`: el fallo venía de cómo se hizo la prueba, no de AllThis. Durante ese intento, un toque cayó por error en «Eliminar»; el diálogo no se confirmó y no se borró nada.
- **Segundo intento** (con permiso, app en segundo plano con Inicio): alarma exacta a las 11:10:18 y notificación «Temporizador: Prueba» (importancia alta, solo «Hecho»).
  - «Hecho» en la app reinicia el temporizador, quita el aviso y no deja tareas sueltas.
  - Que suene de verdad lo tiene que confirmar el propietario: por adb no se puede oír.
- **Garaje:** recordatorios en la etapa correcta (ITV a 3 meses, 1-3-2027 10:00; seguro a 15 días, 19-12-2026 10:00), con alarmas exactas programadas. Aparecen en Recordatorios › Próximas.
- **«Prueba de aviso 3»:** marcada como hecha desde Recordatorios (su notificación ya no estaba en la barra).
- **Compartir QR:** abre el menú de Android (ChooserActivity), se cerró sin enviar nada; el PNG compartido es válido (528×528).
- **Encontrado y corregido:**
  - Mi garaje seguía anunciando «Pronto: Avisos de ITV configurables · Mantenimiento por km», que ya están hechos;
  - la campana de los recordatorios no tenía nombre para TalkBack;
  - en Herramientas, el final de la pantalla quedaba bajo la barra de navegación.
- No se hicieron capturas de la cortina ni del menú de compartir, ni se leyeron notificaciones de otras apps.
- **Pendiente:**
  - escanear con la cámara: el propietario puede apuntar el Redmi a un QR en la pantalla del PC;
  - en MIUI, si la app se cierra a la fuerza o MIUI la mata, los avisos pueden perderse si AllThis no tiene «Inicio automático». Conviene documentarlo para el usuario.

### 0.9.2-a2b: QR desde una foto (11:25–11:45), versionCode 13
- **Implementado y compilado:** `QrImageReader` (core-scan, ZXing: QR, Data Matrix, Aztec, PDF417, EAN, UPC, Code 128/39, ITF; normal e invertido) y `ImageCodeReader` (carga reducida a 1600 px con EXIF). El lector de QR tiene «Desde una foto» con el selector de fotos de Android, sin permisos. La foto no se copia ni se guarda.
- **Probado automáticamente:** QrImageReaderTest 5/5, QrCodesTest 10/10 y NodeTreeTest 9/9. El resto de la batería en verde salvo MigrationTest, el fallo conocido de Windows.
- **Probado visualmente:** captura 70 regenerada y revisada.
- **Probado en dispositivo real:** no; el Redmi se desconectó a las 11:20.

### 0.9.3 (5-dic, mediodía): copias y sonido de los temporizadores, a partir de lo que vio el propietario
- **Lo que vio el propietario:**
  - el temporizador de prueba de las 11:10 no se oyó;
  - tras hacer una copia y restaurar, no volvieron los cumpleaños de Familia (en la app real 0.6.0).
- **Sonido:** el aviso de fin usaba el canal de recordatorios (sonido de notificación, que no suena en silencio). Ahora usa el canal de alarmas (USAGE_ALARM) y suena hasta «Hecho». Probado automáticamente con 2 pruebas nuevas en ProtectedNotificationsTest; los recordatorios normales siguen igual. **Sin probar en el Redmi.**
- **Copias:**
  - las tablas de Familia sí estaban en la copia desde 0.6.0; una prueba nueva confirma que persona, cumpleaños y avisos se restauran completos;
  - causa más probable: «Exportar copia…» no actualizaba la copia interna, y «Restaurar la copia interna» devolvía una anterior;
  - corregido: exportar actualiza también la copia del móvil, el resumen enseña más tipos de datos y la restauración comprueba los recuentos de cada tabla antes de confirmar. **Sin confirmar con el propietario qué botón usó.**
- **La app real sigue en 0.6.0** y no recibe estos arreglos sin una versión firmada con la clave de pruebas, que no está en este PC. Para recuperar los cumpleaños puede usar «Deshacer la última restauración» en Copias de seguridad.
- **Pruebas:** batería completa en Windows en verde salvo MigrationTest, el fallo conocido. BackupEngineTest 8/8 y ProtectedNotificationsTest 5/5.
- **CI de Linux en verde** con `faa2f83` (run 47510694753; incluye 0.9.2 y 0.9.3).
- **Pre-release `prueba-0.9.3-debug`** publicada a petición del propietario: APK de depuración ARM64 (`com.allthis.app.debug`), SHA-256 `9c9d891ee2051c4d8dc39040b956bf2f39c6588d99b09f12073f8addffdda50f`, marcada como prueba y no oficial. No se ha tocado ninguna release anterior.
- **Probado en dispositivo real por el propietario (5-dic):** con la 0.9.3 el temporizador suena.

### 0.9.4 (5-dic, tarde): copias en Google Drive y diseño más cuidado
- **Lo que pidió el propietario:** que las copias se guarden en su cuenta de Google y que al conectar Google en otro móvil se recupere todo; mejorar el aspecto sin quitar nada ni romper otros nodos.
- **Nodo nuevo NODE-NUB (`core-cloud`):** depende de core-backup y no al revés (enganche `BackupHooks`); ningún feature depende de otro. DriveApiTest 5/5 con servidor simulado (listar con páginas, subida reanudable, errores, rotación, descarga).
- **En el Redmi (0.9.4-debug):** saludo de Inicio visible; copia manual correcta (13:12, 5 KB); sección Google Drive visible; «Conectar con Google» abre la pantalla de permiso de Google; no elegí cuenta ni di permisos; al cancelar, la app dice «Conexión con Google cancelada».
- **Sin probar:** subir y restaurar de verdad desde Drive (falta el cliente OAuth en Google Cloud).
- **Pruebas:** batería completa en Windows en verde salvo MigrationTest (fallo conocido). Capturas Roborazzi regeneradas; Phase2ScreenshotTest ahora baja hasta el final antes de tocar un acceso (el saludo empuja la rejilla).
- **CI de Linux en verde** para eb3fa39 (run 47518688312), incluida MigrationTest. Pre-release `prueba-0.9.4-debug` con la APK de prueba.
