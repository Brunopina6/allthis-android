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
