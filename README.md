# AllThis

Organizador personal nativo para Android: cuentas atrás con cápsulas de progreso, recordatorios y tareas, notas, calendario, bandeja «Vaciar mi mente», archivos con escáner/OCR/QR, finanzas personales (detección de gastos por avisos del banco, presupuestos, tickets y precios, suscripciones, préstamos), trabajo (turnos, horas extra, nóminas, ausencias), buscador universal, bóveda cifrada, bloqueo con huella y copias de seguridad cifradas, todo local y sin suscripción obligatoria.

> Estado: **Fase 4 – versión 0.4.0-fase4**. Ver `PROGRESS.md` para el detalle honesto de qué está hecho, probado y pendiente.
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
./gradlew test                      # las 112 pruebas
./gradlew :core-common:test :core-data:testDebugUnitTest :core-database:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Proborazzi.test.record=true
```
Capturas generadas en `app/screenshots/`.

## Documentación
ARCHITECTURE · MODULES · DESIGN_SYSTEM · ROADMAP · PROGRESS · CHANGELOG · TESTING · SECURITY · BACKUP_RESTORE · DATA_SOURCES · KNOWN_ISSUES · AGENTS
