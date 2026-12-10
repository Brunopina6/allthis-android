# Revisión de Documentos y archivos: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, lo que hace Android en Documentos y archivos
(`feature-documents`, `core-scan`, `feature-inbox`, `feature-tools/RecorderScreen.kt` (grabadora), la parte de capturas
de `feature-records`, `core-security` (bóveda) y las tablas `documents`, `stored_files` e `inbox_items` de `core-data`)
con el iPhone (`ios-shared/src/commonMain/kotlin/com/allthis/ios/`).

La lógica nueva está en `data/DocsReview.kt`. También cambian `data/Documents.kt`, `data/Vault.kt`, `data/Store.kt`,
`data/Reminders.kt`, `data/RecordSpecs.kt` (bandeja), `data/Models.kt` y `data/AndroidImport.kt`. Las pantallas son
`ui/Documents.kt`, `ui/Vault.kt`, `ui/Inbox.kt`, `ui/Media.kt` (grabadora), `ui/Search.kt` y `ui/AndroidImportCard.kt`.
Las pruebas están en `DocumentosRevisionTest.kt` (18 pruebas: lógica, copia de Android y pantallas pulsadas).

**Leyenda:** ✅ igual que Android · 🆕 añadido en esta revisión · 🟡 parcial (se dice qué falta) · ➖ no aplica o límite de iOS.

**Cómo se guardan los datos nuevos.** Todos los campos nuevos tienen un valor por defecto. Nada cambia de clave ni de
significado, y los datos antiguos se leen igual (lo prueba `losDatosAntiguosSeLeenIgual`):
- `DocItem`: `url` (documento enlace), `noReminder` («Sin aviso») e `inInbox` (archivo recibido pendiente en la bandeja).
  Fuente nueva `DocSource.LINK` = «enlace».
- `VaultMeta` (cifrado dentro del elemento de la bóveda): `category`, `tags`, `reference`, `note`, `expires`,
  `remindDays`, `noReminder`, `ocr` y `url`.
- `VaultItem.remindOn`: solo el día del aviso, en claro, igual que Android, para poder programar el recordatorio con la
  bóveda cerrada. El aviso dice «Renovar un documento de la bóveda», sin título.
- `AppData.searchHistory`: búsquedas recientes (10 como máximo).
- `Rec.extra` de la bandeja: `archivado=1` y `via=voz`.

## Documentos

| Android | iPhone | Estado |
|---|---|---|
| Importar archivo, foto o escaneo | `DocumentsScreen` (Archivos, Fotos, Escanear) | ✅ |
| Documento **enlace** (`AddLinkDialog`: normaliza `https://`, solo http/https, título del dominio) | Formulario «Enlace» (`Docs.normalizeUrl`, `Docs.linkTitle`, `Store.saveLinkDoc`, no duplica la misma dirección) | 🆕 |
| Abrir un enlace con confirmación | «Abrir enlace» con aviso antes de salir de la app (`Links.open`) | 🆕 |
| Categorías (Identidad, Coche, Casa, Salud, Trabajo, Banco, Seguros, Estudios, Facturas, Contratos, Nóminas, Tickets, Garantías, Fotos, Enlaces, Otros) | `Docs.categories` ampliada; `Docs.fromAndroid` traduce todas las claves de Android | 🆕 (antes faltaban 8 y se perdían al importar) |
| Favoritos, etiquetas, referencia, nota | Ficha del documento | ✅ |
| Caducidad con aviso a 7/15/30/60/90 días | `Docs.remindChoices`, `ReminderPlan` | ✅ |
| «Sin aviso» (`noReminder`) | Chip «Sin aviso» en la ficha; `Docs.renewDay` devuelve null | 🆕 |
| Texto de caducidad (Caducado / Caduca hoy / Caduca en N días / Caduca el …) | `Docs.expiryText`, en la fila y en la ficha | 🆕 |
| Filtros Todos / Favoritos / Caducan pronto (60 días) / categoría, con recuento | Chips «Todos (N)», «Favoritos», «Caducan pronto (N)», «En la bandeja (N)» y categorías | 🆕 (recuentos y bandeja) |
| Búsqueda por título, archivo, categoría, etiquetas, referencia, nota, OCR | Filtro de la lista (ahora también la dirección del enlace) y buscador general (`DataSearch`) | ✅ |
| Orden por fecha, con la fecha de alta en la fila | Fila con la fecha de alta | ✅ |
| OCR con estado (pendiente, hecho, error) y «Volver a leer» | `Ocr` (Vision), estados `ocrState` | ✅ |
| Copiar el texto leído | «Copiar texto» en la ficha, con aviso de que la lectura puede tener errores | 🆕 |
| Compartir / Exportar / Abrir con… | Hoja de compartir de iOS (archivo; los enlaces se comparten como título + dirección) | ✅ (una sola hoja hace las tres cosas) |
| Borrar con confirmación | Sí; el archivo no se borra si otro documento o archivo lo usa | 🆕 (antes podía borrar un archivo compartido) |
| Lector de QR dentro de Documentos | Herramientas › Lector QR | ➖ (lo lleva el área de Herramientas) |

## Bóveda

| Android (`core-security`) | iPhone | Estado |
|---|---|---|
| Cifrado AES-256-GCM con la clave en el almacén seguro | `VaultCrypto`, clave en el Llavero (`VaultKeys`) | ✅ (sin cambios en el cifrado) |
| Abrir con biometría y cerrar sola | `Vault.unlock` (Face ID / código) | ✅ |
| Mover un documento a la bóveda sin perder sus datos | `Vault.moveDoc` guarda categoría, etiquetas, referencia, nota, caducidad, aviso, OCR y enlace **cifrados** | 🆕 (antes solo se guardaban el nombre y el archivo) |
| Mover un enlace a la bóveda | Se guarda como nota cifrada con la dirección y al sacarlo vuelve a ser un enlace | 🆕 |
| Sacar de la bóveda a Documentos | `Vault.toDocuments` devuelve todos los datos (y el OCR como hecho) | 🆕 |
| Caducidad y aviso dentro de la bóveda | Campo «Caduca» y chips de aviso en la fila abierta (`Vault.setExpiry`); el recordatorio no dice qué documento es | 🆕 |
| Ver referencia, etiquetas y nota | Fila abierta | 🆕 |
| Copia de la bóveda aparte, cifrada | `importBytes` conserva ahora todos los datos y el aviso | 🆕 |
| Nunca en el buscador, el asistente, el resumen ni la copia general | Sin cambios: `DataSearch`, resumen y copia no leen `vault` | ✅ (comprobado en las pruebas) |

## Escáner

| Android (`core-scan`) | iPhone | Estado |
|---|---|---|
| Escanear varias páginas, recortar y enderezar | VisionKit (`VNDocumentCameraViewController`) | ✅ |
| Guardar el escaneo y leer el texto | Las páginas se unen en un PDF; OCR con Vision (también PDF escaneados) | ✅ |
| Elegir la categoría al guardar | Se elige en la ficha | ✅ |

## Capturas

| Android | iPhone | Estado |
|---|---|---|
| Nodo `mind.screenshots` (en Android está **planeado**) | Ya existe en el iPhone (`ui/Screenshots.kt`): OCR y propuesta de tarea, nota, enlace, gasto o documento | ✅ (va por delante) |
| Detectar capturas nuevas solas | Se eligen a mano en Fotos | ➖ iOS no deja vigilar el carrete en segundo plano |

## Grabadora (notas de voz)

| Android (`RecorderScreen`) | iPhone | Estado |
|---|---|---|
| Grabar, parar, lista con duración | `ui/Media.kt` | ✅ |
| Recuento «Tus notas de voz (N)» | Sí | 🆕 |
| Renombrar, borrar con confirmación | Sí | ✅ |
| Transcribir en el teléfono | `SFSpeechRecognizer` en el dispositivo | ✅ |
| Copiar la transcripción | «Copiar texto» | 🆕 |
| Compartir la transcripción | «Compartir texto» (hoja de iOS) | 🆕 |
| Volver a transcribir | «Volver a transcribir» | 🆕 |
| Barra de progreso al reproducir y aviso de volumen bajo | Barra bajo la nota que suena y «0:20 / 0:40» (`AVAudioPlayer.currentTime` / `duration`, cada 200 ms). Al empezar se mira el volumen del iPhone (`AVAudioSession.outputVolume`): a cero avisa como Android («El volumen está a cero…») y por debajo del 15 % avisa de que está muy bajo; al parar desaparecen. En el ordenador, `Device` es un doble con el avance y el volumen fijados por las pruebas (`VoicePlayback`; `HuecosFinalesTest`) | 🆕 9-dic |
| Notas de voz en la copia | Android dice «Todavía no entran en las copias» | ➖ no se pueden traer de Android |

## Buscador universal

| Android (`feature-dashboard/SearchScreen.kt`, `SearchRepository`) | iPhone | Estado |
|---|---|---|
| Buscar en notas, tareas, registros, archivos y documentos, sin tildes | `DataSearch` (en `Assistant.kt`, sin cambios) | ✅ |
| Historial de búsquedas (borrar una o todas) | Tarjeta «Búsquedas recientes» (`SearchHistory`, 10, sin repetir, la última primero); se guarda al abrir un resultado | 🆕 |
| Aviso de secciones protegidas y desbloqueo | Tarjeta «Hay secciones protegidas» que se abre con Face ID (`NodeLock.unlock`) | 🆕 |
| Sugerencias y «quizá quisiste decir» (`correctedQuery`) | La búsqueda tolera erratas y tildes; si una palabra no está tal cual pero se parece a una de tus datos (1 letra en palabras de 4 a 7, 2 en las largas) y así hay un resultado exacto, sale «Quizá quisiste decir: X» (`DataSearch.didYouMean`), que al tocarlo busca la corrección. Solo con los datos visibles (ni bóveda ni secciones cerradas) | 🆕 (9-dic; el autocompletado por prefijo no está: la búsqueda ya encuentra por trozos) |
| Buscar por voz | El micrófono del teclado de iOS (lo dice la pantalla) | ➖ |
| La bóveda nunca aparece | ✅ | ✅ |

## Bandeja «Vaciar mi mente»

| Android (`feature-inbox`) | iPhone | Estado |
|---|---|---|
| Apuntar escribiendo o dictando | `InboxCaptureCard`; lo dictado queda marcado («Apuntado dictando.») | 🆕 (marca de dictado) |
| Separar en asuntos (una línea o frase por asunto) | Interruptor «Separar en asuntos» con «Se guardarán N asuntos» (`InboxExtra.parts`, `Capture.split`) | 🆕 |
| Convertir en tarea, nota o enlace | Ficha de la bandeja | ✅ |
| Guardar el enlace en Documentos | «Guardar el enlace en Documentos» (`inboxToDocLink`) | 🆕 |
| Archivar y volver a pendientes | «Archivar» / «Volver a pendientes» (`setInboxArchived`); orden: pendientes, procesados, archivados | 🆕 |
| Archivos recibidos (compartidos desde otras apps) | Tarjeta «Archivos recibidos» con «Abrir» y «Listo» para los documentos `inInbox` | 🟡 solo los que llegan de Android (ver límites) |
| Recibir texto compartido | Enlace `allthis://capturar?texto=` | ✅ |

## Copia de Android (`AndroidImport`)

Antes se perdía esto:
- **Documentos con archivo:** llegaban solo como registro, no a Documentos.
- **Categorías:** las de Android sin equivalente se quedaban en «Otros».
- **Enlaces:** se perdían.
- **Bandeja:** de la bandeja solo llegaban los pendientes.
- **Bóveda (lo más grave):** los documentos de la bóveda de Android se importaban como registros y archivos normales, así
  que salían en el buscador sin cifrar.

Ahora:
- Cada documento con archivo o enlace llega como `DocItem`, con favorito, caducidad, aviso, «Sin aviso», descripción, OCR,
  fuente y «En la bandeja». El registro antiguo se conserva, porque una prueba anterior lo espera.
- Los elementos de la bandeja llegan todos:
  - organizados o hechos, como procesados y con su destino en la nota;
  - archivados o descartados, como archivados;
  - los de voz, marcados.
- **La bóveda de Android no se guarda nunca sin cifrar.** Se queda en memoria y la tarjeta de importación ofrece
  «Guardar en la bóveda» (`AndroidImport.saveVaultDocs`). Esto abre la bóveda con Face ID, cifra cada documento con todos
  sus datos y no repite los que ya estaban. Si se elige «Ahora no», no se guarda nada.
- Importar dos veces no duplica nada (`importarLaCopiaDeAndroidDosVecesYGuardarLaBovedaCifrada`).

## Límites y lo que queda

- **Recibir archivos compartidos desde otras apps:** necesita una *Share Extension*, que es otro objetivo con su propio
  identificador y su propia firma. Eso no se toca en esta rama. Hoy solo se ven en «Archivos recibidos» los que vienen de
  Android.
- **Buscar por voz:** se usa el dictado del teclado de iOS.
- **Notas de voz de Android:** Android no las mete en la copia, así que no hay nada que importar.
- **Detectar capturas solas:** iOS no lo permite. Se eligen en Fotos.
- **Barra de progreso de la grabadora y aviso de volumen:** quedan como mejoras.
- **Documento importado de Android duplicado en el buscador:** se conservan el registro antiguo y el documento nuevo, así
  que la búsqueda puede enseñar los dos. No se borra nada.
- **Aviso de la bóveda:** solo el día va en claro, igual que en Android. Título, caducidad y datos siguen cifrados.
- **Sin probar en el iPhone real:**
  - todo lo de esta revisión;
  - en especial: Face ID al guardar la bóveda de Android, el aviso «Renovar un documento de la bóveda», abrir enlaces
    desde LiveContainer y la hoja de compartir con el texto de la grabadora.

## 🆕 9-dic: errores corregidos, huecos con Android y pulido

Lógica nueva en `data/DocsPolish.kt` (`InboxDraft`, `LongText`, `Store.saveOrganized`) y cambios en `data/Documents.kt`,
`data/Assistant.kt` (`Capture.findUrl`, `DataSearch.suggestions`), `data/CaptureStore.kt`, `data/DocsReview.kt`,
`ui/Documents.kt`, `ui/Vault.kt`, `ui/Inbox.kt`, `ui/Search.kt` y `ui/Assistant.kt`. Pruebas en `MejorasDocumentosTest.kt`
(19 pruebas; cada una fallaba antes de su cambio). No hay campos nuevos en `AppData` ni en `DocItem`: la copia y la
importación de Android no cambian.

**Errores reales**

| Qué pasaba | Ahora | Prueba |
|---|---|---|
| Si la app se cerraba mientras leía el texto (OCR), el documento se quedaba para siempre en «Leyendo el texto…» y sin botón para repetirlo | Solo cuenta como «leyendo» lo que está en marcha en ese momento (`Docs.isReading`); lo que quedó a medias dice «La lectura anterior no terminó» y deja «Leer texto». Dos toques seguidos no lanzan dos lecturas | `unaLecturaColgadaSePuedeRepetir` |
| «Volver a leer» que fallaba o no encontraba nada **borraba el texto ya leído** (y el documento dejaba de salir en el buscador por su contenido) | Se conserva el texto anterior y se avisa; también si un «Volver a leer» quedó a medias al cerrarse la app (se mira el texto guardado, no el estado) | `volverALeerQueFallaNoBorraElTexto`, `lecturaQueQuedoAMediasYFallaNoBorraElTexto` |
| Una nota larga en la bóveda empujaba «Guardar cifrado» fuera de la pantalla y no se podía guardar | La pantalla de la nota se desplaza | `unaNotaLargaDeLaBovedaSePuedeGuardar` |
| Los enlaces escritos en una frase se guardaban con la puntuación («https://x.es/a.», «…oferta!») | `Capture.findUrl` quita la puntuación final y respeta los paréntesis de la propia dirección; lo usan el Asistente, «Convertir en enlace» y «Guardar el enlace en Documentos» | `enlacesSinLaPuntuacionFinal` |
| Con el filtro de una categoría, si su último documento cambiaba de categoría, el filtro desaparecía y la lista quedaba vacía sin ningún filtro marcado | El filtro sigue visible y marcado, y la lista vacía ofrece «Ver todos» | `elFiltroDeCategoriaNoDesapareceSinAvisar` |
| «Compartir» un documento cuyo archivo no está en el iPhone no hacía nada útil | Lo dice, como ya hacía «Ver» | `compartirSinArchivoLoDice` |
| Un nombre muy largo ocupaba media pantalla en la barra de arriba (documento y nota de la bóveda) | La barra lo recorta con «…» (`LongText.bar`); el nombre entero sigue en su campo, que admite hasta 200 caracteres | `tituloLargoRecortadoEnLaBarra` |
| Las casillas de «Organizar» del Asistente no decían a VoiceOver de qué asunto eran | «Guardar «título»» | `asistenteCasillasConNombreYBotonConCuantos` |

**Lo que tenía Android y faltaba**

| Android | iPhone | Prueba |
|---|---|---|
| El índice de búsqueda guarda la dirección de los enlaces (`linkUrl`) | El buscador y «Preguntar» encuentran un enlace por su dirección, que sale también en el resultado | `elBuscadorEncuentraEnlacesPorSuDireccion` |
| Autocompletado del buscador (`suggestions`) | Píldoras con las palabras de tus títulos que empiezan por lo último escrito; al tocar una, se completa. Respeta el filtro de sección y no mira la bóveda ni las secciones protegidas cerradas | `autocompletadoComoAndroid` |
| El Asistente guarda los enlaces en Archivos (`inbox.toLink`) | Van a Documentos › Enlaces (sin repetir la misma dirección); antes iban a Notas. Botón «Guardar N asuntos», apagado si no hay nada marcado | `asistenteGuardaEnlacesEnDocumentos` |
| El dictado de la bandeja se añade en una línea nueva (`appendDictation`) | Igual: con «Separar en asuntos», cada dictado es un asunto (antes se pegaba con un espacio) | `cadaDictadoEsUnAsuntoNuevo` |
| «¿Mover a la bóveda?» con «Mover y cifrar» | Ahora pregunta antes (se movía al primer toque) y, si había cambios sin guardar en la ficha, se cifran también | `moverALaBovedaPideConfirmacionYConservaLosCambios` |
| El buscador abre la cuenta atrás encontrada (`openEvent`) | Abre la cuenta atrás y también la tarea concreta (Android abre la lista de tareas) | `abrirLaTareaYLaCuentaAtrasEncontradas` |

**Pulido**

- Ficha de documento: salir con cambios sin guardar pregunta «¿Salir sin guardar?» con «Guardar y salir» o «Salir sin guardar»
  (antes se perdían sin avisar). Deslizar desde el borde izquierdo (o Esc en el ordenador) hace lo mismo que la flecha: vuelve a
  la lista y, con cambios, pregunta; antes el gesto cerraba Documentos entero sin preguntar (`OverrideBack` en `App.kt`) —
  `salirConCambiosSinGuardarPregunta`, `deslizarConCambiosSinGuardarTambienPregunta`, `deslizarEnUnaFichaAbiertaDirectamentePuedeGuardar`.
- Asistente › Preguntar: cada dato en que se basa la respuesta se abre al tocarlo, y al volver la pregunta sigue ahí —
  `preguntarAbreElDatoYAlVolverSigueLaPregunta`.

**Sigue igual (límites de iOS o de LiveContainer):** recibir archivos compartidos desde otras apps necesita una extensión
de compartir, que LiveContainer no admite; buscar por voz usa el dictado del teclado. Sin probar en el iPhone real: todo lo
de este apartado.

## 🆕 Funciones nuevas (9-dic)

Pruebas: `FuncionesDocumentosTest` (26). Nada de este apartado se ha probado todavía en el iPhone real.

**Fallos pendientes de la ronda anterior**

| Fallo | Arreglo | Prueba |
|---|---|---|
| Con una lectura de texto colgada (se cerró la app mientras leía), «Leer texto» no cambiaba nada en pantalla y los toques siguientes no hacían nada sin decirlo | La ficha observa qué documentos se están leyendo (`Docs.reading`), pasa a «Leyendo el texto…» al momento, y un segundo toque dice «Ya se está leyendo» | `pendienteLeerTextoConUnaLecturaColgadaSeVeLeyendo` |
| Las sugerencias del buscador reescribían lo ya escrito («15/7 segu» → «15 7 seguro ») | Solo se completa la última palabra; lo anterior se queda tal cual | `pendienteLasSugerenciasNoCambianLoYaEscrito` |
| Si se abría un dato desde «Preguntar» y no se volvía atrás, al abrir el Asistente otra vez (atajo, Inicio) reaparecía la pregunta vieja | Entrar en el Asistente hacia delante (o al arrancar) olvida la pregunta; volver atrás la sigue conservando | `pendienteElAsistenteNoReabreUnaPreguntaVieja` |

**1. Avisos de copia de la bóveda y «Comprobar copia»**

- La bóveda cuenta los cambios desde su última copia (guardar, añadir, renombrar, caducidad, borrar, recuperar) y guarda cuándo se
  hizo (`vaultBackupAt`, `vaultChangesSinceBackup`). Bóveda › Copia de la bóveda enseña «N cambios desde su última copia (hace X días)».
- Inicio: tarjeta «Copia de la bóveda» cuando nunca se ha hecho o hay cambios y ya pasaron los días elegidos en Ajustes para las
  copias. Notificación con texto neutro (no dice qué hay dentro). Con el recordatorio en «Nunca», nada.
- «Comprobar una copia»: abre una copia de la bóveda con su contraseña, mira que cada elemento se puede abrir y dice cuántos son,
  sin añadir nada (`Vault.verifyBytes`, `vaultVerifiedAt`).
- Copia general (Ajustes): abrir una copia con su contraseña ya la comprueba; aunque se pulse «Cancelar», queda la fecha de la
  última comprobación (`backupVerifiedAt`).
- Pruebas: `laBovedaCuentaLosCambiosDesdeSuCopia`, `comprobarUnaCopiaNoAnadeNada`, `comprobarCopiaDesdeLaBoveda`,
  `elInicioAvisaDeLaCopiaDeLaBoveda`, `abrirUnaCopiaGeneralLaDaPorComprobada`.

**2. Leer el número y la caducidad del DNI, pasaporte, carné, tarjeta sanitaria o póliza**

- `DocFields`: zona MRZ de pasaportes (TD3) y tarjetas (TD1) con sus dígitos de control 7-3-1 (ICAO 9303); dentro de la MRZ, O→0
  y K→«<» (errores típicos de Vision). En el DNI español, el número del DNI sale del campo opcional y se comprueba su letra
  (módulo 23). Sin MRZ: palabras como «Válido hasta», «Fecha de caducidad», «4b.» (carné europeo), «Póliza nº», «CIP». Nunca se
  inventa una fecha: sin palabra de caducidad, o con un año absurdo, se queda vacía.
- Ficha del documento: tarjeta «Encontrado en el documento (DNI)» con lo que cambiaría; «Rellenar» lo pone en los campos y no se
  guarda hasta «Guardar cambios». Aviso según el tipo (60 días DNI, pasaporte, NIE y carné; 30 tarjeta sanitaria y póliza).
- Si hay MRZ pero no cuadra, se hace una segunda lectura exacta con Vision (sin corrección de idioma) — `Ocr.recognizeExact`.
- También en la bóveda (se rellena cifrado) y en Capturas (un DNI capturado se guarda con número y caducidad).
- Pruebas: `digitosDeControlDeLaMrzYLetraDelDni`, `mrzDeEjemploDeIcao`, `dniEspanolAunqueVisionConfundaLetras`,
  `carneTarjetaSanitariaYPolizaPorSusPalabras`, `noSeInventanFechas`, `laFichaProponeRellenarYNoGuardaHastaPulsarGuardar`,
  `mrzQueNoCuadraPideUnaSegundaLecturaExacta`, `capturaDeUnDniRellenaNumeroYCaducidad`, `enLaBovedaSeRellenaCifrado`.

**3. Seguros**

- Documentos › «Seguros»: pólizas (registro `insurance` con compañía, número, vencimiento, forma de pago y teléfono de asistencia)
  con el último día orientativo para decir que no renuevas (30 días antes del vencimiento; mira tu póliza), avisos a 45 y 30 días,
  «Llamar a asistencia» y «Ver póliza» (PDF enlazado de Documentos).
- En la ficha: primas de cada año con cuánto sube, «A Finanzas» sin duplicar (origen `rec:<id>:<fecha>`, categoría «Seguros» si
  la creaste; si no, la más parecida) y enlazar la póliza desde Documentos.
- El seguro del coche se lee de Garaje (compañía, póliza, vencimiento e importe); sus avisos los sigue dando Garaje.
- Pruebas: `segurosPlazoAvisosPrimasYFinanzas`, `elSeguroDelCocheSaleDeGarajeYLaPolizaDeDocumentos`,
  `pantallaDeSegurosLlamarVerPolizaYPrimas`.

**4. Modo «Enseñar»**

- «Enseñar» en la ficha de un documento (imagen o PDF), en un archivo de la bóveda y en los códigos QR (crear y leer): a pantalla
  completa sobre blanco, brillo al máximo y sin que la pantalla se apague (`ScreenShow`: `UIScreen.brightness`,
  `idleTimerDisabled`); al salir, o si la app pasa a segundo plano, vuelve el brillo de antes. PDF página a página (PDFKit, hasta
  20), zoom con dos dedos y doble toque.
- Salir (botón o gesto de volver) pide Face ID o el código. iOS no deja impedir ir al inicio: la pantalla explica el Acceso Guiado.
- Pruebas: `ensenarUnaImagenConBrilloYSalirConFaceId`, `ensenarUnPdfPaginaAPagina`, `ensenarUnQrYUnArchivoDeLaBoveda`.

**5. Plan «He perdido el iPhone»**

- Documentos › «Si pierdes el iPhone»: PDF con contraseña (UIKit + PDFKit, `PDFDocumentUserPasswordOption`) con los pasos (Buscar
  y Modo perdido, bloquear la SIM, cambiar contraseñas, banco, denuncia), IMEI y número de serie (escritos a mano: iOS no deja
  leerlos; el IMEI se comprueba con su dígito de control), teléfonos de la compañía y del banco, contactos de emergencia (solo
  nombre y teléfono, nunca datos de salud) y la fecha de tus copias. Se comparte con la hoja de iOS; no se sube a ningún sitio.
- AllThis recuerda con qué datos se hizo (`lostPhone.planHash`) y avisa en el Inicio si cambian o si tiene más de un año.
- Pruebas: `planConContactosSinDatosDeSaludYAvisoSiCambia`, `crearElPdfDelPlanConContrasena`,
  `nuevosCamposEnLaCopiaYConValoresDeFabrica`.

**Campos nuevos de `AppData`** (al final, con valores de fábrica; van en la copia general): `vaultBackupAt`,
`vaultChangesSinceBackup`, `vaultVerifiedAt`, `backupVerifiedAt`, `lostPhone`. Sin permisos nuevos en el Info.plist.

**Hay que probar en el iPhone real:** el brillo y que la pantalla no se apague dentro de LiveContainer; el PDF con contraseña
(abrirlo en Archivos y que la pida); la segunda lectura de la MRZ con un DNI de verdad; el zoom con dos dedos en «Enseñar»;
«Llamar» desde LiveContainer.

### Revisión de las funciones nuevas (9-dic, segunda pasada)

Dos revisores repasaron lo anterior. Todo lo que encontraron era real y está corregido. Pruebas: `DocumentosRevisionNueveDicTest`
(10). Las 8 que usan funciones que ya existían fallaban con el código de antes; las otras 2 no compilaban (usan
`FileIo.shareBytesThen` y `ShowMode.pageRequest`, que son nuevas).

| Fallo | Arreglo | Prueba |
|---|---|---|
| Una nómina o una factura con el NIF del titular salía como «DNI», con categoría «Identidad» y el NIF como número. En Capturas se aplicaba al borrador | `DocFields` solo busca un número de DNI/NIE si el texto ya dice que es un DNI, un NIE/TIE o un carné. Un «DNI:», «NIE» o «TIE» suelto no cuenta en textos con palabras de factura, nómina o extracto | `unaNominaOUnaFacturaConNifNoSonUnDni` |
| Una TIE con su MRZ salía como «DNI» (`validDni` también acepta X/Y/Z) | Se mira primero si el campo opcional empieza por X, Y o Z | `unaTieConMrzEsNieYNoDni` |
| Exportar la copia de la bóveda la daba por hecha antes de guardarla: si se cancelaba la hoja de compartir, el contador volvía a cero, desaparecía el aviso y el PDF del plan decía que había copia | `Vault.exportCopy` cifra sin tocar los datos; `Vault.markSaved` anota la copia solo si la hoja de compartir dice que terminó (`FileIo.shareBytesThen`, con `completionWithItemsHandler`). Si se cancela, lo dice en pantalla | `prepararLaCopiaNoTocaLosDatos`, `cancelarLaHojaDeCompartirNoDaLaCopiaPorHecha` |
| `exportBytes` escribía en los datos (`store.update`) desde el hilo de fondo, a la vez que el principal: podía perderse un cambio | Ya no escribe: la copia se anota en el hilo principal (`markSaved`). Los cambios que llegan mientras se cifra siguen contando | `prepararLaCopiaNoTocaLosDatos` |
| «Enseñar» un PDF: `thumbnailOfSize` sale a escala de pantalla (×3) y cada página A4 ocupaba unos 6000 px (≈100 MB ya dibujada). Además se descodificaban todas las páginas a la vez | Se pide el tamaño dividido por la escala de la pantalla (`ShowMode.pageRequest`), así la página tiene unos 2000 px de verdad; si iOS la diera a escala 1, se vuelve a pedir a tamaño completo. Solo se descodifica la página que se ve | `lasPaginasDeUnPdfNoSeMultiplicanPorLaEscalaDeLaPantalla` (la parte de PDFKit solo se comprueba al compilar para iPhone) |
| Con la Ficha de emergencia bloqueada, el Inicio avisaba siempre de que el plan del iPhone estaba desactualizado (la huella se calculaba sin los contactos ocultos) | El aviso se calcula con los datos completos en `App.kt`. No sale con Documentos bloqueado | `elInicioNoAvisaDelPlanPorTenerLaFichaDeEmergenciaBloqueada` |
| La pantalla del plan del iPhone no pedía Face ID aunque Documentos o la Ficha de emergencia estuvieran protegidos | `screenNodes(Screen.LostPhone)` = Documentos y Ficha de emergencia; un solo Face ID abre los dos | `elPlanDelIphonePideFaceIdSiDocumentosOLaFichaEstanProtegidos` |
| Sin copia previa, la notificación de la bóveda llegaba al día siguiente y después a diario | Cuenta los días del recordatorio desde lo primero que se guardó en la bóveda. Si ese día pasa sin copia, el siguiente aviso llega a los mismos días, no a diario | `elAvisoDeLaBovedaEsperaLosDiasElegidos` |
| Corregir el importe de una prima ya pasada a Finanzas dejaba el gasto con el importe viejo y la ficha decía «En Finanzas» | Al corregirla se pone al día su movimiento. Si en Finanzas tiene otro importe, la ficha lo dice con un botón para igualarlo | `corregirUnaPrimaYaEnFinanzasPoneAlDiaElGasto` |
| En la bóveda, «Rellenar» guardaba y cifraba al momento, sin revisar ni poder deshacer | «Rellenar» enseña cada dato que cambiaría, con el valor de ahora. No se guarda nada hasta «Guardar cambios», y luego se puede pulsar «Deshacer lo rellenado». En Capturas hay un interruptor «Rellenar número y caducidad» que se puede desmarcar antes de guardar | `enLaBovedaRellenarPideConfirmarYSePuedeDeshacer` |

Queda igual: la copia **general** (Ajustes) sigue anotándose con `markBackup` al abrir la hoja de compartir, como antes de esta
ronda. Esa parte no es de esta zona y no se ha tocado. «Recuperar una copia» de la bóveda sigue escribiendo desde el hilo de
fondo, como antes del 9-dic. `Store.update` no tiene bloqueo; arreglarlo para toda la app queda pendiente.

**Hay que probar en el iPhone real:** que la hoja de compartir devuelva «terminado» al guardar en Archivos y «cancelado» al cerrarla
(también dentro de LiveContainer), y que un PDF de 20 páginas se enseñe sin que la app se cierre.

## 🆕 Plan completo (10-dic)

Zona «Documentos, bandeja y copias» del plan de paridad total (docs/IOS_PARIDAD_TOTAL_PLAN.md, 3.4), solo la parte del iPhone.
Pruebas: `PlanCopiasTest` (19). `DriveTest`, `CopiasSeguridadTest`, `PlanBaseTest` y `ToolsParityTest` siguen pasando.

| Función | Dónde | Cómo | LiveContainer 3.8.0 | Instalada directamente |
|---|---|---|---|---|
| Copia por bloques | `data/BackupStream.kt` | `IPhoneBackupStream.write`: dos pasadas (huella, CRC y tamaño; luego ZIP → AES-GCM por trozos de 64 KB). Sale **el mismo archivo byte a byte** que la copia de siempre (`porBloquesEsElMismoArchivoQueLaCopiaDeSiempre`), así que la abren Android, «Importar copia» y Drive. Sin tope de 150 MB: hasta 3,8 GB de archivos (límite del ZIP clásico) | Sí | Sí |
| Copia automática al abrir | Ajustes › Copia de seguridad › «Copia automática» (`ui/AutoBackup.kt`, `AutoBackupRunner`) | Al abrir y al volver a primer plano (`AppTriggers`, oyente «copia»), si toca (diaria = otro día; semanal = 7 días), con la contraseña guardada en el Llavero (`AutoBackupKeys`, servicio `SecretKeys.BACKUP`) y con el iPhone desbloqueado (`isProtectedDataAvailable`). Se escribe `Documents/Copias/ultima.allthis.partial` y solo al terminar pasa a `ultima.allthis` (la anterior queda como `anterior.allthis`). Protección completa del archivo; `beginBackgroundTask` para acabar si se sale de la app. Tras un fallo no reintenta hasta pasados 30 min | Solo al abrir (no hay segundo plano) | Igual. Sin BGTask esta ronda (iOS no garantiza la hora): para una hora fija, automatización «Hora del día» de Atajos con `allthis://copia` |
| Carpeta elegida con N versiones | Misma pantalla | `UIDocumentPickerViewController(forOpeningContentTypes: [.folder])`, escritura de prueba y marcador guardado en un archivo local (no va en las copias), renovado si caduca ([Providing access to directories](https://developer.apple.com/documentation/uikit/providing-access-to-directories)). Cada copia: `AllThis-iPhone-AAAAMMDD-HHMMSS.allthis`, escrita como `.partial` y renombrada dentro de un `NSFileCoordinator`. Se conserva la más nueva de cada día de los 1–30 últimos días con copia, ordenadas por la fecha real del archivo (revisión del 10-dic); las demás van a la papelera con `trashItemAtURL` (nunca `removeItem`; si falla, se quedan y se dice). Solo se rotan nombres exactos del iPhone: ni las de Android, ni los `.icloud` sin descargar, ni otros archivos. Se rota siempre, también en las copias forzadas | Sí, con «(Legacy) Fix File Picker» **apagado**: con él, LiveContainer fuerza `asCopy` y da una copia en `tmp/…-Inbox`, que se rechaza explicándolo ([DocumentPicker.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/DocumentPicker.m)). No se usa lo que devuelve `startAccessingSecurityScopedResource` (LiveContainer lo fuerza) | Sí |
| `allthis://copia[?destino=carpeta\|drive][&forzar=1]` | `IncomingLinks` → «Copia desde un atajo» | Pasa por Face ID si hay bloqueo; sin `forzar=1`, solo si toca | Sí (enlace de lanzamiento de LiveContainer) | Sí |
| Restaurar por bloques | «Restaurar una copia» en la misma pantalla y en «Recibido» | Descifra a un ZIP temporal en `tmp/` (se borra al acabar), comprueba manifiesto y SHA-256 de todo y luego guarda solo los archivos que faltan, por trozos (`BlockRestore`, `Store.restoreIPhone(…, preSaved, preLost)`). Origen: la última de este iPhone, la carpeta elegida, un archivo o Google Drive (descarga por trozos, revisión del 10-dic). El ZIP en claro se borra también al salir de la pantalla. Las de Android siguen abriéndose en memoria (hasta 300 MB) | Sí | Sí |
| Google Drive listo para activar | `GoogleDrive.CLIENT_ID` (vacío), `DriveSync`, tarjeta Drive de la copia automática | Subida reanudable: `POST …/upload/drive/v3/files?uploadType=resumable` → `Location`; trozos de 8 MB (múltiplo de 256 KB) con `Content-Range`; 308 + `Range` para saber por dónde va; consulta `bytes */total` al volver; 404/410 = empezar de nuevo; la sesión se da por caducada a los 6 días (Google: una semana) ([manage-uploads](https://developers.google.com/workspace/drive/api/guides/manage-uploads)). Correo con `about.get?fields=user(emailAddress)` ([about.get](https://developers.google.com/workspace/drive/api/reference/rest/v3/about/get)). Versiones 1–30 (solo las del iPhone). Tokens en el Llavero (se pasan desde `google-drive.json` y el archivo solo se vacía si el Llavero los guarda). 400/401 al renovar → «Volver a conectar». Inicio de sesión con ASWebAuthenticationSession y PKCE, cliente «iOS» sin secreto ([OAuth para apps nativas](https://developers.google.com/identity/protocols/oauth2/native-app); recomendado también en [LC #242](https://github.com/LiveContainer/LiveContainer/issues/242)) | **Inactivo**: falta el ID de cliente | **Inactivo**: falta el ID de cliente |
| Recibir lo compartido | `data/SharedIntake.kt`, `ui/Received.kt`, Bandeja › «Recibido sin organizar» | `onOpenURL` ya entregaba todo a `IncomingLinks.handle`; ahora http/https llegan a «Recibido» como enlace y `file://` se copia a `Documents/Recibido` sin tocar el original (solo se quita la copia que iOS deja en el `Documents/Inbox` **de AllThis**). Los enlaces https que comparte LiveContainer llegan como actividad web (`onContinueUserActivity` y `scene(_:continue:)`, revisión del 10-dic). Según el tipo: PDF, imagen u otro → Documentos (en la bandeja); M3U → IPTV; `.allthis` → restaurar por bloques; ICS → calendario; CSV → «Importar extracto» (se ve todo antes); audio o ZIP → notas de voz; TXT → transcripción de la nota de voz que ya existe con ese nombre; texto → bandeja; GitHub → File Finder. «Quitar de Recibido» solo borra la copia de AllThis | Por la hoja de compartir de LiveContainer, que acepta **una URL** (web o `file://`) ([ShareModels.swift](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/ShareExtension/ShareModels.swift)). Fotos y Mail no la ofrecen ([LC #1762](https://github.com/LiveContainer/LiveContainer/issues/1762)); hay un fallo abierto en arranque en frío ([LC #1792](https://github.com/LiveContainer/LiveContainer/issues/1792)); ver también [LC #1710](https://github.com/LiveContainer/LiveContainer/issues/1710) | «Abrir con… / Copiar a AllThis»: `CFBundleDocumentTypes` (rango `Alternate`; tipo propio `com.allthis.copia` para `.allthis`) y `LSSupportsOpeningDocumentsInPlace = false` en `project.yml` (**se comprueba en la CI**). No pide permisos |
| Importar audio | Grabadora › «Importar audio» y «Transcribir las que faltan» (`data/VoiceImport.kt`) | m4a, mp3, wav, aac, caf, aiff y flac, sueltos o dentro de un ZIP (el de «Exportar todas» de Android). Fecha sacada del nombre «Nota de voz d-M-aaaa HH.mm» (con « (2)»); el `.txt` del mismo nombre es la transcripción. Cada audio se comprueba con `AVAudioPlayer`: lo que el iPhone no reproduce no se guarda y se dice (opus, ogg, amr… de WhatsApp se rechazan por la extensión). Importarlo dos veces no duplica: mismo título y misma fecha del nombre de Android, o mismo título y mismo tamaño en los demás audios | Sí | Sí |

**Ajustes nuevos:** `AppData.autoBackup` (`AutoBackupSettings`: días, versiones en la carpeta, copiar a la carpeta, versiones en
Drive, subir a Drive y solo con Wi-Fi), al final de la clase y con valores por defecto; va en la copia. El estado de la última
copia, el marcador de la carpeta, la subida a Drive a medias y los tokens son de cada iPhone y no van en la copia.

**Permisos e Info.plist:** ningún permiso nuevo. Solo `CFBundleDocumentTypes`, `UTExportedTypeDeclarations` y
`LSSupportsOpeningDocumentsInPlace` (claves nuevas; no se ha cambiado ninguna de las que había). Ningún archivo Swift nuevo; tras la revisión
sí hay código Swift nuevo en `AllThisApp.swift` y `QuickActions.swift` (actividad web; **se comprueba en la CI**).

**Activar Google Drive (propietaria):** en Google Cloud (proyecto de AllThis), crear un cliente OAuth de tipo «iOS» con el bundle
`com.allthis.ios`, poner su ID en `GoogleDrive.CLIENT_ID` y publicar la pantalla de consentimiento «En producción» (si no, el
permiso caduca a los 7 días). No hace falta secreto ni cambiar el Info.plist. No se ha inventado ningún ID.

**Hay que probar en el iPhone real:**
- Elegir una carpeta de iCloud Drive dentro de LiveContainer con «Fix File Picker» apagado y encendido (con él encendido debe rechazarse con el aviso).
- Que el marcador siga valiendo tras cerrar AllThis y tras renombrar la carpeta.
- Que `trashItemAtURL` funcione en iCloud Drive y en «En mi iPhone», y adónde van las copias (si falla, se conservan y se dice).
- Una copia de más de 150 MB con la pantalla bloqueándose a mitad (se debe parar sin dejar `.partial`).
- Compartir un PDF desde Archivos con «Compartir › LiveContainer», con AllThis abierta y cerrada (LC #1792).
- «Abrir con… › AllThis» con la app instalada directamente (`CFBundleDocumentTypes`).
- Importar el ZIP de notas de voz de Android.

### Revisión de dos revisores (10-dic)

Pruebas nuevas: `RevisionCopiasTest` (14). Cada una falla con el código de antes (o no compila, porque usa lo que faltaba) y pasa ahora. `PlanCopiasTest` (19, con `soloSeRotanLasCopiasDelIphone` al día) y `DriveTest` siguen pasando.

| # | Hallazgo | ¿Real? | Qué se ha hecho |
|---|---|---|---|
| 1 | La subida reanudable a Drive podía mezclar dos copias del mismo tamaño y darla por buena (y rotar las buenas) | **Sí** | Al empezar, la copia se «congela» con un segundo nombre (`Documents/Copias/subiendo-a-drive.allthis`, enlace duro con `linkItemAtPath`; si no se puede, copia). `DrivePending` guarda esa ruta y una huella (tamaño y SHA-256 del primer y último trozo de 64 KB): si no coincide al seguir, se olvida y lo dice. Las subidas a medias de antes (sin huella) no se siguen. Una sola subida a la vez (`uploading`). Pruebas `laSubidaQueSeSigueNoMezclaOtraCopiaDelMismoTamano`, `siLaCopiaCongeladaCambiaLaSubidaSeOlvida`, `noSeEmpiezanDosSubidasALaVez` |
| 2 y 15 | Las copias forzadas (también «Hacer copia ahora») no rotaban la carpeta si la anterior tenía menos de 24 h | **Sí** | Fuera `mayRotate`. Se rota siempre con una regla nueva: se conserva **la más nueva de cada día** de los N últimos días con copia. Pulsar el botón varias veces o un atajo horario con `forzar=1` ya no acumula copias ni se come las de días anteriores. La pantalla lo explica (`auto-conservar-ayuda`), y también que en iCloud Drive la papelera ocupa espacio 30 días. Prueba `hacerCopiaAhoraVariasVecesRotaYConservaUnaPorDia` |
| 3 | Los enlaces web compartidos desde LiveContainer no llegaban | **Sí** | LiveContainer los entrega como `NSUserActivityTypeBrowsingWeb` con `UIActivityContinuationManager` ([UIKit+GuestHooks.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/UIKit%2BGuestHooks.m), `openUniversalLink`). Swift: `.onContinueUserActivity(NSUserActivityTypeBrowsingWeb)` en `AllThisApp.swift`, `scene(_:continue:)` en `QuickActionSceneDelegate` (por si SwiftUI no lo llama al haber delegado de escena propio) y `options.userActivities` al conectar la escena. Kotlin: `IncomingLinks.handleWeb` (solo http/https; si llega dos veces en 3 s, cuenta una). **Se comprueba en la CI.** Prueba `enlaceWebComoActividadLlegaUnaVez` |
| 4 | Las copias grandes de Drive no se podían restaurar (todo en memoria) | **Sí** | `DriveSync.downloadTo`: descarga por trozos de 8 MB con `Range` (respuesta 206; [Google, descargas parciales](https://developers.google.com/workspace/drive/api/guides/manage-downloads)) a `tmp/drive-….allthis`, y la tarjeta de Drive la abre con `BlockRestore` (por bloques). Si falla a mitad, no queda nada. Prueba `restaurarDeDriveDescargaPorTrozosYAbrePorBloques` |
| 5 y 13 | Un audio recibido se importaba con el prefijo de hora en el título y con la fecha de hoy | **Sí** | `VoiceImport.originalName` quita el prefijo de lo que viene de `Recibido`. Prueba `audioRecibidoConservaNombreYFechaYNoSeDuplica` |
| 6 | Un audio sin fecha en el nombre se duplicaba al importarlo dos veces | **Sí** | Antiduplicado: mismo título y (misma fecha del nombre de Android o mismo tamaño de archivo). Prueba `unAudioSinFechaImportadoDosVecesNoSeDuplica` |
| 7 y 14 | `protectedDataAvailable()` no se actualizaba en los hilos de fondo: el bloqueo a mitad se diagnosticaba mal | **Sí** (solo iPhone) | `BackupDisk` escucha `UIApplicationProtectedDataWillBecomeUnavailable` (unos 10 s antes de cerrar los archivos) y `…DidBecomeAvailable` en el hilo principal y actualiza el valor que leen los hilos de fondo ([Apple](https://developer.apple.com/documentation/uikit/uiapplication/protecteddatawillbecomeunavailablenotification)). Es código de `iosMain`: no hay prueba de escritorio (el doble ya simulaba el bloqueo); se comprueba con `compileKotlinIosArm64` y en el iPhone |
| 8 | El ZIP en claro de «Restaurar» se quedaba en tmp/ al salir de la pantalla | **Sí** | `DisposableEffect` en `BlockRestoreCard` y en la tarjeta de Drive; `BlockRestore.open` no se cancela a medias y, si quien la pidió ya no está, cierra lo abierto; `BlockRestore.sweepTemp()` borra al entrar los `restaurar-N.zip`, `carpeta-N.allthis` y `drive-N.allthis` que quedaran (solo esos nombres). Prueba `salirDeLaPantallaConLaCopiaAbiertaBorraElZipEnClaro` |
| 9 | La rotación ordenaba por el nombre (hora local) | **Sí** | Carpeta: por la fecha del archivo, que `BackupFolder.put` fija al momento de la copia. Drive: por `modifiedTime` (UTC). Solo sin fecha, por el nombre. Prueba `laRotacionVaPorLaFechaRealNoPorElNombre` (hora repetida de octubre en Madrid) |
| 10 | Plural mal en «no se pudo mandar a la papelera» | **Sí** | Arreglado en `describe()` y en la pantalla. Prueba `laFraseDeLaPapeleraVaEnPlural` |
| 11 | Se podía borrar un archivo de otra app si su ruta tenía «/Documents/Inbox/» | **Sí** | `SharedIntake.isOwnInbox(ruta, Documents de AllThis)`: solo el Inbox de AllThis (`/private/var` = `/var`, sin `..` ni subcarpetas). El doble de escritorio hace lo mismo. Prueba `soloSeQuitaLaCopiaDelInboxDeAllThis` |
| 12 | «Usar como transcripción» con un .txt recibido no hacía nada | **Sí** | Un .txt sin su audio se pone como transcripción de la nota de voz que ya existe con ese nombre, si no tiene ninguna (nunca se pisa). Prueba `unTxtRecibidoSeUsaComoTranscripcionDeLaNotaQueYaEsta` |
| 16 | FLAC se rechazaba sin probarlo | **Sí** | Core Audio lee FLAC desde iOS 11 ([foro de Apple](https://developer.apple.com/forums/thread/111791), [kAudioFormatFLAC](https://developer.apple.com/documentation/coreaudiotypes/kaudioformatflac)); ahora entra y se comprueba con `AVAudioPlayer` como los demás. Opus/ogg siguen rechazándose por la extensión. Prueba `flacSeIntentaYOpusNo` |

**Decisiones:**
- En Drive se siguen conservando las N copias más recientes (como Android), pero ordenadas por la fecha real; la regla «una por día» es
  solo para la carpeta. El borrado en Drive sigue siendo definitivo (como en Android) y solo se hace tras una subida completa de una copia
  congelada.
- Si se sale de «Restaurar» mientras se están añadiendo los archivos, se para: los archivos ya guardados se quedan y la siguiente
  restauración solo añade lo que falte.

**Probar en el iPhone (además de lo de arriba):**
1. LiveContainer: Safari › Compartir › LiveContainer › AllThis con un enlace de github.com, con AllThis abierta y cerrada: debe salir «Recibido» con «Abrir en File Finder».
2. «Conservar 3»: pulsar «Hacer copia ahora» 4 veces: en la carpeta queda 1 de hoy (más las de días anteriores) y 3 van a la papelera.
3. Drive (cuando haya ID de cliente): cortar el Wi-Fi a mitad de una subida, hacer otra copia y volver a abrir: la subida sigue con la copia de antes o dice que no se puede seguir; nunca sube una mezcla.
4. Restaurar una copia de Drive de más de 300 MB.
5. Empezar «Hacer copia ahora» con una copia grande y bloquear el iPhone: debe decir «El iPhone estaba bloqueado…».
6. Compartir con AllThis «Nota de voz d-M-aaaa HH.mm.m4a» y su .txt desde Archivos: título y fecha de Android, y la transcripción en la nota.
