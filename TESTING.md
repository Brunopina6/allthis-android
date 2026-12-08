# Pruebas

## Automáticas (194)

En Windows, `core-database` MigrationTest falla por una comprobación de ruta de la librería androidx.sqlite (ver KNOWN_ISSUES.md); usar Linux/CI o WSL para esa prueba. BackupEngineTest ya pasa en Windows.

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
| `core-finance` MoneyAndNotificationsTest | 8 | importes en formato español, avisos Kutxabank/Wallet/genéricos, OTP descartados, clasificación, duplicados |
| `core-finance` CalculationsTest | 8 | estadísticas y frases, presupuestos, préstamo francés, amortización anticipada, suscripciones recurrentes, horas extra |
| `core-finance` OcrParsersTest | 4 | tickets (total, líneas, peso), precios, nóminas |
| `core-bank` BankNotificationServiceTest | 4 | consentimiento y apps elegidas, activar/desactivar el componente, OTP descartado sin guardar texto, aviso repetido una vez |
| `core-database` MigrationTest | +2 | v3→v4 y v1→v4 |
| `core-data` Phase4DataTest | 8 | ingesta y duplicados, reclasificación aprendida, alertas de presupuesto, ticket enlazado, suscripción protegida, buscador y módulos bloqueados, ejemplos eliminables, duplicados no cuentan |
| `core-backup` BackupEngineTest | +1 | finanzas y trabajo cifrados, restaurados en otro teléfono |
| `app` Phase4ScreenshotTest | 5 | Finanzas (8 capturas), detección bancaria, Trabajo (4), buscador con nómina y finanzas bloqueadas, Inicio con finanzas protegidas |
| `core-alarms` ProtectedNotificationsTest | 3 | notificación visible ocultada al proteger, aviso antiguo sin extras ocultado, tarea enmascarada que conserva su texto |
| `core-database` MigrationTest | +2 | v4→v5 y v1→v5 |
| `core-mobility` MobilityTest | 8 | JSON oficial (fichero ficticio), búsqueda y orden, horarios, Overpass, calculadoras, ITV, mantenimiento, consumo, geovallas y reglas de aviso |
| `core-shopping` ShoppingTest | 3 | texto a productos y pasillos, sugerencias, coste estimado y tienda más barata |
| `core-data` Phase5DataTest | 7 | compra sin duplicados ni cambios al consultarla, repostaje enlazado al gasto del banco, recordatorios de garaje, lugares y avisos (1/hora), caché de 30 min y copia sin conexión, favoritas e historial, recarga sin conexión, buscador y demo |
| `core-location` LeaveHomeNotificationTest | 4 | aviso al salir sin acciones ni cambios en la lista, silencios (vacía, noche, apagado), compra protegida, recordatorio al llegar |
| `app` Phase5ScreenshotTest | 4 | compra, gasolineras, recarga, calculadora, garaje, vehículo, lugares |
| `core-organize` OrganizeTest | 6 | plazos de devolución y garantía, mantenimiento, horarios de toma, cumpleaños (29-feb), CSV seguro, estados tolerantes |
| `core-database` MigrationTest | +1 | v5→v6 (y la cadena v1→v6) |
| `core-data` Phase6DataTest | 6 | cumpleaños como cuenta atrás que sigue a la persona, avisos de toma en 48 h sin duplicar ni huérfanos, cita con/sin aviso, garantía y mantenimiento del hogar con gasto, plazo de devolución y gasto sin duplicar, buscador y demo |
| `app` Phase6ScreenshotTest | 4 | familia, salud, hogar, pedidos y garantías |
| `core-common` NodeTreeTest | 9 | ids y códigos únicos, dos niveles sin huérfanos, dependencias sin ciclos, cada módulo del catálogo en el árbol, destinos reales, lo previsto no se abre, permisos, aparcamiento en Mi garaje, desactivar oculta |
| `core-common` HomeTilesTest | 5 | Inicio sin áreas vacías ni previstas, entrada directa o pantalla de área, subnodo fijado, orden antiguo por módulos, área desactivada |
| `app` NodeScreenshotTest | 2 | Inicio por áreas, Mi garaje, fijar Gasolineras, Módulos por área, diagnóstico en árbol (capturas 60–64) |
| `core-organize` RecipesSuppliesClockTest | 15 | 0.9.20: ingredientes normalizados y despensa, qué puedo cocinar, lo que falta del menú; suministros en enteros (lecturas, precios, periodos, media, previsión, contador cambiado); fichaje (pausas, abierto, medianoche, semana, jornada, comprobaciones, CSV) |
| `core-data` RecordsDataTest | +6 | 0.9.20: menú semanal, lecturas validadas, fichar con el reloj, corrección y jornada, buscador, ejemplos |
| `app` RecordsScreenshotTest | +4 | 0.9.20: recetas, menú semanal, suministros y fichaje (capturas 93–96) |
| `core-cleandroid` PolicyEngineTest + DuplicatesTest + SizeFormatTest + ReviewAndHistoryTest | 29 | CleanDroid: nada protegido, ambiguo, con `..`, enlace simbólico o desconocido sale como eliminable; duplicados por contenido con archivos sintéticos, cancelación y límites; siempre se conserva una copia; tamaños; revisión con deshacer; historial sin rutas (`./gradlew :core-cleandroid:test`) |
| `core-common` CleanDroidNodeTest | 1 | CleanDroid implementado, lo previsto aparte, permisos |
| `app` CleanDroidScreenshotTest | 1 | CleanDroid sin permiso (captura 99) |
| `core-iptv` M3uParserTest, SecretsAndOcrTest, UrlPolicyTest, StreamCheckerFakeTest, StreamCheckerLocalServerTest, ChannelQueryTest | 38 | IPTV Analyzer: M3U correcto, corrupto, truncado, BOM/CRLF, atributos raros, 100.000 entradas, duplicados, OCR imperfecto, secretos fuera de toString/textos, anti-SSRF (privadas, loopback, file:/ftp:, redirecciones), HEAD→GET con Range, reintentos, 4 a la vez, cancelación; servidor local del JDK (200, 404, redirección, tiempo agotado). Sin Internet |
| `core-common` IptvNodeTest | 1 | `tools.iptv` implementado con su módulo y lo previsto aparte |
| `core-cyberlab` IpPolicyTest, SubnetAndSweepPlanTest, BoundedTest, PortScannerLocalTest, InventoryTest, UrlInspectorTest, FileToolsTest, PasswordsTest, ReportAndDiagnosisTest | 41 | CyberLab: IP privadas/públicas/CGNAT/enlace local/ULA, literales estrictos sin DNS, loopback solo con el parámetro interno; lista de IPs de la /24 (y /16 limitada, /29, /31, /32); el barrido no sale de la subred; límite de 16/32 y cancelación; puertos abiertos y cerrados con ServerSocket en 127.0.0.1 y presentación del servicio; recomendaciones; mDNS + rDNS; nuevos y ya no vistos; URL (IDN/homógrafos, @, IP literal y ofuscada, puertos, acortadores, redirecciones, invisibles); hashes con vectores conocidos y en streaming; tipo por bytes; entropía; formato del informe; diagnóstico por pasos; ping/DNS con resolutor falso; certificados; señales de APK. Sin Internet ni red real (`./gradlew :core-cyberlab:test`) |
| `core-common` CyberLabNodeTest | 1 | `tools.cyberlab` implementado, lo previsto aparte, permiso de ubicación |
| `app` CyberLabScreenshotTest | 1 | CyberLab al abrirlo (captura 103) e inspección de una URL sintética (solo revisión, en build/) |
| `app` IptvScreenshotTest | 1 | lista sintética sin contraseñas en pantalla (capturas 100–101) |
| `core-devicetools` CommandBuilderTest + LanAddressTest + ParsersTest + AdbKeysAndDevicesTest + MiniJsonTest + DebloatTest | 31 | Device Tools: comandos solo de la lista blanca y sin inyección de shell (`;`, `&&`, `|`, `` ` ``, `$()`, comillas, saltos de línea), IP privadas sí y públicas no, analizadores de `pm list`/`getprop`/`dumpsys`/`df`/`/proc` con salidas sintéticas, clave en formato de adbd y huella, ningún protegido como candidato, desconocido nunca se desactiva, plan, verificación, parada en el primer error y restauración con un ejecutor ADB falso (`./gradlew :core-devicetools:test`) |
| `core-common` DeviceToolsNodeTest | 1 | Device Tools implementado, emparejamiento TLS, IA y Ollama previstos, sin permisos de ejecución |
| `app` DeviceToolsScreenshotTest | 1 | Device Tools sin equipos (captura 101) |
| `core-finder` VersionsTest + SearchTest + GitHubTest + SafeFilesTest + FollowAndStoreTest | 43 | File Finder: comparador y detección de versiones (prefijos, prereleases, compilación, fechas, firmware ambiguo, desconocidas al final), coincidencia, filtros, orden y agrupación; JSON sintético de GitHub (campos ausentes, fechas nulas, `Link`), límite de tasa, `ETag`, búsqueda parcial, caché y cancelación; nombres seguros, bytes mágicos, SHA-256 y sumas, espacio libre, enlaces sin credenciales, firma de APK; avisos sin duplicar y archivo de datos (`./gradlew :core-finder:test`, sin red) |
| `core-common` FileFinderNodeTest | 1 | File Finder implementado; Reddit, Telegram y web previstos; permisos |
| `app` FileFinderScreenshotTest | 1 | File Finder al abrirlo (captura 102) y fuentes «No disponible» |
| `app` ScreenshotTest | 4 | Inicio vacío, recorrido completo, editor, tareas y notas (Roborazzi, SDK 35, gráficos NATIVE) |

```bash
./gradlew test   # todas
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
17. Detección de gastos: conceder «Acceso a notificaciones», marcar Kutxabank / Google Wallet, hacer una compra real y comprobar que el gasto aparece una sola vez (y como posible duplicado si avisan ambos). **Los formatos de estos avisos no se han verificado con avisos reales.**
18. Escanear un ticket real de supermercado y una nómina real: revisar los datos leídos antes de guardar.
19. Proteger Finanzas y Trabajo: comprobar Inicio, buscador y notificaciones de presupuesto/suscripción con el móvil bloqueado.
20. Alertas de presupuesto al 50/80/100 % y recordatorios de suscripciones en el teléfono.
21. Fase 5: abrir Movilidad con datos móviles o wifi → los precios oficiales se descargan (comprobar dos gasolineras con el surtidor). **No verificado: la API respondió 503 desde el entorno de desarrollo.**
22. Recarga: puntos cercanos en tu zona; comprobar potencia y conectores con la app del operador.
23. Mapa: desplazar, ampliar, tocar un punto; atribución visible.
24. Domicilio con «Usar mi ubicación»; aviso al salir de casa con «Permitir todo el tiempo» (HyperOS: sin restricción de batería). Comprobar que tocar el aviso abre la lista y no marca nada.
25. Recordatorio «al llegar» a un lugar; reiniciar el teléfono y comprobar que sigue funcionando.
26. Proteger Finanzas con una suscripción ya notificada → la notificación pasa a «Aviso protegido» al instante.
| `core-ai` AiTextTest | 8 | lectura de respuestas, fechas por reglas, inventos descartados, respaldo sin IA, <think>, enlaces, palabras clave, catálogo fijado y RAM, SHA-256 |
| `core-ai` AiAssistantTest | 4 | organizar y guardar vía Bandeja, preguntar sin datos no llama al modelo, solo datos encontrados y módulos bloqueados, mi día sin IA |
| `app` AiScreenshotTest | 2 | presentación, modelos, organizar con motor falso (capturas 57–59) |

## App de iPhone (rama `ios`)

- **Pruebas en Windows:** `./gradlew :ios-shared:desktopTest`, con `ANDROID_HOME` y `LANG=C.UTF-8`. Son 369 pruebas en la 0.8, todas en verde. Hay de datos y de pantallas: con `createComposeRule` se pulsa como una persona. Lo que toca el sistema (Vision, Llavero, EventKit, MapKit, MLX, ADB por TCP) usa dobles deterministas de `desktopMain`.
- **Compilar para iPhone:** `./gradlew :ios-shared:compileKotlinIosArm64 :ios-shared:compileKotlinIosSimulatorArm64`. Desde Windows solo se compila la parte Kotlin; Swift y MLX los compila la CI.
- **CI** (`.github/workflows/ios.yml`, macOS 26): compila la IPA sin firmar y ejecuta una prueba de uso en el iPhone simulado (`iosApp/AllThisUITests`). La IPA se descarga al PC (`ipa/<versión>/`) y no se publica.
- **Prueba que a veces falla por tiempo:** `DeviceToolsTest.flujoDePantalla` puede pasarse de los 15 s de espera cuando corre la suite entera con el PC cargado (8-dic: falló una vez entre 587 y pasó al repetir la suite y en tres vueltas sola). Si falla, repetirla sola antes de investigar.
- **Memoria:** las pruebas usan 1,5 GB (`maxHeapSize` en `ios-shared/build.gradle.kts`). Con los 512 MB por defecto, la suite tardaba unos 25 minutos y las esperas caducaban.
- **Hilos en las pruebas de escritorio:** el entorno de Compose a veces no redibuja un cambio hecho desde otro hilo.
  - Los resultados de trabajos en segundo plano se entregan por `MutableStateFlow` (ver `ui/Documents.kt`).
  - `DeviceToolsTest` espera el estado real del controlador. Su fallo explica qué operación seguía abierta y qué respondió el TV simulado.
- **Pendiente en el iPhone real (13 Pro Max, iOS 27, LiveContainer):** nada se ha probado todavía en el teléfono. Hay que comprobar:
  - permisos (cámara, fotos, calendario, ubicación, notificaciones, red local);
  - Face ID por sección;
  - botones de los avisos;
  - MapKit;
  - la descarga y la carga del modelo de IA;
  - los enlaces `allthis://` desde Atajos, sobre todo dentro de LiveContainer.
