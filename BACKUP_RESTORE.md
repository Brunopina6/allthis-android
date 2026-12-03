# Copia de seguridad y restauración

**Estado: no implementado en Fase 1.** La copia automática de Android está desactivada a propósito para no exportar datos personales sin consentimiento.

Plan (Fase 3):
- Exportar a un archivo `.allthis` (JSON + fotos en ZIP) cifrado con contraseña del usuario (AES-GCM, clave derivada con PBKDF2/Argon2).
- Guardado mediante Storage Access Framework en la ubicación que elija el usuario (local, Drive, etc.).
- Importación con vista previa y fusión sin borrar datos existentes.
- Versionado de esquema y migraciones de Room probadas.
