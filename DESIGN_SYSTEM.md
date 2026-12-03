# Sistema de diseño

Referencia oficial: `docs/design/01_Diseno_oficial.png` y `02_Menu_capsulas_horizontales.png`. La imagen 03 sólo inspira la forma de la cápsula vertical; su estética oscura/neón **no** se usa.

## Color (tema claro por defecto)
- Fondo blanco cálido, superficies blancas con sombra suave.
- Primario verde salvia (`AllThisColors.Sage`, `SageDark`).
- Paletas pastel por evento (`EventPalettes`): azul, melocotón, salvia, lavanda, rosa, amarillo, turquesa.
- Modo oscuro sólo como opción en Ajustes.

## Tipografía y medidas
`Type.kt` y `Dimens.kt`. Títulos de sección 22 sp negrita, una línea. Radios grandes (24 dp tarjetas).

## Componentes
- `AllThisCard`, `SectionHeader`, `Pill`, `ModuleTile`, `IconBadge`, `EmptyState`.
- `AllThisTextField`, `PrimaryButton`, `SubtleButton`, `SwitchRow`, `ChoiceChips`, `ColorDot`, `FormSection`, `ScreenTopBar`.
- `pressable`: escala + háptica.
- Cápsulas (`Capsules.kt`): vidrio, líquido con ondas, menisco, burbujas, reflejos; brillo y destellos al 100 %. `CelebrationBurst` para confeti.

## Accesibilidad
Contraste AA sobre fondo claro en texto principal; objetivos táctiles ≥ 48 dp; descripciones de contenido en iconos de acción. Pendiente: auditoría con TalkBack en dispositivo.
