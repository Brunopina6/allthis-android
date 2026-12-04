# Changelog

## 0.3.0-fase3 – 2026-12-04
- Nuevo `core-security`: cifrado por bloques AES-256-GCM (SecureStream), Android Keystore (SecretStore, VaultCipher), huella/PIN (DeviceAuth), sesión de desbloqueo.
- Nuevo `core-backup`: copia completa cifrada con contraseña de recuperación, verificación entera antes de restaurar, copia previa para deshacer, recuperación tras interrupción, copias automáticas (WorkManager), carpeta adicional con rotación, exportar con el selector del sistema (Drive incluido).
- Copia de Google de Android limitada a la última copia cifrada; oferta de restauración en Inicio tras reinstalar.
- Base de datos v3 (`documents.vault`), migración 2→3 no destructiva.
- Bóveda privada en Archivos: mover/sacar documentos, cifrado de archivo y textos, fuera del buscador.
- Bloqueo de AllThis con huella, módulos protegidos, ventana segura; nunca bloquea al usuario si el teléfono pierde su bloqueo de pantalla.
- Pantallas «Copias de seguridad» y «Seguridad y privacidad»; centro de permisos ampliado.
- Tema AppCompat y MainActivity FragmentActivity (necesarios para el diálogo de huella).
- 72 pruebas automáticas.

## 0.2.0-fase2 – 2026-12-04
- Base de datos v2 (migración manual 1→2 sin pérdida): archivos, documentos, bandeja, índice FTS4 e historial de búsqueda; carpeta en notas.
- Nuevo nodo `core-scan`: escáner de documentos y lector QR de Play Services, OCR local con ML Kit (texto e PDF) en segundo plano.
- Nuevo `feature-documents` (Archivos): importar, escanear, QR, enlaces, filtros, vista previa (imagen/PDF), compartir/abrir/exportar, caducidad con recordatorio, texto OCR.
- Nuevo `feature-inbox` («Vaciar mi mente»): captura rápida y por voz, división en ideas, sugerencias por reglas, convertir, archivar y restaurar.
- Recepción de contenido compartido desde otras apps («Guardar en AllThis»).
- Calendario con vistas semana y día, botón «Hoy», exportar/importar `.ics`.
- Buscador universal reescrito: FTS, filtros por tipo, corrección de erratas, sugerencias, historial.
- Notas con carpetas. Inicio usa el mismo cálculo de días que la lista de Cuentas.
- APK divididas por ABI (el OCR offline añade ~11 MB nativos por ABI).
- 53 pruebas automáticas.

## 0.1.0-fase1 – 2026-12-03
- Proyecto multi-módulo creado (Kotlin 2.2.21, AGP 8.13.2, compileSdk 36, minSdk 26).
- Sistema de diseño blanco cálido / verde salvia / pastel con cápsulas animadas.
- Cuentas atrás: lista (Mis eventos / Próximos / Completados), detalle con cápsula grande, editor completo (fecha/hora, recurrencia, avisos predefinidos y personalizados, modo aviso/alarma, sonido, vibración, icono, color, foto).
- Alarmas exactas con reprogramación en arranque, cambio de hora/zona y actualización; mantenimiento cada 12 h.
- Recordatorios/tareas, notas, calendario mes + agenda, búsqueda global, panel «Necesita tu atención».
- Ajustes: tema, personalizar Inicio, módulos, permisos con guía para Xiaomi/MIUI, diagnóstico local.
- Datos de ejemplo marcados `isDemo` y eliminables.
- Corrige error fatal de lint: se elimina el inicializador por defecto de WorkManager (la app usa Configuration.Provider).
- 34 pruebas automáticas (unitarias, Room en memoria con Robolectric, capturas Roborazzi).
