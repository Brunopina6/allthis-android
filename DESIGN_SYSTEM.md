# Sistema de diseño

Referencia oficial: `docs/design/01_Diseno_oficial.png` y `02_Menu_capsulas_horizontales.png`. La imagen 03 sólo inspira la forma de la cápsula vertical; su estética oscura/neón **no** se usa.

## Color (tema claro por defecto)
- Fondo blanco cálido, superficies blancas con sombra suave.
- Primario verde salvia (`AllThisColors.Sage`, `SageDark`).
- Paletas pastel por evento (`EventPalettes`): azul, melocotón, salvia, lavanda, rosa, amarillo, turquesa.
- Modo oscuro sólo como opción en Ajustes.

## Tipografía y medidas
`Type.kt` y `Dimens.kt`. Títulos de sección 22 sp negrita, una línea. Radios grandes (24 dp tarjetas).
- Nombre «AllThis» (`AllThisName` / `AllThisWordmark` en `Logo.kt`): letra de firma **Mrs Saint Delafield** (SIL OFL 1.1, `res/font/mrs_saint_delafield.ttf`, licencia en `core-designsystem/licenses/`), verde salvia oscuro, 46 sp en Inicio y 40 sp en Perfil. Solo para el nombre: el resto de la app mantiene la letra del sistema por legibilidad. Elegida por el propietario el 5-dic (0.9.6).

## Componentes
- `AllThisCard`, `SectionHeader`, `Pill`, `ModuleTile`, `IconBadge`, `EmptyState`.
- `AllThisTextField`, `PrimaryButton`, `SubtleButton`, `SwitchRow`, `ChoiceChips`, `ColorDot`, `FormSection`, `ScreenTopBar`.
- `pressable`: escala + háptica.
- Cápsulas (`Capsules.kt`): vidrio, líquido con ondas, menisco, burbujas, reflejos; brillo y destellos al 100 %. `CelebrationBurst` para confeti.

## Accesibilidad
Contraste AA sobre fondo claro en texto principal; objetivos táctiles ≥ 48 dp; descripciones de contenido en iconos de acción. Pendiente: auditoría con TalkBack en dispositivo.

## Refinamientos 0.9.4
- `AllThisCard` dentro de otra tarjeta (p. ej. dentro de `FormSection`) se funde con ella (`LocalInsideCard`): sin doble borde ni doble sombra.
- `PrimaryButton`: degradado vertical `Sage → SageDark` con sombra salvia suave; deshabilitado, gris plano.
- Inicio: tarjeta de saludo (buenos días / tardes / noches) con el resumen del día sobre degradado `SageContainer → TealContainer → BlueContainer`.

## Temas (0.9.13, aprobados por el propietario el 5-dic)
- `core-designsystem/.../theme/AppThemes.kt` define los temas: Salvia, Terracota, Esmeralda, Azul (claros), Amatista y Neón (oscuros, aprobados expresamente por el propietario) y Clásico (el de siempre, por defecto).
- Todos los colores salen de `AllThisColors`, que lee el tema activo (`ThemeState`): no usar colores fijos (`Color.White`, `Color.Black`) para texto o fondos; usar `OnAccent`, `Surface`, `Ink`…
- Cada tema tiene 4 tonos (`ThemeTints`): cambian el acento y el líquido; fondos y textos no cambian.
- Inicio y la barra inferior cambian de distribución según `HomeLayout`; la cápsula de líquido es `LiquidPill` (animada como las cápsulas de siempre).
- Los temas nuevos usan el logotipo «A» de dos trazos (Salvia, el círculo con la marca); la letra de firma se queda en el Clásico.
