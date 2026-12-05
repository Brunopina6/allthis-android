# Copia de seguridad y restauración (nodo NODE-BKP, módulo `core-backup`)

## Qué se copia
Base de datos completa (acontecimientos, avisos, ciclos, tareas, notas, documentos, bandeja, historial de búsqueda, finanzas —movimientos, categorías, reglas, presupuestos, tickets, suscripciones, préstamos— trabajo —empleos, turnos, horas extra, nóminas, ausencias—, y la Agenda ampliada —«última vez» con su historial, gestiones con su historial, rutinas con sus pasos y días hechos—, y las Herramientas —historial y favoritos de códigos QR (las contraseñas Wi-Fi van dentro de la copia cifrada) y temporizadores—),
archivos importados y escaneados, fotos de acontecimientos, documentos de la bóveda y preferencias de la app.
No se copian: ajustes de seguridad del teléfono (bloqueo, huella, ventana segura), claves del Keystore ni el registro de diagnóstico.
El índice del buscador se regenera solo.

## Formato `.allthis`
ZIP dentro de un flujo cifrado `SecureStream` (core-security):
- AES-256-GCM por bloques de 64 KB; clave derivada de la **contraseña de recuperación** con PBKDF2-HMAC-SHA256 (600 000 iteraciones en copias nuevas; cada copia guarda su número; sal aleatoria).
- Cada bloque autentica su posición y si es el último: se detectan contraseña errónea, alteraciones, bloques reordenados y archivos truncados.
- Entradas: `files/…` (la bóveda va descifrada **dentro** del archivo cifrado para poder abrirse en otro teléfono), `data.json`, `prefs.json` y `manifest.json` con el SHA-256 y tamaño de cada entrada.
- Formato 2 (fase 4): los textos cifrados con la clave del teléfono se guardan como `{"sec": …}` dentro de la copia cifrada y se vuelven a cifrar con la clave del teléfono destino. Se leen también copias de formato 1.
- Rutas validadas (sin `..`, solo `store/`, `photos/`, `vault/`).

## Restaurar (siempre seguro)
1. Se descifra y verifica **toda** la copia (hashes, versión, rutas) sin tocar nada. Una copia de una versión más nueva se rechaza.
2. Si hay datos del usuario, se guarda una copia interna del estado actual (`backup-safety/`, cifrada con una clave del teléfono) → «Deshacer la última restauración».
3. Los archivos se preparan en `restore-staging/` (la bóveda se vuelve a cifrar con la clave del teléfono nuevo).
4. Los datos se sustituyen en **una única transacción**; si el hash de `data.json` no coincide, se revierte.
5. Se cambian las carpetas. Si la app se cierra tras el paso 4, `recoverInterrupted()` lo completa al arrancar; si se cierra antes, se descarta y nada cambia.
6. Se reprograman alarmas, se reanuda el OCR pendiente y se restauran preferencias. Los permisos de Android se vuelven a pedir.

## Copias automáticas
- WorkManager (`allthis-backup`), diaria o semanal, con batería y espacio suficientes; «solo Wi-Fi» opcional; hasta 3 reintentos.
- Copia interna `files/backups/ultima.allthis` (+ `ultima.json` con fecha y versión, sin contenido).
- Carpeta adicional opcional (selector de carpetas del sistema) con rotación de N copias; solo se borran archivos `AllThis-copia-AAAAMMDD-HHMMSS.allthis`.
- La contraseña de recuperación se guarda envuelta con Android Keystore para poder hacer copias sin preguntar.

## Google
- **Copia de Google de Android (implementado):** `allowBackup=true` con reglas que incluyen **solo** `files/backups/` (la copia ya cifrada).
  Al reinstalar o estrenar teléfono con la misma cuenta, Android devuelve el archivo y AllThis ofrece restaurarlo en Inicio si está vacío. Límite de Google: 25 MB por app (la app avisa si se supera).
- **Exportar a Google Drive (implementado):** «Exportar copia…» abre el selector del sistema, donde se puede elegir Drive.
- **Copias en Google Drive (0.9.4, `core-cloud`):** «Conectar con Google» (AuthorizationClient, ámbito `drive.appdata`). Cada copia correcta encola su subida (`BackupHooks` → `CloudUploadWorker`, con Wi-Fi si así se eligió). Se sube la copia interna ya cifrada, a la carpeta privada *appDataFolder*, con rotación (3/5/10). Restaurar descarga la copia a la caché y sigue el flujo normal (contraseña, resumen, verificación de recuentos, deshacer). Si la sesión caduca, se pide volver a conectar; nunca se guarda la contraseña de Google. **Necesita el cliente OAuth del propietario** (pasos abajo); sin él Google responde con un error de configuración y la app lo explica.
- Huellas SHA-1 para los ID de cliente Android: app de prueba `com.allthis.app.debug` con la clave de depuración de este PC: `66:E7:44:F9:E0:40:B0:5D:D5:27:C1:38:12:43:7E:72:DC:07:39:B0`. App real `com.allthis.app`: la SHA-1 de su clave de firma (`keytool -list -v -keystore allthis-test.keystore`).

### Condiciones oficiales de Google Drive API (investigado el 2026-12-04)
- El ámbito adecuado para copias de una app es `https://www.googleapis.com/auth/drive.appdata` (carpeta oculta *appDataFolder*, solo accesible por la propia app). Google lo clasifica como **no sensible**: basta la verificación básica de la marca de la pantalla de consentimiento; no requiere la auditoría de seguridad de los ámbitos restringidos.
- `drive.file` (no sensible) permite crear archivos visibles en Drive del usuario. **No** se usarán `drive` ni `drive.readonly` (restringidos: exigen evaluación de seguridad CASA de pago).
- En Android, el inicio de sesión se hace con Credential Manager y los permisos de Drive con `AuthorizationClient` (Google Identity Services); el antiguo `GoogleSignIn` está obsoleto.
- Hay que cumplir la *Google API Services User Data Policy* (uso limitado: los datos solo para la copia, sin anuncios ni venta), tener política de privacidad pública y pedir el permiso en el momento de usarlo.
- Fuentes: [Choose Google Drive API scopes](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) · [Sensitive scope verification](https://developers.google.com/identity/protocols/oauth2/production-readiness/sensitive-scope-verification) · [Authorize access to Google user data (Android)](https://developer.android.com/identity/authorization) · [Store application-specific data](https://developers.google.com/workspace/drive/api/guides/appdata).

### Procedimiento para configurar OAuth (cuando el propietario lo decida)
1. Verificar antes la marca «AllThis» y tener la clave de firma de producción definitiva (no cambiar `applicationId` = `com.allthis.app`).
2. En Google Cloud Console (gratuito): crear un proyecto → «APIs y servicios» → habilitar **Google Drive API**.
3. «Pantalla de consentimiento de OAuth»: tipo externo, nombre de la app, correo de soporte, logotipo, enlace a la política de privacidad y al dominio; añadir solo el ámbito `drive.appdata` (y `drive.file` si se quiere exportar visible).
4. «Credenciales» → crear ID de cliente **Android** con el nombre de paquete `com.allthis.app` y la huella SHA-1 de la clave de firma (`keytool -list -v -keystore <keystore>`). Si se publica en Google Play con firma de apps de Play, añadir también la SHA-1 de la clave de firma de Play. Crear además un ID de cliente **Web** si se necesita `serverAuthCode` (no es necesario para copias locales).
5. Mientras la app esté «en pruebas», añadir las cuentas de prueba (máx. 100). Para producción, enviar a verificación de marca.
6. Solo entonces implementar en un nodo nuevo (`core-cloud`): `AuthorizationClient.authorize()` con `drive.appdata`, subir la misma copia `.allthis` ya cifrada (nunca datos en claro), rotación y restauración desde la lista. Sin credenciales dentro del código ni del repositorio.

### Estado de la configuración (2026-12-05)
- Proyecto de Google Cloud `allthis-516813` (gratuito, sin facturación). Google Drive API habilitada. Ámbito único `drive.appdata` (no sensible).
- Clientes OAuth **Android**: «AllThis prueba (debug)» para `com.allthis.app.debug` (SHA-1 de la clave debug de este PC) y «AllThis (app real)» para `com.allthis.app` (SHA-1 `19:51:66:30:54:E6:04:B2:08:29:4D:49:41:7A:26:AA:26:9A:BF:29`, clave de pruebas). Si se publica en Play, añadir otro con la SHA-1 de firma de Play.
- Web pública (repositorio `Brunopina6/brunopina6.github.io`, GitHub Pages): página principal `https://brunopina6.github.io/`, política de privacidad `/privacidad.html`, condiciones `/condiciones.html`. Dominio `brunopina6.github.io` verificado en Search Console (archivo `google34ddcebc98f2b0e7.html`: no borrarlo) y añadido como dominio autorizado.
- Sin logotipo a propósito: subirlo obliga a enviar la marca a verificación.
- Estado de publicación: **En producción** (tipo externo). El Centro de verificación indica que no hace falta verificación porque no se piden permisos sensibles ni restringidos. Cualquier comprador conecta su propia cuenta de Google; no hay lista de usuarios de prueba.

## Si se pierde la contraseña
Las copias no se pueden abrir: ni AllThis ni nadie puede recuperarlas. El teléfono original sigue funcionando y puede crear una nueva contraseña (las copias nuevas usarán la nueva).

## Pruebas
`core-backup/src/test/.../BackupEngineTest.kt`: ida y vuelta completa, finanzas y trabajo cifrados sin texto en claro en los bytes de la copia, deshacer, contraseña incorrecta, copia dañada y truncada sin cambios, restaurar en «otro teléfono» con otra clave de Keystore, restauración interrumpida, rutas maliciosas, versión futura y archivos perdidos.
Pendiente en dispositivo: copia de Google real tras reinstalar (`adb shell bmgr backupnow com.allthis.app` + reinstalar).
