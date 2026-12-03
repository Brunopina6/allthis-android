# Guía para agentes

- Leer ARCHITECTURE.md y MODULES.md antes de tocar código.
- Respetar la regla de módulos: ningún `feature-*` depende de otro.
- Diseño: sólo el tema blanco cálido / salvia / pastel (DESIGN_SYSTEM.md). No copiar la estética oscura de la referencia 03.
- No simular funcionalidades ni mezclar datos falsos con los del usuario (usar `isDemo`).
- No cambiar `applicationId`, claves de firma ni añadir servicios de pago sin autorización.
- No borrar datos del usuario automáticamente; las migraciones de Room no son destructivas.
- Logs sin datos sensibles.
- Antes de marcar algo como hecho: compilar, ejecutar las pruebas (TESTING.md) y actualizar PROGRESS.md y CHANGELOG.md.
- No modificar otros proyectos (REBELUM, Nexus Infinitum, Nexo).
