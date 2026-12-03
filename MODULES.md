# Módulos

| Módulo | Tipo | Responsabilidad | Estado |
|---|---|---|---|
| core-common | JVM | CountdownMath, Recurrence, AlertOffset, CyclePolicy, DateText, TextNormalizer, ModuleCatalog | Implementado y probado |
| core-designsystem | Android/Compose | Tema, colores pastel, tipografía, logo, tarjetas, inputs, cápsulas horizontal/vertical, confeti | Implementado |
| core-database | Android | Room v1: events, event_alerts, event_cycles, tasks, notes, diagnostic_log. Esquema exportado en `schemas/` | Implementado |
| core-data | Android | Modelos, repositorios, AlertPlanner, búsqueda, preferencias (DataStore), DemoSeeder | Implementado y probado |
| core-notifications | Android | Canales y publicación de notificaciones (visibilidad privada + versión pública) | Implementado |
| core-alarms | Android | AlarmManager, receptores, AlarmActivity, MaintenanceWorker | Implementado (sin prueba en dispositivo) |
| feature-dashboard | Feature | Inicio: Hoy, Próximos eventos, evento fijado, rejilla de módulos, búsqueda, atención | Implementado |
| feature-countdown | Feature | Lista, detalle y editor de cuentas atrás (avisos, recurrencia, icono, color, foto) | Implementado |
| feature-reminders | Feature | Tareas/recordatorios por secciones con editor | Implementado |
| feature-notes | Feature | Notas en rejilla, favoritas, búsqueda, editor | Implementado |
| feature-calendar | Feature | Mes + agenda de 90 días con recurrencias | Implementado (vistas semana/día pendientes) |
| feature-settings | Feature | Ajustes, personalizar inicio, módulos, permisos (guía Xiaomi), diagnóstico | Implementado |

## Catálogo visible en Inicio
Implementados: Cuentas, Recordar, Mi mente (notas), Eventos (calendario).
Planificados con insignia «Pronto» y hoja informativa honesta (no simulan funcionalidad): IA, Archivos.

## Añadir un módulo
1. Crear `feature-x` con el plugin `allthis.android.feature`.
2. Registrar su `ModuleDescriptor` en `ModuleCatalog` con estado real.
3. Añadir la ruta y callbacks en `AllThisApp.kt`. Nunca depender de otro `feature-*`.
