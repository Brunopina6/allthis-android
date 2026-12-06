# Fuentes de datos

- **Datos del usuario:** introducidos manualmente, guardados en Room local.
- **Datos de ejemplo:** generados por `DemoSeeder` sólo si el usuario los pide; marcados `isDemo` y eliminables desde Ajustes. Nunca se mezclan sin marcar.
- **Fechas/zonas:** `java.time` y la base tz del sistema.
- **Archivos e importaciones:** sólo los que el usuario elige o comparte; se copian localmente.
- **OCR:** ML Kit Text Recognition empaquetado (offline, gratuito). **Escáner y QR:** módulos de Google Play Services (gratuitos, se descargan en el dispositivo; la imagen no sale del móvil según la documentación de Google).
- **ICS:** archivos que el usuario importa/exporta explícitamente.
- **Copias:** solo donde el usuario elige (carpeta, selector del sistema) y la copia de Google de Android si está activada en el teléfono; siempre cifradas antes.
- **Avisos bancarios (fase 4):** solo notificaciones de las apps que el usuario elige, leídas en el teléfono con su consentimiento; se guarda el importe, comercio, fecha y últimos 4 dígitos, nunca el texto.
- **Tickets y nóminas:** OCR local de las fotos/PDF que elige el usuario. Precios de supermercado: solo los de sus propios tickets.
- **Ejemplos de finanzas y trabajo:** `Phase4Demo`, con nombres «… Ejemplo», marcados `isDemo` y eliminables.
- **Precios de carburantes (fase 5):** API REST pública del Geoportal de Gasolineras, Ministerio para la Transición Ecológica y el Reto Demográfico (`sedeaplicaciones.minetur.gob.es/ServiciosRESTCarburantes/PreciosCarburantes/EstacionesTerrestres/`). Gratuita, sin clave. Se descarga como mucho cada 30 min, se guarda comprimida en la caché y siempre se muestra la fecha de descarga. Precios de las favoritas: historial local.
- **Puntos de recarga:** OpenStreetMap vía API Overpass (`overpass-api.de`), © colaboradores de OSM, licencia ODbL. Consulta por zona, caché de 1 h.
- **Mapas:** teselas estándar de OpenStreetMap con osmdroid, agente de usuario propio y atribución visible.
- **Ubicación:** solo en el teléfono (Fused Location y geovallas de Google Play Services). No se envía a ningún servidor de AllThis; a la API de recarga solo va el centro de la búsqueda.
- **Ejemplos de la fase 5:** `Phase5Demo` (vehículo y lista de la compra ficticios, `isDemo`). Nunca hay precios ni puntos de recarga de ejemplo.
- **Tipos de cambio (0.9.14):** XML diario público del Banco Central Europeo (`www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml`), gratuito y sin clave. Solo se descarga al abrir Monedas, como mucho cada 6 h; se guarda en la caché y se muestra su fecha. No se envía ningún dato del usuario.
- Fuera de lo anterior, AllThis no usa APIs de red. Ninguna fuente tiene coste.
- **Modelos de IA (0.7.0):** solo si el usuario activa la IA y pulsa «Descargar». Archivos `.litertlm` del repositorio público `litert-community` de Hugging Face (Qwen3 0,6B y Gemma 4 E2B, Apache 2.0), revisión fija y SHA-256 comprobado. Es una descarga sin datos del usuario; todo lo que procesa la IA se queda en el móvil.
