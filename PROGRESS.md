# Progreso

Leyenda: ✅ implementado y probado automáticamente · 🟡 implementado, verificado sólo en compilación/capturas · ⏳ pendiente · ⛔ bloqueado

## Fase 1
| Área | Estado | Notas |
|---|---|---|
| Matemática de cuenta atrás y progreso | ✅ | CountdownMathTest |
| Recurrencia (bisiestos, día 31, DST, ciclos perdidos) | ✅ | RecurrenceTest |
| Política de ciclos (detener/posponer/gracia 24 h) | ✅ | EventRepositoryTest con Room real |
| Repositorio de eventos, avisos sin duplicados | ✅ | EventRepositoryTest |
| Búsqueda sin acentos y con meses | ✅ | EventRepositoryTest |
| Tareas (completar reversible) | ✅ | EventRepositoryTest |
| Pantallas Inicio, Cuentas, Detalle, Editor, Calendario, Perfil, Recordatorios | 🟡 | Capturas Roborazzi en `app/screenshots/` |
| Notas | 🟡 | Compila; recorrido manual pendiente |
| Programación de alarmas, receptores, pantalla completa | 🟡 | Compila; **no probado en dispositivo/emulador** |
| Reprogramación tras reinicio/cambio de hora | 🟡 | Igual |
| APK debug | ✅ | `app/build/outputs/apk/debug/app-debug.apk` |
| APK release (minify + shrink) | ✅ | (Fase 1: 2,2 MB; ver Fase 2 para las APK actuales), firmada con clave debug sólo para pruebas; no arrancada en dispositivo |
| Repositorio GitHub | ✅ | Privado: Brunopina6/allthis-android |
| Verificación de marca «AllThis» | ⏳ | Necesaria antes de publicar |

## Fase 2 (0.2.0-fase2)
| Área | Estado | Notas |
|---|---|---|
| Base de datos v2 con migración no destructiva 1→2 | ✅ | MigrationTest (Room MigrationTestHelper) |
| Almacén de archivos: copia por bloques, SHA-256, deduplicado, borrado sólo sin referencias | ✅ | Phase2DataTest |
| Documentos: importar, enlaces, categorías, favoritos, caducidad con tarea «Renovar» | ✅ | Phase2DataTest |
| OCR local (ML Kit empaquetado) en WorkManager, PDF hasta 15 páginas | 🟡 | Estado pendiente/reintento probado; el reconocimiento real **no probado en dispositivo** |
| Escáner de documentos y lector QR (Google Play Services, sin permiso de cámara) | 🟡 | Compila; requiere dispositivo con Play Services |
| QR seguro: nunca se abre solo; sólo http/https tras confirmar, aviso en http | ✅ | Phase2LogicTest (clasificación) |
| Bandeja «Vaciar mi mente»: dividir, clasificar por reglas (fechas/horas en español), convertir a tarea/nota/enlace, archivar | ✅ | Phase2LogicTest + Phase2DataTest |
| Dictado por voz en la bandeja | 🟡 | Usa el reconocedor del sistema; no probado en dispositivo |
| Recibir contenido compartido (ACTION_SEND / SEND_MULTIPLE, máx. 50, sólo content://) | 🟡 | Captura 18; intents reales no probados en dispositivo |
| Calendario: mes, semana, día, agenda, «Hoy» | 🟡 | Capturas 04, 14, 15 |
| Exportar/importar .ics (RFC 5545, sin duplicados al reimportar) | ✅ | Phase2LogicTest + Phase2DataTest |
| Notas con carpetas | 🟡 | Compila; capturas |
| Buscador universal FTS4: por tipo, sin acentos, meses/años, tolerancia a erratas, sugerencias, historial local | ✅ | Phase2DataTest + captura 16 |
| Cuenta atrás de Inicio unificada con la lista (días completos) | ✅ | |
| APK debug | ✅ | `app/build/outputs/apk/debug/` (por ABI + universal) |
| APK release | ✅ | `app/build/outputs/apk/release/app-arm64-v8a-release.apk` (15 MB), universal 45 MB; no arrancada en dispositivo |
