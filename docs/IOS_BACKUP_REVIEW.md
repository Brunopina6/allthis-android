# Revisión de copias de seguridad, Google Drive y seguridad: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, lo que hace Android en copias y seguridad (`core-backup`
—`BackupEngine.kt`, `AutoBackup.kt`, `BackupModels.kt`—, `core-cloud` —`CloudBackup.kt`, `DriveApi.kt`—, `core-security`
—`SecureStream.kt`, `Secrets.kt`, `PasswordPolicy.kt`, `DeviceAuth.kt`, `UnlockSession.kt`— y, de `feature-settings`, solo
`SecurityBackupScreens.kt`, `BackupViewModel.kt` y `GoogleDriveSection.kt`) con el iPhone
(`ios-shared/src/commonMain/kotlin/com/allthis/ios/`).

**Por qué importa:** la propietaria ya no tendrá Android, así que la copia del iPhone es lo único que protege sus datos.

Lógica nueva en `data/Backup.kt` (`BackupPassword`, `ZipWriter`, `IPhoneBackup`, `BackupMerge`, `BackupReminder`,
`BackupSummary`); cambios en `data/Store.kt` (`restoreIPhone`, `undoRestore`, `markBackup`), `data/AndroidCrypto.kt`
(`SecureStreamWriter` sin copias intermedias, mismo formato), `data/AndroidImport.kt` (`open` reconoce la copia completa del
iPhone), `data/GoogleDrive.kt` (`OpenedBackup.IPhone` con archivos), `data/Reminders.kt` (aviso de copia) y `data/Models.kt`
(`backupLastAt`, `backupRemindDays`). Pantallas: `ui/BackupCard.kt` (nueva, en Ajustes › Copia de seguridad), `ui/DriveCard.kt`
y `ui/Home.kt` (tarjeta «Toca hacer una copia»). Pruebas en `CopiasSeguridadTest.kt` (13) y, adaptadas, en
`RemindersBackupTest.kt`.

**Leyenda:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ➖ no aplica o límite de iOS.

## Lo que se encontró (antes de esta revisión)

1. **«Exportar copia» salía en JSON sin cifrar**, con todo: notas, finanzas, salud, documentos, listas IPTV, servidor del
   Asistente… Android cifra siempre sus copias con la contraseña de recuperación.
2. **La copia no llevaba los archivos.** Notas de voz, escaneos, PDF, documentos y fotos de las cuentas atrás y del perfil no
   iban ni en el JSON ni en la de Drive. En un iPhone nuevo se perdían (y al importar, `files` se descartaba siempre, también
   en el mismo iPhone).
3. **Restaurar perdía muchos campos.** `importJson` solo juntaba las listas de `mergeIn`; en un iPhone nuevo no volvían, entre
   otros: tema y tono, avisos y su hora, resumen de la mañana y de la noche, horas de descanso, bloqueo y secciones protegidas,
   etapas de avisos del garaje, filtros de recarga, carburante y radio, precio por km, trayectos con Movimiento y sus
   descartes, Device Tools (TV guardados e historial), informes de CyberLab, descargas y avisos de File Finder, servidor del
   Asistente, historial de limpiezas, inicio personalizado, módulos apagados, chinchetas, modo sencillo, ciclo, enlaces con el
   Calendario de Apple, suscripciones descartadas, historial del buscador, foto de perfil…
4. **No había forma de deshacer una restauración** (Android: «Deshacer la última restauración»).
5. **Drive aceptaba contraseñas de 8 caracteres y sin repetirlas** (Android exige 10 y la pide dos veces al crearla).
6. **Nada recordaba hacer copia** (en Android la hace sola cada N días).

Todo eso queda resuelto abajo, salvo lo que iOS no permite.

## Formato de la copia del iPhone

| Capa | Detalle |
|---|---|
| Cifrado (por fuera) | El mismo `ALLTHIS1` de Android (`core-security/SecureStream.kt`): cabecera de 38 bytes con versión, modo contraseña, iteraciones, sal (16) y prefijo de nonce (8); clave con **PBKDF2-HMAC-SHA256, 600 000 iteraciones**; **AES-256-GCM** en trozos de 64 KB con la cabecera, el número de trozo y la marca de último como datos asociados (no se pueden quitar, cambiar ni reordenar trozos). Lo cifra `SecureStreamWriter` (Kotlin común, el mismo código en el iPhone y en las pruebas) y lo descifra `SecureStreamReader`. Una prueba lo descifra con `javax.crypto`, exactamente como Android |
| Contenido (por dentro) | ZIP sin comprimir: `iphone.json` (todo `AppData` menos la bóveda), `files/<ruta>` (los archivos a los que apuntan los datos) e `iphone-manifest.json` (`app`, `platform: "iphone"`, `format: 1`, fecha y, por entrada, ruta, tamaño y SHA-256) |
| Comprobación al abrir | Se lee **toda** la copia antes de tocar nada: contraseña (etiqueta GCM), índice, que no sobre ni falte ninguna entrada, tamaño y SHA-256 de cada una y rutas seguras (sin `..`, sin barra inicial). Si algo no cuadra: «La copia está dañada o incompleta. No se ha cambiado nada.» |
| Nombre | `AllThis-iPhone-AAAAMMDD-HHMMSS.allthis` (el mismo que ya usaba Drive) |
| Compatibilidad | El iPhone abre: esta copia, las copias `.allthis` de Android, las de Drive anteriores (JSON cifrado) y los JSON sin cifrar de antes. La app de Android **no** abre la copia del iPhone (por dentro no es su `data.json`); no hace falta, porque ya no habrá Android |
| Archivos que entran | Notas de voz, escaneos y PDF (`files`), documentos con archivo, fotos de las cuentas atrás y foto de perfil. Hasta **150 MB** de archivos por copia (se prepara en memoria): lo que no cabe o ya no estaba se dice al terminar («N archivos no caben (X MB)… compártelos aparte desde Documentos») y queda anotado en el índice. Las descargas de File Finder no entran (se vuelven a bajar) y el modelo de IA tampoco |
| Bóveda | Nunca va en la copia general ni en Drive. Tiene su propia copia con contraseña (Documentos › Bóveda), cifrada igual |

## Exportar

| Android | iPhone | Estado |
|---|---|---|
| Copia cifrada con la contraseña de recuperación | «Exportar copia cifrada»: contraseña y «Repite la contraseña», se cifra en segundo plano (`Dispatchers.Default`) y se comparte con la hoja de iOS (Archivos, iCloud Drive, AirDrop, correo…); el temporal se borra al cerrar la hoja | 🆕 |
| Reglas de la contraseña (`PasswordPolicy`: 10 caracteres, no repetitiva, no común, que coincidan) | `BackupPassword.problem`, mismos mensajes; también para subir a Drive (antes, 8 y sin repetir) | 🆕 |
| La copia lleva los archivos (`files/store`, `files/photos`) | `files/<ruta>` con SHA-256 en el índice | 🆕 |
| Índice con SHA-256 de cada entrada (`manifest.json`) | `iphone-manifest.json` | 🆕 |
| — (no existe en Android) | «Exportar sin cifrar (JSON)»: solo tras un aviso en rojo («cualquiera que tenga el archivo puede leer…»; no lleva archivos) y «Sí, exportar sin cifrar» | 🆕 opción explícita |
| — (Android no lo pide) | Con el bloqueo de la app o secciones protegidas, exportar (cifrada, sin cifrar o a Drive) pide Face ID o el código: si no, cualquiera con el móvil desbloqueado podría sacarlo todo con una contraseña suya. Sin código en el iPhone no se impide (no hay con qué comprobarlo) | 🆕 más estricto que Android |
| Fecha y tamaño de la última copia | «Última copia: 8 dic 2026 (hace 3 días)» (`backupLastAt`; cuenta la cifrada, la JSON y la de Drive). iOS no dice si la hoja de compartir se canceló: cuenta como hecha al prepararla | 🟡 |
| Guardar la contraseña para las copias automáticas (Keystore) | No se guarda: no hay copias automáticas que la necesiten (ver abajo); se escribe cada vez | ➖ |

## Restaurar

| Android | iPhone | Estado |
|---|---|---|
| Elegir el archivo, contraseña, resumen y confirmar | «Importar copia» acepta `.allthis` (del iPhone o de Android) y el JSON de antes; con `.allthis` pide la contraseña; enseña qué trae («Copia del iPhone del 8 dic 2026: 12 notas, 30 tareas…, 5 archivos») y solo se añade al pulsar «Añadir a este iPhone» | ✅ |
| Verificar toda la copia antes de tocar nada | `IPhoneBackup.read` (índice, tamaños, SHA-256, rutas) y GCM | ✅ |
| Sustituye los datos (con copia previa) | **No sustituye nunca: junta.** Añade lo que falta por identificador (`mergeIn`) y, con `BackupMerge`, el resto de `AppData`: ajustes solo si aquí siguen como vienen de fábrica, listas añadiendo lo que falta, mapas añadiendo claves. Lo cambiado en este iPhone gana. Un campo nuevo de `AppData` se restaura solo (el código trabaja sobre el JSON del descriptor) | ✅ más prudente |
| Archivos | Se guardan los de la copia que aún no estén (nunca se sobrescribe uno que ya existe) y solo se anotan archivos, documentos, fotos y descargas cuyo archivo está en este iPhone: no quedan referencias rotas | 🆕 |
| «Deshacer la última restauración» | Antes de cambiar nada se guarda el estado (`allthis.json.antes-de-restaurar`, en la carpeta protegida de la app); «Deshacer la última restauración» pide confirmación («lo que hayas cambiado después también se pierde») y vuelve a él. La bóveda no cambia y los archivos guardados al restaurar no se borran. También tras traer una copia de Android | 🆕 |
| Copias antiguas | JSON de la primera versión (sin los campos nuevos y con campos que ya no existen), Drive de antes (JSON cifrado) y `.allthis` de Android: se siguen restaurando con los valores por defecto | ✅ (probado) |
| Restaurar la copia interna que devuelve la copia de Google de Android | iOS no tiene equivalente para una app de LiveContainer | ➖ |

## Copia automática y recordatorio

| Android (`AutoBackup`, `BackupWorker`) | iPhone | Estado |
|---|---|---|
| Copia cada N días con la app cerrada (WorkManager), solo con Wi-Fi, batería y espacio | **Límite iOS:** no hay forma fiable de ejecutar una tarea periódica larga con la app cerrada (BGTaskScheduler decide cuándo y no da para cifrar con 600 000 iteraciones ni compartir a otra app); además, con LiveContainer no está comprobado que una app de dentro pueda registrarlas | ➖ |
| Equivalente posible | «Recordarme hacer copia: Nunca / Cada 7 / 14 / 30 días» (por defecto 7). Al abrir la app, si toca y hay datos, tarjeta «Toca hacer una copia» en el Inicio (lleva a Ajustes). Con los avisos activados y tras la primera copia, una notificación el día que toca a la hora de los avisos (si ya pasó, al día siguiente) | 🆕 |
| Carpeta adicional con N versiones | La hoja de iOS deja guardar en cualquier carpeta de Archivos o iCloud Drive; no se puede escribir allí después sin la persona | ➖ |
| Copia de Google de Android (25 MB) | Sin equivalente. La copia de iCloud del propio iPhone puede llevar la carpeta de la app, pero con LiveContainer está dentro de la de LiveContainer: **sin comprobar** | ➖ |

## Google Drive

| Android (`CloudBackup`, `DriveApi`) | iPhone (`GoogleDrive`, `DriveSync`) | Estado |
|---|---|---|
| Ámbito `drive.appdata`, carpeta oculta de la app | Igual | ✅ |
| Inicio de sesión sin guardar la contraseña de Google | OAuth con PKCE (cliente iOS sin secreto) en la pantalla segura de iOS | ✅ |
| Sube la copia cifrada | Ahora la copia **completa** (datos y archivos), la misma que «Exportar copia cifrada»; contraseña con las reglas de Android y repetida | 🆕 |
| Conserva las N más recientes | Las 5 más recientes del iPhone; las de Android no se tocan nunca | ✅ |
| Restaurar desde Drive con resumen | Igual, y ahora también trae los archivos y se puede deshacer | 🆕 |
| Subida automática tras cada copia | Sin copia automática no hay subida automática | ➖ |
| Funciona hoy | **No:** falta el ID de cliente OAuth de tipo iOS, que crea la propietaria en Google Cloud (`GoogleDrive.CLIENT_ID` vacío; la tarjeta dice «Pendiente»). No se ha inventado ninguno | 🟡 |
| Tokens | El de acceso y el de renovación se guardan en `google-drive.json` dentro de la carpeta de la app (protegida por iOS mientras el iPhone está bloqueado). Más seguro sería el Llavero (`ThisDeviceOnly`); queda pendiente para cuando Drive esté activo | 🟡 |

## Seguridad

| Android (`core-security`) | iPhone | Estado |
|---|---|---|
| `SecureStream` (PBKDF2-SHA256 + AES-256-GCM por trozos) | `SecureStreamReader` y `SecureStreamWriter` en Kotlin común, comprobados contra `javax.crypto` | ✅ |
| `SecretStore` con clave de Keystore no exportable | Clave de la bóveda en el Llavero (`WhenUnlockedThisDeviceOnly`), claves ADB en el Llavero | ✅ (sin `SecretStore` general) |
| `VaultCipher` | Bóveda AES-256-GCM con la clave del Llavero; copia propia con contraseña | ✅ |
| `DeviceAuth` (huella, rostro o PIN) | `Biometrics` (Face ID, Touch ID o código) | ✅ |
| `UnlockSession` (módulos desbloqueados hasta salir) | `NodeLock`: se cierran al pasar a segundo plano; «Volver a bloquear tras…» para el bloqueo general | ✅ |
| Cambiar una protección exige autenticarse | Activar o quitar el bloqueo y alargar el tiempo piden Face ID | ✅ |
| Exportar con secciones protegidas | Pide Face ID (Android no) | 🆕 |
| Ocultar en recientes / bloquear capturas | «Ocultar en el selector de apps»; iOS no deja bloquear capturas | 🟡 límite iOS |
| Registros sin datos sensibles | Ni la contraseña ni el contenido salen en registros ni mensajes; los mensajes de error no incluyen rutas ni datos | ✅ |

## Datos

Solo campos nuevos con valor por defecto en `AppData` (nada se borra ni se renombra):
- `backupLastAt: Long = 0` — cuándo se preparó la última copia (0 = ninguna).
- `backupRemindDays: Int = 7` — cada cuántos días recordarla (0 = nunca).

No hay ninguna migración de cifrado sobre datos existentes: los datos del iPhone siguen como estaban; solo las copias nuevas van
cifradas.

## Pruebas

`CopiasSeguridadTest` (13):
- **`cadaCampoDeAppDataVuelveIgualConLaCopiaCifrada`**: rellena **cada campo de `AppData`** por su descriptor de serialización
  con valores distintos de los de fábrica (y las listas con un elemento con todos sus campos), comprueba que no queda ninguno
  de fábrica, hace la copia cifrada con archivos, la abre en un iPhone «nuevo» (sin datos ni archivos) y exige que lo
  restaurado sea **exactamente igual** (salvo la bóveda y la versión del formato), también al volver a abrir la app. Si mañana
  se añade un campo a `AppData` que la copia pierde, esta prueba falla (comprobado: quitando un campo de la restauración, falla).
- `cadaCampoDeAppDataVuelveIgualConElJsonSinCifrar`: lo mismo con el JSON; restaurar dos veces no cambia nada; la bóveda no va.
- `sinSusArchivosNoSeAnotanReferenciasRotas`, `nuncaSobrescribeUnArchivoQueYaEsta` (y rechaza `../`).
- `copiasAntiguasSeSiguenRestaurando` (JSON de la primera versión con un campo que ya no existe, y Drive de antes).
- `restaurarNoBorraNiPisaYSePuedeDeshacer`.
- `formatoCifradoCompatibleYComprobado` (600 000 iteraciones reales, descifrado con `javax.crypto` y ZIP leído con
  `java.util.zip`, contraseña equivocada), `copiaManipuladaNoSeRestaura` (un byte cambiado en el ZIP o en el cifrado),
  `archivosQueNoCabenSeDicen`, `contrasenaComoLaDeAndroid`, `recordatorioDeCopia`.
- Pantalla: `exportarCifradaEImportarDesdeAjustes` (contraseña corta rechazada, exportar, importar en otro iPhone con
  contraseña, nada cambia hasta confirmar, deshacer) y `conSeccionesProtegidasExportarPideFaceId`.

`RemindersBackupTest` se adaptó al flujo nuevo sin cambiar lo que comprueba: la exportación en JSON pasa por su confirmación y
la importación por «Añadir a este iPhone».

## Límites y pendiente

- **Sin probar en el iPhone real:** la hoja de compartir con el `.allthis`, el tiempo de cifrar (PBKDF2 de 600 000 vueltas y
  AES-GCM en Kotlin puro, sin CommonCrypto) con copias grandes, la memoria con 150 MB de archivos, y la notificación.
- Copia automática con la app cerrada: imposible en iOS (ver arriba); en su lugar, recordatorio.
- Más de 150 MB de archivos: lo que no cabe se avisa y se comparte aparte. Una copia por partes o en streaming a disco sería el
  siguiente paso si hace falta.
- Google Drive inactivo hasta tener el ID de cliente OAuth de iOS (lo crea la propietaria). Tokens al Llavero cuando se active.
- La app de Android no abre la copia del iPhone.

## Mejoras del 9-dic (segunda pasada)

Pruebas en `MejorasInicioTest.kt`; cada una falla con el código de antes. Sin campos nuevos en `AppData`.

| Qué | Antes | Ahora | Estado |
|---|---|---|---|
| Notificación de copia tras hacerla | Hacer la copia no reprogramaba los avisos (la fecha de la última copia no estaba entre los campos vigilados): «Toca hacer una copia» llegaba igual al día siguiente | Los avisos se reprograman cuando cambia cualquier aviso del plan (`ReminderSync`) | 🆕 9-dic |
| «Última copia: … (hoy)» | Se contaban periodos de 24 h: una copia de anoche a las 23:00 vista a las 8:00 salía «(hoy)» con la fecha de ayer | Días de calendario (`BackupReminder.daysSince`); «Toca hacer una copia» y la notificación usan la misma cuenta. La fecha del aviso se suma por días (antes, con el cambio de hora de primavera, podía llegar un día tarde) | 🆕 9-dic |
| «Deshacer la última restauración» | Se miraba una vez al abrir Ajustes: tras traer la copia de Android desde su tarjeta no salía hasta salir y volver | Se vuelve a mirar con cada cambio de datos | 🆕 9-dic |
| Importar un JSON de otra app | Cualquier `{…}` se tomaba por una copia del iPhone («solo ajustes») y se ofrecía añadirlo | Solo si tiene algún campo de `AppData` (sin contar `version`) y se lee como tal (`IPhoneBackup.looksLikeJson`); si no, «Ese archivo no es una copia de AllThis. No se ha cambiado nada.» | 🆕 9-dic |
