# Fuentes de datos

- **Datos del usuario:** introducidos manualmente, guardados en Room local.
- **Datos de ejemplo:** generados por `DemoSeeder` sólo si el usuario los pide; marcados `isDemo` y eliminables desde Ajustes. Nunca se mezclan sin marcar.
- **Fechas/zonas:** `java.time` y la base tz del sistema.
- **Sin APIs externas** en Fase 1. Cualquier fuente futura (festivos, IA) será opcional, documentada aquí y sin coste obligatorio.
