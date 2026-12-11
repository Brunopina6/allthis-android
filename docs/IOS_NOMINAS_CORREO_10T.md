# Nóminas desde el correo y certificado 10-T: propuesta para AllThis (iPhone)

*Basado en el código de la rama ios (solo lectura) y en fuentes web consultadas el 11-dic-2026. **[C]** = confirmado y **[S]** = supuesto o pendiente de probar en tu iPhone.*

---

## 1. Nóminas desde el correo

### Opción 1 (la que recomiendo): automatización de Atajos con la app Mail
- **Lo que haces tú una vez:**
  1. Añades tu correo a la app Mail de Apple (Ajustes › Apps › Mail › Cuentas). Entras con Google en la pantalla de Apple y AllThis nunca ve tu contraseña.
  2. Instalas el atajo que te dará AllThis, con un filtro: «remitente = RR. HH. o gestoría» y «el asunto contiene nómina».
  3. Lo dejas en «ejecutar sin preguntar».
- **Lo que hace AllThis sola:** el atajo guarda el PDF adjunto. Al abrir AllThis, la app lo lee con el lector de nóminas que ya existe y te enseña los datos. **No guarda nada sin que lo revises.**
- **Modo A (LiveContainer):** sí, con un rodeo. El atajo deja el PDF en una carpeta fija de Archivos que AllThis vigila. [S] Falta probar que LiveContainer recuerda la carpeta entre aperturas.
- **Modo B (instalación directa):** sí, y mejor. Se añade una acción «Importar nómina» que recibe el PDF sin abrir la app.
- **Para compradores:** sí, sirve con cualquier cuenta que tengan en Mail.
- **Riesgos:**
  - Privacidad nula: AllThis no se conecta a ningún servidor.
  - Mail puede tardar hasta unos 15 minutos en traer el correo de Gmail.
  - [S] En iOS 27 hay que comprobar tres cosas: que se ejecuta sin preguntar, que entrega el adjunto y que funciona con el iPhone bloqueado.
  - La app Gmail no tiene este disparador. Solo funciona con la app Mail de Apple.
- **Fuentes:**
  - [C] Apple, guía de Atajos para iOS 27: el disparador «Correo electrónico» puede ejecutarse solo (support.apple.com/guide/shortcuts/add-automations-apdfbdbd7123/ios, 11-dic-2026).
  - [C] Apple, guía para iOS 26: filtros por remitente, asunto, cuenta y destinatario (support.apple.com/fr-afri/guide/shortcuts/communication-triggers-apdd711f9dff/9.0/ios/26, 11-dic-2026).
  - [S] Que el atajo puede coger los «Adjuntos» del correo solo lo cuenta una guía de terceros (wiki.beard.fm, 2026), no Apple.

### Opción 2: conexión directa al correo (IMAP) con «contraseña de aplicación»
- **Lo que haces tú una vez:**
  1. Activas la verificación en dos pasos de Google.
  2. Creas una contraseña de aplicación en myaccount.google.com/apppasswords.
  3. La pegas en AllThis, que la guarda en el Llavero del iPhone (nunca en claro).
- **Lo que hace AllThis sola:** al abrirla, o con el botón «Buscar nóminas», busca los correos con «nómina» y PDF adjunto, descarga solo ese PDF y te lo enseña para revisarlo.
- **Modo A:** sí, pero solo al abrir la app, porque no hay segundo plano. Si pasas del modo A al B tendrás que volver a meter la contraseña.
- **Modo B:** sí. Hay segundo plano, pero iOS decide cuándo se ejecuta.
- **Para compradores:** sí con Gmail, iCloud y Yahoo. Outlook y Hotmail necesitarían una segunda fase con inicio de sesión de Microsoft, que es gratis.
- **Riesgos:**
  - Google dice literalmente que las contraseñas de aplicación «aren't recommended» y podría retirarlas. Hoy no hay ningún anuncio [C] (support.google.com/accounts/answer/185833, 11-dic-2026).
  - Muchas cuentas de empresa no permiten usarlas.
  - Hay que programar desde cero un lector de correo, porque no existe una biblioteca madura para nuestra tecnología [C].
- **Descartado: «Iniciar sesión con Google» para leer Gmail.** Para venderla, Google exige una auditoría de seguridad anual de pago (CASA), y eso está prohibido en este proyecto [C] (developers.google.com/identity/protocols/oauth2/production-readiness/restricted-scope-verification, 11-dic-2026). En modo de prueba obliga a volver a entrar cada 7 días [C].

### Opción 3: compartir o abrir el PDF a mano (ya funciona, con pasos de más)
- **Hoy:** Leer una nómina › Archivo, en los dos modos (`ui/Receipt.kt:94-97`). En el modo B también vale Mail › adjunto › Compartir › AllThis, pero la nómina se queda en «Recibido» y no se lee sola (`ui/Received.kt:131`).
- **Arreglos baratos:**
  - un botón **«Leer como nómina»** en Recibido y en la ficha del documento;
  - abrir **PDF con contraseña**: hoy fallan (`DocsIos.kt:181`). Se abrirían con tu DNI guardado en el Llavero y con la herramienta oficial de Apple para PDF.
- [S] Es habitual que las nóminas que llegan por correo vengan protegidas con el DNI.

**Recomendación:** primero la opción 3 mejorada y después la opción 1. Juntas cubren tu caso sin contraseñas, sin servidores y sin depender de Google, y sirven para cualquier comprador. La opción 2 iría más tarde, como extra opcional para quien la quiera, avisando de su riesgo.

---

## 2. Certificado 10-T

**Qué es [C].** La empresa está obligada a dártelo antes de la campaña de la renta (Reglamento del IRPF, art. 108.3: boe.es/buscar/act.php?id=BOE-A-2007-6820, 11-dic-2026). En territorio común se llama «Certificado de retenciones e ingresos a cuenta» y «10-T» es el nombre popular. En Álava y Gipuzkoa «10-T» es el nombre oficial. Bizkaia no se pudo confirmar porque su web pide captcha [S].

**Cómo funcionaría:**
1. Trabajo › «Certificado 10-T» › Cámara, Foto o Archivo. Es la misma captura que ya usa la nómina.
2. AllThis lee los campos buscándolos por su etiqueta, no por su posición, porque cada empresa los ordena distinto.
3. Pantalla de revisión: puedes corregirlo todo y nada se guarda sin tu visto bueno.
4. Se guarda **por año y por empresa** (por el NIF de la empresa), con el PDF en Documentos.
5. **Cuadre:** se compara con la suma de las nóminas de ese año, concepto a concepto, con la diferencia en euros y sus posibles causas:
   - falta alguna nómina;
   - la de diciembre se cobró en enero;
   - atrasos;
   - pagos en especie (seguro médico, vales…);
   - dietas exentas;
   - baja médica;
   - aportaciones a la EPSV.

   Nunca da el cuadre por bueno sin más.

**Campos [C] (plantilla AEAT 2025 y orden foral de Álava):**
- año;
- tu nombre y NIF;
- empresa y NIF de la empresa;
- dinero cobrado (íntegro) y retenciones de IRPF;
- pagos en especie (valoración e ingresos a cuenta);
- lo cobrado durante la baja médica;
- Seguridad Social, que aparece como «gastos deducibles»;
- reducciones o, en territorio foral, el «importe no integrable»;
- atrasos de años anteriores;
- aportaciones a planes de pensiones o EPSV;
- dietas y rentas exentas.

El neto no aparece en el 10-T, así que no se cuadra.

**Dónde vive:** en el módulo **Trabajo**, junto a Nóminas (nodo `work.main`, `RecordSpecs.kt:262-268`). Es un tipo de registro nuevo, anual. El PDF va a Documentos, en la categoría «Nóminas», que ya existe y hoy no se usa (`Documents.kt:94-95`).

---

## 3. Qué hay ya y qué falta

**Se reutiliza [C]:**
- Lector de nóminas sin conexión (`data/Payslips.kt:26-88`). Ya lee bruto, IRPF, Seguridad Social, neto, empresa y mes.
- Pantalla de revisión editable (`ui/Payslip.kt:45-152`) y guardado (`data/CaptureStore.kt:58-109`).
- Cámara con escáner de documentos, Fotos y Archivos (`ui/Receipt.kt:60-98`), y lectura de texto en el propio iPhone (`DocsIos.kt:177-219`).
- Suma de nóminas del año (`ui/Work.kt:420-423`): es la base del cuadre.
- Llavero (`data/SecretStore.kt:16-31`), Recibido (`data/SharedIntake.kt`) y «Abrir con» para PDF en el modo B (`iosApp/project.yml:72-89`).

**Falta:**
- «Leer como nómina» desde Recibido y desde Documentos.
- Abrir PDF con contraseña.
- Carpeta vigilada (modo A) y acción de Atajos «Importar nómina» (modo B). Hoy ninguna acción de Atajos de AllThis recibe archivos.
- Plantilla del atajo y guía paso a paso.
- Lector de 10-T, registro anual, pantalla de cuadre y pruebas.
- Para la opción 2: el lector de correo entero, que hoy está a cero (`RecordSpecs.kt:625-626`: «No hay correo en iPhone todavía»).
- Arreglos pequeños del lector de nóminas:
  - [S] puede confundir «Base IRPF» con la retención (`Payslips.kt:75`);
  - la Seguridad Social no suma la cotización de las horas extra (`Payslips.kt:76`), y eso descuadraría con el 10-T.

---

## 4. Esfuerzo y versión (estimación [S])

| Bloque | Esfuerzo | Versión propuesta |
|---|---|---|
| «Leer como nómina» + PDF con contraseña | 2–3 días | **0.15** |
| Atajo de Mail + carpeta vigilada (A) + acción «Importar nómina» (B) | 4–6 días, más pruebas en el iPhone | **0.15** |
| 10-T: lector, registro, revisión y cuadre | 6–8 días | **0.15 o 0.16**. Tiene que estar antes de **febrero-marzo de 2027**, que es cuando las empresas entregan el 10-T de 2026. |
| Correo por IMAP (Gmail, iCloud, Yahoo) | 2–3 semanas | 0.18, como dice la hoja de ruta |
| Outlook con inicio de sesión de Microsoft | 1 semana | después de 0.18 |

Adelantar las dos primeras filas y el 10-T a la 0.15 es razonable: casi todo reutiliza piezas que ya existen. La 0.14 no se toca.

---

## 5. Decisiones que solo puedes tomar tú

1. **Camino del correo:** ¿vale empezar con Atajos y la app Mail (sin contraseñas) y dejar la conexión IMAP con contraseña de aplicación para la 0.18? ¿O quieres la conexión directa antes, sabiendo que Google no la recomienda? Dime también qué correo te trae las nóminas: Gmail, Outlook, de empresa…
2. **Material real:** ¿me pasas **un 10-T y una nómina reales con los importes tapados**? Dime también si tu empresa es de territorio común o foral (Bizkaia u otro), y si la nómina llega con contraseña. Es lo único que asegura que el lector acierte.
3. **Calendario:** ¿adelantamos «nóminas desde el correo (fase sin contraseña)» y el 10-T a la **0.15**, por delante de lo que tocara en esa versión, o se queda todo en la 0.18?