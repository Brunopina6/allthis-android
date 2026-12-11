# AllThis iPhone: hoja de ruta 0.14 → 1.0

Parto de `docs/IOS_INFORME_0.13.md` y del contraste de las 6 ideas con el código. He comprobado en el código cuatro cosas:
- El modelo local Qwen3 1,7B existe (LocalLlm.kt:106-115).
- El reconocimiento de voz se hace en el iPhone cuando este lo admite (DeviceIos.kt:182, SpeechInputIos.kt:75-76).
- El estado «En Android» que la app muestra en sus apartados viene de App.kt:836.
- El botón «¿Vienes de Android?» de la bienvenida está en Home.kt:402.

## Las 6 ideas propuestas: qué hay ya

| Idea | Estado | Qué hay | Qué falta | Esfuerzo |
|---|---|---|---|---|
| Bandeja de entrada inteligente | Parcial | Bandeja «Vaciar mi mente» con dictado y conversión manual (ui/Inbox.kt:70-186). «Recibido» distingue el tipo de archivo (SharedIntake.kt:38-49). Buzones de Recordatorios (ReminderInbox.kt:191-204). Las capturas de pantalla sí se reparten con su motivo (Screenshots.kt:95-142). «Organizar» funciona con reglas o con Qwen (ui/Assistant.kt:91-188). | No hay un clasificador común: hoy hay 3 sueltos, y ninguno propone Compra, Gasto, Nómina ni Documento a partir de texto (Assistant.kt:26, LlmPrompts.kt:25-27). «Recibido» no analiza imágenes, PDF ni audio (Received.kt:150-180). Falta «Procesar bandeja» para todos los apuntes a la vez. No hay Share Extension ni App Intent de bandeja. | Medio |
| Captura rápida por voz | Parcial | Dictado en la bandeja (Inbox.kt:70-100). Dictado en directo, solo en el buscador (SpeechInputIos.kt:31-129). «Organizar» con filtro contra inventos (LlmPrompts.kt:82-111). Compra desde texto libre (ShoppingReview.kt:20-36). | Un único flujo «hablar → propuesta repartida». El corte de frases solo usa saltos de línea y «;» (Assistant.kt:45). Faltan los tipos COMPRA y CITA, y guardar en Compra y Calendario (DocsPolish.kt:54-62). No entiende fechas habladas como «12 de mayo» o «cinco y media». Hay que ampliar los textos de permiso (project.yml:48-49). | Medio |
| Auditor de nóminas | Parcial | Lector de nóminas (Payslips.kt:46-82). Horas, tarifas y ausencias (Work.kt:14-69, WorkReview.kt:60-101). Una línea «Diferencia con la estimación» (ui/Work.kt:413) y el aviso «bruto − deducciones ≠ neto» (WorkReview.kt:140-145). | Un auditor con hallazgos, causa e importe: horas extra apuntadas frente a pagadas, ausencias, pagas extra y neto frente al ingreso del banco. Leer horas y días de la tabla de la nómina. Antes hay que corregir dos errores: el sueldo fijo no descuenta el permiso no retribuido (Work.kt:139) y la jornada prevista no tiene en cuenta los festivos (Work.kt:389-390). | Medio |
| Predicción económica | Casi hecha | «¿Llego a fin de mes?»: ritmo de 90 días, curva de saldo, recibos, nómina, pagas extra y gasto posible al día (Forecast.kt:54-229). Tarjeta en el Inicio y acción «saldo» de Siri. | Mostrar la cifra de fin de mes, que ya se calcula pero no se enseña (Forecast.kt:89-98; FinanzasNuevas.kt:132-141). Dar una horquilla y la antigüedad del saldo. Leer la columna «Saldo» del CSV (Finance.kt:373-386). Adelantar la nómina si cae en festivo (ExpectedCharges.kt:31). Que Siri diga la previsión. | Pequeño |
| Autodiagnóstico | Parcial | Pantalla Diagnóstico, manual (SettingsMore.kt:154-221): aviso de prueba, modo de instalación, buzones, segundo plano y registro técnico. Avisos sueltos de copia, bóveda y permiso de avisos (Home.kt:238-259, Settings.kt:152-162). | Un motor que lo recorra todo y una tarjeta en el Inicio. Faltan estas comprobaciones: copia fallida varias veces, avisos planeados frente a los que iOS tiene pendientes, permisos retirados además del de avisos, espacio libre, AlarmKit sin confirmar, cierre en la sesión anterior, modelo local estropeado y versión de los datos. También falta «Recuperar datos» (Store.kt:42-90). | Medio |
| Resumen diario inteligente | Parcial | «Resumen diario» de mañana y noche, con 11 apartados por reglas, sin IA ni red (Summary.kt:11-34). Aviso preparado 7 días por adelantado (Reminders.kt:94-107). «Mi día» con Qwen opcional (ui/Assistant.kt:120-126). | Un apartado de recibos (ExpectedCharges). Un apartado «Posibles problemas». Incluir el Calendario de Apple, que hoy queda fuera (Summary.kt:53-55), y los avisos de ITV y seguros. Ordenar por importancia. Probarlo en el iPhone (PROGRESS.md:216). | Pequeño |

Ninguna de las 6 necesita Apple Intelligence ni servicios de pago. Qwen solo puede funcionar con la app delante, nunca en segundo plano, y nunca debe calcular importes ni fechas.

## Hoja de ruta

### 0.14: Cerrar la 0.13 sin sorpresas (seguridad y textos veraces)
Objetivo: que lo que hay instalado no enseñe datos sin Face ID ni diga cosas falsas. Todo se comprueba con la ronda 1 de pruebas.
1. **Ronda 1 en el iPhone** de los 20 puntos de «Qué probar», y arreglo de lo que falle. *(informe 0.13)*
2. **Face ID al volver de segundo plano.** Si la app arrancó en segundo plano con el iPhone bloqueado (modo B, por un intent o por Wallet), tiene que pedir Face ID siempre antes de enseñar nada al pasar a primer plano. *(informe 0.13)*
3. **Quitar los textos falsos.** Los apartados que dicen «En Android» sin existir allí (historial de notificaciones, reglas CUANDO·SI·ENTONCES, espacio familiar, NFC) se ocultan o pasan a «Previsto». «Gastos desde avisos del banco» debe llevar a la captura real en lugar de decir «No en iOS». *(informe 0.13)*
4. **Errores silenciosos de avisos.** Apuntar y enseñar en Ajustes › Avisos cuándo falló la programación. Es la primera pieza del autodiagnóstico. *(ambos)*
5. **Datos ilegibles.** Añadir «Recuperar datos» desde la copia `.ilegible`. Comprobar que la versión de los datos no es más nueva que la app antes de abrir (caso de instalar una IPA más vieja). Guardar una copia diaria del último archivo bueno. *(ambos)*
6. **Protección de archivos.** Comprobar que la protección se aplica de verdad. «Exportar sin cifrar» no debe contar como copia completa ni dejar el archivo en la carpeta temporal. *(informe 0.13)*
7. **Idioma.** Decirle a iOS que la app está en español. *(informe 0.13)*
8. **Textos legales pequeños.** Nuevo texto del permiso de Recordatorios, cuando lo apruebes. Dejar de enseñar las cifras de RoutineHub, ShareShortcuts y Shortcuts Gallery hasta tener su permiso. *(informe 0.13)*

### 0.15: Fiabilidad, rendimiento y autodiagnóstico
Objetivo: que la app no dé tirones, gaste menos batería y avise ella misma de lo que va mal.
1. **Guardado.** Agrupar los guardados y sacar las listas IPTV a un archivo aparte. *(informe 0.13)*
2. **Arranque.** Hacer los arreglos de datos de versiones viejas una sola vez y medir cuánto tarda en arrancar. *(informe 0.13)*
3. **Batería.** Que las cápsulas animadas respeten «Reducir movimiento» y el modo de bajo consumo. *(informe 0.13)*
4. **Copias.** Cifrar con el cifrado de Apple sin cambiar el formato. Igualar el límite de «Exportar copia cifrada» (150 MB) con el de la copia automática. *(informe 0.13)*
5. **Motor de autodiagnóstico.** Lógica pura y probada que revisa:
   - copias y su último fallo;
   - permisos de Avisos, Recordatorios, Calendario, Fotos y Ubicación;
   - avisos planeados frente a los que iOS tiene pendientes;
   - espacio libre, AlarmKit, cierre en la sesión anterior y modelo local.

   Lo que LiveContainer no permite sale como «no aplica», no como error. *(idea propuesta)*
6. **Tarjeta del Inicio** «AllThis necesita tu atención», con «Revisar todo ahora» y «Copiar informe» sin datos personales:
   - como mucho una notificación al día y «no volver a avisar» por tipo;
   - en modo B, también en la tarea de segundo plano, sin leer los datos si el iPhone está bloqueado. *(idea propuesta)*
7. **Caducidad de la firma de SideStore.** Aviso 48 h y 12 h antes, con copia automática antes de la hora límite. En modo A, primero hay que ver si se puede leer la fecha. *(informe 0.13, ideas)*
8. **Compilación.** IPA de prueba rápida y más clases de pruebas en la CI, que hoy solo pasa 1 de 105. *(informe 0.13)*

### 0.16: Primer día y cada mañana (lo que ve quien compra)
Objetivo: que un comprador sepa empezar, que se pueda usar con letra grande y VoiceOver, y que la app dé valor cada día.
1. **Bienvenida para compradores.** Elegir perfiles (Familia, Finanzas, Coche, Hogar, Turnos, Técnico), traer los cumpleaños de Contactos, Face ID y captura de gastos. «¿Vienes de Android?» pasa a ser una opción secundaria. *(informe 0.13)*
2. **Accesibilidad.** Con letra grande, que los botones y la barra inferior no tengan altura fija ni corten el texto. Con VoiceOver: encabezados, marca de botón y que se anuncie el aviso de error de datos. *(informe 0.13)*
3. **Previsión.** Mostrar «Previsiblemente acabarás el mes con unos X €», con horquilla y la antigüedad del saldo. Sin saldo escrito, dar ingresos menos gastos previstos. Que la acción «saldo» y Siri lo digan. *(idea propuesta)*
4. **Saldo de partida.** Proponer el saldo final del extracto CSV, siempre con confirmación. Adelantar la nómina que cae en fin de semana o festivo. *(idea propuesta)*
5. **Resumen diario.** Añadir apartado de recibos (hoy, mañana, el que falta), Calendario de Apple y avisos de ITV y seguros, y ordenar por importancia. *(idea propuesta)*
6. **«Posibles problemas» en el resumen**, alimentado por el autodiagnóstico de la 0.15 y por los recibos previstos. Sin importes en la pantalla bloqueada si Finanzas está protegida. *(ambos)*
7. **Probar el aviso diario en el iPhone**, que sigue sin probarse. *(ambos)*

### 0.17: Captura inteligente (voz y bandeja)
Objetivo: hablar o compartir algo y recibir una propuesta repartida entre los módulos, que se confirma con un toque.
1. **Enrutador común.** Recibe texto, OCR o transcripción y devuelve destino, campos, motivo y confianza. Reutiliza lo que ya existe: las propuestas de las capturas, los lectores de tiques y nóminas, los campos de documentos, la compra y las reglas. Añade los tipos Compra, Cita, Gasto y Documento. Reutiliza también la deduplicación por huella y por SHA-256. *(idea propuesta)*
2. **Corte de frases dictadas y fechas habladas** («12 de mayo», «dentro de dos semanas», «cinco y media») con NaturalLanguage y NSDataDetector. Si la hora es ambigua («a las 5»), pregunta. *(idea propuesta)*
3. **«Capturar por voz».** Dictado en directo con tope de unos 15 s y parada al callarse. Revisión obligatoria y guardado en Tareas, Compra, Calendario y Notas. Qwen es opcional y solo con la app delante; en LiveContainer, el modelo 0,6B o solo reglas. *(idea propuesta)*
4. **«Procesar bandeja».** Todas las propuestas en una pantalla, con «Aceptar», «Cambiar» y «Aceptar todas». *(idea propuesta)*
5. **«Recibido» analiza lo que llega:** imágenes y PDF con OCR, y audio transcrito y separado en asuntos, antes de ofrecer destino. *(idea propuesta)*
6. **Modo B: App Intent «Apuntar en la bandeja»** con texto o archivo. Deja un apunte con su propuesta y no crea nada sin revisión. *(ambos; cubre en parte «Recibir desde Compartir»)*
7. **Permisos y privacidad de la voz.** Ampliar los textos de los permisos de micrófono y voz. Avisar si la voz no se puede reconocer en el iPhone. Preguntar si se conserva el audio. *(idea propuesta)*
8. **Pruebas** con frases dictadas reales: sin puntuación, con «eh» y con números en letra. *(idea propuesta)*

### 0.18: Finanzas avanzadas y nóminas
Objetivo: detectar posibles diferencias en la nómina y meter el histórico del banco, sin conectarse a él.
1. **Corregir primero la base:** el sueldo fijo con permiso no retribuido y la jornada prevista sin festivos. *(idea propuesta)*
2. **Auditor de nóminas.** Hallazgos sobre:
   - horas extra apuntadas frente a pagadas, y extras pendientes de meses anteriores;
   - ausencias, jornada y pagas extra;
   - coherencia interna de la nómina;
   - saltos raros frente a nóminas anteriores.

   Siempre dice «posible diferencia, revísalo», con tolerancia de redondeo, enseñando el dato leído y con «Está bien así» para descartarlo. *(idea propuesta)*
3. **Leer más de la nómina:** horas (cantidad × precio), días cotizados y baja, usando las posiciones del texto que da Vision. *(idea propuesta)*
4. **Neto de la nómina frente al ingreso del banco** de ese mes. *(idea propuesta)*
5. **Importar extractos en Excel y Norma 43.** *(informe 0.13, ideas)*
6. **Huchas y provisión de recibos anuales** («aparta 42 €/mes»), solo como apuntes. *(informe 0.13, ideas)*
7. **Bizum y gastos a medias.** La app propone marcar como devuelto y nunca lo hace sola. *(informe 0.13, ideas)*
8. **Ajustar el lector de avisos de Kutxabank** con capturas reales tuyas. *(informe 0.13)*

### 0.19: Modo B a fondo y familia sin servidores
Objetivo: aprovechar la instalación directa y compartir con la familia usando solo iCloud del propio usuario.
1. **Widgets, controles del Centro de control y Live Activity del parquímetro** (solo modo B, necesita tu visto bueno). *(informe 0.13, ideas)*
2. **Share Extension** para recibir texto, fotos y enlaces desde cualquier app (solo modo B, necesita tu visto bueno). *(ambos)*
3. **Lista de la compra compartida** con una lista de Recordatorios de iCloud. *(informe 0.13, ideas)*
4. **Calendario «AllThis» compartible y felicitación de cumpleaños preparada**, que nunca se envía sola. *(informe 0.13, ideas)*
5. **Avisos por lugar más finos:** no repetir en 3 h, horario nocturno y mejor título, si iOS lo permite. *(informe 0.13)*
6. **Avisos urgentes de verdad**, si SideStore gratis deja firmar el permiso. *(informe 0.13)*
7. **Google Drive**, en cuanto exista tu ID de cliente OAuth. *(informe 0.13)*
8. **«Qué sale de tu iPhone»** y «Modo sin red». *(informe 0.13, ideas)*

### 1.0: Auditoría y lanzamiento
Objetivo: versión que se pueda vender por el canal que decidas.
1. **Auditoría integral:**
   - seguridad: Face ID en todos los arranques, protección de archivos y registros sin datos;
   - privacidad, accesibilidad y rendimiento con muchos datos. *(ambos)*
2. **Segunda ronda en el iPhone** en los modos A y B: IA local, CyberLab, Centro de automatizaciones, coche, segundo plano, «Abrir con…», notas de voz y dictado. *(informe 0.13)*
3. **Manifiesto de privacidad y declaración del cifrado propio**, si el canal es el App Store. *(informe 0.13)*
4. **Permisos escritos de terceros**, o retirar sus cifras para siempre. *(informe 0.13)*
5. **Sin «Previsto» sin fecha a la vista del comprador**, y sin datos de ejemplo mezclados con los reales. *(informe 0.13)*
6. **Guía para el comprador y avisos claros.** El auditor no es asesoría laboral. La previsión es una estimación. *(idea propuesta)*
7. **Publicar por el canal decidido.** *(decisión del dueño)*

## Qué cambio respecto a la propuesta y por qué

- **La 0.13 no es una versión aparte.** El código ya está cerrado y lo que queda es probarla en el iPhone, así que la ronda de pruebas se funde con la 0.14.
- **La 0.14 empieza por lo que puede hacer daño o engañar.** Primero el posible fallo de Face ID al arrancar en segundo plano, los textos «En Android» falsos y los errores silenciosos de avisos. La batería y el rendimiento pasan a la 0.15.
- **La accesibilidad y la bienvenida pasan de la 0.18 a la 0.16.** Si la app se vende, son lo primero que ve un comprador, y arreglarlas al final obliga a rehacer pantallas.
- **El autodiagnóstico sube a la 0.15 como función del producto.** La «auditoría integral» de la 0.19 propuesta era revisar el código, y eso se queda en la 1.0. El resumen diario con «problemas» depende del autodiagnóstico, por eso va justo después.
- **La previsión y el resumen diario se adelantan a la 0.16.** Ya existen casi enteros y el esfuerzo es pequeño. No tiene sentido esperar a la fase de «automatización inteligente».
- **La voz y la bandeja van juntas y después de la fiabilidad.** Comparten un enrutador común, dependen de que el guardado y la memoria vayan bien (Qwen ocupa casi 1 GB) y necesitan revisión antes de guardar.
- **La «sincronización familiar y servicios externos» se reduce a lo gratuito:** Recordatorios y Calendario de iCloud del usuario, y Google Drive con OAuth.
  - Sin CloudKit, que exige cuenta de desarrollador de pago.
  - Sin agregadores bancarios (PSD2), que son de pago.
  - Sin servidores propios.
- **Los widgets y la Share Extension se juntan en la 0.19 con el resto del modo B.** Cada extensión es otro App ID y no sirve en LiveContainer.
- **El App Store no es una versión, es una decisión previa.** Hay que tomarla antes de la 0.19, porque cambia los requisitos: manifiesto de privacidad, declaración del cifrado y cuenta de pago.
- **La «Carpeta de la Renta» queda para después de la 1.0.** Reutiliza el auditor de nóminas y no es urgente.

## Decisiones que solo puede tomar el dueño

- **Canal de venta.** El App Store exige el Apple Developer Program (99 €/año). SideStore gratuito y LiveContainer no sirven para vender: firma de 7 días y 3 huecos por persona. Hasta donde sé, las tiendas alternativas de la UE también exigen esa cuenta.
- **Precio y modelo de venta.** No hay pagos dentro de la app sin tu autorización, según AGENTS.md.
- **Extensiones en modo B** (Share Extension, widgets y controles). Cada una añade un App ID y otra firma, y la cuenta gratis tiene límites.
- **Usar los avisos de saldo del banco para la previsión.** Rompe la decisión actual de no guardarlos.
- **Aprobar el texto nuevo del permiso de Recordatorios**, y pedir permiso a RoutineHub, ShareShortcuts y Shortcuts Gallery o retirar sus cifras.
- **Crear el ID de cliente OAuth de Google** para activar Drive.
- **Voz.** Si el iPhone no puede reconocer en local, ¿bloquear o avisar de que el audio va a Apple? ¿Se conserva el audio de cada captura?
- **Perfiles de la bienvenida** y si «¿Vienes de Android?» sigue a la vista.
- **Texto del aviso legal del auditor de nóminas** («no es asesoría laboral»).
- **Pasar tus capturas reales de los avisos de Kutxabank**, necesarias para ajustar el lector.
