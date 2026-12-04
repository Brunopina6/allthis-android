# Problemas conocidos

- Alarmas, reprogramación, pantalla completa, escáner, lector QR, OCR, dictado y recepción de compartidos **no probados en dispositivo real ni emulador** (sólo compilación y pruebas JVM/Robolectric).
- Escáner de documentos y lector QR requieren Google Play Services (descargan su módulo la primera vez); sin ellos se muestra un mensaje y se puede importar el archivo manualmente.
- OCR: PDF limitado a 15 páginas y 100.000 caracteres; idioma latino (español/inglés).
- Las miniaturas de imagen (Coil) salen en blanco en las capturas Robolectric; pendiente verificar en dispositivo.
- El clasificador de la bandeja no entiende expresiones como «la semana que viene».
- APK universal de 45 MB por el OCR offline empaquetado; usar la APK por ABI (arm64 ≈ 15 MB).
- Módulos IA, Finanzas y Familia son planificados (insignia «Pronto»), sin funcionalidad.
- Copia de seguridad no disponible (Fase 3, ver BACKUP_RESTORE.md).
- Release firmada con clave debug: sólo para pruebas.
- Marca «AllThis» pendiente de verificación antes de cualquier publicación comercial.
