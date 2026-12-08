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
