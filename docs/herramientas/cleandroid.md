# CleanDroid (Herramientas › CleanDroid, NODE-CLN)

Primera entrega (sin publicar). Módulos: `:core-cleandroid` (JVM puro, probado) y `:feature-cleandroid` (UI). Ningún `feature-*` depende de otro.

## Seguridad de borrado (requisito del propietario)
- **No hay borrado propio.** Todo el análisis es de solo lectura. No se usa `File.delete`, `rm`, ni se borran datos de apps.
- La única acción es mandar fotos, vídeos u otros archivos multimedia elegidos **uno a uno** (revisión tipo Swiper) o en un **lote desmarcable** a la **papelera del sistema** con `MediaStore.createTrashRequest` (Android 11+). Android muestra su propia confirmación, se puede deshacer desde Galería/Archivos y caduca a los 30 días según el sistema. En Android 8–10 no existe esa papelera y CleanDroid **solo analiza**.
- Para la caché de una app se abren sus **ajustes oficiales** (`ACTION_APPLICATION_DETAILS_SETTINGS`); el usuario la borra allí.
- No se pide `MANAGE_EXTERNAL_STORAGE` ni `QUERY_ALL_PACKAGES`.

## Motor de políticas DenyByDefault (`core-cleandroid/PolicyEngine.kt`)
Cada candidato sale como **Seguro regenerable**, **Requiere revisión**, **Protegido** o **Desconocido**. Solo los dos primeros tienen acción (papelera del sistema); solo «seguro regenerable» puede salir premarcado en un lote, y siempre se puede desmarcar.

Orden de evaluación:
1. **Ruta válida** (`StoragePath.kt`): se rechazan `..` y `.`, segmentos vacíos, barras invertidas, caracteres de control o invisibles (bidi, ancho cero), codificaciones `%2e`/`%2f`, espacios o punto al final de un segmento, rutas fuera de `/storage/emulated/N`, `/sdcard` o una tarjeta `XXXX-XXXX`, y **enlaces simbólicos** (`Files.isSymbolicLink`, sin seguirlos). Rechazado = Desconocido, sin acción.
2. **Exclusiones con prioridad absoluta** (Protegido en cualquier contexto, sin distinguir mayúsculas): `Android/data` y `Android/obb`; DCIM entero; `Pictures` salvo capturas de pantalla y grabaciones de pantalla; `Documents`; descargas personales (todo lo de `Download` que no sea multimedia ni APK, decidido por la extensión: un tipo MIME falso no lo cambia); WhatsApp, Telegram, Signal y otras mensajerías (medios y bases de datos, también en `Android/media/com.whatsapp`); carpetas y archivos de AllThis; copias de seguridad (carpetas `backup`/«copias de seguridad», `.bak`, `.allthis`, `msgstore`…); archivos cifrados o de claves (`.crypt*`, `.aes`, `.enc`, `.gpg`, `.kdbx`, `.p12`…); bases de datos; tonos; archivos ya en la papelera o a medias (`.trashed-`, `.pending-`).
3. **Carpetas sincronizadas** (OneDrive, Dropbox, Google Drive, Syncthing, Nextcloud, MEGA…): como mucho «requiere revisión», nunca premarcadas.
4. **Zonas conocidas del usuario** (Movies, Music, Podcasts, Recordings, multimedia y APK de Download, capturas): «requiere revisión». Con contexto pasan a «seguro regenerable»: copia sobrante de un grupo de duplicados, o APK cuya app ya está instalada con la misma versión o una más nueva.
5. **Todo lo demás es Desconocido** (carpetas ocultas, `Android/media` de otras apps, carpetas sueltas): nunca hay acción.

Antes de pedir la papelera, `TrashGuard` vuelve a filtrar lo marcado (y limita a 200 por petición).

**Consecuencia honesta:** como DCIM y las fotos personales de Pictures están protegidas, CleanDroid no ofrece mandar a la papelera las fotos de la cámara (tampoco las capturas que MIUI guarda en `DCIM/Screenshots`). Si el propietario quiere revisar fotos de la cámara a mano habría que relajar esa exclusión de forma explícita.

## Funciones de esta entrega
| Función | Cómo | Dato |
|---|---|---|
| Espacio total y libre | `StorageStatsManager.getTotalBytes/getFreeBytes` (sin permisos), si no `StatFs` | Real |
| Tamaño por categoría | Con «Acceso de uso»: `queryExternalStatsForUser`. Sin él: suma de MediaStore (imágenes, vídeos, audio, documentos, APK, otros y cuánto está en Descargas) | Real / estimado (≈) |
| Tamaño por app | `queryStatsForPackage` (app, datos, caché) solo con «Acceso de uso» (`PACKAGE_USAGE_STATS`); se explica y se abre el ajuste. Sin él: «No disponible». Solo apps con icono (`<queries>` de LAUNCHER) | Real |
| Archivos grandes | MediaStore, umbral 50 MB–1 GB, los 150 mayores | Real (tamaño del archivo) |
| APK antiguas | APK visibles en MediaStore; `getPackageArchiveInfo` leyendo el descriptor en modo lectura y comparando con `getPackageInfo` | — |
| Duplicados | Tamaño exacto → SHA-256 en bloques de 64 KB, cancelable, límites (≥ 64 KB, 4 000 archivos, 8 GB, 30 000 filas). Nunca por nombre. Siempre se conserva una (la más antigua o la elegida) | — |
| Revisión a mano | Tarjetas con miniatura; deslizar o botones; deshacer antes de confirmar; nada se mueve hasta aceptar el diálogo de Android | — |
| Historial | `filesDir/cleandroid/historial.txt`: fecha, total, libre antes y libre después **medido** tras la papelera, número y bytes enviados. Sin rutas ni nombres | Real |

Permisos just-in-time (botón «Dar permiso»): `READ_MEDIA_IMAGES/VIDEO/AUDIO` (+ `READ_MEDIA_VISUAL_USER_SELECTED` en Android 14 para el acceso parcial) o `READ_EXTERNAL_STORAGE` (≤ 12). Sin permiso: estado «Permiso necesario». El análisis va en `Dispatchers.IO`, con progreso y botón Cancelar; al abrir la pantalla solo se mide el espacio total y libre. Los registros de diagnóstico solo guardan cifras.

## Paridad con SD Maid SE
Referencia: [SD Maid SE](https://github.com/d4rken-org/sdmaid-se) (GPL-3.0). **No se ha copiado código ni interfaz**: solo se compara qué funciones existen.

| Función de SD Maid SE | CleanDroid | Por qué |
|---|---|---|
| AppCleaner (cachés de apps) | ⏳ Previsto; ahora: tamaño de caché real y abrir los ajustes de la app | Borrar la caché de otras apps exige el servicio de accesibilidad, Shizuku, ADB o root. Ni accesibilidad ni root: Shizuku/ADB quedan para más adelante |
| CorpseFinder (residuos de apps desinstaladas) | ⏳ Previsto | Los residuos viven en `Android/data`/`obb` o carpetas de otras apps, inaccesibles sin «acceso a todos los archivos», Shizuku o root; además están protegidos por la política |
| SystemCleaner (archivos basura por reglas) | ⏳ Previsto | Requiere leer y borrar archivos no multimedia de todo el almacenamiento (`MANAGE_EXTERNAL_STORAGE`), que no se pide |
| Deduplicator | ✅ Por contenido (SHA-256), con conservación obligatoria de una copia | Solo sobre lo que MediaStore deja ver (multimedia y, hasta Android 10, el resto) |
| Storage Analyzer | ✅ Total/libre real, categorías (reales con «Acceso de uso»), por app | Sin root no se ven carpetas de otras apps ni archivos no multimedia en Android 11+ |
| AppControl (congelar/desinstalar apps) | ✗ No previsto aquí | Se puede abrir la ficha de la app; desinstalar ya lo ofrece Android |
| Squeezer / Media Squeeze (recomprimir) | ⏳ Previsto | Modifica archivos del usuario: necesita diseño de copia y verificación antes de sustituir |
| Swiper (revisar a mano) | ✅ Revisión uno a uno con deshacer | Termina en la papelera del sistema, no en un borrado |
| Programación de limpiezas | ⏳ Previsto | Sin borrado automático por diseño; como mucho análisis programado con aviso |
| Papelera/cuarentena propia | ⏳ Previsto | Ahora se usa la del sistema (Android 11+) |
| Root, Shizuku, ADB | ✗ / ⏳ | No se pide root; Shizuku/ADB quedan como mejora con consentimiento explícito |

## Qué es posible sin root y qué no
- **Sí:** medir espacio, sumar y listar multimedia, comparar duplicados multimedia, leer APK visibles, tamaños reales por app con «Acceso de uso», mandar multimedia a la papelera del sistema con su confirmación, abrir los ajustes de una app.
- **No (o solo con acceso especial):** ver archivos no multimedia de otras apps en Android 11+ (APK descargadas por el navegador incluidas), `Android/data` y `obb`, borrar cachés de otras apps, encontrar residuos de apps desinstaladas.
- **Ojo:** lo que va a la papelera del sistema **sigue ocupando** hasta que Android la vacía (unos 30 días) o el usuario la vacía; el historial lo refleja con el espacio libre medido, sin inventar el ahorro.

## Pruebas
- `core-cleandroid`: PolicyEngineTest (12, incluidas las negativas: protegidos en todo contexto y tipo MIME, mayúsculas, `..`, codificaciones, enlaces simbólicos, rutas ambiguas, desconocido), DuplicatesTest (10, archivos sintéticos en una carpeta temporal; la del enlace simbólico real se salta en Windows sin permiso para crearlos), SizeFormatTest (3), ReviewAndHistoryTest (4).
- `core-common`: CleanDroidNodeTest.
- `app`: CleanDroidScreenshotTest → `app/screenshots/99_cleandroid.png` (pantalla real sin permiso).
- **Sin probar en el móvil.**
