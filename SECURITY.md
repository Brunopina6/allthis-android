# Seguridad y privacidad

- Todos los datos se guardan localmente (Room + DataStore). Sin red, sin analíticas, sin cuentas.
- Copia de Google de Android limitada a `files/backups/` (la copia ya cifrada con la contraseña del usuario). Base de datos, archivos, bóveda, claves y preferencias quedan fuera.
- Notificaciones con visibilidad privada y versión pública sin detalles en la pantalla de bloqueo.
- Registro de diagnóstico local sin títulos ni contenido del usuario; nunca se envía.
- Las fotos de eventos se copian y reducen a 1600 px en el almacenamiento privado de la app.
- PendingIntent siempre `FLAG_IMMUTABLE`; receptores no exportados salvo los del sistema necesarios.
- Nunca se borran datos de usuario automáticamente; los ejemplos van marcados `isDemo`.
- Release con minify/shrink. Firma de producción pendiente: **no** se ha cambiado applicationId ni creado claves.
- Archivos copiados al almacenamiento privado (`filesDir/store`), deduplicados por SHA-256; se comparten sólo vía FileProvider con permiso temporal de lectura y únicamente la carpeta `store/`.
- `ShareActivity` sólo acepta URIs `content://` (máx. 50); nunca rutas `file://`.
- Códigos QR: nunca se abren automáticamente; sólo enlaces http/https tras confirmar, con aviso en http. Otros esquemas sólo se copian.
- Escáner y lector QR de Play Services: no requieren permiso de cámara en la app. OCR 100 % en el dispositivo (modelo empaquetado).
- El historial de búsqueda se guarda sólo localmente y se puede borrar.
- **Copias cifradas:** AES-256-GCM por bloques + PBKDF2-HMAC-SHA256 (600 000 iteraciones desde la fase 4; las copias antiguas guardan su número y se siguen abriendo). Ver BACKUP_RESTORE.md.
- **Bóveda:** archivo, título, descripción, etiquetas, enlace, texto OCR y nombre original del archivo cifrados con AES-256-GCM y una clave de datos aleatoria envuelta con una clave AES no exportable de Android Keystore (`SecretStore`, en `noBackupFilesDir`). Fuera del buscador, de Inicio y de las listas. Sin miniaturas. Vista previa/compartir mediante copia descifrada temporal en la caché, que se borra al salir y al arrancar.
- **Bloqueo:** huella/rostro o PIN del teléfono (androidx.biometric, BIOMETRIC_WEAK | DEVICE_CREDENTIAL) para la app, módulos concretos y la bóveda. Estado solo en memoria; se vuelve a bloquear tras el tiempo elegido en segundo plano. Activar o quitar una protección exige autenticarse.
- **IA local (0.7.0):** desactivada hasta que el usuario da su consentimiento. Todo el proceso es en el móvil (LiteRT-LM); no hay ninguna API remota. El modelo se descarga de una revisión fija de Hugging Face y se rechaza si su SHA-256 no coincide. «Preguntar» usa el buscador local y nunca pasa al modelo datos de módulos protegidos sin desbloquear. No se guardan preguntas ni respuestas; los diagnósticos solo registran contadores y tiempos.
- Si el teléfono deja de tener bloqueo de pantalla, AllThis **no deja al usuario fuera de sus datos**: avisa y desactiva la protección.
- Ventana segura opcional (FLAG_SECURE): oculta la app en Recientes y bloquea capturas.
- **Herramientas (A2, 0.9.0):**
  - El historial de QR solo guarda el texto del código; el registro de diagnóstico no guarda su contenido.
  - Las contraseñas Wi-Fi se muestran ocultas y se copian marcadas como sensibles (Android no las enseña en la vista previa del portapapeles).
  - Riesgo conocido: esas contraseñas quedan en la base de datos sin cifrado propio hasta SQLCipher (fase 8). Se puede no guardar las lecturas desde el ajuste del lector.
  - El generador solo acepta enlaces http/https.
  - La imagen del QR para compartir se escribe en una carpeta temporal de la caché (`qr-share/`) y se expone solo con un FileProvider propio y permiso temporal.
  - **Grabadora (0.9.16):** permiso `RECORD_AUDIO`, pedido solo al pulsar «grabar»; el micrófono solo se usa mientras se graba. Las notas de voz están en `filesDir/recordings/` y solo se exponen con el FileProvider de Herramientas cuando el usuario las comparte. Transcripción (0.9.17): solo con `SpeechRecognizer.createOnDeviceSpeechRecognizer` (reconocimiento en el dispositivo); si no existe, no se transcribe, nunca se envía el audio a un servicio en línea. El texto se guarda en el mismo directorio privado (`.txt`).
  - **PDF e imágenes (0.9.14):** los archivos los elige el usuario con el selector del sistema; los resultados se escriben donde él decide. Las fotos sin ubicación se guardan como copias nuevas en Imágenes/AllThis; los originales no se modifican.
  - Los temporizadores usan el mismo sistema de avisos que los recordatorios.
  - **CleanDroid (sin publicar):** solo lectura; nunca borra por su cuenta. La única acción es la papelera del sistema (Android 11+), con la confirmación de Android y reversible. Motor DenyByDefault con exclusiones absolutas (DCIM, fotos personales, documentos, mensajería, AllThis, copias, cifrados, Android/data y obb); rutas con `..`, enlaces simbólicos y ambiguas se rechazan. Sin `MANAGE_EXTERNAL_STORAGE` ni `QUERY_ALL_PACKAGES`; «Acceso de uso» solo para tamaños. El historial y el diagnóstico guardan solo cifras, nunca rutas ni nombres. Ver docs/herramientas/cleandroid.md.
  - **Device Tools (sin publicar):** ADB clásico por TCP solo hacia IPv4 privadas de la red local, con la autorización que muestra el TV; nunca abre puertos ni escucha, nunca prueba PIN o contraseñas ni fuerza emparejamientos, y el descubrimiento solo escucha mDNS cuando el usuario lo pide. Clave RSA propia por equipo, generada en el móvil y cifrada con Android Keystore (alias propio, fuera de copias); «Olvidar equipo» la borra. Todo comando sale de una lista blanca con argumentos validados (paquetes con regex estricta) y entrecomillados; la consola solo tiene órdenes de lectura. Optimización solo con `pm disable-user` reversible, nunca sobre protegidos ni desconocidos. Registros sin IP completas, claves ni salidas. No comparte datos con Finanzas ni con la Bóveda; corre en el mismo proceso y UID que AllThis (un proceso aparte con el mismo UID no aislaría); el complemento separado es una mejora futura. Ver docs/herramientas/device-tools.md.
  - **File Finder (sin publicar):** solo APIs oficiales (API REST pública de GitHub) y enlaces que añade el usuario; Reddit y Telegram no se implementan sin credenciales oficiales y no hay scraping. El token personal de GitHub es opcional, se guarda cifrado con `SecretStore` (Keystore, `noBackupFilesDir`, fuera de copias), solo se envía a `api.github.com` y nunca aparece en registros ni mensajes. Se rechazan enlaces con usuario, contraseña o claves de acceso. Descargas con el DownloadManager del sistema, con nombre seguro (sin rutas ni caracteres de control o bidi) y espacio libre comprobados; al terminar, tipo real por bytes mágicos, SHA-256 frente al publicado y firma de APK frente a la app instalada. Nunca se descomprime (sin riesgo de ZIP traversal ni bombas), instala ni abre nada automáticamente; sin `REQUEST_INSTALL_PACKAGES` ni permisos de almacenamiento. Diagnóstico solo con cifras. Ver docs/herramientas/file-finder.md.

- **Ciclo menstrual (0.9.18):** datos solo locales (tabla `cycle_days`), incluidos en las copias cifradas y nunca enviados a ningún servicio. El módulo se puede proteger con huella como cualquier otro. Nunca se indexa en el buscador (ni bloqueado ni desbloqueado), no sale en el widget ni en el resumen diario. El aviso opcional del día antes está desactivado por defecto y su título es «Recordatorio de AllThis» sin texto, salvo que el usuario active «mostrar el detalle»; además, como tarea con dueño `cycle`, se enmascara si el módulo está protegido. El registro de diagnóstico solo anota que se guardó un día, nunca la fecha ni el contenido. La pantalla avisa de que las previsiones son estimaciones y no un método anticonceptivo.
- **Registros personales (0.9.18):** locales y en las copias; cada módulo es protegible; sus avisos son tareas con dueño (se enmascaran con el módulo protegido) y el buscador oculta toda la categoría «Registros» si cualquiera de sus módulos está bloqueado.
- **Salud (fase 6):** solo local; se recomienda protegerla con huella (la app lo sugiere pero nunca cambia el ajuste sola). Los avisos de toma y de citas se ocultan si Salud está protegida y bloqueada. El buscador solo indexa títulos (no notas) y se oculta con el módulo bloqueado. El registro de diagnóstico no guarda nombres de medicamentos. AllThis no da consejos médicos ni calcula dosis.
- **Exportar inventario (fase 6):** el CSV se guarda donde elija el usuario (selector del sistema); los textos que empiezan por = + - @ se neutralizan para que una hoja de cálculo no los ejecute como fórmula.

## CyberLab (NODE-CYB, sin publicar)
- Uso **defensivo** sobre la red y los equipos propios o autorizados. No hay explotación, pruebas de contraseñas, robo de credenciales, ataques Wi-Fi, desautenticación, evasión ni análisis de equipos de Internet. Ver docs/herramientas/cyberlab.md.
- **Destinos:** solo literales IP (nunca se resuelve un nombre para escanear). Puertos: solo IP privadas (10/8, 172.16/12, 192.168/16) e IPv6 ULA (fc00::/7); se rechazan públicas, CGNAT, 169.254/16, fe80::/10, multidifusión, reservadas y 0.0.0.0; loopback solo con un parámetro `internal` que usan las pruebas. Barrido: la IP del teléfono debe ser privada y solo se sondea su /24 (o la subred si es más pequeña), filtrando otra vez cada IP contra la subred.
- **Límites:** barrido 16 conexiones a la vez y 500 ms por intento; puertos 32 a la vez, 800 ms, máx. 1024 puertos y UN equipo por análisis; todo cancelable. Solo conexión TCP normal; como mucho se leen 128 bytes que el servicio mande solo (nunca se envía nada). Ping del sistema con argumentos separados (sin shell), máx. 10 intentos.
- **Confirmaciones:** «Es mi red o tengo permiso» antes del barrido y «Es mi equipo o tengo permiso» antes de los puertos.
- **Privacidad:** el SSID solo se lee si el usuario concede la ubicación al pulsar «Ver el nombre de la Wi-Fi»; no se usa `NEARBY_WIFI_DEVICES` ni `QUERY_ALL_PACKAGES`; la MAC de otros equipos no está disponible en Android 10+. La resolución inversa (rDNS) solo se hace si el DNS del sistema es privado y no hay VPN ni DNS privado, para que las consultas no salgan a Internet. URL y QR se analizan como texto: nunca se abren.
- **Registros:** solo recuentos (`sweep hosts=… alive=…`, `ports checked=… open=…`); nunca IP completas, nombres de equipos, hashes ni nombres de archivos. `toString` de equipos, informes y contraseñas generadas no muestra los datos.
- **Almacenamiento:** inventario e informes en `filesDir/cyberlab/`, JSON cifrado (AES-256-GCM, clave «cyberlab-dek» envuelta por Keystore), fuera de las copias. Nada se borra solo (informes máx. 200: se pide borrar alguno). El APK elegido se copia a `cache/cyberlab-apk/` solo para leerlo y se borra al momento; nunca se instala. Exportación por `CyberLabFileProvider` (solo `cache/cyberlab-share/`, vaciada en cada exportación).
- Permiso nuevo: `ACCESS_WIFI_STATE` (solo lectura). `INTERNET`, `ACCESS_NETWORK_STATE` y la ubicación ya los tenía la app.

## Revisión de seguridad (fase 4, 2026-12-04)

### Módulos protegidos fuera de su pantalla
`ModuleAccess` (core-data) calcula qué módulos están protegidos y cuáles siguen **bloqueados en esta sesión**.
- **Inicio:** si Calendario/Cuentas, Recordatorios o Finanzas están bloqueados, sus tarjetas no muestran nada y aparece «Contenido protegido oculto» (un toque pide huella/PIN y desbloquea todos a la vez). La rejilla solo muestra el nombre del módulo.
- **Buscador universal:** las categorías bloqueadas se excluyen de resultados **y** de sugerencias; un aviso permite desbloquear. La bóveda nunca se indexa. Ausencias marcadas como sensibles: se indexan como «Ausencia protegida», sin motivo ni notas.
- **Notificaciones:** se decide con la protección **persistente** (no con el desbloqueo de la sesión, porque la notificación puede verse con el móvil bloqueado). Eventos, tareas, presupuestos y suscripciones de módulos protegidos usan textos genéricos («Aviso de un evento protegido», «Recordatorio protegido», «Abre AllThis para ver el detalle»). La pantalla de alarma muestra «Evento protegido».
- **Notificaciones ya visibles (corregido en 0.5.0):** al proteger un módulo (y al arrancar) `ProtectedNotifications.mask` sustituye cada notificación activa que dependa de él por una nueva genérica («Aviso protegido»), sin los extras del original (texto ampliado incluido). Cada notificación guarda los módulos de los que depende (`com.allthis.MODULES`); las de versiones anteriores se deducen por su id. Los recordatorios de suscripciones, documentos y garaje guardan su texto real con un dueño (`ownerModule`) y se muestran enmascarados mientras el módulo esté bloqueado; editarlos no pierde el texto.
- **Ubicación (0.5.0):** solo lecturas puntuales cuando el usuario lo pide y geovallas de Android para los lugares guardados; sin historial de recorridos. El aviso de la compra no tiene acciones y respeta la protección del módulo Compra.
- **Widgets:** todavía no existen (fase 7). Cuando se creen deberán usar la misma regla que las notificaciones.

### Bóveda
Desde la fase 4 se cifran también título, etiquetas, enlace y nombre original del archivo. Al arrancar, `protectLegacyVaultMetadata()` cifra los metadatos de documentos movidos a la bóveda en versiones anteriores (idempotente, sin borrar nada). Si un campo no se puede abrir se muestra «Documento protegido» y el dato cifrado se conserva.

### Gestión de claves (corregido)
- Antes, `SecretStore.get()` devolvía `null` tanto si la clave no existía como si el Keystore fallaba, y `getOrCreateKey()` podía **crear una clave nueva encima de la buena**, dejando la bóveda ilegible. Ahora un fallo lanza `KeyUnavailableException` y nunca se sobrescribe; antes de escribir se guarda `.prev`.
- `VaultCipher.encryptString` ya no trata como cifrado un texto del usuario que empiece por `enc1:` sin poder descifrarlo.
- Si el Keystore no puede abrir la contraseña de recuperación guardada, la copia automática falla con un mensaje claro pidiendo escribirla de nuevo (no se sustituye en silencio).
- Iteraciones PBKDF2 subidas a 600 000 (OWASP 2023).

### Copias y restauración (auditado)
- Formato 2: los campos cifrados con la clave del teléfono (`enc1:`) se exportan como `{"sec": …}` **dentro** de la copia cifrada con la contraseña, y se vuelven a cifrar con la clave del teléfono destino al restaurar. Se siguen leyendo copias de formato 1.
- Prueba automática: los bytes de la copia no contienen ningún texto de finanzas, trabajo ni de la bóveda en claro, ni el prefijo `enc1:`; la restauración en «otro teléfono» (otra clave) recupera todo.
- La copia de Google de Android solo incluye `files/backups/` (ya cifrado). El registro de diagnóstico, las claves y los ajustes de seguridad nunca se copian.

### Detección de gastos por notificaciones
- `BankNotificationService` está **desactivado en el manifiesto** y solo se activa tras el consentimiento explícito en AllThis; además Android exige conceder «Acceso a notificaciones».
- Solo se leen las apps que el usuario marca una a una. Los avisos con códigos, OTP, claves o contraseñas se descartan sin procesar. El texto del aviso **nunca se guarda**: solo importe, comercio, fecha y, si venían enmascarados, los 4 últimos dígitos.
- El registro de diagnóstico solo anota el perfil (p. ej. «kutxabank») y el resultado, nunca importes ni comercios.

### SQLCipher: evaluación
**Decisión: no se activa todavía (planificado para la fase 8).** Motivos: añade ~3–4 MB nativos por ABI, penaliza el arranque y la búsqueda FTS, y una migración mal hecha puede **perder todos los datos**, lo que viola la regla de no borrar datos del usuario. Mientras tanto, la base de datos está protegida por el sandbox de Android y el cifrado basado en archivos (FBE), y lo más sensible (bóveda, notas de nóminas y ausencias) ya va cifrado con la clave de Keystore.

Estrategia de migración prevista (segura, sin pérdida):
1. Crear una clave aleatoria de 256 bits, envolverla con Android Keystore (`SecretStore`, `noBackupFilesDir`).
2. Hacer antes una copia interna cifrada (`backup-safety/`).
3. Con la base cerrada: `ATTACH 'allthis-enc.db' AS enc KEY …; SELECT sqlcipher_export('enc'); DETACH`.
4. Verificar en la nueva: `PRAGMA cipher_integrity_check`, `PRAGMA integrity_check`, número de filas por tabla y versión de esquema idénticos.
5. Solo entonces cambio atómico de archivos (rename) y marca en preferencias. La base en claro se conserva hasta que la nueva abre correctamente en el siguiente arranque; después se borra con `SQLiteDatabase.deleteDatabase`.
6. Si algo falla en cualquier paso se sigue usando la base original y se registra el error (sin datos).
7. Si el Keystore pierde la clave, la recuperación es la copia de seguridad con contraseña (que no depende del Keystore).

## Google Drive (0.9.4)
- Solo el ámbito `drive.appdata` (no sensible): AllThis ve únicamente su carpeta privada *appDataFolder*, nunca el resto del Drive del usuario.
- Solo se sube la copia ya cifrada con la contraseña de recuperación; ni la contraseña ni la base de datos en claro salen del teléfono.
- No se guarda ninguna contraseña de Google ni el token: se pide a Google Play Services cada vez. Los registros solo anotan el código de error, nunca el token ni el correo.
- El estado de la conexión (correo, fechas) vive en `allthis_cloud` (DataStore), fuera de las copias y de la copia de Google de Android.

## IPTV Analyzer (NODE-IPT, sin publicar)
- Solo listas propias, públicas autorizadas o de un proveedor con acceso legítimo. No reproduce, no descarga, no prueba usuarios ni contraseñas y no elude restricciones.
- Las comprobaciones de red solo se hacen si el usuario marca «Tengo permiso para comprobar esta lista»: HEAD o GET de 1 KB, máximo 4 a la vez, 3 redirecciones y 500 canales por pasada.
- Anti-SSRF: solo http/https; IP privadas, loopback, enlace local y CGNAT bloqueadas (también tras una redirección) salvo «Es un equipo de mi red»; 0.0.0.0, multidifusión y reservadas, siempre.
- Credenciales de las URL siempre enmascaradas («•••») en pantalla, `toString` y registros; listas en JSON cifrado (AES-256-GCM, clave «iptv-dek» envuelta por Keystore) en `filesDir/iptv/`, fuera de las copias. Exportación sin credenciales por defecto, por `IptvFileProvider` (solo `cache/iptv-share/`).
- Riesgos conocidos: http en claro bloqueado por Android (no se ha cambiado la política de la app) y DNS rebinding entre la comprobación y la conexión. Ver docs/herramientas/iptv.md.

## App de iPhone (rama `ios`)

- **Datos solo en el iPhone.** Se guardan en un JSON propio dentro de la app. Los campos nuevos siempre llevan valor por defecto y nada se borra al actualizar.
- **Copia de seguridad** (revisión del 8-dic, docs/IOS_BACKUP_REVIEW.md):
  - «Exportar copia cifrada» y la de Google Drive: formato `ALLTHIS1` de Android (PBKDF2-HMAC-SHA256 con 600 000 iteraciones y AES-256-GCM por trozos de 64 KB). Contraseña con las reglas de Android (10 caracteres, no repetitiva ni común) y repetida. Dentro, datos y archivos con un índice SHA-256 que se comprueba entero antes de restaurar.
  - La exportación sin cifrar (JSON) solo sale tras un aviso explícito. Con el bloqueo de la app o secciones protegidas, cualquier exportación pide antes Face ID o el código.
  - Restaurar nunca borra ni sobrescribe: añade lo que falta, toma los ajustes solo si aquí siguen de fábrica y guarda el estado anterior para «Deshacer la última restauración» (con confirmación). Rutas de archivos de la copia validadas (sin `..` ni rutas absolutas).
  - La bóveda nunca va en la copia general ni en Drive. La contraseña de la copia no se guarda ni se registra.
  - Límite iOS: sin copias automáticas con la app cerrada; hay recordatorio en el Inicio y por notificación.
  - Pendiente: los tokens de Drive están en un archivo protegido de la app; pasarán al Llavero cuando Drive tenga su ID de cliente.
- **Bóveda:**
  - Cifrado AES-GCM con la clave en el Llavero, solo en este dispositivo.
  - Al sacar un elemento, solo se borra de la bóveda tras comprobar su SHA-256 en Documentos.
- **Bloqueo por sección:**
  - Pide Face ID o el código del iPhone.
  - Mientras está bloqueada, la sección no aparece en Inicio, buscador, asistente ni resúmenes, y sus avisos llevan texto genérico.
  - Se vuelve a bloquear al pasar la app a segundo plano.
- **Enlaces `allthis://`:**
  - `capturar` y `gasto` piden confirmación antes de guardar.
  - `aparcar` guarda solo si hay ubicación y siempre enseña lo que hizo, con «Deshacer».
- **IA local:**
  - El modelo (Qwen3 0,6B, Apache 2.0) se descarga solo si la persona lo pide, por https, con SHA-256 fijado por archivo.
  - El texto se procesa en el iPhone. La respuesta solo se muestra y no ejecuta acciones.
- **Device Tools:**
  - Solo equipos de la red local y tras la autorización en su pantalla.
  - Las órdenes van en lista blanca, la consola es de solo lectura y la optimización es reversible.
  - La clave ADB está en el Llavero. No se registran claves, salidas ni IP completas.
- **Sin servicios de pago, publicidad ni secretos en Git.** Drive y Gmail siguen inactivos hasta tener el ID de cliente OAuth de iOS del propietario.
