# Módulos

| Módulo | Tipo | Responsabilidad | Estado |
|---|---|---|---|
| core-common | JVM | CountdownMath, Recurrence, AlertOffset, CyclePolicy, DateText, TextNormalizer, ModuleCatalog | Implementado y probado |
| core-designsystem | Android/Compose | Tema, colores pastel, tipografía, logo, tarjetas, inputs, cápsulas horizontal/vertical, confeti | Implementado |
| core-database | Android | Room v2: events, event_alerts, event_cycles, tasks, notes (+folder), diagnostic_log, stored_files, documents, inbox_items, search_index (FTS4), search_history. Migración 1→2 manual. Esquemas en `schemas/` | Implementado y probado |
| core-data | Android | Modelos, repositorios (eventos, tareas, notas, documentos, bandeja, búsqueda FTS, ICS), FileStore, SearchIndexer, AlertPlanner, preferencias, DemoSeeder | Implementado y probado |
| core-security | Android | SecureStream (AES-256-GCM por bloques), SecretStore/VaultCipher (Keystore), DeviceAuth (huella/PIN), UnlockSession | Implementado y probado |
| core-backup | Android | BackupEngine (exportar/verificar/restaurar/deshacer), AutoBackup + BackupWorker, ajustes de copia | Implementado y probado |
| core-scan | Android | Escáner de documentos y QR (Play Services), OCR ML Kit, OcrWorker | Implementado (sin prueba en dispositivo) |
| core-notifications | Android | Canales y publicación de notificaciones (visibilidad privada + versión pública) | Implementado |
| core-alarms | Android | AlarmManager, receptores, AlarmActivity, MaintenanceWorker | Implementado (sin prueba en dispositivo) |
| feature-dashboard | Feature | Inicio: Hoy, Próximos eventos, evento fijado, rejilla de módulos, buscador universal, atención | Implementado |
| feature-countdown | Feature | Lista, detalle y editor de cuentas atrás (avisos, recurrencia, icono, color, foto) | Implementado |
| feature-reminders | Feature | Tareas/recordatorios por secciones con editor | Implementado |
| feature-notes | Feature | Notas en rejilla, favoritas, búsqueda, editor | Implementado |
| feature-calendar | Feature | Mes, semana, día y agenda con recurrencias; exportar/importar .ics | Implementado |
| feature-inbox | Feature | «Vaciar mi mente» e importación de contenido compartido | Implementado |
| feature-documents | Feature | Archivos: escanear, importar, QR, enlaces, detalle, caducidad, OCR, bóveda | Implementado |
| feature-settings | Feature | Ajustes, personalizar inicio, módulos, permisos, diagnóstico, copias de seguridad, seguridad | Implementado |

## Catálogo visible en Inicio
Implementados: Cuentas, Recordar, Notas, Calendario, Bandeja / Vaciar mi mente, Archivos.
Planificados con insignia «Pronto» y hoja informativa honesta (no simulan funcionalidad): Finanzas, Familia, IA.

## Añadir un módulo
1. Crear `feature-x` con el plugin `allthis.android.feature`.
2. Registrar su `ModuleDescriptor` en `ModuleCatalog` con estado real.
3. Añadir la ruta y callbacks en `AllThisApp.kt`. Nunca depender de otro `feature-*`.
