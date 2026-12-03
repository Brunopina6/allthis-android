# Pruebas

## Automáticas (34)
| Suite | Nº | Qué cubre |
|---|---|---|
| `core-common` CountdownMathTest | 8 | progreso acotado, nunca 100 % antes del objetivo, etapas, restante |
| `core-common` RecurrenceTest | 12 | anual/mensual/semanal, 29-feb, día 31, DST, ciclos perdidos, CyclePolicy |
| `core-data` EventRepositoryTest | 10 | evento anual con 5 avisos que se reinicia al detener y conserva avisos; posponer no avanza; gracia de 24 h idempotente; desactivar alarmas no borra; único → completado; sin avisos duplicados; editar no vacía la cápsula; cumpleaños pasado; tareas; búsqueda |
| `app` ScreenshotTest | 4 | Inicio vacío, recorrido completo, editor, tareas y notas (Roborazzi, SDK 35, gráficos NATIVE) |

```bash
./gradlew :core-common:test :core-data:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Proborazzi.test.record=true
```

## Manuales pendientes (requieren dispositivo)
1. Alarma con pantalla bloqueada y en Doze; sonar, detener, posponer.
2. Reinicio del teléfono con eventos futuros → los avisos siguen.
3. Cambio de zona horaria / hora manual.
4. Revocar «Alarmas y recordatorios» → fallback inexacto y aviso en Permisos.
5. MIUI/HyperOS: autoarranque y ahorro de batería.
6. TalkBack y tamaño de fuente 200 %.
