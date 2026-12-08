# Decisiones técnicas de AllThis para iPhone

Registro breve de por qué la versión de iPhone está hecha como está. Cada entrada dice qué se decidió, por qué y qué alternativa se descartó.

## Arquitectura

- **Kotlin Multiplatform con Compose Multiplatform 1.9.3 (Kotlin 2.2.21).** Toda la lógica y la interfaz están en `:ios-shared`, en Kotlin común. El contenedor de `iosApp/` en Swift solo arranca la app, recibe los enlaces `allthis://` y declara permisos. *Descartado:* rehacer la app en SwiftUI, porque duplicaría todo el código y perdería las pruebas compartidas.
- **`expect`/`actual` para lo que toca el sistema.**
  - En `iosMain` está la implementación real: Vision, Keychain, EventKit, CoreGraphics, UserNotifications y sockets POSIX.
  - En `desktopMain` hay dobles de prueba deterministas.
  - Así las pruebas corren en Windows sin Mac.
- **Pruebas en el objetivo `jvm("desktop")`.** Hay pruebas de datos y pruebas de interfaz con `createComposeRule` que pulsan como una persona. El iPhone no se puede probar desde Windows, así que la interfaz se verifica en escritorio. Lo específico de iOS se compila con `compileKotlinIosArm64` y con la CI de macOS.
- **Lo compartido con Android** (sistema de diseño, árbol de nodos, estilos) se copia con la tarea `syncAndroidShared`. No se usa una dependencia de módulo, para no tocar Android.

## Datos

- **Un único `AppData` serializado en JSON** (`Store`). Los campos nuevos llevan siempre un valor por defecto, de modo que los datos antiguos se siguen leyendo. Nunca se borra un campo ni se migra de forma destructiva.
- **Importes en céntimos (`Long`).** Se evitan los errores de redondeo, igual que en Android.
- **Documentos:** se guarda una copia dentro de la app. El original no se toca. Se detectan duplicados por SHA-256.
- **Bóveda:**
  - Cifrado AES-GCM.
  - La clave vive en el Keychain (`VaultKeys`), con acceso solo en este dispositivo.
  - Nada sale cifrado con una clave guardada en Git.
- **Calendario de Apple:** se lee y se añade con EventKit solo tras el permiso. Los eventos de Apple no se copian a `AppData`; solo se guardan los enlaces de lo que AllThis crea (`appleLinks`).

## Límites de iOS y alternativas

| Función Android | Por qué no es posible en iOS | Alternativa elegida |
|---|---|---|
| Leer avisos del banco | Ninguna app puede leer notificaciones de otras | CSV del banco y `allthis://gasto` desde la automatización «Transacción» de Atajos |
| Aparcar al desconectar el Bluetooth del coche | No hay eventos de Bluetooth del sistema en segundo plano | «Aparcar aquí» y una automatización de Atajos (CarPlay/Bluetooth) que abre AllThis |
| Recibir lo compartido sin extensión | La extensión de compartir necesita otra firma y otro bundle | Enlaces `allthis://capturar` desde Atajos |
| ADB por USB | iOS no da acceso USB | ADB clásico por TCP (puerto 5555) con cliente propio (`adb/`) |
| Procesos o servicios permanentes | iOS suspende las apps | Avisos programados con UserNotifications y comprobaciones al abrir |

## Compilación y distribución

- **GitHub Actions en macOS** compila la IPA sin firmar. La rama `ios` solo se compila; la IPA se descarga al PC (`ipa/<versión>/`) y no se publica en releases.
- **Instalación:** SideStore y LiveContainer en el iPhone 13 Pro Max (iOS 27). El bundle ID `com.allthis.ios` no se cambia.
- **Henge/Foundry se descartó** para compilar en el iPhone. El detalle está en `IOS_FOUNDRY_EVALUATION.md`: no hay JVM ni Kotlin/Native para iOS como anfitrión, hace falta Xcode y la RAM es justa.

## Trampas de Kotlin/Native aprendidas

- No usar nombres públicos en MAYÚSCULAS que choquen con macros de C en la cabecera ObjC. `MAX_INPUT` rompió la CI; usar `internal` u otro nombre.
- En `useContents`, un parámetro con el mismo nombre que un campo de la estructura lo tapa. Hay que usar `this.`.
- Algunas constantes de CoreGraphics (`kCGPDFCropBox`) se importan como constantes de nivel superior, no como miembros del enum.
- El resultado de un trabajo que pasa por `Dispatchers.Default` se entrega a la pantalla por un `MutableStateFlow` recogido con `collectAsState`, no escribiendo estados de Compose desde ese hilo. Escribirlos directamente fallaba de forma intermitente en las pruebas, y `withFrameNanos` se quedaba esperando. Ver `ui/Documents.kt`.

## IA local en el iPhone (nodo ai.assistant)

- **Motor: MLX Swift**, paquete `ml-explore/mlx-swift-lm` **3.33.0** (`exactVersion`), productos `MLXLLM` y `MLXLMCommon`, con `ml-explore/mlx-swift` 0.33.x (`minorVersion: 0.33.1`, producto `MLX`, para limitar la caché de memoria) y `huggingface/swift-transformers` **1.4.0** (`exactVersion`, producto `Tokenizers`). `mlx-swift-examples` ya no es el vigente: desde la 3.x las bibliotecas están en `mlx-swift-lm`.
  - *Por qué MLX:* lo mantiene Apple, usa la GPU (Metal) del A15, carga los modelos cuantizados de `mlx-community` directamente y tiene Qwen3 (el mismo modelo base que Android).
  - *Descartado llama.cpp:* habría que compilar C/C++ y escribir un puente propio; no hay paquete Swift oficial y estable. *Descartado Core ML / Foundation Models:* el iPhone 13 no tiene Apple Intelligence y convertir un LLM a Core ML es mucho trabajo para un modelo de 0,6B.
  - Sin las macros `MLXHuggingFace` (ni `swift-huggingface`): el adaptador del tokenizador (`TransformersTokenizerLoader`/`TransformersTokenizerBridge` en `iosApp/AllThis/LocalLlmMlx.swift`) está escrito a mano, igual que lo que genera la macro, para no depender de macros en la CI. La descarga tampoco usa el descargador de Hugging Face: la hace Kotlin.
  - **Consecuencias:** el mínimo pasa a **iOS 17** (lo pide `mlx-swift-lm`; el iPhone de pruebas tiene iOS 27) y la CI pasa a `macos-26` (Xcode 26; `mlx-swift-lm` usa `swift-tools-version: 6.2`). `xcodebuild` lleva `-skipMacroValidation -skipPackagePluginValidation`.
- **Modelo: `mlx-community/Qwen3-0.6B-4bit`**, revisión fija `73e3e38d981303bc594367cd910ea6eb48349da8`, licencia **Apache 2.0** (Qwen, Alibaba). 7 archivos, **346,9 MB** (335 MB de pesos). Cabe de sobra en los 6 GB del 13 Pro Max sin el permiso de memoria ampliada (que la firma gratuita de LiveContainer no da). Se usa sin «pensar» (`enable_thinking: false`), como Android.
- **Puente sin cinterop** (como `TranslatorBridge`): `LocalLlmEngine` (interfaz Kotlin en `commonMain`, `data/LocalLlm.kt`) y `LocalLlmBridge.engine`, que `AllThisApp.swift` rellena con `MlxLocalLlm` al arrancar (no en el simulador: MLX necesita una GPU Metal que el simulador no tiene). Al arrancar no se toca MLX; el modelo se carga la primera vez que se usa.
- **Reparto Kotlin / Swift:** Kotlin hace todo lo que se puede probar en Windows: descarga (`Downloader`, solo https), SHA-256 de cada archivo (`Digests.fileSha256`, fuera del hilo principal), progreso, velocidad, borrado, prompts, recorte del contexto y lectura de la respuesta (`LlmPrompts`). Swift solo carga la carpeta ya comprobada y genera texto (`ModelContainer.generate`, trozo a trozo), cancela y libera.
- **Integridad:** las huellas están fijadas en el código (`LlmCatalog.qwen3`). Las de los dos archivos grandes son las que publica Hugging Face (LFS); las de los pequeños se calcularon sobre la misma revisión. Un archivo solo pasa a su carpeta después de comprobar tamaño y SHA-256; si no coincide, se borra. Por eso un reintento sigue por el primer archivo que falte (no se reanuda dentro de un archivo).
- **Dónde:** `Library/Caches/ia-local/qwen3-0.6b-4bit`. No entra en la copia de iCloud y es contenido que se puede volver a descargar; si iOS lo borra por falta de espacio, el estado vuelve a «sin descargar». CleanThis no lo deja seleccionar (se borra desde el Asistente).
- **Memoria:** caché de búferes de MLX a 32 MB; el modelo se libera al salir del Asistente (`DisposableEffect`), con «Liberar memoria» y con el aviso de memoria de iOS (`UIApplication.didReceiveMemoryWarningNotification`).
- **Seguridad del contenido:** la salida solo se muestra. «Organizar» la convierte en una propuesta que la persona revisa y guarda; las fechas y horas las calcula siempre `Capture.classify`, y se descartan los asuntos cuyo fragmento no está en el texto original. «Preguntar» pasa al modelo solo los resultados de la búsqueda local (sin la bóveda ni las secciones bloqueadas, porque usa los datos visibles).
