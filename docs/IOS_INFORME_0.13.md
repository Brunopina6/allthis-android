# AllThis para iPhone: informe de la 0.13

**Versión que tienes que instalar: 0.13.0 (13).**

**Antes de empezar:**
- **Haz una copia antes de nada.** Si tienes una versión anterior instalada, haz antes una copia cifrada y apunta la contraseña. Esa contraseña no pasa de un modo de instalación a otro.
- **Huecos de SideStore.** Con la cuenta gratuita, el modo B ocupa uno de los 3 huecos de apps (SideStore, LiveContainer y AllThis). Además, la firma caduca a los 7 días. Nunca borres una app caducada si no tienes una copia `.allthis`.
- **No uses los dos modos a la vez.** Si tienes los dos instalados, los gastos pueden entrar en la app equivocada y los avisos pueden llegar dos veces. Cuando el modo B funcione, deja de usar la app de LiveContainer.
- **Siri.** Como tu iPhone no tiene Apple Intelligence, no está garantizado que Siri entienda las frases «… en AllThis». Lo seguro es lanzar un atajo tuyo por su nombre.

(A) = dentro de LiveContainer · (B) = instalada directamente con SideStore

---

## 1. Qué probar

1. **(A) Instalar encima sin perder datos.**
   - Qué hacer: en la versión que tengas ahora ve a Ajustes › Copia de seguridad › «Exportar copia cifrada» y guárdala en Archivos. Después instala la 0.13 encima, en la misma app de LiveContainer, y ábrela de forma normal (no en multitarea).
   - Qué debe pasar: abre sin cerrarse y salen tus cumpleaños, notas y tareas. No aparece «No se pudieron abrir tus datos».

2. **(A) Cómo detecta la instalación.**
   - Qué hacer: abre Ajustes › Diagnóstico › «Cómo está instalada AllThis» y apunta la versión exacta de LiveContainer. Luego abre el Registro técnico.
   - Qué debe pasar: dice «Dentro de LiveContainer 3.8.x» y enseña la lista de permisos declarados. En el registro sale «modo=livecontainer», sin textos tuyos. Con la 3.8.0 faltan AlarmKit y quizá Recordatorios y Face ID; la 3.8.15 sí los trae.

3. **(Ambos) Permisos.**
   - Qué hacer: en Ajustes › Permisos, pulsa «Pedir» en cada permiso (Avisos, Recordatorios, Calendario, Ubicación, Cámara, Micrófono, Voz, Fotos, Movimiento, Face ID). Después ve a Familia › «Desde Contactos».
   - Qué debe pasar: la app no se cierra con ninguno. Si LiveContainer no tiene un permiso, sale una explicación en lugar de la pregunta de iOS. El selector de Contactos se abre sin pedir permiso.

4. **(Ambos) Aviso de prueba.**
   - Qué hacer: ve a Ajustes › Avisos › «Enviar un aviso de prueba» y bloquea el iPhone. En LiveContainer hazlo primero con «Fix Local Notification» apagado y luego encendido. Después toca el aviso con AllThis cerrada.
   - Qué debe pasar: el aviso llega a los 10 s con el iPhone bloqueado. Al tocarlo, en (A) se abre LiveContainer y en (B) se abre AllThis.

5. **(Ambos) Insistencia y botones del aviso.**
   - Qué hacer: crea una tarea para dentro de 2 min que insista cada 5 min y bloquea el iPhone. Cuando llegue, mantén pulsado el aviso › «Posponer 10 min». En la siguiente insistencia, pulsa «Dejar de insistir».
   - Qué debe pasar: pide Face ID antes de hacer nada. La tarea queda pospuesta y luego deja de insistir. Al abrir la app, los datos están completos.

6. **(Ambos) Bloqueo con Face ID.**
   - Qué hacer: en Ajustes › Seguridad activa el bloqueo y protege Finanzas. Sal de la app y vuelve. Tapa la cara para que falle Face ID. Después abre Finanzas.
   - Qué debe pasar: pide Face ID; si falla, ofrece el código del iPhone, y Finanzas vuelve a pedirlo. En (A), apunta si sale Face ID o solo el código.

7. **(Ambos) Escribir con el iPhone bloqueado de por medio.**
   - Qué hacer: escribe en una nota, bloquea el iPhone 1 min con AllThis delante, desbloquea, sigue escribiendo y guarda. Cierra la app del todo y vuelve a abrirla.
   - Qué debe pasar: la nota está entera, sin el aviso «No se pudo guardar…».

8. **(A) Gasto con Apple Pay.**
   - Qué hacer: en Finanzas › «Captura automática de gastos» pulsa «Preparar». Crea con el asistente las automatizaciones de Wallet («Transacción» y el aviso de Wallet). Paga 1 € con Apple Pay con el iPhone bloqueado y luego abre AllThis.
   - Qué debe pasar: hay un solo gasto de 1,00 € (no 100 € ni 0,01 €) con el comercio. En el historial pone «Mismo pago por otra vía: juntado». Apunta si Atajos te pide «Permitir» en cada pago.

9. **(Ambos) Buzón de Recordatorios, Siri y calendario.**
   - Qué hacer: en Diagnóstico › Buzones › Bandeja pulsa «Preparar» y acepta Recordatorios. Di «Oye Siri, añade comprar pilas a AllThis · Bandeja» y abre la app. Después activa en Agenda el calendario «AllThis».
   - Qué debe pasar: «comprar pilas» sale en «Vaciar mi mente» y el recordatorio queda completado, no borrado. El calendario «AllThis» aparece en el Calendario de Apple con tus cuentas atrás y cumpleaños.

10. **(A) Enlaces a través de LiveContainer.**
    - Qué hacer: pega en Diagnóstico la «Copy Launch URL» de LiveContainer. En el Centro de automatizaciones, ve a Atajos propios › «Crear nota» y copia el enlace. Ponlo en un atajo «Abrir URL» y ejecútalo con la app cerrada y otra vez con la app abierta.
    - Qué debe pasar: en los dos casos se abre AllThis y enseña la nota antes de guardarla. No se guarda nada hasta que pulsas «Hacerlo».

11. **(Ambos) Cámara.** El simulador no tiene cámara, así que esto no se ha probado nunca.
    - Qué hacer: lee un QR desde Herramientas, escanea un documento en Documentos y haz un repostaje desde la foto del tique.
    - Qué debe pasar: pide la cámara una sola vez, lee el QR y el documento, y te deja revisar el repostaje antes de guardarlo. La app no se cierra.

12. **(Ambos) Fotos.** Hay riesgo de cierre en (A).
    - Qué hacer: comparte un QR de AllThis › «Guardar imagen». Después ve a CleanThis › «Limpiar Fotos», primero con «Acceso limitado» y luego con «Todas las fotos». Manda 2 fotos al álbum «AllThis – revisar» y borra 1.
    - Qué debe pasar: la imagen se guarda sin que la app se cierre. Con acceso limitado se explica la limitación. El álbum se crea, y lo borrado va a «Eliminado» después de que iOS lo confirme.
    - Ojo: si LiveContainer no tiene el permiso de guardar en Fotos, la app podría cerrarse. Apúntalo.

13. **(Ambos) Copias.**
    - Qué hacer: en Copia automática, elige una carpeta de iCloud Drive y «conservar 3». Pulsa «Hacer copia ahora» 4 veces. Reinicia el iPhone y abre la app. Después empieza una copia y bloquea el iPhone a mitad. Por último ve a «Restaurar una copia» › la última, y luego «Deshacer la última restauración».
    - Qué debe pasar: queda 1 copia de hoy y las demás van a la papelera. Tras reiniciar, sigue escribiendo en la misma carpeta sin volver a elegirla. Al bloquear a mitad avisa «El iPhone estaba bloqueado…» y no deja una copia rota. La restauración no borra nada y se puede deshacer.

14. **(B) Instalación directa.**
    - Qué hacer: instala la IPA con SideStore y restaura tu copia `.allthis`. Mira Diagnóstico › «Cómo está instalada AllThis». Abre Atajos › AllThis; si no salen las acciones, reinicia el iPhone y espera unos minutos. En Spotlight escribe «Apuntar un Ingreso en AllThis».
    - Qué debe pasar: dice «Instalada directamente», con Acciones, Alarmas y Tareas en segundo plano disponibles. Salen las 13 acciones «… en AllThis». Spotlight apunta un ingreso, no un gasto. Los datos restaurados están completos.

15. **(B) Acción «Registrar gasto en AllThis» y Face ID.**
    - Qué hacer: en Atajos, ejecuta la acción con 12,34 € y Mercadona. Ejecútala otra vez con el texto «Tu código de verificación es 123456». Cambia la automatización de Wallet a esta acción, deja activado el bloqueo con Face ID, cierra la app y paga 1 € con el iPhone bloqueado. Desbloquea y abre AllThis.
    - Qué debe pasar: entran los 12,34 €. El segundo queda como «Traía un código o clave» y no se guarda el texto. El pago de 1 € entra. Al abrir, **pide Face ID antes de enseñar nada** y salen todos tus datos.
    - Ojo: aquí hay un posible fallo conocido. Si la app arrancó en segundo plano con el iPhone bloqueado, puede abrirse sin pedir Face ID. Si pasa, avísame.

16. **(B) Acciones y accesos rápidos.**
    - Qué hacer: desde Atajos ejecuta «Añadir a la compra» (leche x2), «Crear nota», «Apuntar gasto o ingreso» (1,50 €) y «Exportar copia», con la app cerrada y con la app abierta en Compras. Repite una con el iPhone bloqueado. Mantén pulsado el icono y prueba Añadir, Buscar, Leer QR y Traducir. Ejecuta `allthis://accion/nota?texto=hola` con la app cerrada.
    - Qué debe pasar: el diálogo dice qué se hizo y, con la app abierta, el cambio sale al momento. Con el iPhone bloqueado pide desbloquear antes de hacer nada. Cada acceso abre su pantalla, y el enlace enseña la vista previa de la nota.

17. **(B) Alarmas de verdad (AlarmKit).**
    - Qué hacer: en Ajustes › Avisos › «Alarmas de verdad», da el permiso. Pon un temporizador de 2 min con el iPhone en silencio y bloqueado. Después marca una cuenta atrás como «Alarma» para dentro de 3 min y apaga «Alarmas de verdad» antes de que suene.
    - Qué debe pasar: el temporizador suena a pantalla completa con el botón «Parar». La cuenta atrás ya no suena como alarma; como mucho llega un aviso normal.

18. **(Ambos) Avisos que se repiten y avisos por lugar.**
    - Qué hacer: crea una toma diaria sin fecha de fin y un aviso de Lugar («Casa», al salir). Cierra la app y no la abras en 2 días. Sal de casa.
    - Qué debe pasar: el aviso diario llega los dos días y el de lugar salta al salir, con la app cerrada.

19. **(Ambos) Avisos de Kutxabank.**
    - Qué hacer: guarda capturas del aviso de Wallet y del de Kutxabank de un pago. Crea la automatización del aviso de Kutxabank. Con el próximo aviso de saldo, mira el historial. Después usa «Cambiar categoría» en un gasto.
    - Qué debe pasar: el aviso de saldo queda como «No es un pago» y Finanzas no cambia. El siguiente gasto de ese comercio entra ya con la categoría nueva.
    - Pásame las capturas: todavía no hay ningún aviso real de Kutxabank con el que ajustar el lector.

20. **(Ambos) Traductor.**
    - Qué hacer: traduce de español a inglés sin el idioma descargado. La primera vez acepta la descarga; la segunda, ciérrala sin aceptar. Después traduce al catalán con conexión y sin conexión.
    - Qué debe pasar: al cancelar sale un mensaje y no se queda en «Traduciendo…» para siempre. El catalán funciona en línea, y sin conexión lo explica.

Lo demás puede esperar a una segunda ronda: IA local (Qwen3 1,7B), CyberLab, Centro de automatizaciones, evento del coche, tareas en segundo plano, «Abrir con…», pantalla privada, notas de voz y dictado, e importar archivos.

---

## 2. Qué se puede mejorar

1. **Guardado.** Cada cambio vuelve a escribir todos tus datos de golpe en el hilo de la pantalla, aunque no haya cambiado nada. Las listas IPTV lo empeoran: en una revisión se escriben los datos enteros una vez por canal. Con muchos datos se notarán tirones y más gasto de batería. Hay que agrupar los guardados y sacar las listas IPTV a un archivo aparte.
2. **Datos que no se pueden leer.** Si el archivo de datos se estropea, la app guarda una copia aparte y empieza vacía, pero no hay forma de recuperar esa copia desde la app. Tampoco comprueba la versión de los datos, y volver a una IPA más vieja podría dejarte la app vacía. Hace falta «Recuperar datos» en Diagnóstico y copias diarias del último archivo bueno.
3. **Pruebas automáticas y compilación.**
   - La compilación en GitHub solo pasa 1 de las 105 clases de pruebas y no prueba nada de la parte nativa del iPhone. Por eso el cierre al abrir de esta versión solo se vio en el simulador.
   - Cada IPA tarda más de 90 min en salir. Una IPA de prueba más rápida para el día a día lo reduciría a minutos.
4. **Errores silenciosos.** Si falla la programación de los avisos, la app no lo apunta en ningún sitio. Te quedarías sin recordatorios sin saberlo. Hay que avisar en Ajustes › Avisos de cuándo falló.
5. **Archivos sin la máxima protección.**
   - El archivo principal recibe la protección después de escribirlo, y si ese paso falla nadie se entera.
   - «Exportar sin cifrar» cuenta como copia hecha aunque no lleva notas de voz, escaneos ni fotos. Además deja el archivo con todos tus datos en la carpeta temporal.
6. **Cifrado de copias lento.** Está hecho a mano, sin usar el cifrado propio de Apple. Con copias grandes tardará más y gastará más batería. El formato de las copias no cambiaría al pasarlo al de Apple.
7. **Batería.** Las cápsulas animadas se mueven sin parar a 120 Hz y no hacen caso de «Reducir movimiento» ni del modo de bajo consumo.
8. **Arranque.** Cada vez que abres la app se repiten los mismos arreglos de datos de las versiones viejas, y nadie mide cuánto tarda en arrancar. Hay que guardarlos una sola vez y medir el arranque.
9. **Idioma.** La app no le dice a iOS que está en español. Algunos textos del propio iOS dentro de ella (Copiar o Pegar, «Cancel», el aviso de Face ID) podrían salir en inglés. Hay que comprobarlo en el iPhone; el arreglo es pequeño.
10. **Accesibilidad.**
    - Con letra grande, los botones y la barra inferior tienen la altura fija y cortan el texto.
    - Con VoiceOver faltan encabezados y la marca de botón, y no se anuncia el aviso rojo de error de datos.

---

## 3. Qué falta por añadir

1. **«Gastos desde avisos del banco» sale como «No en iOS».** La captura automática con Wallet y Kutxabank ya existe, pero ese apartado de Finanzas dice que no se puede. Basta con que apunte a la pantalla buena; el arreglo es pequeño.
2. **El atajo «Registrar gasto» no viene hecho.** Hoy hay que montarlo a mano siguiendo la receta. Si creas el atajo en tu iPhone y compartes el enlace de iCloud, se puede dejar puesto de fábrica. La automatización de Wallet seguirá teniendo que crearla cada persona.
3. **Requisitos antes de vender:**
   - Permiso por escrito de RoutineHub, ShareShortcuts y Shortcuts Gallery para enseñar sus cifras, o dejar de enseñarlas.
   - Un manifiesto de privacidad para el App Store.
   - Revisar si el cifrado propio exige declararlo.
   - Corregir el texto del permiso de Recordatorios, que dice «No los copia a AllThis» y no es verdad. Hay un texto nuevo esperando que lo apruebes.
4. **Google Drive está hecho pero apagado.** Falta que crees el ID de cliente OAuth de tipo iOS en Google Cloud. Mientras tanto, la copia automática a una carpeta de iCloud Drive ya funciona.
5. **Apartados que dicen «En Android, llegará» sin existir en Android.** Pasa con el historial de notificaciones, las reglas CUANDO·SI·ENTONCES, el espacio familiar compartido y las etiquetas NFC. Delante de un comprador es información falsa: hay que ocultarlos o poner «Previsto».
6. **Recibir cosas desde «Compartir» (modo B).** No se puede mandar un enlace o un texto desde Safari, Fotos o Mail a la Bandeja o a Documentos. Para archivos solo existe «Abrir con…».
7. **Avisos urgentes de verdad (modo B).** Los avisos marcados como urgentes no saltan las concentraciones porque falta un permiso de firma. Hay que comprobar si SideStore con la cuenta gratuita deja firmarlo. En LiveContainer no es posible.
8. **Avisos por lugar más finos:**
   - Título tipo «Lista de la compra: N productos».
   - No repetir en 3 h.
   - No avisar de 23:00 a 7:00.
   Hoy el aviso de salir de casa se repite en cada salida y puede sonar de madrugada. Puede que parte de esto no lo permita iOS.
9. **«Exportar copia cifrada» a mano se limita a 150 MB de archivos.** Lo que no cabe se queda fuera. La copia automática ya llega a unos 3,8 GB; hay que igualar los dos botones.
10. **Traductor sin conexión para catalán y gallego.** Hoy solo funcionan en línea, y el euskera no está.

---

## 4. Ideas de mejora

1. **Aviso de caducidad de la firma de SideStore.** «Tu firma caduca el jueves a las 18:40», con aviso 48 h y 12 h antes y una copia automática antes de la hora límite. Encaja porque con la cuenta gratuita AllThis deja de abrirse cada 7 días si se te olvida renovarla. En (B) es fácil; en (A) hay que ver si se puede leer.
2. **Huchas y provisión de los recibos anuales.** Que la app calcule «aparta 42 €/mes» para el IBI, los seguros, la ITV, la vuelta al cole o los Reyes. Encaja porque esos cargos son los grandes sustos del presupuesto, y AllThis ya conoce los seguros, la ITV y los recibos. Serían solo apuntes, sin mover dinero.
3. **Lista de la compra compartida con una lista de Recordatorios de iCloud.** Encaja porque tu familia podría añadir cosas desde su iPhone sin instalar AllThis, y para vender es un buen argumento.
4. **Bienvenida para compradores.** Elegir perfiles (Familia, Finanzas, Coche, Hogar, Turnos, Técnico), traer los cumpleaños de Contactos y configurar la captura de gastos y Face ID. Encaja porque son unas 30 secciones y hoy la bienvenida ofrece «¿Vienes de Android?», que no le sirve a quien compra en iPhone.
5. **Widget propio, controles y Live Activity (solo modo B).**
   - Widgets de inicio, pantalla bloqueada y StandBy.
   - Botones del Centro de control: Apuntar gasto, Aparqué aquí, Añadir a la compra, Nota rápida.
   - Cuenta atrás del parquímetro en la pantalla bloqueada.
   Encaja porque hoy el widget depende de Scriptable y de pasos a mano que un comprador no hará, y tu 13 Pro Max no tiene botón de Acción.
6. **«Carpeta de la Renta».** Sumaría el bruto, el IRPF y la Seguridad Social de las nóminas, reuniría los documentos para la declaración, avisaría de los plazos y haría un PDF para el gestor. Se podría elegir territorio común o foral. Encaja porque la app ya lee nóminas y guarda documentos. No calcularía el impuesto.
7. **Cumpleaños con felicitación preparada y presupuesto de regalos.** La mañana del cumpleaños, un botón «Felicitar» abriría Mensajes o WhatsApp con el texto, sin enviarlo solo. Además, el calendario «AllThis» se podría compartir con tu pareja. Encaja porque la familia es lo que más usas.
8. **Bizum y gastos a medias.** Apuntar «a medias con…» y que la app proponga, nunca solo, marcar como devuelto cuando llegue el Bizum de esa persona. Encaja porque la captura ya entiende los Bizum pero hoy los descarta.
9. **Importar extractos del banco en Excel y Norma 43.** Encaja porque así entra el histórico (recibos, transferencias, nómina) que la captura por avisos no ve. Además vale para cualquier banco español, lo que ayuda a vender la app.
10. **«Qué sale de tu iPhone».** Una pantalla con cada conexión que hace la app y cuántas veces, sin contenido, y un botón «Modo sin red». Encaja porque la gran diferencia de AllThis es que todo es local, y así se puede demostrar.