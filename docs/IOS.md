# AllThis para iPhone

Versión de prueba 0.1, en la rama `ios`. La app de Android no cambia: no depende de nada de esta carpeta.

## Cómo está hecha

- **`ios-shared/`**: módulo Kotlin Multiplatform con Compose Multiplatform (iOS arm64 y simulador, más escritorio solo para pruebas en Windows).
  - **Sin copias del código de Android.** La tarea `syncAndroidShared` compila los mismos archivos que usa Android:
    - `core-designsystem`: temas, colores, tarjetas, campos, iconos y cápsulas.
    - El árbol de módulos de `core-common` (`NodeTree`, `ModuleCatalog`, `HomeTiles`).
    - Los estilos del Inicio (`feature-dashboard/NodeStyle.kt`).
  - **Lo que depende de Android** tiene en `ios-shared` su propia versión: `ThemeIos.kt` (sin la barra de estado de Android) y `ScriptFontIos.kt` (la letra de firma va como recurso de Compose).
- **`iosApp/`**: contenedor SwiftUI mínimo y `project.yml` de XcodeGen. El `.xcodeproj` se genera y no se guarda.
- **`.github/workflows/ios.yml`**: en macOS genera `AllThis-ios.ipa` **sin firmar** y lo deja como artefacto 14 días.
  - Solo se ejecuta a mano o al subir cambios de iPhone a la rama `ios`.
  - Los minutos de macOS cuentan ×10 en el plan gratuito, unos 200 minutos reales al mes con el repositorio privado. Sin método de pago, GitHub para al agotarlos y no cobra.
- **`-Pallthis.iosOnly=true`**: Gradle configura solo `:ios-shared`. Así no hace falta el SDK de Android en el Mac de GitHub.

## Qué hay en la 0.2

- **Aspecto (0.2):**
  - Inicio con el estilo de cada tema de Android: adorno de la cabecera, saludo con la fecha, cápsula de líquido animada que se llena con lo hecho hoy, resumen de tareas, notas y balance del mes, tareas de hoy, notas recientes y «Mis espacios».
  - Transiciones entre pantallas y gesto de deslizar desde el borde izquierdo para volver.
  - Calendario para elegir fechas y casillas redondas.
  - Hora y batería en blanco con los temas oscuros.
  - Icono de la app (el mismo de Android) y pantalla de arranque del color del tema.


| Parte | Estado |
|---|---|
| Inicio con todas las áreas de AllThis y temas (Salvia, Terracota, Esmeralda, Amatista, Azul, Neón y Clásico) | Hecho |
| Notas: crear, editar, buscar, fijar y borrar con confirmación | Hecho |
| Tareas: añadir con fecha límite opcional, marcar hechas, vencidas en rojo y borrar | Hecho |
| Finanzas: gastos e ingresos por categoría, resumen y balance del mes | Hecho |
| Resto de nodos | Se ven con lo que hacen en Android y «Todavía solo en Android» |
| CleanDroid, avisos del banco y Device Tools | «No disponible en iPhone», con el motivo |

**Datos:**
- Se guardan en un JSON dentro de la carpeta de la app, con escritura atómica y protección `NSFileProtectionComplete`: iOS cifra el archivo mientras el iPhone está bloqueado.
- Si el archivo no se puede leer, se guarda una copia `allthis.json.ilegible-…` y se avisa. No se borra nada.
- Aún no se sincronizan con la app de Android.

## Instalarla en el iPhone desde Windows

1. En GitHub, abre **Actions › iOS** y descarga el artefacto **AllThis-ios** de la última ejecución correcta. Dentro está `AllThis-ios.ipa`, con su SHA-256.
2. Instala **Sideloadly** (sideloadly.io) y **iTunes de la web de Apple**, no el de la Microsoft Store. Sideloadly lo necesita para ver el iPhone.
3. Conecta el iPhone por cable, arrastra el `.ipa` a Sideloadly, escribe tu Apple ID y pulsa *Start*. La contraseña la escribes tú; se recomienda un Apple ID secundario.
4. En el iPhone:
   - Ve a *Ajustes › General › VPN y gestión de dispositivos*, toca tu Apple ID y pulsa *Confiar*.
   - Activa el **Modo de desarrollador** en *Ajustes › Privacidad y seguridad*. El iPhone se reinicia.
5. Con un Apple ID gratuito, la app **deja de abrirse a los 7 días**: vuelve a instalarla con Sideloadly y los datos se conservan. Para que no caduque ni haya que renovarla hace falta la cuenta Apple Developer (99 €/año).

## Pruebas

- **iPhone simulado (GitHub Actions «iOS», trabajo «simulador»):** instala la app en un iPhone 16 Pro Max simulado y, como una persona, crea una nota, crea otra que se guarda sola al deslizar desde el borde, añade y marca una tarea, apunta un gasto con el teclado numérico y lo cierra tocando fuera, cambia a Neón, cierra la app y comprueba que todo sigue al reabrir. Deja 10 capturas en el artefacto «AllThis-ios-simulador».
- `IosFlowTest` (Windows): 12 pruebas de uso con el mismo código (notas, guardado al volver, borrar con confirmación, tareas, finanzas, tema, espacios, gesto de volver y aviso si los datos no se leen).

- `./gradlew :ios-shared:desktopTest`, en Windows:
  - Importes, fechas y guardado y lectura.
  - Que un archivo ilegible no se borra.
  - Capturas de las 6 pantallas con los temas Salvia y Neón, al tamaño del iPhone 13 Pro Max, en `ios-shared/build/ios-capturas/`.
- `./gradlew :ios-shared:compileKotlinIosArm64` también funciona en Windows, gracias a `kotlin.native.enableKlibsCrossCompilation`. El enlace final y la app solo se hacen en macOS.

## Límites conocidos

- **Probado en un iPhone simulado, no en el iPhone 13 Pro Max real** hasta que se instale con Sideloadly.
- Los datos aún no se sincronizan con Android.
