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
| ADB por USB | iOS no da acceso USB | ADB por la red con cliente propio (`adb/`): clásico (puerto 5555) y «Depuración inalámbrica» de Android 11+ (emparejamiento con código y TLS 1.3), ver «Depuración inalámbrica en el iPhone» |
| Procesos o servicios permanentes | iOS suspende las apps | Avisos programados con UserNotifications y comprobaciones al abrir |
| Trayectos que empiezan y acaban solos con el Bluetooth del coche | No hay eventos de Bluetooth del sistema ni ejecución continua en segundo plano | Tramos en coche de Movimiento (Core Motion, últimos 7 días) propuestos al abrir «Resumen de trayectos», ver «Trayectos con Movimiento» |
| Bloquear capturas de pantalla dentro de AllThis (ventana segura) | iOS no tiene equivalente a `FLAG_SECURE`: no deja impedir capturas ni grabaciones | «Ocultar en el selector de apps»: desenfoque al dejar de estar activa (`PrivacyCover`, iosMain) |
| Copia automática diaria o semanal en una carpeta elegida | iOS no deja escribir en una carpeta externa con la app cerrada ni de forma periódica | «Exportar copia cifrada» (con archivos, formato `ALLTHIS1`) a Archivos o iCloud Drive, recordatorio de copia en el Inicio y por notificación (docs/IOS_BACKUP_REVIEW.md) y copia en Google Drive (cuando tenga el ID de cliente OAuth) |
| «Ocultar contenido en pantalla bloqueada» de AllThis | Lo controla iOS para todas las apps | Ajustes del iPhone › Notificaciones › Mostrar previsualizaciones; las secciones protegidas nunca enseñan el texto |

## Trayectos con Movimiento (nodo garage.trips)

- **Qué se usa:** `CMMotionActivityManager`. iOS anota la actividad (en coche, parado, andando…) con el coprocesador de movimiento y la guarda unos 7 días; `queryActivityStartingFromDate:toDate:toQueue:withHandler:` la devuelve aunque AllThis estuviera cerrada. Así no hace falta segundo plano ni Bluetooth, que iOS no permite.
- **Permiso:** no hay API para pedirlo; lo pide la primera consulta (`requestAccess` hace una consulta de un minuto y mira `authorizationStatus`). `NSMotionUsageDescription` en `iosApp/project.yml` y `-framework CoreMotion` en el enlazado (el framework de Kotlin es estático). Apagado por defecto (`AppData.motionTripsOn`).
- **Tramos (lógica común, `data/MotionTrips.kt`, probada en escritorio):** cada muestra dura hasta la siguiente (como mucho 6 h); «en coche» = `automotive` (también con `stationary`, que es el coche parado). Se unen las paradas de menos de 4 min (semáforos, atascos), se descartan los tramos de menos de 3 min, aquellos con más de la mitad del tiempo en coche de confianza baja y el que sigue en curso.
- **Qué no se propone:** lo que se solapa con un trayecto guardado (por sus ms de Movimiento o por «Salida» y «Llegada» escritas, campos nuevos del trayecto) o con un tramo descartado («No era yo», guardado en `AppData.motionDismissed` como «inicio-fin»; nunca se borra).
- **Guardar:** crea el trayecto con el día, salida y llegada, el vehículo por defecto (el del último trayecto, si no el primero del garaje) y los km vacíos, y abre su ficha. Core Motion no da distancia ni lugares: los km los pone la persona.
- **Hilos:** el resultado llega en la cola principal y se entrega a la pantalla con un `MutableStateFlow` recogido con `collectAsState`. Los logs no llevan horas ni actividades.
- **Descartado:** CoreLocation con cambios significativos o visitas (necesita ubicación «siempre», gasta batería y sí guarda lugares); una automatización de Atajos con CarPlay o Bluetooth (hay que crearla a mano en cada iPhone y abre AllThis en cada conexión; se sigue usando para «Aparcar aquí»).
- **Sin probar en el iPhone real:** el aviso de permiso desde la primera consulta, la calidad de `automotive` en trayectos reales (autobús o tren también salen como «en coche») y los valores de confianza.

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

## Depuración inalámbrica en el iPhone (nodo tools.device)

Android 11+ sustituye en muchos equipos la «Depuración por red» (TCP, puerto 5555) por la «Depuración inalámbrica»: se empareja una vez con un código de 6 cifras y después la conexión va cifrada. Se ha investigado en el código abierto de adb (`packages/modules/adb`: `pairing_auth/pairing_auth.cpp`, `pairing_auth/aes_128_gcm.cpp`, `pairing_connection/pairing_connection.cpp`, `tls/tls_connection.cpp`, `crypto/x509_generator.cpp`, `client/adb_wifi.cpp`, `adb.cpp`, `daemon/auth.cpp`, `adb_mdns.h`) y en BoringSSL (`crypto/curve25519/spake25519.cc`). **Es viable sin servicios externos y está implementado**; lo que falta es probarlo con un TV real.

**Protocolo (lo que hace `adb pair` y cómo lo hace AllThis):**
1. **TLS 1.3** al puerto de «Vincular con código» (las dos puntas fijan mínimo y máximo TLS 1.3; `SSL_VERIFY_PEER | SSL_VERIFY_FAIL_IF_NO_PEER_CERT`, así que el TV exige certificado de cliente; ninguna de las dos comprueba el del otro).
2. **Material exportado** (RFC 8446 §7.5 / RFC 5705): 64 bytes con la etiqueta `"adb-label"` **con su NUL** (adb pasa `sizeof`, 10 bytes) y sin contexto. La contraseña de SPAKE2 es el código ASCII + esos 64 bytes: un intermediario no puede reutilizar el código.
3. **SPAKE2 de BoringSSL** sobre Edwards25519: cliente = Alice, nombres `"adb pair client"`/`"adb pair server"` con NUL (16 bytes). Escalar privado = 64 bytes aleatorios mod l × 8; escalar de la contraseña = SHA-512 mod l más l, 2l y 4l según sus 3 bits bajos («password scalar hack»); mensaje = x·B + w·M (N para Bob); clave = SHA-512 de nombres, mensajes, K y SHA-512(contraseña), cada uno con su longitud en 8 bytes LE.
4. **Cifrado:** AES-128-GCM con clave HKDF-SHA256(clave SPAKE2, sin sal, `"adb pairing_auth aes-128-gcm key"`), nonce de 12 bytes con un contador de 64 bits LE por sentido, sin datos asociados.
5. **Paquetes:** cabecera de 6 bytes (versión 1, tipo 0 = SPAKE2 / 1 = PeerInfo, longitud big endian, máximo 16 384). **PeerInfo** de 8192 bytes: tipo 0 + la clave pública ADB (la misma línea «Base64 allthis@iphone» del modo clásico) hacia el TV; el TV devuelve tipo 1 + su GUID. El TV guarda la clave como autorizada.
6. **Conexión posterior** al puerto de «Depuración inalámbrica»: CNXN en claro → el TV responde **STLS** (versión 0x01000000) → el cliente responde STLS y negocia TLS 1.3 **en el mismo socket** con un certificado autofirmado de esa clave RSA → el TV comprueba que la clave del certificado está en `adb_keys` (`adbd_tls_verify_cert`) y manda CNXN cifrado, sin AUTH (adb ignora AUTH en TLS). Si rechaza el certificado, con TLS 1.3 el cliente solo se entera cuando el TV corta.
7. **Certificado:** como `GenerateX509Certificate`: X.509 v3, serie 1, C=US/O=Android/CN=Adb, 10 años, CA:TRUE y keyUsage críticos, SHA-256 con RSA.
8. **mDNS:** `_adb-tls-pairing._tcp` (solo mientras el diálogo del código está abierto) y `_adb-tls-connect._tcp`; ambos en `NSBonjourServices` y en la búsqueda de Device Tools (Bonjour con NetService, como el resto de la app). El puerto de vinculación descubierto se rellena solo.

**Qué ofrece iOS** (Network.framework y Security.framework, iOS 12/13+; todas las funciones aparecen en las bibliotecas de plataforma de Kotlin/Native 2.2.21 y `compileKotlinIosArm64` compila con ellas):
- `nw_parameters_create_secure_tcp` + `nw_tls_copy_sec_protocol_options`: TLS de NWConnection.
- `sec_protocol_options_set_min_tls_protocol_version(…, tls_protocol_version_TLSv13)`.
- `sec_protocol_options_set_local_identity` con `sec_identity_create(SecIdentityRef)`: certificado de cliente. La identidad se obtiene guardando el certificado DER en el Llavero (`SecItemAdd`, `kSecClassCertificate`); el Llavero la forma con la clave privada RSA ya existente porque comparten la huella de clave pública, y se busca con `kSecClassIdentity` comparando el DER. La privada no sale del Llavero (el certificado lo firma `SecKeyCreateSignature` con `kSecKeyAlgorithmRSASignatureMessagePKCS1v15SHA256`).
- `sec_protocol_options_set_verify_block`: aceptar el certificado del TV, como adb.
- `sec_protocol_metadata_create_secret` (sobre `nw_tls_copy_sec_protocol_metadata` de `nw_connection_copy_protocol_metadata`): exportador de material de claves con etiqueta y longitud de etiqueta explícitas (se pasan los 10 bytes con NUL).
- **Lo que no ofrece:** pasar a TLS una conexión TCP ya abierta (STARTTLS). Network.framework solo hace TLS desde el principio de un NWConnection y no admite un descriptor ya conectado; Secure Transport sí permite E/S propia pero está obsoleto y no tiene TLS 1.3, que adbd exige. **Solución:** relevo dentro de la app (`LoopbackRelay` en `AdbTlsIos.kt`): socket de escucha en 127.0.0.1 con puerto libre, NWConnection con TLS hacia él y un bucle que copia los bytes (ya cifrados) entre ese socket y el del TV. El texto en claro no sale de la app.
- **Protección del relevo** (otra app o proceso podría conectarse a 127.0.0.1 en ese instante): acepta una sola conexión y solo de 127.0.0.1 (las demás se cierran sin leer), cierra el socket de escucha en cuanto la acepta y, cuando el NWConnection está listo, comprueba que el puerto de origen aceptado es su puerto local (`nw_connection_copy_current_path` → `nw_path_copy_effective_local_endpoint` → `nw_endpoint_get_port`); si no coincide, corta todo. Si iOS no diese ese puerto, vale porque el saludo TLS con nuestro certificado se completó por esa conexión: si otra se hubiera adelantado, el NWConnection propio no habría llegado a «listo» y la conexión caducaría. Además, quien se colase no vería nada en claro (el TLS es de extremo a extremo con el TV) ni podría hacerse pasar por el iPhone sin la clave privada del Llavero. Reglas en `LoopbackRelayPolicy` (común, con prueba `relevoLocalSoloAceptaLaConexionPropia`).

**SPAKE2 en Kotlin común sin dependencias:** sí. `adb/Spake2.kt` lleva la aritmética de 2^255−19 y de puntos de TweetNaCl (dominio público; suma unificada completa, tiempo constante en la multiplicación), la reducción mod l y el SPAKE2 de BoringSSL; SHA-512 (`Sha512Stream`), HKDF/HMAC-SHA256 (`Hkdf`, nuevo) y AES-GCM (`Gcm`, ahora también con AES-128) ya estaban o son pequeños. Coste: dos multiplicaciones escalares por mensaje, milisegundos.

**Cómo se ha comprobado (sin TV):**
- BoringSSL no publica vectores fijos de SPAKE2 (sus pruebas son aleatorias). Se escribió una referencia independiente en JavaScript (BigInt, coordenadas afines, `crypto` de Node para SHA-512, HKDF y AES-GCM) que reproduce la tabla precalculada de BoringSSL (N·2^64) y el vector 1 de RFC 8032; sus resultados con entradas fijas son los vectores de `AdbPairingTest.spake2ComoBoringSsl` y `hkdfYCifradoDelEmparejamiento`, y el Kotlin los da idénticos.
- **Interoperabilidad con adb real (BoringSSL):** con esa referencia como servidor de vinculación en 127.0.0.1 (TLS 1.3 de Node con `exportKeyingMaterial(64, "adb-label\0")`), `adb pair 127.0.0.1:<puerto> 482916` de platform-tools 37.0.3 completó TLS, SPAKE2 y el envío del PeerInfo; el servidor descifró los 8192 bytes y la clave coincidía con `~/.android/adbkey.pub`. El servidor cortó sin responder a propósito para que adb no guardase nada en `adb_known_hosts`. Esto valida etiqueta del exportador, nombres, SPAKE2, HKDF, nonce, cabeceras y PeerInfo; el lado cliente de AllThis da los mismos mensajes y claves que esa referencia.
- En las pruebas de escritorio, Java 17 no exporta material de claves: `AdbTls` (JSSE) deja fijar ese valor a las dos puntas (`exporterForTests`) para probar el protocolo completo con TLS 1.3 real contra un servidor de vinculación simulado (Bob) y un adbd simulado con STLS y certificado de cliente obligatorio.

**Sin probar todavía (necesita el iPhone y un TV Android 11+):** que el Llavero forme la identidad con el certificado añadido, que `sec_protocol_metadata_create_secret` dé el mismo exportador que BoringSSL, que Network.framework envíe el certificado aunque adbd anuncie su lista de emisores (`SSL_set_client_CA_list`) y el relevo local con la conexión real. Si el Llavero no formase la identidad, la alternativa es importar un PKCS#12 con `SecPKCS12Import`, que exige sacar la privada del Llavero (peor): se decidiría tras probar.

**Fuentes:** https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main (archivos citados arriba), https://github.com/google/boringssl/blob/master/crypto/curve25519/spake25519.cc, RFC 8446 §7.5 (exportadores en TLS 1.3), RFC 5869 (HKDF), RFC 8032 (Ed25519), TweetNaCl (https://tweetnacl.cr.yp.to), documentación de Apple de Network.framework y Security.framework (`sec_protocol_options_set_local_identity`, `sec_protocol_options_set_min_tls_protocol_version`, `sec_protocol_metadata_create_secret`, `sec_identity_create`) y las cabeceras de esas bibliotecas en Kotlin/Native 2.2.21.
