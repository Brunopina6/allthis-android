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
