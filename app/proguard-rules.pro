# Room y DataStore aportan sus propias reglas de consumidor.
# Receptores, actividades y workers se referencian desde el manifiesto (R8 los conserva).
-keep class com.allthis.core.alarms.MaintenanceWorker { <init>(...); }

# PDFBox-Android (PDF e imágenes): el decodificador JPEG 2000 es opcional y no se incluye.
-dontwarn com.gemalto.jp2.**
