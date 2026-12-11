# Atajos de AllThis «ya hechos, solo Añadir»: plan

**Resumen corto:** en iOS 27 sí se puede dar el atajo de gastos ya hecho, con la automatización dentro, mediante un enlace de iCloud, y la app solo tiene que abrir ese enlace. Hay un paso que nadie más puede hacer, ni Claude ni la CI: alguien tiene que montar ese atajo **una vez** en un iPhone con iOS 27 y su cuenta de iCloud, y ese iPhone es el del dueño. Después, él y los compradores pulsan «Añadir atajo» y activan un interruptor. No es un solo toque, porque Apple obliga a dar unos pocos más. Lo que dicen hoy la app y la documentación («si la automatización llama a otro atajo, no recibe nada», «las automatizaciones no se pueden repartir») está pensado para iOS 26 o anterior. En iOS 27 ya no vale.

---

## 1. Qué es posible y qué no

| | Estado | Fuente clave (consultada el 10-dic-2026) |
|---|---|---|
| En iOS 27 la automatización va dentro del atajo y viaja con él al compartirlo | **Confirmado (Apple)** | support.apple.com/en-us/149045: «Automations are now built directly into shortcuts, including shared shortcuts» |
| Quien lo recibe ve la automatización apagada y en gris; activa un interruptor y queda con la configuración del creador | **Confirmado (prensa)** | macstories.net/stories/ios-and-ipados-27-review/13/ (sep-2026) |
| Otras apps ya reparten así el atajo de Apple Pay | **Confirmado en uso real** | TravelSpend (help.travel-spend.com, enlace de iCloud para iOS 27), Fetch (moneyfetch.app, 16-oct-2026), Notifdex (github.com/notifdex/notifdex/issues/178, 4–6 dic 2026), finerd (help.finerd.ai/apple-pay), arc (arc.moi/docs/automatic-logging/apple-pay, 17-nov-2026) |
| Sin Mac, la única firma legítima y gratis es la de Apple al compartir desde el iPhone: «Copiar enlace de iCloud» o exportar con «Cualquiera» | **Confirmado** | support.apple.com/guide/shortcuts/apdf01f8c054/ios |
| Generar o firmar un .shortcut desde el repositorio o la CI sin Mac | **Imposible** (desde iOS 15 hay que firmar en macOS o en un servicio de terceros; HubSign está descartado) | zachary7829.github.io/blog/shortcuts/fileformat; github.com/electrikmilk/cherri |
| Que una app instale o active ella sola una automatización, o que los campos se rellenen solos con la transacción | **No existe API pública** | developer.apple.com/forums/thread/797233 (DTS de Apple, 2025); doc. `InputConnectionBehavior` |
| FinanceKit | **Descartado**: solo App Store en EE. UU. o Reino Unido, permiso de Apple y Account Holder | developer.apple.com/financekit |
| «Si la automatización llama a otro atajo, ese atajo no recibe nada» | **Falso como regla general**: «Ejecutar atajo» con Entrada = Texto o Diccionario sí pasa los datos. La frase sale de arc y se generalizó mal. En iOS 27, además, no hace falta encadenar atajos | github.com/MattFaz/actualtap (+ incidencia #63); arc.moi |
| Un atajo compartido con la acción «Registrar gasto en AllThis» (App Intent) para los compradores | **Casi seguro que no funciona**: SideStore cambia el bundle ID de cada cuenta (`targetBundleIdentifier.teamID`, FetchProvisioningProfilesOperation.swift:150) y la acción quedaría ligada al bundle ID del dueño. Que Atajos asocie la acción al bundle ID es una **suposición** | github.com/SideStore/SideStore |
| Que la lista de Recordatorios «AllThis · Gastos» elegida en el atajo se encuentre en el iPhone de otra persona | **Sin confirmar**: lo probable es que no, porque es un objeto de la cuenta del dueño. Remedio: pregunta de importación en el campo Lista y probarlo | (ninguna fuente lo documenta) |
| Que las tarjetas elegidas, «Ejecutar inmediatamente» y «Permitir con bloqueo» se conserven al importar | **Sin confirmar**. Nestfold avisa de que a veces se pierden | nestfold.si/apple-pay |
| Disparador «Notificación» de Kutxabank | **Poco fiable**: en iOS 27.0.1, 0 disparos en más de 20 avisos bancarios (FB25255777, sin respuesta de Apple). No se sabe qué texto llevan los avisos de Kutxabank | developer.apple.com/forums/thread/852334 (oct–nov 2026) |
| iOS 26 o anterior | Ahí la automatización no se comparte: sigue haciendo falta la receta a mano | github.com/MattFaz/actualtap/pull/75 |

**Decisión:** un único atajo universal para repartir, **«AllThis · Gasto con Apple Pay»**. Lleva el disparador Transacción y una sola acción nativa, «Añadir recordatorio», que deja el gasto en la lista «AllThis · Gastos». Sirve en los dos modos (LiveContainer e instalación directa) porque no depende del bundle ID ni del App Intent. Así se evita también el aviso de permiso que se repite con App Intents en atajos ya montados (developer.apple.com/forums/thread/850369; un solo caso, sin confirmar). Kutxabank por notificación queda como opción experimental y solo para el dueño.

**Formato del recordatorio:** título `AT|gasto|<Importe>|<Comercio>|<Tarjeta>`. AllThis ya lo entiende: `ReminderInbox.kt:122` lo convierte en p1, p2 y p3, y `ExpenseCapture.inputOf` líneas 540–542 los toma como importe, comercio y tarjeta. Como no lleva «fuente», `CaptureSource.normalize` deduce «Transacción». Con esto no hace falta la acción Diccionario, son muchos menos toques y el importe va siempre como texto, lo que evita el fallo del importe a 0 (ActualTap #63). AllThis ya lee la coma decimal española.

---

## 2. El camino más corto para el dueño HOY

**Es el mismo en modo A (LiveContainer) y en modo B (instalada directamente)**, porque el atajo solo usa Recordatorios. En los dos modos el gasto entra en Finanzas al abrir AllThis.

**Paso único, unos 5–8 minutos y unos 40 toques.** Los nombres de los menús de iOS 27 en español pueden variar un poco: no los he podido ver en pantalla.

1. **AllThis** › Finanzas › Captura automática de gastos › «Buzón de Recordatorios» › «Preparar», si no está hecho (unos 3 toques). Así se crea la lista «AllThis · Gastos».
2. **Ajustes** › Apps › Atajos › comprobar que **«Sincronización con iCloud»** está activada (4 toques). Sin ella no sale el enlace (sin confirmar en iOS 27).
3. **Atajos** › Biblioteca › «+» (nuevo atajo) › tocar el nombre › «Cambiar nombre» › `AllThis · Gasto con Apple Pay` (5 toques y escribir).
4. En el editor: **Automatización** (añadir disparador) › «Transacción» › marcar **todas** las tarjetas (y todas las categorías y comercios si salen) › **«Ejecutar inmediatamente»** › «Notificar» desactivado (unos 7 toques).
5. Buscar la acción **«Añadir recordatorio»** › tocar el título › escribir `AT|gasto|` › Seleccionar variable › Entrada del atajo › **Importe** › escribir `|` › variable **Comercio** › `|` › variable **Tarjeta** (unos 10 toques). Campo Lista › **«AllThis · Gastos»** (2 toques).
6. Si Atajos lo ofrece en los detalles del atajo, añadir una **pregunta de importación** para el campo «Lista» (unos 3 toques; el nombre exacto del menú está sin confirmar). Así cada comprador elige su lista al añadirlo.
7. ⓘ › Privacidad › **«Permitir ejecución con el dispositivo bloqueado»** › Hecho (4 toques).
8. Pagar algo pequeño con Apple Pay y abrir AllThis: el gasto tiene que salir en Finanzas. Si iOS pregunta por Recordatorios, «Permitir siempre».
9. **Compartir › «Copiar enlace de iCloud»** (3 toques). Pegarlo en AllThis › «Enlace de iCloud del atajo» › «Guardar enlace» (unos 3 toques; ya existe). Y pasar ese enlace al PC (en un mensaje o una nota) para meterlo en la app (apartado 3).
10. Opcional, como respaldo: Compartir › Opciones › Archivo › **«Cualquiera»** › Guardar en Archivos, y pasar el `.shortcut` al PC (unos 5 toques).

Desde ese momento **el dueño ya lo tiene activo**: no necesita «Añadir» nada, porque el atajo es suyo.

- **No se puede ahorrar este paso** de forma legítima. Una alternativa **sin probar** es que Claude lo monte manejando la pantalla del iPhone con go-ios y WebDriverAgent. Hoy no se puede: según la memoria del proyecto, «Pulsar/escribir requeriría WebDriverAgent firmado con SideStore: aún no». Necesitaría descargar WebDriverAgent con permiso y gastar un App ID, y el enlace saldría igualmente de la cuenta de iCloud del dueño.
- Kutxabank (opcional, solo para él): otro atajo igual, con el disparador «Notificación» › app Kutxabank y la acción «Añadir recordatorio» con título `AT|gasto` y en Notas Título, Subtítulo y Cuerpo del aviso. Es experimental (foro 852334).

---

## 3. Qué cambiaría en la app para que los compradores solo pulsen «Añadir» y activen la automatización

Ahora la tarjeta solo funciona si la persona pega un enlace o si la app lleva un .shortcut dentro, y no hay ninguno.

1. **`ios-shared/src/commonMain/kotlin/com/allthis/ios/data/ExpenseCapture.kt`**
   - Añadir `SHARED_SHORTCUT_URL = "https://www.icloud.com/shortcuts/<id del dueño>"` (vacío hasta tenerlo) y `SHARED_SHORTCUT_NAME = "AllThis · Gasto con Apple Pay"`. Hoy `SHORTCUT_NAME` coincide con el nombre de la acción App Intent y se confunden.
   - Enlace efectivo = `data.capture.shortcutLink` si la persona pegó otro; si no, `SHARED_SHORTCUT_URL`.
   - `importLink`: abrir **directamente** el enlace `https://www.icloud.com/shortcuts/…` (es lo que documenta Apple). `shortcuts://import-shortcut` queda como segunda opción: no está documentado (docs/IOS_ATAJOS_FUENTES.md:152).
   - `validShortcutLink` (línea 797, `{20,64}` alfanuméricos): usar `ShortcutLinks.normalizeIcloud` de AutomationCatalog.kt (32 hexadecimales) para que las dos validaciones sean iguales.
   - `recipe()`: dejarla como receta a mano para iOS 26 o anterior, o si la importación pierde las tarjetas. Cambiar la versión de Recordatorios al título `AT|gasto|Importe|Comercio|Tarjeta`, que tiene menos pasos. Corregir el comentario de las líneas 805–806.
2. **`ios-shared/src/commonMain/kotlin/com/allthis/ios/ui/BankCapture.kt`**
   - Tarjeta «Añadir el atajo» (líneas 241–264), en este orden: enlace de iCloud incluido › .shortcut incluido › enlace pegado › receta a mano. En los dos modos se muestra el mismo atajo.
   - Si el buzón no está preparado, el botón primero llama a «Preparar», para que la lista exista antes de importar.
   - Debajo del botón, los pasos que impone Apple: «Añadir atajo» › si lo pregunta, elegir la lista «AllThis · Gastos» › Atajos › Biblioteca › Automatización › **activar el interruptor** › comprobar tarjetas y «Ejecutar inmediatamente» › ⓘ › Privacidad › «Permitir ejecución con bloqueo» › primer pago: «Permitir siempre».
   - **Quitar la línea 259** («si la automatización llama a otro atajo, ese atajo no recibe los datos») y el comentario de la línea 97 («no se pueden repartir»). Cambiar «pestaña Automatización» (líneas 103, 110 y 115) por «Biblioteca › Automatización», o por «Editar › Automatización» dentro del atajo, que es lo de iOS 27. Mover `CaptureGuide.steps` a un apartado plegado: «Hacerlo a mano (iOS 26 o anterior, o si se perdieron las tarjetas)».
   - Si un gasto se queda en `Keep("sin-buzon")` o no llega nada, avisar: «Abre el atajo y elige la lista AllThis · Gastos».
   - Mantener los avisos de LiveContainer y del App Intent tal como están.
3. **`ios-shared/src/commonMain/kotlin/com/allthis/ios/data/AutomationCatalogJson.kt`**: rellenar `icloudUrl` de `receta-gastos-apple-pay` con el mismo enlace. Para los **demás atajos propios** (alarma según calendario, horario laboral, CarPlay, NFC, limpieza de capturas, fondos, domótica) se hace lo mismo: el dueño monta cada uno una vez con el disparador dentro y pasa su enlace al campo `icloudUrl` («el único que se usa para Instalar»). Regla: **solo acciones nativas o enlaces `allthis://`**, nunca App Intents de AllThis, por el bundle ID de SideStore. Prioridad: gastos primero, después los que el dueño quiera.
4. **`iosApp/project.yml` y `ios-shared/src/iosMain/kotlin/com/allthis/ios/ExpenseDropIos.kt`** (línea 31, `SHORTCUT`): si se incluye el .shortcut exportado con «Cualquiera», meterlo en Resources con el nombre nuevo. Es solo respaldo: no está confirmado que el archivo exportado lleve la automatización de iOS 27; el enlace de iCloud sí está confirmado.
5. **Documentación** (según AGENTS.md): corregir docs/IOS_CAPTURA_GASTOS_ENCARGO.md (lo de «shortcuts sign» y «no recibe nada» ya no aplica en iOS 27; añadir el problema del bundle ID de SideStore), crear la receta exacta del dueño (la del apartado 2), y actualizar PROGRESS.md y CHANGELOG.md. Añadir pruebas unitarias del orden de enlaces y de que el título `AT|gasto|18,50 €|Mercadona|Visa` se lee como importe, comercio y tarjeta. Compilar y pasar las pruebas de TESTING.md.

---

## 4. Riesgos

- **No se ha probado nada en un iPhone.** Antes de repartir el enlace hay que probarlo con un segundo Apple ID (el iPhone de un familiar o de un primer comprador): que el disparador llega completo, que la lista se resuelve (o que la pregunta de importación funciona) y que salta sin preguntar y con el teléfono bloqueado.
- **La lista de Recordatorios puede no encontrarse** en otro iPhone y el gasto iría a la lista por defecto, que AllThis no lee. Remedio: la pregunta de importación y el aviso «elige la lista».
- **La importación puede perder las tarjetas o los permisos** (Nestfold). Remedio: la receta a mano plegada.
- **El disparador Transacción falla a veces**: llega sin datos, con comercio vacío o importe 0, o con retrasos y esperas agotadas (foros 765516, 773745, 797233; ActualTap #62). AllThis ya rechaza lo vacío. Solo salta con pagos acercando el iPhone, no en webs.
- **No está confirmado que las Visa de Kutxabank en Wallet** den comercio e importe. El disparador de Notificación de iOS 27 es poco fiable (FB25255777).
- **El enlace depende de la cuenta de iCloud del dueño**: si borra el atajo o desactiva la sincronización, el enlace deja de funcionar para todos. Apple ya rompió los enlaces una vez, en marzo de 2021. Conviene guardar el enlace y el .shortcut en el repositorio, no borrar nunca ese atajo y volver a compartirlo si cambia.
- **Abrir el enlace desde LiveContainer** (`Links.open` desde la app invitada) está sin confirmar. Hay que dejar el botón «Abrir el enlace de iCloud» o «Copiar enlace» para abrirlo en Safari.
- Que estas funciones de iOS 27 no exijan Apple Intelligence es una deducción: Apple solo ata a Apple Intelligence funciones como «Describe a Shortcut». El iPhone 13 Pro Max no la tiene.
- **Compradores con iOS 26 o anterior**: no hay atajo compartible con automatización; para ellos, receta a mano.

Archivos leídos (no he editado ninguno):
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\ui\BankCapture.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\ExpenseCapture.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\AutomationCatalog.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\AutomationCatalogJson.kt
- D:\allthis-android\ios-shared\src\commonMain\kotlin\com\allthis\ios\data\ReminderInbox.kt
- D:\allthis-android\ios-shared\src\iosMain\kotlin\com\allthis\ios\ExpenseDropIos.kt
- D:\allthis-android\docs\IOS_CAPTURA_GASTOS_ENCARGO.md