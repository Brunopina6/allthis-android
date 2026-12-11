# Probar AllThis 0.13 en el iPhone

Lista para el propietario (10-dic-2026). iPhone 13 Pro Max, iOS 27.0. Todo lo de la 0.13 está hecho en código y pasa
1419 pruebas en Windows, pero **nada se ha probado aún en el iPhone real**. Ve en orden: cada bloque necesita lo anterior.
Apunta el resultado de cada paso (✅, ❌ y qué salió) y, si algo falla, mira antes Ajustes › Diagnóstico › Registro técnico
y pulsa «Compartir»: no lleva datos personales.

Dos formas de tener AllThis:

- **A. Dentro de LiveContainer** (como hasta ahora). Abre AllThis en el modo normal de LiveContainer, no en multitarea.
- **B. Instalada directamente con SideStore.** Añade lo que solo funciona así: acciones propias en Atajos, alarmas de verdad
  y tareas en segundo plano. Empieza por A; pasa a B cuando A esté probado (ver «Pasar los datos» al final).

---

## Parte A: dentro de LiveContainer

### 1. Sin permisos ni nada que preparar

1. Abre AllThis. Toca «Agenda» y «Más»: la barra de abajo sigue y marca la pestaña. Abre una nota: la barra se oculta.
2. Ajustes › Diagnóstico › «Cómo está instalada AllThis»: debe decir «Dentro de LiveContainer 3.8.0» y explicar que
   alarmas y acciones no están disponibles en este modo.
3. Ajustes › Diagnóstico › Registro técnico: tiene que haber una línea «app · inicio · modo=livecontainer lc=3.8.0
   ios=27.0», sin textos tuyos.
4. Mantén pulsada AllThis en LiveContainer › Add to Home Screen › Copy Launch URL. Pégalo en Diagnóstico › «Cómo está
   instalada AllThis» y pulsa «Copiar». Crea un atajo «Abrir URLs» con ese enlace y ejecútalo con AllThis cerrada: debe
   abrir «¿Qué quieres añadir?».
5. Ajustes › Accesos rápidos: «Copiar» en «Hoy» › «Crear atajo». Añade el control «Atajo» al Centro de control y pruébalo
   con AllThis cerrada.
6. Ajustes › Seguridad › Pantalla privada: actívala y graba la pantalla desde el Centro de control. En el vídeo, AllThis
   tiene que salir tapada.

### 2. Permisos

1. Ajustes › Permisos › Centro de permisos: lo que ya decidiste no debe tener «Pedir».
2. **Avisos.** Ajustes › Avisos › «Que los avisos lleguen» › «Enviar un aviso de prueba», con «Fix Local Notification»
   apagado en los ajustes de AllThis en LiveContainer: lee el mensaje. Actívalo, repite y bloquea el iPhone: debe llegar a
   los 10 s. Lee también las cifras del cupo (64 avisos).
3. **Recordatorios.** Ajustes › Diagnóstico › Buzones › Bandeja › «Preparar»: lee la explicación, acepta el permiso y
   comprueba que aparece la lista «AllThis · Bandeja» en Recordatorios. Pulsa «Probar».
4. Di «Oye Siri, añade comprar pilas a AllThis · Bandeja». Al volver a AllThis debe estar en «Vaciar mi mente» y el
   recordatorio, completado (no borrado).
5. **Calendario.** Ajustes › «Agenda y apps de Apple» › «Calendario «AllThis» en el iPhone»: actívalo y comprueba que
   aparece en el Calendario de Apple con tus cuentas atrás.

### 3. Gastos con un pago real de 1 €

1. Finanzas › «Captura automática de gastos» › «Preparar»: acepta el permiso. Pulsa «Probar».
2. Sigue el asistente y crea en Atajos la automatización de Wallet «Transacción» y la del aviso de Wallet. Abre también
   «Guía paso a paso (con capturas)»: se despliega, se abre una parte cada vez («Siguiente» pasa a la otra), cada captura
   se ve en grande al tocarla (el fondo negro tapa también la barra de estado), «Copiar» cambia a «Copiado» y «Abrir la
   guía en PDF» abre la vista previa de iOS con el botón de compartir. Ve a Atajos y vuelve varias veces con la guía
   abierta: AllThis no debe cerrarse.
3. Paga **1 €** con Apple Pay (una máquina, un café). Vuelve a AllThis: debe haber **un solo** gasto de 1,00 € con el
   comercio, y en el historial «Mismo pago por otra vía: juntado» si saltaron las dos automatizaciones.
4. **Haz una captura de pantalla del aviso de Wallet y otra del aviso de Kutxabank** de ese pago (en el Centro de
   notificaciones). Guárdalas: todavía no hay ningún aviso real de Kutxabank y con ellas se ajusta el lector.
5. Crea la automatización del aviso de Kutxabank (iOS 27, «Ejecutar inmediatamente» si aparece). Con el próximo aviso de
   saldo, el historial debe decir «No es un pago» y Finanzas no cambia.
6. En el historial, «Cambiar categoría» en ese gasto: el siguiente del mismo comercio ya entra en esa categoría.
7. Finanzas › «Dónde puedes recortar» y «¿Llego a fin de mes?»: que salgan cifras con sentido.

### 4. Coche

1. Garaje › «Aparcar y trayectos automáticos» › Buzón «AllThis · Coche» › «Preparar» y «Probar».
2. Crea con el asistente las automatizaciones de CarPlay o Bluetooth «Se conecta» y «Se desconecta».
3. Conduce 5 min, aparca y abre AllThis: mira Trayectos, Aparcamiento e Historial.
4. Apaga y enciende el coche en menos de 3 min: tiene que seguir el mismo trayecto y quedar un solo coche aparcado.
5. Repite en un garaje sin cobertura: el aparcamiento debe guardarse aunque sea sin ubicación.

### 5. Avisos y Agenda

1. Crea una toma diaria sin fecha de fin a una hora cercana. Cierra AllThis 2 días: debe llegar cada día.
2. Crea una tarea dentro de 2 min con insistencia cada 5 min. Cuando llegue, mantén pulsado el aviso › «Dejar de
   insistir»: no llegan más.
3. Cambia la zona horaria en Ajustes del iPhone con AllThis abierta: en el registro técnico debe aparecer «avisos
   programados».
4. Lugares: con «Casa» al salir y la compra pendiente, cierra AllThis y sal de casa. ¿Llega el aviso?
5. Familia › Añadir persona con cumpleaños mañana: llega un solo aviso a las 09:00 «Cumpleaños de X (cumple N)». Prueba
   también «Desde Contactos»: ¿se abre el selector?
6. Resumen diario (11-dic, sin publicar): con «Ver aquí los eventos del iPhone» activado, Ajustes › Resumen diario debe
   enseñar en la vista previa los eventos de hoy del Calendario del iPhone, los recibos previstos y, si los hay, «Posibles
   problemas». Protege Finanzas con Face ID y bloquea el iPhone: el aviso de la mañana dice cuántos recibos hay, sin
   importes ni comercios.

### 6. Copias

1. Ajustes › Copia de seguridad › Copia automática: elige una carpeta de iCloud Drive (con «(Legacy) Fix File Picker»
   apagado en LiveContainer) y «conservar 3». Pulsa «Hacer copia ahora» 4 veces: queda 1 copia de hoy y las otras en la
   papelera.
2. Con más de 150 MB de notas de voz, «Hacer copia ahora» debe acabar en «Copia hecha». Empieza otra y bloquea el
   iPhone: debe decir «El iPhone estaba bloqueado…».
3. «Restaurar una copia» › «La última copia de este iPhone» › contraseña › «Abrir la copia» y pulsa atrás.
4. Safari › Compartir › LiveContainer › AllThis con un enlace: debe salir en «Recibido».
5. Comparte desde Archivos una nota de voz `.m4a` de Android y su `.txt`: sale con su fecha y su transcripción.

### 7. Herramientas y CyberLab

1. Asistente › IA › «Medir la memoria», descarga Qwen3 1,7B, sal de AllThis y bloquea unos minutos. Al volver debe
   acabar en «Modelo descargado y comprobado». Pregúntale algo: no debe cerrarse.
2. CleanThis › Limpiar Fotos › Analizar (permiso de todas las fotos). En una ráfaga con favoritas, la favorita se conserva.
3. Buscador › micrófono: dicta «nómina».
4. CyberLab › Mi Wi-Fi › «Ver los datos de mi Wi-Fi»: debe salir el router (192.168.x.1).
5. Marca «Es mi red» › «Analizar mi Wi-Fi». La primera vez acepta el aviso de Red local: el router sale marcado y nada sale
   como «NUEVO». Pon un alias y analiza otra vez: el alias se conserva.
6. Ping a 1.1.1.1, traceroute a 1.1.1.1 y CVE de «openssh» (deben salir CVE recientes).

### 8. Centro de automatizaciones (10-dic)

1. Inicio › Automatizaciones › «Centro de automatizaciones». Con conexión, al entrar por primera vez debe salir el indicador
   de actualización y quitarse solo; la sección «Populares en el foro» se llena. Sin favoritos, RoutineHub no se consulta.
2. Busca «quiero saber dónde aparqué», «quiero registrar gastos» y «quiero comprimir un vídeo»: salen resultados del
   catálogo y, arriba, lo de AllThis. Cada tarjeta dice categoría, fuente y autor.
3. Elige la categoría «NFC»: sale la receta «Etiquetas NFC» aunque no haya atajos del catálogo.
4. Abre «Battery Checker»: la ficha consulta su versión en RoutineHub («Comprobado en RoutineHub el …»). Pulsa «Instalar en
   Atajos» o «Descargar desde la publicación»: dentro de LiveContainer, apunta si se abre Atajos o Safari y si al volver a
   AllThis (a mano) sigue en la ficha. Pulsa «Ya lo tengo».
5. Marca dos favoritos, enciende «Avisar de versiones nuevas de mis favoritos» y acepta el permiso. Desliza hacia abajo en
   la lista: debe decir «Actualizado» o «Todo estaba al día».
6. Abre un tema del foro: salen sus enlaces de atajos con el aviso «no verificados».
7. Atajos propios › «Crear nota» › copia el enlace y pégalo en un atajo con «Abrir URL»: AllThis se abre por LiveContainer
   y enseña la nota antes de guardarla. Haz lo mismo con «Marcar como comprado» (con algo de tu lista).
8. Receta «Crear notas con Siri»: créala con el enlace y di «Oye Siri, nota rápida». Apunta si Siri lanza el atajo y si la
   nota llega a AllThis.
9. «Preguntar a la IA» (Opciones › encender el botón; necesita el modelo local): busca «batería» y pulsa el botón; el orden
   puede cambiar, pero los resultados son los mismos.

---

## Pasar los datos de LiveContainer a la instalación directa

1. En la de LiveContainer: Ajustes › Copia de seguridad › «Exportar copia cifrada» y guárdala en Archivos (se queda el
   archivo `.allthis`). Si usas la bóveda, haz también su copia en Documentos › Bóveda: la bóveda nunca va en la copia
   general.
2. Instala la IPA con SideStore (ocupa uno de los huecos de apps de la cuenta gratuita).
3. En la instalada: toca el `.allthis` en Archivos › «Abrir con… › AllThis» o Ajustes › Copia de seguridad › Restaurar.
   Restaurar no borra nada y se puede deshacer.
4. Lo que **no** pasa, porque es de cada instalación: claves del Llavero (contraseña de la copia automática, sesión de
   Drive, clave de la bóveda), el enlace de LiveContainer, el modelo de IA elegido y el widget. Vuelve a ponerlos.
5. Los buzones de Recordatorios y los avisos los ven las dos. Para no recoger un gasto en la equivocada ni recibir avisos
   dobles, deja de usar la de LiveContainer: desactiva allí los avisos y no la abras (no hace falta borrarla).

## Parte B: instalada directamente

Repite de A lo que quieras comparar y añade esto:

1. Ajustes › Diagnóstico › «Cómo está instalada AllThis»: «Instalada directamente», y «Acciones», «Alarmas» y «Tareas en
   segundo plano» disponibles. Diagnóstico › «Atajos de Apple»: el enlace de ejemplo empieza por `allthis://`.
2. Toca un aviso con AllThis cerrada: debe abrir AllThis (no LiveContainer).
3. **Acción de gastos.** En Atajos busca AllThis › «Registrar gasto en AllThis» y ejecútala con Importe 12,34 € y
   Comercio Mercadona: al abrir AllThis sale el gasto. Otra vez con Cuerpo «Tu código de verificación es 123456»: el
   historial dice «Traía un código o clave» y no se guarda nada. Repite el pago real de 1 € con la acción en vez del buzón.
4. **Acción del coche.** Garaje › «Aparcar y trayectos automáticos» debe decir «Disponible». Crea la automatización de
   CarPlay «Se desconecta» con «Evento del coche en AllThis» y después «Obtener ubicación actual».
5. **Alarmas de verdad.** Ajustes › Avisos › «Alarmas de verdad», da el permiso y pon un temporizador de 2 min con el
   iPhone en silencio y bloqueado: debe sonar a pantalla completa. Apágalo con otro temporizador en marcha: no suena.
6. **Segundo plano.** Al día siguiente, Diagnóstico › «Tareas en segundo plano» dice la última vez, y el registro técnico
   tiene «fondo · ejecutado…» o «fondo · omitido · iphone-bloqueado». iOS decide cuándo: puede tardar.
7. **Abrir con.** Desde Archivos, «Abrir con… › AllThis» con un PDF: sale en «Recibido».
8. Accesos del icono: mantén pulsado el icono de AllThis (Añadir, Buscar, Leer QR, Traducir).
9. **Acciones propias del Centro de automatizaciones.** En Atajos › AllThis deben salir las 13 acciones («Apuntar gasto o
   ingreso», «Consultar saldo y gastos», «Añadir recordatorio», «Crear cuenta atrás», «Apuntar horas extra», «Guardar
   aparcamiento», «Añadir a la compra», «Ver lista de la compra», «Marcar como comprado», «Quitar lo comprado», «Crear nota»,
   «Próximas alarmas» y «Exportar copia», todas «… en AllThis»). Ejecuta cada una una vez: el diálogo se lee y el cambio sale
   en AllThis (con la app abierta, al momento). Con el iPhone bloqueado deben pedir desbloquearlo.
10. En Spotlight escribe «Apuntar un Ingreso en AllThis»: debe apuntar un ingreso; «Apuntar un movimiento en AllThis» pregunta
   el tipo.
11. Receta «Crear notas con Siri» con la acción «Crear nota en AllThis»: di «Oye Siri, nota rápida». Prueba también a decir
   directamente «Crear una nota en AllThis» y apunta si Siri la entiende.
12. Al día siguiente, con un favorito en el Centro y los avisos encendidos: el registro técnico tiene «atajos · routinehub»
   aunque no hayas abierto el Centro (revisión en segundo plano). Abre un enlace iCloud de un atajo desde su ficha: Atajos
   enseña la vista previa; vuelve a AllThis.

---

## Centro de automatizaciones (resumen rápido)

Pasos cortos para comprobar lo esencial del Centro. El detalle está en el bloque 8 de la Parte A y en los pasos 9 a 12 de la
Parte B. Apunta ✅ o ❌ en cada paso.

### En LiveContainer

1. Inicio › Automatizaciones › «Centro de automatizaciones». Con conexión, el indicador de actualización sale y se quita
   solo.
2. Busca «Quiero mejorar la duración de mi batería»: los primeros resultados son de «Batería y diagnóstico» y, arriba, la
   receta de AllThis de ahorro de batería.
3. Abre «Battery Checker»: la ficha dice la versión publicada y «Comprobado en RoutineHub el …».
4. Pulsa «Instalar en Atajos» (o «Descargar desde la publicación» si no sale): Atajos enseña la vista previa y **pide
   confirmar**; AllThis no instala nada por su cuenta. Apunta si se abre Atajos o Safari.
5. Vuelve a AllThis a mano (dentro de LiveContainer no vuelve solo) y comprueba que sigue en la ficha.
6. Pulsa «Ya lo tengo»: la ficha lo recuerda al salir y volver a entrar.
7. Marca Battery Checker como favorito: sale en «Favoritos».
8. Con conexión, desliza hacia abajo en la lista: «Actualizado» o «Todo estaba al día».
9. Pon el modo avión y desliza otra vez: sale «Sin conexión · datos del <fecha>» y se sigue viendo todo. Quita el modo avión
   y desliza: el aviso desaparece.

### Instalada directamente

1. Repite los pasos 1 a 9 de arriba. En el paso 5, apunta si AllThis vuelve sola o hay que volver a mano.
2. En la app Atajos › AllThis deben salir las 13 acciones «… en AllThis». Prueba dos o tres:
   - «Apuntar gasto o ingreso en AllThis» con 1,50 € y tipo Gasto: sale en Finanzas en céntimos exactos.
   - «Añadir a la compra en AllThis» con «leche x2»: el diálogo dice qué añadió y la lista lo tiene.
   - «Crear nota en AllThis» con un título: la nota sale en AllThis.
3. En Spotlight, «Apuntar un Ingreso en AllThis» apunta un ingreso (no un gasto).
4. Con el iPhone bloqueado, ejecuta una acción: debe pedir desbloquearlo.

## Datos a salvo (0.14, puntos 4, 5 y 6; 11-dic)

Lo que solo se puede comprobar en el iPhone (la lógica tiene pruebas en `DatosSegurosTest` y `AvisosFallosTest`):

1. **Fallos de avisos.** En LiveContainer, apaga «Fix Local Notification» (o quita el permiso de avisos) y cambia una tarea
   con aviso. Ajustes › Avisos › «Que los avisos lleguen» debe enseñar el fallo en rojo (fecha, hora y tipo, sin el título
   del aviso) y qué hacer. Vuelve a dar el permiso y pulsa «Reprogramar todos los avisos»: debe decir que ya se resolvió.
2. **Protección de archivos.** Ajustes › Diagnóstico › Tus datos › «Protección de archivos» debe decir «Comprobada» después
   de cambiar cualquier cosa. Apunta si sale en rojo (dentro de LiveContainer y instalada directamente).
3. **Copia diaria.** Abre AllThis dos días distintos: «Copias diarias» pasa de 1 a 2. En «Recuperar datos» sale la copia
   diaria; «Recuperar» enseña qué trae y «Sí, recuperar» no duplica nada (se puede deshacer en Copia de seguridad).
4. **IPA más vieja encima.** Instala la 0.14, cambia algo, e instala encima una IPA con un número de compilación menor:
   debe avisar de que los datos son de una versión más nueva y no guardar nada. Vuelve a instalar la 0.14: todo sigue.
5. **«Exportar sin cifrar».** Debe decir que no cuenta como copia completa y la tarjeta de copias no debe cambiar la fecha
   de la última copia. Al cerrar la hoja de compartir, en CleanThis › tmp no debe quedar ningún `AllThis-iPhone-….json`.

## Cápsulas de cumpleaños con lava (0.14)

1. Crea una cuenta atrás «Cumpleaños de prueba» (o usa un cumpleaños de Familia). En Cuentas atrás su cápsula debe moverse
   por dentro como una lámpara de lava; las demás cuentas atrás siguen con la ola de siempre.
2. En el Inicio, en «Próximos eventos», la tarjeta y la fila de ese cumpleaños llevan la cápsula de lava con el mismo grosor
   que las otras (28 y 24 dp). Márcala como «Lo más importante»: la cápsula grande del Inicio también va con lava.
3. Ajustes › apaga las animaciones: las gotas se quedan quietas. Prueba en Amatista y Neón y apunta si la pista de la cápsula
   de lava se ve demasiado clara sobre la tarjeta oscura.
4. Mira que el Inicio y Cuentas atrás no van a tirones con varias cápsulas de lava a la vez.
