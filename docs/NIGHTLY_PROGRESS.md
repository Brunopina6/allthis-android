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

