# AllThis

Organizador personal nativo para Android: cuentas atrás con cápsulas de progreso, recordatorios y tareas, notas, calendario, bandeja «Vaciar mi mente», archivos con escáner/OCR/QR, finanzas personales (detección de gastos por avisos del banco, presupuestos, tickets y precios, suscripciones, préstamos), trabajo (turnos, horas extra, nóminas, ausencias), movilidad (gasolineras con precios oficiales, puntos de recarga, calculadora, garaje con ITV, seguro y mantenimiento), lista de la compra inteligente con aviso al salir de casa, recordatorios por ubicación, buscador universal, bóveda cifrada, bloqueo con huella y copias de seguridad cifradas, todo local y sin suscripción obligatoria.

> Estado: **versión 0.9.0-a2** (bloque A2: lector y generador de QR, calculadoras y conversores, temporizadores y pomodoro; antes, bloque A1: modo sencillo, recordatorios que insisten, rutinas, «¿cuándo fue la última vez?», gestiones pendientes y resumen diario; sobre la arquitectura de nodos de la 0.7.1, ver `NODE_TREE.md`, y la IA local opcional de la 0.7.0). Ver `PROGRESS.md` para el detalle honesto de qué está hecho, probado y pendiente.
> Nombre comercial pendiente de verificación de marca: no publicar en tiendas hasta completarla (ver `KNOWN_ISSUES.md`).

## Requisitos
- JDK 21 (compila a JVM 17), Android SDK 36, Gradle 8.14.3 (wrapper incluido).
- `local.properties` con `sdk.dir=/ruta/al/android-sdk`.

## Compilar
```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/ (APK por ABI + universal)
./gradlew :app:assembleRelease      # firmada con clave debug SOLO para pruebas
```

## Pruebas
```bash
./gradlew test                      # las 142 pruebas
./gradlew :core-common:test :core-data:testDebugUnitTest :core-database:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Proborazzi.test.record=true
```
Capturas generadas en `app/screenshots/`.

## Versiones
Cada versión funcional se publica como pre-release en GitHub Releases (repositorio privado) con las APK por ABI, notas y SHA-256: ver `.github/workflows/android.yml` y `docs/releases/`. Todas se firman con la misma clave de pruebas para poder actualizar sin desinstalar.

## Documentación
ARCHITECTURE · MODULES · DESIGN_SYSTEM · ROADMAP · PROGRESS · CHANGELOG · TESTING · SECURITY · BACKUP_RESTORE · DATA_SOURCES · KNOWN_ISSUES · AGENTS
