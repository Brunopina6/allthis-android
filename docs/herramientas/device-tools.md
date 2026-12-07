# Device Tools (Herramientas › Device Tools, NODE-DEV)

Primera entrega (sin publicar). Administración de un Android TV o TV Box **de tu red local** por ADB, con la autorización que el propio TV muestra en pantalla. Prioridad: el **Ugoos SK1** del propietario, que anuncia `_adb._tcp` en el puerto 5555.

Módulos: `:core-devicetools` (JVM puro, probado) y `:feature-devicetools` (UI y conexión). Ningún `feature-*` depende de otro. **Sin probar con el Ugoos ni con ningún equipo real**: durante el desarrollo no se ha conectado a ningún dispositivo.

## Biblioteca ADB
| | |
|---|---|
| Biblioteca | [`dev.mobile:dadb`](https://github.com/mobile-dev-inc/dadb) **2.0.0** (última en Maven Central el 7-dic-2026) |
| Licencia | **Apache-2.0** («The Apache Software License, Version 2.0» en el POM; © 2021 mobile.dev inc.). Compatible con la venta de AllThis: solo exige conservar el aviso de licencia |
| Dependencias | `com.squareup.okio:okio` 2.10.0 (Apache-2.0; Gradle la sube a la 3.4.0 que ya usa AllThis) y la biblioteca estándar de Kotlin |
| Qué usamos | `Dadb.create(host, port, AdbKeyPair, connectTimeout, socketTimeout, keepAlive)`, `shell`, `execCmd` (captura en binario), `push(Source…)` (envío con progreso) e `install(File)` |
| Qué NO tiene | El **emparejamiento TLS de Android 11+** (código de 6 cifras, `adb pair`, servicio `_adb-tls-connect._tcp`): dadb 2.0.0 no implementa SPAKE2 ni STLS; solo la conexión clásica `CNXN` + `AUTH` con RSA |

**Decisión:** solo conexión clásica TCP (`adb tcpip 5555`, la que usa el Ugoos). El emparejamiento con código queda **previsto** y no se simula: los servicios `_adb-tls-connect._tcp` descubiertos se muestran con el aviso «Requiere emparejar con un código (Android 11+). AllThis aún no lo admite». Implementarlo exigiría SPAKE2 + TLS 1.3 con certificado propio, algo que hoy no ofrece ninguna biblioteca Apache/MIT madura en Android sin código nativo.

`AdbKeyPair.readDefault()` (que leería `~/.android/adbkey`) **nunca** se usa: siempre se pasa la clave propia de AllThis.

## Clasificación de capacidades
| Función | Clase (docs/HERRAMIENTAS.md) | Cómo | Estado |
|---|---|---|---|
| Descubrimiento mDNS | Nativa sin root | `NsdManager` de `_adb._tcp` y `_adb-tls-connect._tcp`; 20 s, solo cuando se pulsa «Buscar»; solo escucha anuncios | ✅ |
| Entrada manual IP:puerto | Nativa | Solo IPv4 privadas RFC 1918 (10/8, 172.16/12, 192.168/16); se rechazan públicas, loopback, enlace local, multidifusión, difusión, nombres y ceros a la izquierda | ✅ |
| Conexión y autorización | ADB autorizado | TCP clásico; el TV pregunta «¿Permitir la depuración?»; AllThis enseña la huella MD5 de su clave para compararla. Espera de autorización: 60 s | ✅ (sin probar en el Ugoos) |
| Reconexión | ADB autorizado | Si una operación falla o vence, se cierra el socket y se ofrece «Reconectar»; dadb abre una conexión nueva en la siguiente operación | ✅ |
| Varios equipos | Nativa | Alias, fabricante, modelo y versión de Android (`getprop`), estado y última conexión (`filesDir/devicetools/equipos.tsv`) | ✅ |
| Olvidar equipo | Nativa | Borra la clave de ese equipo del móvil; se explica cómo revocar en el TV (Opciones de desarrollador › Revocar autorizaciones de depuración). El historial de optimización se conserva | ✅ |
| Mando | ADB autorizado | `input keyevent` con teclas fijas (cruceta, OK, inicio, atrás, menú, reproducir/pausa, volumen ±, silencio) | ✅ |
| Teclado | ADB autorizado | `input text`, ASCII imprimible sin `%`, máx. 200, entre comillas de shell; espacios como `%s` | ✅ |
| Aplicaciones | ADB autorizado | `pm list packages -3/-s --show-versioncode` (sin versión en Android antiguo), tamaños de `dumpsys diskstats` si el fabricante los publica («No disponible» si no), buscar y ordenar | ✅ |
| Abrir / forzar detención | ADB autorizado | `monkey -p <pkg> -c LEANBACK_LAUNCHER 1` (o `LAUNCHER`); `am force-stop` con confirmación | ✅ |
| Instalar APK | ADB autorizado | Selector del sistema (SAF) → copia en la caché → en el MÓVIL `getPackageArchiveInfo` muestra paquete, versión, SHA-256 del certificado y API mínima → confirmación → `dadb.install` → la copia se borra | ✅ |
| Desinstalar | ADB autorizado | Solo apps de usuario (`pm list packages -3`), con confirmación: `pm uninstall <pkg>` | ✅ |
| Enviar archivo | ADB autorizado | Protocolo sync de ADB a `/sdcard/Download/<nombre saneado>`, con progreso y cancelación | ✅ |
| Captura | ADB autorizado | `exec:screencap -p` (PNG binario); si ≥ 99,5 % de los píxeles son negros se avisa de contenido protegido (DRM) o pantalla apagada; se guarda donde elija el usuario | ✅ |
| Reiniciar | ADB autorizado | `reboot` solo tras confirmación | ✅ |
| Optimización reversible | ADB autorizado | Ver más abajo | ✅ |
| Monitorización | ADB autorizado | CPU (`/proc/stat`, dos muestras), RAM (`/proc/meminfo`), almacenamiento (`df -k /data`), temperatura (`dumpsys thermalservice` o `thermal_zone0`); «No disponible» si el fabricante lo restringe | ✅ |
| Consola de diagnóstico | ADB autorizado | Solo lista blanca de lectura: `getprop`, `uptime`, `df -h`, `pm list packages -3/-s/-d`, `dumpsys battery/meminfo/cpuinfo/thermalservice/display/hdmi_control`. Sin shell libre | ✅ |
| Emparejamiento con código (Android 11+) | ADB autorizado | dadb no lo implementa | ⏳ Previsto |
| Asistente con IA / Ollama en el PC | PC externo | — | ⏳ Previsto |
| Complemento separado (APK aparte) | — | Mejora de aislamiento | ⏳ Previsto |
| Root, particiones, SELinux, arranque, `pm uninstall` de sistema | Root / hardware | — | ✗ Nunca |

## Optimización reversible (debloat) en modo plan
- **Inventario**: `pm list packages -s` + `pm list packages -d`, agrupado por origen (Android, Google, fabricante u otros).
- **Catálogo local versionado**: `feature-devicetools/src/main/assets/devicetools/debloat_catalog.json` (v1, 2026-12-07). Cada entrada tiene clase (`candidate`/`essential`), efecto, riesgo, **fuente** y fecha; una entrada sin fuente, con clase o riesgo desconocidos o con un nombre no válido **se descarta**.
- **Pocas entradas y bien fundadas** (todas apps independientes del código de AOSP cuya función es opcional en un TV): `com.android.retaildemo` (modo demo de tienda, packages/apps/RetailDemo), `com.android.egg` (frameworks/base/packages/EasterEgg), `com.android.dreams.basic` y `com.android.dreams.phototable` (packages/screensavers), `com.android.printspooler` (riesgo medio: deja de imprimir), `com.android.bips` (packages/services/BuiltInPrintService), `com.android.traceur` (packages/apps/Traceur), `com.android.wallpaper.livepicker` (packages/wallpapers/LivePicker) y la tienda de terceros **Aptoide TV** `cm.aptoidetv.pt` (preinstalada en muchas TV Box genéricas; solo aparece si el equipo la tiene). Ninguna se ha comprobado aún en el Ugoos.
- **Clasificación**: Protegido > catálogo (Imprescindible / Candidato) > **Desconocido**. Lo no catalogado es «desconocido», **no se puede marcar** y nunca entra en un plan.
- **Protegidos que nunca se tocan** (aunque el catálogo dijera lo contrario): lanzadores, SystemUI, ajustes, teclados e IME, red/wifi/conectividad/tethering, Bluetooth, permisos y `packageinstaller`, DRM (Widevine, PlayReady), actualizaciones y OTA, GMS/GSF, Play Store, WebView, proveedores (`com.android.providers.*`), HDMI-CEC y entradas de TV, el mando de Google TV, la búsqueda por voz, el asistente de configuración y los paquetes de plataforma de Amlogic (`com.droidlogic.*`, `com.amlogic.*`, base del SK1).
- **Plan**: por cada paquete, efecto, riesgo, fuente, **comando exacto** (`pm disable-user --user 0 <pkg>`), estado inicial y **reversión** (`pm enable <pkg>`). Lo rechazado se lista con el motivo.
- **Ejecución**: con confirmación; paso a paso; tras cada cambio se **verifica** con `pm list packages -d|-e <pkg>`; se **para en el primer error**. El ejecutor vuelve a rechazar los protegidos aunque le lleguen a mano.
- **Historial por equipo** (`filesDir/devicetools/historial-<id>.tsv`: fecha, paquete, acción, resultado) y **restaurar uno o todos** (lo que AllThis desactivó y sigue sin reactivar).
- Nada de `pm uninstall` de sistema, `pm clear`, particiones, SELinux ni arranque.

## Seguridad
- **Sin inyección de shell**: todo comando es un `ShellCommand` con constructor `internal` que solo crea core-devicetools a partir de la lista blanca (`AdbCommands`, `DiagCommand`). Cada argumento se entrecomilla para `/system/bin/sh`. Los paquetes pasan la regex `^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$`; el teclado solo ASCII imprimible; los nombres de archivo remotos se sanean. Pruebas con `;`, `&&`, `|`, `` ` ``, `$()`, comillas, saltos de línea, `..` y caracteres de ancho completo.
- **Clave ADB propia**: RSA 2048 generada en el móvil, **una por equipo**. Solo se guarda la privada (PKCS#8) cifrada con AES-256-GCM y una clave **no exportable** de Android Keystore con alias propio (`allthis-devicetools-v1`, distinto del de la bóveda) en `noBackupFilesDir/secrets` (fuera de copias). La pública se deriva al conectar.
- **Nunca** se abren puertos ni se escucha; nunca se prueban PIN o contraseñas; nunca se fuerzan emparejamientos; no hay barrido de puertos (el descubrimiento solo escucha mDNS).
- **Operaciones** en `Dispatchers.IO` con tiempo límite (30 s por comando, 60 s para autorizar, 60 min por transferencia) y cancelables: al cancelar o vencer se cierra el socket para que la llamada bloqueada termine.
- **Registros**: solo la operación y la IP enmascarada (`192.168.x.x`); nunca IP completas, claves, huellas, nombres de archivo ni salidas de comandos. La salida de la consola solo se ve en pantalla.
- **Aislamiento**: el módulo no lee ni escribe tablas de Finanzas ni la Bóveda; sus únicos datos son la lista de equipos, el historial y las claves en sus propios archivos. Aun así corre **en el mismo proceso y con el mismo UID** que el resto de AllThis; un proceso aparte con el mismo UID **no** aislaría nada (comparte archivos y Keystore). La separación real sería un **complemento firmado aparte** (otra app con otro UID): queda como mejora futura.

## Permisos del manifiesto (`feature-devicetools`)
- `INTERNET`: obligatorio para cualquier socket TCP, también en la red local. Ningún dato sale a Internet.
- `ACCESS_NETWORK_STATE`.
- mDNS con `NsdManager`: sin permisos extra con `targetSdk` 36. Si Android exige en el futuro el permiso de red local, habrá que pedirlo.

## Qué falta y limitaciones reales
- **Sin probar con el Ugoos SK1 ni con ningún TV**: la autorización, `screencap`, `diskstats`, `thermalservice` y el catálogo dependen del firmware.
- Emparejamiento con código de Android 11+: previsto (dadb no lo implementa).
- La lista de apps muestra el nombre del paquete, no el nombre visible (leerlo exigiría `aapt` o `dumpsys` por app).
- La captura de contenido protegido sale negra por diseño de Android: solo se avisa.
- Si el TV cambia de IP (DHCP), hay que añadirlo de nuevo o reservar la IP en el router.
- Olvidar un equipo y volver a añadirlo crea otro historial (el anterior se conserva en el móvil).

## Pruebas
- `core-devicetools` (31): CommandBuilderTest (8, incluida la inyección y un separador POSIX que comprueba que el texto entrecomillado da exactamente un argumento), LanAddressTest (4), ParsersTest (6, salidas sintéticas de `pm list`, `getprop`, `dumpsys package`, `diskstats`, `meminfo`, `/proc/stat`, `df`, `thermalservice`), AdbKeysAndDevicesTest (2, formato de clave de adbd y huella), MiniJsonTest (1), DebloatTest (10: ningún protegido como candidato ni aunque el catálogo lo diga, el catálogo real de assets es coherente, desconocido nunca se desactiva, plan, aplicar-verificar-restaurar, parada en el primer error, estado que no cambia, conexión perdida, ejecutor que rechaza protegidos) con un `AdbExecutor` falso.
- `core-common`: DeviceToolsNodeTest.
- `app`: DeviceToolsScreenshotTest → `app/screenshots/101_device_tools.png` (pantalla real sin equipos).
