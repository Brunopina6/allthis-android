package com.allthis.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Tokens de color de AllThis. Fuente de verdad: docs/design/01_Diseno_oficial.png */
object AllThisColors {
    // Base cálida
    val Background = Color(0xFFF8F6F1)
    val BackgroundAlt = Color(0xFFF2EFE8)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSubtle = Color(0xFFF5F3EE)
    val Outline = Color(0xFFE7E3DA)
    val OutlineStrong = Color(0xFFD5D0C5)

    // Identidad: verde salvia
    val Sage = Color(0xFF5E8F62)
    val SageDark = Color(0xFF3E6B45)
    val SageDeep = Color(0xFF2F5236)
    val SageLight = Color(0xFFDDEBDB)
    val SageContainer = Color(0xFFE9F2E7)

    // Texto
    val Ink = Color(0xFF1F2420)
    val InkSoft = Color(0xFF5B615C)
    val InkMuted = Color(0xFF8C918C)

    // Pasteles (contenedor / acento)
    val BlueContainer = Color(0xFFE4F0FB); val Blue = Color(0xFF3F86D6)
    val LavenderContainer = Color(0xFFEFEBF8); val Lavender = Color(0xFF7C6BB8)
    val YellowContainer = Color(0xFFFCF3E1); val Yellow = Color(0xFFC08A2E)
    val PinkContainer = Color(0xFFFBE7E8); val Pink = Color(0xFFD86A78)
    val PeachContainer = Color(0xFFFDEBDD); val Peach = Color(0xFFE08A4C)
    val TealContainer = Color(0xFFE1F2F0); val Teal = Color(0xFF3E9A8F)

    val Danger = Color(0xFFC6514F)
    val Bell = Color(0xFFD9A441)
    val BadgeDot = Color(0xFFEF8A6A)

    // Modo oscuro (opción secundaria, no principal)
    val DarkBackground = Color(0xFF151816)
    val DarkSurface = Color(0xFF1F2420)
    val DarkInk = Color(0xFFE9ECE8)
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
    val Blue = EventPalette("blue", "Azul", AllThisColors.BlueContainer, AllThisColors.Blue, Color(0xFF9CCBF7), Color(0xFF3D8BE0))
    val Peach = EventPalette("peach", "Melocotón", AllThisColors.PeachContainer, AllThisColors.Peach, Color(0xFFFFD27A), Color(0xFFF2894A))
    val Sage = EventPalette("sage", "Salvia", AllThisColors.SageContainer, AllThisColors.Sage, Color(0xFFA8D8A0), Color(0xFF4E9A57))
    val Lavender = EventPalette("lavender", "Lavanda", AllThisColors.LavenderContainer, AllThisColors.Lavender, Color(0xFFCFC2F2), Color(0xFF8A72D1))
    val Pink = EventPalette("pink", "Rosa", AllThisColors.PinkContainer, AllThisColors.Pink, Color(0xFFF9B9C3), Color(0xFFE06A82))
    val Yellow = EventPalette("yellow", "Amarillo", AllThisColors.YellowContainer, AllThisColors.Yellow, Color(0xFFFCE38A), Color(0xFFE0A93A))
    val Teal = EventPalette("teal", "Turquesa", AllThisColors.TealContainer, AllThisColors.Teal, Color(0xFF9FE0D6), Color(0xFF3AA597))

    val all = listOf(Blue, Peach, Sage, Lavender, Pink, Yellow, Teal)
    fun byKey(key: String?): EventPalette = all.firstOrNull { it.key == key } ?: Sage
}
