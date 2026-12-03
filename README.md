# AllThis

Organizador personal nativo para Android: cuentas atrás con cápsulas de progreso, recordatorios y tareas, notas y calendario, todo local y sin suscripción obligatoria.

> Estado: **Fase 1 (MVP local) – versión 0.1.0-fase1**. Ver `PROGRESS.md` para el detalle honesto de qué está hecho, probado y pendiente.
> Nombre comercial pendiente de verificación de marca: no publicar en tiendas hasta completarla (ver `KNOWN_ISSUES.md`).

## Requisitos
- JDK 21 (compila a JVM 17), Android SDK 36, Gradle 8.14.3 (wrapper incluido).
- `local.properties` con `sdk.dir=/ruta/al/android-sdk`.

## Compilar
```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # firmada con clave debug SOLO para pruebas
```

## Pruebas
```bash
./gradlew :core-common:test :core-data:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Proborazzi.test.record=true
```
Capturas generadas en `app/screenshots/`.

## Documentación
ARCHITECTURE · MODULES · DESIGN_SYSTEM · ROADMAP · PROGRESS · CHANGELOG · TESTING · SECURITY · BACKUP_RESTORE · DATA_SOURCES · KNOWN_ISSUES · AGENTS
