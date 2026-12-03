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
| APK release (minify + shrink) | ✅ | `app/build/outputs/apk/release/app-release.apk` (2,2 MB), firmada con clave debug sólo para pruebas; no arrancada en dispositivo |
| Repositorio GitHub | ⛔ | Token de GitHub no válido en la sesión |
| Verificación de marca «AllThis» | ⏳ | Necesaria antes de publicar |
