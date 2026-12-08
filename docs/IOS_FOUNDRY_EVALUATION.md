# Evaluación: compilar AllThis para iPhone en el propio iPhone con Henge/Foundry

Fecha: 8-dic-2026. Versión evaluada: **Foundry 0.4.0 (101.209)**, release `v0.4.0` de `github.com/Tomba247/Henge`.

## Conclusión

**No sirve para compilar AllThis en el iPhone.** GitHub Actions sigue siendo la única forma de compilar AllThis para iPhone.

El motivo es la parte Kotlin Multiplatform, que es casi toda la app:
- Necesita la JVM (Gradle y el compilador de Kotlin).
- Necesita lanzar otros programas.
- Foundry no ofrece ninguna de las dos cosas en el iPhone.

La app no pierde nada ni cambia nada en Android: solo se ha añadido este documento.

## Qué es Foundry

- **Qué hace:**
  - Es una app sin firmar (`Foundry-0.4.0-101.209-unsigned.ipa`, 35 MB) que convierte el iPhone en un taller de compilación.
  - Ejecuta clang, Swift, Rust, cmake, meson, GNU make y Python dentro de la propia app.
  - Puede abrir el programa de Claude Code para macOS en una pestaña de terminal.
  - Genera una IPA sin firmar.
- **Licencia:** GPL-2.0.
- **Madurez:** proyecto creado el 7-nov-2026, con 53 estrellas y 306 descargas de la 0.4.0 al consultarlo.
- **Cómo funciona:**
  - iOS no deja a una app crear procesos (ni `fork` ni `exec`).
  - Por eso Foundry carga cada programa de Mac (Mach-O arm64) dentro de su propio proceso, con un cargador propio (`tl/`).
  - Cada vez que una herramienta termina, devuelve su memoria a cómo estaba.
  - Para eso necesita **JIT** activo.

Fuentes, leídas el 8-dic-2026 en la rama `foundry-0.4.0`:
- Notas de la release.
- `docs/GETTING-STARTED.md`, `docs/BUILD-YOUR-TOOLCHAIN.md` y `docs/BUILD-NOTES.md`.
- `docs/install.md` y `docs/mac-apps-terminal.md`.
- `RELEASES.md`.

## Requisitos y cómo los cumple este iPhone

| Requisito de Foundry | iPhone 13 Pro Max (iOS 27) | Estado |
|---|---|---|
| Chip A14/M1 o posterior | A15 | Cumple |
| iOS 17 o posterior | iOS 27. Lo han probado en iOS 27.0.1, pero en un iPhone 18 Pro Max | Probable. No probado en un iPhone 13 |
| JIT en cada arranque (StikDebug, TrollStore o el ayudante propio en iOS 26+) | Hay que configurarlo; con SideStore suele hacerse con StikDebug | Requiere acción de la propietaria |
| Mucha memoria. Su propia nota: compilar 358 archivos Swift de una vez usó unos 6,5 GB e iOS cerró la app | El iPhone 13 Pro Max tiene 6 GB de RAM. El permiso de «memoria ampliada» puede no estar disponible con un Apple ID gratuito | **Limitante** |
| Una «Toolchain» propia de unos 3 GB, copiada del iPhone SDK, clang y Swift de **Xcode**. No se puede distribuir | Hace falta un Mac **una vez**, o instalar Xcode dentro de la máquina virtual macOS emulada de Foundry, que es mucho más lenta | **Bloqueo práctico**: no hay Mac |
| Unos 8 GB libres | Sin comprobar | — |
| Instalación | Directamente con SideStore, no dentro de LiveContainer (necesita JIT y memoria propios). Con un Apple ID gratuito, SideStore admite 3 apps a la vez: SideStore, LiveContainer y Foundry ocuparían las tres | Posible, con límite |

## Compatibilidad con cómo está hecho AllThis para iPhone

| Pieza de AllThis | ¿Funciona en Foundry? | Por qué |
|---|---|---|
| **Gradle** | No | Es Java: necesita una JVM, que Foundry no incluye ni menciona. Además Gradle lanza procesos (*daemon*, *workers*) e iOS no deja hacerlo. |
| **Kotlin/Native** (compilar `ios-shared` a `AllThisShared.framework`) | No | El compilador es un programa Java más LLVM. Solo existe para macOS, Linux y Windows: en Maven Central `kotlin-native-prebuilt` 2.2.21 no tiene versión para iOS. Además llama a `clang` y `ld` como procesos aparte. |
| **Compose Multiplatform** | No | Va dentro del paso de Kotlin/Native. |
| **Swift** del contenedor (`iosApp/AllThis/*.swift`, dos archivos) | En teoría, sí | `swiftc` funciona en Foundry. Pero esos archivos dependen del framework de Kotlin, que habría que traer ya compilado desde GitHub Actions. |
| **XcodeGen** | No probado | Es un programa de macOS. Foundry trae un `xcodebuild` que solo compila: no archiva, no hace IPA y no usa simulador. En su propia prueba rechazó las bibliotecas `.a` y tuvieron que enlazar a mano con `clang++`. |
| **Empaquetar la IPA** | Sí, a mano | Foundry hace IPA sin firmar desde su propio formato de proyecto (`henge-project.json`), no desde un proyecto de Xcode. |
| **Pruebas** (`desktopTest`, JUnit) | No | Necesitan la JVM. |

## Lo que sí podría aportar

Un flujo mixto:
1. GitHub Actions compila `AllThisShared.framework`.
2. Se descarga al iPhone.
3. Foundry compila los dos archivos Swift, enlaza y empaqueta la IPA.

Eso solo ahorra la parte más pequeña y rápida: más del 95 % del código y del tiempo de compilación es Kotlin. A cambio:
- Hace falta la Toolchain de Xcode (sin Mac).
- Hace falta JIT en cada arranque.
- Ocupa una de las 3 apps del Apple ID gratuito.

No compensa.

## Claude Code, SideStore y LiveContainer

- **Claude Code en Foundry:**
  - Hay que copiar a mano el programa `claude` de macOS de Anthropic, que no viene incluido, e iniciar sesión con la cuenta propia.
  - Funciona en modo intérprete, sin el JIT de JavaScript, así que va más lento.
  - Guarda la sesión en un archivo privado de la app, no en el Llavero.
  - Sirve para editar código en el iPhone, pero no puede compilar la parte Kotlin, por lo dicho arriba.
- **SideStore:** es la forma de instalar Foundry. Hay que renovarlo cada 7 días, como el resto.
- **LiveContainer:** AllThis seguirá ahí. Foundry conviene instalarlo aparte por el JIT y la memoria.

## Prueba de concepto

No se ha hecho en el teléfono, por tres motivos:
- Instalar Foundry, activar JIT y crear la Toolchain necesitan el iPhone y la acción de la propietaria.
- La Toolchain exige Xcode, y no hay Mac.
- La regla de trabajo de esta noche es no instalar nada en el iPhone sin permiso.

La comprobación hecha es sobre los documentos y los binarios publicados:
- La lista de programas que Foundry ejecuta.
- La ausencia de JVM.
- Los sistemas para los que existe el compilador de Kotlin/Native.

Eso basta para descartar compilar `ios-shared` en el teléfono. No hace falta gastar Toolchain ni una de las 3 apps del Apple ID para confirmarlo.

Si en el futuro se quiere probar la parte Swift:
1. Instalar Foundry 0.4.0 con SideStore.
2. Activar JIT.
3. Crear la Toolchain (Mac o la máquina virtual de Foundry).
4. Copiar `AllThisShared.framework` del artefacto de GitHub y los dos `.swift`.
5. Pedir a Claude en Foundry que enlace y genere la IPA.
6. Comparar con la IPA de GitHub.

## Decisión

GitHub Actions sigue siendo el sistema de compilación principal:
- Tests en Windows.
- Compilación de iOS en Windows.
- IPA y simulador en el macOS de GitHub.
- IPA guardada solo en el PC.

Se volverá a mirar Foundry si alguna vez hay:
- una JVM que funcione dentro de él y una forma de ejecutar Gradle sin lanzar procesos, o
- un compilador de Kotlin/Native que corra en iOS.
