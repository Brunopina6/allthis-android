# Problemas conocidos

- Alarmas, reprogramación, pantalla completa, escáner, lector QR, OCR, dictado y recepción de compartidos **no probados en dispositivo real ni emulador** (sólo compilación y pruebas JVM/Robolectric).
- Escáner de documentos y lector QR requieren Google Play Services (descargan su módulo la primera vez); sin ellos se muestra un mensaje y se puede importar el archivo manualmente.
- OCR: PDF limitado a 15 páginas y 100.000 caracteres; idioma latino (español/inglés).
- Las miniaturas de imagen (Coil) salen en blanco en las capturas Robolectric; pendiente verificar en dispositivo.
- El clasificador de la bandeja no entiende expresiones como «la semana que viene».
- APK universal de 45 MB por el OCR offline empaquetado; usar la APK por ABI (arm64 ≈ 15 MB).
- Módulos IA, Finanzas y Familia son planificados (insignia «Pronto»), sin funcionalidad.
- Inicio de sesión de Google y copias directas a Drive: bloqueado hasta crear un cliente OAuth (ver BACKUP_RESTORE.md). Alternativas reales: copia de Google de Android (≤ 25 MB) y «Exportar copia…» a Drive.
- Huella, bloqueo, bóveda con autenticación real, copias automáticas y copia de Google **no probados en dispositivo** (no hay emulador en el entorno).
- Inicio y el buscador siguen mostrando resúmenes de módulos protegidos con huella (abrir el módulo sí la pide). La bóveda nunca aparece.
- Base de datos sin SQLCipher (ver SECURITY.md).
- Si se pierde la contraseña de recuperación, las copias no se pueden abrir.
- Release firmada con clave debug: sólo para pruebas.
- Marca «AllThis» pendiente de verificación antes de cualquier publicación comercial.
