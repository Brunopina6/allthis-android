# Ampliación de Herramientas (rama `ampliacion-herramientas`)

Plan de origen: `AllThis_Prompt_Expansion_Completo.md` (propietario, 7-dic-2026). Este documento es el inventario de capacidades y el estado real de cada dominio. **Nada se marca como hecho sin prueba**; lo que no se puede hacer en el Redmi sin root aparece como «No disponible» o «Pronto», nunca como un botón falso.

## Cimientos (fase A)
- Cinco subnodos nuevos en Herramientas: `tools.cyberlab`, `tools.device`, `tools.iptv`, `tools.finder` y `tools.cleandroid`. Empiezan como previstos y cada fase los pasa a implementados.
- Cada dominio vive en su propio módulo `feature-*` (ningún `feature-*` depende de otro). La lógica pura y comprobable va en módulos `core-*`.
- Se reutiliza lo que ya existe: OCR local (`core-scan/OcrEngine`), lector de QR (`feature-tools`), permisos y temas.
- Cada dominio documenta su matriz en `docs/herramientas/<dominio>.md`.

## Clasificación de capacidades
| Clase | Significado |
|---|---|
| Nativa sin root | Funciona en el Redmi con APIs públicas de Android |
| Con permiso especial | Requiere que el usuario conceda un acceso del sistema (uso de apps, archivos, VPN…) |
| ADB autorizado | Requiere que el usuario acepte la conexión en la pantalla del otro equipo |
| PC externo | Herramienta que no es viable en Android (se documenta, no se integra) |
| Root / hardware | No se ofrece en el Redmi sin root; no se pide root ni se desbloquea nada |
| No disponible | Falta cuenta, API o permiso; se muestra como tal |

## Aislamiento
Las funciones de auditoría y ADB van en módulos separados, sin acceso a las tablas de Finanzas ni a la Bóveda. Un proceso distinto con el mismo UID **no** es aislamiento de seguridad; un complemento firmado aparte queda documentado como mejora futura.

## Estado por dominio
| Dominio | Estado | Documento |
|---|---|---|
| CleanDroid | 🟡 Primera entrega sin probar en el móvil: análisis en solo lectura, duplicados, grandes, APK, apps con «Acceso de uso», revisión e historial; única acción, la papelera del sistema | docs/herramientas/cleandroid.md |
| IPTV Analyzer | Implementado (🟡 sin probar en el móvil): `:feature-iptv` + `:core-iptv` | docs/herramientas/iptv.md |
| Garaje › Aparcamiento por Bluetooth y trayectos | Implementado (sin publicar), sin probar en el móvil | NODE_TREE.md (NODE-APC, NODE-TRY) |
| Device Tools | 🟡 Primera entrega sin probar con el Ugoos ni con ningún TV: ADB clásico por TCP (dadb 2.0.0, Apache-2.0) autorizado en el TV, mDNS, mando, apps, archivos, captura, reinicio, optimización reversible, monitor y consola de lectura; emparejamiento con código, IA y Ollama previstos | docs/herramientas/device-tools.md |
| File Finder | 🟡 Primera entrega sin probar en el móvil: GitHub (API REST oficial, límite visible, token opcional cifrado) y enlaces manuales o compartidos; Reddit, Telegram y web «No disponible»; filtros, versiones, agrupación, seguimiento con avisos y descargas del sistema verificadas (tipo real, SHA-256, firma de APK) | docs/herramientas/file-finder.md |
| CyberLab | Implementado (🟡 sin probar en el móvil): `:feature-cyberlab` + `:core-cyberlab`, sección 3.1 «Android sin root» | docs/herramientas/cyberlab.md |

## Comprobación en el Redmi (7-dic, 0.9.21)
Se instaló encima con la clave de siempre y se abrieron CyberLab, Device Tools, IPTV Analyzer, File Finder, CleanDroid, Aparcamiento, Trayectos, Recetas, Suministros y Fichaje: todas abren sin cierres (registro de fallos vacío). No se guardó ningún dato ni se usaron las funciones (escaneos, conexiones ADB, descargas, papelera): siguen **sin probar en el móvil**.
