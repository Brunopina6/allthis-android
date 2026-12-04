# Pruebas

## Automáticas (72)
| Suite | Nº | Qué cubre |
|---|---|---|
| `core-common` CountdownMathTest | 8 | progreso acotado, nunca 100 % antes del objetivo, etapas, restante |
| `core-common` RecurrenceTest | 12 | anual/mensual/semanal, 29-feb, día 31, DST, ciclos perdidos, CyclePolicy |
| `core-data` EventRepositoryTest | 10 | evento anual con 5 avisos que se reinicia al detener y conserva avisos; posponer no avanza; gracia de 24 h idempotente; desactivar alarmas no borra; único → completado; sin avisos duplicados; editar no vacía la cápsula; cumpleaños pasado; tareas; búsqueda |
| `core-common` Phase2LogicTest | 6 | ICS ida y vuelta (plegado, escapes, RRULE, VALARM), clasificador y divisor de capturas, Damerau-Levenshtein, QR |
| `core-database` MigrationTest | 1 | migración 1→2 conservando datos |
| `core-data` Phase2DataTest | 6 | deduplicado SHA-256 y borrado seguro, OCR pendiente, caducidad → tarea, conversión de la bandeja, ICS sin duplicados, búsqueda FTS con erratas/sugerencias/historial |
| `app` Phase2ScreenshotTest + ShareScreenshotTest | 6 | bandeja, archivos, detalle y caducidad, calendario semana/día, buscador, añadir, compartir |
| `core-security` SecureStreamTest | 7 | cifrado por bloques, contraseña errónea, truncado, alteración, reordenación, clave directa, política de contraseña |
| `core-backup` BackupEngineTest | 6 | ver BACKUP_RESTORE.md |
| `core-database` MigrationTest | +2 | v2→v3 y v1→v3 |
| `app` Phase3ScreenshotTest | 4 | copias, seguridad, bóveda, bloqueo sin bloqueo de pantalla |
| `app` ScreenshotTest | 4 | Inicio vacío, recorrido completo, editor, tareas y notas (Roborazzi, SDK 35, gráficos NATIVE) |

```bash
./gradlew :core-common:test :core-data:testDebugUnitTest :core-database:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Proborazzi.test.record=true
```

## Manuales pendientes (requieren dispositivo)
1. Alarma con pantalla bloqueada y en Doze; sonar, detener, posponer.
2. Reinicio del teléfono con eventos futuros → los avisos siguen.
3. Cambio de zona horaria / hora manual.
4. Revocar «Alarmas y recordatorios» → fallback inexacto y aviso en Permisos.
5. MIUI/HyperOS: autoarranque y ahorro de batería.
6. TalkBack y tamaño de fuente 200 %.
7. Escanear un documento de varias páginas → PDF guardado y OCR completado; buscar una palabra del texto.
8. Leer un QR con URL http y https → confirmación y aviso; QR de texto/Wi-Fi → sólo copiar/guardar.
9. Compartir desde Galería (varias fotos) y desde el navegador (enlace) → «Guardar en AllThis».
10. Dictado en «Vaciar mi mente».
11. Exportar .ics e importarlo en Google Calendar; importar un .ics externo.
12. Activar bloqueo con huella; salir y volver tras el tiempo elegido; probar con PIN (diálogo del sistema no debe re-bloquear).
13. Bóveda: mover un PDF y una foto, ver, compartir, sacar; comprobar que no aparecen en el buscador.
14. Copia automática con carpeta en tarjeta SD; rotación de copias.
15. `adb shell bmgr backupnow com.allthis.app`, desinstalar, reinstalar → oferta de restauración en Inicio con la contraseña.
16. Exportar copia a Google Drive y restaurarla en otro teléfono.
