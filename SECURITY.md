# Seguridad y privacidad

- Todos los datos se guardan localmente (Room + DataStore). Sin red, sin analíticas, sin cuentas.
- `android:allowBackup="false"` y reglas de extracción que excluyen todo: los datos no salen por la copia de Google sin consentimiento.
- Notificaciones con visibilidad privada y versión pública sin detalles en la pantalla de bloqueo.
- Registro de diagnóstico local sin títulos ni contenido del usuario; nunca se envía.
- Las fotos de eventos se copian y reducen a 1600 px en el almacenamiento privado de la app.
- PendingIntent siempre `FLAG_IMMUTABLE`; receptores no exportados salvo los del sistema necesarios.
- Nunca se borran datos de usuario automáticamente; los ejemplos van marcados `isDemo`.
- Release con minify/shrink. Firma de producción pendiente: **no** se ha cambiado applicationId ni creado claves.
- Pendiente (Fase 3): cifrado de base de datos y bloqueo biométrico.
