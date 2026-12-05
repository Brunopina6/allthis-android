# Guía para agentes

- Leer ARCHITECTURE.md y MODULES.md antes de tocar código.
- Respetar la regla de módulos: ningún `feature-*` depende de otro.
- Diseño: los temas de `AppThemes.kt` (Salvia, Terracota, Esmeralda, Amatista, Azul, Neón y Clásico; DESIGN_SYSTEM.md). Amatista y Neón son oscuros y los aprobó el propietario el 5-dic; no añadir otros temas oscuros ni copiar la referencia 03 sin su visto bueno.
- No simular funcionalidades ni mezclar datos falsos con los del usuario (usar `isDemo`).
- No cambiar `applicationId`, claves de firma ni añadir servicios de pago sin autorización.
- No borrar datos del usuario automáticamente; las migraciones de Room no son destructivas.
- Logs sin datos sensibles.
- Antes de marcar algo como hecho: compilar, ejecutar las pruebas (TESTING.md) y actualizar PROGRESS.md y CHANGELOG.md.
- No modificar otros proyectos (REBELUM, Nexus Infinitum, Nexo).
