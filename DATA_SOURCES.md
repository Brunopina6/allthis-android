# Fuentes de datos

- **Datos del usuario:** introducidos manualmente, guardados en Room local.
- **Datos de ejemplo:** generados por `DemoSeeder` sólo si el usuario los pide; marcados `isDemo` y eliminables desde Ajustes. Nunca se mezclan sin marcar.
- **Fechas/zonas:** `java.time` y la base tz del sistema.
- **Archivos e importaciones:** sólo los que el usuario elige o comparte; se copian localmente.
- **OCR:** ML Kit Text Recognition empaquetado (offline, gratuito). **Escáner y QR:** módulos de Google Play Services (gratuitos, se descargan en el dispositivo; la imagen no sale del móvil según la documentación de Google).
- **ICS:** archivos que el usuario importa/exporta explícitamente.
- **Copias:** solo donde el usuario elige (carpeta, selector del sistema) y la copia de Google de Android si está activada en el teléfono; siempre cifradas antes.
- **Avisos bancarios (fase 4):** solo notificaciones de las apps que el usuario elige, leídas en el teléfono con su consentimiento; se guarda el importe, comercio, fecha y últimos 4 dígitos, nunca el texto.
- **Tickets y nóminas:** OCR local de las fotos/PDF que elige el usuario. Precios de supermercado: solo los de sus propios tickets.
- **Ejemplos de finanzas y trabajo:** `Phase4Demo`, con nombres «… Ejemplo», marcados `isDemo` y eliminables.
- **Sin APIs de red propias** en Fases 1–4. Cualquier fuente futura (festivos, IA) será opcional, documentada aquí y sin coste obligatorio.
