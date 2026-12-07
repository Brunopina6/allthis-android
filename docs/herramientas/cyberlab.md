# CyberLab (NODE-CYB, `tools.cyberlab`)

Herramientas › CyberLab. Sección 3.1 «Android sin root» del plan del propietario. Módulos: `:feature-cyberlab` (pantalla) y `:core-cyberlab` (lógica pura en JVM, con pruebas). Ningún `feature-*` depende de otro: usa `core-scan` (lector de QR) y `core-data`/`core-security` (clave).

**Para qué sirve:** revisar la red y los equipos PROPIOS (o aquellos para los que el usuario tiene permiso) con APIs públicas de Android, sin root.
**Qué no hace (por diseño):** explotación, pruebas o robo de contraseñas y credenciales, ataques Wi-Fi (desautenticación, captura de handshakes), evasión de protecciones, desconectar equipos, escaneo de Internet o de IP públicas, interceptar tráfico ajeno.

## Capacidades de esta entrega
| Función | Clase (docs/HERRAMIENTAS.md) | Estado |
|---|---|---|
| Estado de la red: tipo, IP/prefijo, IPv6, puerta de enlace, DNS y DNS privado, MTU (Android 10+), VPN, red medida | Nativa sin root | Hecho |
| Wi-Fi: intensidad (dBm y nivel), velocidad, banda; SSID solo con permiso de ubicación pedido al pulsar | Nativa sin root (ubicación opcional) | Hecho |
| Nivel de señal móvil (Android 9+) | Nativa sin root | Hecho |
| Ping al router o a un servidor: `/system/bin/ping -c N -W 2` sin shell; si no existe o falla, conexión TCP medida (443; 53/80 para el router). 1–10 intentos | Nativa sin root | Hecho |
| Resolución DNS A/AAAA con tiempo | Nativa sin root | Hecho |
| Diagnóstico por pasos: hay red → responde el router → DNS → HTTPS (HEAD) a un servidor elegido | Nativa sin root | Hecho |
| Inventario de la red propia: /24 de la Wi-Fi (o menor), mDNS con NsdManager (24 tipos: `_http`, `_ipp`, `_googlecast`, `_airplay`, `_adb._tcp`, `_smb`…), sondeo suave (isReachable y TCP 80/443, 16 a la vez, cancelable), rDNS solo con DNS privado | Nativa sin root, tras «Es mi red o tengo permiso» | Hecho |
| Alias, fecha, «Nuevo» y «Ya no visto» respecto al análisis anterior | Nativa sin root | Hecho |
| MAC de otros equipos | No disponible (Android 10+ no da la tabla ARP ni la MAC) | Se dice en pantalla |
| Puertos de UN equipo privado: 33 comunes o lista/rango ≤ 1024, TCP con 800 ms, 32 a la vez, cancelable, presentación del servicio si la envía solo (128 bytes), recomendación por puerto | Nativa sin root, tras «Es mi equipo o tengo permiso» | Hecho |
| Hash SHA-256/SHA-512 (SHA-1/MD5 «solo para comparar») en streaming y verificación del hash pegado | Nativa sin root | Hecho |
| Tipo real por bytes mágicos (unos 30 tipos), aviso si la extensión no corresponde, tamaño y fecha de modificación (la de creación no la da SAF) | Nativa sin root | Hecho |
| Certificado TLS de un servidor (HttpsURLConnection con la validación normal del sistema; se guarda la cadena aunque no sea de confianza para explicarlo) | Nativa sin root | Hecho |
| Generador de contraseñas (SecureRandom, clases, sin caracteres ambiguos) y frases con lista española propia; entropía y estimación orientativa | Nativa sin root | Hecho |
| Inspección de URL/QR sin abrirla: esquema, dominio real (punycode, homógrafos), «@», IP literal u ofuscada, puertos, acortadores/redirectores, parámetros de redirección, ejecutables, «..», invisibles, longitud | Nativa sin root | Hecho |
| Apps con icono (`<queries>` de LAUNCHER, sin QUERY_ALL_PACKAGES) o un APK elegido: paquete, versión, SDK, permisos (peligrosos y especiales), firma SHA-256, depurable, instalador, exportados; comparar firma APK ↔ instalada | Nativa sin root | Hecho («señales, no diagnóstico») |
| Informes con fecha, equipo, alcance autorizado, hallazgos (confirmado/indicio), severidad y recomendaciones; Markdown o texto compartible | Nativa sin root | Hecho |
| Monitor de conexiones por VpnService | Con permiso especial (VPN) | Pronto |
| Cortafuegos y bloqueo DNS por VPN local | Con permiso especial (VPN) | Pronto |
| Motor profesional (Nmap, YARA…) como complemento | Complemento Linux / PC externo | Pronto |
| Laboratorio CTF local | — | Pronto |
| Exportación a PDF | — | Pronto |

## Matriz de herramientas del plan
Clases: **Nativa** (reimplementado sin root en AllThis), **Complemento Linux** (Termux/proot o un complemento firmado aparte; no se integra ahora), **PC externo**, **Root/hardware**, **No disponible**.

| Herramienta | Licencia | Clase | Motivo |
|---|---|---|---|
| Nmap | NPSL (basada en GPLv2, con restricciones) | Nativa (parcial) / Complemento Linux | La comprobación TCP de un equipo y el descubrimiento de la /24 están reimplementados con límites. Sin root no hay escaneo SYN, detección de SO ni scripts NSE; su licencia impide integrarlo en una app cerrada. |
| OpenSSL | Apache 2.0 | Nativa (parcial) | Hashes y certificados TLS con las APIs de Java/Android (Conscrypt, derivado de BoringSSL). La línea de órdenes, en Termux. |
| YARA | BSD-3 | Complemento Linux | Motor C nativo y reglas de terceros; posible como complemento. Hoy: hash y tipo real por bytes. |
| JADX | Apache 2.0 | PC externo | Descompilar DEX necesita mucha memoria y es para análisis profundo. Hoy: análisis estático del manifiesto con PackageManager. |
| Apktool | Apache 2.0 | PC externo / Complemento Linux | Decodifica recursos y smali; pesado para el móvil. Hoy: permisos, firma y componentes con PackageManager. |
| Rizin | LGPL-3.0 | Complemento Linux / PC externo | Desensamblador nativo; útil en Termux, no en la app. |
| TShark | GPL-2.0 | Root/hardware | Capturar paquetes requiere root (o una VPN local, que solo ve el tráfico de este teléfono). |
| ClamAV | GPL-2.0 | Complemento Linux | Firmas de cientos de MB y GPL; no se integra. Hoy: hash para comparar con fuentes oficiales. |
| PCAPdroid | GPL-3.0 | App externa (VpnService) | Ya hace el monitor por VPN local sin root; CyberLab lo tiene como «Pronto» propio y recomienda PCAPdroid mientras tanto. |
| MobSF | GPL-3.0 | PC externo | Plataforma web en Python/Docker. |
| Ghidra | Apache 2.0 | PC externo | Java de escritorio, muy pesado. |
| Frida | wxWindows Library Licence | Root/hardware | Instrumentar otras apps requiere root o reempaquetar la app; fuera del uso defensivo de la app. |
| OWASP ZAP | Apache 2.0 | PC externo | Proxy de auditoría web; requiere instalar una CA y desviar tráfico. |
| Semgrep | LGPL-2.1 | PC externo | Análisis de código fuente, no del teléfono. |
| Trivy | Apache 2.0 | PC externo / Complemento Linux | Escanea imágenes de contenedor y dependencias; no aplica al móvil. |
| OpenVAS (Greenbone) | AGPL-3.0 / GPL-2.0 | PC externo | Servidor de escaneo de vulnerabilidades con base de datos propia. |
| Suricata | GPL-2.0 | Root/hardware / PC externo | IDS que necesita ver el tráfico de la red (modo promiscuo o puerto espejo). |
| Wazuh | GPL-2.0 | PC externo | Servidor SIEM con agentes; no viable en Android sin root. |

## Seguridad
- **Solo literales IP**, nunca nombres, para barrido y puertos (no hay DNS que pueda llevar a Internet). Privadas: 10/8, 172.16/12, 192.168/16 y IPv6 ULA fc00::/7. Se rechazan públicas, CGNAT 100.64/10, enlace local 169.254/16 y fe80::/10 (necesitan interfaz y no son equipos normales de la red), multidifusión, reservadas, 0.0.0.0 y el propio teléfono (loopback solo con el parámetro `internal allowLoopback`, que usan las pruebas).
- **Barrido:** la IP de la Wi-Fi debe ser privada; si la red es más grande que /24 se limita a la /24 del teléfono; cada IP se vuelve a comprobar dentro de la subred antes de sondear (máx. 256).
- **Puertos:** si la IP no está en la subred de la Wi-Fi actual se avisa (puede ser otra red de casa) pero solo se admite si es privada.
- **Límites:** 16 a la vez y 500 ms en el barrido; 32 a la vez y 800 ms en puertos; 1024 puertos; cancelación inmediata de lo pendiente (lo que está conectando termina en ≤ su tiempo límite).
- **Registros:** solo recuentos. Ver SECURITY.md.
- **Almacenamiento:** `filesDir/cyberlab/inventory.bin` y `reports.bin` cifrados (AES-256-GCM, «cyberlab-dek» en Keystore). Sin Room. Fuera de las copias. El inventario conserva como mucho 512 equipos conocidos; los informes, 200 (no se borra ninguno automáticamente).

## Límites conocidos
- **Sin probar en el móvil:** lectura de red y SSID, ping del sistema (algunos fabricantes lo bloquean: entonces se usa TCP), mDNS real con NsdManager (resolución de uno en uno, hasta 48 servicios), barrido real, puertos de un equipo real, certificado TLS, SAF, PackageManager/APK y compartir informes.
- `InetAddress.isReachable` sin root usa TCP al puerto 7; muchos equipos solo aparecen por mDNS o si tienen 80/443. Los equipos que no responden a nada no salen (se dice).
- La resolución inversa solo funciona si el router la ofrece y el DNS es privado.
- Certificados: si el servidor exige SNI distinto o TLS antiguo, puede salir «Error TLS». La clave EC se muestra por tamaño de campo.
- Las firmas de un APK en Android 8 se leen con el método antiguo (`GET_SIGNATURES`).

## Pruebas
- `core-cyberlab` (41, sin Internet ni red real): IpPolicyTest (5), SubnetAndSweepPlanTest (6), BoundedTest (3), PortScannerLocalTest (6, ServerSocket en 127.0.0.1 abierto/cerrado/con presentación), InventoryTest (3), UrlInspectorTest (5), FileToolsTest (5), PasswordsTest (3), ReportAndDiagnosisTest (5).
- `core-common` CyberLabNodeTest; `app` CyberLabScreenshotTest (captura `103_cyberlab`).
