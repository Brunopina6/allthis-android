# Copia de seguridad y restauración (nodo NODE-BKP, módulo `core-backup`)

## Qué se copia
Base de datos completa (acontecimientos, avisos, ciclos, tareas, notas, documentos, bandeja, historial de búsqueda),
archivos importados y escaneados, fotos de acontecimientos, documentos de la bóveda y preferencias de la app.
No se copian: ajustes de seguridad del teléfono (bloqueo, huella, ventana segura), claves del Keystore ni el registro de diagnóstico.
El índice del buscador se regenera solo.

## Formato `.allthis`
ZIP dentro de un flujo cifrado `SecureStream` (core-security):
- AES-256-GCM por bloques de 64 KB; clave derivada de la **contraseña de recuperación** con PBKDF2-HMAC-SHA256 (310 000 iteraciones, sal aleatoria).
- Cada bloque autentica su posición y si es el último: se detectan contraseña errónea, alteraciones, bloques reordenados y archivos truncados.
- Entradas: `files/…` (la bóveda va descifrada **dentro** del archivo cifrado para poder abrirse en otro teléfono), `data.json`, `prefs.json` y `manifest.json` con el SHA-256 y tamaño de cada entrada.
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
- **Inicio de sesión de Google y copias directas a Drive (bloqueado):** requiere crear un cliente OAuth en Google Cloud con el nombre de paquete y la huella SHA-1 de la clave de firma de producción (gratis, pero lo debe hacer el propietario). No se ha simulado.

## Si se pierde la contraseña
Las copias no se pueden abrir: ni AllThis ni nadie puede recuperarlas. El teléfono original sigue funcionando y puede crear una nueva contraseña (las copias nuevas usarán la nueva).

## Pruebas
`core-backup/src/test/.../BackupEngineTest.kt`: ida y vuelta completa, deshacer, contraseña incorrecta, copia dañada y truncada sin cambios, restaurar en «otro teléfono» con otra clave de Keystore, restauración interrumpida, rutas maliciosas, versión futura y archivos perdidos.
Pendiente en dispositivo: copia de Google real tras reinstalar (`adb shell bmgr backupnow com.allthis.app` + reinstalar).
