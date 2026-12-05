package com.allthis.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Tokens de color de AllThis. Leen el tema activo ([ThemeState]): cambiar de tema cambia toda la app.
 * Los valores del tema «Clásico» son los de docs/design/01_Diseno_oficial.png.
 */
object AllThisColors {
    private val t get() = ThemeState.current
    private val p get() = ThemeState.current.pastels

    // Base
    val Background: Color get() = t.background
    val BackgroundAlt: Color get() = t.backgroundAlt
    val Surface: Color get() = t.surface
    val SurfaceSubtle: Color get() = t.surfaceSubtle
    val Outline: Color get() = t.outline
    val OutlineStrong: Color get() = t.outlineStrong

    // Identidad (acento del tema; se llama «Sage» por el tema original)
    val Sage: Color get() = t.accent
    val SageDark: Color get() = t.accentDark
    val SageDeep: Color get() = t.accentDeep
    val SageLight: Color get() = t.accentLight
    val SageContainer: Color get() = t.accentContainer
    val AccentTop: Color get() = t.accentTop
    val OnAccent: Color get() = t.onAccent
    val Heading: Color get() = t.heading
    val Highlight: Color get() = t.highlight
    val Shadow: Color get() = t.shadow

    // Texto
    val Ink: Color get() = t.ink
    val InkSoft: Color get() = t.inkSoft
    val InkMuted: Color get() = t.inkMuted

    // Pasteles (contenedor / acento)
    val BlueContainer: Color get() = p.blueC; val Blue: Color get() = p.blue
    val LavenderContainer: Color get() = p.lavenderC; val Lavender: Color get() = p.lavender
    val YellowContainer: Color get() = p.yellowC; val Yellow: Color get() = p.yellow
    val PinkContainer: Color get() = p.pinkC; val Pink: Color get() = p.pink
    val PeachContainer: Color get() = p.peachC; val Peach: Color get() = p.peach
    val TealContainer: Color get() = p.tealC; val Teal: Color get() = p.teal

    val Danger: Color get() = t.danger
    val Bell = Color(0xFFD9A441)
    val BadgeDot = Color(0xFFEF8A6A)

    val isDark: Boolean get() = t.isDark
}

/** Paleta de un acontecimiento: contenedor pastel, acento y degradado del líquido. */
@Immutable
data class EventPalette(
    val key: String,
    val label: String,
    val container: Color,
    val accent: Color,
    val liquidTop: Color,
    val liquidBottom: Color,
)

object EventPalettes {
    val Blue: EventPalette get() = EventPalette("blue", "Azul", AllThisColors.BlueContainer, AllThisColors.Blue, Color(0xFF9CCBF7), Color(0xFF3D8BE0))
    val Peach: EventPalette get() = EventPalette("peach", "Melocotón", AllThisColors.PeachContainer, AllThisColors.Peach, Color(0xFFFFD27A), Color(0xFFF2894A))
    val Sage: EventPalette get() = EventPalette("sage", "Salvia", AllThisColors.SageContainer, AllThisColors.Sage, Color(0xFFA8D8A0), Color(0xFF4E9A57))
    val Lavender: EventPalette get() = EventPalette("lavender", "Lavanda", AllThisColors.LavenderContainer, AllThisColors.Lavender, Color(0xFFCFC2F2), Color(0xFF8A72D1))
    val Pink: EventPalette get() = EventPalette("pink", "Rosa", AllThisColors.PinkContainer, AllThisColors.Pink, Color(0xFFF9B9C3), Color(0xFFE06A82))
    val Yellow: EventPalette get() = EventPalette("yellow", "Amarillo", AllThisColors.YellowContainer, AllThisColors.Yellow, Color(0xFFFCE38A), Color(0xFFE0A93A))
    val Teal: EventPalette get() = EventPalette("teal", "Turquesa", AllThisColors.TealContainer, AllThisColors.Teal, Color(0xFF9FE0D6), Color(0xFF3AA597))

    val all: List<EventPalette> get() = listOf(Blue, Peach, Sage, Lavender, Pink, Yellow, Teal)
    fun byKey(key: String?): EventPalette = all.firstOrNull { it.key == key } ?: Sage
}
